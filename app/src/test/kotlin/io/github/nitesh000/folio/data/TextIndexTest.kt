package io.github.nitesh000.folio.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextIndexTest {
    @Test
    fun queriesBecomeAPhraseWithTheLastWordAPrefix() {
        assertEquals("\"jade sword*\"", TextIndex.expression("Jade  sword"))
        // Punctuation the reader typed can't break the query.
        assertEquals("\"lin dong s*\"", TextIndex.expression("\"Lin Dong's\""))
        assertEquals("\"qi*\"", TextIndex.expression("  qi "))
        assertNull(TextIndex.expression("?!"))
    }

    @Test
    fun rowIdsSortInReadingOrder() {
        val ids = listOf(TextIndex.rowId(0, 5), TextIndex.rowId(1, 0), TextIndex.rowId(1, 999), TextIndex.rowId(640, 2))
        assertEquals(ids.sorted(), ids)
        assertTrue(TextIndex.rowId(2, 0) > TextIndex.rowId(1, Int.MAX_VALUE))
    }
}
