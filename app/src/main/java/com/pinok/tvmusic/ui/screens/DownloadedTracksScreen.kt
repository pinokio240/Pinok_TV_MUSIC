package com.pinok.tvmusic.ui.screens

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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.pinok.tvmusic.data.DownloadState
import com.pinok.tvmusic.data.DownloadStatus
import com.pinok.tvmusic.data.TrackDownloadManager
import com.pinok.tvmusic.data.model.VkTrack
import com.pinok.tvmusic.playback.PlaybackManager
import com.pinok.tvmusic.ui.FocusBridge
import com.pinok.tvmusic.ui.TvButton
import com.pinok.tvmusic.ui.components.ToTopButton
import com.pinok.tvmusic.ui.components.TvKeyboard
import com.pinok.tvmusic.ui.components.formatTime
import com.pinok.tvmusic.ui.theme.SurfaceDark
import com.pinok.tvmusic.ui.theme.SurfaceDark2
import com.pinok.tvmusic.ui.theme.TextPrimary
import com.pinok.tvmusic.ui.theme.TextSecondary
import com.pinok.tvmusic.ui.theme.VkBlue
import com.pinok.tvmusic.ui.tvClickable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * «Скачанные треки» — порт экрана PinoK_1 OfflineManagerScreen (вкладка аудио):
 *  - поиск по скачанным (SearchSortBar → поиск + сортировка);
 *  - сортировки как OfflineSortOption: дата / размер / название / исполнитель
 *    (повторное нажатие меняет направление);
 *  - строки с размером файла (formatBytes), запуск офлайн-воспроизведения
 *    из локального файла;
 *  - «Очистить всё» (подтверждение повторным нажатием).
 */
private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> "%.1f ГБ".format(bytes / 1024.0 / 1024.0 / 1024.0)
    bytes >= 1024L * 1024 -> "%.1f МБ".format(bytes / 1024.0 / 1024.0)
    bytes >= 1024L -> "%.0f КБ".format(bytes / 1024.0)
    else -> "$bytes Б"
}

private val SORT_LABELS_DESC = listOf(
    "Сначала новые",
    "Сначала большие",
    "По названию (А-Я)",
    "По исполнителю (А-Я)",
)
private val SORT_LABELS_ASC = listOf(
    "Сначала старые",
    "Сначала маленькие",
    "По названию (Я-А)",
    "По исполнителю (Я-А)",
)

