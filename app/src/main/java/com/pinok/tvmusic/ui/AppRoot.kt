package com.pinok.tvmusic.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pinok.tvmusic.PinokTvApp
import com.pinok.tvmusic.data.AppGraph
import kotlinx.coroutines.launch

/**
 * Корневой Composable: полный интерфейс приложения показывается СРАЗУ, без
 * блокирующего экрана входа. Авторизация VK необязательна: в гостевом режиме
 * доступны скачанные треки, плеер, эквалайзер и настройки, а войти можно
 * кнопкой «Войти через VK» на «Главной» или карточкой «Войти в аккаунт»
 * в «Настройках» (запускает AuthActivity PinoK_1).
 */
@Composable
fun AppRoot(
    onOpenAuth: () -> Unit,
) {
    val session by AppGraph.store.session.collectAsStateWithLifecycle()

    // Выход из аккаунта — полный signOut из PinoK_1: VK server logout по logout_hash,
    // очистка CookieManager (remixsid и остальные cookies) и хранилища сессии.
    val scope = rememberCoroutineScope()
    val logout: () -> Unit = {
        scope.launch {
            runCatching { PinokTvApp.getOrNull()?.exchangeAuthRepository?.signOut() }
            runCatching { re.pinok.auth.PendingAuthResult.clear() }
            AppGraph.store.clear()
        }
    }

    TvMainScreen(
        session = session,
        onLogout = logout,
        onOpenQrLogin = onOpenAuth,
    )
}
