package edward.ecommerce.app.core.network

import io.ktor.client.HttpClient

expect fun createPlatformHttpClient(): HttpClient

expect fun gatewayBaseUrl(): String