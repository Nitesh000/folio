package io.github.nitesh000.folio.ui.codex

import io.github.nitesh000.codex.model.EntityCategory
import io.github.nitesh000.codex.model.Fact
import io.github.nitesh000.codex.model.FactKind
import io.github.nitesh000.codex.model.Position
import io.github.nitesh000.codex.query.CodexEntry
import io.github.nitesh000.codex.query.EntryLink
import io.github.nitesh000.codex.query.EntrySummary
import java.util.Locale

/**
 * A Codex entry laid out as a wiki article: an infobox of short facts, then sections. Pure data, so the layout can be
 * tested without a screen. Everything in it comes from the [CodexEntry] (and lists the caller already holds at the
 * same position), which has nothing past the reader's position, so the page is exactly as spoiler-free as the entry.
 */
data class WikiPage(
    val infobox: List<InfoRow>,
    val sections: List<WikiSection>,
    /** Entries linked from or to this one that no section or infobox row already shows. */
    val seeAlso: List<EntryLink>,
)

/** One infobox line, "Affiliation: Northern Spiritual Academy". Values that are entries carry their id. */
data class InfoRow(
    val label: String,
    val values: List<InfoValue>,
)

data class InfoValue(
    val text: String,
    val entityId: String? = null,
)

data class WikiSection(
    val title: String,
    val items: List<WikiItem>,
    /** Shown as a timeline, chapter by chapter. */
    val timeline: Boolean = false,
)

sealed interface WikiItem {
    /** A sentence from the story, with where it was read. */
    data class Line(
        val text: String,
        val position: Position,
        /** Replaced since by something newer (a promotion, a move). */
        val earlier: Boolean = false,
    ) : WikiItem

    /** Another entry, with the sentence that ties the two together. */
    data class Linked(
        val entityId: String,
        val name: String,
        val caption: String,
        val category: EntityCategory? = null,
    ) : WikiItem
}

