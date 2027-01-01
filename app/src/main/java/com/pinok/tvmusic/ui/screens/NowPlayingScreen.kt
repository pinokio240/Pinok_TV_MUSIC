package com.pinok.tvmusic.ui.screens

import android.media.audiofx.AudioEffect
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.pinok.tvmusic.data.AppGraph
import com.pinok.tvmusic.data.DownloadState
import com.pinok.tvmusic.data.DownloadStatus
import com.pinok.tvmusic.data.TrackDownloadManager
import com.pinok.tvmusic.data.UiPrefs
import com.pinok.tvmusic.data.model.VkTrack
import com.pinok.tvmusic.playback.PlaybackManager
import com.pinok.tvmusic.playback.PlayerUiState
import com.pinok.tvmusic.ui.FocusBridge
import com.pinok.tvmusic.ui.TvButton
import com.pinok.tvmusic.ui.components.formatTime
import com.pinok.tvmusic.ui.isActivationKey
import com.pinok.tvmusic.ui.theme.Accent
import com.pinok.tvmusic.ui.theme.BgDark
import com.pinok.tvmusic.ui.theme.Danger
import com.pinok.tvmusic.ui.theme.SurfaceDark2
import com.pinok.tvmusic.ui.theme.TextPrimary
import com.pinok.tvmusic.ui.theme.TextSecondary
import com.pinok.tvmusic.ui.theme.VkBlue
import com.pinok.tvmusic.ui.tvClickable
import kotlin.math.PI
import kotlin.math.sin

private fun speedLabel(speed: Float): String = "%.2fx".format(speed)

private fun repeatLabel(mode: Int): String = when (mode) {
    PlayerUiState.REPEAT_MODE_ONE -> "Повтор: один"
    PlayerUiState.REPEAT_MODE_ALL -> "Повтор: все"
    PlayerUiState.REPEAT_MODE_TWO -> "Повтор: 2 раза"
    else -> "Повтор: выкл"
}

private fun downloadLabel(dl: DownloadState?): String = when (dl?.status) {
    DownloadStatus.QUEUED -> "Скачивание: в очереди"
    DownloadStatus.DOWNLOADING -> "Скачивание ${dl.progress}%"
    DownloadStatus.COMPLETED -> "Скачано ✓"
    DownloadStatus.FAILED -> "Повторить скачивание"
    DownloadStatus.REMOVING -> "Удаление…"
    null -> "Скачать"
}

/**
 * Экран плеера в стилистике PixelMusic-TV (тёмный «ambient»-фон из размытой
 * обложки с затемняющим градиентом, две колонки: крупная обложка + бейджи,
 * справа — название/исполнитель, волнообразный прогресс, круглые кнопки
 * транспорта, громкость, вкладки «Текст песни» / «Очередь» и карточка контента).
 */
