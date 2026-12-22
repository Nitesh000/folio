package io.github.nitesh000.folio

import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import io.github.nitesh000.codex.epub.EpubBook
import io.github.nitesh000.codex.model.Entity
import io.github.nitesh000.codex.model.EntityCategory
import io.github.nitesh000.codex.model.Fact
import io.github.nitesh000.codex.model.FactKind
import io.github.nitesh000.codex.model.Position
import io.github.nitesh000.codex.model.TaggedName
import io.github.nitesh000.folio.codex.cloud.CloudUnavailable
import io.github.nitesh000.folio.codex.cloud.ProviderNotice
import io.github.nitesh000.folio.data.Book
import io.github.nitesh000.folio.data.CloudSlot
import io.github.nitesh000.folio.data.CodexEngine
import io.github.nitesh000.folio.data.ReaderTheme
import io.github.nitesh000.folio.data.ThemeMode
import io.github.nitesh000.folio.ui.FolioActivity
import io.github.nitesh000.folio.ui.reader.ReaderActivity
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Captures the Play Store screenshots on an emulator (see .github/workflows/store-assets.yml). Not a regular
 * test: it needs book.epub in androidTest assets, which the workflow downloads (Treasure Island, public domain).
 *
 * No language model runs on the emulator, so the Codex shown is seeded here with a few facts from the first
 * chapters of the book, in the same form Codex stores what it extracts.
 */
@RunWith(AndroidJUnit4::class)
class StoreScreenshots {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(inst)
    private val context = inst.targetContext
    private val graph = (context.applicationContext as FolioApp).graph
    private val out = File(context.getExternalFilesDir(null), "store").apply { mkdirs() }

