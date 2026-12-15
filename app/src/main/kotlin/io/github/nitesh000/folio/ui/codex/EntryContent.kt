package io.github.nitesh000.folio.ui.codex

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import io.github.nitesh000.codex.model.EntityCategory
import io.github.nitesh000.codex.model.Fact
import io.github.nitesh000.codex.model.FactKind
import io.github.nitesh000.codex.model.Position
import io.github.nitesh000.codex.query.CodexEntry
import io.github.nitesh000.codex.query.Description
import io.github.nitesh000.codex.query.DescriptionSource
import io.github.nitesh000.codex.query.EntryLink
import io.github.nitesh000.codex.query.EntrySummary
import java.util.Locale

fun EntityCategory.label(): String =
    when (this) {
        EntityCategory.CHARACTER -> "Character"
        EntityCategory.PLACE -> "Place"
        EntityCategory.GROUP -> "Group"
        EntityCategory.POWER_STAGE -> "Power stage"
        EntityCategory.TECHNIQUE -> "Technique"
        EntityCategory.ITEM -> "Item"
        EntityCategory.CONCEPT -> "Concept"
    }

fun EntrySummary.subtitle(): String =
    listOfNotNull(type?.replaceFirstChar { it.titlecase(Locale.ROOT) }, category.label()).distinct().joinToString(" · ")

/** A Codex entry as a wiki page: what is known now, how they relate to others, and what came before. */
@Composable
fun EntryContent(
    entry: CodexEntry,
    description: Description?,
    loadingFull: Boolean,
    onOpen: (String) -> Unit,
    where: ((Position) -> String)? = null,
) {
    LazyColumn(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        contentPadding =
            androidx.compose.foundation.layout
                .PaddingValues(bottom = 32.dp),
    ) {
        item {
            Text(entry.summary.name, style = MaterialTheme.typography.headlineSmall)
            Text(entry.summary.subtitle(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            if (entry.aliases.isNotEmpty()) {
                Text("Also: " + entry.aliases.joinToString(", "), style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic)
            }
            if (entry.placePath.isNotEmpty()) {
                Text(
                    entry.placePath.joinToString(" › ") { it.name },
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            entry.rank?.let { Text("Rank: ${it.name}", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium) }
        }
        item {
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.Top) {
                Text(description?.text ?: "", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                if (loadingFull) CircularProgressIndicator(Modifier.padding(start = 8.dp).size(16.dp), strokeWidth = 2.dp)
            }
            if (description?.source == DescriptionSource.TEMPLATE && !loadingFull) {
                Text("Summary from tagged facts", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
            }
        }
        val relations = entry.links.filter { it.kind != FactKind.IDENTITY }
        if (relations.isNotEmpty() || entry.backlinks.isNotEmpty()) {
            item { Section("Connections") }
            item {
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (relations + entry.backlinks).distinctBy { it.entityId }.forEach { link -> LinkChip(link, entry.summary.name, onOpen) }
                }
            }
        }
        if (entry.current.isNotEmpty()) {
            item { Section("Known so far") }
            items(
                entry.current,
                key = { it.id },
            ) { f -> FactLine(f, where, MaterialTheme.typography.bodyMedium, MaterialTheme.colorScheme.onSurface) }
        }
        if (entry.background.isNotEmpty()) {
            item { Section("Earlier") }
            items(entry.background, key = { it.id }) { f ->
                FactLine(f, where, MaterialTheme.typography.bodySmall, MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun FactLine(
    f: Fact,
    where: ((Position) -> String)?,
    style: TextStyle,
    color: Color,
) {
    Column(Modifier.padding(vertical = 3.dp)) {
        Text("• " + f.text, style = style, color = color)
        if (where != null) {
            Text(
                where(f.position) + " · ¶ " + (f.position.paragraph + 1),
                Modifier.padding(start = 10.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Composable
private fun Section(title: String) {
    Column(Modifier.padding(top = 16.dp, bottom = 4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        HorizontalDivider(Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun LinkChip(
    link: EntryLink,
    subject: String,
    onOpen: (String) -> Unit,
) {
    // "Tang Qian'er is a member of Northern Spiritual Academy." -> "member of Northern Spiritual Academy"
    val label =
        if (": " in link.text) {
            link.text.substringAfter(": ").removeSuffix(".")
        } else if (link.text.startsWith(subject)) {
            link.text
                .removePrefix(subject)
                .trim()
                .removePrefix("is ")
                .removePrefix("a ")
                .removePrefix("an ")
                .removeSuffix(".")
                .ifBlank { link.name }
        } else {
            link.name
        }
    AssistChip(onClick = { onOpen(link.entityId) }, label = { Text(label, maxLines = 1) })
}

/** Several entries matched a selection; let the reader pick. */
@Composable
fun CodexChoices(
    query: String,
    results: List<EntrySummary>,
    onOpen: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(bottom = 32.dp)) {
        Text("“$query”", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.titleMedium)
        if (results.isEmpty()) {
            Text(
                "Codex hasn't met this yet. It only knows what you've read so far.",
                Modifier.padding(20.dp),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        results.forEach { r -> SummaryRow(r) { onOpen(r.id) } }
    }
}

@Composable
fun SummaryRow(
    s: EntrySummary,
    onClick: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp)) {
        Text(s.name, style = MaterialTheme.typography.bodyLarge)
        Text(s.subtitle(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
