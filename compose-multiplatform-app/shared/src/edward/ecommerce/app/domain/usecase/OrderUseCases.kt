package edward.ecommerce.app.domain.usecase

import edward.ecommerce.app.domain.model.OrderSummary
import edward.ecommerce.app.domain.repository.OrderRepository

class GetOrdersUseCase(private val repository: OrderRepository) {
    suspend operator fun invoke(page: Int, pageSize: Int) = repository.orders(page, pageSize)
}

class FindOrderInHistoryUseCase {
    operator fun invoke(orderId: String, orders: List<OrderSummary>): OrderSummary? =
        orders.firstOrNull { it.id == orderId }
}