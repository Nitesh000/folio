package io.github.nitesh000.folio.reader

import android.content.Context
import io.github.nitesh000.codex.epub.EpubBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.File

/** Readium components, created once and only when a book is first opened. */
class Readium(
    context: Context,
) {
    private val app = context.applicationContext
    private val httpClient by lazy { DefaultHttpClient() }
    private val assetRetriever by lazy { AssetRetriever(app.contentResolver, httpClient) }
    private val opener by lazy {
        PublicationOpener(DefaultPublicationParser(app, httpClient, assetRetriever, pdfFactory = null))
    }

    suspend fun open(file: File): Result<Publication> =
        withContext(Dispatchers.IO) {
            val asset = assetRetriever.retrieve(file).getOrElse { return@withContext Result.failure(IllegalStateException(it.message)) }
            opener.open(asset, allowUserInteraction = false).fold(
                onSuccess = { Result.success(it) },
                onFailure = {
                    asset.close()
                    Result.failure(IllegalStateException(it.message))
                },
            )
        }
}

/**
 * Maps between Readium reading-order links and Codex chapter indices. Codex counts chapters as linear spine items
 * (see [EpubBook]); matching by path keeps the two in step even if a reading system orders things differently.
 */
class ChapterMap(
    publication: Publication,
    spine: List<String>,
) {
    private val links: List<Link> = publication.readingOrder
    private val byPath: Map<String, Int> = spine.withIndex().associate { (i, p) -> p.trimStart('/') to i }

    fun chapterOf(href: org.readium.r2.shared.util.Url): Int? {
        val path = href.path?.trimStart('/') ?: return null
        return byPath[path] ?: links.indexOfFirst { it.url().path?.trimStart('/') == path }.takeIf { it >= 0 }
    }

    fun linkOf(chapter: Int): Link? = links.firstOrNull { chapterOf(it.url()) == chapter }
}
