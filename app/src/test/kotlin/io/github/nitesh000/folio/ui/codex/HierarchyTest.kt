package io.github.nitesh000.folio.ui.codex

import io.github.nitesh000.codex.model.EntityCategory
import io.github.nitesh000.codex.model.Fact
import io.github.nitesh000.codex.model.FactKind
import io.github.nitesh000.codex.model.Position
import io.github.nitesh000.codex.query.EntrySummary
import io.github.nitesh000.codex.query.WorldNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HierarchyTest {
    private fun e(
        id: String,
        category: EntityCategory = EntityCategory.PLACE,
    ) = EntrySummary(id, id, category, null, Position(1, 0))

    private fun node(
        id: String,
        vararg children: WorldNode,
        category: EntityCategory = EntityCategory.PLACE,
    ) = WorldNode(e(id, category), children.toList())

    private fun rank(
        who: String,
        stage: String,
        chapter: Int,
    ) = Fact("$who-$chapter", who, Position(chapter, 0), FactKind.RANK, "rank", stage)

    @Test
    fun eachPersonStandsOnlyOnTheStageTheyHoldNow() {
        val facts = listOf(rank("han", "qi", 1), rank("han", "foundation", 9), rank("mei", "qi", 3), rank("stranger", "qi", 2))
        val holders = Hierarchy.holders(facts, setOf("han", "mei"))
        assertEquals(mapOf("foundation" to listOf("han"), "qi" to listOf("mei")), holders)
    }

    private fun stages(vararg names: String) = names.map { EntrySummary(it, it, EntityCategory.POWER_STAGE, null, Position(1, 0)) }

    @Test
    fun subStagesNestInsideTheirRealm() {
        // Lowest first, as the book revealed them.
        val realms =
            Hierarchy.realms(
                stages(
                    "Qi Condensation Layer 3",
                    "7th layer of Qi Condensation",
                    "Foundation Establishment",
                    "Early Core Formation",
                    "Core Formation (Peak)",
                    "Core Formation - Middle Stage",
                    "First Heaven",
                ),
            )
        assertEquals(listOf("Qi Condensation", "Foundation Establishment", "Core Formation", "First Heaven"), realms.map { it.name })
        assertEquals(listOf("Layer 3", "Layer 7"), realms[0].subs.map { it.label })
        assertEquals(null, realms[0].entry)
        assertEquals("Foundation Establishment", realms[1].entry?.id)
        assertTrue(realms[1].subs.isEmpty())
        // Sorted by phase, not by the order they were met.
        assertEquals(listOf("Early", "Middle", "Peak"), realms[2].subs.map { it.label })
        // "First Heaven" has no siblings, so it stays whole.
        assertTrue(realms[3].subs.isEmpty())
    }

    @Test
    fun aRealmNamedByItselfHoldsItsSubStages() {
        val realms = Hierarchy.realms(stages("Earth Fusion", "Late Earth Fusion", "Peak Earth Fusion realm", "Heaven Ascension"))
        assertEquals(2, realms.size)
        assertEquals("Earth Fusion", realms[0].entry?.id)
        assertEquals(listOf("Late", "Peak"), realms[0].subs.map { it.label })
        assertEquals(listOf("Earth Fusion", "Late Earth Fusion", "Peak Earth Fusion realm"), realms[0].ids)
    }

    @Test
    fun namesSplitIntoRealmAndPhase() {
        assertEquals("Nascent Soul", Hierarchy.split("Half-Step Nascent Soul")?.base)
        assertEquals("Half-Step", Hierarchy.split("Half-Step Nascent Soul")?.label)
        assertEquals(
            "Layer 9",
            Hierarchy.split("Qi Condensation, ninth layer")?.label ?: Hierarchy.split("Ninth Layer of Qi Condensation")?.label,
        )
        assertEquals("Star 4", Hierarchy.split("Warrior IV Star")?.label ?: Hierarchy.split("Warrior Star IV")?.label)
        assertEquals(null, Hierarchy.split("Nascent Soul"))
    }

    @Test
    fun theWholeTreeIsLaidOutWithItsLines() {
        // realm > (kingdom > (village, town), sea);  island
        val world =
            listOf(
                node("realm", node("kingdom", node("village"), node("town")), node("sea")),
                node("island"),
            )
        val rows = Hierarchy.rows(world) { emptyList() }
        assertEquals(listOf("realm", "kingdom", "village", "town", "sea", "island"), rows.map { it.entry.id })
        assertEquals(listOf(0, 1, 2, 2, 1, 0), rows.map { it.depth })
        assertEquals(4, rows[0].inside)
        // village: kingdom has a sibling (sea) below, so the line in column 0 carries on past it.
        assertEquals(listOf(true), rows[2].rails)
        assertEquals(false, rows[2].last)
        assertEquals(true, rows[3].last)
        assertEquals(true, rows[4].last)
        assertEquals(emptyList<Boolean>(), rows[1].rails)
    }

    @Test
    fun membersComeAfterWhatIsInsideAGroup() {
        val sect = node("sect", node("hall", category = EntityCategory.GROUP), category = EntityCategory.GROUP)
        val people =
            mapOf("sect" to listOf(e("elder", EntityCategory.CHARACTER)), "hall" to listOf(e("disciple", EntityCategory.CHARACTER)))
        val rows = Hierarchy.rows(listOf(sect)) { people[it].orEmpty() }
        assertEquals(listOf("sect", "hall", "disciple", "elder"), rows.map { it.entry.id })
        assertEquals(listOf(false, false, true, true), rows.map { it.member })
        assertEquals(false, rows[1].last)
        assertEquals(true, rows[3].last)
        assertEquals(3, rows[0].inside)
    }

    @Test
    fun groupsInsidePlacesAreRootsOfTheGroupsTree() {
        val world =
            listOf(
                node(
                    "kingdom",
                    node("sect", node("branch", category = EntityCategory.GROUP), category = EntityCategory.GROUP),
                    node("guild", category = EntityCategory.GROUP),
                ),
            )
        assertEquals(listOf("sect", "guild"), Hierarchy.groupRoots(world).map { it.entry.id })
    }
}
