package io.github.nitesh000.folio.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.nitesh000.folio.data.Align
import io.github.nitesh000.folio.data.NameMarking
import io.github.nitesh000.folio.data.ReaderPrefs
import io.github.nitesh000.folio.data.ReaderTheme
import io.github.nitesh000.folio.reader.FONT_CHOICES
import io.github.nitesh000.folio.reader.palette
import java.util.Locale

/** Every reading preference, grouped like a good reading app: text, page, behaviour. */
@Composable
fun AppearanceSheet(vm: ReaderViewModel) {
    val prefs by vm.prefs.collectAsState()
    val bookOnly by vm.bookOnly.collectAsState()
    ReaderPrefsEditor(prefs, vm::updatePrefs, bookOnly, vm::setBookOnly, appDark = vm.appDark)
}

/** The reading preference editor, used in the reader (for this book or all) and in Settings (defaults). */
@Composable
fun ReaderPrefsEditor(
    prefs: ReaderPrefs,
    set: ((ReaderPrefs) -> ReaderPrefs) -> Unit,
    bookOnly: Boolean? = null,
    onBookOnly: (Boolean) -> Unit = {},
    appDark: Boolean = false,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }

    Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
        ThemeRow(prefs.theme) { t ->
            // Picking a light page while the app is dark means "this one, not dark": stop following dark mode.
            set { it.copy(theme = t, followDark = it.followDark && !(appDark && !ReaderPrefs(theme = t).palette().dark)) }
        }
        PrimaryTabRow(selectedTabIndex = tab) {
            listOf("Text", "Page", "Behaviour").forEachIndexed { i, title ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) })
            }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
            when (tab) {
                0 -> TextTab(prefs, set)
                1 -> PageTab(prefs, set)
                else -> BehaviourTab(prefs, set)
            }
            if (bookOnly != null) {
                Spacer(Modifier.height(8.dp))
                Toggle("Only for this book", bookOnly, onBookOnly)
            }
        }
    }
}

