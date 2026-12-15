package io.github.nitesh000.folio.data

import android.content.ContentValues
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The colours a highlight can take; stored by name so the palette can change without touching saved notes. */
enum class HighlightColor(
    val light: Int,
    val dark: Int,
) {
    YELLOW(0x80F2C14E.toInt(), 0x99C9A13A.toInt()),
    GREEN(0x8096D49B.toInt(), 0x995E9E64.toInt()),
    BLUE(0x8084CFFF.toInt(), 0x99407FA8.toInt()),
    PINK(0x80FFB1C0.toInt(), 0x99A85A6B.toInt()),
}

/** A passage the reader highlighted, with their own note on it if they wrote one. */
data class Annotation(
    val id: Long,
    val book: String,
    /** Readium locator (JSON) of the highlighted text. */
    val locator: String,
    val text: String,
    val note: String?,
    val color: HighlightColor,
    val chapter: Int,
    val progression: Double,
    val created: Long,
)

/** The reader's highlights and notes, in the same SQLite database as the library. */
class Annotations(
    private val db: FolioDatabase,
) {
    suspend fun forBook(book: String): List<Annotation> =
        withContext(Dispatchers.IO) {
            db.readableDatabase
                .query(
                    "annotations",
                    arrayOf("id", "locator", "text", "note", "color", "chapter", "progression", "created"),
                    "book = ?",
                    arrayOf(book),
                    null,
                    null,
                    "progression, id",
                ).use { c ->
                    buildList {
                        while (c.moveToNext()) {
                            add(
                                Annotation(
                                    id = c.getLong(0),
                                    book = book,
                                    locator = c.getString(1),
                                    text = c.getString(2),
                                    note = if (c.isNull(3)) null else c.getString(3),
                                    color = HighlightColor.entries.firstOrNull { it.name == c.getString(4) } ?: HighlightColor.YELLOW,
                                    chapter = c.getInt(5),
                                    progression = c.getDouble(6),
                                    created = c.getLong(7),
                                ),
                            )
                        }
                    }
                }
        }

    suspend fun add(
        book: String,
        locator: String,
        text: String,
        chapter: Int,
        progression: Double,
        color: HighlightColor = HighlightColor.YELLOW,
        note: String? = null,
    ): Long =
        withContext(Dispatchers.IO) {
            db.writableDatabase.insertOrThrow(
                "annotations",
                null,
                ContentValues().apply {
                    put("book", book)
                    put("locator", locator)
                    put("text", text)
                    put("note", note?.takeIf { it.isNotBlank() })
                    put("color", color.name)
                    put("chapter", chapter)
                    put("progression", progression)
                    put("created", System.currentTimeMillis())
                },
            )
        }

    suspend fun update(
        id: Long,
        note: String?,
        color: HighlightColor,
    ) = withContext(Dispatchers.IO) {
        db.writableDatabase.update(
            "annotations",
            ContentValues().apply {
                put("note", note?.takeIf { it.isNotBlank() })
                put("color", color.name)
            },
            "id = ?",
            arrayOf(id.toString()),
        )
        Unit
    }

    suspend fun delete(id: Long) =
        withContext(Dispatchers.IO) {
            db.writableDatabase.delete("annotations", "id = ?", arrayOf(id.toString()))
            Unit
        }
}
