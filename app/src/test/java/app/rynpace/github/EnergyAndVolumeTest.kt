package app.rynpace.github

import app.rynpace.github.data.DailyEnergy
import app.rynpace.github.ui.progress.normalizeMuscleBucket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EnergyAndVolumeTest {
    @Test fun issue85_strengthTable() {
        for ((minutes, volume, expected) in listOf(
            Triple(0, 0.0, 25), Triple(30, 2000.0, 225), Triple(60, 5000.0, 465),
            Triple(300, 0.0, 1800), Triple(60, Double.NaN, 390)
        )) assertEquals(expected, DailyEnergy.strengthKcal(minutes, volume))
    }

    @Test fun issue86_dailyStepCreditIsBoundedAndNeverAddedToLoggedSessions() {
        assertEquals(0, DailyEnergy.stepKcal(null))
        assertEquals(0, DailyEnergy.stepKcal(-1))
        assertEquals(0, DailyEnergy.stepKcal(0))
        assertEquals(4000, DailyEnergy.stepKcal(Int.MAX_VALUE))
        assertEquals(200, DailyEnergy.activityKcal(0, 0, 5000))
        assertEquals(350, DailyEnergy.activityKcal(0, 350, 10000))
        assertEquals(475, DailyEnergy.activityKcal(125, 350, 10000))
    }

    @Test fun issue60_targetsIncludeCreditOnceAndPreserveDeficitsAndGuestState() {
        assertNull(DailyEnergy.budget(null, 250, 200, 400))
        assertNull(DailyEnergy.budget(0, 0, 0, 0))
        assertEquals(1600, DailyEnergy.budget(2000, 0, 0, 400)!!.remaining)
        val fuel = DailyEnergy.budget(2000, 250, 200, 2500)!!
        assertEquals(2450, fuel.total)
        assertEquals(-50, fuel.remaining)
    }

    @Test fun issue60_dayBoostRequiresARealScheduleOrSessionAndAppliesOnce() {
        val prefs = app.rynpace.github.data.preferences.UserPreferences(trainingDayBoostEnabled = true,
            trainingDayExtraKcal = 250, weeklySplitScheduleJson = "")
        fun boost(trained: Boolean) = app.rynpace.github.ui.nutrition.FuelAdjustments("2026-04-06", prefs, emptyList(), trained)
        assertEquals(0, boost(false).kcal)
        assertEquals(250, boost(true).kcal)
    }

    @Test fun issue101_categoriesAreMutuallyExclusive() {
        val sets = listOf("lateral delts", "LATS", "Abductors", "Abs", "abdominals", "flat", "cable", "pecs", "forearms")
        assertEquals(mapOf("Shoulders" to 1, "Back" to 1, "Legs" to 1, "Core" to 2, "Full Body / Other" to 2,
            "Chest" to 1, "Arms" to 1), sets.groupingBy(::normalizeMuscleBucket).eachCount())
    }
}
