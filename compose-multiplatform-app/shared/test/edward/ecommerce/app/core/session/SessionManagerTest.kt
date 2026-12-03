package edward.ecommerce.app.core.session

import edward.ecommerce.app.core.storage.InMemoryTokenStore
import edward.ecommerce.app.core.storage.SessionTokens
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SessionManagerTest {
    @Test
    fun `refresh rotation replaces access and refresh tokens together`() = runTest {
        val store = InMemoryTokenStore()
        val manager = SessionManager(store)
        val oldTokens = SessionTokens("access-old", "refresh-old", 60, "Bearer")
        val rotatedTokens = SessionTokens("access-new", "refresh-new", 120, "Bearer")
        manager.saveTokens(oldTokens)

        val result = manager.refreshIfCurrent(oldTokens) { refreshToken ->
            assertEquals("refresh-old", refreshToken)
            rotatedTokens
        }

        assertEquals(rotatedTokens, result)
        assertEquals(rotatedTokens, manager.currentTokens())
    }

    @Test
    fun `rejected refresh clears the stored session`() = runTest {
        val store = InMemoryTokenStore()
        val manager = SessionManager(store)
        val tokens = SessionTokens("access", "refresh", 60, "Bearer")
        manager.saveTokens(tokens)

        val result = manager.refreshIfCurrent(tokens) { null }

        assertNull(result)
        assertNull(manager.currentTokens())
    }

    @Test
    fun `stale unauthorized response reuses the already rotated session`() = runTest {
        val store = InMemoryTokenStore()
        val manager = SessionManager(store)
        val oldTokens = SessionTokens("access-old", "refresh-old", 60, "Bearer")
        val rotatedTokens = SessionTokens("access-new", "refresh-new", 120, "Bearer")
        manager.saveTokens(rotatedTokens)

        val result = manager.refreshIfCurrent(oldTokens) { error("Refresh must not be repeated") }

        assertEquals(rotatedTokens, result)
        assertEquals(rotatedTokens, manager.currentTokens())
    }
}