package app.rynpace.github.sharedui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.rynpace.github.shared.store.RynpaceDiaryStore
import app.rynpace.github.sharedui.screens.FuelTab
import app.rynpace.github.sharedui.screens.SettingsTab
import app.rynpace.github.sharedui.screens.StatsTab
import app.rynpace.github.sharedui.screens.TodayTab
import app.rynpace.github.sharedui.screens.TrainTab
import app.rynpace.github.sharedui.theme.LocalRynpaceColors
import app.rynpace.github.sharedui.theme.RynpaceSharedTheme

private enum class SharedTab(val label: String) {
    TODAY("Today"),
    TRAIN("Train"),
    FUEL("Fuel"),
    STATS("Stats"),
    SETTINGS("Settings"),
}

/**
 * Shared 100%-Kotlin Compose Multiplatform Rynpace application root running on Android & iOS.
 */
@Composable
fun RynpaceSharedApp(store: RynpaceDiaryStore) {
    val state by store.state.collectAsState()
    var activeTab by rememberSaveable { mutableStateOf(SharedTab.TODAY) }

    RynpaceSharedTheme(darkTheme = state.darkTheme) {
        val c = LocalRynpaceColors.current
        Scaffold(
            modifier = Modifier.fillMaxSize().background(c.canvas).statusBarsPadding(),
            containerColor = c.canvas,
            bottomBar = {
                Surface(
                    color = c.surface,
                    border = BorderStroke(1.dp, c.border),
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SharedTab.entries.forEach { tab ->
                            val selected = tab == activeTab
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { activeTab = tab }
                                    .padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(if (selected) 24.dp else 0.dp)
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(c.plasma),
                                )
                                Text(
                                    text = tab.label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                                    color = if (selected) c.plasma else c.inkSecondary,
                                    modifier = Modifier.padding(top = 4.dp),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                when (activeTab) {
                    SharedTab.TODAY -> TodayTab(
                        state = state,
                        store = store,
                        onJumpToTrain = { activeTab = SharedTab.TRAIN },
                        onJumpToFuel = { activeTab = SharedTab.FUEL },
                    )
                    SharedTab.TRAIN -> TrainTab(state = state, store = store)
                    SharedTab.FUEL -> FuelTab(state = state, store = store)
                    SharedTab.STATS -> StatsTab(state = state, store = store)
                    SharedTab.SETTINGS -> SettingsTab(state = state, store = store)
                }
            }
        }
    }
}
