package io.github.nitesh000.folio.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import io.github.nitesh000.codex.epub.EpubBook
import io.github.nitesh000.codex.model.BookSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * A full-text index of every book's paragraphs (SQLite FTS4), so a search answers from the index in milliseconds,
 * however long the book, instead of reading every chapter again. Each book is indexed once, in the background, the
 * first time it opens; the file is separate from the library's database and can always be rebuilt.
 */
class TextIndex(
    context: Context,
) {
    /** One paragraph that matched, in reading order. */
    data class Match(
        val chapter: Int,
        val paragraph: Int,
        val text: String,
    )

    private val helper =
        object : SQLiteOpenHelper(context, "text-index.db", null, VERSION) {
            init {
                setWriteAheadLoggingEnabled(true)
            }

            override fun onCreate(db: SQLiteDatabase) {
                // Reading order is the rowid (chapter * 2^20 + paragraph), so results come back in book order.
                db.execSQL(
                    "CREATE VIRTUAL TABLE para USING fts4(body, book, notindexed=book, tokenize=unicode61 \"remove_diacritics=1\")",
                )
                db.execSQL("CREATE TABLE books (book TEXT PRIMARY KEY, version INTEGER NOT NULL, chapters INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE titles (book TEXT NOT NULL, chapter INTEGER NOT NULL, title TEXT, PRIMARY KEY (book, chapter))")
            }

            override fun onUpgrade(
                db: SQLiteDatabase,
                oldVersion: Int,
                newVersion: Int,
            ) {
                db.execSQL("DROP TABLE IF EXISTS para")
                db.execSQL("DROP TABLE IF EXISTS books")
                db.execSQL("DROP TABLE IF EXISTS titles")
                onCreate(db)
            }
        }

    private val locks = ConcurrentHashMap<String, Mutex>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Indexes [book] in the background, if it isn't already. Runs in the app's own scope, so closing the book
     * doesn't stop it halfway (a build cut short by the app closing starts over next time).
     */
    fun ensureLater(book: Book) {
        scope.launch {
            runCatching { EpubBook(book.file, book.id).use { ensure(it) } }
        }
    }

    private val _building = MutableStateFlow<Map<String, Float>>(emptyMap())

    /** Books being indexed right now, with how far along (0..1). */
    val building: StateFlow<Map<String, Float>> = _building.asStateFlow()

    suspend fun isReady(bookId: String): Boolean =
        withContext(Dispatchers.IO) {
            helper.readableDatabase
                .rawQuery("SELECT version FROM books WHERE book = ?", arrayOf(bookId))
                .use { it.moveToFirst() && it.getInt(0) == VERSION }
        }

    /** Indexes [source] unless it already is. Safe to call every time a book opens; one build per book at a time. */
    suspend fun ensure(source: BookSource) {
        val bookId = source.bookId
        locks.getOrPut(bookId) { Mutex() }.withLock {
            if (isReady(bookId)) return
            withContext(Dispatchers.IO) {
                val db = helper.writableDatabase
                db.delete("para", "book = ?", arrayOf(bookId))
                db.delete("titles", "book = ?", arrayOf(bookId))
                val count = source.chapterCount()
                try {
                    for (start in 0 until count step BATCH) {
                        // Chapters read outside the transaction, written in batches: the reader stays responsive.
                        val chapters = (start until minOf(count, start + BATCH)).map { source.chapter(it) }
                        db.beginTransaction()
                        try {
                            val row = ContentValues()
                            for (ch in chapters) {
                                ch.title?.let {
                                    db.insertWithOnConflict(
                                        "titles",
                                        null,
                                        ContentValues().apply {
                                            put("book", bookId)
                                            put("chapter", ch.index)
                                            put("title", it)
                                        },
                                        SQLiteDatabase.CONFLICT_REPLACE,
                                    )
                                }
                                ch.paragraphs.forEachIndexed { p, text ->
                                    row.clear()
                                    row.put("docid", rowId(ch.index, p))
                                    row.put("body", text)
                                    row.put("book", bookId)
                                    db.insert("para", null, row)
                                }
                            }
                            db.setTransactionSuccessful()
                        } finally {
                            db.endTransaction()
                        }
                        _building.value = _building.value + (bookId to (start + chapters.size).toFloat() / count)
                    }
                    db.insertWithOnConflict(
                        "books",
                        null,
                        ContentValues().apply {
                            put("book", bookId)
                            put("version", VERSION)
                            put("chapters", count)
                        },
                        SQLiteDatabase.CONFLICT_REPLACE,
                    )
                } finally {
                    _building.value = _building.value - bookId
                }
            }
        }
    }

    /**
     * Paragraphs of [bookId] containing every word of [query], each word matched at its start (so "drag" finds
     * "dragon"), in reading order, at most [limit]. Several words are a phrase: "jade sword" finds them together.
     */
    suspend fun search(
        bookId: String,
        query: String,
        limit: Int,
    ): List<Match> =
        withContext(Dispatchers.IO) {
            val expr = expression(query) ?: return@withContext emptyList()
            helper.readableDatabase
                .rawQuery(
                    "SELECT docid, body FROM para WHERE para MATCH ? AND book = ? ORDER BY docid LIMIT ?",
                    arrayOf(expr, bookId, limit.toString()),
                ).use { c ->
                    val out = ArrayList<Match>(c.count)
                    while (c.moveToNext()) {
                        val id = c.getLong(0)
                        out += Match((id shr SHIFT).toInt(), (id and MASK).toInt(), c.getString(1))
                    }
                    out
                }
        }

    suspend fun titles(bookId: String): Map<Int, String> =
        withContext(Dispatchers.IO) {
            helper.readableDatabase
                .rawQuery("SELECT chapter, title FROM titles WHERE book = ?", arrayOf(bookId))
                .use { c ->
                    buildMap { while (c.moveToNext()) put(c.getInt(0), c.getString(1)) }
                }
        }

    suspend fun forget(bookId: String) {
        withContext(Dispatchers.IO) {
            val db = helper.writableDatabase
            db.delete("para", "book = ?", arrayOf(bookId))
            db.delete("titles", "book = ?", arrayOf(bookId))
            db.delete("books", "book = ?", arrayOf(bookId))
        }
    }

    companion object {
        /** Bump to rebuild every index (a change in how paragraphs are split or tokenised). */
        const val VERSION = 1
        private const val BATCH = 25
        private const val SHIFT = 20
        private const val MASK = (1L shl SHIFT) - 1

        internal fun rowId(
            chapter: Int,
            paragraph: Int,
        ): Long = (chapter.toLong() shl SHIFT) or paragraph.toLong().coerceAtMost(MASK)

        /** The words of [query] as an FTS phrase with the last word a prefix, or null if it has none. */
        internal fun expression(query: String): String? {
            val words = words(query)
            if (words.isEmpty()) return null
            return "\"" + words.joinToString(" ") + "*\""
        }

        internal fun words(query: String): List<String> = Regex("[\\p{L}\\p{N}]+").findAll(query.lowercase()).map { it.value }.toList()
    }
}
