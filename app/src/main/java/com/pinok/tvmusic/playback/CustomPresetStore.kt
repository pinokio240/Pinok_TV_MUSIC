package com.pinok.tvmusic.playback

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Immutable
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/** Пользовательский пресет — полный снимок состояния [AudioEffectsEngine] (порт из PinoK_1). */
@Immutable
data class CustomPreset(
    val id: Long,
    val name: String,
    val eqBands: List<Short>,
    val eqEnabled: Boolean,
    val bassEnabled: Boolean,
    val bassStrength: Int,
    val virtEnabled: Boolean,
    val virtStrength: Int,
    val loudEnabled: Boolean,
    val loudGainmB: Int,
    val reverbEnabled: Boolean,
    val reverbPreset: Int,
    val createdAt: Long,
)

/** JSON-хранилище пользовательских пресетов: filesDir/equalizer/custom_presets.json. */
object CustomPresetStore {
    private const val TAG = "CustomPresetStore"
    private const val DIR_NAME = "equalizer"
    private const val FILE_NAME = "custom_presets.json"

    private val lock = Any()
    private val dirty = AtomicBoolean(false)
    private val gson = Gson()
    private val typeToken = object : TypeToken<List<CustomPreset>>() {}.type

    private var appContext: Context? = null
    @Volatile private var presets: List<CustomPreset> = emptyList()
    @Volatile private var nextId: Long = 1L
    @Volatile private var loaded: Boolean = false

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private fun file(): File? {
        val ctx = appContext ?: return null
        val dir = File(ctx.filesDir, DIR_NAME).apply { if (!exists()) mkdirs() }
        return File(dir, FILE_NAME)
    }

    private fun loadIfNeeded() {
        if (loaded) return
        val f = file()
        if (f == null || !f.exists()) {
            loaded = true
            return
        }
        try {
            val json = f.readText()
            if (json.isNotBlank()) {
                val parsed = gson.fromJson<List<CustomPreset>>(json, typeToken) ?: emptyList()
                presets = parsed.filter { it.name.isNotBlank() && it.eqBands.isNotEmpty() }
                nextId = (presets.maxOfOrNull { it.id } ?: 0L) + 1L
            }
        } catch (e: Exception) {
            Log.w(TAG, "load failed: ${e.message}")
            presets = emptyList()
            nextId = 1L
        }
        loaded = true
    }

    fun list(): List<CustomPreset> = synchronized(lock) {
        loadIfNeeded()
        presets.sortedBy { it.createdAt }
    }

    fun upsert(
        name: String,
        eqBands: List<Short>,
        eqEnabled: Boolean,
        bassEnabled: Boolean,
        bassStrength: Int,
        virtEnabled: Boolean,
        virtStrength: Int,
        loudEnabled: Boolean,
        loudGainmB: Int,
        reverbEnabled: Boolean,
        reverbPreset: Int,
        existingId: Long = 0L,
    ): Long = synchronized(lock) {
        loadIfNeeded()
        val id = if (existingId != 0L) existingId else nextId++
        val preset = CustomPreset(
            id = id,
            name = name.trim().ifBlank { "Пресет $id" },
            eqBands = eqBands,
            eqEnabled = eqEnabled,
            bassEnabled = bassEnabled,
            bassStrength = bassStrength.coerceIn(0, 1000),
            virtEnabled = virtEnabled,
            virtStrength = virtStrength.coerceIn(0, 1000),
            loudEnabled = loudEnabled,
            loudGainmB = loudGainmB.coerceIn(0, 1500),
            reverbEnabled = reverbEnabled,
            reverbPreset = reverbPreset.coerceIn(0, 6),
            createdAt = System.currentTimeMillis(),
        )
        val mutable = presets.toMutableList()
        val idx = mutable.indexOfFirst { it.id == id }
        if (idx >= 0) mutable[idx] = preset else mutable.add(preset)
        presets = mutable
        dirty.set(true)
        flush()
        id
    }

    fun delete(id: Long): Boolean = synchronized(lock) {
        loadIfNeeded()
        val mutable = presets.toMutableList()
        val removed = mutable.removeAll { it.id == id }
        if (removed) {
            presets = mutable
            dirty.set(true)
            flush()
        }
        removed
    }

    fun clearAll() = synchronized(lock) {
        presets = emptyList()
        nextId = 1L
        dirty.set(true)
        flush()
        Unit
    }

    private fun flush() {
        if (!dirty.compareAndSet(true, false)) return
        val f = file() ?: return
        try {
            f.writeText(gson.toJson(presets))
        } catch (e: Exception) {
            Log.w(TAG, "flush failed: ${e.message}")
            dirty.set(true)
        }
    }
}
