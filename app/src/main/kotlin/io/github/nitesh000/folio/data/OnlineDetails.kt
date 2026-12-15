package io.github.nitesh000.folio.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** A match from an online catalogue, offered to the user before anything is saved. */
data class OnlineMatch(
    val title: String,
    val authors: List<String>,
    val description: String?,
    val categories: List<String>,
    val published: String?,
)

/**
 * Looks a book up in the Google Books catalogue. Only runs when the user taps "Find details online", and only
 * sends the title and author; nothing else about the user or their library.
 */
object OnlineDetails {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun search(
        title: String,
        author: String?,
    ): Result<List<OnlineMatch>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val q =
                    buildString {
                        append("intitle:").append(title.trim())
                        if (!author.isNullOrBlank()) append(" inauthor:").append(author.substringBefore(',').trim())
                    }
                val url =
                    URL(
                        "https://www.googleapis.com/books/v1/volumes?maxResults=5&printType=books&q=" +
                            URLEncoder.encode(q, "UTF-8"),
                    )
                val conn =
                    (url.openConnection() as HttpURLConnection).apply {
                        connectTimeout = 10_000
                        readTimeout = 15_000
                        setRequestProperty("User-Agent", "Folio")
                    }
                try {
                    check(conn.responseCode == 200) { "The catalogue didn't answer (HTTP ${conn.responseCode})" }
                    val root = json.parseToJsonElement(conn.inputStream.bufferedReader().readText()) as JsonObject
                    (root["items"] as? JsonArray).orEmpty().mapNotNull { item ->
                        val info = (item as? JsonObject)?.get("volumeInfo") as? JsonObject ?: return@mapNotNull null
                        OnlineMatch(
                            title = info.str("title") ?: return@mapNotNull null,
                            authors = info.list("authors"),
                            description = info.str("description"),
                            categories = info.list("categories"),
                            published = info.str("publishedDate"),
                        )
                    }
                } finally {
                    conn.disconnect()
                }
            }
        }

    private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }

    private fun JsonObject.list(key: String) = (this[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
}
