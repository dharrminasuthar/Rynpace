package app.rynpace.github.ui.workout

import org.json.JSONArray
import org.json.JSONObject

data class CardioSplitRecord(
    val splitNumber: Int,
    val totalSeconds: Int,
    val splitSeconds: Int,
    val distanceKm: Double
)

data class IntervalTimerState(
    val modeLabel: String = "Tabata",
    val workSec: Int = 20,
    val restSec: Int = 10,
    val totalRounds: Int = 8,
    val isRunning: Boolean = false,
    val isWorkPhase: Boolean = true,
    val currentRound: Int = 1,
    val secondsRemaining: Int = 20,
    val elapsedTotalSeconds: Int = 0,
    val isFinished: Boolean = false
) {
    val hasSessionProgress: Boolean
        get() = isRunning || elapsedTotalSeconds > 0 || isFinished
}

data class OutdoorCardioState(
    val selectedActivity: String = "Outdoor Run",
    val isRunning: Boolean = false,
    val elapsedSeconds: Int = 0,
    val distanceKm: Double = 0.0,
    val splits: List<CardioSplitRecord> = emptyList()
) {
    val hasSessionProgress: Boolean
        get() = isRunning || elapsedSeconds > 0 || distanceKm > 0.0 || splits.isNotEmpty()
}

data class IntervalAdvanceOutcome(
    val state: IntervalTimerState,
    val phaseChanged: Boolean = false,
    val completedNow: Boolean = false,
    val voiceCues: List<String> = emptyList()
)

object IntervalTimerMath {

    private const val MAX_RESTORE_RUNNING_GAP_SECONDS = 4 * 3600

    /**
     * Deterministically advances an interval timer by [deltaWholeSeconds] using monotonic time,
     * correctly crossing multiple work/rest phases and round boundaries without losing progress.
     */
    fun advance(state: IntervalTimerState, deltaWholeSeconds: Int): IntervalAdvanceOutcome {
        if (!state.isRunning || state.isFinished || deltaWholeSeconds <= 0) {
            return IntervalAdvanceOutcome(state = state)
        }
        var isWorkPhase = state.isWorkPhase
        var currentRound = state.currentRound.coerceAtLeast(1)
        var secondsRemaining = state.secondsRemaining.coerceAtLeast(1)
        var elapsedTotalSeconds = state.elapsedTotalSeconds.coerceAtLeast(0)
        var isRunning = true
        var isFinished = false
        var phaseChanged = false
        var completedNow = false
        val cues = mutableListOf<String>()

        val safeWork = state.workSec.coerceAtLeast(1)
        val safeRest = state.restSec.coerceAtLeast(0)
        val safeRounds = state.totalRounds.coerceAtLeast(1)

        var stepsLeft = deltaWholeSeconds
        while (stepsLeft > 0 && !isFinished) {
            stepsLeft -= 1
            elapsedTotalSeconds += 1
            if (secondsRemaining > 1) {
                secondsRemaining -= 1
                if (stepsLeft == 0 && secondsRemaining in 1..3) {
                    cues += "$secondsRemaining"
                }
            } else {
                phaseChanged = true
                if (isWorkPhase && safeRest > 0) {
                    isWorkPhase = false
                    secondsRemaining = safeRest
                    if (stepsLeft == 0) cues += "Rest"
                } else if (currentRound < safeRounds) {
                    currentRound += 1
                    isWorkPhase = true
                    secondsRemaining = safeWork
                    if (stepsLeft == 0) cues += "Round $currentRound, work!"
                } else {
                    isRunning = false
                    isFinished = true
                    secondsRemaining = 0
                    completedNow = true
                    cues += "${state.modeLabel} complete! Great work."
                }
            }
        }

        val nextState = state.copy(
            isRunning = isRunning,
            isWorkPhase = isWorkPhase,
            currentRound = currentRound,
            secondsRemaining = secondsRemaining,
            elapsedTotalSeconds = elapsedTotalSeconds,
            isFinished = isFinished
        )
        return IntervalAdvanceOutcome(
            state = nextState,
            phaseChanged = phaseChanged,
            completedNow = completedNow,
            voiceCues = cues
        )
    }

    fun encode(state: IntervalTimerState, savedWallTimeMs: Long): String {
        if (!state.hasSessionProgress) return ""
        return JSONObject().apply {
            put("codecVersion", 1)
            put("modeLabel", state.modeLabel)
            put("workSec", state.workSec)
            put("restSec", state.restSec)
            put("totalRounds", state.totalRounds)
            put("isRunning", state.isRunning)
            put("isWorkPhase", state.isWorkPhase)
            put("currentRound", state.currentRound)
            put("secondsRemaining", state.secondsRemaining)
            put("elapsedTotalSeconds", state.elapsedTotalSeconds)
            put("isFinished", state.isFinished)
            put("savedWallTimeMs", savedWallTimeMs)
        }.toString()
    }

