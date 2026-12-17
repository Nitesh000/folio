package io.github.nitesh000.folio.data

import android.content.ContentValues
import android.database.Cursor
import io.github.nitesh000.codex.model.Entity
import io.github.nitesh000.codex.model.EntityCategory
import io.github.nitesh000.codex.model.Fact
import io.github.nitesh000.codex.model.FactKind
import io.github.nitesh000.codex.model.Position
import io.github.nitesh000.codex.model.TaggedName
import io.github.nitesh000.codex.store.CodexStore
import io.github.nitesh000.codex.store.StoredDescription
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** [CodexStore] on SQLite. Position filters (`<= reader`) are answered by the (book, ..., ch, p) indexes. */
class SqliteCodexStore(
    private val db: FolioDatabase,
) : CodexStore {
    private val names = ListSerializer(TaggedName.serializer())
    private val json = Json { ignoreUnknownKeys = true }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private fun upTo(p: Position) = arrayOf(p.chapter.toString(), p.chapter.toString(), p.paragraph.toString())

    private val upToSql = "(ch < ? OR (ch = ? AND p <= ?))"

    override suspend fun entities(bookId: String): List<Entity> =
        io {
            db.readableDatabase.rawQuery("SELECT * FROM codex_entities WHERE book = ?", arrayOf(bookId)).use { c ->
                buildList { while (c.moveToNext()) add(entity(c)) }
            }
        }

    override suspend fun entity(
        bookId: String,
        entityId: String,
    ): Entity? =
        io {
            db.readableDatabase.rawQuery("SELECT * FROM codex_entities WHERE book = ? AND id = ?", arrayOf(bookId, entityId)).use { c ->
                if (c.moveToFirst()) entity(c) else null
            }
        }

    override suspend fun factsFor(
        bookId: String,
        entityId: String,
        upTo: Position,
    ): List<Fact> = facts("book = ? AND entity = ? AND $upToSql", arrayOf(bookId, entityId, *upTo(upTo)))

    override suspend fun factsOfKinds(
        bookId: String,
        kinds: Set<FactKind>,
        upTo: Position,
    ): List<Fact> {
        if (kinds.isEmpty()) return emptyList()
        val marks = kinds.joinToString(",") { "?" }
        return facts("book = ? AND kind IN ($marks) AND $upToSql", arrayOf(bookId, *kinds.map { it.name }.toTypedArray(), *upTo(upTo)))
    }

    override suspend fun factsInChapter(
        bookId: String,
        chapter: Int,
        upTo: Position,
    ): List<Fact> =
        if (chapter > upTo.chapter) {
            emptyList()
        } else {
            val last = if (chapter == upTo.chapter) upTo.paragraph else Int.MAX_VALUE
            facts("book = ? AND ch = ? AND p <= ?", arrayOf(bookId, chapter.toString(), last.toString()))
        }

    override suspend fun factsPointingAt(
        bookId: String,
        entityId: String,
        upTo: Position,
    ): List<Fact> = facts("book = ? AND related = ? AND $upToSql", arrayOf(bookId, entityId, *upTo(upTo)))

    private suspend fun facts(
        where: String,
        args: Array<String>,
    ): List<Fact> =
        io {
            db.readableDatabase.rawQuery("SELECT * FROM codex_facts WHERE $where ORDER BY ch, p", args).use { c ->
                buildList { while (c.moveToNext()) add(fact(c)) }
            }
        }

    override suspend fun processedChapters(bookId: String): Set<Int> =
        io {
            db.readableDatabase.rawQuery("SELECT ch FROM codex_processed WHERE book = ?", arrayOf(bookId)).use { c ->
                buildSet { while (c.moveToNext()) add(c.getInt(0)) }
            }
        }

    override suspend fun commitChapter(
        bookId: String,
        chapter: Int,
        entities: List<Entity>,
        facts: List<Fact>,
    ): Unit =
        io {
            val w = db.writableDatabase
            w.beginTransaction()
            try {
                for (e in entities) {
                    w.insertWithOnConflict(
                        "codex_entities",
                        null,
                        ContentValues().apply {
                            put("book", bookId)
                            put("id", e.id)
                            put("category", e.category.name)
                            put("type", e.type)
                            put("names", json.encodeToString(names, e.names))
                            put("first_ch", e.firstAppearance.chapter)
                            put("first_p", e.firstAppearance.paragraph)
                        },
                        android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
                    )
                }
                w.delete("codex_facts", "book = ? AND ch = ?", arrayOf(bookId, chapter.toString()))
                for (f in facts) {
                    w.insertWithOnConflict(
                        "codex_facts",
                        null,
                        ContentValues().apply {
                            put("book", bookId)
                            put("id", f.id)
                            put("entity", f.entityId)
                            put("ch", f.position.chapter)
                            put("p", f.position.paragraph)
                            put("kind", f.kind.name)
                            put("text", f.text)
                            put("related", f.relatedEntityId)
                            put("value", f.value)
                        },
                        android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
                    )
                }
                w.insertWithOnConflict(
                    "codex_processed",
                    null,
                    ContentValues().apply {
                        put("book", bookId)
                        put("ch", chapter)
                    },
                    android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE,
                )
                w.setTransactionSuccessful()
            } finally {
                w.endTransaction()
            }
        }

    override suspend fun latestDescription(
        bookId: String,
        entityId: String,
        upTo: Position,
    ): StoredDescription? =
        io {
            db.readableDatabase
                .rawQuery(
                    "SELECT ch, p, facts_key, text FROM codex_descriptions WHERE book = ? AND entity = ? AND $upToSql " +
                        "ORDER BY ch DESC, p DESC LIMIT 1",
                    arrayOf(bookId, entityId, *upTo(upTo)),
                ).use { c ->
                    if (c.moveToFirst()) {
                        StoredDescription(
                            entityId,
                            Position(c.getInt(0), c.getInt(1)),
                            c.getString(2),
                            c.getString(3),
                        )
                    } else {
                        null
                    }
                }
        }

    override suspend fun putDescription(
        bookId: String,
        description: StoredDescription,
    ): Unit =
        io {
            db.writableDatabase.insertWithOnConflict(
                "codex_descriptions",
                null,
                ContentValues().apply {
                    put("book", bookId)
                    put("entity", description.entityId)
                    put("ch", description.position.chapter)
                    put("p", description.position.paragraph)
                    put("facts_key", description.factsKey)
                    put("text", description.text)
                },
                android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE,
            )
        }

    override suspend fun deleteDescriptions(
        bookId: String,
        entityId: String,
    ): Unit =
        io {
            db.writableDatabase.delete("codex_descriptions", "book = ? AND entity = ?", arrayOf(bookId, entityId))
            Unit
        }

    override suspend fun clear(bookId: String): Unit =
        io {
            val w = db.writableDatabase
            w.beginTransaction()
            try {
                for (t in listOf("codex_entities", "codex_facts", "codex_processed", "codex_descriptions")) {
                    w.delete(t, "book = ?", arrayOf(bookId))
                }
                w.setTransactionSuccessful()
            } finally {
                w.endTransaction()
            }
        }

    /**
     * Everything Codex knows about [bookId], table by table, as JSON rows. With [restore] this moves a Codex to
     * another phone or back after a reinstall without processing the book again.
     */
    suspend fun backup(bookId: String): kotlinx.serialization.json.JsonObject =
        io {
            kotlinx.serialization.json.buildJsonObject {
                for (t in TABLES) {
                    put(
                        t,
                        kotlinx.serialization.json.buildJsonArray {
                            db.readableDatabase.rawQuery("SELECT * FROM $t WHERE book = ?", arrayOf(bookId)).use { c ->
                                while (c.moveToNext()) {
                                    add(
                                        kotlinx.serialization.json.buildJsonObject {
                                            for (i in 0 until c.columnCount) {
                                                val name = c.getColumnName(i)
                                                if (name == "book") continue
                                                when (c.getType(i)) {
                                                    Cursor.FIELD_TYPE_NULL -> {
                                                        put(name, kotlinx.serialization.json.JsonNull)
                                                    }

                                                    Cursor.FIELD_TYPE_INTEGER -> {
                                                        put(
                                                            name,
                                                            kotlinx.serialization.json.JsonPrimitive(c.getLong(i)),
                                                        )
                                                    }

                                                    Cursor.FIELD_TYPE_FLOAT -> {
                                                        put(
                                                            name,
                                                            kotlinx.serialization.json.JsonPrimitive(c.getDouble(i)),
                                                        )
                                                    }

                                                    else -> {
                                                        put(name, kotlinx.serialization.json.JsonPrimitive(c.getString(i)))
                                                    }
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        },
                    )
                }
            }
        }

    /** Replaces the Codex of [bookId] with a [backup]. Unknown columns are ignored; all or nothing. */
    suspend fun restore(
        bookId: String,
        backup: kotlinx.serialization.json.JsonObject,
    ): Int =
        io {
            val w = db.writableDatabase
            var rows = 0
            w.beginTransaction()
            try {
                for (t in TABLES) w.delete(t, "book = ?", arrayOf(bookId))
                for (t in TABLES) {
                    val columns =
                        w.rawQuery("PRAGMA table_info($t)", null).use { c ->
                            buildSet { while (c.moveToNext()) add(c.getString(c.getColumnIndexOrThrow("name"))) }
                        }
                    val list = backup[t] as? kotlinx.serialization.json.JsonArray ?: continue
                    for (row in list) {
                        val obj = row as? kotlinx.serialization.json.JsonObject ?: continue
                        val values = android.content.ContentValues()
                        values.put("book", bookId)
                        for ((k, v) in obj) {
                            if (k !in columns || k == "book") continue
                            val prim = v as? kotlinx.serialization.json.JsonPrimitive
                            when {
                                prim == null || v is kotlinx.serialization.json.JsonNull -> values.putNull(k)
                                prim.isString -> values.put(k, prim.content)
                                prim.content.toLongOrNull() != null -> values.put(k, prim.content.toLong())
                                else -> values.put(k, prim.content.toDoubleOrNull())
                            }
                        }
                        w.insertWithOnConflict(t, null, values, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
                        rows++
                    }
                }
                w.setTransactionSuccessful()
            } finally {
                w.endTransaction()
            }
            rows
        }

    /** Number of processed chapters, for progress display. */
    suspend fun processedCount(bookId: String): Int =
        io {
            db.readableDatabase.rawQuery("SELECT COUNT(*) FROM codex_processed WHERE book = ?", arrayOf(bookId)).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        }

    private companion object {
        val TABLES = listOf("codex_entities", "codex_facts", "codex_processed", "codex_descriptions")
    }

    private fun Cursor.str(name: String): String? = getColumnIndexOrThrow(name).let { if (isNull(it)) null else getString(it) }

    private fun Cursor.int(name: String): Int = getInt(getColumnIndexOrThrow(name))

    private fun entity(c: Cursor) =
        Entity(
            id = c.str("id")!!,
            category = runCatching { EntityCategory.valueOf(c.str("category")!!) }.getOrDefault(EntityCategory.CONCEPT),
            type = c.str("type"),
            names = json.decodeFromString(names, c.str("names")!!),
            firstAppearance = Position(c.int("first_ch"), c.int("first_p")),
        )

    private fun fact(c: Cursor) =
        Fact(
            id = c.str("id")!!,
            entityId = c.str("entity")!!,
            position = Position(c.int("ch"), c.int("p")),
            kind = runCatching { FactKind.valueOf(c.str("kind")!!) }.getOrDefault(FactKind.DESCRIPTION),
            text = c.str("text")!!,
            relatedEntityId = c.str("related"),
            value = c.str("value"),
        )
}
