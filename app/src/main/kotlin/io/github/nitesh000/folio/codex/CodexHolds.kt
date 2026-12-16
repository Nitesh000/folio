package io.github.nitesh000.folio.codex

import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether the reader has held Codex back for a book. */
enum class CodexHold {
    /** Codex reads by itself as the reader goes. */
    NONE,

    /** Finishes the chapter in progress, then waits until the reader taps Resume. */
    PAUSED,

    /** Stopped at once; off for this book until the reader taps Start. */
    STOPPED,
}

/**
 * The reader's own pause or stop, per book. It outlasts restarts and nothing automatic lifts it: not opening the
 * book, not moving on in the reader, not the resume after a provider's rate limit or quota. Only [start] does.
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

    operator fun get(bookId: String): CodexHold = _holds.value[bookId] ?: CodexHold.NONE

    /** Whether Codex may read [bookId] now. Every automatic start asks; only [start] changes the answer. */
    fun mayRun(bookId: String): Boolean = get(bookId) == CodexHold.NONE

    fun pause(bookId: String) {
        // A stopped book stays stopped: pausing it isn't a way to turn it back on.
        if (get(bookId) != CodexHold.STOPPED) set(bookId, CodexHold.PAUSED)
    }

    fun stop(bookId: String) = set(bookId, CodexHold.STOPPED)

    /** Start, or resume after a pause. */
    fun start(bookId: String) = set(bookId, CodexHold.NONE)

    /** The book is gone from the library. */
    fun forget(bookId: String) = set(bookId, CodexHold.NONE)

    @Synchronized
    private fun set(
        bookId: String,
        hold: CodexHold,
    ) {
        store.put(bookId, hold.takeIf { it != CodexHold.NONE }?.name)
        _holds.value = if (hold == CodexHold.NONE) _holds.value - bookId else _holds.value + (bookId to hold)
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
