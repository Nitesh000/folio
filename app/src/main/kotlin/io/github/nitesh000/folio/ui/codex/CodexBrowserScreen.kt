package io.github.nitesh000.folio.ui.codex

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.nitesh000.codex.CodexIndex
import io.github.nitesh000.codex.CodexNote
import io.github.nitesh000.codex.model.EntityCategory
import io.github.nitesh000.codex.model.Fact
import io.github.nitesh000.codex.model.FactKind
import io.github.nitesh000.codex.model.Position
import io.github.nitesh000.codex.query.CodexEntry
import io.github.nitesh000.codex.query.Description
import io.github.nitesh000.codex.query.EntrySummary
import io.github.nitesh000.codex.query.PowerSystem
import io.github.nitesh000.codex.query.WorldNode
import io.github.nitesh000.codex.text.Names
import io.github.nitesh000.folio.AppGraph
import io.github.nitesh000.folio.codex.Improving
import io.github.nitesh000.folio.data.Book
import io.github.nitesh000.folio.ui.EmptyState
import io.github.nitesh000.folio.ui.FolioIcons
import io.github.nitesh000.folio.ui.SketchOpenBook
import io.github.nitesh000.folio.ui.library.Cover
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.Locale

/**
 * A book's Codex as a small library: category folders on the front page, sub-folders from the story's own
 * structure (sects and their members, places inside places, power systems and their ladders, kinds of
 * technique), the raw notes chapter by chapter, and entries as full pages. Search is a tool in the top bar.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CodexBrowserScreen(
    graph: AppGraph,
    bookId: String,
    onBack: () -> Unit,
) {
    // Built again whenever the reader moves on or Codex finishes another chapter, so an open Codex keeps up while
    // the book is read. Each build finishes before the next starts (from the latest state, at most once a second):
    // with Codex finishing chapters every second or two, starting over on each would never show a page at all.
    val paragraphs =
        graph.settings.app
            .collectAsState()
            .value.codexParagraphs
    var shelf by remember(bookId) { mutableStateOf<Shelf?>(null) }
    LaunchedEffect(bookId, paragraphs) {
        graph.library.books
            .map { list -> list.firstOrNull { it.id == bookId }?.let { Triple(it.position, it.codexDone, it.codexRead) } }
            .distinctUntilChanged()
            .conflate()
            .collect {
                loadShelf(graph, bookId, paragraphs)?.let { shelf = it }
                delay(1_000)
            }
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
            val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
            val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
            SharedTransitionLayout {
                val sharedScope = this
                AnimatedContent(
                    targetState = path,
                    transitionSpec = {
                        val deeper = targetState.size >= initialState.size
                        val dir = if (deeper) 1 else -1
                        (slideInHorizontally(spatial) { dir * it / 6 } + fadeIn(effects)) togetherWith
                            (slideOutHorizontally(spatial) { -dir * it / 10 } + fadeOut(effects))
                    },
                    contentKey = { it.joinToString("/") },
                    label = "codex-folder",
                ) { at ->
                    ProvideWikiMotion(sharedScope, this) {
                        states.SaveableStateProvider(at.joinToString("/")) {
                            val bottom = PaddingValues(bottom = padding.calculateBottomPadding() + 24.dp)
                            when (val key = at.lastOrNull()) {
                                null -> Front(data, bottom, { searching = true }, ::open)
                                else -> Page(graph, data, key, bottom, ::open)
                            }
                        }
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
    rankFacts: List<Fact> = emptyList(),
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

    /** Every name the reader has met, for linking them in an entry's prose. */
    val names: Map<String, String> by lazy { all.associate { it.name to it.id } }
    val groups: List<EntrySummary> = world.map { it.entry }.filter { it.category == EntityCategory.GROUP }
    val places: List<EntrySummary> = world.map { it.entry }.filter { it.category == EntityCategory.PLACE }
    val inAGroup: Set<String> =
        index.members.values
            .flatten()
            .toSet()
    val isEmpty: Boolean get() = all.isEmpty() && noted.isEmpty()

    fun members(groupId: String): List<EntrySummary> = index.members[groupId].orEmpty().mapNotNull { byId[it] }

    /** Who stands on each power stage now, as far as the reader knows. */
    val holders: Map<String, List<EntrySummary>> =
        Hierarchy.holders(rankFacts, index.characters.map { it.id }.toSet()).mapValues { (_, ids) -> ids.mapNotNull { byId[it] } }

    /** The book's own chapter title ("Chapter 639: …", "IV The Sea-chest"), or a number when it has none. */
    fun chapterName(chapter: Int): String = chapterTitles[chapter]?.takeIf { it.isNotBlank() } ?: "Chapter ${chapter - book.storyStart + 1}"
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

