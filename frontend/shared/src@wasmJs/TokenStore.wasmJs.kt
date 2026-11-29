package com.avans.rentacar.api

import androidx.compose.runtime.Composable
import kotlinx.browser.localStorage

/**
 * A browser has no secure storage that survives a restart, so the token sits in localStorage.
 * shortcut: a script injected into the portal's page could read it; an HttpOnly cookie from the API would close that, it needs the API to set and accept cookies.
 */
private object LocalStorageTokenStore : TokenStore {
    override fun load(): String? = localStorage.getItem("token")
    override fun save(token: String?) = if (token == null) localStorage.removeItem("token") else localStorage.setItem("token", token)
}

@Composable
actual fun rememberTokenStore(): TokenStore = LocalStorageTokenStore
