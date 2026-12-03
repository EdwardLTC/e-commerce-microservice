package edward.ecommerce.app.domain.model

data class CartLine(
    val productId: String,
    val productName: String,
    val variantId: String,
    val variantDescription: String,
    val sku: String,
    val quantity: Int,
    val unitPrice: Double,
    val stockAtSelection: Int,
    val imageUrl: String?,
)

data class ShoppingCart(val items: List<CartLine> = emptyList()) {
    val subtotal: Double
        get() = items.sumOf { it.unitPrice * it.quantity }

    val itemCount: Int
        get() = items.sumOf(CartLine::quantity)
}