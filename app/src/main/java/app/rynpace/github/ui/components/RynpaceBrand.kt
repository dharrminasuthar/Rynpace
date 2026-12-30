package app.rynpace.github.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.rynpace.github.R
import app.rynpace.github.ui.theme.DarkCanvas
import app.rynpace.github.ui.theme.DarkInk

@Composable
fun RynpaceMark(modifier: Modifier = Modifier) {
    BoundedDrawableImage(
        resId = R.drawable.img_launcher_coremetric_logo,
        contentDescription = null,
        modifier = modifier.clip(RoundedCornerShape(25)),
        contentScale = ContentScale.Fit,
        preferRgb565 = false,
        placeholderColor = Color.Transparent
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RynpaceBrand(modifier: Modifier = Modifier, ink: Color = MaterialTheme.colorScheme.onBackground) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val description = stringResource(R.string.rynpace_logo)
    BoxWithConstraints(modifier) {
        val showName = maxWidth >= 122.dp
        Row(
            Modifier.clip(RoundedCornerShape(14.dp))
                .clickable(role = Role.Button) { expanded = true }
                .semantics { contentDescription = description }.testTag("rynpace_brand"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            RynpaceMark(Modifier.size(48.dp))
            if (showName) {
                Icon(
                    painterResource(R.drawable.rynpace_wordmark),
                    contentDescription = null,
                    tint = ink,
                    modifier = Modifier.widthIn(max = 127.dp).aspectRatio(332f / 48f)
                )
            }
        }
    }
    if (expanded) {
        ModalBottomSheet(
            onDismissRequest = { expanded = false },
            containerColor = DarkCanvas,
            contentColor = DarkInk
        ) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                Column(
                    modifier = Modifier.widthIn(max = 340.dp).padding(bottom = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    RynpaceMark(Modifier.heightIn(max = 280.dp).aspectRatio(1f))
                    Icon(painterResource(R.drawable.rynpace_wordmark), stringResource(R.string.app_name),
                        tint = DarkInk, modifier = Modifier.fillMaxWidth(.76f).aspectRatio(332f / 48f))
                }
                IconButton(onClick = { expanded = false }, modifier = Modifier.align(Alignment.TopEnd)
                    .testTag("rynpace_close_brand")) {
                    Icon(Icons.Default.Close, stringResource(R.string.ui_dismiss))
                }
            }
        }
    }
}
