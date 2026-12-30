package app.rynpace.github

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.rynpace.github.data.*
import app.rynpace.github.data.local.*
import app.rynpace.github.data.platform.BackupRestoreManager
import app.rynpace.github.ui.nutrition.*
import app.rynpace.github.ui.workout.*
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlinx.coroutines.flow.first
import app.rynpace.github.data.ai.*
import kotlin.system.measureNanoTime

private val monday=LocalDate.of(2026,12,21)
private val baseRecipe=SavedRecipeEntity(name="Breakfast",ingredientsSummary="100 g oats",
    servings=1,servingGrams=100.0,caloriesPerServing=300.0,proteinPerServingG=8.0,carbsPerServingG=44.0,fatPerServingG=9.0)
private fun pantry(q:Double)=PantryItem("stock:"+UUID.randomUUID(),"oats","g",q)
private fun plan(recipe:SavedRecipeEntity=baseRecipe) = PlannedMeal(monday,MealSlot.LUNCH,recipe,1.0,MealRepeat.ONCE)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExtraQa {
    private fun database() = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),
        CoreMetricDatabase::class.java).allowMainThreadQueries().build()

    @Test fun changedStockReconcilesTheCurrentWeeksUncheckedRows(): Unit = runBlocking {
        val db=database()
        try {
            val store=FuelStore(db)
            val dao=db.nutritionDao()
            val meal=plan()
            store.schedule(meal)
            val before=weeklyShopping(listOf(meal),monday)
            assertEquals(1,store.shop(monday,before))
            assertEquals(0,store.shop(monday,before))
            val stock=pantry(50.0)
            store.updateStock(null,stock)
            val revised=stillNeeded(before,listOf(stock))
            store.shop(monday,revised)
            val rows=dao.getAllGroceryItemsOnce().filterNot { it.checked }.map{it.quantityLabel}
            println("CHECK revised preview="+revised.map{it.quantity}+" actual="+rows)
            assertEquals(listOf("50 g"),rows)
        } finally {db.close()}
    }
    @Test fun identicalStockSplitUsesTheBalance() {
        val amounts=(1..100).flatMap { n -> listOf(n/3.0,n/7.0,n.toDouble()) }
        amounts.forEach { amount ->
            val lines=listOf(ShoppingLine("Oats","g",amount), ShoppingLine("oats","g",amount))
            val remains=stillNeeded(lines,listOf(pantry(amount*1.5)))
            assertEquals(amount/2,remains.sumOf {it.amount},0.00001)
        }
        println("CHECK matched 300 stock balances")
    }
    @Test fun positiveQuantitiesMustStayVisible() {
        val original=baseRecipe.copy(ingredientsSummary="0.001 g saffron",servings=4)
        val line=weeklyShopping(listOf(plan(original)),monday).single()
        println("CHECK tiny amount="+line.amount+" display="+line.quantity)
        assertTrue(line.quantity.substringBefore(" ").toDouble()>0.0)
    }
    @Test fun fractionPreservedFromClipboardThroughGroceryList() {
        val r=importedRecipe("Porridge",2,listOf(parseIngredient("1½ cups milk"),parseIngredient("0.5 kg oats")),
            listOf("900","1050","80","126","18","22","14","0"))!!
        val lines=weeklyShopping(listOf(plan(r)),monday)
        assertEquals(mapOf("milk" to "0.75 cup","oats" to "250 g"),lines.associate { it.name to it.quantity })
    }
    @Test fun allergicFoodWithAnUnknownLabelIsNotDeclaredSuitable() {
        val r=baseRecipe.copy(ingredientsSummary="100 g peanuts")
        val s=NutritionUiState(dateKey=monday.toString(),savedRecipes=listOf(r),hasConfiguredTargets=true,profile=NutritionProfileEntity())
        assertTrue(suggestMeals(s,500,0,setOf("NUTS"),listOf()).isEmpty())
    }
    @Test fun scheduledHighSorenessNeedsCaution() {
        val catalog=PlanRoutine.catalog(emptyList())
        val schedule=TrainingPlan(emptyMap()).assign(monday,catalog[0].ref,false)
        val checkIn=ReadinessLogEntity(monday.toString(),5,4,5,1,CoreMetricDomain.computeReadinessScore(5,4,5,1))
        val entries = recommendWeek(monday,schedule,true,catalog,emptyList(),listOf(checkIn),TrainingKit().active,emptyList())
        println("CHECK soreness="+checkIn.sorenessLevel+" reason="+entries.first().reason)
        assertTrue(entries.first().reason.contains("recovery",ignoreCase=true))
    }
    @Test fun scheduledSessionOutsideProposalSurvives() {
        val catalog=PlanRoutine.catalog(emptyList())
        val schedule=TrainingPlan(emptyMap()).assign(monday.plusDays(7),catalog[0].ref,false)
        val rows=recommendWeek(monday,schedule,true,catalog,emptyList(),emptyList(),TrainingKit().active,emptyList())
        assertEquals(catalog[0].ref,applyChoices(schedule,rows,emptySet()).slot(monday.plusDays(7)))
    }
    @Test fun bridgeLocalDefaultsAndPreviews() {
        val config=LocalBridgeConfig()
        assertFalse(config.enabled);assertFalse(config.bindLan)
        assertEquals(BridgeExposureMode.LOOPBACK,config.exposureMode)
        assertTrue(config.requireApprovalForWrites)
        val demo=config.copy(usernameHandle="example",exposureMode=BridgeExposureMode.CLOUD_DOMAIN)
        assertEquals("", demo.publicMcpUrl)
        assertEquals("", demo.relayGatewayUrl)
        assertFalse(demo.copy(enabled = true).deviceSafe().enabled)
        val legacy = demo.copy(enabled = true, baseDomain = "coremetric.io",
            relayGatewayUrl = "wss://relay.coremetric.io/v1/tunnel/connect").deviceSafe()
        assertFalse(legacy.enabled)
        assertTrue(legacy.relayGatewayUrl.isEmpty())
        val custom = demo.copy(enabled = true, baseDomain = "fitness.example.org", relayGatewayUrl = "wss://relay.example.org/mcp")
        assertEquals(custom, custom.deviceSafe())
        val state = BridgeRuntimeState(isRunning = true, listenerState = BridgeListenerState.RUNNING,
            exposureMode = custom.exposureMode, publicDomain = custom.publicDomain)
        assertFalse(state.remoteReadyFor(custom))
        val ready = state.copy(tunnelStatus = TunnelConnectionStatus.CONNECTED)
        assertTrue(ready.remoteReadyFor(custom))
        assertFalse(ready.remoteReadyFor(custom.copy(enabled = false)))
        assertFalse(ready.remoteReadyFor(custom.copy(usernameHandle = "different")))
        assertFalse(ready.copy(tunnelStatus = TunnelConnectionStatus.ERROR).remoteReadyFor(custom))
        assertFalse(custom.copy(bindLan = true).deviceSafe().enabled)
    }
    @Test fun measureHistoricalGrowthAndVerifyTotals(): Unit = runBlocking {
        val db=database()
        try {
            val dao=db.nutritionDao()
            val item=FoodLogEntity(dateKey=monday.toString(),mealSlot="LUNCH",name="Offline fixture",servingGrams=100.0,
                calories=230.0,proteinG=12.0,carbsG=27.0,fatG=6.0)
            var inserted=0
            for(days in listOf(30,365,1825)){
                (inserted until days).chunked(50).forEach { chunk ->
                    dao.insertFoodLogs(chunk.flatMap { i-> List(12) {item.copy(dateKey=monday.minusDays(i.toLong()).toString())} })
                }
                inserted=days
                val start=monday.minusDays(13).toString()
                val end=monday.toString()
                val unbounded=mutableListOf<Long>();val windowed=mutableListOf<Long>()
                repeat(7) {
                    var a=0.0;var b=0.0
                    val t1=measureNanoTime { a=dao.observeAllFoodLogs().first().filter{it.dateKey>=start}.sumOf{it.calories} }
                    val t2=measureNanoTime { b=dao.observeFoodLogRange(start,end).first().sumOf{it.calories} }
                    assertEquals(14*12*230.0,a,0.01)
                    assertEquals(a,b,0.01)
                    if(it>0) {unbounded.add(t1);windowed.add(t2)}
                }
                fun median(l:List<Long>)=l.sorted().let { (it[2]+it[3])/2e6 }
                println("CHECK days=$days rows="+days*12+" all_ms="+median(unbounded)+" range_ms="+median(windowed))
            }
            val json=BackupRestoreManager.exportFullBackupJson(db)
            println("CHECK full backup bytes "+json.toByteArray().size)
            val dest=database()
            try {
                BackupRestoreManager.restoreFullBackupJson(dest,json)
                assertEquals(21900,dest.nutritionDao().getAllFoodLogsOnce().size)
                println("CHECK full restore rows 21900")
            } finally {dest.close()}
        } finally {db.close()}
    }
}
