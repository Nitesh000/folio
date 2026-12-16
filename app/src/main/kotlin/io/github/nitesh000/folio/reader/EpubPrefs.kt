@file:OptIn(ExperimentalReadiumApi::class)

package io.github.nitesh000.folio.reader

import io.github.nitesh000.folio.data.Align
import io.github.nitesh000.folio.data.ReaderPrefs
import io.github.nitesh000.folio.data.ReaderTheme
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.preferences.Color
import org.readium.r2.navigator.preferences.ColumnCount
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.navigator.preferences.ImageFilter
import org.readium.r2.navigator.preferences.TextAlign
import org.readium.r2.navigator.preferences.Theme
import org.readium.r2.shared.ExperimentalReadiumApi

/** A font the reader offers. `null` [family] means the book's own font. */
data class FontChoice(
    val label: String,
    val family: String?,
)

val FONT_CHOICES =
    listOf(
        FontChoice("Book", null),
        FontChoice("Serif", "serif"),
        FontChoice("Sans", "sans-serif"),
        FontChoice("Mono", "monospace"),
        FontChoice("OpenDyslexic", "OpenDyslexic"),
        FontChoice("AccessibleDfA", "AccessibleDfA"),
        FontChoice("Duospace", "IA Writer Duospace"),
    )

/** Colours of each reader theme, also used by the Compose chrome around the page. */
data class Palette(
    val background: Int,
    val text: Int,
    val dark: Boolean,
)

fun ReaderPrefs.palette(): Palette =
    when (theme) {
        ReaderTheme.LIGHT -> Palette(0xFFFFFFFF.toInt(), 0xFF121212.toInt(), false)
        ReaderTheme.SEPIA -> Palette(0xFFFAF4E8.toInt(), 0xFF121212.toInt(), false)
        ReaderTheme.DARK -> Palette(0xFF1E1E1E.toInt(), 0xFFDDDDDD.toInt(), true)
        ReaderTheme.BLACK -> Palette(0xFF000000.toInt(), 0xFFB8B8B8.toInt(), true)
        ReaderTheme.CUSTOM -> Palette(customBackground, customText, luminance(customBackground) < 0.4)
    }

/**
 * The theme the page actually uses: with [ReaderPrefs.followDark], a light theme turns dark while the app is dark
 * ([pureBlack] picks black over dark grey). Dark themes and a dark custom theme are kept as they are.
 */
fun ReaderPrefs.forApp(
    appDark: Boolean,
    pureBlack: Boolean,
): ReaderPrefs =
    if (followDark && appDark &&
        !palette().dark
    ) {
        copy(theme = if (pureBlack) ReaderTheme.BLACK else ReaderTheme.DARK)
    } else {
        this
    }

private fun luminance(argb: Int): Double {
    val r = (argb shr 16 and 0xFF) / 255.0
    val g = (argb shr 8 and 0xFF) / 255.0
    val b = (argb and 0xFF) / 255.0
    return 0.2126 * r + 0.7152 * g + 0.0722 * b
}

/** Folio's preferences in Readium's terms. Only what differs from Readium's defaults is set. */
fun ReaderPrefs.toEpub(): EpubPreferences {
    val p = palette()
    val readiumTheme =
        when (theme) {
            ReaderTheme.LIGHT -> Theme.LIGHT
            ReaderTheme.SEPIA -> Theme.SEPIA
            ReaderTheme.DARK, ReaderTheme.BLACK -> Theme.DARK
            ReaderTheme.CUSTOM -> if (p.dark) Theme.DARK else Theme.LIGHT
        }
    val ownColours = theme == ReaderTheme.BLACK || theme == ReaderTheme.CUSTOM
    return EpubPreferences(
        theme = readiumTheme,
        backgroundColor = if (ownColours) Color(p.background) else null,
        textColor = if (ownColours) Color(p.text) else null,
        imageFilter = if (p.dark && dimImagesInDark) ImageFilter.DARKEN else null,
        fontFamily = fontFamily.takeIf { it.isNotBlank() && it != "book" }?.let(::FontFamily),
        fontSize = fontSize,
        fontWeight = fontWeight,
        lineHeight = lineHeight,
        paragraphSpacing = paragraphSpacing,
        paragraphIndent = paragraphIndent,
        wordSpacing = wordSpacing,
        letterSpacing = letterSpacing,
        textAlign = if (align == Align.JUSTIFY) TextAlign.JUSTIFY else TextAlign.START,
        hyphens = hyphens,
        ligatures = ligatures,
        publisherStyles = publisherStyles,
        textNormalization = textNormalization,
        scroll = scroll,
        pageMargins = pageMargins,
        columnCount = if (twoColumnsOnWideScreens) ColumnCount.AUTO else ColumnCount.ONE,
    )
}
