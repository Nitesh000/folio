package io.github.nitesh000.folio.model

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

/**
 * Downloads a large file over several HTTP range requests at once, writing each range straight into its place in
 * the target. Progress per range is saved next to the file, so an interrupted download continues where it stopped.
 *
 * A single connection to a CDN is often capped well below the line speed; four in parallel usually fill it.
 */
class ParallelDownload(
    private val url: String,
    private val target: File,
    private val connections: Int = 4,
) {
    @Serializable
    private data class Segment(
        val start: Long,
        val end: Long,
        var done: Long = 0,
    )

    @Serializable
    private data class Plan(
        val url: String,
        val total: Long,
        val segments: List<Segment>,
    )

    private val planFile = File(target.path + ".plan")
    private val json = Json { ignoreUnknownKeys = true }

    /** Runs the download; [onProgress] is called often from IO threads with (bytes done, total). */
    suspend fun run(onProgress: (Long, Long) -> Unit) =
        withContext(Dispatchers.IO) {
            val plan = loadPlan() ?: newPlan()
            val done = AtomicLong(plan.segments.sumOf { it.done })
            RandomAccessFile(target, "rw").use { if (it.length() != plan.total) it.setLength(plan.total) }
            var lastSave = 0L
            coroutineScope {
                for (segment in plan.segments) {
                    if (segment.start + segment.done > segment.end) continue
                    launch {
                        fetch(plan.url, segment) { n ->
                            val now = done.addAndGet(n.toLong())
                            onProgress(now, plan.total)
                            val t = System.currentTimeMillis()
                            if (t - lastSave > SAVE_EVERY_MS) {
                                lastSave = t
                                savePlan(plan)
                            }
                        }
                    }
                }
            }
            savePlan(plan)
            if (target.length() != plan.total || plan.segments.any { it.start + it.done <= it.end }) {
                throw IOException("Download incomplete")
            }
            planFile.delete()
        }

    /** Forgets any partial download. */
    fun discard() {
        target.delete()
        planFile.delete()
    }

    private fun loadPlan(): Plan? =
        runCatching { json.decodeFromString(Plan.serializer(), planFile.readText()) }
            .getOrNull()
            ?.takeIf { target.exists() && target.length() == it.total }

    private fun newPlan(): Plan {
        // Follow redirects (Hugging Face sends you to its CDN) and learn the size from a 1-byte range request.
        val conn = open(url, 0, 0)
        try {
            val code = conn.responseCode
            val total =
                when (code) {
                    HttpURLConnection.HTTP_PARTIAL -> {
                        conn.getHeaderField("Content-Range")?.substringAfterLast('/')?.toLongOrNull()
                    }

                    HttpURLConnection.HTTP_OK -> {
                        conn.contentLengthLong.takeIf { it > 0 }
                    }

                    else -> {
                        throw IOException("HTTP $code")
                    }
                } ?: throw IOException("Unknown file size")
            val ranged = code == HttpURLConnection.HTTP_PARTIAL
            val finalUrl = conn.url.toString()
            val n = if (ranged && total > MIN_SPLIT) connections else 1
            val size = total / n
            val segments =
                (0 until n).map { i ->
                    val start = i * size
                    Segment(start, if (i == n - 1) total - 1 else start + size - 1)
                }
            target.delete()
            return Plan(finalUrl, total, segments).also(::savePlan)
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun fetch(
        planUrl: String,
        s: Segment,
        progress: (Int) -> Unit,
    ) {
        var attempt = 0
        while (s.start + s.done <= s.end) {
            val before = s.done
            try {
                // Signed CDN links expire; fall back to the original URL, which redirects to a fresh one.
                val conn = open(if (attempt == 0) planUrl else url, s.start + s.done, s.end)
                try {
                    if (conn.responseCode != HttpURLConnection.HTTP_PARTIAL && !(s.start == 0L && s.done == 0L)) {
                        throw IOException("Server ignored the range (HTTP ${conn.responseCode})")
                    }
                    RandomAccessFile(target, "rw").use { out ->
                        out.seek(s.start + s.done)
                        conn.inputStream.use { input ->
                            val buf = ByteArray(BUFFER)
                            while (true) {
                                coroutineContext.ensureActive()
                                val r = input.read(buf)
                                if (r < 0) break
                                val room = (s.end - (s.start + s.done) + 1).coerceAtMost(r.toLong()).toInt()
                                out.write(buf, 0, room)
                                s.done += room
                                progress(room)
                                if (room < r) break
                            }
                        }
                    }
                } finally {
                    conn.disconnect()
                }
            } catch (e: IOException) {
                if (s.done > before) attempt = 0
                if (++attempt > RETRIES) throw e
                kotlinx.coroutines.delay(1_000L * attempt)
            }
        }
    }

    private fun open(
        from: String,
        start: Long,
        end: Long,
    ): HttpURLConnection =
        (URL(from).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 20_000
            readTimeout = 30_000
            setRequestProperty("Range", "bytes=$start-$end")
            setRequestProperty("User-Agent", "Folio")
        }

    @Synchronized
    private fun savePlan(plan: Plan) {
        val tmp = File(planFile.path + ".tmp")
        tmp.writeText(json.encodeToString(Plan.serializer(), plan))
        tmp.renameTo(planFile)
    }

    private companion object {
        const val BUFFER = 256 * 1024
        const val MIN_SPLIT = 16L * 1024 * 1024
        const val RETRIES = 6
        const val SAVE_EVERY_MS = 2_000L
    }
}
