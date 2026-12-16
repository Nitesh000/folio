package io.github.nitesh000.folio.ui.settings

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.nitesh000.codex.llm.LlmRequest
import io.github.nitesh000.folio.AppGraph
import io.github.nitesh000.folio.codex.cloud.CloudChain
import io.github.nitesh000.folio.codex.cloud.CloudEngine
import io.github.nitesh000.folio.codex.cloud.Provider
import io.github.nitesh000.folio.codex.cloud.Providers
import io.github.nitesh000.folio.data.AppSettings
import kotlinx.coroutines.launch

/**
 * The reader's own AI provider: which one, the key, the model, and how hard Codex may use it. Every change
 * drops the current engine so the next chapter uses the new setup.
 */
@Composable
internal fun CloudSettings(
    graph: AppGraph,
    app: AppSettings,
) {
    val service = graph.codex
    val provider = Providers.byId(app.cloudProvider)
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()

    fun update(change: (AppSettings) -> AppSettings) {
        graph.settings.updateApp(change)
        service.release()
        service.cloudChanged()
    }

    var picking by remember { mutableStateOf(false) }
    var key by remember(provider.id) { mutableStateOf(service.keys.get(provider.id).orEmpty()) }
    var showKey by remember { mutableStateOf(false) }
    var baseUrl by remember(provider.id) { mutableStateOf(app.cloudBaseUrls[provider.id] ?: provider.baseUrl) }
    var model by remember(provider.id) { mutableStateOf(app.cloudModels[provider.id] ?: provider.model) }
    var modelList by remember(provider.id) { mutableStateOf<List<String>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var result by remember(provider.id) { mutableStateOf<Pair<Boolean, String>?>(null) }
    var advanced by remember { mutableStateOf(false) }
    rememberStatusTick()
    val links = service.links(app)
    val mainLink = links.first()
    val mainInUse = service.chain.active(links.filter { it.config != null })?.id == mainLink.id

    fun saveKey() {
        if (key != service.keys.get(provider.id).orEmpty()) {
            service.keys.set(provider.id, key)
            update { it }
        }
    }

    fun saveAddress() {
        val v = baseUrl.trim()
        update {
            it.copy(
                cloudBaseUrls =
                    if (v ==
                        provider.baseUrl
                    ) {
                        it.cloudBaseUrls - provider.id
                    } else {
                        it.cloudBaseUrls + (provider.id to v)
                    },
            )
        }
    }

    fun saveModel(v: String = model) {
        model = v.trim()
        update {
            it.copy(
                cloudModels =
                    if (model ==
                        provider.model
                    ) {
                        it.cloudModels - provider.id
                    } else {
                        it.cloudModels + (provider.id to model)
                    },
            )
        }
    }

    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).animateContentSize(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(16.dp)) {
            // Provider
            Row(Modifier.fillMaxWidth().clickable { picking = true }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Provider", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(provider.name, style = MaterialTheme.typography.titleMedium)
                    if (app.cloudFallbacks.isNotEmpty() || service.chain.status(mainLink).state != CloudChain.State.OK) {
                        ProviderStatus(service.chain.status(mainLink), inUse = mainInUse, Modifier.padding(top = 2.dp))
                    }
                }
                TextButton(onClick = { picking = true }) { Text("Change") }
            }
            if (provider.note.isNotEmpty()) {
                Text(provider.note, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall)
            }

            // Key
            if (provider.needsKey || provider.id == "custom") {
                OutlinedTextField(
                    value = key,
                    onValueChange = { key = it.trim() },
                    label = { Text(if (provider.needsKey) "API key" else "API key (if it needs one)") },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    trailingIcon = { TextButton(onClick = { showKey = !showKey }) { Text(if (showKey) "Hide" else "Show") } },
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { saveKey() }, enabled = key != service.keys.get(provider.id).orEmpty()) { Text("Save key") }
                    provider.keyUrl?.let { url -> TextButton(onClick = { uri.openUri(url) }) { Text("Get a key") } }
                }
                Text(
                    "Stored encrypted on this phone only, and sent only to ${provider.name}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            // Address: always shown for your own computer or a custom service, otherwise under "More".
            if (provider.local || provider.id == "custom" || advanced) {
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it.trim() },
                    label = { Text("Address") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
                if (baseUrl != (app.cloudBaseUrls[provider.id] ?: provider.baseUrl)) {
                    TextButton(onClick = { saveAddress() }) { Text("Save address") }
                }
            }

            // Model
            OutlinedTextField(
                value = model,
                onValueChange = { model = it },
                label = { Text("Model") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (model.trim() != (app.cloudModels[provider.id] ?: provider.model)) {
                    TextButton(onClick = { saveModel() }) { Text("Save model") }
                }
                TextButton(
                    enabled = !busy,
                    onClick = {
                        saveKey()
                        val config = service.cloudConfig()?.copy(model = model.ifBlank { "x" })
                        if (config == null) {
                            result = false to "Add the key and address first."
                        } else {
                            busy = true
                            scope.launch {
                                runCatching { CloudEngine(config).models() }
                                    .onSuccess { if (it.isEmpty()) result = false to "The provider listed no models." else modelList = it }
                                    .onFailure { result = false to (it.message ?: "Couldn't list the models.") }
                                busy = false
                            }
                        }
                    },
                ) { Text("Choose model") }
                if (!provider.local && provider.id != "custom") {
                    TextButton(onClick = { advanced = !advanced }) { Text(if (advanced) "Less" else "More") }
                }
            }

            // Test
            FilledTonalButton(
                enabled = !busy,
                onClick = {
                    saveKey()
                    val config = service.cloudConfig()
                    if (config == null) {
                        result =
                            false to if (provider.needsKey && key.isBlank()) "Add your API key first." else "Add a model and address first."
                    } else {
                        busy = true
                        result = null
                        scope.launch {
                            val started = System.currentTimeMillis()
                            runCatching {
                                CloudEngine(config, service.usage).complete(
                                    LlmRequest(system = null, prompt = "Reply with the single word: ready", maxOutputTokens = 16),
                                )
                            }.onSuccess {
                                service.cloudChanged()
                                result = true to "Works. Answered in ${(System.currentTimeMillis() - started) / 100 / 10.0} s."
                            }.onFailure { result = false to (it.message ?: it.javaClass.simpleName) }
                            busy = false
                        }
                    }
                },
                modifier = Modifier.padding(top = 8.dp),
            ) { Text(if (busy) "Checking…" else "Test connection") }
            result?.let { (ok, text) ->
                Text(
                    text,
                    Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            }
            service.cloudNote?.let {
                if (result ==
                    null
                ) {
                    Text(
                        it,
                        Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }

    FallbackSettings(graph, app, ::update)

    // Pace
    Section("How hard Codex uses it")
    val rpm = app.cloudRpm[provider.id] ?: provider.rpm
    Text("Up to $rpm requests a minute", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodyLarge)
    Slider(
        value = rpm.toFloat(),
        onValueChange = { v ->
            val n = v.toInt()
            if (n != rpm) update { it.copy(cloudRpm = it.cloudRpm + (provider.id to n)) }
        },
        valueRange = 1f..60f,
        modifier = Modifier.padding(horizontal = 20.dp),
    )
    Text(
        "One request reads one chapter. Free tiers allow roughly ${provider.rpm} a minute; Codex waits whenever the provider asks it to.",
        Modifier.padding(horizontal = 20.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        "Chapters at once: ${app.cloudParallel}",
        Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
        style = MaterialTheme.typography.bodyLarge,
    )
    Slider(
        value = app.cloudParallel.toFloat(),
        onValueChange = { v -> if (v.toInt() != app.cloudParallel) update { it.copy(cloudParallel = v.toInt()) } },
        valueRange = 1f..8f,
        steps = 6,
        modifier = Modifier.padding(horizontal = 20.dp),
    )
    val limits = listOf(0, 50, 100, 250, 500, 1000, 2000)
    val limitIndex = limits.indexOf(app.cloudDailyLimit).takeIf { it >= 0 } ?: 0
    Text(
        if (app.cloudDailyLimit == 0) "No daily limit" else "At most ${app.cloudDailyLimit} requests a day",
        Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
        style = MaterialTheme.typography.bodyLarge,
    )
    Slider(
        value = limitIndex.toFloat(),
        onValueChange = { v -> limits[v.toInt()].let { n -> if (n != app.cloudDailyLimit) update { it.copy(cloudDailyLimit = n) } } },
        valueRange = 0f..(limits.size - 1).toFloat(),
        steps = limits.size - 2,
        modifier = Modifier.padding(horizontal = 20.dp),
    )
    Text(
        "Today: ${service.usage.requestsToday} requests, ${service.usage.tokensToday / 1000}k tokens.",
        Modifier.padding(horizontal = 20.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Toggle(
        "Use the phone when no provider can",
        "No connection, or every provider at its limit: Codex carries on with Gemini Nano or a downloaded model",
        app.cloudFallback,
    ) { v -> update { it.copy(cloudFallback = v) } }

    if (picking) {
        ProviderPicker(
            current = provider,
            onPick = { p ->
                picking = false
                result = null
                modelList = null
                update { it.copy(cloudProvider = p.id) }
            },
            onDismiss = { picking = false },
        )
    }
    modelList?.let { list ->
        ModelPicker(
            models = list,
            selected = model,
            onPick = { m ->
                modelList = null
                saveModel(m)
            },
            onDismiss = { modelList = null },
        )
    }
}

/** The models a provider lists, to pick one; shared by the main provider and each fallback. */
@Composable
internal fun ModelPicker(
    models: List<String>,
    selected: String,
    onPick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var filter by remember { mutableStateOf("") }
    val shown = remember(models, filter) { models.filter { filter.isBlank() || it.contains(filter.trim(), ignoreCase = true) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose model") },
        text = {
            Column {
                // Some providers list hundreds (OpenRouter); typing narrows them.
                if (models.size > 8) {
                    OutlinedTextField(
                        value = filter,
                        onValueChange = { filter = it },
                        label = { Text("Find a model") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    )
                }
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(shown.size) { i ->
                        val m = shown[i]
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(m) }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = m == selected, onClick = null)
                            Text(m, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
internal fun ProviderPicker(
    current: Provider?,
    onPick: (Provider) -> Unit,
    onDismiss: () -> Unit,
) {
    val groups = Providers.all.groupBy { it.group }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("AI provider") },
        text = {
            LazyColumn(Modifier.heightIn(max = 480.dp)) {
                groups.forEach { (group, list) ->
                    item {
                        Text(
                            group,
                            Modifier.padding(top = 12.dp, bottom = 4.dp),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    items(list.size) { i ->
                        val p = list[i]
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(p) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = p.id == current?.id, onClick = null)
                            Column(Modifier.padding(start = 8.dp)) {
                                Text(p.name, style = MaterialTheme.typography.bodyLarge)
                                if (p.note.isNotEmpty()) {
                                    Text(
                                        p.note,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { OutlinedButton(onClick = onDismiss) { Text("Close") } },
    )
}
