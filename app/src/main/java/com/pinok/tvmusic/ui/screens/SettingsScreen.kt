package com.pinok.tvmusic.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.pinok.tvmusic.BuildConfig
import com.pinok.tvmusic.data.AppGraph
import com.pinok.tvmusic.data.BrowserHeaders
import com.pinok.tvmusic.data.EqualizerPreset
import com.pinok.tvmusic.data.SettingsBackup
import com.pinok.tvmusic.data.SettingsBackupFiles
import com.pinok.tvmusic.data.UiPrefs
import com.pinok.tvmusic.data.VkSession
import com.pinok.tvmusic.playback.AudioEffectsEngine
import com.pinok.tvmusic.playback.PlaybackManager
import com.pinok.tvmusic.ui.FocusBridge
import com.pinok.tvmusic.ui.components.TvKeyboard
import com.pinok.tvmusic.ui.theme.*
import com.pinok.tvmusic.ui.tvClickable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Настройки в стилистике PixelMusic-TV — разделы как в TvSettingsScreen:
 *  - «Звук и эквалайзер»: звуковой профиль (диалог: Bass Boost + пресеты → экран эквалайзера),
 *    таймер сна;
 *  - «Аккаунты и стриминг»: аккаунт VK (подключён/не подключён), выход;
 *  - «Интерфейс и предпочтения»: язык приложения (диалог выбора), приветственный экран, фон плеера;
 *  - «Аудиодвижок»: VK Audio Stream, скорость воспроизведения;
 *  - «Данные»: экспорт/импорт настроек и сессии (совместимо с PinoK);
 *  - «О приложении».
 */
