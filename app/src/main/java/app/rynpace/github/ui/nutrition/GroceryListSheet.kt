package app.rynpace.github.ui.nutrition

import app.rynpace.github.data.displaySource

import app.rynpace.github.ui.confirmRemoval
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.CoreMetricDomain
import app.rynpace.github.data.local.GroceryItemEntity
import app.rynpace.github.ui.theme.ProteinEmerald

@Composable
fun GroceryListSheet(
    items: List<GroceryItemEntity>,
    onAddItem: (name: String, quantity: String, aisle: String?) -> Unit,
    onToggleChecked: (Long, Boolean) -> Unit,
    onDeleteItem: (Long) -> Unit,
    onClearChecked: () -> Unit,
    onAutoGenerate: () -> Unit
) {
    var reviewSources by remember { mutableStateOf(false) }
    if (reviewSources) AlertDialog(
        onDismissRequest = { reviewSources = false },
        title = { Text("Add to your personal grocery list?") },
        text = { Text("Copy ingredients from saved recipes and all local family groups. This list stays on this device. Later edits do not sync.") },
        confirmButton = { TextButton(onClick = {
            if (reviewSources) { reviewSources = false; onAutoGenerate() }
        }) { Text("Copy ingredients") } },
        dismissButton = { TextButton(onClick = { reviewSources = false }) { Text("Cancel") } }
    )
    val context = LocalContext.current
    var itemName by remember { mutableStateOf("") }
    var quantity by remember { mutableStateOf("") }
    var selectedAisle by remember { mutableStateOf("Auto") }

    val grouped = remember(items) {
        items.groupBy { it.aisle }.toSortedMap()
    }
    val checkedCount = remember(items) { items.count { it.checked } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.ShoppingCart, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text("Smart Grocery List", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = "${items.size - checkedCount} remaining • grouped by aisle",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (items.isNotEmpty()) {
                IconButton(
                    onClick = {
                        val text = buildString {
                            appendLine("Rynpace Grocery List:")
                            grouped.forEach { (aisle, aisleItems) ->
                                appendLine("\n[$aisle]")
                                aisleItems.forEach { entry ->
                                    val mark = if (entry.checked) "[x]" else "[ ]"
                                    val qty = if (entry.quantityLabel.isNotBlank()) " (${entry.quantityLabel})" else ""
                                    appendLine("$mark ${entry.name}$qty")
                                }
                            }
                        }
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(Intent.createChooser(intent, "Share Grocery List"))
                    }
                ) {
                    Icon(Icons.Default.Share, contentDescription = "Share grocery list")
                }
            }
        }

        // Auto-generate from Weekly Meal Plans & Saved Recipes
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = { reviewSources = true },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("auto_generate_groceries_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Auto-Fill from Plans & Recipes", style = MaterialTheme.typography.labelMedium)
            }
            if (checkedCount > 0) {
                OutlinedButton(
                    onClick = confirmRemoval(items.filter { it.checked }.map { it.id },
                        "${items.count { it.checked }} checked groceries", "Unchecked items and recipes stay unchanged.", onClearChecked),
                    modifier = Modifier.height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Clear ($checkedCount)")
                }
            }
        }

        // Quick Add Item Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = itemName,
                onValueChange = { itemName = it },
                placeholder = { Text("Add item (e.g. Chicken 1kg)") },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("grocery_item_input"),
                shape = RoundedCornerShape(12.dp)
            )
            OutlinedTextField(
                value = quantity,
                onValueChange = { quantity = it },
                placeholder = { Text("Qty") },
                singleLine = true,
                modifier = Modifier.width(82.dp),
                shape = RoundedCornerShape(12.dp)
            )
            Button(
                onClick = {
                    if (itemName.isNotBlank()) {
                        onAddItem(
                            itemName,
                            quantity,
                            if (selectedAisle == "Auto") null else selectedAisle
                        )
                        itemName = ""
                        quantity = ""
                    }
                },
                enabled = itemName.isNotBlank(),
                modifier = Modifier
                    .height(52.dp)
                    .testTag("add_grocery_button"),
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add grocery item")
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val aisleOptions = listOf("Auto") + CoreMetricDomain.groceryAisles
            items(aisleOptions) { aisle ->
                FilterChip(
                    selected = selectedAisle == aisle,
                    onClick = { selectedAisle = aisle },
                    label = { Text(aisle) }
                )
            }
        }

        if (items.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Text(
                    text = "Your grocery list is empty. Add items above or tap Auto-Fill to pull ingredients from your Saved Recipes and Family Meal Plans.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                grouped.forEach { (aisle, aisleItems) ->
                    Text(
                        text = aisle,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    aisleItems.forEach { entry ->
                        val meta = listOfNotNull(
                            entry.quantityLabel.takeIf { it.isNotBlank() },
                            entry.displaySource().takeIf { it != "Manual" }
                        ).joinToString(" • ")
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (entry.checked) 0.25f else 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .toggleable(
                                            value = entry.checked,
                                            role = Role.Checkbox,
                                            onValueChange = { nextChecked ->
                                                onToggleChecked(entry.id, nextChecked)
                                            }
                                        )
                                        .semantics(mergeDescendants = true) {}
                                        .padding(horizontal = 8.dp, vertical = 6.dp)
                                        .testTag("grocery_item_toggle_${entry.id}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (entry.checked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                        contentDescription = null,
                                        tint = if (entry.checked) ProteinEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = entry.name,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                textDecoration = if (entry.checked) TextDecoration.LineThrough else TextDecoration.None
                                            ),
                                            color = if (entry.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                                        )
                                        if (meta.isNotBlank()) {
                                            Text(
                                                text = meta,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = confirmRemoval(entry.id, "${entry.name} · ${entry.quantityLabel}") { onDeleteItem(entry.id) },
                                    modifier = Modifier.testTag("grocery_item_delete_${entry.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Remove ${entry.name}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
