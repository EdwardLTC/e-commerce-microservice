package edward.ecommerce.app.data.remote

import edward.ecommerce.app.domain.model.CartLine
import edward.ecommerce.app.domain.model.OrderConfirmation
import edward.ecommerce.app.domain.model.OrderLine
import edward.ecommerce.app.domain.model.OrderPage
import edward.ecommerce.app.domain.model.OrderSummary
import edward.ecommerce.app.domain.model.ShippingBillingAddress
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

internal fun checkoutRequestJson(
    items: List<CartLine>,
    addresses: ShippingBillingAddress,
): String = JsonObject(
    mapOf(
        "items" to JsonArray(items.map { line ->
            JsonObject(
                mapOf(
                    "variant_id" to JsonPrimitive(line.variantId),
                    "quantity" to JsonPrimitive(line.quantity),
                    "unit_price" to JsonPrimitive(line.unitPrice),
                ),
            )
        }),
        "shipping_address" to JsonPrimitive(addresses.shippingAddress),
        "billing_address" to JsonPrimitive(addresses.billingAddress),
    ),
).toString()

internal fun String.toOrderConfirmation(): OrderConfirmation {
    val values = Json.parseToJsonElement(this).jsonObject
    return OrderConfirmation(
        id = values.string("id"),
        status = values.int("status"),
    )
}

internal fun String.toOrderPage(): OrderPage {
    val values = Json.parseToJsonElement(this).jsonObject
    return OrderPage(
        orders = values["orders"]?.jsonArray?.map { element ->
            val order = element.jsonObject
            OrderSummary(
                id = order.string("id"),
                customerId = order.string("customerId"),
                status = order.int("status"),
                subtotal = order.double("subtotal"),
                tax = order.double("tax"),
                shippingCost = order.double("shippingCost"),
                total = order.double("total"),
                shippingAddress = order.string("shippingAddress"),
                billingAddress = order.string("billingAddress"),
                items = order["items"]?.jsonArray?.map { itemElement ->
                    val item = itemElement.jsonObject
                    OrderLine(
                        id = item.string("id"),
                        productId = item.string("productId"),
                        variantId = item.string("variantId"),
                        productName = item.string("productName"),
                        unitPrice = item.double("unitPrice"),
                        quantity = item.int("quantity"),
                        totalPrice = item.double("totalPrice"),
                    )
                }.orEmpty(),
            )
        }.orEmpty(),
        totalCount = values.int("totalCount"),
        currentPage = values.int("currentPage"),
        totalPages = values.int("totalPages"),
    )
}