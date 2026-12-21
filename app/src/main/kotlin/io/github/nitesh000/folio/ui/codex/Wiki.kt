package io.github.nitesh000.folio.ui.codex

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import io.github.nitesh000.codex.model.EntityCategory
import io.github.nitesh000.codex.query.CodexEntry
import io.github.nitesh000.codex.query.Description
import io.github.nitesh000.codex.query.DescriptionSource
import io.github.nitesh000.codex.query.EntryLink
import io.github.nitesh000.folio.ui.theme.LocalCodexParagraphs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

// ---------------------------------------------------------------- portraits

/** Each kind of entry has its own expressive shape, so a list reads at a glance: people are cookies, places arches. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun EntityCategory?.portraitShape(): RoundedPolygon =
    when (this) {
        EntityCategory.CHARACTER -> MaterialShapes.Cookie9Sided
        EntityCategory.PLACE -> MaterialShapes.Arch
        EntityCategory.GROUP -> MaterialShapes.Clover4Leaf
        EntityCategory.POWER_STAGE -> MaterialShapes.Pentagon
        EntityCategory.TECHNIQUE -> MaterialShapes.SoftBurst
        EntityCategory.ITEM -> MaterialShapes.Gem
        EntityCategory.CONCEPT -> MaterialShapes.Flower
        null -> MaterialShapes.Circle
    }

/** A colour per name, the same every time, in tones that sit with the theme's light or dark surface. */
@Composable
internal fun portraitColors(name: String): Pair<Color, Color> {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val hue = (name.hashCode().absoluteValue % 360).toFloat()
    val container = Color.hsl(hue, if (dark) 0.32f else 0.55f, if (dark) 0.30f else 0.86f)
    val content = Color.hsl(hue, if (dark) 0.50f else 0.60f, if (dark) 0.88f else 0.22f)
    return container to content
}

internal fun monogram(name: String): String {
    val all = name.split(' ', '-').filter { w -> w.firstOrNull()?.isLetterOrDigit() == true }
    // "the captain" is C, not TC.
    val words = all.dropWhile { it.lowercase() in setOf("the", "a", "an") }.ifEmpty { all }
    return when {
        words.isEmpty() -> "?"
        words.size == 1 -> words[0].take(1).uppercase()
        else -> (words[0].take(1) + words[1].take(1)).uppercase()
    }
}

/** Shared-element scopes for portraits moving from a list into an entry's header; absent outside the browser. */
@OptIn(ExperimentalSharedTransitionApi::class)
internal class WikiMotion(
    val shared: SharedTransitionScope,
    val visibility: AnimatedVisibilityScope,
)

internal val LocalWikiMotion = compositionLocalOf<WikiMotion?> { null }

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun Portrait(
    id: String,
    name: String,
    category: EntityCategory?,
    size: Dp,
    modifier: Modifier = Modifier,
    shared: Boolean = true,
) {
    val (container, content) = portraitColors(name)
    val shape = category.portraitShape().toShape()
    val motion = LocalWikiMotion.current
    val move =
        if (shared && motion != null) {
            with(motion.shared) {
                Modifier.sharedElement(rememberSharedContentState("portrait:$id"), motion.visibility)
            }
        } else {
            Modifier
        }
    // The letters follow the box's actual size, not the size asked for: while a portrait flies between a list
    // and an entry its bounds animate, and fixed-size letters would jump from big to small at one end.
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier
            .then(move)
            .size(size)
            .clip(shape)
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        val letters = monogram(name)
        val base =
            when {
                size >= 72.dp -> MaterialTheme.typography.headlineMedium
                size >= 44.dp -> MaterialTheme.typography.titleMedium
                else -> MaterialTheme.typography.labelLarge
            }
        val side = minOf(maxWidth, maxHeight)
        val em = with(androidx.compose.ui.platform.LocalDensity.current) { (side * if (letters.length > 1) 0.38f else 0.46f).toSp() }
        Text(
            letters,
            style = base.copy(fontSize = em, lineHeight = em),
            fontWeight = FontWeight.Bold,
            color = content,
            maxLines = 1,
            softWrap = false,
        )
    }
}

