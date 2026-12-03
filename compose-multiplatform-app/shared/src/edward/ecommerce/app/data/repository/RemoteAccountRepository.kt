package edward.ecommerce.app.data.repository

import edward.ecommerce.app.data.remote.GatewayHttpClient
import edward.ecommerce.app.core.session.SessionManager
import edward.ecommerce.app.data.remote.toCustomerProfile
import edward.ecommerce.app.data.remote.toSessionTokenResponse
import edward.ecommerce.app.domain.model.CustomerProfile
import edward.ecommerce.app.domain.repository.AccountRepository
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpMethod
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class RemoteAccountRepository(
    private val gateway: GatewayHttpClient,
    private val sessionManager: SessionManager,
) : AccountRepository {
    override suspend fun register(name: String, email: String, password: String): CustomerProfile {
        val body = jsonBody("name" to name, "email" to email, "password" to password)
        return gateway.request("/auth/register", HttpMethod.Post, body, authenticated = false)
            .bodyAsText()
            .toCustomerProfile()
    }

    override suspend fun login(email: String, password: String): CustomerProfile {
        val body = jsonBody("email" to email, "password" to password)
        val tokenResponse = gateway.request("/auth/login", HttpMethod.Post, body, authenticated = false)
            .bodyAsText()
            .toSessionTokenResponse()
        sessionManager.saveTokens(tokenResponse)
        return currentProfile() ?: error("The gateway did not return the signed-in profile")
    }

    override suspend fun currentProfile(): CustomerProfile? {
        if (sessionManager.currentTokens() == null) return null
        return gateway.request("/users/me").bodyAsText().toCustomerProfile()
    }

    override suspend fun logout() {
        try {
            if (sessionManager.currentTokens() != null) gateway.request("/auth/logout", HttpMethod.Post)
        } finally {
            sessionManager.clear()
        }
    }

    private fun jsonBody(vararg values: Pair<String, String>): String =
        JsonObject(values.associate { (key, value) -> key to JsonPrimitive(value) }).toString()
}