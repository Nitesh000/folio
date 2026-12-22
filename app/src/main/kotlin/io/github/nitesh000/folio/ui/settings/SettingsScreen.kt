package io.github.nitesh000.folio.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.nitesh000.folio.AppGraph
import io.github.nitesh000.folio.BuildConfig
import io.github.nitesh000.folio.codex.GeminiNano
import io.github.nitesh000.folio.data.Accent
import io.github.nitesh000.folio.data.AppSettings
import io.github.nitesh000.folio.data.CodexDetail
import io.github.nitesh000.folio.data.CodexEngine
import io.github.nitesh000.folio.data.CoverSize
import io.github.nitesh000.folio.data.ThemeMode
import io.github.nitesh000.folio.model.ModelInfo
import io.github.nitesh000.folio.model.ModelState
import io.github.nitesh000.folio.ui.FolioTopBar
import io.github.nitesh000.folio.ui.reader.ReaderPrefsEditor
import io.github.nitesh000.folio.ui.theme.label
import io.github.nitesh000.folio.ui.theme.schemeFor
import io.github.nitesh000.folio.ui.theme.swatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** Settings pages, as navigation routes under `settings/`. */
enum class SettingsPage(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    /** Which group of the Settings tab it sits in. */
    val group: String,
) {
    APPEARANCE("Appearance", "Theme, colours, library layout, haptics", Icons.Default.Create, "Look and feel"),
    READING("Reading", "Default fonts, spacing, page turns", Icons.AutoMirrored.Filled.List, "Look and feel"),
    LIBRARY("Library", "Library folder, keeping your data", Icons.Default.Home, "Books and Codex"),
    CODEX("Codex & AI model", "On the phone or with your API key, what it shows", Icons.Default.Star, "Books and Codex"),
    ABOUT("About", "Version, privacy, licences", Icons.Default.Info, "Folio"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Page(
    title: String,
    onBack: (() -> Unit)?,
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            FolioTopBar(
                title,
                scroll,
                navigationIcon = {
                    if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
            )
        },
        bottomBar = bottomBar,
        content = content,
    )
}

/**
 * The Settings tab, in Material 3 Expressive's grouped style: each group is one rounded block of rows with thin gaps
 * between them (large outer corners, small inner ones), and every page has its icon in a shape of its own.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    onOpen: (SettingsPage) -> Unit,
    bottomBar: @Composable () -> Unit = {},
) {
    val groups = remember { SettingsPage.entries.groupBy { it.group } }
    Page("Settings", onBack = null, bottomBar = bottomBar) { padding ->
        LazyColumn(
            contentPadding =
                PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding() + 24.dp,
                ),
        ) {
            groups.forEach { (group, pages) ->
                item(key = "h:$group") { GroupLabel(group) }
                items(pages.size, key = { pages[it].name }) { i ->
                    PageRow(pages[i], segmentShape(i, pages.size)) { onOpen(pages[i]) }
                    if (i < pages.lastIndex) Spacer(Modifier.height(2.dp))
                }
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PageRow(
    page: SettingsPage,
    shape: androidx.compose.ui.graphics.Shape,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val (tile, ink, form) =
        when (page) {
            SettingsPage.APPEARANCE -> Triple(scheme.primaryContainer, scheme.onPrimaryContainer, MaterialShapes.Flower)
            SettingsPage.READING -> Triple(scheme.tertiaryContainer, scheme.onTertiaryContainer, MaterialShapes.Cookie6Sided)
            SettingsPage.LIBRARY -> Triple(scheme.secondaryContainer, scheme.onSecondaryContainer, MaterialShapes.Clover4Leaf)
            SettingsPage.CODEX -> Triple(scheme.primaryContainer, scheme.onPrimaryContainer, MaterialShapes.Cookie9Sided)
            SettingsPage.ABOUT -> Triple(scheme.tertiaryContainer, scheme.onTertiaryContainer, MaterialShapes.Sunny)
        }
    Surface(onClick = onClick, shape = shape, color = scheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(form.toShape()).background(tile), contentAlignment = Alignment.Center) {
                Icon(page.icon, null, tint = ink)
            }
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(page.title, style = MaterialTheme.typography.titleMedium)
                Text(page.subtitle, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun GroupLabel(text: String) {
    Text(
        text,
        Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
    )
}

/** Row [i] of [n] in a group: large outer corners, small inner ones. */
internal fun segmentShape(
    i: Int,
    n: Int,
): RoundedCornerShape {
    val outer = 28.dp
    val inner = 6.dp
    return RoundedCornerShape(
        topStart = if (i == 0) outer else inner,
        topEnd = if (i == 0) outer else inner,
        bottomStart = if (i == n - 1) outer else inner,
        bottomEnd = if (i == n - 1) outer else inner,
    )
}

/** Rows inside a [Group] draw their own tile; outside one they stay plain. */
internal val LocalInGroup =
    androidx.compose.runtime.compositionLocalOf { false }

/**
 * A block of setting rows in the grouped style: one rounded block, thin gaps between rows. Rows that know about
 * groups ([Toggle], [GroupItem]) give themselves the tile.
 */
@Composable
internal fun Group(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(28.dp)),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalInGroup provides true) { content() }
    }
}

