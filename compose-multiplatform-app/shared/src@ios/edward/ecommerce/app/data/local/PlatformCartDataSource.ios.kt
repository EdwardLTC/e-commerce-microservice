package edward.ecommerce.app.data.local

import edward.ecommerce.app.domain.repository.CartLocalDataSource
import platform.Foundation.NSUserDefaults

actual fun createPlatformCartDataSource(context: Any?): CartLocalDataSource = IosCartDataSource()

private class IosCartDataSource : CartLocalDataSource {
    private val defaults = NSUserDefaults.standardUserDefaults

    override suspend fun read(): String? = defaults.stringForKey(CART_KEY)

    override suspend fun write(contents: String?) {
        if (contents == null) {
            defaults.removeObjectForKey(CART_KEY)
        } else {
            defaults.setObject(contents, forKey = CART_KEY)
        }
        check(defaults.synchronize()) { "Unable to save the cart" }
    }

    private companion object {
        const val CART_KEY = "ecommerce.cart.contents"
    }
}