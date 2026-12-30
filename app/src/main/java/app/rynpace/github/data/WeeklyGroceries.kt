package app.rynpace.github.data

import app.rynpace.github.data.local.GroceryItemEntity
import java.time.LocalDate

internal data class GroceryChange(val before: GroceryItemEntity?, val after: GroceryItemEntity?) {
    val description: String get() = when {
        before == null -> "Add ${requireNotNull(after).name} · ${after.quantityLabel}"
        after == null -> "Remove ${before.name} · ${before.quantityLabel}"
        else -> "Update ${before.name} · ${before.quantityLabel} → ${after.quantityLabel}"
    }
}

// Keep a readable original value in the existing, backed-up origin field. A user edit breaks
// the match and transfers ownership to the user. Legacy rows have only the week prefix.
private const val ORIGINAL = " · Original "
internal fun GroceryItemEntity.displaySource(): String =
    if (sourceLabel.startsWith("Weekly plan · ")) sourceLabel.substringBefore(ORIGINAL) else sourceLabel

private fun origin(week: String, name: String, quantity: String) = "$week$ORIGINAL$quantity $name"
private fun key(name: String, unit: String) = name.trim().lowercase() to unit.trim().lowercase()

internal fun weeklyGroceryChanges(
    start: LocalDate, desired: List<ShoppingLine>, current: List<GroceryItemEntity>
): List<GroceryChange> {
    val week = "Weekly plan · $start"
    val pending = desired.associateByTo(linkedMapOf()) { key(it.name, it.unit) }
    val owned = current.filter { it.displaySource() == week }.sortedBy { it.id }
    val changes = mutableListOf<GroceryChange>()
    val generated = owned.filter { row ->
        val unchanged = row.sourceLabel == week ||
            row.sourceLabel == origin(week, row.name, row.quantityLabel)
        if (row.checked || !unchanged) {
            pending.remove(key(row.name, row.quantityLabel.substringAfter(' ')))
            false
        } else true
    }
    for (row in generated) {
        val match = pending.remove(key(row.name, row.quantityLabel.substringAfter(' ')))
        if (match == null) {
            changes += GroceryChange(row, null)
        } else if (match.quantity != row.quantityLabel) {
            changes += GroceryChange(row, row.copy(
                quantityLabel = match.quantity, sourceLabel = origin(week, row.name, match.quantity)
            ))
        }
    }
    for (item in pending.values) {
        if (current.any { it.sourceLabel == "Manual" && !it.checked &&
                it.name.equals(item.name, true) && it.quantityLabel == item.quantity }) continue
        changes += GroceryChange(null, GroceryItemEntity(
            name = item.name, quantityLabel = item.quantity, createdAtEpochMs = 0,
            aisle = CoreMetricDomain.classifyGroceryAisle(item.name),
            sourceLabel = origin(week, item.name, item.quantity)
        ))
    }
    return changes
}
