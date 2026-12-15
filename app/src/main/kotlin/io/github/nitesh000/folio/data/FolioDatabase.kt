package io.github.nitesh000.folio.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * One small SQLite database for the library and everything Codex learns. Plain framework SQLite: no ORM,
 * no annotation processing, no extra runtime. Every Codex query is served by an index.
 */
class FolioDatabase(
    context: Context,
) : SQLiteOpenHelper(context, "folio.db", null, VERSION) {
    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(false)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE books (
                id TEXT PRIMARY KEY, title TEXT NOT NULL, author TEXT, file TEXT NOT NULL, cover TEXT,
                added INTEGER NOT NULL, opened INTEGER, locator TEXT, chapter INTEGER NOT NULL DEFAULT 0,
                paragraph INTEGER NOT NULL DEFAULT 0, progression REAL NOT NULL DEFAULT 0,
                chapters INTEGER NOT NULL DEFAULT 0, story_start INTEGER NOT NULL DEFAULT 0, prefs TEXT)""",
        )
        db.execSQL(
            """CREATE TABLE codex_entities (
                book TEXT NOT NULL, id TEXT NOT NULL, category TEXT NOT NULL, type TEXT, names TEXT NOT NULL,
                first_ch INTEGER NOT NULL, first_p INTEGER NOT NULL, PRIMARY KEY (book, id)) WITHOUT ROWID""",
        )
        db.execSQL(
            """CREATE TABLE codex_facts (
                book TEXT NOT NULL, id TEXT NOT NULL, entity TEXT NOT NULL, ch INTEGER NOT NULL, p INTEGER NOT NULL,
                kind TEXT NOT NULL, text TEXT NOT NULL, related TEXT, value TEXT, PRIMARY KEY (book, id)) WITHOUT ROWID""",
        )
        db.execSQL("CREATE INDEX facts_by_entity ON codex_facts (book, entity, ch, p)")
        db.execSQL("CREATE INDEX facts_by_related ON codex_facts (book, related, ch, p)")
        db.execSQL("CREATE INDEX facts_by_kind ON codex_facts (book, kind, ch, p)")
        db.execSQL("CREATE INDEX facts_by_chapter ON codex_facts (book, ch)")
        db.execSQL("CREATE TABLE codex_processed (book TEXT NOT NULL, ch INTEGER NOT NULL, PRIMARY KEY (book, ch)) WITHOUT ROWID")
        db.execSQL(
            """CREATE TABLE codex_descriptions (
                book TEXT NOT NULL, entity TEXT NOT NULL, ch INTEGER NOT NULL, p INTEGER NOT NULL,
                facts_key TEXT NOT NULL, text TEXT NOT NULL, PRIMARY KEY (book, entity, ch, p)) WITHOUT ROWID""",
        )
        onUpgrade(db, 1, VERSION)
    }

    override fun onUpgrade(
        db: SQLiteDatabase,
        oldVersion: Int,
        newVersion: Int,
    ) {
        // One step per version; never drop user data.
        if (oldVersion < 2) {
            // Book details from the EPUB (read lazily for books imported before v2), and where a book was
            // imported from, so a library folder rescan skips files it already has.
            for (column in listOf("description", "publisher", "language", "subjects", "published", "source")) {
                db.execSQL("ALTER TABLE books ADD COLUMN $column TEXT")
            }
            db.execSQL("ALTER TABLE books ADD COLUMN meta_read INTEGER NOT NULL DEFAULT 0")
            db.execSQL("CREATE INDEX IF NOT EXISTS books_by_source ON books (source)")
        }
        if (oldVersion < 3) {
            // The reader's own highlights and notes.
            db.execSQL(
                """CREATE TABLE IF NOT EXISTS annotations (
                    id INTEGER PRIMARY KEY AUTOINCREMENT, book TEXT NOT NULL, locator TEXT NOT NULL, text TEXT NOT NULL,
                    note TEXT, color TEXT NOT NULL, chapter INTEGER NOT NULL, progression REAL NOT NULL DEFAULT 0,
                    created INTEGER NOT NULL)""",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS annotations_by_book ON annotations (book, progression)")
        }
    }

    companion object {
        const val VERSION = 3
    }
}
