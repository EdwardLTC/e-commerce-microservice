package edward.ecommerce.app.presentation.orders

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import edward.ecommerce.app.core.ui.EmptyPanel
import edward.ecommerce.app.core.ui.ErrorPanel
import edward.ecommerce.app.core.ui.LoadingPanel
import edward.ecommerce.app.core.ui.spacing
import edward.ecommerce.app.domain.model.OrderSummary

@Composable
fun OrderHistoryScreen(
    viewModel: OrderHistoryViewModel,
    onOrderSelected: (String) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.loadInitialIfNeeded() }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = MaterialTheme.spacing.medium)) {
        Text(
            "Order history",
            modifier = Modifier.padding(vertical = MaterialTheme.spacing.medium),
            style = MaterialTheme.typography.headlineMedium,
        )
        if (state.isLoading && state.orders.isEmpty()) {
            LoadingPanel("Loading your orders", Modifier.weight(1f))
        } else if (state.error != null && state.orders.isEmpty()) {
            ErrorPanel(state.error.orEmpty(), viewModel::retry, Modifier.weight(1f))
        } else if (state.orders.isEmpty()) {
            EmptyPanel("No orders yet", "Completed orders will appear here.", Modifier.weight(1f))
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = MaterialTheme.spacing.small),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
            ) {
                items(state.orders, key = OrderSummary::id) { order ->
                    OrderSummaryCard(order) { onOrderSelected(order.id) }
                }
            }
            state.error?.let { ErrorPanel(it, viewModel::retry) }
            if (state.hasMore && state.error == null) {
                TextButton(
                    onClick = viewModel::loadNextPage,
                    enabled = !state.isLoadingMore,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (state.isLoadingMore) "Loading…" else "Load more orders")
                }
            }
        }
    }
}

@Composable
private fun OrderSummaryCard(order: OrderSummary, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(MaterialTheme.spacing.medium),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
        ) {
            Text("Order ${order.id}", style = MaterialTheme.typography.titleLarge)
            Text("Status ${order.status}")
            Text("${order.items.size} line items · Total ${order.total}")
            Text("Tap for order details")
        }
    }
}

@Composable
fun OrderDetailsScreen(
    viewModel: OrderDetailsViewModel,
    orders: List<OrderSummary>,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel, orders) { viewModel.loadFromAuthenticatedHistory(orders) }
    val error = state.error
    val order = state.order

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(MaterialTheme.spacing.large),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
    ) {
        TextButton(onClick = onBack) { Text("Back to orders") }
        when {
            state.isLoading -> LoadingPanel("Loading order details")
            error != null -> {
                Text(error, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = onBack) { Text("Return to order history") }
            }
            order != null -> OrderDetailContent(order)
        }
    }
}

@Composable
private fun OrderDetailContent(order: OrderSummary) {
    Text("Order ${order.id}", style = MaterialTheme.typography.headlineMedium)
    Text("Status ${order.status}", style = MaterialTheme.typography.titleLarge)
    Text("Subtotal ${order.subtotal}")
    Text("Tax ${order.tax}")
    Text("Shipping ${order.shippingCost}")
    Text("Total ${order.total}", style = MaterialTheme.typography.titleLarge)
    Text("Shipping address", style = MaterialTheme.typography.titleLarge)
    Text(order.shippingAddress)
    Text("Billing address", style = MaterialTheme.typography.titleLarge)
    Text(order.billingAddress)
    Text("Items", style = MaterialTheme.typography.titleLarge)
    order.items.forEach { item ->
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(MaterialTheme.spacing.medium),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
            ) {
                Text(item.productName, style = MaterialTheme.typography.titleLarge)
                Text("Variant ${item.variantId}")
                Text("${item.quantity} × ${item.unitPrice} · Total ${item.totalPrice}")
            }
        }
    }
}