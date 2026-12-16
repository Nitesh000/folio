package io.github.nitesh000.folio.codex.cloud

import io.github.nitesh000.codex.llm.LlmEngine
import io.github.nitesh000.codex.llm.LlmRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

/** Everything the engine needs to reach one provider. */
data class CloudConfig(
    val protocol: Protocol,
    val baseUrl: String,
    val model: String,
    val apiKey: String?,
    /** Requests per minute Codex allows itself. */
    val rpm: Int,
    /** Requests in flight at once. */
    val parallel: Int = 1,
    val contextTokens: Int = 32_000,
)

/** The provider can't be used right now; [message] is for the reader. */
class CloudUnavailable(
    message: String,
    /** True for problems that settle themselves (no network, rate limit); false for a bad key or model. */
    val temporary: Boolean,
    cause: Throwable? = null,
    /** When the provider can be asked again (epoch millis), if it said or it's a known reset time. */
    val resumeAt: Long? = null,
    /** What kind of no it was, for the provider's status line and the switch notice. */
    val kind: Kind = if (temporary) Kind.LIMIT else Kind.ERROR,
) : IOException(message, cause) {
    /**
     * LIMIT, CREDIT and ERROR are the provider's; another provider may well answer. OFFLINE (no connection) and
     * OWN_LIMIT (the reader's own daily cap, shared by every provider) aren't, so switching wouldn't help.
     */
    enum class Kind { LIMIT, CREDIT, ERROR, OFFLINE, OWN_LIMIT }
}

/**
 * Codex's [LlmEngine] on a hosted model reached with the reader's own API key (or a model server on their
 * computer). Built to stay inside free-tier limits: requests are spaced to [CloudConfig.rpm], a "slow down"
 * (429) answer waits as long as the provider asks, and passing failures are retried a few times with growing
 * pauses. A used-up daily quota or credit, or a wait longer than a couple of minutes, stops at once with the
 * time Codex may carry on. A whole chapter fits in one request, so a chapter is usually a single call.
 */
