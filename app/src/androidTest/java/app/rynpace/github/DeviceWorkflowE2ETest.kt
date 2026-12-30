package app.rynpace.github

import android.content.Context
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.rynpace.github.data.ai.AndroidKeystoreSecretCipher
import app.rynpace.github.data.platform.HealthConnectManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real-device / emulator instrumentation E2E tests:
 * - Exercises production AndroidKeystoreSecretCipher AES-GCM encrypt/decrypt round-trip
 * - Verifies minimum-scope Health Connect read vs lazy write permission split on device
 * - Launches MainActivity end-to-end via ActivityScenario to confirm crash-free cold start
 */
@RunWith(AndroidJUnit4::class)
class DeviceWorkflowE2ETest {

    @Test
    fun androidKeystoreSecretCipherRoundTripsRealHardwareKey() {
        val cipher = AndroidKeystoreSecretCipher(
            keyAlias = "rynpace_androidtest_roundtrip_key_v1"
        )
        val secret = "sk-test-rynpace-device-secret-987654321"
        val encrypted = cipher.encrypt(secret).getOrThrow()
        assertNotEquals("Ciphertext must not match plaintext", secret, encrypted)
        assertEquals(secret, cipher.decrypt(encrypted).getOrThrow())
    }

    @Test
    fun healthConnectManagerSplitsReadAndLazyWritePermissions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = HealthConnectManager(context)
        assertEquals(5, manager.readPermissions.size)
        assertEquals(2, manager.writePermissions.size)
        assertTrue(
            "Read and write permission sets must be disjoint",
            manager.readPermissions.intersect(manager.writePermissions).isEmpty()
        )
        assertEquals(manager.requiredPermissions, manager.readPermissions + manager.writePermissions)
        assertEquals(manager.readPermissions, manager.permissionsForConnect(includeWrite = false))
        assertEquals(manager.requiredPermissions, manager.permissionsForConnect(includeWrite = true))
    }

    @Test
    fun mainActivityColdStartsCleanlyWithoutCrash() {
        ActivityScenario.launch(app.rynpace.github.MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertTrue("MainActivity should not be finishing on cold start", !activity.isFinishing)
            }
        }
    }
}
