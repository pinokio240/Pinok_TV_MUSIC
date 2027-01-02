package com.pinok.tvmusic.data

import android.util.Log
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.pinok.tvmusic.data.model.VkPlaylist
import com.pinok.tvmusic.data.model.VkProfile
import com.pinok.tvmusic.data.model.VkTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

class VkApiException(val code: Int, message: String) : Exception(message)

/**
 * Клиент VK API для web-токена (vk1.a.*), полученного через vk-lite WebView-вход.
 *
 * Основной шлюз — web.api.vk.ru (mobile-web), как в веб-клиенте VK:
 *   POST https://web.api.vk.ru/method/<method>?v=5.289&client_id=6287487
 *   body: параметры вызова + access_token
 * При ошибке 3 (Unknown method на web-шлюзе) или сетевой ошибке выполняется
 * повторный запрос через https://api.vk.ru/method/<method>.
 */
class VkApi(private val store: VkSessionStore) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val browserUa =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/156.0.0.0 Safari/537.36"

    suspend fun call(method: String, args: Map<String, String> = emptyMap()): JsonObject {
        if (store.token.isNullOrBlank()) throw VkApiException(5, "Требуется вход через VK")
        // Токен просрочен/отозван — сначала пробуем молча обновить его движком PinoK_1.
        val app = com.pinok.tvmusic.PinokTvApp.getOrNull()
        if (app != null && app.isExchangeAuthRepositoryInitialized() &&
            !app.exchangeStorage.hasValidAccessToken()
        ) {
            refreshAccessToken()
        }
        return try {
            callInternal(method, args)
        } catch (e: VkApiException) {
            if (e.code == 5 || e.code == 15 || e.code == 1117) {
                if (refreshAccessToken()) callInternal(method, args) else throw e
            } else {
                throw e
            }
        }
    }

    /** Молчаливое обновление токена (ensureFreshToken из ExchangeAuthRepository). */
    private suspend fun refreshAccessToken(): Boolean {
        val app = com.pinok.tvmusic.PinokTvApp.getOrNull() ?: return false
        if (!app.isExchangeAuthRepositoryInitialized()) return false
        val fresh = try {
            withContext(Dispatchers.IO) {
                app.exchangeAuthRepository.ensureFreshToken(force = true)
            }
        } catch (e: Exception) {
            Log.w(TAG, "ensureFreshToken failed: ${e.message}")
            null
        }
        store.refresh()
        return !fresh.isNullOrBlank()
    }

    private suspend fun callInternal(method: String, args: Map<String, String>): JsonObject {
        val webResp: JsonObject? = try {
            execute(method, args, web = true)
        } catch (e: Exception) {
            Log.w(TAG, "web gateway $method failed: ${e.message}")
            null
        }

        if (webResp != null) {
            val webErr = webResp.obj("error")
            if (webErr == null) return webResp
            val code = webErr.int("error_code") ?: 0
            val msg = webErr.str("error_msg") ?: "Ошибка VK API"
            // 3 — метод недоступен на web-шлюзе (Unknown method) — пробуем api.vk.ru.
            // 6/8/9 — Flood control / внутренняя ошибка — тоже есть смысл повторить.
            if (code != 3 && code != 8 && code != 6) {
                throw VkApiException(code, humanMessage(code, msg))
            }
            Log.w(TAG, "web gateway $method error $code ($msg) — retry via api.vk.ru")
        }

        val apiResp = execute(method, args, web = false)
        val err = apiResp.obj("error")
        if (err == null) return apiResp
        val code = err.int("error_code") ?: 0
        val msg = err.str("error_msg") ?: "Ошибка VK API"
        throw VkApiException(code, humanMessage(code, msg))
    }

    private suspend fun execute(
        method: String,
        args: Map<String, String>,
        web: Boolean,
    ): JsonObject = withContext(Dispatchers.IO) {
        val token = store.token.orEmpty()
        val form = FormBody.Builder().apply {
            args.forEach { (k, v) -> add(k, v) }
            add("access_token", token)
            if (!web) add("v", API_VERSION)
        }.build()
        val url = if (web) {
            "https://web.api.vk.ru/method/$method?v=$API_VERSION&client_id=$WEB_CLIENT_ID"
        } else {
            "https://api.vk.ru/method/$method"
        }
        val builder = Request.Builder()
            .url(url)
            .post(form)
            .header("User-Agent", browserUa)
            .header("Accept", "*/*")
        if (web) {
            // #BROWSER-HEADERS: браузерные заголовки web-шлюза (как в PinoK_1, VKApiClient).
            // Значения — из «Настройки → Заголовки браузера» (по умолчанию Chrome 156):
            // VK WAF проверяет их наличие, без них часть методов отвечает err=3 «Unknown method».
            val bh = BrowserHeaders.values()
            builder.header("Origin", "https://vk.ru")
                .header("Referer", "https://vk.ru/")
                .header("Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7")
                .header("Sec-Fetch-Site", "same-site")
                .header("Sec-Fetch-Mode", "cors")
                .header("Sec-Fetch-Dest", "empty")
                .header("Sec-CH-UA", bh.secChUa)
                .header("Sec-CH-UA-Mobile", bh.secChUaMobile)
                .header("Sec-CH-UA-Platform", bh.secChUaPlatform)
                .header("Sec-GPC", bh.secGpc)
                .header("DNT", "1")
                .header("Priority", bh.priority)
        }
        client.newCall(builder.build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            JsonParser.parseString(text).asJsonObject
        }
    }

    private fun humanMessage(code: Int, fallback: String): String = when (code) {
        5, 15, 1117 -> "Сессия VK истекла — войдите заново"
        14 -> "VK требует капчу — попробуйте позже"
        6 -> "Слишком много запросов к VK — подождите немного"
        8 -> "Ошибка приложения VK (код 8)"
        18 -> "Страница удалена или доступ запрещён"
        30 -> "Доступ запрещён (приватный профиль)"
        201 -> "Доступ запрещён"
        else -> "Ошибка VK API $code: $fallback"
    }

    // ---------------------------------------------------------------------
    // Пользователь
    // ---------------------------------------------------------------------

    suspend fun getProfile(): VkProfile? {
        val resp = call("users.get", mapOf("fields" to "photo_200"))
        val arr = resp.arr("response") ?: return null
        val o = arr.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        return VkProfile(
            id = o.long("id") ?: store.userId,
            firstName = o.str("first_name").orEmpty(),
            lastName = o.str("last_name").orEmpty(),
            photo = o.str("photo_200"),
        )
    }

    // ---------------------------------------------------------------------
    // Музыка
    // ---------------------------------------------------------------------

    /** audio.get — треки пользователя (или плейлиста при albumId != null). */
    suspend fun audioGet(
        count: Int = 100,
        offset: Int = 0,
        albumId: Long? = null,
        ownerId: Long? = null,
    ): Pair<Int, List<VkTrack>> {
        val args = mutableMapOf(
            "count" to count.coerceIn(1, 200).toString(),
            "offset" to offset.toString(),
        )
        if (ownerId != null && ownerId != 0L) args["owner_id"] = ownerId.toString()
        if (albumId != null && albumId != 0L) args["album_id"] = albumId.toString()
        val resp = call("audio.get", args).obj("response") ?: return 0 to emptyList()
        val total = resp.int("count") ?: 0
        val items = resp.arr("items") ?: return total to emptyList()
        val tracks = items.mapNotNull { el ->
            if (el.isJsonObject) parseTrack(el.asJsonObject) else null
        }
        return total to tracks
    }

    /** audio.search с fallback на catalog.getAudioSearch, если метод недоступен токену. */
    suspend fun searchTracks(query: String, count: Int = 50, offset: Int = 0): List<VkTrack> {
        try {
            val resp = call(
                "audio.search",
                mapOf(
                    "q" to query,
                    "count" to count.toString(),
                    "offset" to offset.toString(),
                ),
            ).obj("response")
            if (resp != null) {
                val items = resp.arr("items")
                if (items != null) {
                    val tracks = items.mapNotNull { el ->
                        if (el.isJsonObject) parseTrack(el.asJsonObject) else null
                    }
                    if (tracks.isNotEmpty() || offset > 0) return tracks
                }
            }
        } catch (e: VkApiException) {
            Log.w(TAG, "audio.search error ${e.code}: ${e.message} — trying catalog fallback")
        }
        return searchCatalogFallback(query, count)
    }

    private suspend fun searchCatalogFallback(query: String, count: Int): List<VkTrack> {
        val resp = try {
            call(
                "catalog.getAudioSearch",
                mapOf("query" to query, "count" to count.toString()),
            ).obj("response")
        } catch (e: Exception) {
            Log.w(TAG, "catalog.getAudioSearch failed: ${e.message}")
            return emptyList()
        } ?: return emptyList()

        val out = ArrayList<VkTrack>()
        val seen = HashSet<String>()
        fun add(track: VkTrack?) {
            if (track == null) return
            if (out.size >= count) return
            if (track.id <= 0L || track.duration <= 0) return
            if (seen.add(track.key)) out.add(track)
        }

        // Основное место результатов поиска — response.audios[]
        resp.arr("audios")?.forEach { el ->
            if (el.isJsonObject) add(parseTrack(el.asJsonObject))
        }
        // Дополнительно собираем аудио-объекты из блоков секции.
        if (out.size < count) {
            resp.arr("catalog")?.forEach { el -> collectAudios(el, out, seen, count) }
            resp.obj("section")?.let { collectAudios(it, out, seen, count) }
        }
        return out
    }

    private fun collectAudios(
        el: JsonElement,
        out: MutableList<VkTrack>,
        seen: MutableSet<String>,
        limit: Int,
    ) {
        if (out.size >= limit) return
        when {
            el.isJsonArray -> {
                val arr = el.asJsonArray
                for (i in 0 until arr.size()) collectAudios(arr.get(i), out, seen, limit)
            }
            el.isJsonObject -> {
                val o = el.asJsonObject
                if (o.has("id") && o.has("owner_id") && o.has("duration") && o.has("title")) {
                    val t = parseTrack(o)
                    if (t != null && t.ownerId != 0L) {
                        if (seen.add(t.key)) out.add(t)
                        if (out.size >= limit) return
                    }
                }
                for ((_, v) in o.entrySet()) collectAudios(v, out, seen, limit)
            }
        }
    }

    /** audio.getById — обновление (протухшего) URL трека. */
    /**
     * audio.getLyrics — текст песни. По документации VK API:
     *  - параметр lyrics_id (обязательный) — из объектов audio.get / audio.getById / audio.search;
     *  - результат — объект lyrics с полями lyrics_id и text;
     *  - переводы строк в тексте обозначены «/n» — нормализуем в «\n».
     * Для треков без lyrics_id метод бесполезен (возвращаем null).
     */
    suspend fun audioGetLyrics(lyricsId: Long): String? {
        if (lyricsId <= 0L) return null
        return try {
            val resp = call("audio.getLyrics", mapOf("lyrics_id" to lyricsId.toString())).obj("response")
                ?: return null
            val text = resp.str("text") ?: resp.obj("lyrics")?.str("text") ?: return null
            text.replace("/n", "\n").trim().ifBlank { null }
        } catch (e: VkApiException) {
            Log.w(TAG, "audio.getLyrics $lyricsId error ${e.code}: ${e.message}")
            null
        } catch (e: Exception) {
            Log.w(TAG, "audio.getLyrics $lyricsId failed: ${e.message}")
            null
        }
    }

    suspend fun audioGetById(track: VkTrack): VkTrack? {
        val args = mutableMapOf("audios" to "${track.ownerId}_${track.id}")
        track.accessKey?.takeIf { it.isNotBlank() }?.let { args["access_key"] = it }
        val resp = call("audio.getById", args)
        val o = resp.arr("response")?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
            ?: resp.obj("response")
            ?: return null
        return parseTrack(o) ?: track
    }

    /** audio.getPlaylists — плейлисты пользователя. */
    suspend fun audioGetPlaylists(ownerId: Long, count: Int = 50, offset: Int = 0): List<VkPlaylist> {
        val args = mutableMapOf(
            "count" to count.toString(),
            "offset" to offset.toString(),
        )
        if (ownerId != 0L) args["owner_id"] = ownerId.toString()
        val resp = call("audio.getPlaylists", args).obj("response") ?: return emptyList()
        val items = resp.arr("items") ?: return emptyList()
        return items.mapNotNull { el ->
            if (el.isJsonObject) parsePlaylist(el.asJsonObject) else null
        }
    }

    // ---------------------------------------------------------------------
    // Парсеры
    // ---------------------------------------------------------------------

    private fun parseTrack(o: JsonObject): VkTrack? {
        val id = o.long("id") ?: return null
        val ownerId = o.long("owner_id") ?: 0L
        val rawUrl = o.str("url")
        val url = VkAudioUnmasker.unmask(rawUrl, store.userId)
        return VkTrack(
            id = id,
            ownerId = ownerId,
            artist = o.str("artist").orEmpty(),
            title = o.str("title").orEmpty(),
            duration = o.int("duration") ?: 0,
            url = url,
            albumId = o.long("album_id"),
            albumThumb = extractTrackThumb(o),
            accessKey = o.str("access_key"),
            lyricsId = o.long("lyrics_id"),
            subtitle = o.str("subtitle"),
        )
    }

    private fun extractTrackThumb(o: JsonObject): String? {
        val sources = listOfNotNull(o.obj("album")?.obj("thumb"), o.obj("thumb"))
        for (thumb in sources) {
            for (key in listOf("photo_1200", "photo_600", "photo_300", "photo_270", "photo_135", "photo_68")) {
                thumb.str(key)?.takeIf { it.isNotBlank() }?.let { return it }
            }
        }
        o.str("album_thumb")?.takeIf { it.startsWith("http") }?.let { return it }
        o.obj("album_thumb")?.let { thumb ->
            for (key in listOf("photo_600", "photo_300", "photo_270", "photo_135")) {
                thumb.str(key)?.takeIf { it.isNotBlank() }?.let { return it }
            }
        }
        return null
    }

    private fun parsePlaylist(o: JsonObject): VkPlaylist? {
        val id = o.long("id") ?: return null
        val ownerId = o.long("owner_id") ?: 0L
        return VkPlaylist(
            id = id,
            ownerId = ownerId,
            title = o.str("title")?.takeIf { it.isNotBlank() } ?: "Без названия",
            description = o.str("description"),
            count = o.int("count") ?: 0,
            photo = extractPlaylistPhoto(o),
            accessKey = o.str("access_key"),
            isFollowed = o.get("is_followed")?.takeIf { it.isJsonPrimitive }?.asBoolean ?: false,
        )
    }

    private fun extractPlaylistPhoto(o: JsonObject): String? {
        for (key in listOf("photo_600", "photo_300", "photo_270", "photo_200", "photo_135", "photo_100")) {
            o.str(key)?.takeIf { it.isNotBlank() }?.let { return it }
        }
        o.obj("photo")?.let { photo ->
            for (key in listOf("photo_600", "photo_300", "photo_270", "photo_200", "photo_135", "photo_100")) {
                photo.str(key)?.takeIf { it.isNotBlank() }?.let { return it }
            }
        }
        o.str("photo")?.takeIf { it.startsWith("http") }?.let { return it }
        o.arr("thumbs")?.let { thumbs ->
            for (i in thumbs.size() - 1 downTo 0) {
                val el = thumbs.get(i)
                if (el.isJsonPrimitive) {
                    el.asString.takeIf { it.startsWith("http") }?.let { return it }
                }
            }
        }
        return null
    }

    companion object {
        private const val TAG = "VkApi"
        private const val API_VERSION = "5.289"
        private const val WEB_CLIENT_ID = "6287487"
        const val AUTH_START_URL = "https://m.vk.ru/login?app_id=7879029"
    }
}

// --- Вспомогательные расширения для Gson ---------------------------------

internal fun JsonObject.str(key: String): String? =
    get(key)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asString

internal fun JsonObject.long(key: String): Long? =
    get(key)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asLong

internal fun JsonObject.int(key: String): Int? =
    get(key)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.asInt

internal fun JsonObject.obj(key: String): JsonObject? =
    get(key)?.takeIf { it.isJsonObject }?.asJsonObject

internal fun JsonObject.arr(key: String): JsonArray? =
    get(key)?.takeIf { it.isJsonArray }?.asJsonArray
