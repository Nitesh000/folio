package io.github.nitesh000.folio.codex.cloud

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.nitesh000.folio.R
import io.github.nitesh000.folio.ui.FolioActivity

/**
 * "Gemini hit its limit · Switching to Fallback 2 · OpenRouter." Posted once per switch, on its own channel so
 * the reader can silence it without losing Codex's progress notification. Each switch replaces the last notice.
 */
object ProviderNotice {
    const val CHANNEL = "codex_provider"
    private const val ID = 0xC0DF

    /** Title and text for [switch]: "Google Gemini hit its limit", "Switching to Fallback 1 · OpenRouter." */
    fun words(switch: CloudChain.Switch): Pair<String, String> {
        val title =
            when (switch.why.state) {
                CloudChain.State.LIMITED -> "${switch.from.label} hit its limit"
                CloudChain.State.NO_CREDIT -> "${switch.from.label} is out of credit"
                else -> "${switch.from.label} isn't answering"
            }
        val text =
            switch.to?.let { "Switching to ${it.label}." }
                ?: "No other provider can answer, so Codex waits until one can."
        return title to text
    }

    fun post(
        context: Context,
        switch: CloudChain.Switch,
    ) = words(switch).let { (title, text) -> post(context, title, text) }

    fun post(
        context: Context,
        title: String,
        text: String,
    ) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "AI provider changes", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "When a provider reaches its limit or fails and Codex moves to the next one"
                },
            )
        }
        val open =
            PendingIntent.getActivity(
                context,
                1,
                Intent(context, FolioActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE,
            )
        val notice =
            NotificationCompat
                .Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .build()
        // Without the permission (Android 13+, refused) the switch still happens; the settings row shows it.
        val allowed =
            Build.VERSION.SDK_INT < 33 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (allowed) NotificationManagerCompat.from(context).notify(ID, notice)
    }
}
