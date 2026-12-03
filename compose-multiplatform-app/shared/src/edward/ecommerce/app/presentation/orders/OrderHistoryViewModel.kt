package edward.ecommerce.app.presentation.orders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import edward.ecommerce.app.domain.model.OrderSummary
import edward.ecommerce.app.domain.usecase.GetOrdersUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class OrderHistoryUiState(
    val orders: List<OrderSummary> = emptyList(),
    val totalCount: Int = 0,
    val currentPage: Int = 0,
    val totalPages: Int = 0,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
) {
    val hasMore: Boolean
        get() = currentPage < totalPages
}

class OrderHistoryViewModel(private val getOrders: GetOrdersUseCase) : ViewModel() {
    private val pageSize = 20
    private var hasLoaded = false
    private var requestJob: Job? = null
    private var sessionGeneration = 0
    private val mutableState = MutableStateFlow(OrderHistoryUiState())
    val state: StateFlow<OrderHistoryUiState> = mutableState.asStateFlow()

    fun loadInitialIfNeeded() {
        if (hasLoaded || mutableState.value.isLoading) return
        hasLoaded = true
        loadPage(page = 1, append = false)
    }

    fun refresh() {
        if (mutableState.value.isLoading || mutableState.value.isLoadingMore) return
        hasLoaded = true
        loadPage(page = 1, append = false)
    }

    fun loadNextPage() {
        val current = mutableState.value
        if (current.isLoading || current.isLoadingMore || !current.hasMore) return
        loadPage(page = current.currentPage + 1, append = true)
    }

    fun retry() {
        if (mutableState.value.currentPage == 0) refresh() else loadNextPage()
    }

    fun clear() {
        sessionGeneration += 1
        requestJob?.cancel()
        requestJob = null
        hasLoaded = false
        mutableState.value = OrderHistoryUiState()
    }

    private fun loadPage(page: Int, append: Boolean) {
        val requestGeneration = sessionGeneration
        mutableState.value = mutableState.value.copy(
            isLoading = !append,
            isLoadingMore = append,
            error = null,
        )
        requestJob = viewModelScope.launch {
            try {
                val result = getOrders(page, pageSize)
                if (requestGeneration != sessionGeneration) return@launch
                val currentOrders = if (append) mutableState.value.orders else emptyList()
                val knownIds = currentOrders.mapTo(mutableSetOf(), OrderSummary::id)
                mutableState.value = OrderHistoryUiState(
                    orders = currentOrders + result.orders.filterNot { it.id in knownIds },
                    totalCount = result.totalCount,
                    currentPage = result.currentPage,
                    totalPages = result.totalPages,
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                if (requestGeneration == sessionGeneration) {
                    mutableState.value = mutableState.value.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        error = exception.message ?: "Unable to load order history. Try again.",
                    )
                }
            } finally {
                if (requestGeneration == sessionGeneration) requestJob = null
            }
        }
    }
}