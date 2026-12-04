package edward.ecommerce.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import edward.ecommerce.app.core.storage.InMemoryTokenStore
import edward.ecommerce.app.core.storage.SecureTokenStore
import edward.ecommerce.app.core.ui.spacing
import edward.ecommerce.app.domain.repository.CartLocalDataSource
import edward.ecommerce.app.domain.repository.InMemoryCartDataSource

@Composable fun App(tokenStore: SecureTokenStore, cartDataSource: CartLocalDataSource) {}

@Composable
private fun FoundationScreen(title: String) {
    Column(
            modifier = Modifier.fillMaxSize().padding(MaterialTheme.spacing.large),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
    ) {
        Text("E-commerce", style = MaterialTheme.typography.headlineMedium)
        Text(title, style = MaterialTheme.typography.titleLarge)
    }
}

@Preview
@Composable
private fun AppPreview() {
    App(InMemoryTokenStore(), InMemoryCartDataSource())
}
