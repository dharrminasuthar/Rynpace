package app.rynpace.github.data.platform

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.core.graphics.toColorInt
import app.rynpace.github.data.ExportSafetyPolicy
import app.rynpace.github.data.local.WorkoutSessionWithSets
import app.rynpace.github.data.preferences.UnitFormatters
import app.rynpace.github.data.preferences.WeightUnit
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class WeeklyShareReport(
    val consistencyScore: Int,
    val workoutsThisWeek: Int,
    val totalVolumeWeekKg: Double,
    val avgCalories7d: Int,
    val calorieTarget: Int,
    val avgSteps7d: Int,
    val weightDeltaKg: Double?,
    val headlineInsight: String,
    val calorieDays: Int = 0,
    val stepDays: Int = 0,
    val cardioCount: Int = 0,
    val period: String = ""
) {
    val calorieLabel: String get() = when {
        calorieDays == 0 -> "—"
        calorieTarget > 0 -> "$avgCalories7d / $calorieTarget"
        else -> "$avgCalories7d kcal"
    }
    val stepLabel: String get() = if (stepDays == 0) "—" else "$avgSteps7d steps / day"
}

/**
 * Renders crisp 1080x1350 PNG summary cards for workouts and weekly reviews
 * and shares them via Android's native Share Sheet + FileProvider.
 */
object ShareCardGenerator {

    suspend fun shareWorkoutSummaryCard(
        context: Context,
        sessionWithSets: WorkoutSessionWithSets,
        weightUnit: WeightUnit,
        renderDispatcher: CoroutineDispatcher = Dispatchers.Default,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    ): Result<Unit> = renderAndShareCard(
        context = context,
        rawFileBase = "rynpace_workout_${sessionWithSets.session.dateKey}",
        title = "Rynpace Workout Summary • ${sessionWithSets.session.title.ifBlank { sessionWithSets.session.dateKey }}",
        renderDispatcher = renderDispatcher,
        ioDispatcher = ioDispatcher,
        renderBitmap = { renderWorkoutCard(sessionWithSets, weightUnit) }
    )

    suspend fun shareWeeklySummaryCard(
        context: Context,
        report: WeeklyShareReport,
        weightUnit: WeightUnit,
        renderDispatcher: CoroutineDispatcher = Dispatchers.Default,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    ): Result<Unit> = renderAndShareCard(
        context = context,
        rawFileBase = "rynpace_weekly_review",
        title = "Rynpace Weekly Review (${report.consistencyScore}% Consistency)",
        renderDispatcher = renderDispatcher,
        ioDispatcher = ioDispatcher,
        renderBitmap = { renderWeeklyCard(report, weightUnit) }
    )

