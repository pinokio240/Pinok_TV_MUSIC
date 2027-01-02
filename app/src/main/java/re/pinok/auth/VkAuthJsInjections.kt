package re.pinok.auth

/**
 * P2-8 #AUTH-AUDIT (восстановление): JS-инъекции для VK ID React controlled inputs.
 *
 * Эти JS были удалены вместе с мёртвым V1 `VkAuthWebViewScreen` в коммите cca2f4ecc,
 * но V2 их НЕ инжектил — получился только 1 слой фикса (SovaInputConnection) вместо 3.
 * Симптом: зеркальный ввод в VK ID форме пароля (Pluton240 → 042notulP).
 *
 * Восстановлены в [VkAuthWebViewScreenV2] через `evaluateJavascript` в
 * onPageStarted + onPageFinished (для надёжности — React может ре-рендерить
 * input после navigation).
 *
 * Тройной слой фикса (см. FixedInputWebView.kt KDoc):
 *   Слой 1: FixedInputWebView + SovaInputConnection (перехват setComposingText)
 *   Слой 2: VK_2FA_CURSOR_FIX_JS (этот файл) — setTimeout forceEnd после input
 *   Слой 3: нативный 2FA overlay (не реализован в V2, можно добавить если слои 1+2 не помогут)
 */

/**
 * #75 Слой 2: JS cursor-fix для React controlled inputs на id.vk.com / id.vk.ru.
 *
 * Проблема: React controlled input после onChange ре-рендерит input,
 * устанавливая `input.value` и вызывая `setSelectionRange(0, 0)` —
 * курсор всегда сбрасывается в начало → каждый новый символ печатается
 * в начало → ТЕКСТ ЗЕРКАЛИТСЯ (Pluton240 → 042notulP).
 *
 * Решение: Перехватываем `input` event в CAPTURE phase (раньше React) +
 * `setTimeout` с тремя задержками (0ms, 16ms, 50ms) — setTimeout
 * выполняется ПОСЛЕ React-обработчика (который синхронный), поэтому
 * наш `setSelectionRange(len, len)` побеждает.
 *
 * Также обрабатываем `focusin` (восстановление курсора при потере/возврате фокуса)
 * и `keyup` (дополнительная страховка).
 *
 * Инжектится на ЛЮБОМ домене (безопасно — для не-React input это no-op,
 * setSelectionRange(len, len) на уже корректной позиции ничего не меняет).
 */
internal const val VK_2FA_CURSOR_FIX_JS = """
(function() {
    if (window.__sovaCursorFix) return;
    window.__sovaCursorFix = true;
    function forceEnd(el) {
        try {
            var len = (el.value || '').length;
            if (len > 0 && el.selectionStart !== len) {
                el.setSelectionRange(len, len);
            }
        } catch(e) {}
    }
    function onInput(e) {
        var el = e.target;
        if (!el || (el.tagName !== 'INPUT' && el.tagName !== 'TEXTAREA')) return;
        setTimeout(function(){ forceEnd(el); }, 0);
        setTimeout(function(){ forceEnd(el); }, 16);
        setTimeout(function(){ forceEnd(el); }, 50);
    }
    function onFocus(e) {
        var el = e.target;
        if (!el || (el.tagName !== 'INPUT' && el.tagName !== 'TEXTAREA')) return;
        setTimeout(function(){ forceEnd(el); }, 0);
        setTimeout(function(){ forceEnd(el); }, 100);
    }
    document.addEventListener('input', onInput, true);
    document.addEventListener('focusin', onFocus, true);
    document.addEventListener('keyup', function(e) {
        if (e.target && (e.target.tagName === 'INPUT' || e.target.tagName === 'TEXTAREA')) {
            setTimeout(function(){ forceEnd(e.target); }, 0);
        }
    }, true);
})();
"""

