package io.github.nitesh000.folio.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import io.github.nitesh000.folio.AppGraph
import io.github.nitesh000.folio.BuildConfig
import io.github.nitesh000.folio.model.ModelInfo
import io.github.nitesh000.folio.model.ModelState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    graph: AppGraph,
    onBack: () -> Unit,
) {
    val app by graph.settings.app.collectAsState()
    val models = graph.models
    // Download progress comes from the system DownloadManager; poll it only while this screen is open.
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            tick++
        }
    }
    val scope = rememberCoroutineScope()
    var importError by remember { mutableStateOf<String?>(null) }
    val importer =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                scope.launch {
                    models
                        .import(uri)
                        .onSuccess {
                            graph.codex.release()
                            models.select(it)
                        }.onFailure { importError = it.message }
                }
            }
        }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Header("Codex model")
            Text(
                "Codex runs a small language model on this phone. Nothing you read leaves the device. " +
                    "This phone has about ${models.deviceRamGb} GB of memory.",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!models.deviceSupported) {
                Text(
                    "This phone's processor is too old for the on-device model. The reader works; Codex can't process new chapters.",
                    Modifier.padding(top = 8.dp),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            val selected = models.selected()
            models.catalog.forEach { m ->
                key(tick) { ModelCard(m, models.state(m), selected?.name == m.file, m == models.recommended(), graph) }
            }
            val others = models.installed().filter { f -> models.catalog.none { it.file == f.name } }
            others.forEach { f -> ImportedModel(f, selected == f, graph) }
            TextButton(
                onClick = { importer.launch(arrayOf("application/octet-stream", "*/*")) },
            ) { Text("Use a GGUF file from this phone…") }
            importError?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            Header("Processing")
            Text("Chapters to read ahead: ${app.lookahead}", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = app.lookahead.toFloat(),
                onValueChange = { v -> graph.settings.updateApp { it.copy(lookahead = v.toInt()) } },
                valueRange = 1f..5f,
                steps = 3,
            )
            Toggle("Catch up on earlier chapters only while charging", app.backfillWhileCharging) { v ->
                graph.settings.updateApp { it.copy(backfillWhileCharging = v) }
            }
            Toggle(
                "Only run Codex while charging",
                app.onlyWhileCharging,
            ) { v -> graph.settings.updateApp { it.copy(onlyWhileCharging = v) } }
            Toggle("Model-written descriptions", app.modelDescriptions) { v -> graph.settings.updateApp { it.copy(modelDescriptions = v) } }

            Header("Look")
            Toggle("Colours from wallpaper", app.dynamicColor) { v -> graph.settings.updateApp { it.copy(dynamicColor = v) } }

            About()
        }
    }
}

@Composable
private fun key(
    tick: Int,
    content: @Composable () -> Unit,
) = androidx.compose.runtime.key(tick) { content() }

@Composable
private fun ModelCard(
    m: ModelInfo,
    state: ModelState,
    selected: Boolean,
    recommended: Boolean,
    graph: AppGraph,
) {
    Card(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state is ModelState.Ready) {
                    RadioButton(selected = selected, onClick = {
                        graph.codex.release()
                        graph.models.select(java.io.File(graph.models.dir, m.file))
                    })
                }
                Column(Modifier.weight(1f)) {
                    Text(m.name + if (recommended) "  · recommended" else "", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${m.sizeBytes / 1_000_000} MB · needs ${m.minRamGb} GB RAM · ${m.license}",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            Text(m.description, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall)
            when (state) {
                is ModelState.Missing -> {
                    OutlinedButton(onClick = { graph.models.download(m) }, Modifier.padding(top = 8.dp)) { Text("Download (Wi-Fi)") }
                }

                is ModelState.Downloading -> {
                    LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    TextButton(onClick = { graph.models.cancel(m) }) { Text("Cancel") }
                }

                is ModelState.Ready -> {
                    TextButton(onClick = {
                        if (selected) {
                            graph.codex.release()
                            graph.models.select(null)
                        }
                        graph.models.delete(File(graph.models.dir, m.file))
                    }) { Text("Delete") }
                }
            }
        }
    }
}

@Composable
private fun ImportedModel(
    f: File,
    selected: Boolean,
    graph: AppGraph,
) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = {
            graph.codex.release()
            graph.models.select(f)
        })
        Text(f.name, Modifier.weight(1f))
        TextButton(onClick = {
            if (selected) graph.models.select(null)
            graph.models.delete(f)
        }) { Text("Delete") }
    }
}

@Composable
private fun Header(text: String) {
    Text(
        text,
        Modifier.padding(top = 24.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun Toggle(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun About() {
    val uri = LocalUriHandler.current
    Header("About")
    Text("Folio ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.bodyLarge)
    Text("Made by Nitesh000 · Apache License 2.0", style = MaterialTheme.typography.bodyMedium)
    Text(
        "Codex runs entirely on this phone. Folio collects no data.",
        Modifier.padding(top = 4.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    listOf(
        "Source code" to "https://github.com/Nitesh000/folio",
        "Privacy policy" to "https://nitesh000.github.io/folio/privacy.html",
        "Report a problem" to "https://github.com/Nitesh000/folio/issues/new/choose",
        "Open-source licences" to "https://github.com/Nitesh000/folio/blob/master/NOTICE",
    ).forEach { (label, url) -> TextButton(onClick = { uri.openUri(url) }) { Text(label) } }
}
