package io.github.nitesh000.folio.ui.codex

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nitesh000.codex.CodexIndex
import io.github.nitesh000.codex.CodexNote
import io.github.nitesh000.codex.model.EntityCategory
import io.github.nitesh000.codex.model.Position
import io.github.nitesh000.codex.query.CodexEntry
import io.github.nitesh000.codex.query.Description
import io.github.nitesh000.codex.query.EntrySummary
import io.github.nitesh000.codex.query.WorldNode
import io.github.nitesh000.codex.text.Names
import io.github.nitesh000.folio.AppGraph
import io.github.nitesh000.folio.data.Book
import io.github.nitesh000.folio.ui.FolioIcons
import java.util.Locale

/**
 * A book's Codex as a small library: category folders on the front page, sub-folders from the story's own
 * structure (sects and their members, places inside places, power systems and their ladders, kinds of
 * technique), the raw notes chapter by chapter, and entries as full pages. Search is a tool in the top bar.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CodexBrowserScreen(
    graph: AppGraph,
    bookId: String,
    onBack: () -> Unit,
) {
    val shelf by produceState<Shelf?>(null, bookId) {
        val book = graph.library.book(bookId) ?: return@produceState
        val codex = graph.codex.codex()
        val index = codex.index(bookId, book.position)
        val noted = codex.notedChapters(bookId, book.position)
        val titles = runCatching { graph.library.chapterList(book) }.getOrDefault(emptyList()).associate { it.index to it.title }
        value = Shelf(book, index, noted, titles)
    }
    // The open folders, outermost first. Saved, so rotating or coming back keeps the place.
    var path by rememberSaveable { mutableStateOf(listOf<String>()) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val states = rememberSaveableStateHolder()

    fun open(key: String) {
        searching = false
        path = path + key
    }

    fun up() {
        when {
            searching -> searching = false
            path.isNotEmpty() -> path = path.dropLast(1)
            else -> onBack()
        }
    }
    BackHandler(enabled = searching || path.isNotEmpty()) { up() }

    val data = shelf
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (searching) {
                        val focus = remember { FocusRequester() }
                        TextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("Search this Codex") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            colors =
                                TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                ),
                            modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        )
                        LaunchedEffect(Unit) { focus.requestFocus() }
                    } else {
                        val title = data?.let { titleOf(path.lastOrNull(), it) } ?: "Codex"
                        Column {
                            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (path.isEmpty() && data != null) {
                                Text(
                                    data.book.title,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                },
                navigationIcon = { IconButton(onClick = ::up) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (searching) {
                        IconButton(onClick = {
                            query = ""
                            searching = false
                        }) { Icon(Icons.Default.Close, "Close search") }
                    } else if (data != null && !data.isEmpty) {
                        IconButton(onClick = { searching = true }) { Icon(Icons.Default.Search, "Search") }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize()) {
            if (data == null) return@Column
            if (searching) {
                SearchResults(data, query) { open("entry:$it") }
                return@Column
            }
            if (path.isNotEmpty()) Breadcrumbs(data, path) { depth -> path = path.take(depth) }
            AnimatedContent(
                targetState = path,
                transitionSpec = {
                    val deeper = targetState.size >= initialState.size
                    val dir = if (deeper) 1 else -1
                    (slideInHorizontally(tween(260)) { dir * it / 8 } + fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(tween(260)) { -dir * it / 8 } + fadeOut(tween(160)))
                },
                contentKey = { it.joinToString("/") },
                label = "codex-folder",
            ) { at ->
                states.SaveableStateProvider(at.joinToString("/")) {
                    val bottom = PaddingValues(bottom = padding.calculateBottomPadding() + 24.dp)
                    when (val key = at.lastOrNull()) {
                        null -> Front(data, bottom, ::open)
                        else -> Page(graph, data, key, bottom, ::open)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- data

/** Everything the browser needs for one book, built once per visit. */
private class Shelf(
    val book: Book,
    val index: CodexIndex,
    val noted: List<Int>,
    val chapterTitles: Map<Int, String>,
) {
    val at: Position get() = index.at
    val world: List<WorldNode> = index.allWorld()
    val nodes: Map<String, WorldNode> = world.associateBy { it.entry.id }
    val all: List<EntrySummary> =
        (
            index.characters + world.map { it.entry } + index.powerSystems.flatMap { it.stages } + index.techniques + index.items +
                index.concepts
        ).distinctBy { it.id }
    val byId: Map<String, EntrySummary> = all.associateBy { it.id }
    val groups: List<EntrySummary> = world.map { it.entry }.filter { it.category == EntityCategory.GROUP }
    val places: List<EntrySummary> = world.map { it.entry }.filter { it.category == EntityCategory.PLACE }
    val inAGroup: Set<String> =
        index.members.values
            .flatten()
            .toSet()
    val isEmpty: Boolean get() = all.isEmpty() && noted.isEmpty()

    fun members(groupId: String): List<EntrySummary> = index.members[groupId].orEmpty().mapNotNull { byId[it] }

    fun chapterName(chapter: Int): String {
        val n = chapter - book.storyStart + 1
        val title = chapterTitles[chapter]
        return when {
            title == null -> "Chapter $n"
            title.contains(n.toString()) -> title
            n >= 1 -> "$n · $title"
            else -> title
        }
    }
}

