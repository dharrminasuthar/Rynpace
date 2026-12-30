package app.rynpace.github

import android.content.Context
import android.content.Intent
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.CoreMetricRepository
import app.rynpace.github.data.CsvExportScope
import app.rynpace.github.data.local.*
import app.rynpace.github.data.platform.*
import app.rynpace.github.data.preferences.*
import app.rynpace.github.ui.family.inspectPack
import app.rynpace.github.ui.family.readPack
import app.rynpace.github.ui.settings.*
import app.rynpace.github.ui.theme.CoreMetricTheme
import app.rynpace.github.ui.wellness.*
import app.rynpace.github.widget.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], qualifiers = "w390dp-h845dp-mdpi")
class ReviewBatchesTest {
    @get:Rule val files = TemporaryFolder()
    private val app get() = ApplicationProvider.getApplicationContext<Context>()

    @Test fun searchKeepsAllElevenDestinationsAndSixGroups() {
        val entries = SettingsSearchIndex.entries
        assertEquals(16, entries.map { it.sectionKey }.distinct().size)
        assertEquals(6, entries.map { it.category }.distinct().size)
        for (keyword in listOf("barcode", "rest", "export", "PIN", "equipment", "weigh-in"))
            assertTrue(keyword, SettingsSearchIndex.search(app.resources, keyword).isNotEmpty())
    }