/** One row's tile in a [Group]; plain outside one. */
@Composable
internal fun GroupItem(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (LocalInGroup.current) {
        Box(
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer),
        ) { content() }
    } else {
        Box(modifier) { content() }
    }
}

@Composable
fun SettingsPageScreen(
    graph: AppGraph,
    page: SettingsPage,
    onBack: () -> Unit,
) {
    Page(page.title, onBack) { padding ->
        when (page) {
            SettingsPage.APPEARANCE -> {
                AppearancePage(graph, padding)
            }

            SettingsPage.LIBRARY -> {
                LibraryPage(graph, padding)
            }

            SettingsPage.READING -> {
                val prefs by graph.settings.reader.collectAsState()
                Column(Modifier.padding(padding)) {
                    Text(
                        "Defaults for every book. In the reader, tap Aa to change them, or to give one book its own.",
                        Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    ReaderPrefsEditor(prefs, { change -> graph.settings.updateReader(change) })
                }
            }

            SettingsPage.CODEX -> {
                CodexPage(graph, padding)
            }

            SettingsPage.ABOUT -> {
                AboutPage(padding)
            }
        }
    }
}

// ---- Appearance ---------------------------------------------------------------------------------------------

@Composable
private fun AppearancePage(
    graph: AppGraph,
    padding: PaddingValues,
) {
    val app by graph.settings.app.collectAsState()
    val haptics =
        io.github.nitesh000.folio.ui
            .rememberHaptics()

    fun update(change: (AppSettings) -> AppSettings) {
        haptics.perform(io.github.nitesh000.folio.ui.HapticKind.TICK)
        graph.settings.updateApp(change)
    }
    LazyColumn(contentPadding = padding) {
        item {
            Section("Theme")
            Segmented(
                listOf(ThemeMode.SYSTEM to "System", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark"),
                app.themeMode,
            ) { v -> update { it.copy(themeMode = v) } }
            Spacer(Modifier.height(8.dp))
            Group {
                Toggle("Pure black in dark mode", "Saves battery on OLED screens", app.pureBlack) { v -> update { it.copy(pureBlack = v) } }
            }
        }
        item {
            Section("Palette")
            PalettePicker(app) { v -> update { it.copy(palette = v) } }
        }
        item {
            // The accent colours Folio's own palette; the others bring their own.
            androidx.compose.animation.AnimatedVisibility(app.palette == io.github.nitesh000.folio.data.AppPalette.FOLIO) {
                Column {
                    Section("Colour")
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Accent.entries
                            .filter { it != Accent.DYNAMIC || Build.VERSION.SDK_INT >= 31 }
                            .forEach { a -> AccentDot(a, a == app.accent) { update { it.copy(accent = a) } } }
                    }
                }
            }
        }
        item {
            Section("App icon")
            IconPicker()
        }
        item {
            Section("Library")
            Segmented(
                listOf(CoverSize.SMALL to "Small", CoverSize.MEDIUM to "Medium", CoverSize.LARGE to "Large"),
                app.coverSize,
            ) { v -> update { it.copy(coverSize = v) } }
        }
        item {
            Section("Feel")
            Group {
                Toggle(
                    "Haptic feedback",
                    "Gentle taps on long-press and choices",
                    app.haptics,
                ) { v -> graph.settings.updateApp { it.copy(haptics = v) } }
                androidx.compose.animation.AnimatedVisibility(app.haptics) {
                    HapticStrength(app.hapticStrength) { n ->
                        // Feel each step while dragging, at the strength it stands for.
                        haptics.perform(io.github.nitesh000.folio.ui.HapticKind.CLICK, strength = n)
                        graph.settings.updateApp { it.copy(hapticStrength = n) }
                    }
                }
            }
        }
    }
}

/** Every palette as a tile: a circle with its background on the left and its three colours on the right. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PalettePicker(
    app: AppSettings,
    onPick: (io.github.nitesh000.folio.data.AppPalette) -> Unit,
) {
    val dark =
        androidx.compose.material3.MaterialTheme.colorScheme.background
            .luminance() < 0.5f
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        io.github.nitesh000.folio.data.AppPalette.entries.forEach { p ->
            val colours = schemeFor(p, app.accent, dark, app.pureBlack, context).swatch()
            val label = p.label()
            PickerTile(label, p == app.palette, { onPick(p) }) {
                Row(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f).fillMaxHeight().background(colours[0]))
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        colours.drop(1).forEach { c -> Box(Modifier.weight(1f).fillMaxWidth().background(c)) }
                    }
                }
            }
        }
    }
}

/** The launcher icon styles, each drawn as the launcher would show it (its layers, clipped to a circle). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun IconPicker() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val icons =
        remember {
            io.github.nitesh000.folio.ui.appicon
                .AppIcons(context.applicationContext)
        }
    var current by remember { mutableStateOf(icons.current()) }
    val haptics =
        io.github.nitesh000.folio.ui
            .rememberHaptics()
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        io.github.nitesh000.folio.ui.appicon.AppIcon.entries.forEach { icon ->
            PickerTile(icon.label, icon == current, {
                if (icon != current) {
                    haptics.perform(io.github.nitesh000.folio.ui.HapticKind.TICK)
                    icons.set(icon)
                    current = icon
                    android.widget.Toast
                        .makeText(
                            context,
                            "Icon changed. Your launcher can take a few seconds to show it.",
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                }
            }) { AppIconPreview(icon) }
        }
    }
    Text(
        "Some launchers take Folio off the home screen when its icon changes; add it back from the app drawer.",
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

/** An icon style's two layers at the size a launcher shows them: 108dp layers, the middle 72dp in view. */
@Composable
fun AppIconPreview(
    icon: io.github.nitesh000.folio.ui.appicon.AppIcon,
    size: androidx.compose.ui.unit.Dp = 52.dp,
) {
    Box(Modifier.size(size).clip(CircleShape), contentAlignment = Alignment.Center) {
        val layer = Modifier.requiredSize(size * 1.5f)
        androidx.compose.foundation.Image(
            androidx.compose.ui.res
                .painterResource(icon.background),
            null,
            layer,
            contentScale = androidx.compose.ui.layout.ContentScale.FillBounds,
        )
        androidx.compose.foundation.Image(
            androidx.compose.ui.res
                .painterResource(icon.foreground),
            null,
            layer,
            contentScale = androidx.compose.ui.layout.ContentScale.FillBounds,
        )
    }
}

/** One choice in a picker grid: a 52dp circle, a ring and a check when chosen, the name underneath. */
@Composable
private fun PickerTile(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    art: @Composable () -> Unit,
) {
    val ring by androidx.compose.animation.core
        .animateDpAsState(if (selected) 3.dp else 0.dp, label = "ring")
    Column(
        Modifier
            .width(80.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.BottomEnd) {
            Box(
                Modifier
                    .size(60.dp)
                    .then(if (ring > 0.dp) Modifier.border(ring, MaterialTheme.colorScheme.primary, CircleShape) else Modifier)
                    .padding(4.dp)
                    .clip(CircleShape),
                contentAlignment = Alignment.Center,
            ) { art() }
            if (selected) {
                Box(
                    Modifier.size(20.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Default.Check, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onPrimary) }
            }
        }
        Text(
            label,
            Modifier.padding(top = 6.dp),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AccentDot(
    accent: Accent,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val colour = if (accent == Accent.DYNAMIC) MaterialTheme.colorScheme.primary else accent.swatch()
        Box(
            Modifier
                .size(52.dp)
                .background(colour, CircleShape)
                .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.surface)
        }
        Text(accent.label(), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelMedium)
    }
}

// ---- Codex & model -------------------------------------------------------------------------------------------

@Composable
private fun CodexPage(
    graph: AppGraph,
    padding: PaddingValues,
) {
    val app by graph.settings.app.collectAsState()
    val models = graph.models
    val states by models.states.collectAsState(initial = emptyMap())
    val scope = rememberCoroutineScope()
    // Everything that touches the disk or /proc runs off the main thread.
    val device by produceState<Pair<Boolean, Int>?>(null) {
        value = withContext(Dispatchers.IO) { models.deviceSupported to models.deviceRamGb }
    }
    val files by produceState(emptyList<File>(), states, app.modelFile) {
        value = withContext(Dispatchers.IO) { models.installed() }
    }
    var importError by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<ModelInfo?>(null) }
    val notifications =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            pending?.let { models.download(it, app.downloadOverMobileData) }
            pending = null
        }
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

    fun startDownload(m: ModelInfo) {
        if (Build.VERSION.SDK_INT >= 33) {
            pending = m
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            models.download(m, app.downloadOverMobileData)
        }
    }

    LazyColumn(contentPadding = padding) {
        item {
            Section("Where Codex runs")
            Segmented(
                listOf(CodexEngine.PHONE to "On this phone", CodexEngine.CLOUD to "AI provider"),
                app.codexEngine,
            ) { v ->
                graph.codex.release()
                graph.codex.cloudChanged()
                graph.settings.updateApp { it.copy(codexEngine = v) }
            }
        }
        if (app.codexEngine == CodexEngine.CLOUD) {
            item {
                Text(
                    "Codex sends each chapter's text to the provider you choose, with your own API key, and keeps only the notes it " +
                        "gets back. A whole chapter is one request, several go at once, and it never goes faster than the limits " +
                        "below. Fast, and your phone stays cool. The provider's privacy terms apply to what it receives.",
                    Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item { CloudSettings(graph, app) }
            item { Section(if (app.cloudFallback) "On this phone (when the provider can't)" else "On this phone (not used)") }
        }
        item {
            Text(
                "Codex uses an AI model on this phone to build each book's wiki. Nothing you read leaves the device." +
                    (device?.let { " This phone has about ${it.second} GB of memory." } ?: ""),
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (device?.first == false) {
                Text(
                    "This phone's processor can't run the model. Reading works; Codex can't process new chapters.",
                    Modifier.padding(horizontal = 20.dp),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        item { NanoCard(graph) }
        item {
            Text(
                if (graph.codex.nano.state
                        .collectAsState()
                        .value == GeminiNano.State.READY && app.geminiNano
                ) {
                    "Downloaded models (optional: Codex uses one in the background, when Gemini Nano can't run)"
                } else {
                    "Downloaded models"
                },
                Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        items(models.catalog.size) { i ->
            val m = models.catalog[i]
            ModelCard(
                m,
                states[m.file] ?: ModelState.Missing,
                selected = app.modelFile == m.file,
                recommended = device?.let { m == models.recommended() } == true,
                onSelect = {
                    graph.codex.release()
                    models.select(File(models.dir, m.file))
                },
                onDownload = { startDownload(m) },
                onCancel = { scope.launch { models.cancel(m) } },
                onDelete = {
                    graph.codex.release()
                    scope.launch { models.delete(File(models.dir, m.file)) }
                },
            )
        }
        val others = files.filter { f -> models.catalog.none { it.file == f.name } }
        items(others.size) { i ->
            val f = others[i]
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = app.modelFile == f.name, onClick = {
                    graph.codex.release()
                    models.select(f)
                })
                Text(f.name, Modifier.weight(1f))
                TextButton(onClick = { scope.launch { models.delete(f) } }) { Text("Delete") }
            }
        }
        item {
            TextButton(onClick = { importer.launch(arrayOf("application/octet-stream", "*/*")) }, Modifier.padding(horizontal = 8.dp)) {
                Text("Use a GGUF file from this phone…")
            }
            importError?.let { Text(it, Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.error) }
            Group {
                Toggle("Download over mobile data", "Models are 1–2.5 GB", app.downloadOverMobileData) { v ->
                    graph.settings.updateApp { it.copy(downloadOverMobileData = v) }
                }
            }
        }
        item {
            Section("In the Codex")
            Group {
                Toggle(
                    "Paragraph details",
                    "Show the chapter and paragraph each note came from, and a Notes section with everything noted in each chapter",
                    app.codexParagraphs,
                ) { v -> graph.settings.updateApp { it.copy(codexParagraphs = v) } }
                Toggle("AI-written descriptions", "Otherwise entries list the facts", app.modelDescriptions) { v ->
                    graph.settings.updateApp { it.copy(modelDescriptions = v) }
                }
            }
        }
        item {
            Section("Detail")
            Segmented(
                listOf(CodexDetail.QUICK to "Quick", CodexDetail.BALANCED to "Balanced", CodexDetail.DETAILED to "Detailed"),
                app.codexDetail,
            ) { v -> graph.settings.updateApp { it.copy(codexDetail = v) } }
            Text(
                when (app.codexDetail) {
                    CodexDetail.QUICK -> "Fastest. Who's who, where, ranks and powers, and the big events. Skips the small stuff."
                    CodexDetail.BALANCED -> "A little more on each entry. About half again as slow as Quick."
                    CodexDetail.DETAILED -> "Everything it can find. Roughly three times as slow as Quick."
                },
                Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            Section("Processing")
            Group {
                GroupItem {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text(
                            "Read ahead: ${app.lookahead} chapter${if (app.lookahead == 1) "" else "s"}",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Slider(
                            value = app.lookahead.toFloat(),
                            onValueChange = { v ->
                                if (v.toInt() != app.lookahead) graph.settings.updateApp { it.copy(lookahead = v.toInt()) }
                            },
                            valueRange = 1f..5f,
                            steps = 3,
                        )
                    }
                }
                ProcessingToggles(graph, app)
            }
        }
    }
}

@Composable
private fun ProcessingToggles(
    graph: AppGraph,
    app: AppSettings,
) {
    Toggle(
        "Keep the phone cool",
        "Codex slows down or rests when your phone warms up. Off is faster, but the phone can get hot.",
        app.keepCool,
    ) { v -> graph.settings.updateApp { it.copy(keepCool = v) } }
    Toggle(
        "Only run while charging",
        "Off: Codex reads whenever there are chapters to read, and pauses on low battery",
        app.onlyWhileCharging,
    ) { v -> graph.settings.updateApp { it.copy(onlyWhileCharging = v) } }
}

/** Gemini Nano, if Android has it: the default engine where it exists. */
@Composable
private fun NanoCard(graph: AppGraph) {
    val nano = graph.codex.nano
    val state by nano.state.collectAsState()
    val downloaded by nano.downloaded.collectAsState()
    val app by graph.settings.app.collectAsState()
    LaunchedEffect(Unit) { nano.refresh() }
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).animateContentSize(),
        shape = RoundedCornerShape(20.dp),
        colors =
            CardDefaults.cardColors(
                containerColor =
                    if (state == GeminiNano.State.READY && app.geminiNano) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
            ),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Gemini Nano", style = MaterialTheme.typography.titleMedium)
                    Text("Built into Android · no download into Folio", style = MaterialTheme.typography.labelMedium)
                }
                if (state == GeminiNano.State.READY) {
                    Switch(checked = app.geminiNano, onCheckedChange = { v ->
                        graph.codex.release()
                        graph.settings.updateApp { it.copy(geminiNano = v) }
                    })
                }
            }
            Text(
                when (state) {
                    GeminiNano.State.CHECKING -> {
                        "Checking whether this phone has it…"
                    }

                    GeminiNano.State.UNSUPPORTED -> {
                        "Not available on this phone. Use a model below instead."
                    }

                    GeminiNano.State.DOWNLOADABLE -> {
                        "This phone supports it. Android fetches it once and shares it between apps."
                    }

                    GeminiNano.State.DOWNLOADING -> {
                        "Android is fetching it" + (if (downloaded > 0) ": ${downloaded / 1_000_000} MB so far." else "…")
                    }

                    GeminiNano.State.READY -> {
                        if (app.geminiNano) {
                            "Codex uses it: quick, light on battery, and no memory of Folio's own. Android only lets it run while " +
                                "Folio is on screen, so Codex reads as you read; in the background it uses a downloaded model below, " +
                                "if you have one."
                        } else {
                            "Ready. Turn on to let Codex use it."
                        }
                    }
                },
                Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodySmall,
            )
            if (state == GeminiNano.State.DOWNLOADABLE) {
                Button(onClick = { nano.download() }, Modifier.padding(top = 8.dp)) { Text("Get Gemini Nano") }
            }
        }
    }
}

@Composable
private fun ModelCard(
    m: ModelInfo,
    state: ModelState,
    selected: Boolean,
    recommended: Boolean,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).animateContentSize(),
        shape = RoundedCornerShape(20.dp),
        colors =
            CardDefaults.cardColors(
                containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
            ),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (state is ModelState.Ready) RadioButton(selected = selected, onClick = onSelect)
                Column(Modifier.weight(1f)) {
                    Text(m.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${mb(m.sizeBytes)} · ${m.minRamGb} GB+ RAM · ${m.license}" + if (recommended) " · Recommended" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(m.description, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium)
            when (state) {
                ModelState.Missing, ModelState.Failed -> {
                    if (state == ModelState.Failed) {
                        Text("The download failed. Try again.", Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.error)
                    }
                    FilledTonalButton(onClick = onDownload, modifier = Modifier.padding(top = 10.dp)) { Text("Download") }
                }

                ModelState.Waiting -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 12.dp))
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Waiting for Wi-Fi…", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = onCancel) { Text("Cancel") }
                    }
                }

                is ModelState.Downloading -> {
                    LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        val eta = if (state.bytesPerSecond > 0) " · ${eta((state.total - state.done) / state.bytesPerSecond)} left" else ""
                        Text(
                            "${mb(state.done)} of ${mb(state.total)} · ${mb(state.bytesPerSecond)}/s$eta",
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        TextButton(onClick = onCancel) { Text("Cancel") }
                    }
                }

                ModelState.Ready -> {
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (selected) "In use" else "Downloaded", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        OutlinedButton(onClick = onDelete) { Text("Delete") }
                    }
                }
            }
        }
    }
}

