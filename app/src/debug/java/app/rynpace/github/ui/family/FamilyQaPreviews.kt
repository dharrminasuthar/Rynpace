package app.rynpace.github.ui.family

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.MealSlot
import app.rynpace.github.data.local.FamilyGroupEntity
import app.rynpace.github.data.local.FamilyMemberEntity
import app.rynpace.github.data.local.SharedMealPlanEntity
import app.rynpace.github.data.local.SharedWorkoutGoalEntity
import app.rynpace.github.ui.theme.CoreMetricTheme

@Preview(name = "Family Zero State Light 360dp", widthDp = 360, showBackground = true)
@Preview(name = "Family Zero State Dark 360dp", widthDp = 360, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Family Zero State Light 200% Font", widthDp = 360, fontScale = 2.0f, showBackground = true)
@Composable
fun FamilyZeroStateQaPreview() {
    CoreMetricTheme(darkTheme = isSystemInDarkTheme(), dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                FamilyZeroStateCard(
                    onCreateClick = {},
                    onJoinClick = {},
                    onImportPackClick = {}
                )
            }
        }
    }
}

@Preview(name = "Family Household Light 360dp", widthDp = 360, heightDp = 1100, showBackground = true)
@Preview(name = "Family Household Dark 360dp", widthDp = 360, heightDp = 1100, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Family Household Light 200% Font", widthDp = 360, heightDp = 1400, fontScale = 2.0f, showBackground = true)
@Composable
fun FamilyHouseholdQaPreview() {
    val group = FamilyGroupEntity(
        id = 1L,
        name = "Oakwood Household",
        inviteCode = "RYN-4821",
        createdBy = "Alex"
    )
    val members = listOf(
        FamilyMemberEntity(id = 1L, groupId = 1L, displayName = "Alex", role = "Host", isActiveProfile = true),
        FamilyMemberEntity(id = 2L, groupId = 1L, displayName = "Maya", role = "Member", isActiveProfile = false)
    )
    val mealPlan = SharedMealPlanEntity(
        id = 1L,
        groupId = 1L,
        dayOfWeek = "Mon",
        mealSlot = MealSlot.DINNER.key,
        title = "Grilled Salmon & Quinoa Bowl",
        description = "Lemon herb salmon, roasted broccoli, and avocado.",
        calories = 640,
        proteinG = 46,
        carbsG = 54,
        fatG = 24,
        updatedByName = "Maya"
    )
    val goal = SharedWorkoutGoalEntity(
        id = 1L,
        groupId = 1L,
        title = "Weekly Running Mileage",
        category = "CARDIO",
        targetValue = 30.0,
        currentValue = 22.5,
        unit = "km",
        assignedToName = "Everyone",
        completed = false,
        updatedByName = "Alex"
    )
    CoreMetricTheme(darkTheme = isSystemInDarkTheme(), dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FamilyGroupHeaderCard(
                    group = group,
                    members = members,
                    onCopyCode = {},
                    onShareCode = {},
                    onExportPackClick = {},
                    onImportPackClick = {},
                    onSwitchMember = {},
                    onRemove = {},
                    onAddMemberClick = {},
                    onJoinAnotherClick = {},
                    onCreateAnotherClick = {},
                    onManageGroupClick = {}
                )
                SharedMealPlanCard(
                    plan = mealPlan,
                    onEdit = {},
                    onDelete = {}
                )
                SharedWorkoutGoalCard(
                    goal = goal,
                    onIncrement = {},
                    onToggleComplete = {},
                    onEdit = {},
                    onDelete = {}
                )
            }
        }
    }
}