@Composable
fun NowPlayingScreen(onClose: () -> Unit) {
    val st by PlaybackManager.state.collectAsStateWithLifecycle()
    val downloads by TrackDownloadManager.downloads.collectAsStateWithLifecycle()
    val track = st.currentTrack
    val playFr = remember { FocusRequester() }

    var showQueueTab by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var lyricsText by remember { mutableStateOf<String?>(null) }
    var lyricsLoading by remember { mutableStateOf(false) }

    // Загружаем текст текущей песни для вкладки «Текст песни»:
    // VK audio.getLyrics (по lyrics_id / через audio.getById) → LyricsFetcher (lyrics.ovh / Genius).
    LaunchedEffect(track?.key) {
        lyricsText = null
        lyricsLoading = false
        if (track != null) {
            lyricsLoading = true
            lyricsText = runCatching { AppGraph.repository.lyricsFor(track) }.getOrNull()
            lyricsLoading = false
        }
    }

    LaunchedEffect(track?.key) {
        repeat(20) {
            if (track != null) runCatching { playFr.requestFocus() }
            kotlinx.coroutines.delay(120)
        }
    }

    if (track == null) {
        Box(Modifier.fillMaxSize().background(BgDark), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Ничего не играет", color = TextSecondary, fontSize = 22.sp)
                Spacer(Modifier.height(14.dp))
                TvButton("Назад", onClick = onClose)
            }
        }
        return
    }

    if (showLyrics) {
        LyricsPane(
            track = track,
            initialText = lyricsText,
            onClose = { showLyrics = false },
        )
        return
    }

    val durationMs = if (st.durationMs > 0) st.durationMs else track.duration * 1000L
    val fraction = if (durationMs > 0) {
        (st.positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
    } else 0f
    val dl = downloads[track.id]

    val ambientBg = remember { UiPrefs.ambientBackground }
    Box(Modifier.fillMaxSize().background(BgDark)) {
        // ─── Фон: размытая обложка + затемняющий градиент (PixelMusic-TV) ───
        if (ambientBg && !track.albumThumb.isNullOrBlank()) {
            AsyncImage(
                model = track.albumThumb,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(38.dp),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(
                        BgDark.copy(alpha = 0.86f),
                        BgDark.copy(alpha = 0.94f),
                        BgDark,
                    ),
                ),
            ),
        )

        Row(
            Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // ─── Левая колонка: крупная обложка и бейджи ────────────────
            Column(
                Modifier.weight(0.42f).fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier
                        .size(188.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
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
                            modifier = Modifier.size(84.dp),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Badge("VK")
                    Badge(formatTime(durationMs))
                    when (dl?.status) {
                        DownloadStatus.QUEUED -> Badge("В очереди")
                        DownloadStatus.DOWNLOADING -> Badge("Скачивание ${dl.progress}%")
                        DownloadStatus.COMPLETED -> Badge("Скачано")
                        DownloadStatus.FAILED -> Badge("Ошибка загрузки")
                        else -> Unit
                    }
                }
            }

            // ─── Правая колонка: трек, прогресс, управление, вкладки ────
            Column(
                Modifier
                    .weight(0.58f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    track.displayTitle,
                    color = TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    track.displayArtist,
                    color = TextSecondary,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))

                // Волнообразный прогресс (фокус: ←/→ — ±10 с, OK — пауза/играть, тап — перемотка).
                ProgressBlock(
                    progress = fraction,
                    positionMs = st.positionMs,
                    durationMs = durationMs,
                    isPlaying = st.isPlaying,
                    hasFocusable = true,
                    onSeekFraction = { f ->
                        if (durationMs > 0) PlaybackManager.seekTo((f * durationMs).toLong())
                    },
                    onSeekBy = { delta -> PlaybackManager.seekBy(delta) },
                    onToggle = { PlaybackManager.togglePlayPause() },
                )

                Spacer(Modifier.height(6.dp))

                // Ряд круглых кнопок транспорта.
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoundIconButton(
                        icon = Icons.Rounded.Shuffle,
                        contentDescription = if (st.shuffle) "Перемешать: вкл" else "Перемешать: выкл",
                        active = st.shuffle,
                        onClick = { PlaybackManager.setShuffle(!st.shuffle) },
                    )
                    RoundIconButton(
                        icon = Icons.Rounded.SkipPrevious,
                        contentDescription = "Предыдущий",
                        onClick = { PlaybackManager.previous() },
                    )
                    RoundIconButton(
                        icon = if (st.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (st.isPlaying) "Пауза" else "Играть",
                        size = 56.dp,
                        iconSize = 28.dp,
                        shape = RoundedCornerShape(20.dp),
                        primaryFocus = true,
                        focusRequester = playFr,
                        onClick = { PlaybackManager.togglePlayPause() },
                    )
                    RoundIconButton(
                        icon = Icons.Rounded.SkipNext,
                        contentDescription = "Следующий",
                        onClick = { PlaybackManager.next() },
                    )
                    RoundIconButton(
                        icon = if (st.repeatMode == PlayerUiState.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        contentDescription = repeatLabel(st.repeatMode),
                        active = st.repeatMode != PlayerUiState.REPEAT_MODE_OFF,
                        onClick = { PlaybackManager.cycleRepeatMode() },
                    )
                    val dlIcon = when (dl?.status) {
                        DownloadStatus.COMPLETED -> Icons.Rounded.DownloadDone
                        DownloadStatus.FAILED -> Icons.Rounded.Refresh
                        else -> Icons.Rounded.Download
                    }
                    RoundIconButton(
                        icon = dlIcon,
                        contentDescription = downloadLabel(dl),
                        active = dl?.status == DownloadStatus.COMPLETED ||
                            dl?.status == DownloadStatus.DOWNLOADING ||
                            dl?.status == DownloadStatus.QUEUED,
                        onClick = {
                            when (dl?.status) {
                                DownloadStatus.COMPLETED -> TrackDownloadManager.removeDownload(track.id)
                                DownloadStatus.FAILED, null -> TrackDownloadManager.enqueueDownload(track)
                                else -> Unit
                            }
                        },
                    )
                }

                Spacer(Modifier.height(6.dp))

                // Громкость и утилиты.
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoundIconButton(
                        icon = Icons.Rounded.VolumeDown,
                        contentDescription = "Тише",
                        size = 34.dp,
                        iconSize = 18.dp,
                        onClick = { PlaybackManager.adjustVolume(-0.1f) },
                    )
                    Spacer(Modifier.width(6.dp))
                    LinearProgressIndicator(
                        progress = { st.volume.coerceIn(0f, 1f) },
                        modifier = Modifier.width(96.dp).height(6.dp).clip(CircleShape),
                        color = Accent,
                        trackColor = SurfaceDark2,
                    )
                    Text(
                        "${(st.volume * 100).toInt()}%",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp).width(34.dp),
                    )
                    RoundIconButton(
                        icon = Icons.Rounded.VolumeUp,
                        contentDescription = "Громче",
                        size = 34.dp,
                        iconSize = 18.dp,
                        onClick = { PlaybackManager.adjustVolume(+0.1f) },
                    )
                    Spacer(Modifier.weight(1f))
                    SmallPill("Скорость ${speedLabel(st.speed)}", active = st.speed != 1.0f) {
                        PlaybackManager.cycleSpeed()
                    }
                    Spacer(Modifier.width(6.dp))
                    RoundIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "Закрыть плеер",
                        size = 34.dp,
                        iconSize = 18.dp,
                        onClick = onClose,
                    )
                }

                Spacer(Modifier.height(6.dp))

                // Вкладки: «Текст песни» / «Очередь (N)».
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlayerTabChip("Текст песни", selected = !showQueueTab) { showQueueTab = false }
                    PlayerTabChip("Очередь (${st.queue.size})", selected = showQueueTab) { showQueueTab = true }
                    if (!showQueueTab && !lyricsLoading && !lyricsText.isNullOrBlank()) {
                        Spacer(Modifier.weight(1f))
                        SmallPill("Во весь экран") { showLyrics = true }
                    }
                }
                Spacer(Modifier.height(4.dp))

                // Карточка контента вкладки (surfaceVariant 0.35, radius 14).
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(92.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SurfaceDark2.copy(alpha = 0.42f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    if (showQueueTab) {
                        QueueListEmbedded(st) { idx ->
                            PlaybackManager.seekToQueueIndex(idx)
                        }
                    } else {
                        LyricsEmbedded(
                            text = lyricsText,
                            loading = lyricsLoading,
                        )
                    }
                }
            }
        }
    }
}

