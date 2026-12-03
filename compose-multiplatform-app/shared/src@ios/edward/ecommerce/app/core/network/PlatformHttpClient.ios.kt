package edward.ecommerce.app.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import platform.Foundation.NSProcessInfo

actual fun createPlatformHttpClient(): HttpClient = HttpClient(Darwin)

actual fun gatewayBaseUrl(): String =
    (NSProcessInfo.processInfo.environment["E_COMMERCE_GATEWAY_URL"] as? String)
        ?.takeIf(String::isNotBlank)
        ?: "http://localhost:3000"