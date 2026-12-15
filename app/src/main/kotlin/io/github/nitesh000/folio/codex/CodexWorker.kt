package io.github.nitesh000.folio.codex

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.nitesh000.folio.FolioApp

/**
 * Processes ONE chapter per run, then queues itself again if the reader still needs more. Short runs keep
 * WorkManager in control: constraints (battery, charging) are re-checked between chapters and the system can
 * stop work at any point without losing more than one chapter. No foreground service is needed.
 */
class CodexWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val graph = (applicationContext as FolioApp).graph
        val bookId = inputData.getString(BOOK_ID) ?: return Result.failure()
        val book = graph.library.book(bookId) ?: return Result.success()
        val service = graph.codex
        if (!service.hasModel) return Result.success()
        val codex = service.codex()
        val next =
            service.source(book).use { src ->
                val plan = codex.pendingChapters(src, book.position, backfill = service.backfillAllowed())
                val lookahead = graph.settings.app.value.lookahead
                val chapter =
                    plan.firstOrNull {
                        it in book.position.chapter..book.position.chapter + lookahead || service.backfillAllowed()
                    } ?: return Result.success()
                service.setWorking(bookId, chapter)
                try {
                    codex.processChapter(bookId, src.chapter(chapter))
                } finally {
                    service.setWorking(bookId, null)
                }
                plan.size > 1
            }
        service.refreshStatus(graph.library.book(bookId) ?: book)
        if (next) {
            // Chain the next chapter as a fresh request so constraints are evaluated again.
            WorkManager.getInstance(applicationContext).enqueueUniqueWork(
                "codex-$bookId",
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                OneTimeWorkRequestBuilder<CodexWorker>().setInputData(inputData).addTag("codex").build(),
            )
        }
        return Result.success()
    }

    companion object {
        const val BOOK_ID = "book"
    }
}
