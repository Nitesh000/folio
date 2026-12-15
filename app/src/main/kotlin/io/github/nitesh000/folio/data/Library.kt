package io.github.nitesh000.folio.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import io.github.nitesh000.codex.epub.EpubBook
import io.github.nitesh000.codex.model.Position
import io.github.nitesh000.folio.reader.Readium
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.readium.r2.shared.publication.services.cover
import java.io.File
import java.security.MessageDigest

data class Book(
    val id: String,
    val title: String,
    val author: String?,
    val file: File,
    val cover: File?,
    val added: Long,
    val opened: Long?,
    val locatorJson: String?,
    val position: Position,
    val progression: Double,
    val chapters: Int,
    val storyStart: Int,
    val prefs: ReaderPrefs?,
)

/** The user's books: imported EPUB files copied into app storage, with reading progress. */
class Library(
    private val context: Context,
    private val db: FolioDatabase,
    private val readium: Readium,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val booksDir = File(context.filesDir, "books").apply { mkdirs() }
    private val coversDir = File(context.filesDir, "covers").apply { mkdirs() }
    private val _books = MutableStateFlow<List<Book>>(emptyList())
    val books: StateFlow<List<Book>> = _books.asStateFlow()

    suspend fun refresh() {
        _books.value =
            withContext(Dispatchers.IO) {
                db.readableDatabase.rawQuery("SELECT * FROM books ORDER BY COALESCE(opened, added) DESC", null).use { c ->
                    buildList { while (c.moveToNext()) add(read(c)) }
                }
            }
    }

    suspend fun book(id: String): Book? =
        withContext(Dispatchers.IO) {
            db.readableDatabase
                .rawQuery("SELECT * FROM books WHERE id = ?", arrayOf(id))
                .use { c -> if (c.moveToFirst()) read(c) else null }
        }

    /** Copies an EPUB into the library. Importing the same file twice returns the existing book. */
    suspend fun import(uri: Uri): Result<Book> =
        withContext(Dispatchers.IO) {
            runCatching {
                val tmp = File(booksDir, "import.tmp")
                val digest = MessageDigest.getInstance("SHA-256")
                context.contentResolver.openInputStream(uri).use { input ->
                    requireNotNull(input) { "Cannot open file" }
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            digest.update(buf, 0, n)
                            out.write(buf, 0, n)
                        }
                    }
                }
                val id = digest.digest().take(12).joinToString("") { "%02x".format(it) }
                book(id)?.let {
                    tmp.delete()
                    return@runCatching it
                }
                val file = File(booksDir, "$id.epub")
                check(tmp.renameTo(file)) { "Could not store the book" }
                val (chapters, storyStart, fallbackTitle) =
                    EpubBook(file, id).use { epub ->
                        Triple(epub.chapterCount(), epub.firstStoryChapter(), epub.title)
                    }
                val publication = readium.open(file).getOrThrow()
                val title = publication.metadata.title ?: fallbackTitle ?: file.nameWithoutExtension
                val author =
                    publication.metadata.authors
                        .joinToString(", ") { it.name }
                        .ifBlank { null }
                val cover =
                    publication.cover()?.let { bmp ->
                        File(coversDir, "$id.webp").also { f ->
                            val scaled = Bitmap.createScaledBitmap(bmp, 300, (300f * bmp.height / bmp.width).toInt().coerceAtLeast(1), true)
                            f.outputStream().use { scaled.compress(webpFormat(), 85, it) }
                        }
                    }
                publication.close()
                db.writableDatabase.insert(
                    "books",
                    null,
                    ContentValues().apply {
                        put("id", id)
                        put("title", title)
                        put("author", author)
                        put("file", file.absolutePath)
                        put("cover", cover?.absolutePath)
                        put("added", System.currentTimeMillis())
                        put("chapters", chapters)
                        put("story_start", storyStart)
                        put("chapter", storyStart)
                    },
                )
                refresh()
                book(id)!!
            }
        }

    suspend fun savePosition(
        id: String,
        locatorJson: String,
        position: Position,
        progression: Double,
    ) = withContext(Dispatchers.IO) {
        db.writableDatabase.update(
            "books",
            ContentValues().apply {
                put("locator", locatorJson)
                put("chapter", position.chapter)
                put("paragraph", position.paragraph)
                put("progression", progression)
                put("opened", System.currentTimeMillis())
            },
            "id = ?",
            arrayOf(id),
        )
        Unit
    }

    suspend fun saveBookPrefs(
        id: String,
        prefs: ReaderPrefs?,
    ) = withContext(Dispatchers.IO) {
        db.writableDatabase.update(
            "books",
            ContentValues().apply { put("prefs", prefs?.let { json.encodeToString(ReaderPrefs.serializer(), it) }) },
            "id = ?",
            arrayOf(id),
        )
        Unit
    }

    suspend fun delete(book: Book) {
        withContext(Dispatchers.IO) {
            db.writableDatabase.delete("books", "id = ?", arrayOf(book.id))
            book.file.delete()
            book.cover?.delete()
        }
        refresh()
    }

    private fun read(c: android.database.Cursor): Book {
        fun s(n: String) = c.getColumnIndexOrThrow(n).let { if (c.isNull(it)) null else c.getString(it) }

        fun i(n: String) = c.getInt(c.getColumnIndexOrThrow(n))
        return Book(
            id = s("id")!!,
            title = s("title")!!,
            author = s("author"),
            file = File(s("file")!!),
            cover = s("cover")?.let(::File),
            added = c.getLong(c.getColumnIndexOrThrow("added")),
            opened = c.getColumnIndexOrThrow("opened").let { if (c.isNull(it)) null else c.getLong(it) },
            locatorJson = s("locator"),
            position = Position(i("chapter"), i("paragraph")),
            progression = c.getDouble(c.getColumnIndexOrThrow("progression")),
            chapters = i("chapters"),
            storyStart = i("story_start"),
            prefs = s("prefs")?.let { runCatching { json.decodeFromString(ReaderPrefs.serializer(), it) }.getOrNull() },
        )
    }
}

/** Lossy WebP; the named constant only exists from Android 11, before that plain WEBP means the same. */
@Suppress("DEPRECATION")
private fun webpFormat(): Bitmap.CompressFormat =
    if (android.os.Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