@Composable
fun SettingsScreen(
    session: VkSession,
    onLogout: () -> Unit,
    onOpenEqualizer: () -> Unit = {},
    onOpenWelcome: () -> Unit = {},
    onOpenQrLogin: () -> Unit = {},
    onClose: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val firstFr = remember { FocusRequester() }
    val dialogFr = remember { FocusRequester() }
    val eqFirstFr = remember { FocusRequester() }
    val langFirstFr = remember { FocusRequester() }
    val importFirstFr = remember { FocusRequester() }

    var sleepDialog by remember { mutableStateOf(false) }
    var eqDialog by remember { mutableStateOf(false) }
    var languageDialog by remember { mutableStateOf(false) }
    var language by remember { mutableStateOf(UiPrefs.language) }
    var ambient by remember { mutableStateOf(UiPrefs.ambientBackground) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageOk by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    // #BACKUP-FILES: список найденных бэкапов для диалога импорта (null — диалог закрыт).
    var importCandidates by remember { mutableStateOf<List<SettingsBackupFiles.Candidate>?>(null) }

    // #BROWSER-HEADERS: диалог «Заголовки браузера» (перенос вкладки "headers" из PinoK_1).
    // headersEditKey == null — список 5 полей; иначе — редактирование выбранного поля.
    var headersDialog by remember { mutableStateOf(false) }
    var headersEditKey by remember { mutableStateOf<String?>(null) }
    var headersEditValue by remember { mutableStateOf("") }
    val headersFirstFr = remember { FocusRequester() }
    val headersKbFr = remember { FocusRequester() }

    // Звуковой профиль (как в PixelMusic-TV: Bass Boost + пресеты).
    var bassOn by remember { mutableStateOf(AudioEffectsEngine.isBassBoostSavedEnabled()) }
    var eqOn by remember { mutableStateOf(AudioEffectsEngine.isSavedEqEnabled()) }
    var eqPresetName by remember {
        mutableStateOf(AudioEffectsEngine.getSavedPresetName()?.takeIf { it.isNotBlank() })
    }

    val importOpen = importCandidates != null
    val anyDialog = sleepDialog || eqDialog || languageDialog || importOpen || headersDialog
    BackHandler(enabled = anyDialog) {
        when {
            headersDialog -> if (headersEditKey != null) headersEditKey = null else headersDialog = false
            sleepDialog -> sleepDialog = false
            eqDialog -> eqDialog = false
            languageDialog -> languageDialog = false
            importOpen -> importCandidates = null
        }
    }

    val sleepEndAt by PlaybackManager.sleepEndAtMs.collectAsStateWithLifecycle()
    val sleepAtTrackEnd by PlaybackManager.sleepAtTrackEnd.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    LaunchedEffect(sleepDialog, eqDialog, languageDialog, importOpen, headersDialog) {
        if (anyDialog) {
            // Диалог «Заголовки браузера» управляет фокусом сам (список полей / TvKeyboard).
            if (headersDialog) return@LaunchedEffect
            delay(120)
            repeat(15) {
                val fr = when {
                    sleepDialog -> dialogFr
                    eqDialog -> eqFirstFr
                    languageDialog -> langFirstFr
                    importOpen -> importFirstFr
                    else -> null
                }
                if (fr != null) runCatching { fr.requestFocus() }
                delay(100)
            }
        } else {
            repeat(10) {
                runCatching { firstFr.requestFocus() }
                delay(100)
            }
        }
    }
    // #BROWSER-HEADERS: фокус в списке полей диалога (при редактировании фокусом
    // управляет сам TvKeyboard через headersKbFr).
    LaunchedEffect(headersDialog, headersEditKey) {
        if (headersDialog && headersEditKey == null) {
            delay(120)
            repeat(15) {
                runCatching { headersFirstFr.requestFocus() }
                delay(100)
            }
        }
    }
    DisposableEffect(Unit) {
        FocusBridge.requestContentFocus = { runCatching { firstFr.requestFocus() } }
        onDispose { FocusBridge.requestContentFocus = null }
    }

    fun show(text: String, ok: Boolean) {
        message = text
        messageOk = ok
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    }

    /** Промежуточный тост о ходе импорта (короткий; итог показывается через [show]). */
    fun showImportProgress(text: String) {
        message = text
        messageOk = true
        Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    }

    // #BACKUP-FILES: экспорт/импорт БЕЗ SAF-пикера. На Android TV системного
    // выбора файлов (DocumentsUI) нет — запросы CREATE_DOCUMENT/OPEN_DOCUMENT
    // уходят в заглушку frameworkpackagestubs и сразу возвращают null. Поэтому:
    // экспорт пишет файл прямо в Download/PinokTV (или в папку приложения),
    // импорт сам ищет *.json там и даёт выбрать из списка.
    val doExport = {
        if (!busy) {
            busy = true
            scope.launch {
                val res = try {
                    withContext(Dispatchers.IO) {
                        val exported = SettingsBackup.export(
                            context = context,
                            store = AppGraph.store,
                            appVersion = "${BuildConfig.VERSION_NAME} (versionCode ${BuildConfig.VERSION_CODE})",
                        )
                        val name = "pinok_tv_music_" +
                            SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date()) + ".json"
                        val outcome = SettingsBackupFiles.export(context.applicationContext, exported.json, name)
                        if (outcome.ok) {
                            "Экспортировано: настроек ${exported.settingsCount}, сессия ${exported.sessionCount}, cookies ${exported.cookiesCount}\nФайл: ${outcome.location}"
                        } else {
                            "Экспорт не удался: ${outcome.error ?: "неизвестная ошибка"}"
                        }
                    }
                } catch (t: Throwable) {
                    "Экспорт не удался: ${t.message ?: t.javaClass.simpleName}"
                }
                busy = false
                show(res, res.startsWith("Экспортировано"))
            }
        }
    }

    val startImport: (SettingsBackupFiles.Candidate) -> Unit = { cand ->
        if (!busy) {
            busy = true
            scope.launch {
                showImportProgress("Импорт: читаем файл…")
                val text = try {
                    withContext(Dispatchers.IO) {
                        SettingsBackupFiles.readText(context.applicationContext, cand)
                    }
                } catch (t: Throwable) {
                    null
                }
                if (text.isNullOrBlank()) {
                    busy = false
                    show("Не удалось прочитать файл", false)
                    return@launch
                }
                // Ход восстановления: тост на каждом шаге (настройки → cookies → сессия).
                val result = SettingsBackup.import(context, AppGraph.store, text) { step ->
                    showImportProgress("Импорт: $step")
                }
                busy = false
                show(result.message, result.ok)
            }
        }
    }

    val scanAndShowImport: () -> Unit = {
        if (!busy) {
            busy = true
            scope.launch {
                val list = try {
                    withContext(Dispatchers.IO) {
                        SettingsBackupFiles.findBackups(context.applicationContext)
                    }
                } catch (t: Throwable) {
                    emptyList()
                }
                busy = false
                if (list.isEmpty()) {
                    show(
                        "Резервные копии не найдены. Сохраните экспорт в «${SettingsBackupFiles.FOLDER_DISPLAY}» " +
                            "или положите файл .json в папку приложения",
                        false,
                    )
                } else {
                    importCandidates = list
                }
            }
        }
    }

    // #SAF-BACKUP: дублирующие кнопки — выбор файла через системный диспетчер
    // файлов (SAF: CreateDocument для экспорта, OpenDocument для импорта).
    // Основные кнопки (MediaStore Download/PinokTV и папка приложения) остаются.
    val safExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(SettingsBackup.MIME_JSON),
    ) { uri ->
        if (uri != null && !busy) {
            busy = true
            scope.launch {
                val res = try {
                    withContext(Dispatchers.IO) {
                        val exported = SettingsBackup.export(
                            context = context,
                            store = AppGraph.store,
                            appVersion = "${BuildConfig.VERSION_NAME} (versionCode ${BuildConfig.VERSION_CODE})",
                        )
                        val out = context.applicationContext.contentResolver.openOutputStream(uri)
                            ?: error("нет доступа к выбранному файлу")
                        out.use {
                            it.write(exported.json.toByteArray(Charsets.UTF_8))
                            it.flush()
                        }
                        "Экспортировано: настроек ${exported.settingsCount}, сессия ${exported.sessionCount}, cookies ${exported.cookiesCount}\nФайл: выбранный файл"
                    }
                } catch (t: Throwable) {
                    "Экспорт не удался: ${t.message ?: t.javaClass.simpleName}"
                }
                busy = false
                show(res, res.startsWith("Экспортировано"))
            }
        }
    }
    val safImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null && !busy) {
            busy = true
            scope.launch {
                showImportProgress("Импорт: читаем файл…")
                val text = try {
                    withContext(Dispatchers.IO) {
                        context.applicationContext.contentResolver.openInputStream(uri)
                            ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    }
                } catch (t: Throwable) {
                    null
                }
                if (text.isNullOrBlank()) {
                    busy = false
                    show("Не удалось прочитать файл", false)
                    return@launch
                }
                val result = SettingsBackup.import(context, AppGraph.store, text) { step ->
                    showImportProgress("Импорт: $step")
                }
                busy = false
                show(result.message, result.ok)
            }
        }
    }

    // ─── Диалог «Заголовки браузера» (перенос вкладки "headers" из PinoK_1) ───
    if (headersDialog) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.75f)).padding(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .width(760.dp)
                    .fillMaxHeight(0.94f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(SurfaceDark)
                    .padding(16.dp),
            ) {
                Text("Заголовки браузера", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                val editKey = headersEditKey
                if (editKey == null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Browser headers для web.api.vk.ru (audio.* методы). VK WAF проверяет их наличие. " +
                            "Defaults — Chrome 156. Меняйте, если VK обновил требования (например Chrome 157).",
                        color = TextSecondary,
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                        BrowserHeaders.FIELDS.forEachIndexed { index, field ->
                            HeaderFieldOption(
                                label = field.label,
                                value = BrowserHeaders.get(context, field.key),
                                focusRequester = if (index == 0) headersFirstFr else null,
                            ) {
                                headersEditKey = field.key
                                headersEditValue = BrowserHeaders.get(context, field.key)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DialogButton("Сбросить к defaults", primary = true) {
                            BrowserHeaders.reset(context)
                            show("Заголовки браузера сброшены к defaults", true)
                        }
                        Spacer(Modifier.width(8.dp))
                        DialogButton("Закрыть") { headersDialog = false }
                    }
                } else {
                    val field = BrowserHeaders.FIELDS.firstOrNull { it.key == editKey }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        field?.label ?: editKey,
                        color = Accent,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(SurfaceDark2)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            headersEditValue.ifEmpty { " " },
                            color = TextPrimary,
                            fontSize = 14.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        DialogButton("⌫ Стереть") {
                            if (headersEditValue.isNotEmpty()) headersEditValue = headersEditValue.dropLast(1)
                        }
                        Spacer(Modifier.width(8.dp))
                        DialogButton("Готово", primary = true) {
                            BrowserHeaders.set(context, editKey, headersEditValue)
                            headersEditKey = null
                        }
                        Spacer(Modifier.width(8.dp))
                        DialogButton("Отмена") { headersEditKey = null }
                        Spacer(Modifier.weight(1f))
                        Text("${headersEditValue.length}", color = TextSecondary, fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    TvKeyboard(
                        onKey = { key ->
                            when (key) {
                                "␣" -> if (headersEditValue.length < 400) headersEditValue += " "
                                else -> if (headersEditValue.length < 400) headersEditValue += key
                            }
                        },
                        focusRequester = headersKbFr,
                        keyHeight = 32.dp,
                        allowSymbols = true,
                    )
                }
            }
        }
        return
    }

    // ─── Диалог «Импорт настроек» — выбор найденного файла ───────
    if (importCandidates != null) {
        val list = importCandidates.orEmpty()
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)).padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .width(640.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(SurfaceDark)
                    .padding(16.dp),
            ) {
                Text("Импорт настроек", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Найдены резервные копии. Выберите файл для импорта:",
                    color = TextSecondary,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(8.dp))
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    list.forEachIndexed { index, cand ->
                        BackupOption(
                            cand = cand,
                            focusRequester = if (index == 0) importFirstFr else null,
                        ) {
                            importCandidates = null
                            startImport(cand)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DialogButton("Закрыть") { importCandidates = null }
                }
            }
        }
        return
    }

    // ─── Диалог «Таймер сна» ─────────────────────────────────────
    if (sleepDialog) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.65f)).padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .width(360.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(SurfaceDark)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
            ) {
                Text("Таймер сна", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                SleepOption(
                    "Отключить",
                    selected = sleepEndAt == null && !sleepAtTrackEnd,
                    focusRequester = dialogFr,
                ) {
                    PlaybackManager.clearSleepTimer()
                    sleepDialog = false
                }
                SleepOption("15 минут", selected = false) {
                    PlaybackManager.setSleepTimer(15)
                    sleepDialog = false
                }
                SleepOption("30 минут", selected = false) {
                    PlaybackManager.setSleepTimer(30)
                    sleepDialog = false
                }
                SleepOption("60 минут", selected = false) {
                    PlaybackManager.setSleepTimer(60)
                    sleepDialog = false
                }
                SleepOption("До конца трека", selected = sleepAtTrackEnd) {
                    PlaybackManager.setSleepAtTrackEnd(true)
                    sleepDialog = false
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "По таймеру воспроизведение встанет на паузу.",
                    color = TextSecondary,
                    fontSize = 10.sp,
                )
            }
        }
        return
    }

    // ─── Диалог «Звуковой профиль» (как в PixelMusic-TV) ─────────
    if (eqDialog) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)).padding(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .width(460.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(20.dp))
                    .background(SurfaceDark)
                    .padding(16.dp),
            ) {
                Text("Звуковой профиль", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                SleepOption(
                    "Bass Boost: ${if (bassOn) "Вкл" else "Выкл"}",
                    selected = bassOn,
                    focusRequester = eqFirstFr,
                ) {
                    val newVal = !bassOn
                    AudioEffectsEngine.setBassBoostEnabled(newVal)
                    if (newVal && AudioEffectsEngine.getBassBoostStrength() == 0) {
                        AudioEffectsEngine.setBassBoostStrength(800)
                    }
                    bassOn = newVal
                }
                Spacer(Modifier.height(6.dp))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    EqualizerPreset.ALL.forEach { preset ->
                        SleepOption(
                            preset.name,
                            selected = eqOn && eqPresetName == preset.name,
                        ) {
                            AudioEffectsEngine.setEqEnabled(true)
                            AudioEffectsEngine.applyPreset(preset)
                            eqOn = true
                            eqPresetName = preset.name
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DialogButton("Настроить эквалайзер", primary = true) {
                        eqDialog = false
                        onOpenEqualizer()
                    }
                    Spacer(Modifier.width(8.dp))
                    DialogButton("Закрыть") { eqDialog = false }
                }
            }
        }
        return
    }

    // ─── Диалог «Язык приложения» (как в PixelMusic-TV) ──────────
    if (languageDialog) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)).padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier
                    .width(380.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(SurfaceDark)
                    .padding(16.dp),
            ) {
                Text("Язык приложения", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                listOf(
                    "system" to "Системный",
                    "ru" to "Русский",
                    "en" to "English",
                ).forEachIndexed { index, (tag, label) ->
                    SleepOption(
                        text = label,
                        selected = language == tag,
                        focusRequester = if (index == 0) langFirstFr else null,
                    ) {
                        language = tag
                        UiPrefs.language = tag
                        languageDialog = false
                    }
                }
                Spacer(Modifier.height(6.dp))
                SleepOption("Закрыть", selected = false) { languageDialog = false }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onClose != null) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceDark2)
                        .tvClickable(shape = RoundedCornerShape(12.dp), onClick = onClose),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.ArrowBack,
                        contentDescription = "Назад",
                        tint = TextPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
            }
            Text("Настройки", color = TextPrimary, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(6.dp))

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            // ─── Звук и эквалайзер ───────────────────────────────
            SectionHeader("Звук и эквалайзер")
            val presetLabel = eqPresetName ?: "Пользовательский"
            SettingCard(
                icon = Icons.Rounded.Tune,
                title = "Звуковой профиль",
                subtitle = "$presetLabel · Эквалайзер ${if (eqOn) "ON" else "OFF"} · Bass Boost ${if (bassOn) "ON" else "OFF"}",
                trailingText = "Настроить ▸",
                focusRequester = firstFr,
                onClick = {
                    eqOn = AudioEffectsEngine.isSavedEqEnabled()
                    eqPresetName = AudioEffectsEngine.getSavedPresetName()?.takeIf { it.isNotBlank() }
                    bassOn = AudioEffectsEngine.isBassBoostSavedEnabled()
                    eqDialog = true
                },
            )
            val sleepSubtitle = when {
                sleepAtTrackEnd -> "До конца трека"
                sleepEndAt != null -> {
                    val left = ((sleepEndAt!! - now) / 1000L).coerceAtLeast(0L)
                    "Осталось %d:%02d".format(left / 60, left % 60)
                }
                else -> "Отключить"
            }
            SettingCard(
                icon = Icons.Rounded.Timer,
                title = "Таймер сна",
                subtitle = sleepSubtitle,
                trailingText = "Выбрать ▸",
                onClick = { sleepDialog = true },
            )

            // Секция «Подключение и передача по QR» удалена по требованию.

            // ─── Аккаунты и стриминг ─────────────────────────────
            SectionHeader("Аккаунты и стриминг")
            AccountCard(session)
            if (session.authorized) {
                SettingCard(
                    icon = Icons.Rounded.Logout,
                    title = "Выйти из аккаунта",
                    subtitle = "Завершить сеанс на этом устройстве",
                    trailingText = "Выйти ▸",
                    onClick = onLogout,
                )
            } else {
                SettingCard(
                    icon = Icons.Rounded.Login,
                    title = "Войти в аккаунт",
                    subtitle = "Открыть страницу входа VK",
                    trailingText = "Войти ▸",
                    onClick = onOpenQrLogin,
                )
            }

            // ─── Интерфейс и предпочтения ────────────────────────
            SectionHeader("Интерфейс и предпочтения")
            SettingCard(
                icon = Icons.Rounded.Language,
                title = "Язык приложения",
                subtitle = languageLabel(language),
                trailingText = "Сменить ▸",
                onClick = { languageDialog = true },
            )
            SettingCard(
                icon = Icons.Rounded.MusicNote,
                title = "Приветственный экран",
                subtitle = "Мастер знакомства и добавления музыки",
                trailingText = "Открыть ▸",
                onClick = onOpenWelcome,
            )
            SettingCard(
                icon = Icons.Rounded.Image,
                title = "Фон плеера",
                subtitle = "Размытая обложка трека (ambient)",
                trailingText = if (ambient) "Вкл ✓" else "Выкл ✕",
                onClick = {
                    ambient = !ambient
                    UiPrefs.ambientBackground = ambient
                },
            )

            // ─── Аудиодвижок ─────────────────────────────────────
            SectionHeader("Аудиодвижок")
            SettingCard(
                icon = Icons.Rounded.GraphicEq,
                title = "VK Audio Stream",
                subtitle = "Поток VK (HLS / MP3) · эквалайзер на аудиосессии ExoPlayer",
                trailingBadge = "VK AUDIO",
                onClick = null,
            )
            SettingCard(
                icon = Icons.Rounded.Speed,
                title = "Скорость воспроизведения",
                subtitle = "%.2fx".format(PlaybackManager.state.value.speed),
                trailingText = "Сменить ▸",
                onClick = { PlaybackManager.cycleSpeed() },
            )

            // ─── Заголовки браузера ──────────────────────────────
            SectionHeader("Заголовки браузера")
            SettingCard(
                icon = Icons.Rounded.Http,
                title = "Заголовки браузера",
                subtitle = "Sec-CH-UA: ${BrowserHeaders.values(context).secChUa}",
                trailingText = "Настроить ▸",
                onClick = {
                    headersEditKey = null
                    headersDialog = true
                },
            )

            // ─── Данные ──────────────────────────────────────────
            SectionHeader("Данные")
            SettingCard(
                icon = Icons.Rounded.Upload,
                title = "Экспорт настроек",
                subtitle = "Сохранить настройки и сессию в «${SettingsBackupFiles.FOLDER_DISPLAY}» (формат PinoK)",
                trailingText = "Экспорт ▸",
                onClick = { doExport() },
            )
            SettingCard(
                icon = Icons.Rounded.Download,
                title = "Импорт настроек",
                subtitle = "Найти файлы настроек в «${SettingsBackupFiles.FOLDER_DISPLAY}» и выбрать из списка",
                trailingText = "Импорт ▸",
                onClick = { scanAndShowImport() },
            )
            // #SAF-BACKUP: дублирующие кнопки — выбор файла через системный диспетчер файлов.
            SettingCard(
                icon = Icons.Rounded.Upload,
                title = "Экспорт через диспетчер файлов",
                subtitle = "Выбрать место и имя файла в системном диспетчере файлов (SAF)",
                trailingText = "Выбрать ▸",
                onClick = {
                    val name = "pinok_tv_music_" +
                        SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date()) + ".json"
                    try {
                        safExportLauncher.launch(name)
                    } catch (t: Throwable) {
                        show("Диспетчер файлов недоступен: ${t.message ?: t.javaClass.simpleName}", false)
                    }
                },
            )
            SettingCard(
                icon = Icons.Rounded.Download,
                title = "Импорт через диспетчер файлов",
                subtitle = "Выбрать файл резервной копии в системном диспетчере файлов (SAF)",
                trailingText = "Выбрать ▸",
                onClick = {
                    try {
                        safImportLauncher.launch(arrayOf("*/*"))
                    } catch (t: Throwable) {
                        show("Диспетчер файлов недоступен: ${t.message ?: t.javaClass.simpleName}", false)
                    }
                },
            )
            if (message != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    message!!,
                    color = if (messageOk) Accent else Danger,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            // ─── О приложении ────────────────────────────────────
            SectionHeader("О приложении")
            SettingCard(
                icon = Icons.Rounded.Info,
                title = "Pinok TV Music ${BuildConfig.VERSION_NAME}",
                subtitle = "Версия ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · " +
                    "Неофициальный клиент VK для Android TV. Воспроизведение идёт через ваш аккаунт VK.",
                trailingText = "v${BuildConfig.VERSION_NAME}",
                onClick = null,
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

private fun languageLabel(tag: String): String = when (tag) {
    "en" -> "English"
    "system" -> "Системный"
    else -> "Русский"
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text,
        color = Accent,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 12.dp, bottom = 6.dp),
    )
}

