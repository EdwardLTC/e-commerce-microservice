package edward.ecommerce.app.domain.model

data class ShippingBillingAddress(
    val shippingAddress: String,
    val billingAddress: String,
)

data class OrderConfirmation(
    val id: String,
    val status: Int,
)

data class OrderLine(
    val id: String,
    val productId: String,
    val variantId: String,
    val productName: String,
    val unitPrice: Double,
    val quantity: Int,
    val totalPrice: Double,
)

data class OrderSummary(
    val id: String,
    val customerId: String,
    val status: Int,
    val subtotal: Double,
    val tax: Double,
    val shippingCost: Double,
    val total: Double,
    val shippingAddress: String,
    val billingAddress: String,
    val items: List<OrderLine>,
)

data class OrderPage(
    val orders: List<OrderSummary>,
    val totalCount: Int,
    val currentPage: Int,
    val totalPages: Int,
)

data class CheckoutResult(
    val confirmation: OrderConfirmation,
    val cartCleared: Boolean,
)