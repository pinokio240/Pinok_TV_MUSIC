package com.pinok.tvmusic.playback

import android.content.Context
import android.content.SharedPreferences
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.PresetReverb
import android.media.audiofx.Virtualizer
import android.os.Build
import android.util.Log
import com.pinok.tvmusic.data.EqualizerPreset

/**
 * Движок аудио-эффектов — порт `AudioEffectsEngine` из PinoK_1.
 * Держит 5 эффектов на audio session ExoPlayer:
 * Equalizer (9 полос), BassBoost, Virtualizer, PresetReverb (AUX), LoudnessEnhancer.
 * Настройки хранятся в SharedPreferences("equalizer") под теми же ключами, что в PinoK_1.
 */
@Suppress("DEPRECATION")
object AudioEffectsEngine {
    private const val TAG = "AudioEffectsEngine"
    private const val PREFS = "equalizer"

    const val PREF_EQ_ENABLED = "eq_enabled"
    const val PREF_EQ_PRESET = "eq_preset"
    const val PREF_EQ_BANDS = "eq_bands"
    const val PREF_BASS_ENABLED = "bb_switch"
    const val PREF_BASS_STRENGTH = "bb_slider"
    const val PREF_VIRT_ENABLED = "vir_switch"
    const val PREF_VIRT_STRENGTH = "vir_slider"
    const val PREF_LOUD_ENABLED = "loud_switch"
    const val PREF_LOUD_GAIN = "loud_slider"
    const val PREF_REVERB_ENABLED = "reverb_switch"
    const val PREF_REVERB_PRESET = "reverb_preset"

    val reverbPresetNames = listOf(
        "Без реверба", "Большая комната", "Средняя комната", "Малая комната",
        "Большой зал", "Средний зал", "Пластина",
    )

    /** Вызывается из PlaybackManager: привязать PresetReverb как AUX к ExoPlayer. */
    @Volatile
    var reverbAuxHook: (() -> Unit)? = null

    private var appContext: Context? = null
    private val lock = Any()

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var reverb: PresetReverb? = null
    private var loudness: LoudnessEnhancer? = null

    @Volatile
    var attachedSessionId: Int = 0
        private set

    @Volatile
    var currentPresetName: String? = null
        private set

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private fun prefs(): SharedPreferences? = appContext?.getSharedPreferences(PREFS, 0)

    // ─── Persistence ────────────────────────────────────────────
    private fun loadEqEnabled() = prefs()?.getBoolean(PREF_EQ_ENABLED, false) ?: false
    private fun loadEqPreset() = prefs()?.getString(PREF_EQ_PRESET, null)
    private fun loadEqBands(): List<Short> =
        prefs()?.getString(PREF_EQ_BANDS, null)?.split(",")?.mapNotNull { it.toShortOrNull() } ?: emptyList()
    private fun loadBassEnabled() = prefs()?.getBoolean(PREF_BASS_ENABLED, false) ?: false
    private fun loadBassStrength() = prefs()?.getInt(PREF_BASS_STRENGTH, 0) ?: 0
    private fun loadVirtEnabled() = prefs()?.getBoolean(PREF_VIRT_ENABLED, false) ?: false
    private fun loadVirtStrength() = prefs()?.getInt(PREF_VIRT_STRENGTH, 0) ?: 0
    private fun loadLoudEnabled() = prefs()?.getBoolean(PREF_LOUD_ENABLED, false) ?: false
    private fun loadLoudGain() = prefs()?.getInt(PREF_LOUD_GAIN, 0) ?: 0
    private fun loadReverbEnabled() = prefs()?.getBoolean(PREF_REVERB_ENABLED, false) ?: false
    private fun loadReverbPreset() = prefs()?.getInt(PREF_REVERB_PRESET, 0) ?: 0

    private fun edit(block: SharedPreferences.Editor.() -> Unit) {
        prefs()?.edit()?.apply(block)?.apply()
    }

    // ─── Lifecycle ──────────────────────────────────────────────
    /** Привязать эффекты к сессии ExoPlayer (идемпотентно). */
    fun attach(sessionId: Int) {
        synchronized(lock) {
            if (sessionId == 0) return
            if (attachedSessionId == sessionId && equalizer != null) return
            releaseInternal()
            createEffects(sessionId)
            attachedSessionId = sessionId
            restoreSettings()
        }
    }

