@file:OptIn(ExperimentalReadiumApi::class)

package io.github.nitesh000.folio.ui.reader

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.ActionMode
import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.commitNow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.github.nitesh000.codex.epub.Paragraphs
import io.github.nitesh000.codex.model.Position
import io.github.nitesh000.folio.BuildConfig
import io.github.nitesh000.folio.FolioApp
import io.github.nitesh000.folio.data.NameMarking
import io.github.nitesh000.folio.data.ReaderPrefs
import io.github.nitesh000.folio.reader.palette
import io.github.nitesh000.folio.reader.toEpub
import io.github.nitesh000.folio.ui.HapticKind
import io.github.nitesh000.folio.ui.Haptics
import io.github.nitesh000.folio.ui.theme.FolioTheme
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.readium.r2.navigator.DecorableNavigator
import org.readium.r2.navigator.Decoration
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.input.InputListener
import org.readium.r2.navigator.input.TapEvent
import org.readium.r2.navigator.util.DirectionalNavigationAdapter
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.services.locateProgression
import org.readium.r2.shared.util.AbsoluteUrl
import org.readium.r2.shared.util.mediatype.MediaType

/**
 * The reader: Readium's EPUB navigator with a light Compose layer on top for the chrome and sheets.
 *
 * The navigator is created only once the book has been opened, by a fragment factory that the activity installs
 * before `super.onCreate` whenever the view model already holds the book (rotation, dark mode change).
 */
