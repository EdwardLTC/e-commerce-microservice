package edward.ecommerce.app.data.remote

import edward.ecommerce.app.core.storage.SessionTokens
import edward.ecommerce.app.domain.model.CustomerProfile
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

internal fun String.toCustomerProfile(): CustomerProfile {
    val values = Json.parseToJsonElement(this).jsonObject
    return CustomerProfile(
        id = values.string("id"),
        name = values.string("name"),
        email = values.string("email"),
    )
}

internal fun String.toSessionTokenResponse(): SessionTokens {
    val values = Json.parseToJsonElement(this).jsonObject
    return SessionTokens(
        accessToken = values.string("access_token"),
        refreshToken = values.string("refresh_token"),
        expiresIn = values.long("expires_in"),
        tokenType = values.string("token_type"),
    )
}