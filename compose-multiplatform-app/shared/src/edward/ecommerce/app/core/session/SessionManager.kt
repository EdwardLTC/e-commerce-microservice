package edward.ecommerce.app.core.session

import edward.ecommerce.app.core.storage.SecureTokenStore
import edward.ecommerce.app.core.storage.SessionTokens
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class SessionManager(private val tokenStore: SecureTokenStore) {
    private val refreshMutex = Mutex()

    suspend fun currentTokens(): SessionTokens? = tokenStore.read()

    suspend fun saveTokens(tokens: SessionTokens) {
        refreshMutex.withLock { tokenStore.write(tokens) }
    }

    suspend fun clear() {
        refreshMutex.withLock { tokenStore.clear() }
    }

    suspend fun refreshIfCurrent(
        observedTokens: SessionTokens,
        refresh: suspend (refreshToken: String) -> SessionTokens?,
    ): SessionTokens? = refreshMutex.withLock {
        val latestTokens = tokenStore.read() ?: return@withLock null
        if (latestTokens != observedTokens) return@withLock latestTokens

        val rotatedTokens = refresh(latestTokens.refreshToken)
        if (rotatedTokens == null) {
            tokenStore.clear()
        } else {
            tokenStore.write(rotatedTokens)
        }
        rotatedTokens
    }
}