package io.github.nitesh000.folio.ui.settings

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nitesh000.codex.llm.LlmRequest
import io.github.nitesh000.folio.AppGraph
import io.github.nitesh000.folio.codex.CodexService
import io.github.nitesh000.folio.codex.cloud.CloudChain
import io.github.nitesh000.folio.codex.cloud.CloudEngine
import io.github.nitesh000.folio.codex.cloud.Providers
import io.github.nitesh000.folio.data.AppSettings
import io.github.nitesh000.folio.data.CloudSlot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

/** "OK", "In use", "Limit reached, retry after 14:30", "Out of credit", "Error: …", "Needs a key". */
internal fun statusLine(
    status: CloudChain.Status,
    inUse: Boolean,
    now: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault(),
): String {
    fun at(millis: Long): String {
        val t = Instant.ofEpochMilli(millis).atZone(zone)
        val clock = t.format(DateTimeFormatter.ofPattern("HH:mm", Locale.getDefault()))
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when (t.toLocalDate()) {
            today -> clock
            today.plusDays(1) -> "tomorrow $clock"
            else -> t.format(DateTimeFormatter.ofPattern("EEE HH:mm", Locale.getDefault()))
        }
    }
    return when (status.state) {
        CloudChain.State.OK -> if (inUse) "In use" else "OK"
        CloudChain.State.LIMITED -> status.until?.let { "Limit reached, retry after ${at(it)}" } ?: "Limit reached"
        CloudChain.State.NO_CREDIT -> "Out of credit" + (status.until?.let { ", checking again after ${at(it)}" } ?: "")
        CloudChain.State.ERROR -> "Error" + (status.message?.let { ": $it" } ?: "")
        CloudChain.State.NOT_SET_UP -> "Not set up yet: add a key and model"
    }
}

/** A small coloured dot and the provider's status, for the main provider and each fallback. */
@Composable
internal fun ProviderStatus(
    status: CloudChain.Status,
    inUse: Boolean,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val color =
        when (status.state) {
            CloudChain.State.OK -> if (inUse) Color(0xFF2E7D32) else scheme.primary
            CloudChain.State.LIMITED, CloudChain.State.NO_CREDIT -> Color(0xFFE08A00)
            CloudChain.State.ERROR -> scheme.error
            CloudChain.State.NOT_SET_UP -> scheme.outline
        }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Text(
            statusLine(status, inUse),
            Modifier.padding(start = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            color = if (status.state == CloudChain.State.OK) scheme.onSurfaceVariant else color,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Re-reads provider statuses every few seconds, so "retry after" lines clear by themselves. */
@Composable
internal fun rememberStatusTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000)
            tick++
        }
    }
    return tick
}

/**
 * Up to ten providers Codex moves to, in order, when the main one hits a limit, runs out of credit or fails.
 * Each has its own provider, key and model, and the same provider may appear more than once.
 */