internal fun CodexIndex.allWorld(): List<WorldNode> {
    fun walk(n: WorldNode): List<WorldNode> = listOf(n) + n.children.flatMap(::walk)
    return world.flatMap(::walk)
}

/** A folder or a file inside the folder being shown. */
private data class Shelved(
    val key: String,
    val title: String,
    val count: Int,
    val preview: String,
)

private enum class Category(
    val key: String,
    val title: String,
    val blurb: String,
) {
    CHARACTERS("cat:characters", "Characters", "People and who they stand with"),
    WORLD("cat:world", "World", "Places, and what lies inside them"),
    GROUPS("cat:groups", "Groups", "Sects, clans, kingdoms, schools"),
    POWERS("cat:powers", "Power systems", "Ranks and realms, in order"),
    TECHNIQUES("cat:techniques", "Techniques", "Skills, arts and spells"),
    ITEMS("cat:items", "Items", "Treasures, weapons, pills"),
    CONCEPTS("cat:concepts", "Concepts", "Ideas, laws, lore"),
    NOTES("cat:notes", "Notes", "What Codex wrote down, chapter by chapter"),
    ;

    val icon: ImageVector
        get() =
            when (this) {
                CHARACTERS -> Icons.Default.Person
                WORLD -> Icons.Default.Place
                GROUPS -> FolioIcons.Groups
                POWERS -> FolioIcons.Layers
                TECHNIQUES -> FolioIcons.Spark
                ITEMS -> FolioIcons.Gem
                CONCEPTS -> FolioIcons.Idea
                NOTES -> FolioIcons.Notes
            }

    fun entries(s: Shelf): List<EntrySummary> =
        when (this) {
            CHARACTERS -> s.index.characters
            WORLD -> s.places
            GROUPS -> s.groups
            POWERS -> s.index.powerSystems.flatMap { it.stages }
            TECHNIQUES -> s.index.techniques
            ITEMS -> s.index.items
            CONCEPTS -> s.index.concepts
            NOTES -> emptyList()
        }

    fun count(s: Shelf): Int = if (this == NOTES) s.noted.size else entries(s).size

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key }
    }
}

private fun titleOf(
    key: String?,
    s: Shelf,
): String =
    when {
        key == null -> "Codex"
        Category.of(key) != null -> Category.of(key)!!.title
        key.startsWith("node:") -> s.nodes[key.removePrefix("node:")]?.entry?.name ?: "Codex"
        key.startsWith("ps:") -> key.removePrefix("ps:")
        key.startsWith("type:") -> key.substringAfter(':').substringAfter(':').capitalized()
        key.startsWith("notes:") -> s.chapterName(key.removePrefix("notes:").toInt())
        key.startsWith("entry:") -> s.byId[key.removePrefix("entry:")]?.name ?: "Entry"
        else -> "Codex"
    }

