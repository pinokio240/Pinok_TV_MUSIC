package com.pinok.tvmusic.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pinok.tvmusic.ui.theme.Accent
import com.pinok.tvmusic.ui.theme.BgDark
import com.pinok.tvmusic.ui.theme.SurfaceDark
import com.pinok.tvmusic.ui.theme.SurfaceDark2
import com.pinok.tvmusic.ui.theme.TextPrimary
import com.pinok.tvmusic.ui.theme.TextSecondary
import com.pinok.tvmusic.ui.theme.VkBlue

/** Клавиши активации для пульта/клавиатуры (Enter, NumpadEnter, Space, OK-центр). */
internal fun isActivationKey(key: Key): Boolean =
    key == Key.Enter || key == Key.NumPadEnter || key == Key.Spacebar || key == Key.DirectionCenter

/** Фокусируемая кнопка с подсветкой для управления с пульта, мыши и клавиатуры. */
@Composable
fun Modifier.tvClickable(
    shape: Shape = RoundedCornerShape(12.dp),
    onClick: () -> Unit,
): Modifier {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val active = focused || hovered
    return this
        .onFocusChanged { focused = it.isFocused }
        .scale(if (focused) 1.03f else 1f)
        .border(
            width = if (active) 2.dp else 1.dp,
            color = if (active) Color.White else Color.White.copy(alpha = 0.14f),
            shape = shape,
        )
        .clip(shape)
        .background(
            if (active) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.05f),
            shape,
        )
        .hoverable(interaction)
        .onPreviewKeyEvent { e ->
            if (isActivationKey(e.key)) {
                if (e.type == KeyEventType.KeyUp) onClick()
                true
            } else false
        }
        .clickable(
            interactionSource = interaction,
            indication = null,
            onClick = onClick,
        )
}

@Composable
fun TvButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    focusRequester: FocusRequester? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val active = focused || hovered
    val shape = RoundedCornerShape(14.dp)
    val base = if (primary) VkBlue else SurfaceDark2
    val mod = modifier
        .onFocusChanged { focused = it.isFocused }
        .scale(if (focused) 1.04f else 1f)
        .border(
            width = if (active) 3.dp else 1.dp,
            color = if (active) Color.White else Color.White.copy(alpha = 0.15f),
            shape = shape,
        )
        .clip(shape)
        .background(if (active) base.copy(alpha = 1f) else base.copy(alpha = 0.85f), shape)
        .hoverable(interaction)
        .onPreviewKeyEvent { e ->
            if (isActivationKey(e.key)) {
                if (e.type == KeyEventType.KeyUp) onClick()
                true
            } else false
        }
        .clickable(
            interactionSource = interaction,
            indication = null,
            onClick = onClick,
        )
        .padding(horizontal = 28.dp, vertical = 16.dp)
    val withFr = if (focusRequester != null) mod.focusRequester(focusRequester) else mod
    Box(withFr, contentAlignment = Alignment.Center) {
        Text(text, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun LoginScreen(onLoginClick: () -> Unit, onOpenSettings: (() -> Unit)? = null) {
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { fr.requestFocus() }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0E1B3D), BgDark, Color(0xFF0A0F1C)),
                ),
            ),
    ) {
        // Шестерёнка настроек на экране входа (как в PinoK): можно открыть
        // «Настройки → Данные» и импортировать сессию из файла без входа.
        if (onOpenSettings != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(20.dp)
                    .size(56.dp)
                    .tvClickable(shape = RoundedCornerShape(14.dp), onClick = onOpenSettings),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Settings,
                    contentDescription = "Настройки",
                    tint = TextPrimary,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
        Column(
            Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(120.dp)
                    .clip(CircleShape)
                    .background(VkBlue),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(72.dp),
                )
            }
            Spacer(Modifier.height(28.dp))
            Text(
                "Pinok TV Music",
                color = TextPrimary,
                fontSize = 44.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Музыка VK на большом экране",
                color = TextSecondary,
                fontSize = 20.sp,
            )
            Spacer(Modifier.height(44.dp))
            TvButton(
                text = "Войти через VK",
                onClick = onLoginClick,
                primary = true,
                focusRequester = fr,
            )
            Spacer(Modifier.height(22.dp))
            Text(
                "Приложение откроет страницу входа VK.\nВойдите в свой аккаунт — токен сохранится на устройстве.",
                color = TextSecondary,
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}
