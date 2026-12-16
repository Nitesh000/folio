package io.github.nitesh000.folio.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nitesh000.folio.codex.CodexStatus
import io.github.nitesh000.folio.data.NameMarking
import io.github.nitesh000.folio.ui.FolioIcons
import io.github.nitesh000.folio.ui.codex.CodexChoices
import io.github.nitesh000.folio.ui.codex.EntryContent
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator

private enum class Panel { NONE, APPEARANCE, CONTENTS, SEARCH, NOTES }

/** The reader's chrome (top and bottom bars) and its sheets. Invisible while reading. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderOverlay(
    vm: ReaderViewModel,
    chromeVisible: MutableStateFlow<Boolean>,
    onGoTo: (Link) -> Unit,
    onGoToLocator: (locator: Locator, mark: Boolean) -> Unit,
    onGoToProgression: (Double) -> Unit,
    onClose: () -> Unit,
) {
    val state by vm.state.collectAsState()
    val visible by chromeVisible.collectAsState()
    val progression by vm.progression.collectAsState()
    val status by vm.status.collectAsState()
    val position by vm.position.collectAsState()
    val sheet by vm.sheet.collectAsState()
    var panel by rememberSaveable { mutableStateOf(Panel.NONE) }
    val ready = state as? ReaderState.Ready
    // A short note over the page: what a toggle just did, or a button's name on a long press.
    var toast by remember { mutableStateOf<Pair<String, Long>?>(null) }

    fun say(text: String) {
        toast = text to System.nanoTime()
    }

    Box(Modifier.fillMaxSize()) {
        when (val s = state) {
            is ReaderState.Loading -> {}

            is ReaderState.Failed -> {
                Text(s.message, Modifier.align(Alignment.Center).padding(24.dp))
            }

            is ReaderState.Ready -> {}
        }
        AnimatedVisibility(
            visible = visible && ready != null,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.statusBarsPadding().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    Column(Modifier.weight(1f)) {
                        Text(
                            ready?.book?.title.orEmpty(),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleSmall,
                        )
                        val title = ready?.chapters?.linkOf(position.chapter)?.title
                        if (title !=
                            null
                        ) {
                            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    ReaderIcon("Search the book", ::say, { panel = Panel.SEARCH }) { Icon(Icons.Default.Search, "Search the book") }
                    CodexNamesToggle(vm, ::say)
                    ReaderIcon("Highlights and notes", ::say, { panel = Panel.NOTES }) { Icon(FolioIcons.Notes, "Highlights and notes") }
                    ReaderIcon("Contents", ::say, { panel = Panel.CONTENTS }) { Icon(Icons.AutoMirrored.Filled.List, "Contents") }
                    ReaderIcon("Appearance", ::say, { panel = Panel.APPEARANCE }) {
                        Text("Aa", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = visible && ready != null,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    var dragging by remember { mutableFloatStateOf(-1f) }
                    Slider(
                        value = if (dragging >= 0f) dragging else progression.toFloat(),
                        onValueChange = { dragging = it },
                        onValueChangeFinished = {
                            onGoToProgression(dragging.toDouble())
                            dragging = -1f
                        },
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${(progression * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                        Text(
                            codexLine(status),
                            Modifier.weight(1f).padding(horizontal = 12.dp),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    ReaderToast(toast) { toast = null }
    if (panel == Panel.APPEARANCE) {
        ModalBottomSheet(onDismissRequest = { panel = Panel.NONE }) { AppearanceSheet(vm) }
    }
    if (panel == Panel.CONTENTS && ready != null) {
        ModalBottomSheet(
            onDismissRequest = { panel = Panel.NONE },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            val toc = remember(ready) { flatten(ready.publication.tableOfContents.ifEmpty { ready.publication.readingOrder }) }
            val current =
                ready.chapters
                    .linkOf(position.chapter)
                    ?.url()
                    ?.path
            var filter by rememberSaveable { mutableStateOf("") }
            val shown = remember(toc, filter) { filterChapters(toc, filter) }
            val start = remember(toc) { toc.indexOfFirst { it.first.url().path == current }.coerceAtLeast(0) }
            val list = rememberLazyListState(initialFirstVisibleItemIndex = (start - 2).coerceAtLeast(0))
            androidx.compose.material3.OutlinedTextField(
                value = filter,
                onValueChange = { filter = it },
                placeholder = { Text("Find a chapter by name or number") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                singleLine = true,
                shape = androidx.compose.foundation.shape.CircleShape,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            )
            if (filter.isNotBlank()) {
                Text(
                    if (shown.isEmpty()) "No chapter matches" else "${shown.size} of ${toc.size} chapters",
                    Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            androidx.compose.runtime.LaunchedEffect(filter) { if (filter.isNotBlank()) list.scrollToItem(0) }
            LazyColumn(Modifier.fillMaxWidth().padding(bottom = 24.dp).imePadding(), state = list) {
                items(shown) { (link, depth) ->
                    val here = link.url().path == current
                    Text(
                        link.title ?: link.href.toString(),
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                panel = Panel.NONE
                                onGoTo(link)
                            }.padding(start = (16 + depth * 16).dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                        color = if (here) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
    }
    if (panel == Panel.SEARCH && ready != null) {
        ModalBottomSheet(
            onDismissRequest = { panel = Panel.NONE },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            val toc = remember(ready) { flatten(ready.publication.tableOfContents.ifEmpty { ready.publication.readingOrder }) }
            SearchSheet(
                vm,
                toc.map { it.first },
                onChapter = { link ->
                    panel = Panel.NONE
                    onGoTo(link)
                },
                onHit = { locator ->
                    panel = Panel.NONE
                    onGoToLocator(locator, true)
                },
            )
        }
    }
    if (panel == Panel.NOTES && ready != null) {
        val notes by vm.annotations.collectAsState()
        ModalBottomSheet(onDismissRequest = { panel = Panel.NONE }) {
            NotesList(
                notes,
                chapterName = { ch -> ready.chapters.linkOf(ch)?.title ?: "Chapter ${ch + 1}" },
                onOpen = { a ->
                    panel = Panel.NONE
                    runCatching { Locator.fromJSON(JSONObject(a.locator)) }.getOrNull()?.let { onGoToLocator(it, false) }
                },
                onEdit = { vm.editAnnotation(it.id) },
            )
        }
    }
    val lookup by vm.lookupText.collectAsState()
    lookup?.let { text ->
        ModalBottomSheet(onDismissRequest = vm::closeDefinition) { DefinitionSheet(vm.dictionary, text) }
    }
    val editing by vm.editing.collectAsState()
    editing?.let { a ->
        ModalBottomSheet(onDismissRequest = vm::closeAnnotation) {
            NoteEditor(a, onSave = { note, color -> vm.saveAnnotation(a, note, color) }, onDelete = { vm.deleteAnnotation(a) })
        }
    }
    sheet?.let { s ->
        ModalBottomSheet(onDismissRequest = vm::closeSheet) {
            when (s) {
                is CodexSheet.Entry -> {
                    EntryContent(
                        s.entry,
                        s.description,
                        s.loadingFull,
                        onOpen = { vm.openEntry(it) },
                        chapterName = { ch -> ready?.chapters?.linkOf(ch)?.title ?: "Chapter ${ch + 1}" },
                    )
                }

                is CodexSheet.Choices -> {
                    CodexChoices(s.query, s.results, onOpen = { vm.openEntry(it) })
                }
            }
        }
    }
}

/** Chapters whose title holds every word of [query], or whose number is [query] ("600", "ch 600"). */
internal fun <T> filterChapters(
    toc: List<Pair<Link, T>>,
    query: String,
): List<Pair<Link, T>> {
    val words = query.lowercase().split(' ', ',', '.', ':').filter { it.isNotBlank() && it != "ch" && it != "chapter" }
    if (words.isEmpty()) return toc
    return toc.filterIndexed { i, (link, _) ->
        val title = (link.title ?: link.href.toString()).lowercase()
        val number = words.singleOrNull()?.toIntOrNull()
        words.all { w -> Regex("(^|\\W)" + Regex.escape(w)).containsMatchIn(title) } ||
            (number != null && number == i + 1 && words.size == 1)
    }
}

