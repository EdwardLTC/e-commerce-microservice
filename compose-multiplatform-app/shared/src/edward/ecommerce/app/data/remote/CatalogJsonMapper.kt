package edward.ecommerce.app.data.remote

import edward.ecommerce.app.domain.model.ProductDetails
import edward.ecommerce.app.domain.model.ProductOptionType
import edward.ecommerce.app.domain.model.ProductOptionValue
import edward.ecommerce.app.domain.model.ProductSummary
import edward.ecommerce.app.domain.model.ProductVariant
import edward.ecommerce.app.domain.model.SelectedProductOption
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

internal fun String.toProductSummaries(): List<ProductSummary> =
    Json.parseToJsonElement(this).jsonArray.mapNotNull { element ->
        val values = element as? JsonObject ?: return@mapNotNull null
        ProductSummary(
            id = values.string("id"),
            name = values.string("name"),
            description = values.string("description"),
            brand = values.string("brand"),
            minPrice = values.double("minPrice"),
            maxPrice = values.double("maxPrice"),
            totalSaleCount = values.long("totalSaleCount"),
            rating = values.double("rating"),
            mediaUrls = values.strings("mediaUrls"),
        )
    }

internal fun String.toProductDetails(): ProductDetails {
    val values = Json.parseToJsonElement(this).jsonObject
    return ProductDetails(
        id = values.string("id"),
        name = values.string("name"),
        description = values.string("description"),
        brand = values.string("brand"),
        totalSaleCount = values.long("totalSaleCount"),
        averageRating = values.double("averageRating"),
        mediaUrls = values.strings("mediaUrls"),
        optionTypes = values.objects("optionTypes").map { optionType ->
            ProductOptionType(
                id = optionType.string("id"),
                name = optionType.string("name"),
                displayOrder = optionType.int("displayOrder"),
                optionValues = optionType.objects("optionValues")
                    .map { optionValue ->
                        ProductOptionValue(
                            id = optionValue.string("id"),
                            value = optionValue.string("value"),
                            mediaUrl = optionValue.nullableString("mediaUrl"),
                            displayOrder = optionValue.int("displayOrder"),
                        )
                    }
                    .sortedBy(ProductOptionValue::displayOrder),
            )
        }.sortedBy(ProductOptionType::displayOrder),
        variants = values.objects("variants").map { variant ->
            ProductVariant(
                id = variant.string("id"),
                sku = variant.string("sku"),
                price = variant.double("price"),
                salePrice = variant.nullableDouble("salePrice"),
                stock = variant.int("stock"),
                status = variant.string("status"),
                mediaUrl = variant.nullableString("mediaUrl"),
                selectedOptions = variant.objects("selectedOptions").map { option ->
                    SelectedProductOption(
                        optionTypeId = option.string("optionTypeId"),
                        optionValueId = option.string("optionValueId"),
                    )
                },
            )
        },
    )
}