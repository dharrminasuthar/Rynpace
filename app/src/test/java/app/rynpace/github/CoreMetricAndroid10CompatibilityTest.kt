package app.rynpace.github

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.ExifInterface
import android.os.Build
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.ai.MealPhotoPreparer
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.FoodLogEntity
import app.rynpace.github.data.platform.BackupRestoreManager
import app.rynpace.github.data.platform.HealthConnectAvailability
import app.rynpace.github.data.platform.HealthConnectManager
import app.rynpace.github.data.platform.NotificationHelper
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** Exercise startup and core subsystems on the minimum supported Android release. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], qualifiers = "w411dp-h915dp-xxhdpi")
class CoreMetricAndroid10CompatibilityTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var appContext: Context

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        resetLocalState()
    }

    @After
    fun tearDown() {
        resetLocalState()
    }

    private fun resetLocalState() {
        runBlocking(Dispatchers.IO) {
            val prefsRepo = UserPreferencesRepository(appContext)
            prefsRepo.setPrivacyLock(enabled = false, pinPlaintext = null)
            prefsRepo.restoreFromBackupJson(
                JSONObject().apply {
                    put("hasCompletedOnboarding", false)
                }
            )
            CoreMetricDatabase.getInstance(appContext).clearAllTables()
        }
    }

    @Test
    fun android10_freshAndReturningLaunch_rendersWithoutCrashing() {
        assertEquals(Build.VERSION_CODES.Q, Build.VERSION.SDK_INT)
        assertEquals(Build.VERSION_CODES.Q, appContext.applicationInfo.minSdkVersion)

        // 1. Fresh install launch renders onboarding cleanly on Android 10
        ActivityScenario.launch(app.rynpace.github.MainActivity::class.java).use {
            composeRule.waitUntil(timeoutMillis = 8_000) {
                composeRule.onAllNodesWithTag("first_WORKOUT")
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("first_WORKOUT").assertIsDisplayed()
        }

        // 2. Returning user launch renders Today navigation and persisted diary without crashing
        runBlocking(Dispatchers.IO) {
            UserPreferencesRepository(appContext).completeOnboarding(useImperial = false)
            CoreMetricDatabase.getInstance(appContext).nutritionDao().insertFoodLog(
                FoodLogEntity(
                    dateKey = CoreMetricDomain.todayDateKey(),
                    mealSlot = "LUNCH",
                    name = "Android 10 Compat Bowl",
                    brand = "CoreMetric",
                    servingGrams = 150.0,
                    calories = 480.0,
                    proteinG = 36.0,
                    carbsG = 52.0,
                    fatG = 14.0
                )
            )
        }

        ActivityScenario.launch(app.rynpace.github.MainActivity::class.java).use {
            composeRule.waitUntil(timeoutMillis = 8_000) {
                composeRule.onAllNodesWithTag("nav_today")
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("nav_today").assertIsDisplayed()
            composeRule.onNodeWithTag("nav_fuel").assertIsDisplayed()
        }
    }

    @Test
    fun android10_dateTimeBackupCryptoHealthConnectAndMedia_operateSafely(): Unit = runBlocking {
        // 1. Date math uses platform java.time
        val today = CoreMetricDomain.todayDateKey()
        val yesterday = CoreMetricDomain.shiftDateKey(today, -1)
        assertTrue(today.matches(Regex("\\d{4}-\\d{2}-\\d{2}")))
        assertTrue(CoreMetricDomain.formatDisplayDate(today).isNotBlank())
        assertTrue(CoreMetricDomain.shortDateLabel(yesterday).isNotBlank())
        assertTrue(CoreMetricDomain.currentTimeLabel().matches(Regex("\\d{2}:\\d{2}")))
        assertEquals(
            1L,
            (CoreMetricDomain.dateKeyToEpochDay(today) ?: 0L) -
                (CoreMetricDomain.dateKeyToEpochDay(yesterday) ?: 0L)
        )

        // 2. Encrypted backup round trip on the platform provider
        val passphrase = "Synthetic-Backup-Password#29"
        val payload = """{"schemaVersion":6,"date":"$today"}"""
        val encrypted = BackupRestoreManager.encryptBackupJson(payload, passphrase)
        assertTrue(BackupRestoreManager.isEncryptedBackupJson(encrypted))
        assertEquals(payload, BackupRestoreManager.decryptBackupJson(encrypted, passphrase))

        // 3. Android 10 can lack a Health Connect provider.
        val healthConnect = HealthConnectManager(appContext, availabilityOverride = HealthConnectAvailability.UNAVAILABLE)
        assertTrue(healthConnect.requiredPermissions.isNotEmpty())
        assertTrue(healthConnect.getGrantedPermissions().isEmpty())
        assertTrue(healthConnect.readTodaySnapshot().isFailure)

        // 4. Notification channels and scheduling
        val notifications = NotificationHelper(appContext)
        notifications.createChannels()
        assertTrue(notifications.hasNotificationPermission())
        notifications.syncScheduledReminders(UserPreferences(notificationsEnabled = true))

        // 5. Meal photo preparer decodes & transforms EXIF safely on Android 10
        val bmp = Bitmap.createBitmap(1200, 600, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawColor(Color.rgb(80, 140, 200))
        val jpegOut = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 85, jpegOut)
        bmp.recycle()
        val prepared = MealPhotoPreparer.prepareFromStreamOpener(
            openStream = { ByteArrayInputStream(jpegOut.toByteArray()) },
            exifOrientationOverride = ExifInterface.ORIENTATION_ROTATE_90
        ).getOrThrow()
        assertTrue(prepared.width <= MealPhotoPreparer.MAX_OUTPUT_DIMENSION_PX)
        assertTrue(prepared.height <= MealPhotoPreparer.MAX_OUTPUT_DIMENSION_PX)
        assertEquals(512, prepared.width)
        assertEquals(1024, prepared.height)
    }
}
