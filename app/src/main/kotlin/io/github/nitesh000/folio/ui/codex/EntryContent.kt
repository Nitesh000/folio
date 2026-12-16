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

/** A Codex entry as a wiki article; see [WikiArticle]. The reader's sheet and the browser both show it. */
@Composable
fun EntryContent(
    entry: CodexEntry,
    description: Description?,
    loadingFull: Boolean,
    onOpen: (String) -> Unit,
    chapterName: (Int) -> String = { "Chapter ${it + 1}" },
) {
    WikiArticle(entry, description, loadingFull, onOpen, chapterName)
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
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Portrait(s.id, s.name, s.category, 40.dp, shared = false)
        Column(Modifier.padding(start = 14.dp)) {
            Text(s.name, style = MaterialTheme.typography.bodyLarge)
            Text(s.subtitle(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
