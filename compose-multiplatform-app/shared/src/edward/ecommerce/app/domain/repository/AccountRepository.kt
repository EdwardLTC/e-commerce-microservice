package edward.ecommerce.app.domain.repository

import edward.ecommerce.app.domain.model.CustomerProfile

interface AccountRepository {
    suspend fun register(name: String, email: String, password: String): CustomerProfile
    suspend fun login(email: String, password: String): CustomerProfile
    suspend fun currentProfile(): CustomerProfile?
    suspend fun logout()
}