private fun preview(list: List<EntrySummary>) = list.take(3).joinToString(", ") { it.name } + if (list.size > 3) ", …" else ""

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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Front(
    s: Shelf,
    bottom: PaddingValues,
    onSearch: () -> Unit,
    open: (String) -> Unit,
) {
    if (s.isEmpty) {
        EmptyState(
            "Nothing here yet",
            "Codex fills in as you read, a chapter or two ahead of you, and never shows what you haven't reached.",
            art = { SketchOpenBook() },
        )
        return
    }
    val folders = remember(s) { Category.entries.filter { it.count(s) > 0 } }
    val featured =
        remember(s) {
            s.index.characters
                .sortedBy { it.firstAppearance }
                .take(FEATURED)
        }
    val recent = remember(s) { s.all.sortedByDescending { it.firstAppearance }.take(6) }
    LazyColumn(contentPadding = PaddingValues(bottom = bottom.calculateBottomPadding())) {
        item(key = "banner") { Banner(s, Modifier.reveal(0)) }
        item(key = "search") {
            Surface(
                onClick = onSearch,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .height(56.dp)
                        .reveal(1),
            ) {
                Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "Search the wiki",
                        Modifier.padding(start = 14.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (featured.size >= 2) {
            item(key = "featured-title") { HomeHeading("Characters", "See all") { open(Category.CHARACTERS.key) } }
            item(key = "featured") {
                // A plain row that snaps card by card. Not the Material carousel: it slides and masks its items while
                // drawing, so a portrait flying back from an entry landed where the card was laid out, then jumped
                // to where it was drawn.
                val state =
                    androidx.compose.foundation.lazy
                        .rememberLazyListState()
                androidx.compose.foundation.lazy.LazyRow(
                    state = state,
                    flingBehavior =
                        androidx.compose.foundation.gestures.snapping
                            .rememberSnapFlingBehavior(state),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    modifier = Modifier.fillMaxWidth().height(196.dp).reveal(2),
                ) {
                    items(featured.size, key = { featured[it].id }) { i ->
                        val e = featured[i]
                        FeaturedCard(e, s.chapterName(e.firstAppearance.chapter)) { open("entry:" + e.id) }
                    }
                }
            }
        }
        item(key = "browse-title") { HomeHeading("Browse") }
        items(folders.chunked(2), key = { row -> row.first().key }) { row ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).reveal(3 + folders.indexOf(row.first()) / 2),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                row.forEach { cat -> CategoryCard(cat, s, Modifier.weight(1f)) { open(cat.key) } }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (recent.isNotEmpty()) {
            item(key = "recent-title") { HomeHeading("Met most recently") }
            item(key = "recent") {
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        recent.forEach { EntryRow(it, s, shared = it !in featured) { open("entry:" + it.id) } }
                    }
                }
            }
        }
    }
}

private const val FEATURED = 10

/** The wiki's masthead: the book, how much the wiki knows, and how far it goes. */
@Composable
private fun Banner(
    s: Shelf,
    modifier: Modifier = Modifier,
) {
    val tint = MaterialTheme.colorScheme.primaryContainer
    Box(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(tint, tint.copy(alpha = 0.3f), MaterialTheme.colorScheme.surface))),
    ) {
        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(s.book, Modifier.width(76.dp), corner = 14.dp)
            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                Text(
                    "WIKI",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    s.book.title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${s.all.size} entries · spoiler-free up to ${s.chapterName(s.at.chapter)}",
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun HomeHeading(
    title: String,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

private val Category.art: BannerArt
    get() =
        when (this) {
            Category.CHARACTERS -> BannerArt.CHARACTERS
            Category.WORLD -> BannerArt.WORLD
            Category.GROUPS -> BannerArt.GROUPS
            Category.POWERS -> BannerArt.POWERS
            Category.TECHNIQUES -> BannerArt.TECHNIQUES
            Category.ITEMS -> BannerArt.ITEMS
            Category.CONCEPTS -> BannerArt.CONCEPTS
            Category.NOTES -> BannerArt.NOTES
        }

/** The banner over a folder: the category's art, with the folder's own name. */
private fun bannerFor(
    key: String,
    s: Shelf,
): Triple<BannerArt, String, String>? {
    Category.of(key)?.let { cat ->
        val n = cat.count(s)
        val what =
            if (cat == Category.NOTES) {
                "chapters noted"
            } else if (n == 1) {
                "entry"
            } else {
                "entries"
            }
        return Triple(cat.art, cat.title, "$n $what · ${cat.blurb}")
    }
    return when {
        key.startsWith("node:") -> {
            val node = s.nodes[key.removePrefix("node:")] ?: return null
            val art = if (node.entry.category == EntityCategory.GROUP) BannerArt.GROUPS else BannerArt.WORLD
            val people = s.members(node.entry.id).size
            val parts =
                listOfNotNull(
                    node.entry.subtitle(),
                    "${node.children.size} inside".takeIf { node.children.isNotEmpty() },
                    "$people members".takeIf {
                        people >
                            0
                    },
                )
            Triple(art, node.entry.name, parts.joinToString(" · "))
        }

        key.startsWith("ps:") -> {
            Triple(BannerArt.POWERS, key.removePrefix("ps:"), "From the lowest stage up")
        }

        key.startsWith("type:") -> {
            val cat = Category.valueOf(key.removePrefix("type:").substringBefore(':'))
            Triple(cat.art, titleOf(key, s), cat.title)
        }

        else -> {
            null
        }
    }
}

private val Category.kind: EntityCategory?
    get() =
        when (this) {
            Category.CHARACTERS -> EntityCategory.CHARACTER
            Category.WORLD -> EntityCategory.PLACE
            Category.GROUPS -> EntityCategory.GROUP
            Category.POWERS -> EntityCategory.POWER_STAGE
            Category.TECHNIQUES -> EntityCategory.TECHNIQUE
            Category.ITEMS -> EntityCategory.ITEM
            Category.CONCEPTS -> EntityCategory.CONCEPT
            Category.NOTES -> null
        }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CategoryCard(
    cat: Category,
    s: Shelf,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val count = cat.count(s)
    val faces = if (cat == Category.NOTES) emptyList() else cat.entries(s).take(3)
    val (container, content) = portraitColors(cat.title + "·")
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        color = container,
        // One clear label for the whole card ("World, 11 entries"), rather than its texts run together.
        modifier =
            modifier.height(140.dp).semantics(mergeDescendants = true) {
                contentDescription =
                    "${cat.title}, $count ${if (cat == Category.NOTES) {
                        "chapters"
                    } else if (count == 1) {
                        "entry"
                    } else {
                        "entries"
                    }}"
            },
    ) {
        CodexArt(
            cat.art,
            content.copy(alpha = 0.3f),
            MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
            // Kept to the lower right, clear of the title and the faces.
            Modifier.fillMaxSize().padding(start = 64.dp, top = 60.dp, bottom = 4.dp),
        )
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(42.dp).clip(cat.kind.portraitShape().toShape()).background(content.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(cat.icon, null, Modifier.size(22.dp), tint = content)
                }
                Spacer(Modifier.weight(1f))
                Text(count.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = content)
            }
            Spacer(Modifier.weight(1f))
            Text(cat.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = content)
            if (faces.isNotEmpty()) {
                Row(Modifier.padding(top = 6.dp)) {
                    faces.forEachIndexed { i, e ->
                        Portrait(e.id, e.name, e.category, 24.dp, Modifier.padding(start = if (i == 0) 0.dp else 2.dp), shared = false)
                    }
                    if (count > faces.size) {
                        Text(
                            "+${count - faces.size}",
                            Modifier.padding(start = 6.dp).align(Alignment.CenterVertically),
                            style = MaterialTheme.typography.labelMedium,
                            color = content,
                        )
                    }
                }
            } else {
                Text(
                    if (cat == Category.NOTES) "Through " + s.chapterName(s.noted.last()) else cat.blurb,
                    style = MaterialTheme.typography.bodySmall,
                    color = content.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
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
            var ladders = emptyList<PowerSystem>()
            var tree = emptyList<Hierarchy.Row>()
            var level: List<WorldNode>? = null
            var people = emptyList<EntrySummary>()
            var places = true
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

                    // Hierarchies one level at a time, with the whole map a tap away.
                    Category.WORLD -> {
                        level = s.index.world.filter { it.entry.category == EntityCategory.PLACE }
                        tree = Hierarchy.rows(level, s::members)
                        emptyList<Shelved>() to emptyList()
                    }

                    Category.GROUPS -> {
                        places = false
                        level = Hierarchy.groupRoots(s.index.world)
                        tree = Hierarchy.rows(level, s::members)
                        emptyList<Shelved>() to emptyList()
                    }

                    Category.POWERS -> {
                        ladders = s.index.powerSystems
                        emptyList<Shelved>() to emptyList()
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
                                places = node?.entry?.category != EntityCategory.GROUP
                                // What's directly inside it; the whole map below it is a tap away.
                                tree = node?.let { Hierarchy.rows(listOf(it), s::members).drop(1) }.orEmpty()
                                level = node?.children.orEmpty()
                                people = node?.let { s.members(it.entry.id) }.orEmpty()
                                emptyList<Shelved>() to emptyList()
                            }

                            key.startsWith("ps:") -> {
                                numbered = true
                                val system = s.index.powerSystems.firstOrNull { it.name == key.removePrefix("ps:") }
                                ladders = listOfNotNull(system)
                                emptyList<Shelved>() to system?.stages.orEmpty()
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
            FolderContent(about, folders, files, numbered, ladders, tree, places, level, people)
        }
    val banner = remember(s, key) { bannerFor(key, s) }
    // A world one level deep has nothing more to show on a map, so the switch only appears when there's depth.
    val hasMap = content.level != null && Hierarchy.depth(content.tree) > 0
    var whole by rememberSaveable(key) { mutableStateOf(false) }
    LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottom.calculateBottomPadding())) {
        banner?.let { (art, title, line) ->
            item(key = "banner") { CategoryBanner(art, title, line, Modifier.padding(top = 4.dp, bottom = 4.dp).reveal(0)) }
        }
        content.about?.let { a ->
            item(key = "about") { AboutCard(a, s) { open("entry:" + a.id) } }
        }
        content.ladders.forEachIndexed { i, system ->
            item(key = "ladder:" + system.name) {
                PowerLadder(system, s.holders, { open("entry:$it") }, Modifier.padding(top = 8.dp).reveal(i + 1))
            }
        }
        if (hasMap) {
            item(key = "map-mode") { MapModeSwitch(whole, { whole = it }, Modifier.padding(top = 12.dp)) }
        }
        val level = content.level
        if (level != null && !whole) {
            if (level.isNotEmpty()) {
                item(key = "level-heading") {
                    Text(
                        levelHeading(level),
                        Modifier.padding(start = 4.dp, top = 16.dp, bottom = 8.dp),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(level.size, key = { "lv:" + level[it].entry.id }) { i ->
                val n = level[i]
                PlaceCard(
                    n,
                    s::members,
                    onDrill = { open("node:" + n.entry.id) },
                    onOpenEntry = { open("entry:" + n.entry.id) },
                    Modifier.padding(bottom = 8.dp).animateItem().reveal(i + 1),
                )
            }
            if (content.people.isNotEmpty()) {
                item(key = "people") { PeopleHere(content.people, { open("entry:$it") }, Modifier.padding(top = 12.dp)) }
            }
        }
        if (content.tree.isNotEmpty() && (level == null || whole)) {
            item(key = "tree-key") { TreeKey(content.treeOfPlaces, Modifier.padding(start = 6.dp, top = 12.dp, bottom = 6.dp)) }
            items(content.tree.size, key = { "t:$it:" + content.tree[it].entry.id }) { i ->
                val row = content.tree[i]
                val last = content.tree.lastIndex
                val corner = 16.dp
                val shape =
                    androidx.compose.foundation.shape.RoundedCornerShape(
                        topStart = if (i == 0) corner else 0.dp,
                        topEnd = if (i == 0) corner else 0.dp,
                        bottomStart = if (i == last) corner else 0.dp,
                        bottomEnd = if (i == last) corner else 0.dp,
                    )
                Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Box(Modifier.padding(top = if (i == 0) 6.dp else 0.dp, bottom = if (i == last) 6.dp else 0.dp)) {
                        TreeLine(row, { open("entry:$it") }, row.entry.treeSubtitle(row.member, row.inside))
                    }
                }
            }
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
            if (content.ladders.isNotEmpty()) {
                item(key = "detail") {
                    Text("Stages in detail", Modifier.padding(start = 4.dp, top = 20.dp), style = MaterialTheme.typography.titleSmall)
                }
            }
            item(key = "files-top") { Spacer(Modifier.height(8.dp)) }
            // One item per row, so a category with hundreds of entries only lays out what's on screen.
            items(content.files.size, key = { "f:" + content.files[it].id }) { i ->
                val e = content.files[i]
                val last = content.files.lastIndex
                val corner = 16.dp
                val shape =
                    androidx.compose.foundation.shape.RoundedCornerShape(
                        topStart = if (i == 0) corner else 0.dp,
                        topEnd = if (i == 0) corner else 0.dp,
                        bottomStart = if (i == last) corner else 0.dp,
                        bottomEnd = if (i == last) corner else 0.dp,
                    )
                Surface(shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Box(Modifier.padding(top = if (i == 0) 4.dp else 0.dp, bottom = if (i == last) 4.dp else 0.dp)) {
                        EntryRow(e, s, number = if (content.numbered) i + 1 else null) { open("entry:" + e.id) }
                    }
                }
            }
        }
        if (content.about == null && content.folders.isEmpty() && content.files.isEmpty() && content.ladders.isEmpty() &&
            content.tree.isEmpty()
        ) {
            item { EmptyState("Empty for now", "More appears here as you read on.", fill = false) }
        }
    }
}

private class FolderContent(
    val about: EntrySummary?,
    val folders: List<Shelved>,
    val files: List<EntrySummary>,
    val numbered: Boolean,
    /** Power systems drawn whole, as ladders. */
    val ladders: List<PowerSystem> = emptyList(),
    /** Places or groups drawn whole, as one open tree. */
    val tree: List<Hierarchy.Row> = emptyList(),
    val treeOfPlaces: Boolean = true,
    /** The places or groups directly at this level, shown as cards to go into; null on other pages. */
    val level: List<WorldNode>? = null,
    /** Members of the group being shown. */
    val people: List<EntrySummary> = emptyList(),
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
    shared: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(40.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        number.toString(),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        } else {
            Portrait(e.id, e.name, e.category, 40.dp, shared = shared)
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

/** Everything the Codex pages need for [bookId], up to where the reader is. */
private suspend fun loadShelf(
    graph: AppGraph,
    bookId: String,
    paragraphs: Boolean,
): Shelf? {
    val book = graph.library.book(bookId) ?: return null
    val codex = graph.codex.codex()
    val index = codex.index(bookId, book.position)
    // The chapter-by-chapter Notes (every note with its paragraph) only when asked for in Settings.
    val noted = if (paragraphs) codex.notedChapters(bookId, book.position) else emptyList()
    val titles = runCatching { graph.library.chapterList(book) }.getOrDefault(emptyList()).associate { it.index to it.title }
    val ranks =
        if (index.powerSystems.isEmpty()) {
            emptyList()
        } else {
            runCatching { graph.codex.store.factsOfKinds(bookId, setOf(FactKind.RANK), book.position) }.getOrDefault(emptyList())
        }
    return Shelf(book, index, noted, titles, ranks)
}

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
    val improving by graph.codex.improving.collectAsState()
    val improveState = improving[graph.codex.improveKey(s.book.id, id)]
    // A finished correction reloads the page (the old one stays on screen meanwhile).
    val corrected = (improveState as? Improving.Done)?.result
    var asking by rememberSaveable(id) { mutableStateOf(false) }
    // Reloaded as the book moves on, but only rebuilt when this entry itself changed, and each load finishes
    // (its description included) before the next.
    var loaded by remember(id) { mutableStateOf<Loaded?>(null) }
    val shelfNow by rememberUpdatedState(s)
    LaunchedEffect(id, corrected) {
        // After a correction the page is built afresh once, whatever it showed before.
        var fresh = corrected != null
        snapshotFlow { shelfNow.at to shelfNow.book.codexDone }
            .conflate()
            .collect { (at, _) ->
                val entry = graph.codex.codex().entry(shelfNow.book.id, id, at) ?: return@collect
                val shown = loaded
                if (!fresh && shown != null && !shown.loading && shown.entry == entry) return@collect
                loaded =
                    Loaded(
                        entry,
                        shown?.description?.takeIf { !fresh && shown.entry == entry }
                            ?: graph.codex.quickDescription(shelfNow.book.id, id, at),
                        graph.codex.hasModel,
                    )
                val full = graph.codex.fullDescription(shelfNow.book.id, id, at)
                loaded = loaded?.copy(description = full ?: loaded?.description, loading = false)
                fresh = false
            }
    }
    val l = loaded ?: return
    val page =
        remember(l.entry) {
            val members = s.members(id)
            val inside =
                s.nodes[id]
                    ?.children
                    ?.map { it.entry }
                    .orEmpty()
            WikiLayout.of(l.entry, s::chapterName, members, inside)
        }
    WikiArticle(
        l.entry,
        l.description,
        l.loading,
        onOpen = { open("entry:$it") },
        chapterName = s::chapterName,
        names = s.names,
        page = page,
        bottom = bottom.calculateBottomPadding(),
        extra = ladderFor(s, id)?.let { (system, stage) -> { PowerLadder(system, s.holders, { open("entry:$it") }, highlight = stage) } },
        improve =
            if (graph.codex.hasModel || improveState != null) {
                improveUi(improveState, l.entry.summary.name, { asking = true }, { graph.codex.dismissImprove(s.book.id, id) })
            } else {
                null
            },
    )
    if (asking) {
        ImproveSheet(
            name = l.entry.summary.name,
            upTo = s.chapterName(s.at.chapter),
            onPhone = !graph.codex.usingCloud,
            onDismiss = { asking = false },
        ) { request ->
            asking = false
            graph.codex.improve(s.book, id, s.at, request)
        }
    }
}

/** The power system to draw on [id]'s page, and the stage to mark: the stage itself, or the one a person holds. */
private fun ladderFor(
    s: Shelf,
    id: String,
): Pair<PowerSystem, String>? {
    val stage =
        s.holders.entries
            .firstOrNull { (_, people) -> people.any { it.id == id } }
            ?.key ?: id
    return s.index.powerSystems
        .firstOrNull { sys -> sys.stages.any { it.id == stage } }
        ?.let { it to stage }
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
            item { EmptyState("Nothing worth noting in this chapter", fill = false) }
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
    // Each name's search key once per shelf, not again for every entry on every keystroke.
    val keys = remember(s) { s.all.map { Names.key(it.name) to it } }
    val hits =
        remember(keys, key) {
            if (key.isEmpty()) {
                emptyList()
            } else {
                val (starts, within) = keys.filter { it.first.contains(key) }.partition { it.first.startsWith(key) }
                (starts + within).map { it.second }
            }
        }
    LazyColumn(contentPadding = PaddingValues(16.dp)) {
        if (key.isNotEmpty() && hits.isEmpty()) {
            item { EmptyState("Nothing by that name yet", "Codex only knows what you've read so far.", fill = false) }
        }
        items(hits, key = { it.id }) { EntryRow(it, s) { open(it.id) } }
    }
}

/** A featured character on the front page: portrait, name and where they first appear. */
@Composable
private fun FeaturedCard(
    e: EntrySummary,
    firstSeen: String,
    onOpen: () -> Unit,
) {
    val (container, content) = portraitColors(e.name)
    Box(
        Modifier
            .width(152.dp)
            .fillMaxHeight()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .background(Brush.verticalGradient(listOf(container.copy(alpha = 0.55f), container.copy(alpha = 0.2f))))
            .clickable(onClick = onOpen),
    ) {
        Portrait(e.id, e.name, e.category, 84.dp, Modifier.align(Alignment.Center).padding(bottom = 28.dp))
        Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
            Text(
                e.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = content,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                firstSeen,
                style = MaterialTheme.typography.labelSmall,
                color = content.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
