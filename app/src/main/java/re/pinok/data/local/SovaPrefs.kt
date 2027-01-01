package re.pinok.data.local

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Совместимость с PinoK_1: перенесённый движок авторизации (AuthDomainsConfig,
 * WebTokenAuth, AuthActivity/LandingScreen/AuthV2Activity) обращается к
 * SovaPrefs: константы AUTH_*_DEFAULT, Snapshot, data (поток), showLogFab,
 * authV2Enabled/authV2HintDisabled. В PinoK_1 это DataStore-класс; здесь —
 * минимальная реализация на SharedPreferences с теми же значениями по умолчанию.
 */
class SovaPrefs(context: Context) {

    private val sp = context.applicationContext
        .getSharedPreferences("sova_prefs_shim", Context.MODE_PRIVATE)

    /** Снимок настроек авторизации/UI (используется AuthActivity, AuthV2Activity, AuthFlow). */
    data class Snapshot(
        val authOauthHost: String = AUTH_OAUTH_HOST_DEFAULT,
        val authIdHost: String = AUTH_ID_HOST_DEFAULT,
        val authLoginHost: String = AUTH_LOGIN_HOST_DEFAULT,
        val authMobileWebHost: String = AUTH_MOBILE_WEB_HOST_DEFAULT,
        val authApiHost: String = AUTH_API_HOST_DEFAULT,
        val authWebClientId: String = AUTH_WEB_CLIENT_ID_DEFAULT,
        val authForceRevoke: Boolean = false,
        val authWebApiHost: String = AUTH_WEB_API_HOST_DEFAULT,
        val authUserapiHost: String = AUTH_USERAPI_HOST_DEFAULT,
        val authMediaCdnHost: String = AUTH_MEDIA_CDN_HOST_DEFAULT,
        val authOkCdnHost: String = AUTH_OK_CDN_HOST_DEFAULT,
        val authMyCdnHost: String = AUTH_MY_CDN_HOST_DEFAULT,
        val authQueuev4Host: String = AUTH_QUEUEV4_HOST_DEFAULT,
        val authEhHost: String = AUTH_EH_HOST_DEFAULT,
        val authVkDomain: String = AUTH_VK_DOMAIN_DEFAULT,
        val showLogFab: Boolean = false,
        val authV2Enabled: Boolean = true,
        val authV2HintDisabled: Boolean = false,
    )

    private val _data = MutableStateFlow(Snapshot())
    /** Поток снимка настроек (как SovaPrefs.data в PinoK_1). */
    val data: StateFlow<Snapshot> = _data.asStateFlow()

    /** Текущий снимок (для PinokTvApp.prefsSnapshot). */
    fun snapshot(): Snapshot = _data.value

    suspend fun setCallsQueueKey(v: String) {
        sp.edit().putString(KEY_CALLS_QUEUE_KEY, v).apply()
    }

    suspend fun setCallsQueueTs(v: Long) {
        sp.edit().putLong(KEY_CALLS_QUEUE_TS, v).apply()
    }

    fun callsQueueKey(): String = sp.getString(KEY_CALLS_QUEUE_KEY, "") ?: ""
    fun callsQueueTs(): Long = sp.getLong(KEY_CALLS_QUEUE_TS, 0L)

    /** AUTH2-HINT-DIALOG: «Больше не показывать» в AuthV2Activity. */
    suspend fun setAuthV2HintDisabled(v: Boolean) {
        sp.edit().putBoolean(KEY_AUTH_V2_HINT_DISABLED, v).apply()
        _data.value = _data.value.copy(authV2HintDisabled = v)
    }

    /** Обновить снимок из SharedPreferences после старта/изменений. */
    fun refresh() {
        _data.value = Snapshot(
            authV2HintDisabled = sp.getBoolean(KEY_AUTH_V2_HINT_DISABLED, false),
        )
    }

    companion object {
        private const val KEY_CALLS_QUEUE_KEY = "calls_queue_key"
        private const val KEY_CALLS_QUEUE_TS = "calls_queue_ts"
        private const val KEY_AUTH_V2_HINT_DISABLED = "auth_v2_hint_disabled"

        const val AUTH_OAUTH_HOST_DEFAULT = "oauth.vk.ru"
        const val AUTH_ID_HOST_DEFAULT = "id.vk.ru"
        const val AUTH_LOGIN_HOST_DEFAULT = "login.vk.ru"
        const val AUTH_MOBILE_WEB_HOST_DEFAULT = "m.vk.ru"
        const val AUTH_API_HOST_DEFAULT = "api.vk.ru"
        const val AUTH_WEB_CLIENT_ID_DEFAULT = "6287487"
        const val AUTH_WEB_API_HOST_DEFAULT = "web.api.vk.ru"
        const val AUTH_USERAPI_HOST_DEFAULT = "userapi.com"
        const val AUTH_MEDIA_CDN_HOST_DEFAULT = "vkuserphoto.ru"
        const val AUTH_OK_CDN_HOST_DEFAULT = "okcdn.ru"
        const val AUTH_MY_CDN_HOST_DEFAULT = "mycdn.me"
        const val AUTH_QUEUEV4_HOST_DEFAULT = "queuev4.vk.ru"
        const val AUTH_EH_HOST_DEFAULT = "eh.vk.ru"
        const val AUTH_VK_DOMAIN_DEFAULT = "vk.ru"
    }
}
