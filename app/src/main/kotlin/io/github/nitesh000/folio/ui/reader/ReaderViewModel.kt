package io.github.nitesh000.folio.ui.reader

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.nitesh000.codex.epub.EpubBook
import io.github.nitesh000.codex.model.Position
import io.github.nitesh000.codex.query.CodexEntry
import io.github.nitesh000.codex.query.Description
import io.github.nitesh000.codex.query.EntrySummary
import io.github.nitesh000.codex.text.NameMatcher
import io.github.nitesh000.folio.FolioApp
import io.github.nitesh000.folio.codex.CodexStatus
import io.github.nitesh000.folio.data.Annotation
import io.github.nitesh000.folio.data.Book
import io.github.nitesh000.folio.data.HighlightColor
import io.github.nitesh000.folio.data.ReaderPrefs
import io.github.nitesh000.folio.data.TextIndex
import io.github.nitesh000.folio.reader.ChapterMap
import io.github.nitesh000.folio.reader.forApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.search.search
import org.readium.r2.shared.util.mediatype.MediaType

/** One name occurrence to mark in the current chapter. */
data class NameMark(
    val paragraph: Int,
    val entityId: String,
    val text: String,
    val before: String,
    val after: String,
)

/** What a Codex sheet shows: a single entry, or a choice when a selection matched several. */
sealed interface CodexSheet {
    data class Entry(
        val entry: CodexEntry,
        val description: Description?,
        val loadingFull: Boolean,
    ) : CodexSheet

    data class Choices(
        val query: String,
        val results: List<EntrySummary>,
    ) : CodexSheet
}

/** One place in the book where a search matched, with a little text either side for the result list. */
data class SearchHit(
    val locator: Locator,
    val chapter: String?,
    val before: String,
    val match: String,
    val after: String,
)

/** The full-text search in the reader: the hits found so far, and whether the book is still being searched. */
data class TextSearch(
    val query: String = "",
    val hits: List<SearchHit> = emptyList(),
    val searching: Boolean = false,
    /** True when the search stopped at [MAX_HITS] with more of the book unsearched. */
    val capped: Boolean = false,
) {
    companion object {
        const val MAX_HITS = 300
    }
}

sealed interface ReaderState {
    data object Loading : ReaderState

    data class Failed(
        val message: String,
    ) : ReaderState

    data class Ready(
        val book: Book,
        val publication: Publication,
        val chapters: ChapterMap,
    ) : ReaderState
}

/**
 * Holds the open book across configuration changes. Nothing here runs unless the reader asks: name marks are
 * computed once per chapter, the model is only touched for a full description or by the background worker.
 */
