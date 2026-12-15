package io.github.nitesh000.folio.codex

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.getSystemService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Keeps the phone from heating up while Codex runs. The model asks [pace] every few tokens; while the phone
 * is cool the answer is 0 and Codex runs at full speed. As it warms, Codex rests for a growing share of the
 * time (up to three times as long as it works), and when it's hot it all but stops until it cools down.
 *
 * "Warm" comes from whichever signal is worst: Android's thermal headroom forecast (Android 11+), its thermal
 * status (Android 10+), and the battery temperature, which is what you feel through the back of the phone.
 */
class ThermalPacer(
    private val context: Context,
    private val enabled: () -> Boolean,
) {
    enum class Mode { FULL, SLOWER, RESTING }

    private val _mode = MutableStateFlow(Mode.FULL)

    /** What the pacer is doing now, for the Codex card ("resting to keep the phone cool"). */
    val mode: StateFlow<Mode> = _mode.asStateFlow()

    private val power by lazy { context.getSystemService<PowerManager>() }
    private var lastCheck = 0L
    private var heat = 0f
    private var since = SystemClock.elapsedRealtime()

    /** Milliseconds to rest now. Called from the model's thread. */
    @Synchronized
    fun pace(): Long {
        val now = SystemClock.elapsedRealtime()
        if (!enabled()) {
            _mode.value = Mode.FULL
            since = now
            return 0
        }
        // The headroom API returns nothing useful if asked more than about once a second.
        if (now - lastCheck >= 2_000) {
            heat = readHeat()
            lastCheck = now
        }
        val worked = (now - since).coerceAtLeast(0)
        val rest =
            when {
                heat >= HOT -> 15_000L
                heat >= WARM -> (worked * 3f * ((heat - WARM) / (HOT - WARM))).toLong().coerceIn(200, 10_000)
                else -> 0L
            }
        _mode.value =
            when {
                heat >= HOT -> Mode.RESTING
                rest > 0 -> Mode.SLOWER
                else -> Mode.FULL
            }
        since = now + rest
        return rest
    }

    /** Back to normal when Codex stops. */
    fun idle() {
        _mode.value = Mode.FULL
    }

    /** 0 = cool, 1 = the phone is about to throttle itself. */
    private fun readHeat(): Float {
        var h = 0f
        val pm = power
        if (pm != null && Build.VERSION.SDK_INT >= 30) {
            val forecast = pm.getThermalHeadroom(10)
            if (!forecast.isNaN()) h = maxOf(h, forecast)
        }
        if (pm != null && Build.VERSION.SDK_INT >= 29) {
            h =
                maxOf(
                    h,
                    when (pm.currentThermalStatus) {
                        PowerManager.THERMAL_STATUS_NONE -> 0f
                        PowerManager.THERMAL_STATUS_LIGHT -> 0.7f
                        PowerManager.THERMAL_STATUS_MODERATE -> 0.85f
                        else -> 1f
                    },
                )
        }
        batteryCelsius()?.let { t -> h = maxOf(h, ((t - COOL_C) / (HOT_C - COOL_C)).coerceIn(0f, 1f)) }
        return h
    }

    private fun batteryCelsius(): Float? {
        val tenths =
            context
                .registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
                ?: return null
        return if (tenths == Int.MIN_VALUE || tenths <= 0) null else tenths / 10f
    }

    private companion object {
        const val WARM = 0.55f
        const val HOT = 0.9f

        // Battery temperature scale: comfortable at 34 °C, hot to the touch around 41 °C.
        const val COOL_C = 34f
        const val HOT_C = 41f
    }
}
