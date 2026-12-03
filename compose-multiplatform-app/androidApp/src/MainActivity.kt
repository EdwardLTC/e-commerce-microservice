package edward.ecommerce.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import edward.ecommerce.app.domain.repository.InMemoryCartDataSource
import edward.ecommerce.app.core.storage.createPlatformTokenStore
import edward.ecommerce.app.data.local.createPlatformCartDataSource

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            App(
                tokenStore = createPlatformTokenStore(applicationContext),
                cartDataSource = createPlatformCartDataSource(applicationContext),
            )
        }
    }
}

@Preview
@Composable
fun AppAndroidPreview() {
    App(edward.ecommerce.app.core.storage.InMemoryTokenStore(), InMemoryCartDataSource())
}
