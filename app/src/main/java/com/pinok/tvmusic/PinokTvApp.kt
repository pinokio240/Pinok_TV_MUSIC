package com.pinok.tvmusic

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import com.pinok.tvmusic.data.AppGraph
import com.pinok.tvmusic.playback.PlaybackManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import re.pinok.auth.exchange.AccountFileBackup
import re.pinok.auth.exchange.AuthDomainsConfig
import re.pinok.auth.exchange.ExchangeAuthApi
import re.pinok.auth.exchange.ExchangeAuthRepository
import re.pinok.auth.exchange.ExchangeTokenStorage
import re.pinok.captcha.UiCaptchaHandler
import re.pinok.data.local.SovaPrefs
import re.pinok.data.local.TokenStorage
import re.pinok.util.NetworkObserver
import java.util.concurrent.TimeUnit

/**
 * Application приложения. Держит движок авторизации, перенесённый из PinoK_1
 * (ExchangeTokenStorage / ExchangeAuthRepository / NetworkObserver), тем же
 * способом, как SovaApp в PinoK_1.
 */
class PinokTvApp : Application() {

    lateinit var httpClient: OkHttpClient
        private set

    lateinit var exchangeStorage: ExchangeTokenStorage
        private set

    lateinit var exchangeAuthRepository: ExchangeAuthRepository
        private set

    lateinit var prefs: SovaPrefs
        private set

    lateinit var networkObserver: NetworkObserver
        private set

    /** Legacy-фасад над exchangeStorage (PinoK_1 TokenStorage) — нужен AuthActivity/AuthV2Activity. */
    val tokenStorage: TokenStorage
        get() = tokenStorageLazy

    private val tokenStorageLazy: TokenStorage by lazy { TokenStorage(exchangeStorage) }

    /** Обработчик VK Captcha (PinoK_1 UiCaptchaHandler) — для CaptchaDialog и AuthViewModel. */
    val captchaHandler: UiCaptchaHandler = UiCaptchaHandler()

    /** Снимок настроек SovaPrefs (как SovaApp.prefsSnapshot в PinoK_1). */
    val prefsSnapshot: SovaPrefs.Snapshot?
        get() = runCatching { prefs.snapshot() }.getOrNull()

    private var startedActivities = 0

    @Volatile
    private var lastActivityClass: String? = null

    fun isExchangeAuthRepositoryInitialized(): Boolean = ::exchangeAuthRepository.isInitialized

    fun isAnyActivityForeground(): Boolean = startedActivities > 0

    val activityClassName: String? get() = lastActivityClass

    override fun onCreate() {
        super.onCreate()
        instance = this

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {
                startedActivities++
                lastActivityClass = activity.javaClass.name
            }
            override fun onActivityResumed(activity: Activity) {
                lastActivityClass = activity.javaClass.name
            }
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {
                if (startedActivities > 0) startedActivities--
            }
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })

        prefs = SovaPrefs(this)
        prefs.refresh()
        httpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()

        // Сессия — те же SharedPreferences ("vk_session"), что и раньше,
        // ключи совпадают с ExchangeTokenStorage (access_token / user_id / ...).
        val sessionPrefs = getSharedPreferences("vk_session", Context.MODE_PRIVATE)
        val backup = AccountFileBackup(this)
        exchangeStorage = ExchangeTokenStorage(sessionPrefs, backup)
        if (exchangeStorage.accessToken() == null && backup.exists()) {
            runCatching { exchangeStorage.restoreFromFileBackup() }
        }
        AuthDomainsConfig.update(SovaPrefs.Snapshot())
        exchangeAuthRepository = ExchangeAuthRepository(
            api = ExchangeAuthApi(httpClient = httpClient),
            storage = exchangeStorage,
            httpClient = httpClient,
        )
        networkObserver = NetworkObserver(this)
        networkObserver.register()
        exchangeAuthRepository.attachNetworkObserver(networkObserver)
        exchangeAuthRepository.attachAppContext(this)
        runCatching { exchangeStorage.wipeLegacySessionArtifacts() }

        AppGraph.init(this)
        com.pinok.tvmusic.data.UiPrefs.init(this)
        com.pinok.tvmusic.data.BrowserHeaders.init(this)
        com.pinok.tvmusic.data.TrackDownloadManager.init(this)
        PlaybackManager.init(this)
        com.pinok.tvmusic.playback.AudioEffectsEngine.init(this)
        com.pinok.tvmusic.playback.CustomPresetStore.init(this)

        // Если токен просрочен, но сессионные куки живы — молча обновляем токен
        // (Path 1.5 / WEB-MECHANISM из PinoK_1) при старте.
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (!exchangeStorage.hasValidAccessToken() && exchangeStorage.accessToken() != null) {
                    exchangeAuthRepository.ensureFreshToken(force = false)
                    AppGraph.store.refresh()
                }
            } catch (_: Exception) {
            }
        }
    }

    companion object {
        @Volatile
        private var instance: PinokTvApp? = null

        fun get(): PinokTvApp = instance ?: error("PinokTvApp not initialized")

        fun getOrNull(): PinokTvApp? = instance
    }
}