private fun mb(bytes: Long): String =
    if (bytes >= 1_000_000_000) String.format(Locale.ROOT, "%.2f GB", bytes / 1e9) else "${bytes / 1_000_000} MB"

private fun eta(seconds: Long): String = if (seconds >= 60) "${seconds / 60} min" else "$seconds s"

// ---- Library ---------------------------------------------------------------------------------------------------

@Composable
private fun LibraryPage(
    graph: AppGraph,
    padding: PaddingValues,
) {
    val app by graph.settings.app.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    val folderName =
        remember(app.libraryFolder) {
            app.libraryFolder?.let {
                android.net.Uri
                    .decode(it)
                    .substringAfterLast(':')
                    .ifEmpty { "Selected folder" }
            }
        }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
            if (tree != null) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(tree, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                graph.settings.updateApp { it.copy(libraryFolder = tree.toString()) }
            }
        }
    LazyColumn(contentPadding = padding) {
        item {
            Section("Library folder")
            Text(
                folderName?.let {
                    "Folio adds every EPUB in \"$it\", and new ones each time it opens. Books are copied, so the folder is never changed."
                }
                    ?: "Choose a folder and Folio adds every EPUB in it, and new ones each time it opens.",
                Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                TextButton(onClick = { picker.launch(null) }) { Text(if (folderName == null) "Choose folder" else "Change folder") }
                if (app.libraryFolder != null) {
                    TextButton(onClick = {
                        runCatching {
                            context.contentResolver.releasePersistableUriPermission(
                                android.net.Uri.parse(app.libraryFolder),
                                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                            )
                        }
                        graph.settings.updateApp { it.copy(libraryFolder = null) }
                    }) { Text("Stop using folder") }
                }
            }
        }
        item {
            Section("Your data")
            Text(
                "Books, reading progress and every Codex live only on this phone. When you uninstall, Android asks whether " +
                    "to keep this data so a reinstall picks up where you left off. To move a Codex to another phone, " +
                    "long-press the book and choose \"Back up this Codex\".",
                Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ---- About -----------------------------------------------------------------------------------------------------

private class AboutLink(
    val label: String,
    val detail: String,
    val url: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
)

@OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)
@Composable
private fun AboutPage(padding: PaddingValues) {
    val uri = LocalUriHandler.current
    val scheme = MaterialTheme.colorScheme
    val project =
        listOf(
            AboutLink("Source code", "github.com/Nitesh000/folio", "https://github.com/Nitesh000/folio", Icons.Default.Build),
            AboutLink("Privacy policy", "Folio collects no data", "https://nitesh000.github.io/folio/privacy.html", Icons.Default.Lock),
            AboutLink(
                "Report a problem",
                "Open an issue on GitHub",
                "https://github.com/Nitesh000/folio/issues/new/choose",
                Icons.Default.Warning,
            ),
            AboutLink(
                "Open-source licences",
                "The libraries Folio is built on",
                "https://github.com/Nitesh000/folio/blob/master/NOTICE",
                Icons.Default.Info,
            ),
        )
    LazyColumn(contentPadding = padding) {
        item {
            // Masthead: the mark on an expressive shape, the name, the version.
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clip(RoundedCornerShape(32.dp))
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(scheme.primaryContainer, scheme.primaryContainer.copy(alpha = 0.45f), scheme.surfaceContainerLow),
                        ),
                    ),
            ) {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier
                            .size(112.dp)
                            .clip(
                                androidx.compose.material3.MaterialShapes.Cookie9Sided
                                    .toShape(),
                            ).background(
                                androidx.compose.ui.res
                                    .colorResource(io.github.nitesh000.folio.R.color.folio_ink),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        androidx.compose.foundation.Image(
                            androidx.compose.ui.res
                                .painterResource(io.github.nitesh000.folio.R.drawable.ic_launcher_foreground),
                            contentDescription = null,
                            modifier = Modifier.size(200.dp),
                        )
                    }
                    Text(
                        "Folio ${BuildConfig.VERSION_NAME}",
                        Modifier.padding(top = 16.dp),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        color = scheme.onPrimaryContainer,
                    )
                    Surface(shape = CircleShape, color = scheme.surface.copy(alpha = 0.7f), modifier = Modifier.padding(top = 8.dp)) {
                        Text(
                            "Build ${BuildConfig.VERSION_CODE}",
                            Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        "An EPUB reader for long novels, with a wiki that never spoils. Codex runs on this phone unless you " +
                            "choose an AI provider; Folio collects no data.",
                        Modifier.padding(top = 14.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onPrimaryContainer,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        }
        item {
            // The maker, with the two ways to say thanks.
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = scheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Column(Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // Nitesh000's GitHub picture, in the same Sunny shape the monogram used.
                        androidx.compose.foundation.Image(
                            androidx.compose.ui.res
                                .painterResource(io.github.nitesh000.folio.R.drawable.maker_avatar),
                            contentDescription = "Nitesh000",
                            modifier =
                                Modifier
                                    .size(56.dp)
                                    .clip(
                                        androidx.compose.material3.MaterialShapes.Sunny
                                            .toShape(),
                                    ).background(scheme.tertiaryContainer),
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        )
                        Column(Modifier.padding(start = 14.dp)) {
                            Text("Made by Nitesh000", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Designed and built in the open",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                    androidx.compose.foundation.layout.FlowRow(
                        Modifier.padding(top = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        androidx.compose.material3.Button(onClick = { uri.openUri("https://ko-fi.com/nitesh000") }) {
                            Icon(Icons.Default.Favorite, null, Modifier.size(18.dp))
                            Text("Buy me a coffee", Modifier.padding(start = 8.dp))
                        }
                        androidx.compose.material3.OutlinedButton(onClick = { uri.openUri("https://github.com/Nitesh000") }) {
                            Icon(Icons.Default.Person, null, Modifier.size(18.dp))
                            Text("Nitesh000 on GitHub", Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        }
        item {
            Text(
                "Project",
                Modifier.padding(start = 28.dp, top = 16.dp, bottom = 8.dp),
                style = MaterialTheme.typography.titleSmall,
                color = scheme.primary,
            )
        }
        item {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = scheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                Column(Modifier.padding(vertical = 6.dp)) {
                    project.forEach { link ->
                        Row(
                            Modifier.fillMaxWidth().clickable { uri.openUri(link.url) }.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                Modifier.size(40.dp).clip(CircleShape).background(scheme.secondaryContainer),
                                contentAlignment = Alignment.Center,
                            ) { Icon(link.icon, null, Modifier.size(20.dp), tint = scheme.onSecondaryContainer) }
                            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                Text(link.label, style = MaterialTheme.typography.bodyLarge)
                                Text(link.detail, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = scheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        item {
            Text(
                "© 2026 Nitesh Kumar Tudu · Apache License 2.0",
                Modifier.fillMaxWidth().padding(24.dp),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

// ---- Shared bits -------------------------------------------------------------------------------------------------

@Composable
internal fun Section(text: String) {
    Text(
        text,
        Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
internal fun Toggle(
    label: String,
    detail: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val haptics =
        io.github.nitesh000.folio.ui
            .rememberHaptics()
    val flip = { v: Boolean ->
        haptics.perform(io.github.nitesh000.folio.ui.HapticKind.TICK)
        onChange(v)
    }
    val grouped = LocalInGroup.current
    GroupItem {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { flip(!checked) }
                .padding(horizontal = if (grouped) 16.dp else 20.dp, vertical = if (grouped) 14.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyLarge)
                detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Switch(checked = checked, onCheckedChange = flip, modifier = Modifier.padding(start = 12.dp))
        }
    }
}

/** Haptic strength, 1 to 10, with words at the ends so the number means something. */
@Composable
private fun HapticStrength(
    strength: Int,
    onChange: (Int) -> Unit,
) {
    val max = io.github.nitesh000.folio.ui.Haptics.MAX
    val word =
        when (strength) {
            in 1..3 -> "Light"
            in 4..7 -> "Medium"
            else -> "Strong"
        }
    GroupItem {
        HapticStrengthBody(strength, word, max, onChange)
    }
}

@Composable
private fun HapticStrengthBody(
    strength: Int,
    word: String,
    max: Int,
    onChange: (Int) -> Unit,
) {
    Column(Modifier.padding(horizontal = if (LocalInGroup.current) 16.dp else 20.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Strength", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(
                "$word · $strength of $max",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        androidx.compose.material3.Slider(
            value = strength.toFloat(),
            onValueChange = { v -> v.toInt().coerceIn(1, max).let { if (it != strength) onChange(it) } },
            valueRange = 1f..max.toFloat(),
            steps = max - 2,
        )
        Row {
            Text(
                "Light",
                Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("Strong", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun <T> Segmented(
    options: List<Pair<T, String>>,
    selected: T,
    onPick: (T) -> Unit,
) {
    val haptics =
        io.github.nitesh000.folio.ui
            .rememberHaptics()
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
        options.forEachIndexed { i, (value, name) ->
            SegmentedButton(
                selected = value == selected,
                onClick = {
                    if (value != selected) haptics.perform(io.github.nitesh000.folio.ui.HapticKind.TICK)
                    onPick(value)
                },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
            ) { Text(name) }
        }
    }
}
