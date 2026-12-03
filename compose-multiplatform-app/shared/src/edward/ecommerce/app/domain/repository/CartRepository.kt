package edward.ecommerce.app.domain.repository

import edward.ecommerce.app.domain.model.CartLine
import edward.ecommerce.app.domain.model.ShoppingCart

interface CartRepository {
    suspend fun currentCart(): ShoppingCart
    suspend fun add(line: CartLine): ShoppingCart
    suspend fun updateQuantity(variantId: String, quantity: Int): ShoppingCart
    suspend fun remove(variantId: String): ShoppingCart
    suspend fun clear(): ShoppingCart
}