package io.github.nitesh000.folio.ui.library

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.nitesh000.folio.AppGraph
import io.github.nitesh000.folio.R
import io.github.nitesh000.folio.data.Book
import io.github.nitesh000.folio.data.CoverSize
import io.github.nitesh000.folio.data.LibraryLayout
import io.github.nitesh000.folio.data.LibrarySort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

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
    onSettings: () -> Unit,
) {
    val books by graph.library.books.collectAsState()
    val app by graph.settings.app.collectAsState()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val haptics = LocalHapticFeedback.current
    var importing by remember { mutableStateOf(false) }
    var actionsFor by remember { mutableStateOf<Book?>(null) }
    var confirmDelete by remember { mutableStateOf<Book?>(null) }
    val bounds = remember { HashMap<String, CoverBounds>() }
    LaunchedEffect(Unit) { graph.library.refresh() }

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                importing = true
                scope.launch {
                    graph.library
                        .import(uri)
                        .onSuccess { onOpen(it, null) }
                        .onFailure { snackbar.showSnackbar("Couldn't import: ${it.message}") }
                    importing = false
                }
            }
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
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = {
                    Column {
                        Text("Folio")
                        val fraction = scroll.state.collapsedFraction
                        if (fraction < 0.5f) {
                            Text(
                                greeting(),
                                Modifier.graphicsLayer { alpha = 1f - fraction * 2 },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                actions = { IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Settings") } },
                scrollBehavior = scroll,
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { picker.launch(arrayOf("application/epub+zip")) },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("Add book") },
                expanded = scroll.state.collapsedFraction < 0.5f,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if (books.isEmpty()) {
            EmptyLibrary(Modifier.padding(padding)) { picker.launch(arrayOf("application/epub+zip")) }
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
                item(span = { GridItemSpan(maxLineSpan) }) { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            }
            if (current != null) {
                item(key = "continue", span = { GridItemSpan(maxLineSpan) }) {
                    ContinueCard(current, Modifier.animateItem()) { onOpen(current, bounds[current.id]) }
                }
            }
            item(key = "controls", span = { GridItemSpan(maxLineSpan) }) {
                Controls(app.librarySort, app.libraryLayout, onSort = { s -> graph.settings.updateApp { it.copy(librarySort = s) } }) { l ->
                    graph.settings.updateApp { it.copy(libraryLayout = l) }
                }
            }
            items(sorted, key = { it.id }) { book ->
                val click =
                    Modifier.combinedClickable(
                        onClick = { onOpen(book, bounds[book.id]) },
                        onLongClick = {
                            if (app.haptics) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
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
        ModalBottomSheet(onDismissRequest = { actionsFor = null }) {
            BookActions(
                book,
                onRead = {
                    actionsFor = null
                    onOpen(book, bounds[book.id])
                },
                onCodex = {
                    actionsFor = null
                    onCodex(book)
                },
                onRemove = {
                    actionsFor = null
                    confirmDelete = book
                },
            )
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
                        graph.codex.store.clear(book.id)
                        graph.library.delete(book)
                    }
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

private fun greeting(): String =
    when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning. Where were we?"
        in 12..16 -> "Good afternoon. A chapter or two?"
        in 17..21 -> "Good evening. Time to read."
        else -> "Late night reading? One more chapter."
    }

@Composable
private fun ContinueCard(
    book: Book,
    modifier: Modifier,
    onContinue: () -> Unit,
) {
    Surface(
        onClick = onContinue,
        modifier = modifier.fillMaxWidth().padding(bottom = 8.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(book, Modifier.width(72.dp), corner = 10.dp)
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text("Continue reading", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(
                    book.title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Spacer(Modifier.height(10.dp))
                val progress by animateFloatAsState(book.progression.toFloat(), label = "progress")
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${(book.progression * 100).toInt()}% read",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    FilledTonalButton(onClick = onContinue) {
                        Icon(Icons.Default.PlayArrow, null, Modifier.size(18.dp))
                        Text("Read", Modifier.padding(start = 4.dp))
                    }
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
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        var open by remember { mutableStateOf(false) }
        FilterChip(selected = true, onClick = { open = !open }, label = { Text(sort.label()) })
        AnimatedVisibility(open, enter = fadeIn(), exit = fadeOut()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LibrarySort.entries.filter { it != sort }.forEach { s ->
                    FilterChip(selected = false, onClick = {
                        onSort(s)
                        open = false
                    }, label = { Text(s.label()) })
                }
            }
        }
        Spacer(Modifier.weight(1f))
        if (!open) {
            TextButton(onClick = { onLayout(if (layout == LibraryLayout.GRID) LibraryLayout.LIST else LibraryLayout.GRID) }) {
                Text(if (layout == LibraryLayout.GRID) "List" else "Grid")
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
    Column(modifier.animateContentSize()) {
        Cover(book, coverModifier.fillMaxWidth())
        if (book.progression > 0) {
            LinearProgressIndicator(progress = { book.progression.toFloat() }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        }
        Text(
            book.title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
        book.author?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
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
private fun Cover(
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
            Image(bmp, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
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
private fun BookActions(
    book: Book,
    onRead: () -> Unit,
    onCodex: () -> Unit,
    onRemove: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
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
                    "${book.chapters} chapters · ${(book.progression * 100).toInt()}% read",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Action(Icons.Default.PlayArrow, if (book.progression > 0) "Continue reading" else "Start reading", onRead)
        Action(Icons.Default.Star, "Open Codex", onCodex)
        Action(Icons.Default.Delete, "Remove from library", onRemove)
    }
}

@Composable
private fun Action(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, Modifier.padding(start = 20.dp), style = MaterialTheme.typography.bodyLarge)
    }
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
        Surface(shape = RoundedCornerShape(32.dp), color = Color(0xFF1E2A4A), modifier = Modifier.size(112.dp), shadowElevation = 6.dp) {
            Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize())
        }
        Text("Your shelf is empty", Modifier.padding(top = 24.dp), style = MaterialTheme.typography.headlineSmall)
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
