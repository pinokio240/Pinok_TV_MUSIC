package com.pinok.tvmusic.data

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.pinok.tvmusic.data.model.VkTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Статусы загрузки (как DownloadStatus в PinoK_1). */
enum class DownloadStatus { QUEUED, DOWNLOADING, COMPLETED, FAILED, REMOVING }

/** Состояние загрузки трека (упрощённый аналог DownloadState из PinoK_1). */
data class DownloadState(
    val trackId: Long,
    val status: DownloadStatus,
    val progress: Int = 0,
    val reason: String? = null,
    val title: String = "",
    val artist: String = "",
    val ownerId: Long = 0L,
    val duration: Int = 0,
    val albumThumb: String? = null,
    val accessKey: String? = null,
    val filePath: String? = null,
    val fileSize: Long = 0L,
    val downloadedAt: Long = 0L,
) {
    val isCompleted: Boolean get() = status == DownloadStatus.COMPLETED
    val isInProgress: Boolean get() = status == DownloadStatus.QUEUED || status == DownloadStatus.DOWNLOADING
    val key: String get() = "${ownerId}_$trackId"
}

/**
 * Менеджер скачивания треков (порт подхода PinoK_1 TrackDownloadManager):
 *  - очередь загрузок с состояниями QUEUED → DOWNLOADING → COMPLETED/FAILED;
 *  - файлы в filesDir/downloads/music/<trackId>.<ext>, индекс — index.json;
 *  - прямые mp3/m4a качаются потоком, HLS (.m3u8) — склейка сегментов в .ts
 *    (с поддержкой AES-128, как в PinoK);
 *  - StateFlow downloads для UI (кнопка «Скачать» в плеере, экран «Скачанные треки»).
 */
object TrackDownloadManager {
    private const val TAG = "TrackDownloadManager"
    private const val DIR = "downloads/music"
    private const val INDEX = "index.json"
    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/156.0.0.0 Safari/537.36"

    private var appContext: Context? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    private val queue = ArrayDeque<VkTrack>()
    private val busy = AtomicBoolean(false)

