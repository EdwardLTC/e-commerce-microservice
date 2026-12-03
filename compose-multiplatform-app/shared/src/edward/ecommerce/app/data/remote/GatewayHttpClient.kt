package edward.ecommerce.app.data.remote

import edward.ecommerce.app.core.network.createPlatformHttpClient
import edward.ecommerce.app.core.network.gatewayBaseUrl
import edward.ecommerce.app.core.network.isUnauthorized
import edward.ecommerce.app.core.network.toGatewayException
import edward.ecommerce.app.core.session.SessionManager
import edward.ecommerce.app.core.storage.SessionTokens
import io.ktor.client.HttpClient
import io.ktor.client.request.accept
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.http.takeFrom
import io.ktor.client.statement.bodyAsText
import io.ktor.client.request.url
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

class GatewayHttpClient(
    private val sessionManager: SessionManager,
    private val baseUrl: String = gatewayBaseUrl(),
    private val httpClient: HttpClient = createPlatformHttpClient(),
) {
    suspend fun request(
        path: String,
        method: HttpMethod = HttpMethod.Get,
        body: String? = null,
        authenticated: Boolean = true,
    ): HttpResponse {
        val observedTokens = if (authenticated) sessionManager.currentTokens() else null
        val response = send(path, method, body, observedTokens?.accessToken)
        if (!isUnauthorized(response.status) || !authenticated || observedTokens == null) {
            return response.requireSuccess()
        }

        val refreshedTokens = sessionManager.refreshIfCurrent(observedTokens, ::refreshSession)
            ?: throw response.toGatewayException()
        return send(path, method, body, refreshedTokens.accessToken).requireSuccess()
    }

    private suspend fun send(
        path: String,
        method: HttpMethod,
        body: String?,
        accessToken: String?,
    ): HttpResponse = httpClient.request {
        this.method = method
        url {
            takeFrom(baseUrl.trimEnd('/') + "/" + path.trimStart('/'))
        }
        accept(ContentType.Application.Json)
        if (body != null) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        if (accessToken != null) header("Authorization", "Bearer $accessToken")
    }

    private suspend fun refreshSession(refreshToken: String): SessionTokens? {
        val body = JsonObject(mapOf("refresh_token" to JsonPrimitive(refreshToken))).toString()
        val response = send("/auth/refresh", HttpMethod.Post, body, null)
        if (response.status == HttpStatusCode.Unauthorized) return null
        response.requireSuccess()
        val values = Json.parseToJsonElement(response.bodyAsText()).jsonObject
        return SessionTokens(
            accessToken = values.getValue("access_token").jsonPrimitive.content,
            refreshToken = values.getValue("refresh_token").jsonPrimitive.content,
            expiresIn = values.getValue("expires_in").jsonPrimitive.longOrNull ?: 0L,
            tokenType = values.getValue("token_type").jsonPrimitive.content,
        )
    }

    private suspend fun HttpResponse.requireSuccess(): HttpResponse =
        if (status.isSuccess()) this else throw toGatewayException()
}