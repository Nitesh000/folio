package io.github.nitesh000.folio.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * The one look for every empty page and list in the app: a sketch, a title and a line or two below, all centred,
 * with an optional action underneath. [fill] centres it in the whole space (a page); otherwise it sits where it is
 * (inside a sheet or a list).
 */
@Composable
fun EmptyState(
    title: String,
    body: String? = null,
    modifier: Modifier = Modifier,
    fill: Boolean = true,
    art: (@Composable () -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        (if (fill) modifier.fillMaxSize() else modifier.fillMaxWidth()).padding(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        art?.invoke()
        Text(
            title,
            Modifier.padding(top = if (art != null) 16.dp else 0.dp),
            style = if (fill) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        if (body != null) {
            Text(
                body,
                Modifier.widthIn(max = 420.dp).padding(top = 8.dp),
                style = if (fill) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (action != null) Column(Modifier.padding(top = 24.dp)) { action() }
    }
}
