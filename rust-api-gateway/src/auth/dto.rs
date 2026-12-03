#[derive(Debug, serde::Deserialize, utoipa::ToSchema)]
pub struct LoginRequest {
    /// User email address
    pub email: String,
    /// User password
    pub password: String,
}

#[derive(Debug, serde::Deserialize, utoipa::ToSchema)]
pub struct RegisterRequest {
    /// User email address
    pub email: String,
    /// User password
    pub password: String,
    /// User display name
    pub name: String,
    /// Phone number
    pub phone_number: String,
}

#[derive(Debug, serde::Deserialize, utoipa::ToSchema)]
pub struct ChangePasswordRequest {
    /// Current password
    pub old_password: String,
    /// New password to set
    pub new_password: String,
}

#[derive(Debug, serde::Serialize, utoipa::ToSchema)]
pub struct AuthTokenResponse {
    /// JWT access token
    pub access_token: String,
    /// Opaque refresh token; rotate it by calling `/auth/refresh`
    pub refresh_token: String,
    /// Access token lifetime in seconds
    pub expires_in: u64,
    /// Token type to use in the Authorization header
    pub token_type: String,
}

#[derive(Debug, serde::Deserialize, utoipa::ToSchema)]
pub struct RefreshTokenRequest {
    /// Current refresh token; it is invalidated when exchanged
    pub refresh_token: String,
}

#[derive(Debug, serde::Serialize, utoipa::ToSchema)]
pub struct UserProfileResponse {
    /// User ID
    pub id: String,
    /// User display name
    pub name: String,
    /// User email address
    pub email: String,
}

#[derive(Debug, serde::Serialize, utoipa::ToSchema)]
pub struct VerifyTokenResponse {
    /// Authenticated user ID
    pub user_id: String,
    /// Authenticated user email
    pub email: String,
    /// Active session ID
    pub session_id: String,
}
