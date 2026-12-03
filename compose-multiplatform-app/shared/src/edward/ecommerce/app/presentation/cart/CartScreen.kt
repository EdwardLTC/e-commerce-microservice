package edward.ecommerce.app.presentation.cart

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import edward.ecommerce.app.core.ui.EmptyPanel
import edward.ecommerce.app.core.ui.LoadingPanel
import edward.ecommerce.app.core.ui.NoticePanel
import edward.ecommerce.app.core.ui.ShopperButton
import edward.ecommerce.app.core.ui.ShopperTextField
import edward.ecommerce.app.core.ui.spacing

@Composable
fun CartScreen(
    cartViewModel: CartViewModel,
) {
    val state by cartViewModel.state.collectAsStateWithLifecycle()
    var shippingAddress by remember { mutableStateOf("") }
    var billingAddress by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(MaterialTheme.spacing.large),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
    ) {
        Text("Your cart", style = MaterialTheme.typography.headlineMedium)
        if (state.isLoading) LoadingPanel("Loading your saved cart")
        state.confirmation?.let { confirmation ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(MaterialTheme.spacing.medium),
                    verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
                ) {
                    Text("Order submitted", style = MaterialTheme.typography.titleLarge)
                    Text("Order ID: ${confirmation.id}")
                    Text("Status: ${confirmation.status}")
                }
            }
        }
        state.message?.let { NoticePanel(it) }
        state.error?.let { NoticePanel(it, isError = true) }

        if (!state.isLoading && state.cart.items.isEmpty()) {
            EmptyPanel("Your cart is empty", "Choose an in-stock product variant to add it here.")
        } else if (state.cart.items.isNotEmpty()) {
            state.cart.items.forEach { line ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(MaterialTheme.spacing.medium),
                        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
                    ) {
                        Text(line.productName, style = MaterialTheme.typography.titleLarge)
                        Text(line.variantDescription)
                        Text("SKU ${line.sku}")
                        Text("Price at selection ${line.unitPrice}; line total ${line.unitPrice * line.quantity}")
                        Text("Prices and availability may change; the gateway confirms the final order.")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Quantity: ${line.quantity}", modifier = Modifier.weight(1f))
                            TextButton(
                                onClick = { cartViewModel.updateQuantity(line.variantId, line.quantity - 1) },
                                enabled = line.quantity > 1 && !state.isUpdating,
                                modifier = Modifier.semantics {
                                    contentDescription = "Decrease ${line.productName} quantity"
                                },
                            ) { Text("−") }
                            TextButton(
                                onClick = { cartViewModel.updateQuantity(line.variantId, line.quantity + 1) },
                                enabled = !state.isUpdating,
                                modifier = Modifier.semantics {
                                    contentDescription = "Increase ${line.productName} quantity"
                                },
                            ) { Text("+") }
                            TextButton(
                                onClick = { cartViewModel.remove(line.variantId) },
                                enabled = !state.isUpdating,
                            ) { Text("Remove") }
                        }
                    }
                }
            }
            Text("Subtotal: ${state.cart.subtotal}", style = MaterialTheme.typography.titleLarge)
            Text("Final availability and order status are confirmed by the gateway.")
            ShopperTextField(
                value = shippingAddress,
                onValueChange = { shippingAddress = it },
                label = "Shipping address",
                singleLine = false,
            )
            ShopperTextField(
                value = billingAddress,
                onValueChange = { billingAddress = it },
                label = "Billing address",
                singleLine = false,
            )
            ShopperButton(
                label = if (state.isSubmitting) "Submitting order…" else "Submit order",
                onClick = { cartViewModel.checkout(shippingAddress, billingAddress) },
                enabled = !state.isLoading && !state.isSubmitting && !state.isUpdating &&
                    shippingAddress.isNotBlank() && billingAddress.isNotBlank(),
            )
        }
    }
}