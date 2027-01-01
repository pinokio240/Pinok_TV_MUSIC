package com.pinok.tvmusic.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pinok.tvmusic.data.AppGraph
import com.pinok.tvmusic.data.model.VkPlaylist
import com.pinok.tvmusic.data.model.VkTrack
import com.pinok.tvmusic.playback.PlaybackManager
import com.pinok.tvmusic.ui.TvButton
import com.pinok.tvmusic.ui.components.ErrorBox
import com.pinok.tvmusic.ui.components.LoadingBox
import com.pinok.tvmusic.ui.components.TrackListPane
import com.pinok.tvmusic.ui.theme.TextPrimary
import com.pinok.tvmusic.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@Composable
fun PlaylistDetailScreen(playlist: VkPlaylist, onBack: () -> Unit) {
    var tracks by remember(playlist.ownerId, playlist.id) { mutableStateOf<List<VkTrack>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var serverOffset by remember { mutableStateOf(0) }
    var hasMore by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(reloadKey) {
        loading = true
        error = null
        serverOffset = 0
        hasMore = false
        loadingMore = false
        runCatching { AppGraph.repository.playlistTracks(playlist, 50, 0) }
            .onSuccess {
                tracks = it.distinctBy { t -> t.key }
                serverOffset = it.size
                hasMore = it.isNotEmpty()
                loading = false
            }
            .onFailure {
                error = it.message ?: "Не удалось загрузить плейлист"
                loading = false
            }
    }

    fun loadMore() {
        if (loadingMore || loading || !hasMore) return
        scope.launch {
            loadingMore = true
            try {
                val page = AppGraph.repository.playlistTracks(playlist, 50, serverOffset)
                serverOffset += page.size
                tracks = (tracks + page).distinctBy { it.key }
                hasMore = page.isNotEmpty()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
            } finally {
                loadingMore = false
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TvButton(text = "← Назад", onClick = onBack)
            Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    playlist.title,
                    color = TextPrimary,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text("${playlist.count} треков", color = TextSecondary, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(16.dp))
        when {
            loading -> LoadingBox("Загружаем плейлист…")
            error != null -> ErrorBox(error!!) { reloadKey++ }
            else -> TrackListPane(
                tracks = tracks,
                onPlay = { list, idx -> PlaybackManager.playQueue(list, idx) },
                modifier = Modifier.fillMaxSize(),
                emptyText = "В плейлисте нет треков",
                loadingMore = loadingMore,
                hasMore = hasMore,
                onLoadMore = { loadMore() },
                endText = if (!loading && !hasMore && tracks.isNotEmpty()) "Это все треки" else null,
            )
        }
    }
}
