package io.github.nitesh000.folio.data

import io.github.nitesh000.codex.model.Position
import io.github.nitesh000.folio.ui.library.duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BookProgressTest {
    private fun book(
        chapter: Int,
        codexRead: Int,
        storyStart: Int = 2,
        chapters: Int = 643,
    ) = Book(
        id = "b",
        title = "T",
        author = null,
        file = File("b.epub"),
        cover = null,
        added = 0,
        opened = null,
        locatorJson = null,
        position = Position(chapter, 0),
        progression = 0.0,
        chapters = chapters,
        storyStart = storyStart,
        prefs = null,
        codexDone = codexRead,
        codexRead = codexRead,
    )

    @Test
    fun chaptersReachedCountsStoryChaptersOnly() {
        assertEquals(641, book(chapter = 2, codexRead = 0).storyChapters)
        assertEquals(1, book(chapter = 2, codexRead = 0).chaptersReached)
        assertEquals(639, book(chapter = 640, codexRead = 0).chaptersReached)
        assertEquals(0, book(chapter = 0, codexRead = 0).chaptersReached)
    }

    @Test
    fun caughtUpOnlyWhenEveryReachedChapterIsKnown() {
        assertTrue(book(chapter = 640, codexRead = 639).codexCaughtUp)
        assertFalse(book(chapter = 640, codexRead = 212).codexCaughtUp)
        assertFalse(book(chapter = 0, codexRead = 0).codexCaughtUp)
    }

    @Test
    fun durationsReadNaturally() {
        assertEquals("a minute", duration(45))
        assertEquals("12 min", duration(12 * 60))
        assertEquals("2 h 5 min", duration(2 * 3600 + 5 * 60))
    }
}
