package io.github.nitesh000.folio.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** The three top-level places in the app. The reader and pushed pages show no tab bar. */
enum class Tab(
    val route: String,
    val label: String,
) {
    LIBRARY("library", "Library"),
    CODEX("codex", "Codex"),
    SETTINGS("settings", "Settings"),
    ;

    val icon: ImageVector
        get() =
            when (this) {
                LIBRARY -> Icons.Default.Home
                CODEX -> FolioIcons.Codex
                SETTINGS -> Icons.Default.Settings
            }

    companion object {
        fun of(route: String?): Tab? = entries.firstOrNull { it.route == route }
    }
}

@Composable
fun FolioTabs(
    current: Tab,
    onSelect: (Tab) -> Unit,
) {
    NavigationBar {
        Tab.entries.forEach { tab ->
            NavigationBarItem(
                selected = tab == current,
                onClick = { if (tab != current) onSelect(tab) },
                icon = { Icon(tab.icon, null) },
                label = { Text(tab.label) },
            )
        }
    }
}

/** The few icons Folio needs beyond material-icons-core, drawn from SVG paths (kept out of the extended set). */
object FolioIcons {
    /** An open book. */
    val Codex: ImageVector by lazy {
        icon(
            "Codex",
            "M21,5c-1.11,-0.35 -2.33,-0.5 -3.5,-0.5c-1.95,0 -4.05,0.4 -5.5,1.5c-1.45,-1.1 -3.55,-1.5 -5.5,-1.5S2.45,4.9 1,6v14.65" +
                "c0,0.25 0.25,0.5 0.5,0.5c0.1,0 0.15,-0.05 0.25,-0.05C3.1,20.45 5.05,20 6.5,20" +
                "c1.95,0 4.05,0.4 5.5,1.5c1.35,-0.85 3.8,-1.5 " +
                "5.5,-1.5c1.65,0 3.35,0.3 4.75,1.05c0.1,0.05 0.15,0.05 0.25,0.05c0.25,0 0.5,-0.25 0.5,-0.5V6C22.4,5.55 21.75,5.25 21,5z" +
                "M21,18.5c-1.1,-0.35 -2.3,-0.5 -3.5,-0.5c-1.7,0 -4.15,0.65 -5.5,1.5V8" +
                "c1.35,-0.85 3.8,-1.5 5.5,-1.5c1.2,0 2.4,0.15 3.5,0.5V18.5z",
        )
    }

    val Folder: ImageVector by lazy {
        icon("Folder", "M10,4H4c-1.1,0 -1.99,0.9 -1.99,2L2,18c0,1.1 0.9,2 2,2h16c1.1,0 2,-0.9 2,-2V8c0,-1.1 -0.9,-2 -2,-2h-8l-2,-2z")
    }

    /** Lines of text: the raw notes. */
    val Notes: ImageVector by lazy {
        icon("Notes", "M3,18h12v-2H3V18zM3,6v2h18V6H3zM3,13h18v-2H3V13z")
    }

    /** Stacked layers: a ladder of power stages. */
    val Layers: ImageVector by lazy {
        icon(
            "Layers",
            "M11.99,18.54l-7.37,-5.73L3,14.07l9,7 9,-7 -1.63,-1.27 -7.38,5.74zM12,16l7.36,-5.73L21,9l-9,-7 -9,7 1.63,1.27L12,16z",
        )
    }

    /** A gem: treasures and items. */
    val Gem: ImageVector by lazy {
        icon(
            "Gem",
            "M19,3H5L2,9l10,12L22,9L19,3zM9.62,8l1.5,-3h1.76l1.5,3H9.62zM11,10v6.68L5.44,10H11zM13,10h5.56L13,16.68V10z" +
                "M19.26,8h-2.65l-1.5,-3h2.65L19.26,8zM6.24,5h2.65l-1.5,3H4.74L6.24,5z",
        )
    }

    /** A spark: techniques and skills. */
    val Spark: ImageVector by lazy {
        icon("Spark", "M7,2v11h3v9l7,-12h-4l4,-8z")
    }

    /** Several people: groups, sects and factions. */
    val Groups: ImageVector by lazy {
        icon(
            "Groups",
            "M16,11c1.66,0 2.99,-1.34 2.99,-3S17.66,5 16,5c-1.66,0 -3,1.34 -3,3s1.34,3 3,3zM8,11c1.66,0 2.99,-1.34 2.99,-3S9.66,5 8,5" +
                "C6.34,5 5,6.34 5,8s1.34,3 3,3zM8,13c-2.33,0 -7,1.17 -7,3.5V19h14v-2.5" +
                "c0,-2.33 -4.67,-3.5 -7,-3.5zM16,13c-0.29,0 -0.62,0.02 " +
                "-0.97,0.05 1.16,0.84 1.97,1.97 1.97,3.45V19h6v-2.5c0,-2.33 -4.67,-3.5 -7,-3.5z",
        )
    }

    /** A light bulb: ideas and concepts. */
    val Idea: ImageVector by lazy {
        icon(
            "Idea",
            "M9,21c0,0.55 0.45,1 1,1h4c0.55,0 1,-0.45 1,-1v-1H9V21zM12,2C8.14,2 5,5.14 5,9c0,2.38 1.19,4.47 3,5.74V17c0,0.55 0.45,1 1,1h6" +
                "c0.55,0 1,-0.45 1,-1v-2.26c1.81,-1.27 3,-3.36 3,-5.74C19,5.14 15.86,2 12,2z",
        )
    }

    private fun icon(
        name: String,
        path: String,
    ): ImageVector =
        ImageVector
            .Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color.Black))
            .build()
}