    private val _downloads = MutableStateFlow<Map<Long, DownloadState>>(emptyMap())
    val downloads: StateFlow<Map<Long, DownloadState>> = _downloads.asStateFlow()

    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        loadIndex()
    }

    private fun dir(): File {
        val d = File(appContext?.filesDir ?: return File("."), DIR)
        if (!d.exists()) d.mkdirs()
        return d
    }

    private fun indexFile(): File = File(dir(), INDEX)

    // ------------------------------------------------------------------
    // Публичный API (как в PinoK_1: enqueueDownload/removeDownload/isDownloaded/...)
    // ------------------------------------------------------------------

    fun enqueueDownload(track: VkTrack) {
        val existing = _downloads.value[track.id]
        if (existing?.status == DownloadStatus.COMPLETED || existing?.isInProgress == true) return
        val initial = DownloadState(
            trackId = track.id,
            status = DownloadStatus.QUEUED,
            progress = 0,
            title = track.title,
            artist = track.artist,
            ownerId = track.ownerId,
            duration = track.duration,
            albumThumb = track.albumThumb,
            accessKey = track.accessKey,
        )
        _downloads.update { it + (track.id to initial) }
        synchronized(queue) { queue.addLast(track) }
        startWorker()
    }

    fun removeDownload(trackId: Long) {
        val st = _downloads.value[trackId] ?: return
        _downloads.update { it + (trackId to st.copy(status = DownloadStatus.REMOVING)) }
        scope.launch {
            runCatching { st.filePath?.let { File(it).delete() } }
            _downloads.update { it - trackId }
            runCatching { saveIndex() }
        }
    }

    fun clearAllDownloads() {
        scope.launch {
            val d = dir()
            d.listFiles()?.forEach { f -> if (f.name != INDEX) runCatching { f.delete() } }
            _downloads.value = emptyMap()
            runCatching { saveIndex() }
        }
    }

    fun isDownloaded(trackId: Long): Boolean =
        _downloads.value[trackId]?.status == DownloadStatus.COMPLETED

    fun getDownloadState(trackId: Long): DownloadState? = _downloads.value[trackId]

    fun getLocalFile(trackId: Long): File? {
        val st = _downloads.value[trackId] ?: return null
        if (st.status != DownloadStatus.COMPLETED) return null
        val f = st.filePath?.let { File(it) } ?: return null
        return f.takeIf { it.exists() }
    }

    fun getQueueSize(): Int = synchronized(queue) { queue.size }

    fun downloadedStates(): List<DownloadState> =
        _downloads.value.values.filter { it.status == DownloadStatus.COMPLETED && it.filePath != null }

    // ------------------------------------------------------------------
    // Загрузка
    // ------------------------------------------------------------------

    private fun startWorker() {
        if (!busy.compareAndSet(false, true)) return
        scope.launch {
            try {
                while (true) {
                    val track = synchronized(queue) { queue.removeFirstOrNull() } ?: break
                    try {
                        downloadOne(track)
                    } catch (e: Exception) {
                        Log.w(TAG, "download ${track.key} failed: ${e.message}")
                        markFailed(track, e.message ?: e.javaClass.simpleName)
                    }
                }
            } finally {
                busy.set(false)
                if (synchronized(queue) { queue.isNotEmpty() }) startWorker()
            }
        }
    }

    private fun markFailed(track: VkTrack, reason: String) {
        _downloads.update { m ->
            val cur = m[track.id] ?: DownloadState(track.id, DownloadStatus.FAILED)
            m + (track.id to cur.copy(status = DownloadStatus.FAILED, reason = reason))
        }
        runCatching { File(dir(), "${track.id}.downloading").delete() }
    }

    private fun updateProgress(trackId: Long, pct: Int) {
        _downloads.update { m ->
            val cur = m[trackId] ?: return@update m
            m + (trackId to cur.copy(progress = pct.coerceIn(0, 100)))
        }
    }

    private suspend fun downloadOne(track: VkTrack) {
        _downloads.update { m ->
            val cur = m[track.id] ?: return@update m
            m + (track.id to cur.copy(status = DownloadStatus.DOWNLOADING, progress = 0, reason = null))
        }
        // Локальный file://-URL (трек играет из «Скачанных») не годится для загрузки — берём свежую ссылку VK.
        var url = track.url?.takeIf { it.startsWith("http", ignoreCase = true) }
        if (url.isNullOrBlank()) {
            url = runCatching { AppGraph.api.audioGetById(track)?.url }.getOrNull()
        }
        if (url.isNullOrBlank()) throw IOException("VK не вернул ссылку на трек")

        val tmp = File(dir(), "${track.id}.downloading")
        if (tmp.exists()) tmp.delete()

        val isHls = url.contains(".m3u8", ignoreCase = true)
        val finalFile: File
        if (isHls) {
            val text = httpGetString(url)
            if (text.startsWith("#EXTM3U")) {
                finalFile = File(dir(), "${track.id}.ts")
                downloadHls(url, text, finalFile, track.id)
            } else {
                // Некоторые CDN отдают m3u8 по редиректу/без расширения — не HLS.
                finalFile = File(dir(), "${track.id}.mp3")
                httpDownloadToFile(url, tmp, track.id)
                if (tmp.exists()) { if (finalFile.exists()) finalFile.delete(); tmp.renameTo(finalFile) }
            }
        } else {
            httpDownloadToFile(url, tmp, track.id)
            val ext = guessExt(url)
            finalFile = File(dir(), "${track.id}.$ext")
            if (finalFile.exists()) finalFile.delete()
            if (!tmp.renameTo(finalFile)) throw IOException("не удалось сохранить файл")
        }
        if (!finalFile.exists() || finalFile.length() <= 0L) throw IOException("файл не записан")

        val now = System.currentTimeMillis()
        _downloads.update { m ->
            val cur = m[track.id] ?: DownloadState(track.id, DownloadStatus.COMPLETED)
            m + (track.id to cur.copy(
                status = DownloadStatus.COMPLETED,
                progress = 100,
                reason = null,
                filePath = finalFile.absolutePath,
                fileSize = finalFile.length(),
                downloadedAt = now,
            ))
        }
        runCatching { saveIndex() }
    }

    private fun guessExt(url: String): String {
        val path = url.substringBefore('?').lowercase()
        return when {
            path.endsWith(".m4a") || path.endsWith(".mp4") || path.endsWith(".aac") -> "m4a"
            path.endsWith(".ts") -> "ts"
            else -> "mp3"
        }
    }

    private fun httpDownloadToFile(url: String, out: File, trackId: Long) {
        val req = Request.Builder().url(url).header("User-Agent", UA).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val body = resp.body ?: throw IOException("пустой ответ")
            val total = body.contentLength()
            body.byteStream().use { input ->
                FileOutputStream(out).use { fos ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastPct = -1
                    while (true) {
                        val r = input.read(buf)
                        if (r <= 0) break
                        fos.write(buf, 0, r)
                        done += r
                        if (total > 0) {
                            val pct = ((done * 100) / total).toInt().coerceIn(0, 99)
                            if (pct != lastPct) {
                                lastPct = pct
                                updateProgress(trackId, pct)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun httpGetString(url: String): String {
        val req = Request.Builder().url(url).header("User-Agent", UA).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            return resp.body?.string() ?: ""
        }
    }

    private fun fetchBytes(url: String): ByteArray {
        val req = Request.Builder().url(url).header("User-Agent", UA).build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            return resp.body?.bytes() ?: ByteArray(0)
        }
    }

    private fun resolveUrl(base: String, ref: String): String = try {
        URI(base).resolve(ref).toString()
    } catch (_: Exception) {
        ref
    }

    /** HLS: сегменты склеиваются в один .ts (AES-128 расшифровывается, как в PinoK). */
    private fun downloadHls(playlistUrl: String, text: String, outFile: File, trackId: Long) {
        var keyUri: String? = null
        var ivHex: String? = null
        var mediaSeq = 0L
        val segments = ArrayList<String>()
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") ->
                    mediaSeq = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                line.startsWith("#EXT-X-KEY:") -> {
                    if (line.contains("METHOD=AES-128")) {
                        keyUri = Regex("URI=\"([^\"]+)\"").find(line)?.groupValues?.get(1)
                        ivHex = Regex("IV=0x([0-9A-Fa-f]+)").find(line)?.groupValues?.get(1)
                    } else if (line.contains("METHOD=NONE")) {
                        keyUri = null
                        ivHex = null
                    }
                }
                !line.startsWith("#") -> segments.add(line)
            }
        }
        if (segments.isEmpty()) throw IOException("пустой HLS-плейлист")
        val keyBytes = keyUri?.let { fetchBytes(resolveUrl(playlistUrl, it)) }
        FileOutputStream(outFile).use { out ->
            segments.forEachIndexed { i, seg ->
                var data = fetchBytes(resolveUrl(playlistUrl, seg))
                if (keyBytes != null && keyBytes.size == 16) {
                    val iv = if (ivHex != null) hexToBytes(ivHex!!) else sequenceIv(mediaSeq + i)
                    val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
                    cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), IvParameterSpec(iv))
                    data = cipher.doFinal(data)
                }
                out.write(data)
                updateProgress(trackId, 5 + (90 * (i + 1) / segments.size))
            }
        }
    }

    private fun sequenceIv(seq: Long): ByteArray {
        val iv = ByteArray(16)
        var s = seq
        for (b in 15 downTo 0) {
            iv[b] = (s and 0xFF).toByte()
            s = s ushr 8
        }
        return iv
    }

    private fun hexToBytes(hex: String): ByteArray {
        val h = if (hex.length % 2 == 1) "0$hex" else hex
        val out = ByteArray(h.length / 2)
        for (i in out.indices) {
            out[i] = h.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }

    // ------------------------------------------------------------------
    // Индекс (index.json)
    // ------------------------------------------------------------------

    private fun loadIndex() {
        try {
            val f = indexFile()
            if (!f.exists()) return
            val arr = JsonParser.parseString(f.readText()).asJsonArray
            val loaded = HashMap<Long, DownloadState>()
            for (el in arr) {
                val o = el.asJsonObject
                val id = o.get("trackId")?.asLong ?: continue
                val path = o.get("filePath")?.asString ?: continue
                val file = File(path)
                if (!file.exists()) continue
                loaded[id] = DownloadState(
                    trackId = id,
                    status = DownloadStatus.COMPLETED,
                    progress = 100,
                    title = o.get("title")?.asString ?: "",
                    artist = o.get("artist")?.asString ?: "",
                    ownerId = o.get("ownerId")?.asLong ?: 0L,
                    duration = o.get("duration")?.asInt ?: 0,
                    albumThumb = o.get("albumThumb")?.takeIf { !it.isJsonNull }?.asString,
                    accessKey = o.get("accessKey")?.takeIf { !it.isJsonNull }?.asString,
                    filePath = path,
                    fileSize = file.length(),
                    downloadedAt = o.get("downloadedAt")?.asLong ?: 0L,
                )
            }
            _downloads.update { it + loaded }
        } catch (e: Exception) {
            Log.w(TAG, "loadIndex failed: ${e.message}")
        }
    }

    private fun saveIndex() {
        val arr = JsonArray()
        for (st in _downloads.value.values) {
            if (st.status != DownloadStatus.COMPLETED) continue
            val o = JsonObject()
            o.addProperty("trackId", st.trackId)
            o.addProperty("ownerId", st.ownerId)
            o.addProperty("title", st.title)
            o.addProperty("artist", st.artist)
            o.addProperty("duration", st.duration)
            o.addProperty("albumThumb", st.albumThumb)
            o.addProperty("accessKey", st.accessKey)
            o.addProperty("filePath", st.filePath)
            o.addProperty("fileSize", st.fileSize)
            o.addProperty("downloadedAt", st.downloadedAt)
            arr.add(o)
        }
        indexFile().writeText(arr.toString())
    }

    /** VkTrack из скачанного состояния с локальным file:// URL (для офлайн-плеера). */
    fun toLocalTrack(st: DownloadState): VkTrack? {
        val f = st.filePath?.let { File(it) } ?: return null
        if (!f.exists()) return null
        return VkTrack(
            id = st.trackId,
            ownerId = st.ownerId,
            artist = st.artist,
            title = st.title,
            duration = st.duration,
            url = Uri.fromFile(f).toString(),
            albumThumb = st.albumThumb,
            accessKey = st.accessKey,
        )
    }
}
