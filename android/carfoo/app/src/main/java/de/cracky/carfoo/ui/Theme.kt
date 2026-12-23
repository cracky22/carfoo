package de.cracky.carfoo

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

val OR = Color(0xFFFF9800)
val PINK = Color(0xFFC2185B)
val RED = Color(0xFFE64A19)

// Fallback-Paletten (Android 8–11 ohne Dynamic Color): komplett definiert, damit nirgends das Standard-Lila durchschlägt
private val LightFallback = lightColorScheme(
    primary = Color(0xFF00838F), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB2EBF2), onPrimaryContainer = Color(0xFF001F23),
    secondary = Color(0xFF4A6367), onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFCCE8EC), onSecondaryContainer = Color(0xFF051F23),
    tertiary = Color(0xFF525E7D), onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDAE2FF), onTertiaryContainer = Color(0xFF0E1B37),
    background = Color(0xFFFAFBFB), onBackground = Color(0xFF191C1D),
    surface = Color(0xFFFAFBFB), onSurface = Color(0xFF191C1D),
    surfaceVariant = Color(0xFFEEF2F3), onSurfaceVariant = Color(0xFF3F484A),
    surfaceContainerLowest = Color(0xFFFFFFFF), surfaceContainerLow = Color(0xFFF4F7F8),
    surfaceContainer = Color(0xFFEEF2F3), surfaceContainerHigh = Color(0xFFE8ECED), surfaceContainerHighest = Color(0xFFE2E6E7),
    outline = Color(0xFF6F797A), outlineVariant = Color(0xFFBFC8CA),
    inverseSurface = Color(0xFF2E3132), inverseOnSurface = Color(0xFFEFF1F2), inversePrimary = Color(0xFF4DD0E1),
    surfaceTint = Color(0xFF00838F)
)

private val DarkFallback = darkColorScheme(
    primary = Color(0xFF4DD0E1), onPrimary = Color(0xFF00363D),
    primaryContainer = Color(0xFF004F58), onPrimaryContainer = Color(0xFF97F0FF),
    secondary = Color(0xFFB1CBCF), onSecondary = Color(0xFF1C3438),
    secondaryContainer = Color(0xFF334B4F), onSecondaryContainer = Color(0xFFCCE8EC),
    tertiary = Color(0xFFB9C6EA), onTertiary = Color(0xFF233148),
    tertiaryContainer = Color(0xFF3A4664), onTertiaryContainer = Color(0xFFDAE2FF),
    background = Color(0xFF101417), onBackground = Color(0xFFDEE3E5),
    surface = Color(0xFF101417), onSurface = Color(0xFFDEE3E5),
    surfaceVariant = Color(0xFF1D2428), onSurfaceVariant = Color(0xFFBFC8CA),
    surfaceContainerLowest = Color(0xFF0B0F11), surfaceContainerLow = Color(0xFF161C1F),
    surfaceContainer = Color(0xFF1A2023), surfaceContainerHigh = Color(0xFF242B2E), surfaceContainerHighest = Color(0xFF2F3639),
    outline = Color(0xFF899295), outlineVariant = Color(0xFF3F484A),
    inverseSurface = Color(0xFFDEE3E5), inverseOnSurface = Color(0xFF2B3133), inversePrimary = Color(0xFF00838F),
    surfaceTint = Color(0xFF4DD0E1)
)

@Composable
fun Theme(c: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    // Android 12+: Farben vom Gerät (Material You / Hintergrundbild), darunter die Fallback-Paletten
    val cs = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> DarkFallback
        else -> LightFallback
    }
    // Status- und Navigationsleiste an den App-Hintergrund anpassen (hell: weiß, dunkel: dunkel)
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val w = (view.context as Activity).window
        w.statusBarColor = cs.background.toArgb()
        w.navigationBarColor = cs.background.toArgb()
        WindowCompat.getInsetsController(w, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    MaterialTheme(cs, content = c)
}
