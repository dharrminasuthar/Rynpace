package app.rynpace.github

import android.speech.RecognizerIntent
import app.rynpace.github.data.platform.HealthConnectSnapshot
import app.rynpace.github.data.platform.HealthConnectWeightMeasurement
import app.rynpace.github.data.preferences.HealthConnectSourcePriority
import app.rynpace.github.ui.ai.speechInputIntent
import app.rynpace.github.ui.settings.friendlyHealthSourceName
import app.rynpace.github.ui.settings.sources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

/**
 * Regression suite for Health Connect source mapping and accessibility polish.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AccessibilityAndSyncRegressionTest {

    @Test
    fun healthConnectSourcePriority_includesFitbitAndMapsFriendlyCompanionNames() {
        assertEquals("com.fitbit.FitbitMobile", HealthConnectSourcePriority.FITBIT.packageHint)
        assertEquals("Fitbit", HealthConnectSourcePriority.FITBIT.label)

        assertEquals("Fitbit", friendlyHealthSourceName("com.fitbit.FitbitMobile"))
        assertEquals("Garmin Connect", friendlyHealthSourceName("com.garmin.android.apps.connectmobile"))
        assertEquals("Samsung Health", friendlyHealthSourceName("com.sec.android.app.shealth"))
        assertEquals("Oura Ring", friendlyHealthSourceName("com.ouraring.oura"))
        assertEquals("Google Fit", friendlyHealthSourceName("com.google.android.apps.fitness"))
        assertEquals("Rynpace", friendlyHealthSourceName("app.rynpace.fitness"))
        assertEquals("Rynpace", friendlyHealthSourceName("app.rynpace.github"))
        assertEquals("watch.app", friendlyHealthSourceName("watch.app"))

        val snap = HealthConnectSnapshot(
            todaySteps = 6420,
            stepOrigins = setOf("com.fitbit.FitbitMobile", "com.sec.android.app.shealth"),
            weightMeasurements = listOf(
                HealthConnectWeightMeasurement("w1", 74.2, 94_000_000L, 0, "2026-06-08", "com.fitbit.FitbitMobile")
            )
        )
        val diagnostics = snap.sources(95_000_000L)
        assertEquals("Fitbit, Samsung Health", diagnostics["Steps"])
        assertEquals("Fitbit", diagnostics["Weight"])
        assertEquals("No records in this window", diagnostics["Sleep"])
    }

    @Test
    fun voiceDictationIntent_setsValidBcp47TagsAndOmitsUndeterminedRootLocale() {
        val usIntent = speechInputIntent("Dictate meal", Locale.US)
        assertEquals("en-US", usIntent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))

        val indiaIntent = speechInputIntent("Dictate meal", Locale.forLanguageTag("en-IN"))
        assertEquals("en-IN", indiaIntent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))

        val scriptIntent = speechInputIntent("Dictate meal", Locale.forLanguageTag("zh-Hans-CN"))
        assertEquals("zh-Hans-CN", scriptIntent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))

        val rootIntent = speechInputIntent("Dictate meal", Locale.ROOT)
        assertFalse(
            "Undetermined Locale.ROOT must omit EXTRA_LANGUAGE instead of passing 'und'",
            rootIntent.hasExtra(RecognizerIntent.EXTRA_LANGUAGE)
        )
    }

    @Test
    fun backupAndDataExtractionRules_excludeAllPrivateDomainsForCloudAndTransfer() {
        val projectRoot = generateSequence(File(System.getProperty("user.dir") ?: ".")) { it.parentFile }
            .firstOrNull { File(it, "app/src/main/res/xml").exists() }!!
        val xmlDir = File(projectRoot, "app/src/main/res/xml")
        val legacy = File(xmlDir, "backup_rules.xml").readText()
        val modern = File(xmlDir, "data_extraction_rules.xml").readText()

        val requiredDomains = listOf(
            "root", "file", "database", "sharedpref", "external",
            "device_root", "device_file", "device_database", "device_sharedpref"
        )
        for (domain in requiredDomains) {
            assertTrue("backup_rules.xml must exclude $domain", legacy.contains("""<exclude domain="$domain" path="." />"""))
            assertTrue("data_extraction_rules.xml must exclude $domain", modern.contains("""<exclude domain="$domain" path="." />"""))
        }
        assertTrue(modern.contains("<cloud-backup>"))
        assertTrue(modern.contains("<device-transfer>"))
    }
}
