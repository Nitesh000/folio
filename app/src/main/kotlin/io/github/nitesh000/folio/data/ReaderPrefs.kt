package io.github.nitesh000.folio.data

import kotlinx.serialization.Serializable

/** How names that Codex knows are marked in the text. */
@Serializable
enum class NameMarking { UNDERLINE, HIGHLIGHT, OFF }

@Serializable
enum class ReaderTheme { LIGHT, SEPIA, DARK, BLACK, CUSTOM }

@Serializable
enum class Align { START, JUSTIFY }

/**
 * Every reading preference the user can change. Global defaults live in [Settings]; a book can override any of
 * them. Values are stored as plain numbers so they survive library upgrades.
 */
@Serializable
data class ReaderPrefs(
    // Text
    val fontFamily: String = "serif",
    val fontSize: Double = 1.0,
    val fontWeight: Double = 1.0,
    val lineHeight: Double = 1.5,
    val paragraphSpacing: Double = 0.5,
    val paragraphIndent: Double = 0.0,
    val wordSpacing: Double = 0.0,
    val letterSpacing: Double = 0.0,
    val align: Align = Align.JUSTIFY,
    val hyphens: Boolean = true,
    val ligatures: Boolean = true,
    val publisherStyles: Boolean = false,
    val textNormalization: Boolean = false,
    // Layout
    val scroll: Boolean = false,
    val pageMargins: Double = 1.0,
    val twoColumnsOnWideScreens: Boolean = true,
    // Colours
    val theme: ReaderTheme = ReaderTheme.LIGHT,
    val customBackground: Int = 0xFFF5EFE3.toInt(),
    val customText: Int = 0xFF1E2A4A.toInt(),
    val dimImagesInDark: Boolean = true,
    /** In dark mode a light page theme turns dark (black with "pure black"), so opening a book never dazzles. */
    val followDark: Boolean = true,
    // Behaviour
    val tapZonesTurnPages: Boolean = true,
    val volumeKeysTurnPages: Boolean = false,
    val keepScreenOn: Boolean = false,
    /** While reading, ask the screen for its slowest refresh rate (saves battery on 90/120 Hz screens). */
    val lowRefresh: Boolean = false,
    val fullscreen: Boolean = true,
    val showProgress: Boolean = true,
    val nameMarking: NameMarking = NameMarking.UNDERLINE,
)
