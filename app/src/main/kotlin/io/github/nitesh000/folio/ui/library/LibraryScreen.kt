package io.github.nitesh000.folio.ui.library

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nitesh000.folio.AppGraph
import io.github.nitesh000.folio.data.Book
import io.github.nitesh000.folio.data.CoverSize
import io.github.nitesh000.folio.data.LibraryLayout
import io.github.nitesh000.folio.data.LibrarySort
import io.github.nitesh000.folio.ui.FolioTopBar
import io.github.nitesh000.folio.ui.SketchShelf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import androidx.compose.foundation.lazy.items as rowItems

/** Where a cover sits on screen, so the reader can open by growing out of it. */
data class CoverBounds(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    graph: AppGraph,
    onOpen: (Book, CoverBounds?) -> Unit,
    onCodex: (Book) -> Unit,
    bottomBar: @Composable () -> Unit = {},
) {
    val books by graph.library.books.collectAsState()
    val app by graph.settings.app.collectAsState()
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val haptics =
        io.github.nitesh000.folio.ui
            .rememberHaptics()
    var importing by remember { mutableStateOf(false) }
    var actionsFor by remember { mutableStateOf<Book?>(null) }
    var confirmDelete by remember { mutableStateOf<Book?>(null) }
    val bounds = remember { HashMap<String, CoverBounds>() }
    LaunchedEffect(Unit) { graph.library.refresh() }

    var adding by remember { mutableStateOf(false) }
    var importProgress by remember { mutableStateOf<String?>(null) }

    suspend fun importAll(uris: List<android.net.Uri>) {
        importing = true
        var last: Book? = null
        var failed = 0
        uris.forEachIndexed { i, uri ->
            if (uris.size > 1) importProgress = "Adding ${i + 1} of ${uris.size}…"
            graph.library
                .import(uri)
                .onSuccess { last = it }
                .onFailure { failed++ }
        }
        importProgress = null
        importing = false
        when {
            uris.size == 1 && last != null -> onOpen(last!!, null)
            failed > 0 -> snackbar.showSnackbar("Added ${uris.size - failed} books; $failed couldn't be read")
            uris.size > 1 -> snackbar.showSnackbar("Added ${uris.size} books")
        }
    }

    suspend fun scanFolder(tree: android.net.Uri) {
        importing = true
        val added =
            graph.library.importFolder(tree) { done, total -> importProgress = "Adding ${done + 1} of $total from your folder…" }
        importProgress = null
        importing = false
        if (added > 0) snackbar.showSnackbar("Added $added new books from your folder")
    }

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) scope.launch { importAll(uris) }
        }
    val folderPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
            if (tree != null) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(tree, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                graph.settings.updateApp { it.copy(libraryFolder = tree.toString()) }
                scope.launch { scanFolder(tree) }
            }
        }
    // New EPUBs in the library folder are picked up once each time the app starts.
    LaunchedEffect(app.libraryFolder) {
        val folder = app.libraryFolder ?: return@LaunchedEffect
        if (FolderScan.done) return@LaunchedEffect
        FolderScan.done = true
        scanFolder(android.net.Uri.parse(folder))
    }
    // Coming back from the reader: progress and Codex counts have moved.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        scope.launch { graph.library.refresh() }
        onPauseOrDispose {}
    }

    val sorted =
        remember(books, app.librarySort) {
            when (app.librarySort) {
                LibrarySort.RECENT -> books.sortedByDescending { it.opened ?: it.added }
                LibrarySort.TITLE -> books.sortedBy { it.title.lowercase() }
                LibrarySort.AUTHOR -> books.sortedBy { it.author?.lowercase() ?: "￿" }
                LibrarySort.ADDED -> books.sortedByDescending { it.added }
                LibrarySort.PROGRESS -> books.sortedByDescending { it.progression }
            }
        }
    val current = remember(books) { books.filter { it.opened != null && it.progression < 0.999 }.maxByOrNull { it.opened!! } }
    var shelf by androidx.compose.runtime.saveable
        .rememberSaveable { mutableStateOf(Shelf.ALL) }
    val counts = remember(books) { Shelf.entries.associateWith { f -> books.count(f::holds) } }
    val shown = remember(sorted, shelf) { sorted.filter(shelf::holds) }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            FolioTopBar("Folio", scroll, subtitle = greeting(current))
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { adding = true },
                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("Add books") },
                expanded = scroll.state.collapsedFraction < 0.5f,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = bottomBar,
    ) { padding ->
        if (books.isEmpty()) {
            EmptyLibrary(Modifier.padding(padding)) { adding = true }
            return@Scaffold
        }
        val minCell =
            when (app.coverSize) {
                CoverSize.SMALL -> 96.dp
                CoverSize.MEDIUM -> 124.dp
                CoverSize.LARGE -> 168.dp
            }
        LazyVerticalGrid(
            columns = if (app.libraryLayout == LibraryLayout.GRID) GridCells.Adaptive(minCell) else GridCells.Fixed(1),
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(if (app.libraryLayout == LibraryLayout.GRID) 20.dp else 4.dp),
        ) {
            if (importing) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        importProgress?.let { Text(it, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
            if (current != null) {
                item(key = "continue", span = { GridItemSpan(maxLineSpan) }) {
                    ContinueCard(current, Modifier.animateItem(), onCodex = { onCodex(current) }) { onOpen(current, bounds[current.id]) }
                }
            }
            item(key = "shelves", span = { GridItemSpan(maxLineSpan) }) {
                Shelves(shelf, counts) { shelf = it }
            }
            item(key = "controls", span = { GridItemSpan(maxLineSpan) }) {
                Controls(app.librarySort, app.libraryLayout, onSort = { s -> graph.settings.updateApp { it.copy(librarySort = s) } }) { l ->
                    graph.settings.updateApp { it.copy(libraryLayout = l) }
                }
            }
            if (shown.isEmpty()) {
                item(key = "none", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        shelf.empty,
                        Modifier.animateItem().padding(vertical = 32.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(shown, key = { it.id }) { book ->
                val click =
                    Modifier.combinedClickable(
                        onClick = { onOpen(book, bounds[book.id]) },
                        onLongClick = {
                            haptics.perform(io.github.nitesh000.folio.ui.HapticKind.LONG_PRESS)
                            actionsFor = book
                        },
                    )
                val track =
                    Modifier.onGloballyPositioned { c ->
                        val r = c.boundsInWindow()
                        bounds[book.id] = CoverBounds(r.left.toInt(), r.top.toInt(), r.width.toInt(), r.height.toInt())
                    }
                if (app.libraryLayout == LibraryLayout.GRID) {
                    BookTile(book, click.animateItem(), track)
                } else {
                    BookRow(book, click.animateItem(), track)
                }
            }
        }
    }

    actionsFor?.let { book ->
        BookSheet(
            graph = graph,
            initial = book,
            onRead = {
                actionsFor = null
                onOpen(it, bounds[it.id])
            },
            onCodex = {
                actionsFor = null
                onCodex(it)
            },
            onRemove = {
                actionsFor = null
                confirmDelete = it
            },
            onMessage = { scope.launch { snackbar.showSnackbar(it) } },
            onDismiss = { actionsFor = null },
        )
    }

    if (adding) {
        ModalBottomSheet(onDismissRequest = { adding = false }) {
            Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                Text("Add books", Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
                AddChoice("Choose EPUB files", "Pick one or several") {
                    adding = false
                    picker.launch(arrayOf("application/epub+zip"))
                }
                AddChoice(
                    if (app.libraryFolder == null) "Add a folder" else "Change library folder",
                    "Every EPUB in it is added now, and new ones each time Folio opens",
                ) {
                    adding = false
                    folderPicker.launch(null)
                }
                if (app.libraryFolder != null) {
                    AddChoice("Scan library folder again", null) {
                        adding = false
                        scope.launch { scanFolder(android.net.Uri.parse(app.libraryFolder)) }
                    }
                }
            }
        }
    }

    confirmDelete?.let { book ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Remove \"${book.title}\"?") },
            text = { Text("The book file, your progress and its Codex will be deleted from this phone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = null
                    scope.launch {
                        graph.codex.cancel(book.id)
                        graph.codex.holds.forget(book.id)
                        graph.codex.store.clear(book.id)
                        graph.library.delete(book)
                    }
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

private fun greeting(current: Book?): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val hello =
        when (hour) {
            in 5..11 -> "Good morning."
            in 12..16 -> "Good afternoon."
            in 17..21 -> "Good evening."
            else -> "Still up?"
        }
    val chapter = current?.chaptersReached?.takeIf { it > 0 }
    return when {
        chapter != null -> "$hello Chapter $chapter is waiting."
        hour in 5..11 -> "$hello Where were we?"
        hour in 12..16 -> "$hello A chapter or two?"
        hour in 17..21 -> "$hello Time to read."
        else -> "$hello One more chapter."
    }
}

/** The shelves above the books: everything, or only what's being read, not started or finished. */
internal enum class Shelf(
    val label: String,
    val empty: String,
) {
    ALL("All", "No books yet."),
    READING("Reading", "Nothing in progress. Open a book to start."),
    NEW("New", "You've started every book here."),
    FINISHED("Finished", "No finished books yet."),
    ;

    fun holds(book: Book): Boolean =
        when (this) {
            ALL -> true
            READING -> book.progression > 0 && book.progression < 0.999
            NEW -> book.progression <= 0
            FINISHED -> book.progression >= 0.999
        }
}

@Composable
private fun Shelves(
    shelf: Shelf,
    counts: Map<Shelf, Int>,
    onPick: (Shelf) -> Unit,
) {
    val haptics =
        io.github.nitesh000.folio.ui
            .rememberHaptics()
    LazyRow(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        rowItems(Shelf.entries, key = { it.name }) { f ->
            val n = counts[f] ?: 0
            FilterChip(
                selected = f == shelf,
                onClick = {
                    if (f != shelf) haptics.perform(io.github.nitesh000.folio.ui.HapticKind.TICK)
                    onPick(f)
                },
                label = {
                    Text(f.label)
                    Text("$n", Modifier.padding(start = 6.dp), color = LocalContentColor.current.copy(alpha = 0.65f))
                },
                shape = if (f == shelf) CircleShape else MaterialTheme.shapes.small,
                colors =
                    FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    ),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ContinueCard(
    book: Book,
    modifier: Modifier,
    onCodex: () -> Unit,
    onContinue: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val glow = scheme.primary.copy(alpha = 0.10f)
    Surface(
        onClick = onContinue,
        modifier = modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp),
        shape = RoundedCornerShape(32.dp),
        color = Color.Transparent,
    ) {
        Row(
            Modifier
                .background(Brush.linearGradient(listOf(scheme.primaryContainer, scheme.surfaceContainerHigh)))
                .drawBehind { drawCircle(glow, radius = size.height * 0.62f, center = Offset(size.width * 0.92f, size.height * 0.05f)) }
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Cover(book, Modifier.width(100.dp), corner = 16.dp)
            Column(Modifier.weight(1f).padding(start = 18.dp)) {
                Text(
                    "Continue reading",
                    style = MaterialTheme.typography.labelMedium,
                    letterSpacing = 1.2.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.8f),
                )
                Text(
                    book.title,
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = scheme.onPrimaryContainer,
                )
                if (book.storyChapters > 0 && book.chaptersReached > 0) {
                    Text(
                        "Chapter ${book.chaptersReached} of ${book.storyChapters}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onPrimaryContainer.copy(alpha = 0.8f),
                    )
                }
                val progress by animateFloatAsState(
                    book.progression.toFloat(),
                    MaterialTheme.motionScheme.slowEffectsSpec(),
                    label = "progress",
                )
                LinearWavyProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 6.dp),
                    color = scheme.primary,
                    trackColor = scheme.onPrimaryContainer.copy(alpha = 0.15f),
                    // A still wave: a reading position isn't loading, and a wave that never stops costs battery on the home screen.
                    waveSpeed = 0.dp,
                )
                Text(
                    "${(book.progression * 100).toInt()}% read",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.8f),
                )
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = onContinue, contentPadding = PaddingValues(start = 14.dp, end = 18.dp)) {
                        Icon(Icons.Default.PlayArrow, null, Modifier.size(20.dp))
                        Text("Continue", Modifier.padding(start = 4.dp))
                    }
                    FilledTonalButton(
                        onClick = onCodex,
                        shape = MaterialTheme.shapes.medium,
                        colors = ButtonDefaults.filledTonalButtonColors(containerColor = scheme.surfaceContainerLowest),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                    ) { Text("Codex") }
                }
            }
        }
    }
}

@Composable
private fun Controls(
    sort: LibrarySort,
    layout: LibraryLayout,
    onSort: (LibrarySort) -> Unit,
    onLayout: (LibraryLayout) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        var open by remember { mutableStateOf(false) }
        Box(Modifier.weight(1f)) {
            TextButton(onClick = { open = true }, contentPadding = PaddingValues(start = 4.dp, end = 8.dp)) {
                Text("Sorted by ${sort.label().lowercase()}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Icon(Icons.Default.ArrowDropDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = MaterialTheme.shapes.large) {
                LibrarySort.entries.forEach { s ->
                    DropdownMenuItem(
                        text = { Text(s.label()) },
                        onClick = {
                            onSort(s)
                            open = false
                        },
                        trailingIcon = { if (s == sort) Icon(Icons.Default.Check, null) },
                    )
                }
            }
        }
        SingleChoiceSegmentedButtonRow {
            LibraryLayout.entries.forEachIndexed { i, l ->
                SegmentedButton(
                    selected = l == layout,
                    onClick = { onLayout(l) },
                    shape = SegmentedButtonDefaults.itemShape(i, LibraryLayout.entries.size),
                    icon = {},
                    label = { Text(if (l == LibraryLayout.GRID) "Grid" else "List") },
                )
            }
        }
    }
}

private fun LibrarySort.label() =
    when (this) {
        LibrarySort.RECENT -> "Recent"
        LibrarySort.TITLE -> "Title"
        LibrarySort.AUTHOR -> "Author"
        LibrarySort.ADDED -> "Added"
        LibrarySort.PROGRESS -> "Progress"
    }

@Composable
private fun BookTile(
    book: Book,
    modifier: Modifier,
    coverModifier: Modifier,
) {
    Column(modifier) {
        Box {
            Cover(book, coverModifier.fillMaxWidth(), corner = 18.dp)
            CodexBadge(book, Modifier.align(Alignment.TopStart).padding(6.dp))
            if (book.progression > 0 && book.progression < 0.999) {
                // Progress sits on the cover's lower edge, so tiles line up whatever their state.
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Color.Black.copy(alpha = 0.35f), CircleShape),
                ) {
                    Box(Modifier.fillMaxWidth(book.progression.toFloat()).height(4.dp).background(Color.White, CircleShape))
                }
            }
        }
        Text(
            book.title,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            listOfNotNull(book.author, book.state()).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun Book.state(): String =
    when {
        progression >= 0.999 -> "Finished"
        progression > 0 -> "${(progression * 100).toInt()}%"
        else -> "New"
    }

@Composable
private fun BookRow(
    book: Book,
    modifier: Modifier,
    coverModifier: Modifier,
) {
    ListItem(
        modifier = modifier.clip(RoundedCornerShape(16.dp)),
        leadingContent = { Cover(book, coverModifier.width(52.dp), corner = 6.dp) },
        headlineContent = { Text(book.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column {
                book.author?.let { Text(it, maxLines = 1) }
                if (book.codexDone > 0 && book.chaptersReached > 0) {
                    Text(
                        if (book.codexCaughtUp) "Codex up to date" else "Codex ${book.codexRead} of ${book.chaptersReached} chapters",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (book.progression > 0) {
                    LinearProgressIndicator(
                        progress = { book.progression.toFloat() },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                }
            }
        },
        trailingContent = { if (book.progression > 0) Text("${(book.progression * 100).toInt()}%") },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

@Composable
internal fun Cover(
    book: Book,
    modifier: Modifier,
    corner: Dp = 12.dp,
) {
    val cover by produceCover(book.cover)
    Box(
        modifier
            .aspectRatio(2f / 3f)
            .shadow(3.dp, RoundedCornerShape(corner))
            .clip(RoundedCornerShape(corner))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = cover
        if (bmp != null) {
            Image(bmp, "Cover of ${book.title}", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Text(
                book.title,
                Modifier.padding(8.dp),
                style = MaterialTheme.typography.titleSmall,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AddChoice(
    label: String,
    detail: String?,
    onClick: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** Codex progress on a cover: a tick when it knows everything the reader has reached, else a percentage. */
@Composable
private fun CodexBadge(
    book: Book,
    modifier: Modifier = Modifier,
) {
    if (book.codexDone == 0 || book.chaptersReached == 0) return
    val text = if (book.codexCaughtUp) "Codex ✓" else "Codex ${book.codexRead * 100 / book.chaptersReached}%"
    Surface(
        modifier,
        shape = RoundedCornerShape(8.dp),
        color = if (book.codexCaughtUp) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = if (book.codexCaughtUp) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
    ) {
        Text(text, Modifier.padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall)
    }
}

/** Set once per process, so the library folder is scanned at start-up and not on every recomposition. */
private object FolderScan {
    var done = false
}

@Composable
private fun EmptyLibrary(
    modifier: Modifier,
    onAdd: () -> Unit,
) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SketchShelf()
        Text("Your shelf is empty", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.headlineSmall)
        Text(
            "Add an EPUB to start. As you read, Codex quietly builds a wiki of the story, and never shows what you haven't reached.",
            Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        FilledTonalButton(onClick = onAdd, modifier = Modifier.padding(top = 24.dp)) { Text("Add your first book") }
    }
}

/** Small cache of decoded covers, so scrolling back and returning to the library never decodes again. */
private object Covers {
    private val cache =
        object : LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
            override fun sizeOf(
                key: String,
                value: ImageBitmap,
            ) = value.width * value.height * 4
        }

    fun peek(file: File?): ImageBitmap? = file?.let { cache.get(it.path) }

    suspend fun load(file: File?): ImageBitmap? {
        file ?: return null
        cache.get(file.path)?.let { return it }
        return withContext(Dispatchers.IO) {
            file
                .takeIf { it.exists() }
                ?.let { BitmapFactory.decodeFile(it.path)?.asImageBitmap() }
                ?.also { cache.put(file.path, it) }
        }
    }
}

@Composable
private fun produceCover(file: File?) = produceState(Covers.peek(file), file) { if (value == null) value = Covers.load(file) }
