package edward.ecommerce.app.domain.usecase

import edward.ecommerce.app.domain.repository.CatalogRepository

class GetProductsUseCase(private val repository: CatalogRepository) {
    suspend operator fun invoke(skip: Int, take: Int) = repository.products(skip, take)
}

class GetProductDetailsUseCase(private val repository: CatalogRepository) {
    suspend operator fun invoke(id: String) = repository.productDetails(id)
}