private fun String.capitalized() = replaceFirstChar { it.titlecase(Locale.ROOT) }

private fun preview(list: List<EntrySummary>) = list.take(3).joinToString(", ") { it.name } + if (list.size > 3) ", …" else ""

/** Folder for a world node: its own entry first, then what is inside it, then who belongs to it. */
private fun nodeFolder(n: WorldNode): Shelved {
    fun size(x: WorldNode): Int = x.children.size + x.children.sumOf(::size)
    return Shelved("node:" + n.entry.id, n.entry.name, size(n), preview(n.children.map { it.entry }))
}

/** Splits world nodes into sub-folders (they hold something) and plain entries. */
private fun split(
    nodes: List<WorldNode>,
    s: Shelf,
): Pair<List<Shelved>, List<EntrySummary>> {
    val (folders, leaves) = nodes.partition { it.children.isNotEmpty() || s.members(it.entry.id).isNotEmpty() }
    return folders.map { n ->
        val people = s.members(n.entry.id)
        val inside = nodeFolder(n)
        inside.copy(count = inside.count + people.size, preview = preview(n.children.map { it.entry } + people))
    } to leaves.map { it.entry }
}

/** Groups a flat list by the kind the model gave each entry ("sword art", "pill"), when that says something. */
private fun byKind(
    cat: Category,
    list: List<EntrySummary>,
): Pair<List<Shelved>, List<EntrySummary>> {
    val kinds =
        list.groupBy {
            it.type
                ?.trim()
                ?.lowercase(Locale.ROOT)
                .orEmpty()
        }
    val shelves = kinds.filter { (k, v) -> k.isNotEmpty() && v.size >= 2 }
    if (shelves.size < 2 && list.size < 12) return emptyList<Shelved>() to list
    val folders =
        shelves
            .map { (k, v) ->
                Shelved("type:${cat.name}:$k", k.capitalized(), v.size, preview(v))
            }.sortedByDescending { it.count }
    val loose =
        list.filter {
            it.type
                ?.trim()
                ?.lowercase(Locale.ROOT)
                .orEmpty() !in shelves.keys
        }
    return folders to loose
}

// ---------------------------------------------------------------- front page

