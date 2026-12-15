package io.github.nitesh000.folio.codex

import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.SystemInstruction
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import io.github.nitesh000.codex.llm.LlmEngine
import io.github.nitesh000.codex.llm.LlmRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Gemini Nano, the model Android keeps inside AICore on phones that have it (Pixel 8 and later, recent Galaxy
 * S and others). Nothing to download into Folio and no memory of Folio's own: the system runs it, on the NPU
 * where there is one.
 *
 * Two limits shape how Codex uses it. Android only answers apps that are on screen, so Nano works while you
 * read and the downloaded model (if any) takes over in the background. And each app gets a daily battery
 * allowance; when it runs out Codex waits or falls back the same way.
 */
class GeminiNano {
    enum class State {
        CHECKING,

        /** This phone has no Gemini Nano (or no AICore). */
        UNSUPPORTED,

        /** Supported, but the system hasn't fetched the model yet. */
        DOWNLOADABLE,
        DOWNLOADING,
        READY,
    }

    private val _state = MutableStateFlow(State.CHECKING)
    val state: StateFlow<State> = _state.asStateFlow()
    private val _downloaded = MutableStateFlow(0L)

    /** Bytes the system has fetched so far while [State.DOWNLOADING]. */
    val downloaded: StateFlow<Long> = _downloaded.asStateFlow()

    private val client: GenerativeModel? by lazy { runCatching { Generation.getClient() }.getOrNull() }
    private var download: Job? = null

    val ready: Boolean get() = _state.value == State.READY

    suspend fun refresh(): State {
        val c = client
        _state.value =
            if (c == null) {
                State.UNSUPPORTED
            } else {
                try {
                    when (c.checkStatus()) {
                        FeatureStatus.AVAILABLE -> State.READY
                        FeatureStatus.DOWNLOADING -> State.DOWNLOADING
                        FeatureStatus.DOWNLOADABLE -> State.DOWNLOADABLE
                        else -> State.UNSUPPORTED
                    }
                } catch (_: Throwable) {
                    State.UNSUPPORTED
                }
            }
        return _state.value
    }

    // Outlives the screen that asked, so leaving Settings doesn't drop the download.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Asks the system to fetch Gemini Nano (it decides when; usually on Wi-Fi). */
    fun download() {
        val c = client ?: return
        if (download?.isActive == true) return
        download =
            scope.launch {
                _state.value = State.DOWNLOADING
                try {
                    c.download().collect { s ->
                        when (s) {
                            is DownloadStatus.DownloadProgress -> _downloaded.value = s.totalBytesDownloaded
                            is DownloadStatus.DownloadCompleted -> _state.value = State.READY
                            is DownloadStatus.DownloadFailed -> refresh()
                            else -> Unit
                        }
                    }
                } catch (_: Throwable) {
                    refresh()
                }
            }
    }

    /** An engine for Codex. Call only when [ready]. Prompts must stay under about 4,000 tokens. */
    fun engine(): NanoEngine = NanoEngine(checkNotNull(client), 4000)
}

/** Thrown when Android won't run Gemini Nano for Folio right now; [reason] is for the reader. */
class NanoUnavailable(
    val reason: String,
    val untilForeground: Boolean,
    cause: Throwable,
) : Exception(reason, cause)

/**
 * Codex's [LlmEngine] on Gemini Nano. One request at a time (the system serialises them anyway). The system
 * instruction goes in the system role.
 */
class NanoEngine(
    private val model: GenerativeModel,
    tokenLimit: Int,
) : LlmEngine {
    // The limit is on input; keep a margin because Codex estimates tokens from characters.
    override val contextTokens: Int = (tokenLimit * 9 / 10).coerceAtMost(3600)

    override suspend fun complete(request: LlmRequest): String {
        val settings: com.google.mlkit.genai.prompt.GenerateContentRequest.Builder.() -> Unit = {
            temperature = request.temperature
            topK = 1
            maxOutputTokens = request.maxOutputTokens
        }
        val text = TextPart(request.prompt)
        val req =
            request.system?.let { generateContentRequest(SystemInstruction(it), text, settings) } ?: generateContentRequest(text, settings)
        var wait = 2_000L
        repeat(4) { attempt ->
            try {
                return model
                    .generateContent(req)
                    .candidates
                    .firstOrNull()
                    ?.text
                    .orEmpty()
            } catch (e: GenAiException) {
                when (e.errorCode) {
                    GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED -> {
                        throw NanoUnavailable("Gemini Nano only runs while Folio is on screen.", untilForeground = true, e)
                    }

                    GenAiException.ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED -> {
                        throw NanoUnavailable("Gemini Nano's battery allowance for Folio is used up for now.", untilForeground = false, e)
                    }

                    GenAiException.ErrorCode.BUSY -> {
                        if (attempt == 3) throw e
                        delay(e.retryDelay?.toMillis()?.takeIf { it > 0 } ?: wait)
                        wait *= 2
                    }

                    else -> {
                        throw e
                    }
                }
            }
        }
        return ""
    }
}
