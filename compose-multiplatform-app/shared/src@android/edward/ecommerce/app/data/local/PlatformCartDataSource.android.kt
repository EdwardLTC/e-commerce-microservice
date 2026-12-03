package edward.ecommerce.app.data.local

import android.content.Context
import edward.ecommerce.app.domain.repository.CartLocalDataSource

actual fun createPlatformCartDataSource(context: Any?): CartLocalDataSource =
    AndroidCartDataSource(requireNotNull(context as? Context) { "Android Context is required" })

private class AndroidCartDataSource(context: Context) : CartLocalDataSource {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    override suspend fun read(): String? = preferences.getString(CART_KEY, null)

    override suspend fun write(contents: String?) {
        val editor = preferences.edit()
        if (contents == null) editor.remove(CART_KEY) else editor.putString(CART_KEY, contents)
        check(editor.commit()) { "Unable to save the cart" }
    }

    private companion object {
        const val PREFERENCES_NAME = "ecommerce_cart"
        const val CART_KEY = "cart_contents"
    }
}