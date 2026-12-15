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
    /** Unload the model this long after the last call, so it never sits in memory while idle. */
    private val idleUnloadMillis: Long = 20_000,
) : LlmEngine,
    AutoCloseable {
    private val mutex = Mutex()

    @Volatile private var handle = 0L
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Default)
    private var unloadJob: kotlinx.coroutines.Job? = null

    override suspend fun complete(request: LlmRequest): String =
        mutex.withLock {
            unloadJob?.cancel()
            try {
                generate(request)
            } finally {
                unloadJob =
                    scope.launch {
                        kotlinx.coroutines.delay(idleUnloadMillis)
                        mutex.withLock { release() }
                    }
            }
        }

    private suspend fun generate(request: LlmRequest): String =
        withContext(Dispatchers.Default) {
            if (handle == 0L) {
                check(isSupported()) { "This device can't run the on-device model" }
                handle = LlamaNative.load(modelFile.absolutePath, contextTokens, threads)
            }
            val h = handle
            suspendCancellableCoroutine { cont ->
                cont.invokeOnCancellation { LlamaNative.cancel(h) }
                try {
                    val bytes =
                        LlamaNative.complete(
                            h,
                            request.system,
                            request.prompt,
                            request.maxOutputTokens,
                            request.temperature,
                            if (request.expectJson) JSON_GRAMMAR else null,
                        )
                    cont.resume(String(bytes, Charsets.UTF_8))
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
