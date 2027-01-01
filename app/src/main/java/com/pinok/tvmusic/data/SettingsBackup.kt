package com.pinok.tvmusic.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.webkit.CookieManager
import com.pinok.tvmusic.PinokTvApp
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.GsonBuilder

/**
 * Экспорт/импорт настроек и сессии в формате PinoK (SovaPrefsBackup, format = 1).
 *
 * Совместимость:
 *  - файл, экспортированный PinoK, импортируется в Pinok TV Music: из секции `session`
 *    берутся access_token и user_id (ключи PinoK — как в VkSessionStore), из `cookies` —
 *    VK-куки (восстанавливаются в CookieManager);
 *  - файл, экспортированный Pinok TV Music, импортируется в PinoK: секция `session`
 *    содержит access_token (string) и user_id (long) под именами ключей PinoK
 *    (ExchangeTokenStorage.KEY_ACCESS_TOKEN / KEY_USER_ID), секция `cookies` — куки VK.
 *
 * Формат JSON (как в PinoK):
 * {
 *   "format": 1, "app": ..., "appVersion": ..., "exportedAt": ...,
 *   "skippedUnsupported": 0, "sessionPasswordIncluded": false,
 *   "keys": [],                          // DataStore-ключи (у нас их нет)
 *   "sp": [ {"file": "...", "keys": [ {"name":..., "type":..., "value":...}, ... ]} ],
 *   "session": [ {"name":"access_token","type":"string","value":"vk1.a..."},
 *                {"name":"user_id","type":"long","value":123} ],
 *   "cookies": [ {"name":..., "value":..., "domain":...} ]
 * }
 */
object SettingsBackup {

    const val FORMAT_VERSION = 1
    const val MIME_JSON = "application/json"

    private const val APP_NAME = "Pinok TV Music"
    private const val PREFS_SESSION = "vk_session"   // см. VkSessionStore
    private const val PREFS_SETTINGS = "pinok_settings"

    data class Exported(
        val json: String,
        val settingsCount: Int,
        val sessionCount: Int,
        val cookiesCount: Int,
    ) {
        val total: Int get() = settingsCount + sessionCount + cookiesCount
    }

    data class ImportResult(val ok: Boolean, val message: String)

    private data class Cookie(val name: String, val value: String, val domain: String)

    private val COOKIE_URLS = listOf(
        "https://m.vk.ru", "https://vk.ru", "https://m.vk.com", "https://vk.com",
        "https://login.vk.com", "https://login.vk.ru",
        "https://id.vk.com", "https://id.vk.ru",
        "https://oauth.vk.com", "https://oauth.vk.ru",
        "https://web.api.vk.ru", "https://web.api.vk.com",
        "https://account.vk.ru", "https://account.vk.com",
        "https://way.vk.ru", "https://way.vk.com",
    )

    fun export(context: Context, store: VkSessionStore, appVersion: String): Exported {
        val root = JsonObject()
        root.addProperty("format", FORMAT_VERSION)
        root.addProperty("app", APP_NAME)
        root.addProperty("appVersion", appVersion)
        root.addProperty("exportedAt", System.currentTimeMillis())
        root.addProperty("skippedUnsupported", 0)
        root.addProperty("sessionPasswordIncluded", false)
        root.add("keys", JsonArray())

        // Настройки приложения — наши SharedPreferences-файлы (сессия уходит в section session).
        val spArr = JsonArray()
        var settingsCount = 0
        for (fileName in listOf(PREFS_SETTINGS)) {
            val sp = context.applicationContext
                .getSharedPreferences(fileName, Context.MODE_PRIVATE)
            val group = JsonObject()
            group.addProperty("file", fileName)
            val arr = JsonArray()
            for ((k, v) in sp.all) {
                val entry = encodeEntry(k, v) ?: continue
                arr.add(entry)
                settingsCount++
            }
            group.add("keys", arr)
            spArr.add(group)
        }
        root.add("sp", spArr)

        // Сессия — полный снимок ExchangeTokenStorage (все ключи сессии PinoK:
        // access_token, user_id, expires_at, device_id, scope, logout_hash,
        // webview_access_token, vk_remixstlid, ...) — точная совместимость с PinoK.
        val sessionArr = JsonArray()
        var sessionCount = 0
        val app = PinokTvApp.getOrNull()
        if (app != null && app.isExchangeAuthRepositoryInitialized()) {
            for ((k, v) in app.exchangeStorage.exportSessionSnapshot()) {
                if (k == "user_name" || k == "user_photo") continue
                encodeEntry(k, v)?.let { sessionArr.add(it); sessionCount++ }
            }
        }
        if (sessionCount == 0) {
            val token = store.token
            val uid = store.userId
            if (!token.isNullOrBlank() && uid > 0L) {
                encodeEntry("access_token", token)?.let { sessionArr.add(it); sessionCount++ }
                encodeEntry("user_id", uid)?.let { sessionArr.add(it); sessionCount++ }
            }
        }
        root.add("session", sessionArr)

        // Куки VK (web-сессия) — снимок PinoK CookieJarBackup.
        val cookiesArr = JsonArray()
        val cookiesSnapshot = re.pinok.auth.exchange.CookieJarBackup.snapshotJson()
        val cookiesJson = JsonParser.parseString(cookiesSnapshot.toString()).asJsonArray
        for (el in cookiesJson) cookiesArr.add(el)
        root.add("cookies", cookiesArr)

        val json = GsonBuilder().setPrettyPrinting().create().toJson(root)
        return Exported(json, settingsCount, sessionCount, cookiesJson.size())
    }

