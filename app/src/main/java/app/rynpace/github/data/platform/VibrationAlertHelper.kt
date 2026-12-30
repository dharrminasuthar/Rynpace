package app.rynpace.github.data.platform

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Provides distinct, tactile Android vibration alerts for the gym rest timer,
 * 3-2-1 countdown warnings, and stopwatch lap/interval milestones.
 */
class VibrationAlertHelper(private val context: Context) {

    @Suppress("DEPRECATION")
    private fun getVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            manager?.defaultVibrator
        } else {
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    /**
     * Strong triple-pulse pattern when the rest timer finishes so the user
     * feels it even if the phone is in a pocket or on the gym floor.
     */
    fun vibrateRestComplete() {
        val vibrator = getVibrator() ?: return
        if (!vibrator.hasVibrator()) return
        runCatching {
            val timings = longArrayOf(0L, 220L, 120L, 220L, 120L, 380L)
            val amplitudes = intArrayOf(0, 220, 0, 235, 0, 255)
            vibrator.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
        }
    }

    /**
     * Double-pulse pattern for stopwatch interval milestones (e.g., every 30s/60s during planks or EMOM).
     */
    fun vibrateIntervalMilestone() {
        val vibrator = getVibrator() ?: return
        if (!vibrator.hasVibrator()) return
        runCatching {
            val timings = longArrayOf(0L, 160L, 100L, 180L)
            val amplitudes = intArrayOf(0, 200, 0, 225)
            vibrator.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
        }
    }

    /**
     * Subtle warning pulse at 3, 2, 1 seconds left in a rest timer.
     */
    fun vibrateCountdownTick() {
        vibrateSingle(durationMs = 55L, amplitude = 140)
    }

    /**
     * Crisp tactile tap when starting, pausing, or lapping the stopwatch/timer.
     */
    fun vibrateTactileTap() {
        vibrateSingle(durationMs = 30L, amplitude = 110)
    }

    private fun vibrateSingle(durationMs: Long, amplitude: Int) {
        val vibrator = getVibrator() ?: return
        if (!vibrator.hasVibrator()) return
        runCatching {
            vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
        }
    }
}
