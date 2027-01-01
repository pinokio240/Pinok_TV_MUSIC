package com.pinok.tvmusic

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.pinok.tvmusic.data.AppGraph
import com.pinok.tvmusic.playback.PlaybackManager
import com.pinok.tvmusic.ui.AppRoot
import com.pinok.tvmusic.ui.theme.PinokTvTheme
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import re.pinok.auth.AuthActivity

class MainActivity : ComponentActivity() {

    private val authLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            // PinoK_1 AuthActivity сохраняет сессию в ExchangeTokenStorage (SharedPreferences
            // "vk_session"); VkSessionStore кэширует её в StateFlow — перечитываем после входа.
            AppGraph.store.refresh()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        }

        // Не даём экрану погаснуть во время воспроизведения.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                PlaybackManager.state.map { it.isPlaying }.collect { playing ->
                    if (playing) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }
            }
        }

        setContent {
            PinokTvTheme {
                AppRoot(
                    onOpenAuth = {
                        // #TV-LOGIN-WEBVIEW (2027-01-01): кнопка «Войти» из ТВ-интерфейса
                        // открывает рабочий поток входа PinoK_1: AuthActivity сразу в фазу
                        // WEBVIEW (VkAuthWebViewScreenV2: захват remixsid/web_token из WebView,
                        // submitWebToken → WebTokenAuth.fullAuthFlow), без лендинга.
                        val intent = Intent(this@MainActivity, AuthActivity::class.java).apply {
                            putExtra(AuthActivity.EXTRA_START_WEBVIEW, true)
                        }
                        authLauncher.launch(intent)
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // PinoK_1 мог молча обновить токен (ensureFreshToken/silent refresh) в фоне.
        AppGraph.store.refresh()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                PlaybackManager.togglePlayPause()
                return true
            }
            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                PlaybackManager.next()
                return true
            }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                PlaybackManager.previous()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}
