package app.rynpace.github

import android.content.Context
import android.content.pm.ApplicationInfo
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.platform.HealthConnectManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
class StorageAndPermissionPolicyTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Test
    @Config(sdk = [29, 34])
    fun issue94_bothLauncherIconsResolveAsAdaptiveOnSupportedDevices() {
        for (id in listOf(R.mipmap.ic_launcher, R.mipmap.ic_launcher_round)) {
            assertTrue(context.getDrawable(id) is AdaptiveIconDrawable)
        }
    }

    @Test
    @Config(sdk = [29, 34])
    fun issue50_everyTransportExcludesEveryPersistentDomain() {
        assertEquals(0, context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
        val expected = setOf("root", "file", "database", "sharedpref", "external",
            "device_root", "device_file", "device_database", "device_sharedpref")
        for ((xml, policies) in listOf(
            R.xml.backup_rules to setOf("full-backup-content"),
            R.xml.data_extraction_rules to setOf("cloud-backup", "device-transfer")
        )) {
            val exclusions = mutableMapOf<String, MutableSet<String>>()
            var policy = ""
            context.resources.getXml(xml).use { parser ->
                while (parser.next() != XmlPullParser.END_DOCUMENT) {
                    if (parser.eventType != XmlPullParser.START_TAG) continue
                    assertFalse(parser.name == "include")
                    if (parser.name in policies) {
                        policy = parser.name
                        exclusions[policy] = mutableSetOf()
                    }
                    if (parser.name == "exclude") {
                        assertEquals(".", parser.getAttributeValue(null, "path"))
                        exclusions.getValue(policy).add(parser.getAttributeValue(null, "domain"))
                    }
                }
            }
            assertEquals(policies.associateWith { expected }, exclusions)
        }
    }

    @Test
    @Config(sdk = [34])
    fun issue51_healthGrantsMatchTheImplementedReadAndWritePaths() {
        val prefix = "android.permission.health."
        val expected = setOf("READ_STEPS", "WRITE_STEPS", "READ_SLEEP", "READ_HEART_RATE",
            "READ_RESTING_HEART_RATE", "READ_WEIGHT", "WRITE_WEIGHT").map { prefix + it }.toSet()
        val requested = context.packageManager.getPackageInfo(context.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertEquals(expected, requested.filter { it.startsWith(prefix) }.toSet())
        assertEquals(expected, HealthConnectManager(context).requiredPermissions)
    }
}
