package app.rynpace.github

import androidx.activity.result.contract.ActivityResultContracts
import app.rynpace.github.data.platform.SafeHealthConnectPermissionContract
import app.rynpace.github.data.preferences.FocusModePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformUiQualityRegressionTest {

    @Test
    fun healthConnectContract_recognizesAndroid14InProcessPermissionRequestAction() {
        assertTrue(
            "Android 14+ HealthPermissionsRequestModuleContract uses RequestMultiplePermissions.ACTION_REQUEST_PERMISSIONS in-process",
            SafeHealthConnectPermissionContract.isInProcessPermissionRequestAction(
                ActivityResultContracts.RequestMultiplePermissions.ACTION_REQUEST_PERMISSIONS
            )
        )
        assertFalse(
            SafeHealthConnectPermissionContract.isInProcessPermissionRequestAction(
                "androidx.health.ACTION_REQUEST_PERMISSIONS"
            )
        )
        assertFalse(SafeHealthConnectPermissionContract.isInProcessPermissionRequestAction(null))
    }

    @Test
    fun dockQuickLogInsertIndex_centersQuickLogAcross4And5Tabs() {
        assertEquals(2, computeDockQuickLogInsertIndex(4))
        assertEquals(2, computeDockQuickLogInsertIndex(5))
    }

    @Test
    fun focusPresets_containZero3dMarketingCopy() {
        FocusModePreset.entries.forEach { preset ->
            assertFalse(
                "FocusModePreset ${preset.name} subtitle must not contain '3D': ${preset.subtitle}",
                preset.subtitle.contains("3D", ignoreCase = true)
            )
        }
    }
}