class ReaderActivity :
    AppCompatActivity(),
    EpubNavigatorFragment.Listener {
    private val vm: ReaderViewModel by viewModels()
    private val chrome = MutableStateFlow(false)
    private var navigator: EpubNavigatorFragment? = null
    private var tapAdapter: DirectionalNavigationAdapter? = null
    private var markedChapter = -1
    private var pages: View? = null

    /** Fades the page in once it's drawn in the right colours (or after a short wait, whatever happens). */
    private fun revealPages() {
        val v = pages ?: return
        if (v.alpha >= 1f) return
        trace("reveal")
        v.post {
            v
                .animate()
                .alpha(1f)
                .setDuration(PAGE_FADE_MS)
                .start()
        }
    }

    override fun onStart() {
        super.onStart()
        // On screen again: Gemini Nano may run (Android only lets it serve visible apps).
        val codex = (application as FolioApp).graph.codex
        codex.onForeground()
        lifecycleScope.launch { if (!codex.nano.ready) codex.nano.refresh() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        vm.setSystemDark(
            (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES,
        )
        // The page's own colour from the very first frame, before the book or the navigator exist.
        window.decorView.setBackgroundColor(
            vm.prefs.value
                .palette()
                .background,
        )
        val ready = vm.state.value as? ReaderState.Ready
        if (ready != null) supportFragmentManager.fragmentFactory = factory(ready)
        enableEdgeToEdge()
        // Without the book in memory (first launch or after process death) the old fragment can't be rebuilt.
        super.onCreate(if (ready != null) savedInstanceState else null)
        val bookId = intent.getStringExtra(EXTRA_BOOK) ?: return finish()
        vm.load(bookId)

        val root =
            FrameLayout(this).apply {
                setBackgroundColor(
                    vm.prefs.value
                        .palette()
                        .background,
                )
            }
        // The page stays hidden until the navigator has laid it out in the theme's colours: a WebView paints
        // white before its styles load, which is a flash in a dark room.
        pages =
            FragmentContainerView(this).apply {
                id = CONTAINER_ID
                alpha = 0f
            }
        root.addView(pages, MATCH)
        lifecycleScope.launch {
            kotlinx.coroutines.delay(PAGE_REVEAL_FALLBACK_MS)
            revealPages()
        }
        root.addView(
            ComposeView(this).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    val prefs by vm.prefs.collectAsState()
                    val app by (application as FolioApp)
                        .graph.settings.app
                        .collectAsState()
                    FolioTheme(
                        dark = prefs.palette().dark,
                        accent = app.accent,
                        palette = app.palette,
                        pureBlack = app.pureBlack,
                        codexParagraphs = app.codexParagraphs,
                    ) {
                        ReaderOverlay(
                            vm = vm,
                            chromeVisible = chrome,
                            onGoTo = { link ->
                                navigator?.go(link, animated = false)
                                chrome.value = false
                            },
                            onGoToLocator = ::goToHit,
                            onGoToProgression = ::goToProgression,
                            onClose = ::finish,
                        )
                    }
                }
            },
            MATCH,
        )
        setContentView(root)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { vm.state.collect { if (it is ReaderState.Ready) attach(it) } }
                launch { vm.prefs.collect(::applyPrefs) }
                launch { chrome.collect(::showSystemBars) }
            }
        }
    }

    private fun factory(ready: ReaderState.Ready) =
        EpubNavigatorFactory(ready.publication).createFragmentFactory(
            // No saved locator after "Set reading position": start at that chapter.
            initialLocator =
                ready.book.locatorJson?.let { Locator.fromJSON(JSONObject(it)) }
                    ?: ready.chapters
                        .linkOf(ready.book.position.chapter)
                        ?.let { ready.publication.locatorFromLink(it) },
            initialPreferences = vm.prefs.value.toEpub(),
            listener = this,
            paginationListener =
                object : EpubNavigatorFragment.PaginationListener {
                    override fun onPageLoaded() {
                        revealPages()
                        pinWhileSelecting()
                        // The page's web view is new with each chapter; it takes the reading rate too.
                        applyRefresh()
                    }
                },
            configuration =
                EpubNavigatorFragment.Configuration {
                    selectionActionModeCallback = selectionCallback
                },
        )

    private fun attach(ready: ReaderState.Ready) {
        if (navigator != null) return
        val existing = supportFragmentManager.findFragmentByTag(NAV_TAG) as? EpubNavigatorFragment
        val nav =
            existing ?: run {
                supportFragmentManager.fragmentFactory = factory(ready)
                supportFragmentManager.commitNow {
                    add(CONTAINER_ID, EpubNavigatorFragment::class.java, Bundle(), NAV_TAG)
                }
                supportFragmentManager.findFragmentByTag(NAV_TAG) as EpubNavigatorFragment
            }
        navigator = nav
        tapAdapter = DirectionalNavigationAdapter(nav, animatedTransition = true)
        nav.addInputListener(
            object : InputListener {
                override fun onTap(event: TapEvent): Boolean {
                    trace("tap")
                    if (vm.prefs.value.tapZonesTurnPages && !chrome.value && tapAdapter?.onTap(event) == true) return true
                    chrome.value = !chrome.value
                    return true
                }
            },
        )
        nav.addDecorationListener(
            NAMES,
            object : DecorableNavigator.Listener {
                override fun onDecorationActivated(event: DecorableNavigator.OnActivatedEvent): Boolean {
                    val entity = event.decoration.extras["entity"] as? String ?: return false
                    val chapter = (event.decoration.extras["chapter"] as? Number)?.toInt() ?: return false
                    val paragraph = (event.decoration.extras["paragraph"] as? Number)?.toInt() ?: 0
                    vm.openEntry(entity, Position(chapter, paragraph))
                    return true
                }
            },
        )
        nav.addDecorationListener(
            HIGHLIGHTS,
            object : DecorableNavigator.Listener {
                override fun onDecorationActivated(event: DecorableNavigator.OnActivatedEvent): Boolean {
                    vm.editAnnotation(
                        event.decoration.id
                            .removePrefix("a")
                            .toLongOrNull() ?: return false,
                    )
                    return true
                }
            },
        )
        trackPosition(nav, ready)
    }

    @OptIn(FlowPreview::class)
    private fun trackPosition(
        nav: EpubNavigatorFragment,
        ready: ReaderState.Ready,
    ) {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    nav.currentLocator.debounce(POSITION_DEBOUNCE_MS).collect { locator ->
                        trace("moved")
                        // Reading on into another chapter ends any selection left behind.
                        if (selecting && !menuOpen && selectionHref != null && locator.href.toString() != selectionHref) releaseSelection()
                        pinWhileSelecting()
                        val chapter = ready.chapters.chapterOf(locator.href) ?: return@collect
                        val paragraph =
                            nav
                                .evaluateJavascript(Paragraphs.POSITION_SCRIPT)
                                ?.trim('"')
                                ?.toIntOrNull()
                                ?.coerceAtLeast(0) ?: 0
                        vm.onMoved(locator.toJSON().toString(), Position(chapter, paragraph), locator.locations.totalProgression ?: 0.0)
                    }
                }
                // The reader's highlights; a highlight with a note is drawn "active" (a little stronger).
                launch {
                    combine(vm.annotations, vm.prefs.map { it.palette().dark }.distinctUntilChanged()) { list, dark -> list to dark }
                        .collect { (list, dark) ->
                            val decorations =
                                list.mapNotNull { a ->
                                    val locator =
                                        runCatching { Locator.fromJSON(JSONObject(a.locator)) }.getOrNull() ?: return@mapNotNull null
                                    val tint = if (dark) a.color.dark else a.color.light
                                    Decoration("a${a.id}", locator, Decoration.Style.Highlight(tint, isActive = a.note != null))
                                }
                            trace("highlights")
                            nav.applyDecorations(decorations, HIGHLIGHTS)
                        }
                }
                // Re-mark names when the chapter changes, Codex finishes a chapter or the marking style changes.
                launch {
                    combine(
                        vm.position.map { it.chapter }.distinctUntilChanged(),
                        vm.status.map { it.processed }.distinctUntilChanged(),
                        vm.prefs.map { it.nameMarking to it.palette().dark }.distinctUntilChanged(),
                    ) { chapter, _, marking -> chapter to marking }
                        .collect { (chapter, marking) -> markNames(nav, ready, chapter, marking.first, marking.second) }
                }
            }
        }
    }

    private suspend fun markNames(
        nav: EpubNavigatorFragment,
        ready: ReaderState.Ready,
        chapter: Int,
        marking: NameMarking,
        dark: Boolean,
    ) {
        if (marking == NameMarking.OFF) {
            nav.applyDecorations(emptyList(), NAMES)
            markedChapter = -1
            return
        }
        val link = ready.chapters.linkOf(chapter) ?: return
        val tint = if (dark) 0x99E0B25C.toInt() else 0x80B07A1E.toInt()
        val style =
            if (marking == NameMarking.HIGHLIGHT) Decoration.Style.Highlight(tint) else Decoration.Style.Underline(tint)
        val href = link.url()
        val type = link.mediaType ?: MediaType.XHTML
        val decorations =
            vm.marks(chapter).mapIndexed { i, m ->
                Decoration(
                    id = "n$chapter-$i",
                    locator = Locator(href, type, text = Locator.Text(before = m.before, highlight = m.text, after = m.after)),
                    style = style,
                    extras = mapOf("entity" to m.entityId, "chapter" to chapter, "paragraph" to m.paragraph),
                )
            }
        trace("names")
        nav.applyDecorations(decorations, NAMES)
        markedChapter = chapter
    }

    /**
     * In page mode a chapter is a row of columns, one per page. Drag a selection past a page's last line and it
     * reaches into the next page's column, so the web view scrolls across to show it, and back: the page flickers
     * for as long as the finger stays there. While a selection is open the page keeps its place (in scroll mode
     * nothing moves sideways, so this changes nothing there).
     */
    private fun pinWhileSelecting() {
        val nav = navigator ?: return
        lifecycleScope.launch { runCatching { nav.evaluateJavascript(pinScript(pinSelectionScroll)) } }
        guardWebViews()
    }

    /**
     * In page mode Readium's web view turns pages by following the finger sideways, except while it knows a
     * selection is open. It learns that from the page's script, a moment late, and forgets it whenever the selection
     * collapses for an instant as a handle moves; in those moments a handle drag moved the whole page and snapped it
     * back, over and over. While Folio's selection menu is up, every touch first tells the web view a selection is
     * open, so moving a handle only ever moves the handle.
     */
    private val selectionGuard =
        View.OnTouchListener { v, _ ->
            if (selecting && guardSelections) holdSelection(v)
            false
        }

    /** The web views Folio has told a selection is open, so it can take that back once the selection is over. */
    private val held: MutableSet<View> = java.util.Collections.newSetFromMap(java.util.WeakHashMap())

    private fun guardWebViews() {
        fun walk(v: View) {
            if (v is android.webkit.WebView) v.setOnTouchListener(selectionGuard)
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        navigator?.view?.let(::walk)
    }

    /** Only ever the web view being touched: a chapter told this without a selection of its own would ignore swipes. */
    private fun holdSelection(v: View) {
        val set = selectingSetter(v.javaClass) ?: return
        if (runCatching { set.invoke(v, true) }.isSuccess) held += v
    }

    /** For the device checks: where the page is, what Folio holds, and what each web view thinks of the selection. */
    @androidx.annotation.VisibleForTesting
    suspend fun debugState(): String {
        val page =
            runCatching {
                navigator?.evaluateJavascript(
                    "(function(){var e=document.scrollingElement||document.documentElement;var s=window.getSelection();" +
                        "return JSON.stringify({x:e.scrollLeft,w:e.scrollWidth,cw:e.clientWidth,y:e.scrollTop,h:e.scrollHeight," +
                        "sel:!!(s&&!s.isCollapsed),pin:window.__folioPinOn===true});})()",
                )
            }.getOrNull()
        val views = ArrayList<String>()

        fun walk(v: View) {
            if (v is android.webkit.WebView) {
                val flag =
                    runCatching {
                        v.javaClass.superclass
                            ?.declaredFields
                            ?.firstOrNull { it.name == "isSelecting" }
                            ?.apply { isAccessible = true }
                            ?.getBoolean(v)
                    }.getOrNull()
                views += "scrollX=${v.scrollX} shown=${v.isShown} selecting=$flag"
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        navigator?.view?.let(::walk)
        val href = navigator?.currentLocator?.value?.href
        return "href=$href page=$page folioSelecting=$selecting menu=$menuOpen held=${held.size} views=$views"
    }

    /** What 0.1.10 did, for the device checks to show it: every loaded chapter told, and never told otherwise. */
    private fun holdEveryViewOnce() {
        fun walk(v: View) {
            if (v is android.webkit.WebView) selectingSetter(v.javaClass)?.let { runCatching { it.invoke(v, true) } }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        navigator?.view?.let(::walk)
    }

    /** The selection is over: every web view Folio held goes back to turning pages. */
    private fun releaseSelection() {
        selecting = false
        releaseJob?.cancel()
        val views = held.toList()
        held.clear()
        if (views.isNotEmpty()) trace("released ${views.size}")
        views.forEach { v -> selectingSetter(v.javaClass)?.let { runCatching { it.invoke(v, false) } } }
    }

    private var releaseJob: kotlinx.coroutines.Job? = null
    private var menuOpen = false
    private var selectionHref: String? = null

    private fun applyPrefs(prefs: ReaderPrefs) {
        trace("prefs")
        navigator?.submitPreferences(prefs.toEpub())
        if (prefs.keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        val dark = prefs.palette().dark
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
        window.decorView.setBackgroundColor(prefs.palette().background)
        showSystemBars(chrome.value)
    }

    /**
     * "Let the screen slow down while reading". A still page should cost the screen nothing, so Folio draws no frames
     * while a page just sits there; on that, a variable-rate (LTPO) screen drops on its own as far as the phone allows
     * (1 Hz on some). On Android 15 and later Folio also tells the system, once the page has been left alone for a
     * few seconds, that what's on screen needs few frames, and takes that back the moment the page is touched, so page
     * turns stay smooth. Folio never pins such a screen to one of its fixed modes: that holds it at that rate (60 Hz on
     * most 120 Hz phones) and stops it going lower. Below Android 15, where there is no such hint, the option picks the
     * screen's slowest mode while just the page shows. Menus and sheets always get full speed. Android only lets apps
     * ask; how low a screen goes is up to the phone.
     */
    private fun applyRefresh() {
        val low = vm.prefs.value.lowRefresh && !chrome.value
        val attrs = window.attributes
        var asked = "default"
        val wanted =
            if (low && android.os.Build.VERSION.SDK_INT < 35) {
                val display = if (android.os.Build.VERSION.SDK_INT >= 30) display else null

                @Suppress("DEPRECATION")
                val screen = display ?: windowManager.defaultDisplay
                val current = screen.mode
                screen.supportedModes
                    .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
                    .minByOrNull { it.refreshRate }
                    ?.also { asked = "mode ${it.refreshRate}" }
                    ?.modeId ?: 0
            } else {
                0
            }
        if (attrs.preferredDisplayModeId != wanted) {
            attrs.preferredDisplayModeId = wanted
            window.attributes = attrs
        }
        if (android.os.Build.VERSION.SDK_INT >= 35) {
            val idle = low && SystemClock.uptimeMillis() - lastTouch >= IDLE_MS
            if (low && !idle) refreshHandler.postAtTime(refreshTick, lastTouch + IDLE_MS)
            val rate = if (idle) View.REQUESTED_FRAME_RATE_CATEGORY_LOW else View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
            if (rate != votedRate) {
                votedRate = rate

                fun mark(v: View) {
                    v.requestedFrameRate = rate
                    if (v is ViewGroup) for (i in 0 until v.childCount) mark(v.getChildAt(i))
                }
                mark(window.decorView)
            }
            if (idle) asked = "low"
        }
        trace("refresh $asked")
    }

    private var lastTouch = 0L
    private var votedRate = View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
    private val refreshHandler by lazy { android.os.Handler(mainLooper) }
    private val refreshTick = Runnable { applyRefresh() }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        lastTouch = SystemClock.uptimeMillis()
        if (android.os.Build.VERSION.SDK_INT >= 35 && votedRate != View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT) applyRefresh()
        return super.dispatchTouchEvent(ev)
    }

    private fun showSystemBars(show: Boolean) {
        trace("bars $show")
        applyRefresh()
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (show || !vm.prefs.value.fullscreen) {
            controller.show(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    /** Jumps to [locator]; with [mark] (a search match) it stays highlighted until the next search. */
    private fun goToHit(
        locator: Locator,
        mark: Boolean,
    ) {
        val nav = navigator ?: return
        chrome.value = false
        lifecycleScope.launch {
            nav.go(locator, animated = false)
            if (!mark) return@launch
            val tint =
                if (vm.prefs.value
                        .palette()
                        .dark
                ) {
                    0x99E0B25C.toInt()
                } else {
                    0x80F2C14E.toInt()
                }
            nav.applyDecorations(listOf(Decoration("hit", locator, Decoration.Style.Highlight(tint))), SEARCH)
        }
    }

    private fun goToProgression(progression: Double) {
        val nav = navigator ?: return
        val ready = vm.state.value as? ReaderState.Ready ?: return
        lifecycleScope.launch {
            val locator = ready.publication.locateProgression(progression) ?: return@launch
            nav.go(locator, animated = false)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val nav = navigator
        if (nav != null && vm.prefs.value.volumeKeysTurnPages && !chrome.value) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    if (event.action == KeyEvent.ACTION_DOWN) nav.goForward(animated = true)
                    return true
                }

                KeyEvent.KEYCODE_VOLUME_UP -> {
                    if (event.action == KeyEvent.ACTION_DOWN) nav.goBackward(animated = true)
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onExternalLinkActivated(url: AbsoluteUrl) {
        if (!url.isHttp) return
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url.toString()))) }
    }

    private val haptics by lazy { Haptics(applicationContext) }

    /** A selection is open (its menu may be hidden for a moment while a handle moves). */
    private var selecting = false

    private fun copy(text: String) {
        val clipboard = getSystemService(android.content.ClipboardManager::class.java) ?: return
        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Folio", text.trim()))
        // Android 13 and later show their own note when something is copied.
        if (android.os.Build.VERSION.SDK_INT < 33) {
            android.widget.Toast
                .makeText(this, "Copied", android.widget.Toast.LENGTH_SHORT)
                .show()
        }
    }

    /** The phone's web search for [text], or a browser if nothing answers it. */
    private fun searchWeb(text: String) {
        val query = text.trim().take(MAX_QUERY)
        val search = Intent(Intent.ACTION_WEB_SEARCH).putExtra(android.app.SearchManager.QUERY, query)
        val started = runCatching { startActivity(search) }.isSuccess
        if (!started) {
            val url = "https://www.google.com/search?q=" + java.net.URLEncoder.encode(query, "UTF-8")
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
        }
    }

    /** Adds Folio's own actions to the text selection menu. */
    private val selectionCallback =
        object : ActionMode.Callback {
            override fun onCreateActionMode(
                mode: ActionMode,
                menu: Menu,
            ): Boolean {
                trace("menu")
                // A new selection buzzes like any long press; the menu coming back after a handle is moved doesn't.
                if (!selecting) {
                    selecting = true
                    haptics.perform(HapticKind.LONG_PRESS)
                }
                menuOpen = true
                releaseJob?.cancel()
                selectionHref =
                    navigator
                        ?.currentLocator
                        ?.value
                        ?.href
                        ?.toString()
                guardWebViews()
                if (holdEveryView) holdEveryViewOnce()
                menu.add(Menu.NONE, MENU_HIGHLIGHT, 0, "Highlight")
                menu.add(Menu.NONE, MENU_NOTE, 1, "Note")
                menu.add(Menu.NONE, MENU_CODEX, 2, "Codex")
                menu.add(Menu.NONE, MENU_DEFINE, 3, "Define")
                menu.add(Menu.NONE, MENU_COPY, 4, "Copy")
                menu.add(Menu.NONE, MENU_WEB, 5, "Search web")
                return true
            }

            override fun onPrepareActionMode(
                mode: ActionMode,
                menu: Menu,
            ) = false

            override fun onActionItemClicked(
                mode: ActionMode,
                item: MenuItem,
            ): Boolean {
                if (item.itemId !in listOf(MENU_CODEX, MENU_HIGHLIGHT, MENU_NOTE, MENU_DEFINE, MENU_COPY, MENU_WEB)) return false
                releaseSelection()
                lifecycleScope.launch {
                    val locator = navigator?.currentSelection()?.locator
                    navigator?.clearSelection()
                    mode.finish()
                    if (locator == null) return@launch
                    when (item.itemId) {
                        MENU_HIGHLIGHT -> {
                            vm.highlight(locator, withNote = false)
                        }

                        MENU_NOTE -> {
                            vm.highlight(locator, withNote = true)
                        }

                        MENU_DEFINE -> {
                            locator.text.highlight
                                ?.takeIf { it.isNotBlank() }
                                ?.let(vm::define)
                        }

                        MENU_COPY -> {
                            locator.text.highlight
                                ?.takeIf { it.isNotBlank() }
                                ?.let(::copy)
                        }

                        MENU_WEB -> {
                            locator.text.highlight
                                ?.takeIf { it.isNotBlank() }
                                ?.let(::searchWeb)
                        }

                        else -> {
                            locator.text.highlight
                                ?.takeIf { it.isNotBlank() }
                                ?.let(vm::lookup)
                        }
                    }
                }
                return true
            }

            override fun onDestroyActionMode(mode: ActionMode) {
                trace("menu gone")
                menuOpen = false
                // The menu also goes while a handle is being dragged; the selection is over only once it's gone.
                // Keep looking until it is (or the menu is back, whose own end looks again).
                releaseJob?.cancel()
                releaseJob =
                    lifecycleScope.launch {
                        val until = SystemClock.uptimeMillis() + SELECTION_WATCH_MS
                        while (true) {
                            kotlinx.coroutines.delay(SELECTION_GONE_MS)
                            if (menuOpen) return@launch
                            if (navigator?.currentSelection() == null || SystemClock.uptimeMillis() > until) break
                        }
                        releaseSelection()
                    }
            }
        }

    companion object {
        private const val PAGE_REVEAL_FALLBACK_MS = 2_500L
        private const val PAGE_FADE_MS = 160L

        private const val EXTRA_BOOK = "book"
        private const val NAV_TAG = "navigator"
        private const val NAMES = "codex-names"
        private const val SEARCH = "search"
        private const val MENU_CODEX = 0xC0DE
        private const val MENU_HIGHLIGHT = 0xC0DF
        private const val MENU_NOTE = 0xC0E0
        private const val MENU_DEFINE = 0xC0E1
        private const val MENU_COPY = 0xC0E2
        private const val MENU_WEB = 0xC0E3
        private const val SELECTION_GONE_MS = 400L

        /** However the selection ends, after this long without the menu the page turns again. */
        private const val SELECTION_WATCH_MS = 20_000L
        private const val MAX_QUERY = 200

        /** How long a page is left alone before Folio tells the system it needs few frames. */
        private const val IDLE_MS = 3_000L

        private var setter: Pair<Class<*>, java.lang.reflect.Method?>? = null

        /**
         * Readium's (internal) `isSelecting` setter on its web view, found once by name; null if a Readium update
         * renamed it, and then nothing changes (the page behaves as Readium alone makes it).
         */
        private fun selectingSetter(type: Class<*>): java.lang.reflect.Method? {
            setter?.let { (t, m) -> if (t == type) return m }
            var c: Class<*>? = type
            var found: java.lang.reflect.Method? = null
            while (c != null && found == null) {
                found =
                    c.declaredMethods.firstOrNull {
                        it.name.startsWith("setSelecting") && it.parameterTypes.contentEquals(arrayOf(Boolean::class.javaPrimitiveType))
                    }
                c = c.superclass
            }
            found?.isAccessible = true
            setter = type to found
            trace(if (found != null) "guard ready" else "guard missing")
            return found
        }

        /** Off only in the device checks, to show what the page does without it. */
        @androidx.annotation.VisibleForTesting
        @Volatile
        var guardSelections = true

        /** On only in the device checks: 0.1.10's selection guard, which left pages unable to turn. */
        @androidx.annotation.VisibleForTesting
        @Volatile
        var holdEveryView = false

        /** Off only in the device checks, to show what the page does without it. */
        @androidx.annotation.VisibleForTesting
        @Volatile
        var pinSelectionScroll = true

        /** Keeps the page from scrolling sideways while a selection is open; [on] false lifts it. Safe to run again. */
        internal fun pinScript(on: Boolean): String =
            """
            (function () {
              window.__folioPinOn = $on;
              if (window.__folioPin) return "ok";
              window.__folioPin = true;
              var pinned = null;
              function el() { return document.scrollingElement || document.documentElement; }
              document.addEventListener("selectionchange", function () {
                var s = window.getSelection();
                var open = s && !s.isCollapsed;
                if (open && pinned === null) pinned = el().scrollLeft;
                if (!open) pinned = null;
              });
              window.addEventListener("scroll", function () {
                if (!window.__folioPinOn || pinned === null) return;
                var s = window.getSelection();
                if (!s || s.isCollapsed) { pinned = null; return; }
                if (el().scrollLeft !== pinned) el().scrollLeft = pinned;
              }, { passive: true });
              return "ok";
            })();
            """.trimIndent()

        private const val HIGHLIGHTS = "highlights"
        private const val POSITION_DEBOUNCE_MS = 400L
        private val CONTAINER_ID = View.generateViewId()
        private val MATCH = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)

        fun intent(
            context: Context,
            bookId: String,
        ): Intent = Intent(context, ReaderActivity::class.java).putExtra(EXTRA_BOOK, bookId)
    }
}

/** What the reader does, in debug builds, for the device checks to read back from logcat. */
private fun trace(event: String) {
    if (BuildConfig.DEBUG) Log.d("FolioReader", event)
}
