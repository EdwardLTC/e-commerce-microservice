use axum::extract::FromRequestParts;
use axum::http::{header::AUTHORIZATION, request::Parts};
use jsonwebtoken::{decode, Algorithm, DecodingKey, Validation};
use tracing::debug;

use crate::auth::session::get_session;
use crate::error::AppError;
use crate::state::{AppState, AuthClaims};

#[derive(Debug, Clone)]
pub struct AuthenticatedUser(pub AuthClaims);

impl FromRequestParts<AppState> for AuthenticatedUser {
    type Rejection = AppError;

    async fn from_request_parts(
        parts: &mut Parts,
        state: &AppState,
    ) -> Result<Self, Self::Rejection> {
        let token = parts
            .headers
            .get(AUTHORIZATION)
            .and_then(|value| value.to_str().ok())
            .and_then(parse_bearer_token)
            .ok_or_else(|| AppError::Unauthorized("Missing token".to_string()))?;

        let claims = validate_auth(state, token).await?;
        Ok(AuthenticatedUser(claims))
    }
}

fn parse_bearer_token(header: &str) -> Option<&str> {
    let (scheme, token) = header.split_once(' ')?;
    if !scheme.eq_ignore_ascii_case("Bearer")
        || token.is_empty()
        || token.contains(char::is_whitespace)
    {
        return None;
    }
    Some(token)
}

pub fn decode_access_token(state: &AppState, token: &str) -> Result<AuthClaims, AppError> {
    decode_claims(
        token,
        &state.config.jwt_secret,
        &state.config.jwt_issuer,
        &state.config.jwt_audience,
    )
}

fn decode_claims(
    token: &str,
    secret: &str,
    issuer: &str,
    audience: &str,
) -> Result<AuthClaims, AppError> {
    // Verify JWT token
    let mut validation = Validation::new(Algorithm::HS256);
    validation.set_issuer(&[issuer]);
    validation.set_audience(&[audience]);
    validation.required_spec_claims.extend(
        ["iat", "iss", "aud", "sub", "jti"]
            .into_iter()
            .map(str::to_string),
    );

    let claims = decode::<AuthClaims>(
        token,
        &DecodingKey::from_secret(secret.as_bytes()).map_err(|e| {
            debug!("Failed to create JWT decoding key: {}", e);
            AppError::Unauthorized("Invalid JWT configuration".to_string())
        })?,
        &validation,
    )
    .map_err(|e| {
        debug!("JWT validation failed: {}", e);
        AppError::Unauthorized("Invalid or expired token".to_string())
    })?
    .claims;

    if claims.token_use != "access" {
        return Err(AppError::Unauthorized(
            "Invalid or expired token".to_string(),
        ));
    }

    Ok(claims)
}

pub async fn validate_auth(state: &AppState, token: &str) -> Result<AuthClaims, AppError> {
    let claims = decode_access_token(state, token)?;
    // Check session in Redis
    let session = get_session(state, &claims.sid).await?;

    let session = session.ok_or_else(|| AppError::Unauthorized("Session not found".to_string()))?;

    if session.status != "active"
        || session.session_id != claims.sid
        || session.user_id != claims.id
        || session.email != claims.email
    {
        return Err(AppError::Unauthorized("Session is not active".to_string()));
    }

    Ok(claims)
}
