package re.pinok.auth

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.WeakHashMap

/**
 * #TV-WEB-NAV (2027-01-02): маршрутизация D-pad/OK пульта в WebView.
 *
 * На Android TV стрелки пульта не двигают фокус по HTML-странице внутри WebView
 * (у WebView нет spatial navigation с подсветкой, а фокус Android часто остаётся
 * не на WebView). Поэтому перехватываем клавиши на уровне Activity
 * ([AuthActivity.dispatchKeyEvent]) и отправляем их в JS-обработчик страницы
 * (VK_TV_DPAD_JS: window.__tvNavMove / window.__tvNavClick).
 *
 * #TV-NAV-MIXED (2027-01-02): нативные кнопки («Назад», «Отмена», «Офлайн»,
 * «Закрыть окно») живут в Compose отдельно от WebView, поэтому раньше до них
 * нельзя было дойти с пульта. Теперь:
 *  - в режиме [webMode] = true стрелки/OK уходят в JS страницы;
 *  - когда JS сообщает, что дальше элементов нет («edge»/«none»), вызывается
 *    [onWebEdge]: экран переводит фокус на нативную кнопку и вызывает
 *    [enterNativeMode] — клавиши начинают обрабатывать Compose-кнопки;
 *  - если Compose не смог обработать стрелку (фокус на краю кнопок), Activity
 *    вызывает [handleUnhandled]: возвращаемся в WebView ([onEnterWeb]).
 *
 * #TV-KBD (2027-01-02): клавиатура показывается при попадании фокуса в поле
 * ввода — как по стрелкам/OK, так и при стартовом автофокусе JS (через
 * JavascriptInterface [TvNavJsBridge] → onFocusChanged(editable)).
 */
object TvWebKeyRouter {
    @Volatile
    var target: WebView? = null

    /** true — клавиши уходят в JS WebView; false — фокус на нативных кнопках. */
    @Volatile
    var webMode: Boolean = true

    /** Переход на нативные кнопки: вызывается при достижении края страницы. */
    @Volatile
    var onWebEdge: ((String) -> Unit)? = null

    /** Возврат фокуса в WebView после выхода за пределы нативных кнопок. */
    @Volatile
    var onEnterWeb: (() -> Unit)? = null

    /**
     * #TV-KBD (2027-01-02): клавиатура закреплена кнопкой «Клавиатура» —
     * автоскрытие при уходе фокуса с поля ввода отключено, пока пользователь
     * сам не скроет клавиатуру (повторным нажатием кнопки или Back).
     */
    @Volatile
    var keyboardPinned: Boolean = false

    /**
     * #TV-KBD-REDO (2027-01-02): системная клавиатура на экране. Пока она открыта,
     * пульт полностью отдаётся IME: стрелки/OK вводят символы и управляют клавиатурой,
     * а не веб-навигацией. Закрылась (Back/система) — управление возвращается форме.
     */
    var keyboardVisible by mutableStateOf(false)

    /** Сбросить режим клавиатуры (клавиатура скрыта — управление снова у формы). */
    fun resetKeyboardMode() {
        keyboardVisible = false
        keyboardPinned = false
        webMode = true
    }

    /**
     * Проверить через систему, реально ли клавиатура на экране.
     * API 34+: InputMethodManager.isInputMethodShown (точный системный флаг).
     * API 30–33 (#TV-KBD-INSETS, 2027-01-02): метода ещё нет (Android TV 11/12 —
     * TCL C835 и подобные), поэтому смотрим WindowInsets.Type.ime() у окна WebView.
     * null — определить не удалось, флаг не трогаем.
     */
    private fun isImeActuallyShown(): Boolean? {
        val wv = target ?: return null
        return imeVisible(wv)
    }

    /** Синхронизировать режим клавиатуры: если система её уже скрыла — вернуть управление форме. */
    fun syncKeyboardVisibility() {
        if (!keyboardVisible) return
        if (isImeActuallyShown() == false) {
            resetKeyboardMode()
        }
    }

