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

/**
 * The whole app's colours. FOLIO is Folio's own paper-and-ink look, coloured by the [Accent] picker; the others are
 * complete palettes (each in a light and a dark version) and leave the accent aside.
 */
@Serializable
enum class AppPalette { FOLIO, LIBRARY, CATPPUCCIN, DRACULA, NORD, GRUVBOX, TOKYO_NIGHT, ROSE_PINE, EVERFOREST, SOLARIZED, FESTIVE, MONO }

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
    /** With an API-key provider, which reads a whole chapter per request. */
    val cloudOutputTokens: Int,
) {
    QUICK(320, 1500),
    BALANCED(512, 2500),
    DETAILED(900, 4000),
}

/** Where Codex's model runs: on the phone (Gemini Nano or a downloaded model) or at a provider with an API key. */
@Serializable
enum class CodexEngine { PHONE, CLOUD }

/**
 * One fallback AI provider, tried in order when the main one (and the fallbacks before it) can't answer. The same
 * provider may appear more than once, say with another key or model. Its key is kept with [CloudKeys] under
 * "fb:<id>"; address, model and pace are the preset's when null.
 */
@Serializable
data class CloudSlot(
    val id: String,
    val provider: String,
    val baseUrl: String? = null,
    val model: String? = null,
    val rpm: Int? = null,
)

/** App-wide settings. */
@Serializable
data class AppSettings(
    val codexEngine: CodexEngine = CodexEngine.PHONE,
    /** Provider preset id (see Providers). */
    val cloudProvider: String = "gemini",
    /** Address and model the reader changed from the preset's, per provider id. */
    val cloudBaseUrls: Map<String, String> = emptyMap(),
    val cloudModels: Map<String, String> = emptyMap(),
    /** Requests per minute, per provider id; the preset's when absent. */
    val cloudRpm: Map<String, Int> = emptyMap(),
    /** Providers tried in order after the main one (at most CloudChain.MAX_FALLBACKS). */
    val cloudFallbacks: List<CloudSlot> = emptyList(),
    /** Chapters sent at once. */
    val cloudParallel: Int = 4,
    /** Most requests a day (0 = no limit). */
    val cloudDailyLimit: Int = 0,
    /** When the provider can't be reached, carry on with the phone's own model. */
    val cloudFallback: Boolean = true,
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
    /** Show where each Codex note came from (chapter and paragraph) and the chapter-by-chapter Notes section. */
    val codexParagraphs: Boolean = false,
    /** Allow model downloads over mobile data. */
    val downloadOverMobileData: Boolean = false,
    // Look and feel
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val accent: Accent = Accent.INK,
    val palette: AppPalette = AppPalette.FOLIO,
    /** True black backgrounds in dark mode (saves power on OLED screens). */
    val pureBlack: Boolean = false,
    val libraryLayout: LibraryLayout = LibraryLayout.GRID,
    val coverSize: CoverSize = CoverSize.MEDIUM,
    val librarySort: LibrarySort = LibrarySort.RECENT,
    val haptics: Boolean = true,
    /** How strong Folio's taps are, 1 (faint) to 10 (full). */
    val hapticStrength: Int = 6,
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
