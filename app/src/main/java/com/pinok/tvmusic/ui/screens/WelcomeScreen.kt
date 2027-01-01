package com.pinok.tvmusic.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pinok.tvmusic.ui.FocusBridge
import com.pinok.tvmusic.ui.tvClickable
import com.pinok.tvmusic.ui.theme.*

/** Приветственный экран (онбординг) в стилистике PixelMusic-TV. */
@Composable
fun WelcomeScreen(onDone: () -> Unit) {
    val startFr = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(20) {
            runCatching { startFr.requestFocus() }
            kotlinx.coroutines.delay(120)
        }
    }
    DisposableEffect(Unit) {
        FocusBridge.requestContentFocus = { runCatching { startFr.requestFocus() } }
        onDispose { FocusBridge.requestContentFocus = null }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF0E1B3D), BgDark, Color(0xFF0A0F1C)),
                ),
            )
            .padding(horizontal = 40.dp, vertical = 22.dp),
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(VkBlue),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.MusicNote, null, tint = Color.White, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("Pinok TV Music", color = TextPrimary, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text("Музыка VK на большом экране", color = TextSecondary, fontSize = 14.sp)
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WelcomeFeature(Icons.Rounded.LibraryMusic, "Моя музыка", "Вся фонотека VK\nс поиском по трекам", Modifier.weight(1f))
                WelcomeFeature(Icons.Rounded.Search, "Поиск", "Треки и исполнители\nс экранной клавиатурой", Modifier.weight(1f))
                WelcomeFeature(Icons.Rounded.Download, "Скачанные треки", "Офлайн-плеер\nи удаление треков", Modifier.weight(1f))
                WelcomeFeature(Icons.Rounded.GraphicEq, "Эквалайзер", "Пресеты, ползунки\nи звуковые эффекты", Modifier.weight(1f))
            }
            Spacer(Modifier.height(20.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                WelcomeButton("Начать", primary = true, focusRequester = startFr, onClick = onDone)
                Spacer(Modifier.width(12.dp))
                WelcomeButton("Пропустить", primary = false, onClick = onDone)
                Spacer(Modifier.weight(1f))
                Text("Управление: стрелки и OK на пульте", color = TextSecondary, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun WelcomeFeature(icon: ImageVector, title: String, desc: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceDark.copy(alpha = 0.9f))
            .padding(14.dp),
    ) {
        Icon(icon, null, tint = Accent, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(8.dp))
        Text(title, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(desc, color = TextSecondary, fontSize = 11.sp, lineHeight = 15.sp)
    }
}

@Composable
private fun WelcomeButton(
    text: String,
    primary: Boolean,
    onClick: () -> Unit,
    focusRequester: FocusRequester? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (focused) 1.06f else 1f, label = "welcomeBtn")
    val shape = RoundedCornerShape(14.dp)
    val base = if (primary) VkBlue else SurfaceDark2
    Box(
        Modifier
            .scale(scale)
            .onFocusChanged { focused = it.isFocused }
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clip(shape)
            .then(
                if (primary) Modifier else Modifier.border(1.dp, Color.White.copy(alpha = 0.2f), shape),
            )
            .background(base, shape)
            .border(if (focused) 3.dp else 0.dp, if (focused) Color.White else Color.Transparent, shape)
            .tvClickable(shape = shape, onClick = onClick)
            .padding(horizontal = 26.dp, vertical = 14.dp),
    ) {
        Text(text, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}
