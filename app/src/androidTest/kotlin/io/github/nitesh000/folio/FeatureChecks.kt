package io.github.nitesh000.folio

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import io.github.nitesh000.codex.model.Position
import io.github.nitesh000.folio.codex.CodexControlReceiver
import io.github.nitesh000.folio.codex.CodexHold
import io.github.nitesh000.folio.codex.cloud.ProviderNotice
import io.github.nitesh000.folio.codex.cloud.Providers
import io.github.nitesh000.folio.data.Book
import io.github.nitesh000.folio.data.CloudSlot
import io.github.nitesh000.folio.data.CodexEngine
import io.github.nitesh000.folio.data.Dictionary
import io.github.nitesh000.folio.data.NameMarking
import io.github.nitesh000.folio.data.ThemeMode
import io.github.nitesh000.folio.ui.FolioActivity
import io.github.nitesh000.folio.ui.reader.ReaderActivity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.concurrent.thread
import kotlin.random.Random

/**
 * End-to-end checks of the reader features on an emulator (see .github/workflows/device-checks.yml): search in
 * a 650-chapter novel, highlights and notes, the dictionary download, the Codex names button, and Codex with an
 * API-key provider (a small OpenAI-compatible server inside the test stands in for the provider).
 *
 * Every step runs even when an earlier one fails; results, timings and screenshots go to files/checks.
 */
@RunWith(AndroidJUnit4::class)
class FeatureChecks {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(inst)
    private val context = inst.targetContext
    private val graph = (context.applicationContext as FolioApp).graph
    private val out = File(context.getExternalFilesDir(null), "checks").apply { mkdirs() }
    private val report = StringBuilder()
    private val failures = ArrayList<String>()

    @Test
    fun features() =
        runBlocking {
            graph.settings.updateApp { it.copy(themeMode = ThemeMode.LIGHT, onlyWhileCharging = false, codexEngine = CodexEngine.PHONE) }
            step("empty pages are centred alike; Settings in groups") { emptyAndSettings() }
            val book = step("import a 650-chapter novel") { importNovel() } ?: return@runBlocking finish()
            graph.library.setPosition(book, 2)
            step("Codex is off until started, one book at a time") { offByDefault(book) }
            step("palettes recolour the app; the app icon changes on the launcher") { palettesAndIcons() }
            openReader(book)
            step("search: a word that occurs once, in chapter 600") { searchOnce(book) }
            step("search: a common word stops at 300 matches") { searchCommon() }
            step("Codex names button") { namesToggle() }
            step("chapter list: type to find a chapter") { chapterFilter(book) }
            step("selecting text: the page holds still") { steadySelection("plain") }
            step("selecting text in dark mode, and in scroll mode: the page holds still") { selectionDarkAndScroll(book) }
            step("selecting down past a page's last line: the page holds still") { selectionToCorner(book) }
            step("a selection Readium lost track of for an instant: a drag doesn't move the page") { lostSelection(book) }
            step("selection menu: Copy and Search web") { copyAndSearch() }
            step("reading on through the next chapters turns pages (no selection)") { readOn(book, selectFirst = false) }
            step("0.1.10's selection guard, for the record: reading on after a selection") { readOnOld(book) }
            step("after a selection, reading on through the next chapters still turns pages") { readOn(book, selectFirst = true) }
            step("slowing the screen while reading: asked for while just the page shows, full speed with the menus") { lowRefresh(book) }
            step("a still page draws no frames, so a variable-rate screen can drop as low as it goes") { stillFrames(book) }
            step("highlight, tap it, add a note, remove it") { highlightAndTap(book) }
            step("Note from the selection menu, notes list, remove") { noteFromMenu(book) }
            step("dictionary: download and define") { dictionary() }
            step("Codex with an API key: daily quota pauses it, it resumes by itself") { codexWithKey(book) }
            step("Improve this entry: the reader's note, the passages read again, the notes replaced") { improveEntry(book) }
            step("Codex controls: Pause holds through automatic starts, Resume, Stop keeps what's built, Start") {
                codexControls(book)
            }
            step("selecting text while Codex reads ahead and names are marked: the page holds still") { selectionWhileCodexRuns(book) }
            step("fallback providers: the main one at its daily limit, the next carries on, one notice") { fallbackProviders(book) }
            step("dark mode: the reader is dark from its first frame") { darkFirstFrame(book) }
            finish()
        }

    // Search

    private suspend fun searchOnce(book: Book) {
        val target = book.storyStart + UNIQUE_CHAPTER - 1
        // Opening the book builds its search index in the background, once; searches then read the index.
        val started = System.currentTimeMillis()
        check(poll(600) { graph.textIndex.isReady(book.id).takeIf { it } } != null) { "the search index wasn't built" }
        note("search index ready ${(System.currentTimeMillis() - started) / 1000}s after the check began")
        val ms = search(UNIQUE, done = By.text("In the text: 1"), timeoutSeconds = 300)
        shot("search-once")
        note("found in $ms ms")
        val hit = device.findObjects(By.textContains(UNIQUE)).firstOrNull { it.className != "android.widget.EditText" }
        check(hit != null) { "no hit row" }
        hit.click()
        val reached =
            poll(20) {
                graph.library
                    .book(book.id)!!
                    .position.chapter
                    .takeIf { it == target }
            }
        Thread.sleep(2_000)
        shot("search-hit-page")
        check(
            reached != null,
        ) { "after tapping the hit the reader is at chapter ${graph.library.book(book.id)!!.position.chapter}, not $target" }
    }

    private fun searchCommon() {
        val ms = search(COMMON, done = By.textStartsWith("First 300 matches"), timeoutSeconds = 300)
        note("300 matches in $ms ms")
        shot("search-common")
        device.pressBack()
        settle()
    }

