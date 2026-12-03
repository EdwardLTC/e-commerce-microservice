package edward.ecommerce.app.core.storage

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

data class SessionTokens(
    val accessToken: String,
    val refreshToken: String,
    val expiresIn: Long,
    val tokenType: String,
)

interface SecureTokenStore {
    suspend fun read(): SessionTokens?
    suspend fun write(tokens: SessionTokens)
    suspend fun clear()
}

class InMemoryTokenStore : SecureTokenStore {
    private var tokens: SessionTokens? = null

    override suspend fun read(): SessionTokens? = tokens

    override suspend fun write(tokens: SessionTokens) {
        this.tokens = tokens
    }

    override suspend fun clear() {
        tokens = null
    }
}

expect fun createPlatformTokenStore(context: Any? = null): SecureTokenStore

internal fun SessionTokens.toJson(): String = JsonObject(
    mapOf(
        "access_token" to JsonPrimitive(accessToken),
        "refresh_token" to JsonPrimitive(refreshToken),
        "expires_in" to JsonPrimitive(expiresIn),
        "token_type" to JsonPrimitive(tokenType),
    ),
).toString()

internal fun String.toSessionTokens(): SessionTokens {
    val values = Json.parseToJsonElement(this).jsonObject
    return SessionTokens(
        accessToken = values.getValue("access_token").jsonPrimitive.content,
        refreshToken = values.getValue("refresh_token").jsonPrimitive.content,
        expiresIn = values.getValue("expires_in").jsonPrimitive.longOrNull ?: 0L,
        tokenType = values.getValue("token_type").jsonPrimitive.content,
    )
}