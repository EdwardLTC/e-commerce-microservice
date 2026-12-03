package edward.ecommerce.app.presentation.orders

import edward.ecommerce.app.domain.model.CartLine
import edward.ecommerce.app.domain.model.OrderConfirmation
import edward.ecommerce.app.domain.model.OrderLine
import edward.ecommerce.app.domain.model.OrderPage
import edward.ecommerce.app.domain.model.OrderSummary
import edward.ecommerce.app.domain.model.ShippingBillingAddress
import edward.ecommerce.app.domain.repository.OrderRepository
import edward.ecommerce.app.domain.usecase.FindOrderInHistoryUseCase
import edward.ecommerce.app.domain.usecase.GetOrdersUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class OrderHistoryViewModelTest {
    @Test
    fun `history pages and details are derived only from loaded list records`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val repository = FakeOrderRepository()
            val viewModel = OrderHistoryViewModel(GetOrdersUseCase(repository))
            viewModel.loadInitialIfNeeded()
            advanceUntilIdle()

            assertEquals(20, viewModel.state.value.orders.size)
            assertEquals(true, viewModel.state.value.hasMore)
            assertEquals(listOf(1 to 20), repository.requests)

            val details = OrderDetailsViewModel("order-1", FindOrderInHistoryUseCase())
            details.loadFromAuthenticatedHistory(viewModel.state.value.orders)
            assertEquals("order-1", details.state.value.order?.id)

            val unavailableDetails = OrderDetailsViewModel("other-order", FindOrderInHistoryUseCase())
            unavailableDetails.loadFromAuthenticatedHistory(viewModel.state.value.orders)
            assertNull(unavailableDetails.state.value.order)
            assertNotNull(unavailableDetails.state.value.error)

            viewModel.loadNextPage()
            advanceUntilIdle()

            assertEquals(listOf(1 to 20, 2 to 20), repository.requests)
            assertEquals(21, viewModel.state.value.orders.size)
            assertEquals(false, viewModel.state.value.hasMore)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `clearing shopper session drops cached orders and permits reloading`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val repository = FakeOrderRepository()
            val viewModel = OrderHistoryViewModel(GetOrdersUseCase(repository))
            viewModel.loadInitialIfNeeded()
            advanceUntilIdle()
            assertEquals(20, viewModel.state.value.orders.size)

            viewModel.clear()

            assertEquals(emptyList(), viewModel.state.value.orders)
            assertEquals(0, viewModel.state.value.currentPage)
            viewModel.loadInitialIfNeeded()
            advanceUntilIdle()

            assertEquals(20, viewModel.state.value.orders.size)
            assertEquals(listOf(1 to 20, 1 to 20), repository.requests)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `failed initial page can be retried`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val repository = FakeOrderRepository(failFirstRequest = true)
            val viewModel = OrderHistoryViewModel(GetOrdersUseCase(repository))
            viewModel.loadInitialIfNeeded()
            advanceUntilIdle()

            assertNotNull(viewModel.state.value.error)

            viewModel.retry()
            advanceUntilIdle()

            assertNull(viewModel.state.value.error)
            assertEquals(20, viewModel.state.value.orders.size)
            assertEquals(listOf(1 to 20, 1 to 20), repository.requests)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private class FakeOrderRepository(var failFirstRequest: Boolean = false) : OrderRepository {
        val requests = mutableListOf<Pair<Int, Int>>()

        override suspend fun orders(page: Int, pageSize: Int): OrderPage {
            requests += page to pageSize
            if (failFirstRequest) {
                failFirstRequest = false
                error("Temporary order-history failure")
            }
            val count = if (page == 1) 20 else 1
            val start = if (page == 1) 0 else 20
            return OrderPage(
                orders = List(count) { index -> orderSummary(start + index) },
                totalCount = 21,
                currentPage = page,
                totalPages = 2,
            )
        }

        override suspend fun createOrder(
            items: List<CartLine>,
            addresses: ShippingBillingAddress,
        ) = OrderConfirmation("new-order", 1)
    }

}

private fun orderSummary(index: Int) = OrderSummary(
    id = "order-$index",
    customerId = "customer-1",
    status = 1,
    subtotal = 20.0,
    tax = 2.0,
    shippingCost = 3.0,
    total = 25.0,
    shippingAddress = "12 Lake Road",
    billingAddress = "12 Lake Road",
    items = listOf(OrderLine("line-$index", "product-1", "variant-1", "Trail Shoe", 20.0, 1, 20.0)),
)