    /** Opens the search sheet, searches the whole book for [query] and waits for [done]; returns milliseconds taken. */
    private fun search(
        query: String,
        done: BySelector,
        timeoutSeconds: Int,
    ): Long {
        showOverlay()
        tap(By.desc("Search the book"))
        val field = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 5_000) ?: error("no search field")
        field.text = query
        // On a busy emulator a tap can land while the keyboard is still moving the sheet; tap again until the link goes.
        val link = By.textStartsWith("Search the whole book for")
        var started = false
        repeat(4) {
            if (!started) {
                tap(link)
                started = device.wait(Until.gone(link), 10_000)
            }
        }
        check(started) { "the search never started" }
        val start = SystemClock.elapsedRealtime()
        check(device.wait(Until.hasObject(done), timeoutSeconds * 1_000L)) {
            shot("search-timeout-$query")
            "\"$query\" not finished in ${timeoutSeconds}s"
        }
        return SystemClock.elapsedRealtime() - start
    }

    // Codex names

    private fun namesToggle() {
        showOverlay()
        tap(By.desc("Hide Codex names"))
        check(device.wait(Until.hasObject(By.text("Codex names hidden")), 3_000)) { "no note saying the names are hidden" }
        shot("names-toast")
        check(device.wait(Until.hasObject(By.desc("Show Codex names")), 3_000)) { "button didn't switch to Show" }
        check(graph.settings.reader.value.nameMarking == NameMarking.OFF) { "names still on: ${graph.settings.reader.value.nameMarking}" }
        shot("names-off")
        tap(By.desc("Show Codex names"))
        // The second toast can hold up the accessibility tree for a moment; the setting is what counts.
        val back =
            runBlocking {
                withTimeoutOrNull(6_000) { graph.settings.reader.first { it.nameMarking != NameMarking.OFF } }
            }
        check(back != null) { "names didn't come back" }
        check(device.wait(Until.hasObject(By.desc("Hide Codex names")), 6_000)) { "button didn't switch back" }
        hideOverlay()
    }

    // Contents

    private suspend fun chapterFilter(book: Book) {
        showOverlay()
        tap(By.desc("Contents"))
        val field = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 5_000) ?: error("no filter field in the contents")
        field.text = "600"
        check(device.wait(Until.hasObject(By.text("Chapter 600")), 15_000)) { "Chapter 600 not in the filtered list" }
        check(device.wait(Until.gone(By.text("Chapter 1")), 3_000)) { "the list didn't narrow" }
        val count = device.wait(Until.findObject(By.textEndsWith(" chapters")), 5_000)?.text
        note("count line: $count")
        check(count?.startsWith("1 of ") == true) { "no match count (found \"$count\")" }
        device.pressBack() // the keyboard
        settle()
        shot("contents-filter")
        tap(By.text("Chapter 600"))
        val target = book.storyStart + UNIQUE_CHAPTER - 1
        check(
            poll(15) {
                graph.library
                    .book(book.id)
                    ?.position
                    ?.chapter
                    ?.takeIf { it >= target }
            } != null,
        ) { "didn't open chapter 600" }
        graph.library.setPosition(graph.library.book(book.id)!!, 2)
        openReader(graph.library.book(book.id)!!)
    }

    // Highlights and notes

    /**
     * Long-presses a word, holds the selection, then long-presses again and drags to make it longer, grabbing frames
     * all the while. A selection changes a few lines; a page that flickers changes most of the screen, again and
     * again. The reader's own trace (debug builds) says what it did meanwhile.
     */
    private fun steadySelection(
        name: String,
        toCorner: Boolean = false,
        strict: Boolean = true,
    ): Int {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        // Android's one-time "Viewing full screen" notice takes every touch until it's gone.
        device.findObject(By.text("Got it"))?.click()
        settle()
        automation.executeShellCommand("logcat -c").close()
        hideOverlay()
        val x = device.displayWidth / 2
        val y = (device.displayHeight * 0.42).toInt()
        val frames = ArrayList<Double>()
        var previous: android.graphics.Bitmap? = null
        var kept = 0

        fun grab(until: Long) {
            while (SystemClock.elapsedRealtime() < until) {
                val f = File(out, "select-frame.png")
                if (!device.takeScreenshot(f, 0.25f, 60)) continue
                val bmp = android.graphics.BitmapFactory.decodeFile(f.path) ?: continue
                previous?.let { frames += changedShare(it, bmp) }
                // Frames that changed a lot, to look at afterwards.
                if (kept < 6 && frames.lastOrNull()?.let { it > 0.05 } == true) {
                    f.copyTo(File(out, "select-$name-jump-${kept++}.png"), overwrite = true)
                }
                previous?.recycle()
                previous = bmp
            }
        }
        // A long press, then the selection held for a while.
        val press = thread { device.swipe(x, y, x, y, 150) }
        grab(SystemClock.elapsedRealtime() + 4_000)
        press.join()
        val selected = device.hasObject(By.text("Highlight"))
        shot("select-$name-held")
        // The selection's end handle hangs under its last letter: drag it down to the page's right edge and hold it
        // there, where the page is most tempted to scroll on by itself.
        // Light blue on a light page; elsewhere, where the long press was (a word is about this big).
        val box = selectionBox() ?: android.graphics.Rect(x - 70, y - 30, x + 70, y + 30)
        val from = android.graphics.Point(box.right + 14, box.bottom + 36)
        // Or past the page's last line, into its bottom corner, where the selection reaches into the next page.
        val to =
            if (toCorner) {
                android.graphics.Point(device.displayWidth - 20, device.displayHeight - 110)
            } else {
                android.graphics.Point(device.displayWidth - 6, minOf(device.displayHeight - 200, box.bottom + 420))
            }
        val points =
            Array(90) { k ->
                val t = ((k - 6).coerceIn(0, 50)) / 50f
                android.graphics.Point(from.x + ((to.x - from.x) * t).toInt(), from.y + ((to.y - from.y) * t).toInt())
            }
        val drag = thread { device.swipe(points, 6) }
        grab(SystemClock.elapsedRealtime() + 5_000)
        drag.join()
        val grown = selectionBox()
        shot("select-$name-dragged")
        note("selection ${box.width()}×${box.height()} px, after the drag ${grown?.width() ?: 0}×${grown?.height() ?: 0} px")
        previous?.recycle()
        val log =
            android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("logcat -d -s FolioReader:D")).use {
                it.bufferedReader().readText()
            }
        val events =
            log
                .lines()
                .mapNotNull { line -> line.substringAfter("FolioReader: ", "").trim().takeIf { it.isNotEmpty() } }
                .groupingBy { it }
                .eachCount()
        // Back to an unselected page for the next checks.
        device.click(x, device.displayHeight - 10)
        settle()
        hideOverlay()
        val jumps = frames.count { it > 0.2 }
        note(
            "selection menu: $selected; ${frames.size} frames, ${frames.count { it > 0.05 }} changed more than 5% of the screen, " +
                "$jumps more than a fifth, most ${((frames.maxOrNull() ?: 0.0) * 100).toInt()}%",
        )
        note("reader meanwhile: ${events.ifEmpty { mapOf("nothing" to 0) }}")
        check(selected) { "no selection menu after a long press" }
        if (strict) check(jumps <= 2) { "the page flickered: $jumps frames changed more than a fifth of the screen" }
        return jumps
    }

    /**
     * In page mode, a selection dragged past the page's last line reaches into the next page: without the reader
     * pinning the page, the web view scrolls back and forth (first run, for the record); with it, it holds still.
     */
    private fun selectionToCorner(book: Book) {
        try {
            ReaderActivity.pinSelectionScroll = false
            openReader(book)
            val loose = steadySelection("corner-unpinned", toCorner = true, strict = false)
            note("without the pin: $loose frames changed more than a fifth of the screen")
        } finally {
            ReaderActivity.pinSelectionScroll = true
        }
        openReader(book)
        steadySelection("corner", toCorner = true)
    }

    /** With the setting on, the reader asks for the screen's slowest mode while just the page shows. */
    private suspend fun lowRefresh(book: Book) {
        val automation = inst.uiAutomation
        try {
            graph.settings.updateReader { it.copy(lowRefresh = true) }
            automation.executeShellCommand("logcat -c").close()
            openReader(book)
            showOverlay()
            hideOverlay()
            val log =
                android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("logcat -d -s FolioReader:D")).use {
                    it.bufferedReader().readText()
                }
            val asks = log.lines().mapNotNull { it.substringAfter("FolioReader: ", "").trim().takeIf { e -> e.startsWith("refresh") } }
            note("asked for: ${asks.distinct()}; the emulator's screen has ${device.displaySizeDp} dp and one mode")
            check(asks.any { it != "refresh default" }) { "never asked for a slower screen: $asks" }
            check(asks.contains("refresh default")) { "the menus didn't get full speed back: $asks" }
            if (android.os.Build.VERSION.SDK_INT >= 35) {
                check(asks.none { it.startsWith("refresh mode") }) { "pinned the screen to a fixed mode on Android 15+: $asks" }
            }
        } finally {
            graph.settings.updateReader { it.copy(lowRefresh = false) }
        }
        openReader(book)
    }

    /**
     * Frames Folio draws in 10 seconds while nothing changes. Zero means the screen has nothing to refresh, so a
     * variable-rate screen is free to drop to its lowest rate. Counted by the system's own frame stats.
     */
    private fun framesWhileStill(): Int {
        fun dump(reset: Boolean) =
            android.os.ParcelFileDescriptor
                .AutoCloseInputStream(
                    inst.uiAutomation.executeShellCommand("dumpsys gfxinfo ${context.packageName}${if (reset) " reset" else ""}"),
                ).use { it.bufferedReader().readText() }
        dump(reset = true)
        Thread.sleep(10_000)
        return Regex("Total frames rendered: (\\d+)")
            .findAll(dump(reset = false))
            .sumOf { it.groupValues[1].toInt() }
    }

    private fun stillFrames(book: Book) {
        openReader(book)
        hideOverlay()
        Thread.sleep(5_000)
        val reader = framesWhileStill()
        note("reader, page left alone: $reader frames in 10 s (Android ${android.os.Build.VERSION.SDK_INT})")
        launch(Intent(context, FolioActivity::class.java))
        Thread.sleep(5_000)
        val library = framesWhileStill()
        note("library, left alone: $library frames in 10 s")
        shot("still-library")
        openReader(book)
        check(reader <= 3) { "a still page drew $reader frames in 10 s" }
        check(library <= 3) { "the library drew $library frames in 10 s while nothing changed" }
    }

    /**
     * Readium's page-mode web view follows a sideways finger to turn the page unless it knows a selection is open,
     * and it loses track of that whenever the selection collapses for an instant. This makes that happen on purpose
     * (selects, then clears Readium's flag) and drags across the page: without Folio's guard the page moves (first
     * run, for the record), with it the page holds still.
     */
    private fun lostSelection(book: Book) {
        val setter =
            Class
                .forName("org.readium.r2.navigator.R2BasicWebView")
                .declaredMethods
                .firstOrNull { it.name.startsWith("setSelecting") }
        check(setter != null) { "Readium's web view has no selection flag to set (a Readium update renamed it?)" }
        setter.isAccessible = true

        fun lose() =
            inst.runOnMainSync {
                val activity =
                    androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
                        .getInstance()
                        .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
                        .firstOrNull() ?: return@runOnMainSync

                fun walk(v: android.view.View) {
                    if (v is android.webkit.WebView) runCatching { setter.invoke(v, false) }
                    if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
                }
                walk(activity.window.decorView)
            }

        fun run(name: String): Int {
            select()
            lose()
            val frames = ArrayList<Double>()
            var previous: android.graphics.Bitmap? = null
            val y = (device.displayHeight * 0.7).toInt()
            val drag = thread { device.swipe((device.displayWidth * 0.75).toInt(), y, (device.displayWidth * 0.3).toInt(), y, 60) }
            val end = SystemClock.elapsedRealtime() + 2_500
            while (SystemClock.elapsedRealtime() < end) {
                val f = File(out, "lost-frame.png")
                if (!device.takeScreenshot(f, 0.25f, 60)) continue
                val bmp = android.graphics.BitmapFactory.decodeFile(f.path) ?: continue
                previous?.let { frames += changedShare(it, bmp) }
                previous?.recycle()
                previous = bmp
            }
            drag.join()
            previous?.recycle()
            shot("lost-$name")
            device.click(device.displayWidth / 2, device.displayHeight - 10)
            settle()
            hideOverlay()
            return frames.count { it > 0.2 }
        }
        try {
            ReaderActivity.guardSelections = false
            openReader(book)
            val loose = run("unguarded")
            note("without the guard: $loose frames changed more than a fifth of the screen")
        } finally {
            ReaderActivity.guardSelections = true
        }
        openReader(book)
        val held = run("guarded")
        note("with the guard: $held frames changed more than a fifth of the screen")
        check(held <= 2) { "the page moved under a selection: $held frames changed more than a fifth of the screen" }
    }

    /**
     * A selection, then reading on: the pages must keep turning through the next chapters. Folio once told every
     * chapter Readium had loaded that a selection was open, and the next chapter then ignored every swipe.
     */
    private fun readerState(): String {
        var activity: ReaderActivity? = null
        inst.runOnMainSync {
            activity =
                androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
                    .getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
                    .firstOrNull() as? ReaderActivity
        }
        val reader = activity ?: return "no reader in front"
        // debugState asks the page's script, which answers on the main thread.
        return runBlocking {
            withTimeoutOrNull(5_000) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    runCatching { reader.debugState() }.getOrElse { "error $it" }
                }
            }
        } ?: "no answer"
    }

    /** A finger's page turn: it speeds up as it goes, the way Readium expects, rather than one even sweep. */
    private fun flick() {
        val y = device.displayHeight * 0.55f
        var x = device.displayWidth * 0.8f
        val down = SystemClock.uptimeMillis()
        var t = down

        fun send(
            action: Int,
            at: Float,
        ) {
            val ev = android.view.MotionEvent.obtain(down, t, action, at, y, 0)
            ev.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            inst.uiAutomation.injectInputEvent(ev, true)
            ev.recycle()
        }
        send(android.view.MotionEvent.ACTION_DOWN, x)
        for (step in listOf(12f, 24f, 40f, 60f, 80f, 90f, 90f, 90f)) {
            Thread.sleep(16)
            t += 16
            x -= step
            send(android.view.MotionEvent.ACTION_MOVE, x)
        }
        Thread.sleep(16)
        t += 16
        send(android.view.MotionEvent.ACTION_UP, x)
    }

    /** The same with 0.1.10's guard put back; noted, not checked, to show this check catches it. */
    private suspend fun readOnOld(book: Book) {
        try {
            ReaderActivity.holdEveryView = true
            val result = runCatching { readOn(book, selectFirst = true) }
            note("0.1.10's guard: ${result.exceptionOrNull()?.message ?: "kept turning"}")
        } finally {
            ReaderActivity.holdEveryView = false
        }
    }

    private suspend fun readOn(
        book: Book,
        selectFirst: Boolean,
    ) {
        val start0 = book.storyStart + 3
        graph.library.setPosition(graph.library.book(book.id)!!, start0)
        openReader(book)
        device.findObject(By.text("Got it"))?.click()
        settle()

        // The chapter the reader shows (the saved position only catches up when the reader closes).
        val seen = LinkedHashSet<String>()

        fun chapter(): Int {
            Regex("href=(\\S+)")
                .find(readerState())
                ?.groupValues
                ?.get(1)
                ?.let { seen += it }
            return start0 + seen.size - 1
        }
        val start = start0
        chapter()
        if (selectFirst) {
            select()
            selectionAction("Copy")
            settle()
            Thread.sleep(1_000)
            val state = readerState()
            note("after Copy: $state")
            if (!ReaderActivity.holdEveryView) {
                check("selecting=true" !in state) { "a chapter still thinks a selection is open after Copy: $state" }
                check("held=0" in state) { "Folio still holds a page after Copy: $state" }
            }
        }
        val target = start + 2

        // Where the reader is: the chapter and how far across it the page has scrolled (from the page itself).
        fun place(): String {
            val state = readerState()
            val x = Regex("\"x\":([0-9.]+)").find(state.replace("\\", ""))?.groupValues?.get(1)
            return "${chapter()}@${x ?: "?"}"
        }
        var swipes = 0
        var turned = 0
        var still = 0
        var last = place()
        while (chapter() < target && swipes < 160) {
            flick()
            swipes++
            Thread.sleep(1_000)
            val now = place()
            if (now != last) {
                turned++
                still = 0
            } else {
                still++
                if (still == 3) note("no turn for 3 swipes at $now: ${readerState()}")
            }
            last = now
            // A finger that turns nothing eight times running is a stuck page.
            if (still >= 8) break
        }
        shot(if (selectFirst) "read-on-selected" else "read-on-plain")
        note("chapter $start → ${chapter()}: $turned turns in $swipes swipes${if (still >= 8) "; stuck at $last" else ""}")
        check(still < 8) { "stuck at $last: 8 swipes in a row turned nothing (${readerState()})" }
        check(chapter() >= target) { "only reached chapter ${chapter()} in $swipes swipes (started at $start)" }
    }

    /** Copy puts the selected words on the clipboard; Search web hands them to the phone's web search. */
    private fun copyAndSearch() {
        select()
        selectionAction("Copy")
        var copied: String? = null
        inst.runOnMainSync {
            copied =
                context
                    .getSystemService(android.content.ClipboardManager::class.java)
                    ?.primaryClip
                    ?.getItemAt(0)
                    ?.text
                    ?.toString()
        }
        note("copied \"$copied\"")
        check(!copied.isNullOrBlank()) { "nothing on the clipboard after Copy" }
        select()
        selectionAction("Search web")
        val left = device.wait(Until.gone(By.pkg(context.packageName).depth(0)), 8_000)
        note("Search web opened ${device.currentPackageName}")
        shot("search-web")
        check(left) { "Search web didn't open anything" }
        device.pressBack()
        device.wait(Until.hasObject(By.pkg(context.packageName).depth(0)), 8_000)
        settle()
        if (device.currentPackageName != context.packageName) {
            launch(
                ReaderActivity.intent(
                    context,
                    graph.library.books.value
                        .first()
                        .id,
                ),
            )
            Thread.sleep(8_000)
        }
    }

    /** The same with the dark page, then scrolling instead of pages. */
    private suspend fun selectionDarkAndScroll(book: Book) {
        try {
            // The reader follows the app's dark mode as it changes; its own settings are read when a book opens.
            graph.settings.updateApp { it.copy(themeMode = ThemeMode.DARK) }
            Thread.sleep(3_000)
            shot("select-dark-page")
            check(brightShare(File(out, "select-dark-page.png")) < 0.2) { "the page didn't turn dark" }
            steadySelection("dark")
            graph.settings.updateApp { it.copy(themeMode = ThemeMode.LIGHT) }
            graph.settings.updateReader { it.copy(scroll = true) }
            openReader(book)
            steadySelection("scroll")
        } finally {
            graph.settings.updateApp { it.copy(themeMode = ThemeMode.LIGHT) }
            graph.settings.updateReader { it.copy(scroll = false) }
            openReader(book)
        }
    }

    /** The same, at a chapter with names marked, while Codex reads ahead and finishes chapters. */
    private suspend fun selectionWhileCodexRuns(book: Book) {
        val server = MockProvider(quotaFirst = false)
        var restore: Int? = null
        try {
            useProvider(server)
            graph.settings.updateReader { it.copy(nameMarking = NameMarking.UNDERLINE) }
            restore =
                graph.library
                    .book(book.id)!!
                    .position.chapter
            // Chapter 3, where Codex already knows Mara Quill: her name is marked on the page.
            graph.library.setPosition(graph.library.book(book.id)!!, book.storyStart + 2)
            openReader(book)
            shot("select-names-page")
            steadySelection("names")
            // Then with Codex reading on meanwhile, finishing chapters (each one re-marks the page's names): it has
            // read past chapter 3 already, so let it read further ahead.
            graph.settings.updateApp { it.copy(lookahead = 60) }
            graph.codex.holds.start(book.id)
            graph.codex.schedule(book.id, catchUp = true)
            val before = processed(book)
            val ran = poll(90) { processed(book).takeIf { it > before } } != null
            note(
                "Codex: hold ${graph.codex.holds[book.id]}, running ${running(book)}, processed $before → ${processed(book)}, " +
                    "requests ${server.requests.get()}, error ${graph.codex.lastError(book.id)}",
            )
            check(ran) { "Codex didn't run" }
            steadySelection("codex")
            note("Codex meanwhile: ${processed(book) - before} chapters")
        } finally {
            restore?.let { graph.library.setPosition(graph.library.book(book.id)!!, it) }
            graph.settings.updateApp { it.copy(lookahead = 2) }
            graph.codex.stop(book.id)
            graph.codex.holds.start(book.id)
            graph.settings.updateApp { it.copy(codexEngine = CodexEngine.PHONE) }
            graph.codex.keys.set("custom", null)
            server.close()
        }
    }

    /** Where the page's (light blue) text selection is on screen, from a screenshot; null if there's none. */
    private fun selectionBox(): android.graphics.Rect? {
        val f = File(out, "select-box.png")
        if (!device.takeScreenshot(f, 1f, 100)) return null
        val bmp = android.graphics.BitmapFactory.decodeFile(f.path) ?: return null
        var box: android.graphics.Rect? = null
        for (y in 0 until bmp.height step 2) {
            for (x in 0 until bmp.width step 2) {
                val c = bmp.getPixel(x, y)
                val r = c shr 16 and 0xFF
                val g = c shr 8 and 0xFF
                val b = c and 0xFF
                if (b > 225 && r in 140..215 && g in 185..235 && b - r > 30) {
                    box = box?.apply { union(x, y) } ?: android.graphics.Rect(x, y, x + 1, y + 1)
                }
            }
        }
        bmp.recycle()
        return box
    }

    /** Share of sampled pixels that changed clearly between two frames. */
    private fun changedShare(
        a: android.graphics.Bitmap,
        b: android.graphics.Bitmap,
    ): Double {
        if (a.width != b.width || a.height != b.height) return 1.0
        var changed = 0
        var total = 0
        for (y in 0 until a.height step 3) {
            for (x in 0 until a.width step 3) {
                val p = a.getPixel(x, y)
                val q = b.getPixel(x, y)
                val d =
                    Math.abs((p shr 16 and 0xFF) - (q shr 16 and 0xFF)) + Math.abs((p shr 8 and 0xFF) - (q shr 8 and 0xFF)) +
                        Math.abs((p and 0xFF) - (q and 0xFF))
                if (d > 90) changed++
                total++
            }
        }
        return changed.toDouble() / total
    }

    private suspend fun highlightAndTap(book: Book) {
        val at = select()
        selectionAction("Highlight")
        val added = poll(5) { graph.annotations.forBook(book.id).singleOrNull() }
        check(added != null) { "no highlight saved (${graph.annotations.forBook(book.id).size})" }
        note("highlighted \"${added.text.take(40)}\"")
        Thread.sleep(1_500)
        shot("highlight")
        // Tapping the highlight opens its editor.
        device.click(at.first, at.second)
        check(device.wait(Until.hasObject(By.text("Remove highlight")), 5_000)) { "tapping the highlight didn't open it" }
        writeNote("Checked on the emulator")
        check(
            poll(5) {
                graph.annotations
                    .forBook(book.id)
                    .singleOrNull()
                    ?.note
                    ?.takeIf { it == "Checked on the emulator" }
            } != null,
        ) {
            "note not saved: ${graph.annotations.forBook(book.id)}"
        }
        removeFromList(book, "notes-list-1")
    }

    private suspend fun noteFromMenu(book: Book) {
        select()
        selectionAction("Note")
        check(device.wait(Until.hasObject(By.text("Remove highlight")), 5_000)) { "Note didn't open the editor" }
        writeNote("Second note")
        check(
            poll(5) {
                graph.annotations
                    .forBook(book.id)
                    .singleOrNull()
                    ?.note
                    ?.takeIf { it == "Second note" }
            } != null,
        ) {
            "note not saved: ${graph.annotations.forBook(book.id)}"
        }
        removeFromList(book, "notes-list-2")
    }

    private fun writeNote(text: String) {
        val field = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 5_000) ?: error("no note field")
        field.text = text
        shot("note-editor")
        tap(By.text("Save"))
        settle()
    }

    /** Opens the notes list, edits the only highlight there and removes it. */
    private suspend fun removeFromList(
        book: Book,
        name: String,
    ) {
        showOverlay()
        tap(By.desc("Highlights and notes"))
        check(device.wait(Until.hasObject(By.text("Edit")), 5_000)) { "notes list empty" }
        settle()
        shot(name)
        tap(By.text("Edit"))
        check(device.wait(Until.hasObject(By.text("Remove highlight")), 5_000)) { "Edit didn't open the editor" }
        tap(By.text("Remove highlight"))
        check(poll(5) { graph.annotations.forBook(book.id).takeIf { it.isEmpty() } } != null) { "highlight not removed" }
        settle()
        hideOverlay()
    }

    // Dictionary

    private suspend fun dictionary() {
        select()
        selectionAction("Define")
        check(device.wait(Until.hasObject(By.text("Download dictionary")), 5_000)) { "no download offer" }
        shot("dictionary-offer")
        tap(By.text("Download dictionary"))
        val start = SystemClock.elapsedRealtime()
        check(device.wait(Until.hasObject(By.textStartsWith("1. ")), 240_000)) {
            shot("dictionary-timeout")
            "no definition after 240s: ${graph.dictionary.state.value}"
        }
        note(
            "downloaded and defined in ${(SystemClock.elapsedRealtime() - start) / 1_000}s, ${graph.dictionary.sizeOnPhone / 1_000_000} MB",
        )
        settle()
        shot("dictionary-definition")
        check(graph.dictionary.state.value == Dictionary.State.Ready) { "state ${graph.dictionary.state.value}" }
        for ((word, head) in listOf("running" to "run", "geese" to "goose", "harbors" to "harbor")) {
            val d = graph.dictionary.define(word)
            // "running" is a word of its own too; its base word must be offered either way.
            val forms = listOfNotNull(d?.headword) + d?.alsoFormOf.orEmpty().map { it.first }
            check(d != null && head in forms && d.meanings.isNotEmpty()) { "$word → $forms (${d?.meanings?.size} meanings)" }
        }
        device.pressBack()
        settle()
    }

    // Codex with an API key

    private suspend fun codexWithKey(book: Book) {
        launch(Intent(context, FolioActivity::class.java))
        val server = MockProvider()
        try {
            graph.codex.keys.set("custom", KEY)
            graph.settings.updateApp {
                it.copy(
                    codexEngine = CodexEngine.CLOUD,
                    cloudProvider = "custom",
                    cloudBaseUrls = it.cloudBaseUrls + ("custom" to "http://127.0.0.1:${server.port}/v1"),
                    cloudModels = it.cloudModels + ("custom" to "mock-model"),
                    cloudRpm = it.cloudRpm + ("custom" to 600),
                    cloudParallel = 4,
                    cloudFallback = false,
                )
            }
            graph.codex.cloudChanged()
            check(graph.codex.usingCloud) { "Codex isn't using the provider: ${graph.codex.waitingReason()}" }
            graph.library.setPosition(graph.library.book(book.id)!!, book.storyStart + 9)
            graph.codex.schedule(book.id)
            // The first request is told the daily quota is used up, come back in 25 s.
            val stopped = poll(60) { graph.codex.lastError(book.id)?.takeIf { "carries on by itself" in it } }
            note("card said: $stopped")
            check(stopped != null) { "no pause message; error ${graph.codex.lastError(book.id)}, note ${graph.codex.cloudNote}" }
            val mara =
                poll(240) {
                    graph.codex.store
                        .entities(book.id)
                        .firstOrNull { e -> e.names.any { it.name == "Mara Quill" } }
                }
            val quotaAt = server.quotaAt
            val resumedAt = server.firstOkAfterQuota
            note(
                "${server.requests.get()} requests, up to ${server.maxActive.get()} at once; " +
                    "resumed ${(resumedAt - quotaAt) / 1_000}s after the quota answer",
            )
            check(mara != null) { "no Mara Quill after 240s; requests ${server.requests.get()}, error ${graph.codex.lastError(book.id)}" }
            check(server.badKey.get() == 0) { "${server.badKey.get()} requests without the key" }
            check(resumedAt - quotaAt >= QUOTA_WAIT * 1_000L) { "asked again ${(resumedAt - quotaAt) / 1_000}s after the quota answer" }
            check(server.requestsBetween(quotaAt + 3_000, quotaAt + QUOTA_WAIT * 1_000L) == 0) { "requests sent during the pause" }
            check(server.maxActive.get() in 2..4) { "requests in flight at once: ${server.maxActive.get()}" }
            check(graph.codex.lastError(book.id) == null) { "error left on the card: ${graph.codex.lastError(book.id)}" }
            val port =
                graph.codex.store
                    .entities(book.id)
                    .any { e -> e.names.any { it.name == "Port Ellery" } }
            check(port) { "Port Ellery missing" }
            launch(Intent(context, FolioActivity::class.java))
            tap(By.text("Settings"))
            tap(By.text("Codex & AI model"))
            settle()
            shot("codex-settings-provider")
        } finally {
            graph.settings.updateApp { it.copy(codexEngine = CodexEngine.PHONE) }
            graph.codex.keys.set("custom", null)
            server.close()
        }
    }

    // Dark first frame

    private suspend fun darkFirstFrame(book: Book) {
        graph.settings.updateApp { it.copy(themeMode = ThemeMode.DARK) }
        graph.settings.updateReader { it.copy(theme = io.github.nitesh000.folio.data.ReaderTheme.LIGHT, followDark = true) }
        try {
            // From the (dark) library, as a reader would.
            launch(Intent(context, FolioActivity::class.java))
            Thread.sleep(1_500)
            context.startActivity(ReaderActivity.intent(context, book.id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            // Grab frames as fast as the emulator allows while the book opens; none may be mostly white.
            val frames = ArrayList<Double>()
            val end = SystemClock.elapsedRealtime() + 6_000
            var i = 0
            while (SystemClock.elapsedRealtime() < end) {
                val f = File(out, "dark-open-$i.png")
                if (!device.takeScreenshot(f, 0.25f, 60)) continue
                val bright = brightShare(f)
                frames += bright
                if (i > 3) f.delete()
                i++
            }
            Thread.sleep(4_000)
            shot("dark-reader")
            val worst = frames.maxOrNull() ?: error("no frames captured")
            val final = brightShare(File(out, "dark-reader.png"))
            note(
                "${frames.size} frames while opening, brightest ${(worst * 100).toInt()}% white; settled page ${(final * 100).toInt()}% white",
            )
            check(worst < 0.35) { "a frame was ${(worst * 100).toInt()}% white while opening in dark mode" }
            check(final < 0.2) { "the page is ${(final * 100).toInt()}% white in dark mode" }
        } finally {
            graph.settings.updateApp { it.copy(themeMode = ThemeMode.LIGHT) }
        }
    }

    /** Share of near-white pixels below the status bar. */
    private fun brightShare(file: File): Double {
        val bmp = android.graphics.BitmapFactory.decodeFile(file.path) ?: return 0.0
        var bright = 0
        var total = 0
        val top = bmp.height / 12
        for (y in top until bmp.height step 4) {
            for (x in 0 until bmp.width step 4) {
                val c = bmp.getPixel(x, y)
                val luma = 0.2126 * (c shr 16 and 0xFF) + 0.7152 * (c shr 8 and 0xFF) + 0.0722 * (c and 0xFF)
                if (luma > 200) bright++
                total++
            }
        }
        bmp.recycle()
        return bright.toDouble() / total
    }

    // Codex off by default

    private suspend fun offByDefault(book: Book) {
        check(graph.codex.holds[book.id] == CodexHold.OFF) { "a new book's Codex is ${graph.codex.holds[book.id]}" }
        graph.codex.schedule(book.id, catchUp = true)
        Thread.sleep(3_000)
        check(!running(book) && processed(book) == 0) { "Codex ran for a book nobody started" }
        // One at a time: starting this book pauses another that was on.
        graph.codex.holds.start("other-book")
        graph.codex.holds.start(book.id)
        check(graph.codex.holds["other-book"] == CodexHold.PAUSED) { "other book is ${graph.codex.holds["other-book"]}" }
        graph.codex.holds.forget("other-book")
        note("off on import, nothing ran on schedule; starting it paused the other book")
    }

    // Codex controls

    private suspend fun codexControls(book: Book) {
        val server = MockProvider(quotaFirst = false)
        try {
            useProvider(server)
            graph.library.setPosition(graph.library.book(book.id)!!, book.storyStart + 150)
            val before = processed(book)
            launch(Intent(context, FolioActivity::class.java))
            tapTab("Codex")
            graph.codex.schedule(book.id)
            check(device.wait(Until.hasObject(By.text("Pause")), 30_000)) { "no Pause button while Codex runs" }
            check(poll(60) { processed(book).takeIf { it > before } } != null) { "nothing processed in 60 s" }
            shot("codex-controls-running")

            // Pause: the chapters in progress finish, then it holds.
            tap(By.text("Pause"))
            check(poll(120) { running(book).takeIf { !it } } != null) { "still running 120 s after Pause" }
            check(device.wait(Until.hasObject(By.text("Resume")), 30_000)) { "no Resume button once paused" }
            shot("codex-controls-paused")
            val pausedAt = processed(book)
            val quietFrom = System.currentTimeMillis()
            // Nothing automatic lifts it: moving on in the reader, or the resume after a provider's limit.
            graph.codex.onReaderMoved(graph.library.book(book.id)!!)
            graph.codex.resumeLater(book.id, System.currentTimeMillis())
            graph.codex.schedule(book.id, catchUp = true)
            Thread.sleep(15_000)
            val asked = server.requestsBetween(quietFrom + 2_000, System.currentTimeMillis())
            check(asked == 0) { "$asked requests while paused" }
            check(processed(book) == pausedAt) { "chapters went from $pausedAt to ${processed(book)} while paused" }
            check(graph.codex.holds[book.id] == CodexHold.PAUSED) { "hold is ${graph.codex.holds[book.id]}" }
            note("paused at $pausedAt chapters; no requests for 15 s through a reader move and an automatic resume")

            // Resume carries on from there.
            tap(By.text("Resume"))
            check(poll(60) { processed(book).takeIf { it > pausedAt } } != null) { "Resume didn't carry on" }
            check(poll(30) { running(book).takeIf { it } } != null) { "not running after Resume" }

            // Stop, from the notification's own action: ends at once and keeps every chapter already done.
            val beforeStop = processed(book)
            val stopAt = System.currentTimeMillis()
            CodexControlReceiver.intent(context, CodexControlReceiver.STOP, book.id).send()
            check(poll(30) { running(book).takeIf { !it } } != null) { "still running 30 s after Stop" }
            val stoppedIn = (System.currentTimeMillis() - stopAt) / 1_000
            check(graph.codex.holds[book.id] == CodexHold.STOPPED) { "hold is ${graph.codex.holds[book.id]}" }
            val stoppedAt = processed(book)
            check(stoppedAt >= beforeStop) { "Stop lost chapters: $beforeStop → $stoppedAt" }
            note("stopped within ${stoppedIn}s at $stoppedAt chapters (had $beforeStop when tapped)")
            // The card follows the worker; on a slow emulator that can take a while after the hold changes.
            check(device.wait(Until.hasObject(By.text("Start")), 30_000)) { "no Start button 30 s after stopping" }
            shot("codex-controls-stopped")
            val quiet = System.currentTimeMillis()
            graph.codex.onReaderMoved(graph.library.book(book.id)!!)
            Thread.sleep(10_000)
            val late = server.requestsBetween(quiet + 2_000, System.currentTimeMillis())
            check(late == 0) { "$late requests after Stop" }
            check(processed(book) == stoppedAt) { "chapters went from $stoppedAt to ${processed(book)} after Stop" }

            // Start turns it back on.
            tap(By.text("Start"))
            check(poll(60) { processed(book).takeIf { it > stoppedAt } } != null) { "Start didn't carry on" }
            note("started again: ${processed(book)} chapters")
        } finally {
            graph.codex.stop(book.id)
            graph.codex.holds.start(book.id)
            graph.settings.updateApp { it.copy(codexEngine = CodexEngine.PHONE) }
            graph.codex.keys.set("custom", null)
            server.close()
        }
    }

    // Fallback providers

    private suspend fun fallbackProviders(book: Book) {
        // The main provider's quota stays used up for ten minutes, so its row still says so when Settings open.
        val main = MockProvider(retryAfter = 600)
        val backup = MockProvider(quotaFirst = false)
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        inst.uiAutomation.grantRuntimePermission(context.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        manager.cancelAll()
        try {
            graph.codex.keys.set("fb:check", KEY)
            graph.settings.updateApp {
                it.copy(
                    cloudFallbacks =
                        listOf(
                            CloudSlot("check", "custom", baseUrl = "http://127.0.0.1:${backup.port}/v1", model = "mock-model", rpm = 600),
                        ),
                )
            }
            useProvider(main)
            check(graph.codex.links().count { it.config != null } == 2) { "fallback not set up: ${graph.codex.links()}" }
            graph.library.setPosition(graph.library.book(book.id)!!, book.storyStart + 300)
            val before = processed(book)
            graph.codex.schedule(book.id)

            // The main provider's daily quota is used up: the fallback answers while it rests, without a pause.
            check(poll(60) { backup.requests.get().takeIf { it > 0 } } != null) {
                "the fallback was never asked; main ${main.requests.get()} requests, error ${graph.codex.lastError(book.id)}"
            }
            check(poll(60) { processed(book).takeIf { it > before } } != null) { "nothing processed through the fallback" }
            val limited = graph.codex.chain.status(graph.codex.links().first())
            note("main: ${limited.state}; fallback answered ${backup.requests.get()} requests")
            val notices = manager.activeNotifications.filter { it.notification.channelId == ProviderNotice.CHANNEL }
            check(notices.size == 1) { "${notices.size} provider notices" }
            val title =
                notices
                    .single()
                    .notification.extras
                    .getString(android.app.Notification.EXTRA_TITLE)
            val text =
                notices
                    .single()
                    .notification.extras
                    .getString(android.app.Notification.EXTRA_TEXT)
            note("notice: $title · $text")
            check(title == "${Providers.byId("custom").name} hit its limit") { "notice title: $title" }
            check(text == "Switching to Fallback 1 · ${Providers.byId("custom").name}.") { "notice text: $text" }
            check(
                graph.codex.lastError(book.id)?.contains("carries on by itself") != true,
            ) { "Codex paused: ${graph.codex.lastError(book.id)}" }

            // The settings rows say who is resting and who is in use.
            launch(Intent(context, FolioActivity::class.java))
            tap(By.text("Settings"))
            tap(By.text("Codex & AI model"))
            check(
                device.wait(Until.hasObject(By.textStartsWith("Limit reached, retry after")), 8_000),
            ) { "main row doesn't say it's limited" }
            shot("fallback-settings-main")
            // What the app itself says is answering: the fallback, while the main provider rests.
            val active = graph.codex.chain.active(graph.codex.links().filter { it.config != null })
            note("answering now: ${active?.label}")
            check(active?.id == "fb:check") { "the app says ${active?.label} is answering, not the fallback" }
            // Then the row: slow drags (no fling), looking for the row's status after each one, so the list can't skip past it.
            // Down first, then back up if a drag carried the row past the screen. Every line passed is kept, so a
            // miss says what the rows showed instead.
            val seen = LinkedHashSet<String>()
            val label = By.textContains("In use")
            var found = device.wait(Until.hasObject(label), 1_500)
            for (down in listOf(true, false)) {
                var drags = 0
                while (!found && drags++ < 20) {
                    runCatching { device.findObjects(By.textStartsWith("")).mapNotNullTo(seen) { it.text?.take(60) } }
                    val (from, to) =
                        if (down) {
                            device.displayHeight * 3 / 4 to device.displayHeight / 2
                        } else {
                            device.displayHeight / 2 to device.displayHeight * 3 / 4
                        }
                    device.swipe(device.displayWidth / 2, from, device.displayWidth / 2, to, 120)
                    settle()
                    // Wait a moment for the list to come to rest: a look straight after the drag can miss the row.
                    found = device.wait(Until.hasObject(label), 1_500)
                }
            }
            val inUse = device.wait(Until.hasObject(By.textContains("In use")), 3_000)
            if (!inUse) {
                device.dumpWindowHierarchy(File(out, "fallback-settings-rows.xml"))
                note("lines passed: ${seen.filter { it.isNotBlank() }.joinToString(" | ")}")
                note("status now: ${graph.codex.links().map { "${it.label}=${graph.codex.chain.status(it).state}" }}")
            }
            check(inUse) { "fallback row doesn't say it's in use (screen layout saved)" }
            shot("fallback-settings-rows")
            device.openNotification()
            device.wait(Until.hasObject(By.textEndsWith("hit its limit")), 5_000)
            shot("fallback-notification")
            device.pressBack()
            settle()
            graph.codex.stop(book.id)
        } finally {
            graph.codex.stop(book.id)
            graph.codex.holds.start(book.id)
            graph.settings.updateApp { it.copy(codexEngine = CodexEngine.PHONE, cloudFallbacks = emptyList()) }
            graph.codex.keys.set("custom", null)
            graph.codex.keys.set("fb:check", null)
            graph.codex.cloudChanged()
            main.close()
            backup.close()
        }
    }

    private suspend fun processed(book: Book): Int = graph.codex.store.processedCount(book.id)

    private fun running(book: Book): Boolean =
        androidx.work.WorkManager
            .getInstance(context)
            .getWorkInfosForUniqueWork("codex-${book.id}")
            .get()
            .any { it.state == androidx.work.WorkInfo.State.RUNNING }

    /**
     * Settings → Appearance: picking a palette recolours the app at once (light and dark), and picking an app icon
     * makes that icon's launcher entry the only one, until Classic is picked again.
     */
    private suspend fun palettesAndIcons() {
        launch(Intent(context, FolioActivity::class.java))
        tapTab("Settings")
        tap(By.text("Appearance"))
        check(device.wait(Until.hasObject(By.text("Palette")), 5_000)) { "no Palette section" }
        settle()
        shot("appearance-palettes")
        val before = background()
        tap(By.text("Dracula"))
        // Settings are saved in the background; give the write a moment.
        val saved =
            withTimeoutOrNull(5_000) {
                graph.settings.app.first { it.palette == io.github.nitesh000.folio.data.AppPalette.DRACULA }
            }
        check(saved != null) { "Dracula not saved" }
        Thread.sleep(600)
        settle()
        val light = background()
        note("background ${hex(before)} → Dracula light ${hex(light)}")
        check(light != before) { "the palette didn't change the background" }
        shot("appearance-dracula-light")
        graph.settings.updateApp { it.copy(themeMode = ThemeMode.DARK) }
        Thread.sleep(800)
        settle()
        val dark = background()
        note("Dracula dark ${hex(dark)}")
        check(dark == 0xFF282A36.toInt()) { "Dracula's dark background is ${hex(dark)}, not #282A36" }
        shot("appearance-dracula-dark")
        device.pressBack()
        tapTab("Library")
        settle()
        shot("library-dracula-dark")
        graph.settings.updateApp { it.copy(themeMode = ThemeMode.LIGHT) }
        graph.settings.updateApp { it.copy(palette = io.github.nitesh000.folio.data.AppPalette.GRUVBOX) }
        Thread.sleep(800)
        settle()
        shot("library-gruvbox-light")
        graph.settings.updateApp { it.copy(palette = io.github.nitesh000.folio.data.AppPalette.FOLIO) }

        // App icon.
        tapTab("Settings")
        tap(By.text("Appearance"))
        val midnight = By.text("Midnight")
        repeat(6) {
            if (device.wait(Until.hasObject(midnight), 1_500)) return@repeat
            device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 3, 60)
            settle()
        }
        settle()
        shot("appearance-icons")
        val icons =
            io.github.nitesh000.folio.ui.appicon
                .AppIcons(context)
        check(
            icons.current() == io.github.nitesh000.folio.ui.appicon.AppIcon.CLASSIC,
        ) { "the icon isn't Classic at first: ${icons.current()}" }
        check(launcherEntries() == listOf(io.github.nitesh000.folio.ui.appicon.AppIcon.CLASSIC_ALIAS)) {
            "launcher entries at first: ${launcherEntries()}"
        }
        tap(midnight)
        Thread.sleep(1_500)
        note("after Midnight: ${icons.current()}, launcher entries ${launcherEntries()}")
        check(icons.current() == io.github.nitesh000.folio.ui.appicon.AppIcon.MIDNIGHT) { "Midnight not chosen" }
        check(launcherEntries() == listOf("io.github.nitesh000.folio.IconMidnight")) { "launcher entries: ${launcherEntries()}" }
        if (!device.hasObject(By.text("Appearance")) && !device.hasObject(midnight)) launch(Intent(context, FolioActivity::class.java))
        settle()
        shot("appearance-icon-midnight")
        icons.set(io.github.nitesh000.folio.ui.appicon.AppIcon.CLASSIC)
        Thread.sleep(1_000)
        check(launcherEntries() == listOf(io.github.nitesh000.folio.ui.appicon.AppIcon.CLASSIC_ALIAS)) {
            "launcher entries after Classic again: ${launcherEntries()}"
        }
        device.pressBack()
    }

    /** Folio's entries in the launcher, as the launcher asks for them. */
    private fun launcherEntries(): List<String> =
        context.packageManager
            .queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName),
                0,
            ).map { it.activityInfo.name }

    /** The screen's colour near the top-left, below the status bar: the app's background. */
    private fun background(): Int {
        val f = File(out, "bg.png")
        device.takeScreenshot(f, 1f, 90)
        val bmp = android.graphics.BitmapFactory.decodeFile(f.path)
        return try {
            bmp.getPixel(8, bmp.height / 2)
        } finally {
            bmp.recycle()
        }
    }

    private fun hex(c: Int) = "#%06X".format(c and 0xFFFFFF)

    /** Before any book: the empty Library and Codex are centred the same way, and Settings is grouped. */
    private fun emptyAndSettings() {
        launch(Intent(context, FolioActivity::class.java))
        val middle = device.displayWidth / 2

        fun centred(text: String) {
            val node = device.wait(Until.findObject(By.text(text)), 10_000)
            check(node != null) { "no \"$text\"" }
            val off = kotlin.math.abs(node.visibleBounds.centerX() - middle)
            check(off < device.displayWidth / 20) { "\"$text\" is ${off}px off centre" }
        }
        centred("Your shelf is empty")
        shot("empty-library")
        tapTab("Codex")
        centred("Your Codex lives here")
        shot("empty-codex")
        tapTab("Settings")
        check(device.wait(Until.hasObject(By.text("Look and feel")), 5_000)) { "Settings has no groups" }
        settle()
        shot("settings")
        tap(By.text("Codex & AI model"))
        val toggle = By.text("Paragraph details")
        repeat(8) {
            if (device.wait(Until.hasObject(toggle), 1_500)) return@repeat
            device.swipe(middle, device.displayHeight * 3 / 4, middle, device.displayHeight / 3, 60)
            settle()
        }
        check(device.hasObject(toggle)) { "no Paragraph details setting" }
        check(!graph.settings.app.value.codexParagraphs) { "paragraph details are on by default" }
        shot("settings-codex-in-the-codex")
    }

    /**
     * Mara Quill's entry, built above, calls her a courier. The reader taps Improve this entry, says what's wrong,
     * and the provider (reading her passages again) answers she keeps the lighthouse: the courier note goes.
     */
    private suspend fun improveEntry(book: Book) {
        val server = MockProvider(quotaFirst = false)
        try {
            useProvider(server)
            val mara =
                graph.codex.store
                    .entities(book.id)
                    .firstOrNull { e -> e.names.any { it.name == "Mara Quill" } }
            check(mara != null) { "no Mara Quill to improve" }
            // Refine stops at the reader's position: notes past it (Codex reads a little ahead) stay as they were.
            val at = graph.library.book(book.id)!!.position
            val later =
                graph.codex.store
                    .factsFor(book.id, mara.id, Position(book.chapters, 0))
                    .filter { it.position > at }
            launch(Intent(context, FolioActivity::class.java))
            device.wait(Until.hasObject(By.text("Continue reading")), 15_000)
            settle()
            tapCardCodex()
            tap(By.text("Search the wiki"))
            val field = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 5_000)
            check(field != null) { "no search field" }
            field.text = "Mara"
            settle()
            tap(By.text("Mara Quill"))
            device.wait(Until.hasObject(By.text("Overview")), 8_000)
            settle()
            check(!device.hasObject(By.textContains("¶"))) { "paragraph details show though the setting is off" }
            val button = By.text("Improve this entry")
            repeat(4) {
                if (device.wait(Until.hasObject(button), 2_000)) return@repeat
                device.swipe(device.displayWidth / 2, device.displayHeight * 2 / 3, device.displayWidth / 2, device.displayHeight / 3, 40)
                settle()
            }
            if (!device.hasObject(button)) device.dumpWindowHierarchy(File(out, "fail-improve.xml"))
            // The page can still be settling (it keeps up with Codex as it reads ahead): tap again until the sheet opens.
            var opened = false
            repeat(3) {
                if (!opened) {
                    tap(button)
                    opened = device.wait(Until.hasObject(By.text("Read again and improve")), 5_000)
                }
            }
            check(opened) { "Improve this entry didn't open its sheet" }
            settle()
            val note = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 5_000)
            check(note != null) { "no note field in the sheet" }
            note.text = "She isn't a courier"
            settle()
            shot("improve-sheet")
            tap(By.text("Read again and improve"))
            val facts =
                poll(120) {
                    graph.codex.store
                        .factsFor(book.id, mara.id, at)
                        .takeIf { f -> f.any { "lighthouse" in it.text } }
                }
            note("${server.refineAsks.get()} refine requests; the note reached the prompt: ${server.sawNote}")
            check(facts != null) { "no new notes after 120s; ${graph.codex.improving.value}" }
            check(facts.none { "courier" in it.text }) { "the wrong note stayed: ${facts.map { it.text }}" }
            check(server.sawNote) { "the reader's note wasn't in the request" }
            val laterNow =
                graph.codex.store
                    .factsFor(book.id, mara.id, Position(book.chapters, 0))
                    .filter { it.position > at }
            // Codex may read on ahead meanwhile and add some; none of those already there may go.
            val gone = later.filter { it !in laterNow }
            note("${facts.size} notes up to the reader now; past the reader ${later.size} before, ${laterNow.size} now, ${gone.size} gone")
            check(gone.isEmpty()) { "notes past the reader removed: ${gone.map { it.text }}" }
            // The notice follows the new description, which a busy emulator can take a while to write.
            check(device.wait(Until.hasObject(By.textStartsWith("Improved from")), 30_000)) { "no Improved notice" }
            val described =
                graph.codex.store
                    .latestDescription(book.id, mara.id, at)
                    ?.text
            note("description now: $described")
            check(described == null || "courier" !in described) { "the description still says courier: $described" }
            settle()
            shot("improve-done")
            // Paragraph details on: each note says where it came from.
            graph.settings.updateApp { it.copy(codexParagraphs = true) }
            // The setting reloads the wiki; let that land before scrolling, or a swipe can be lost to it.
            Thread.sleep(2_000)
            settle()
            val cited = By.textContains("¶")
            // The Improved notice can sit over the page; clear it, then scroll the entry itself until a note shows.
            device.findObject(By.text("OK"))?.click()
            settle()
            if (!device.wait(Until.hasObject(cited), 3_000)) {
                device
                    .findObject(By.scrollable(true))
                    ?.scrollUntil(androidx.test.uiautomator.Direction.DOWN, Until.findObject(cited))
            }
            repeat(4) {
                if (device.wait(Until.hasObject(cited), 2_000)) return@repeat
                device.swipe(device.displayWidth / 2, device.displayHeight * 2 / 3, device.displayWidth / 2, device.displayHeight / 3, 40)
                settle()
            }
            // The entry can be rebuilding (it refreshes live) when it's read; give the details time to land.
            device.wait(Until.hasObject(cited), 10_000)
            val layout = File(out, "entry-paragraph-details.xml")
            device.dumpWindowHierarchy(layout)
            val inLayout = "¶" in layout.readText()
            note("paragraph details: found by selector ${device.hasObject(cited)}, in the layout $inLayout")
            check(device.hasObject(cited) || inLayout) { "no paragraph details with the setting on (layout saved)" }
            shot("entry-paragraph-details")
            graph.settings.updateApp { it.copy(codexParagraphs = false) }
        } finally {
            // Stop the reading-ahead it set off before the server goes, so no failed request reaches the next step.
            graph.codex.stop(book.id)
            graph.codex.holds.start(book.id)
            graph.settings.updateApp { it.copy(codexEngine = CodexEngine.PHONE) }
            graph.codex.keys.set("custom", null)
            server.close()
        }
    }

    private fun tapCardCodex() {
        repeat(5) {
            try {
                val nodes = device.wait(Until.findObjects(By.text("Codex")), 5_000).orEmpty()
                if (nodes.size >= 2) {
                    nodes.minBy { it.visibleBounds.centerY() }.click()
                    device.wait(Until.hasObject(By.text("Search the wiki")), 8_000)
                    settle()
                    return
                }
            } catch (_: StaleObjectException) {
            }
            Thread.sleep(500)
        }
        error("couldn't find the Continue card's Codex button")
    }

    private fun useProvider(server: MockProvider) {
        graph.codex.keys.set("custom", KEY)
        graph.settings.updateApp {
            it.copy(
                codexEngine = CodexEngine.CLOUD,
                cloudProvider = "custom",
                cloudBaseUrls = it.cloudBaseUrls + ("custom" to "http://127.0.0.1:${server.port}/v1"),
                cloudModels = it.cloudModels + ("custom" to "mock-model"),
                cloudRpm = it.cloudRpm + ("custom" to 600),
                cloudParallel = 4,
                cloudFallback = false,
            )
        }
        graph.codex.cloudChanged()
        check(graph.codex.usingCloud) { "Codex isn't using the provider: ${graph.codex.waitingReason()}" }
    }

    /**
     * OpenAI-compatible chat completions naming the people and places of the test novel. With [quotaFirst] the
     * first request is answered as a used-up daily quota (429, Retry-After: [QUOTA_WAIT] s), as Groq answers one.
     */
    private class MockProvider(
        private val quotaFirst: Boolean = true,
        /** Seconds the used-up quota says to wait (Retry-After). */
        private val retryAfter: Int = QUOTA_WAIT,
    ) : AutoCloseable {
        private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val port: Int = socket.localPort
        val requests = AtomicInteger()
        private val times = java.util.Collections.synchronizedList(ArrayList<Long>())

        @Volatile var quotaAt = 0L

        @Volatile var firstOkAfterQuota = 0L
        val badKey = AtomicInteger()
        private val active = AtomicInteger()
        val maxActive = AtomicInteger()
        val refineAsks = AtomicInteger()

        @Volatile var sawNote = false

        init {
            thread(isDaemon = true) {
                while (!socket.isClosed) {
                    val s = runCatching { socket.accept() }.getOrNull() ?: break
                    thread(isDaemon = true) { runCatching { s.use(::serve) } }
                }
            }
        }

        private fun serve(s: Socket) {
            val input = s.getInputStream().buffered()

            fun line(): String {
                val b = StringBuilder()
                while (true) {
                    val c = input.read()
                    if (c < 0 || c == '\n'.code) break
                    if (c != '\r'.code) b.append(c.toChar())
                }
                return b.toString()
            }
            val request = line()
            val headers = HashMap<String, String>()
            while (true) {
                val h = line()
                if (h.isEmpty()) break
                val i = h.indexOf(':')
                if (i > 0) headers[h.substring(0, i).trim().lowercase()] = h.substring(i + 1).trim()
            }
            val length = headers["content-length"]?.toIntOrNull() ?: 0
            val body = ByteArray(length)
            var read = 0
            while (read < length) read += input.read(body, read, length - read).takeIf { it > 0 } ?: break
            if (headers["authorization"] != "Bearer $KEY") badKey.incrementAndGet()
            val (code, extra, text) =
                when {
                    request.startsWith("GET") -> {
                        Triple(200, "", JSONObject().put("data", JSONArray().put(JSONObject().put("id", "mock-model"))).toString())
                    }

                    // The quota stays used up for every request in the first burst, as a real provider's would.
                    requests.incrementAndGet().let { n ->
                        times += System.currentTimeMillis()
                        quotaFirst && (n == 1 || System.currentTimeMillis() < quotaAt + 3_000)
                    } -> {
                        if (quotaAt == 0L) quotaAt = System.currentTimeMillis()
                        val message = "Rate limit reached for model on tokens per day (TPD): Limit 100000, Used 100000."
                        Triple(
                            429,
                            "Retry-After: $retryAfter\r\n",
                            JSONObject().put("error", JSONObject().put("message", message)).toString(),
                        )
                    }

                    else -> {
                        val now = active.incrementAndGet()
                        maxActive.accumulateAndGet(now) { a, b -> maxOf(a, b) }
                        Thread.sleep(1_500)
                        active.decrementAndGet()
                        if (firstOkAfterQuota == 0L) firstOkAfterQuota = System.currentTimeMillis()
                        Triple(200, "", answer(String(body, Charsets.UTF_8)))
                    }
                }
            val bytes = text.toByteArray(Charsets.UTF_8)
            val head =
                "HTTP/1.1 $code X\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\n${extra}Connection: close\r\n\r\n"
            s.getOutputStream().apply {
                write(head.toByteArray(Charsets.US_ASCII))
                write(bytes)
                flush()
            }
        }

        private fun answer(request: String): String {
            val prompt =
                JSONObject(request).getJSONArray("messages").let { m ->
                    (0 until m.length()).joinToString("\n") { m.getJSONObject(it).optString("content") }
                }
            if ("You write short wiki entries" in prompt) {
                // A description: prose from the facts it was given.
                val text =
                    if ("lighthouse" in prompt) {
                        "Mara Quill keeps the lighthouse above Port Ellery, the harbor town she comes from."
                    } else {
                        "Mara Quill is a courier from Port Ellery."
                    }
                return completion(text)
            }
            if ("Reader's request:" in prompt) {
                // Improve this entry: answer from the first passage shown, as its label says.
                refineAsks.incrementAndGet()
                if ("She isn't a courier" in prompt) sawNote = true
                val label = Regex("""\[(\d+:\d+)]""").find(prompt)?.groupValues?.get(1) ?: "0:0"
                val refined =
                    JSONObject()
                        .put("type", "lighthouse keeper")
                        .put("cat", "character")
                        .put(
                            "facts",
                            JSONArray().put(JSONObject().put("p", label).put("text", "Mara Quill keeps the lighthouse above Port Ellery.")),
                        ).put("links", JSONArray().put(JSONObject().put("p", label).put("rel", "from").put("to", "Port Ellery")))
                return completion(refined.toString())
            }
            val entities = JSONArray()
            if ("Mara Quill" in prompt) {
                entities.put(
                    JSONObject()
                        .put("name", "Mara Quill")
                        .put("cat", "character")
                        .put("type", "courier")
                        .put(
                            "facts",
                            JSONArray().put(JSONObject().put("p", 0).put("text", "Mara Quill is a courier bound for Port Ellery.")),
                        ).put("links", JSONArray().put(JSONObject().put("p", 0).put("rel", "from").put("to", "Port Ellery"))),
                )
                entities.put(JSONObject().put("name", "Port Ellery").put("cat", "place").put("type", "harbor town"))
            }
            return completion(JSONObject().put("entities", entities).toString())
        }

        private fun completion(content: String): String =
            JSONObject()
                .put("id", "mock")
                .put("object", "chat.completion")
                .put(
                    "choices",
                    JSONArray().put(
                        JSONObject()
                            .put("index", 0)
                            .put("message", JSONObject().put("role", "assistant").put("content", content))
                            .put("finish_reason", "stop"),
                    ),
                ).put("usage", JSONObject().put("total_tokens", 100))
                .toString()

        fun requestsBetween(
            from: Long,
            to: Long,
        ): Int = synchronized(times) { times.count { it in from..to } }

        override fun close() = socket.close()
    }

    // The test novel

    private suspend fun importNovel(): Book {
        val file = File(context.cacheDir, "long-road-north.epub")
        writeNovel(file)
        val book = graph.library.import(Uri.fromFile(file)).getOrThrow()
        note("${book.chapters} chapters, story starts at ${book.storyStart}, ${file.length() / 1_000_000} MB")
        check(book.chapters >= CHAPTERS) { "only ${book.chapters} chapters" }
        return book
    }

    /** A plain EPUB 3 of [CHAPTERS] chapters of about 2,500 words each, made of ordinary dictionary words. */
    private fun writeNovel(file: File) {
        val random = Random(7)

        fun paragraph(): String = (1..100).joinToString(" ") { WORDS[random.nextInt(WORDS.size)] }.replaceFirstChar(Char::uppercase) + "."
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            val mime = "application/epub+zip".toByteArray()
            zip.putNextEntry(
                ZipEntry("mimetype").apply {
                    method = ZipEntry.STORED
                    size = mime.size.toLong()
                    compressedSize = size
                    crc = CRC32().apply { update(mime) }.value
                },
            )
            zip.write(mime)
            zip.closeEntry()

            fun put(
                name: String,
                text: String,
            ) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            put(
                "META-INF/container.xml",
                XML + """<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles>""" +
                    """<rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>""" +
                    "</rootfiles></container>",
            )
            val ids = (1..CHAPTERS).map { "c%04d".format(it) }
            put(
                "OEBPS/content.opf",
                // Built line by line: the XML declaration has to be the very first thing in the file.
                XML + """<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id">""" +
                    """<metadata xmlns:dc="http://purl.org/dc/elements/1.1/">""" +
                    """<dc:identifier id="id">urn:uuid:5d1f6a52-folio-test-novel</dc:identifier>""" +
                    "<dc:title>The Long Road North</dc:title><dc:creator>Folio Tests</dc:creator><dc:language>en</dc:language>" +
                    """<meta property="dcterms:modified">2026-12-16T00:00:00Z</meta></metadata><manifest>""" +
                    """<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>""" +
                    ids.joinToString("") { """<item id="$it" href="$it.xhtml" media-type="application/xhtml+xml"/>""" } +
                    "</manifest><spine>" + ids.joinToString("") { """<itemref idref="$it"/>""" } + "</spine></package>",
            )
            put(
                "OEBPS/nav.xhtml",
                XML + """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">""" +
                    """<head><title>Contents</title></head><body><nav epub:type="toc"><ol>""" +
                    ids.withIndex().joinToString("") { (i, id) -> """<li><a href="$id.xhtml">Chapter ${i + 1}</a></li>""" } +
                    "</ol></nav></body></html>",
            )
            for ((i, id) in ids.withIndex()) {
                val n = i + 1
                val paragraphs = MutableList(PARAGRAPHS) { paragraph() }
                if (n <= 12) paragraphs[0] = "Mara Quill walked the coast road to Port Ellery. " + paragraphs[0]
                if (n == UNIQUE_CHAPTER) paragraphs[10] = paragraphs[10].replaceFirst(" ", " $UNIQUE ")
                put(
                    "OEBPS/$id.xhtml",
                    XML + """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Chapter $n</title></head>""" +
                        "<body><h1>Chapter $n</h1>" + paragraphs.joinToString("") { "<p>$it</p>" } + "</body></html>",
                )
            }
        }
    }

    // Reader helpers

    private fun openReader(book: Book) {
        launch(ReaderActivity.intent(context, book.id))
        device.wait(Until.hasObject(By.pkg(context.packageName).depth(0)), 10_000)
        Thread.sleep(12_000)
        shot("reader")
    }

    private fun showOverlay() {
        repeat(3) {
            if (device.hasObject(By.desc("Search the book"))) return
            device.click(device.displayWidth / 2, device.displayHeight / 2)
            device.wait(Until.hasObject(By.desc("Search the book")), 2_000)
        }
        check(device.hasObject(By.desc("Search the book"))) { "the reader's top bar didn't open" }
    }

    private fun hideOverlay() {
        settle()
        if (device.hasObject(By.desc("Search the book"))) device.click(device.displayWidth / 2, device.displayHeight / 2)
        settle()
    }

    /** Long-presses a word in the page until the selection menu shows; returns where. */
    private fun select(): Pair<Int, Int> {
        // A busy emulator sometimes puts up "<app> isn't responding" over everything; it isn't Folio, so wait it out.
        if (device.hasObject(By.textContains("isn't responding"))) {
            device.findObject(By.text("Wait"))?.click()
            settle()
        }
        hideOverlay()
        val x = device.displayWidth / 2
        for (y in listOf(0.42, 0.55, 0.3, 0.65).map { (device.displayHeight * it).toInt() }) {
            device.swipe(x, y, x, y, 150)
            if (device.wait(Until.hasObject(By.text("Highlight")), 4_000)) return x to y
            device.click(x, device.displayHeight - 10)
            settle()
        }
        shot("no-selection")
        error("no selection menu after a long press")
    }

    /** Taps [name] in the selection menu, looking in its overflow if needed. */
    private fun selectionAction(name: String) {
        if (!device.hasObject(By.text(name))) {
            (device.findObject(By.desc("More options")) ?: device.findObject(By.descContains("More")))?.click()
            device.wait(Until.hasObject(By.text(name)), 3_000)
        }
        tap(By.text(name))
        settle()
    }

    /** The bottom bar's tab, not a button with the same name on the page (the Library card has "Codex"). */
    private fun tapTab(name: String) {
        repeat(5) {
            try {
                val node =
                    device.wait(Until.findObjects(By.text(name)), 5_000)?.maxByOrNull { it.visibleBounds.centerY() } ?: return@repeat
                node.click()
                return
            } catch (_: StaleObjectException) {
                Thread.sleep(500)
            }
        }
        error("couldn't tap the $name tab")
    }

    private fun tap(selector: BySelector) {
        repeat(5) {
            try {
                val node: UiObject2 = device.wait(Until.findObject(selector), 5_000) ?: return@repeat
                node.click()
                return
            } catch (_: StaleObjectException) {
                Thread.sleep(500)
            }
        }
        error("couldn't tap $selector")
    }

    private fun launch(intent: Intent) {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        settle()
    }

    private fun settle() {
        device.waitForIdle()
        Thread.sleep(1_200)
    }

    private fun shot(name: String) {
        device.takeScreenshot(File(out, "$name.png"))
    }

    private suspend fun <T> poll(
        seconds: Int,
        get: suspend () -> T?,
    ): T? {
        val end = SystemClock.elapsedRealtime() + seconds * 1_000L
        while (SystemClock.elapsedRealtime() < end) {
            get()?.let { return it }
            Thread.sleep(500)
        }
        return get()
    }

    // Reporting

    private fun note(text: String) {
        report.append("    ").append(text).append('\n')
    }

    private suspend fun <T> step(
        name: String,
        block: suspend () -> T,
    ): T? {
        val only = InstrumentationRegistry.getArguments().getString("only")
        if (only != null && "import" !in name && !Regex(only).containsMatchIn(name)) return null
        report.append(name).append('\n')
        val start = SystemClock.elapsedRealtime()
        return try {
            block().also { report.append("  OK (${(SystemClock.elapsedRealtime() - start) / 1_000}s)\n") }
        } catch (e: Throwable) {
            failures += "$name: ${e.message}"
            report.append("  FAILED: ${e.message}\n")
            runCatching { shot("failed-${failures.size}") }
            runCatching { device.pressBack() }
            null
        }
    }

    private fun finish() {
        File(out, "report.txt").writeText(report.toString())
        if (failures.isNotEmpty()) fail(failures.joinToString("\n"))
    }

    private companion object {
        const val CHAPTERS = 650
        const val PARAGRAPHS = 25
        const val UNIQUE_CHAPTER = 600
        const val UNIQUE = "Silverquill"
        const val COMMON = "lantern"
        const val KEY = "test-key-folio"
        const val QUOTA_WAIT = 25
        const val XML = """<?xml version="1.0" encoding="UTF-8"?>"""
        val WORDS =
            (
                "harbor lantern river stone running quiet forest road mountain winter garden window letter journey " +
                    "silver morning evening shadow bridge village market tower castle ocean wind rain thunder candle " +
                    "basket bread cloak horse carriage merchant soldier captain sailor island valley meadow orchard " +
                    "whisper laughter promise secret danger courage memory dream feather ribbon blanket kettle " +
                    "walked carried opened followed watched gathered crossed climbed listened remembered wandered " +
                    "bright dark gentle heavy narrow ancient golden broken distant hidden"
            ).split(' ')
    }
}
