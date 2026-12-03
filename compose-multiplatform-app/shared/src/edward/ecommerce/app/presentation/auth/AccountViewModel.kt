package edward.ecommerce.app.presentation.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import edward.ecommerce.app.domain.model.CustomerProfile
import edward.ecommerce.app.domain.usecase.LoadCurrentProfileUseCase
import edward.ecommerce.app.domain.usecase.LoginUseCase
import edward.ecommerce.app.domain.usecase.LogoutUseCase
import edward.ecommerce.app.domain.usecase.RegisterAccountUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class AccountUiState(
    val isCheckingSession: Boolean = true,
    val isLoading: Boolean = false,
    val profile: CustomerProfile? = null,
    val message: String? = null,
    val error: String? = null,
)

class AccountViewModel(
    private val registerAccount: RegisterAccountUseCase,
    private val login: LoginUseCase,
    private val loadCurrentProfile: LoadCurrentProfileUseCase,
    private val logoutAccount: LogoutUseCase,
) : ViewModel() {
    private val mutableState = MutableStateFlow(AccountUiState())
    val state: StateFlow<AccountUiState> = mutableState.asStateFlow()

    init {
        restoreSession()
    }

    fun restoreSession() {
        if (mutableState.value.isLoading) return
        mutableState.value = mutableState.value.copy(isCheckingSession = true, error = null)
        viewModelScope.launch {
            try {
                val profile = loadCurrentProfile()
                mutableState.value = AccountUiState(isCheckingSession = false, profile = profile)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                mutableState.value = AccountUiState(
                    isCheckingSession = false,
                    error = exception.message ?: "Unable to restore your session. Try again.",
                )
            }
        }
    }

    fun register(name: String, email: String, password: String) {
        val validationError = validateRegistration(name, email, password)
        if (validationError != null) {
            mutableState.value = mutableState.value.copy(error = validationError, message = null)
            return
        }
        if (mutableState.value.isLoading) return
        mutableState.value = mutableState.value.copy(isLoading = true, error = null, message = null)
        viewModelScope.launch {
            try {
                registerAccount(name.trim(), email.trim(), password)
                mutableState.value = AccountUiState(
                    isCheckingSession = false,
                    message = "Account created. Sign in to continue.",
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                mutableState.value = AccountUiState(
                    isCheckingSession = false,
                    error = exception.message ?: "Registration failed. Try again.",
                )
            }
        }
    }

    fun signIn(email: String, password: String) {
        val validationError = validateSignIn(email, password)
        if (validationError != null) {
            mutableState.value = mutableState.value.copy(error = validationError, message = null)
            return
        }
        if (mutableState.value.isLoading) return
        mutableState.value = mutableState.value.copy(isLoading = true, error = null, message = null)
        viewModelScope.launch {
            try {
                val profile = login(email.trim(), password)
                mutableState.value = AccountUiState(isCheckingSession = false, profile = profile)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                mutableState.value = AccountUiState(
                    isCheckingSession = false,
                    error = exception.message ?: "Sign in failed. Try again.",
                )
            }
        }
    }

    fun signOut() {
        if (mutableState.value.isLoading) return
        mutableState.value = mutableState.value.copy(isLoading = true, error = null, message = null)
        viewModelScope.launch {
            val logoutError = try {
                logoutAccount()
                null
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                exception.message ?: "Signed out locally; the gateway could not confirm logout."
            }
            mutableState.value = AccountUiState(
                isCheckingSession = false,
                message = if (logoutError == null) "Signed out." else null,
                error = logoutError,
            )
        }
    }

    private fun validateSignIn(email: String, password: String): String? = when {
        !isValidEmail(email) -> "Enter a valid email address."
        password.isBlank() -> "Enter your password."
        else -> null
    }

    private fun validateRegistration(name: String, email: String, password: String): String? = when {
        name.isBlank() -> "Enter your name."
        !isValidEmail(email) -> "Enter a valid email address."
        password.isBlank() -> "Enter a password."
        else -> null
    }

    private fun isValidEmail(email: String): Boolean =
        email.trim().let { it.contains('@') && !it.contains(' ') }
}