@Composable
private fun ThemeRow(
    current: ReaderTheme,
    onPick: (ReaderTheme) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        ReaderTheme.entries.forEach { t ->
            val p = ReaderPrefs(theme = t).palette()
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(44.dp)
                        .background(Color(p.background), CircleShape)
                        .border(
                            if (t == current) 3.dp else 1.dp,
                            if (t == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            CircleShape,
                        ).clickable { onPick(t) },
                    contentAlignment = Alignment.Center,
                ) { Text("A", color = Color(p.text)) }
                Text(t.name.lowercase().replaceFirstChar { it.titlecase(Locale.ROOT) }, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun TextTab(
    p: ReaderPrefs,
    set: ((ReaderPrefs) -> ReaderPrefs) -> Unit,
) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FONT_CHOICES.forEach { f ->
            val key = f.family ?: "book"
            FilterChip(
                selected = p.fontFamily == key,
                onClick = { set { it.copy(fontFamily = key) } },
                label = {
                    Text(
                        f.label,
                        fontFamily =
                            when (f.family) {
                                "serif" -> FontFamily.Serif
                                "sans-serif" -> FontFamily.SansSerif
                                "monospace" -> FontFamily.Monospace
                                else -> FontFamily.Default
                            },
                    )
                },
            )
        }
    }
    Stepper("Size", p.fontSize, 0.5..3.0, 0.05, percent = true) { v -> set { it.copy(fontSize = v) } }
    Stepper("Weight", p.fontWeight, 0.4..2.0, 0.1, percent = true) { v -> set { it.copy(fontWeight = v) } }
    Stepper("Line height", p.lineHeight, 1.0..2.5, 0.05) { v -> set { it.copy(lineHeight = v) } }
    Stepper("Paragraph spacing", p.paragraphSpacing, 0.0..2.0, 0.1) { v -> set { it.copy(paragraphSpacing = v) } }
    Stepper("Paragraph indent", p.paragraphIndent, 0.0..3.0, 0.25) { v -> set { it.copy(paragraphIndent = v) } }
    Stepper("Word spacing", p.wordSpacing, 0.0..1.0, 0.05) { v -> set { it.copy(wordSpacing = v) } }
    Stepper("Letter spacing", p.letterSpacing, 0.0..0.5, 0.025) { v -> set { it.copy(letterSpacing = v) } }
    Choice("Alignment", listOf(Align.START to "Left", Align.JUSTIFY to "Justify"), p.align) { v -> set { it.copy(align = v) } }
    Toggle("Hyphenation", p.hyphens) { v -> set { it.copy(hyphens = v) } }
    Toggle("Ligatures", p.ligatures) { v -> set { it.copy(ligatures = v) } }
    Toggle("Book's own styles", p.publisherStyles) { v -> set { it.copy(publisherStyles = v) } }
    Toggle("Bolder text (accessibility)", p.textNormalization) { v -> set { it.copy(textNormalization = v) } }
}

@Composable
private fun PageTab(
    p: ReaderPrefs,
    set: ((ReaderPrefs) -> ReaderPrefs) -> Unit,
) {
    Choice("Layout", listOf(false to "Pages", true to "Scroll"), p.scroll) { v -> set { it.copy(scroll = v) } }
    Stepper("Margins", p.pageMargins, 0.0..4.0, 0.25) { v -> set { it.copy(pageMargins = v) } }
    Toggle("Two columns on wide screens", p.twoColumnsOnWideScreens) { v -> set { it.copy(twoColumnsOnWideScreens = v) } }
    Toggle("Go dark in dark mode", p.followDark) { v -> set { it.copy(followDark = v) } }
    Toggle("Dim images in dark themes", p.dimImagesInDark) { v -> set { it.copy(dimImagesInDark = v) } }
    if (p.theme == ReaderTheme.CUSTOM) {
        Text("Custom colours", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
        Swatches("Background", BACKGROUNDS, p.customBackground) { c -> set { it.copy(customBackground = c) } }
        Swatches("Text", TEXTS, p.customText) { c -> set { it.copy(customText = c) } }
    }
}

@Composable
private fun BehaviourTab(
    p: ReaderPrefs,
    set: ((ReaderPrefs) -> ReaderPrefs) -> Unit,
) {
    Toggle("Tap page edges to turn", p.tapZonesTurnPages) { v -> set { it.copy(tapZonesTurnPages = v) } }
    Toggle("Volume keys turn pages", p.volumeKeysTurnPages) { v -> set { it.copy(volumeKeysTurnPages = v) } }
    Toggle("Keep screen on", p.keepScreenOn) { v -> set { it.copy(keepScreenOn = v) } }
    Toggle("Let the screen slow down while reading", p.lowRefresh) { v -> set { it.copy(lowRefresh = v) } }
    Toggle("Hide system bars", p.fullscreen) { v -> set { it.copy(fullscreen = v) } }
    Toggle("Show progress", p.showProgress) { v -> set { it.copy(showProgress = v) } }
    Choice(
        "Codex names",
        listOf(NameMarking.UNDERLINE to "Underline", NameMarking.HIGHLIGHT to "Highlight", NameMarking.OFF to "Off"),
        p.nameMarking,
    ) { v -> set { it.copy(nameMarking = v) } }
}

@Composable
private fun Stepper(
    label: String,
    value: Double,
    range: ClosedFloatingPointRange<Double>,
    step: Double,
    percent: Boolean = false,
    onChange: (Double) -> Unit,
) {
    Column(Modifier.padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(
                if (percent) "${(value * 100).toInt()}%" else String.format(Locale.ROOT, "%.2f", value),
                style = MaterialTheme.typography.labelMedium,
            )
        }
        val steps = ((range.endInclusive - range.start) / step).toInt() - 1
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange((Math.round(it / step) * step).coerceIn(range.start, range.endInclusive)) },
            valueRange = range.start.toFloat()..range.endInclusive.toFloat(),
            steps = steps.coerceIn(0, 100),
        )
    }
}

@Composable
private fun Toggle(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun <T> Choice(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    onPick: (T) -> Unit,
) {
    Column(Modifier.padding(vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            options.forEachIndexed { i, (value, name) ->
                SegmentedButton(
                    selected = value == selected,
                    onClick = { onPick(value) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                ) { Text(name) }
            }
        }
    }
}

@Composable
private fun Swatches(
    label: String,
    colours: List<Int>,
    selected: Int,
    onPick: (Int) -> Unit,
) {
    Text(label, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        colours.forEach { c ->
            Box(
                Modifier
                    .size(36.dp)
                    .background(Color(c), CircleShape)
                    .border(if (c == selected) 3.dp else 1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable { onPick(c) },
            )
        }
    }
}

private val BACKGROUNDS =
    listOf(0xFFF5EFE3, 0xFFEDE6D6, 0xFFE3EDE3, 0xFFE6ECF2, 0xFFF2E6EC, 0xFF2B2B2B, 0xFF1B2330, 0xFF14201A, 0xFF000000)
        .map { it.toInt() }
private val TEXTS =
    listOf(0xFF121212, 0xFF1E2A4A, 0xFF3B2F2F, 0xFF2F3B2F, 0xFFDDDDDD, 0xFFE8DCC0, 0xFFB8B8B8, 0xFF9FB3C8)
        .map { it.toInt() }
