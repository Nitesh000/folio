package io.github.nitesh000.folio.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** App colour themes. DYNAMIC follows the wallpaper (Android 12+). */
@Serializable
enum class Accent { INK, AMBER, FOREST, ROSE, OCEAN, LAVENDER, DYNAMIC }

@Serializable
enum class LibraryLayout { GRID, LIST }

@Serializable
enum class CoverSize { SMALL, MEDIUM, LARGE }

@Serializable
enum class LibrarySort { RECENT, TITLE, AUTHOR, ADDED, PROGRESS }

/**
 * How much Codex writes per passage. Writing is most of the time on a phone, and entries come most important
 * first, so a smaller budget drops only the minor ones.
 */
enum class CodexDetail(
    val outputTokens: Int,
) {
    QUICK(320),
    BALANCED(512),
    DETAILED(900),
}

/** App-wide settings. */
@Serializable
data class AppSettings(
    /** Use Gemini Nano (built into some phones) for Codex when the phone has it. */
    val geminiNano: Boolean = true,
    /** File name of the selected model inside the models folder, if any. */
    val modelFile: String? = null,
    /** Chapters Codex keeps processed beyond the one being read. */
    val lookahead: Int = 2,
    /** Slow Codex down, or let it rest, when the phone warms up. */
    val keepCool: Boolean = true,
    /** Only run Codex while the phone is charging at all. */
    val onlyWhileCharging: Boolean = false,
    /** Ask the model to rewrite descriptions; otherwise the instant fact summary is used. */
    val modelDescriptions: Boolean = true,
    /** Allow model downloads over mobile data. */
    val downloadOverMobileData: Boolean = false,
    // Look and feel
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accent: Accent = Accent.INK,
    /** True black backgrounds in dark mode (saves power on OLED screens). */
    val pureBlack: Boolean = false,
    val libraryLayout: LibraryLayout = LibraryLayout.GRID,
    val coverSize: CoverSize = CoverSize.MEDIUM,
    val librarySort: LibrarySort = LibrarySort.RECENT,
    val haptics: Boolean = true,
    val codexDetail: CodexDetail = CodexDetail.QUICK,
    /** A folder (document tree URI) whose EPUBs are added to the library automatically. */
    val libraryFolder: String? = null,
)

/** Settings in one small JSON file in SharedPreferences, exposed as flows. */
class Settings(
    context: Context,
) {
    private val prefs = context.getSharedPreferences("folio", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    private val _app = MutableStateFlow(read("app", AppSettings.serializer()) ?: AppSettings())
    val app: StateFlow<AppSettings> = _app.asStateFlow()

    private val _reader = MutableStateFlow(read("reader", ReaderPrefs.serializer()) ?: ReaderPrefs())

    /** Default reading preferences for books without their own. */
    val reader: StateFlow<ReaderPrefs> = _reader.asStateFlow()

    fun updateApp(change: (AppSettings) -> AppSettings) {
        _app.value = change(_app.value).also { write("app", AppSettings.serializer(), it) }
    }

    fun updateReader(change: (ReaderPrefs) -> ReaderPrefs) {
        _reader.value = change(_reader.value).also { write("reader", ReaderPrefs.serializer(), it) }
    }

    private fun <T> read(
        key: String,
        serializer: kotlinx.serialization.KSerializer<T>,
    ): T? = prefs.getString(key, null)?.let { runCatching { json.decodeFromString(serializer, it) }.getOrNull() }

    private fun <T> write(
        key: String,
        serializer: kotlinx.serialization.KSerializer<T>,
        value: T,
    ) = prefs.edit().putString(key, json.encodeToString(serializer, value)).apply()
}
