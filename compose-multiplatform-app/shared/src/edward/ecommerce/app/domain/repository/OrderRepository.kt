package edward.ecommerce.app.domain.repository

import edward.ecommerce.app.domain.model.CartLine
import edward.ecommerce.app.domain.model.OrderConfirmation
import edward.ecommerce.app.domain.model.OrderPage
import edward.ecommerce.app.domain.model.ShippingBillingAddress

interface OrderRepository {
    suspend fun createOrder(items: List<CartLine>, addresses: ShippingBillingAddress): OrderConfirmation
    suspend fun orders(page: Int, pageSize: Int): OrderPage
}