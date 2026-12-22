package io.github.nitesh000.folio.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.Window
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import io.github.nitesh000.folio.data.Accent
import io.github.nitesh000.folio.data.AppPalette
import io.github.nitesh000.folio.data.AppSettings
import io.github.nitesh000.folio.data.ThemeMode

val Ink = Color(0xFF1E2A4A)
val Paper = Color(0xFFF5EFE3)
val Amber = Color(0xFFE8A33D)
val Violet = Color(0xFF2B2147)

/** One accent: the colours that carry it in light and in dark mode. */
private data class Palette(
    val light: Color,
    val lightContainer: Color,
    val onLightContainer: Color,
    val dark: Color,
    val darkContainer: Color,
    val onDarkContainer: Color,
    val name: String,
)

private val PALETTES =
    mapOf(
        Accent.INK to Palette(Ink, Color(0xFFDCE2F7), Ink, Color(0xFFB9C6EE), Color(0xFF34406A), Color(0xFFDCE2F7), "Ink"),
        Accent.AMBER to
            Palette(
                Color(0xFF8A5300),
                Color(0xFFFFDDB3),
                Color(0xFF2C1700),
                Color(0xFFFFB95C),
                Color(0xFF693F00),
                Color(0xFFFFDDB3),
                "Amber",
            ),
        Accent.FOREST to
            Palette(
                Color(0xFF2F6B3A),
                Color(0xFFB3F1B6),
                Color(0xFF00210A),
                Color(0xFF97D49B),
                Color(0xFF155226),
                Color(0xFFB3F1B6),
                "Forest",
            ),
        Accent.ROSE to
            Palette(
                Color(0xFF9C3D54),
                Color(0xFFFFD9DF),
                Color(0xFF3F0016),
                Color(0xFFFFB1C0),
                Color(0xFF7E2540),
                Color(0xFFFFD9DF),
                "Rose",
            ),
        Accent.OCEAN to
            Palette(
                Color(0xFF00658E),
                Color(0xFFC7E7FF),
                Color(0xFF001E2E),
                Color(0xFF84CFFF),
                Color(0xFF004C6C),
                Color(0xFFC7E7FF),
                "Ocean",
            ),
        Accent.LAVENDER to
            Palette(
                Color(0xFF6750A4),
                Color(0xFFE9DDFF),
                Color(0xFF22005D),
                Color(0xFFCFBCFF),
                Color(0xFF4F378B),
                Color(0xFFE9DDFF),
                "Lavender",
            ),
    )

/** Display colour and name of an accent, for pickers. */
fun Accent.swatch(): Color = PALETTES[this]?.light ?: Color(0xFF6750A4)

fun Accent.label(): String = PALETTES[this]?.name ?: "Wallpaper"

private fun lightScheme(p: Palette): ColorScheme =
    lightColorScheme(
        primary = p.light,
        onPrimary = Color.White,
        primaryContainer = p.lightContainer,
        onPrimaryContainer = p.onLightContainer,
        secondary = Color(0xFF8A5300),
        secondaryContainer = Color(0xFFFCE7C8),
        onSecondaryContainer = Color(0xFF2C1700),
        tertiary = Violet,
        background = Color(0xFFFBF8F2),
        onBackground = Color(0xFF1B1B1F),
        surface = Color(0xFFFBF8F2),
        onSurface = Color(0xFF1B1B1F),
        surfaceVariant = Color(0xFFECE6DA),
        onSurfaceVariant = Color(0xFF4A4740),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFF7F2E9),
        surfaceContainer = Paper,
        surfaceContainerHigh = Color(0xFFEFE8DB),
        surfaceContainerHighest = Color(0xFFE9E2D4),
        outline = Color(0xFF7B776D),
        outlineVariant = Color(0xFFD2CCBF),
    )

