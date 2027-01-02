package com.pinok.tvmusic.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * #BACKUP-FILES (2027-01-02): экспорт/импорт настроек БЕЗ системного SAF-пикера.
 *
 * Причина: на Android TV (и в TV-эмуляторе) нет DocumentsUI — запросы
 * CREATE_DOCUMENT/OPEN_DOCUMENT уходят в заглушку frameworkpackagestubs,
 * которая сразу закрывается и возвращает null. Поэтому:
 *  - экспорт пишет JSON напрямую в Download/PinokTV/ через MediaStore (API 29+)
 *    или в папку приложения Android/data/<pkg>/files/PinokTV/ (фолбэк, все API);
 *  - импорт сам находит *.json в этих папках, проверяет содержимое
 *    (format == 1 + есть данные в sp/session/cookies) и отдаёт список на выбор.
 */
object SettingsBackupFiles {

    const val FOLDER_NAME = "PinokTV"
    const val FOLDER_DISPLAY = "Download/$FOLDER_NAME"
    private const val MIME = "application/json"
    private const val MAX_FILE_BYTES = 8L * 1024 * 1024

    data class ExportOutcome(
        val ok: Boolean,
        val fileName: String = "",
        val location: String = "",
        val error: String? = null,
    )

    data class Candidate(
        val displayName: String,
        val location: String,
        val uri: String?,
        val filePath: String?,
        val sizeBytes: Long,
        val modifiedAt: Long,
        val settingsCount: Int,
        val sessionCount: Int,
        val cookiesCount: Int,
    ) {
        fun subtitle(): String {
            val date = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(modifiedAt))
            val size = if (sizeBytes >= 1024) String.format(Locale.US, "%.1f КБ", sizeBytes / 1024f) else "$sizeBytes Б"
            return "$date · $size · настройки: $settingsCount, сессия: $sessionCount, cookies: $cookiesCount"
        }
    }

    /**
     * Экспорт JSON: MediaStore Download/PinokTV (API 29+), фолбэк — внешняя папка приложения.
     */
    fun export(context: Context, json: String, fileName: String): ExportOutcome {
        val bytes = json.toByteArray(Charsets.UTF_8)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, MIME)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER_NAME)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    try {
                        val out = resolver.openOutputStream(uri) ?: error("нет доступа к файлу")
                        out.use {
                            it.write(bytes)
                            it.flush()
                        }
                        val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                        resolver.update(uri, done, null, null)
                        val loc = "$FOLDER_DISPLAY/$fileName"
                        return ExportOutcome(true, fileName, loc)
                    } catch (t: Throwable) {
                        runCatching { resolver.delete(uri, null, null) }
                        // упадём в файловый фолбэк ниже
                    }
                }
            } catch (_: Throwable) {
                // упадём в файловый фолбэк ниже
            }
        }
        return try {
            val base = context.getExternalFilesDir(null) ?: context.filesDir
            val dir = File(base, FOLDER_NAME)
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, fileName)
            file.writeBytes(bytes)
            ExportOutcome(true, fileName, file.absolutePath)
        } catch (t: Throwable) {
            ExportOutcome(false, fileName, "", t.message ?: t.javaClass.simpleName)
        }
    }

    /** Найти все валидные бэкапы в Download/PinokTV, Download и папке приложения; свежие первыми. */
    fun findBackups(context: Context): List<Candidate> {
        val found = LinkedHashMap<String, Candidate>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val resolver = context.contentResolver
                val projection = arrayOf(
                    MediaStore.Downloads._ID,
                    MediaStore.Downloads.DISPLAY_NAME,
                    MediaStore.Downloads.SIZE,
                    MediaStore.Downloads.DATE_MODIFIED,
                    MediaStore.Downloads.RELATIVE_PATH,
                )
                val sel = "(${MediaStore.Downloads.RELATIVE_PATH} LIKE ? OR ${MediaStore.Downloads.RELATIVE_PATH} = ?)" +
                    " AND ${MediaStore.Downloads.DISPLAY_NAME} LIKE ?"
                val args = arrayOf(
                    Environment.DIRECTORY_DOWNLOADS + "/" + FOLDER_NAME + "/%",
                    Environment.DIRECTORY_DOWNLOADS + "/",
                    "%.json",
                )
                resolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    projection,
                    sel,
                    args,
                    MediaStore.Downloads.DATE_MODIFIED + " DESC",
                )?.use { c ->
                    var n = 0
                    while (c.moveToNext() && n < 200) {
                        val id = c.getLong(0)
                        val name = c.getString(1) ?: continue
                        val size = c.getLong(2)
                        val modified = c.getLong(3) * 1000L
                        val rel = c.getString(4).orEmpty()
                        if (size <= 0L || size > MAX_FILE_BYTES) continue
                        val uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id)
                        val text = try {
                            resolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                        } catch (_: Throwable) {
                            null
                        }
                        val cand = parseCandidate(text, name, rel + name, uri.toString(), null, size, modified)
                        if (cand != null) {
                            found[rel + name] = cand
                            n++
                        }
                    }
                }
            } catch (_: Throwable) {}
        }

        try {
            val base = context.getExternalFilesDir(null)
            if (base != null) {
                val files = ArrayList<File>()
                for (dir in listOf(File(base, FOLDER_NAME), base)) {
                    dir.listFiles()?.forEach { f ->
                        if (f.isFile && f.name.endsWith(".json", ignoreCase = true)) files.add(f)
                    }
                }
                for (f in files.sortedByDescending { it.lastModified() }) {
                    if (f.length() <= 0L || f.length() > MAX_FILE_BYTES) continue
                    val text = try { f.readText(Charsets.UTF_8) } catch (_: Throwable) { null }
                    val cand = parseCandidate(text, f.name, f.absolutePath, null, f.absolutePath, f.length(), f.lastModified())
                    if (cand != null) found[cand.location] = cand
                }
            }
        } catch (_: Throwable) {}

        return found.values.sortedByDescending { it.modifiedAt }
    }

    /** Прочитать текст выбранного кандидата. */
    fun readText(context: Context, c: Candidate): String? {
        return try {
            if (c.uri != null) {
                context.contentResolver.openInputStream(Uri.parse(c.uri))
                    ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            } else if (c.filePath != null) {
                File(c.filePath).takeIf { it.isFile && it.length() <= MAX_FILE_BYTES }
                    ?.readText(Charsets.UTF_8)
            } else null
        } catch (_: Throwable) {
            null
        }
    }

    private fun parseCandidate(
        text: String?,
        displayName: String,
        location: String,
        uri: String?,
        filePath: String?,
        sizeBytes: Long,
        modifiedAt: Long,
    ): Candidate? {
        if (text.isNullOrBlank()) return null
        val root: JsonObject = try {
            JsonParser.parseString(text).asJsonObject
        } catch (_: Throwable) {
            return null
        }
        val format = root.get("format")?.takeIf { it.isJsonPrimitive }?.asInt ?: 0
        if (format != SettingsBackup.FORMAT_VERSION) return null
        val spCount = countSpKeys(root.get("sp"))
        val sessionCount = countArray(root.get("session"))
        val cookiesCount = countArray(root.get("cookies"))
        if (spCount == 0 && sessionCount == 0 && cookiesCount == 0) return null
        return Candidate(
            displayName = displayName,
            location = location,
            uri = uri,
            filePath = filePath,
            sizeBytes = sizeBytes,
            modifiedAt = modifiedAt,
            settingsCount = spCount,
            sessionCount = sessionCount,
            cookiesCount = cookiesCount,
        )
    }

    private fun countSpKeys(el: JsonElement?): Int {
        if (el == null || !el.isJsonArray) return 0
        var n = 0
        try {
            for (g in el.asJsonArray) {
                val o = g as? JsonObject ?: continue
                val keys = o.get("keys") ?: continue
                if (keys.isJsonArray) n += keys.asJsonArray.size()
            }
        } catch (_: Throwable) {}
        return n
    }

    private fun countArray(el: JsonElement?): Int =
        if (el != null && el.isJsonArray) el.asJsonArray.size() else 0
}
