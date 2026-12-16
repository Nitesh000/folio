package io.github.nitesh000.folio.codex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CodexHoldsTest {
    private class MapStore : CodexHolds.Store {
        val map = mutableMapOf<String, String>()

        override fun all(): Map<String, String> = map.toMap()

        override fun put(
            bookId: String,
            value: String?,
        ) {
            if (value == null) map.remove(bookId) else map[bookId] = value
        }
    }

    @Test
    fun everyBookIsOffUntilTheReaderStartsIt() {
        val holds = CodexHolds(MapStore())
        assertEquals(CodexHold.OFF, holds["a"])
        assertFalse("nothing runs for a book nobody started", holds.mayRun("a"))
        holds.pause("a")
        holds.stop("a")
        assertEquals("pause and stop don't turn an off book into anything else", CodexHold.OFF, holds["a"])
        holds.start("a")
        assertEquals(CodexHold.ON, holds["a"])
        assertTrue(holds.mayRun("a"))
    }

    @Test
    fun oneBookAtATimeStartingAnotherPausesTheFirst() {
        val holds = CodexHolds(MapStore())
        assertEquals(emptyList<String>(), holds.start("a"))
        assertEquals(listOf("a"), holds.start("b"))
        assertEquals(CodexHold.PAUSED, holds["a"])
        assertEquals("b", holds.active())
        assertFalse(holds.mayRun("a"))
        assertTrue(holds.mayRun("b"))
        // Resuming the first pauses the second in turn.
        assertEquals(listOf("b"), holds.start("a"))
        assertEquals(CodexHold.PAUSED, holds["b"])
        assertEquals("a", holds.active())
    }

    @Test
    fun aPauseHoldsUntilTheReaderResumes() {
        val holds = CodexHolds(MapStore())
        holds.start("a")
        holds.pause("a")
        assertEquals(CodexHold.PAUSED, holds["a"])
        // Every automatic start (reader moved on, provider ready again) asks mayRun and is told no.
        repeat(3) { assertFalse(holds.mayRun("a")) }
        holds.start("a")
        assertTrue(holds.mayRun("a"))
        assertEquals(CodexHold.ON, holds["a"])
    }

    @Test
    fun stopOutranksPauseAndOnlyStartLiftsIt() {
        val holds = CodexHolds(MapStore())
        holds.start("a")
        holds.stop("a")
        holds.pause("a")
        assertEquals("pausing a stopped book doesn't turn it back on", CodexHold.STOPPED, holds["a"])
        holds.start("a")
        assertTrue(holds.mayRun("a"))
    }

    @Test
    fun holdsOutlastARestartAndForgetClearsThem() {
        val store = MapStore()
        CodexHolds(store).apply {
            start("a")
            pause("a")
            start("b")
            stop("b")
            start("c")
        }
        val again = CodexHolds(store)
        assertEquals(CodexHold.PAUSED, again["a"])
        assertEquals(CodexHold.STOPPED, again["b"])
        assertEquals(CodexHold.ON, again["c"])
        assertEquals(CodexHold.OFF, again["d"])
        again.forget("b")
        assertEquals(CodexHold.OFF, again["b"])
        assertEquals(setOf("a", "c"), store.map.keys)
    }

    @Test
    fun anExistingLibraryStartsOff() {
        // Installs from before holds meant "off" kept no entry for running books: they all come back off.
        val holds = CodexHolds(MapStore().apply { map["old"] = "PAUSED" })
        assertEquals(CodexHold.PAUSED, holds["old"])
        assertEquals(CodexHold.OFF, holds["never-touched"])
    }
}
