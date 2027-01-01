package com.pinok.tvmusic.data

import com.pinok.tvmusic.data.model.VkPlaylist
import com.pinok.tvmusic.data.model.VkProfile
import com.pinok.tvmusic.data.model.VkTrack

/** Репозиторий музыки VK: моя музыка, поиск, плейлисты, обновление ссылок. */
class VkMusicRepository(
    private val api: VkApi,
    private val store: VkSessionStore,
) {
    suspend fun profile(): VkProfile? = api.getProfile()

    suspend fun myMusic(count: Int = 300, offset: Int = 0): List<VkTrack> {
        val (_, tracks) = api.audioGet(count = count, offset = offset)
        return tracks.distinctBy { it.key }
    }

    suspend fun search(query: String, count: Int = 50, offset: Int = 0): List<VkTrack> =
        api.searchTracks(query, count, offset).distinctBy { it.key }

    suspend fun playlists(count: Int = 50, offset: Int = 0): List<VkPlaylist> =
        api.audioGetPlaylists(store.userId, count = count, offset = offset)
            .distinctBy { "${it.ownerId}_${it.id}" }

    suspend fun playlistTracks(
        playlist: VkPlaylist,
        count: Int = 50,
        offset: Int = 0,
    ): List<VkTrack> {
        val (_, tracks) = api.audioGet(
            count = count,
            offset = offset,
            albumId = playlist.id,
            ownerId = playlist.ownerId,
        )
        return tracks.distinctBy { it.key }
    }

    suspend fun lyrics(lyricsId: Long): String? =
        if (lyricsId <= 0L) null else api.audioGetLyrics(lyricsId)

    /**
     * Текст песни для трека:
     * 1) VK audio.getLyrics по lyrics_id трека;
     * 2) если lyrics_id нет (новые треки VK) — обновляем трек через audio.getById
     *    и пробуем снова (там lyrics_id может прийти);
     * 3) иначе — запасной источник (LyricsFetcher: lyrics.ovh / Genius).
     */
    suspend fun lyricsFor(track: VkTrack): String? {
        var lid = track.lyricsId ?: 0L
        if (lid <= 0L) {
            val fresh = runCatching { api.audioGetById(track) }.getOrNull()
            lid = fresh?.lyricsId ?: 0L
        }
        if (lid > 0L) {
            val vkText = api.audioGetLyrics(lid)
            if (!vkText.isNullOrBlank()) return vkText
        }
        return LyricsFetcher.fetch(track.displayArtist, track.displayTitle)
    }

    suspend fun resolveUrl(track: VkTrack): VkTrack? = api.audioGetById(track)
}
