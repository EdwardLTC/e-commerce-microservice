package edward.ecommerce.app.data.repository

import edward.ecommerce.app.data.remote.GatewayHttpClient
import edward.ecommerce.app.data.remote.checkoutRequestJson
import edward.ecommerce.app.data.remote.toOrderConfirmation
import edward.ecommerce.app.data.remote.toOrderPage
import edward.ecommerce.app.domain.model.CartLine
import edward.ecommerce.app.domain.model.OrderConfirmation
import edward.ecommerce.app.domain.model.OrderPage
import edward.ecommerce.app.domain.model.ShippingBillingAddress
import edward.ecommerce.app.domain.repository.OrderRepository
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpMethod

class RemoteOrderRepository(private val gateway: GatewayHttpClient) : OrderRepository {
    override suspend fun createOrder(
        items: List<CartLine>,
        addresses: ShippingBillingAddress,
    ): OrderConfirmation = gateway.request(
        path = "/orders",
        method = HttpMethod.Post,
        body = checkoutRequestJson(items, addresses),
    ).bodyAsText().toOrderConfirmation()

    override suspend fun orders(page: Int, pageSize: Int): OrderPage =
        gateway.request("/orders?page=$page&page_size=$pageSize")
            .bodyAsText()
            .toOrderPage()
}