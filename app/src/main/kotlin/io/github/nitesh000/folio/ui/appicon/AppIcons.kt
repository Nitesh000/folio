package io.github.nitesh000.folio.ui.appicon

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import io.github.nitesh000.folio.R

/**
 * Launcher icon styles. Each is an `<activity-alias>` in the manifest; Classic keeps the component name the icon
 * always had ([CLASSIC]), the others are `io.github.nitesh000.folio.Icon<Name>`.
 */
enum class AppIcon(
    val label: String,
    @param:DrawableRes val background: Int,
    @param:DrawableRes val foreground: Int,
) {
    CLASSIC("Classic", R.drawable.ic_launcher_classic_background, R.drawable.ic_launcher_foreground),
    MIDNIGHT("Midnight", R.drawable.ic_launcher_midnight_background, R.drawable.ic_launcher_midnight_foreground),
    PAPER("Paper", R.drawable.ic_launcher_paper_background, R.drawable.ic_launcher_paper_foreground),
    GLACIER("Glacier", R.drawable.ic_launcher_glacier_background, R.drawable.ic_launcher_glacier_foreground),
    SUNSET("Sunset", R.drawable.ic_launcher_sunset_background, R.drawable.ic_launcher_sunset_foreground),
    HOLIDAY("Holiday", R.drawable.ic_launcher_holiday_background, R.drawable.ic_launcher_holiday_foreground),
    BOLD("Bold", R.drawable.ic_launcher_bold_background, R.drawable.ic_launcher_bold_foreground),
    HAIRLINE("Hairline", R.drawable.ic_launcher_hairline_background, R.drawable.ic_launcher_hairline_foreground),
    NEON("Neon", R.drawable.ic_launcher_neon_background, R.drawable.ic_launcher_neon_foreground),
    RETRO("Retro", R.drawable.ic_launcher_retro_background, R.drawable.ic_launcher_retro_foreground),
    ;

    /** The alias's class name (the Kotlin namespace, not the application id). */
    val alias: String
        get() = if (this == CLASSIC) CLASSIC_ALIAS else "io.github.nitesh000.folio.Icon" + label

    companion object {
        const val CLASSIC_ALIAS = "io.github.nitesh000.folio.ui.MainActivity"
    }
}

/** Switches the launcher icon by enabling one alias and disabling the rest. */
class AppIcons(
    private val context: Context,
) {
    private val packages get() = context.packageManager

    private fun component(icon: AppIcon) = ComponentName(context.packageName, icon.alias)

    /** The icon on the launcher now: the enabled alias, or Classic (enabled in the manifest) when none was changed. */
    fun current(): AppIcon =
        AppIcon.entries.firstOrNull { icon ->
            when (packages.getComponentEnabledSetting(component(icon))) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> icon == AppIcon.CLASSIC
                else -> false
            }
        } ?: AppIcon.CLASSIC

    /** Enables the new icon before disabling the others, so Folio is never missing from the launcher. */
    fun set(icon: AppIcon) {
        packages.setComponentEnabledSetting(component(icon), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
        AppIcon.entries.filter { it != icon }.forEach {
            packages.setComponentEnabledSetting(
                component(it),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
    }
}