@Composable
private fun Front(
    s: Shelf,
    bottom: PaddingValues,
    open: (String) -> Unit,
) {
    if (s.isEmpty) {
        Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center) {
            Icon(FolioIcons.Codex, null, tint = MaterialTheme.colorScheme.primary)
            Text("Nothing here yet", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleLarge)
            Text(
                "Codex fills in as you read, a chapter or two ahead of you, and never shows what you haven't reached.",
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    val folders = remember(s) { Category.entries.filter { it.count(s) > 0 } }
    val recent = remember(s) { s.all.sortedByDescending { it.firstAppearance }.take(6) }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(160.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = bottom.calculateBottomPadding()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            val chapter = s.chapterName(s.at.chapter)
            Text(
                "As far as you've read: $chapter",
                Modifier.padding(start = 4.dp, bottom = 4.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(folders, key = { it.key }) { cat -> CategoryCard(cat, s) { open(cat.key) } }
        if (recent.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text("Met most recently", Modifier.padding(start = 4.dp, top = 12.dp), style = MaterialTheme.typography.titleSmall)
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        recent.forEach { EntryRow(it, s) { open("entry:" + it.id) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryCard(
    cat: Category,
    s: Shelf,
    onClick: () -> Unit,
) {
    val count = cat.count(s)
    val sample =
        if (cat == Category.NOTES) {
            "Through " + s.chapterName(s.noted.last())
        } else {
            preview(cat.entries(s))
        }
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().height(148.dp),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(40.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(cat.icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(count.toString(), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.weight(1f))
            Text(cat.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                sample.ifBlank { cat.blurb },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ---------------------------------------------------------------- folders and pages

@Composable
private fun Page(
    graph: AppGraph,
    s: Shelf,
    key: String,
    bottom: PaddingValues,
    open: (String) -> Unit,
) {
    when {
        key.startsWith("entry:") -> EntryPage(graph, s, key.removePrefix("entry:"), bottom, open)
        key.startsWith("notes:") -> NotesPage(graph, s, key.removePrefix("notes:").toInt(), bottom, open)
        else -> FolderPage(s, key, bottom, open)
    }
}

@Composable
private fun FolderPage(
    s: Shelf,
    key: String,
    bottom: PaddingValues,
    open: (String) -> Unit,
) {
    val content =
        remember(s, key) {
            var about: EntrySummary? = null
            var numbered = false
            val (folders, files) =
                when (val cat = Category.of(key)) {
                    Category.CHARACTERS -> {
                        val sects =
                            s.groups
                                .map { it to s.members(it.id) }
                                .filter { it.second.isNotEmpty() }
                                .sortedByDescending { it.second.size }
                                .map { (g, people) -> Shelved("node:" + g.id, g.name, people.size, preview(people)) }
                        sects to s.index.characters.filter { it.id !in s.inAGroup }
                    }

                    Category.WORLD -> {
                        split(s.index.world.filter { it.entry.category == EntityCategory.PLACE }, s)
                    }

                    Category.GROUPS -> {
                        split(s.groups.mapNotNull { s.nodes[it.id] }, s)
                    }

                    Category.POWERS -> {
                        s.index.powerSystems.map { Shelved("ps:" + it.name, it.name, it.stages.size, preview(it.stages)) } to emptyList()
                    }

                    Category.TECHNIQUES, Category.ITEMS, Category.CONCEPTS -> {
                        byKind(cat, cat.entries(s))
                    }

                    Category.NOTES -> {
                        s.noted.reversed().map { Shelved("notes:$it", s.chapterName(it), 0, "") } to emptyList()
                    }

                    null -> {
                        when {
                            key.startsWith("node:") -> {
                                val node = s.nodes[key.removePrefix("node:")]
                                about = node?.entry
                                val (f, leaves) = split(node?.children.orEmpty(), s)
                                f to (leaves + s.members(node?.entry?.id.orEmpty()))
                            }

                            key.startsWith("ps:") -> {
                                numbered = true
                                emptyList<Shelved>() to
                                    s.index.powerSystems
                                        .firstOrNull { it.name == key.removePrefix("ps:") }
                                        ?.stages
                                        .orEmpty()
                            }

                            key.startsWith("type:") -> {
                                val (catName, kind) = key.removePrefix("type:").split(':', limit = 2)
                                val cat = Category.valueOf(catName)
                                emptyList<Shelved>() to
                                    cat.entries(s).filter {
                                        it.type
                                            ?.trim()
                                            ?.lowercase(Locale.ROOT)
                                            .orEmpty() == kind
                                    }
                            }

                            else -> {
                                emptyList<Shelved>() to emptyList()
                            }
                        }
                    }
                }
            FolderContent(about, folders, files, numbered)
        }
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottom.calculateBottomPadding())) {
        content.about?.let { a ->
            item(key = "about") { AboutCard(a, s) { open("entry:" + a.id) } }
        }
        if (content.folders.isNotEmpty()) {
            item(key = "folders") {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    Column(Modifier.padding(vertical = 4.dp)) { content.folders.forEach { FolderRow(it) { open(it.key) } } }
                }
            }
        }
        if (content.files.isNotEmpty()) {
            if (content.folders.isNotEmpty()) {
                item(key = "loose") {
                    Text(
                        if (key == Category.CHARACTERS.key) "Not in a group" else "Others",
                        Modifier.padding(start = 4.dp, top = 20.dp, bottom = 4.dp),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
            }
            item(key = "files") {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        content.files.forEachIndexed { i, e ->
                            EntryRow(e, s, number = if (content.numbered) i + 1 else null) { open("entry:" + e.id) }
                        }
                    }
                }
            }
        }
        if (content.about == null && content.folders.isEmpty() && content.files.isEmpty()) {
            item { Text("Empty for now.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

private class FolderContent(
    val about: EntrySummary?,
    val folders: List<Shelved>,
    val files: List<EntrySummary>,
    val numbered: Boolean,
)

@Composable
private fun FolderRow(
    f: Shelved,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(FolioIcons.Folder, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(f.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (f.preview.isNotBlank()) {
                Text(
                    f.preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (f.count > 0) {
            Text(
                f.count.toString(),
                Modifier.padding(start = 8.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun EntryRow(
    e: EntrySummary,
    s: Shelf,
    number: Int? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(36.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    number?.toString() ?: e.name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(e.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                e.subtitle() + " · first in " + s.chapterName(e.firstAppearance.chapter),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AboutCard(
    e: EntrySummary,
    s: Shelf,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("About ${e.name}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(
                    e.subtitle() + " · first in " + s.chapterName(e.firstAppearance.chapter),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@Composable
private fun Breadcrumbs(
    s: Shelf,
    path: List<String>,
    onJump: (Int) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val crumbs = listOf("Codex") + path.dropLast(1).map { titleOf(it, s) }
        crumbs.forEachIndexed { depth, name ->
            Text(
                name,
                Modifier.clickable { onJump(depth) }.padding(horizontal = 4.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
            Text("›", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.outline)
        }
        Text(
            titleOf(path.last(), s),
            Modifier.padding(horizontal = 4.dp),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------- entry and notes

private data class Loaded(
    val entry: CodexEntry,
    val description: Description?,
    val loading: Boolean,
)

@Composable
private fun EntryPage(
    graph: AppGraph,
    s: Shelf,
    id: String,
    bottom: PaddingValues,
    open: (String) -> Unit,
) {
    val loaded by produceState<Loaded?>(null, id) {
        val entry = graph.codex.codex().entry(s.book.id, id, s.at) ?: return@produceState
        value = Loaded(entry, graph.codex.quickDescription(s.book.id, id, s.at), graph.codex.hasModel)
        val full = graph.codex.fullDescription(s.book.id, id, s.at)
        value = value?.copy(description = full, loading = false)
    }
    val l = loaded ?: return
    Box(Modifier.padding(bottom = bottom.calculateBottomPadding())) {
        EntryContent(l.entry, l.description, l.loading, onOpen = { open("entry:$it") }, where = { s.chapterName(it.chapter) })
    }
}

@Composable
private fun NotesPage(
    graph: AppGraph,
    s: Shelf,
    chapter: Int,
    bottom: PaddingValues,
    open: (String) -> Unit,
) {
    val notes by produceState<List<CodexNote>?>(null, chapter) { value = graph.codex.codex().notes(s.book.id, chapter, s.at) }
    val list = notes ?: return
    LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = bottom.calculateBottomPadding())) {
        item {
            Text(
                "Exactly what Codex noted while reading this chapter. ¶ is the paragraph each note came from.",
                Modifier.padding(bottom = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (list.isEmpty()) {
            item { Text("Nothing worth noting in this chapter.", style = MaterialTheme.typography.bodyMedium) }
        }
        items(list.size) { i ->
            val n = list[i]
            val newParagraph = i == 0 || list[i - 1].position.paragraph != n.position.paragraph
            Row(Modifier.fillMaxWidth().clickable { open("entry:" + n.entry.id) }.padding(vertical = 6.dp)) {
                Text(
                    if (newParagraph) "¶ ${n.position.paragraph + 1}" else "",
                    Modifier.width(52.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.outline,
                )
                Column(Modifier.weight(1f)) {
                    Text(n.entry.name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text(n.text, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun SearchResults(
    s: Shelf,
    query: String,
    open: (String) -> Unit,
) {
    val key = Names.key(query)
    val hits =
        remember(s, key) {
            if (key.isEmpty()) {
                emptyList()
            } else {
                s.all
                    .filter { Names.key(it.name).contains(key) }
                    .sortedBy { if (Names.key(it.name).startsWith(key)) 0 else 1 }
            }
        }
    LazyColumn(contentPadding = PaddingValues(16.dp)) {
        if (key.isNotEmpty() && hits.isEmpty()) {
            item {
                Text(
                    "Nothing by that name yet. Codex only knows what you've read so far.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(hits, key = { it.id }) { EntryRow(it, s) { open(it.id) } }
    }
}
