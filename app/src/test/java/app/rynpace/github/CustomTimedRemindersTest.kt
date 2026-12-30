package app.rynpace.github

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.platform.CoreMetricReminderReceiver
import app.rynpace.github.data.platform.NotificationHelper
import app.rynpace.github.data.preferences.CustomReminderCodec
import app.rynpace.github.data.preferences.CustomTimedReminder
import app.rynpace.github.data.preferences.ReminderCategory
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.data.preferences.UserPreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CustomTimedRemindersTest {

    @Test
    fun codec_encodesDecodesSortsAndFormatsSupplementAndFoodReminders() {
        val magnesium = CustomTimedReminder(
            id = "mag-night",
            category = ReminderCategory.SUPPLEMENT,
            title = "Take Magnesium",
            note = "400mg before bed",
            hour = 21,
            minute = 30,
            daysOfWeek = CustomTimedReminder.ALL_DAYS,
            enabled = true
        )
        val boiledEggs = CustomTimedReminder(
            id = "eggs-am",
            category = ReminderCategory.FOOD,
            title = "Eat Boiled Eggs",
            note = "3 boiled eggs",
            hour = 10,
            minute = 30,
            daysOfWeek = CustomTimedReminder.WEEKDAYS,
            enabled = true
        )
        val multivitamin = CustomTimedReminder(
            id = "multi-am",
            category = ReminderCategory.SUPPLEMENT,
            title = "Take Multivitamin",
            note = "With breakfast",
            hour = 8,
            minute = 0,
            daysOfWeek = setOf(1, 3, 5),
            enabled = false
        )

        val encoded = CustomReminderCodec.encode(listOf(magnesium, boiledEggs, multivitamin))
        val decoded = CustomReminderCodec.decode(encoded)

        assertEquals(3, decoded.size)
        // Sorted chronologically: 8:00 AM -> 10:30 AM -> 9:30 PM
        assertEquals("Take Multivitamin", decoded[0].title)
        assertEquals("Eat Boiled Eggs", decoded[1].title)
        assertEquals("Take Magnesium", decoded[2].title)

        assertEquals("8:00 AM", CustomReminderCodec.formatTime12h(decoded[0].hour, decoded[0].minute))
        assertEquals("10:30 AM", CustomReminderCodec.formatTime12h(decoded[1].hour, decoded[1].minute))
        assertEquals("9:30 PM", CustomReminderCodec.formatTime12h(decoded[2].hour, decoded[2].minute))

        assertEquals("Mon, Wed, Fri", CustomReminderCodec.formatDaysLabel(decoded[0].daysOfWeek))
        assertEquals("Weekdays", CustomReminderCodec.formatDaysLabel(decoded[1].daysOfWeek))
        assertEquals("Daily", CustomReminderCodec.formatDaysLabel(decoded[2].daysOfWeek))
        assertFalse(decoded[0].enabled)
        assertTrue(decoded[1].enabled)
    }

    @Test
    fun repositoryAndScheduler_persistToggleDeleteAndSyncAlarmsLocally() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefsRepo = UserPreferencesRepository(context)
        prefsRepo.preferencesFlow.first().customReminders.forEach { existing ->
            prefsRepo.deleteCustomReminder(existing.id)
        }
        val helper = NotificationHelper(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        val magnesium = CustomTimedReminder(
            id = "rem-mag",
            category = ReminderCategory.SUPPLEMENT,
            title = "Take Magnesium",
            note = "400mg before sleep",
            hour = 21,
            minute = 30
        )
        val eggs = CustomTimedReminder(
            id = "rem-eggs",
            category = ReminderCategory.FOOD,
            title = "Eat Boiled Eggs",
            note = "3 eggs",
            hour = 10,
            minute = 15
        )

        prefsRepo.upsertCustomReminder(magnesium)
        prefsRepo.upsertCustomReminder(eggs)

        val savedPrefs = prefsRepo.preferencesFlow.first()
        assertEquals(2, savedPrefs.customReminders.size)
        assertTrue(savedPrefs.customReminders.any { it.title == "Take Magnesium" })
        assertTrue(savedPrefs.customReminders.any { it.title == "Eat Boiled Eggs" })

        helper.syncScheduledReminders(savedPrefs.copy(notificationsEnabled = true))
        val scheduledCount = shadowOf(alarmManager).scheduledAlarms.size
        assertTrue("Expected at least 2 scheduled alarms for magnesium + boiled eggs", scheduledCount >= 2)

        // Toggle off Magnesium and verify alarm count drops
        val afterToggle = prefsRepo.toggleCustomReminder("rem-mag", false)
        helper.syncScheduledReminders(
            UserPreferences(
                notificationsEnabled = true,
                customRemindersJson = CustomReminderCodec.encode(afterToggle)
            )
        )
        assertFalse(afterToggle.first { it.id == "rem-mag" }.enabled)
        assertEquals(1, shadowOf(alarmManager).scheduledAlarms.size)

        // Delete remaining reminder and verify all custom alarms are cleaned up
        val afterDelete1 = prefsRepo.deleteCustomReminder("rem-mag")
        val afterDelete2 = prefsRepo.deleteCustomReminder("rem-eggs")
        assertTrue(afterDelete1.size == 1 && afterDelete2.isEmpty())
        helper.syncScheduledReminders(
            UserPreferences(
                notificationsEnabled = true,
                customRemindersJson = CustomReminderCodec.encode(afterDelete2)
            )
        )
        assertEquals(0, shadowOf(alarmManager).scheduledAlarms.size)
    }

    @Test
    fun dayOfWeekFilterAndReceiver_handleCustomSupplementAndFoodBroadcastsSafely() {
        assertTrue(NotificationHelper.shouldTriggerOnDay("1,2,3,4,5", isoDay = 3))
        assertFalse(NotificationHelper.shouldTriggerOnDay("1,2,3,4,5", isoDay = 6))
        assertTrue(NotificationHelper.shouldTriggerOnDay("", isoDay = 7))

        val context = ApplicationProvider.getApplicationContext<Context>()
        val receiver = CoreMetricReminderReceiver()
        val intent = Intent(context, app.rynpace.github.data.platform.CoreMetricReminderReceiver::class.java).apply {
            putExtra(NotificationHelper.EXTRA_REMINDER_TYPE, NotificationHelper.TYPE_CUSTOM_SUPPLEMENT)
            putExtra(NotificationHelper.EXTRA_REMINDER_TITLE, "Take Multivitamin")
            putExtra(NotificationHelper.EXTRA_REMINDER_NOTE, "With breakfast")
            putExtra(NotificationHelper.EXTRA_REMINDER_NOTIF_ID, 7123)
            putExtra(NotificationHelper.EXTRA_REMINDER_DAYS_CSV, "1,2,3,4,5,6,7")
        }
        // Should execute cleanly without throwing even when POST_NOTIFICATIONS is ungranted in Robolectric
        receiver.onReceive(context, intent)
    }
}
