package app.rynpace.github

import android.content.Context
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.HydrationLogEntity
import app.rynpace.github.data.local.NutritionProfileEntity
import app.rynpace.github.data.platform.BackupRestoreManager
import app.rynpace.github.data.platform.HealthConnectAvailability
import app.rynpace.github.data.platform.HealthConnectManager
import app.rynpace.github.data.platform.NotificationHelper
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.UserPreferencesRepository
import app.rynpace.github.ui.settings.SettingsScreen
import app.rynpace.github.ui.theme.CoreMetricTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Run on disposable Android 10 and newer devices. Never export or replace the app database. */
@RunWith(AndroidJUnit4::class)
class PlatformCompatibilityTest {
    @get:Rule val compose = createComposeRule()

    @Test fun issue94_settingsBackupNavigation(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = HealthConnectManager(context)
        val availability = manager.checkAvailability()
        assertEquals(Build.VERSION_CODES.Q, context.applicationInfo.minSdkVersion)
        assertTrue(manager.requiredPermissions.isNotEmpty())
        if (availability != HealthConnectAvailability.AVAILABLE) {
            assertTrue(manager.getGrantedPermissions().isEmpty())
        }
        val prefs = UserPreferencesRepository(context)
        val helper = NotificationHelper(context)
        compose.setContent {
            CoreMetricTheme(darkTheme = false, dynamicColor = false) {
                SettingsScreen(
                    prefs = UserPreferences(),
                    prefsRepo = prefs,
                    notificationHelper = helper,
                    nutritionProfile = NutritionProfileEntity(),
                    stepGoal = 10_000,
                    onSaveNutritionTargets = { _, _, _, _, _ -> },
                    onSaveStepGoal = {},
                    healthConnectAvailability = availability,
                    onExportBackupJson = { error("No real exports") },
                    onRestoreBackupJson = { _, _ -> error("No real restores") },
                    onBack = {}
                )
            }
        }
        // Privacy is in the fixed app bar. Only the dialog body scrolls.
        compose.onNodeWithTag("privacy_open").assertIsDisplayed().performClick()
        compose.onNodeWithTag("privacy_backup_restore").performScrollTo().performClick()
        compose.onNodeWithTag("settings_section_backup_restore").assertIsDisplayed()
    }
}

/** Keep storage and provider checks independent of ActivityScenario startup. */
@RunWith(AndroidJUnit4::class)
class OfflineTrackingDeviceTest {
    @Test fun issue213_launcherAndExportBelongToInstalledPackage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pkg = context.packageName
        assertEquals(BuildConfig.APPLICATION_ID, pkg)
        val label = if (pkg.endsWith(".beta")) "Rynpace Beta" else "Rynpace"
        assertEquals(label, context.packageManager.getApplicationLabel(context.applicationInfo).toString())
        val launch = context.packageManager.getLaunchIntentForPackage(pkg)
        assertEquals(pkg, launch?.component?.packageName)
        assertEquals(app.rynpace.github.MainActivity::class.java.name, launch?.component?.className)
        val folder = java.io.File(context.cacheDir, "exports").apply { mkdirs() }
        val file = java.io.File.createTempFile("sample", ".csv", folder)
        try {
            file.writeText("amountMl\n250")
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "$pkg.fileprovider", file)
            assertEquals("$pkg.fileprovider", uri.authority)
            assertEquals("amountMl\n250", context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() })
        } finally {
            file.delete()
        }
    }

    @Test fun issue94_offlineTrackingAndEncryptedRestore(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = HealthConnectManager(context)
        assertTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        assertEquals(Build.VERSION_CODES.Q, context.applicationInfo.minSdkVersion)
        if (manager.checkAvailability() != HealthConnectAvailability.AVAILABLE) {
            assertTrue(manager.readTodaySnapshot().isFailure)
        }
        val db = Room.inMemoryDatabaseBuilder(context, CoreMetricDatabase::class.java).build()
        try {
            val dao = db.nutritionDao()
            val day = "2026-04-01"
            dao.insertHydration(HydrationLogEntity(dateKey = day, amountMl = 250, timeLabel = "10:00"))
            val saved = dao.observeHydrationByDate(day).first().single()
            val password = "Synthetic-device-check"
            val backup = BackupRestoreManager.exportFullBackupJson(db)
            val encrypted = BackupRestoreManager.encryptBackupJson(backup, password)
            assertTrue(BackupRestoreManager.isEncryptedBackupJson(encrypted))
            val decrypted = BackupRestoreManager.decryptBackupJson(encrypted, password)
            assertEquals(backup, decrypted)
            dao.deleteHydrationById(saved.id)
            assertTrue(dao.observeHydrationByDate(day).first().isEmpty())
            BackupRestoreManager.restoreFullBackupJson(db, decrypted)
            assertEquals(250, dao.observeHydrationByDate(day).first().single().amountMl)
        } finally {
            db.close()
        }
    }
}
