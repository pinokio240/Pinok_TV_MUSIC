package com.pinok.tvmusic.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pinok.tvmusic.data.EqualizerPreset
import com.pinok.tvmusic.playback.AudioEffectsEngine
import com.pinok.tvmusic.playback.CustomPresetStore
import com.pinok.tvmusic.ui.FocusBridge
import com.pinok.tvmusic.ui.components.TvKeyboard
import com.pinok.tvmusic.ui.isActivationKey
import com.pinok.tvmusic.ui.theme.SurfaceDark
import com.pinok.tvmusic.ui.theme.SurfaceDark2
import com.pinok.tvmusic.ui.theme.TextPrimary
import com.pinok.tvmusic.ui.theme.TextSecondary
import com.pinok.tvmusic.ui.theme.VkBlue
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private fun formatDb(v: Float): String = "%+.1f дБ".format(v)

/**
 * Эквалайзер — порт экрана PinoK_1 EqualizerScreen для TV-пульта:
 *  - мастер-переключатель; пресеты — в выпадающем списке;
 *  - 9 полос — настоящие горизонтальные ползунки: стрелки ←/→ меняют
 *    значение на 0.5 дБ (тап/мышь — тоже), диапазон ±15 дБ;
 *  - BassBoost, Virtualizer, PresetReverb, LoudnessEnhancer;
 *  - свои пресеты: сохранить / применить / удалить (в выпадающем списке).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EqualizerScreen() {
    val firstFr = remember { FocusRequester() }
    val kbFr = remember { FocusRequester() }
    val presetMenuFr = remember { FocusRequester() }

    var masterOn by remember { mutableStateOf(AudioEffectsEngine.isSavedEqEnabled()) }
    var presetName by remember { mutableStateOf(AudioEffectsEngine.getSavedPresetName()?.takeIf { it.isNotBlank() }) }
    var bands by remember { mutableStateOf(AudioEffectsEngine.getBandsDb()) }
    var customPresets by remember { mutableStateOf(CustomPresetStore.list()) }

    var bassOn by remember { mutableStateOf(AudioEffectsEngine.isBassBoostSavedEnabled()) }
    var bassStr by remember { mutableStateOf(AudioEffectsEngine.getBassBoostStrength()) }
    var virtOn by remember { mutableStateOf(AudioEffectsEngine.isVirtualizerSavedEnabled()) }
    var virtStr by remember { mutableStateOf(AudioEffectsEngine.getVirtualizerStrength()) }
    var reverbOn by remember { mutableStateOf(AudioEffectsEngine.isReverbSavedEnabled()) }
    var reverbPreset by remember { mutableStateOf(AudioEffectsEngine.getReverbPreset()) }
    var loudOn by remember { mutableStateOf(AudioEffectsEngine.isLoudnessSavedEnabled()) }
    var loudGain by remember { mutableStateOf(AudioEffectsEngine.getLoudnessTargetGain()) }

    var showSave by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var presetMenuOpen by remember { mutableStateOf(false) }
    var menuFocusAcquired by remember { mutableStateOf(false) }
    var mainFocusAcquired by remember { mutableStateOf(false) }

    fun refreshFromEngine() {
        masterOn = AudioEffectsEngine.isSavedEqEnabled()
        presetName = AudioEffectsEngine.getSavedPresetName()?.takeIf { it.isNotBlank() }
        bands = AudioEffectsEngine.getBandsDb()
        bassOn = AudioEffectsEngine.isBassBoostSavedEnabled()
        bassStr = AudioEffectsEngine.getBassBoostStrength()
        virtOn = AudioEffectsEngine.isVirtualizerSavedEnabled()
        virtStr = AudioEffectsEngine.getVirtualizerStrength()
        reverbOn = AudioEffectsEngine.isReverbSavedEnabled()
        reverbPreset = AudioEffectsEngine.getReverbPreset()
        loudOn = AudioEffectsEngine.isLoudnessSavedEnabled()
        loudGain = AudioEffectsEngine.getLoudnessTargetGain()
        customPresets = CustomPresetStore.list()
    }

    fun applyBuiltIn(p: EqualizerPreset) {
        AudioEffectsEngine.applyPreset(p)
        if (!masterOn) {
            masterOn = true
            AudioEffectsEngine.setEqEnabled(true)
        }
        presetName = p.name
        bands = AudioEffectsEngine.getBandsDb()
        presetMenuOpen = false
    }

    // Начальный фокус на экране / возврат из меню и диалога.
    LaunchedEffect(presetMenuOpen, showSave) {
        if (presetMenuOpen) {
            repeat(20) {
                if (menuFocusAcquired) return@LaunchedEffect
                runCatching { presetMenuFr.requestFocus() }
                delay(100)
            }
        } else if (!showSave) {
            mainFocusAcquired = false
            delay(100)
            repeat(15) {
                if (mainFocusAcquired) return@LaunchedEffect
                runCatching { firstFr.requestFocus() }
                delay(100)
            }
        }
    }
    DisposableEffect(Unit) {
        FocusBridge.requestContentFocus = { runCatching { firstFr.requestFocus() } }
        onDispose { FocusBridge.requestContentFocus = null }
    }

    // ─── Ввод имени своего пресета ──────────────────────────────
    if (showSave) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text("Сохранить пресет", color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceDark)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        newName.ifBlank { "Название пресета" },
                        color = if (newName.isBlank()) TextSecondary else TextPrimary,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(6.dp))
                EqChip("⌫") { if (newName.isNotEmpty()) newName = newName.dropLast(1) }
                Spacer(Modifier.width(6.dp))
                EqChip("Готово", primary = true, icon = Icons.Rounded.Check) {
                    val name = newName.trim().ifBlank { "Мой пресет ${CustomPresetStore.list().size + 1}" }
                    val snap = AudioEffectsEngine.snapshotCustomPreset(name)
                    CustomPresetStore.upsert(
                        name = snap.name,
                        eqBands = snap.eqBands,
                        eqEnabled = snap.eqEnabled,
                        bassEnabled = snap.bassEnabled,
                        bassStrength = snap.bassStrength,
                        virtEnabled = snap.virtEnabled,
                        virtStrength = snap.virtStrength,
                        loudEnabled = snap.loudEnabled,
                        loudGainmB = snap.loudGainmB,
                        reverbEnabled = snap.reverbEnabled,
                        reverbPreset = snap.reverbPreset,
                    )
                    presetName = snap.name
                    customPresets = CustomPresetStore.list()
                    showSave = false
                }
                Spacer(Modifier.width(6.dp))
                EqChip("Отмена", icon = Icons.Rounded.Close) { showSave = false }
            }
            Spacer(Modifier.height(6.dp))
            TvKeyboard(
                onKey = { key ->
                    when (key) {
                        "␣" -> if (newName.length < 40) newName += " "
                        else -> if (newName.length < 40) newName += key
                    }
                },
                focusRequester = kbFr,
                keyHeight = 32.dp,
            )
        }
        LaunchedEffect(Unit) { runCatching { kbFr.requestFocus() } }
        return
    }

    // ─── Выпадающий список пресетов ─────────────────────────────
    if (presetMenuOpen) {
        DisposableEffect(Unit) {
            val prev = FocusBridge.requestContentFocus
            FocusBridge.requestContentFocus = { runCatching { presetMenuFr.requestFocus() } }
            onDispose { FocusBridge.requestContentFocus = prev }
        }
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                EqChip(
                    "← Назад",
                    focusRequester = presetMenuFr,
                    onFocusedChange = { if (it) menuFocusAcquired = true },
                ) { presetMenuOpen = false }
                Spacer(Modifier.width(10.dp))
                Text("Выбор пресета", color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(6.dp))
            SectionTitle("Встроенные")
            EqualizerPreset.ALL.forEach { p ->
                PresetRow(
                    name = p.name,
                    selected = presetName == p.name,
                    onClick = { applyBuiltIn(p) },
                )
            }
            Spacer(Modifier.height(6.dp))
            SectionTitle("Мои пресеты")
            if (customPresets.isEmpty()) {
                Text(
                    "Своих пресетов пока нет — настройте полосы и нажмите «Сохранить пресет».",
                    color = TextSecondary,
                    fontSize = 13.sp,
                )
            } else {
                customPresets.forEach { c ->
                    PresetRow(
                        name = c.name,
                        selected = presetName == c.name,
                        onClick = {
                            AudioEffectsEngine.applyCustomPreset(c)
                            refreshFromEngine()
                            presetMenuOpen = false
                        },
                        onDelete = {
                            CustomPresetStore.delete(c.id)
                            customPresets = CustomPresetStore.list()
                            if (presetName == c.name) presetName = AudioEffectsEngine.getSavedPresetName()
                        },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
        return
    }

    // ─── Основной экран ─────────────────────────────────────────
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        // Шапка: заголовок + мастер-переключатель.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Эквалайзер",
                    color = TextPrimary,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    presetName ?: "Пользовательский",
                    color = VkBlue,
                    fontSize = 13.sp,
                )
            }
            EqChip(
                if (masterOn) "Эквалайзер: вкл" else "Эквалайзер: выкл",
                primary = masterOn,
                icon = if (masterOn) Icons.Rounded.Check else Icons.Rounded.Close,
                focusRequester = firstFr,
                onFocusedChange = { if (it) mainFocusAcquired = true },
            ) {
                masterOn = !masterOn
                AudioEffectsEngine.setEqEnabled(masterOn)
            }
        }
        Spacer(Modifier.height(8.dp))

        // Пресеты — выпадающий список + сохранение своего пресета.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            EqChip(
                "Пресет: ${presetName ?: "Пользовательский"}",
                primary = true,
                icon = Icons.Rounded.ArrowDropDown,
            ) {
                customPresets = CustomPresetStore.list()
                presetMenuOpen = true
            }
            EqChip("Сохранить пресет", icon = Icons.Rounded.Save) {
                newName = ""
                showSave = true
            }
        }
        Spacer(Modifier.height(10.dp))

        // Полосы EQ: горизонтальные ползунки, стрелки ←/→ меняют значение.
        SectionTitle("Полосы (ползунки, ← → меняют значение, шаг 0.5 дБ)")
        EqualizerPreset.FREQUENCY_LABELS.forEachIndexed { i, freq ->
            BandSliderRow(
                frequency = freq,
                value = bands.getOrElse(i) { 0f },
                onChange = { v ->
                    val nv = v.coerceIn(-15f, 15f)
                    bands = bands.toMutableList().also { it[i] = nv }
                    AudioEffectsEngine.setBand(i, (nv * 100).roundToInt().toShort())
                    presetName = null
                },
            )
        }
        Spacer(Modifier.height(10.dp))

        // BassBoost.
        SectionTitle("BassBoost (низкие частоты, 0..1000)")
        EffectRow(
            on = bassOn,
            onToggle = {
                bassOn = !bassOn
                AudioEffectsEngine.setBassBoostEnabled(bassOn)
            },
            valueText = "$bassStr",
            onMinus = {
                bassStr = (bassStr - 100).coerceIn(0, 1000)
                AudioEffectsEngine.setBassBoostStrength(bassStr)
            },
            onPlus = {
                bassStr = (bassStr + 100).coerceIn(0, 1000)
                AudioEffectsEngine.setBassBoostStrength(bassStr)
            },
        )

        // Virtualizer.
        SectionTitle("Virtualizer (пространственный эффект, 0..1000)")
        EffectRow(
            on = virtOn,
            onToggle = {
                virtOn = !virtOn
                AudioEffectsEngine.setVirtualizerEnabled(virtOn)
            },
            valueText = "$virtStr",
            onMinus = {
                virtStr = (virtStr - 100).coerceIn(0, 1000)
                AudioEffectsEngine.setVirtualizerStrength(virtStr)
            },
            onPlus = {
                virtStr = (virtStr + 100).coerceIn(0, 1000)
                AudioEffectsEngine.setVirtualizerStrength(virtStr)
            },
        )

        // LoudnessEnhancer.
        SectionTitle("LoudnessEnhancer (нормализация громкости, 0..+15 дБ)")
        EffectRow(
            on = loudOn,
            onToggle = {
                loudOn = !loudOn
                AudioEffectsEngine.setLoudnessEnabled(loudOn)
            },
            valueText = "%.1f дБ".format(loudGain / 100f),
            onMinus = {
                loudGain = (loudGain - 100).coerceIn(0, 1500)
                AudioEffectsEngine.setLoudnessTargetGain(loudGain)
            },
            onPlus = {
                loudGain = (loudGain + 100).coerceIn(0, 1500)
                AudioEffectsEngine.setLoudnessTargetGain(loudGain)
            },
        )

        // PresetReverb.
        SectionTitle("PresetReverb (реверберация)")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            EqChip(
                if (reverbOn) "Реверб: вкл" else "Реверб: выкл",
                active = reverbOn,
                icon = if (reverbOn) Icons.Rounded.Check else Icons.Rounded.Close,
            ) {
                reverbOn = !reverbOn
                AudioEffectsEngine.setReverbEnabled(reverbOn)
            }
            EqChip("Пресет: ${AudioEffectsEngine.reverbPresetNames.getOrElse(reverbPreset) { "Без реверба" }}") {
                reverbPreset = (reverbPreset + 1) % AudioEffectsEngine.reverbPresetNames.size
                AudioEffectsEngine.setReverbPreset(reverbPreset)
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

/**
 * Строка полосы эквалайзера: подпись частоты + горизонтальный ползунок.
 * Фокус — D-pad: ←/→ меняют значение на 0.5 дБ; тап/мышь по дорожке — сразу значение.
 */