object WikiLayout {
    fun of(
        entry: CodexEntry,
        chapterName: (Int) -> String,
        members: List<EntrySummary> = emptyList(),
        inside: List<EntrySummary> = emptyList(),
    ): WikiPage {
        val subject = entry.summary.name
        // Sentences name the subject by any of its names ("Jim Hawkins is..." on Jim's page); longest first.
        val subjects = (listOf(subject) + entry.aliases).sortedByDescending { it.length }
        // Facts that point at another entry show as that entry; their sentences aren't repeated as prose.
        val linkedIds = (entry.links.map { it.entityId } + listOfNotNull(entry.rank?.entityId)).toSet()
        val prose = entry.current.filter { it.relatedEntityId == null || it.relatedEntityId !in linkedIds }

        fun facts(vararg kinds: FactKind) = prose.filter { it.kind in kinds }

        fun links(vararg kinds: FactKind) = entry.links.filter { it.kind in kinds }

        fun backlinks(vararg kinds: FactKind) = entry.backlinks.filter { it.kind in kinds }

        val infobox =
            buildList {
                if (entry.aliases.isNotEmpty()) add(InfoRow("Also known as", entry.aliases.map { InfoValue(it) }))
                entry.summary.type
                    ?.takeIf { it.isNotBlank() }
                    ?.let { add(InfoRow("Type", listOf(InfoValue(it.capitalized())))) }
                entry.rank?.let { add(InfoRow("Rank", listOf(InfoValue(it.name, it.entityId.ifEmpty { null })))) }
                row("Affiliation", links(FactKind.AFFILIATION), facts(FactKind.AFFILIATION), subjects)?.let(::add)
                row("Role", emptyList(), facts(FactKind.ROLE), subjects)?.let(::add)
                row("Status", emptyList(), facts(FactKind.STATUS), subjects)?.let(::add)
                row("Origin", links(FactKind.ORIGIN), facts(FactKind.ORIGIN), subjects)?.let(::add)
                row("Location", links(FactKind.LOCATION), facts(FactKind.LOCATION), subjects)?.let(::add)
                val within = entry.placePath.filter { it.kind == FactKind.PART_OF }
                if (within.isNotEmpty()) add(InfoRow("Part of", within.map { InfoValue(it.name, it.entityId) }))
                add(InfoRow("First appearance", listOf(InfoValue(chapterName(entry.summary.firstAppearance.chapter)))))
            }

        fun linked(l: EntryLink) = WikiItem.Linked(l.entityId, l.name, sentence(l.text))

        fun summary(
            e: EntrySummary,
            caption: String,
        ) = WikiItem.Linked(e.id, e.name, caption, e.category)

        val sections =
            buildList {
                val about = facts(FactKind.DESCRIPTION)
                if (about.isNotEmpty()) {
                    val title = if (entry.summary.category == EntityCategory.CHARACTER) "Appearance and personality" else "Description"
                    add(WikiSection(title, about.map { WikiItem.Line(it.text, it.position) }))
                }
                val abilities = facts(FactKind.ABILITY).map { WikiItem.Line(it.text, it.position) } + links(FactKind.ABILITY).map(::linked)
                if (abilities.isNotEmpty()) add(WikiSection("Abilities", abilities))
                val relations =
                    links(FactKind.RELATIONSHIP).map(::linked) +
                        backlinks(FactKind.RELATIONSHIP).map(::linked) +
                        facts(FactKind.RELATIONSHIP).map { WikiItem.Line(it.text, it.position) }
                if (relations.isNotEmpty()) add(WikiSection("Relationships", relations.distinctLinks()))
                val people =
                    members.map { summary(it, it.type?.capitalized() ?: "Member") } +
                        backlinks(FactKind.AFFILIATION, FactKind.ROLE, FactKind.RANK).map(::linked)
                if (people.isNotEmpty()) add(WikiSection("Members", people.distinctLinks()))
                val within =
                    inside.map { summary(it, it.type?.capitalized() ?: it.category.label()) } +
                        backlinks(FactKind.PART_OF, FactKind.LOCATION, FactKind.ORIGIN).map(::linked)
                if (within.isNotEmpty()) {
                    val title = if (entry.summary.category == EntityCategory.PLACE) "Places and people here" else "Within"
                    add(WikiSection(title, within.distinctLinks()))
                }
                // What happened, then what used to be true, in story order: roles, ranks and homes that were since
                // replaced read as history, while the infobox shows only the newest.
                val history =
                    (
                        facts(FactKind.EVENT, FactKind.IDENTITY).map { WikiItem.Line(it.text, it.position) } +
                            entry.background.map { WikiItem.Line(it.text, it.position, earlier = true) }
                    ).sortedBy { it.position }
                if (history.isNotEmpty()) add(WikiSection("History", history, timeline = true))
                val rest = prose.filter { it.kind !in IN_INFOBOX && it.kind !in IN_SECTIONS }
                if (rest.isNotEmpty()) add(WikiSection("Other notes", rest.map { WikiItem.Line(it.text, it.position) }))
            }

        val shown =
            sections
                .flatMap { it.items }
                .filterIsInstance<WikiItem.Linked>()
                .map { it.entityId }
                .toSet() + infobox.flatMap { r -> r.values.mapNotNull { it.entityId } }
        val seeAlso =
            (entry.links + entry.backlinks + entry.placePath)
                .filter { it.kind != FactKind.IDENTITY && it.entityId != entry.summary.id && it.entityId !in shown }
                .distinctBy { it.entityId }
        return WikiPage(infobox, sections, seeAlso)
    }

    /**
     * An infobox value from links (as entries) and else facts, with the subject taken off:
     * "Tang Qian'er is a student of the academy." → "Student of the academy".
     */
    private fun row(
        label: String,
        links: List<EntryLink>,
        facts: List<Fact>,
        subjects: List<String>,
    ): InfoRow? {
        val values =
            links.map { InfoValue(it.name, it.entityId) } +
                facts.filter { f -> links.none { it.entityId == f.relatedEntityId } }.map { InfoValue(short(it.text, subjects)) }
        return values
            .distinctBy { it.text.lowercase(Locale.ROOT) }
            .takeIf { it.isNotEmpty() }
            ?.let { InfoRow(label, it) }
    }

