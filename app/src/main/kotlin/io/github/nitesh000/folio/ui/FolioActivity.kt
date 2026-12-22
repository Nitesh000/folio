package io.github.nitesh000.folio.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.core.app.ActivityOptionsCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.github.nitesh000.folio.FolioApp
import io.github.nitesh000.folio.data.Book
import io.github.nitesh000.folio.ui.codex.CodexBrowserScreen
import io.github.nitesh000.folio.ui.codex.CodexHomeScreen
import io.github.nitesh000.folio.ui.library.CoverBounds
import io.github.nitesh000.folio.ui.library.LibraryScreen
import io.github.nitesh000.folio.ui.reader.ReaderActivity
import io.github.nitesh000.folio.ui.settings.SettingsPage
import io.github.nitesh000.folio.ui.settings.SettingsPageScreen
import io.github.nitesh000.folio.ui.settings.SettingsScreen
import io.github.nitesh000.folio.ui.theme.FolioTheme
import kotlinx.coroutines.launch

// Every page change in the app moves the way the Codex does: a short slide along the reading direction and a
// cross-fade, on the theme's expressive springs. Back is the mirror image of forward, and the same transition is
// seeked by the finger during a back swipe, so letting go carries the motion on rather than swapping animations.
private class PageMotion(
    val spatial: FiniteAnimationSpec<IntOffset>,
    val effects: FiniteAnimationSpec<Float>,
) {
    fun forward(): EnterTransition = slideInHorizontally(spatial) { it / 6 } + fadeIn(effects)

    fun away(): ExitTransition = slideOutHorizontally(spatial) { -it / 10 } + fadeOut(effects)

    fun back(): EnterTransition = slideInHorizontally(spatial) { -it / 6 } + fadeIn(effects)

    fun leave(swipeEdge: Int = BackEventCompat.EDGE_LEFT): ExitTransition {
        // A swipe from the right edge pushes the page the other way.
        val toward = if (swipeEdge == BackEventCompat.EDGE_RIGHT) -1 else 1
        return slideOutHorizontally(spatial) { toward * it / 10 } + fadeOut(effects)
    }
}

// Switching tabs is not going deeper: a quick fade-through, no sideways motion.
private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabSwitch(): Boolean =
    Tab.of(initialState.destination.route) != null && Tab.of(targetState.destination.route) != null

private val TabIn: EnterTransition = fadeIn(tween(210, delayMillis = 90, easing = LinearEasing)) + scaleIn(tween(300), initialScale = 0.98f)
private val TabOut: ExitTransition = fadeOut(tween(90, easing = LinearEasing))

class FolioActivity : ComponentActivity() {
    override fun onStart() {
        super.onStart()
        // On screen again: Gemini Nano may run (Android only lets it serve visible apps).
        val codex = (application as FolioApp).graph.codex
        codex.onForeground()
        lifecycleScope.launch { if (!codex.nano.ready) codex.nano.refresh() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val graph = (application as FolioApp).graph
        handleOpenIntent(intent)
        setContent {
            val app by graph.settings.app.collectAsState()
            FolioTheme(app) {
                val nav = rememberNavController()
                val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
                val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
                val motion = remember(spatial, effects) { PageMotion(spatial, effects) }

                fun up() {
                    // Ignore double taps on back while a transition is still running.
                    if (nav.currentBackStackEntry
                            ?.lifecycle
                            ?.currentState
                            ?.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) == true
                    ) {
                        nav.popBackStack()
                    }
                }
                NavHost(
                    nav,
                    startDestination = "library",
                    // A solid background under every page, so nothing flashes through mid-transition.
                    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
                    enterTransition = { if (tabSwitch()) TabIn else motion.forward() },
                    exitTransition = { if (tabSwitch()) TabOut else motion.away() },
                    popEnterTransition = { if (tabSwitch()) TabIn else motion.back() },
                    popExitTransition = { if (tabSwitch()) TabOut else motion.leave() },
                    predictivePopEnterTransition = { motion.back() },
                    predictivePopExitTransition = { edge -> motion.leave(edge) },
                ) {
                    fun tabs(current: Tab): @Composable () -> Unit =
                        {
                            FolioTabs(current) { tab ->
                                nav.navigate(tab.route) {
                                    // One copy of each tab; Library is home, so Back from another tab lands there.
                                    popUpTo(Tab.LIBRARY.route) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        }
                    composable(Tab.LIBRARY.route) {
                        LibraryScreen(
                            graph = graph,
                            onOpen = ::openBook,
                            onCodex = { book -> nav.navigate("codex/${book.id}") { launchSingleTop = true } },
                            bottomBar = tabs(Tab.LIBRARY),
                        )
                    }
                    composable(Tab.CODEX.route) {
                        CodexHomeScreen(
                            graph = graph,
                            onOpen = { book -> nav.navigate("codex/${book.id}") { launchSingleTop = true } },
                            bottomBar = tabs(Tab.CODEX),
                        )
                    }
                    composable("codex/{bookId}") { entry ->
                        CodexBrowserScreen(graph, entry.arguments?.getString("bookId")!!, onBack = ::up)
                    }
                    composable(Tab.SETTINGS.route) {
                        SettingsScreen(
                            onOpen = { nav.navigate("settings/${it.name}") { launchSingleTop = true } },
                            bottomBar = tabs(Tab.SETTINGS),
                        )
                    }
                    composable("settings/{page}") { entry ->
                        val page = SettingsPage.valueOf(entry.arguments?.getString("page")!!)
                        SettingsPageScreen(graph, page, onBack = ::up)
                    }
                }
            }
        }
    }

    /** Opens the reader growing out of the tapped cover, like picking the book up. */
    private fun openBook(
        book: Book,
        from: CoverBounds?,
    ) {
        val options =
            from?.let {
                ActivityOptionsCompat.makeScaleUpAnimation(window.decorView, it.left, it.top, it.width, it.height)
            }
        startActivity(ReaderActivity.intent(this, book.id), options?.toBundle())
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
            graph.library.import(uri).onSuccess { openBook(it, null) }
        }
    }
}