@Composable
private fun BandSliderRow(
    frequency: String,
    value: Float,
    onChange: (Float) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown) {
                    when (e.key) {
                        Key.DirectionLeft -> {
                            onChange(value - 0.5f)
                            true
                        }
                        Key.DirectionRight -> {
                            onChange(value + 0.5f)
                            true
                        }
                        else -> false
                    }
                } else false
            }
            .focusable()
            .border(
                width = if (focused) 2.dp else 0.dp,
                color = if (focused) Color.White else Color.Transparent,
                shape = shape,
            )
            .clip(shape)
            .background(if (focused) SurfaceDark2 else Color.Transparent, shape)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            frequency,
            color = TextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(64.dp),
        )
        BoxWithConstraints(
            Modifier.weight(1f).height(26.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
            val fraction = ((value + 15f) / 30f).coerceIn(0f, 1f)
            // Дорожка.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(SurfaceDark),
            )
            // Заполненная часть (от центра ± или от левого края).
            Box(
                Modifier
                    .fillMaxWidth(fraction)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(VkBlue),
            )
            // Ползунок (thumb).
            Box(
                Modifier
                    .offset { IntOffset((widthPx * fraction - 9.dp.roundToPx()).toInt(), 0) }
                    .size(18.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color.White),
            )
            // Тап/мышь по дорожке — установить значение.
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(widthPx) {
                        detectTapGestures { pos ->
                            if (widthPx > 0f) {
                                val frac = (pos.x / widthPx).coerceIn(0f, 1f)
                                val raw = frac * 30f - 15f
                                onChange((raw * 2f).roundToInt() / 2f)
                            }
                        }
                    },
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            formatDb(value),
            color = if (value != 0f) VkBlue else TextSecondary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            modifier = Modifier.width(92.dp),
        )
    }
}

