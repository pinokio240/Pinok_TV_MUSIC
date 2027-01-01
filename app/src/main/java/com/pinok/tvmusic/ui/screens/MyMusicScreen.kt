package com.pinok.tvmusic.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pinok.tvmusic.data.AudioLibraryPager
import com.pinok.tvmusic.data.model.VkTrack
import com.pinok.tvmusic.ui.FocusBridge
import com.pinok.tvmusic.ui.TvButton
import com.pinok.tvmusic.ui.components.ErrorBox
import com.pinok.tvmusic.ui.components.LoadingBox
import com.pinok.tvmusic.ui.components.TrackListPane
import com.pinok.tvmusic.ui.components.TvKeyboard
import com.pinok.tvmusic.ui.theme.SurfaceDark
import com.pinok.tvmusic.ui.theme.TextPrimary
import com.pinok.tvmusic.ui.theme.TextSecondary
import com.pinok.tvmusic.ui.tvClickable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * «Моя музыка» — на фоновом пейджере PinoK_1 (AudioLibraryPager) + поиск
 * по своим трекам (фильтр по названию/исполнителю среди уже загруженных
 * пейджером страниц; клавиатура та же, что в поиске VK).
 */
@Composable
fun MyMusicScreen(onPlay: (List<VkTrack>, Int) -> Unit) {
    val pager = remember { AudioLibraryPager.get() }
    val st by pager.state.collectAsStateWithLifecycle()

    var query by remember { mutableStateOf("") }
    var keyboardOpen by remember { mutableStateOf(false) }
    val kbFr = remember { FocusRequester() }
    val filterFr = remember { FocusRequester() }

    LaunchedEffect(Unit) { pager.ensureStarted() }

    // Закрыли клавиатуру — возвращаем фокус в список треков.
    LaunchedEffect(keyboardOpen) {
        if (!keyboardOpen) {
            delay(120)
            FocusBridge.requestContentFocus?.invoke()
        }
    }
    // Пока открыта клавиатура — фокус из сайдбара/после touch-mode идёт на неё.
    androidx.compose.runtime.DisposableEffect(keyboardOpen) {
        if (keyboardOpen) {
            FocusBridge.contentFocused = false
            FocusBridge.requestContentFocus = { runCatching { kbFr.requestFocus() } }
            val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
                repeat(20) {
                    runCatching { kbFr.requestFocus() }
                    delay(120)
                }
            }
            onDispose { job.cancel() }
        } else {
            onDispose { }
        }
    }

    val shown = remember(st.tracks, query) {
        if (query.isBlank()) st.tracks
        else st.tracks.filter {
            it.title.contains(query, ignoreCase = true) ||
                it.artist.contains(query, ignoreCase = true)
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Моя музыка",
                    color = TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    when {
                        query.isNotBlank() -> "Найдено: ${shown.size} из ${st.tracks.size}"
                        st.tracks.isEmpty() -> "Треки из вашего аккаунта VK"
                        else -> buildString {
                            append("Треков: ${st.tracks.size}")
                            if (st.total > 0) append(" из ${st.total}")
                        }
                    },
                    color = TextSecondary,
                    fontSize = 13.sp,
                )
            }
            // Поиск по своим трекам: кнопка/поле открывает экранную клавиатуру.
            Box(
                Modifier
                    .width(220.dp)
                    .height(34.dp)
                    .focusRequester(filterFr)
                    .tvClickable(shape = RoundedCornerShape(10.dp), onClick = {
                        keyboardOpen = true
                    })
                    .then(Modifier),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    if (query.isBlank()) "Поиск по трекам" else "Фильтр: $query",
                    color = if (query.isBlank()) TextSecondary else TextPrimary,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
            if (query.isNotBlank() && !keyboardOpen) {
                Spacer(Modifier.width(8.dp))
                TvButton("Сбросить", onClick = { query = "" })
            }
        }
        Spacer(Modifier.height(6.dp))

        if (keyboardOpen) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceDark)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        query.ifBlank { "Введите название или исполнителя" },
                        color = if (query.isBlank()) TextSecondary else TextPrimary,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(6.dp))
                TvButton("⌫", onClick = { if (query.isNotEmpty()) query = query.dropLast(1) })
                Spacer(Modifier.width(6.dp))
                TvButton("Готово", primary = true, onClick = {
                    keyboardOpen = false
                    FocusBridge.requestContentFocus?.invoke()
                })
            }
            Spacer(Modifier.height(6.dp))
            TvKeyboard(
                onKey = { key ->
                    when (key) {
                        "␣" -> if (query.length < 60) query += " "
                        else -> if (query.length < 60) query += key
                    }
                },
                focusRequester = kbFr,
                keyHeight = 32.dp,
            )
        } else {
            when {
                st.initialLoading && st.tracks.isEmpty() -> LoadingBox("Загружаем вашу музыку…")
                st.error != null && st.tracks.isEmpty() -> ErrorBox(st.error!!) { pager.kick() }
                else -> TrackListPane(
                    tracks = shown,
                    onPlay = { list, idx -> onPlay(list, idx) },
                    modifier = Modifier.fillMaxSize(),
                    emptyText = if (query.isNotBlank()) "По вашему запросу ничего не найдено"
                    else "В вашей музыке пока нет треков",
                    loadingMore = st.fetchingPage && query.isBlank(),
                    hasMore = st.hasMore && query.isBlank(),
                    onLoadMore = { pager.kick() },
                    endText = if (!st.hasMore && query.isBlank() && st.tracks.isNotEmpty())
                        "Это все треки" else null,
                )
            }
        }
    }
}
