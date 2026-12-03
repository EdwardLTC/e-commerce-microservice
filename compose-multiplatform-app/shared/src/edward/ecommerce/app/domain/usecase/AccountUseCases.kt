package edward.ecommerce.app.domain.usecase

import edward.ecommerce.app.domain.repository.AccountRepository

class RegisterAccountUseCase(private val repository: AccountRepository) {
    suspend operator fun invoke(name: String, email: String, password: String) =
        repository.register(name, email, password)
}

class LoginUseCase(private val repository: AccountRepository) {
    suspend operator fun invoke(email: String, password: String) = repository.login(email, password)
}

class LoadCurrentProfileUseCase(private val repository: AccountRepository) {
    suspend operator fun invoke() = repository.currentProfile()
}

class LogoutUseCase(private val repository: AccountRepository) {
    suspend operator fun invoke() = repository.logout()
}