package app.rynpace.github.sharedui

import androidx.compose.runtime.remember
import androidx.compose.ui.window.ComposeUIViewController
import app.rynpace.github.shared.platform.DefaultOfflinePlatformBridge
import app.rynpace.github.shared.platform.RynpacePlatformBridge
import app.rynpace.github.shared.store.RynpaceDiaryStore
import platform.UIKit.UIViewController

@Suppress("FunctionName")
fun MainViewController(
    bridge: RynpacePlatformBridge = DefaultOfflinePlatformBridge("iOS"),
): UIViewController = ComposeUIViewController {
    val store = remember { RynpaceDiaryStore() }
    RynpaceSharedApp(store = store, bridge = bridge)
}
