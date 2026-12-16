package io.github.nitesh000.folio.ui

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import io.github.nitesh000.folio.FolioApp

/** What a haptic marks: a small choice, a tap that does something, or a long press. */
enum class HapticKind(
    internal val primitive: Int,
    internal val millis: Long,
) {
    TICK(VibrationEffect.Composition.PRIMITIVE_TICK, 10),
    CLICK(VibrationEffect.Composition.PRIMITIVE_CLICK, 18),
    LONG_PRESS(VibrationEffect.Composition.PRIMITIVE_CLICK, 28),
}

/**
 * Folio's taps, at the strength chosen in Settings (1 to 10). Android's own haptic feedback has no strength, so
 * this drives the vibrator directly: a composed primitive where the phone has them (Android 11+, most recent
 * phones), else a short pulse whose amplitude, or on simple motors whose length, follows the level. They're touch
 * vibrations, so Android's own "Touch feedback" switch still silences them on Android 13 and later.
 */
class Haptics internal constructor(
    private val context: Context,
) {
    private val vibrator: Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }

    /** 0 when haptics are off, else the chosen strength. */
    private fun level(): Int {
        val app =
            (context.applicationContext as? FolioApp)
                ?.graph
                ?.settings
                ?.app
                ?.value ?: return 0
        return if (app.haptics) app.hapticStrength.coerceIn(1, MAX) else 0
    }

    fun perform(
        kind: HapticKind = HapticKind.CLICK,
        strength: Int = level(),
    ) {
        if (strength <= 0) return
        val v = vibrator?.takeIf { it.hasVibrator() } ?: return
        val scale = scaleFor(strength)
        val effect =
            if (Build.VERSION.SDK_INT >= 30 && v.areAllPrimitivesSupported(kind.primitive)) {
                VibrationEffect.startComposition().addPrimitive(kind.primitive, scale).compose()
            } else if (v.hasAmplitudeControl()) {
                VibrationEffect.createOneShot(kind.millis, (scale * 255).toInt().coerceIn(1, 255))
            } else {
                // On/off motors: stronger means a little longer.
                VibrationEffect.createOneShot((kind.millis * (0.5f + scale)).toLong().coerceAtLeast(6), VibrationEffect.DEFAULT_AMPLITUDE)
            }
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
            } else {
                v.vibrate(effect)
            }
        }
    }

    companion object {
        const val MAX = 10
        const val DEFAULT = 6

        /** Level 1 is a whisper, not nothing; 10 is the motor's full strength. */
        fun scaleFor(strength: Int): Float = 0.12f + 0.88f * (strength.coerceIn(1, MAX) - 1) / (MAX - 1)
    }
}

@Composable
fun rememberHaptics(): Haptics {
    val context = LocalContext.current
    return remember(context) { Haptics(context.applicationContext) }
}
