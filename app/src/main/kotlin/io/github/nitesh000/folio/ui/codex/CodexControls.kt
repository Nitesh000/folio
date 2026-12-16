package io.github.nitesh000.folio.ui.codex

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import io.github.nitesh000.folio.AppGraph
import io.github.nitesh000.folio.codex.CodexHold
import io.github.nitesh000.folio.data.Book
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What Codex is doing for a book, as the controls see it. */
enum class CodexRun { OFF, IDLE, QUEUED, RUNNING, PAUSING, PAUSED, STOPPED }

/** Codex's state for [book], from the reader's hold, the job and the live status. */
@Composable
fun codexRun(
    graph: AppGraph,
    book: Book,
): CodexRun {
    val holds by graph.codex.holds.holds
        .collectAsState()
    val job by remember(book.id) { graph.codex.workState(book.id) }.collectAsState(null)
    val status by graph.codex.status.collectAsState()
    val running = job == WorkInfo.State.RUNNING || status[book.id]?.working != null
    return when (holds[book.id] ?: CodexHold.OFF) {
        CodexHold.OFF -> {
            CodexRun.OFF
        }

        CodexHold.STOPPED -> {
            CodexRun.STOPPED
        }

        CodexHold.PAUSED -> {
            if (running) CodexRun.PAUSING else CodexRun.PAUSED
        }

        CodexHold.ON -> {
            when {
                running -> CodexRun.RUNNING
                job == WorkInfo.State.ENQUEUED || job == WorkInfo.State.BLOCKED -> CodexRun.QUEUED
                else -> CodexRun.IDLE
            }
        }
    }
}

/** One line for a held Codex, or null when the reader hasn't paused or stopped it. */
fun holdLine(run: CodexRun): String? =
    when (run) {
        CodexRun.PAUSING -> "Pausing after this chapter, so nothing is wasted. What's built so far is kept."
        CodexRun.PAUSED -> "Paused. Everything built so far is kept; Resume carries on from where it stopped."
        CodexRun.STOPPED -> "Stopped. Codex is off for this book, and keeps what it built, until you tap Start."
        CodexRun.OFF -> "Codex is off for this book. Tap Start to build its wiki as you read; it works on one book at a time."
        else -> null
    }

/**
 * Start (or Resume), Pause and Stop for one book's Codex. Pause finishes the chapter in progress and holds;
 * Stop ends at once. Both keep every chapter already done, and nothing automatic undoes them.
 */
@Composable
fun CodexControls(
    graph: AppGraph,
    book: Book,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val run = codexRun(graph, book)
    val hasModel by produceState<Boolean?>(null, run) { value = withContext(Dispatchers.IO) { graph.codex.hasModel } }
    val pending = !book.codexCaughtUp && book.chaptersReached > 0

    fun start() = scope.launch { graph.library.book(book.id)?.let { graph.codex.start(it) } }

    fun pause() = scope.launch { graph.codex.pause(book.id) }

    fun stop() = graph.codex.stop(book.id)

    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        when (run) {
            CodexRun.RUNNING, CodexRun.QUEUED -> {
                FilledTonalButton(onClick = { pause() }) { Text("Pause") }
                TextButton(onClick = { stop() }) { Text("Stop") }
            }

            CodexRun.PAUSING -> {
                OutlinedButton(onClick = { stop() }) { Text("Stop now") }
                TextButton(onClick = { start() }) { Text("Keep going") }
            }

            CodexRun.PAUSED -> {
                FilledTonalButton(onClick = { start() }, enabled = hasModel != false) { Text("Resume") }
                TextButton(onClick = { stop() }) { Text("Stop") }
            }

            CodexRun.STOPPED, CodexRun.OFF -> {
                FilledTonalButton(onClick = { start() }, enabled = hasModel != false) { Text("Start") }
            }

            CodexRun.IDLE -> {
                if (pending && hasModel == true) FilledTonalButton(onClick = { start() }) { Text("Start") }
            }
        }
    }
}