// ══════════════════════════════════════════════════════════════════════
//  Компоненты в стилистике PixelMusic-TV
// ══════════════════════════════════════════════════════════════════════

@Composable
private fun Badge(text: String) {
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(SurfaceDark2.copy(alpha = 0.6f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(text, color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

/** Волнообразный прогресс-бар: бегущая волна у активной части, круглая ручка. */
@Composable
private fun WavyProgressBar(
    progress: Float,
    activeColor: Color,
    inactiveColor: Color,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "wavy")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing)),
        label = "wavyPhase",
    )
    Canvas(modifier) {
        val strokeW = 5.dp.toPx()
        val amplitude = if (isPlaying) 3.2.dp.toPx() else 0f
        val pad = strokeW / 2f + 1f
        val startX = pad
        val endX = size.width - pad
        val usable = (endX - startX).coerceAtLeast(1f)
        val y = size.height / 2f
        val p = progress.coerceIn(0f, 1f)
        val thumbX = startX + usable * p
        val wavelength = 26.dp.toPx()

        // Неактивная дорожка.
        drawLine(
            color = inactiveColor,
            start = androidx.compose.ui.geometry.Offset((thumbX + 12.dp.toPx()).coerceAtMost(endX), y),
            end = androidx.compose.ui.geometry.Offset(endX, y),
            strokeWidth = strokeW,
            cap = StrokeCap.Round,
        )
        drawCircle(inactiveColor, radius = 2.dp.toPx(), center = androidx.compose.ui.geometry.Offset(endX, y))

        // Активная волнистая часть.
        if (thumbX > startX) {
            val path = Path()
            path.moveTo(startX, y)
            val phasePx = phase * wavelength
            var x = startX
            val step = 1.5f
            while (x <= thumbX) {
                val angle = ((x - startX + phasePx) / wavelength) * (2f * PI.toFloat())
                path.lineTo(x, y + sin(angle).toFloat() * amplitude)
                x += step
            }
            drawPath(
                path,
                color = activeColor,
                style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawCircle(activeColor, radius = 8.dp.toPx(), center = androidx.compose.ui.geometry.Offset(thumbX, y))
        }
    }
}

/** Блок прогресса: фокусируемый, ←/→ — ±10 с, OK — пауза/играть, тап — перемотка. */
@Composable
private fun ProgressBlock(
    progress: Float,
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    hasFocusable: Boolean,
    onSeekFraction: (Float) -> Unit,
    onSeekBy: (Long) -> Unit,
    onToggle: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown) {
                    when (e.key) {
                        Key.DirectionLeft -> {
                            onSeekBy(-10_000L)
                            true
                        }
                        Key.DirectionRight -> {
                            onSeekBy(10_000L)
                            true
                        }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                            onToggle()
                            true
                        }
                        else -> false
                    }
                } else false
            }
            .then(if (hasFocusable) Modifier.focusable() else Modifier)
            .background(
                if (focused) VkBlue.copy(alpha = 0.14f) else Color.Transparent,
                RoundedCornerShape(10.dp),
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        WavyProgressBar(
            progress = progress,
            activeColor = if (focused) Accent else VkBlue,
            inactiveColor = SurfaceDark2.copy(alpha = 0.8f),
            isPlaying = isPlaying,
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp)
                .pointerInput(durationMs) {
                    detectTapGestures { pos ->
                        if (size.width > 0) {
                            onSeekFraction((pos.x / size.width).coerceIn(0f, 1f))
                        }
                    }
                },
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                formatTime(positionMs),
                color = if (focused) Accent else TextSecondary,
                fontSize = 12.sp,
                fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal,
            )
            if (focused) {
                Text("← → ±10 с", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Text(formatTime(durationMs), color = TextSecondary, fontSize = 12.sp)
        }
    }
}

