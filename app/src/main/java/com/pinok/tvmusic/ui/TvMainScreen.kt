package com.pinok.tvmusic.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import com.pinok.tvmusic.data.AppGraph
import com.pinok.tvmusic.data.UiPrefs
import com.pinok.tvmusic.data.VkSession
import com.pinok.tvmusic.data.model.VkPlaylist
import com.pinok.tvmusic.playback.PlaybackManager
import com.pinok.tvmusic.ui.components.PlayerBar
import com.pinok.tvmusic.ui.screens.*
import com.pinok.tvmusic.ui.theme.*

private enum class TvDestination(val label: String, val icon: ImageVector) {
    HOME("Главная", Icons.Rounded.Home),
    LIBRARY("Музыка", Icons.Rounded.LibraryMusic),
    DOWNLOADS("Скачанные", Icons.Rounded.Download),
    PLAYLISTS("Плейлисты", Icons.Rounded.QueueMusic),
    SEARCH("Поиск", Icons.Rounded.Search),
    EQUALIZER("Эквалайзер", Icons.Rounded.GraphicEq),
    SETTINGS("Настройки", Icons.Rounded.Settings),
}

private val RailWidth = 104.dp
private val PlayerBarHeight = 104.dp

@Composable
fun TvMainScreen(
    session: VkSession,
    onLogout: () -> Unit,
    onOpenQrLogin: () -> Unit = {},
) {
    var destination by remember { mutableStateOf(TvDestination.HOME) }
    var playlistDetail by remember { mutableStateOf<VkPlaylist?>(null) }
    var showPlayer by remember { mutableStateOf(false) }
    val railScroll = rememberScrollState()
    // Приветственный экран (онбординг) — при первом запуске после входа.
    var showWelcome by remember { mutableStateOf(session.authorized && !UiPrefs.welcomeDone) }
    val playerState by PlaybackManager.state.collectAsStateWithLifecycle()

    // Догружаем имя/аватар профиля VK, если ещё не сохранены.
    LaunchedEffect(session.userId, session.authorized) {
        if (session.authorized && session.userName.isBlank()) {
            runCatching { AppGraph.repository.profile() }.getOrNull()?.let { p ->
                AppGraph.store.updateProfile(p.displayName, p.photo)
            }
        }
    }

    if (showWelcome) {
        BackHandler { UiPrefs.welcomeDone = true; showWelcome = false }
        WelcomeScreen(onDone = {
            UiPrefs.welcomeDone = true
            showWelcome = false
        })
        return
    }

    // Кнопка «Назад» на пульте: плеер → плейлист → главная.
    BackHandler(enabled = showPlayer) { showPlayer = false }
    BackHandler(enabled = !showPlayer && playlistDetail != null) { playlistDetail = null }
    BackHandler(enabled = !showPlayer && playlistDetail == null && destination != TvDestination.HOME) {
        destination = TvDestination.HOME
    }

    // После смены раздела (в т.ч. выбранного мышью/тапом, когда окно в
    // touch-mode) первый D-pad-ключ Android отдаёт сайдбару — переводим фокус
    // в контент/клавиатуру текущего экрана.
    LaunchedEffect(destination, playlistDetail) {
        FocusBridge.contentFocused = false
    }
    val navFocusModifier = Modifier.onFocusChanged { s ->
        if (s.isFocused && !FocusBridge.contentFocused) {
            // Стартовый фокус один раз уводим в контент, дальше рейл должен быть
            // доступен с пульта без «отскока» обратно.
            FocusBridge.contentFocused = true
            FocusBridge.requestContentFocus?.invoke()
        }
    }

    // На экране поиска прячем мини-плеер — клавиатуре нужна вся высота.
    val isSearchScreen = destination == TvDestination.SEARCH &&
        playlistDetail == null && !showPlayer

    Box(Modifier.fillMaxSize().background(BgDark)) {
        // 1) Контент — ПЕРВЫМ в композиции: стартовый фокус (в т.ч. при выходе
        //    из touch-mode после мыши) попадает в контент, а не в сайдбар.
        Box(
            Modifier
                .fillMaxSize()
                .padding(
                    // Боковое меню остаётся видимым на всех экранах, включая плеер.
                    start = RailWidth,
                    bottom = if (showPlayer || isSearchScreen) 0.dp else PlayerBarHeight,
                ),
        ) {
            when {
                showPlayer -> NowPlayingScreen(onClose = { showPlayer = false })
                playlistDetail != null -> PlaylistDetailScreen(
                    playlist = playlistDetail!!,
                    onBack = { playlistDetail = null },
                )
                destination == TvDestination.HOME -> HomeScreen(
                    onOpenLibrary = { destination = TvDestination.LIBRARY },
                    onOpenDownloads = { destination = TvDestination.DOWNLOADS },
                    authorized = session.authorized,
                    onOpenLogin = onOpenQrLogin,
                )
                destination == TvDestination.LIBRARY -> MyMusicScreen(
                    onPlay = { list, idx -> PlaybackManager.playQueue(list, idx, fromMyMusic = true) },
                )
                destination == TvDestination.DOWNLOADS -> DownloadedTracksScreen(
                    onPlay = { list, idx -> PlaybackManager.playQueue(list, idx) },
                )
                destination == TvDestination.PLAYLISTS -> PlaylistsScreen(
                    onOpen = { playlistDetail = it },
                )
                destination == TvDestination.SEARCH -> SearchScreen(
                    onPlay = { list, idx -> PlaybackManager.playQueue(list, idx) },
                )
                destination == TvDestination.EQUALIZER -> EqualizerScreen()
                else -> SettingsScreen(
                    session = session,
                    onLogout = {
                        PlaybackManager.stopAndClear()
                        onLogout()
                    },
                    onOpenEqualizer = {
                        destination = TvDestination.EQUALIZER
                        playlistDetail = null
                        showPlayer = false
                    },
                    onOpenWelcome = { showWelcome = true },
                    onOpenQrLogin = onOpenQrLogin,
                )
            }
        }

        // 2) Боковая панель-рейл в стилистике PixelMusic-TV — видна и на плеере.
        //    Крупные плитки, а список прокручивается автоматически, чтобы
        //    плитка с фокусом всегда оказывалась в видимой области.
        run {
            Column(
                Modifier
                    .align(Alignment.TopStart)
                    .width(RailWidth)
                    .fillMaxHeight()
                    .background(SurfaceDark.copy(alpha = 0.78f))
                    // Мини-плеер (внизу) занимает нижнюю зону — рейл не должен
                    // прятаться под ним; на экране плеера и поиска её нет.
                    .padding(bottom = if (isSearchScreen || showPlayer) 0.dp else PlayerBarHeight),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.padding(top = 8.dp, bottom = 4.dp).size(30.dp).clip(CircleShape).background(VkBlue),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.MusicNote, null, tint = Color.White, modifier = Modifier.size(17.dp))
                }
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(railScroll)
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    RailItem(
                        label = TvDestination.HOME.label,
                        icon = TvDestination.HOME.icon,
                        selected = destination == TvDestination.HOME && playlistDetail == null && !showPlayer,
                        modifier = navFocusModifier,
                    ) {
                        destination = TvDestination.HOME
                        playlistDetail = null
                        showPlayer = false
                    }
                    RailItem(
                        label = TvDestination.LIBRARY.label,
                        icon = TvDestination.LIBRARY.icon,
                        selected = destination == TvDestination.LIBRARY && playlistDetail == null && !showPlayer,
                        modifier = navFocusModifier,
                    ) {
                        destination = TvDestination.LIBRARY
                        playlistDetail = null
                        showPlayer = false
                    }
                    RailItem(
                        label = TvDestination.PLAYLISTS.label,
                        icon = TvDestination.PLAYLISTS.icon,
                        selected = destination == TvDestination.PLAYLISTS && playlistDetail == null && !showPlayer,
                        modifier = navFocusModifier,
                    ) {
                        destination = TvDestination.PLAYLISTS
                        playlistDetail = null
                        showPlayer = false
                    }
                    RailItem(
                        label = TvDestination.DOWNLOADS.label,
                        icon = TvDestination.DOWNLOADS.icon,
                        selected = destination == TvDestination.DOWNLOADS && playlistDetail == null && !showPlayer,
                        modifier = navFocusModifier,
                    ) {
                        destination = TvDestination.DOWNLOADS
                        playlistDetail = null
                        showPlayer = false
                    }
                    RailItem(
                        label = TvDestination.SEARCH.label,
                        icon = TvDestination.SEARCH.icon,
                        selected = destination == TvDestination.SEARCH && !showPlayer,
                        modifier = navFocusModifier,
                    ) {
                        destination = TvDestination.SEARCH
                        playlistDetail = null
                        showPlayer = false
                    }
                    RailItem(
                        label = "Плеер",
                        icon = Icons.Rounded.PlayCircle,
                        selected = showPlayer,
                        modifier = navFocusModifier,
                    ) {
                        showPlayer = true
                    }
                    RailItem(
                        label = TvDestination.EQUALIZER.label,
                        icon = TvDestination.EQUALIZER.icon,
                        selected = destination == TvDestination.EQUALIZER && !showPlayer,
                        modifier = navFocusModifier,
                    ) {
                        destination = TvDestination.EQUALIZER
                        playlistDetail = null
                        showPlayer = false
                    }
                    RailItem(
                        label = TvDestination.SETTINGS.label,
                        icon = TvDestination.SETTINGS.icon,
                        selected = destination == TvDestination.SETTINGS && !showPlayer,
                        modifier = navFocusModifier,
                    ) {
                        destination = TvDestination.SETTINGS
                        playlistDetail = null
                        showPlayer = false
                    }
                }
            }
        }

        // 3) Мини-плеер внизу (скрыт на экране плеера и поиска).
        if (!showPlayer && !isSearchScreen) {
            PlayerBar(
                state = playerState,
                onToggle = { PlaybackManager.togglePlayPause() },
                onNext = { PlaybackManager.next() },
                onPrev = { PlaybackManager.previous() },
                onOpen = { if (playerState.currentTrack != null) showPlayer = true },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

/** Пункт бокового рейла в стилистике PixelMusic-TV: крупная плитка-иконка + подпись. */
@Composable
private fun RailItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    val scale by animateFloatAsState(if (focused) 1.04f else 1f, label = "railScale")
    val bring = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    // Автопрокрутка: как только плитка получает фокус (пульт/клавиатура),
    // рейл сам подкручивается так, чтобы она была видна целиком.
    LaunchedEffect(selected) {
        if (selected) runCatching { bring.bringIntoView() }
    }
    Column(
        modifier
            .fillMaxWidth()
            .scale(scale)
            .bringIntoViewRequester(bring)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) scope.launch { runCatching { bring.bringIntoView() } }
            }
            .tvClickable(shape = shape, onClick = onClick)
            .background(
                if (selected) VkBlue.copy(alpha = 0.35f) else if (focused) SurfaceDark2 else SurfaceDark2.copy(alpha = 0.55f),
                shape,
            )
            .padding(horizontal = 4.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (selected) VkBlue.copy(alpha = 0.65f) else SurfaceDark2,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) Color.White else if (focused) TextPrimary else TextSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.height(5.dp))
        Text(
            label,
            color = if (selected || focused) TextPrimary else TextSecondary,
            fontSize = 13.sp,
            lineHeight = 15.sp,
            fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
            textAlign = TextAlign.Center,
        )
    }
}
