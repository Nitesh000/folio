package io.github.nitesh000.folio

import android.content.Intent
import android.graphics.Point
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import io.github.nitesh000.folio.ui.FolioActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Back swipes between pages, for a screen recording: the page should follow the finger, and on
 * release finish the same motion without stopping.
 */
@RunWith(AndroidJUnit4::class)
class BackGesture {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(inst)
    private val context = inst.targetContext

    @Test
    fun swipeBack() {
        context.startActivity(
            Intent(context, FolioActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        )
        // The Settings tab in the bottom bar.
        device.wait(Until.findObject(By.text("Settings")), 15_000).click()
        device.wait(Until.findObject(By.text("Appearance")), 5_000).click()
        device.wait(Until.hasObject(By.text("Pure black in dark mode")), 5_000)
        Thread.sleep(1_000)

        swipeFromEdge(hold = true)
        assertTrue("back to Settings", device.wait(Until.hasObject(By.text("Codex & AI model")), 3_000))
        Thread.sleep(1_000)

        // The Library settings page (its row's subtitle; "Library" alone is also the tab).
        device.findObject(By.text("Library folder, keeping your data")).click()
        Thread.sleep(1_000)
        swipeFromEdge(hold = false)
        assertTrue("back to Settings", device.wait(Until.hasObject(By.text("Codex & AI model")), 3_000))
        Thread.sleep(1_000)

        swipeFromEdge(hold = true)
        // Back from a tab other than Library goes home to the Library.
        assertTrue("back to the library", device.wait(Until.hasObject(By.text("Folio")), 3_000))
        Thread.sleep(1_000)
    }

    /** A finger from the left edge to a third of the way across, optionally resting there before letting go. */
    private fun swipeFromEdge(hold: Boolean) {
        val y = device.displayHeight / 2
        val x = device.displayWidth / 3
        val points = mutableListOf(Point(1, y), Point(x / 2, y), Point(x, y))
        if (hold) repeat(3) { points += Point(x, y) }
        device.swipe(points.toTypedArray(), 20)
    }
}
