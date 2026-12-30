package app.rynpace.github.sharedui

import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import app.rynpace.github.shared.store.RynpaceDiaryStore
import platform.UIKit.UIViewController

@Suppress("FunctionName")
fun MainViewController(): UIViewController = ComposeUIViewController {
    val store = remember { RynpaceDiaryStore() }
    RynpaceSharedApp(store = store)
}
