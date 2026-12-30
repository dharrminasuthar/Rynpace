package app.rynpace.github

import app.rynpace.github.data.FastingStore
import app.rynpace.github.data.HydrationStore
import app.rynpace.github.data.NutritionTracking
import app.rynpace.github.data.RoomFastingStore
import app.rynpace.github.data.RoomHydrationStore
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.FastingSessionEntity
import app.rynpace.github.data.local.HydrationLogEntity
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class NutritionTrackingTest {
    @Test fun issue61_actionsAreIsolatedAndWriteOnlyOnce(): Unit = runBlocking {
        val calls = mutableListOf<String>()
        val water = object : HydrationStore {
            override fun observeHydrationForDate(dateKey: String) = emptyFlow<List<HydrationLogEntity>>()
            override suspend fun addHydration(dateKey: String, amountMl: Int) { calls.add("$dateKey $amountMl") }
            override suspend fun deleteHydration(id: Long) = error("Unexpected deletion")
        }
        val fasting = object : FastingStore {
            override fun observeActiveFasting() = emptyFlow<FastingSessionEntity?>()
            override fun observeCompletedFastings() = emptyFlow<List<FastingSessionEntity>>()
            override suspend fun startFasting(protocolLabel: String, targetHours: Int) {
                calls.add("$protocolLabel $targetHours")
            }
            override suspend fun endFasting(sessionId: Long) { calls.add("end $sessionId") }
        }
        val tracking = NutritionTracking(water, fasting)
        assertFalse(tracking.logWater("2026-04-01", 0))
        assertTrue(tracking.logWater("2026-04-02", 250))
        assertEquals(8, tracking.startFast("test", 2))
        tracking.finishFast(7)
        assertEquals(listOf("2026-04-02 250", "test 8", "end 7"), calls)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NutritionTrackingRoomTest {
    @Test fun issue61_replacementAndWaterUseOneDatabase(): Unit = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(),
            CoreMetricDatabase::class.java).allowMainThreadQueries().build()
        try {
            var now = 1000L
            val fasting = RoomFastingStore(db) { now }
            val water = RoomHydrationStore(db.nutritionDao())
            water.addHydration("2026-04-02", 250)
            val log = water.observeHydrationForDate("2026-04-02").first().single()
            assertEquals(250, log.amountMl)
            fasting.startFasting("first", 12)
            now = 2000L
            fasting.startFasting("second", 16)
            assertEquals(now, fasting.observeCompletedFastings().first().single().endedAtEpochMs)
            val active = requireNotNull(fasting.observeActiveFasting().first())
            assertEquals("second", active.protocolLabel)
            now = 3000L
            fasting.endFasting(active.id)
            assertNull(fasting.observeActiveFasting().first())
            water.deleteHydration(log.id)
            assertTrue(water.observeHydrationForDate("2026-04-02").first().isEmpty())
        } finally {
            db.close()
        }
    }
}
