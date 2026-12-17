package io.github.nitesh000.folio.codex

import android.content.Context
import android.os.BatteryManager
import androidx.core.content.getSystemService
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import io.github.nitesh000.codex.Codex
import io.github.nitesh000.codex.CodexConfig
import io.github.nitesh000.codex.RefineEvent
import io.github.nitesh000.codex.RefineResult
import io.github.nitesh000.codex.epub.EpubBook
import io.github.nitesh000.codex.llm.LlmEngine
import io.github.nitesh000.codex.model.Position
import io.github.nitesh000.codex.query.Description
import io.github.nitesh000.codex.text.NameMatcher
import io.github.nitesh000.folio.codex.cloud.ChainEngine
import io.github.nitesh000.folio.codex.cloud.CloudChain
import io.github.nitesh000.folio.codex.cloud.CloudConfig
import io.github.nitesh000.folio.codex.cloud.CloudEngine
import io.github.nitesh000.folio.codex.cloud.CloudKeys
import io.github.nitesh000.folio.codex.cloud.CloudUnavailable
import io.github.nitesh000.folio.codex.cloud.CloudUsage
import io.github.nitesh000.folio.codex.cloud.Provider
import io.github.nitesh000.folio.codex.cloud.ProviderNotice
import io.github.nitesh000.folio.codex.cloud.Providers
import io.github.nitesh000.folio.data.AppSettings
import io.github.nitesh000.folio.data.Book
import io.github.nitesh000.folio.data.CloudSlot
import io.github.nitesh000.folio.data.CodexDetail
import io.github.nitesh000.folio.data.CodexEngine
import io.github.nitesh000.folio.data.Settings
import io.github.nitesh000.folio.data.SqliteCodexStore
import io.github.nitesh000.folio.llama.LlamaEngine
import io.github.nitesh000.folio.model.ModelManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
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
    /** Why the last job stopped, if it failed. */
    val error: String? = null,
    /** When the passage in progress started (elapsedRealtime), for "3 min so far". */
    val passageStarted: Long = 0,
    /** Off until the reader starts it; paused or stopped by the reader since. */
    val hold: CodexHold = CodexHold.OFF,
)

/** One entry being read again at the reader's request ([CodexService.improve]). */
sealed interface Improving {
    data class Working(
        val event: RefineEvent,
    ) : Improving

    data class Done(
        val result: RefineResult,
    ) : Improving

    data class Failed(
        val message: String,
    ) : Improving
}

