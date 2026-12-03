use std::net::SocketAddr;

use axum::extract::{ConnectInfo, State};
use axum::http::{header, HeaderMap, HeaderValue, StatusCode};
use axum::response::{IntoResponse, Response};
use axum::Json;
use chrono::{Duration, Utc};
use jsonwebtoken::{encode, Algorithm, EncodingKey, Header};
use sha2::{Digest, Sha256};
use uuid::Uuid;

use crate::auth::dto::*;
use crate::auth::session::{
    create_session, delete_session, find_refresh_session, get_session, invalidate_user_sessions,
    rotate_refresh_token, RotationResult,
};
use crate::error::AppError;
use crate::middleware::AuthenticatedUser;
use crate::state::{AppState, AuthClaims, LoginSession};

#[utoipa::path(
    post,
    path = "/auth/login",
    tag = "Auth",
    request_body = LoginRequest,
    responses(
        (status = 200, description = "Login successful", body = AuthTokenResponse),
        (status = 500, description = "Internal server error", body = crate::error::ErrorResponse),
    ),
)]
pub async fn login(
    ConnectInfo(addr): ConnectInfo<SocketAddr>,
    headers: HeaderMap,
    State(state): State<AppState>,
    Json(login_req): Json<LoginRequest>,
) -> Result<Response, AppError> {
    let user = state
        .user_client
        .get_user_by_email_and_password(&login_req.email, &login_req.password)
        .await?;

    let str_ip = &addr.ip().to_string();

    let ip = headers
        .get("x-real-ip")
        .and_then(|v| v.to_str().ok())
        .unwrap_or(str_ip);

    let user_agent = headers
        .get("user-agent")
        .and_then(|v| v.to_str().ok())
        .unwrap_or("unknown");

    let session_id = Uuid::new_v4().to_string();
    let refresh_token = create_refresh_token(&session_id);
    let refresh_token_hash = hash_refresh_token(&refresh_token);
    let now = Utc::now();
    let session_expiration = now
        + Duration::seconds(
            i64::try_from(state.config.refresh_token_ttl_seconds).map_err(|_| {
                AppError::Internal("Refresh token lifetime is out of range".to_string())
            })?,
        );
    let session = LoginSession {
        session_id: session_id.clone(),
        user_id: user.id.clone(),
        email: user.email.clone(),
        refresh_token_hash,
        status: "active".to_string(),
        ip: ip.to_string(),
        user_agent: user_agent.to_string(),
        created_at: now.to_rfc3339(),
        expired_at: session_expiration.to_rfc3339(),
    };
    let access_token = create_access_token(&state, &user.id, &user.email, &session_id)?;

    create_session(&state, &session, state.config.refresh_token_ttl_seconds).await?;

    Ok(token_response(&state, access_token, refresh_token))
}

#[utoipa::path(
    post,
    path = "/auth/refresh",
    tag = "Auth",
    request_body = RefreshTokenRequest,
    responses(
        (status = 200, description = "Refresh token exchanged and rotated", body = AuthTokenResponse),
        (status = 401, description = "Invalid, expired, or reused refresh token", body = crate::error::ErrorResponse),
    ),
)]
pub async fn refresh(
    State(state): State<AppState>,
    Json(refresh_req): Json<RefreshTokenRequest>,
) -> Result<Response, AppError> {
    if refresh_req.refresh_token.len() > 256 {
        return Err(invalid_refresh_token());
    }

    let old_hash = hash_refresh_token(&refresh_req.refresh_token);
    let Some((session_id, was_used)) = find_refresh_session(&state, &old_hash).await? else {
        return Err(invalid_refresh_token());
    };
    if was_used {
        delete_session(&state, &session_id).await?;
        return Err(invalid_refresh_token());
    }

    let mut session = get_session(&state, &session_id)
        .await?
        .filter(|session| session.status == "active" && session.session_id == session_id)
        .ok_or_else(invalid_refresh_token)?;

    let refresh_token = create_refresh_token(&session_id);
    let new_hash = hash_refresh_token(&refresh_token);
    let access_token = create_access_token(&state, &session.user_id, &session.email, &session_id)?;
    session.refresh_token_hash = new_hash.clone();

    match rotate_refresh_token(&state, &session, &old_hash, &new_hash).await? {
        RotationResult::Rotated => Ok(token_response(&state, access_token, refresh_token)),
        RotationResult::Invalid => Err(invalid_refresh_token()),
        RotationResult::Reused => {
            delete_session(&state, &session_id).await?;
            Err(invalid_refresh_token())
        }
        RotationResult::Collision => Err(AppError::Internal(
            "Could not rotate refresh token".to_string(),
        )),
    }
}

#[utoipa::path(
    post,
    path = "/auth/register",
    tag = "Auth",
    request_body = RegisterRequest,
    responses(
        (status = 201, description = "User registered successfully", body = UserProfileResponse),
        (status = 500, description = "Internal server error", body = crate::error::ErrorResponse),
    ),
)]
pub async fn register(
    State(state): State<AppState>,
    Json(register_req): Json<RegisterRequest>,
) -> Result<(StatusCode, Json<UserProfileResponse>), AppError> {
    let user = state
        .user_client
        .create_user(
            &register_req.email,
            &register_req.password,
            &register_req.name,
            &register_req.phone_number,
        )
        .await?;

    Ok((
        StatusCode::CREATED,
        Json(UserProfileResponse {
            id: user.id,
            name: user.name,
            email: user.email,
        }),
    ))
}