@Composable
internal fun FallbackSettings(
    graph: AppGraph,
    app: AppSettings,
    update: ((AppSettings) -> AppSettings) -> Unit,
) {
    val service = graph.codex
    val slots = app.cloudFallbacks
    var adding by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<String?>(null) }
    rememberStatusTick()
    val links = service.links(app)
    val inUse = service.chain.active(links.filter { it.config != null })?.id

    Section("Fallback providers")
    Text(
        "When ${links.first().label} reaches its limit, runs out of credit or fails, Codex moves down this list and " +
            "tells you with a notification. It only pauses when every provider is resting.",
        Modifier.padding(horizontal = 20.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    slots.forEachIndexed { i, slot ->
        val link = links.getOrNull(i + 1) ?: return@forEachIndexed
        FallbackCard(
            graph = graph,
            app = app,
            index = i,
            slot = slot,
            status = service.chain.status(link),
            inUse = inUse == link.id,
            expanded = open == slot.id,
            onExpand = { open = if (open == slot.id) null else slot.id },
            onChange = { changed ->
                update { a ->
                    a.copy(
                        cloudFallbacks =
                            a.cloudFallbacks.map {
                                if (it.id ==
                                    slot.id
                                ) {
                                    changed
                                } else {
                                    it
                                }
                            },
                    )
                }
            },
            onMove = { by ->
                update { a ->
                    val list = a.cloudFallbacks.toMutableList()
                    val from = list.indexOfFirst { it.id == slot.id }
                    val to = from + by
                    if (from >= 0 && to in list.indices) list.add(to, list.removeAt(from))
                    a.copy(cloudFallbacks = list)
                }
            },
            onRemove = {
                service.keys.set(CodexService.fallbackKey(slot), null)
                update { a -> a.copy(cloudFallbacks = a.cloudFallbacks.filterNot { it.id == slot.id }) }
            },
            last = i == slots.lastIndex,
        )
    }
    OutlinedButton(
        onClick = { adding = true },
        enabled = slots.size < CloudChain.MAX_FALLBACKS,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Icon(Icons.Default.Add, contentDescription = null)
        Text(
            if (slots.size < CloudChain.MAX_FALLBACKS) "Add a fallback provider" else "Ten fallbacks is the most",
            Modifier.padding(start = 8.dp),
        )
    }

    if (adding) {
        ProviderPicker(
            current = null,
            onPick = { p ->
                adding = false
                val slot = CloudSlot(id = UUID.randomUUID().toString().take(8), provider = p.id)
                open = slot.id
                update { a -> a.copy(cloudFallbacks = (a.cloudFallbacks + slot).take(CloudChain.MAX_FALLBACKS)) }
            },
            onDismiss = { adding = false },
        )
    }
}

@Composable
private fun FallbackCard(
    graph: AppGraph,
    app: AppSettings,
    index: Int,
    slot: CloudSlot,
    status: CloudChain.Status,
    inUse: Boolean,
    expanded: Boolean,
    onExpand: () -> Unit,
    onChange: (CloudSlot) -> Unit,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
    last: Boolean,
) {
    val service = graph.codex
    val provider = Providers.byId(slot.provider)
    val keyName = CodexService.fallbackKey(slot)
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf(false) }
    var key by remember(slot.id, slot.provider) { mutableStateOf(service.keys.get(keyName).orEmpty()) }
    var model by remember(slot.id, slot.provider) { mutableStateOf(slot.model ?: provider.model) }
    var baseUrl by remember(slot.id, slot.provider) { mutableStateOf(slot.baseUrl ?: provider.baseUrl) }
    var busy by remember { mutableStateOf(false) }
    var result by remember(slot.id) { mutableStateOf<Pair<Boolean, String>?>(null) }
    var models by remember(slot.id, slot.provider) { mutableStateOf<List<String>?>(null) }

    fun save() {
        if (key != service.keys.get(keyName).orEmpty()) service.keys.set(keyName, key)
        onChange(
            slot.copy(
                model = model.trim().takeIf { it != provider.model },
                baseUrl = baseUrl.trim().takeIf { it != provider.baseUrl },
            ),
        )
    }

    // What the provider would get now, with the fields as typed (a placeholder model is enough to list models).
    fun draft(modelName: String = model) =
        service.fallbackConfig(
            slot.copy(
                model = modelName.trim().ifBlank { "x" },
                baseUrl = baseUrl.trim().takeIf { it != provider.baseUrl },
            ),
        )

    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).animateContentSize(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onExpand).padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(30.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "${index + 2}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(provider.name, style = MaterialTheme.typography.titleSmall)
                Text(
                    slot.model ?: provider.model,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            // Only the chevron sits here, so the header reads as "tap to open"; moving lives inside.
            val turn by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
            Icon(
                Icons.Default.KeyboardArrowDown,
                contentDescription = if (expanded) "Close" else "Edit ${provider.name}",
                modifier = Modifier.padding(12.dp).rotate(turn),
            )
        }
        // Outside the tappable header, so it stays its own line for screen readers and tests (a clickable row
        // merges its texts and reports only the first).
        ProviderStatus(status, inUse, Modifier.padding(start = 56.dp, end = 14.dp, bottom = 10.dp))
        if (expanded) {
            Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
                // Provider, as on the main card.
                Row(Modifier.fillMaxWidth().clickable { picking = true }, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Provider", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(provider.name, style = MaterialTheme.typography.titleMedium)
                    }
                    TextButton(onClick = { picking = true }) { Text("Change") }
                }
                if (provider.note.isNotEmpty()) {
                    Text(
                        provider.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (provider.needsKey || provider.id == "custom") {
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it.trim() },
                        label = { Text(if (provider.needsKey) "API key" else "API key (if it needs one)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
                if (provider.local || provider.id == "custom") {
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it.trim() },
                        label = { Text("Address") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text("Model") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            // The key has to be stored first: listing models is a call to the provider.
                            if (key != service.keys.get(keyName).orEmpty()) service.keys.set(keyName, key)
                            val config = draft()
                            if (config == null) {
                                result =
                                    false to if (provider.needsKey && key.isBlank()) "Add the API key first." else "Add the address first."
                            } else {
                                busy = true
                                result = null
                                scope.launch {
                                    runCatching { CloudEngine(config).models() }
                                        .onSuccess { if (it.isEmpty()) result = false to "The provider listed no models." else models = it }
                                        .onFailure { result = false to (it.message ?: "Couldn't list the models.") }
                                    busy = false
                                }
                            }
                        },
                    ) { Text("Choose model") }
                    provider.keyUrl?.let { url -> TextButton(onClick = { uri.openUri(url) }) { Text("Get a key") } }
                }
                FilledTonalButton(
                    enabled = !busy,
                    modifier = Modifier.padding(top = 4.dp),
                    onClick = {
                        save()
                        val config =
                            service.fallbackConfig(
                                graph.settings.app.value.cloudFallbacks
                                    .firstOrNull { it.id == slot.id } ?: slot,
                            )
                        if (config == null) {
                            result = false to "Add the key and model first."
                        } else {
                            busy = true
                            result = null
                            scope.launch {
                                runCatching {
                                    CloudEngine(config, service.usage).complete(
                                        LlmRequest(system = null, prompt = "Reply with the single word: ready", maxOutputTokens = 16),
                                    )
                                }.onSuccess { result = true to "Works." }
                                    .onFailure { result = false to (it.message ?: it.javaClass.simpleName) }
                                busy = false
                            }
                        }
                    },
                ) { Text(if (busy) "Checking…" else "Save and test") }
                result?.let { (ok, text) ->
                    Text(
                        text,
                        Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    )
                }
                // Order and removal.
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { onMove(-1) }, enabled = index > 0) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = null, Modifier.size(18.dp))
                        Text("Earlier", Modifier.padding(start = 4.dp))
                    }
                    TextButton(onClick = { onMove(1) }, enabled = !last) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, Modifier.size(18.dp))
                        Text("Later", Modifier.padding(start = 4.dp))
                    }
                    Box(Modifier.weight(1f))
                    TextButton(onClick = onRemove) {
                        Icon(Icons.Default.Delete, contentDescription = null, Modifier.size(18.dp))
                        Text("Remove", Modifier.padding(start = 4.dp))
                    }
                }
            }
        }
    }

    if (picking) {
        ProviderPicker(
            current = provider,
            onPick = { p ->
                picking = false
                result = null
                // Another provider: start from its preset address and model. The key stays (the reader may reuse it).
                onChange(slot.copy(provider = p.id, model = null, baseUrl = null, rpm = null))
            },
            onDismiss = { picking = false },
        )
    }
    models?.let { list ->
        ModelPicker(
            models = list,
            selected = model,
            onPick = { m ->
                models = null
                model = m
                save()
                result = true to "Model set to $m."
            },
            onDismiss = { models = null },
        )
    }
}
