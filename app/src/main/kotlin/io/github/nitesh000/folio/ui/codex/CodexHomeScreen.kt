package io.github.nitesh000.folio.ui.codex

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nitesh000.codex.CodexIndex
import io.github.nitesh000.folio.AppGraph
import io.github.nitesh000.folio.data.Book
import io.github.nitesh000.folio.ui.FolioTopBar
import io.github.nitesh000.folio.ui.SketchOpenBook
import io.github.nitesh000.folio.ui.library.Cover

/** The Codex tab: one shelf per book, most recently read first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CodexHomeScreen(
    graph: AppGraph,
    onOpen: (Book) -> Unit,
    bottomBar: @Composable () -> Unit,
) {
    val books by graph.library.books.collectAsState()
    val shelf = remember(books) { books.sortedByDescending { it.opened ?: it.added } }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { FolioTopBar("Codex", scroll, subtitle = "Spoiler-free, up to where you've read") },
        bottomBar = bottomBar,
    ) { padding ->
        if (shelf.isEmpty()) {
            Column(Modifier.padding(padding).fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center) {
                SketchOpenBook()
                Text("Your Codex lives here", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Add a book in the Library. As you read, Codex keeps a spoiler-free wiki of its people, places and powers.",
                    Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Scaffold
        }
        LazyColumn(
            contentPadding =
                PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = padding.calculateTopPadding() + 4.dp,
                    bottom =
                        padding.calculateBottomPadding() + 16.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    "Everything you've learned so far, never a page past where you are.",
                    Modifier.padding(start = 4.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(shelf, key = { it.id }) { book -> BookShelf(graph, book) { onOpen(book) } }
        }
    }
}

@Composable
private fun BookShelf(
    graph: AppGraph,
    book: Book,
    onClick: () -> Unit,
) {
    // Counting is a handful of indexed queries; done per card, only for cards on screen.
    val index by produceState<CodexIndex?>(null, book.id, book.position, book.codexDone) {
        value = runCatching { graph.codex.codex().index(book.id, book.position) }.getOrNull()
    }
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(book, Modifier.width(64.dp), corner = 8.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(book.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                book.author?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                Spacer(Modifier.height(8.dp))
                val counts = index?.let(::countLine)
                Text(
                    counts ?: if (index == null) " " else "Nothing noted yet",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                )
                val reached = book.chaptersReached
                if (reached > 0) {
                    Spacer(Modifier.height(8.dp))
                    Box {
                        LinearProgressIndicator(
                            progress = { (book.codexRead.toFloat() / reached).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    val run = codexRun(graph, book)
                    Text(
                        when (run) {
                            CodexRun.PAUSING -> "Pausing after this chapter"

                            CodexRun.PAUSED -> "Paused at ${book.codexRead.coerceAtMost(reached)} of $reached chapters you've read"

                            CodexRun.OFF -> "Codex is off for this book · ${book.codexRead.coerceAtMost(
                                reached,
                            )} of $reached chapters known"

                            CodexRun.STOPPED -> "Stopped at ${book.codexRead.coerceAtMost(reached)} of $reached chapters you've read"

                            else -> "Caught up on ${book.codexRead.coerceAtMost(reached)} of $reached chapters you've read"
                        },
                        Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    CodexControls(graph, book, Modifier.padding(top = 4.dp))
                }
            }
        }
    }
}

private fun countLine(index: CodexIndex): String? {
    val parts =
        listOf(
            index.characters.size to "character",
            index.allWorld().size to "place & group",
            index.powerSystems.sumOf { it.stages.size } to "power stage",
            (index.techniques.size + index.items.size + index.concepts.size) to "other entry",
        ).filter { it.first > 0 }
            .map { (n, what) -> "$n ${if (n == 1) what else plural(what)}" }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

private fun plural(what: String) =
    when (what) {
        "place & group" -> "places & groups"
        else -> what + "s"
    }