private const val NANO = "gemini-nano"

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
    /** Gemini Nano from the system, when the phone has it. Checked once at start and in Settings. */
    val nano = GeminiNano()

    /** Slows Codex down or rests it when the phone warms up (Settings → Codex → Keep the phone cool). */
    val pacer = ThermalPacer(context) { settings.app.value.keepCool }

    private var engine: LlmEngine? = null
        set(value) {
            field = value
            engineFlow.value = value as? LlamaEngine
        }
    private val engineFlow = MutableStateFlow<LlamaEngine?>(null)

    /** What the model is doing right now (tokens read and written), for "it's working" feedback. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val progress: kotlinx.coroutines.flow.Flow<LlamaEngine.Progress?> =
        engineFlow.flatMapLatest { it?.progress ?: kotlinx.coroutines.flow.flowOf(null) }
    private var engineKey: String? = null
    private var codex: Codex? = null
    private var codexKey: Triple<Int, CodexDetail, Boolean>? = null

    /** The reader's own pause or stop, per book (see [pause], [stop], [start]). */
    val holds = CodexHolds.of(context.getSharedPreferences("codex_hold", Context.MODE_PRIVATE))

    /** API keys, encrypted with a key kept in the phone's keystore. */
    val keys = CloudKeys(context)

    /** Requests and tokens sent to the provider today. */
    val usage = CloudUsage(context) { settings.app.value.cloudDailyLimit }

    /** Set when the provider couldn't be used; until then Codex uses the phone's model (if allowed) or waits. */
    @Volatile
    private var cloudPausedUntil = 0L

    /** Why the provider is paused, while it is. */
    @Volatile
    var cloudNote: String? = null
        private set

    /**
     * Set when Android refused Gemini Nano (Folio went to the background, or its battery allowance ran out).
     * While set, Codex uses the downloaded model if there is one; it clears when Folio is opened again.
     */
    @Volatile
    private var nanoPausedUntil = 0L

    private val _status = MutableStateFlow<Map<String, CodexStatus>>(emptyMap())
    val status: StateFlow<Map<String, CodexStatus>> = _status.asStateFlow()

    private val localModel: File? get() = models.selected()?.takeIf { models.deviceSupported }

    /** Whether Gemini Nano is the engine Codex would use right now. */
    val usingNano: Boolean
        get() = settings.app.value.geminiNano && nano.ready && System.currentTimeMillis() >= nanoPausedUntil

    /** The provider chosen in Settings. */
    fun provider(app: AppSettings = settings.app.value): Provider = Providers.byId(app.cloudProvider)

    /** The provider setup Codex would use, or null while it's incomplete (no key, no model, no address). */
    fun cloudConfig(app: AppSettings = settings.app.value): CloudConfig? {
        val p = provider(app)
        return configOf(p, keys.get(p.id), app.cloudBaseUrls[p.id], app.cloudModels[p.id], app.cloudRpm[p.id], app)
    }

    /** A fallback's setup, or null while it's incomplete. */
    fun fallbackConfig(
        slot: CloudSlot,
        app: AppSettings = settings.app.value,
    ): CloudConfig? = configOf(Providers.byId(slot.provider), keys.get(fallbackKey(slot)), slot.baseUrl, slot.model, slot.rpm, app)

    private fun configOf(
        p: Provider,
        key: String?,
        baseUrl: String?,
        model: String?,
        rpm: Int?,
        app: AppSettings,
    ): CloudConfig? {
        val base = baseUrl ?: p.baseUrl
        val name = model ?: p.model
        if (p.needsKey && key.isNullOrBlank()) return null
        if (name.isBlank() || !(base.startsWith("http://") || base.startsWith("https://")) || base.length < 12) return null
        return CloudConfig(
            protocol = p.protocol,
            baseUrl = base,
            model = name,
            apiKey = key,
            rpm = rpm ?: p.rpm,
            parallel = app.cloudParallel,
            contextTokens = p.contextTokens,
        )
    }

    /** Which providers have said no, and until when; shared by every engine built on [links]. */
    val chain = CloudChain()

    /** The main provider, then the fallbacks, in the order Codex tries them. */
    fun links(app: AppSettings = settings.app.value): List<CloudChain.Link> {
        val main = provider(app)
        return listOf(CloudChain.Link(MAIN_LINK, main.name, cloudConfig(app), main.local)) +
            app.cloudFallbacks.take(CloudChain.MAX_FALLBACKS).mapIndexed { i, slot ->
                val p = Providers.byId(slot.provider)
                CloudChain.Link(fallbackKey(slot), "Fallback ${i + 1} · ${p.name}", fallbackConfig(slot, app), p.local)
            }
    }

    /** Whether the API-key provider is the engine Codex would use right now. */
    val usingCloud: Boolean
        get() {
            val app = settings.app.value
            return app.codexEngine == CodexEngine.CLOUD &&
                System.currentTimeMillis() >= cloudPausedUntil &&
                links(app).any { it.config != null }
        }

    /** Tell the reader Codex moved to another provider: one notice per switch, not per failed request. */
    private fun announce(switch: CloudChain.Switch) {
        cloudNote = switch.why.message
        // With no fallbacks there's nowhere to switch to; Codex pauses and says so in its own notification.
        if (links().count { it.config != null } < 2) return
        ProviderNotice.post(context, switch)
    }

    /** The phone's own models may run: always with "On this phone", and as a fallback if the reader allows it. */
    private val phoneAllowed: Boolean
        get() = settings.app.value.let { it.codexEngine == CodexEngine.PHONE || it.cloudFallback }

    /** Codex for queries and processing. Without a model it still answers from what it already knows. */
    @Synchronized
    fun codex(): Codex {
        val app = settings.app.value
        val links = if (usingCloud) links(app) else emptyList()
        val cloud = links.isNotEmpty()
        val key = Triple(app.lookahead, app.codexDetail, cloud)
        val local = localModel?.takeIf { phoneAllowed }
        val wanted =
            when {
                cloud -> {
                    "cloud:" +
                        links.joinToString {
                            it.id + "=" +
                                it.config?.copy(
                                    apiKey =
                                        it.config.apiKey
                                            ?.hashCode()
                                            ?.toString(),
                                )
                        }
                }

                usingNano && phoneAllowed -> {
                    NANO
                }

                else -> {
                    local?.path
                }
            }
        if (codex == null || wanted != engineKey) {
            (engine as? LlamaEngine)?.close()
            engine =
                when {
                    cloud -> {
                        ChainEngine(links, chain, { CloudEngine(it, usage) }, ::announce)
                    }

                    wanted == NANO -> {
                        nano.engine()
                    }

                    local != null -> {
                        LlamaEngine(
                            local,
                            contextTokens = 4096,
                            lanes = LlamaEngine.defaultLanes(totalRam()),
                            pace = pacer::pace,
                        )
                    }

                    else -> {
                        null
                    }
                }
            engineKey = wanted
            codex = null
        }
        if (codex == null || codexKey != key) {
            val config =
                if (cloud) {
                    // A whole chapter per request: room for more entries and a longer answer.
                    CodexConfig(lookahead = app.lookahead, maxOutputTokens = app.codexDetail.cloudOutputTokens, maxEntries = 15)
                } else {
                    CodexConfig(lookahead = app.lookahead, maxOutputTokens = app.codexDetail.outputTokens)
                }
            codex = Codex(store, engine, config)
            codexKey = key
        }
        return codex!!
    }

    /** True when some model can run Codex now (the API-key provider, Gemini Nano or a downloaded one). */
    val hasModel: Boolean
        get() = usingCloud || (phoneAllowed && (usingNano || localModel != null))

    /**
     * The provider couldn't be used. A passing problem (no network, rate limit, today's limit) pauses it for a
     * while; a bad key or model pauses it until Settings change. Meanwhile the phone's model takes over if allowed.
     */
    fun cloudRefused(e: CloudUnavailable) {
        cloudPausedUntil =
            when {
                !e.temporary -> Long.MAX_VALUE
                e.resumeAt != null -> e.resumeAt
                else -> System.currentTimeMillis() + 15 * 60_000L
            }
        cloudNote = e.message
    }

    /** When a paused provider may be asked again, or null when it isn't paused or waits for Settings to change. */
    val cloudResumesAt: Long?
        get() = cloudPausedUntil.takeIf { it != Long.MAX_VALUE && it > System.currentTimeMillis() }

    /**
     * Carries on with [bookId] by itself once the provider allows (after the current job ends), so a rate limit or
     * a used-up quota stops Codex and starts it again at the right time.
     */
    fun resumeLater(
        bookId: String,
        at: Long,
        policy: ExistingWorkPolicy = ExistingWorkPolicy.APPEND_OR_REPLACE,
    ) {
        // Paused or stopped by the reader: the provider being ready again is no reason to start.
        if (!holds.mayRun(bookId)) return
        val constraints =
            Constraints
                .Builder()
                .setRequiresStorageNotLow(true)
                .setRequiresCharging(settings.app.value.onlyWhileCharging)
                .apply { if (!provider().local) setRequiredNetworkType(androidx.work.NetworkType.CONNECTED) }
                .build()
        val request =
            OneTimeWorkRequestBuilder<CodexWorker>()
                .setConstraints(constraints)
                .setInitialDelay((at - System.currentTimeMillis()).coerceAtLeast(0) + 5_000, java.util.concurrent.TimeUnit.MILLISECONDS)
                .setInputData(workDataOf(CodexWorker.BOOK_ID to bookId, CodexWorker.CATCH_UP to false))
                .addTag("codex")
                .build()
        WorkManager.getInstance(context).enqueueUniqueWork("codex-$bookId", policy, request)
    }

    /** Settings for the provider changed: try it again straight away. */
    fun cloudChanged() {
        cloudPausedUntil = 0L
        cloudNote = null
        chain.reset()
    }

    /** Android said no to Gemini Nano; fall back to the downloaded model, or wait until Folio is open again. */
    fun nanoRefused(e: NanoUnavailable) {
        nanoPausedUntil = if (e.untilForeground) Long.MAX_VALUE else System.currentTimeMillis() + 60 * 60_000L
        nanoNote = e.reason
    }

    /** Why Gemini Nano is paused, while it is. */
    @Volatile
    var nanoNote: String? = null
        private set

    /** Folio came on screen: Gemini Nano may run again. */
    fun onForeground() {
        if (nanoPausedUntil == Long.MAX_VALUE) {
            nanoPausedUntil = 0L
            nanoNote = null
        }
    }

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
    ): Description? =
        try {
            codex().describe(bookId, entityId, at, allowGenerate = settings.app.value.modelDescriptions && hasModel)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // The model couldn't write it (Gemini Nano refused, out of memory...): the summary from facts will do.
            if (e is NanoUnavailable) nanoRefused(e)
            if (e is CloudUnavailable) cloudRefused(e)
            quickDescription(bookId, entityId, at)
        }

    // ---- improving an entry ------------------------------------------------------------------------------

    /** Corrections of entries the reader asked for (see [improve]), by [improveKey]. */
    val improving: StateFlow<Map<String, Improving>> get() = _improving.asStateFlow()
    private val _improving = MutableStateFlow<Map<String, Improving>>(emptyMap())

    /** Outlives the page it was started from: leaving the entry doesn't throw away a half-done correction. */
    private val improveScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun improveKey(
        bookId: String,
        entityId: String,
    ): String = "$bookId/$entityId"

    /**
     * Reads everything about [entityId] up to [at] again and rewrites its entry, steered by the reader's
     * [request] ("he's her brother, not her father"). Follow it in [improving]; does nothing if it's already
     * running for this entry.
     */
    fun improve(
        book: Book,
        entityId: String,
        at: Position,
        request: String?,
    ) {
        val key = improveKey(book.id, entityId)
        if (_improving.value[key] is Improving.Working) return
        _improving.update { it + (key to Improving.Working(RefineEvent.Gathering)) }
        improveScope.launch {
            val outcome =
                try {
                    source(book).use { src ->
                        val result =
                            codex().refine(src, entityId, at, request?.trim()?.ifEmpty { null }) { event ->
                                _improving.update { it + (key to Improving.Working(event)) }
                            }
                        Improving.Done(result)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (e is NanoUnavailable) nanoRefused(e)
                    if (e is CloudUnavailable) cloudRefused(e)
                    Improving.Failed(e.message?.takeIf { it.isNotBlank() } ?: "The model couldn't answer.")
                }
            _improving.update { it + (key to outcome) }
        }
    }

    /** Clears a finished correction's result once it has been shown. */
    fun dismissImprove(
        bookId: String,
        entityId: String,
    ) = _improving.update { it - improveKey(bookId, entityId) }

    /** Called when the reader moves. Schedules work only if a chapter the reader needs soon is missing. */
    suspend fun onReaderMoved(book: Book) {
        refreshStatus(book)
        val s = _status.value[book.id] ?: return
        if (s.pending > 0 && hasModel) schedule(book.id)
    }

    suspend fun refreshStatus(book: Book) {
        val pending =
            EpubBook(book.file, book.id).use { src ->
                codex().pendingChapters(src, book.position)
            }
        _status.update { m ->
            m + (
                book.id to
                    (m[book.id] ?: CodexStatus()).copy(
                        processed = store.processedCount(book.id),
                        pending = pending.size,
                        modelMissing = !hasModel,
                        hold = holds[book.id],
                        secondsPerPassage = secondsPerPassage(),
                        error = lastError(book.id),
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
                    passageStarted = android.os.SystemClock.elapsedRealtime(),
                )
        )
    }

    private val speed by lazy { context.getSharedPreferences("codex_speed", Context.MODE_PRIVATE) }

    /** Rolling average of how long one passage takes with the selected model on this phone. */
    internal fun recordPassage(millis: Long) {
        val key = speedKey ?: return
        val old = speed.getLong(key, 0)
        speed.edit().putLong(key, if (old == 0L) millis else (old * 3 + millis) / 4).apply()
    }

    fun secondsPerPassage(): Int? =
        speedKey
            ?.let { speed.getLong(it, 0) }
            ?.takeIf { it > 0 }
            ?.let { (it / 1000).toInt() }

    /** Timings are kept per model: a provider and a phone model differ a lot. */
    private val speedKey: String?
        get() = if (usingCloud) "cloud:${provider().id}" else settings.app.value.modelFile

    private fun isCharging(): Boolean = context.getSystemService<BatteryManager>()?.isCharging == true

    private fun batteryPercent(): Int =
        context.getSystemService<BatteryManager>()?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 100

    private fun totalRam(): Long {
        val info = android.app.ActivityManager.MemoryInfo()
        context.getSystemService<android.app.ActivityManager>()?.getMemoryInfo(info)
        return info.totalMem
    }

    /** Passages read side by side on this phone. */
    val lanes: Int get() = engine?.parallelism ?: if (usingNano) 1 else LlamaEngine.defaultLanes(totalRam())

    /** Chapters handed to Codex at once: a few rounds of parallel requests for a provider, one round on the phone. */
    val chaptersPerGroup: Int get() = if (engine is CloudEngine) lanes * 3 else lanes

    /**
     * Why Codex isn't reading right now although chapters are waiting, in words for the reader; null when
     * nothing holds it back. Mirrors the constraints in [schedule].
     */
    fun waitingReason(): String? {
        val app = settings.app.value
        val charging = isCharging()
        return when {
            !hasModel && app.codexEngine == CodexEngine.CLOUD && cloudConfig(app) == null -> "Add your API key in Settings → Codex."
            !hasModel && cloudNote != null -> cloudNote
            !hasModel -> nanoNote?.let { "$it Codex carries on when you open Folio, or download a model to keep going in the background." }
            app.onlyWhileCharging && !charging -> "Waiting for the charger (Settings → Codex → only while charging)."
            batteryLow() -> "Paused while the battery is low. It carries on when you plug in."
            else -> null
        }
    }

    /**
     * Starts reading [bookId]'s pending chapters now. Runs as expedited work so Android starts it straight away
     * (it turns itself into a visible foreground job at once). A job that is already running is left alone;
     * one that is only queued (e.g. waiting on a condition) is replaced, so a tap on "Catch up now" never ends
     * up waiting behind it.
     */
    suspend fun schedule(
        bookId: String,
        catchUp: Boolean = false,
    ) {
        // Paused or stopped by the reader: only Start or Resume carries on.
        if (!holds.mayRun(bookId)) return
        clearError(bookId)
        val wm = WorkManager.getInstance(context)
        val name = "codex-$bookId"
        val running =
            withContext(Dispatchers.IO) {
                runCatching { wm.getWorkInfosForUniqueWork(name).get() }.getOrNull().orEmpty()
            }.any { it.state == WorkInfo.State.RUNNING }
        if (running) return
        // The provider is paused for a rate limit or quota and nothing else can run: keep the job waiting for it.
        val resumesAt = cloudResumesAt
        if (!hasModel && resumesAt != null) return resumeLater(bookId, resumesAt, ExistingWorkPolicy.REPLACE)
        val chargingOnly = settings.app.value.onlyWhileCharging
        val constraints =
            Constraints
                .Builder()
                .setRequiresStorageNotLow(true)
                .setRequiresCharging(chargingOnly)
                .apply { if (usingCloud && !provider().local) setRequiredNetworkType(androidx.work.NetworkType.CONNECTED) }
                .build()
        val request =
            OneTimeWorkRequestBuilder<CodexWorker>()
                .setConstraints(constraints)
                .setInputData(workDataOf(CodexWorker.BOOK_ID to bookId, CodexWorker.CATCH_UP to catchUp))
                .addTag("codex")
                .apply {
                    // Expedited work can't wait for the charger; with "only while charging" it waits normally.
                    if (!chargingOnly) setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                }.build()
        wm.enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, request)
    }

    /** The Codex job for [bookId] as WorkManager sees it (queued, running, failed), or null if there is none. */
    fun workState(bookId: String): kotlinx.coroutines.flow.Flow<WorkInfo.State?> =
        WorkManager
            .getInstance(context)
            .getWorkInfosForUniqueWorkFlow("codex-$bookId")
            .map { infos -> infos.lastOrNull()?.state }

    /** True when the battery is low and not charging: Codex waits rather than drain it. */
    fun batteryLow(): Boolean = !isCharging() && batteryPercent() <= 15

    private val errors by lazy { context.getSharedPreferences("codex_errors", Context.MODE_PRIVATE) }

    /** Why the last Codex job for [bookId] stopped, if it failed. */
    fun lastError(bookId: String): String? = errors.getString(bookId, null)

    internal fun recordError(
        bookId: String,
        message: String,
    ) {
        errors.edit().putString(bookId, message).apply()
        _status.update { m -> m + (bookId to (m[bookId] ?: CodexStatus()).copy(error = message)) }
    }

    internal fun clearError(bookId: String) {
        if (errors.contains(bookId)) errors.edit().remove(bookId).apply()
        _status.update { m -> m[bookId]?.takeIf { it.error != null }?.let { m + (bookId to it.copy(error = null)) } ?: m }
    }

    /** Processes every chapter up to the reader now, not only while charging. */
    suspend fun catchUp(book: Book) {
        refreshStatus(book)
        if (hasModel) schedule(book.id, catchUp = true)
    }

    /**
     * Start, or resume after a pause: turns Codex on for [book] and reads the chapters still to do. One book at a
     * time: a book Codex was on for until now is paused (its chapter in progress finishes, nothing is lost).
     */
    suspend fun start(book: Book) {
        for (other in holds.start(book.id)) {
            showHold(other)
            if (!isRunning(other)) cancel(other)
        }
        clearError(book.id)
        showHold(book.id)
        catchUp(book)
    }

    /**
     * Pause: the chapters in progress are finished, so no work is wasted, then Codex waits. Nothing automatic
     * starts it again (moving on in the reader, the resume after a provider's limit); only [start] does. A job
     * only waiting to start is dropped now.
     */
    suspend fun pause(bookId: String) {
        holds.pause(bookId)
        showHold(bookId)
        if (!isRunning(bookId)) cancel(bookId)
    }

    /**
     * Stop: cancels at once. Every chapter already done stays (each is saved as soon as it's done); the ones in
     * progress are dropped and read again after [start]. Codex stays off for this book until then.
     */
    fun stop(bookId: String) {
        holds.stop(bookId)
        showHold(bookId)
        cancel(bookId)
    }

    private fun showHold(bookId: String) = _status.update { m -> m + (bookId to (m[bookId] ?: CodexStatus()).copy(hold = holds[bookId])) }

    private suspend fun isRunning(bookId: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching { WorkManager.getInstance(context).getWorkInfosForUniqueWork("codex-$bookId").get() }.getOrNull().orEmpty()
        }.any { it.state == WorkInfo.State.RUNNING }

    /** Forgets everything Codex learned about [book] and starts again from the first chapter. */
    suspend fun rebuild(book: Book) {
        // Asking for a rebuild is asking Codex to run (and, one book at a time, pausing any other).
        for (other in holds.start(book.id)) {
            showHold(other)
            if (!isRunning(other)) cancel(other)
        }
        showHold(book.id)
        cancel(book.id)
        store.clear(book.id)
        refreshStatus(book)
        if (hasModel) schedule(book.id, catchUp = true)
    }

    /** Rough time until Codex has caught up with the reader, from timings on this phone; null if unknown. */
    fun secondsToCatchUp(book: Book): Long? {
        val left = (book.chaptersReached - book.codexRead).coerceAtLeast(0)
        val perPassage = secondsPerPassage() ?: return null
        // A provider reads a whole chapter per request.
        return left.toLong() * (if (usingCloud) 1 else PASSAGES_PER_CHAPTER) * perPassage
    }

    // ---- export, backup ----------------------------------------------------------------------------------

    /**
     * The Codex as a readable Markdown wiki. With [everything] false only what the reader has reached is
     * included, so the file is as spoiler-free as the app.
     */
    suspend fun exportMarkdown(
        book: Book,
        everything: Boolean,
    ): String {
        val at = exportPosition(book, everything)
        val codex = codex()
        val entities = store.entities(book.id).filter { it.isVisibleAt(at) }
        return buildString {
            append("# ").append(book.title).append(" — Codex\n\n")
            book.author?.let { append("*").append(it).append("*\n\n") }
            append(
                if (everything) {
                    "Everything Codex has read (may contain spoilers).\n\n"
                } else {
                    "Spoiler-free: up to chapter ${at.chapter - book.storyStart + 1}.\n\n"
                },
            )
            for ((category, group) in entities.groupBy { it.category }.toSortedMap()) {
                append("## ").append(categoryTitle(category)).append("\n\n")
                for (e in group.sortedBy { it.firstAppearance }) {
                    val entry = codex.entry(book.id, e.id, at) ?: continue
                    val description = codex.describe(book.id, e.id, at, allowGenerate = false)
                    append("### ").append(entry.summary.name).append("\n\n")
                    val meta =
                        listOfNotNull(
                            entry.summary.type,
                            entry.aliases.takeIf { it.isNotEmpty() }?.let { "also " + it.joinToString(", ") },
                            "first seen in chapter ${entry.summary.firstAppearance.chapter - book.storyStart + 1}",
                        )
                    append("*").append(meta.joinToString(" · ")).append("*\n\n")
                    description?.text?.let { append(it).append("\n\n") }
                    if (entry.current.isNotEmpty()) {
                        for (f in entry.current) {
                            append("- ")
                                .append(f.text)
                                .append(" (ch. ")
                                .append(f.position.chapter - book.storyStart + 1)
                                .append(")\n")
                        }
                        append('\n')
                    }
                    if (entry.background.isNotEmpty()) {
                        append("Earlier:\n\n")
                        for (f in entry.background) {
                            append("- ")
                                .append(f.text)
                                .append(" (ch. ")
                                .append(f.position.chapter - book.storyStart + 1)
                                .append(")\n")
                        }
                        append('\n')
                    }
                    val links = (listOfNotNull(entry.rank) + entry.links).distinctBy { it.entityId to it.text }
                    if (links.isNotEmpty()) {
                        append("Connections: ").append(links.joinToString("; ") { "${it.text} ${it.name}".trim() }).append("\n\n")
                    }
                }
            }
        }
    }

    /** The same content as [exportMarkdown], as JSON for other tools. */
    suspend fun exportJson(
        book: Book,
        everything: Boolean,
    ): String {
        val at = exportPosition(book, everything)
        val codex = codex()
        val entities = store.entities(book.id).filter { it.isVisibleAt(at) }.sortedBy { it.firstAppearance }
        val root =
            buildJsonObject {
                put("format", "folio-codex-export")
                put("version", 1)
                put("book", book.title)
                book.author?.let { put("author", it) }
                put("upToChapter", if (everything) null else at.chapter - book.storyStart + 1)
                put(
                    "entries",
                    buildJsonArray {
                        for (e in entities) {
                            val entry = codex.entry(book.id, e.id, at) ?: continue
                            add(
                                buildJsonObject {
                                    put("name", entry.summary.name)
                                    put("category", e.category.name.lowercase())
                                    entry.summary.type?.let { put("type", it) }
                                    put("aliases", buildJsonArray { entry.aliases.forEach { add(JsonPrimitive(it)) } })
                                    put("firstChapter", entry.summary.firstAppearance.chapter - book.storyStart + 1)
                                    codex.describe(book.id, e.id, at, allowGenerate = false)?.let { put("description", it.text) }
                                    put("facts", facts(book, entry.current))
                                    put("earlier", facts(book, entry.background))
                                    put(
                                        "links",
                                        buildJsonArray {
                                            for (l in listOfNotNull(entry.rank) + entry.links) {
                                                add(
                                                    buildJsonObject {
                                                        put("relation", l.text)
                                                        put("to", l.name)
                                                    },
                                                )
                                            }
                                        },
                                    )
                                },
                            )
                        }
                    },
                )
            }
        return prettyJson.encodeToString(JsonObject.serializer(), root)
    }

    private fun facts(
        book: Book,
        list: List<io.github.nitesh000.codex.model.Fact>,
    ) = buildJsonArray {
        for (f in list) {
            add(
                buildJsonObject {
                    put("text", f.text)
                    put("chapter", f.position.chapter - book.storyStart + 1)
                },
            )
        }
    }

    /** A full backup of the book's Codex, to restore on another phone or after a reinstall. */
    suspend fun backup(book: Book): String =
        prettyJson.encodeToString(
            JsonObject.serializer(),
            buildJsonObject {
                put("format", BACKUP_FORMAT)
                put("version", 1)
                put("prompts", io.github.nitesh000.codex.extract.Prompts.VERSION)
                put("bookId", book.id)
                put("title", book.title)
                put("tables", store.backup(book.id))
            },
        )

    /** What a backup file holds, before restoring it. */
    data class BackupInfo(
        val title: String?,
        val sameBook: Boolean,
        val chapters: Int,
        val json: JsonObject,
    )

    fun readBackup(
        text: String,
        book: Book,
    ): BackupInfo {
        val root = prettyJson.parseToJsonElement(text) as? JsonObject
        require(root != null && (root["format"] as? JsonPrimitive)?.content == BACKUP_FORMAT) { "This isn't a Folio Codex backup" }
        val tables = root["tables"] as? JsonObject ?: error("The backup is empty")
        return BackupInfo(
            title = (root["title"] as? JsonPrimitive)?.content,
            sameBook = (root["bookId"] as? JsonPrimitive)?.content == book.id,
            chapters = (tables["codex_processed"] as? kotlinx.serialization.json.JsonArray)?.size ?: 0,
            json = tables,
        )
    }

    suspend fun restore(
        book: Book,
        backup: BackupInfo,
    ) {
        cancel(book.id)
        store.restore(book.id, backup.json)
        refreshStatus(book)
    }

    private fun exportPosition(
        book: Book,
        everything: Boolean,
    ) = if (everything) Position(Int.MAX_VALUE, Int.MAX_VALUE) else book.position.let { Position(it.chapter, Int.MAX_VALUE) }

    private fun categoryTitle(c: io.github.nitesh000.codex.model.EntityCategory): String =
        c.name
            .lowercase()
            .replaceFirstChar { it.uppercase() }
            .let { if (it.endsWith("s")) it else it + "s" }

    companion object {
        const val MAIN_LINK = "main"

        /** Where a fallback's key is kept in [CloudKeys]. */
        fun fallbackKey(slot: CloudSlot) = "fb:${slot.id}"

        /** Chapters average about three passages at a 4096-token context. */
        private const val PASSAGES_PER_CHAPTER = 3
        private const val BACKUP_FORMAT = "folio-codex-backup"
        private val prettyJson =
            kotlinx.serialization.json.Json {
                prettyPrint = true
                ignoreUnknownKeys = true
            }
    }

    fun cancel(bookId: String) = WorkManager.getInstance(context).cancelUniqueWork("codex-$bookId")

    /** Stops all work and frees the model, e.g. when the user switches models. */
    @Synchronized
    fun release() {
        WorkManager.getInstance(context).cancelAllWorkByTag("codex")
        (engine as? LlamaEngine)?.close()
        engine = null
        engineKey = null
        codex = null
    }
}
