package io.github.nitesh000.folio.codex

import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether the reader has turned Codex on for a book, and held it back since. */
enum class CodexHold {
    /** Never started: the default for every book, so nothing runs for a library the reader hasn't asked about. */
    OFF,

    /** Started: Codex reads this book by itself as the reader goes. */
    ON,

    /** Finishes the chapter in progress, then waits until the reader taps Resume. */
    PAUSED,

    /** Stopped at once; off for this book until the reader taps Start. */
    STOPPED,
}

/**
 * Codex runs only for books the reader starts it on, one at a time. Every book is [CodexHold.OFF] until then; a
 * pause or stop outlasts restarts and nothing automatic lifts it: not opening the book, not moving on in the reader,
 * not the resume after a provider's rate limit or quota. Only [start] does.
 */
class CodexHolds(
    private val store: Store,
) {
    /** Where holds are kept: SharedPreferences in the app, a map in tests. */
    interface Store {
        fun all(): Map<String, String>

        fun put(
            bookId: String,
            value: String?,
        )
    }

    private val _holds =
        MutableStateFlow(
            store.all().mapNotNull { (k, v) -> runCatching { CodexHold.valueOf(v) }.getOrNull()?.let { k to it } }.toMap(),
        )

    val holds: StateFlow<Map<String, CodexHold>> = _holds.asStateFlow()

    operator fun get(bookId: String): CodexHold = _holds.value[bookId] ?: CodexHold.OFF

    /** Whether Codex may read [bookId] now. Every automatic start asks; only [start] changes the answer. */
    fun mayRun(bookId: String): Boolean = get(bookId) == CodexHold.ON

    /** The book Codex is on for, if any (there's at most one). */
    fun active(): String? =
        _holds.value.entries
            .firstOrNull { it.value == CodexHold.ON }
            ?.key

    fun pause(bookId: String) {
        // Only a running book pauses: pausing a stopped or never-started one isn't a way to turn it on.
        if (get(bookId) == CodexHold.ON) set(bookId, CodexHold.PAUSED)
    }

    fun stop(bookId: String) {
        if (get(bookId) != CodexHold.OFF) set(bookId, CodexHold.STOPPED)
    }

    /**
     * Start, or resume after a pause. One book at a time: any other book Codex was on for is paused, keeping what it
     * built, and is returned so its job can be wound down.
     */
    @Synchronized
    fun start(bookId: String): List<String> {
        val others =
            _holds.value
                .filter { (id, hold) -> hold == CodexHold.ON && id != bookId }
                .keys
                .toList()
        others.forEach { set(it, CodexHold.PAUSED) }
        set(bookId, CodexHold.ON)
        return others
    }

    /** The book is gone from the library. */
    fun forget(bookId: String) = set(bookId, CodexHold.OFF)

    @Synchronized
    private fun set(
        bookId: String,
        hold: CodexHold,
    ) {
        store.put(bookId, hold.takeIf { it != CodexHold.OFF }?.name)
        _holds.value = if (hold == CodexHold.OFF) _holds.value - bookId else _holds.value + (bookId to hold)
    }

    companion object {
        fun of(prefs: SharedPreferences): CodexHolds =
            CodexHolds(
                object : Store {
                    override fun all(): Map<String, String> = prefs.all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap()

                    override fun put(
                        bookId: String,
                        value: String?,
                    ) {
                        prefs.edit().apply { if (value == null) remove(bookId) else putString(bookId, value) }.apply()
                    }
                },
            )
    }
}