private fun darkScheme(
    p: Palette,
    black: Boolean,
): ColorScheme {
    val bg = if (black) Color.Black else Color(0xFF12141B)
    return darkColorScheme(
        primary = p.dark,
        onPrimary = Color(0xFF111318),
        primaryContainer = p.darkContainer,
        onPrimaryContainer = p.onDarkContainer,
        secondary = Color(0xFFFFB95C),
        secondaryContainer = Color(0xFF4A3412),
        onSecondaryContainer = Color(0xFFFFDDB3),
        tertiary = Color(0xFFCDBDF2),
        background = bg,
        surface = bg,
        onBackground = Color(0xFFE4E2DA),
        onSurface = Color(0xFFE4E2DA),
        surfaceVariant = Color(0xFF2E2F36),
        onSurfaceVariant = Color(0xFFC6C5BE),
        surfaceContainerLowest = if (black) Color.Black else Color(0xFF0D0F14),
        surfaceContainerLow = if (black) Color(0xFF0B0B0D) else Color(0xFF1A1C23),
        surfaceContainer = if (black) Color(0xFF111114) else Color(0xFF1E2028),
        surfaceContainerHigh = if (black) Color(0xFF18181C) else Color(0xFF282A32),
        surfaceContainerHighest = if (black) Color(0xFF202025) else Color(0xFF33353D),
        outline = Color(0xFF8F8D86),
        outlineVariant = Color(0xFF45464E),
    )
}

/** The app's colours: a palette's own, or Folio's paper and ink in the [accent] (or the wallpaper's colours). */
fun schemeFor(
    palette: AppPalette,
    accent: Accent,
    dark: Boolean,
    pureBlack: Boolean,
    context: Context,
): ColorScheme =
    palette.scheme(dark, pureBlack) ?: if (accent == Accent.DYNAMIC && Build.VERSION.SDK_INT >= 31) {
        if (dark) {
            dynamicDarkColorScheme(context).let { if (pureBlack) it.copy(background = Color.Black, surface = Color.Black) else it }
        } else {
            dynamicLightColorScheme(context)
        }
    } else {
        val p = PALETTES[accent] ?: PALETTES.getValue(Accent.INK)
        if (dark) darkScheme(p, pureBlack) else lightScheme(p)
    }

/** Serif for titles gives Folio a bookish voice; body text stays in the system sans for legibility. */
private val FolioTypography: Typography =
    Typography().run {
        val serif = FontFamily.Serif
        copy(
            displayLarge = displayLarge.copy(fontFamily = serif),
            displayMedium = displayMedium.copy(fontFamily = serif),
            displaySmall = displaySmall.copy(fontFamily = serif),
            headlineLarge = headlineLarge.copy(fontFamily = serif, fontWeight = FontWeight.SemiBold),
            headlineMedium = headlineMedium.copy(fontFamily = serif, fontWeight = FontWeight.SemiBold),
            headlineSmall = headlineSmall.copy(fontFamily = serif, fontWeight = FontWeight.SemiBold),
            titleLarge = titleLarge.copy(fontFamily = serif, fontWeight = FontWeight.SemiBold),
        )
    }

@Composable
fun FolioTheme(
    settings: AppSettings,
    content: @Composable () -> Unit,
) {
    val dark =
        when (settings.themeMode) {
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
    // The app theme can differ from the system's; keep the status and navigation bar icons readable.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            view.context.findWindow()?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
        }
    }
    FolioTheme(
        dark = dark,
        accent = settings.accent,
        palette = settings.palette,
        pureBlack = settings.pureBlack,
        codexParagraphs = settings.codexParagraphs,
        content = content,
    )
}

/** Whether Codex pages show where each note came from (Settings → Codex → Paragraph details). Off by default. */
val LocalCodexParagraphs =
    androidx.compose.runtime.compositionLocalOf { false }

private tailrec fun Context.findWindow(): Window? =
    when (this) {
        is Activity -> window
        is ContextWrapper -> baseContext.findWindow()
        else -> null
    }

/** Softer, rounder corners in the Material 3 Expressive style. */
private val FolioShapes =
    Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(24.dp),
        extraLarge = RoundedCornerShape(32.dp),
    )

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FolioTheme(
    dark: Boolean = isSystemInDarkTheme(),
    accent: Accent = Accent.INK,
    pureBlack: Boolean = false,
    codexParagraphs: Boolean = false,
    palette: AppPalette = AppPalette.FOLIO,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val scheme = schemeFor(palette, accent, dark, pureBlack, context)
    // Expressive motion: springy, slightly bouncy transitions for sheets, switches, sliders and bars.
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        shapes = FolioShapes,
        typography = FolioTypography,
    ) { androidx.compose.runtime.CompositionLocalProvider(LocalCodexParagraphs provides codexParagraphs, content = content) }
}
