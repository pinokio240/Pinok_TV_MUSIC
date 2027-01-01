package com.pinok.tvmusic.data

import android.content.Context

/** Небольшие UI-настройки (SharedPreferences "tv_ui"). */
object UiPrefs {
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private fun prefs() = appContext?.getSharedPreferences("tv_ui", 0)

    /** Приветственный экран уже показан. */
    var welcomeDone: Boolean
        get() = prefs()?.getBoolean("welcome_done", false) ?: false
        set(value) {
            prefs()?.edit()?.putBoolean("welcome_done", value)?.apply()
        }

    /** Язык приложения (как в PixelMusic-TV: список языков; у нас — Русский / English). */
    var language: String
        get() = prefs()?.getString("language", "ru") ?: "ru"
        set(value) {
            prefs()?.edit()?.putString("language", value)?.apply()
        }

    /** Режим обложки/фона плеера: true — размытый фон (ambient), false — плоский. */
    var ambientBackground: Boolean
        get() = prefs()?.getBoolean("ambient_bg", true) ?: true
        set(value) {
            prefs()?.edit()?.putBoolean("ambient_bg", value)?.apply()
        }
}
