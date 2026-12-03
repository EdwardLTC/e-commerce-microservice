package edward.ecommerce.app.presentation.catalog

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import edward.ecommerce.app.core.ui.NoticePanel
import edward.ecommerce.app.core.ui.ShopperButton
import edward.ecommerce.app.core.ui.EmptyPanel
import edward.ecommerce.app.core.ui.ErrorPanel
import edward.ecommerce.app.core.ui.LoadingPanel
import edward.ecommerce.app.core.ui.spacing
import edward.ecommerce.app.domain.model.ProductDetails
import edward.ecommerce.app.domain.model.ProductSummary
import edward.ecommerce.app.domain.model.ProductVariant
import edward.ecommerce.app.domain.model.CartLine
import edward.ecommerce.app.domain.repository.CatalogRepository
import edward.ecommerce.app.domain.usecase.GetProductDetailsUseCase
import edward.ecommerce.app.domain.usecase.GetProductsUseCase
import edward.ecommerce.app.presentation.cart.CartUiState

@Composable
fun CatalogScreen(
    repository: CatalogRepository,
    onProductSelected: (String) -> Unit,
) {
    val catalogViewModel: CatalogViewModel = viewModel {
        CatalogViewModel(GetProductsUseCase(repository))
    }
    val state by catalogViewModel.state.collectAsStateWithLifecycle()

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = MaterialTheme.spacing.medium)) {
        Text(
            "Shop products",
            modifier = Modifier.padding(vertical = MaterialTheme.spacing.medium),
            style = MaterialTheme.typography.headlineMedium,
        )
        if (state.isLoading && state.products.isEmpty()) {
            LoadingPanel("Loading products", Modifier.weight(1f))
        } else if (state.error != null && state.products.isEmpty()) {
            ErrorPanel(state.error.orEmpty(), catalogViewModel::loadFirstPage, Modifier.weight(1f))
        } else if (state.products.isEmpty()) {
            EmptyPanel("No products yet", "Check back later for new items.", Modifier.weight(1f))
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = MaterialTheme.spacing.small),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
            ) {
                items(state.products, key = ProductSummary::id) { product ->
                    ProductSummaryCard(product) { onProductSelected(product.id) }
                }
            }
            state.error?.let { ErrorPanel(it, catalogViewModel::loadNextPage) }
            if (state.hasMore && state.error == null) {
                TextButton(
                    onClick = catalogViewModel::loadNextPage,
                    enabled = !state.isLoadingMore,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (state.isLoadingMore) "Loading…" else "Load more products")
                }
            }
        }
    }
}

