package io.github.nitesh000.folio.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** App-wide settings. */
@Serializable
data class AppSettings(
    /** File name of the selected model inside the models folder, if any. */
    val modelFile: String? = null,
    /** Chapters Codex keeps processed beyond the one being read. */
    val lookahead: Int = 2,
    /** Process earlier chapters (when opening a book mid-way) only while charging. */
    val backfillWhileCharging: Boolean = true,
    /** Only run Codex while the phone is charging at all. */
    val onlyWhileCharging: Boolean = false,
    /** Ask the model to rewrite descriptions; otherwise the instant fact summary is used. */
    val modelDescriptions: Boolean = true,
    val dynamicColor: Boolean = true,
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
