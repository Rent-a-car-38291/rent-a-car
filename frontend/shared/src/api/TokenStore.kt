package com.avans.rentacar.api

import androidx.compose.runtime.Composable

/** Keeps the login token between launches. [save] with null forgets it. */
interface TokenStore {
    fun load(): String?
    fun save(token: String?)
}

/** Forgets the token when the app closes. For tests and previews. */
class MemoryTokenStore(private var token: String? = null) : TokenStore {
    override fun load() = token
    override fun save(token: String?) { this.token = token }
}

/** The device's own safe place: the Android Keystore, the iOS Keychain, or the browser's localStorage. */
@Composable
expect fun rememberTokenStore(): TokenStore
