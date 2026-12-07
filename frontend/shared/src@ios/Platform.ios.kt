package com.avans.rentacar

import androidx.compose.runtime.Composable
import platform.Foundation.NSProcessInfo
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIDevice

class IOSPlatform : Platform {
    override val name: String = UIDevice.currentDevice.systemName() + " " + UIDevice.currentDevice.systemVersion
}

actual fun getPlatform(): Platform = IOSPlatform()

@Composable
actual fun prefersReducedMotion(): Boolean = UIAccessibilityIsReduceMotionEnabled()

// The iOS simulator shares this computer's network. A real iPhone uses the API on Azure.
actual fun defaultServerUrl(): String =
    if (NSProcessInfo.processInfo.environment["SIMULATOR_DEVICE_NAME"] != null) "http://localhost:8080" else AZURE_API_URL
