package io.github.nitesh000.folio.data

import org.junit.Assert.assertTrue
import org.junit.Test

class MorphyTest {
    @Test
    fun inflectedWordsLeadBackToTheirDictionaryForm() {
        assertTrue("run" in Morphy.candidates("running"))
        assertTrue("carry" in Morphy.candidates("carried"))
        assertTrue("box" in Morphy.candidates("boxes"))
        assertTrue("make" in Morphy.candidates("making"))
        assertTrue("happy" in Morphy.candidates("happiest"))
        assertTrue("go" in Morphy.candidates("went") { if (it == "went") listOf("go") else emptyList() })
    }

    @Test
    fun theWordItselfComesFirst() {
        assertTrue(Morphy.candidates("bless").first() == "bless")
    }
}