class CloudEngine(
    private val config: CloudConfig,
    private val usage: Usage? = null,
    private val http: Http = UrlHttp,
) : LlmEngine {
    override val contextTokens: Int get() = config.contextTokens
    override val parallelism: Int get() = config.parallel.coerceIn(1, 8)

    private val gate = Semaphore(parallelism)
    private val spacing = Mutex()
    private var nextSlot = 0L

    // Newer OpenAI models want max_completion_tokens and only their default temperature; learned on first refusal.
    @Volatile private var completionTokensField = false

    @Volatile private var sendTemperature = true

    /** Counts requests and tokens per day, and enforces the reader's daily limit. */
    interface Usage {
        /** Throws [CloudUnavailable] when today's limit is reached. */
        fun beforeRequest()

        fun recorded(tokens: Int)
    }

    /** One HTTP exchange. Swappable for tests. */
    fun interface Http {
        fun send(
            method: String,
            url: String,
            headers: Map<String, String>,
            body: String?,
        ): Response
    }

    data class Response(
        val code: Int,
        val body: String,
        val retryAfterSeconds: Long?,
    )

    override suspend fun complete(request: LlmRequest): String = gate.withPermit { withRetries { call(request) } }

    override suspend fun completeAll(
        requests: List<LlmRequest>,
        onResult: (index: Int, text: String) -> Unit,
    ): List<String> =
        coroutineScope {
            requests
                .mapIndexed { i, r -> async { complete(r).also { onResult(i, it) } } }
                .awaitAll()
        }

    /** The models this provider offers, for the "Choose model" list. */
    suspend fun models(): List<String> =
        withContext(Dispatchers.IO) {
            val url = config.baseUrl.trimEnd('/') + if (config.protocol == Protocol.ANTHROPIC) "/v1/models?limit=100" else "/models"
            val r = http.send("GET", url, headers(), null)
            if (r.code !in 200..299) throw failure(r)
            val root = Json.parseToJsonElement(r.body).jsonObject
            val list = (root["data"] ?: root["models"])?.jsonArray.orEmpty()
            list
                .mapNotNull { m ->
                    (m as? JsonObject)?.let { o -> (o["id"] ?: o["name"])?.jsonPrimitive?.contentOrNull }
                        ?: (m as? JsonPrimitive)?.contentOrNull
                }.map { it.removePrefix("models/") }
                .sorted()
        }

    private suspend fun withRetries(block: suspend () -> String): String {
        var wait = 4_000L
        var attempt = 0
        while (true) {
            attempt++
            try {
                return block()
            } catch (e: RetryLater) {
                if (attempt >= MAX_ATTEMPTS) throw CloudUnavailable(e.why, temporary = true, e)
                val pause = e.afterMillis ?: wait
                // A long wait isn't spent holding the job open: stop, and carry on when the provider allows.
                if (pause > LONG_WAIT) throw CloudUnavailable(e.why, temporary = true, e, resumeAt = System.currentTimeMillis() + pause)
                // Every request in flight waits too, so a "slow down" isn't answered by the next chapters at once.
                spacing.withLock { nextSlot = maxOf(nextSlot, System.currentTimeMillis() + pause) }
                delay(pause)
                wait = (wait * 2).coerceAtMost(60_000)
            }
        }
    }

    private class RetryLater(
        val why: String,
        val afterMillis: Long?,
    ) : Exception(why)

    private suspend fun call(request: LlmRequest): String {
        usage?.beforeRequest()
        // Space request starts evenly so a burst never trips the provider's per-minute limit.
        spacing.withLock {
            val now = System.currentTimeMillis()
            val start = maxOf(now, nextSlot)
            nextSlot = start + 60_000L / config.rpm.coerceAtLeast(1)
            if (start > now) delay(start - now)
        }
        val (url, body) =
            when (config.protocol) {
                Protocol.OPENAI -> config.baseUrl.trimEnd('/') + "/chat/completions" to openAiBody(request)
                Protocol.ANTHROPIC -> config.baseUrl.trimEnd('/') + "/v1/messages" to anthropicBody(request)
            }
        val r =
            withContext(Dispatchers.IO) {
                try {
                    http.send("POST", url, headers() + ("Content-Type" to "application/json"), body)
                } catch (e: SocketTimeoutException) {
                    throw RetryLater("The provider took too long to answer.", null)
                } catch (e: IOException) {
                    throw CloudUnavailable(
                        "Couldn't reach ${hostOf(url)}. Check the connection or the address.",
                        temporary = true,
                        e,
                        kind = CloudUnavailable.Kind.OFFLINE,
                    )
                }
            }
        when {
            r.code in 200..299 -> {
                return parse(r.body)
            }

            r.code == 400 && adapt(r.body) -> {
                return call(request)
            }

            RetryHints.quota(r.code, r.body) != null -> {
                throw quotaUsedUp(r)
            }

            r.code == 429 -> {
                throw RetryLater("The provider's rate limit was hit.", hintMillis(r))
            }

            r.code in 500..599 -> {
                throw RetryLater("The provider had a problem (${r.code}).", hintMillis(r))
            }

            else -> {
                throw failure(r)
            }
        }
    }

    /** Learns from a "bad request" naming a parameter this model doesn't take; true if worth asking again. */
    private fun adapt(body: String): Boolean {
        if (config.protocol != Protocol.OPENAI) return false
        val e = body.lowercase()
        return when {
            !completionTokensField && "max_tokens" in e && "max_completion_tokens" in e -> {
                completionTokensField = true
                true
            }

            sendTemperature && "temperature" in e -> {
                sendTemperature = false
                true
            }

            else -> {
                false
            }
        }
    }

    private fun hintMillis(r: Response): Long? = (r.retryAfterSeconds ?: RetryHints.fromBody(r.body))?.let { it * 1000 }

    /** A daily quota or the account's credit is used up: asking again in a few seconds won't help. */
    private fun quotaUsedUp(r: Response): CloudUnavailable {
        val now = System.currentTimeMillis()
        val hinted = hintMillis(r)?.let { now + it }
        return when (RetryHints.quota(r.code, r.body)) {
            RetryHints.Quota.CREDIT -> {
                CloudUnavailable(
                    "The provider account is out of credit or over its plan${errorMessage(r.body)?.let { ": $it" } ?: "."}",
                    temporary = true,
                    resumeAt = hinted ?: (now + CREDIT_RECHECK),
                    kind = CloudUnavailable.Kind.CREDIT,
                )
            }

            else -> {
                // Without a hint, Google's daily quotas reset at midnight Pacific time; most others send one.
                CloudUnavailable(
                    "The provider's daily limit is used up.",
                    temporary = true,
                    resumeAt = hinted ?: (RetryHints.nextDay(now, PACIFIC) + 60_000),
                )
            }
        }
    }

    private fun failure(r: Response): CloudUnavailable {
        val detail = errorMessage(r.body)
        return when (r.code) {
            401, 403 -> CloudUnavailable("The provider refused the API key${detail?.let { ": $it" } ?: "."}", temporary = false)
            404 -> CloudUnavailable("Not found. Check the model name and address${detail?.let { ": $it" } ?: "."}", temporary = false)
            else -> CloudUnavailable("The provider said no (${r.code})${detail?.let { ": $it" } ?: "."}", temporary = false)
        }
    }

    private fun headers(): Map<String, String> {
        val key = config.apiKey?.takeIf { it.isNotBlank() }
        return when (config.protocol) {
            Protocol.ANTHROPIC -> {
                buildMap {
                    put("anthropic-version", "2023-06-01")
                    key?.let { put("x-api-key", it) }
                }
            }

            Protocol.OPENAI -> {
                buildMap {
                    key?.let { put("Authorization", "Bearer $it") }
                    // OpenRouter shows this name on its dashboard; harmless elsewhere.
                    put("X-Title", "Folio")
                }
            }
        }
    }

    private fun openAiBody(r: LlmRequest): String =
        buildJsonObject {
            put("model", config.model)
            put(
                "messages",
                buildJsonArray {
                    r.system?.let { add(message("system", it)) }
                    add(message("user", r.prompt))
                },
            )
            put(if (completionTokensField) "max_completion_tokens" else "max_tokens", r.maxOutputTokens)
            if (sendTemperature) put("temperature", r.temperature)
            put("stream", false)
        }.toString()

    private fun anthropicBody(r: LlmRequest): String =
        buildJsonObject {
            put("model", config.model)
            put("max_tokens", r.maxOutputTokens)
            put("temperature", r.temperature)
            r.system?.let { put("system", it) }
            put("messages", buildJsonArray { add(message("user", r.prompt)) })
        }.toString()

    private fun message(
        role: String,
        content: String,
    ) = buildJsonObject {
        put("role", role)
        put("content", content)
    }

    private fun parse(body: String): String {
        val root = Json.parseToJsonElement(body).jsonObject
        val text =
            when (config.protocol) {
                Protocol.OPENAI -> {
                    root["choices"]
                        ?.jsonArray
                        ?.firstOrNull()
                        ?.jsonObject
                        ?.get("message")
                        ?.jsonObject
                        ?.get("content")
                        ?.let { c ->
                            (c as? JsonPrimitive)?.contentOrNull
                                ?: (c as? JsonArray)?.joinToString(
                                    "",
                                ) {
                                    (it as? JsonObject)
                                        ?.get("text")
                                        ?.jsonPrimitive
                                        ?.contentOrNull
                                        .orEmpty()
                                }
                        }
                }

                Protocol.ANTHROPIC -> {
                    root["content"]?.jsonArray?.joinToString("") { b ->
                        val o = b.jsonObject
                        if (o["type"]?.jsonPrimitive?.contentOrNull == "text") o["text"]?.jsonPrimitive?.contentOrNull.orEmpty() else ""
                    }
                }
            }.orEmpty()
        usage?.recorded(tokens(root))
        // Reasoning models think out loud first; Codex only wants the answer.
        return text.replace(THINK, "").trim()
    }

    private fun tokens(root: JsonObject): Int {
        val u = root["usage"] as? JsonObject ?: return 0

        fun n(k: String) = u[k]?.jsonPrimitive?.intOrNull ?: 0
        return n("total_tokens").takeIf { it > 0 } ?: (n("prompt_tokens") + n("completion_tokens") + n("input_tokens") + n("output_tokens"))
    }

    private fun errorMessage(body: String): String? =
        runCatching {
            val root = Json.parseToJsonElement(body)
            val e = (root as? JsonObject)?.get("error") ?: (root as? JsonArray)?.firstOrNull()?.jsonObject?.get("error")
            when (e) {
                is JsonObject -> e["message"]?.jsonPrimitive?.contentOrNull
                is JsonPrimitive -> e.contentOrNull
                else -> (root as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull
            }
        }.getOrNull()?.take(200)

    private fun hostOf(url: String) = runCatching { URL(url).host }.getOrDefault(url)

    companion object {
        private const val MAX_ATTEMPTS = 5

        /** Waits longer than this stop the job and resume it later. */
        const val LONG_WAIT = 2 * 60_000L

        /** How often an account out of credit is tried again. */
        const val CREDIT_RECHECK = 6 * 60 * 60_000L
        private val PACIFIC = java.time.ZoneId.of("America/Los_Angeles")
        private val THINK = Regex("(?s)<think>.*?</think>")
    }
}

/** Plain [HttpURLConnection]: nothing extra in the APK. */
object UrlHttp : CloudEngine.Http {
    override fun send(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
    ): CloudEngine.Response {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15_000
            c.readTimeout = 180_000
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) {
                c.doOutput = true
                c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) }.orEmpty()
            val retry = RetryHints.fromHeaders({ c.getHeaderField(it) })
            return CloudEngine.Response(code, text, retry)
        } finally {
            c.disconnect()
        }
    }
}
