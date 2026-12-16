package io.github.nitesh000.folio.codex

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.nitesh000.folio.FolioApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Pause and Stop from Codex's notification. Not exported: only Folio's own notification can send these. */
class CodexControlReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val bookId = intent.getStringExtra(BOOK_ID) ?: return
        val codex = (context.applicationContext as FolioApp).graph.codex
        val done = goAsync()
        scope.launch {
            try {
                when (intent.action) {
                    PAUSE -> codex.pause(bookId)
                    STOP -> codex.stop(bookId)
                }
            } finally {
                done.finish()
            }
        }
    }

    companion object {
        const val PAUSE = "io.github.nitesh000.folio.codex.PAUSE"
        const val STOP = "io.github.nitesh000.folio.codex.STOP"
        private const val BOOK_ID = "book"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        fun intent(
            context: Context,
            action: String,
            bookId: String,
        ): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                (action + bookId).hashCode(),
                Intent(context, CodexControlReceiver::class.java).setAction(action).putExtra(BOOK_ID, bookId),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
    }
}
