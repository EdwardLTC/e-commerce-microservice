package edward.ecommerce.app.presentation.catalog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import edward.ecommerce.app.domain.model.ProductSummary
import edward.ecommerce.app.domain.usecase.GetProductsUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CatalogUiState(
    val products: List<ProductSummary> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = true,
    val error: String? = null,
)

class CatalogViewModel(private val getProducts: GetProductsUseCase) : ViewModel() {
    private val pageSize = 20
    private var nextSkip = 0
    private val mutableState = MutableStateFlow(CatalogUiState())
    val state: StateFlow<CatalogUiState> = mutableState.asStateFlow()

    init {
        loadFirstPage()
    }

    fun loadFirstPage() {
        if (mutableState.value.isLoading || mutableState.value.isLoadingMore) return
        nextSkip = 0
        mutableState.value = CatalogUiState(isLoading = true)
        viewModelScope.launch {
            loadPage(skip = 0, append = false)
        }
    }

    fun loadNextPage() {
        val current = mutableState.value
        if (current.isLoading || current.isLoadingMore || !current.hasMore) return
        mutableState.value = current.copy(isLoadingMore = true, error = null)
        viewModelScope.launch {
            loadPage(skip = nextSkip, append = true)
        }
    }

    private suspend fun loadPage(skip: Int, append: Boolean) {
        try {
            val products = getProducts(skip, pageSize)
            nextSkip = skip + products.size
            mutableState.value = CatalogUiState(
                products = if (append) mutableState.value.products + products else products,
                hasMore = products.size == pageSize,
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            mutableState.value = mutableState.value.copy(
                isLoading = false,
                isLoadingMore = false,
                error = exception.message ?: "Unable to load products. Try again.",
            )
        }
    }
}