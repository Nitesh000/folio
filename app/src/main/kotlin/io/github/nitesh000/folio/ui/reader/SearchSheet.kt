package io.github.nitesh000.folio.ui.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator

/**
 * Finds a chapter by its title or number as you type, and searches the whole text when you press search.
 * The text search runs only on request: a long novel has hundreds of chapters to read through.
 */
@Composable
fun SearchSheet(
    vm: ReaderViewModel,
    chapters: List<Link>,
    onChapter: (Link) -> Unit,
    onHit: (Locator) -> Unit,
) {
    val search by vm.search.collectAsState()
    var query by rememberSaveable { mutableStateOf(search.query) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    val q = query.trim()
    val number = q.toIntOrNull()
    val chapterHits =
        remember(q, chapters) {
            if (q.isEmpty()) {
                emptyList()
            } else {
                chapters
                    .withIndex()
                    .filter { (i, l) ->
                        l.title?.contains(q, ignoreCase = true) == true || (number != null && i + 1 == number)
                    }.take(MAX_CHAPTERS)
            }
        }

    Column(Modifier.fillMaxWidth().imePadding()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Chapter, name or words") },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { vm.searchText(query) }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).focusRequester(focus),
        )
        if (search.searching) LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp, 8.dp))
        LazyColumn(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            if (chapterHits.isNotEmpty()) {
                item { Heading("Chapters") }
                items(chapterHits, key = { "c" + it.index }) { (i, link) ->
                    Text(
                        link.title ?: "Chapter ${i + 1}",
                        Modifier.fillMaxWidth().clickable { onChapter(link) }.padding(horizontal = 20.dp, vertical = 12.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (q.length >= 2 && (search.query != q || (!search.searching && search.hits.isEmpty()))) {
                item {
                    TextButton(onClick = { vm.searchText(query) }, Modifier.padding(horizontal = 8.dp)) {
                        Text(if (search.query == q) "No matches in the text" else "Search the whole book for “$q”")
                    }
                }
            }
            if (search.query == q && search.hits.isNotEmpty()) {
                item {
                    Heading(
                        when {
                            search.capped -> "First ${search.hits.size} matches in the text"
                            search.searching -> "In the text: ${search.hits.size} so far"
                            else -> "In the text: ${search.hits.size}"
                        },
                    )
                }
                val accent = MaterialTheme.colorScheme.primary
                items(search.hits) { hit ->
                    Column(Modifier.fillMaxWidth().clickable { onHit(hit.locator) }.padding(horizontal = 20.dp, vertical = 10.dp)) {
                        hit.chapter?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            buildAnnotatedString {
                                append(hit.before)
                                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = accent)) {
                                    append(hit.match)
                                }
                                append(hit.after)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

private const val MAX_CHAPTERS = 30
