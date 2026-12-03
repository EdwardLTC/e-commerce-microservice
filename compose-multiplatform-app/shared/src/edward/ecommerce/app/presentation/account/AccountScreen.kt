package edward.ecommerce.app.presentation.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import edward.ecommerce.app.core.ui.LoadingPanel
import edward.ecommerce.app.core.ui.NoticePanel
import edward.ecommerce.app.core.ui.ShopperButton
import edward.ecommerce.app.core.ui.spacing
import edward.ecommerce.app.presentation.auth.AccountUiState

@Composable
fun AccountScreen(
    state: AccountUiState,
    onSignOut: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(MaterialTheme.spacing.large),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
    ) {
        Text("Your account", style = MaterialTheme.typography.headlineMedium)
        if (state.isLoading || state.isCheckingSession) LoadingPanel("Loading your account")
        state.error?.let { NoticePanel(it, isError = true) }
        state.message?.let { NoticePanel(it) }
        if (state.profile != null) {
            val profile = state.profile
            Text(profile.name, style = MaterialTheme.typography.titleLarge)
            Text(profile.email, style = MaterialTheme.typography.bodyLarge)
            ShopperButton(label = "Sign out", onClick = onSignOut, enabled = !state.isLoading)
        } else if (state.error != null) {
            ShopperButton(label = "Retry", onClick = onRetry)
        }
    }
}