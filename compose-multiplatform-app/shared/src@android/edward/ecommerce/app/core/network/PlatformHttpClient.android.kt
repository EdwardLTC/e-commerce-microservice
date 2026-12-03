package edward.ecommerce.app.core.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android

actual fun createPlatformHttpClient(): HttpClient = HttpClient(Android)

actual fun gatewayBaseUrl(): String =
    System.getenv("E_COMMERCE_GATEWAY_URL")?.takeIf(String::isNotBlank)
        ?: "http://10.0.2.2:3000"