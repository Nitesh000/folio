package io.github.nitesh000.folio.ui.codex

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nitesh000.codex.model.EntityCategory
import io.github.nitesh000.codex.query.EntrySummary
import io.github.nitesh000.codex.query.WorldNode

/*
 * Places and groups one level at a time. A deep world (realm › continent › kingdom › city › sect › hall) doesn't
 * fit a phone as one indented tree, so each page shows only what lies directly inside, as cards with a peek at
 * what's inside them; tapping a card goes in, the breadcrumbs and Back come out. "Whole map" still draws the
 * full tree for an overview.
 */

/** Explore one level, or see the whole map at once. */
@Composable
internal fun MapModeSwitch(
    whole: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
        listOf(false to "Explore", true to "Whole map").forEachIndexed { i, (w, label) ->
            SegmentedButton(
                selected = whole == w,
                onClick = { onChange(w) },
                shape = SegmentedButtonDefaults.itemShape(i, 2),
                label = { Text(label) },
            )
        }
    }
}

/** What lies at this level: "4 places · 2 groups", or "3 groups". */
internal fun levelHeading(nodes: List<WorldNode>): String {
    val places = nodes.count { it.entry.category != EntityCategory.GROUP }
    val groups = nodes.size - places
    return listOfNotNull(
        places.takeIf { it > 0 }?.let { if (it == 1) "1 place" else "$it places" },
        groups.takeIf { it > 0 }?.let { if (it == 1) "1 group" else "$it groups" },
    ).joinToString(" · ")
}

/**
 * One place or group at the current level: its portrait, name, kind and how much lies inside, then the names
 * of what's directly inside it. Tapping goes inside (or opens the entry when nothing is); the info button
 * always opens the entry.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlaceCard(
    node: WorldNode,
    members: (String) -> List<EntrySummary>,
    onDrill: () -> Unit,
    onOpenEntry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val people = members(node.entry.id)
    val inside = node.children.map { it.entry } + people
    val deep = Hierarchy.inside(node, members)
    Surface(
        onClick = if (inside.isEmpty()) onOpenEntry else onDrill,
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Portrait(node.entry.id, node.entry.name, node.entry.category, 44.dp, shared = false)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(
                        node.entry.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        listOfNotNull(node.entry.subtitle(), insideLine(node.children.size, people.size, deep)).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (inside.isNotEmpty()) {
                    IconButton(onClick = onOpenEntry) {
                        Icon(Icons.Default.Info, "About ${node.entry.name}", tint = scheme.onSurfaceVariant)
                    }
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        null,
                        Modifier.padding(end = 6.dp),
                        tint = scheme.primary,
                    )
                } else {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        null,
                        Modifier.padding(end = 10.dp),
                        tint = scheme.onSurfaceVariant,
                    )
                }
            }
            if (inside.isNotEmpty()) {
                FlowRow(
                    Modifier.padding(start = 56.dp, top = 8.dp, end = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    inside.take(PEEK).forEach { MiniChip(it) }
                    if (inside.size > PEEK) {
                        Text(
                            "+${inside.size - PEEK} more",
                            Modifier.align(Alignment.CenterVertically).padding(start = 2.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.primary,
                        )
                    }
                }
            }
        }
    }
}

private const val PEEK = 4

private fun insideLine(
    children: Int,
    people: Int,
    total: Int,
): String? {
    val parts =
        listOfNotNull(
            children.takeIf { it > 0 }?.let { "$it inside" },
            people.takeIf { it > 0 }?.let { if (it == 1) "1 member" else "$it members" },
        )
    if (parts.isEmpty()) return null
    val deeper = total - children - people
    return parts.joinToString(", ") + if (deeper > 0) " ($deeper more deeper)" else ""
}

@Composable
private fun MiniChip(e: EntrySummary) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Row(Modifier.padding(start = 2.dp, end = 10.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Portrait(e.id, e.name, e.category, 20.dp, shared = false)
            Text(
                e.name,
                Modifier.padding(start = 5.dp),
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The members of the group being shown, as chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PeopleHere(
    people: List<EntrySummary>,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Text(
            if (people.size == 1) "1 member" else "${people.size} members",
            Modifier.padding(start = 4.dp, bottom = 8.dp),
            style = MaterialTheme.typography.titleSmall,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            people.forEach { p ->
                Surface(onClick = { onOpen(p.id) }, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(
                        Modifier.padding(start = 3.dp, end = 14.dp, top = 3.dp, bottom = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Portrait(p.id, p.name, p.category, 30.dp, Modifier.size(30.dp), shared = false)
                        Text(p.name, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
            }
        }
    }
}