// ---------------------------------------------------------------- motion

/** Rises and fades in once, a beat after the item before it; not again on coming back. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun Modifier.reveal(order: Int): Modifier {
    var played by rememberSaveable { mutableStateOf(false) }
    if (played) return this
    val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val rise = remember { Animatable(1f) }
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(STAGGER_MS * order.coerceAtMost(MAX_STAGGER))
        launch { alpha.animateTo(1f, effects) }
        rise.animateTo(0f, spatial)
        played = true
    }
    return graphicsLayer {
        this.alpha = alpha.value
        translationY = rise.value * 24.dp.toPx()
    }
}

private const val STAGGER_MS = 45L
private const val MAX_STAGGER = 8

// ---------------------------------------------------------------- the article

/**
 * A Codex entry as a wiki article: a header with a portrait, an infobox, contents, an overview with its people and
 * places linked, then sections (appearance, abilities, relationships, members, history) and "See also".
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WikiArticle(
    entry: CodexEntry,
    description: Description?,
    loadingFull: Boolean,
    onOpen: (String) -> Unit,
    chapterName: (Int) -> String,
    names: Map<String, String> = emptyMap(),
    page: WikiPage = remember(entry) { WikiLayout.of(entry, chapterName) },
    bottom: Dp = 32.dp,
    /** Drawn right after the overview: the whole ladder for a power stage, say, with this one marked. */
    extra: (@Composable () -> Unit)? = null,
    /** "Improve this entry", when a model can read it again; or the correction in progress. */
    improve: ImproveUi? = null,
) {
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val linkNames =
        remember(entry, names) {
            names +
                (
                    entry.links + entry.backlinks + entry.placePath +
                        listOfNotNull(
                            entry.rank,
                        )
                ).filter { it.entityId.isNotEmpty() }.associate {
                    it.name to it.entityId
                }
        }
    // Long sections show a preview until opened; which are open is kept per entry.
    var opened by rememberSaveable(entry.summary.id) { mutableStateOf(listOf<String>()) }
    val shown = page.sections.map { if (it.title in opened || !it.collapsible) it.items else it.preview }
    // Item indices, for the contents chips: header, infobox, contents, overview, then a heading per section, its
    // items and, for a long one, its "Show all" row.
    val headingAt =
        run {
            var i = FIRST_SECTION + if (extra != null) 1 else 0
            page.sections.mapIndexed { si, s -> i.also { i += 1 + shown[si].size + if (s.collapsible) 1 else 0 } } + listOf(i)
        }
    val (tint, _) = portraitColors(entry.summary.name)
    LazyColumn(Modifier.fillMaxWidth(), state = list, contentPadding = PaddingValues(bottom = bottom)) {
        item(key = "hero") { Hero(entry, tint, chapterName, Modifier.reveal(0)) }
        item(key = "infobox") { Infobox(entry, page.infobox, tint, onOpen, Modifier.reveal(1)) }
        item(key = "contents") {
            val titles =
                listOf("Overview") + page.sections.map { it.title } + listOfNotNull("See also".takeIf { page.seeAlso.isNotEmpty() })
            if (titles.size > 2) {
                LazyRow(
                    Modifier.reveal(2),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(titles.size) { i ->
                        SuggestionChip(
                            onClick = { scope.launch { list.animateScrollToItem(if (i == 0) OVERVIEW else headingAt[i - 1]) } },
                            label = { Text(titles[i]) },
                        )
                    }
                }
            }
        }
        item(key = "overview") {
            Column(Modifier.padding(horizontal = 20.dp).reveal(3)) {
                Heading("Overview")
                val text = description?.text.orEmpty()
                text.split("\n\n").filter { it.isNotBlank() }.forEach { para ->
                    Text(
                        linked(para.trim(), linkNames, entry.summary.id, onOpen),
                        Modifier.padding(bottom = 10.dp),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                if (loadingFull) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LoadingIndicator(Modifier.size(28.dp))
                        Text(
                            "Writing a fuller account…",
                            Modifier.padding(start = 8.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else if (description?.source == DescriptionSource.TEMPLATE) {
                    Text(
                        "Summary from tagged facts",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
                if (improve != null) ImproveRow(improve)
            }
        }
        if (extra != null) item(key = "extra") { Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { extra() } }
        page.sections.forEachIndexed { si, section ->
            item(key = "h:${section.title}") {
                Box(Modifier.padding(horizontal = 20.dp).reveal(4 + si)) { Heading(section.title) }
            }
            val items = shown[si]
            items.forEachIndexed { i, item ->
                item(key = "s:${section.title}:$i") {
                    when (item) {
                        is WikiItem.Line -> {
                            if (section.timeline) {
                                val prev = items.getOrNull(i - 1) as? WikiItem.Line
                                TimelineLine(
                                    item,
                                    chapterName,
                                    newChapter = prev?.position?.chapter != item.position.chapter,
                                    last = i == items.lastIndex,
                                    tint = tint,
                                    text = linked(item.text, linkNames, entry.summary.id, onOpen),
                                )
                            } else {
                                FactLine(item, chapterName, linked(item.text, linkNames, entry.summary.id, onOpen))
                            }
                        }

                        is WikiItem.Linked -> {
                            RelationRow(item) { onOpen(item.entityId) }
                        }
                    }
                }
            }
            if (section.collapsible) {
                item(key = "more:${section.title}") {
                    val open = section.title in opened
                    ShowAll(open, section.items.size, section.timeline) {
                        opened = if (open) opened - section.title else opened + section.title
                        // Closing a long list: back to its heading rather than wherever the list ended.
                        if (open) scope.launch { list.scrollToItem(headingAt[si]) }
                    }
                }
            }
        }
        if (page.seeAlso.isNotEmpty()) {
            item(key = "see-also") {
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Heading("See also")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        page.seeAlso.forEach { link -> SeeAlsoChip(link, onOpen) }
                    }
                }
            }
        }
        item(key = "footer") {
            Text(
                "Spoiler-free: only what you've read, up to " + chapterName(entry.at.chapter) + ".",
                Modifier.padding(horizontal = 20.dp, vertical = 20.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

/** "Show all 214" under a section's preview, or "Show fewer" once it's open. */
@Composable
private fun ShowAll(
    open: Boolean,
    total: Int,
    timeline: Boolean,
    onClick: () -> Unit,
) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        TextButton(onClick = onClick) {
            Text(
                when {
                    open -> "Show fewer"
                    timeline -> "Show all $total events"
                    else -> "Show all $total"
                },
            )
        }
    }
}

private const val OVERVIEW = 3
private const val FIRST_SECTION = 4

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Hero(
    entry: CodexEntry,
    tint: Color,
    chapterName: (Int) -> String,
    modifier: Modifier = Modifier,
) {
    val surface = MaterialTheme.colorScheme.surface
    Box(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.85f), tint.copy(alpha = 0.35f), surface))),
    ) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Portrait(entry.summary.id, entry.summary.name, entry.summary.category, 88.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        entry.summary.name,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        entry.summary.subtitle(),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("First seen · " + chapterName(entry.summary.firstAppearance.chapter))
                Pill("Up to " + chapterName(entry.at.chapter), strong = true)
            }
        }
    }
}

@Composable
private fun Pill(
    text: String,
    strong: Boolean = false,
) {
    Surface(
        shape = CircleShape,
        color =
            if (strong) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHighest.copy(
                    alpha = 0.8f,
                )
            },
        modifier = Modifier.padding(bottom = 6.dp),
    ) {
        Text(
            text,
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            color = if (strong) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Infobox(
    entry: CodexEntry,
    rows: List<InfoRow>,
    tint: Color,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Column {
            Box(Modifier.fillMaxWidth().background(tint.copy(alpha = 0.55f)).padding(horizontal = 16.dp, vertical = 10.dp)) {
                Text(entry.summary.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            rows.forEachIndexed { i, row ->
                if (i >
                    0
                ) {
                    HorizontalDivider(
                        Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    )
                }
                Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(
                        row.label,
                        Modifier.width(112.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        row.values.forEachIndexed { vi, v ->
                            val sep = if (vi < row.values.lastIndex) "," else ""
                            if (v.entityId != null) {
                                Text(
                                    v.text + sep,
                                    Modifier.clickable { onOpen(v.entityId) },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Medium,
                                )
                            } else {
                                Text(v.text + sep, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(title: String) {
    Column(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 4.dp, height = 22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
            Spacer(Modifier.width(10.dp))
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        }
        HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun linked(
    text: String,
    names: Map<String, String>,
    selfId: String,
    onOpen: (String) -> Unit,
): AnnotatedString {
    val style = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium))
    return remember(text, names, style) {
        buildAnnotatedString {
            for ((run, id) in WikiLayout.linkify(text, names, selfId)) {
                if (id == null) {
                    append(run)
                } else {
                    withLink(LinkAnnotation.Clickable(id, style) { onOpen(id) }) { append(run) }
                }
            }
        }
    }
}

@Composable
private fun FactLine(
    item: WikiItem.Line,
    chapterName: (Int) -> String,
    text: AnnotatedString,
) {
    Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
        Box(
            Modifier
                .padding(top = 9.dp, end = 10.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
        )
        Column(Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodyMedium)
            Cite(item, chapterName)
        }
    }
}

@Composable
private fun Cite(
    item: WikiItem.Line,
    chapterName: (Int) -> String,
) {
    if (!LocalCodexParagraphs.current) return
    Text(
        chapterName(item.position.chapter) + " · ¶ " + (item.position.paragraph + 1),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.outline,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun TimelineLine(
    item: WikiItem.Line,
    chapterName: (Int) -> String,
    newChapter: Boolean,
    last: Boolean,
    tint: Color,
    text: AnnotatedString,
) {
    val rail = MaterialTheme.colorScheme.outlineVariant
    val dot = MaterialTheme.colorScheme.primary
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp).height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
        Canvas(Modifier.width(20.dp).fillMaxHeight()) {
            val x = size.width / 2
            drawLine(rail, Offset(x, 0f), Offset(x, if (last) 18.dp.toPx() else size.height), strokeWidth = 2.dp.toPx())
            if (newChapter) {
                drawCircle(tint, radius = 7.dp.toPx(), center = Offset(x, 18.dp.toPx()))
                drawCircle(dot, radius = 4.dp.toPx(), center = Offset(x, 18.dp.toPx()))
            } else {
                drawCircle(rail, radius = 3.dp.toPx(), center = Offset(x, 18.dp.toPx()))
            }
        }
        Column(Modifier.weight(1f).padding(start = 10.dp, top = if (newChapter) 8.dp else 8.dp, bottom = 8.dp)) {
            if (newChapter) {
                Text(
                    chapterName(item.position.chapter),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (item.earlier) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                fontStyle = if (item.earlier) FontStyle.Italic else FontStyle.Normal,
            )
            if (item.earlier) {
                Text("Since changed", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
            }
        }
    }
}

@Composable
private fun RelationRow(
    item: WikiItem.Linked,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 3.dp),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Portrait(item.entityId, item.name, item.category, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    item.caption,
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
private fun SeeAlsoChip(
    link: EntryLink,
    onOpen: (String) -> Unit,
) {
    AssistChip(
        onClick = { onOpen(link.entityId) },
        label = { Text(link.name, maxLines = 1) },
        leadingIcon = { Portrait(link.entityId, link.name, null, AssistChipDefaults.IconSize + 4.dp, shared = false) },
    )
}

/** Wraps [content] so portraits inside can move between pages; used by the browser around its page transitions. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun ProvideWikiMotion(
    shared: SharedTransitionScope,
    visibility: AnimatedVisibilityScope,
    content: @Composable () -> Unit,
) {
    val motion = remember(shared, visibility) { WikiMotion(shared, visibility) }
    CompositionLocalProvider(LocalWikiMotion provides motion, content = content)
}