    fun release() {
        synchronized(lock) { releaseInternal() }
    }

    private fun releaseInternal() {
        releaseEffect(equalizer); equalizer = null
        releaseEffect(bassBoost); bassBoost = null
        releaseEffect(virtualizer); virtualizer = null
        releaseEffect(reverb); reverb = null
        releaseEffect(loudness); loudness = null
        attachedSessionId = 0
    }

    private fun releaseEffect(effect: android.media.audiofx.AudioEffect?) {
        val e = effect ?: return
        try {
            e.enabled = false
            e.release()
        } catch (_: Exception) {
        }
    }

    private fun createEffects(sessionId: Int) {
        try { equalizer = Equalizer(0, sessionId) } catch (e: Exception) { Log.w(TAG, "Equalizer init failed: ${e.message}") }
        try { bassBoost = BassBoost(0, sessionId) } catch (e: Exception) { Log.w(TAG, "BassBoost init failed: ${e.message}") }
        try { virtualizer = Virtualizer(0, sessionId) } catch (e: Exception) { Log.w(TAG, "Virtualizer init failed: ${e.message}") }
        try { reverb = PresetReverb(0, sessionId) } catch (e: Exception) { Log.w(TAG, "PresetReverb init failed: ${e.message}") }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            try { loudness = LoudnessEnhancer(sessionId) } catch (e: Exception) { Log.w(TAG, "LoudnessEnhancer init failed: ${e.message}") }
        }
    }

    private fun restoreSettings() {
        equalizer?.let { eq ->
            try {
                val savedPreset = loadEqPreset()
                val savedBands = loadEqBands()
                val preset = savedPreset?.let { n -> EqualizerPreset.ALL.find { it.name == n } }
                if (preset != null) {
                    applyPresetBands(eq, preset.bands)
                    currentPresetName = preset.name
                } else if (savedBands.isNotEmpty()) {
                    applyBandsList(eq, savedBands)
                    currentPresetName = null
                } else {
                    currentPresetName = EqualizerPreset.DEFAULT.name
                }
                eq.enabled = loadEqEnabled()
            } catch (e: Exception) { Log.w(TAG, "restore eq: ${e.message}") }
        }
        bassBoost?.let { try { it.setStrength(loadBassStrength().coerceIn(0, 1000).toShort()); it.enabled = loadBassEnabled() } catch (_: Exception) {} }
        virtualizer?.let { try { it.setStrength(loadVirtStrength().coerceIn(0, 1000).toShort()); it.enabled = loadVirtEnabled() } catch (_: Exception) {} }
        reverb?.let { try { it.setPreset(loadReverbPreset().coerceIn(0, 6).toShort()); it.enabled = loadReverbEnabled() } catch (_: Exception) {} }
        loudness?.let { try { it.setTargetGain(loadLoudGain().coerceIn(0, 1500)); it.enabled = loadLoudEnabled() } catch (_: Exception) {} }
        runCatching { reverbAuxHook?.invoke() }
    }

    // ─── Equalizer ──────────────────────────────────────────────
    private fun applyPresetBands(eq: Equalizer, bandsDb: List<Float>) {
        val upper = minOf(bandsDb.lastIndex, eq.numberOfBands.toInt() - 1)
        for (i in 0..upper) eq.setBandLevel(i.toShort(), (bandsDb[i] * 100).toInt().toShort())
    }

    private fun applyBandsList(eq: Equalizer, bandsMB: List<Short>) {
        val upper = minOf(bandsMB.lastIndex, eq.numberOfBands.toInt() - 1)
        for (i in 0..upper) eq.setBandLevel(i.toShort(), bandsMB[i])
    }

    fun setEqEnabled(on: Boolean) = synchronized(lock) {
        edit { putBoolean(PREF_EQ_ENABLED, on) }
        equalizer?.let { try { it.enabled = on } catch (_: Exception) {} }
    }

    fun isSavedEqEnabled(): Boolean = loadEqEnabled()

    fun setBand(bandIndex: Int, gainMilliBels: Short) {
        if (bandIndex < 0) return
        synchronized(lock) {
            currentPresetName = null
            val current = loadEqBands().toMutableList()
            while (current.size <= bandIndex) current.add(0.toShort())
            current[bandIndex] = gainMilliBels
            edit {
                putString(PREF_EQ_BANDS, current.joinToString(","))
                remove(PREF_EQ_PRESET)
            }
            val eq = equalizer
            if (eq != null) {
                try {
                    if (bandIndex < eq.numberOfBands.toInt()) eq.setBandLevel(bandIndex.toShort(), gainMilliBels)
                } catch (_: Exception) {}
            }
        }
    }

    fun applyPreset(preset: EqualizerPreset) = synchronized(lock) {
        equalizer?.let { try { applyPresetBands(it, preset.bands) } catch (_: Exception) {} }
        currentPresetName = preset.name
        val mB = preset.bands.map { (it * 100).toInt().toShort() }
        edit {
            putString(PREF_EQ_PRESET, preset.name)
            putString(PREF_EQ_BANDS, mB.joinToString(","))
        }
    }

    fun getSavedBands(): List<Short> = loadEqBands()
    fun getSavedPresetName(): String? = loadEqPreset()
    /** 9 полос в dB (из сохранённых, недостающие — 0). */
    fun getBandsDb(): List<Float> {
        val saved = loadEqBands()
        return List(EqualizerPreset.FREQUENCY_LABELS.size) { i -> (saved.getOrNull(i) ?: 0) / 100f }
    }

    // ─── BassBoost ──────────────────────────────────────────────
    fun setBassBoostEnabled(on: Boolean) = synchronized(lock) {
        edit { putBoolean(PREF_BASS_ENABLED, on) }
        bassBoost?.let { try { it.enabled = on } catch (_: Exception) {} }
    }
    fun isBassBoostSavedEnabled(): Boolean = loadBassEnabled()
    fun setBassBoostStrength(strength: Int) = synchronized(lock) {
        val v = strength.coerceIn(0, 1000)
        edit { putInt(PREF_BASS_STRENGTH, v) }
        bassBoost?.let { try { it.setStrength(v.toShort()) } catch (_: Exception) {} }
    }
    fun getBassBoostStrength(): Int = loadBassStrength()

    // ─── Virtualizer ────────────────────────────────────────────
    fun setVirtualizerEnabled(on: Boolean) = synchronized(lock) {
        edit { putBoolean(PREF_VIRT_ENABLED, on) }
        virtualizer?.let { try { it.enabled = on } catch (_: Exception) {} }
    }
    fun isVirtualizerSavedEnabled(): Boolean = loadVirtEnabled()
    fun setVirtualizerStrength(strength: Int) = synchronized(lock) {
        val v = strength.coerceIn(0, 1000)
        edit { putInt(PREF_VIRT_STRENGTH, v) }
        virtualizer?.let { try { it.setStrength(v.toShort()) } catch (_: Exception) {} }
    }
    fun getVirtualizerStrength(): Int = loadVirtStrength()

    // ─── PresetReverb (AUX) ─────────────────────────────────────
    val reverbEffectId: Int get() = synchronized(lock) { reverb?.id ?: 0 }

    fun setReverbEnabled(on: Boolean) = synchronized(lock) {
        edit { putBoolean(PREF_REVERB_ENABLED, on) }
        reverb?.let { try { it.enabled = on } catch (_: Exception) {} }
        runCatching { reverbAuxHook?.invoke() }
    }
    fun isReverbSavedEnabled(): Boolean = loadReverbEnabled()
    fun setReverbPreset(preset: Int) = synchronized(lock) {
        val v = preset.coerceIn(0, 6)
        edit { putInt(PREF_REVERB_PRESET, v) }
        reverb?.let { try { it.setPreset(v.toShort()) } catch (_: Exception) {} }
    }
    fun getReverbPreset(): Int = loadReverbPreset()

    // ─── LoudnessEnhancer ───────────────────────────────────────
    fun setLoudnessEnabled(on: Boolean) = synchronized(lock) {
        edit { putBoolean(PREF_LOUD_ENABLED, on) }
        loudness?.let { try { it.enabled = on } catch (_: Exception) {} }
    }
    fun isLoudnessSavedEnabled(): Boolean = loadLoudEnabled()
    fun setLoudnessTargetGain(gainmB: Int) = synchronized(lock) {
        val v = gainmB.coerceIn(0, 1500)
        edit { putInt(PREF_LOUD_GAIN, v) }
        loudness?.let { try { it.setTargetGain(v) } catch (_: Exception) {} }
    }
    fun getLoudnessTargetGain(): Int = loadLoudGain()

    // ─── Custom presets ─────────────────────────────────────────
    fun applyCustomPreset(preset: CustomPreset) = synchronized(lock) {
        equalizer?.let { eq ->
            try {
                val upper = minOf(preset.eqBands.lastIndex, eq.numberOfBands.toInt() - 1)
                for (i in 0..upper) eq.setBandLevel(i.toShort(), preset.eqBands[i])
                eq.enabled = preset.eqEnabled
            } catch (_: Exception) {}
        }
        bassBoost?.let { try { it.setStrength(preset.bassStrength.coerceIn(0, 1000).toShort()); it.enabled = preset.bassEnabled } catch (_: Exception) {} }
        virtualizer?.let { try { it.setStrength(preset.virtStrength.coerceIn(0, 1000).toShort()); it.enabled = preset.virtEnabled } catch (_: Exception) {} }
        loudness?.let { try { it.setTargetGain(preset.loudGainmB.coerceIn(0, 1500)); it.enabled = preset.loudEnabled } catch (_: Exception) {} }
        reverb?.let { try { it.setPreset(preset.reverbPreset.coerceIn(0, 6).toShort()); it.enabled = preset.reverbEnabled } catch (_: Exception) {} }
        currentPresetName = preset.name
        edit {
            putBoolean(PREF_EQ_ENABLED, preset.eqEnabled)
            putString(PREF_EQ_PRESET, preset.name)
            putString(PREF_EQ_BANDS, preset.eqBands.joinToString(","))
            putBoolean(PREF_BASS_ENABLED, preset.bassEnabled)
            putInt(PREF_BASS_STRENGTH, preset.bassStrength.coerceIn(0, 1000))
            putBoolean(PREF_VIRT_ENABLED, preset.virtEnabled)
            putInt(PREF_VIRT_STRENGTH, preset.virtStrength.coerceIn(0, 1000))
            putBoolean(PREF_LOUD_ENABLED, preset.loudEnabled)
            putInt(PREF_LOUD_GAIN, preset.loudGainmB.coerceIn(0, 1500))
            putBoolean(PREF_REVERB_ENABLED, preset.reverbEnabled)
            putInt(PREF_REVERB_PRESET, preset.reverbPreset.coerceIn(0, 6))
        }
        runCatching { reverbAuxHook?.invoke() }
    }

    fun snapshotCustomPreset(name: String, id: Long = 0L): CustomPreset {
        val bands = loadEqBands().ifEmpty {
            val pn = loadEqPreset()
            EqualizerPreset.ALL.find { it.name == pn }?.bands?.map { (it * 100).toInt().toShort() }
                ?: List(EqualizerPreset.FREQUENCY_LABELS.size) { 0.toShort() }
        }
        return CustomPreset(
            id = id,
            name = name,
            eqBands = bands,
            eqEnabled = loadEqEnabled(),
            bassEnabled = loadBassEnabled(),
            bassStrength = loadBassStrength(),
            virtEnabled = loadVirtEnabled(),
            virtStrength = loadVirtStrength(),
            loudEnabled = loadLoudEnabled(),
            loudGainmB = loadLoudGain(),
            reverbEnabled = loadReverbEnabled(),
            reverbPreset = loadReverbPreset(),
            createdAt = System.currentTimeMillis(),
        )
    }

    // ─── Availability (после attach) ────────────────────────────
    fun isBassBoostAvailable(): Boolean = synchronized(lock) { bassBoost != null }
    fun isVirtualizerAvailable(): Boolean = synchronized(lock) { virtualizer != null }
    fun isReverbAvailable(): Boolean = synchronized(lock) { reverb != null }
    fun isLoudnessAvailable(): Boolean = synchronized(lock) { loudness != null }

    fun isAttached(): Boolean = attachedSessionId != 0
}
