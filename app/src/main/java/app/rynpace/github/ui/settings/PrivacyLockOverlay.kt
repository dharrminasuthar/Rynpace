package app.rynpace.github.ui.settings

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import android.os.SystemClock
import app.rynpace.github.data.platform.PrivacyLockThrottleState
import app.rynpace.github.data.platform.PrivacyLockThrottleStore
import app.rynpace.github.data.preferences.PinHashHelper
import kotlinx.coroutines.delay

@Composable
fun PrivacyLockOverlay(
    expectedPinHash: String,
    onUnlocked: () -> Unit,
    onResetPinWithDeviceAuth: (String) -> Unit = {},
    clockMs: () -> Long = { SystemClock.elapsedRealtime() }
) {
    val context = LocalContext.current
    val initialThrottle = remember(context) {
        PrivacyLockThrottleStore.load(context, PrivacyLockThrottleStore.SCOPE_APP_LOCK, clockMs())
    }
    var enteredPin by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var failureAnnouncement by remember { mutableStateOf<String?>(null) }
    var failedAttempts by rememberSaveable { androidx.compose.runtime.mutableIntStateOf(initialThrottle.failedAttempts) }
    var lockedUntilEpochMs by rememberSaveable { mutableLongStateOf(initialThrottle.lockedUntilEpochMs) }
    var nowEpochMs by remember { mutableLongStateOf(clockMs()) }
    var pendingRecoveryReset by remember { mutableStateOf(false) }
    var showRecoveryPinDialog by remember { mutableStateOf(false) }
    val keypadStartFocusRequester = remember { FocusRequester() }

    val throttleState = PrivacyLockThrottleState(
        failedAttempts = failedAttempts,
        lockedUntilEpochMs = lockedUntilEpochMs
    )
    val isLockedOut = throttleState.isLockedOut(nowEpochMs)

    LaunchedEffect(lockedUntilEpochMs) {
        while (clockMs() < lockedUntilEpochMs) {
            nowEpochMs = clockMs()
            delay(500L)
        }
        nowEpochMs = clockMs()
        if (lockedUntilEpochMs > 0L && nowEpochMs >= lockedUntilEpochMs) {
            errorMessage = null
            failureAnnouncement = "PIN entry unlocked. You may try again."
        }
    }

    LaunchedEffect(failedAttempts) {
        if (failedAttempts > 0 && !throttleState.isLockedOut(clockMs())) {
            runCatching { keypadStartFocusRequester.requestFocus() }
        }
    }

    val keyguardManager = remember(context) {
        context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
    }
    val hasDeviceCredential = remember(keyguardManager) {
        keyguardManager?.isDeviceSecure == true
    }

    val deviceAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            failedAttempts = 0
            lockedUntilEpochMs = 0L
            PrivacyLockThrottleStore.clear(context, PrivacyLockThrottleStore.SCOPE_APP_LOCK)
            errorMessage = null
            if (pendingRecoveryReset) {
                pendingRecoveryReset = false
                showRecoveryPinDialog = true
            } else {
                onUnlocked()
            }
        } else {
            pendingRecoveryReset = false
        }
    }

    fun appendDigit(digit: String) {
        val currentNow = clockMs()
        nowEpochMs = currentNow
        val currentThrottle = PrivacyLockThrottleState(failedAttempts, lockedUntilEpochMs)
        if (currentThrottle.isLockedOut(currentNow)) {
            errorMessage = currentThrottle.buildFeedbackMessage(currentNow)
            return
        }
        if (enteredPin.length >= 4) return
        val next = enteredPin + digit
        enteredPin = next
        errorMessage = null
        failureAnnouncement = null
        if (next.length == 4) {
            if (PinHashHelper.verifyPin(next, expectedPinHash)) {
                failedAttempts = 0
                lockedUntilEpochMs = 0L
                PrivacyLockThrottleStore.clear(context, PrivacyLockThrottleStore.SCOPE_APP_LOCK)
                errorMessage = null
                failureAnnouncement = null
                onUnlocked()
            } else {
                val updated = currentThrottle.recordFailure(currentNow)
                failedAttempts = updated.failedAttempts
                lockedUntilEpochMs = updated.lockedUntilEpochMs
                PrivacyLockThrottleStore.save(
                    context = context,
                    scope = PrivacyLockThrottleStore.SCOPE_APP_LOCK,
                    state = updated,
                    nowElapsedMs = currentNow
                )
                val feedback = updated.buildFeedbackMessage(currentNow)
                errorMessage = feedback
                failureAnnouncement = "$feedback PIN cleared."
                enteredPin = ""
            }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .testTag("privacy_lock_overlay"),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
        ) {
            Spacer(Modifier.height(4.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.widthIn(max = 360.dp)
            ) {
                app.rynpace.github.ui.components.RynpaceMark(Modifier.size(76.dp))
                Text(
                    text = "Rynpace Locked",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Enter your 4-digit privacy PIN to view your body photos, measurements, and logs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                // Single masked PIN progress indicator; individual dots are purely decorative
                // and entered digits are never exposed to accessibility services.
                val enteredCount = enteredPin.length
                val maskedPinProgress = "$enteredCount of 4 digits entered"
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .padding(vertical = 10.dp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = "PIN progress: $maskedPinProgress"
                            stateDescription = maskedPinProgress
                            liveRegion = LiveRegionMode.Polite
                        }
                        .testTag("privacy_pin_progress")
                ) {
                    repeat(4) { index ->
                        val filled = index < enteredCount
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .clearAndSetSemantics {}
                                .background(
                                    if (filled) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .border(
                                    width = 1.5.dp,
                                    color = if (filled) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline,
                                    shape = CircleShape
                                )
                        )
                    }
                }

                // Discrete once-per-failure live announcement (never repeats on 500ms countdown ticks)
                failureAnnouncement?.let { announcement ->
                    Box(
                        modifier = Modifier
                            .size(1.dp)
                            .semantics {
                                liveRegion = LiveRegionMode.Assertive
                                contentDescription = announcement
                            }
                            .testTag("privacy_lock_error_announcement")
                    )
                }

                val displayedFeedback = if (isLockedOut) {
                    throttleState.buildFeedbackMessage(nowEpochMs)
                } else {
                    errorMessage
                }
                displayedFeedback?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("privacy_lock_feedback_text")
                    )
                }
            }

            // 3x4 Keypad
            Column(
                modifier = Modifier.widthIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9")
                )
                rows.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        row.forEach { digit ->
                            FilledTonalButton(
                                onClick = { appendDigit(digit) },
                                enabled = !isLockedOut,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 56.dp)
                                    .then(
                                        if (digit == "1") Modifier.focusRequester(keypadStartFocusRequester)
                                        else Modifier
                                    )
                                    .testTag("pin_key_$digit"),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Text(
                                    text = digit,
                                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            enteredPin = ""
                            if (!isLockedOut) {
                                errorMessage = null
                                failureAnnouncement = null
                            }
                        },
                        enabled = !isLockedOut,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp)
                            .semantics { contentDescription = "Clear entered PIN" }
                            .testTag("pin_key_clear"),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text("Clear")
                    }
                    FilledTonalButton(
                        onClick = { appendDigit("0") },
                        enabled = !isLockedOut,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp)
                            .testTag("pin_key_0"),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text(
                            text = "0",
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            if (enteredPin.isNotEmpty()) {
                                enteredPin = enteredPin.dropLast(1)
                            }
                        },
                        enabled = !isLockedOut,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp)
                            .testTag("pin_key_backspace"),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Backspace,
                            contentDescription = "Delete last digit"
                        )
                    }
                }

                if (hasDeviceCredential) {
                    OutlinedButton(
                        onClick = {
                            pendingRecoveryReset = false
                            @Suppress("DEPRECATION")
                            val intent = keyguardManager?.createConfirmDeviceCredentialIntent(
                                "Unlock Rynpace",
                                "Confirm your device lock or biometric to unlock"
                            )
                            if (intent != null) {
                                deviceAuthLauncher.launch(intent)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("unlock_device_credential_btn"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Unlock with Device Lock / Biometric", textAlign = TextAlign.Center)
                    }

                    TextButton(
                        onClick = {
                            pendingRecoveryReset = true
                            @Suppress("DEPRECATION")
                            val intent = keyguardManager?.createConfirmDeviceCredentialIntent(
                                "Reset Rynpace PIN",
                                "Verify your device lock to replace your 4-digit privacy PIN without erasing data"
                            )
                            if (intent != null) {
                                deviceAuthLauncher.launch(intent)
                            } else {
                                pendingRecoveryReset = false
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("recover_pin_device_credential_btn")
                    ) {
                        Text("Forgot or Reset PIN with Device Lock", textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }

    if (showRecoveryPinDialog) {
        SetPrivacyPinDialog(
            hasExistingPin = true,
            onDismiss = { showRecoveryPinDialog = false },
            onPinConfirmed = { newPin ->
                showRecoveryPinDialog = false
                onResetPinWithDeviceAuth(newPin)
            }
        )
    }
}

@Composable
fun SetPrivacyPinDialog(
    hasExistingPin: Boolean,
    onDismiss: () -> Unit,
    onPinConfirmed: (String) -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }

    val pinValid = pin.length == 4 && pin.all { it.isDigit() }
    val pinsMatch = pinValid && pin == confirmPin

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (hasExistingPin) "Change Privacy PIN" else "Set 4-Digit Privacy PIN") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Your PIN is stored locally on this device as a SHA-256 hash and locks access to progress photos and fitness logs on app launch.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = pin,
                    onValueChange = { next -> pin = next.filter { it.isDigit() }.take(4) },
                    label = { Text("4-Digit PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("set_pin_input"),
                    shape = RoundedCornerShape(12.dp)
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { next -> confirmPin = next.filter { it.isDigit() }.take(4) },
                    label = { Text("Confirm 4-Digit PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    isError = confirmPin.length == 4 && !pinsMatch,
                    supportingText = {
                        if (confirmPin.length == 4 && !pinsMatch) {
                            Text("PINs do not match")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("confirm_pin_input"),
                    shape = RoundedCornerShape(12.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onPinConfirmed(pin) },
                enabled = pinsMatch,
                modifier = Modifier.testTag("save_privacy_pin_button")
            ) {
                Text("Save PIN")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
