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
    fun aPauseHoldsUntilTheReaderResumes() {
        val holds = CodexHolds(MapStore())
        assertTrue(holds.mayRun("a"))
        holds.pause("a")
        assertEquals(CodexHold.PAUSED, holds["a"])
        // Every automatic start (reader moved on, provider ready again) asks mayRun and is told no.
        repeat(3) { assertFalse(holds.mayRun("a")) }
        assertTrue("other books carry on", holds.mayRun("b"))
        holds.start("a")
        assertTrue(holds.mayRun("a"))
        assertEquals(CodexHold.NONE, holds["a"])
    }

    @Test
    fun stopOutranksPauseAndOnlyStartLiftsIt() {
        val holds = CodexHolds(MapStore())
        holds.stop("a")
        holds.pause("a")
        assertEquals("pausing a stopped book doesn't turn it back on", CodexHold.STOPPED, holds["a"])
        holds.pause("b")
        holds.stop("b")
        assertEquals(CodexHold.STOPPED, holds["b"])
        holds.start("a")
        assertTrue(holds.mayRun("a"))
        assertFalse(holds.mayRun("b"))
    }

    @Test
    fun holdsOutlastARestartAndForgetClearsThem() {
        val store = MapStore()
        CodexHolds(store).apply {
            pause("a")
            stop("b")
        }
        val again = CodexHolds(store)
        assertEquals(CodexHold.PAUSED, again["a"])
        assertEquals(CodexHold.STOPPED, again["b"])
        assertEquals(mapOf("a" to CodexHold.PAUSED, "b" to CodexHold.STOPPED), again.holds.value)
        again.forget("b")
        assertTrue(again.mayRun("b"))
        assertEquals(setOf("a"), store.map.keys)
    }

    @Test
    fun anUnknownStoredValueIsIgnored() {
        val store = MapStore().apply { map["a"] = "SOMETHING_OLD" }
        assertTrue(CodexHolds(store).mayRun("a"))
    }
}