    @Test
    fun capture() =
        runBlocking {
            // Every lookup first waits for the screen to go idle, 10 s by default; a moving part makes each one cost that.
            Configurator.getInstance().waitForIdleTimeout = 1_000
            val book = importBook()
            val reading = seedCodex(book)
            graph.codex.holds.start(book.id)
            graph.library.setPosition(book, reading)
            // Warm the reader once: the very first WebView layout on the emulator can stay blank for a while.
            launch(ReaderActivity.intent(context, book.id))
            Thread.sleep(12_000)
            device.pressBack()
            for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
                val dark = mode == ThemeMode.DARK
                graph.settings.updateApp { it.copy(themeMode = mode) }
                graph.settings.updateReader { it.copy(theme = if (dark) ReaderTheme.DARK else ReaderTheme.SEPIA) }
                val tag = if (dark) "dark" else "light"
                shots(book, tag)
            }
            // Hierarchies drawn whole, from later in the book: the ship's ranks, the map, the crews.
            val later = seedVoyage(book)
            graph.library.setPosition(graph.library.book(book.id)!!, later)
            for (mode in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
                val dark = mode == ThemeMode.DARK
                graph.settings.updateApp { it.copy(themeMode = mode) }
                hierarchyShots(graph.library.book(book.id)!!, if (dark) "dark" else "light")
            }
        }

    private fun shots(
        book: Book,
        tag: String,
    ) {
        launch(Intent(context, FolioActivity::class.java))
        device.wait(Until.hasObject(By.text("Continue reading")), 15_000)
        settle()
        shot("1-library-$tag")

        // The grid tile, not the "Continue reading" card above it.
        tap(By.desc("Cover of ${book.title}"), long = true, last = true)
        settle()
        shot("2-book-$tag")
        // Into the Codex from the Continue card's own button (the sheet's Open Codex sits below the fold).
        device.pressBack()
        settle()
        tapCardCodex()
        device.wait(Until.hasObject(By.text("Search the wiki")), 8_000)
        settle()
        shot("3-codex-$tag")
        // The wiki's front page: masthead, search, featured characters, then the categories below.
        scrollBy(device.displayHeight / 3)
        shot("3b-codex-browse-$tag")
        scrollTo(By.text("See all"), up = true)
        tap(By.text("See all"))
        device.wait(Until.hasObject(By.textStartsWith("Jim")), 5_000)
        settle()
        shot("3c-codex-category-$tag")
        tap(By.textStartsWith("Jim"))
        device.wait(Until.hasObject(By.text("Overview")), 8_000)
        Thread.sleep(2_500)
        shot("4-codex-entry-$tag")
        device.dumpWindowHierarchy(File(out, "4-codex-entry-$tag.xml"))
        scrollBy(device.displayHeight / 2)
        shot("4b-codex-entry-sections-$tag")
        scrollBy(device.displayHeight / 2)
        shot("4c-codex-entry-history-$tag")
        // A related entry, from the entry's own links.
        repeat(4) { scrollBy(-device.displayHeight / 2) }
        tap(By.text("Admiral Benbow"))
        device.wait(Until.hasObject(By.textStartsWith("Inn")), 5_000)
        settle()
        shot("4d-codex-place-$tag")

        launch(Intent(context, FolioActivity::class.java))
        device.wait(Until.hasObject(By.text("Continue reading")), 15_000)
        settle()
        tap(By.text("Settings"))
        device.wait(Until.hasObject(By.text("Codex & AI model")), 5_000)
        settle()
        shot("7-settings-$tag")
        repeat(3) {
            if (device.hasObject(By.text("Pure black in dark mode"))) return@repeat
            tap(By.text("Appearance"))
            device.wait(Until.hasObject(By.text("Pure black in dark mode")), 3_000)
        }
        settle()
        shot("8-appearance-$tag")
        device.pressBack()
        device.wait(Until.hasObject(By.text("Codex & AI model")), 5_000)
        tap(By.text("Codex & AI model"))
        // The emulator has no AICore, so the Gemini Nano card must say so rather than crash.
        device.wait(Until.hasObject(By.text("Gemini Nano")), 5_000)
        device.wait(Until.hasObject(By.textStartsWith("Not available")), 8_000)
        settle()
        shot("9-model-$tag")
        device.pressBack()
        device.wait(Until.hasObject(By.text("Codex & AI model")), 5_000)
        tapTab("Codex")
        device.wait(Until.hasObject(By.textStartsWith("Caught up")), 8_000)
        settle()
        shot("10-codex-shelf-$tag")
        providersAndControls(book, tag)

        launch(ReaderActivity.intent(context, book.id))
        // The first open lays out the whole chapter in a WebView; give it time.
        device.wait(Until.hasObject(By.pkg(context.packageName).depth(0)), 10_000)
        Thread.sleep(10_000)
        shot("5-reader-$tag")
        device.click(device.displayWidth / 2, device.displayHeight / 2)
        settle()
        tap(By.text("Aa"))
        settle()
        shot("6-reader-settings-$tag")
        device.pressBack()
        settle()

        // The chapter list's own filter, from a freshly opened reader with its buttons showing.
        launch(ReaderActivity.intent(context, book.id))
        Thread.sleep(6_000)
        showReaderButtons()
        tap(By.desc("Contents"))
        device.wait(Until.findObject(By.clazz("android.widget.EditText")), 5_000)?.text = "black"
        device.wait(Until.hasObject(By.textEndsWith(" chapters")), 5_000)
        device.pressBack() // the keyboard
        settle()
        shot("13-contents-filter-$tag")
        device.pressBack()
        settle()

        // A reader button says what it did.
        showReaderButtons()
        tap(By.desc("Hide Codex names"))
        device.wait(Until.hasObject(By.text("Codex names hidden")), 3_000)
        Thread.sleep(400)
        shot("14-toast-$tag")
        Thread.sleep(3_000)
        tap(By.desc("Show Codex names"))
        Thread.sleep(3_000)

        // About.
        launch(Intent(context, FolioActivity::class.java))
        device.wait(Until.hasObject(By.text("Continue reading")), 15_000)
        tap(By.text("Settings"))
        device.wait(Until.hasObject(By.text("Codex & AI model")), 5_000)
        scrollTo(By.text("About"))
        tap(By.text("About"))
        device.wait(Until.hasObject(By.text("Made by Nitesh000")), 5_000)
        settle()
        shot("15-about-$tag")
        scrollBy(device.displayHeight / 2)
        shot("15b-about-links-$tag")
    }

    /**
     * Codex with an AI provider and two fallbacks, the main one at its limit: the settings rows, the notice
     * posted when Codex moves on, and the Start/Pause/Stop controls. The keys are dummies; the book is paused
     * first, so nothing is ever sent.
     */
    private fun providersAndControls(
        book: Book,
        tag: String,
    ) {
        val codex = graph.codex
        codex.holds.pause(book.id)
        codex.keys.set("gemini", "demo-key-for-screenshots")
        codex.keys.set("fb:or", "demo-key-for-screenshots")
        codex.keys.set("fb:groq", "demo-key-for-screenshots")
        graph.settings.updateApp {
            it.copy(
                codexEngine = CodexEngine.CLOUD,
                cloudProvider = "gemini",
                cloudFallbacks =
                    listOf(
                        CloudSlot("or", "openrouter", model = "deepseek/deepseek-chat-v3-0324:free"),
                        CloudSlot("groq", "groq"),
                        CloudSlot("mistral", "mistral"),
                    ),
            )
        }
        codex.release()
        codex.cloudChanged()
        val links = codex.links()
        val resetAt = System.currentTimeMillis() + 3 * 3_600_000L + 25 * 60_000L
        val switch =
            codex.chain.refused(
                links.filter { it.config != null },
                links.first(),
                CloudUnavailable("The provider's daily limit is used up.", temporary = true, resumeAt = resetAt),
            )

        launch(Intent(context, FolioActivity::class.java))
        device.wait(Until.hasObject(By.text("Continue reading")), 15_000)
        tap(By.text("Settings"))
        device.wait(Until.hasObject(By.text("Codex & AI model")), 5_000)
        tap(By.text("Codex & AI model"))
        device.wait(Until.hasObject(By.text("Provider")), 5_000)
        scrollTo(By.text("Provider"))
        settle()
        shot("11-provider-$tag")
        bringToTop(By.text("Fallback providers"))
        shot("11b-fallbacks-$tag")

        // The notice, as Codex posts it when it moves on.
        inst.uiAutomation.grantRuntimePermission(context.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        switch?.let { ProviderNotice.post(context, it) }
        device.openNotification()
        device.wait(Until.hasObject(By.textContains("hit its limit")), 5_000)
        settle()
        shot("12-notification-$tag")
        device.pressBack()
        settle()

        // Controls on the Codex shelf: paused (Resume, Stop), then off (Start).
        launch(Intent(context, FolioActivity::class.java))
        device.wait(Until.hasObject(By.text("Continue reading")), 15_000)
        tapTab("Codex")
        device.wait(Until.hasObject(By.text("Resume")), 8_000)
        settle()
        shot("10b-codex-paused-$tag")
        codex.holds.forget(book.id)
        device.wait(Until.hasObject(By.text("Start")), 5_000)
        settle()
        shot("10c-codex-off-$tag")

        graph.settings.updateApp { it.copy(codexEngine = CodexEngine.PHONE, cloudFallbacks = emptyList()) }
        listOf("gemini", "fb:or", "fb:groq").forEach { codex.keys.set(it, null) }
        codex.release()
        codex.cloudChanged()
        codex.holds.start(book.id)
    }

    /** Taps the middle of the page until the reader's buttons show. */
    private fun showReaderButtons() {
        repeat(3) {
            if (device.hasObject(By.desc("Contents"))) return
            device.click(device.displayWidth / 2, device.displayHeight / 2)
            settle()
        }
    }

    /** Scrolls until [selector] sits near the top of the screen. */
    private fun bringToTop(selector: BySelector) {
        scrollTo(selector)
        val target = device.displayHeight / 6
        val x = device.displayWidth / 2
        // Short, slow drags, checking after each: one long drag can fling the heading off the top.
        for (attempt in 1..6) {
            val y = device.findObject(selector)?.visibleBounds?.top
            when {
                y == null -> {
                    scrollBy(-device.displayHeight / 6)
                }

                y > target + 60 -> {
                    val from = device.displayHeight * 3 / 4
                    device.swipe(x, from, x, from - minOf(y - target, device.displayHeight / 3), 200)
                    settle()
                }

                else -> {
                    return
                }
            }
        }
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

    /** Waits for [selector] and taps it, retrying while Compose recomposes the node away. */
    private fun tap(
        selector: BySelector,
        long: Boolean = false,
        last: Boolean = false,
    ) {
        repeat(5) {
            try {
                val node =
                    if (last) {
                        device.wait(Until.findObjects(selector), 5_000)?.lastOrNull()
                    } else {
                        device.wait(Until.findObject(selector), 5_000)
                    } ?: return@repeat
                if (long) node.longClick() else node.click()
                return
            } catch (_: StaleObjectException) {
                Thread.sleep(500)
            }
        }
    }

    /** Drags the lower part of the screen upward (or down, with [up]) until [selector] shows up. */
    private fun scrollTo(
        selector: BySelector,
        up: Boolean = false,
    ) {
        // Quarter-screen steps, looking after each, so a short section between two long ones isn't skipped.
        repeat(8) {
            if (device.hasObject(selector)) return
            scrollBy(if (up) -device.displayHeight / 4 else device.displayHeight / 4)
        }
    }

    /** Scrolls the content by about [dy] pixels; negative goes back up. */
    private fun scrollBy(dy: Int) {
        val x = device.displayWidth / 2
        val from = if (dy > 0) device.displayHeight * 4 / 5 else device.displayHeight / 4
        // Slow enough not to fling, so each scroll moves by about dy and never skips past a target.
        device.swipe(x, from, x, (from - dy).coerceIn(device.displayHeight / 8, device.displayHeight * 7 / 8), 100)
        settle()
    }

    private fun launch(intent: Intent) {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    }

    private fun settle() {
        // Bounded: an animation that never stops (the wavy progress line) would hold a bare waitForIdle for its full timeout.
        device.waitForIdle(2_000)
        Thread.sleep(1_500)
        dismissSystemDialogs()
    }

    /** The emulator's launcher sometimes stalls ("isn't responding"); wait it out rather than shoot the dialog. */
    private fun dismissSystemDialogs() {
        repeat(3) {
            if (!device.hasObject(By.textEndsWith("isn't responding"))) return
            device.findObject(By.text("Wait"))?.click()
            Thread.sleep(1_000)
        }
    }

    private fun shot(name: String) {
        dismissSystemDialogs()
        Log.i("folio", "store shot $name")
        device.takeScreenshot(File(out, "$name.png"))
    }

    private suspend fun importBook(): Book {
        val file = File(context.cacheDir, "book.epub")
        inst.context.assets
            .open("book.epub")
            .use { input -> file.outputStream().use { input.copyTo(it) } }
        return graph.library.import(Uri.fromFile(file)).getOrThrow()
    }

    private fun openCodex(book: Book) {
        launch(Intent(context, FolioActivity::class.java))
        device.wait(Until.hasObject(By.text("Continue reading")), 15_000)
        settle()
        tapCardCodex()
        device.wait(Until.hasObject(By.text("Search the wiki")), 8_000)
        settle()
    }

    /** The Continue card's Codex button: the highest "Codex" on the Library, above the bottom bar's tab of that name. */
    private fun tapCardCodex() {
        repeat(5) {
            try {
                val nodes = device.wait(Until.findObjects(By.text("Codex")), 5_000).orEmpty()
                if (nodes.size >= 2) {
                    nodes.minBy { it.visibleBounds.centerY() }.click()
                    return
                }
            } catch (_: StaleObjectException) {
            }
            Thread.sleep(500)
        }
        error("couldn't find the Continue card's Codex button")
    }

    private fun category(
        book: Book,
        title: String,
    ) {
        openCodex(book)
        // The card is labelled "World, 11 entries". Bring it to the middle, tap, and check the page opened (its
        // title in the top bar); a tap can land while the list is still settling, so try again if not.
        val card = By.descStartsWith("$title, ")
        val h = device.displayHeight
        for (round in 1..3) {
            for (attempt in 1..6) {
                val b = device.findObject(card)?.visibleBounds
                // Whole on screen (a card is 140 dp tall), not a sliver at an edge.
                if (b != null && b.height() > 250 && b.top > h / 8 && b.bottom < h * 7 / 8) break
                scrollBy(
                    when {
                        b != null && b.centerY() < h / 2 -> -h / 5
                        b != null -> h / 5
                        attempt > 3 -> -h / 3
                        else -> h / 3
                    },
                )
            }
            device.findObject(card)?.click()
            // The front page's search field goes once the category is open.
            if (device.wait(Until.gone(By.text("Search the wiki")), 6_000)) {
                settle()
                return
            }
        }
        device.dumpWindowHierarchy(File(out, "fail-category-$title.xml"))
        settle()
    }

    private fun hierarchyShots(
        book: Book,
        tag: String,
    ) {
        category(book, "Power systems")
        device.wait(Until.hasObject(By.text("Highest")), 5_000)
        settle()
        shot("16-codex-ladder-$tag")
        device.dumpWindowHierarchy(File(out, "16-codex-ladder-$tag.xml"))
        // The world one level at a time: the top level, inside a place, then the whole map at once.
        category(book, "World")
        device.wait(Until.hasObject(By.text("Treasure Island")), 5_000)
        settle()
        shot("17-codex-world-tree-$tag")
        // The card, not a "Treasure Island" higher up the page.
        tap(By.text("Treasure Island"), last = true)
        device.wait(Until.hasObject(By.text("Skeleton Island")), 5_000)
        settle()
        shot("17b-codex-world-inside-$tag")
        device.pressBack()
        device.wait(Until.hasObject(By.text("Whole map")), 5_000)
        tap(By.text("Whole map"))
        settle()
        scrollBy(device.displayHeight / 5)
        shot("17c-codex-world-map-$tag")
        category(book, "Groups")
        device.wait(Until.hasObject(By.textContains("Hispaniola")), 5_000)
        settle()
        shot("18-codex-groups-tree-$tag")
        tap(By.text("The Hispaniola's crew"))
        device.wait(Until.hasObject(By.text("The mutineers")), 5_000)
        settle()
        shot("18b-codex-groups-tree-$tag")
        // A person's page shows where they stand on the ladder.
        tap(By.text("The mutineers"))
        device.wait(Until.hasObject(By.text("Israel Hands")), 5_000)
        settle()
        for (attempt in 1..3) {
            tap(By.text("Israel Hands"), last = true)
            if (device.wait(Until.hasObject(By.text("Overview")), 6_000)) break
        }
        settle()
        for (attempt in 1..4) {
            if (device.hasObject(By.text("Lowest"))) break
            scrollBy(device.displayHeight / 3)
        }
        shot("19-codex-rank-on-entry-$tag")
    }

    /**
     * Seeds hierarchies from the voyage, the way Codex stores what it extracts: the ship's company as a ladder
     * of ranks with who holds each, the places of England and the island nested inside each other, and the
     * crews with their members. Returns the chapter to read up to.
     */
    private suspend fun seedVoyage(book: Book): Int {
        val chapters =
            EpubBook(book.file, book.id).use { src ->
                (book.storyStart until book.chapters).map { src.chapter(it) }
            }

        fun first(vararg texts: String): Position? {
            for (c in chapters) {
                val p = c.paragraphs.indexOfFirst { para -> texts.any { para.contains(it, ignoreCase = true) } }
                if (p >= 0) return Position(c.index, p)
            }
            return null
        }
        val existing =
            graph.codex.store
                .entities(book.id)
                .associateBy { it.id }
        val entities = ArrayList<Entity>()
        val facts = ArrayList<Fact>()

        fun entity(
            id: String,
            category: EntityCategory,
            type: String,
            name: String,
            vararg anchors: String,
        ): Position? {
            existing[id]?.let { return it.firstAppearance }
            val at = first(*anchors.ifEmpty { arrayOf(name) }) ?: return null
            entities += Entity(id, category, type, listOf(TaggedName(name, at)), at)
            return at
        }

        fun fact(
            who: String,
            kind: FactKind,
            text: String,
            related: String?,
            vararg anchors: String,
            value: String? = null,
        ) {
            val since = (entities.firstOrNull { it.id == who } ?: existing[who])?.firstAppearance ?: return
            val rel = related?.let { r -> (entities.firstOrNull { it.id == r } ?: existing[r])?.firstAppearance ?: return }
            val where = listOfNotNull(first(*anchors) ?: since, since, rel).max()
            facts += Fact("$who-${kind.name}-${facts.size}", who, where, kind, text, relatedEntityId = related, value = value)
        }

        // The ship's company, lowest to highest, and who holds each rank.
        val ranks =
            listOf(
                Triple("rank-cabin-boy", "Cabin-boy", arrayOf("cabin-boy", "cabin boy")),
                Triple("rank-seaman", "Able seaman", arrayOf("able seaman", "seamen")),
                Triple("rank-coxswain", "Coxswain", arrayOf("coxswain")),
                Triple("rank-boatswain", "Boatswain", arrayOf("boatswain")),
                Triple("rank-mate", "Mate", arrayOf("the mate")),
                Triple("rank-captain", "Captain", arrayOf("Captain Smollett")),
            )
        val company = "The ship's company"
        ranks.forEach { (id, name, anchors) -> entity(id, EntityCategory.POWER_STAGE, company, name, *anchors) }
        ranks.zipWithNext().forEach { (lo, hi) ->
            fact(lo.first, FactKind.STAGE_ORDER, "${lo.second} is below ${hi.second}.", hi.first, *hi.third, value = company)
        }

        data class Hand(
            val id: String,
            val name: String,
            val type: String,
            val rank: String?,
            val crew: String?,
        )
        val hands =
            listOf(
                Hand("jim-hawkins", "Jim Hawkins", "narrator", "rank-cabin-boy", "crew-loyal"),
                Hand("captain-smollett", "Captain Smollett", "captain", "rank-captain", "crew-loyal"),
                Hand("mr-arrow", "Mr. Arrow", "mate", "rank-mate", "crew-mutineers"),
                Hand("job-anderson", "Job Anderson", "boatswain", "rank-boatswain", "crew-mutineers"),
                Hand("israel-hands", "Israel Hands", "coxswain", "rank-coxswain", "crew-mutineers"),
                Hand("long-john-silver", "Long John Silver", "ship's cook", null, "crew-mutineers"),
                Hand("abraham-gray", "Abraham Gray", "carpenter's mate", "rank-seaman", "crew-loyal"),
                Hand("dr-livesey", "Dr. Livesey", "doctor", null, "crew-loyal"),
                Hand("squire-trelawney", "Squire Trelawney", "squire", null, "crew-loyal"),
                Hand("tom-redruth", "Tom Redruth", "gamekeeper", null, "crew-loyal"),
                Hand("george-merry", "George Merry", "seaman", "rank-seaman", "crew-mutineers"),
                Hand("the-captain", "the captain", "old seaman", null, "crew-flint"),
                Hand("black-dog", "Black Dog", "seaman", null, "crew-flint"),
                Hand("pew", "Pew", "blind beggar", null, "crew-flint"),
            )
        // Crews: the ship's company holds the loyal party and the mutineers; Flint's old crew stands apart.
        entity("crew-hispaniola", EntityCategory.GROUP, "ship's crew", "The Hispaniola's crew", "Hispaniola")
        entity("crew-loyal", EntityCategory.GROUP, "faction", "The captain's party", "our party", "the captain's side", "Hispaniola")
        entity("crew-mutineers", EntityCategory.GROUP, "faction", "The mutineers", "mutineers")
        entity("crew-flint", EntityCategory.GROUP, "pirate crew", "Flint's crew", "Flint's crew", "Flint's old crew", "Flint")
        fact("crew-loyal", FactKind.PART_OF, "The captain's party is part of the Hispaniola's crew.", "crew-hispaniola", "mutineers")
        fact("crew-mutineers", FactKind.PART_OF, "The mutineers are part of the Hispaniola's crew.", "crew-hispaniola", "mutineers")
        hands.forEach { h ->
            entity(h.id, EntityCategory.CHARACTER, h.type, h.name)
            h.rank?.let { fact(h.id, FactKind.RANK, "${h.name} serves as ${ranks.first { r -> r.first == it }.second.lowercase()}.", it) }
            h.crew?.let { crew ->
                val group = (entities.firstOrNull { it.id == crew } ?: existing[crew])?.names?.firstOrNull()?.name ?: return@let
                fact(h.id, FactKind.AFFILIATION, "${h.name} sides with ${group.replaceFirstChar { it.lowercase() }}.", crew, "mutineers")
            }
        }

        // The map, as far as the story has gone.
        entity("england", EntityCategory.PLACE, "country", "England")
        entity("bristol", EntityCategory.PLACE, "port city", "Bristol")
        entity("black-hill-cove", EntityCategory.PLACE, "cove", "Black Hill Cove")
        entity("spy-glass-inn", EntityCategory.PLACE, "tavern", "The Spy-glass", "Spy-glass")
        entity("treasure-island", EntityCategory.PLACE, "island", "Treasure Island")
        entity("spy-glass-hill", EntityCategory.PLACE, "hill", "Spy-glass Hill")
        entity("skeleton-island", EntityCategory.PLACE, "island", "Skeleton Island")
        entity("north-inlet", EntityCategory.PLACE, "inlet", "North Inlet")
        entity("the-stockade", EntityCategory.PLACE, "fort", "The stockade", "stockade")
        entity("kidds-anchorage", EntityCategory.PLACE, "anchorage", "Captain Kidd's Anchorage", "Kidd's Anchorage", "anchorage")
        listOf(
            "bristol" to "england",
            "black-hill-cove" to "england",
            "admiral-benbow" to "black-hill-cove",
            "spy-glass-inn" to "bristol",
            "spy-glass-hill" to "treasure-island",
            "skeleton-island" to "treasure-island",
            "north-inlet" to "treasure-island",
            "the-stockade" to "treasure-island",
            "kidds-anchorage" to "treasure-island",
        ).forEach { (inner, outer) -> fact(inner, FactKind.PART_OF, "Inside.", outer) }

        val store = graph.codex.store
        val from =
            (entities.map { it.firstAppearance.chapter } + facts.map { it.position.chapter }).minOrNull() ?: return book.position.chapter
        val upTo = (entities.map { it.firstAppearance.chapter } + facts.map { it.position.chapter }).max() + 1
        val done = store.processedChapters(book.id)
        for (ch in minOf(from, book.storyStart)..upTo) {
            val e = entities.filter { it.firstAppearance.chapter == ch }
            val f = facts.filter { it.position.chapter == ch }
            if (e.isEmpty() && f.isEmpty() && ch in done) continue
            // A chapter's facts are replaced as a whole, so keep what the opening seed put there.
            val kept =
                store.factsInChapter(book.id, ch, Position(Int.MAX_VALUE, Int.MAX_VALUE)).filter { old ->
                    f.none { it.id == old.id }
                }
            store.commitChapter(book.id, ch, e, kept + f)
        }
        return upTo
    }

    /** Seeds Codex for the opening chapters; returns the chapter to open the reader at. */
    private suspend fun seedCodex(book: Book): Int {
        val chapters =
            EpubBook(book.file, book.id).use { src ->
                (book.storyStart until book.chapters).map { src.chapter(it) }
            }

        fun first(text: String): Position? {
            for (c in chapters) {
                val p = c.paragraphs.indexOfFirst { it.contains(text) }
                if (p >= 0) return Position(c.index, p)
            }
            return null
        }

        data class Seed(
            val id: String,
            val category: EntityCategory,
            val type: String,
            val names: List<String>,
            val facts: List<Pair<FactKind, String>>,
            val related: String? = null,
            // Further facts as (kind, text, linked entity or null, words that place it where the book says it).
            val later: List<Later> = emptyList(),
        )
        val seeds =
            listOf(
                Seed(
                    "jim-hawkins",
                    EntityCategory.CHARACTER,
                    "narrator",
                    listOf("Jim Hawkins", "Jim"),
                    listOf(
                        FactKind.DESCRIPTION to "Jim Hawkins tells the story of Treasure Island, years after it happened.",
                        FactKind.ORIGIN to "Jim Hawkins grew up at the Admiral Benbow, the inn his father kept.",
                        FactKind.EVENT to "Jim Hawkins is paid fourpence a month to watch for a seafaring man with one leg.",
                    ),
                    related = "admiral-benbow",
                    later =
                        listOf(
                            Later(
                                FactKind.RELATIONSHIP,
                                "Jim Hawkins waits on the captain, who lodges at the inn.",
                                "the-captain",
                                "the captain",
                            ),
                            Later(FactKind.EVENT, "Jim Hawkins watches Black Dog and the captain fight in the parlour.", null, "Black Dog"),
                            Later(FactKind.RELATIONSHIP, "Jim Hawkins runs to fetch Dr. Livesey for the captain.", "dr-livesey", "Livesey"),
                            Later(
                                FactKind.EVENT,
                                "Jim Hawkins hears the tapping of a blind man's stick on the frozen road.",
                                null,
                                "blind man",
                            ),
                            Later(FactKind.STATUS, "Jim Hawkins is in danger from the captain's old shipmates.", null, "chest"),
                        ),
                ),
                Seed(
                    "admiral-benbow",
                    EntityCategory.PLACE,
                    "inn",
                    listOf("Admiral Benbow"),
                    listOf(FactKind.DESCRIPTION to "The Admiral Benbow is a quiet inn on the coast, kept by the Hawkins family."),
                ),
                Seed(
                    "squire-trelawney",
                    EntityCategory.CHARACTER,
                    "squire",
                    listOf("Squire Trelawney", "Trelawney"),
                    listOf(FactKind.DESCRIPTION to "Squire Trelawney is one of the gentlemen who asked Jim to write the story down."),
                ),
                Seed(
                    "dr-livesey",
                    EntityCategory.CHARACTER,
                    "doctor",
                    listOf("Dr. Livesey", "Livesey"),
                    listOf(
                        FactKind.ROLE to "Dr. Livesey is the local doctor and also a magistrate.",
                        FactKind.EVENT to "Dr. Livesey faces down the old captain and threatens to have him hanged.",
                    ),
                ),
                Seed(
                    "the-captain",
                    EntityCategory.CHARACTER,
                    "old seaman",
                    listOf("the captain", "Billy Bones"),
                    listOf(
                        FactKind.DESCRIPTION to
                            "The captain is an old seaman with a sabre cut across one cheek who lodges at the Admiral Benbow.",
                        FactKind.DESCRIPTION to "The captain drinks rum and sings \"Fifteen men on the dead man's chest\".",
                        FactKind.STATUS to "The captain fears a seafaring man with one leg.",
                    ),
                    related = "admiral-benbow",
                ),
                Seed(
                    "black-dog",
                    EntityCategory.CHARACTER,
                    "seaman",
                    listOf("Black Dog"),
                    listOf(FactKind.DESCRIPTION to "Black Dog is a pale seaman missing two fingers who comes looking for the captain."),
                ),
                Seed(
                    "captain-flint",
                    EntityCategory.CHARACTER,
                    "pirate",
                    listOf("Flint"),
                    listOf(FactKind.ROLE to "Captain Flint was a feared pirate captain."),
                ),
            )
        val entities = ArrayList<Entity>()
        val facts = ArrayList<Fact>()
        for (s in seeds) {
            val names = s.names.mapNotNull { n -> first(n)?.let { TaggedName(n, it) } }.sortedBy { it.since }
            if (names.isEmpty()) continue
            val at = names.first().since
            entities += Entity(s.id, s.category, s.type, names, at)
            s.facts.forEachIndexed { i, (kind, text) ->
                val related = if (kind == FactKind.ORIGIN || i == 0) s.related else null
                facts += Fact("${s.id}-$i", s.id, at, kind, text, relatedEntityId = related)
            }
            s.later.forEachIndexed { i, l ->
                val where = first(l.anchor)?.takeIf { it > at } ?: at
                facts += Fact("${s.id}-l$i", s.id, where, l.kind, l.text, relatedEntityId = l.related)
            }
        }
        val last =
            (entities.map { it.firstAppearance.chapter } + facts.map { it.position.chapter }).maxOrNull()?.plus(1) ?: (book.storyStart + 1)
        val store = graph.codex.store
        for (ch in book.storyStart..last) {
            store.commitChapter(
                book.id,
                ch,
                entities.filter { it.firstAppearance.chapter == ch },
                facts.filter { it.position.chapter == ch },
            )
        }
        return last
    }
}

private data class Later(
    val kind: FactKind,
    val text: String,
    val related: String?,
    val anchor: String,
)
