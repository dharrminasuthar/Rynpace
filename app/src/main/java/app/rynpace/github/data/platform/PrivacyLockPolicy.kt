package app.rynpace.github.data.platform

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import android.view.Window
import android.view.WindowManager
import androidx.core.content.edit
import kotlin.math.ceil

/**
 * Centralized privacy lock throttling and window-protection policy (#168, #259).
 *
 * - Enforces stepped retry cooldowns after repeated failed PIN attempts while keeping
 *   device-credential unlock/recovery accessible.
 * - Persists throttle state across dialog dismissals, process restarts, and wall-clock changes
 *   via [PrivacyLockThrottleStore] backed by monotonic elapsed time.
 * - Controls `WindowManager.LayoutParams.FLAG_SECURE` to protect recent-app previews and
 *   screenshots whenever privacy lock is active or protected screens (e.g., progress photos,
 *   AI Vault settings, lock overlay) are displayed, without interfering with TalkBack.
 */
data class PrivacyLockThrottleState(
    val failedAttempts: Int = 0,
    val lockedUntilEpochMs: Long = 0L
) {
    fun isLockedOut(nowEpochMs: Long): Boolean = nowEpochMs < lockedUntilEpochMs

    fun remainingCooldownMs(nowEpochMs: Long): Long =
        (lockedUntilEpochMs - nowEpochMs).coerceAtLeast(0L)

    fun remainingCooldownSeconds(nowEpochMs: Long): Int {
        val rem = remainingCooldownMs(nowEpochMs)
        return if (rem <= 0L) 0 else ceil(rem / 1000.0).toInt().coerceAtLeast(1)
    }

    fun recordFailure(nowEpochMs: Long): PrivacyLockThrottleState {
        val nextFailures = failedAttempts + 1
        val cooldownMs = computeCooldownMs(nextFailures)
        return PrivacyLockThrottleState(
            failedAttempts = nextFailures,
            lockedUntilEpochMs = if (cooldownMs > 0L) nowEpochMs + cooldownMs else 0L
        )
    }

    fun reset(): PrivacyLockThrottleState = PrivacyLockThrottleState()

    fun buildFeedbackMessage(nowEpochMs: Long): String {
        val sec = remainingCooldownSeconds(nowEpochMs)
        return if (sec > 0) {
            "Too many incorrect PIN attempts. Wait ${sec}s before retrying, or unlock with your device screen lock."
        } else {
            val attemptsBeforeCooldown = (COOLDOWN_TRIGGER_ATTEMPTS - failedAttempts).coerceAtLeast(1)
            "Incorrect PIN. $attemptsBeforeCooldown attempt(s) remaining before a temporary pause."
        }
    }

    companion object {
        const val COOLDOWN_TRIGGER_ATTEMPTS = 3
        const val MAX_COOLDOWN_MS = 60_000L

        fun computeCooldownMs(failedAttempts: Int): Long = when {
            failedAttempts < COOLDOWN_TRIGGER_ATTEMPTS -> 0L
            failedAttempts == 3 -> 10_000L
            failedAttempts == 4 -> 15_000L
            failedAttempts == 5 -> 30_000L
            else -> MAX_COOLDOWN_MS
        }
    }
}

/**
 * Persists PIN failure counters and monotonic lockout deadlines across dialog dismissals,
 * process restarts, and wall-clock manipulation (#259).
 */
object PrivacyLockThrottleStore {
    private const val PREFS_NAME = "rynpace_privacy_throttle"
    const val SCOPE_APP_LOCK = "app_lock"
    const val SCOPE_PHOTO_VAULT = "photo_vault"

    fun load(
        context: Context,
        scope: String,
        nowElapsedMs: Long = SystemClock.elapsedRealtime()
    ): PrivacyLockThrottleState {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val attempts = prefs.getInt("${scope}_failed_attempts", 0).coerceAtLeast(0)
        val storedLockedUntil = prefs.getLong("${scope}_locked_until_ms", 0L).coerceAtLeast(0L)
        val lastRecordedNow = prefs.getLong("${scope}_last_now_ms", 0L).coerceAtLeast(0L)
        if (attempts == 0 && storedLockedUntil == 0L) {
            return PrivacyLockThrottleState()
        }
        val maxReasonableCooldown = PrivacyLockThrottleState.computeCooldownMs(attempts)
            .coerceAtMost(PrivacyLockThrottleState.MAX_COOLDOWN_MS)
        val effectiveLockedUntil = when {
            storedLockedUntil <= 0L -> 0L
            // Device rebooted (monotonic clock reset) or stored deadline is beyond max cooldown:
            // preserve attempt counter and enforce remaining bounded cooldown instead of locking forever.
            nowElapsedMs < lastRecordedNow -> {
                val remainingBeforeReboot = (storedLockedUntil - lastRecordedNow)
                    .coerceIn(0L, maxReasonableCooldown)
                if (remainingBeforeReboot > 0L) nowElapsedMs + remainingBeforeReboot else 0L
            }
            storedLockedUntil - nowElapsedMs > maxReasonableCooldown && maxReasonableCooldown > 0L -> {
                nowElapsedMs + maxReasonableCooldown
            }
            else -> storedLockedUntil
        }
        return PrivacyLockThrottleState(
            failedAttempts = attempts,
            lockedUntilEpochMs = effectiveLockedUntil
        )
    }

    // Synchronous commit ensures PIN lockout survives immediate app force-stop.
    @SuppressLint("ApplySharedPref")
    fun save(
        context: Context,
        scope: String,
        state: PrivacyLockThrottleState,
        nowElapsedMs: Long = SystemClock.elapsedRealtime()
    ) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit(commit = true) {
            putInt("${scope}_failed_attempts", state.failedAttempts.coerceAtLeast(0))
            putLong("${scope}_locked_until_ms", state.lockedUntilEpochMs.coerceAtLeast(0L))
            putLong("${scope}_last_now_ms", nowElapsedMs.coerceAtLeast(0L))
        }
    }

    @SuppressLint("ApplySharedPref")
    fun clear(context: Context, scope: String) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit(commit = true) {
            remove("${scope}_failed_attempts")
            remove("${scope}_locked_until_ms")
            remove("${scope}_last_now_ms")
        }
    }
}

object PrivacyScreenProtectionPolicy {
    fun shouldApplySecureWindowFlag(
        privacyLockEnabled: Boolean,
        hasPrivacyPin: Boolean,
        isAppLocked: Boolean,
        isViewingProtectedScreen: Boolean
    ): Boolean {
        val hasActivePrivacyLock = privacyLockEnabled && hasPrivacyPin
        return hasActivePrivacyLock || isAppLocked || isViewingProtectedScreen
    }

    fun applyWindowProtection(window: Window?, protect: Boolean) {
        if (window == null) return
        if (protect) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