class ReaderViewModel(
    app: Application,
) : AndroidViewModel(app) {
    private val graph = (app as FolioApp).graph
    private val _state = MutableStateFlow<ReaderState>(ReaderState.Loading)
    val state: StateFlow<ReaderState> = _state.asStateFlow()

    private val _sheet = MutableStateFlow<CodexSheet?>(null)
    val sheet: StateFlow<CodexSheet?> = _sheet.asStateFlow()

    private val _position = MutableStateFlow(Position.START)
    val position: StateFlow<Position> = _position.asStateFlow()

    private val _progression = MutableStateFlow(0.0)
    val progression: StateFlow<Double> = _progression.asStateFlow()

    /** The preferences as saved (for all books or this one). */
    private val _prefs = MutableStateFlow(graph.settings.reader.value)

    /** Whether the system is in dark mode; the activity tells us, as it's recreated when that changes. */
    private val systemDark = MutableStateFlow(false)

    fun setSystemDark(dark: Boolean) {
        systemDark.value = dark
    }

    /** Whether Folio is dark now, by its own setting or the system's. */
    val appDark: Boolean get() = isDark(graph.settings.app.value.themeMode, systemDark.value)

    private fun isDark(
        mode: io.github.nitesh000.folio.data.ThemeMode,
        system: Boolean,
    ) = when (mode) {
        io.github.nitesh000.folio.data.ThemeMode.DARK -> true
        io.github.nitesh000.folio.data.ThemeMode.LIGHT -> false
        io.github.nitesh000.folio.data.ThemeMode.SYSTEM -> system
    }

    /** The preferences the page uses: as saved, with a light theme turned dark while the app is dark. */
    val prefs: StateFlow<ReaderPrefs> =
        kotlinx.coroutines.flow
            .combine(_prefs, graph.settings.app, systemDark) { p, a, sys -> p.forApp(isDark(a.themeMode, sys), a.pureBlack) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, _prefs.value)

    private val _bookOnly = MutableStateFlow(false)

    /** Whether preference changes apply only to this book. */
    val bookOnly: StateFlow<Boolean> = _bookOnly.asStateFlow()

    private var bookId: String? = null
    private var epub: EpubBook? = null
    private var sheetJob: Job? = null

    val status: StateFlow<CodexStatus> =
        graph.codex.status
            .map { it[bookId] ?: CodexStatus() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CodexStatus())

    init {
        // An entry left open while Codex finishes another chapter catches up with it, without closing.
        viewModelScope.launch {
            graph.codex.status
                .map { it[bookId]?.processed ?: 0 }
                .distinctUntilChanged()
                .drop(1)
                .collect { refreshOpenEntry() }
        }
    }

    private suspend fun refreshOpenEntry() {
        val id = bookId ?: return
        val open = _sheet.value as? CodexSheet.Entry ?: return
        val entityId = open.entry.summary.id
        val at = maxOf(_position.value, open.entry.at)
        val entry = graph.codex.codex().entry(id, entityId, at) ?: return
        if (entry == open.entry) return
        val description = graph.codex.fullDescription(id, entityId, at) ?: graph.codex.quickDescription(id, entityId, at)
        val current = _sheet.value
        if (current is CodexSheet.Entry && current.entry.summary.id == entityId) {
            _sheet.value = current.copy(entry = entry, description = description ?: current.description, loadingFull = false)
        }
    }

    fun load(id: String) {
        if (bookId == id) return
        bookId = id
        viewModelScope.launch {
            val book = graph.library.book(id) ?: return@launch run { _state.value = ReaderState.Failed("Book not found") }
            _prefs.value = book.prefs ?: graph.settings.reader.value
            _bookOnly.value = book.prefs != null
            _position.value = book.position
            _progression.value = book.progression
            val publication =
                graph.readium.open(book.file).getOrElse {
                    _state.value = ReaderState.Failed(it.message ?: "Can't open this book")
                    return@launch
                }
            val source = EpubBook(book.file, book.id).also { epub = it }
            _state.value = ReaderState.Ready(book, publication, ChapterMap(publication, source.spine))
            reloadAnnotations()
            // The full-text index, built once per book in the background; searches use it as soon as it's there.
            graph.textIndex.ensureLater(book)
            graph.codex.onReaderMoved(book.copy(position = book.position))
        }
    }

    fun updatePrefs(change: (ReaderPrefs) -> ReaderPrefs) {
        val next = change(_prefs.value)
        _prefs.value = next
        val id = bookId ?: return
        viewModelScope.launch {
            if (_bookOnly.value) {
                graph.library.saveBookPrefs(id, next)
            } else {
                graph.settings.updateReader { next }
            }
        }
    }

    fun setBookOnly(only: Boolean) {
        _bookOnly.value = only
        val id = bookId ?: return
        viewModelScope.launch {
            if (only) {
                graph.library.saveBookPrefs(id, _prefs.value)
            } else {
                graph.library.saveBookPrefs(id, null)
                _prefs.value = graph.settings.reader.value
            }
        }
    }

    /** Saves where the reader is and lets Codex decide whether anything needs processing. */
    fun onMoved(
        locatorJson: String,
        position: Position,
        progression: Double,
    ) {
        val ready = _state.value as? ReaderState.Ready ?: return
        val chapterChanged = position.chapter != _position.value.chapter
        _position.value = position
        _progression.value = progression
        viewModelScope.launch {
            graph.library.savePosition(ready.book.id, locatorJson, position, progression)
            if (chapterChanged || status.value.processed == 0) graph.codex.onReaderMoved(ready.book.copy(position = position))
        }
    }

    /**
     * Name occurrences in [chapter]. A name is marked only from the paragraph where Codex learned it, so an alias
     * revealed late in a chapter is never marked earlier on the page.
     */
    suspend fun marks(chapter: Int): List<NameMark> =
        withContext(Dispatchers.Default) {
            val id = bookId ?: return@withContext emptyList()
            val source = epub ?: return@withContext emptyList()
            val entities = graph.codex.store.entities(id)
            if (entities.isEmpty()) return@withContext emptyList()
            val end = Position.endOf(chapter)
            val since = HashMap<Pair<String, String>, Position>()
            val names = ArrayList<Pair<String, String>>()
            for (e in entities) {
                for (n in e.names) {
                    if (n.since > end) continue
                    since[e.id to n.name] = n.since
                    names += n.name to e.id
                }
            }
            if (names.isEmpty()) return@withContext emptyList()
            val matcher = NameMatcher(names)
            val text = source.chapter(chapter)
            val out = ArrayList<NameMark>()
            text.paragraphs.forEachIndexed { p, para ->
                val here = Position(chapter, p)
                for (m in matcher.find(para)) {
                    if ((since[m.entityId to m.name] ?: continue) > here) continue
                    out +=
                        NameMark(
                            paragraph = p,
                            entityId = m.entityId,
                            text = para.substring(m.start, m.end),
                            before = para.substring(maxOf(0, m.start - CONTEXT), m.start),
                            after = para.substring(m.end, minOf(para.length, m.end + CONTEXT)),
                        )
                    if (out.size >= MAX_MARKS) return@withContext out
                }
            }
            out
        }

    /**
     * Opens the entry for a tapped name. The reader is at least at the tapped paragraph, so the entry is built
     * there; nothing later in the chapter shows.
     */
    fun openEntry(
        entityId: String,
        tappedAt: Position? = null,
    ) {
        val id = bookId ?: return
        val at = maxOf(_position.value, tappedAt ?: Position.START)
        sheetJob?.cancel()
        sheetJob =
            viewModelScope.launch {
                val codex = graph.codex
                val entry = codex.codex().entry(id, entityId, at) ?: return@launch
                val quick = codex.quickDescription(id, entityId, at)
                _sheet.value = CodexSheet.Entry(entry, quick, loadingFull = codex.hasModel && graph.settings.app.value.modelDescriptions)
                val full = codex.fullDescription(id, entityId, at)
                val current = _sheet.value
                if (current is CodexSheet.Entry && current.entry.summary.id == entityId) {
                    _sheet.value = current.copy(description = full ?: current.description, loadingFull = false)
                }
            }
    }

    /** Looks up selected text. One match opens it; several show a choice. */
    fun lookup(text: String) {
        val id = bookId ?: return
        viewModelScope.launch {
            val results = graph.codex.codex().lookup(id, text, _position.value)
            when (results.size) {
                1 -> openEntry(results.single().id)
                else -> _sheet.value = CodexSheet.Choices(text.trim(), results)
            }
        }
    }

    private val _annotations = MutableStateFlow<List<Annotation>>(emptyList())

    /** This book's highlights and notes, in reading order. */
    val annotations: StateFlow<List<Annotation>> = _annotations.asStateFlow()

    private val _editing = MutableStateFlow<Annotation?>(null)

    /** The highlight whose note is open for editing. */
    val editing: StateFlow<Annotation?> = _editing.asStateFlow()

    private suspend fun reloadAnnotations() {
        _annotations.value = graph.annotations.forBook(bookId ?: return)
    }

    /** Highlights the selected passage; with [withNote], opens its note straight away. */
    fun highlight(
        locator: Locator,
        withNote: Boolean,
    ) {
        val ready = _state.value as? ReaderState.Ready ?: return
        val text =
            locator.text.highlight
                ?.trim()
                .orEmpty()
        if (text.isEmpty()) return
        viewModelScope.launch {
            val id =
                graph.annotations.add(
                    book = ready.book.id,
                    locator = locator.toJSON().toString(),
                    text = text,
                    chapter = ready.chapters.chapterOf(locator.href) ?: _position.value.chapter,
                    progression = locator.locations.totalProgression ?: _progression.value,
                )
            reloadAnnotations()
            if (withNote) _editing.value = _annotations.value.firstOrNull { it.id == id }
        }
    }

    fun editAnnotation(id: Long) {
        _editing.value = _annotations.value.firstOrNull { it.id == id }
    }

    fun saveAnnotation(
        a: Annotation,
        note: String?,
        color: HighlightColor,
    ) {
        _editing.value = null
        viewModelScope.launch {
            graph.annotations.update(a.id, note, color)
            reloadAnnotations()
        }
    }

    fun deleteAnnotation(a: Annotation) {
        _editing.value = null
        viewModelScope.launch {
            graph.annotations.delete(a.id)
            reloadAnnotations()
        }
    }

    fun closeAnnotation() {
        _editing.value = null
    }

    private val _lookupText = MutableStateFlow<String?>(null)

    /** The selected text the dictionary sheet is open for. */
    val lookupText: StateFlow<String?> = _lookupText.asStateFlow()

    val dictionary get() = graph.dictionary

    fun define(text: String) {
        _lookupText.value = text
    }

    fun closeDefinition() {
        _lookupText.value = null
    }

    private val _search = MutableStateFlow(TextSearch())
    val search: StateFlow<TextSearch> = _search.asStateFlow()
    private var searchJob: Job? = null

    /** Searches the whole book for [query], filling [search] chapter by chapter. */
    @OptIn(ExperimentalReadiumApi::class)
    fun searchText(query: String) {
        val q = query.trim()
        val ready = _state.value as? ReaderState.Ready ?: return
        searchJob?.cancel()
        if (q.length < 2) {
            _search.value = TextSearch(q)
            return
        }
        _search.value = TextSearch(q, searching = true)
        searchJob =
            viewModelScope.launch {
                if (graph.textIndex.isReady(ready.book.id)) {
                    _search.value = indexed(ready, q)
                    return@launch
                }
                val iterator = ready.publication.search(q) ?: return@launch run { _search.value = TextSearch(q) }
                try {
                    val hits = ArrayList<SearchHit>()
                    while (true) {
                        val page = iterator.next().getOrNull() ?: break
                        for (l in page.locators) {
                            val text = l.text
                            hits +=
                                SearchHit(
                                    l,
                                    l.title,
                                    text.before
                                        .orEmpty()
                                        .takeLast(SNIPPET)
                                        .trimStart(),
                                    text.highlight ?: q,
                                    text.after
                                        .orEmpty()
                                        .take(SNIPPET)
                                        .trimEnd(),
                                )
                        }
                        if (hits.size >= TextSearch.MAX_HITS) {
                            _search.value = TextSearch(q, hits.take(TextSearch.MAX_HITS), searching = false, capped = true)
                            return@launch
                        }
                        _search.value = TextSearch(q, hits.toList(), searching = true)
                    }
                    _search.value = TextSearch(q, hits, searching = false)
                } finally {
                    iterator.close()
                }
            }
    }

    /** The search from the book's full-text index: every hit at once, in milliseconds. */
    private suspend fun indexed(
        ready: ReaderState.Ready,
        q: String,
    ): TextSearch {
        val index = graph.textIndex
        val matches = index.search(ready.book.id, q, TextSearch.MAX_HITS + 1)
        val titles = index.titles(ready.book.id)
        val words = TextIndex.words(q)
        // Where in the paragraph: the words in order, the last one as a prefix, each starting a word.
        val pattern =
            Regex(
                "(?<![\\p{L}\\p{N}])" +
                    words.joinToString("[^\\p{L}\\p{N}]+") { Regex.escape(it) } +
                    "[\\p{L}\\p{N}]*",
                RegexOption.IGNORE_CASE,
            )
        val hits = ArrayList<SearchHit>()
        for (m in matches) {
            val link = ready.chapters.linkOf(m.chapter) ?: continue
            val type = link.mediaType ?: MediaType.XHTML
            val found: List<MatchResult?> = pattern.findAll(m.text).toList().ifEmpty { listOf(null) }
            for (f in found) {
                val start = f?.range?.first ?: 0
                val end = f?.range?.last?.plus(1) ?: minOf(m.text.length, q.length)
                val before = m.text.substring(0, start)
                val match = m.text.substring(start, end)
                val after = m.text.substring(end)
                val title = titles[m.chapter] ?: link.title
                hits +=
                    SearchHit(
                        Locator(
                            link.url(),
                            type,
                            title = title,
                            text = Locator.Text(before = before.takeLast(CONTEXT), highlight = match, after = after.take(CONTEXT)),
                        ),
                        title,
                        before.takeLast(SNIPPET).trimStart(),
                        match,
                        after.take(SNIPPET).trimEnd(),
                    )
                if (hits.size >= TextSearch.MAX_HITS) return TextSearch(q, hits, searching = false, capped = true)
            }
        }
        return TextSearch(q, hits, searching = false, capped = matches.size > TextSearch.MAX_HITS)
    }

    fun clearSearch() {
        searchJob?.cancel()
        _search.value = TextSearch()
    }

    fun closeSheet() {
        sheetJob?.cancel()
        _sheet.value = null
    }

    override fun onCleared() {
        epub?.close()
        (state.value as? ReaderState.Ready)?.publication?.close()
    }

    private companion object {
        const val CONTEXT = 24
        const val MAX_MARKS = 600
        const val SNIPPET = 60
    }
}
