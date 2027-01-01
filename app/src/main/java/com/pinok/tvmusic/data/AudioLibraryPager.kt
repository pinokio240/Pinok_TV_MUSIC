package com.pinok.tvmusic.data

import com.pinok.tvmusic.PinokTvApp
import com.pinok.tvmusic.data.model.VkTrack
import com.pinok.tvmusic.playback.PlaybackManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Перенесено из PinoK_1 data/audio/AudioLibraryPager.kt (#AUDIO-BG-PAGER).
 *
 * App-level фоновый пейджер «Моя музыка»:
 *  - последовательные страницы audioGet(count = 50) с offset, растущим на RAW
 *    размер страницы (а не на размер отфильтрованного списка);
 *  - hasMore = страница непустая (короткая страница ≠ конец);
 *  - пустая страница при total >= 0 — прыжок offset+1 через «дыру» в листинге;
 *  - сбои — бэкофф 3с/6с/60с, offline — пауза до возврата сети;
 *  - парковка с перепроверкой хвоста 10с -> 5мин (без смерти цикла);
 *  - kick() сокращает паузу (скролл / «Повторить»);
 *  - каждая догруженная страница отдаётся в PlaybackManager (append в очередь,
 *    если она построена из «Моей музыки»).
 */
class AudioLibraryPager private constructor() {

    data class PagerState(
        val tracks: List<VkTrack> = emptyList(),
        val total: Int = -1,
        val initialLoading: Boolean = false,
        val fetchingPage: Boolean = false,
        val hasMore: Boolean = true,
        val error: String? = null,
        val serverOffset: Int = 0,
        val pagesLoaded: Int = 0,
    )

    private val _state = MutableStateFlow(PagerState())
    val state: StateFlow<PagerState> = _state.asStateFlow()

    private var loopJob: Job? = null

    @Volatile
    private var kickRequested = false

    @Volatile
    private var started = false

    @Volatile
    private var serverOffset = 0

    /** Идемпотентный старт фонового цикла (вызывается с экрана «Моя музыка»). */
    fun ensureStarted() {
        if (started) {
            kickRequested = true
            return
        }
        synchronized(this) {
            if (started) {
                kickRequested = true
                return
            }
            if (AppGraph.store.token.isNullOrBlank()) return
            started = true
            loopJob = CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { pagingLoop() }
        }
    }

    /** UX-триггер (скролл-догрузка, «Повторить»): сокращает текущую паузу. */
    fun kick() {
        kickRequested = true
    }

    private suspend fun pagingLoop() {
        var consecutiveFails = 0
        var dupPagesInRow = 0
        var holeHopsInRow = 0
        var parkedRecheckMs = PARK_RECHECK_BASE_MS
        var parked = false
        _state.update { s -> s.copy(initialLoading = s.tracks.isEmpty(), error = null) }

        while (true) {
            // Стоп при offline + авто-возобновление при возврате сети.
            val net = PinokTvApp.getOrNull()?.networkObserver
            if (net != null && net.isOffline()) {
                if (_state.value.tracks.isEmpty()) {
                    _state.update { s ->
                        s.copy(
                            error = "Нет сети. Подключитесь к интернету — музыка загрузится автоматически.",
                            initialLoading = false,
                        )
                    }
                }
                net.isOnlineFlow.first { it }
                _state.update { s -> s.copy(error = null) }
            }

            if (!parked) {
                _state.update { s -> s.copy(fetchingPage = true, error = null) }
            }
            val offsetForThisPage = serverOffset
            try {
                val (total, raw) = withContext(Dispatchers.IO) {
                    AppGraph.api.audioGet(count = PAGE_SIZE, offset = offsetForThisPage)
                }
                val pageGot = raw.size

                if (pageGot == 0 && net != null && net.isOffline()) {
                    _state.update { s -> s.copy(fetchingPage = false) }
                    continue
                }

                // Фильтр + dedupe по ownerId_id.
                val existingKeys = HashSet<String>()
                for (t in _state.value.tracks) existingKeys.add(t.key)
                val fresh = ArrayList<VkTrack>()
                for (t in raw) {
                    if (t.id <= 0L || t.ownerId == 0L) continue
                    val url = t.url
                    if (url == null || url.isBlank()) continue
                    if (existingKeys.contains(t.key)) continue
                    existingKeys.add(t.key)
                    fresh.add(t)
                }

                val hasMore = pageGot > 0
                val knownTotal = if (total > 0) total else _state.value.total
                // Сдвиг на RAW размер страницы: после короткой страницы следующее
                // окно начинается ровно там, где сервер остановился.
                serverOffset = offsetForThisPage + pageGot
                val pagesLoadedNow = _state.value.pagesLoaded + 1

                if (hasMore) {
                    _state.update { s ->
                        s.copy(
                            tracks = s.tracks + fresh,
                            total = knownTotal,
                            hasMore = true,
                            fetchingPage = false,
                            initialLoading = false,
                            error = null,
                            serverOffset = serverOffset,
                            pagesLoaded = pagesLoadedNow,
                        )
                    }
                    consecutiveFails = 0
                    holeHopsInRow = 0
                    parkedRecheckMs = PARK_RECHECK_BASE_MS
                    parked = false
                    dupPagesInRow = if (fresh.isEmpty()) dupPagesInRow + 1 else 0
                    if (fresh.isNotEmpty()) {
                        // Живая очередь из «Моей музыки» — append без сброса.
                        PlaybackManager.onMyMusicPageLoaded(_state.value.tracks)
                    }
                    if (dupPagesInRow >= MAX_DUP_PAGES_IN_ROW) {
                        _state.update { s -> s.copy(hasMore = false) }
                        parked = true
                        delay(parkedRecheckMs)
                        parkedRecheckMs = (parkedRecheckMs * 2).coerceAtMost(PARK_RECHECK_MAX_MS)
                        continue
                    }
                    waitCancellable(PAUSE_BETWEEN_PAGES_MS)
                } else {
                    // Пустая страница при известном total: дыра в листинге → hop +1.
                    if (holeHopsInRow < MAX_HOLE_HOPS_IN_ROW && knownTotal > 0 && serverOffset < knownTotal) {
                        holeHopsInRow++
                        parked = false
                        serverOffset += 1
                        _state.update { s ->
                            s.copy(fetchingPage = false, total = knownTotal, serverOffset = serverOffset)
                        }
                        waitCancellable(HOLE_HOP_PAUSE_MS)
                        continue
                    }
                    // Конец: парковка с растущим интервалом перепроверки.
                    _state.update { s ->
                        s.copy(fetchingPage = false, hasMore = false, total = knownTotal)
                    }
                    parked = true
                    delay(parkedRecheckMs)
                    parkedRecheckMs = (parkedRecheckMs * 2).coerceAtMost(PARK_RECHECK_MAX_MS)
                    continue
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                consecutiveFails++
                val waitMs = if (consecutiveFails >= MAX_CONSECUTIVE_FAILS) {
                    LONG_FAIL_PAUSE_MS
                } else {
                    FAIL_BACKOFF_MS * consecutiveFails
                }
                val failText = e.message ?: e.javaClass.simpleName
                _state.update { s ->
                    s.copy(
                        fetchingPage = false,
                        initialLoading = false,
                        error = if (s.tracks.isEmpty()) "Ошибка загрузки: $failText" else s.error,
                    )
                }
                waitCancellable(waitMs)
            }
        }
    }

    /** Пауза с нарезкой по 200мс: kickRequested сокращает ожидание. */
    private suspend fun waitCancellable(totalMs: Long) {
        var waited = 0L
        while (waited < totalMs) {
            if (kickRequested) {
                kickRequested = false
                return
            }
            delay(200)
            waited += 200
        }
        kickRequested = false
    }

    companion object {
        const val PAGE_SIZE = 50
        private const val PAUSE_BETWEEN_PAGES_MS = 1500L
        private const val MAX_CONSECUTIVE_FAILS = 3
        private const val FAIL_BACKOFF_MS = 3000L
        private const val LONG_FAIL_PAUSE_MS = 60_000L
        private const val MAX_DUP_PAGES_IN_ROW = 20
        private const val MAX_HOLE_HOPS_IN_ROW = 25
        private const val HOLE_HOP_PAUSE_MS = 400L
        private const val PARK_RECHECK_BASE_MS = 10_000L
        private const val PARK_RECHECK_MAX_MS = 300_000L

        @Volatile
        private var instance: AudioLibraryPager? = null

        fun get(): AudioLibraryPager {
            val existing = instance
            if (existing != null) return existing
            synchronized(this) {
                val again = instance
                if (again != null) return again
                val created = AudioLibraryPager()
                instance = created
                return created
            }
        }
    }
}
