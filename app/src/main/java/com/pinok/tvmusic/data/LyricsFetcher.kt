package com.pinok.tvmusic.data

import android.util.Log
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Запасное получение текста песни, когда у трека нет VK lyrics_id
 * (у новых аудиозаписей VK поле lyrics_id часто отсутствует — audio.getLyrics
 * работает только по lyrics_id).
 *
 * Порядок попыток:
 *  1) lyrics.ovh — простой JSON API: https://api.lyrics.ovh/v1/{artist}/{title} → { "lyrics": "..." };
 *  2) Genius (веб-скрапинг, как GeniusLyricsFetcher в PinoK_1):
 *     genius.com/search?q=artist+title → страница песни → data-lyrics-container.
 */
object LyricsFetcher {
    private const val TAG = "LyricsFetcher"
    private const val MAX_LYRICS_LEN = 32_000
    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    /** Найти текст песни по исполнителю и названию (или null). */
    suspend fun fetch(artist: String, title: String): String? = withContext(Dispatchers.IO) {
        val cleanArtist = artist.trim()
        val cleanTitle = cleanTrackTitle(title)
        if (cleanArtist.isBlank() || cleanTitle.isBlank()) return@withContext null

        val fromOvh = runCatching { fetchOvh(cleanArtist, cleanTitle) }.getOrNull()
        if (!fromOvh.isNullOrBlank()) return@withContext fromOvh.take(MAX_LYRICS_LEN)

        val fromGenius = runCatching { fetchGenius("$cleanArtist $cleanTitle") }.getOrNull()
        if (!fromGenius.isNullOrBlank()) return@withContext fromGenius.take(MAX_LYRICS_LEN)

        null
    }

    // ─── lyrics.ovh ─────────────────────────────────────────────
    private fun fetchOvh(artist: String, title: String): String? {
        val url = "https://api.lyrics.ovh/v1/" +
            URLEncoder.encode(artist, "UTF-8") + "/" +
            URLEncoder.encode(title, "UTF-8")
        val body = get(url) ?: return null
        val json = JsonParser.parseString(body)
        if (!json.isJsonObject) return null
        return json.asJsonObject.get("lyrics")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
    }

    // ─── Genius ─────────────────────────────────────────────────
    private fun fetchGenius(query: String): String? {
        val html = get("https://genius.com/search?q=" + URLEncoder.encode(query, "UTF-8")) ?: return null
        val linkRegex = Regex("href=\"(https://genius\\.com/[A-Za-z0-9\\-]+(?:-lyrics)?)\"")
        val songUrl = linkRegex.find(html)?.groupValues?.getOrNull(1) ?: return null
        val page = get(songUrl) ?: return null
        if (page.contains("\"lyricsVisible\":false")) return null
        val containerRegex = Regex(
            "data-lyrics-container=\"[^\"]*\"[^>]*>([\\s\\S]*?)</div>",
            RegexOption.IGNORE_CASE,
        )
        val matches = containerRegex.findAll(page).toList()
        if (matches.isEmpty()) return null
        val sb = StringBuilder()
        for (m in matches) {
            val cleaned = htmlToText(m.groupValues[1])
            if (cleaned.isNotBlank()) sb.append(cleaned).append("\n\n")
        }
        return sb.toString().trim().ifBlank { null }
    }

    private fun get(url: String): String? {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Accept", "text/html,application/json,application/xhtml+xml")
            .header("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
            .build()
        return try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()
            }
        } catch (e: Exception) {
            Log.w(TAG, "GET $url failed: ${e.message}")
            null
        }
    }

    private fun cleanTrackTitle(title: String): String {
        var t = title
        t = t.replace(Regex("\\s*\\([^)]*\\)\\s*$"), "")
        t = t.replace(Regex("\\s*\\[[^]]*\\]\\s*$"), "")
        t = t.replace(Regex("(?i)\\s*feat\\..*$"), "")
        return t.trim()
    }

    private fun htmlToText(html: String): String {
        var s = html
        s = s.replace(Regex("(?i)<br\\s*/?>"), "\n")
        s = s.replace(Regex("(?i)</?p[^>]*>"), "\n")
        s = s.replace(Regex("<[^>]+>"), "")
        s = s.replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
        s = s.replace(Regex("\n{3,}"), "\n\n")
        return s.trim()
    }
}
