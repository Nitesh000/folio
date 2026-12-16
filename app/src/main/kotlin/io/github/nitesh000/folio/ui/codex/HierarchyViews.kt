package io.github.nitesh000.folio.ui.codex

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nitesh000.codex.model.EntityCategory
import io.github.nitesh000.codex.query.EntrySummary
import io.github.nitesh000.codex.query.PowerSystem

/**
 * A whole power system at once, as a stepped pyramid: the lowest stage is the wide base, each stage above a
 * little narrower, the highest at the top. Each step shows its number, its name and who stands on it.
 */
@Composable
internal fun PowerLadder(
    system: PowerSystem,
    holders: Map<String, List<EntrySummary>>,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    highlight: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val n = system.stages.size
    Surface(shape = MaterialTheme.shapes.extraLarge, color = scheme.surfaceContainerLow, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(system.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    if (n == 1) "1 stage" else "$n stages",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                )
            }
            Text(
                "Highest",
                Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp, bottom = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
            // Top of the pyramid first: the highest stage.
            for (i in n - 1 downTo 0) {
                val stage = system.stages[i]
                val t = if (n <= 1) 1f else i.toFloat() / (n - 1)
                val fill = lerp(scheme.primaryContainer, scheme.primary, t)
                val ink = if (t > 0.55f) scheme.onPrimary else scheme.onPrimaryContainer
                val people = holders[stage.id].orEmpty()
                val mine = stage.id == highlight
                Box(Modifier.fillMaxWidth().padding(vertical = 2.dp), contentAlignment = Alignment.Center) {
                    Row(
                        Modifier
                            .fillMaxWidth(Hierarchy.barWidth(i, n))
                            .heightIn(min = 46.dp)
                            .background(fill, RoundedCornerShape(14.dp))
                            .then(if (mine) Modifier.border(3.dp, scheme.tertiary, RoundedCornerShape(14.dp)) else Modifier)
                            .clickable { onOpen(stage.id) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${i + 1}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = ink.copy(alpha = 0.7f),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            stage.name,
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall,
                            color = ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (people.isNotEmpty()) Faces(people, ink, fill)
                    }
                }
            }
            Text(
                "Lowest",
                Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
            val placed = system.stages.sumOf { holders[it.id].orEmpty().size }
            if (placed > 0) {
                Text(
                    "Faces show who stands on each stage, as far as you've read.",
                    Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Up to three overlapping portraits and a count for the rest. */
@Composable
private fun Faces(
    people: List<EntrySummary>,
    ink: androidx.compose.ui.graphics.Color,
    ring: androidx.compose.ui.graphics.Color,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        people.take(3).forEachIndexed { i, p ->
            // A ring in the step's colour keeps overlapping faces apart.
            Box(
                Modifier.offset(x = (-6 * i).dp).size(28.dp).background(ring, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Portrait(p.id, p.name, p.category, 24.dp, shared = false) }
        }
        if (people.size > 3) {
            Text(
                "+${people.size - 3}",
                Modifier.offset(x = (-12).dp),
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
