package io.github.nitesh000.folio

import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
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
import io.github.nitesh000.folio.ui.MainActivity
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
        }

    private fun shots(
        book: Book,
        tag: String,
    ) {
        launch(Intent(context, MainActivity::class.java))
        device.wait(Until.hasObject(By.text("Continue reading")), 15_000)
        settle()
        shot("1-library-$tag")

        // The grid tile, not the "Continue reading" card above it.
        tap(By.desc("Cover of ${book.title}"), long = true, last = true)
        settle()
        shot("2-book-$tag")
        // The sheet opens half way; Open Codex sits below the fold.
        scrollTo(By.text("Open Codex"))
        tap(By.text("Open Codex"))
        settle()
        device.wait(Until.hasObject(By.text("Search the wiki")), 5_000)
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

        launch(Intent(context, MainActivity::class.java))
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
        tap(By.text("Codex"))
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

        // The chapter list's own filter.
        device.click(device.displayWidth / 2, device.displayHeight / 2)
        settle()
        tap(By.desc("Contents"))
        device.wait(Until.findObject(By.clazz("android.widget.EditText")), 5_000)?.text = "black"
        device.wait(Until.hasObject(By.textEndsWith(" chapters")), 5_000)
        device.pressBack() // the keyboard
        settle()
        shot("13-contents-filter-$tag")
        device.pressBack()
        settle()

        // A reader button says what it did.
        device.click(device.displayWidth / 2, device.displayHeight / 2)
        settle()
        tap(By.desc("Hide Codex names"))
        device.wait(Until.hasObject(By.text("Codex names hidden")), 3_000)
        Thread.sleep(400)
        shot("14-toast-$tag")
        Thread.sleep(3_000)
        tap(By.desc("Show Codex names"))
        Thread.sleep(3_000)

        // About.
        launch(Intent(context, MainActivity::class.java))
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

        launch(Intent(context, MainActivity::class.java))
        device.wait(Until.hasObject(By.text("Continue reading")), 15_000)
        tap(By.text("Settings"))
        device.wait(Until.hasObject(By.text("Codex & AI model")), 5_000)
        tap(By.text("Codex & AI model"))
        device.wait(Until.hasObject(By.text("Provider")), 5_000)
        scrollTo(By.text("Provider"))
        settle()
        shot("11-provider-$tag")
        scrollTo(By.text("Add a fallback provider"))
        scrollBy(device.displayHeight / 6)
        settle()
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
        launch(Intent(context, MainActivity::class.java))
        device.wait(Until.hasObject(By.text("Continue reading")), 15_000)
        tap(By.text("Codex"))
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
        repeat(4) {
            if (device.hasObject(selector)) return
            scrollBy(if (up) -device.displayHeight / 2 else device.displayHeight / 2)
        }
    }

    /** Scrolls the content by about [dy] pixels; negative goes back up. */
    private fun scrollBy(dy: Int) {
        val x = device.displayWidth / 2
        val from = if (dy > 0) device.displayHeight * 4 / 5 else device.displayHeight / 4
        device.swipe(x, from, x, (from - dy).coerceIn(device.displayHeight / 8, device.displayHeight * 7 / 8), 30)
        settle()
    }

    private fun launch(intent: Intent) {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    }

    private fun settle() {
        device.waitForIdle()
        Thread.sleep(1_500)
    }

    private fun shot(name: String) {
        device.takeScreenshot(File(out, "$name.png"))
    }

    private suspend fun importBook(): Book {
        val file = File(context.cacheDir, "book.epub")
        inst.context.assets
            .open("book.epub")
            .use { input -> file.outputStream().use { input.copyTo(it) } }
        return graph.library.import(Uri.fromFile(file)).getOrThrow()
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