/** A reader top-bar button: tap does its job, a long press says its name. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ReaderIcon(
    label: String,
    say: (String) -> Unit,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    Box(
        Modifier
            .size(48.dp)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .combinedClickable(
                role = androidx.compose.ui.semantics.Role.Button,
                onLongClick = {
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    say(label)
                },
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** The note shown by [say]: a pill near the bottom that fades out by itself. */
@Composable
private fun ReaderToast(
    toast: Pair<String, Long>?,
    onGone: () -> Unit,
) {
    androidx.compose.runtime.LaunchedEffect(toast) {
        if (toast != null) {
            kotlinx.coroutines.delay(1_800)
            onGone()
        }
    }
    var last by remember { mutableStateOf("") }
    if (toast != null) last = toast.first
    Box(Modifier.fillMaxSize().navigationBarsPadding().padding(bottom = 132.dp), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(
            visible = toast != null,
            enter = fadeIn() + androidx.compose.animation.scaleIn(initialScale = 0.9f),
            exit = fadeOut() + androidx.compose.animation.scaleOut(targetScale = 0.9f),
        ) {
            Surface(
                shape = androidx.compose.foundation.shape.CircleShape,
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                shadowElevation = 6.dp,
            ) {
                Text(last, Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** One tap to hide or bring back the Codex names marked in the text (the same choice as Aa → Codex names). */
@Composable
private fun CodexNamesToggle(
    vm: ReaderViewModel,
    say: (String) -> Unit,
) {
    val prefs by vm.prefs.collectAsState()
    var last by rememberSaveable { mutableStateOf(NameMarking.UNDERLINE) }
    val on = prefs.nameMarking != NameMarking.OFF
    val tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    ReaderIcon(
        if (on) "Codex names are shown · tap to hide" else "Codex names are hidden · tap to show",
        say,
        {
            if (on) {
                last = prefs.nameMarking
                vm.updatePrefs { it.copy(nameMarking = NameMarking.OFF) }
                say("Codex names hidden")
            } else {
                vm.updatePrefs { it.copy(nameMarking = last) }
                say("Codex names shown")
            }
        },
    ) {
        Icon(
            FolioIcons.Codex,
            if (on) "Hide Codex names" else "Show Codex names",
            Modifier.drawWithContent {
                drawContent()
                if (!on) drawLine(tint, Offset(2f, 2f), Offset(size.width - 2f, size.height - 2f), strokeWidth = 2.dp.toPx())
            },
            tint = tint,
        )
    }
}

private fun codexLine(s: CodexStatus): String =
    when {
        s.hold == io.github.nitesh000.folio.codex.CodexHold.PAUSED -> {
            if (s.working != null) "Codex: pausing after this chapter" else "Codex: paused at ${s.processed} chapters"
        }

        s.hold == io.github.nitesh000.folio.codex.CodexHold.OFF -> {
            if (s.processed > 0) "Codex: off · ${s.processed} chapters known" else "Codex: off for this book"
        }

        s.hold == io.github.nitesh000.folio.codex.CodexHold.STOPPED -> {
            "Codex: stopped at ${s.processed} chapters"
        }

        s.modelMissing && s.processed == 0 -> {
            "Codex: add a model in Settings"
        }

        s.working != null && s.passages > 0 -> {
            "Codex: reading chapter ${s.working + 1}, passage ${(s.passage + 1).coerceAtMost(s.passages)} of ${s.passages}"
        }

        s.working != null -> {
            "Codex: reading chapter ${s.working + 1}…"
        }

        s.pending > 0 && s.secondsPerPassage != null -> {
            "Codex: ${s.processed} chapters known · ${s.pending} to go, about ${eta(s.pending * 3L * s.secondsPerPassage)}"
        }

        s.pending > 0 -> {
            "Codex: ${s.processed} chapters known, ${s.pending} waiting"
        }

        else -> {
            "Codex: ${s.processed} chapters known"
        }
    }

/** Rough time for [seconds]; chapters average about three passages. */
private fun eta(seconds: Long): String =
    when {
        seconds < 90 -> "a minute"
        seconds < 3600 -> "${seconds / 60} min"
        else -> "${seconds / 3600} h ${(seconds % 3600) / 60} min"
    }

private fun flatten(
    links: List<Link>,
    depth: Int = 0,
): List<Pair<Link, Int>> = links.flatMap { listOf(it to depth) + flatten(it.children, depth + 1) }