    /** true, если клавиша обработана (стрелки/OK отправлены в JS). */
    fun handle(event: KeyEvent): Boolean {
        if (keyboardVisible) {
            // Клавиатура открыта. Если система её уже скрыла — вернуть режим формы.
            syncKeyboardVisibility()
            if (keyboardVisible) return false   // клавиши идут в IME, не в JS
        }
        if (!webMode) return false
        val wv = target ?: return false
        val dir = dpadDirForKeyCode(event.keyCode) ?: return false
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.repeatCount == 0 || dir != "enter") {
                dispatchTvNav(wv, dir)
            }
        }
        return true
    }

    /**
     * Вызывается из Activity, если Compose (фокус на нативной кнопке) не обработал
     * стрелку — значит, фокус дошёл до края кнопок → возвращаем его в WebView.
     */
    fun handleUnhandled(event: KeyEvent): Boolean {
        if (keyboardVisible) return false
        if (webMode) return false
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (target == null) return false
        if (dpadDirForKeyCode(event.keyCode) == null) return false
        webMode = true
        try { onEnterWeb?.invoke() } catch (_: Exception) {}
        return true
    }

    /** Переключить обработку клавиш на Compose-кнопки. */
    fun enterNativeMode() {
        webMode = false
    }
}

private fun dpadDirForKeyCode(keyCode: Int): String? = when (keyCode) {
    KeyEvent.KEYCODE_DPAD_UP -> "up"
    KeyEvent.KEYCODE_DPAD_DOWN -> "down"
    KeyEvent.KEYCODE_DPAD_LEFT -> "left"
    KeyEvent.KEYCODE_DPAD_RIGHT -> "right"
    KeyEvent.KEYCODE_DPAD_CENTER,
    KeyEvent.KEYCODE_ENTER,
    KeyEvent.KEYCODE_NUMPAD_ENTER,
    KeyEvent.KEYCODE_BUTTON_A -> "enter"
    else -> null
}

/** Отправляет направление/клик в JS-обработчик WebView (VK_TV_DPAD_JS). */
private fun dispatchTvNav(wv: WebView, dir: String) {
    val js = if (dir == "enter") {
        "(function(){try{return (window.__tvNavClick ? window.__tvNavClick() : 'none')}catch(e){return 'err'}})()"
    } else {
        "(function(){try{return (window.__tvNavMove ? window.__tvNavMove('$dir') : 'none')}catch(e){return 'err'}})()"
    }
    try {
        wv.evaluateJavascript(js) { res ->
            if (res != null && res.contains("input")) {
                // #TV-KBD: фокус попал в поле ввода (стрелкой или OK) —
                // показываем системную клавиатуру нативно (JS focus сам её не открывает).
                showTvSoftKeyboard(wv)
                return@evaluateJavascript
            }
            // Фокус ушёл с поля ввода (или страница не содержит полей) — прячем клавиатуру.
            hideTvSoftKeyboard(wv)
            if (dir == "enter") {
                if (res != null && res.contains("none")) {
                    // На странице нет интерактивных элементов — даём дойти до нативных кнопок.
                    try { TvWebKeyRouter.onWebEdge?.invoke("down") } catch (_: Exception) {}
                }
            } else if (res != null && (res.contains("edge") || res.contains("none"))) {
                // Край страницы — переводим фокус на нативную кнопку в этом направлении.
                try { TvWebKeyRouter.onWebEdge?.invoke(dir) } catch (_: Exception) {}
            }
        }
    } catch (_: Exception) {}
}

/**
 * #TV-KBD: JS-мост, через который страница сообщает о смене фокуса на поле ввода
 * (включая стартовый автофокус JS, без нажатия клавиш). Метод вызывается на
 * фоновом потоке моста — переключаемся на main через post.
 */
private class TvNavJsBridge(private val wv: WebView) {
    @JavascriptInterface
    fun onFocusChanged(editable: Boolean) {
        try {
            wv.post {
                if (editable) showTvSoftKeyboard(wv) else hideTvSoftKeyboard(wv)
            }
        } catch (_: Exception) {}
    }
}

