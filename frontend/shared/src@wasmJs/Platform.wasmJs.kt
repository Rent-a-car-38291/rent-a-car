package com.avans.rentacar

import androidx.compose.runtime.Composable
import kotlinx.browser.window

class WasmPlatform : Platform {
    override val name: String = "Web with Kotlin/Wasm"
}

actual fun getPlatform(): Platform = WasmPlatform()

@Composable
actual fun prefersReducedMotion(): Boolean = window.matchMedia("(prefers-reduced-motion: reduce)").matches

// Hosted (https), the API itself serves the portal. Locally, the API runs on port 8080 of the machine that serves it.
actual fun defaultServerUrl(): String =
    if (window.location.protocol == "https:") window.location.origin else "http://${window.location.hostname}:8080"
