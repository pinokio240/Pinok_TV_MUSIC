package com.pinok.tvmusic.data

import android.content.Context
import android.content.SharedPreferences
import com.pinok.tvmusic.PinokTvApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class VkSession(
    val authorized: Boolean = false,
    val token: String? = null,
    val userId: Long = 0L,
    val userName: String = "",
    val userPhoto: String? = null,
)

/**
 * Фасад над ExchangeTokenStorage из перенесённого движка авторизации PinoK_1.
 * Токен/uid хранятся в тех же prefs "vk_session" (ключи access_token / user_id),
 * профиль (имя, фото) — рядом в тех же prefs.
 */
class VkSessionStore(context: Context) {

    private val appCtx = context.applicationContext

    private val prefs: SharedPreferences =
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val storage get() = PinokTvApp.get().exchangeStorage

    private val _session = MutableStateFlow(read())
    val session: StateFlow<VkSession> = _session.asStateFlow()

    val token: String? get() = storage.accessToken()
    val userId: Long get() = storage.userId()
    val isAuthorized: Boolean
        get() {
            val t = storage.accessToken()
            return !t.isNullOrBlank() && storage.userId() > 0L
        }

    fun save(token: String, userId: Long) {
        prefs.edit()
            .putString(KEY_TOKEN, token)
            .putLong(KEY_USER_ID, userId)
            .commit()
        refresh()
    }

    fun updateProfile(name: String, photo: String?) {
        prefs.edit()
            .putString(KEY_USER_NAME, name)
            .putString(KEY_USER_PHOTO, photo)
            .apply()
        refresh()
    }

    /**
     * Восстановление сессии из импортированного файла настроек (PinoK / Pinok TV Music).
     * Для полного формата PinoK используется ExchangeTokenStorage.applyExportedSession.
     */
    fun restore(token: String, userId: Long, userName: String? = null, userPhoto: String? = null) {
        val ed = prefs.edit()
            .putString(KEY_TOKEN, token)
            .putLong(KEY_USER_ID, userId)
        if (!userName.isNullOrBlank()) ed.putString(KEY_USER_NAME, userName)
        if (!userPhoto.isNullOrBlank()) ed.putString(KEY_USER_PHOTO, userPhoto)
        ed.commit()
        refresh()
    }

    /** Перечитать сессию из хранилища (после refresh/импорта/выхода). */
    fun refresh() {
        _session.value = read()
    }

    fun clear() {
        runCatching { storage.clear() }
        prefs.edit()
            .remove(KEY_TOKEN)
            .remove(KEY_USER_ID)
            .remove(KEY_USER_NAME)
            .remove(KEY_USER_PHOTO)
            .commit()
        refresh()
    }

    private fun read(): VkSession {
        val token = storage.accessToken()
        val uid = storage.userId()
        val name = prefs.getString(KEY_USER_NAME, "") ?: ""
        val photo = prefs.getString(KEY_USER_PHOTO, null)
        val authorized = !token.isNullOrBlank() && uid > 0L
        return VkSession(
            authorized = authorized,
            token = if (authorized) token else null,
            userId = uid,
            userName = name,
            userPhoto = photo,
        )
    }

    companion object {
        private const val PREFS_NAME = "vk_session"
        private const val KEY_TOKEN = "access_token"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_USER_NAME = "user_name"
        private const val KEY_USER_PHOTO = "user_photo"

        @Volatile
        private var instance: VkSessionStore? = null

        fun get(context: Context): VkSessionStore =
            instance ?: synchronized(this) {
                instance ?: VkSessionStore(context).also { instance = it }
            }
    }
}
