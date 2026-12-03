@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package edward.ecommerce.app.core.storage

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.cstr
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.cinterop.MemScope
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFDataRefVar
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

actual fun createPlatformTokenStore(context: Any?): SecureTokenStore = IosKeychainTokenStore()

private class IosKeychainTokenStore : SecureTokenStore {
    override suspend fun read(): SessionTokens? = readValue()?.toSessionTokens()

    override suspend fun write(tokens: SessionTokens) {
        writeValue(tokens.toJson())
    }

    override suspend fun clear() {
        val status = withBaseQuery { query -> SecItemDelete(query) }
        check(status == errSecSuccess || status == errSecItemNotFound) {
            "Unable to clear Keychain session ($status)"
        }
    }

    private fun readValue(): String? = withBaseQuery { query ->
        CFDictionarySetValue(query, kSecReturnData, kCFBooleanTrue)
        CFDictionarySetValue(query, kSecMatchLimit, kSecMatchLimitOne)
        val result = alloc<CFDataRefVar>()
        val status = SecItemCopyMatching(query, result.ptr.reinterpret<CFTypeRefVar>())
        if (status == errSecItemNotFound) return@withBaseQuery null
        check(status == errSecSuccess) { "Unable to read Keychain session ($status)" }
        val data = result.value ?: return@withBaseQuery null
        val bytes = CFDataGetBytePtr(data)?.reinterpret<ByteVar>() ?: return@withBaseQuery null
        val value = ByteArray(CFDataGetLength(data).toInt()) { index -> bytes[index] }.decodeToString()
        CFRelease(data)
        value
    }

    private fun writeValue(value: String) {
        val encoded = value.encodeToByteArray()
        val status = encoded.usePinned { pinnedBytes ->
            val data = CFDataCreate(
                kCFAllocatorDefault,
                pinnedBytes.addressOf(0).reinterpret<UByteVar>(),
                encoded.size.toLong(),
            )
                ?: error("Unable to encode Keychain session")
            try {
                withBaseQuery { query ->
                    val attributes = CFDictionaryCreateMutable(kCFAllocatorDefault, 1, null, null)
                        ?: error("Unable to create Keychain attributes")
                    CFDictionarySetValue(attributes, kSecValueData, data)
                    val updateStatus = SecItemUpdate(query, attributes)
                    CFRelease(attributes)
                    if (updateStatus == errSecItemNotFound) {
                        CFDictionarySetValue(query, kSecValueData, data)
                        CFDictionarySetValue(query, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
                        SecItemAdd(query, null)
                    } else {
                        updateStatus
                    }
                }
            } finally {
                CFRelease(data)
            }
        }
        check(status == errSecSuccess) { "Unable to save Keychain session ($status)" }
    }

    private fun <T> withBaseQuery(block: MemScope.(CFMutableDictionaryRef) -> T): T = memScoped {
        val service = CFStringCreateWithCString(
            kCFAllocatorDefault,
            SERVICE.cstr.ptr,
            kCFStringEncodingUTF8,
        ) ?: error("Unable to create Keychain service identifier")
        val account = CFStringCreateWithCString(
            kCFAllocatorDefault,
            ACCOUNT.cstr.ptr,
            kCFStringEncodingUTF8,
        ) ?: error("Unable to create Keychain account identifier")
        val query = CFDictionaryCreateMutable(kCFAllocatorDefault, 4, null, null)
            ?: error("Unable to create Keychain query")
        CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
        CFDictionarySetValue(query, kSecAttrService, service)
        CFDictionarySetValue(query, kSecAttrAccount, account)
        try {
            block(query)
        } finally {
            CFRelease(query)
            CFRelease(service)
            CFRelease(account)
        }
    }

    private companion object {
        const val SERVICE = "edward.ecommerce.app.session"
        const val ACCOUNT = "tokens"
    }
}