/** Подключает JS-мост клавиатуры к WebView (до loadUrl). */
internal fun attachTvNavBridge(wv: WebView) {
    try {
        wv.addJavascriptInterface(TvNavJsBridge(wv), "TvNavBridge")
    } catch (_: Exception) {}
}

// Отложенный показ клавиатуры (снимается при уходе фокуса с поля ввода).
private val pendingKeyboardShow = WeakHashMap<WebView, Runnable>()

/**
 * #TV-KBD: показ системной клавиатуры для WebView.
 * JS `el.focus()` не является пользовательским жестом и не открывает IME в WebView,
 * поэтому вызываем InputMethodManager.showSoftInput нативно с небольшой задержкой
 * (поле должно получить фокус до показа клавиатуры). Перед показом проверяем
 * через JS, что фокус всё ещё в поле ввода.
 */
internal fun showTvSoftKeyboard(wv: WebView) {
    try {
        wv.requestFocus()
        val imm = wv.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        val prev = synchronized(pendingKeyboardShow) { pendingKeyboardShow.remove(wv) }
        if (prev != null) wv.removeCallbacks(prev)
        val runnable = Runnable {
            try {
                if (!wv.hasFocus()) wv.requestFocus()
                wv.evaluateJavascript(
                    "(function(){try{return (window.__tvNavFocusedInput ? window.__tvNavFocusedInput() : '1')}catch(e){return '1'}})()"
                ) { res ->
                    if (res != null && res.contains("1")) {
                        // #TV-KBD-CONN: JS focus() не создаёт WebView InputConnection —
                        // без него клавиатура видна, но пульт (D-pad/OK) до неё не доходит
                        // (mServedInputConnection=null). Синтетический нативный тап по
                        // центру поля даёт Chromium пользовательский жест: поле получает
                        // нативное редактирование и InputConnection.
                        wv.evaluateJavascript(
                            "(function(){try{return (window.__tvNavFocusedRect ? window.__tvNavFocusedRect() : 'null')}catch(e){return 'null'}})()"
                        ) { rectRes ->
                            val tapped = tapFocusedInput(wv, rectRes)
                            if (!tapped) {
                                // #TV-KBD-CONN: поле перекрыто (например, всплывающим окном VK) —
                                // клавиатуру не показываем, чтобы не получить клавиатуру без
                                // InputConnection и не тапнуть мимо поля.
                                return@evaluateJavascript
                            }
                            // #TV-KBD-CONN: синтетический тап даёт Chromium пользовательский жест —
                            // он сам запрашивает клавиатуру с корректным EditorInfo (Phone) и
                            // создаёт InputConnection. Повторный showSoftInput(wv) от приложения
                            // перезапускает ввод с пустым EditorInfo (NULL) и убивает связь —
                            // поэтому вызываем его только как запасной вариант, если клавиатура
                            // так и не появилась.
                            wv.postDelayed({
                                if (imeVisible(wv) != true) {
                                    try {
                                        imm?.showSoftInput(wv, InputMethodManager.SHOW_IMPLICIT)
                                    } catch (_: Exception) {}
                                }
                                // #TV-KBD-REDO: клавиатура на экране — пульт отдаётся IME.
                                TvWebKeyRouter.keyboardVisible = true
                                // Поле ввода должно остаться видимым после изменения размера окна/клавиатуры.
                                wv.postDelayed({
                                    try {
                                        wv.evaluateJavascript(
                                            "(function(){try{return (window.__tvNavEnsureVisible ? window.__tvNavEnsureVisible() : 'none')}catch(e){return 'err'}})()",
                                            null,
                                        )
                                    } catch (_: Exception) {}
                                }, 350L)
                            }, 350L)
                        }
                    }
                }
            } catch (_: Exception) {}
        }
        synchronized(pendingKeyboardShow) { pendingKeyboardShow[wv] = runnable }
        wv.postDelayed(runnable, 150L)
    } catch (_: Exception) {}
}

