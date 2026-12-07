package com.avans.rentacar.api

import androidx.compose.runtime.Composable
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/** The token is a generic password in the iOS Keychain, only readable on this device after the first unlock. */
@OptIn(ExperimentalForeignApi::class)
private object KeychainTokenStore : TokenStore {
    private val service = CFBridgingRetain("com.avans.rentacar.token")

    private fun query(vararg extra: Pair<CFStringRef?, CFTypeRef?>): CFMutableDictionaryRef? =
        CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr).also {
            CFDictionarySetValue(it, kSecClass, kSecClassGenericPassword)
            CFDictionarySetValue(it, kSecAttrService, service)
            for ((key, value) in extra) CFDictionarySetValue(it, key, value)
        }

    override fun load(): String? = memScoped {
        val query = query(kSecReturnData to kCFBooleanTrue, kSecMatchLimit to kSecMatchLimitOne)
        val result = alloc<CFTypeRefVar>()
        val status = SecItemCopyMatching(query, result.ptr)
        CFRelease(query)
        if (status != errSecSuccess) return null
        val data = CFBridgingRelease(result.value) as NSData
        NSString.create(data, NSUTF8StringEncoding)?.toString()
    }

    override fun save(token: String?) {
        val existing = query()
        SecItemDelete(existing)
        CFRelease(existing)
        if (token == null) return
        @Suppress("CAST_NEVER_SUCCEEDS")
        val data = CFBridgingRetain((token as NSString).dataUsingEncoding(NSUTF8StringEncoding))
        val add = query(kSecValueData to data, kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
        SecItemAdd(add, null)
        CFRelease(add)
        CFRelease(data)
    }
}

@Composable
actual fun rememberTokenStore(): TokenStore = KeychainTokenStore