@Composable
private fun SettingCard(
    icon: ImageVector? = null,
    title: String,
    subtitle: String? = null,
    trailingText: String? = null,
    trailingBadge: String? = null,
    focusRequester: FocusRequester? = null,
    onClick: (() -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.02f else 1f, label = "settingScale")
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .scale(scale)
            .onFocusChanged { focused = it.isFocused }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .then(if (onClick != null) Modifier.tvClickable(shape = shape, onClick = onClick) else Modifier)
            .background(if (focused) SurfaceDark2 else SurfaceDark, shape)
            .border(if (focused) 2.dp else 0.dp, if (focused) VkBlue else Color.Transparent, shape)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(
                Modifier.size(38.dp).clip(CircleShape).background(SurfaceDark2),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = Accent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    color = TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailingBadge != null) {
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF8E4FD8).copy(alpha = 0.35f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(trailingBadge, color = Color(0xFFDFB8FF), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (trailingText != null) {
            Spacer(Modifier.width(10.dp))
            Text(trailingText, color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun AccountCard(session: VkSession) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceDark)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp).clip(CircleShape).background(VkBlue),
            contentAlignment = Alignment.Center,
        ) {
            if (!session.userPhoto.isNullOrBlank()) {
                AsyncImage(
                    model = session.userPhoto,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(
                    (session.userName.firstOrNull() ?: 'V').uppercase(),
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                session.userName.ifBlank { "Аккаунт VK" },
                color = TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (session.authorized) "VK ID: ${session.userId} · вход через страницу VK"
                else "Гостевой режим · войдите, чтобы слушать музыку VK",
                color = TextSecondary,
                fontSize = 12.sp,
            )
        }
        Box(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(Accent.copy(alpha = 0.18f))
                .padding(horizontal = 10.dp, vertical = 4.dp),
        ) {
            Text(
                if (session.authorized) "Подключён" else "Не подключён",
                color = if (session.authorized) Accent else TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun SleepOption(
    text: String,
    selected: Boolean,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clip(shape)
            .background(if (selected) VkBlue.copy(alpha = 0.35f) else SurfaceDark2, shape)
            .tvClickable(shape = shape, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            if (selected) "✓ $text" else text,
            color = if (selected) Accent else TextPrimary,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

@Composable
private fun BackupOption(
    cand: SettingsBackupFiles.Candidate,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(if (focused) VkBlue.copy(alpha = 0.35f) else SurfaceDark2, shape)
            .tvClickable(shape = shape, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            cand.displayName,
            color = TextPrimary,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            cand.subtitle(),
            color = TextSecondary,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            cand.location,
            color = TextSecondary.copy(alpha = 0.75f),
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun HeaderFieldOption(
    label: String,
    value: String,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    var focused by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .clip(shape)
            .background(if (focused) VkBlue.copy(alpha = 0.35f) else SurfaceDark2, shape)
            .tvClickable(shape = shape, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(label, color = Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text(
            value,
            color = TextPrimary,
            fontSize = 13.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DialogButton(text: String, primary: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .clip(shape)
            .background(if (primary) VkBlue else SurfaceDark2, shape)
            .tvClickable(shape = shape, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        Text(text, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}
