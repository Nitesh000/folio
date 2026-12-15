package io.github.nitesh000.folio.llama

import io.github.nitesh000.codex.llm.LlmEngine
import io.github.nitesh000.codex.llm.LlmRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Codex [LlmEngine] backed by llama.cpp running on the CPU.
 *
 * The model is memory-mapped and loaded on first use; call [close] when there is no more work so the memory
 * goes back to the system. Calls are serialised; cancelling the calling coroutine stops generation at the next
 * token.
 */
class LlamaEngine(
    private val modelFile: File,
    override val contextTokens: Int = 4096,
    private val threads: Int = defaultThreads(),
    /** Passages read side by side; see [defaultLanes]. */
    private val lanes: Int = 1,
    /** Unload the model this long after the last call, so it never sits in memory while idle. */
    private val idleUnloadMillis: Long = 20_000,
    /**
     * Asked every few tokens how long to rest before going on (0 = don't). Lets the app slow down or pause
     * generation when the phone warms up, without losing the passage in progress.
     */
    private val pace: (() -> Long)? = null,
) : LlmEngine,
    AutoCloseable {
    private val mutex = Mutex()

    override val parallelism: Int get() = lanes

    /** Live progress of the current [completeAll] call, for "it's working" feedback; null when idle. */
    data class Progress(
        val read: Int,
        val written: Int,
        val toRead: Int,
    )

    private val _progress = kotlinx.coroutines.flow.MutableStateFlow<Progress?>(null)
    val progress: kotlinx.coroutines.flow.StateFlow<Progress?> = _progress

    @Volatile private var handle = 0L
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Default)
    private var unloadJob: kotlinx.coroutines.Job? = null

    override suspend fun complete(request: LlmRequest): String = completeAll(listOf(request)).single()

    override suspend fun completeAll(
        requests: List<LlmRequest>,
        onResult: (index: Int, text: String) -> Unit,
    ): List<String> {
        if (requests.isEmpty()) return emptyList()
        // One native call takes one set of instructions and settings; split anything mixed.
        val first = requests.first()
        if (requests.any {
                it.system != first.system || it.maxOutputTokens != first.maxOutputTokens || it.temperature != first.temperature ||
                    it.expectJson != first.expectJson
            }
        ) {
            return requests.mapIndexed { i, r -> completeAll(listOf(r)).single().also { onResult(i, it) } }
        }
        return mutex.withLock {
            unloadJob?.cancel()
            try {
                generate(requests, onResult)
            } finally {
                _progress.value = null
                unloadJob =
                    scope.launch {
                        kotlinx.coroutines.delay(idleUnloadMillis)
                        mutex.withLock { release() }
                    }
            }
        }
    }

    private suspend fun generate(
        requests: List<LlmRequest>,
        onResult: (index: Int, text: String) -> Unit,
    ): List<String> =
        withContext(Dispatchers.Default) {
            if (handle == 0L) {
                check(isSupported()) { "This device can't run the on-device model" }
                handle = LlamaNative.load(modelFile.absolutePath, contextTokens, threads, lanes)
            }
            val h = handle
            val first = requests.first()
            _progress.value = Progress(0, 0, 0)
            suspendCancellableCoroutine { cont ->
                cont.invokeOnCancellation { LlamaNative.cancel(h) }

                fun rest() {
                    var left = pace?.invoke() ?: return
                    // Short naps, so cancelling still stops within a moment.
                    while (left > 0 && cont.isActive) {
                        val nap = minOf(left, 250L)
                        Thread.sleep(nap)
                        left -= nap
                    }
                }
                try {
                    val out =
                        LlamaNative.completeMany(
                            h,
                            first.system,
                            requests.map { it.prompt }.toTypedArray(),
                            first.maxOutputTokens,
                            first.temperature,
                            if (first.expectJson) JSON_GRAMMAR else null,
                            object : ResultListener {
                                override fun onResult(
                                    index: Int,
                                    text: ByteArray,
                                ) = onResult(index, String(text, Charsets.UTF_8))

                                override fun onProgress(
                                    read: Int,
                                    toRead: Int,
                                    written: Int,
                                ) {
                                    _progress.value = Progress(read, written, toRead)
                                    rest()
                                }
                            },
                        )
                    cont.resume(out.map { String(it, Charsets.UTF_8) })
                } catch (e: Throwable) {
                    cont.resumeWithException(e)
                }
            }
        }

    private fun release() {
        val h = handle
        if (h != 0L) {
            LlamaNative.free(h)
            handle = 0L
        }
    }

    /** Stops any generation and frees the model now. The engine reloads lazily if used again. */
    override fun close() {
        unloadJob?.cancel()
        handle.takeIf { it != 0L }?.let(LlamaNative::cancel)
        kotlinx.coroutines.runBlocking(NonCancellable) { mutex.withLock { release() } }
    }

    companion object {
        @Volatile private var loaded: Boolean? = null

        @Volatile private var cpu: Boolean? = null

        /**
         * True when the CPU can run the model: 64-bit ARM with the dot-product extension, or an x86_64 emulator.
         * Cheap (reads /proc/cpuinfo once) and doesn't load the native library, so UI code can call it.
         */
        fun cpuSupported(): Boolean =
            cpu ?: runCatching {
                when (
                    android.os.Build.SUPPORTED_ABIS
                        .firstOrNull()
                ) {
                    "arm64-v8a" -> File("/proc/cpuinfo").readText().contains("asimddp")
                    "x86_64" -> true
                    else -> false
                }
            }.getOrDefault(false).also { cpu = it }

        /**
         * True when this device can run the native library: a 64-bit ARM CPU with the dot-product extension
         * (or an x86_64 emulator). Loads the library on first call.
         */
        fun isSupported(): Boolean {
            loaded?.let { return it }
            val ok =
                runCatching {
                    val cpuOk = cpuSupported()
                    if (cpuOk) System.loadLibrary("folio_llama")
                    cpuOk
                }.getOrDefault(false)
            loaded = ok
            return ok
        }

        /**
         * Passages to read side by side. Each extra lane needs its own working memory (~160 MB for a 1.7B
         * model, ~210 MB for 4B), so only phones with plenty of RAM get a second one.
         */
        fun defaultLanes(totalRamBytes: Long): Int = if (totalRamBytes >= 7L * 1024 * 1024 * 1024) 2 else 1

        /** Big cores only: using every core is slower on big.LITTLE phones and costs more power. */
        fun defaultThreads(): Int = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)

        /**
         * GBNF grammar that forces a single compact JSON object (llama.cpp's grammars/json.gbnf without the
         * newlines and indentation, which were over a third of every answer).
         */
        val JSON_GRAMMAR: String =
            """
            root   ::= object
            value  ::= object | array | string | number | ("true" | "false" | "null") ws
            object ::= "{" ws ( string ":" ws value ("," ws string ":" ws value)* )? "}" ws
            array  ::= "[" ws ( value ("," ws value)* )? "]" ws
            string ::= "\"" ( [^"\\\x7F\x00-\x1F] | "\\" (["\\bfnrt] | "u" [0-9a-fA-F]{4}) )* "\"" ws
            number ::= ("-"? ([0-9] | [1-9] [0-9]{0,15})) ("." [0-9]+)? ([eE] [-+]? [0-9] [1-9]{0,15})? ws
            ws ::= [ ]?
            """.trimIndent()
    }
}
