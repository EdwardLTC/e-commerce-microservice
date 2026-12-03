package edward.ecommerce.app.presentation.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import edward.ecommerce.app.domain.model.ProductDetails
import edward.ecommerce.app.domain.model.ProductVariant
import edward.ecommerce.app.domain.usecase.GetProductDetailsUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ProductDetailsUiState(
    val product: ProductDetails? = null,
    val selectedVariantId: String? = null,
    val quantity: Int = 1,
    val isLoading: Boolean = false,
    val error: String? = null,
)

class ProductDetailsViewModel(
    private val productId: String,
    private val getProductDetails: GetProductDetailsUseCase,
) : ViewModel() {
    private val mutableState = MutableStateFlow(ProductDetailsUiState(isLoading = true))
    val state: StateFlow<ProductDetailsUiState> = mutableState.asStateFlow()

    init {
        load()
    }

    fun load() {
        if (mutableState.value.isLoading) return
        mutableState.value = mutableState.value.copy(isLoading = true, error = null)
        viewModelScope.launch {
            try {
                val product = getProductDetails(productId)
                val selected = product.variants.firstOrNull { it.stock > 0 }?.id
                mutableState.value = ProductDetailsUiState(product, selected)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                mutableState.value = ProductDetailsUiState(
                    isLoading = false,
                    error = exception.message ?: "Unable to load this product. Try again.",
                )
            }
        }
    }

    fun selectVariant(variantId: String) {
        val variant = mutableState.value.product?.variants?.firstOrNull { it.id == variantId } ?: return
        if (variant.stock <= 0) return
        mutableState.value = mutableState.value.copy(selectedVariantId = variant.id, quantity = 1)
    }

    fun decreaseQuantity() {
        val current = mutableState.value
        if (current.quantity > 1) mutableState.value = current.copy(quantity = current.quantity - 1)
    }

    fun increaseQuantity() {
        val current = mutableState.value
        val selected = selectedVariant() ?: return
        if (current.quantity < selected.stock) {
            mutableState.value = current.copy(quantity = current.quantity + 1)
        }
    }

    fun selectedVariant(): ProductVariant? {
        val current = mutableState.value
        return current.product?.variants?.firstOrNull { it.id == current.selectedVariantId }
    }
}