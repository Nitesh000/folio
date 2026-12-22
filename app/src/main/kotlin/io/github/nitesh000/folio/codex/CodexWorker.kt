package io.github.nitesh000.folio.codex

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import io.github.nitesh000.codex.ProcessingEvent
import io.github.nitesh000.folio.FolioApp
import io.github.nitesh000.folio.R
import io.github.nitesh000.folio.ui.FolioActivity
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext

/**
 * Reads the chapters Codex still needs, a few side by side (see [CodexService.lanes]), as a visible
 * foreground job.
 *
 * A chapter can take several minutes on a phone CPU. Plain background work is stopped by Android after ten
 * minutes, which threw away the chapter in progress and started it again forever; foreground work isn't.
 * Each chapter is committed as soon as it's done, and WorkManager still stops the job when its constraints
 * (battery, charging) stop holding, so at most the chapter in progress is lost.
 */
class CodexWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    private fun service() = (applicationContext as FolioApp).graph.codex

    /** "at 4:05 PM", or "tomorrow at 12:01 AM", or "on 18 Dec at 9:00 AM", in the phone's own clock format. */
    private fun whenText(at: Long): String {
        val time =
            android.text.format.DateFormat
                .getTimeFormat(applicationContext)
                .format(java.util.Date(at))
        val zone = java.time.ZoneId.systemDefault()
        val day =
            java.time.Instant
                .ofEpochMilli(at)
                .atZone(zone)
                .toLocalDate()
        val today = java.time.LocalDate.now(zone)
        return when (day) {
            today -> {
                "at $time"
            }

            today.plusDays(1) -> {
                "tomorrow at $time"
            }

            else -> {
                "on " +
                    android.text.format.DateFormat
                        .getMediumDateFormat(applicationContext)
                        .format(java.util.Date(at)) + " at $time"
            }
        }
    }

    override suspend fun doWork(): Result {
        val graph = (applicationContext as FolioApp).graph
        val bookId = inputData.getString(BOOK_ID) ?: return Result.failure()
        val service = graph.codex
        // Paused or stopped by the reader (also covers a resume queued before they paused).
        if (!service.holds.mayRun(bookId)) return Result.success()
        if (!service.hasModel) return Result.success()
        var book = graph.library.book(bookId) ?: return Result.success()
        if (service.batteryLow()) {
            // Don't drain a nearly flat phone; the card says why, and opening the book retries.
            return Result.success()
        }
        try {
            setForeground(foreground(book.title, "Getting ready…", 0, 0))
        } catch (e: Exception) {
            // Android refuses a foreground job started while Folio is in the background (Android 12+). A provider
            // does the heavy work, so carry on as an ordinary job (Android stops it after a while and WorkManager
            // starts it again); the phone's own model needs the foreground.
            if (!service.usingCloud) {
                service.recordError(bookId, "Android didn't let Codex start in the background. Open the book or tap Start.")
                return Result.success()
            }
        }
        service.clearError(bookId)
        var codex =
            try {
                service.codex()
            } catch (e: Exception) {
                service.recordError(bookId, "Couldn't load the model: ${e.message ?: e.javaClass.simpleName}")
                return Result.success()
            }
        // Live "reading 40% / writing" in the notification while a passage is in progress.
        val live =
            kotlinx.coroutines.CoroutineScope(coroutineContext).launch {
                service.progress.collect { p ->
                    if (p != null) {
                        val s = service.status.value[bookId]
                        val head = s?.working?.let { "Chapter ${it + 1}" } ?: "Codex"
                        val cool =
                            when (service.pacer.mode.value) {
                                ThermalPacer.Mode.RESTING -> " · resting, phone is warm"
                                ThermalPacer.Mode.SLOWER -> " · going easy, phone is warming"
                                ThermalPacer.Mode.FULL -> ""
                            }
                        notify(book.title, "$head · ${describe(p)}$cool", s?.passage ?: 0, s?.passages ?: 0)
                    }
                }
            }
        // Show "pausing" in the notification as soon as the reader taps Pause, not at the next update.
        val pausing =
            kotlinx.coroutines.CoroutineScope(coroutineContext).launch {
                service.holds.holds.collect { if (it[bookId] == CodexHold.PAUSED) notify(book.title, last.text, last.done, last.total) }
            }
        try {
            while (!isStopped) {
                // Paused by the reader: the chapters in progress are done and saved; wait for Resume.
                if (!service.holds.mayRun(bookId)) break
                // Gemini Nano may have been refused since the last group; pick up the fallback.
                codex = service.codex()
                val c = codex
                val ran =
                    try {
                        service.source(book).use { src ->
                            val plan = c.pendingChapters(src, book.position)
                            // As many chapters as the engine reads side by side, in story order.
                            val group =
                                plan
                                    .take(service.chaptersPerGroup)
                            if (group.isEmpty()) return@use null
                            val first = group.first()
                            val label =
                                if (group.size == 1) "Chapter ${first + 1}" else "Chapters ${first + 1}–${group.last() + 1}"
                            var started = SystemClock.elapsedRealtime()
                            service.setWorking(bookId, first, 0, 0)
                            notify(book.title, "$label · reading", 0, 0)
                            val chapters = group.map { src.chapter(it) }
                            val total = chapters.sumOf { c.passagesIn(it) }
                            var done = 0
                            kotlinx.coroutines.coroutineScope {
                                c.processChapters(bookId, chapters) { event ->
                                    when (event) {
                                        is ProcessingEvent.ChunkDone -> {
                                            // With several lanes this is the time per passage as they come out, which is
                                            // what the estimate needs.
                                            val now = SystemClock.elapsedRealtime()
                                            service.recordPassage(now - started)
                                            started = now
                                            done++
                                            service.setWorking(bookId, event.chapter, event.chunk, event.chunks)
                                            notify(book.title, "$label · passage ${(done + 1).coerceAtMost(total)} of $total", done, total)
                                        }

                                        is ProcessingEvent.ChapterDone -> {
                                            // Show the new chapter on the library card now, not after the whole group.
                                            launch { graph.library.refresh() }
                                        }
                                    }
                                }
                            }
                            group
                        }
                    } catch (e: NanoUnavailable) {
                        // Android refused Gemini Nano. Go on with the downloaded model if there is one;
                        // otherwise stop, and the card says why and that it resumes when Folio is open.
                        service.nanoRefused(e)
                        if (service.hasModel) continue else break
                    } catch (e: io.github.nitesh000.folio.codex.cloud.CloudUnavailable) {
                        // The provider said no or can't be reached. Chapters already done are kept. Fall back to
                        // the phone's model if allowed; otherwise stop and show why.
                        service.cloudRefused(e)
                        if (service.hasModel) {
                            continue
                        } else {
                            // A rate limit or used-up quota: stop now and carry on by itself when it's lifted.
                            val at = service.cloudResumesAt
                            if (at != null) service.resumeLater(bookId, at)
                            val reason = e.message ?: "The AI provider couldn't be reached."
                            service.recordError(bookId, if (at != null) "$reason Codex carries on by itself ${whenText(at)}." else reason)
                            break
                        }
                    }
                ran ?: break
                book = graph.library.book(bookId) ?: break
                service.setWorking(bookId, null, 0, 0)
                service.refreshStatus(book)
                graph.library.refresh()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            service.recordError(bookId, e.message ?: e.javaClass.simpleName)
        } finally {
            live.cancel()
            pausing.cancel()
            service.pacer.idle()
            service.setWorking(bookId, null, 0, 0)
        }
        graph.library.book(bookId)?.let { service.refreshStatus(it) }
        return Result.success()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foreground("Codex", "Getting ready…", 0, 0)

    private data class Shown(
        val text: String,
        val done: Int,
        val total: Int,
    )

    @Volatile private var last = Shown("Getting ready…", 0, 0)

    private fun notify(
        title: String,
        text: String,
        done: Int,
        total: Int,
    ) {
        last = Shown(text, done, total)
        runCatching {
            applicationContext.getSystemService<NotificationManager>()?.notify(
                NOTIFICATION_ID,
                notification(title, text, done, total),
            )
        }
    }

    private fun foreground(
        title: String,
        text: String,
        done: Int,
        total: Int,
    ): ForegroundInfo {
        val n = notification(title, text, done, total)
        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, n)
        }
    }

    private fun notification(
        title: String,
        text: String,
        done: Int,
        total: Int,
    ): android.app.Notification {
        val nm = applicationContext.getSystemService<NotificationManager>()
        if (Build.VERSION.SDK_INT >= 26 && nm?.getNotificationChannel(CHANNEL) == null) {
            nm?.createNotificationChannel(NotificationChannel(CHANNEL, "Codex", NotificationManager.IMPORTANCE_LOW))
        }
        val open =
            PendingIntent.getActivity(
                applicationContext,
                0,
                Intent(applicationContext, FolioActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
        val bookId = inputData.getString(BOOK_ID)
        val paused = bookId != null && service().holds[bookId] == CodexHold.PAUSED
        return NotificationCompat
            .Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("Codex · $title")
            .setContentText(if (paused) "Pausing after this chapter · $text" else text)
            .setProgress(total, done, total == 0)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .apply {
                if (bookId != null) {
                    // Pause finishes the chapter in progress and holds; Stop ends now. Both keep what's built.
                    if (!paused) addAction(0, "Pause", CodexControlReceiver.intent(applicationContext, CodexControlReceiver.PAUSE, bookId))
                    addAction(0, "Stop", CodexControlReceiver.intent(applicationContext, CodexControlReceiver.STOP, bookId))
                }
            }.build()
    }

    companion object {
        /** "reading 40%" while the model reads the text, then "writing notes" with a rough word count. */
        fun describe(p: io.github.nitesh000.folio.llama.LlamaEngine.Progress): String =
            if (p.written == 0) {
                val pct = if (p.toRead > 0) p.read * 100 / p.toRead else 0
                "reading the text, $pct%"
            } else {
                "writing notes, ~${p.written * 3 / 4} words"
            }

        const val BOOK_ID = "book"
        const val CATCH_UP = "catch_up"
        private const val CHANNEL = "codex"
        private const val NOTIFICATION_ID = 0xC0DE
    }
}
