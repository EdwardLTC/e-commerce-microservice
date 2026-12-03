package edward.ecommerce.app.data.remote

import edward.ecommerce.app.domain.model.CartLine
import edward.ecommerce.app.domain.model.ShippingBillingAddress
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

class OrderJsonMapperTest {
    @Test
    fun `checkout payload uses gateway item and address fields`() {
        val payload = Json.parseToJsonElement(
            checkoutRequestJson(
                items = listOf(
                    CartLine("product-1", "Shoe", "variant-1", "Blue", "SHOE-BLUE", 2, 19.5, 5, null),
                ),
                addresses = ShippingBillingAddress("12 Lake Road", "12 Lake Road"),
            ),
        ).jsonObject

        val item = payload["items"]!!.jsonArray.single().jsonObject
        assertEquals("variant-1", item["variant_id"]!!.jsonPrimitive.content)
        assertEquals(2, item["quantity"]!!.jsonPrimitive.content.toInt())
        assertEquals(19.5, item["unit_price"]!!.jsonPrimitive.content.toDouble())
        assertEquals("12 Lake Road", payload["shipping_address"]!!.jsonPrimitive.content)
        assertEquals("12 Lake Road", payload["billing_address"]!!.jsonPrimitive.content)
    }

    @Test
    fun `order page maps pagination metadata totals addresses and line items`() {
        val page = """
            {
              "orders":[{
                "id":"order-1","customerId":"customer-1","status":2,
                "subtotal":39.0,"tax":3.9,"shippingCost":4.0,"total":46.9,
                "shippingAddress":"12 Lake Road","billingAddress":"12 Lake Road",
                "items":[{"id":"line-1","productId":"product-1","variantId":"variant-1",
                  "productName":"Trail Shoe","unitPrice":19.5,"quantity":2,"totalPrice":39.0}]
              }],
              "totalCount":21,"currentPage":2,"totalPages":2
            }
        """.trimIndent().toOrderPage()

        assertEquals(21, page.totalCount)
        assertEquals(2, page.currentPage)
        assertEquals(2, page.totalPages)
        assertEquals(46.9, page.orders.single().total)
        assertEquals("12 Lake Road", page.orders.single().shippingAddress)
        assertEquals("Trail Shoe", page.orders.single().items.single().productName)
        assertEquals(2, page.orders.single().items.single().quantity)
    }
}