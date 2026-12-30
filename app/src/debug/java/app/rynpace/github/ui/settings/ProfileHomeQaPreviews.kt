package app.rynpace.github.ui.settings

import android.content.res.Configuration
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.rynpace.github.data.preferences.UserPreferences
import app.rynpace.github.ui.theme.CoreMetricTheme

@Preview(name = "Profile Home Light 360dp", widthDp = 360, heightDp = 1200, showBackground = true)
@Preview(name = "Profile Home Dark 360dp", widthDp = 360, heightDp = 1200, showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Profile Home Light 200% Font", widthDp = 360, heightDp = 1600, fontScale = 2.0f, showBackground = true)
@Composable
fun ProfileHomeQaPreview() {
    CoreMetricTheme(darkTheme = isSystemInDarkTheme(), dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.background) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                ProfileHomeContent(
                    prefs = UserPreferences(displayName = "Alex S."),
                    kit = {},
                    details = {},
                    section = {},
                    family = {}
                )
            }
        }
    }
}
