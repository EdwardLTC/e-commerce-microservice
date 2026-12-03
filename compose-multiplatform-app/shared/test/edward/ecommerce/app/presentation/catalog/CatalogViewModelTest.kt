package edward.ecommerce.app.presentation.catalog

import edward.ecommerce.app.domain.model.ProductDetails
import edward.ecommerce.app.domain.model.ProductSummary
import edward.ecommerce.app.domain.repository.CatalogRepository
import edward.ecommerce.app.domain.usecase.GetProductsUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class CatalogViewModelTest {
    @Test
    fun `catalog loads pages using skip and take and stops on a short page`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val repository = FakeCatalogRepository()
            val viewModel = CatalogViewModel(GetProductsUseCase(repository))
            advanceUntilIdle()

            assertEquals(20, viewModel.state.value.products.size)
            assertEquals(true, viewModel.state.value.hasMore)

            viewModel.loadNextPage()
            advanceUntilIdle()

            assertEquals(listOf(0 to 20, 20 to 20), repository.requests)
            assertEquals(21, viewModel.state.value.products.size)
            assertFalse(viewModel.state.value.hasMore)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `catalog request errors can be retried`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val repository = FakeCatalogRepository(failFirstRequest = true)
            val viewModel = CatalogViewModel(GetProductsUseCase(repository))
            advanceUntilIdle()

            assertNotNull(viewModel.state.value.error)

            repository.failFirstRequest = false
            viewModel.loadFirstPage()
            advanceUntilIdle()

            assertNull(viewModel.state.value.error)
            assertEquals(20, viewModel.state.value.products.size)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class FakeCatalogRepository(var failFirstRequest: Boolean = false) : CatalogRepository {
        val requests = mutableListOf<Pair<Int, Int>>()

        override suspend fun products(skip: Int, take: Int): List<ProductSummary> {
            requests += skip to take
            if (failFirstRequest) error("Temporary network failure")
            val size = if (skip == 0) 20 else 1
            return List(size) { index ->
                ProductSummary(
                    id = "product-${skip + index}",
                    name = "Product ${skip + index}",
                    description = "Description",
                    brand = "Brand",
                    minPrice = 10.0,
                    maxPrice = 10.0,
                    totalSaleCount = 0,
                    rating = 0.0,
                    mediaUrls = emptyList(),
                )
            }
        }

        override suspend fun productDetails(id: String): ProductDetails =
            error("Not used in this test")
    }
}