package com.pinok.tvmusic.playback

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.pinok.tvmusic.data.AppGraph
import com.pinok.tvmusic.data.model.VkTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PlayerUiState(
    val queue: List<VkTrack> = emptyList(),
    val index: Int = -1,
    val currentTrack: VkTrack? = null,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val error: String? = null,
    val shuffle: Boolean = false,
    /** Режим повтора (как в PinoK_1 PlayerState): 0 выкл, 1 один, 2 все, 3 два раза. */
    val repeatMode: Int = REPEAT_MODE_OFF,
    val speed: Float = 1.0f,
    val volume: Float = 1.0f,
) {
    companion object {
        const val REPEAT_MODE_OFF = 0
        const val REPEAT_MODE_ONE = 1
        const val REPEAT_MODE_ALL = 2
        const val REPEAT_MODE_TWO = 3
    }
}

/**
 * Единый менеджер воспроизведения: ExoPlayer + очередь + разрешение URL VK.
 * UI наблюдает за [state]; само воспроизведение живёт в [MusicService] (foreground),
 * который стартует при начале проигрывания.
 */
object PlaybackManager {
    private const val TAG = "PlaybackManager"

    /** Пресеты скорости из PinoK_1 AudioPlayerScreen. */
    private val SPEED_PRESETS = listOf(0.25f, 0.5f, 0.65f, 0.85f, 1.0f, 1.15f, 1.2f, 1.25f, 1.5f, 2.0f)

    private var appContext: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: ExoPlayer? = null
    private var playbackJob: Job? = null
    private var positionJob: Job? = null
    private var retryCount = 0
    private var originalQueue: List<VkTrack> = emptyList()

    /** Очередь построена из «Моей музыки» — пейджер дописывает новые страницы. */
    @Volatile
    private var queueSourceMyMusic = false

    /** Счётчик повторов для REPEAT_MODE_TWO (как в PlayerConnection PinoK_1). */
    private var repeatTwoCount = 0

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    // ─── Таймер сна (как в PixelMusic-TV) ───────────────────────
    private val _sleepEndAtMs = MutableStateFlow<Long?>(null)
    val sleepEndAtMs: StateFlow<Long?> = _sleepEndAtMs.asStateFlow()
    private val _sleepAtTrackEnd = MutableStateFlow(false)
    val sleepAtTrackEnd: StateFlow<Boolean> = _sleepAtTrackEnd.asStateFlow()
    private var sleepJob: Job? = null

