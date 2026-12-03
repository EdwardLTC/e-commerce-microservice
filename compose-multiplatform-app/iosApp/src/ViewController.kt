package edward.ecommerce.app

import androidx.compose.ui.window.ComposeUIViewController
import edward.ecommerce.app.core.storage.createPlatformTokenStore
import edward.ecommerce.app.data.local.createPlatformCartDataSource

fun ViewController() = ComposeUIViewController {
    App(
        tokenStore = createPlatformTokenStore(),
        cartDataSource = createPlatformCartDataSource(),
    )
}