    /**
     * Импорт файла PinoK/Pinok TV Music. Применяет настройки, сессию и куки.
     * Вызывать на главном потоке (CookieManager).
     *
     * @param onProgress вызывается на каждом шаге восстановления (для тоста о ходе импорта).
     */
    fun import(
        context: Context,
        store: VkSessionStore,
        text: String,
        onProgress: (String) -> Unit = {},
    ): ImportResult {
        if (text.isBlank()) return ImportResult(false, "Файл пустой")
        onProgress("Читаем файл…")
        val root: JsonObject = try {
            JsonParser.parseString(text).asJsonObject
        } catch (t: Throwable) {
            return ImportResult(false, "Это не JSON-файл")
        }
        val format = root.get("format")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0
        if (format == 2) {
            return ImportResult(false, "Файл зашифрован кодом — импорт зашифрованных файлов не поддерживается")
        }
        if (format != FORMAT_VERSION) {
            return ImportResult(false, "Неизвестная версия формата: $format (ожидалась $FORMAT_VERSION)")
        }
        onProgress("Файл прочитан — восстановление…")

        var userName: String? = null
        var userPhoto: String? = null

        // 1) Сессия: полный набор ключей PinoK (access_token, user_id, expires_at,
        //    device_id, scope, logout_hash, webview_access_token, vk_remixstlid, ...).
        val sessionMap = LinkedHashMap<String, Any>()
        val sessionEl = root.get("session")
        if (sessionEl != null && sessionEl.isJsonArray) {
            for (el in sessionEl.asJsonArray) {
                val e = el as? JsonObject ?: continue
                val decoded = decodeEntry(e) ?: continue
                val name = decoded.first
                val v = decoded.second
                when (name) {
                    "user_name" -> { userName = v as? String; continue }
                    "user_photo" -> { userPhoto = v as? String; continue }
                }
                when (v) {
                    is String, is Long, is Int, is Boolean, is Set<*> -> sessionMap[name] = v
                }
            }
        }

        // 2) Секция sp: наши SharedPreferences (pinok_settings; vk_session — старые файлы).
        val spEl = root.get("sp")
        var settingsRestored = 0
        if (spEl != null && spEl.isJsonArray) {
            for (groupEl in spEl.asJsonArray) {
                val group = groupEl as? JsonObject ?: continue
                val file = group.get("file")?.takeIf { it.isJsonPrimitive }?.asString ?: continue
                if (file != PREFS_SESSION && file != PREFS_SETTINGS) continue
                val arr = group.get("keys") as? JsonArray ?: continue
                if (file == PREFS_SETTINGS) {
                    val ed = context.applicationContext
                        .getSharedPreferences(file, Context.MODE_PRIVATE).edit()
                    var wrote = 0
                    for (el in arr) {
                        val e = el as? JsonObject ?: continue
                        val decoded = decodeEntry(e) ?: continue
                        val name = decoded.first
                        val v = decoded.second
                        when (v) {
                            is String -> { ed.putString(name, v); wrote++ }
                            is Boolean -> { ed.putBoolean(name, v); wrote++ }
                            is Int -> { ed.putInt(name, v); wrote++ }
                            is Long -> { ed.putLong(name, v); wrote++ }
                            is Float -> { ed.putFloat(name, v); wrote++ }
                            is Set<*> -> {
                                @Suppress("UNCHECKED_CAST")
                                ed.putStringSet(name, v as Set<String>)
                                wrote++
                            }
                            else -> {}
                        }
                    }
                    ed.commit()
                    settingsRestored += wrote
                } else {
                    // Старый формат: сессия лежала в sp/vk_session.
                    for (el in arr) {
                        val e = el as? JsonObject ?: continue
                        val decoded = decodeEntry(e) ?: continue
                        val name = decoded.first
                        val v = decoded.second
                        when (name) {
                            "user_name" -> userName = v as? String
                            "user_photo" -> userPhoto = v as? String
                            else -> when (v) {
                                is String, is Long, is Int, is Boolean, is Set<*> -> {
                                    if (!sessionMap.containsKey(name)) sessionMap[name] = v
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3) Куки VK — восстановление через CookieJarBackup (как в PinoK).
        if (settingsRestored > 0) onProgress("Настройки восстановлены: $settingsRestored")
        else onProgress("Настройки: в файле нет (или не для TV-версии)")
        val cookies = ArrayList<re.pinok.auth.exchange.CookieJarBackup.VkCookie>()
        val cookiesEl = root.get("cookies")
        if (cookiesEl != null && cookiesEl.isJsonArray) {
            for (el in cookiesEl.asJsonArray) {
                val e = el as? JsonObject ?: continue
                val n = e.get("name")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                val v = e.get("value")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                val d = e.get("domain")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
                if (n.isNotBlank() && v.isNotBlank() && d.isNotBlank()) {
                    cookies.add(re.pinok.auth.exchange.CookieJarBackup.VkCookie(n, v, d))
                }
            }
        }
        onProgress("Восстанавливаем cookies VK…")
        val cookiesRestored = re.pinok.auth.exchange.CookieJarBackup.restore(cookies)
        onProgress("Cookies восстановлены: $cookiesRestored")

        // 4) Применяем сессию через ExchangeTokenStorage PinoK (applyExportedSession).
        onProgress("Восстанавливаем сессию VK…")
        var sessionRestored = false
        val app = PinokTvApp.getOrNull()
        val token = (sessionMap["access_token"] as? String)?.trim().orEmpty()
        val uid = when (val v = sessionMap["user_id"]) {
            is Long -> v
            is Int -> v.toLong()
            is String -> v.toLongOrNull() ?: 0L
            else -> 0L
        }
        if (app != null && app.isExchangeAuthRepositoryInitialized() && token.isNotEmpty()) {
            val written = app.exchangeStorage.applyExportedSession(sessionMap)
            if (written > 0) sessionRestored = true
        }
        if (!sessionRestored && token.isNotEmpty() && uid > 0L) {
            store.restore(token, uid, userName, userPhoto)
            sessionRestored = true
        } else if (sessionRestored && (!userName.isNullOrBlank() || !userPhoto.isNullOrBlank())) {
            store.updateProfile(userName.orEmpty(), userPhoto)
        }
        store.refresh()
        if (sessionRestored) onProgress("Сессия восстановлена (VK ID $uid)")

        val parts = ArrayList<String>()
        if (sessionRestored) parts.add("сессия восстановлена (VK ID $uid)")
        if (cookiesRestored > 0) parts.add("cookies: $cookiesRestored")
        if (settingsRestored > 0) parts.add("настроек: $settingsRestored")
        if (parts.isEmpty()) {
            return ImportResult(false, "В файле не найдено ни настроек, ни сессии, ни cookies")
        }
        return ImportResult(true, "Импортировано: " + parts.joinToString(", "))
    }

    // ------------------------------------------------------------------

    private fun encodeEntry(name: String, value: Any?): JsonObject? {
        val e = JsonObject()
        e.addProperty("name", name)
        when (value) {
            is String -> { e.addProperty("type", "string"); e.addProperty("value", value) }
            is Boolean -> { e.addProperty("type", "boolean"); e.addProperty("value", value) }
            is Int -> { e.addProperty("type", "int"); e.addProperty("value", value) }
            is Long -> { e.addProperty("type", "long"); e.addProperty("value", value) }
            is Float -> { e.addProperty("type", "float"); e.addProperty("value", value) }
            is Double -> { e.addProperty("type", "double"); e.addProperty("value", value) }
            is ByteArray -> {
                e.addProperty("type", "bytes")
                e.addProperty("value", Base64.encodeToString(value, Base64.NO_WRAP))
            }
            is Set<*> -> {
                e.addProperty("type", "stringSet")
                val arr = JsonArray()
                for (item in value) {
                    val s = item as? String
                    if (s != null) arr.add(s)
                }
                e.add("value", arr)
            }
            else -> return null
        }
        return e
    }

    private fun decodeEntry(e: JsonObject): Pair<String, Any>? {
        val name = e.get("name")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        if (name.isEmpty()) return null
        val type = e.get("type")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        val valueEl = e.get("value") ?: return null
        return when (type) {
            "string" -> valueEl.takeIf { it.isJsonPrimitive }?.asString?.let { name to it }
            "boolean" -> valueEl.takeIf { it.isJsonPrimitive }?.asString?.toBooleanStrictOrNull()?.let { name to it }
            "int" -> valueEl.takeIf { it.isJsonPrimitive }?.asString?.toIntOrNull()?.let { name to it }
            "long" -> valueEl.takeIf { it.isJsonPrimitive }?.asString?.toLongOrNull()?.let { name to it }
            "float" -> valueEl.takeIf { it.isJsonPrimitive }?.asString?.toFloatOrNull()?.let { name to it }
            "double" -> valueEl.takeIf { it.isJsonPrimitive }?.asString?.toDoubleOrNull()?.let { name to it }
            "bytes" -> {
                val s = valueEl.takeIf { it.isJsonPrimitive }?.asString ?: return null
                try { name to Base64.decode(s, Base64.NO_WRAP) } catch (_: Throwable) { null }
            }
            "stringSet" -> {
                val arr = valueEl as? JsonArray ?: return null
                val set = HashSet<String>()
                for (x in arr) if (x != null && x.isJsonPrimitive) set.add(x.asString)
                name to set
            }
            else -> null
        }
    }

    private fun snapshotCookies(): List<Cookie> = try {
        val cm = CookieManager.getInstance()
        val out = LinkedHashMap<Pair<String, String>, Cookie>()
        for (url in COOKIE_URLS) {
            val raw = try { cm.getCookie(url) } catch (_: Exception) { null } ?: continue
            val host = Uri.parse(url).host?.lowercase() ?: continue
            val base = baseDomainOf(host)
            for (pair in raw.split(";")) {
                val parts = pair.trim().split("=", limit = 2)
                if (parts.size != 2) continue
                val n = parts[0].trim()
                val v = parts[1].trim()
                if (n.isBlank() || v.isBlank()) continue
                val key = domainFor(n, base, host) to n
                if (!out.containsKey(key)) out[key] = Cookie(n, v, key.first)
            }
        }
        out.values.toList()
    } catch (_: Throwable) { emptyList() }

    private fun restoreCookies(cookies: List<Cookie>): Int {
        if (cookies.isEmpty()) return 0
        var written = 0
        try {
            val cm = CookieManager.getInstance()
            runCatching { cm.setAcceptCookie(true) }
            for (c in cookies) {
                if (c.name.isBlank() || c.value.isBlank() || c.domain.isBlank()) continue
                val isDomainCookie = c.domain.startsWith(".")
                val url = "https://" + c.domain.removePrefix(".")
                val str = buildString {
                    append(c.name).append('=').append(c.value)
                    if (isDomainCookie) append("; Domain=").append(c.domain)
                    append("; Path=/")
                }
                val ok: Boolean = try { cm.setCookie(url, str); true } catch (_: Exception) { false }
                if (ok) written++
            }
            runCatching { cm.flush() }
        } catch (_: Throwable) {}
        return written
    }

    // Доменные правила PinoK CookieJarBackup.
    private fun domainFor(name: String, base: String, host: String): String = when {
        name == "p" -> ".login.$base"
        name.startsWith("remix") || name == "httoken" -> ".$base"
        else -> host
    }

    private fun baseDomainOf(host: String): String {
        val parts = host.split(".")
        return if (parts.size >= 2) parts.takeLast(2).joinToString(".") else host
    }
}
