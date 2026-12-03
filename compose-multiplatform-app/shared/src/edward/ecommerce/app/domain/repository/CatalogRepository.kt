package edward.ecommerce.app.domain.repository

import edward.ecommerce.app.domain.model.ProductDetails
import edward.ecommerce.app.domain.model.ProductSummary

interface CatalogRepository {
    suspend fun products(skip: Int, take: Int): List<ProductSummary>
    suspend fun productDetails(id: String): ProductDetails
}