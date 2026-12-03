use std::sync::Arc;

use crate::config::AppConfig;
use crate::grpc::inventory_client::InventoryClient;
use crate::grpc::order_client::OrdersClient;
use crate::grpc::product_client::ProductsClient;
use crate::grpc::user_client::UsersClient;
use crate::grpc::wallet_client::WalletsClient;

// Shared application state passed to all handlers
#[derive(Clone)]
pub struct AppState {
    pub config: Arc<AppConfig>,
    pub redis_client: redis::Client,
    pub user_client: UsersClient,
    pub wallet_client: WalletsClient,
    pub product_client: ProductsClient,
    pub order_client: OrdersClient,
    pub inventory_client: InventoryClient,
}

impl AppState {
    pub fn new(
        config: AppConfig,
        redis_client: redis::Client,
        user_client: UsersClient,
        wallet_client: WalletsClient,
        product_client: ProductsClient,
        order_client: OrdersClient,
        inventory_client: InventoryClient,
    ) -> Self {
        Self {
            config: Arc::new(config),
            redis_client,
            user_client,
            wallet_client,
            product_client,
            order_client,
            inventory_client,
        }
    }
}

// JWT claims extracted from the Bearer token
#[derive(Debug, Clone, serde::Serialize, serde::Deserialize)]
pub struct AuthClaims {
    #[serde(rename = "sub")]
    pub id: String,
    pub email: String,
    pub jit: String,
    pub sid: String,
    pub token_use: String,
    pub iat: usize,
    pub exp: usize,
    pub iss: String,
    pub aud: String,
}

// Login session stored in Redis
#[derive(Debug, Clone, serde::Serialize, serde::Deserialize)]
pub struct LoginSession {
    pub session_id: String,
    pub user_id: String,
    pub email: String,
    pub refresh_token_hash: String,
    pub status: String,
    pub ip: String,
    pub user_agent: String,
    pub created_at: String,
    pub expired_at: String,
}
