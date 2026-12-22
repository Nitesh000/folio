package io.github.nitesh000.folio

import android.content.Intent
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.UiDevice
import io.github.nitesh000.folio.ui.FolioActivity
import io.github.nitesh000.folio.ui.appicon.AppIcon
import io.github.nitesh000.folio.ui.appicon.AppIcons
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * What switching the launcher icon does to an open Folio, over the next 45 seconds: whether its screen stays,
 * when it goes, and what the system logs. Run on its own (device-checks.yml, tests input).
 */
@RunWith(AndroidJUnit4::class)
class IconSwitchCheck {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(inst)
    private val context = inst.targetContext
    private val out = File(context.getExternalFilesDir(null), "checks").apply { mkdirs() }
    private val report = StringBuilder()

    private fun line(s: String) {
        report.append(s).append('\n')
        File(out, "report.txt").writeText(report.toString())
    }

    private fun resumed(): String? {
        var name: String? = null
        inst.runOnMainSync {
            name =
                ActivityLifecycleMonitorRegistry
                    .getInstance()
                    .getActivitiesInStage(Stage.RESUMED)
                    .firstOrNull()
                    ?.javaClass
                    ?.simpleName
        }
        return name
    }

    private fun watch(label: String) {
        val start = SystemClock.elapsedRealtime()
        var last: String? = "start"
        while (SystemClock.elapsedRealtime() - start < 45_000) {
            val now = resumed()
            if (now != last) {
                line("  $label +${(SystemClock.elapsedRealtime() - start) / 1000.0}s: resumed=$now")
                last = now
            }
            Thread.sleep(250)
        }
        line("  $label after 45s: resumed=$last")
    }

    private fun logs(tag: String) {
        val text =
            inst.uiAutomation
                .executeShellCommand("logcat -d -b main,system,events")
                .let {
                    android.os.ParcelFileDescriptor
                        .AutoCloseInputStream(it)
                        .bufferedReader()
                        .readText()
                }
        val lines =
            text.lines().filter {
                (context.packageName in it || "Folio" in it) &&
                    listOf("isabled", "emov", "inish", "ill", "hanged", "task", "Task", "force", "stop").any { k -> k in it }
            }
        File(out, "logcat-$tag.txt").writeText(lines.joinToString("\n"))
        line("  logcat ($tag): ${lines.size} lines")
        lines.takeLast(25).forEach { line("    $it") }
        inst.uiAutomation.executeShellCommand("logcat -c").close()
    }

    private fun launchDirect() {
        context.startActivity(
            Intent(context, FolioActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        )
        Thread.sleep(3_000)
    }

    private fun launchFromLauncher() {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)!!
        line("  launcher intent: ${intent.component?.className}")
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        Thread.sleep(3_000)
    }

    @Test
    fun iconSwitch() {
        val icons = AppIcons(context)
        inst.uiAutomation.executeShellCommand("logcat -c").close()
        line("A. opened directly (not through the launcher entry)")
        launchDirect()
        line("  resumed=${resumed()}")
        icons.set(AppIcon.MIDNIGHT)
        watch("to Midnight")
        logs("a1")
        launchDirect()
        icons.set(AppIcon.CLASSIC)
        watch("back to Classic")
        logs("a2")

        line("B. opened from the launcher entry, as people do")
        launchFromLauncher()
        icons.set(AppIcon.MIDNIGHT)
        watch("to Midnight")
        logs("b1")
        launchFromLauncher()
        icons.set(AppIcon.CLASSIC)
        watch("back to Classic")
        logs("b2")

        line("C. the change made while Folio is in the background (Home pressed first)")
        launchFromLauncher()
        device.pressHome()
        Thread.sleep(1_500)
        icons.set(AppIcon.MIDNIGHT)
        Thread.sleep(2_000)
        launchFromLauncher()
        watch("back in after 2s")
        logs("c1")
        device.pressHome()
        Thread.sleep(1_500)
        icons.set(AppIcon.CLASSIC)
        Thread.sleep(15_000)
        launchFromLauncher()
        watch("back in after 15s")
        logs("c2")
        line("done")
    }
}
