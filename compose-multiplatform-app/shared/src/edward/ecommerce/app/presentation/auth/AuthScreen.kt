package edward.ecommerce.app.presentation.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import edward.ecommerce.app.core.ui.ErrorPanel
import edward.ecommerce.app.core.ui.LoadingPanel
import edward.ecommerce.app.core.ui.NoticePanel
import edward.ecommerce.app.core.ui.ShopperButton
import edward.ecommerce.app.core.ui.ShopperTextField
import edward.ecommerce.app.core.ui.spacing

@Composable
fun AuthScreen(
    state: AccountUiState,
    onSignIn: (email: String, password: String) -> Unit,
    onRegister: (name: String, email: String, password: String) -> Unit,
    onRetrySession: () -> Unit,
) {
    var isRegistration by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    LaunchedEffect(state.message) {
        if (state.message == "Account created. Sign in to continue.") isRegistration = false
    }

    if (state.isCheckingSession) {
        LoadingPanel("Checking your account", Modifier.fillMaxSize())
        return
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(MaterialTheme.spacing.large),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
    ) {
        Text("Welcome to the shop", style = MaterialTheme.typography.headlineMedium)
        Text(
            if (isRegistration) "Create an account to start browsing." else "Sign in to browse the catalog and manage your orders.",
            style = MaterialTheme.typography.bodyLarge,
        )
        if (isRegistration) {
            ShopperTextField(name, { name = it }, "Name")
        }
        ShopperTextField(email, { email = it }, "Email", keyboardType = KeyboardType.Email)
        ShopperTextField(password, { password = it }, "Password", isPassword = true)
        state.message?.let { NoticePanel(it) }
        state.error?.let { ErrorPanel(it, onRetrySession) }
        ShopperButton(
            label = if (isRegistration) "Create account" else "Sign in",
            onClick = {
                if (isRegistration) onRegister(name, email, password) else onSignIn(email, password)
            },
            enabled = !state.isLoading,
        )
        if (state.isLoading) LoadingPanel("Please wait")
        TextButton(onClick = {
            isRegistration = !isRegistration
            password = ""
        }) {
            Text(
                if (isRegistration) "Already have an account? Sign in" else "New here? Create an account",
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}