package edward.ecommerce.app.data.repository

import edward.ecommerce.app.data.remote.GatewayHttpClient
import edward.ecommerce.app.data.remote.toProductDetails
import edward.ecommerce.app.data.remote.toProductSummaries
import edward.ecommerce.app.domain.model.ProductDetails
import edward.ecommerce.app.domain.model.ProductSummary
import edward.ecommerce.app.domain.repository.CatalogRepository
import io.ktor.client.statement.bodyAsText

class RemoteCatalogRepository(private val gateway: GatewayHttpClient) : CatalogRepository {
    override suspend fun products(skip: Int, take: Int): List<ProductSummary> =
        gateway.request("/products?skip=$skip&take=$take")
            .bodyAsText()
            .toProductSummaries()

    override suspend fun productDetails(id: String): ProductDetails =
        gateway.request("/products/${id.encodeURLPath()}")
            .bodyAsText()
            .toProductDetails()

    private fun String.encodeURLPath(): String = buildString {
        for (byte in encodeToByteArray()) {
            val value = byte.toInt() and 0xff
            if (value in 'A'.code..'Z'.code || value in 'a'.code..'z'.code ||
                value in '0'.code..'9'.code || value.toChar() in "-._~"
            ) {
                append(value.toChar())
            } else {
                append('%')
                append(value.toString(16).uppercase().padStart(2, '0'))
            }
        }
    }
}