    internal suspend fun writeCardToShareFileOffMain(
        context: Context,
        rawFileBase: String,
        renderDispatcher: CoroutineDispatcher = Dispatchers.Default,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        renderBitmap: () -> Bitmap
    ): Result<File> {
        return try {
            val bitmap = withContext(renderDispatcher) { renderBitmap() }
            try {
                val outFile = withContext(ioDispatcher) {
                    val safeName = ExportSafetyPolicy.normalizeExportFilename(
                        rawBaseName = rawFileBase,
                        defaultBaseName = "rynpace_share_card",
                        extension = "png"
                    )
                    val exportDir = File(context.cacheDir, "exports")
                    if (!exportDir.exists() && !exportDir.mkdirs()) {
                        throw IOException("Unable to create export directory.")
                    }
                    val file = File(exportDir, safeName)
                    val compressed = FileOutputStream(file).use { stream ->
                        val ok = bitmap.compress(Bitmap.CompressFormat.PNG, 95, stream)
                        stream.flush()
                        ok
                    }
                    if (!compressed || !file.exists() || file.length() <= 0L) {
                        throw IOException("Could not write share card image to storage.")
                    }
                    file
                }
                Result.success(outFile)
            } finally {
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private suspend fun renderAndShareCard(
        context: Context,
        rawFileBase: String,
        title: String,
        renderDispatcher: CoroutineDispatcher,
        ioDispatcher: CoroutineDispatcher,
        renderBitmap: () -> Bitmap
    ): Result<Unit> {
        val fileResult = writeCardToShareFileOffMain(
            context = context,
            rawFileBase = rawFileBase,
            renderDispatcher = renderDispatcher,
            ioDispatcher = ioDispatcher,
            renderBitmap = renderBitmap
        )
        val outFile = fileResult.getOrElse { return Result.failure(it) }
        return try {
            val uri: Uri = withContext(ioDispatcher) {
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    outFile
                )
            }
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TITLE, title)
                clipData = ClipData.newUri(context.contentResolver, title, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            withContext(Dispatchers.Main.immediate) {
                context.startActivity(
                    Intent.createChooser(shareIntent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            Result.success(Unit)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun renderWorkoutCard(
        item: WorkoutSessionWithSets,
        weightUnit: WeightUnit
    ): Bitmap {
        val width = 1080
        val height = 1350
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)

        // Deep electric cobalt gradient background
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf("#08090C".toColorInt(), "#3A061B".toColorInt(), "#111318".toColorInt()),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Subtle geometric glow accent
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(38, 16, 185, 129)
        }
        canvas.drawCircle(width - 140f, 200f, 260f, glowPaint)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = "#FF5C97".toColorInt()
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.12f
        }
        canvas.drawText("RYNPACE • WORKOUT SUMMARY", 72f, 120f, brandPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 72f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val title = item.session.title.take(26)
        canvas.drawText(title, 72f, 220f, titlePaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = "#CBD5E1".toColorInt()
            textSize = 36f
        }
        canvas.drawText("${item.session.dateKey}  •  ${item.session.durationMinutes} min", 72f, 282f, subPaint)

        // KPI Metric Tiles
        val workingSets = item.sets.filter { it.setType != "WARMUP" }
        val metrics = listOf(
            "VOLUME" to UnitFormatters.formatVolume(item.session.totalVolumeKg, weightUnit),
            "SETS" to "${workingSets.size} working",
            "EST. BURN" to "${item.session.estimatedCaloriesBurned} kcal",
            "NEW PRs" to "${item.session.prCount}"
        )
        drawMetricGrid(canvas, metrics, topY = 345f)

        // Top exercises list
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = "#FF5C97".toColorInt()
            textSize = 34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("SESSION BREAKDOWN", 72f, 750f, sectionPaint)

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(35, 255, 255, 255)
        }
        val exNamePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 38f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val exDetailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = "#E2E8F0".toColorInt()
            textSize = 30f
        }

        val grouped = item.sets.groupBy { it.exerciseName }.entries.take(5)
        var y = 785f
        grouped.forEach { (exerciseName, exSets) ->
            canvas.drawRoundRect(RectF(72f, y, width - 72f, y + 92f), 24f, 24f, cardPaint)
            val bestSet = exSets.maxByOrNull { it.weightKg * it.reps }
            val bestLabel = if (bestSet != null) {
                "Best: ${UnitFormatters.formatWeight(bestSet.weightKg, weightUnit)} × ${bestSet.reps}"
            } else ""
            canvas.drawText(exerciseName.take(28), 104f, y + 46f, exNamePaint)
            canvas.drawText("${exSets.size} sets  •  $bestLabel", 104f, y + 80f, exDetailPaint)
            y += 108f
        }

        drawFooter(canvas, width, height)
        return bitmap
    }

    private fun renderWeeklyCard(
        report: WeeklyShareReport,
        weightUnit: WeightUnit
    ): Bitmap {
        val width = 1080
        val height = 1350
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf("#111318".toColorInt(), "#082D38".toColorInt(), "#1B1E28".toColorInt()),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = "#38E8FF".toColorInt()
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.12f
        }
        canvas.drawText("RYNPACE • 7-DAY REVIEW", 72f, 120f, brandPaint)

        val scorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 112f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("${report.consistencyScore}/100", 72f, 255f, scorePaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = "#D1FAE5".toColorInt()
            textSize = 38f
        }
        canvas.drawText(report.period.ifEmpty { "Weekly Consistency Score" }, 72f, 315f, subPaint)

        val deltaText = report.weightDeltaKg?.let { delta ->
            val sign = if (delta >= 0) "+" else ""
            "$sign${UnitFormatters.formatWeight(delta, weightUnit)}"
        } ?: "—"

        val metrics = listOf(
            "WORKOUTS" to "${report.workoutsThisWeek} lifts · ${report.cardioCount} cardio",
            "TOTAL VOLUME" to UnitFormatters.formatVolume(report.totalVolumeWeekKg, weightUnit),
            "AVG CALORIES (${report.calorieDays}/7)" to report.calorieLabel,
            "WEIGHT TREND" to deltaText
        )
        drawMetricGrid(canvas, metrics, topY = 380f)

        // Steps highlight & insight card
        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(40, 255, 255, 255)
        }
        canvas.drawRoundRect(RectF(72f, 760f, width - 72f, 940f), 28f, 28f, boxPaint)
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = "#00E5A3".toColorInt()
            textSize = 32f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 48f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("AVG STEPS (${report.stepDays}/7 DAYS LOGGED)", 110f, 825f, labelPaint)
        canvas.drawText(report.stepLabel, 110f, 895f, valuePaint)

        // Insight text
        canvas.drawRoundRect(RectF(72f, 975f, width - 72f, 1175f), 28f, 28f, boxPaint)
        canvas.drawText("WEEKLY INSIGHT", 110f, 1035f, labelPaint)
        val insightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 34f
        }
        val words = report.headlineInsight.split(" ")
        var line1 = ""
        var line2 = ""
        words.forEach { w ->
            if ((line1 + " " + w).trim().length <= 42) {
                line1 = (line1 + " " + w).trim()
            } else if ((line2 + " " + w).trim().length <= 44) {
                line2 = (line2 + " " + w).trim()
            }
        }
        canvas.drawText(line1, 110f, 1095f, insightPaint)
        if (line2.isNotBlank()) {
            canvas.drawText(line2, 110f, 1142f, insightPaint)
        }

        drawFooter(canvas, width, height)
        return bitmap
    }

    private fun drawMetricGrid(
        canvas: Canvas,
        metrics: List<Pair<String, String>>,
        topY: Float
    ) {
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(42, 255, 255, 255)
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = "#CBD5E1".toColorInt()
            textSize = 28f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 46f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val colWidth = 452f
        val rowHeight = 160f
        val gap = 32f
        metrics.forEachIndexed { idx, (label, value) ->
            val col = idx % 2
            val row = idx / 2
            val left = 72f + col * (colWidth + gap)
            val top = topY + row * (rowHeight + gap)
            canvas.drawRoundRect(RectF(left, top, left + colWidth, top + rowHeight), 28f, 28f, cardPaint)
            canvas.drawText(label, left + 32f, top + 56f, labelPaint)
            canvas.drawText(value.take(18), left + 32f, top + 120f, valuePaint)
        }
    }

    private fun drawFooter(canvas: Canvas, width: Int, height: Int) {
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = "#94A3B8".toColorInt()
            textSize = 30f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("Tracked privately on-device with Rynpace", width / 2f, height - 64f, footerPaint)
    }

}