    /** Takes the subject, a leading "is", "was", "has" and an article off a sentence, and its full stop. */
    fun short(
        text: String,
        subject: String,
    ): String = short(text, listOf(subject))

    fun short(
        text: String,
        subjects: List<String>,
    ): String {
        val whole = sentence(text).removeSuffix(".")
        var t = whole
        subjects.firstOrNull { t.startsWith(it, ignoreCase = true) }?.let { t = t.substring(it.length) }
        t =
            t
                .trimStart(' ', ':', ',')
                .removePrefix("'s ")
                .removePrefix("’s ")
                .trim()
        for (verb in VERBS) if (t.startsWith("$verb ", ignoreCase = true)) t = t.substring(verb.length + 1)
        for (article in ARTICLES) if (t.startsWith(article, ignoreCase = true)) t = t.substring(article.length)
        return t.trim().ifEmpty { whole }.capitalized()
    }

    /** Some facts read "relationship: X is Y's master"; the sentence is the part after the label. */
    fun sentence(text: String): String {
        val t = text.trim()
        val colon = t.indexOf(": ")
        return if (colon in 1..MAX_LABEL && t.substring(0, colon).none { it == ' ' || it == '.' }) t.substring(colon + 2) else t
    }

    /**
     * Splits [text] into plain runs and the names of other entries in it (with their ids), longest names first, whole
     * words only, so prose reads with its people and places as links.
     */
    fun linkify(
        text: String,
        names: Map<String, String>,
        selfId: String?,
    ): List<Pair<String, String?>> {
        val candidates =
            names
                .filter { (name, id) -> id != selfId && name.length >= MIN_LINK }
                .keys
                .sortedByDescending { it.length }
        if (candidates.isEmpty() || text.isEmpty()) return listOf(text to null)
        val taken = BooleanArray(text.length)
        val hits = mutableListOf<Triple<Int, Int, String>>()
        for (name in candidates) {
            var from = 0
            while (from < text.length) {
                val i = text.indexOf(name, from)
                if (i < 0) break
                val end = i + name.length
                val whole = (i == 0 || !text[i - 1].isLetterOrDigit()) && (end == text.length || !text[end].isLetterOrDigit())
                if (whole && (i until end).none { taken[it] }) {
                    for (k in i until end) taken[k] = true
                    hits += Triple(i, end, names.getValue(name))
                }
                from = end
            }
        }
        if (hits.isEmpty()) return listOf(text to null)
        val out = mutableListOf<Pair<String, String?>>()
        var at = 0
        for ((start, end, id) in hits.sortedBy { it.first }) {
            if (start > at) out += text.substring(at, start) to null
            out += text.substring(start, end) to id
            at = end
        }
        if (at < text.length) out += text.substring(at) to null
        return out
    }

    private fun List<WikiItem>.distinctLinks(): List<WikiItem> {
        val seen = HashSet<String>()
        return filter { it !is WikiItem.Linked || seen.add(it.entityId) }
    }

    private const val MIN_LINK = 3
    private const val MAX_LABEL = 24
    private val IN_INFOBOX =
        setOf(FactKind.ROLE, FactKind.STATUS, FactKind.AFFILIATION, FactKind.ORIGIN, FactKind.LOCATION, FactKind.RANK)
    private val IN_SECTIONS =
        setOf(
            FactKind.DESCRIPTION,
            FactKind.ABILITY,
            FactKind.RELATIONSHIP,
            FactKind.EVENT,
            FactKind.IDENTITY,
            FactKind.PART_OF,
            FactKind.STAGE_ORDER,
        )
    private val VERBS = listOf("is now", "is", "was", "has been", "has", "had", "became", "now")
    private val ARTICLES = listOf("a ", "an ", "the ")
}

internal fun String.capitalized(): String = replaceFirstChar { it.titlecase(Locale.ROOT) }
