package app.rynpace.github.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit

/**
 * Pure decision state for just-in-time feature permissions (CoreMetric Audit 06).
 */
enum class FeaturePermissionAction {
    NOT_REQUIRED_ON_OS,
    ALREADY_GRANTED,
    REQUEST_RUNTIME_PERMISSION,
    OPEN_APP_SETTINGS
}

object PermissionPromptHelper {
    private const val PREFS_NAME = "coremetric_permission_prompts"
    private const val KEY_ASKED_PREFIX = "asked_"
    private const val KEY_DENIED_PREFIX = "denied_"

    /**
     * Pure version & denial policy resolver so unit tests can verify every Android API level,
     * first-use prompt, denial, and revocation state deterministically.
     */
    fun resolveAction(
        isGranted: Boolean,
        hasAskedBefore: Boolean,
        shouldShowRationale: Boolean,
        hasBeenDeniedBefore: Boolean = false,
        sdkInt: Int = Build.VERSION.SDK_INT,
        requiredMinSdk: Int = Build.VERSION_CODES.Q
    ): FeaturePermissionAction {
        if (sdkInt < requiredMinSdk) return FeaturePermissionAction.NOT_REQUIRED_ON_OS
        if (isGranted) return FeaturePermissionAction.ALREADY_GRANTED
        // Permanent denial or revoked after being asked: send user to App Settings instead of looping prompts
        if (hasAskedBefore && !shouldShowRationale) {
            return FeaturePermissionAction.OPEN_APP_SETTINGS
        }
        // If the user explicitly denied once and rationale isn't requested again, avoid repeated popups
        if (hasBeenDeniedBefore && !shouldShowRationale) {
            return FeaturePermissionAction.OPEN_APP_SETTINGS
        }
        return FeaturePermissionAction.REQUEST_RUNTIME_PERMISSION
    }

    fun isGranted(context: Context, permission: String): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    fun wasAskedBefore(context: Context, permission: String): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean("$KEY_ASKED_PREFIX$permission", false)

    fun wasDeniedBefore(context: Context, permission: String): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean("$KEY_DENIED_PREFIX$permission", false)

    fun recordPromptResult(context: Context, permission: String, granted: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putBoolean("$KEY_ASKED_PREFIX$permission", true)
            putBoolean("$KEY_DENIED_PREFIX$permission", !granted)
        }
    }

    fun clearHistoryForTests(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            clear()
        }
    }

    fun shouldShowRationale(context: Context, permission: String): Boolean {
        val activity = context.findActivity() ?: return false
        return ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
    }

    fun resolveActionForContext(
        context: Context,
        permission: String,
        requiredMinSdk: Int = Build.VERSION_CODES.Q
    ): FeaturePermissionAction {
        return resolveAction(
            isGranted = isGranted(context, permission),
            hasAskedBefore = wasAskedBefore(context, permission),
            shouldShowRationale = shouldShowRationale(context, permission),
            hasBeenDeniedBefore = wasDeniedBefore(context, permission),
            sdkInt = Build.VERSION.SDK_INT,
            requiredMinSdk = requiredMinSdk
        )
    }

    fun openAppSettings(context: Context, openNotificationSettings: Boolean = false): Boolean {
        val intent = if (openNotificationSettings) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            )
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrElse {
            // Fallback to generic app details if notification settings action isn't resolvable
            if (openNotificationSettings) {
                runCatching {
                    val fallback = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null)
                    ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    context.startActivity(fallback)
                    true
                }.getOrDefault(false)
            } else {
                false
            }
        }
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