/**
 * #TV-KBD-CONN: синтетический тап (DOWN/UP) по центру сфокусированного поля ввода.
 * rectRes — ответ JS __tvNavFocusedRect: "x,y,innerWidth,innerHeight" в CSS-пикселях
 * (или "null"). Координаты пересчитываются в пиксели WebView.
 * @return true, если тап был отправлен.
 */
private fun tapFocusedInput(wv: WebView, rectRes: String?): Boolean {
    try {
        if (rectRes == null) return false
        val s = rectRes.trim().trim('"')
        if (s.isEmpty() || s == "null") return false
        val p = s.split(',')
        if (p.size < 4) return false
        val xCss = p[0].trim().toFloatOrNull() ?: return false
        val yCss = p[1].trim().toFloatOrNull() ?: return false
        val cw = p[2].trim().toFloatOrNull() ?: return false
        val ch = p[3].trim().toFloatOrNull() ?: return false
        if (cw <= 0f || ch <= 0f || wv.width <= 0 || wv.height <= 0) return false
        val x = (xCss / cw) * wv.width
        val y = (yCss / ch) * wv.height
        if (x < 0f || y < 0f || x > wv.width || y > wv.height) return false
        val t = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0)
        down.source = InputDevice.SOURCE_TOUCHSCREEN
        wv.dispatchTouchEvent(down)
        down.recycle()
        wv.postDelayed({
            try {
                val up = MotionEvent.obtain(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0)
                up.source = InputDevice.SOURCE_TOUCHSCREEN
                wv.dispatchTouchEvent(up)
                up.recycle()
            } catch (_: Exception) {}
        }, 50L)
        return true
    } catch (_: Exception) {
        return false
    }
}

/**
 * #TV-KBD-CONN / #TV-KBD-INSETS: реально ли система показывает клавиатуру.
 * API 34+: InputMethodManager.isInputMethodShown (reflection — метод скрыт).
 * API 30–33: WindowInsets.Type.ime() корневого окна (Android TV 11/12).
 * null — недоступно/не определено.
 */
private fun imeVisible(wv: WebView): Boolean? {
    try {
        val imm = wv.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        if (imm != null) {
            try {
                val m = imm.javaClass.getMethod("isInputMethodShown")
                (m.invoke(imm) as? Boolean)?.let { return it }
            } catch (_: NoSuchMethodException) {
                // метод появился только в API 34 — используем WindowInsets-фолбэк
            } catch (_: Throwable) {}
        }
    } catch (_: Throwable) {}
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        try {
            val insets = wv.rootWindowInsets ?: return null
            return insets.isVisible(WindowInsets.Type.ime())
        } catch (_: Throwable) {}
    }
    return null
}

/** #TV-KBD: скрыть системную клавиатуру при уходе фокуса с поля ввода. */
internal fun hideTvSoftKeyboard(wv: WebView) {
    // Клавиатуру, вызванную кнопкой «Клавиатура» (закреплённую), автоскрытие не трогает.
    if (TvWebKeyRouter.keyboardPinned) return
    TvWebKeyRouter.keyboardVisible = false
    try {
        val prev = synchronized(pendingKeyboardShow) { pendingKeyboardShow.remove(wv) }
        if (prev != null) wv.removeCallbacks(prev)
        val imm = wv.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(wv.windowToken, 0)
    } catch (_: Exception) {}
}

/** #TV-KBD: принудительно скрыть клавиатуру (снимает фиксацию). */
internal fun hideTvSoftKeyboardForced(wv: WebView) {
    TvWebKeyRouter.keyboardPinned = false
    TvWebKeyRouter.keyboardVisible = false
    try {
        val prev = synchronized(pendingKeyboardShow) { pendingKeyboardShow.remove(wv) }
        if (prev != null) wv.removeCallbacks(prev)
        val imm = wv.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(wv.windowToken, 0)
    } catch (_: Exception) {}
}

/** Результат обработки клавиши для логирования/диагностики. */
internal fun describeKeyForLog(event: KeyEvent): String =
    "keyCode=${event.keyCode} action=${event.action} repeat=${event.repeatCount}"
