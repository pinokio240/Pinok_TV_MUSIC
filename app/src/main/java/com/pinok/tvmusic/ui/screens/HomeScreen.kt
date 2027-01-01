package com.pinok.tvmusic.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pinok.tvmusic.data.AudioLibraryPager
import com.pinok.tvmusic.playback.PlaybackManager
import com.pinok.tvmusic.ui.FocusBridge
import com.pinok.tvmusic.ui.theme.*
import com.pinok.tvmusic.ui.tvClickable
import kotlin.random.Random

/** Экран «Главная» в стилистике PixelMusic-TV: плитки быстрых действий + hero-карточка. */
@Composable
fun HomeScreen(
    onOpenLibrary: () -> Unit,
    onOpenDownloads: () -> Unit,
    authorized: Boolean = true,
    onOpenLogin: () -> Unit = {},
) {
    val pager = remember { AudioLibraryPager.get() }
    val st by pager.state.collectAsStateWithLifecycle()
    val firstFr = remember { FocusRequester() }

    // Без авторизации пейджер не стартует; запускаем его, как только появился токен.
    LaunchedEffect(authorized) { if (authorized) pager.ensureStarted() }
    LaunchedEffect(Unit) {
        repeat(20) {
            runCatching { firstFr.requestFocus() }
            kotlinx.coroutines.delay(120)
        }
    }
    DisposableEffect(Unit) {
        FocusBridge.requestContentFocus = { runCatching { firstFr.requestFocus() } }
        onDispose { FocusBridge.requestContentFocus = null }
    }

    val tracks = st.tracks
    fun playFrom(index: Int, shuffleQueue: Boolean = false) {
        if (tracks.isEmpty()) return
        if (shuffleQueue) PlaybackManager.setShuffle(true)
        PlaybackManager.playQueue(tracks, index, fromMyMusic = true)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 14.dp)) {
        Text("Главная", color = TextPrimary, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HomeActionTile(
                Icons.Rounded.LibraryMusic, "Моя музыка", "Вся фонотека VK",
                Modifier.weight(1f).focusRequester(firstFr),
            ) { if (authorized) onOpenLibrary() else onOpenLogin() }
            HomeActionTile(Icons.Rounded.Shuffle, "Перемешать всё", "Случайный порядок", Modifier.weight(1f)) {
                if (!authorized) onOpenLogin()
                else if (tracks.isNotEmpty()) playFrom(Random.nextInt(tracks.size), shuffleQueue = true)
            }
            HomeActionTile(Icons.Rounded.PlayArrow, "Случайный трек", "Один из фонотеки", Modifier.weight(1f)) {
                if (!authorized) onOpenLogin()
                else if (tracks.isNotEmpty()) playFrom(Random.nextInt(tracks.size))
            }
            HomeActionTile(Icons.Rounded.Download, "Скачанные треки", "Офлайн-плеер", Modifier.weight(1f)) {
                onOpenDownloads()
            }
        }
        Spacer(Modifier.height(14.dp))
        // Hero-карточка (как «Дневной микс» в PixelMusic-TV): в гостевом режиме
        // это приглашение войти в аккаунт VK.
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.horizontalGradient(
                        listOf(Color(0xFF2B3A7A), Color(0xFF4E3F8C), Color(0xFF7A4A72)),
                    ),
                )
                .tvClickable(shape = RoundedCornerShape(22.dp)) {
                    if (authorized) playFrom(0) else onOpenLogin()
                }
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).background(Color.White.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (authorized) Icons.Rounded.MusicNote else Icons.Rounded.Login,
                    null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                if (authorized) {
                    Text("Моя музыка", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Персональная подборка VK · ${if (st.total > 0) st.total else tracks.size} треков",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Text("Войдите в аккаунт VK", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Фонотека, плейлисты и поиск откроются после входа",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            HomeListenButton(if (authorized) "Слушать" else "Войти") {
                if (authorized) playFrom(0) else onOpenLogin()
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            when {
                !authorized -> "Гостевой режим · скачанные треки, плеер и настройки доступны без входа"
                st.initialLoading && tracks.isEmpty() -> "Загружаем вашу музыку…"
                st.error != null && tracks.isEmpty() -> st.error ?: ""
                tracks.isEmpty() -> "Нажмите «Моя музыка», чтобы загрузить фонотеку"
                else -> "Загружено треков: ${tracks.size}" + if (st.total > 0) " из ${st.total}" else ""
            },
            color = TextSecondary,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun HomeActionTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.04f else 1f, label = "tileScale")
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier
            .padding(vertical = 2.dp)
            .scale(scale)
            .onFocusChanged { focused = it.isFocused }
            .tvClickable(shape = shape, onClick = onClick)
            .background(if (focused) SurfaceDark2 else SurfaceDark, shape)
            .border(if (focused) 2.dp else 0.dp, if (focused) VkBlue else Color.Transparent, shape)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (focused) Accent else TextSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = TextSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun HomeListenButton(text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier
            .clip(shape)
            .background(Color.White.copy(alpha = 0.2f))
            .tvClickable(shape = shape, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}
