package com.pinok.tvmusic.data.model

data class VkTrack(
    val id: Long,
    val ownerId: Long,
    val artist: String,
    val title: String,
    val duration: Int,
    val url: String?,
    val albumId: Long? = null,
    val albumThumb: String? = null,
    val accessKey: String? = null,
    val lyricsId: Long? = null,
    val subtitle: String? = null,
) {
    val key: String get() = "${ownerId}_$id"
    val displayTitle: String get() = if (title.isBlank()) "Без названия" else title
    val displayArtist: String get() = if (artist.isBlank()) "Неизвестный исполнитель" else artist
}

data class VkPlaylist(
    val id: Long,
    val ownerId: Long,
    val title: String,
    val description: String? = null,
    val count: Int = 0,
    val photo: String? = null,
    val accessKey: String? = null,
    val isFollowed: Boolean = false,
)

data class VkProfile(
    val id: Long,
    val firstName: String,
    val lastName: String,
    val photo: String?,
) {
    val displayName: String get() = listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" ")
}
