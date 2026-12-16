package io.github.nitesh000.folio.ui.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import io.github.nitesh000.folio.data.Definition
import io.github.nitesh000.folio.data.Dictionary

/** The offline dictionary for a selected word, with a one-time download the first time it's used. */
@Composable
fun DefinitionSheet(
    dictionary: Dictionary,
    text: String,
) {
    val state by dictionary.state.collectAsState()
    var found by remember(text) { mutableStateOf<Definition?>(null) }
    LaunchedEffect(text, state) { if (state == Dictionary.State.Ready) found = dictionary.define(text) }

    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
        when (val s = state) {
            Dictionary.State.Ready -> {
                val d = found
                Text(d?.headword ?: text.trim(), style = MaterialTheme.typography.headlineSmall)
                if (d != null && d.meanings.isEmpty()) {
                    Text(
                        "Not in the dictionary. Names and made-up words from the story are in the Codex.",
                        Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                    d?.meanings?.let { Meanings(it) }
                    d?.alsoFormOf?.forEach { (base, meanings) ->
                        Text(
                            "Also a form of $base",
                            Modifier.padding(top = 24.dp),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Meanings(meanings)
                    }
                    Text(
                        "Open English WordNet · CC BY 4.0",
                        Modifier.padding(top = 20.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = dictionary::remove, Modifier.padding(top = 4.dp)) {
                        Text("Remove the dictionary (${dictionary.sizeOnPhone / 1_000_000} MB)")
                    }
                }
            }

            is Dictionary.State.Downloading -> {
                Text("Downloading the dictionary", style = MaterialTheme.typography.titleMedium)
                LinearProgressIndicator(
                    progress = { s.fraction },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                )
            }

            else -> {
                Text(text.trim(), style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Definitions come from an offline English dictionary. Download it once (about 7 MB, 18 MB on the " +
                        "phone) and look up any word without a connection.",
                    Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (s is Dictionary.State.Failed) {
                    Text(s.message, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error)
                }
                Button(onClick = dictionary::download, Modifier.padding(top = 16.dp)) { Text("Download dictionary") }
            }
        }
    }
}

@Composable
private fun Meanings(meanings: List<io.github.nitesh000.folio.data.Meaning>) {
    meanings.groupBy { it.partOfSpeech }.forEach { (pos, group) ->
        Text(
            pos,
            Modifier.padding(top = 16.dp, bottom = 4.dp),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        group.forEachIndexed { i, m ->
            Text("${i + 1}. ${m.definition}", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyLarge)
            m.example?.let {
                Text(
                    "“$it”",
                    Modifier.padding(start = 16.dp, top = 2.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
