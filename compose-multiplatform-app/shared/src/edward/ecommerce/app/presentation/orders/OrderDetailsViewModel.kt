package edward.ecommerce.app.presentation.orders

import androidx.lifecycle.ViewModel
import edward.ecommerce.app.domain.model.OrderSummary
import edward.ecommerce.app.domain.usecase.FindOrderInHistoryUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class OrderDetailsUiState(
    val order: OrderSummary? = null,
    val isLoading: Boolean = true,
    val error: String? = null,
)

class OrderDetailsViewModel(
    private val orderId: String,
    private val findOrder: FindOrderInHistoryUseCase,
) : ViewModel() {
    private val mutableState = MutableStateFlow(OrderDetailsUiState())
    val state: StateFlow<OrderDetailsUiState> = mutableState.asStateFlow()

    fun loadFromAuthenticatedHistory(orders: List<OrderSummary>) {
        val order = findOrder(orderId, orders)
        mutableState.value = if (order == null) {
            OrderDetailsUiState(
                isLoading = false,
                error = "This order is not in the loaded order history. Return to history and retry.",
            )
        } else {
            OrderDetailsUiState(order = order, isLoading = false)
        }
    }
}