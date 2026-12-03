package edward.ecommerce.app.presentation.auth

import edward.ecommerce.app.domain.model.CustomerProfile
import edward.ecommerce.app.domain.repository.AccountRepository
import edward.ecommerce.app.domain.usecase.LoadCurrentProfileUseCase
import edward.ecommerce.app.domain.usecase.LoginUseCase
import edward.ecommerce.app.domain.usecase.LogoutUseCase
import edward.ecommerce.app.domain.usecase.RegisterAccountUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class AccountViewModelTest {
    @Test
    fun `invalid email is rejected without making a repository call`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val repository = FakeAccountRepository()
            val viewModel = repository.viewModel()
            advanceUntilIdle()

            viewModel.signIn("not-an-email", "password")

            assertEquals("Enter a valid email address.", viewModel.state.value.error)
            assertEquals(0, repository.loginCalls)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `registration directs the shopper to sign in and login exposes profile`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val repository = FakeAccountRepository()
            val viewModel = repository.viewModel()
            advanceUntilIdle()

            viewModel.register("Ada Shopper", "ada@example.com", "secret")
            advanceUntilIdle()

            assertNull(viewModel.state.value.profile)
            assertEquals("Account created. Sign in to continue.", viewModel.state.value.message)

            viewModel.signIn("ada@example.com", "secret")
            advanceUntilIdle()

            assertEquals(repository.profile, viewModel.state.value.profile)
            assertEquals(1, repository.loginCalls)
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun FakeAccountRepository.viewModel() = AccountViewModel(
        registerAccount = RegisterAccountUseCase(this),
        login = LoginUseCase(this),
        loadCurrentProfile = LoadCurrentProfileUseCase(this),
        logoutAccount = LogoutUseCase(this),
    )

    private class FakeAccountRepository : AccountRepository {
        val profile = CustomerProfile("u-1", "Ada Shopper", "ada@example.com")
        var loginCalls = 0

        override suspend fun register(name: String, email: String, password: String) = profile

        override suspend fun login(email: String, password: String): CustomerProfile {
            loginCalls += 1
            return profile
        }

        override suspend fun currentProfile(): CustomerProfile? = null

        override suspend fun logout() = Unit
    }
}