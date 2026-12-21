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
    /** Chapters Codex has processed, in total and among the story chapters the reader has reached. */
    val codexDone: Int = 0,
    val codexRead: Int = 0,
    val details: BookDetails = BookDetails(),
    val source: String? = null,
) {
    /** Chapters that are story (front matter excluded). */
    val storyChapters: Int get() = (chapters - storyStart).coerceAtLeast(0)

    /** Story chapters up to and including the one being read. */
    val chaptersReached: Int get() = (position.chapter - storyStart + 1).coerceIn(0, storyChapters)

    /** Codex knows every chapter the reader has reached. */
    val codexCaughtUp: Boolean get() = chaptersReached > 0 && codexRead >= chaptersReached
}

/** What the EPUB (or the user) says about a book. */
data class BookDetails(
    val description: String? = null,
    val publisher: String? = null,
    val language: String? = null,
    val subjects: List<String> = emptyList(),
    val published: String? = null,
    val loaded: Boolean = false,
)

/** A chapter as listed in the reading-position picker. */
data class ChapterEntry(
    val index: Int,
    val title: String,
)

/** The user's books: imported EPUB files copied into app storage, with reading progress. */
class Library(
    private val context: Context,
    private val db: FolioDatabase,
    private val readium: Readium,
    private val textIndex: TextIndex? = null,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val booksDir = File(context.filesDir, "books").apply { mkdirs() }
    private val coversDir = File(context.filesDir, "covers").apply { mkdirs() }
    private val _books = MutableStateFlow<List<Book>>(emptyList())
    val books: StateFlow<List<Book>> = _books.asStateFlow()

    suspend fun refresh() {
        _books.value =
            withContext(Dispatchers.IO) {
                db.readableDatabase.rawQuery("$SELECT ORDER BY COALESCE(b.opened, b.added) DESC", null).use { c ->
                    buildList { while (c.moveToNext()) add(read(c)) }
                }
            }
    }

    suspend fun book(id: String): Book? =
        withContext(Dispatchers.IO) {
            db.readableDatabase
                .rawQuery("$SELECT WHERE b.id = ?", arrayOf(id))
                .use { c -> if (c.moveToFirst()) read(c) else null }
        }

    /**
     * Copies an EPUB into the library. Importing the same file twice returns the existing book.
     * [source] remembers where it came from (a library folder document) so rescans skip it.
     */
    suspend fun import(
        uri: Uri,
        source: String? = null,
    ): Result<Book> =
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
                val details = details(publication)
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
                        put("source", source)
                        putDetails(details)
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

    /** Jumps the saved position to the start of [chapter], e.g. "I've read up to chapter 639 elsewhere". */
    suspend fun setPosition(
        book: Book,
        chapter: Int,
    ) {
        val c = chapter.coerceIn(0, (book.chapters - 1).coerceAtLeast(0))
        val progression = ((c - book.storyStart).toDouble() / book.storyChapters.coerceAtLeast(1)).coerceIn(0.0, 1.0)
        withContext(Dispatchers.IO) {
            db.writableDatabase.update(
                "books",
                ContentValues().apply {
                    putNull("locator")
                    put("chapter", c)
                    put("paragraph", 0)
                    put("progression", progression)
                    put("opened", System.currentTimeMillis())
                },
                "id = ?",
                arrayOf(book.id),
            )
        }
        refresh()
    }

    /** The book's chapters with their titles from the table of contents. */
    suspend fun chapterList(book: Book): List<ChapterEntry> =
        withContext(Dispatchers.IO) {
            val publication = readium.open(book.file).getOrNull() ?: return@withContext emptyList()
            try {
                val spine = EpubBook(book.file, book.id).use { it.spine }
                val map =
                    io.github.nitesh000.folio.reader
                        .ChapterMap(publication, spine)
                val titles = HashMap<Int, String>()

                fun walk(links: List<org.readium.r2.shared.publication.Link>) {
                    for (l in links) {
                        val i = map.chapterOf(l.url())
                        val t = l.title?.trim()
                        if (i != null && !t.isNullOrEmpty()) titles.putIfAbsent(i, t)
                        walk(l.children)
                    }
                }
                walk(publication.tableOfContents)
                (book.storyStart until book.chapters).map { i ->
                    ChapterEntry(i, titles[i] ?: "Section ${i - book.storyStart + 1}")
                }
            } finally {
                publication.close()
            }
        }

    /** Details for the details sheet; books imported before they were stored get them read once here. */
    suspend fun loadDetails(book: Book): Book {
        if (book.details.loaded) return book
        withContext(Dispatchers.IO) {
            val publication = readium.open(book.file).getOrNull() ?: return@withContext
            val d = details(publication)
            publication.close()
            db.writableDatabase.update("books", ContentValues().apply { putDetails(d) }, "id = ?", arrayOf(book.id))
        }
        refresh()
        return book(book.id) ?: book
    }

    suspend fun updateDetails(
        id: String,
        title: String,
        author: String?,
        description: String?,
        subjects: List<String>? = null,
        published: String? = null,
    ) {
        withContext(Dispatchers.IO) {
            db.writableDatabase.update(
                "books",
                ContentValues().apply {
                    put("title", title.trim().ifEmpty { "Untitled" })
                    put("author", author?.trim()?.ifEmpty { null })
                    put("description", description?.trim()?.ifEmpty { null })
                    subjects?.let { put("subjects", it.joinToString("\n")) }
                    published?.let { put("published", it) }
                    put("meta_read", 1)
                },
                "id = ?",
                arrayOf(id),
            )
        }
        refresh()
    }

    /** Imports every EPUB under a folder the user picked, skipping files imported from it before. */
    suspend fun importFolder(
        tree: Uri,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Int =
        withContext(Dispatchers.IO) {
            val known =
                db.readableDatabase.rawQuery("SELECT source FROM books WHERE source IS NOT NULL", null).use { c ->
                    buildSet { while (c.moveToNext()) add(c.getString(0)) }
                }
            val found = ArrayList<Uri>()
            val resolver = context.contentResolver

            fun walk(docId: String) {
                val children = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
                resolver
                    .query(
                        children,
                        arrayOf(
                            android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                            android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                            android.provider.DocumentsContract.Document.COLUMN_MIME_TYPE,
                        ),
                        null,
                        null,
                        null,
                    )?.use { c ->
                        while (c.moveToNext()) {
                            val id = c.getString(0)
                            val name = c.getString(1).orEmpty()
                            val mime = c.getString(2).orEmpty()
                            if (mime == android.provider.DocumentsContract.Document.MIME_TYPE_DIR) {
                                walk(id)
                            } else if (name.endsWith(".epub", ignoreCase = true) || mime == "application/epub+zip") {
                                found += android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, id)
                            }
                        }
                    }
            }
            runCatching { walk(android.provider.DocumentsContract.getTreeDocumentId(tree)) }
            val fresh = found.filter { it.toString() !in known }
            var imported = 0
            fresh.forEachIndexed { i, uri ->
                onProgress(i, fresh.size)
                if (import(uri, source = uri.toString()).isSuccess) imported++
            }
            refresh()
            imported
        }

    suspend fun delete(book: Book) {
        withContext(Dispatchers.IO) {
            db.writableDatabase.delete("books", "id = ?", arrayOf(book.id))
            db.writableDatabase.delete("annotations", "book = ?", arrayOf(book.id))
            textIndex?.forget(book.id)
            book.file.delete()
            book.cover?.delete()
        }
        refresh()
    }

    private fun details(publication: org.readium.r2.shared.publication.Publication): BookDetails {
        val m = publication.metadata
        return BookDetails(
            description =
                m.description
                    ?.let {
                        androidx.core.text.HtmlCompat
                            .fromHtml(it, androidx.core.text.HtmlCompat.FROM_HTML_MODE_COMPACT)
                            .toString()
                            .trim()
                    }?.ifEmpty { null },
            publisher = m.publishers.joinToString(", ") { it.name }.ifBlank { null },
            language = m.languages.firstOrNull(),
            subjects =
                m.subjects
                    .map { it.name }
                    .filter { it.isNotBlank() }
                    .distinct(),
            published = m.published?.toString()?.take(10),
            loaded = true,
        )
    }

    private fun ContentValues.putDetails(d: BookDetails) {
        put("description", d.description)
        put("publisher", d.publisher)
        put("language", d.language)
        put("subjects", d.subjects.joinToString("\n").ifEmpty { null })
        put("published", d.published)
        put("meta_read", 1)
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
            codexDone = i("codex_done"),
            codexRead = i("codex_read"),
            details =
                BookDetails(
                    description = s("description"),
                    publisher = s("publisher"),
                    language = s("language"),
                    subjects = s("subjects")?.split('\n')?.filter { it.isNotBlank() }.orEmpty(),
                    published = s("published"),
                    loaded = i("meta_read") == 1,
                ),
            source = s("source"),
        )
    }

    private companion object {
        /** Books with their Codex progress, counted from the processed-chapters table in the same query. */
        const val SELECT =
            "SELECT b.*, " +
                "(SELECT COUNT(*) FROM codex_processed p WHERE p.book = b.id) AS codex_done, " +
                "(SELECT COUNT(*) FROM codex_processed p WHERE p.book = b.id AND p.ch BETWEEN b.story_start AND b.chapter) " +
                "AS codex_read FROM books b"
    }
}

/** Lossy WebP; the named constant only exists from Android 11, before that plain WEBP means the same. */
@Suppress("DEPRECATION")
private fun webpFormat(): Bitmap.CompressFormat =
    if (android.os.Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
