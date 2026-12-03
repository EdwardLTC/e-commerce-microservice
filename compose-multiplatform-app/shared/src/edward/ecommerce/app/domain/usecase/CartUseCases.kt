package edward.ecommerce.app.domain.usecase

import edward.ecommerce.app.domain.model.CartLine
import edward.ecommerce.app.domain.model.ShippingBillingAddress
import edward.ecommerce.app.domain.repository.CartRepository
import edward.ecommerce.app.domain.repository.OrderRepository
import kotlinx.coroutines.CancellationException

class GetCartUseCase(private val repository: CartRepository) {
    suspend operator fun invoke() = repository.currentCart()
}

class AddCartItemUseCase(private val repository: CartRepository) {
    suspend operator fun invoke(line: CartLine) = repository.add(line)
}

class UpdateCartQuantityUseCase(private val repository: CartRepository) {
    suspend operator fun invoke(variantId: String, quantity: Int) =
        repository.updateQuantity(variantId, quantity)
}

class RemoveCartItemUseCase(private val repository: CartRepository) {
    suspend operator fun invoke(variantId: String) = repository.remove(variantId)
}

class ClearCartUseCase(private val repository: CartRepository) {
    suspend operator fun invoke() = repository.clear()
}

class SubmitCheckoutUseCase(
    private val cartRepository: CartRepository,
    private val orderRepository: OrderRepository,
) {
    suspend operator fun invoke(addresses: ShippingBillingAddress): edward.ecommerce.app.domain.model.CheckoutResult {
        require(addresses.shippingAddress.isNotBlank()) { "Enter a shipping address." }
        require(addresses.billingAddress.isNotBlank()) { "Enter a billing address." }
        val cart = cartRepository.currentCart()
        require(cart.items.isNotEmpty()) { "Your cart is empty." }
        val confirmation = orderRepository.createOrder(cart.items, addresses)
        val cartCleared = try {
            cartRepository.clear()
            true
        } catch (exception: CancellationException) {
            throw exception
        } catch (_: Exception) {
            false
        }
        return edward.ecommerce.app.domain.model.CheckoutResult(confirmation, cartCleared)
    }
}
