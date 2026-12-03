package edward.ecommerce.app.data.local

import edward.ecommerce.app.domain.model.CartLine
import edward.ecommerce.app.domain.repository.CartLocalDataSource
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LocalCartRepositoryTest {
    @Test
    fun `cart persists across repository instances and preserves the price snapshot`() = runTest {
        val storage = FakeCartDataSource()
        val firstRepository = LocalCartRepository(storage)
        firstRepository.add(cartLine(quantity = 1, unitPrice = 19.5))
        val updated = firstRepository.add(cartLine(quantity = 2, unitPrice = 25.0))

        val restartedRepository = LocalCartRepository(storage)
        val restored = restartedRepository.currentCart()

        assertEquals(1, updated.items.size)
        assertEquals(3, restored.items.single().quantity)
        assertEquals(19.5, restored.items.single().unitPrice)
        assertEquals(58.5, restored.subtotal)
        assertEquals(3, restored.itemCount)
    }

    @Test
    fun `cart quantity updates removals and invalid quantities are handled`() = runTest {
        val repository = LocalCartRepository(FakeCartDataSource())
        repository.add(cartLine())

        val updated = repository.updateQuantity("variant-1", 4)
        assertEquals(4, updated.items.single().quantity)
        assertFailsWith<IllegalArgumentException> { repository.updateQuantity("variant-1", 0) }
        assertEquals(0, repository.remove("variant-1").itemCount)
    }

    private fun cartLine(quantity: Int = 1, unitPrice: Double = 19.5) = CartLine(
        productId = "product-1",
        productName = "Trail Shoe",
        variantId = "variant-1",
        variantDescription = "Color: Blue",
        sku = "TRAIL-BLUE",
        quantity = quantity,
        unitPrice = unitPrice,
        stockAtSelection = 8,
        imageUrl = "shoe.png",
    )

    private class FakeCartDataSource : CartLocalDataSource {
        var contents: String? = null

        override suspend fun read(): String? = contents

        override suspend fun write(contents: String?) {
            this.contents = contents
        }
    }
}