@Composable
fun DownloadedTracksScreen(
    onPlay: (List<VkTrack>, Int) -> Unit,
    // Офлайн-режим с экрана входа: кнопка «Назад» к выбору способа входа.
    // В основном UI (через боковое меню) не передаётся — кнопки нет.
    onBack: (() -> Unit)? = null,
) {
    val downloads by TrackDownloadManager.downloads.collectAsStateWithLifecycle()
    val playerState by PlaybackManager.state.collectAsStateWithLifecycle()

    var query by remember { mutableStateOf("") }
    var keyboardOpen by remember { mutableStateOf(false) }
    var sortIdx by remember { mutableStateOf(0) }
    var sortAsc by remember { mutableStateOf(false) }
    var clearConfirm by remember { mutableStateOf(false) }

    val kbFr = remember { FocusRequester() }
    val firstFr = remember { FocusRequester() }
    val sortFr = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var firstRowFocused by remember { mutableStateOf(false) }

    val completed = downloads.values.filter { it.status == DownloadStatus.COMPLETED && it.filePath != null }
    val totalBytes = completed.sumOf { it.fileSize }

    val filtered = completed.filter {
        query.isBlank() ||
            it.title.contains(query, ignoreCase = true) ||
            it.artist.contains(query, ignoreCase = true)
    }
    val sorted: List<DownloadState> = when (sortIdx) {
        0 -> if (sortAsc) filtered.sortedBy { it.downloadedAt } else filtered.sortedByDescending { it.downloadedAt }
        1 -> if (sortAsc) filtered.sortedBy { it.fileSize } else filtered.sortedByDescending { it.fileSize }
        2 -> if (sortAsc) filtered.sortedBy { it.title.lowercase() } else filtered.sortedByDescending { it.title.lowercase() }
        else -> if (sortAsc) filtered.sortedBy { it.artist.lowercase() } else filtered.sortedByDescending { it.artist.lowercase() }
    }
    val localTracks: List<VkTrack> = sorted.mapNotNull { TrackDownloadManager.toLocalTrack(it) }

    // Подтверждение «Очистить всё» сбрасывается через 3 сек.
    LaunchedEffect(clearConfirm) {
        if (clearConfirm) {
            delay(3000)
            clearConfirm = false
        }
    }

    // Фокус на первую строку списка (если есть), иначе на «Сортировка».
    LaunchedEffect(sorted.isNotEmpty(), keyboardOpen) {
        if (keyboardOpen) return@LaunchedEffect
        if (sorted.isNotEmpty() && !firstRowFocused) {
            repeat(20) {
                if (firstRowFocused) return@LaunchedEffect
                runCatching { firstFr.requestFocus() }
                delay(150)
            }
        }
    }

    DisposableEffect(sorted.isNotEmpty()) {
        FocusBridge.requestContentFocus = {
            if (sorted.isNotEmpty()) runCatching { firstFr.requestFocus() }
            else runCatching { sortFr.requestFocus() }
        }
        onDispose { FocusBridge.requestContentFocus = null }
    }

    // Закрыли клавиатуру — возвращаем фокус в список/на сортировку.
    LaunchedEffect(keyboardOpen) {
        if (!keyboardOpen) {
            delay(120)
            FocusBridge.requestContentFocus?.invoke()
        }
    }
    // Пока открыта клавиатура — фокус идёт на неё.
    DisposableEffect(keyboardOpen) {
        if (keyboardOpen) {
            FocusBridge.contentFocused = false
            FocusBridge.requestContentFocus = { runCatching { kbFr.requestFocus() } }
        }
        onDispose { }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                TvButton("Назад", onClick = onBack)
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(
                    "Скачанные треки",
                    color = TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "Всего: ${sorted.size} · ${formatBytes(totalBytes)}",
                    color = TextSecondary,
                    fontSize = 13.sp,
                )
            }
            if (completed.isNotEmpty() && !keyboardOpen) {
                TvButton(
                    if (clearConfirm) "Точно удалить всё?" else "Очистить всё",
                    onClick = {
                        if (clearConfirm) {
                            clearConfirm = false
                            TrackDownloadManager.clearAllDownloads()
                        } else {
                            clearConfirm = true
                        }
                    },
                )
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
                        query.ifBlank { "Поиск (${completed.size})" },
                        color = if (query.isBlank()) TextSecondary else TextPrimary,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(6.dp))
                TvButton("⌫", onClick = { if (query.isNotEmpty()) query = query.dropLast(1) })
                Spacer(Modifier.width(6.dp))
                TvButton("Готово", primary = true, onClick = { keyboardOpen = false })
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
            // Панель поиска и сортировки (аналог SearchSortBar в PinoK_1).
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .width(210.dp)
                        .height(34.dp)
                        .tvClickable(shape = RoundedCornerShape(10.dp), onClick = { keyboardOpen = true }),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        if (query.isBlank()) "Поиск (${completed.size})" else "Фильтр: $query",
                        color = if (query.isBlank()) TextSecondary else TextPrimary,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
                if (query.isNotBlank()) {
                    Spacer(Modifier.width(6.dp))
                    TvButton("Сбросить", onClick = { query = "" })
                }
                Spacer(Modifier.width(6.dp))
                TvButton(
                    "Сортировка: ${if (sortAsc) SORT_LABELS_ASC[sortIdx] else SORT_LABELS_DESC[sortIdx]}",
                    focusRequester = sortFr,
                    onClick = {
                        if (!sortAsc) {
                            sortAsc = true
                        } else {
                            sortAsc = false
                            sortIdx = (sortIdx + 1) % 4
                        }
                    },
                )
            }
            Spacer(Modifier.height(6.dp))

            when {
                completed.isEmpty() -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "Скачанных треков пока нет.\nНажмите «Скачать» на экране «Сейчас играет».",
                        color = TextSecondary,
                        fontSize = 16.sp,
                    )
                }
                sorted.isEmpty() -> Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("По вашему запросу ничего не найдено", color = TextSecondary, fontSize = 16.sp)
                }
                else -> Box(Modifier.fillMaxSize()) {
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        state = listState,
                        contentPadding = PaddingValues(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        itemsIndexed(localTracks, key = { _, t -> t.key }) { i, t ->
                            val sizeBytes = sorted.getOrNull(i)?.fileSize ?: 0L
                            val isCurrent = playerState.currentTrack?.key == t.key
                            DownloadedRow(
                                track = t,
                                sizeBytes = sizeBytes,
                                isCurrent = isCurrent,
                                isPlaying = playerState.isPlaying && isCurrent,
                                modifier = (if (i == 0) Modifier.focusRequester(firstFr) else Modifier)
                                    .onFocusChanged { s ->
                                        if (s.isFocused) {
                                            FocusBridge.contentFocused = true
                                            if (i == 0) firstRowFocused = true
                                        }
                                    },
                                onClick = { onPlay(localTracks, i) },
                                onDelete = { TrackDownloadManager.removeDownload(t.id) },
                            )
                        }
                    }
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
        }
    }
}

@Composable
private fun DownloadedRow(
    track: VkTrack,
    sizeBytes: Long,
    isCurrent: Boolean,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier
            .fillMaxWidth()
            .tvClickable(shape = RoundedCornerShape(10.dp), onClick = onClick)
            .background(
                if (isCurrent) VkBlue.copy(alpha = 0.18f) else SurfaceDark.copy(alpha = 0.85f),
                RoundedCornerShape(10.dp),
            )
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(44.dp)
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
                    Icons.Rounded.DownloadDone,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (isPlaying) "▶ ${track.displayTitle}" else track.displayTitle,
                color = if (isCurrent) VkBlue else TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${track.displayArtist} • ${formatBytes(sizeBytes)}",
                color = TextSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            formatTime(track.duration * 1000L),
            color = TextSecondary,
            fontSize = 13.sp,
        )
        Spacer(Modifier.width(10.dp))
        // Удаление выбранного трека (файл + запись в индексе).
        Box(
            Modifier
                .size(width = 46.dp, height = 46.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(SurfaceDark2)
                .tvClickable(shape = RoundedCornerShape(10.dp), onClick = onDelete),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.DeleteOutline,
                contentDescription = "Удалить трек",
                tint = TextPrimary,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
