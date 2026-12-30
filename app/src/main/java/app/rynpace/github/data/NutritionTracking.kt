package app.rynpace.github.data

import androidx.room.withTransaction
import app.rynpace.github.data.local.CoreMetricDatabase
import app.rynpace.github.data.local.FastingSessionEntity
import app.rynpace.github.data.local.HydrationLogEntity
import app.rynpace.github.data.local.NutritionDao
import kotlinx.coroutines.flow.Flow

interface HydrationStore {
    fun observeHydrationForDate(dateKey: String): Flow<List<HydrationLogEntity>>
    suspend fun addHydration(dateKey: String, amountMl: Int)
    suspend fun deleteHydration(id: Long)
}

internal class RoomHydrationStore(private val nutritionDao: NutritionDao) : HydrationStore {
    override fun observeHydrationForDate(dateKey: String): Flow<List<HydrationLogEntity>> =
        nutritionDao.observeHydrationByDate(dateKey)

    override suspend fun addHydration(dateKey: String, amountMl: Int) {
        if (amountMl <= 0) return
        nutritionDao.insertHydration(
            HydrationLogEntity(
                dateKey = dateKey,
                amountMl = amountMl,
                timeLabel = CoreMetricDomain.currentTimeLabel()
            )
        )
    }

    override suspend fun deleteHydration(id: Long) = nutritionDao.deleteHydrationById(id)
}

interface FastingStore {
    fun observeActiveFasting(): Flow<FastingSessionEntity?>
    fun observeCompletedFastings(): Flow<List<FastingSessionEntity>>
    suspend fun startFasting(protocolLabel: String, targetHours: Int)
    suspend fun endFasting(sessionId: Long)
}

internal class RoomFastingStore(
    private val database: CoreMetricDatabase,
    private val clock: () -> Long = System::currentTimeMillis
) : FastingStore {
    private val nutritionDao = database.nutritionDao()

    override fun observeActiveFasting(): Flow<FastingSessionEntity?> =
        nutritionDao.observeActiveFasting()

    override fun observeCompletedFastings(): Flow<List<FastingSessionEntity>> =
        nutritionDao.observeCompletedFastings()

    override suspend fun startFasting(protocolLabel: String, targetHours: Int) {
        val now = clock()
        database.withTransaction {
            nutritionDao.closeAllOpenFastings(now)
            nutritionDao.insertFasting(
                FastingSessionEntity(
                    protocolLabel = protocolLabel,
                    targetHours = targetHours.coerceIn(8, 72),
                    startedAtEpochMs = now,
                    endedAtEpochMs = null
                )
            )
        }
    }

    override suspend fun endFasting(sessionId: Long) {
        nutritionDao.endFasting(sessionId, clock())
    }
}

/** Caller owns the coroutine. The date is captured at tap time, before a possible suspension. */
internal class NutritionTracking(
    private val water: HydrationStore,
    private val fasting: FastingStore
) {
    suspend fun logWater(date: String, amountMl: Int): Boolean {
        if (amountMl <= 0) return false
        water.addHydration(date, amountMl)
        return true
    }

    suspend fun startFast(protocol: String, hours: Int): Int {
        val actualHours = hours.coerceIn(8, 72)
        fasting.startFasting(protocol, actualHours)
        return actualHours
    }

    suspend fun finishFast(id: Long) = fasting.endFasting(id)
}