@Composable
private fun ProductSummaryCard(product: ProductSummary, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(MaterialTheme.spacing.medium),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
        ) {
            Text(product.brand, style = MaterialTheme.typography.labelLarge)
            Text(product.name, style = MaterialTheme.typography.titleLarge)
            Text(product.description, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
            Text(product.priceRange(), style = MaterialTheme.typography.bodyLarge)
            if (product.rating > 0) Text("Rating ${product.rating}", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun ProductDetailsScreen(
    productId: String,
    repository: CatalogRepository,
    cartState: CartUiState,
    onAddToCart: (CartLine) -> Unit,
    onBack: () -> Unit,
) {
    val detailsViewModel: ProductDetailsViewModel = viewModel(key = productId) {
        ProductDetailsViewModel(productId, GetProductDetailsUseCase(repository))
    }
    val state by detailsViewModel.state.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(MaterialTheme.spacing.large),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
    ) {
        TextButton(onClick = onBack) { Text("Back to products") }
        if (state.isLoading) {
            LoadingPanel("Loading product details")
        } else if (state.error != null) {
            ErrorPanel(state.error.orEmpty(), detailsViewModel::load)
        } else {
            state.product?.let { product ->
                ProductDetailContent(
                    product = product,
                    selectedVariantId = state.selectedVariantId,
                    onVariantSelected = detailsViewModel::selectVariant,
                    quantity = state.quantity,
                    onDecreaseQuantity = detailsViewModel::decreaseQuantity,
                    onIncreaseQuantity = detailsViewModel::increaseQuantity,
                )
                val variant = detailsViewModel.selectedVariant()
                if (variant != null) {
                    ShopperButton(
                        label = "Add to cart",
                        onClick = {
                            onAddToCart(
                                CartLine(
                                    productId = product.id,
                                    productName = product.name,
                                    variantId = variant.id,
                                    variantDescription = product.variantLabel(variant),
                                    sku = variant.sku,
                                    quantity = state.quantity,
                                    unitPrice = variant.currentPrice,
                                    stockAtSelection = variant.stock,
                                    imageUrl = variant.mediaUrl ?: product.mediaUrls.firstOrNull(),
                                ),
                            )
                        },
                        enabled = !cartState.isLoading && !cartState.isUpdating,
                    )
                }
            }
        }
        cartState.message?.let { NoticePanel(it) }
        cartState.error?.let { NoticePanel(it, isError = true) }
    }
}

@Composable
private fun ProductDetailContent(
    product: ProductDetails,
    selectedVariantId: String?,
    onVariantSelected: (String) -> Unit,
    quantity: Int,
    onDecreaseQuantity: () -> Unit,
    onIncreaseQuantity: () -> Unit,
) {
    Text(product.name, style = MaterialTheme.typography.headlineMedium)
    Text(product.brand, style = MaterialTheme.typography.titleLarge)
    Text(product.description, style = MaterialTheme.typography.bodyLarge)
    if (product.averageRating > 0) Text("Rating ${product.averageRating}")
    product.optionTypes.forEach { optionType ->
        Text(optionType.name, style = MaterialTheme.typography.titleLarge)
        Text(optionType.optionValues.joinToString { it.value }, style = MaterialTheme.typography.bodyLarge)
    }
    Text("Choose a variant", style = MaterialTheme.typography.titleLarge)
    if (product.variants.isEmpty()) {
        EmptyPanel("Unavailable", "No variants are currently listed.")
    } else {
        product.variants.forEach { variant ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = variant.stock > 0) { onVariantSelected(variant.id) }
                    .padding(vertical = MaterialTheme.spacing.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = selectedVariantId == variant.id,
                    onClick = { onVariantSelected(variant.id) },
                    enabled = variant.stock > 0,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(product.variantLabel(variant), style = MaterialTheme.typography.bodyLarge)
                    Text("SKU ${variant.sku} · ${variant.currentPrice} · Stock ${variant.stock}")
                }
            }
        }
        if (selectedVariantId == null) {
            Text("Select an in-stock variant to continue.", color = MaterialTheme.colorScheme.error)
        }
        if (selectedVariantId != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = onDecreaseQuantity,
                    enabled = quantity > 1,
                    modifier = Modifier.semantics {
                        contentDescription = "Decrease ${product.name} quantity"
                    },
                ) { Text("−") }
                Text(quantity.toString(), style = MaterialTheme.typography.bodyLarge)
                TextButton(
                    onClick = onIncreaseQuantity,
                    enabled = quantity < product.variants.first { it.id == selectedVariantId }.stock,
                    modifier = Modifier.semantics {
                        contentDescription = "Increase ${product.name} quantity"
                    },
                ) { Text("+") }
            }
        }
    }
}

private fun ProductDetails.variantLabel(variant: ProductVariant): String {
    val options = variant.selectedOptions.mapNotNull { selected ->
        val type = optionTypes.firstOrNull { it.id == selected.optionTypeId } ?: return@mapNotNull null
        val value = type.optionValues.firstOrNull { it.id == selected.optionValueId } ?: return@mapNotNull null
        "${type.name}: ${value.value}"
    }
    return options.joinToString(" · ").ifBlank { variant.sku }
}

private fun ProductSummary.priceRange(): String =
    if (minPrice == maxPrice) minPrice.toString() else "$minPrice – $maxPrice"