package edward.ecommerce.app.core.network

import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class GatewayError(
    val statusCode: Int,
    val timestamp: String?,
    val message: String,
    val cause: String?,
)

class GatewayException(val error: GatewayError) : Exception(error.message)

internal suspend fun HttpResponse.toGatewayException(): GatewayException {
    val responseText = bodyAsText()
    val values = runCatching { Json.parseToJsonElement(responseText).jsonObject }.getOrNull()
    return GatewayException(
        GatewayError(
            statusCode = values?.get("status_code")?.jsonPrimitive?.content?.toIntOrNull()
                ?: status.value,
            timestamp = values?.get("timestamp")?.jsonPrimitive?.content,
            message = values?.get("message")?.jsonPrimitive?.content ?: status.description,
            cause = values?.get("cause")?.toString(),
        ),
    )
}

internal fun isUnauthorized(status: HttpStatusCode): Boolean = status == HttpStatusCode.Unauthorized