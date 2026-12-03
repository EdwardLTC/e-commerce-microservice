package edward.ecommerce.app.data.local

import edward.ecommerce.app.domain.model.CartLine
import edward.ecommerce.app.domain.model.ShoppingCart
import edward.ecommerce.app.domain.repository.CartLocalDataSource
import edward.ecommerce.app.domain.repository.CartRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.doubleOrNull

class LocalCartRepository(private val dataSource: CartLocalDataSource) : CartRepository {
    private val mutex = Mutex()

    override suspend fun currentCart(): ShoppingCart = mutex.withLock { loadCart() }

    override suspend fun add(line: CartLine): ShoppingCart = mutate { cart ->
        require(line.quantity > 0) { "Quantity must be greater than zero." }
        require(line.unitPrice >= 0.0) { "Unit price cannot be negative." }
        require(line.stockAtSelection > 0) { "This variant is out of stock." }
        val existing = cart.items.firstOrNull { it.variantId == line.variantId }
        if (existing == null) {
            cart.copy(items = cart.items + line)
        } else {
            cart.copy(items = cart.items.map { item ->
                if (item.variantId == line.variantId) item.copy(quantity = item.quantity + line.quantity) else item
            })
        }
    }

    override suspend fun updateQuantity(variantId: String, quantity: Int): ShoppingCart = mutate { cart ->
        require(quantity > 0) { "Quantity must be greater than zero." }
        require(cart.items.any { it.variantId == variantId }) { "This item is no longer in your cart." }
        cart.copy(items = cart.items.map { item ->
            if (item.variantId == variantId) item.copy(quantity = quantity) else item
        })
    }

    override suspend fun remove(variantId: String): ShoppingCart = mutate { cart ->
        cart.copy(items = cart.items.filterNot { it.variantId == variantId })
    }

    override suspend fun clear(): ShoppingCart = mutate { ShoppingCart() }

    private suspend fun mutate(update: (ShoppingCart) -> ShoppingCart): ShoppingCart = mutex.withLock {
        val updated = update(loadCart())
        dataSource.write(updated.toJson())
        updated
    }

    private suspend fun loadCart(): ShoppingCart {
        val contents = dataSource.read() ?: return ShoppingCart()
        return contents.toShoppingCart()
    }

    private fun ShoppingCart.toJson(): String = JsonObject(
        mapOf(
            "items" to JsonArray(items.map { line ->
                JsonObject(
                    mapOf(
                        "productId" to JsonPrimitive(line.productId),
                        "productName" to JsonPrimitive(line.productName),
                        "variantId" to JsonPrimitive(line.variantId),
                        "variantDescription" to JsonPrimitive(line.variantDescription),
                        "sku" to JsonPrimitive(line.sku),
                        "quantity" to JsonPrimitive(line.quantity),
                        "unitPrice" to JsonPrimitive(line.unitPrice),
                        "stockAtSelection" to JsonPrimitive(line.stockAtSelection),
                        "imageUrl" to (line.imageUrl?.let(::JsonPrimitive) ?: JsonNull),
                    ),
                )
            }),
        ),
    ).toString()

    private fun String.toShoppingCart(): ShoppingCart {
        val items = Json.parseToJsonElement(this).jsonObject["items"]?.jsonArray.orEmpty()
        return ShoppingCart(items.mapNotNull { element ->
            val values = element as? JsonObject ?: return@mapNotNull null
            CartLine(
                productId = values.string("productId"),
                productName = values.string("productName"),
                variantId = values.string("variantId"),
                variantDescription = values.string("variantDescription"),
                sku = values.string("sku"),
                quantity = values["quantity"]?.jsonPrimitive?.intOrNull ?: 0,
                unitPrice = values["unitPrice"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                stockAtSelection = values["stockAtSelection"]?.jsonPrimitive?.intOrNull ?: 0,
                imageUrl = values["imageUrl"]?.let { (it as? JsonPrimitive)?.contentOrNull },
            )
        })
    }

    private fun JsonObject.string(key: String): String =
        (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
}