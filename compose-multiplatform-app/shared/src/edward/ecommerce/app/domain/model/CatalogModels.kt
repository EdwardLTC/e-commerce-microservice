package edward.ecommerce.app.domain.model

data class ProductSummary(
    val id: String,
    val name: String,
    val description: String,
    val brand: String,
    val minPrice: Double,
    val maxPrice: Double,
    val totalSaleCount: Long,
    val rating: Double,
    val mediaUrls: List<String>,
)

data class ProductOptionValue(
    val id: String,
    val value: String,
    val mediaUrl: String?,
    val displayOrder: Int,
)

data class ProductOptionType(
    val id: String,
    val name: String,
    val displayOrder: Int,
    val optionValues: List<ProductOptionValue>,
)

data class SelectedProductOption(
    val optionTypeId: String,
    val optionValueId: String,
)

data class ProductVariant(
    val id: String,
    val sku: String,
    val price: Double,
    val salePrice: Double?,
    val stock: Int,
    val status: String,
    val mediaUrl: String?,
    val selectedOptions: List<SelectedProductOption>,
) {
    val currentPrice: Double
        get() = salePrice ?: price
}

data class ProductDetails(
    val id: String,
    val name: String,
    val description: String,
    val brand: String,
    val totalSaleCount: Long,
    val averageRating: Double,
    val mediaUrls: List<String>,
    val optionTypes: List<ProductOptionType>,
    val variants: List<ProductVariant>,
)