#[utoipa::path(
    post,
    path = "/auth/logout",
    tag = "Auth",
    responses(
        (status = 200, description = "Logout successful"),
        (status = 401, description = "Unauthorized", body = crate::error::ErrorResponse),
    ),
)]
pub async fn logout(
    State(state): State<AppState>,
    AuthenticatedUser(claims): AuthenticatedUser,
) -> Result<StatusCode, AppError> {
    delete_session(&state, &claims.sid).await?;
    Ok(StatusCode::OK)
}

#[utoipa::path(
    post,
    path = "/auth/change-password",
    tag = "Auth",
    request_body = ChangePasswordRequest,
    responses(
        (status = 200, description = "Password changed successfully"),
        (status = 401, description = "Unauthorized", body = crate::error::ErrorResponse),
    ),
)]
pub async fn change_password(
    State(state): State<AppState>,
    AuthenticatedUser(claims): AuthenticatedUser,
    Json(change_req): Json<ChangePasswordRequest>,
) -> Result<StatusCode, AppError> {
    state
        .user_client
        .change_password(
            &claims.id,
            &change_req.old_password,
            &change_req.new_password,
        )
        .await?;

    invalidate_user_sessions(&state, &claims.id).await?;

    Ok(StatusCode::OK)
}

#[utoipa::path(
    get,
    path = "/auth/verify",
    tag = "Auth",
    security(("bearer_auth" = [])),
    responses(
        (status = 200, description = "Token is valid", body = VerifyTokenResponse),
        (status = 401, description = "Unauthorized", body = crate::error::ErrorResponse),
    ),
)]
pub async fn verify_token(
    AuthenticatedUser(claims): AuthenticatedUser,
) -> Json<VerifyTokenResponse> {
    Json(VerifyTokenResponse {
        user_id: claims.id,
        email: claims.email,
        session_id: claims.sid,
    })
}

fn create_access_token(
    state: &AppState,
    user_id: &str,
    email: &str,
    session_id: &str,
) -> Result<String, AppError> {
    let now = Utc::now().timestamp().max(0) as usize;
    let ttl = usize::try_from(state.config.access_token_ttl_seconds)
        .map_err(|_| AppError::Internal("Access token lifetime is out of range".to_string()))?;
    let exp = now
        .checked_add(ttl)
        .ok_or_else(|| AppError::Internal("Access token expiration is out of range".to_string()))?;
    let claims = AuthClaims {
        id: user_id.to_string(),
        email: email.to_string(),
        jit: Uuid::new_v4().to_string(),
        sid: session_id.to_string(),
        token_use: "access".to_string(),
        iat: now,
        exp,
        iss: state.config.jwt_issuer.clone(),
        aud: state.config.jwt_audience.clone(),
    };

    let encoding_key = EncodingKey::from_secret(state.config.jwt_secret.as_bytes())
        .map_err(|error| AppError::Internal(format!("Invalid JWT signing key: {error}")))?;

    encode(&Header::new(Algorithm::HS256), &claims, &encoding_key)
        .map_err(|error| AppError::Internal(format!("Failed to create access token: {error}")))
}

fn create_refresh_token(session_id: &str) -> String {
    format!(
        "rt1_{}_{}_{}",
        session_id,
        Uuid::new_v4().simple(),
        Uuid::new_v4().simple()
    )
}

fn hash_refresh_token(token: &str) -> String {
    Sha256::digest(token.as_bytes())
        .iter()
        .map(|byte| format!("{byte:02x}"))
        .collect()
}

fn invalid_refresh_token() -> AppError {
    AppError::Unauthorized("Invalid or expired refresh token".to_string())
}

fn token_response(state: &AppState, access_token: String, refresh_token: String) -> Response {
    let mut response = (
        StatusCode::OK,
        Json(AuthTokenResponse {
            access_token,
            refresh_token,
            expires_in: state.config.access_token_ttl_seconds,
            token_type: "Bearer".to_string(),
        }),
    )
        .into_response();
    response
        .headers_mut()
        .insert(header::CACHE_CONTROL, HeaderValue::from_static("no-store"));
    response
        .headers_mut()
        .insert(header::PRAGMA, HeaderValue::from_static("no-cache"));
    response
}

#[cfg(test)]
mod tests {
    use super::{create_refresh_token, hash_refresh_token};

    #[test]
    fn refresh_tokens_are_session_bound_and_hashed_before_storage() {
        let token = create_refresh_token("session-id");
        assert!(token.starts_with("rt1_session-id_"));
        assert_ne!(hash_refresh_token(&token), token);
        assert_eq!(hash_refresh_token(&token).len(), 64);
        assert_ne!(create_refresh_token("session-id"), token);
    }
}