    @Test fun personalInputsNeverCreateNutritionTargetsAndSurviveBackup() = runBlocking {
        val job = SupervisorJob()
        fun prefs(name: String) = UserPreferencesRepository(app, PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + job), produceFile = { files.root.resolve("$name.preferences_pb") }
        ))
        try {
            val source = prefs("one")
            source.skipOnboarding()
            assertFalse(source.exportBackupJson().has("biometricWeightKg"))
            source.saveDisplayName("  Alex ")
            source.savePersonalDetails(81.3, 175.0, 35, "MALE", "LIGHT", "MAINTAIN")
            source.saveReminderPrivacy(ReminderPrivacy(true, 21, 6, true, 8, true, true))
            source.markHealthSync(true)
            val target = prefs("two")
            target.restoreFromBackupJson(source.exportBackupJson())
            val copy = target.preferencesFlow.first()
            assertEquals("Alex", copy.displayName)
            assertTrue(copy.hasPersonalDetails)
            assertFalse(copy.hasConfiguredProfile)
            assertEquals(81.3, copy.biometricWeightKg, 0.0001)
            assertEquals(source.preferencesFlow.first().privacy, copy.privacy)
            assertEquals(0L, copy.lastHealthWrite)
        } finally { job.cancelAndJoin() }
    }

    @Test fun quietHoursIncludeStartAndExcludeEnd() {
        val overnight = ReminderPrivacy(quiet = true, from = 22, until = 7)
        assertEquals((0..6).toList() + listOf(22, 23), (0..23).filter(overnight::mutedAt))
        assertEquals(listOf(12, 13), (0..23).filter(overnight.copy(from = 12, until = 14)::mutedAt))
        assertFalse(ReminderPrivacy.read("{}").weighIn)
        assertFalse(ReminderPrivacy.read("bad").quiet)
    }

    @Test fun mutedOccurrenceReschedulesWithoutMarkingDelivered() {
        val helper = NotificationHelper(app)
        val alarm = Intent().putExtra(NotificationHelper.EXTRA_REMINDER_TYPE, NotificationHelper.TYPE_WEIGH_IN)
            .putExtra(NotificationHelper.EXTRA_REMINDER_HOUR, 23)
            .putExtra(NotificationHelper.EXTRA_REMINDER_MINUTE, 0)
            .putExtra(NotificationHelper.EXTRA_REMINDER_ALARM_REQ_CODE, 4105)
        val prefs = UserPreferences(privacy = ReminderPrivacy(quiet = true, weighIn = true))
        val timestamp = java.time.Instant.parse("2026-05-23T23:00:00Z").toEpochMilli()
        fun receive(value: UserPreferences) = CoreMetricReminderReceiver().handleReceive(
            app, alarm, timestamp, TimeZone.getTimeZone("UTC"), value
        )!!
        val result = receive(prefs)
        assertFalse(result.shouldDeliver)
        assertTrue(result.nextTriggerEpochMs > timestamp)
        assertNull(helper.getLastDeliveredDateKey(helper.builtinLedgerKey(NotificationHelper.TYPE_WEIGH_IN, 4105)))
        val allowed = prefs.copy(privacy = prefs.privacy.copy(quiet = false))
        assertTrue(receive(allowed).shouldDeliver)
        assertFalse(receive(allowed).shouldDeliver)
    }

    @Test fun privateWidgetOmitsSensitiveTextAndSpokenLabelsAtEverySize() {
        for ((w, h) in listOf(180 to 90, 260 to 120, 410 to 200)) {
            val remote = CoreMetricWidgetProvider.buildRemoteViews(app,
                WidgetTelemetrySnapshot(1891, 2432, 1570, WaterUnit.ML, 8765, 88, true, true), w, h)
            val view = remote.apply(app, FrameLayout(app))
            for (id in listOf(R.id.widget_steps_value, R.id.widget_water_value, R.id.widget_calories_value,
                R.id.widget_readiness_badge, R.id.widget_expanded_summary)) {
                assertEquals("Hidden", view.findViewById<TextView>(id).text.toString())
            }
            assertEquals("Calories hidden", view.findViewById<android.view.View>(R.id.widget_calories_col).contentDescription)
        }
    }

    @Test fun perMetricSourcesDistinguishMissingDeniedStaleAndFailed() {
        val snapshot = HealthConnectSnapshot(2540, stepOrigins = setOf("watch.app"),
            deniedMetrics = setOf("Sleep"), metricErrors = mapOf("Heart Rate" to "private"),
            weightMeasurements = listOf(HealthConnectWeightMeasurement("abc", 80.0, 1234, 0, "2026-01-01", "scale.app")))
        val result = snapshot.sources(95_000_000)
        assertEquals("watch.app", result["Steps"])
        assertTrue(result.getValue("Heart rate").startsWith("Read failed"))
        assertEquals("Permission required", result["Sleep"])
        assertTrue(result.getValue("Weight").contains("Older"))
        assertTrue(result.getValue("Resting heart rate").contains("No records"))
        assertFalse(result.toString().contains("private"))
    }

    @Test fun familyChecklistIsIndependentAndSurvivesBothTransferFormats() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(app, CoreMetricDatabase::class.java).allowMainThreadQueries().build()
        val fresh = Room.inMemoryDatabaseBuilder(app, CoreMetricDatabase::class.java).allowMainThreadQueries().build()
        try {
            val repo = CoreMetricRepository(db, FakeOpenFoodFactsApi(), UserPreferencesRepository(app))
            val a = repo.createFamilyGroup("Alpha", "Taylor").getOrThrow()
            val b = repo.createFamilyGroup("Bravo", "Taylor").getOrThrow()
            val meal = SharedMealPlanEntity(groupId = a.id, dayOfWeek = "Tue", mealSlot = "LUNCH",
                title = "Salad", description = "Bread,Lemon", updatedByName = "Taylor")
            repo.saveSharedMealPlan(meal)
            repo.addGroceryItem("Bread", "Private note")
            val store = db.familyDao()
            assertEquals(2, repo.generateGroceriesFromMealPlansAndRecipes(listOf(meal), a.id))
            assertEquals(0, repo.generateGroceriesFromMealPlansAndRecipes(listOf(meal), a.id))
            assertTrue(runCatching { repo.generateGroceriesFromMealPlansAndRecipes(listOf(meal), b.id) }.isFailure)
            val item = store.shoppingOnce(a.id).first()
            store.checkShopping(b.id, item.id, true)
            assertFalse(store.shoppingOnce(a.id).first().checked)
            store.checkShopping(a.id, item.id, true)
            assertFalse(db.nutritionDao().getAllGroceryItemsOnce().single().checked)
            val json = BackupRestoreManager.exportFamilyGroupPackJson(db, a.id)
            assertTrue(inspectPack(json, true).summary.contains("2 shopping"))
            assertFalse(json.contains("Bravo") || json.contains("Private note") || json.contains("userPreferences"))
            BackupRestoreManager.importFamilyGroupPackJson(fresh, json)
            val newId = fresh.familyDao().getAllGroupsOnce().single().id
            assertTrue(fresh.familyDao().shoppingOnce(newId).first().checked)
            val full = BackupRestoreManager.exportFullBackupJson(db)
            assertTrue(runCatching { inspectPack(full, true) }.isFailure)
            BackupRestoreManager.restoreFullBackupJson(fresh, full)
            val restored = fresh.familyDao().getAllGroupsOnce().single { it.name == "Alpha" }
            assertEquals(2, fresh.familyDao().shoppingOnce(restored.id).size)
            store.deleteGroup(a.id)
            assertTrue(store.shoppingOnce(a.id).isEmpty())
            assertEquals(1, db.nutritionDao().getAllGroceryItemsOnce().size)
        } finally { db.close(); fresh.close() }
    }

    @Test fun malformedPackCannotReachImportApproval() {
        val group = JSONObject().put("name", "Alpha").put("shopping", true)
        val bad = JSONObject().put("type", "CoreMetricFamilyPack").put("familyGroup", group)
        assertTrue(runCatching { inspectPack(readPack(bad.toString().reader()), true) }.isFailure)
    }

    @Test fun starterOrderingAndPinsPreserveEveryCard() {
        for (starter in StarterLayout.entries) {
            val layout = TodayCardLayoutCodec.decode(starter.order, "")
            assertEquals(TodayCardId.DEFAULT_ORDER.toSet(), layout.visibleOrderedIds.toSet())
            assertEquals(2, pinnedShortcuts(starter.pins, listOf("workout", "water", "food", "stats")).size)
        }
    }

    @Test fun waterShortcutStaysPendingUntilUnlockedAndCannotReplay() {
        val pending = WidgetLaunchRequestCoordinator()
        val action = Intent().putExtra(CoreMetricWidgetProvider.EXTRA_WIDGET_LAUNCH_ACTION, CoreMetricWidgetProvider.LAUNCH_ACTION_WATER)
            .putExtra(CoreMetricWidgetProvider.EXTRA_WIDGET_REQUEST_ID, "test-water")
        assertTrue(pending.enqueueFromIntent(action, false))
        assertNull(pending.consumeIfReady(true))
        val bundle = android.os.Bundle()
        pending.saveToBundle(bundle)
        val restored = WidgetLaunchRequestCoordinator()
        restored.restoreFromBundle(bundle)
        assertEquals("review_water", restored.consumeIfReady(false)?.action)
        assertFalse(restored.enqueueFromIntent(action, true))
        assertNull(restored.consumeIfReady(false))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-mdpi")
class ReviewBatchesComposeTest {
    @get:Rule val ui = createComposeRule()

    @Test fun calendarReactsToAProfileLocaleChangeWithoutDroppingSelection() {
        val language = androidx.compose.runtime.mutableStateOf(java.util.Locale.US)
        val selected = "2026-01-05"
        ui.setContent {
            val config = android.content.res.Configuration(androidx.compose.ui.platform.LocalConfiguration.current)
            config.setLocale(language.value)
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalConfiguration provides config
            ) {
                CoreMetricTheme {
                    app.rynpace.github.ui.components.WeeklyCalendarStrip(selectedDateKey = selected)
                }
            }
        }
        val day = ui.onNodeWithTag("week_strip_$selected")
        day.assertContentDescriptionContains("Mon", substring = true)
        ui.runOnIdle { language.value = java.util.Locale.FRANCE }
        day.assertContentDescriptionContains("lun", substring = true)
        ui.onNodeWithTag("week_strip_2026-01-06").assertContentDescriptionContains("mar", substring = true)
    }

    @Test fun wizardOpensOnlySelectedRouteAndSupportsManualUse() {
        val actions = mutableListOf<Int>()
        ui.setContent { CoreMetricTheme { AssistantSetup({ actions += it }) { actions += -1 } } }
        for ((name, id) in listOf("handoff" to 3, "key" to 1, "local" to 1, "bridge" to 2, "skip" to -1)) {
            ui.onNodeWithTag("assistant_setup").performClick()
            ui.onNodeWithTag("assistant_$name").performScrollTo().performClick()
            ui.runOnIdle { assertEquals(id, actions.last()) }
        }
        assertEquals(5, actions.size)
    }

    @Test fun previewBuildsOnlyOnDemandAndDismissalDoesNotWrite() {
        val calls = java.util.concurrent.atomic.AtomicInteger()
        val result = CompletableDeferred<String>()
        ui.setContent { CoreMetricTheme { CsvReview(CsvExportScope.WORKOUTS, false) {
            assertEquals(CsvExportScope.WORKOUTS, it)
            calls.incrementAndGet()
            result.await()
        } } }
        assertEquals(0, calls.get())
        ui.onNodeWithTag("review_export").assertIsDisplayed().performClick()
        // Keep IO pending until the dialog has a root. Release the response only
        // after verifying the loading state, then drain both the Android and UI queues.
        ui.onNodeWithText("Preparing sample…").assertIsDisplayed()
        ui.waitUntil(10_000) { calls.get() > 0 }
        assertTrue(result.complete("Exercise,Reps\nRow,12"))
        ui.waitUntil(10_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            ui.mainClock.advanceTimeByFrame()
            ui.onAllNodesWithText("Row,12", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithText("Row,12", substring = true).assertIsDisplayed()
        ui.onNodeWithText("Done").performClick()
        ui.onNodeWithText("Row,12", substring = true).assertDoesNotExist()
        assertEquals(1, calls.get())
    }
}
