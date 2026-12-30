package app.rynpace.github.data

import app.rynpace.github.data.local.FuelRecordEntity
import org.json.JSONObject
import java.util.UUID

/** One item per normalized name and unit. Never guess volume, piece weights or density. */
internal data class PantryItem(val id: String, val name: String, val unit: String, val amount: Double) {
    init {
        require(id == "stock:" + UUID.fromString(id.removePrefix("stock:")))
        require(name.isNotBlank() && name.length <= 100 && name.none { it in ",;\n\r" })
        require(unit in units && amount in 0.001..1e8)
    }
    val identity get() = name.trim().lowercase() to unit
    fun record() = FuelRecordEntity(id, JSONObject().put("v", 1).put("name", name)
        .put("unit", unit).put("amount", amount).toString())
    companion object {
        val units = listOf("g","ml","pc","cup","oz","tbsp","tsp")
        fun read(key: String, obj: JSONObject): PantryItem {
            require(obj.getInt("v") == 1 && obj.get("name") is String && obj.get("amount") is Number)
            return PantryItem(key, obj.getString("name"), obj.getString("unit"), obj.getDouble("amount"))
        }
    }
}

internal fun List<FuelRecordEntity>.pantry() = filter { it.recordKey.startsWith("stock:") }
    .map { PantryItem.read(it.recordKey, JSONObject(it.payload)) }.sortedBy { it.name.lowercase() }

internal fun stillNeeded(lines: List<ShoppingLine>, stock: List<PantryItem>): List<ShoppingLine> {
    val balances = stock.groupBy { it.identity }.mapValues { (_, rows) -> rows.sumOf { it.amount } }.toMutableMap()
    return lines.mapNotNull { item ->
        val key = item.name.trim().lowercase() to item.unit
        val used = minOf(item.amount, balances[key] ?: 0.0)
        balances[key] = (balances[key] ?: 0.0) - used
        if (item.amount - used > 1e-9) item.copy(amount = item.amount - used) else null
    }
}