/**
 * #TV-WEB-NAV (2027-01-02): навигация с пульта (D-pad) внутри WebView.
 *
 * На Android TV / эмуляторе стрелки пульта не двигают фокус по HTML-странице
 * (WebView не имеет собственной spatial-navigation с подсветкой). Инжектим
 * обработчик: собираем все видимые интерактивные элементы (a[href], button,
 * input, select, textarea, [role=button], [tabindex]), запоминаем текущий,
 * подсвечиваем жёлтой рамкой (outline/box-shadow), по стрелкам ищем ближайший
 * элемент в нужном направлении (геометрически), по OK/Enter — кликаем
 * (для input — фокус + нативный показ клавиатуры через ValueCallback).
 *
 * Вызывается из нативного key-router: window.__tvNavMove('up'|'down'|'left'|'right')
 * и window.__tvNavClick(). IIFE с флагом window.__tvNav — безопасно инжектить
 * повторно в onPageStarted + onPageFinished.
 */
internal const val VK_TV_DPAD_JS = """
(function() {
    if (window.__tvNavMove) return;
    var CUR = null;
    var SEL = 'a[href], button, input:not([type="hidden"]), select, textarea, [role="button"], [role="link"], [role="tab"], [role="checkbox"], [role="radio"], [contenteditable="true"], [tabindex]';

    function ensureStyle() {
        try {
            if (document.getElementById('tv-nav-style')) return;
            var s = document.createElement('style');
            s.id = 'tv-nav-style';
            s.textContent = '.tv-nav-focused{outline:4px solid #ffcc00 !important;outline-offset:2px !important;box-shadow:0 0 0 5px rgba(255,204,0,0.45) !important;border-radius:4px !important;}';
            (document.head || document.documentElement).appendChild(s);
        } catch(e) {}
    }
    function visible(el) {
        try {
            if (!el || !el.isConnected) return false;
            if (el.disabled || el.getAttribute('aria-disabled') === 'true') return false;
            if (el.getAttribute('tabindex') === '-1') return false;
            var cs = window.getComputedStyle(el);
            if (!cs || cs.display === 'none' || cs.visibility === 'hidden' || cs.opacity === '0') return false;
            var r = el.getBoundingClientRect();
            if (r.width < 2 || r.height < 2) return false;
            return true;
        } catch(e) { return false; }
    }
    function collect() {
        var out = [];
        try {
            var all = document.querySelectorAll(SEL);
            for (var i = 0; i < all.length; i++) {
                var el = all[i];
                if (el.tagName === 'INPUT' && el.type === 'hidden') continue;
                if (el.getAttribute('tabindex') === '-1') continue;
                if (!visible(el)) continue;
                out.push(el);
            }
            // #TV-NAV-TABS (2027-01-02): вкладки/переключатели без role/tabindex (VK Phone/Email и т.п.) —
            // кликабельные div/span с cursor:pointer и коротким текстом.
            var extra = document.querySelectorAll('div, span, li, label, p');
            for (var k = 0; k < extra.length; k++) {
                var ee = extra[k];
                if (out.indexOf(ee) >= 0) continue;
                if (!visible(ee)) continue;
                try {
                    var ecs = window.getComputedStyle(ee);
                    if (!ecs || ecs.cursor !== 'pointer') continue;
                } catch(e2) { continue; }
                var etxt = (ee.textContent || '').trim();
                if (!etxt || etxt.length > 40) continue;
                if (ee.children.length > 3) continue;
                var hasInner = false;
                for (var j = 0; j < out.length; j++) {
                    if (ee.contains(out[j]) && out[j] !== ee) { hasInner = true; break; }
                }
                if (hasInner) continue;
                out.push(ee);
            }
        } catch(e) {}
        return out;
    }
    function setCur(el) {
        try { if (CUR && CUR.classList) CUR.classList.remove('tv-nav-focused'); } catch(e) {}
        CUR = el;
        if (el) {
            try { el.classList.add('tv-nav-focused'); } catch(e) {}
            try { el.focus({preventScroll:true}); } catch(e) { try { el.focus(); } catch(_) {} }
            try { el.scrollIntoView({block:'center', inline:'nearest'}); } catch(e) { try { el.scrollIntoView(); } catch(_) {} }
            // #TV-KBD: сообщаем нативной части, что фокус попал в поле ввода (или ушёл с него),
            // чтобы она показала/скрыла системную клавиатуру (включая стартовый автофокус).
            try {
                if (window.TvNavBridge && window.TvNavBridge.onFocusChanged) {
                    window.TvNavBridge.onFocusChanged(isEditable(el));
                }
            } catch(e) {}
        }
    }
    function isEditable(el) {
        try {
            if (!el) return false;
            if (el.tagName === 'TEXTAREA' || el.tagName === 'SELECT') return true;
            if (el.tagName === 'INPUT') {
                var t = (el.type || 'text').toLowerCase();
                return t !== 'button' && t !== 'submit' && t !== 'reset' && t !== 'checkbox' && t !== 'radio' && t !== 'file' && t !== 'image' && t !== 'hidden';
            }
            return !!el.isContentEditable;
        } catch(e) { return false; }
    }
    function pickDefault(items) {
        for (var i = 0; i < items.length; i++) {
            var el = items[i];
            if (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA') return el;
        }
        return items[0] || null;
    }
    function curItem(items) {
        if (CUR && items.indexOf(CUR) >= 0) return CUR;
        return pickDefault(items);
    }
    window.__tvNavFocusedInput = function() {
        try { return isEditable(CUR) ? '1' : '0'; } catch(e) { return '0'; }
    };
    // #TV-KBD-CONN: координаты центра активного поля ввода в CSS-пикселях
    // ("x,y,innerWidth,innerHeight") — для синтетического нативного тапа, чтобы
    // Chromium создал InputConnection (JS focus() сам его не создаёт).
    window.__tvNavFocusedRect = function() {
        try {
            var el = (CUR && isEditable(CUR)) ? CUR : document.activeElement;
            if (!el || !isEditable(el)) return 'null';
            var r = el.getBoundingClientRect();
            if (!r || r.width < 2 || r.height < 2) return 'null';
            var cw = window.innerWidth || document.documentElement.clientWidth || 0;
            var ch = window.innerHeight || document.documentElement.clientHeight || 0;
            var cx = r.left + r.width / 2, cy = r.top + r.height / 2;
            // #TV-KBD-CONN: поле должно быть реально кликабельно в этой точке
            // (не перекрыто всплывающим окном/оверлеем) — иначе тап попадёт не туда.
            var top = document.elementFromPoint(cx, cy);
            if (!top) return 'null';
            if (!(top === el || el.contains(top))) return 'null';
            return cx + ',' + cy + ',' + cw + ',' + ch;
        } catch(e) { return 'null'; }
    };
    // Прокрутить текущий элемент в центр видимой области (после изменения размера окна/клавиатуры).
    window.__tvNavEnsureVisible = function() {
        try {
            if (CUR && visible(CUR)) {
                CUR.scrollIntoView({block:'center', inline:'nearest'});
                return 'ok';
            }
        } catch(e) {}
        return 'none';
    };
    // Сфокусировать текущее поле ввода (или первое найденное) — для кнопки «Клавиатура».
    window.__tvNavFocusInput = function() {
        try {
            if (isEditable(CUR)) { CUR.focus(); return '1'; }
            var items = collect();
            for (var i = 0; i < items.length; i++) {
                if (isEditable(items[i])) { setCur(items[i]); items[i].focus(); return '1'; }
            }
        } catch(e) {}
        return '0';
    };
    window.__tvNavMove = function(dir) {
        ensureStyle();
        var items = collect();
        if (!items.length) return 'none';
        var cur = curItem(items);
        if (!cur) { setCur(items[0]); return isEditable(items[0]) ? 'input' : 'ok'; }
        if (items.indexOf(CUR) < 0) setCur(cur);
        var cr = cur.getBoundingClientRect();
        var cx = cr.left + cr.width / 2, cy = cr.top + cr.height / 2;
        var best = null, bestScore = 1e18;
        for (var i = 0; i < items.length; i++) {
            var el = items[i];
            if (el === cur) continue;
            var r = el.getBoundingClientRect();
            var ex = r.left + r.width / 2, ey = r.top + r.height / 2;
            var dx = ex - cx, dy = ey - cy;
            var primary, secondary;
            if (dir === 'up') { if (dy >= -4) continue; primary = -dy; secondary = Math.abs(dx); }
            else if (dir === 'down') { if (dy <= 4) continue; primary = dy; secondary = Math.abs(dx); }
            else if (dir === 'left') { if (dx >= -4) continue; primary = -dx; secondary = Math.abs(dy); }
            else { if (dx <= 4) continue; primary = dx; secondary = Math.abs(dy); }
            var score = primary + secondary * 3;
            if (score < bestScore) { bestScore = score; best = el; }
        }
        if (best) { setCur(best); return isEditable(best) ? 'input' : 'ok'; }
        return 'edge';
    };
    window.__tvNavClick = function() {
        ensureStyle();
        var items = collect();
        if (!items.length) return 'none';
        var cur = curItem(items);
        if (!cur) { setCur(items[0]); return 'ok'; }
        setCur(cur);
        try {
            if (isEditable(cur)) {
                cur.focus();
                cur.dispatchEvent(new MouseEvent('click', {bubbles:true, cancelable:true, view:window}));
                return 'input';
            }
            cur.click();
            return 'click';
        } catch(e) { return 'error'; }
    };
    // Начальная подсветка первого поля/кнопки после рендера.
    setTimeout(function() {
        try { var items = collect(); if (items.length && !CUR) setCur(pickDefault(items)); } catch(e) {}
    }, 600);
    // SPA VK может перерисовать DOM — если подсвеченный элемент исчез или ещё не выбран, выбираем первый.
    setInterval(function() {
        try {
            if (!CUR || !visible(CUR)) {
                var items = collect();
                if (items.length) setCur(pickDefault(items));
            }
        } catch(e) {}
    }, 1000);
})();
"""

