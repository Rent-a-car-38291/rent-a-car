package com.avans.rentacar.api

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private const val KeyAlias = "login-token"
private const val Transformation = "AES/GCM/NoPadding"

/**
 * The token sits encrypted in the app's private preferences. The AES key lives in the Android Keystore and never
 * leaves it, so a copy of the preferences (a backup, a rooted file dump) is useless without this device.
 */
private class KeystoreTokenStore(context: Context) : TokenStore {
    private val prefs = context.getSharedPreferences("login", Context.MODE_PRIVATE)

    private fun key(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KeyAlias, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(KeyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
    }

    override fun load(): String? {
        val stored = prefs.getString("token", null) ?: return null
        // A key that is gone (restored backup, reset device) just means logging in again.
        return runCatching {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(Transformation)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, 12))
            cipher.doFinal(bytes, 12, bytes.size - 12).decodeToString()
        }.getOrNull()
    }

    override fun save(token: String?) {
        if (token == null) {
            prefs.edit().remove("token").apply()
            return
        }
        val cipher = Cipher.getInstance(Transformation).apply { init(Cipher.ENCRYPT_MODE, key()) }
        // The 12 byte IV goes in front of the encrypted token.
        val bytes = cipher.iv + cipher.doFinal(token.encodeToByteArray())
        prefs.edit().putString("token", Base64.encodeToString(bytes, Base64.NO_WRAP)).apply()
    }
}

@Composable
actual fun rememberTokenStore(): TokenStore {
    val context = LocalContext.current.applicationContext
    return remember { KeystoreTokenStore(context) }
}
