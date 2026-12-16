package io.github.nitesh000.folio.ui.codex

import io.github.nitesh000.codex.model.Fact
import io.github.nitesh000.codex.model.FactKind
import io.github.nitesh000.codex.query.EntrySummary
import io.github.nitesh000.codex.query.WorldNode

/**
 * Hierarchies drawn whole: a power system as one ladder, places and groups as one tree with every level open.
 * Pure layout, no Compose, so it can be tested.
 */
internal object Hierarchy {
    /**
     * Who stands on each stage, as far as the reader knows: stage id to character ids, from each character's
     * newest visible RANK fact. A character who moved up appears only on the stage they hold now.
     */
    fun holders(
        rankFacts: List<Fact>,
        people: Set<String>,
    ): Map<String, List<String>> =
        rankFacts
            .filter { it.kind == FactKind.RANK && it.entityId in people && !it.relatedEntityId.isNullOrEmpty() }
            .groupBy { it.entityId }
            .mapValues { (_, facts) -> facts.maxBy { it.position }.relatedEntityId!! }
            .entries
            .groupBy({ it.value }, { it.key })

    /** How wide a stage's bar is (0..1): the lowest is widest, narrowing to the top like a pyramid. */
    fun barWidth(
        stage: Int,
        stages: Int,
    ): Float {
        if (stages <= 1) return 1f
        return 1f - 0.5f * stage / (stages - 1)
    }

    /** One row of a tree drawn with connector lines. */
    data class Row(
        val entry: EntrySummary,
        val depth: Int,
        /**
         * Columns 0 until depth - 1: whether a line passes this row there (the ancestor branching off in that
         * column has more below). Column depth - 1 holds this row's own elbow; roots have none.
         */
        val rails: List<Boolean>,
        /** The last child of its parent: its elbow ends here. */
        val last: Boolean,
        /** Places and groups inside it, plus members. */
        val inside: Int,
        /** A member of the group above (a person), rather than a place or group inside it. */
        val member: Boolean,
    )

    /**
     * Every node of [roots] in reading order, each below its parent, with the members of each group after the
     * places and groups inside it. [members] gives a group's people. A node already on its own branch (a loop
     * in what the book said) is skipped.
     */
    fun rows(
        roots: List<WorldNode>,
        members: (String) -> List<EntrySummary>,
    ): List<Row> {
        val out = ArrayList<Row>()

        fun size(n: WorldNode): Int = n.children.size + n.children.sumOf(::size) + members(n.entry.id).size

        fun walk(
            n: WorldNode,
            depth: Int,
            rails: List<Boolean>,
            last: Boolean,
            path: Set<String>,
        ) {
            if (n.entry.id in path) return
            out += Row(n.entry, depth, rails, last, size(n), member = false)
            val people = members(n.entry.id).filter { it.id !in path }
            val below = if (depth == 0) emptyList() else rails + !last
            n.children.forEachIndexed { i, c ->
                walk(c, depth + 1, below, i == n.children.lastIndex && people.isEmpty(), path + n.entry.id)
            }
            people.forEachIndexed { i, p ->
                out += Row(p, depth + 1, below, i == people.lastIndex, 0, member = true)
            }
        }
        roots.forEachIndexed { i, r -> walk(r, 0, emptyList(), i == roots.lastIndex, emptySet()) }
        return out
    }

    /** Roots of the groups tree: groups not inside another group (a sect inside a kingdom still counts). */
    fun groupRoots(world: List<WorldNode>): List<WorldNode> {
        val out = ArrayList<WorldNode>()

        fun visit(
            n: WorldNode,
            inGroup: Boolean,
        ) {
            val group = n.entry.category == io.github.nitesh000.codex.model.EntityCategory.GROUP
            if (group && !inGroup) out += n
            n.children.forEach { visit(it, inGroup || group) }
        }
        world.forEach { visit(it, false) }
        return out
    }
}
