package io.github.nitesh000.folio.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.nitesh000.folio.FolioApp
import io.github.nitesh000.folio.ui.codex.CodexBrowserScreen
import io.github.nitesh000.folio.ui.library.LibraryScreen
import io.github.nitesh000.folio.ui.reader.ReaderActivity
import io.github.nitesh000.folio.ui.settings.SettingsScreen
import io.github.nitesh000.folio.ui.theme.FolioTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val graph = (application as FolioApp).graph
        handleOpenIntent(intent)
        setContent {
            val app by graph.settings.app.collectAsState()
            FolioTheme(dynamicColor = app.dynamicColor) {
                val nav = rememberNavController()
                NavHost(nav, startDestination = "library") {
                    composable("library") {
                        LibraryScreen(
                            graph = graph,
                            onOpen = { book -> startActivity(ReaderActivity.intent(this@MainActivity, book.id)) },
                            onCodex = { book -> nav.navigate("codex/${book.id}") },
                            onSettings = { nav.navigate("settings") },
                        )
                    }
                    composable("codex/{bookId}") { entry ->
                        CodexBrowserScreen(graph, entry.arguments?.getString("bookId")!!, onBack = { nav.popBackStack() })
                    }
                    composable("settings") { SettingsScreen(graph, onBack = { nav.popBackStack() }) }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleOpenIntent(intent)
    }

    /** "Open with Folio" from a file manager or browser download. */
    private fun handleOpenIntent(intent: Intent?) {
        val uri = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data ?: return
        val graph = (application as FolioApp).graph
        lifecycleScope.launch {
            graph.library.import(uri).onSuccess { startActivity(ReaderActivity.intent(this@MainActivity, it.id)) }
        }
    }
}