/** Строка пресета в выпадающем списке (вся строка — кнопка, справа «Удалить» у своих). */
@Composable
private fun PresetRow(
    name: String,
    selected: Boolean,
    onClick: () -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EqChip(
            name,
            active = selected,
            icon = if (selected) Icons.Rounded.Check else null,
            onClick = onClick,
        )
        if (onDelete != null) {
            Spacer(Modifier.width(6.dp))
            EqChip("Удалить", icon = Icons.Rounded.DeleteOutline, onClick = onDelete)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        color = TextSecondary,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EffectRow(
    on: Boolean,
    onToggle: () -> Unit,
    valueText: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        EqChip(
            if (on) "Вкл" else "Выкл",
            active = on,
            icon = if (on) Icons.Rounded.Check else Icons.Rounded.Close,
            onClick = onToggle,
        )
        EqChip("−", onClick = onMinus)
        Text(
            valueText,
            color = if (on) VkBlue else TextSecondary,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        EqChip("+", onClick = onPlus)
    }
}

/** Компактная кнопка экрана эквалайзера (D-pad + тач). */
@Composable
private fun EqChip(
    text: String,
    active: Boolean = false,
    primary: Boolean = false,
    icon: ImageVector? = null,
    focusRequester: FocusRequester? = null,
    onFocusedChange: ((Boolean) -> Unit)? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val base = when {
        primary -> VkBlue
        active -> VkBlue.copy(alpha = 0.55f)
        else -> SurfaceDark2
    }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val highlighted = focused || hovered
    // focusRequester — до clickable (focusable), иначе requestFocus() не находит цель.
    val withFr = Modifier
        .onFocusChanged {
            focused = it.isFocused
            onFocusedChange?.invoke(it.isFocused)
        }
        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
        .border(
            width = if (highlighted) 3.dp else 1.dp,
            color = if (highlighted) Color.White else Color.White.copy(alpha = 0.15f),
            shape = shape,
        )
        .clip(shape)
        .background(if (highlighted) base.copy(alpha = 1f) else base.copy(alpha = 0.85f), shape)
        .hoverable(interaction)
        .onPreviewKeyEvent { e ->
            if (isActivationKey(e.key)) {
                if (e.type == KeyEventType.KeyUp) onClick()
                true
            } else false
        }
        .clickable(interactionSource = interaction, indication = null, onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 9.dp)
    Row(
        withFr,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        Text(text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}
