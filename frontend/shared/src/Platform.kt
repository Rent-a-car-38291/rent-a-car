package com.avans.rentacar

import androidx.compose.runtime.Composable

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform

/** True when the person turned animations off (Android), Reduce Motion on (iOS) or prefers-reduced-motion (web). */
@Composable
expect fun prefersReducedMotion(): Boolean

/** Where the API runs by default on this platform: the local API on an emulator or simulator, Azure on a real phone. */
expect fun defaultServerUrl(): String

/** The API deployed on Azure, see docs/deployment.md. */
const val AZURE_API_URL = "https://rentacar-api-3691a5.azurewebsites.net"
