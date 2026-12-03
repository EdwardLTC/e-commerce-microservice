package edward.ecommerce.app.data.remote

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CatalogJsonMapperTest {
    @Test
    fun `product listing maps gateway summary fields`() {
        val products = """
            [{
              "id":"p-1","name":"Trail Shoe","description":"Lightweight",
              "brand":"North","minPrice":45.5,"maxPrice":59.0,
              "totalSaleCount":12,"rating":4.6,"mediaUrls":["shoe.png"]
            }]
        """.trimIndent().toProductSummaries()

        assertEquals(1, products.size)
        assertEquals("p-1", products.single().id)
        assertEquals(45.5, products.single().minPrice)
        assertEquals(listOf("shoe.png"), products.single().mediaUrls)
    }

    @Test
    fun `product detail maps options variants stock and sale price`() {
        val product = """
            {
              "id":"p-1","name":"Trail Shoe","description":"Lightweight","brand":"North",
              "totalSaleCount":12,"averageRating":4.8,"mediaUrls":["shoe.png"],
              "optionTypes":[{"id":"color","name":"Color","displayOrder":0,"optionValues":[
                {"id":"blue","value":"Blue","mediaUrl":null,"displayOrder":1},
                {"id":"black","value":"Black","mediaUrl":"black.png","displayOrder":0}
              ]}],
              "variants":[{"id":"v-1","sku":"TRAIL-BLUE","price":60.0,"salePrice":52.0,
                "stock":4,"status":"active","mediaUrl":null,
                "selectedOptions":[{"optionTypeId":"color","optionValueId":"blue"}]}]
            }
        """.trimIndent().toProductDetails()

        assertEquals("p-1", product.id)
        assertEquals("Black", product.optionTypes.single().optionValues.first().value)
        assertEquals("v-1", product.variants.single().id)
        assertEquals(52.0, product.variants.single().currentPrice)
        assertEquals(4, product.variants.single().stock)
        assertEquals("blue", product.variants.single().selectedOptions.single().optionValueId)
        assertNull(product.variants.single().mediaUrl)
    }
}