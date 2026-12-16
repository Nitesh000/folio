package io.github.nitesh000.folio.codex.cloud

import io.github.nitesh000.codex.llm.LlmEngine
import io.github.nitesh000.codex.llm.LlmRequest
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.ConcurrentHashMap

/**
 * The reader's providers in order: the main one, then up to [MAX_FALLBACKS] fallbacks (the same provider may
 * appear more than once, say with another key or model). Codex uses the first that can answer; one that hits a
 * limit, runs out of credit or fails is set aside (until its limit resets, or until its settings change) and
 * the next takes over. Only when every one is set aside does Codex pause, until the earliest comes back.
 */
class CloudChain(
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** One provider in the chain; [config] is null while it isn't set up (no key, no model). */
    data class Link(
        val id: String,
        /** "Gemini", "Fallback 2 · OpenRouter". */
        val label: String,
        val config: CloudConfig?,
        /** A model server on the reader's own computer: when it can't be reached, another provider may be. */
        val local: Boolean = false,
    ) {
        /** Whether another provider might answer where this one said no with [e]. */
        fun worthSwitching(e: CloudUnavailable): Boolean =
            when (e.kind) {
                CloudUnavailable.Kind.OWN_LIMIT -> false
                CloudUnavailable.Kind.OFFLINE -> local
                else -> true
            }
    }

    enum class State { OK, LIMITED, NO_CREDIT, ERROR, NOT_SET_UP }

    data class Status(
        val state: State,
        /** When it may be asked again (epoch millis); null for OK, or until its settings change. */
        val until: Long? = null,
        val message: String? = null,
    )

    /** Codex moved off [from]: to [to], or nowhere when every provider is set aside. */
    data class Switch(
        val from: Link,
        val to: Link?,
        val why: Status,
    )

    private val setAside = ConcurrentHashMap<String, Status>()

    fun status(link: Link): Status {
        if (link.config == null) return Status(State.NOT_SET_UP)
        val s = setAside[link.id] ?: return Status(State.OK)
        val until = s.until
        if (until != null && until <= clock()) {
            setAside.remove(link.id, s)
            return Status(State.OK)
        }
        return s
    }

    fun usable(link: Link): Boolean = status(link).state == State.OK

    /** The provider Codex uses now, or null when none can answer. */
    fun active(links: List<Link>): Link? = links.firstOrNull(::usable)

    /**
     * [link] said no with [e]: set it aside and return the switch, or null if it was already set aside (several
     * requests failing at once make one switch, and one notice).
     */
    @Synchronized
    fun refused(
        links: List<Link>,
        link: Link,
        e: CloudUnavailable,
    ): Switch? {
        if (!usable(link)) return null
        val why =
            when (e.kind) {
                CloudUnavailable.Kind.CREDIT -> Status(State.NO_CREDIT, e.resumeAt, e.message)
                CloudUnavailable.Kind.LIMIT -> Status(State.LIMITED, e.resumeAt ?: (clock() + PASSING_PAUSE), e.message)
                CloudUnavailable.Kind.OFFLINE -> Status(State.ERROR, clock() + PASSING_PAUSE, e.message)
                else -> Status(State.ERROR, null, e.message)
            }
        setAside[link.id] = why
        return Switch(link, active(links), why)
    }

    /** When the first set-aside provider may be asked again; null if none will by itself. */
    fun earliestReturn(links: List<Link>): Long? = links.mapNotNull { l -> status(l).takeIf { it.state != State.OK }?.until }.minOrNull()

    /** Settings changed: give every provider another go. */
    fun reset() = setAside.clear()

    companion object {
        const val MAX_FALLBACKS = 10

        /** How long a provider that failed without saying when to come back is left alone. */
        const val PASSING_PAUSE = 15 * 60_000L
    }
}

/**
 * Codex's engine over a [CloudChain]: each request goes to the provider in use; when that one says no, the next
 * takes over for this request and the ones after it. Throws [CloudUnavailable] only when every provider is set
 * aside, carrying when the first comes back.
 */
class ChainEngine(
    private val links: List<CloudChain.Link>,
    private val chain: CloudChain,
    private val make: (CloudConfig) -> LlmEngine,
    private val onSwitch: (CloudChain.Switch) -> Unit = {},
) : LlmEngine {
    private val engines = ConcurrentHashMap<String, LlmEngine>()
    private val ready = links.filter { it.config != null }

    // Chunks are cut once, so they must fit the smallest window of any provider that may answer.
    override val contextTokens: Int = ready.minOfOrNull { it.config!!.contextTokens } ?: 8_000
    override val parallelism: Int = (ready.firstOrNull()?.config?.parallel ?: 1).coerceIn(1, 8)

    /** The provider answering now, for the status line. */
    val current: CloudChain.Link? get() = chain.active(ready)

    override suspend fun complete(request: LlmRequest): String {
        var last: CloudUnavailable? = null
        while (true) {
            val link = chain.active(ready) ?: throw exhausted(last)
            val engine = engines.getOrPut(link.id) { make(link.config!!) }
            try {
                return engine.complete(request)
            } catch (e: CloudUnavailable) {
                // No connection, or the reader's own daily cap: every provider would say the same.
                if (!link.worthSwitching(e)) throw e
                last = e
                chain.refused(ready, link, e)?.let(onSwitch)
                // Set aside by a parallel request already, or just now: either way, try the next.
            }
        }
    }

    override suspend fun completeAll(
        requests: List<LlmRequest>,
        onResult: (index: Int, text: String) -> Unit,
    ): List<String> =
        coroutineScope {
            requests.mapIndexed { i, r -> async { complete(r).also { onResult(i, it) } } }.awaitAll()
        }

    private fun exhausted(last: CloudUnavailable?): CloudUnavailable {
        val back = chain.earliestReturn(ready)
        val why = last?.message ?: "No AI provider can answer right now."
        val text = if (ready.size > 1) "All ${ready.size} providers are resting. Last: $why" else why
        return CloudUnavailable(text, temporary = back != null, last, resumeAt = back, kind = last?.kind ?: CloudUnavailable.Kind.ERROR)
    }
}
