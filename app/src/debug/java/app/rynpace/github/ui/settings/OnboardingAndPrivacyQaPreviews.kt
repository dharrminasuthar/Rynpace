package app.rynpace.github.ui.settings

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import app.rynpace.github.data.preferences.ThemeMode
import app.rynpace.github.ui.theme.CoreMetricTheme

@Preview(name = "Onboarding Light 360dp", widthDp = 360, heightDp = 760, showBackground = true)
@Preview(name = "Onboarding Dark 360dp", widthDp = 360, heightDp = 760, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Onboarding Light 200% Font", widthDp = 360, heightDp = 760, fontScale = 2.0f, showBackground = true)
@Composable
fun OnboardingQaPreview() {
    val isDark = isSystemInDarkTheme()
    CoreMetricTheme(darkTheme = isDark, dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            OnboardingPermissionsScreen(
                initialThemeMode = if (isDark) ThemeMode.DARK else ThemeMode.LIGHT,
                initialDynamicColor = false,
                onFinishOnboarding = {}
            )
        }
    }
}

@Preview(name = "Onboarding Step 3 Plan & Theme Light", widthDp = 411, heightDp = 915, showBackground = true)
@Composable
fun OnboardingStep3PlanAndThemeQaPreview() {
    val isDark = isSystemInDarkTheme()
    CoreMetricTheme(darkTheme = isDark, dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            OnboardingPermissionsScreen(
                initialThemeMode = if (isDark) ThemeMode.DARK else ThemeMode.LIGHT,
                initialDynamicColor = false,
                initialStartInWizardStep = 2,
                onFinishOnboarding = {}
            )
        }
    }
}

@Preview(name = "Onboarding Step 4 Perms Light", widthDp = 360, heightDp = 760, showBackground = true)
@Preview(name = "Onboarding Step 4 Perms Dark", widthDp = 360, heightDp = 760, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun OnboardingStep4PermissionsQaPreview() {
    val isDark = isSystemInDarkTheme()
    CoreMetricTheme(darkTheme = isDark, dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            OnboardingPermissionsScreen(
                initialThemeMode = if (isDark) ThemeMode.DARK else ThemeMode.LIGHT,
                initialDynamicColor = false,
                initialStartInWizardStep = 3,
                onFinishOnboarding = {}
            )
        }
    }
}

@Preview(name = "Privacy Lock Light 360dp", widthDp = 360, heightDp = 720, showBackground = true)
@Preview(name = "Privacy Lock Dark 360dp", widthDp = 360, heightDp = 720, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun PrivacyLockQaPreview() {
    CoreMetricTheme(darkTheme = isSystemInDarkTheme(), dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            PrivacyLockOverlay(
                expectedPinHash = "0000000000000000",
                onUnlocked = {}
            )
        }
    }
}
