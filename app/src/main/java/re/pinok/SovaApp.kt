package re.pinok

import android.content.Context
import com.pinok.tvmusic.PinokTvApp

/**
 * Совместимость с PinoK_1: перенесённый движок авторизации обращается к
 * re.pinok.SovaApp.get()/get(context)/getOrNull() за httpClient, хранилищем
 * токенов и prefs. В PinoK_1 это класс Application; здесь — фасад на PinokTvApp.
 */
object SovaApp {
    fun get(): PinokTvApp = PinokTvApp.get()
    fun get(context: Context): PinokTvApp = PinokTvApp.get()
    fun getOrNull(): PinokTvApp? = PinokTvApp.getOrNull()

    /** Снимок SovaPrefs (используется AuthFlowFactory/DirectHttpAuthFlow в PinoK_1). */
    val prefsSnapshot: re.pinok.data.local.SovaPrefs.Snapshot?
        get() = PinokTvApp.getOrNull()?.prefsSnapshot
}
