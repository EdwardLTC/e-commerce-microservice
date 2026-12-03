#[derive(Debug, Clone)]
pub struct AppConfig {
    pub port: u16,
    pub jwt_secret: String,
    pub jwt_issuer: String,
    pub jwt_audience: String,
    pub access_token_ttl_seconds: u64,
    pub refresh_token_ttl_seconds: u64,
    pub redis_url: String,
    pub user_service_url: String,
    pub wallet_service_url: String,
    pub product_service_url: String,
    pub order_service_url: String,
    pub inventory_service_url: String,
}

impl AppConfig {
    pub fn from_env() -> Result<Self, String> {
        dotenvy::dotenv().ok();
        let jwt_secret = std::env::var("JWT_SECRET").map_err(|_| {
            "JWT_SECRET must be set to a unique secret of at least 32 bytes".to_string()
        })?;
        validate_jwt_secret(&jwt_secret)?;

        let port = env_var("PORT", "3000")
            .parse()
            .map_err(|_| "PORT must be a valid port number".to_string())?;
        let access_token_ttl_seconds = env_var("JWT_ACCESS_TOKEN_TTL_SECONDS", "900")
            .parse()
            .map_err(|_| "JWT_ACCESS_TOKEN_TTL_SECONDS must be a positive integer".to_string())?;
        let refresh_token_ttl_seconds = env_var("JWT_REFRESH_TOKEN_TTL_SECONDS", "2592000")
            .parse()
            .map_err(|_| "JWT_REFRESH_TOKEN_TTL_SECONDS must be a positive integer".to_string())?;

        if access_token_ttl_seconds == 0 || refresh_token_ttl_seconds == 0 {
            return Err("JWT access and refresh token lifetimes must be positive".to_string());
        }
        if refresh_token_ttl_seconds <= access_token_ttl_seconds {
            return Err(
                "JWT refresh token lifetime must exceed the access token lifetime".to_string(),
            );
        }
        if access_token_ttl_seconds > 3_600 {
            return Err("JWT access token lifetime must not exceed one hour".to_string());
        }
        if refresh_token_ttl_seconds > 7_776_000 {
            return Err("JWT refresh token lifetime must not exceed 90 days".to_string());
        }

        let jwt_issuer = env_var("JWT_ISSUER", "rust-api-gateway");
        let jwt_audience = env_var("JWT_AUDIENCE", "e-commerce-api");
        if jwt_issuer.trim().is_empty() || jwt_audience.trim().is_empty() {
            return Err("JWT_ISSUER and JWT_AUDIENCE must not be empty".to_string());
        }

        Ok(Self {
            port,
            jwt_secret,
            jwt_issuer,
            jwt_audience,
            access_token_ttl_seconds,
            refresh_token_ttl_seconds,
            redis_url: env_var("REDIS_CONNECTION", "redis://localhost:6379"),
            user_service_url: env_var("USER_SERVICE_URL", "http://localhost:5232"),
            wallet_service_url: env_var("WALLET_SERVICE_URL", "http://localhost:5233"),
            product_service_url: env_var("PRODUCT_SERVICE_URL", "http://localhost:2003"),
            order_service_url: env_var("ORDER_SERVICE_URL", "http://localhost:2000"),
            inventory_service_url: env_var("INVENTORY_SERVICE_URL", "http://localhost:2004"),
        })
    }
}

fn validate_jwt_secret(secret: &str) -> Result<(), String> {
    if secret.len() < 32 {
        return Err("JWT_SECRET must contain at least 32 bytes".to_string());
    }
    Ok(())
}

fn env_var(key: &str, default: &str) -> String {
    std::env::var(key).unwrap_or_else(|_| default.to_string())
}

#[cfg(test)]
mod tests {
    use super::validate_jwt_secret;

    #[test]
    fn jwt_secret_requires_at_least_32_bytes() {
        assert!(validate_jwt_secret("short secret").is_err());
        assert!(validate_jwt_secret("0123456789abcdef0123456789abcdef").is_ok());
    }
}
