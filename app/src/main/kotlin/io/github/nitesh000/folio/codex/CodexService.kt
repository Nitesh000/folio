package io.github.nitesh000.folio.codex

import android.content.Context
import android.os.BatteryManager
import androidx.core.content.getSystemService
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import io.github.nitesh000.codex.Codex
import io.github.nitesh000.codex.CodexConfig
import io.github.nitesh000.codex.epub.EpubBook
import io.github.nitesh000.codex.model.Position
import io.github.nitesh000.codex.query.Description
import io.github.nitesh000.codex.text.NameMatcher
import io.github.nitesh000.folio.data.Book
import io.github.nitesh000.folio.data.CodexDetail
import io.github.nitesh000.folio.data.Settings
import io.github.nitesh000.folio.data.SqliteCodexStore
import io.github.nitesh000.folio.llama.LlamaEngine
import io.github.nitesh000.folio.model.ModelManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

/** What Codex is doing for a book, for the reader's status line. */
data class CodexStatus(
    val processed: Int = 0,
    val working: Int? = null,
    val pending: Int = 0,
    val modelMissing: Boolean = false,
    /** Passages of [working] finished so far, and how many it has. */
    val passage: Int = 0,
    val passages: Int = 0,
    /** Measured on this phone with the current model; null until a passage has been timed. */
    val secondsPerPassage: Int? = null,
)

/**
 * Owns the Codex engine for the app. Everything is lazy: the model engine is created only when a chapter or a
 * description actually needs it, and it unloads itself when idle (see [LlamaEngine]).
 */
class CodexService(
    private val context: Context,
    private val settings: Settings,
    private val models: ModelManager,
    val store: SqliteCodexStore,
) {
    private var engine: LlamaEngine? = null
    private var engineFile: File? = null
    private var codex: Codex? = null
    private var codexKey: Pair<Int, CodexDetail>? = null

    private val _status = MutableStateFlow<Map<String, CodexStatus>>(emptyMap())
    val status: StateFlow<Map<String, CodexStatus>> = _status.asStateFlow()

    /** Codex for queries and processing. Without a model it still answers from what it already knows. */
    @Synchronized
    fun codex(): Codex {
        val model = models.selected()?.takeIf { models.deviceSupported }
        val app = settings.app.value
        val key = app.lookahead to app.codexDetail
        if (codex == null || model != engineFile) {
            engine?.close()
            engine = model?.let { LlamaEngine(it, contextTokens = 4096) }
            engineFile = model
            codex = null
        }
        if (codex == null || codexKey != key) {
            codex = Codex(store, engine, CodexConfig(lookahead = app.lookahead, maxOutputTokens = app.codexDetail.outputTokens))
            codexKey = key
        }
        return codex!!
    }

    val hasModel: Boolean get() = models.selected() != null && models.deviceSupported

    fun source(book: Book): EpubBook = EpubBook(book.file, book.id)

    suspend fun matcher(
        bookId: String,
        upTo: Position,
    ): NameMatcher = codex().nameMatcher(bookId, upTo)

    /** Instant description from facts; never runs the model. */
    suspend fun quickDescription(
        bookId: String,
        entityId: String,
        at: Position,
    ): Description? = codex().describe(bookId, entityId, at, allowGenerate = false)

    /** Model-written description (cached per visible facts). Falls back to the instant one. */
    suspend fun fullDescription(
        bookId: String,
        entityId: String,
        at: Position,
    ): Description? = codex().describe(bookId, entityId, at, allowGenerate = settings.app.value.modelDescriptions && hasModel)

    /** Called when the reader moves. Schedules work only if a chapter the reader needs soon is missing. */
    suspend fun onReaderMoved(book: Book) {
        refreshStatus(book)
        val s = _status.value[book.id] ?: return
        if (s.pending > 0 && hasModel) schedule(book.id)
    }

    suspend fun refreshStatus(book: Book) {
        val pending =
            EpubBook(book.file, book.id).use { src ->
                codex().pendingChapters(src, book.position, backfill = backfillAllowed())
            }
        val needed = pending.count { it in book.position.chapter..book.position.chapter + settings.app.value.lookahead }
        _status.update { m ->
            m + (
                book.id to
                    (m[book.id] ?: CodexStatus()).copy(
                        processed = store.processedCount(book.id),
                        pending = if (backfillAllowed()) pending.size else needed,
                        modelMissing = !hasModel,
                        secondsPerPassage = secondsPerPassage(),
                    )
            )
        }
    }

    internal fun setWorking(
        bookId: String,
        chapter: Int?,
        passage: Int,
        passages: Int,
    ) = _status.update { m ->
        m + (
            bookId to
                (m[bookId] ?: CodexStatus()).copy(
                    working = chapter,
                    passage = passage,
                    passages = passages,
                    secondsPerPassage = secondsPerPassage(),
                )
        )
    }

    private val speed by lazy { context.getSharedPreferences("codex_speed", Context.MODE_PRIVATE) }

    /** Rolling average of how long one passage takes with the selected model on this phone. */
    internal fun recordPassage(millis: Long) {
        val key = settings.app.value.modelFile ?: return
        val old = speed.getLong(key, 0)
        speed.edit().putLong(key, if (old == 0L) millis else (old * 3 + millis) / 4).apply()
    }

    fun secondsPerPassage(): Int? =
        settings.app.value.modelFile
            ?.let { speed.getLong(it, 0) }
            ?.takeIf { it > 0 }
            ?.let { (it / 1000).toInt() }

    fun backfillAllowed(): Boolean = !settings.app.value.backfillWhileCharging || isCharging()

    private fun isCharging(): Boolean = context.getSystemService<BatteryManager>()?.isCharging == true

    fun schedule(bookId: String) {
        val constraints =
            Constraints
                .Builder()
                .setRequiresBatteryNotLow(true)
                .setRequiresStorageNotLow(true)
                .setRequiresCharging(settings.app.value.onlyWhileCharging)
                .build()
        val request =
            OneTimeWorkRequestBuilder<CodexWorker>()
                .setConstraints(constraints)
                .setInputData(workDataOf(CodexWorker.BOOK_ID to bookId))
                .addTag("codex")
                .build()
        WorkManager.getInstance(context).enqueueUniqueWork("codex-$bookId", ExistingWorkPolicy.KEEP, request)
    }

    fun cancel(bookId: String) = WorkManager.getInstance(context).cancelUniqueWork("codex-$bookId")

    /** Stops all work and frees the model, e.g. when the user switches models. */
    @Synchronized
    fun release() {
        WorkManager.getInstance(context).cancelAllWorkByTag("codex")
        engine?.close()
        engine = null
        engineFile = null
        codex = null
    }
}
