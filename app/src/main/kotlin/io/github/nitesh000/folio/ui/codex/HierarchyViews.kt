package io.github.nitesh000.folio.ui.codex

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nitesh000.codex.model.EntityCategory
import io.github.nitesh000.codex.query.EntrySummary
import io.github.nitesh000.codex.query.PowerSystem

/**
 * A whole power system at once, highest realm first. Every realm is a full-width card, so long names fit at
 * the top as well as the bottom. A realm with sub-stages (early, middle, late, peak; or layers 1 to 9) shows
 * them as a track with faces over the stages people hold, and opens to list each sub-stage with who stands
 * there. The realm holding [highlight] starts open and is outlined.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PowerLadder(
    system: PowerSystem,
    holders: Map<String, List<EntrySummary>>,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    highlight: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val realms = remember(system) { Hierarchy.realms(system.stages) }
    val n = realms.size
    val first =
        remember(realms, highlight) {
            realms.indexOfFirst { highlight != null && highlight in it.ids }.takeIf { it >= 0 }
                ?: realms.indexOfLast { r -> r.subs.isNotEmpty() && r.ids.any { holders[it].orEmpty().isNotEmpty() } }
        }
    var open by rememberSaveable(system.name) { mutableStateOf(if (first >= 0) listOf(first) else emptyList()) }
    Surface(shape = MaterialTheme.shapes.extraLarge, color = scheme.surfaceContainerLow, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 14.dp)) {
            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.Bottom) {
                Text(system.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    stageCount(n, system.stages.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
            Text(
                "Highest",
                Modifier.padding(start = 4.dp, top = 12.dp, bottom = 6.dp),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                letterSpacing = 1.5.sp,
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in n - 1 downTo 0) {
                    val realm = realms[i]
                    RealmCard(
                        realm = realm,
                        level = i + 1,
                        shade = if (n <= 1) 1f else i.toFloat() / (n - 1),
                        holders = holders,
                        expanded = i in open,
                        mine = highlight != null && highlight in realm.ids,
                        highlight = highlight,
                        onToggle = { open = if (i in open) open - i else open + i },
                        onOpen = onOpen,
                    )
                }
            }
            Text(
                "Lowest",
                Modifier.padding(start = 4.dp, top = 8.dp),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                letterSpacing = 1.5.sp,
            )
            if (system.stages.any { holders[it.id].orEmpty().isNotEmpty() }) {
                Text(
                    "Faces show who stands where, as far as you've read.",
                    Modifier.padding(start = 4.dp, top = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun stageCount(
    realms: Int,
    stages: Int,
): String {
    val r = if (realms == 1) "1 realm" else "$realms realms"
    return if (stages == realms) (if (stages == 1) "1 stage" else "$stages stages") else "$r · $stages stages"
}

@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RealmCard(
    realm: Hierarchy.Realm,
    level: Int,
    shade: Float,
    holders: Map<String, List<EntrySummary>>,
    expanded: Boolean,
    mine: Boolean,
    highlight: String?,
    onToggle: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val tone = lerp(scheme.primaryContainer, scheme.primary, 0.25f + 0.75f * shade)
    val onTone = if (shade > 0.4f) scheme.onPrimary else scheme.onPrimaryContainer
    val people = realm.ids.flatMap { holders[it].orEmpty() }.distinctBy { it.id }
    val nested = realm.subs.isNotEmpty()
    val shape = MaterialTheme.shapes.large
    val turn by animateFloatAsState(if (expanded) 180f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "chevron")
    Surface(
        shape = shape,
        color = if (mine) lerp(scheme.surfaceContainerHigh, scheme.tertiaryContainer, 0.35f) else scheme.surfaceContainerHigh,
        border = if (mine) BorderStroke(2.dp, scheme.tertiary) else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            // The realm's colour runs down its left edge: paler low, deeper high.
            Box(Modifier.width(6.dp).fillMaxHeight().background(tone))
            Column(Modifier.weight(1f).animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(onClickLabel = if (nested) (if (expanded) "Close" else "Open") else "Open entry") {
                            if (nested) onToggle() else realm.entry?.let { onOpen(it.id) }
                        }.padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = if (expanded) 4.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(32.dp).background(tone, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
                        Text("$level", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = onTone)
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(
                            realm.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            realmLine(realm.subs.size, people.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    if (nested) {
                        Icon(
                            Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            modifier = Modifier.padding(start = 4.dp).rotate(turn),
                            tint = scheme.onSurfaceVariant,
                        )
                    }
                }
                when {
                    nested && expanded -> {
                        SubStageList(realm, holders, highlight, onOpen)
                    }

                    nested -> {
                        StageTrack(realm, holders, tone)
                    }

                    people.isNotEmpty() -> {
                        FlowRow(
                            Modifier.padding(start = 56.dp, end = 12.dp, bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) { people.forEach { PersonChip(it, it.id == highlight || (mine && people.size == 1), onOpen) } }
                    }
                }
            }
        }
    }
}

private fun realmLine(
    subs: Int,
    people: Int,
): String {
    val who =
        when (people) {
            0 -> "no one yet"
            1 -> "1 person"
            else -> "$people people"
        }
    return if (subs == 0) who.replaceFirstChar { it.uppercase() } else "$subs stages · $who"
}

/** A closed realm: its sub-stages side by side, lowest on the left, with faces over the ones people hold. */
@Composable
private fun StageTrack(
    realm: Hierarchy.Realm,
    holders: Map<String, List<EntrySummary>>,
    tone: androidx.compose.ui.graphics.Color,
) {
    val scheme = MaterialTheme.colorScheme
    // "Layer 1" … "Layer 9" all share a word, so the track shows just the numbers.
    val word =
        realm.subs
            .map { it.label.substringBeforeLast(' ', "") }
            .distinct()
            .singleOrNull()
            ?.takeIf { it.isNotEmpty() }
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        realm.subs.forEach { sub ->
            val who = holders[sub.entry.id].orEmpty()
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.height(26.dp), contentAlignment = Alignment.BottomCenter) {
                    if (who.isNotEmpty()) Faces(who, scheme.onSurface, scheme.surfaceContainerHigh, size = 22.dp, max = 2)
                }
                Box(
                    Modifier
                        .padding(top = 3.dp)
                        .fillMaxWidth()
                        .height(7.dp)
                        .background(if (who.isNotEmpty()) tone else scheme.surfaceContainerHighest, RoundedCornerShape(4.dp)),
                )
                Text(
                    if (word != null) sub.label.substringAfterLast(' ') else sub.label,
                    Modifier.padding(top = 3.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** An open realm: each sub-stage on its own line, highest first, on a small tree, with who stands there. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubStageList(
    realm: Hierarchy.Realm,
    holders: Map<String, List<EntrySummary>>,
    highlight: String?,
    onOpen: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val line = scheme.outlineVariant
    val subs = realm.subs.asReversed()
    Column(Modifier.padding(start = 28.dp, end = 12.dp, bottom = 10.dp)) {
        subs.forEachIndexed { i, sub ->
            val who = holders[sub.entry.id].orEmpty()
            val last = i == subs.lastIndex
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 40.dp)
                    .drawBehind {
                        val x = 1.dp.toPx()
                        val w = 1.5.dp.toPx()
                        drawLine(line, Offset(x, 0f), Offset(x, if (last) size.height / 2 else size.height), w)
                        drawLine(line, Offset(x, size.height / 2), Offset(14.dp.toPx(), size.height / 2), w)
                    }.padding(start = 22.dp, top = 3.dp, bottom = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    sub.label,
                    Modifier
                        .width(84.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onOpen(sub.entry.id) }
                        .padding(vertical = 6.dp),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (who.isNotEmpty()) scheme.primary else scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (who.isEmpty()) {
                    Text("No one yet", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant.copy(alpha = 0.7f))
                } else {
                    FlowRow(
                        Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) { who.forEach { PersonChip(it, sub.entry.id == highlight, onOpen) } }
                }
            }
        }
        realm.entry?.let { base ->
            TextButton(onClick = { onOpen(base.id) }, Modifier.padding(start = 10.dp)) { Text("About ${realm.name}") }
        }
    }
}

@Composable
private fun PersonChip(
    person: EntrySummary,
    mine: Boolean,
    onOpen: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = { onOpen(person.id) },
        shape = CircleShape,
        color = scheme.surfaceContainerHighest,
        border = if (mine) BorderStroke(1.5.dp, scheme.tertiary) else null,
    ) {
        Row(Modifier.padding(start = 3.dp, end = 12.dp, top = 3.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Portrait(person.id, person.name, person.category, 24.dp, shared = false)
            Text(
                person.name,
                Modifier.padding(start = 6.dp),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Up to [max] overlapping portraits and a count for the rest. */
@Composable
private fun Faces(
    people: List<EntrySummary>,
    ink: androidx.compose.ui.graphics.Color,
    ring: androidx.compose.ui.graphics.Color,
    size: androidx.compose.ui.unit.Dp = 24.dp,
    max: Int = 3,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        people.take(max).forEachIndexed { i, p ->
            // A ring in the card's colour keeps overlapping faces apart.
            Box(
                Modifier.offset(x = (-6 * i).dp).size(size + 4.dp).background(ring, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Portrait(p.id, p.name, p.category, size, shared = false) }
        }
        if (people.size > max) {
            Text(
                "+${people.size - max}",
                Modifier.offset(x = (-6 * max + 2).dp),
                style = MaterialTheme.typography.labelSmall,
                color = ink,
            )
        }
    }
}

/**
 * One row of a tree drawn whole: connector lines for the levels above, the entry's portrait and name, and how
 * much sits inside it. Rows are separate list items, so a world of hundreds of places stays smooth.
 */
@Composable
internal fun TreeLine(
    row: Hierarchy.Row,
    onOpen: (String) -> Unit,
    subtitle: String,
) {
    val scheme = MaterialTheme.colorScheme
    val line = scheme.outlineVariant
    // One column per level, as wide as a portrait, so each line drops from the middle of its parent's portrait.
    val step = 30.dp
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            // The row's own height, so the line canvas can fill it top to bottom and lines join up row to row.
            .height(IntrinsicSize.Min)
            .clickable { onOpen(row.entry.id) }
            .padding(start = 12.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (row.depth > 0) {
            Canvas(Modifier.width(step * row.depth).fillMaxHeight()) {
                val w = step.toPx()
                val stroke = 2.dp.toPx()
                row.rails.forEachIndexed { k, on ->
                    if (on) drawLine(line, Offset(w * k + w / 2, 0f), Offset(w * k + w / 2, size.height), stroke)
                }
                val x = w * (row.depth - 1) + w / 2
                val mid = size.height / 2
                drawLine(line, Offset(x, 0f), Offset(x, if (row.last) mid else size.height), stroke)
                drawLine(line, Offset(x, mid), Offset(x + w / 2 + 2.dp.toPx(), mid), stroke, cap = StrokeCap.Round)
            }
        }
        val big = row.depth == 0
        Portrait(row.entry.id, row.entry.name, row.entry.category, if (big) 34.dp else step, shared = false)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(
                row.entry.name,
                style = if (big) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyLarge,
                fontWeight = if (big) FontWeight.SemiBold else null,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (row.inside > 0) {
            Box(
                Modifier.background(scheme.secondaryContainer, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text("${row.inside}", style = MaterialTheme.typography.labelMedium, color = scheme.onSecondaryContainer)
            }
        }
    }
}

/** A short line under a tree: what the lines mean. */
@Composable
internal fun TreeKey(
    places: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 14.dp, height = 2.dp).background(MaterialTheme.colorScheme.outlineVariant))
        Text(
            if (places) "inside the one above · the whole map, every level open" else "inside or belonging to the one above",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(1.dp))
    }
}

/** For a person filed under a group in the tree: "Member", or their type. */
internal fun EntrySummary.treeSubtitle(
    member: Boolean,
    inside: Int,
): String =
    when {
        member -> {
            listOfNotNull(type?.capitalized(), "member").joinToString(" · ")
        }

        category == EntityCategory.GROUP -> {
            listOfNotNull(
                type?.capitalized() ?: "Group",
                "$inside inside".takeIf {
                    inside > 0
                },
            ).joinToString(" · ")
        }

        else -> {
            listOfNotNull(type?.capitalized() ?: "Place", "$inside inside".takeIf { inside > 0 }).joinToString(" · ")
        }
    }
