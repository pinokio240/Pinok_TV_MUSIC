package re.pinok.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.pinok.tvmusic.ui.theme.Accent
import com.pinok.tvmusic.ui.theme.BgDark
import com.pinok.tvmusic.ui.theme.Danger
import com.pinok.tvmusic.ui.theme.SurfaceDark
import com.pinok.tvmusic.ui.theme.SurfaceDark2
import com.pinok.tvmusic.ui.theme.TextPrimary
import com.pinok.tvmusic.ui.theme.TextSecondary
import com.pinok.tvmusic.ui.theme.VkBlue

/**
 * Совместимость с PinoK_1: перенесённые экраны авторизации (AuthActivity,
 * LandingScreen, ValidationCodeForm, VkAuthWebViewScreenV2, OAuthWebViewActivity)
 * оборачивают Compose-дерево в SOVATheme. Здесь — та же тёмная палитра, что и
 * у остального интерфейса Pinok TV.
 */
@Composable
fun SOVATheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = VkBlue,
            onPrimary = Color.White,
            secondary = Accent,
            onSecondary = Color.Black,
            background = BgDark,
            onBackground = TextPrimary,
            surface = SurfaceDark,
            onSurface = TextPrimary,
            surfaceVariant = SurfaceDark2,
            onSurfaceVariant = TextSecondary,
            error = Danger,
            onError = Color.White,
        ),
        content = content,
    )
}
