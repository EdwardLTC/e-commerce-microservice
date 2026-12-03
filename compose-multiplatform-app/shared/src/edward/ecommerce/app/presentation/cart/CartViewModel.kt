package edward.ecommerce.app.presentation.cart

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import edward.ecommerce.app.domain.model.CartLine
import edward.ecommerce.app.domain.model.OrderConfirmation
import edward.ecommerce.app.domain.model.ShippingBillingAddress
import edward.ecommerce.app.domain.model.ShoppingCart
import edward.ecommerce.app.domain.usecase.AddCartItemUseCase
import edward.ecommerce.app.domain.usecase.GetCartUseCase
import edward.ecommerce.app.domain.usecase.RemoveCartItemUseCase
import edward.ecommerce.app.domain.usecase.SubmitCheckoutUseCase
import edward.ecommerce.app.domain.usecase.UpdateCartQuantityUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CartUiState(
    val cart: ShoppingCart = ShoppingCart(),
    val isLoading: Boolean = true,
    val isUpdating: Boolean = false,
    val isSubmitting: Boolean = false,
    val confirmation: OrderConfirmation? = null,
    val message: String? = null,
    val error: String? = null,
)

class CartViewModel(
    private val getCart: GetCartUseCase,
    private val addCartItem: AddCartItemUseCase,
    private val updateCartQuantity: UpdateCartQuantityUseCase,
    private val removeCartItem: RemoveCartItemUseCase,
    private val submitCheckout: SubmitCheckoutUseCase,
) : ViewModel() {
    private val mutableState = MutableStateFlow(CartUiState())
    val state: StateFlow<CartUiState> = mutableState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        mutableState.value = mutableState.value.copy(isLoading = true, error = null)
        viewModelScope.launch {
            try {
                mutableState.value = mutableState.value.copy(cart = getCart(), isLoading = false)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                mutableState.value = mutableState.value.copy(
                    isLoading = false,
                    error = exception.message ?: "Unable to load your cart. Try again.",
                )
            }
        }
    }

    fun add(line: CartLine) = updateCart(
        successMessage = "Added ${line.productName} to your cart.",
    ) { addCartItem(line) }

    fun updateQuantity(variantId: String, quantity: Int) = updateCart(
        successMessage = "Cart quantity updated.",
    ) { updateCartQuantity(variantId, quantity) }

    fun remove(variantId: String) = updateCart(
        successMessage = "Item removed from your cart.",
    ) { removeCartItem(variantId) }

    fun checkout(shippingAddress: String, billingAddress: String) {
        if (mutableState.value.isSubmitting || mutableState.value.isUpdating || mutableState.value.isLoading) return
        mutableState.value = mutableState.value.copy(isSubmitting = true, error = null, message = null)
        viewModelScope.launch {
            try {
                val result = submitCheckout(ShippingBillingAddress(shippingAddress, billingAddress))
                mutableState.value = mutableState.value.copy(
                    cart = if (result.cartCleared) ShoppingCart() else mutableState.value.cart,
                    isSubmitting = false,
                    confirmation = result.confirmation,
                    message = if (result.cartCleared) "Order submitted successfully." else null,
                    error = if (result.cartCleared) null else
                        "Order ${result.confirmation.id} was submitted, but the saved cart could not be cleared.",
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                mutableState.value = mutableState.value.copy(
                    isSubmitting = false,
                    error = exception.message ?: "Checkout failed. Your cart has been kept.",
                )
            }
        }
    }

    private fun updateCart(
        successMessage: String,
        operation: suspend () -> ShoppingCart,
    ) {
        if (mutableState.value.isUpdating || mutableState.value.isSubmitting || mutableState.value.isLoading) return
        mutableState.value = mutableState.value.copy(isUpdating = true, error = null, message = null)
        viewModelScope.launch {
            try {
                mutableState.value = mutableState.value.copy(
                    cart = operation(),
                    isUpdating = false,
                    confirmation = null,
                    message = successMessage,
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                mutableState.value = mutableState.value.copy(
                    isUpdating = false,
                    error = exception.message ?: "Unable to update your cart. Try again.",
                )
            }
        }
    }
}