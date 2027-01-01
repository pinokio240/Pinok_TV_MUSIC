package com.pinok.tvmusic.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.pinok.tvmusic.data.model.VkTrack
import com.pinok.tvmusic.playback.PlaybackManager
import com.pinok.tvmusic.playback.PlayerUiState
import com.pinok.tvmusic.ui.theme.Accent
import com.pinok.tvmusic.ui.theme.Danger
import com.pinok.tvmusic.ui.theme.SurfaceDark
import com.pinok.tvmusic.ui.theme.SurfaceDark2
import com.pinok.tvmusic.ui.theme.TextPrimary
import com.pinok.tvmusic.ui.theme.TextSecondary
import com.pinok.tvmusic.ui.theme.VkBlue
import com.pinok.tvmusic.ui.tvClickable
import com.pinok.tvmusic.ui.TvButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Кнопка «Наверх» для длинных списков: прокручивает список к началу. */
@Composable
fun ToTopButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier
            .clip(shape)
            .background(SurfaceDark2, shape)
            .tvClickable(shape = shape, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                Icons.Rounded.KeyboardArrowUp,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(22.dp),
            )
            Text("Наверх", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val m = totalSec / 60
    val s = totalSec % 60
    return "%d:%02d".format(m, s)
}

fun formatDuration(seconds: Int): String {
    val total = seconds.coerceAtLeast(0)
    return "%d:%02d".format(total / 60, total % 60)
}

@Composable
fun LoadingBox(text: String = "Загрузка…") {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = TextSecondary, fontSize = 18.sp)
    }
}

@Composable
fun EmptyBox(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = TextSecondary, fontSize = 18.sp)
    }
}

@Composable
fun ErrorBox(message: String, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(message, color = Danger, fontSize = 18.sp)
        Spacer(Modifier.height(16.dp))
        TvButton(text = "Повторить", onClick = onRetry)
    }
}

@Composable
fun TrackRow(
    track: VkTrack,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .tvClickable(shape = RoundedCornerShape(10.dp), onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SurfaceDark2),
            contentAlignment = Alignment.Center,
        ) {
            if (!track.albumThumb.isNullOrBlank()) {
                AsyncImage(
                    model = track.albumThumb,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(26.dp),
                )
            }
            if (isCurrent) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.5f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.displayTitle,
                color = if (isCurrent) Accent else TextPrimary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                track.displayArtist,
                color = TextSecondary,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(formatDuration(track.duration), color = TextSecondary, fontSize = 14.sp)
    }
}

