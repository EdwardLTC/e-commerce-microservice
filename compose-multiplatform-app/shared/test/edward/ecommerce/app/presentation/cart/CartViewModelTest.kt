package edward.ecommerce.app.presentation.cart

import edward.ecommerce.app.data.local.LocalCartRepository
import edward.ecommerce.app.domain.model.CartLine
import edward.ecommerce.app.domain.model.OrderConfirmation
import edward.ecommerce.app.domain.model.OrderPage
import edward.ecommerce.app.domain.model.ShippingBillingAddress
import edward.ecommerce.app.domain.repository.CartLocalDataSource
import edward.ecommerce.app.domain.repository.OrderRepository
import edward.ecommerce.app.domain.usecase.AddCartItemUseCase
import edward.ecommerce.app.domain.usecase.GetCartUseCase
import edward.ecommerce.app.domain.usecase.RemoveCartItemUseCase
import edward.ecommerce.app.domain.usecase.SubmitCheckoutUseCase
import edward.ecommerce.app.domain.usecase.UpdateCartQuantityUseCase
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
class CartViewModelTest {
    @Test
    fun `add and successful checkout update visible cart and confirmation`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val cartRepository = LocalCartRepository(FakeCartDataSource())
            val viewModel = createViewModel(cartRepository, FakeOrderRepository())
            advanceUntilIdle()

            viewModel.add(cartLine())
            advanceUntilIdle()
            assertEquals(2, viewModel.state.value.cart.itemCount)

            viewModel.checkout("shipping", "billing")
            advanceUntilIdle()

            assertEquals(OrderConfirmation("order-1", 1), viewModel.state.value.confirmation)
            assertEquals(0, viewModel.state.value.cart.itemCount)
            assertNull(viewModel.state.value.error)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `failed checkout exposes error and keeps the cart`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val cartRepository = LocalCartRepository(FakeCartDataSource())
            val viewModel = createViewModel(cartRepository, FakeOrderRepository(fail = true))
            advanceUntilIdle()
            viewModel.add(cartLine())
            advanceUntilIdle()

            viewModel.checkout("shipping", "billing")
            advanceUntilIdle()

            assertNotNull(viewModel.state.value.error)
            assertEquals(2, viewModel.state.value.cart.itemCount)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun createViewModel(cart: LocalCartRepository, orders: OrderRepository) = CartViewModel(
        getCart = GetCartUseCase(cart),
        addCartItem = AddCartItemUseCase(cart),
        updateCartQuantity = UpdateCartQuantityUseCase(cart),
        removeCartItem = RemoveCartItemUseCase(cart),
        submitCheckout = SubmitCheckoutUseCase(cart, orders),
    )

    private fun cartLine() = CartLine(
        productId = "product-1",
        productName = "Trail Shoe",
        variantId = "variant-1",
        variantDescription = "Color: Blue",
        sku = "TRAIL-BLUE",
        quantity = 2,
        unitPrice = 19.5,
        stockAtSelection = 4,
        imageUrl = null,
    )

    private class FakeCartDataSource : CartLocalDataSource {
        private var value: String? = null

        override suspend fun read(): String? = value

        override suspend fun write(contents: String?) {
            value = contents
        }
    }

    private class FakeOrderRepository(private val fail: Boolean = false) : OrderRepository {
        override suspend fun createOrder(
            items: List<CartLine>,
            addresses: ShippingBillingAddress,
        ): OrderConfirmation {
            if (fail) error("Gateway unavailable")
            return OrderConfirmation("order-1", 1)
        }

        override suspend fun orders(page: Int, pageSize: Int) = OrderPage(emptyList(), 0, page, 0)
    }
}