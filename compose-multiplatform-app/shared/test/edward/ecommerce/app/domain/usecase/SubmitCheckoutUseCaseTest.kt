package edward.ecommerce.app.domain.usecase

import edward.ecommerce.app.data.local.LocalCartRepository
import edward.ecommerce.app.domain.model.CartLine
import edward.ecommerce.app.domain.model.OrderConfirmation
import edward.ecommerce.app.domain.model.OrderPage
import edward.ecommerce.app.domain.model.ShippingBillingAddress
import edward.ecommerce.app.domain.repository.CartLocalDataSource
import edward.ecommerce.app.domain.repository.OrderRepository
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SubmitCheckoutUseCaseTest {
    @Test
    fun `successful checkout submits cart addresses confirms and clears cart`() = runTest {
        val cart = LocalCartRepository(FakeCartDataSource())
        val line = cartLine()
        cart.add(line)
        val orders = FakeOrderRepository()
        val checkout = SubmitCheckoutUseCase(cart, orders)
        val addresses = ShippingBillingAddress("12 Lake Road", "12 Lake Road")

        val result = checkout(addresses)

        assertEquals(listOf(line), orders.items)
        assertEquals(addresses, orders.addresses)
        assertEquals(OrderConfirmation("order-1", 1), result.confirmation)
        assertEquals(true, result.cartCleared)
        assertEquals(0, cart.currentCart().itemCount)
    }

    @Test
    fun `empty cart or missing address is rejected before order creation`() = runTest {
        val cart = LocalCartRepository(FakeCartDataSource())
        val orders = FakeOrderRepository()
        val checkout = SubmitCheckoutUseCase(cart, orders)

        assertFailsWith<IllegalArgumentException> {
            checkout(ShippingBillingAddress("shipping", "billing"))
        }
        cart.add(cartLine())
        assertFailsWith<IllegalArgumentException> {
            checkout(ShippingBillingAddress("", "billing"))
        }
        assertEquals(0, orders.calls)
    }

    @Test
    fun `gateway failure leaves cart contents available for retry`() = runTest {
        val cart = LocalCartRepository(FakeCartDataSource())
        cart.add(cartLine())
        val orders = FakeOrderRepository(fail = true)
        val checkout = SubmitCheckoutUseCase(cart, orders)

        assertFailsWith<IllegalStateException> {
            checkout(ShippingBillingAddress("shipping", "billing"))
        }
        assertEquals(2, cart.currentCart().itemCount)
    }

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
        var calls = 0
        var items = emptyList<CartLine>()
        var addresses = ShippingBillingAddress("", "")

        override suspend fun createOrder(
            items: List<CartLine>,
            addresses: ShippingBillingAddress,
        ): OrderConfirmation {
            calls += 1
            this.items = items
            this.addresses = addresses
            if (fail) error("Gateway unavailable")
            return OrderConfirmation("order-1", 1)
        }

        override suspend fun orders(page: Int, pageSize: Int) = OrderPage(emptyList(), 0, page, 0)
    }
}