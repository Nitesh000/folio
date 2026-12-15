package io.github.nitesh000.folio.model

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.getSystemService
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.nitesh000.folio.FolioApp
import io.github.nitesh000.folio.R
import java.io.File

/**
 * Downloads one model in the foreground (with a progress notification), so Android doesn't stop a 2.5 GB
 * download halfway. WorkManager retries it with back-off when the network drops; the download resumes.
 */
class ModelDownloadWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val models = (applicationContext as FolioApp).graph.models
        val file = inputData.getString(FILE) ?: return Result.failure()
        val model = models.catalog.firstOrNull { it.file == file } ?: return Result.failure()
        val part = File(models.dir, "$file.part")
        setForeground(foreground(model.name, 0, model.sizeBytes))
        var lastUi = 0L
        var lastNote = 0L
        return try {
            ParallelDownload(model.url, part).run { done, total ->
                val now = System.currentTimeMillis()
                if (now - lastUi > 250) {
                    lastUi = now
                    setProgressAsync(workDataOf(DONE to done, TOTAL to total))
                }
                if (now - lastNote > 1_000) {
                    lastNote = now
                    notifications()?.notify(NOTIFICATION_ID, notification(model.name, done, total))
                }
            }
            models.finish(model, part)
            Result.success()
        } catch (e: java.io.IOException) {
            if (runAttemptCount < 20) Result.retry() else Result.failure()
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val name = inputData.getString(FILE) ?: "model"
        return foreground(name, 0, 0)
    }

    private fun notifications() = applicationContext.getSystemService<NotificationManager>()

    private fun foreground(
        name: String,
        done: Long,
        total: Long,
    ): ForegroundInfo {
        val n = notification(name, done, total)
        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, n)
        }
    }

    private fun notification(
        name: String,
        done: Long,
        total: Long,
    ): android.app.Notification {
        val nm = notifications()
        if (Build.VERSION.SDK_INT >= 26 && nm?.getNotificationChannel(CHANNEL) == null) {
            nm?.createNotificationChannel(NotificationChannel(CHANNEL, "Model downloads", NotificationManager.IMPORTANCE_LOW))
        }
        val percent = if (total > 0) (done * 100 / total).toInt() else 0
        return NotificationCompat
            .Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle("Downloading $name")
            .setContentText(if (total > 0) "${done / 1_000_000} of ${total / 1_000_000} MB" else "Starting…")
            .setProgress(100, percent, total <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .addAction(
                0,
                "Cancel",
                androidx.work.WorkManager
                    .getInstance(applicationContext)
                    .createCancelPendingIntent(id),
            ).build()
    }

    companion object {
        const val FILE = "file"
        const val DONE = "done"
        const val TOTAL = "total"
        private const val CHANNEL = "downloads"
        private const val NOTIFICATION_ID = 0xF011
    }
}
