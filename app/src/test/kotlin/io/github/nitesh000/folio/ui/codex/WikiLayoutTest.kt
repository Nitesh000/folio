package io.github.nitesh000.folio.ui.codex

import io.github.nitesh000.codex.model.EntityCategory
import io.github.nitesh000.codex.model.Fact
import io.github.nitesh000.codex.model.FactKind
import io.github.nitesh000.codex.model.Position
import io.github.nitesh000.codex.query.CodexEntry
import io.github.nitesh000.codex.query.EntryLink
import io.github.nitesh000.codex.query.EntrySummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WikiLayoutTest {
    private fun fact(
        id: String,
        kind: FactKind,
        text: String,
        chapter: Int,
        related: String? = null,
    ) = Fact(id, "lin", Position(chapter, 0), kind, text, related)

    private val lin =
        CodexEntry(
            summary = EntrySummary("lin", "Lin Dong", EntityCategory.CHARACTER, "cultivator", Position(1, 3)),
            aliases = listOf("Little Dong"),
            at = Position(40, 0),
            current =
                listOf(
                    fact("d1", FactKind.DESCRIPTION, "Lin Dong is a stubborn boy with a scar.", 1),
                    fact("a1", FactKind.AFFILIATION, "Lin Dong is a disciple of the Dao Sect.", 12, "dao"),
                    fact("r1", FactKind.ROLE, "Lin Dong is the head of the outer court.", 30),
                    fact("s1", FactKind.STATUS, "Lin Dong is injured.", 38),
                    fact("ab", FactKind.ABILITY, "Lin Dong can draw on the Stone Talisman.", 9),
                    fact("e1", FactKind.EVENT, "Lin Dong defeated Lin Langtian at the clan contest.", 20),
                    fact("rel", FactKind.RELATIONSHIP, "Lin Dong is the son of Lin Xiao.", 1, "xiao"),
                ),
            background = listOf(fact("r0", FactKind.ROLE, "Lin Dong was a servant of the clan.", 2)),
            rank = EntryLink("", "Earth Element realm", FactKind.RANK, "Lin Dong reached the Earth Element realm."),
            placePath = emptyList(),
            links =
                listOf(
                    EntryLink("dao", "Dao Sect", FactKind.AFFILIATION, "Lin Dong is a disciple of the Dao Sect."),
                    EntryLink("xiao", "Lin Xiao", FactKind.RELATIONSHIP, "Lin Dong is the son of Lin Xiao."),
                ),
            backlinks = listOf(EntryLink("mo", "Little Marten", FactKind.RELATIONSHIP, "Little Marten is Lin Dong's companion.")),
        )

    private val page = WikiLayout.of(lin, { "Chapter ${it + 1}" })

    @Test
    fun infoboxHasTheShortFactsWithEntriesLinked() {
        val rows = page.infobox.associate { r -> r.label to r.values }
        assertEquals(listOf(InfoValue("Little Dong")), rows["Also known as"])
        assertEquals(listOf(InfoValue("Cultivator")), rows["Type"])
        // A rank with no stage entry is plain text, not a dead link.
        assertEquals(listOf(InfoValue("Earth Element realm", null)), rows["Rank"])
        assertEquals(listOf(InfoValue("Dao Sect", "dao")), rows["Affiliation"])
        assertEquals(listOf(InfoValue("Head of the outer court")), rows["Role"])
        assertEquals(listOf(InfoValue("Injured")), rows["Status"])
        assertEquals(listOf(InfoValue("Chapter 2")), rows["First appearance"])
    }

    @Test
    fun sectionsComeInWikiOrderAndHistoryIsInStoryOrder() {
        assertEquals(
            listOf("Appearance and personality", "Abilities", "Relationships", "History"),
            page.sections.map { it.title },
        )
        val history = page.sections.single { it.title == "History" }
        assertTrue(history.timeline)
        val lines = history.items.map { it as WikiItem.Line }
        assertEquals(listOf(2, 20), lines.map { it.position.chapter })
        assertTrue("the old role reads as history", lines.first().earlier)
        assertFalse(lines.last().earlier)
    }

    @Test
    fun relationshipsShowBothWaysOnceAndLinkedSentencesAreNotRepeated() {
        val rel = page.sections.single { it.title == "Relationships" }.items
        assertEquals(listOf("xiao", "mo"), rel.filterIsInstance<WikiItem.Linked>().map { it.entityId })
        assertTrue("linked facts aren't also prose", rel.none { it is WikiItem.Line })
        assertEquals("Little Marten is Lin Dong's companion.", (rel[1] as WikiItem.Linked).caption)
    }

    @Test
    fun seeAlsoHoldsOnlyWhatIsNotShownElsewhere() {
        assertTrue(page.seeAlso.isEmpty())
        val more =
            lin.copy(links = lin.links + EntryLink("tal", "Stone Talisman", FactKind.EVENT, "Lin Dong found the Stone Talisman."))
        assertEquals(listOf("tal"), WikiLayout.of(more, { "" }).seeAlso.map { it.entityId })
    }

    @Test
    fun groupsListTheirMembers() {
        val sect =
            CodexEntry(
                summary = EntrySummary("dao", "Dao Sect", EntityCategory.GROUP, "sect", Position(10, 0)),
                aliases = emptyList(),
                at = Position(40, 0),
                current = emptyList(),
                background = emptyList(),
                rank = null,
                placePath = emptyList(),
                links = emptyList(),
                backlinks = listOf(EntryLink("lin", "Lin Dong", FactKind.AFFILIATION, "Lin Dong is a disciple of the Dao Sect.")),
            )
        val elder = EntrySummary("ying", "Ying Xuan", EntityCategory.CHARACTER, "elder", Position(11, 0))
        val members = WikiLayout.of(sect, { "" }, members = listOf(elder)).sections.single { it.title == "Members" }
        assertEquals(listOf("ying", "lin"), members.items.map { (it as WikiItem.Linked).entityId })
        assertEquals("Elder", (members.items[0] as WikiItem.Linked).caption)
    }

    @Test
    fun shortTakesTheSubjectOff() {
        assertEquals("Student of the academy", WikiLayout.short("Tang Qian'er is a student of the academy.", "Tang Qian'er"))
        assertEquals("Injured", WikiLayout.short("status: Lin Dong is injured.", "Lin Dong"))
        assertEquals("Lost his arm", WikiLayout.short("Lin Dong has lost his arm.", "Lin Dong"))
        assertEquals("Wanders the north", WikiLayout.short("Wanders the north", "Lin Dong"))
        assertEquals("In danger", WikiLayout.short("Jim Hawkins is in danger.", listOf("Jim Hawkins", "Jim")))
    }

    @Test
    fun linkifyFindsWholeNamesLongestFirstAndSkipsItself() {
        val names = mapOf("Lin Dong" to "lin", "Lin" to "clan", "Dao Sect" to "dao", "Dao" to "dao2")
        val runs = WikiLayout.linkify("Lin Dong joined the Dao Sect; the Lin clan cheered. Linger.", names, selfId = null)
        assertEquals(
            listOf(
                "Lin Dong" to "lin",
                " joined the " to null,
                "Dao Sect" to "dao",
                "; the " to null,
                "Lin" to "clan",
                " clan cheered. Linger." to null,
            ),
            runs,
        )
        assertEquals("Lin Dong rests." to null, WikiLayout.linkify("Lin Dong rests.", mapOf("Lin Dong" to "lin"), "lin").single())
        assertEquals("", WikiLayout.linkify("", names, null).joinToString("") { it.first })
    }

    @Test
    fun aLongBookPreviewsEachSectionInsteadOfListingEveryChapter() {
        // 640 chapters read: the same hair and eyes noted over and over, a few real changes, and an event a chapter.
        val looks =
            (0 until 640).map { ch ->
                when {
                    ch == 0 -> fact("d$ch", FactKind.DESCRIPTION, "Lin Dong has long black hair and dark eyes.", ch)
                    ch == 300 -> fact("d$ch", FactKind.DESCRIPTION, "Lin Dong wears a silver mask after the duel.", ch)
                    ch % 2 == 0 -> fact("d$ch", FactKind.DESCRIPTION, "Lin Dong's dark eyes are calm.", ch)
                    else -> fact("d$ch", FactKind.DESCRIPTION, "Lin Dong has black hair.", ch)
                }
            }
        val events = (0 until 640).map { ch -> fact("e$ch", FactKind.EVENT, "Lin Dong fought rival number $ch.", ch) }
        val long = lin.copy(at = Position(640, 0), current = looks + events)
        val page = WikiLayout.of(long, { "Chapter ${it + 1}" })

        val about = page.sections.first { it.title == "Appearance and personality" }
        assertTrue(about.collapsible)
        // Saying the same thing again isn't a new note, even in the full list.
        assertEquals(
            listOf(
                "Lin Dong has long black hair and dark eyes.",
                "Lin Dong has black hair.",
                "Lin Dong's dark eyes are calm.",
                "Lin Dong wears a silver mask after the duel.",
            ),
            about.items.map { (it as WikiItem.Line).text },
        )
        // The preview keeps what's new (the first description, "calm", the mask), not the bare "black hair" again.
        assertEquals(
            listOf(
                "Lin Dong has long black hair and dark eyes.",
                "Lin Dong's dark eyes are calm.",
                "Lin Dong wears a silver mask after the duel.",
            ),
            about.preview.map { (it as WikiItem.Line).text },
        )

        val history = page.sections.first { it.title == "History" }
        // Every event, and the role Lin Dong had before.
        assertEquals(641, history.items.size)
        assertEquals(8, history.preview.size)
        // The latest events, in story order.
        assertEquals((632 until 640).toList(), history.preview.map { (it as WikiItem.Line).position.chapter })

        // A short entry shows everything, with nothing to open.
        assertTrue(this.page.sections.none { it.collapsible })
    }

    @Test
    fun monogramsSkipArticles() {
        assertEquals("C", monogram("the captain"))
        assertEquals("DL", monogram("Dr. Livesey"))
        assertEquals("T", monogram("The"))
    }
}
