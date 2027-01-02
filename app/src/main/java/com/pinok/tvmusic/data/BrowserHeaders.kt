package com.pinok.tvmusic.data

import android.content.Context

/**
 * «Заголовки браузера» (#BROWSER-HEADERS, перенесено из PinoK_1, вкладка «headers»).
 *
 * VK WAF для web-шлюза web.api.vk.ru проверяет наличие browser-заголовков
 * (Sec-CH-UA / Sec-CH-UA-Mobile / Sec-CH-UA-Platform / Sec-GPC / Priority);
 * без них часть методов (audio.*) отвечает decoy-ошибкой err=3 «Unknown method».
 * Пользователь может менять их вручную (например Chrome 156 → 157, когда VK
 * обновит требования).
 *
 * Хранение — SharedPreferences «pinok_settings» (тот же файл, что экспортирует и
 * импортирует [SettingsBackup]): ключи совпадают с PinoK_1 (audio_hdr_*),
 * поэтому настройки автоматически попадают в бэкап и восстанавливаются из него.
 * Значения читаются из prefs при каждом запросе — изменённые (в т.ч. импортом)
 * применяются сразу, без перезапуска.
 */
object BrowserHeaders {
    private const val PREFS = "pinok_settings"

    private const val KEY_SEC_CH_UA = "audio_hdr_sec_ch_ua"
    private const val KEY_SEC_CH_UA_MOBILE = "audio_hdr_sec_ch_ua_mobile"
    private const val KEY_SEC_CH_UA_PLATFORM = "audio_hdr_sec_ch_ua_platform"
    private const val KEY_SEC_GPC = "audio_hdr_sec_gpc"
    private const val KEY_PRIORITY = "audio_hdr_priority"

    // Defaults — из HAR #53 (Chrome 156 на Windows), как в PinoK_1 (SovaPrefs AUDIO_*_DEFAULT).
    const val DEFAULT_SEC_CH_UA =
        "\"Not:A-Brand\";v=\"8\", \"Chromium\";v=\"156\", \"Google Chrome\";v=\"156\""
    const val DEFAULT_SEC_CH_UA_MOBILE = "?0"
    const val DEFAULT_SEC_CH_UA_PLATFORM = "\"Windows\""
    const val DEFAULT_SEC_GPC = "1"
    const val DEFAULT_PRIORITY = "u=1, i"

    /** Описание одного редактируемого поля (для экрана настроек). */
    data class Field(val key: String, val label: String, val default: String)

    val FIELDS: List<Field> = listOf(
        Field(KEY_SEC_CH_UA, "Sec-CH-UA", DEFAULT_SEC_CH_UA),
        Field(KEY_SEC_CH_UA_MOBILE, "Sec-CH-UA-Mobile", DEFAULT_SEC_CH_UA_MOBILE),
        Field(KEY_SEC_CH_UA_PLATFORM, "Sec-CH-UA-Platform", DEFAULT_SEC_CH_UA_PLATFORM),
        Field(KEY_SEC_GPC, "Sec-GPC", DEFAULT_SEC_GPC),
        Field(KEY_PRIORITY, "Priority", DEFAULT_PRIORITY),
    )

    /** Текущие значения заголовков (null-значение поля → default). */
    data class Values(
        val secChUa: String = DEFAULT_SEC_CH_UA,
        val secChUaMobile: String = DEFAULT_SEC_CH_UA_MOBILE,
        val secChUaPlatform: String = DEFAULT_SEC_CH_UA_PLATFORM,
        val secGpc: String = DEFAULT_SEC_GPC,
        val priority: String = DEFAULT_PRIORITY,
    )

    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private fun prefs(context: Context? = appContext) =
        (context ?: appContext)?.applicationContext
            ?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun values(context: Context? = null): Values {
        val sp = prefs(context) ?: return Values()
        return Values(
            secChUa = sp.getString(KEY_SEC_CH_UA, null) ?: DEFAULT_SEC_CH_UA,
            secChUaMobile = sp.getString(KEY_SEC_CH_UA_MOBILE, null) ?: DEFAULT_SEC_CH_UA_MOBILE,
            secChUaPlatform = sp.getString(KEY_SEC_CH_UA_PLATFORM, null) ?: DEFAULT_SEC_CH_UA_PLATFORM,
            secGpc = sp.getString(KEY_SEC_GPC, null) ?: DEFAULT_SEC_GPC,
            priority = sp.getString(KEY_PRIORITY, null) ?: DEFAULT_PRIORITY,
        )
    }

    /** Значение одного поля по ключу (null-значение → default). */
    fun get(context: Context, key: String): String {
        val field = FIELDS.firstOrNull { it.key == key } ?: return ""
        return prefs(context)?.getString(key, null) ?: field.default
    }

    fun set(context: Context, key: String, value: String) {
        prefs(context)?.edit()?.putString(key, value)?.apply()
    }

    /** Сбросить все 5 полей к значениям по умолчанию (Chrome 156). */
    fun reset(context: Context) {
        prefs(context)?.edit()?.apply {
            for (f in FIELDS) putString(f.key, f.default)
        }?.apply()
    }
}
