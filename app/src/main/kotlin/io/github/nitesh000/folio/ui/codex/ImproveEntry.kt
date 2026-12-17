package io.github.nitesh000.folio.ui.codex

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.nitesh000.codex.RefineEvent
import io.github.nitesh000.codex.RefineResult
import io.github.nitesh000.folio.codex.Improving
import io.github.nitesh000.folio.ui.HapticKind
import io.github.nitesh000.folio.ui.rememberHaptics

/**
 * What an entry page shows about improving it: the button, the correction in progress, or how the last one
 * went. [onStart] opens the sheet; [onDismiss] clears a finished result.
 */
data class ImproveUi(
    val working: String?,
    val notice: String?,
    val failed: Boolean,
    val onStart: () -> Unit,
    val onDismiss: () -> Unit,
)

/** The page's [ImproveUi] for [state], the correction of [name] in progress or finished, if any. */
fun improveUi(
    state: Improving?,
    name: String,
    onStart: () -> Unit,
    onDismiss: () -> Unit,
): ImproveUi =
    when (state) {
        is Improving.Working -> ImproveUi(working(state.event, name), null, false, onStart, onDismiss)
        is Improving.Done -> ImproveUi(null, notice(state.result), !state.result.changed, onStart, onDismiss)
        is Improving.Failed -> ImproveUi(null, "Couldn't improve it: ${state.message}", true, onStart, onDismiss)
        null -> ImproveUi(null, null, false, onStart, onDismiss)
    }

internal fun working(
    event: RefineEvent,
    name: String,
): String =
    when (event) {
        RefineEvent.Waiting -> {
            "Waiting for Codex to finish the chapter it's reading…"
        }

        RefineEvent.Gathering -> {
            "Finding every passage about $name…"
        }

        is RefineEvent.Reading -> {
            val chapters = "${event.chapters} chapter${if (event.chapters == 1) "" else "s"}"
            if (event.total >
                1
            ) {
                "Reading $chapters again (part ${minOf(event.done + 1, event.total)} of ${event.total})…"
            } else {
                "Reading $chapters again…"
            }
        }

        RefineEvent.Describing -> {
            "Rewriting the description…"
        }
    }

internal fun notice(r: RefineResult): String =
    when {
        r.changed -> {
            val chapters = "${r.chapters.size} chapter${if (r.chapters.size == 1) "" else "s"}"
            val left =
                if (r.skipped.isEmpty()) {
                    ""
                } else {
                    " ${r.skipped.size} more didn't fit and were left as they were; improve it again to go on."
                }
            "Improved from $chapters: ${r.factsAfter} notes now, ${r.factsBefore} before.$left"
        }

        r.skipped.isNotEmpty() -> {
            "Nothing changed: the model's answer couldn't be used. Try again, or with fewer words."
        }

        else -> {
            "Nothing changed: there's no passage about it to read again yet."
        }
    }

/** Under the overview: the button, a correction in progress, or how the last one went. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ImproveRow(ui: ImproveUi) {
    Column(Modifier.fillMaxWidth().animateContentSize().padding(top = 4.dp, bottom = 8.dp)) {
        when {
            ui.working != null -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LoadingIndicator(Modifier.size(28.dp))
                    Text(
                        ui.working,
                        Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            ui.notice != null -> {
                Surface(
                    color = if (ui.failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer,
                    shape = MaterialTheme.shapes.large,
                ) {
                    Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp)) {
                        Text(ui.notice, style = MaterialTheme.typography.bodyMedium)
                        Row(Modifier.align(Alignment.End)) {
                            if (ui.failed) {
                                TextButton(onClick = {
                                    ui.onDismiss()
                                    ui.onStart()
                                }) { Text("Try again") }
                            }
                            TextButton(onClick = ui.onDismiss) { Text("OK") }
                        }
                    }
                }
            }

            else -> {
                OutlinedButton(onClick = ui.onStart) {
                    Icon(Icons.Default.Edit, null, Modifier.size(18.dp))
                    Text("Improve this entry", Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

/**
 * Asks what's wrong with [name]'s entry, then [onImprove] with it (blank for "just make it better"). Codex reads
 * every passage about it again, up to [upTo], so the sheet says so.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun ImproveSheet(
    name: String,
    upTo: String,
    onPhone: Boolean,
    onDismiss: () -> Unit,
    onImprove: (String) -> Unit,
) {
    val haptics = rememberHaptics()
    var text by rememberSaveable { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 24.dp).navigationBarsPadding().imePadding()) {
            Text("Improve $name", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Codex reads every passage about $name again, up to $upTo, and rewrites this page from them. " +
                    "Say what's wrong or missing, or leave it blank.",
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(MAX_REQUEST) },
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                label = { Text("What's wrong or missing?") },
                placeholder = { Text("She's his sister, not his mother. Say more about her sword.") },
                minLines = 3,
                maxLines = 6,
            )
            FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SUGGESTIONS.forEach { (label, line) ->
                    SuggestionChip(
                        onClick = {
                            haptics.perform(HapticKind.TICK)
                            text = (if (text.isBlank()) line else text.trimEnd() + " " + line).take(MAX_REQUEST)
                        },
                        label = { Text(label) },
                    )
                }
            }
            Text(
                if (onPhone) {
                    "Only what you've read is used. On the phone this can take a few minutes; you can leave the page meanwhile."
                } else {
                    "Only what you've read is used. It's sent to your AI provider, like the rest of Codex."
                },
                Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.outline,
            )
            Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Button(
                    onClick = {
                        haptics.perform(HapticKind.CLICK)
                        onImprove(text.trim())
                    },
                    modifier = Modifier.padding(start = 8.dp),
                ) { Text("Read again and improve") }
            }
        }
    }
}

private const val MAX_REQUEST = 400

private val SUGGESTIONS =
    listOf(
        "Some details are wrong" to "Some details are wrong.",
        "Too short" to "Say more; it's too short.",
        "Mixed up with someone" to "It mixes them up with someone else.",
        "Rank or title missing" to "Their rank or title is missing.",
        "Wrong relationships" to "The relationships are wrong.",
    )