@Composable
fun TrackListPane(
    tracks: List<VkTrack>,
    onPlay: (List<VkTrack>, Int) -> Unit,
    modifier: Modifier = Modifier,
    requestInitialFocus: Boolean = true,
    emptyText: String = "Треков нет",
    loadingMore: Boolean = false,
    hasMore: Boolean = false,
    onLoadMore: (() -> Unit)? = null,
    endText: String? = null,
) {
    val st by PlaybackManager.state.collectAsState()
    val firstFr = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // Фокус на первый трек запрашиваем ОДИН раз при появлении списка.
    // Раньше LaunchedEffect(tracks) перезапускался на каждой догруженной
    // странице и сбрасывал фокус на первую строку — стрелки вниз не работали.
    var initialFocusDone by remember { mutableStateOf(false) }
    var firstRowFocused by remember { mutableStateOf(false) }
    val hasItems = tracks.isNotEmpty()
    LaunchedEffect(hasItems) {
        if (requestInitialFocus && hasItems && !initialFocusDone) {
            initialFocusDone = true
            // Даём кадр на раскладку LazyColumn перед передачей фокуса строке;
            // повторяем, пока строка реально не получит фокус (окно может быть
            // ещё не готово сразу после запуска).
            repeat(20) {
                if (firstRowFocused) return@LaunchedEffect
                runCatching { firstFr.requestFocus() }
                kotlinx.coroutines.delay(150)
            }
        }
    }
    // Запрос фокуса извне (например, при старте, когда Android сначала
    // отдаёт фокус сайдбару).
    DisposableEffect(hasItems, requestInitialFocus) {
        if (requestInitialFocus && hasItems) {
            com.pinok.tvmusic.ui.FocusBridge.requestContentFocus = {
                runCatching { firstFr.requestFocus() }
            }
        }
        onDispose {
            if (requestInitialFocus) com.pinok.tvmusic.ui.FocusBridge.requestContentFocus = null
        }
    }
    if (tracks.isEmpty()) {
        EmptyBox(emptyText)
        return
    }
    // Триггер догрузки (эталон PinoK_1 PagedListState/PagingTrigger): когда
    // последний видимый элемент в пределах 3 позиций от конца — onLoadMore().
    if (onLoadMore != null) {
        val nearEnd by remember {
            derivedStateOf {
                val info = listState.layoutInfo
                val last = info.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf false
                last >= info.totalItemsCount - 4
            }
        }
        LaunchedEffect(nearEnd, tracks.size, loadingMore, hasMore) {
            if (nearEnd && !loadingMore && hasMore) onLoadMore()
        }
    }
    Box(modifier) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(tracks, key = { _, t -> t.key }) { i, t ->
                TrackRow(
                    track = t,
                    isCurrent = st.currentTrack?.key == t.key,
                    isPlaying = st.isPlaying,
                    onClick = { onPlay(tracks, i) },
                    modifier = (if (i == 0) Modifier.focusRequester(firstFr) else Modifier)
                        .onFocusChanged { s ->
                            if (s.isFocused) {
                                com.pinok.tvmusic.ui.FocusBridge.contentFocused = true
                                if (i == 0) firstRowFocused = true
                            }
                        },
                )
            }
            if (loadingMore) {
                item(key = "__loading_more") {
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("Загрузка…", color = TextSecondary, fontSize = 15.sp)
                    }
                }
            } else if (!hasMore && !endText.isNullOrBlank()) {
                item(key = "__end_of_list") {
                    Box(
                        Modifier.fillMaxWidth().padding(vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(endText, color = TextSecondary, fontSize = 15.sp)
                    }
                }
            }
        }
        // Кнопка «Наверх» — появляется, когда список прокручен вниз.
        if (listState.firstVisibleItemIndex > 0) {
            ToTopButton(
                onClick = {
                    scope.launch {
                        listState.animateScrollToItem(0)
                        repeat(15) {
                            runCatching { firstFr.requestFocus() }
                            if (firstRowFocused) return@launch
                            delay(80)
                        }
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp),
            )
        }
    }
}

@Composable
fun PlayerBar(
    state: PlayerUiState,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = state.currentTrack
    Column(
        modifier
            .fillMaxWidth()
            .background(SurfaceDark)
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .weight(1f)
                    .tvClickable(shape = RoundedCornerShape(12.dp), onClick = onOpen)
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(52.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(SurfaceDark2),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!track?.albumThumb.isNullOrBlank()) {
                        AsyncImage(
                            model = track?.albumThumb,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = TextSecondary,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        track?.displayTitle ?: "Ничего не играет",
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        when {
                            state.error != null -> state.error
                            track != null -> track.displayArtist
                            else -> "Выберите трек, чтобы начать"
                        },
                        color = if (state.error != null) Danger else TextSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            PlayerBarButton(Icons.Rounded.SkipPrevious, "Предыдущий трек", onPrev)
            PlayerBarButton(
                if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                "Играть / пауза",
                onToggle,
            )
            PlayerBarButton(Icons.Rounded.SkipNext, "Следующий трек", onNext)
        }
        Spacer(Modifier.height(6.dp))
        val duration = state.durationMs.takeIf { it > 0 } ?: 1L
        val fraction = (state.positionMs.toFloat() / duration).coerceIn(0f, 1f)
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp)),
            color = VkBlue,
            trackColor = SurfaceDark2,
        )
    }
}

@Composable
private fun PlayerBarButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .padding(horizontal = 4.dp)
            .size(52.dp)
            .tvClickable(shape = RoundedCornerShape(26.dp), onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = TextPrimary,
            modifier = Modifier.size(28.dp),
        )
    }
}
