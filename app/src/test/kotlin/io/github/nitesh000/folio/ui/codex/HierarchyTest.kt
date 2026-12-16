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

    @Test
    fun theBaseIsWidestAndTheTopNarrowest() {
        assertEquals(1f, Hierarchy.barWidth(0, 5))
        assertEquals(0.5f, Hierarchy.barWidth(4, 5))
        assertTrue(Hierarchy.barWidth(2, 5) in 0.5f..1f)
        assertEquals(1f, Hierarchy.barWidth(0, 1))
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
