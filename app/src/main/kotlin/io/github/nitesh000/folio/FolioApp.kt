package io.github.nitesh000.folio

import android.app.Application
import androidx.work.Configuration
import io.github.nitesh000.folio.codex.CodexService
import io.github.nitesh000.folio.data.Annotations
import io.github.nitesh000.folio.data.Dictionary
import io.github.nitesh000.folio.data.FolioDatabase
import io.github.nitesh000.folio.data.Library
import io.github.nitesh000.folio.data.Settings
import io.github.nitesh000.folio.data.SqliteCodexStore
import io.github.nitesh000.folio.data.TextIndex
import io.github.nitesh000.folio.model.ModelManager
import io.github.nitesh000.folio.reader.Readium

/** Hand-wired dependencies. Each piece is created on first use, so cold start does almost nothing. */
class AppGraph(
    app: Application,
) {
    val settings by lazy { Settings(app) }
    val database by lazy { FolioDatabase(app) }
    val readium by lazy { Readium(app) }
    val textIndex by lazy { TextIndex(app) }
    val library by lazy { Library(app, database, readium, textIndex) }
    val annotations by lazy { Annotations(database) }
    val dictionary by lazy { Dictionary(app) }
    val models by lazy { ModelManager(app, settings) }
    val codex by lazy { CodexService(app, settings, models, SqliteCodexStore(database)) }
}

class FolioApp :
    Application(),
    Configuration.Provider {
    val graph by lazy { AppGraph(this) }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setMinimumLoggingLevel(android.util.Log.WARN).build()
}
