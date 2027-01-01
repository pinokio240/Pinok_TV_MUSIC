package com.pinok.tvmusic.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.pinok.tvmusic.data.AppGraph
import com.pinok.tvmusic.data.model.VkPlaylist
import com.pinok.tvmusic.ui.components.EmptyBox
import com.pinok.tvmusic.ui.components.ErrorBox
import com.pinok.tvmusic.ui.components.LoadingBox
import com.pinok.tvmusic.ui.components.ToTopButton
import com.pinok.tvmusic.ui.theme.SurfaceDark2
import com.pinok.tvmusic.ui.theme.TextPrimary
import com.pinok.tvmusic.ui.theme.TextSecondary
import com.pinok.tvmusic.ui.tvClickable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun PlaylistsScreen(onOpen: (VkPlaylist) -> Unit) {
    var playlists by remember { mutableStateOf<List<VkPlaylist>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }

    // Пагинация как в PinoK_1 MusicPlaylistsScreen (#AUDIO-PAGING-ALL):
    // serverOffset += размер страницы, hasMore = страница непустая.
    var serverOffset by remember { mutableStateOf(0) }
    var hasMore by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()

    fun loadMore() {
        if (loadingMore || loading || !hasMore) return
        scope.launch {
            loadingMore = true
            try {
                val page = AppGraph.repository.playlists(50, serverOffset)
                serverOffset += page.size
                val fresh = page.filter { nv -> playlists.none { it.ownerId == nv.ownerId && it.id == nv.id } }
                playlists = (playlists + fresh).distinctBy { "${it.ownerId}_${it.id}" }
                hasMore = page.isNotEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // догрузка не удалась — повторим при следующем скролле
            } finally {
                loadingMore = false
            }
        }
    }

    LaunchedEffect(reloadKey) {
        loading = true
        error = null
        serverOffset = 0
        hasMore = false
        loadingMore = false
        runCatching { AppGraph.repository.playlists(50, 0) }
            .onSuccess {
                playlists = it
                serverOffset = it.size
                hasMore = it.isNotEmpty()
                loading = false
            }
            .onFailure {
                error = it.message ?: "Не удалось загрузить плейлисты"
                loading = false
            }
    }

    val firstFr = remember { FocusRequester() }
    var firstCardFocused by remember { mutableStateOf(false) }

    // Фокус на первую карточку после загрузки (с повторами — окно может быть
    // ещё не готово) + запрос фокуса извне при выходе из touch-mode.
    LaunchedEffect(playlists.isNotEmpty(), loading) {
        if (!loading && playlists.isNotEmpty() && !firstCardFocused) {
            repeat(20) {
                if (firstCardFocused) return@LaunchedEffect
                runCatching { firstFr.requestFocus() }
                kotlinx.coroutines.delay(150)
            }
        }
    }
    DisposableEffect(playlists.isNotEmpty()) {
        if (playlists.isNotEmpty()) {
            com.pinok.tvmusic.ui.FocusBridge.requestContentFocus = {
                runCatching { firstFr.requestFocus() }
            }
        }
        onDispose { com.pinok.tvmusic.ui.FocusBridge.requestContentFocus = null }
    }

    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Text(
            "Плейлисты",
            color = TextPrimary,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
        )
        Text("Ваши плейлисты VK", color = TextSecondary, fontSize = 15.sp)
        Spacer(Modifier.height(16.dp))
        when {
            loading -> LoadingBox("Загружаем плейлисты…")
            error != null -> ErrorBox(error!!) { reloadKey++ }
            playlists.isEmpty() -> EmptyBox("Плейлистов пока нет")
            else -> {
                val nearEnd by remember {
                    derivedStateOf {
                        val info = gridState.layoutInfo
                        val last = info.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf false
                        last >= info.totalItemsCount - 5
                    }
                }
                LaunchedEffect(nearEnd, playlists.size, hasMore, loadingMore) {
                    if (nearEnd && hasMore && !loadingMore) loadMore()
                }
                Box(Modifier.fillMaxSize()) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        contentPadding = PaddingValues(bottom = 12.dp),
                    ) {
                        itemsIndexed(
                            playlists,
                            key = { _, p -> "${p.ownerId}_${p.id}" },
                        ) { i, p ->
                            PlaylistCard(
                                playlist = p,
                                modifier = (if (i == 0) Modifier.focusRequester(firstFr) else Modifier)
                                    .onFocusChanged { s ->
                                        if (s.isFocused) {
                                            com.pinok.tvmusic.ui.FocusBridge.contentFocused = true
                                            if (i == 0) firstCardFocused = true
                                        }
                                    },
                                onClick = { onOpen(p) },
                            )
                        }
                        if (loadingMore) {
                            item(key = "__loading_more", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(4) }) {
                                Box(
                                    Modifier.fillMaxWidth().padding(vertical = 14.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("Загрузка…", color = TextSecondary, fontSize = 15.sp)
                                }
                            }
                        }
                    }
                    if (gridState.firstVisibleItemIndex > 0) {
                        ToTopButton(
                            onClick = {
                                scope.launch {
                                    gridState.animateScrollToItem(0)
                                    repeat(15) {
                                        runCatching { firstFr.requestFocus() }
                                        if (firstCardFocused) return@launch
                                        kotlinx.coroutines.delay(80)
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
private fun PlaylistCard(
    playlist: VkPlaylist,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .tvClickable(shape = RoundedCornerShape(16.dp), onClick = onClick)
            .padding(10.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(12.dp))
                .background(SurfaceDark2),
            contentAlignment = Alignment.Center,
        ) {
            if (!playlist.photo.isNullOrBlank()) {
                AsyncImage(
                    model = playlist.photo,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    Icons.Rounded.QueueMusic,
                    contentDescription = null,
                    tint = TextSecondary,
                    modifier = Modifier.size(56.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            playlist.title,
            color = TextPrimary,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text("${playlist.count} треков", color = TextSecondary, fontSize = 13.sp)
    }
}
