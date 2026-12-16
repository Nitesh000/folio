package io.github.nitesh000.folio.ui.library

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nitesh000.folio.AppGraph
import io.github.nitesh000.folio.codex.CodexService
import io.github.nitesh000.folio.data.Book
import io.github.nitesh000.folio.data.ChapterEntry
import io.github.nitesh000.folio.data.OnlineDetails
import io.github.nitesh000.folio.data.OnlineMatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

private enum class Page { ACTIONS, POSITION, DETAILS }

private enum class Export(
    val mime: String,
    val extension: String,
) {
    MARKDOWN("text/markdown", "md"),
    JSON("application/json", "json"),
    BACKUP("application/json", "folio-codex.json"),
}

/**
 * Everything about one book, in one sheet: Codex progress and tools, reading position, details. Pages swap in
 * place, so going deeper never stacks sheets.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookSheet(
    graph: AppGraph,
    initial: Book,
    onRead: (Book) -> Unit,
    onCodex: (Book) -> Unit,
    onRemove: (Book) -> Unit,
    onMessage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val books by graph.library.books.collectAsState()
    val book = books.firstOrNull { it.id == initial.id } ?: initial
    var page by remember { mutableStateOf(Page.ACTIONS) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = page != Page.ACTIONS),
    ) {
        AnimatedContent(page, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "page") { p ->
            when (p) {
                Page.ACTIONS -> {
                    Actions(graph, book, onRead, onCodex, onRemove, onMessage, onPage = { page = it })
                }

                Page.POSITION -> {
                    PositionPicker(graph, book, onBack = { page = Page.ACTIONS }) { chapter ->
                        graph.library.setPosition(book, chapter.index)
                        graph.library.book(book.id)?.let { graph.codex.onReaderMoved(it) }
                        onMessage("Reading position set to ${chapter.title}")
                        page = Page.ACTIONS
                    }
                }

                Page.DETAILS -> {
                    Details(graph, book, onMessage, onBack = { page = Page.ACTIONS })
                }
            }
        }
    }
}

@Composable
private fun Actions(
    graph: AppGraph,
    book: Book,
    onRead: (Book) -> Unit,
    onCodex: (Book) -> Unit,
    onRemove: (Book) -> Unit,
    onMessage: (String) -> Unit,
    onPage: (Page) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var everything by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Export?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var confirmRebuild by remember { mutableStateOf(false) }
    var restoreFrom by remember { mutableStateOf<CodexService.BackupInfo?>(null) }

    fun write(
        uri: Uri,
        kind: Export,
    ) {
        busy = "Exporting…"
        scope.launch {
            runCatching {
                val text =
                    when (kind) {
                        Export.MARKDOWN -> graph.codex.exportMarkdown(book, everything)
                        Export.JSON -> graph.codex.exportJson(book, everything)
                        Export.BACKUP -> graph.codex.backup(book)
                    }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
                }
            }.onSuccess { onMessage(if (kind == Export.BACKUP) "Codex backed up" else "Codex exported") }
                .onFailure { onMessage("Couldn't export: ${it.message}") }
            busy = null
        }
    }
    val markdown =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument(Export.MARKDOWN.mime),
        ) { it?.let { write(it, Export.MARKDOWN) } }
    val json =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Export.JSON.mime)) { it?.let { write(it, Export.JSON) } }
    val backup =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument(Export.BACKUP.mime),
        ) { it?.let { write(it, Export.BACKUP) } }
    val restore =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                scope.launch {
                    runCatching {
                        val text =
                            withContext(
                                Dispatchers.IO,
                            ) { context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }
                        graph.codex.readBackup(text, book)
                    }.onSuccess { restoreFrom = it }
                        .onFailure { onMessage(it.message ?: "Couldn't read the backup") }
                }
            }
        }
    LaunchedEffect(pending) {
        val kind = pending ?: return@LaunchedEffect
        pending = null
        val name =
            book.title
                .replace(Regex("[^\\p{L}\\p{N} ._-]"), "")
                .trim()
                .ifEmpty { "book" } + " Codex." + kind.extension
        when (kind) {
            Export.MARKDOWN -> markdown.launch(name)
            Export.JSON -> json.launch(name)
            Export.BACKUP -> backup.launch(name)
        }
    }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(book, Modifier.width(56.dp), corner = 8.dp)
            Column(Modifier.padding(start = 16.dp)) {
                Text(book.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                book.author?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    "Chapter ${book.chaptersReached.coerceAtLeast(1)} of ${book.storyChapters} · ${(book.progression * 100).toInt()}% read",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        CodexCard(graph, book, busy)
        Action(Icons.Default.PlayArrow, if (book.progression > 0) "Continue reading" else "Start reading") { onRead(book) }
        Action(Icons.AutoMirrored.Filled.List, "Set reading position") { onPage(Page.POSITION) }
        Action(Icons.Default.Info, "Book details") { onPage(Page.DETAILS) }
        Action(Icons.Default.Star, "Open Codex") { onCodex(book) }
        HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 24.dp))
        Text(
            "Export the Codex",
            Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        Row(
            Modifier.fillMaxWidth().clickable { everything = !everything }.padding(horizontal = 24.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (everything) "Everything it has read (may spoil)" else "Only up to where you are (no spoilers)",
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
            )
            androidx.compose.material3.Switch(checked = everything, onCheckedChange = { everything = it })
        }
        Row(Modifier.padding(horizontal = 24.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { pending = Export.MARKDOWN }, enabled = busy == null) { Text("Markdown") }
            OutlinedButton(onClick = { pending = Export.JSON }, enabled = busy == null) { Text("JSON") }
        }
        Action(Icons.Default.Share, "Back up this Codex", "Restore it on another phone or after reinstalling") { pending = Export.BACKUP }
        Action(Icons.Default.Refresh, "Restore from a backup") { restore.launch(arrayOf("application/json", "*/*")) }
        Action(Icons.Default.Build, "Rebuild Codex", "Forget what it learned and read the book again") { confirmRebuild = true }
        Action(Icons.Default.Delete, "Remove from library") { onRemove(book) }
    }

    if (confirmRebuild) {
        AlertDialog(
            onDismissRequest = { confirmRebuild = false },
            title = { Text("Rebuild the Codex?") },
            text = {
                Text(
                    "Everything Codex learned about this book is deleted and it reads the book again from the start. " +
                        "You don't need this when you go back in the book: Codex only ever shows what comes before where you are.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRebuild = false
                    scope.launch {
                        graph.codex.rebuild(book)
                        graph.library.refresh()
                        onMessage("Codex is starting over")
                    }
                }) { Text("Rebuild") }
            },
            dismissButton = { TextButton(onClick = { confirmRebuild = false }) { Text("Cancel") } },
        )
    }

    restoreFrom?.let { info ->
        AlertDialog(
            onDismissRequest = { restoreFrom = null },
            title = { Text("Restore this Codex?") },
            text = {
                Text(
                    buildString {
                        append("It covers ${info.chapters} chapters and replaces what Codex knows about this book now.")
                        if (!info.sameBook) {
                            append("\n\nIt was made for a different file")
                            info.title?.let { append(" (\"").append(it).append("\")") }
                            append(". Use it only if this is the same book, or names and chapters won't line up.")
                        }
                    },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    restoreFrom = null
                    scope.launch {
                        runCatching { graph.codex.restore(book, info) }
                            .onSuccess {
                                graph.library.refresh()
                                onMessage("Codex restored")
                            }.onFailure { onMessage("Couldn't restore: ${it.message}") }
                    }
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { restoreFrom = null }) { Text("Cancel") } },
        )
    }
}

