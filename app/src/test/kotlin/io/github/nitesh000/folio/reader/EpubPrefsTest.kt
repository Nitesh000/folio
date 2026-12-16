@file:OptIn(ExperimentalReadiumApi::class)

package io.github.nitesh000.folio.reader

import io.github.nitesh000.folio.data.Align
import io.github.nitesh000.folio.data.ReaderPrefs
import io.github.nitesh000.folio.data.ReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.readium.r2.navigator.preferences.ColumnCount
import org.readium.r2.navigator.preferences.ImageFilter
import org.readium.r2.navigator.preferences.TextAlign
import org.readium.r2.navigator.preferences.Theme
import org.readium.r2.shared.ExperimentalReadiumApi

class EpubPrefsTest {
    @Test
    fun bookFontMeansNoOverride() {
        assertNull(ReaderPrefs(fontFamily = "book").toEpub().fontFamily)
        assertEquals("serif", ReaderPrefs(fontFamily = "serif").toEpub().fontFamily?.name)
    }

    @Test
    fun blackThemeUsesDarkWithOwnColours() {
        val p = ReaderPrefs(theme = ReaderTheme.BLACK).toEpub()
        assertEquals(Theme.DARK, p.theme)
        assertEquals(0xFF000000.toInt(), p.backgroundColor?.int)
        assertEquals(ImageFilter.DARKEN, p.imageFilter)
    }

    @Test
    fun lightThemeKeepsReadiumColours() {
        val p = ReaderPrefs(theme = ReaderTheme.LIGHT).toEpub()
        assertEquals(Theme.LIGHT, p.theme)
        assertNull(p.backgroundColor)
        assertNull(p.imageFilter)
    }

    @Test
    fun customDarkBackgroundIsTreatedAsDark() {
        val prefs = ReaderPrefs(theme = ReaderTheme.CUSTOM, customBackground = 0xFF1B2330.toInt(), customText = 0xFFE8DCC0.toInt())
        assertTrue(prefs.palette().dark)
        assertEquals(Theme.DARK, prefs.toEpub().theme)
    }

    @Test
    fun layoutAndAlignment() {
        val p = ReaderPrefs(scroll = true, twoColumnsOnWideScreens = false, align = Align.START).toEpub()
        assertEquals(true, p.scroll)
        assertEquals(ColumnCount.ONE, p.columnCount)
        assertEquals(TextAlign.START, p.textAlign)
    }

    @Test
    fun aLightPageGoesDarkWithTheApp() {
        val sepia = ReaderPrefs(theme = ReaderTheme.SEPIA)
        assertEquals(ReaderTheme.DARK, sepia.forApp(appDark = true, pureBlack = false).theme)
        assertEquals(ReaderTheme.BLACK, sepia.forApp(appDark = true, pureBlack = true).theme)
        assertEquals(ReaderTheme.SEPIA, sepia.forApp(appDark = false, pureBlack = false).theme)
        assertEquals("turned off, the page keeps its theme", ReaderTheme.SEPIA, sepia.copy(followDark = false).forApp(true, false).theme)
        val dark = ReaderPrefs(theme = ReaderTheme.BLACK)
        assertEquals("a dark theme stays as chosen", ReaderTheme.BLACK, dark.forApp(appDark = true, pureBlack = false).theme)
    }
}
