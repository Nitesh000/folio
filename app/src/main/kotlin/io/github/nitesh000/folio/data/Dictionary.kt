package io.github.nitesh000.folio.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/** One meaning of a word, as the dictionary gives it. */
data class Meaning(
    val partOfSpeech: String,
    val definition: String,
    val example: String?,
    /** Other words with this meaning, the looked-up word included. */
    val words: String?,
)

/**
 * What a lookup found: the dictionary form of the word ("ran" → "run") and its meanings, and the base words an
 * inflected form may also come from ("running" is a word of its own and also a form of "run").
 */
data class Definition(
    val word: String,
    val headword: String,
    val meanings: List<Meaning>,
    val alsoFormOf: List<Pair<String, List<Meaning>>> = emptyList(),
)

/**
 * An offline English dictionary (Open English WordNet, CC BY 4.0), downloaded only when the reader first asks
 * for a definition. About 7 MB to download and 18 MB on the phone; lookups are one indexed query.
 */
class Dictionary(
    context: Context,
) {
    sealed interface State {
        data object Missing : State

        data class Downloading(
            val fraction: Float,
        ) : State

        data object Ready : State

        data class Failed(
            val message: String,
        ) : State
    }

    @Serializable
    private data class Index(
        val version: Int,
        val file: String,
        val bytes: Long,
        val size: Long,
        val sha256: String,
    )

    private val dir = File(context.filesDir, "dictionary")
    private val file = File(dir, "wordnet.db")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var db: SQLiteDatabase? = null

    private val _state = MutableStateFlow(if (file.exists()) State.Ready else State.Missing)
    val state: StateFlow<State> = _state.asStateFlow()

    /** Space the dictionary takes on the phone, in bytes (0 when not downloaded). */
    val sizeOnPhone: Long get() = if (file.exists()) file.length() else 0

    /** Starts the download (once); progress and the result show in [state]. */
    fun download() {
        if (job?.isActive == true || _state.value == State.Ready) return
        _state.value = State.Downloading(0f)
        job =
            scope.launch {
                _state.value =
                    try {
                        fetch()
                        State.Ready
                    } catch (e: Exception) {
                        State.Failed(e.message ?: "The download didn't finish.")
                    }
            }
    }

    private suspend fun fetch() {
        val index = Json { ignoreUnknownKeys = true }.decodeFromString(Index.serializer(), get(BASE + "wordnet.json").use { it.readText() })
        dir.mkdirs()
        val tmp = File(dir, "wordnet.db.part")
        val digest = MessageDigest.getInstance("SHA-256")
        val c = open(BASE + index.file)
        try {
            var read = 0L
            GZIPInputStream(CountingStream(c.inputStream) { n -> read = n }).use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        _state.value = State.Downloading((read.toFloat() / index.bytes).coerceIn(0f, 1f))
                    }
                }
            }
        } finally {
            c.disconnect()
        }
        val sha = digest.digest().joinToString("") { "%02x".format(it) }
        if (sha != index.sha256) {
            tmp.delete()
            error("The download was damaged. Please try again.")
        }
        if (!tmp.renameTo(file)) error("Couldn't save the dictionary.")
    }

    private fun get(url: String) =
        open(url).let { c ->
            try {
                c.inputStream.bufferedReader()
            } catch (e: Exception) {
                c.disconnect()
                throw e
            }
        }

    private fun open(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000
        c.readTimeout = 30_000
        if (c.responseCode != 200) {
            c.disconnect()
            error("The dictionary couldn't be downloaded (${c.responseCode}).")
        }
        return c
    }

    /** Deletes the downloaded dictionary. */
    fun remove() {
        job?.cancel()
        synchronized(this) {
            db?.close()
            db = null
        }
        dir.deleteRecursively()
        _state.value = State.Missing
    }

    private fun database(): SQLiteDatabase? =
        synchronized(this) {
            db ?: if (file.exists()) {
                SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).also { db = it }
            } else {
                null
            }
        }

    /** Meanings of [text] (its first word), trying the dictionary forms of an inflected word in turn. */
    suspend fun define(text: String): Definition? =
        withContext(Dispatchers.IO) {
            val word =
                text
                    .trim()
                    .split(Regex("\\s+"))
                    .firstOrNull()
                    ?.trim { !it.isLetterOrDigit() }
                    ?.takeIf { it.isNotEmpty() }
            word ?: return@withContext null
            val db = database() ?: return@withContext null
            val phrase = text.trim().lowercase().trim { !it.isLetterOrDigit() }
            val found =
                (listOf(phrase) + Morphy.candidates(word.lowercase()) { db.irregular(it) })
                    .distinct()
                    .mapNotNull { c -> db.meanings(c).takeIf { it.isNotEmpty() }?.let { c to it } }
            val (head, meanings) = found.firstOrNull() ?: return@withContext Definition(word, word, emptyList())
            // The base words, unless the selection was a phrase found as it is.
            val also = if (head == phrase && phrase.contains(' ')) emptyList() else found.drop(1).take(2)
            Definition(word, head, meanings, also)
        }

    private fun SQLiteDatabase.meanings(word: String): List<Meaning> =
        rawQuery(
            "SELECT s.pos, s.def, s.ex, s.words FROM senses x JOIN synsets s ON s.id = x.synset WHERE x.word = ? " +
                "ORDER BY x.rank, s.pos LIMIT 24",
            arrayOf(word),
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(Meaning(c.getString(0), c.getString(1), c.getStringOrNull(2), c.getStringOrNull(3)))
                }
            }
        }

    private fun SQLiteDatabase.irregular(form: String): List<String> =
        rawQuery("SELECT word FROM forms WHERE form = ?", arrayOf(form)).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }

    private fun android.database.Cursor.getStringOrNull(i: Int) = if (isNull(i)) null else getString(i)

    private class CountingStream(
        private val inner: java.io.InputStream,
        private val onCount: (Long) -> Unit,
    ) : java.io.InputStream() {
        private var count = 0L

        override fun read(): Int = inner.read().also { if (it >= 0) onCount(++count) }

        override fun read(
            b: ByteArray,
            off: Int,
            len: Int,
        ): Int =
            inner.read(b, off, len).also {
                if (it > 0) {
                    count += it
                    onCount(count)
                }
            }

        override fun close() = inner.close()
    }

    companion object {
        /** Built from Open English WordNet by the site workflow and served with the Folio site. */
        const val BASE = "https://nitesh000.github.io/folio/dict/"
    }
}

/** WordNet's "morphy": the dictionary forms an inflected English word may come from. */
object Morphy {
    private val RULES =
        listOf(
            "s" to "",
            "ses" to "s",
            "xes" to "x",
            "zes" to "z",
            "ches" to "ch",
            "shes" to "sh",
            "men" to "man",
            "ies" to "y",
            "es" to "e",
            "es" to "",
            "ed" to "e",
            "ed" to "",
            "ing" to "e",
            "ing" to "",
            "er" to "",
            "est" to "",
            "er" to "e",
            "est" to "e",
            "ied" to "y",
            "ier" to "y",
            "iest" to "y",
            "'s" to "",
        )

    fun candidates(
        word: String,
        irregular: (String) -> List<String> = { emptyList() },
    ): List<String> {
        val out = LinkedHashSet<String>()
        out += word
        out += irregular(word)
        for ((suffix, ending) in RULES) {
            if (!word.endsWith(suffix) || word.length <= suffix.length + 1) continue
            val stem = word.dropLast(suffix.length)
            out += stem + ending
            // "running" → "runn" → "run"
            if (ending.isEmpty() && stem.length > 2 && stem.last() == stem[stem.length - 2]) out += stem.dropLast(1)
        }
        return out.toList()
    }
}