/** Where Codex is for this book, how long until it catches up, and a button to catch up now. */
@Composable
private fun CodexCard(
    graph: AppGraph,
    book: Book,
    busy: String?,
) {
    val scope = rememberCoroutineScope()
    val status by graph.codex.status.collectAsState()
    val live = status[book.id]
    LaunchedEffect(book.id, book.position.chapter) { withContext(Dispatchers.IO) { graph.codex.refreshStatus(book) } }
    val hasModel by produceState<Boolean?>(null) { value = withContext(Dispatchers.IO) { graph.codex.hasModel } }
    val job by remember(book.id) { graph.codex.workState(book.id) }.collectAsState(null)
    val progress by graph.codex.progress.collectAsState(null)
    val cooling by graph.codex.pacer.mode
        .collectAsState()
    val run =
        io.github.nitesh000.folio.ui.codex
            .codexRun(graph, book)
    // Ticks so "2 min so far" stays current while the sheet is open.
    val now by produceState(android.os.SystemClock.elapsedRealtime()) {
        while (true) {
            kotlinx.coroutines.delay(15_000)
            value = android.os.SystemClock.elapsedRealtime()
        }
    }
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).animateContentSize(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Codex", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            val reached = book.chaptersReached
            val fraction = if (reached > 0) book.codexRead.toFloat() / reached else 0f
            LinearProgressIndicator(progress = { fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
            val headline =
                when {
                    run == io.github.nitesh000.folio.ui.codex.CodexRun.OFF && book.codexRead == 0 -> "Codex is off for this book."
                    reached == 0 -> "Codex follows as you read."
                    book.codexCaughtUp -> "Up to date with you: all $reached chapters you've reached."
                    else -> "Knows ${book.codexRead} of the $reached chapters you've reached."
                }
            Text(headline, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            val working = live?.working
            val error = live?.error
            val detail =
                when {
                    busy != null -> {
                        busy
                    }

                    io.github.nitesh000.folio.ui.codex
                        .holdLine(run) != null -> {
                        io.github.nitesh000.folio.ui.codex
                            .holdLine(run)
                    }

                    working != null -> {
                        val passage =
                            if (live.passages > 0) ", passage ${(live.passage + 1).coerceAtMost(live.passages)} of ${live.passages}" else ""
                        val doing =
                            progress?.let {
                                " · " +
                                    io.github.nitesh000.folio.codex.CodexWorker
                                        .describe(it)
                            } ?: ""
                        val mins = ((now - live.passageStarted) / 60_000).takeIf { live.passageStarted > 0 && it > 0 }
                        val cool =
                            when (cooling) {
                                io.github.nitesh000.folio.codex.ThermalPacer.Mode.RESTING -> " Resting until your phone cools down."
                                io.github.nitesh000.folio.codex.ThermalPacer.Mode.SLOWER -> " Going easy: your phone is warming up."
                                io.github.nitesh000.folio.codex.ThermalPacer.Mode.FULL -> ""
                            }
                        "Reading chapter ${working - book.storyStart + 1} now$passage$doing" +
                            (mins?.let { ". $it min on this passage so far." } ?: ".") + cool
                    }

                    job == androidx.work.WorkInfo.State.RUNNING -> {
                        progress?.let {
                            "Starting: " +
                                io.github.nitesh000.folio.codex.CodexWorker
                                    .describe(it) + "."
                        }
                            ?: "Starting: loading the model…"
                    }

                    hasModel == false -> {
                        "Add a model in Settings → Codex & model to build it."
                    }

                    book.codexCaughtUp -> {
                        null
                    }

                    error != null -> {
                        "Codex stopped: $error"
                    }

                    graph.codex.waitingReason() != null -> {
                        graph.codex.waitingReason()
                    }

                    job == androidx.work.WorkInfo.State.ENQUEUED || job == androidx.work.WorkInfo.State.BLOCKED -> {
                        "Queued. Android starts it in a moment."
                    }

                    else -> {
                        graph.codex.secondsToCatchUp(book)?.let { "About ${duration(it)} to catch up on this phone." }
                            ?: "Not running. Tap Start to catch up."
                    }
                }
            detail?.let {
                Text(
                    it,
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            Text(
                "${book.codexDone} of ${book.storyChapters} chapters in the book processed.",
                Modifier.padding(top = 2.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            io.github.nitesh000.folio.ui.codex
                .CodexControls(graph, book, Modifier.padding(top = 10.dp))
        }
    }
}

internal fun duration(seconds: Long): String =
    when {
        seconds < 90 -> "a minute"
        seconds < 3600 -> "${seconds / 60} min"
        else -> "${seconds / 3600} h ${(seconds % 3600) / 60} min"
    }

@Composable
private fun Action(
    icon: ImageVector,
    label: String,
    detail: String? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.padding(start = 20.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun Header(
    title: String,
    onBack: () -> Unit,
) {
    Row(Modifier.padding(start = 8.dp, end = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}

// ---- reading position ------------------------------------------------------------------------------------------

@Composable
private fun PositionPicker(
    graph: AppGraph,
    book: Book,
    onBack: () -> Unit,
    onPick: suspend (ChapterEntry) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val chapters by produceState<List<ChapterEntry>?>(null, book.id) { value = graph.library.chapterList(book) }
    var query by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf<ChapterEntry?>(null) }
    Column(Modifier.fillMaxWidth().heightIn(max = 640.dp)) {
        Header("Set reading position", onBack)
        Text(
            "Pick the chapter you're about to read. Codex shows everything before it, and nothing after.",
            Modifier.padding(horizontal = 24.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
            placeholder = { Text("Chapter number or title") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true,
        )
        val list = chapters
        if (list == null) {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            val shown =
                remember(list, query) {
                    val q = query.trim()
                    when {
                        q.isEmpty() -> {
                            list
                        }

                        q.all { it.isDigit() } -> {
                            // "639" finds "Chapter 639" by title, or else the 639th story chapter.
                            val byTitle = list.filter { Regex("\\b$q\\b").containsMatchIn(it.title) }
                            byTitle.ifEmpty { listOfNotNull(list.getOrNull(q.toInt() - 1)) }
                        }

                        else -> {
                            list.filter { it.title.contains(q, ignoreCase = true) }
                        }
                    }
                }
            val state = rememberLazyListState()
            LaunchedEffect(list) {
                val current = list.indexOfFirst { it.index == book.position.chapter }
                if (current > 3) state.scrollToItem(current - 3)
            }
            LazyColumn(state = state) {
                items(shown, key = { it.index }) { c ->
                    val here = c.index == book.position.chapter
                    ListItem(
                        headlineContent = { Text(c.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                        supportingContent = if (here) ({ Text("You are here") }) else null,
                        trailingContent = { Text("${c.index - book.storyStart + 1}", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                        modifier = Modifier.clickable { confirm = c },
                    )
                }
            }
        }
    }
    confirm?.let { c ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Start at ${c.title}?") },
            text = { Text("The book opens at the start of this chapter, and Codex catches up to it.") },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    scope.launch { onPick(c) }
                }) { Text("Set position") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

// ---- details ---------------------------------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Details(
    graph: AppGraph,
    initial: Book,
    onMessage: (String) -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val book by produceState(initial, initial.id) { value = graph.library.loadDetails(initial) }
    val current = if (initial.details.loaded) initial else book
    var editing by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var matches by remember { mutableStateOf<List<OnlineMatch>?>(null) }
    var expanded by remember { mutableStateOf(false) }
    val size = remember(current.file) { current.file.length() }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Header("Book details", onBack)
        Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
            Cover(current, Modifier.width(96.dp), corner = 10.dp)
            Column(Modifier.padding(start = 16.dp)) {
                Text(current.title, style = MaterialTheme.typography.headlineSmall)
                current.author?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                val facts =
                    listOfNotNull(
                        "${current.storyChapters} chapters",
                        "${size / 1_000_000} MB".takeIf { size >= 1_000_000 } ?: "${size / 1000} KB",
                        current.details.published,
                        current.details.language?.uppercase(),
                    )
                Text(facts.joinToString(" · "), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall)
                current.details.publisher?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                Text(
                    "Added ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(current.added))}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        val description = current.details.description
        if (description != null) {
            Text(
                description,
                Modifier.padding(horizontal = 24.dp, vertical = 8.dp).clickable { expanded = !expanded }.animateContentSize(),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = if (expanded) Int.MAX_VALUE else 8,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Text(
                "This book has no description.",
                Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (current.details.subjects.isNotEmpty()) {
            FlowRow(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                current.details.subjects.forEach { AssistChip(onClick = {}, label = { Text(it) }) }
            }
        }
        Row(Modifier.padding(horizontal = 24.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { editing = true }) { Text("Edit") }
            OutlinedButton(
                onClick = {
                    searching = true
                    scope.launch {
                        OnlineDetails
                            .search(current.title, current.author)
                            .onSuccess { matches = it }
                            .onFailure { onMessage("Couldn't search: ${it.message}") }
                        searching = false
                    }
                },
                enabled = !searching,
            ) { Text(if (searching) "Searching…" else "Find details online") }
        }
        Text(
            "Searching sends only the title and author to Google Books.",
            Modifier.padding(horizontal = 24.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        matches?.let { list ->
            if (list.isEmpty()) {
                Text("Nothing found.", Modifier.padding(24.dp))
            }
            list.forEach { m ->
                Surface(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(m.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            listOfNotNull(m.authors.joinToString(", ").ifEmpty { null }, m.published).joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        m.description?.let { Text(it, Modifier.padding(top = 6.dp), maxLines = 4, overflow = TextOverflow.Ellipsis) }
                        TextButton(onClick = {
                            scope.launch {
                                graph.library.updateDetails(
                                    current.id,
                                    current.title,
                                    current.author ?: m.authors.joinToString(", ").ifEmpty { null },
                                    m.description ?: current.details.description,
                                    subjects = (current.details.subjects + m.categories).distinct(),
                                    published = current.details.published ?: m.published,
                                )
                                matches = null
                                onMessage("Details updated")
                            }
                        }) { Text("Use these details") }
                    }
                }
            }
        }
    }

    if (editing) {
        var title by remember { mutableStateOf(current.title) }
        var author by remember { mutableStateOf(current.author.orEmpty()) }
        var text by remember { mutableStateOf(current.details.description.orEmpty()) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Edit details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true)
                    OutlinedTextField(author, { author = it }, label = { Text("Author") }, singleLine = true)
                    OutlinedTextField(text, { text = it }, label = { Text("Description") }, minLines = 3, maxLines = 8)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    editing = false
                    scope.launch { graph.library.updateDetails(current.id, title, author, text) }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } },
        )
    }
}