/**
 * #74: JS-инъекция для скрытия рекламы на странице ВК.
 *
 * Блокирует CSS-классы рекламы в m.vk.ru ленте (после успешного входа,
 * если пользователь попадает на feed). Безопасно — ad block не ломает
 * функциональность VK, только скрывает рекламные блоки.
 *
 * JS оборачен в IIFE + проверка `window.__sovaAdBlock` чтобы не
 * дублировать при повторных вызовах (onPageStarted + onPageFinished).
 */
internal const val VK_INPUT_HARDENING_JS = """
(function() {
    if (window.__sovaAdBlock) return;
    window.__sovaAdBlock = true;
    try {
        var adStyle = document.getElementById('sova-ad-block');
        if (!adStyle) {
            adStyle = document.createElement('style');
            adStyle.id = 'sova-ad-block';
            adStyle.textContent = [
                '[data-ad], .ad_card, .adcard, .ads_ad_block, .ads_ad_banner,',
                '.ads_banner, .ads_frame, .ad_banner, .ad_banner_top,',
                '.reklama, .promo, .promo_block, .feed_recom_promo,',
                '.ai_promo, .apps_feedAiPromo, .ai_recom_block,',
                '.WallCard--ads, .wall_card_ads, .ads_add_row,',
                '.feed_right_add, .wall_add_row, .WallCard--ad,',
                '[class*="ad-"], [class*="ads-"], [class*="AdCard"],',
                '[class*="PromoBlock"], [class*="ReklamaBlock"],',
                '[data-testid="ad"], [data-testid="ads"],',
                '[class~="_ads_promoted_post"], .post_marked_as_ads,',
                '.ads_top, .ads_middle, .sidebar_ads_right, .sidebar_adsense,',
                '.apps_feedRightAppsBlock_single_app--promo,',
                '.promoted-post, .outbrainbox, .promoted-outbrain,',
                '.video-info a[rel="sponsored"],',
                '#ads_textlinks, #ads_title, #ads_top2, #ads_banner,',
                '#apps_ads_wrap, #aside-promotion,',
                '{ display: none !important; visibility: hidden !important; }'
            ].join(' ');
            (document.head || document.documentElement).appendChild(adStyle);
        }
    } catch(e) {}
})();
"""
