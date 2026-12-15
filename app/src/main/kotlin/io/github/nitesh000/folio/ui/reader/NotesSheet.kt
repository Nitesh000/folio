package io.github.nitesh000.folio.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.nitesh000.folio.data.Annotation
import io.github.nitesh000.folio.data.HighlightColor
import io.github.nitesh000.folio.ui.SketchNotepad

/** Every highlight and note in the book, in reading order. */
@Composable
fun NotesList(
    notes: List<Annotation>,
    chapterName: (Int) -> String,
    onOpen: (Annotation) -> Unit,
    onEdit: (Annotation) -> Unit,
) {
    if (notes.isEmpty()) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            SketchNotepad()
            Text("No highlights yet", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
            Text(
                "Select some text and choose Highlight or Note. They show up here, in the order you meet them.",
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    LazyColumn(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        item {
            Text(
                "Highlights and notes · ${notes.size}",
                Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        items(notes, key = { it.id }) { a ->
            Row(
                Modifier.fillMaxWidth().clickable { onOpen(a) }.padding(horizontal = 20.dp, vertical = 10.dp),
            ) {
                Box(
                    Modifier
                        .padding(top = 4.dp)
                        .size(width = 4.dp, height = 40.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(a.color.light)),
                )
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(
                        chapterName(a.chapter),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        a.text,
                        style = MaterialTheme.typography.bodyMedium,
                        fontStyle = FontStyle.Italic,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    a.note?.let { Text(it, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium) }
                }
                TextButton(onClick = { onEdit(a) }) { Text("Edit") }
            }
        }
    }
}

/** The note on one highlight, its colour, and removing it. */
@Composable
fun NoteEditor(
    a: Annotation,
    onSave: (note: String?, color: HighlightColor) -> Unit,
    onDelete: () -> Unit,
) {
    var note by rememberSaveable(a.id) { mutableStateOf(a.note.orEmpty()) }
    var color by rememberSaveable(a.id) { mutableStateOf(a.color) }
    Column(
        Modifier
            .fillMaxWidth()
            .imePadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 24.dp),
    ) {
        Text(
            a.text,
            style = MaterialTheme.typography.bodyMedium,
            fontStyle = FontStyle.Italic,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
        )
        Row(Modifier.padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HighlightColor.entries.forEach { c ->
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color(c.light))
                        .then(
                            if (c == color) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, CircleShape) else Modifier,
                        ).clickable { color = c },
                )
            }
        }
        OutlinedTextField(
            value = note,
            onValueChange = { note = it },
            label = { Text("Your note") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onDelete) { Text("Remove highlight", color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.weight(1f))
            Button(onClick = { onSave(note, color) }) { Text("Save") }
        }
    }
}
