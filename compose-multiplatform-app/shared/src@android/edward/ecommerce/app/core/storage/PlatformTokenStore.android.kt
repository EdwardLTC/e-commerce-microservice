package edward.ecommerce.app.core.storage

import android.content.Context
import android.util.Base64
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

actual fun createPlatformTokenStore(context: Any?): SecureTokenStore =
    AndroidSecureTokenStore(requireNotNull(context as? Context) { "Android Context is required" })

private class AndroidSecureTokenStore(context: Context) : SecureTokenStore {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    override suspend fun read(): SessionTokens? {
        val encoded = preferences.getString(TOKENS_KEY, null) ?: return null
        val encrypted = Base64.decode(encoded, Base64.NO_WRAP)
        val initializationVector = encrypted.copyOfRange(0, GCM_IV_LENGTH)
        val ciphertext = encrypted.copyOfRange(GCM_IV_LENGTH, encrypted.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, encryptionKey(), GCMParameterSpec(GCM_TAG_LENGTH, initializationVector))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8).toSessionTokens()
    }

    override suspend fun write(tokens: SessionTokens) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey())
        val ciphertext = cipher.doFinal(tokens.toJson().toByteArray(Charsets.UTF_8))
        val encrypted = cipher.iv + ciphertext
        check(preferences.edit().putString(TOKENS_KEY, Base64.encodeToString(encrypted, Base64.NO_WRAP)).commit()) {
            "Unable to persist encrypted session tokens"
        }
    }

    override suspend fun clear() {
        check(preferences.edit().remove(TOKENS_KEY).commit()) { "Unable to clear session tokens" }
    }

    private fun encryptionKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        if (!keyStore.containsAlias(KEY_ALIAS)) {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
            generator.init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build(),
            )
            generator.generateKey()
        }
        return keyStore.getKey(KEY_ALIAS, null) as SecretKey
    }

    private companion object {
        const val PREFERENCES_NAME = "ecommerce_secure_session"
        const val TOKENS_KEY = "encrypted_tokens"
        const val KEY_ALIAS = "ecommerce_session_aes"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_LENGTH = 12
        const val GCM_TAG_LENGTH = 128
    }
}