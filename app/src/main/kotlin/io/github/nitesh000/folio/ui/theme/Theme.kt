package io.github.nitesh000.folio.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

val Ink = Color(0xFF1E2A4A)
val Paper = Color(0xFFF5EFE3)
val Amber = Color(0xFFE8A33D)
val Violet = Color(0xFF2B2147)

private val Light =
    lightColorScheme(
        primary = Ink,
        onPrimary = Paper,
        secondary = Amber,
        onSecondary = Ink,
        tertiary = Violet,
        background = Color(0xFFFBF8F2),
        surface = Color(0xFFFBF8F2),
        surfaceContainer = Paper,
    )

private val Dark =
    darkColorScheme(
        primary = Color(0xFFB9C6EE),
        onPrimary = Ink,
        secondary = Amber,
        onSecondary = Ink,
        tertiary = Color(0xFFCDBDF2),
        background = Color(0xFF11151F),
        surface = Color(0xFF11151F),
    )

@Composable
fun FolioTheme(
    dynamicColor: Boolean = true,
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val scheme =
        when {
            dynamicColor && Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            dark -> Dark
            else -> Light
        }
    MaterialTheme(colorScheme = scheme, content = content)
}