    /** Таймер сна: через [minutes] минут поставить воспроизведение на паузу. null — отключить. */
    fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel()
        sleepJob = null
        _sleepAtTrackEnd.value = false
        if (minutes == null || minutes <= 0) {
            _sleepEndAtMs.value = null
            return
        }
        _sleepEndAtMs.value = System.currentTimeMillis() + minutes * 60_000L
        sleepJob = scope.launch {
            delay(minutes * 60_000L)
            _sleepEndAtMs.value = null
            player?.pause()
        }
    }

    /** Остановить воспроизведение по окончании текущего трека. */
    fun setSleepAtTrackEnd(on: Boolean) {
        _sleepAtTrackEnd.value = on
        if (on) {
            sleepJob?.cancel()
            sleepJob = null
            _sleepEndAtMs.value = null
        }
    }

    fun clearSleepTimer() {
        sleepJob?.cancel()
        sleepJob = null
        _sleepEndAtMs.value = null
        _sleepAtTrackEnd.value = false
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_READY -> {
                    val p = player
                    val track = _state.value.currentTrack
                    _state.value = _state.value.copy(
                        isLoading = false,
                        isPlaying = p?.isPlaying == true,
                        durationMs = p?.duration?.takeIf { it > 0 }
                            ?: (track?.duration?.times(1000L) ?: 0L),
                        error = null,
                    )
                }
                Player.STATE_ENDED -> handleTrackEnded()
                Player.STATE_BUFFERING -> _state.value = _state.value.copy(isLoading = true)
                else -> Unit
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.value = _state.value.copy(isPlaying = isPlaying)
            if (isPlaying) startForegroundService() else stopForegroundService()
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.w(TAG, "player error: ${error.errorCodeName}", error)
            handlePlaybackError(error)
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            AudioEffectsEngine.attach(audioSessionId)
            applyReverbAux()
        }
    }

    /** Привязать PresetReverb как AUX к ExoPlayer (без этого реверб не слышен). */
    private fun applyReverbAux() {
        val p = player ?: return
        runCatching {
            val id = AudioEffectsEngine.reverbEffectId
            val on = id != 0 && AudioEffectsEngine.isReverbSavedEnabled()
            p.setAuxEffectInfo(
                androidx.media3.common.AuxEffectInfo(if (on) id else 0, if (on) 1f else 0f),
            )
        }
    }

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private fun ensurePlayer(): ExoPlayer {
        player?.let { return it }
        val ctx = appContext ?: error("PlaybackManager не инициализирован")
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        val p = ExoPlayer.Builder(ctx)
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        p.addListener(listener)
        p.volume = _state.value.volume
        p.playbackParameters = androidx.media3.common.PlaybackParameters(_state.value.speed)
        player = p
        AudioEffectsEngine.reverbAuxHook = { applyReverbAux() }
        AudioEffectsEngine.attach(p.audioSessionId)
        applyReverbAux()
        startPositionUpdates()
        return p
    }

    /** Обработка конца трека с учётом режима повтора (как в PinoK_1). */
    private fun handleTrackEnded() {
        // Таймер сна «до конца трека».
        if (_sleepAtTrackEnd.value) {
            _sleepAtTrackEnd.value = false
            player?.pause()
            return
        }
        val st = _state.value
        when (st.repeatMode) {
            PlayerUiState.REPEAT_MODE_ONE -> {
                // Повтор текущего трека.
                val p = player
                p?.seekTo(0L)
                p?.play()
            }
            PlayerUiState.REPEAT_MODE_TWO -> {
                // REPEAT_MODE_TWO: сыграть трек 2 раза, потом следующий.
                if (repeatTwoCount < 1) {
                    repeatTwoCount++
                    val p = player
                    p?.seekTo(0L)
                    p?.play()
                } else {
                    repeatTwoCount = 0
                    next()
                }
            }
            PlayerUiState.REPEAT_MODE_ALL -> {
                if (st.queue.isEmpty()) return
                val last = st.index >= st.queue.lastIndex
                if (last) {
                    // По кругу.
                    repeatTwoCount = 0
                    retryCount = 0
                    val first = st.queue[0]
                    _state.value = st.copy(
                        index = 0,
                        currentTrack = first,
                        error = null,
                        positionMs = 0L,
                        durationMs = first.duration * 1000L,
                    )
                    playCurrent()
                } else {
                    next()
                }
            }
            else -> next()
        }
    }

    // ---------------------------------------------------------------------
    // Публичное управление
    // ---------------------------------------------------------------------

    fun playQueue(tracks: List<VkTrack>, startIndex: Int, fromMyMusic: Boolean = false) {
        if (tracks.isEmpty()) return
        val idx = startIndex.coerceIn(0, tracks.lastIndex)
        originalQueue = tracks
        queueSourceMyMusic = fromMyMusic
        repeatTwoCount = 0
        val shuffle = _state.value.shuffle
        val queue = if (shuffle) shuffleKeepingFirst(tracks, idx) else tracks
        // Выбранный трек должен играть именно он: при перемешивании он поставлен
        // первым (индекс 0), без перемешивания — его реальная позиция idx.
        val index = if (shuffle) 0 else idx
        retryCount = 0
        _state.value = _state.value.copy(
            queue = queue,
            index = index,
            currentTrack = queue[index],
            error = null,
            positionMs = 0L,
            durationMs = queue[index].duration * 1000L,
        )
        playCurrent()
    }

    fun playSingle(track: VkTrack) = playQueue(listOf(track), 0)

    fun togglePlayPause() {
        val st = _state.value
        if (st.currentTrack == null) {
            if (st.queue.isNotEmpty()) {
                _state.value = st.copy(index = 0, currentTrack = st.queue[0])
                playCurrent()
            }
            return
        }
        val p = ensurePlayer()
        if (p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED || p.currentMediaItem == null) {
            playCurrent()
            return
        }
        if (p.isPlaying) {
            p.pause()
        } else {
            if (p.playbackState == Player.STATE_ENDED) p.seekTo(0)
            p.play()
        }
    }

    fun next() {
        val st = _state.value
        if (st.queue.isEmpty()) return
        if (st.index >= st.queue.lastIndex) {
            _state.value = st.copy(
                isPlaying = false,
                isLoading = false,
                positionMs = 0L,
            )
            return
        }
        val ni = st.index + 1
        retryCount = 0
        repeatTwoCount = 0
        _state.value = st.copy(
            index = ni,
            currentTrack = st.queue[ni],
            error = null,
            positionMs = 0L,
            durationMs = st.queue[ni].duration * 1000L,
        )
        playCurrent()
    }

    /** Переход по очереди к произвольному индексу (как seekToQueueIndex в PinoK_1). */
    fun seekToQueueIndex(index: Int) {
        val st = _state.value
        if (index < 0 || index >= st.queue.size) return
        retryCount = 0
        repeatTwoCount = 0
        val t = st.queue[index]
        _state.value = st.copy(
            index = index,
            currentTrack = t,
            error = null,
            positionMs = 0L,
            durationMs = t.duration * 1000L,
        )
        playCurrent()
    }

    /** Вставить трек следующим в очереди (как playNext в PinoK_1). */
    fun playNext(track: VkTrack) {
        val st = _state.value
        if (st.queue.isEmpty() || st.index !in st.queue.indices) {
            playSingle(track)
            return
        }
        val cleaned = st.queue.filterIndexed { i, t -> i <= st.index || t.key != track.key }
        val insertAt = (st.index + 1).coerceAtMost(cleaned.size)
        val newQueue = cleaned.toMutableList().apply { add(insertAt, track) }
        _state.value = st.copy(queue = newQueue)
    }

    /**
     * Страница фонового пейджера «Моя музыка» догружена (AudioLibraryPager):
     * если текущая очередь построена из «Моей музыки» — дописываем новые треки
     * в конец без сброса воспроизведения (как onMyMusicPageLoaded в PinoK_1).
     */
    fun onMyMusicPageLoaded(pagerTracks: List<VkTrack>) {
        if (!queueSourceMyMusic || pagerTracks.isEmpty()) return
        val st = _state.value
        if (st.queue.isEmpty()) return
        val keys = HashSet<String>(st.queue.size * 2)
        for (t in st.queue) keys.add(t.key)
        val toAppend = ArrayList<VkTrack>()
        for (t in pagerTracks) {
            if (keys.contains(t.key)) continue
            if (t.url.isNullOrBlank()) continue
            keys.add(t.key)
            toAppend.add(t)
        }
        if (toAppend.isEmpty()) return
        _state.value = st.copy(queue = st.queue + toAppend)
    }

    /** Цикл режимов повтора: выкл → все → один → два раза → выкл. */
    fun cycleRepeatMode() {
        val cur = _state.value.repeatMode
        val next = when (cur) {
            PlayerUiState.REPEAT_MODE_OFF -> PlayerUiState.REPEAT_MODE_ALL
            PlayerUiState.REPEAT_MODE_ALL -> PlayerUiState.REPEAT_MODE_ONE
            PlayerUiState.REPEAT_MODE_ONE -> PlayerUiState.REPEAT_MODE_TWO
            else -> PlayerUiState.REPEAT_MODE_OFF
        }
        repeatTwoCount = 0
        _state.value = _state.value.copy(repeatMode = next)
    }

    /** Установить скорость воспроизведения (0.25x – 3.0x). */
    fun setSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.25f, 3.0f)
        ensurePlayer().playbackParameters = androidx.media3.common.PlaybackParameters(clamped)
        _state.value = _state.value.copy(speed = clamped)
    }

    /** Следующее значение скорости по списку пресетов PinoK_1 (для кнопки на пульте). */
    fun cycleSpeed() {
        val presets = SPEED_PRESETS
        val cur = _state.value.speed
        val next = presets.firstOrNull { it > cur + 0.001f } ?: presets.first()
        setSpeed(next)
    }

    /** Громкость плеера 0..1 (как setVolume в PinoK_1). */
    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        ensurePlayer().volume = clamped
        _state.value = _state.value.copy(volume = clamped)
    }

    fun adjustVolume(delta: Float) {
        setVolume(_state.value.volume + delta)
    }

    fun previous() {
        val st = _state.value
        if (st.queue.isEmpty()) return
        val p = player
        if (p != null && p.currentPosition > 3000L) {
            seekTo(0L)
            return
        }
        if (st.index <= 0) {
            seekTo(0L)
            return
        }
        val ni = st.index - 1
        retryCount = 0
        _state.value = st.copy(
            index = ni,
            currentTrack = st.queue[ni],
            error = null,
            positionMs = 0L,
            durationMs = st.queue[ni].duration * 1000L,
        )
        playCurrent()
    }

    fun seekTo(positionMs: Long) {
        val p = player ?: return
        val duration = p.duration.takeIf { it > 0 } ?: _state.value.durationMs
        val target = positionMs.coerceIn(0L, if (duration > 0) duration else Long.MAX_VALUE)
        p.seekTo(target)
        _state.value = _state.value.copy(positionMs = target)
    }

    fun seekBy(deltaMs: Long) {
        seekTo(_state.value.positionMs + deltaMs)
    }

    fun setShuffle(enabled: Boolean) {
        val st = _state.value
        if (st.shuffle == enabled) return
        val current = st.currentTrack
        if (!enabled) {
            val src = if (originalQueue.isNotEmpty()) originalQueue else st.queue
            val ni = if (current != null) src.indexOfFirst { it.key == current.key }.coerceAtLeast(0) else 0
            _state.value = st.copy(
                shuffle = false,
                queue = src,
                index = if (src.isEmpty()) -1 else ni,
                currentTrack = current,
            )
        } else {
            val base = if (originalQueue.isNotEmpty()) originalQueue else st.queue
            val ci = if (current != null) base.indexOfFirst { it.key == current.key }.coerceAtLeast(0) else 0
            val shuffled = shuffleKeepingFirst(base, ci)
            _state.value = st.copy(
                shuffle = true,
                queue = shuffled,
                index = 0,
                currentTrack = current ?: shuffled.firstOrNull(),
            )
        }
    }

    /** Полная остановка и очистка очереди (например, при выходе из аккаунта). */
    fun stopAndClear() {
        clearSleepTimer()
        playbackJob?.cancel()
        playbackJob = null
        retryCount = 0
        originalQueue = emptyList()
        runCatching {
            player?.stop()
            player?.clearMediaItems()
        }
        AudioEffectsEngine.release()
        stopForegroundService()
        _state.value = PlayerUiState()
    }

    // ---------------------------------------------------------------------
    // Внутренняя логика
    // ---------------------------------------------------------------------

    private fun playCurrent() {
        val st = _state.value
        val track = st.currentTrack ?: return
        val p = ensurePlayer()
        retryCount = 0
        _state.value = st.copy(
            isLoading = true,
            isPlaying = false,
            positionMs = 0L,
            durationMs = track.duration * 1000L,
            error = null,
        )
        playbackJob?.cancel()
        playbackJob = scope.launch {
            try {
                var t = track
                if (t.url.isNullOrBlank()) {
                    val fresh = withContext(Dispatchers.IO) { AppGraph.repository.resolveUrl(t) }
                    if (fresh?.url.isNullOrBlank()) {
                        throw IllegalStateException("VK не вернул ссылку на трек")
                    }
                    t = fresh
                    replaceTrackInQueue(t)
                }
                val item = MediaItem.Builder()
                    .setUri(t.url)
                    .setMediaId(t.key)
                    .build()
                p.setMediaItem(item)
                p.prepare()
                p.playWhenReady = true
                startForegroundService()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "playCurrent failed: ${e.message}")
                _state.value = _state.value.copy(
                    isLoading = false,
                    isPlaying = false,
                    error = e.message ?: "Не удалось запустить воспроизведение",
                )
                stopForegroundService()
            }
        }
    }

    private fun replaceTrackInQueue(track: VkTrack) {
        val st = _state.value
        val q = st.queue.toMutableList()
        if (st.index in q.indices) q[st.index] = track
        _state.value = st.copy(queue = q, currentTrack = track)
    }

    private fun handlePlaybackError(error: PlaybackException) {
        val st = _state.value
        val track = st.currentTrack
        if (retryCount < 1 && track != null) {
            retryCount++
            scope.launch {
                val fresh = withContext(Dispatchers.IO) {
                    runCatching { AppGraph.repository.resolveUrl(track) }.getOrNull()
                }
                if (fresh?.url.isNullOrBlank()) {
                    _state.value = _state.value.copy(
                        isLoading = false,
                        isPlaying = false,
                        error = "Ошибка воспроизведения (${error.errorCodeName})",
                    )
                } else {
                    replaceTrackInQueue(fresh)
                    val p = ensurePlayer()
                    p.setMediaItem(MediaItem.Builder().setUri(fresh.url).setMediaId(fresh.key).build())
                    p.prepare()
                    p.playWhenReady = true
                }
            }
            return
        }
        _state.value = st.copy(
            isLoading = false,
            isPlaying = false,
            error = "Ошибка воспроизведения (${error.errorCodeName})",
        )
        stopForegroundService()
    }

    private fun startPositionUpdates() {
        if (positionJob?.isActive == true) return
        positionJob = scope.launch {
            while (isActive) {
                val p = player
                val st = _state.value
                if (p != null && st.currentTrack != null) {
                    val pos = p.currentPosition.coerceAtLeast(0L)
                    val dur = p.duration.takeIf { it > 0 } ?: st.durationMs
                    if (pos != st.positionMs || dur != st.durationMs) {
                        _state.value = st.copy(positionMs = pos, durationMs = dur)
                    }
                }
                delay(500L)
            }
        }
    }

    private fun shuffleKeepingFirst(tracks: List<VkTrack>, firstIndex: Int): List<VkTrack> {
        val first = tracks.getOrNull(firstIndex) ?: return tracks.shuffled()
        val rest = tracks.filterIndexed { i, _ -> i != firstIndex }.shuffled()
        return listOf(first) + rest
    }

    private fun startForegroundService() {
        val ctx = appContext ?: return
        runCatching {
            val intent = Intent(ctx, MusicService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent)
            } else {
                ctx.startService(intent)
            }
        }
    }

    private fun stopForegroundService() {
        val ctx = appContext ?: return
        runCatching { ctx.stopService(Intent(ctx, MusicService::class.java)) }
    }
}