/** Круглая кнопка-иконка в стиле PixelMusic-TV (фокус — синяя заливка + рамка + масштаб). */
@Composable
private fun RoundIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
    iconSize: Dp = 21.dp,
    shape: Shape = CircleShape,
    active: Boolean = false,
    primaryFocus: Boolean = false,
    focusRequester: FocusRequester? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.12f else 1f, label = "iconBtnScale")
    val bg by animateColorAsState(
        when {
            focused -> VkBlue
            primaryFocus -> VkBlue.copy(alpha = 0.9f)
            active -> VkBlue.copy(alpha = 0.28f)
            else -> SurfaceDark2.copy(alpha = 0.55f)
        },
        label = "iconBtnBg",
    )
    val tint by animateColorAsState(
        when {
            focused || primaryFocus -> Color.White
            active -> Accent
            else -> TextPrimary
        },
        label = "iconBtnTint",
    )
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { focused = it.isFocused }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .border(
                width = if (focused) 2.5.dp else 0.dp,
                color = if (focused) Accent else Color.Transparent,
                shape = shape,
            )
            .clip(shape)
            .background(bg)
            .onPreviewKeyEvent { e ->
                if (isActivationKey(e.key)) {
                    if (e.type == KeyEventType.KeyUp) onClick()
                    true
                } else false
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** Вкладка «Текст песни» / «Очередь» (как в PixelMusic-TV). */
@Composable
private fun PlayerTabChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    val bg = when {
        focused -> VkBlue
        selected -> VkBlue.copy(alpha = 0.18f)
        else -> SurfaceDark2.copy(alpha = 0.45f)
    }
    val fg = when {
        focused -> Color.White
        selected -> Accent
        else -> TextSecondary
    }
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(bg, shape)
            .onPreviewKeyEvent { e ->
                if (isActivationKey(e.key)) {
                    if (e.type == KeyEventType.KeyUp) onClick()
                    true
                } else false
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text,
            color = fg,
            fontSize = 13.sp,
            fontWeight = if (selected || focused) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

/** Маленькая фокусируемая «пилюля» (скорость, «Во весь экран»). */
@Composable
private fun SmallPill(
    text: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    val bg = when {
        focused -> VkBlue
        active -> VkBlue.copy(alpha = 0.28f)
        else -> SurfaceDark2.copy(alpha = 0.45f)
    }
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(bg, shape)
            .onPreviewKeyEvent { e ->
                if (isActivationKey(e.key)) {
                    if (e.type == KeyEventType.KeyUp) onClick()
                    true
                } else false
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            text,
            color = if (focused) Color.White else if (active) Accent else TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Очередь внутри вкладки (LazyColumn, текущий трек выделен). */
@Composable
private fun QueueListEmbedded(
    state: PlayerUiState,
    onPick: (Int) -> Unit,
) {
    if (state.queue.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Очередь пуста", color = TextSecondary, fontSize = 14.sp)
        }
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = 2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(state.queue, key = { i, t -> "${i}_${t.key}" }) { i, t ->
            val current = i == state.index
            Row(
                Modifier
                    .fillMaxWidth()
                    .tvClickable(shape = RoundedCornerShape(6.dp), onClick = { onPick(i) })
                    .background(
                        if (current) VkBlue.copy(alpha = 0.18f) else Color.Transparent,
                        RoundedCornerShape(6.dp),
                    )
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (current) "▶" else "${i + 1}",
                    color = if (current) Accent else TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(26.dp),
                )
                Text(
                    t.displayTitle,
                    color = if (current) Accent else TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(formatTime(t.duration * 1000L), color = TextSecondary, fontSize = 11.sp)
            }
        }
    }
}

/** Текст песни внутри вкладки плеера (как в PixelMusic-TV: карточка с текстом). */
@Composable
private fun LyricsEmbedded(
    text: String?,
    loading: Boolean,
) {
    when {
        loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Загружаем текст…", color = TextSecondary, fontSize = 13.sp)
        }
        text.isNullOrBlank() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Текст песни не найден", color = TextSecondary, fontSize = 13.sp)
        }
        else -> Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val lines = text.lines().filter { it.isNotBlank() }
            lines.take(4).forEachIndexed { i, line ->
                Text(
                    line,
                    color = if (i == 0) Accent else TextSecondary,
                    fontSize = if (i == 0) 14.sp else 13.sp,
                    fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Полноэкранный текст песни (открывается кнопкой «Во весь экран»). */
@Composable
private fun LyricsPane(track: VkTrack, initialText: String?, onClose: () -> Unit) {
    val backFr = remember { FocusRequester() }
    var loading by remember { mutableStateOf(initialText.isNullOrBlank()) }
    var text by remember { mutableStateOf(initialText) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(track.key) {
        if (!initialText.isNullOrBlank()) return@LaunchedEffect
        loading = true
        error = null
        runCatching { AppGraph.repository.lyricsFor(track) }
            .onSuccess {
                text = it
                loading = false
            }
            .onFailure {
                error = it.message ?: "Не удалось загрузить текст"
                loading = false
            }
    }
    LaunchedEffect(Unit) { runCatching { backFr.requestFocus() } }
    DisposableEffect(Unit) {
        FocusBridge.requestContentFocus = { runCatching { backFr.requestFocus() } }
        onDispose { FocusBridge.requestContentFocus = null }
    }

    Column(Modifier.fillMaxSize().background(BgDark).padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RoundIconButton(
                icon = Icons.Rounded.ArrowBack,
                contentDescription = "Назад",
                size = 44.dp,
                iconSize = 22.dp,
                focusRequester = backFr,
                onClick = onClose,
            )
            Spacer(Modifier.width(14.dp))
            Text("Текст песни", color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(14.dp))
        when {
            loading -> Text("Загружаем текст…", color = TextSecondary, fontSize = 18.sp)
            error != null -> Text(error!!, color = Danger, fontSize = 18.sp)
            text.isNullOrBlank() -> Text("Текст песни не найден", color = TextSecondary, fontSize = 18.sp)
            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Text(text!!, color = TextPrimary, fontSize = 20.sp, lineHeight = 30.sp)
            }
        }
    }
}
