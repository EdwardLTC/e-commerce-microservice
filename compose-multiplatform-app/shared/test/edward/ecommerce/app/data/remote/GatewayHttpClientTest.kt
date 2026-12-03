package edward.ecommerce.app.data.remote

import edward.ecommerce.app.core.network.GatewayException
import edward.ecommerce.app.core.session.SessionManager
import edward.ecommerce.app.core.storage.InMemoryTokenStore
import edward.ecommerce.app.core.storage.SessionTokens
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class GatewayHttpClientTest {
    @Test
    fun `authenticated request includes bearer token`() = runTest {
        val manager = SessionManager(InMemoryTokenStore())
        manager.saveTokens(SessionTokens("access", "refresh", 60, "Bearer"))
        var authorization: String? = null
        val client = HttpClient(MockEngine { request ->
            authorization = request.headers[HttpHeaders.Authorization]
            respond("[]", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        })

        try {
            val response = GatewayHttpClient(manager, "http://gateway.test", client).request("/products")

            assertEquals("[]", response.bodyAsText())
            assertEquals("Bearer access", authorization)
        } finally {
            client.close()
        }
    }

    @Test
    fun `unauthorized request rotates tokens and retries only once`() = runTest {
        val manager = SessionManager(InMemoryTokenStore())
        val oldTokens = SessionTokens("access-old", "refresh-old", 60, "Bearer")
        val rotatedTokens = SessionTokens("access-new", "refresh-new", 120, "Bearer")
        manager.saveTokens(oldTokens)
        val productAuthorization = mutableListOf<String?>()
        var productRequests = 0
        var refreshRequests = 0
        val client = HttpClient(MockEngine { request ->
            if (request.url.encodedPath == "/auth/refresh") {
                refreshRequests += 1
                respond(
                    """{"access_token":"access-new","refresh_token":"refresh-new","expires_in":120,"token_type":"Bearer"}""",
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType, "application/json"),
                )
            } else {
                productRequests += 1
                productAuthorization += request.headers[HttpHeaders.Authorization]
                respond(
                    """{"status_code":401,"message":"Expired","timestamp":"now"}""",
                    HttpStatusCode.Unauthorized,
                    headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        })

        try {
            val failure = try {
                GatewayHttpClient(manager, "http://gateway.test", client).request("/products")
                null
            } catch (exception: GatewayException) {
                exception
            }

            assertIs<GatewayException>(failure)
            assertEquals(2, productRequests)
            assertEquals(1, refreshRequests)
            assertEquals(listOf<String?>("Bearer access-old", "Bearer access-new"), productAuthorization)
            assertEquals(rotatedTokens, manager.currentTokens())
        } finally {
            client.close()
        }
    }
}