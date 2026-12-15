package io.github.nitesh000.folio.ui.codex

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.nitesh000.codex.CodexIndex
import io.github.nitesh000.codex.model.Position
import io.github.nitesh000.codex.query.CodexEntry
import io.github.nitesh000.codex.query.Description
import io.github.nitesh000.codex.query.EntrySummary
import io.github.nitesh000.codex.query.WorldNode
import io.github.nitesh000.codex.text.Names
import io.github.nitesh000.folio.AppGraph
import io.github.nitesh000.folio.data.Book
import kotlinx.coroutines.launch

private data class Loaded(
    val book: Book,
    val index: CodexIndex,
)

private data class Open(
    val entry: CodexEntry,
    val description: Description?,
    val loading: Boolean,
)

/** The whole Codex for a book, as far as the reader has read. Opened from the library. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CodexBrowserScreen(
    graph: AppGraph,
    bookId: String,
    onBack: () -> Unit,
) {
    val loaded by produceState<Loaded?>(null, bookId) {
        val book = graph.library.book(bookId) ?: return@produceState
        value = Loaded(book, graph.codex.codex().index(bookId, book.position))
    }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var open by remember { mutableStateOf<Open?>(null) }
    val scope = rememberCoroutineScope()

    fun openEntry(id: String) {
        val at = loaded?.book?.position ?: return
        scope.launch {
            val entry = graph.codex.codex().entry(bookId, id, at) ?: return@launch
            open = Open(entry, graph.codex.quickDescription(bookId, id, at), graph.codex.hasModel)
            val full = graph.codex.fullDescription(bookId, id, at)
            open = open?.takeIf { it.entry.summary.id == id }?.copy(description = full, loading = false)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(loaded?.book?.title?.let { "Codex · $it" } ?: "Codex", maxLines = 1) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        val data = loaded
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (data == null) return@Column
            val index = data.index
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                placeholder = { Text("Search names") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            val all = remember(index) { allEntries(index) }
            if (query.isNotBlank()) {
                val key = Names.key(query)
                val hits = all.filter { Names.key(it.name).contains(key) }
                LazyColumn { items(hits, key = { it.id }) { SummaryRow(it) { openEntry(it.id) } } }
                return@Column
            }
            if (all.isEmpty()) {
                Text(
                    "Nothing yet. Codex fills in as you read, a chapter or two ahead of you, and never shows what you haven't reached.",
                    Modifier.padding(24.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
                return@Column
            }
            val tabs =
                listOf(
                    "Characters" to index.characters,
                    "World" to emptyList(),
                    "Powers" to emptyList(),
                    "Techniques" to index.techniques,
                    "Items" to index.items,
                    "Concepts" to index.concepts,
                )
            PrimaryScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
                tabs.forEachIndexed { i, (name, _) -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(name) }) }
            }
            when (tab) {
                1 -> {
                    val rows = remember(index) { index.world.flatMap { flatten(it, 0) } }
                    LazyColumn {
                        items(rows, key = { it.first.id }) { (s, depth) ->
                            Column(Modifier.padding(start = (depth * 16).dp)) { SummaryRow(s) { openEntry(s.id) } }
                        }
                    }
                }

                2 -> {
                    LazyColumn {
                        index.powerSystems.forEach { system ->
                            item(key = "ps-" + system.name) {
                                Text(
                                    system.name,
                                    Modifier.padding(start = 20.dp, top = 16.dp),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                            items(system.stages, key = { system.name + it.id }) { stage ->
                                SummaryRow(stage.copy(name = "${system.stages.indexOf(stage) + 1}. ${stage.name}")) { openEntry(stage.id) }
                            }
                        }
                    }
                }

                else -> {
                    LazyColumn { items(tabs[tab].second, key = { it.id }) { SummaryRow(it) { openEntry(it.id) } } }
                }
            }
        }
    }
    open?.let { o ->
        ModalBottomSheet(onDismissRequest = { open = null }) { EntryContent(o.entry, o.description, o.loading, onOpen = ::openEntry) }
    }
}

private fun flatten(
    node: WorldNode,
    depth: Int,
): List<Pair<EntrySummary, Int>> = listOf(node.entry to depth) + node.children.flatMap { flatten(it, depth + 1) }

private fun allEntries(index: CodexIndex): List<EntrySummary> =
    (
        index.characters + index.world.flatMap { flatten(it, 0) }.map { it.first } +
            index.powerSystems.flatMap { it.stages } + index.techniques + index.items + index.concepts
    ).distinctBy { it.id }
