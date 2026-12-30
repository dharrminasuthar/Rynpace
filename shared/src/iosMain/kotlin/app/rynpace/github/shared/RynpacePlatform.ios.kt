package app.rynpace.github.shared

import platform.UIKit.UIDevice

actual fun rynpacePlatformName(): String =
    "${UIDevice.currentDevice.systemName} ${UIDevice.currentDevice.systemVersion}"
