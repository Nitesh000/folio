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

    /** A sub-stage of a realm: "Peak" of Earth Fusion, "Layer 7" of Qi Condensation. */
    data class Sub(
        val label: String,
        val entry: EntrySummary,
    )

    /**
     * One realm of a power system: its own stage entry when the book names the realm by itself, and the
     * sub-stages found inside it, lowest first.
     */
    data class Realm(
        val name: String,
        val entry: EntrySummary?,
        val subs: List<Sub>,
    ) {
        /** Every stage id in this realm: the realm itself and each sub-stage. */
        val ids: List<String> get() = listOfNotNull(entry?.id) + subs.map { it.entry.id }
    }

    /**
     * Groups a power system's stages (lowest first) into realms with nested sub-stages, lowest realm first.
     * "Early Earth Fusion", "Earth Fusion (Peak)" and "Earth Fusion" are one realm; so are "Qi Condensation
     * Layer 7" and "3rd layer of Qi Condensation". A name is only split when another stage shares its realm,
     * so "First Heaven" on its own stays a realm. Realms keep the system's order; sub-stages go by their
     * qualifier (early, middle, late, peak; or by number).
     */
    fun realms(stages: List<EntrySummary>): List<Realm> {
        val parsed = stages.map { it to split(it.name) }
        val counts = HashMap<String, Int>()
        parsed.forEach { (e, q) -> counts.merge(q?.base?.let(::key) ?: key(e.name), 1, Int::plus) }
        val groups = LinkedHashMap<String, MutableList<Pair<Int, Pair<EntrySummary, Qualifier?>>>>()
        parsed.forEachIndexed { i, (e, q) ->
            val k = if (q != null && counts.getValue(key(q.base)) > 1) key(q.base) else key(e.name)
            val keep = if (q != null && counts.getValue(key(q.base)) > 1) q else null
            groups.getOrPut(k) { ArrayList() } += i to (e to keep)
        }
        return groups.values
            .sortedBy { g -> g.minOf { it.first } }
            .map { g ->
                val base = g.firstOrNull { it.second.second == null }?.second?.first
                val subs =
                    g
                        .filter { it.second.second != null }
                        .sortedWith(compareBy({ it.second.second!!.rank }, { it.first }))
                        .map { Sub(it.second.second!!.label, it.second.first) }
                val name =
                    base?.name ?: g
                        .first()
                        .second.second!!
                        .base
                Realm(name, base, subs)
            }
    }

    internal data class Qualifier(
        val base: String,
        val label: String,
        val rank: Float,
    )

    private val PHASES =
        listOf(
            "early" to 1f,
            "initial" to 1f,
            "beginning" to 1f,
            "lower" to 1f,
            "first" to 1f,
            "middle" to 2f,
            "mid" to 2f,
            "intermediate" to 2f,
            "late" to 3f,
            "later" to 3f,
            "upper" to 3f,
            "advanced" to 3f,
            "high" to 3f,
            "peak" to 4f,
            "pinnacle" to 4f,
            "half-step" to 4.5f,
            "half step" to 4.5f,
            "great perfection" to 5f,
            "perfection" to 5f,
            "perfect" to 5f,
            "perfected" to 5f,
            "consummation" to 5f,
            "consummate" to 5f,
        ).sortedByDescending { it.first.length }
    private val ORDINALS =
        listOf("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth", "eleventh", "twelfth")
    private const val UNITS = "layer|level|stage|grade|star|rank|tier|step|floor|heaven|layers"
    private const val NUM = "\\d+|[ivx]+|one|two|three|four|five|six|seven|eight|nine|ten"
    private val phaseAlt = PHASES.joinToString("|") { Regex.escape(it.first) }
    private val prefix = Regex("^($phaseAlt)(?:[- ]+(?:stage|level|phase|realm))?(?:\\s+of)?(?:\\s+the)?\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val suffix =
        Regex("^(.+?)[\\s,(\\-–—:]+($phaseAlt)(?:[- ]+(?:stage|level|phase))?\\)?$", RegexOption.IGNORE_CASE)
    private val numSuffix = Regex("^(.+?)[\\s,(\\-–—:]+($UNITS)\\s+($NUM)\\)?$", RegexOption.IGNORE_CASE)
    private val numBefore = Regex("^(.+?)\\s+(\\d+)(?:st|nd|rd|th)?\\s+($UNITS)$", RegexOption.IGNORE_CASE)
    private val numPrefix =
        Regex(
            "^(\\d+|${ORDINALS.joinToString("|")})(?:st|nd|rd|th)?[- ]+($UNITS)(?:\\s+of)?(?:\\s+the)?\\s+(.+)$",
            RegexOption.IGNORE_CASE,
        )

    /** Splits a stage name into its realm and sub-stage, or null when it names a realm by itself. */
    internal fun split(name: String): Qualifier? {
        val n = name.trim()
        numPrefix.matchEntire(n)?.let { m ->
            val k = number(m.groupValues[1]) ?: return@let
            return Qualifier(m.groupValues[3].trim(), "${unit(m.groupValues[2])} $k", k.toFloat())
        }
        numSuffix.matchEntire(n)?.let { m ->
            val k = number(m.groupValues[3]) ?: return@let
            return Qualifier(m.groupValues[1].trim(), "${unit(m.groupValues[2])} $k", k.toFloat())
        }
        numBefore.matchEntire(n)?.let { m ->
            val k = m.groupValues[2].toInt()
            return Qualifier(m.groupValues[1].trim(), "${unit(m.groupValues[3])} $k", k.toFloat())
        }
        prefix.matchEntire(n)?.let { m ->
            val p = PHASES.first { it.first.equals(m.groupValues[1], true) }
            return Qualifier(m.groupValues[2].trim(), title(p.first), p.second)
        }
        suffix.matchEntire(n)?.let { m ->
            val p = PHASES.first { it.first.equals(m.groupValues[2], true) }
            return Qualifier(m.groupValues[1].trim(), title(p.first), p.second)
        }
        return null
    }

    private fun number(s: String): Int? {
        val t = s.lowercase()
        t.toIntOrNull()?.let { return it }
        ORDINALS.indexOf(t).takeIf { it >= 0 }?.let { return it + 1 }
        listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten").indexOf(t).takeIf { it >= 0 }?.let {
            return it + 1
        }
        val roman = mapOf('i' to 1, 'v' to 5, 'x' to 10)
        if (t.isNotEmpty() && t.all { it in roman }) {
            var total = 0
            t.forEachIndexed { i, c ->
                val v = roman.getValue(c)
                total += if (i + 1 < t.length && roman.getValue(t[i + 1]) > v) -v else v
            }
            return total
        }
        return null
    }

    private fun unit(u: String) = title(u.lowercase().removeSuffix("s"))

    private fun title(s: String) = s.split(' ', '-').joinToString(if ('-' in s) "-" else " ") { w -> w.replaceFirstChar { it.uppercase() } }

    /** A realm's name for matching: case, "the" and a trailing "realm" or "stage" don't matter. */
    private fun key(name: String) =
        name
            .lowercase()
            .trim()
            .removePrefix("the ")
            .replace(Regex("\\s+(realm|stage|level)$"), "")
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()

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

    /** Everything inside [n] at every depth: places and groups below it, and the members of each. */
    fun inside(
        n: WorldNode,
        members: (String) -> List<EntrySummary>,
        path: Set<String> = emptySet(),
    ): Int {
        if (n.entry.id in path) return 0
        val next = path + n.entry.id
        return n.children.size + members(n.entry.id).size + n.children.sumOf { inside(it, members, next) }
    }

    /** Levels below the first in these rows: 0 when everything sits at one level, so there's no map to show. */
    fun depth(rows: List<Row>): Int = (rows.maxOfOrNull { it.depth } ?: 0) - (rows.minOfOrNull { it.depth } ?: 0)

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