    fun decode(raw: String, nowWallTimeMs: Long): IntervalTimerState? {
        if (raw.isBlank()) return null
        return runCatching {
            val obj = JSONObject(raw)
            val workSec = obj.optInt("workSec", 20).coerceIn(1, 3600)
            val restSec = obj.optInt("restSec", 10).coerceIn(0, 3600)
            val totalRounds = obj.optInt("totalRounds", 8).coerceIn(1, 100)
            val base = IntervalTimerState(
                modeLabel = obj.optString("modeLabel", "Tabata").ifBlank { "Tabata" },
                workSec = workSec,
                restSec = restSec,
                totalRounds = totalRounds,
                isRunning = obj.optBoolean("isRunning", false),
                isWorkPhase = obj.optBoolean("isWorkPhase", true),
                currentRound = obj.optInt("currentRound", 1).coerceIn(1, totalRounds),
                secondsRemaining = obj.optInt("secondsRemaining", workSec).coerceAtLeast(0),
                elapsedTotalSeconds = obj.optInt("elapsedTotalSeconds", 0).coerceAtLeast(0),
                isFinished = obj.optBoolean("isFinished", false)
            )
            if (!base.hasSessionProgress) return null
            if (base.isRunning && !base.isFinished) {
                val savedWall = obj.optLong("savedWallTimeMs", nowWallTimeMs)
                val gapSec = ((nowWallTimeMs - savedWall) / 1000L)
                    .coerceIn(0L, MAX_RESTORE_RUNNING_GAP_SECONDS.toLong())
                    .toInt()
                if (gapSec > 0) advance(base, gapSec).state else base
            } else {
                base
            }
        }.getOrNull()
    }
}

object OutdoorCardioCodec {

    private const val MAX_RESTORE_RUNNING_GAP_SECONDS = 12 * 3600

    fun encode(state: OutdoorCardioState, savedWallTimeMs: Long): String {
        if (!state.hasSessionProgress) return ""
        val splitsArray = JSONArray()
        state.splits.forEach { sp ->
            splitsArray.put(JSONObject().apply {
                put("splitNumber", sp.splitNumber)
                put("totalSeconds", sp.totalSeconds)
                put("splitSeconds", sp.splitSeconds)
                put("distanceKm", sp.distanceKm)
            })
        }
        return JSONObject().apply {
            put("codecVersion", 1)
            put("selectedActivity", state.selectedActivity)
            put("isRunning", state.isRunning)
            put("elapsedSeconds", state.elapsedSeconds.coerceAtLeast(0))
            put("distanceKm", state.distanceKm.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0)
            put("splits", splitsArray)
            put("savedWallTimeMs", savedWallTimeMs)
        }.toString()
    }

    fun decode(raw: String, nowWallTimeMs: Long): OutdoorCardioState? {
        if (raw.isBlank()) return null
        return runCatching {
            val obj = JSONObject(raw)
            val splitsArr = obj.optJSONArray("splits") ?: JSONArray()
            val splits = buildList {
                for (i in 0 until splitsArr.length()) {
                    val so = splitsArr.getJSONObject(i)
                    val dist = so.optDouble("distanceKm", 0.0)
                    add(
                        CardioSplitRecord(
                            splitNumber = so.optInt("splitNumber", i + 1).coerceAtLeast(1),
                            totalSeconds = so.optInt("totalSeconds", 0).coerceAtLeast(0),
                            splitSeconds = so.optInt("splitSeconds", 0).coerceAtLeast(0),
                            distanceKm = if (dist.isFinite() && dist >= 0.0) dist else 0.0
                        )
                    )
                }
            }
            val isRunning = obj.optBoolean("isRunning", false)
            val baseElapsed = obj.optInt("elapsedSeconds", 0).coerceAtLeast(0)
            val savedWall = obj.optLong("savedWallTimeMs", nowWallTimeMs)
            val extraSec = if (isRunning) {
                ((nowWallTimeMs - savedWall) / 1000L)
                    .coerceIn(0L, MAX_RESTORE_RUNNING_GAP_SECONDS.toLong())
                    .toInt()
            } else {
                0
            }
            val rawDist = obj.optDouble("distanceKm", 0.0)
            val restored = OutdoorCardioState(
                selectedActivity = obj.optString("selectedActivity", "Outdoor Run").ifBlank { "Outdoor Run" },
                isRunning = isRunning,
                elapsedSeconds = baseElapsed + extraSec,
                distanceKm = if (rawDist.isFinite() && rawDist >= 0.0) rawDist else 0.0,
                splits = splits
            )
            restored.takeIf { it.hasSessionProgress }
        }.getOrNull()
    }
}
