use std::sync::Arc;
use std::sync::RwLock;

use tonic::transport::Channel;

use crate::config::AppConfig;
use crate::error::AppError;
use crate::grpc_call_with_retry;

pub mod wallet {
    include!("../proto/wallet/com.ecommerce.aspnet.wallet.rs");
}

type InnerClient = wallet::wallet_service_client::WalletServiceClient<Channel>;

#[derive(Clone)]
pub struct WalletsClient {
    config: Arc<AppConfig>,
    inner: Arc<RwLock<Option<InnerClient>>>,
}

impl WalletsClient {
    pub fn new(config: &AppConfig) -> Self {
        Self {
            config: Arc::new(config.clone()),
            inner: Arc::new(RwLock::new(None)),
        }
    }

    async fn get_client(&self) -> Result<InnerClient, AppError> {
        {
            let guard = self.inner.read().map_err(|e| {
                AppError::Internal(format!("Failed to acquire read lock on wallet client: {}", e))
            })?;
            if let Some(ref client) = *guard {
                return Ok(client.clone());
            }
        }

        self.connect().await
    }

    async fn connect(&self) -> Result<InnerClient, AppError> {
        let connector = tonic::transport::Endpoint::new(self.config.wallet_service_url.clone())
            .map_err(|e| AppError::Internal(format!("Invalid wallet service URL: {}", e)))?
            .connect()
            .await
            .map_err(|e| {
                AppError::ServiceUnavailable(format!("Cannot connect to wallet service: {}", e))
            })?;

        let client = wallet::wallet_service_client::WalletServiceClient::new(connector);

        {
            let mut guard = self.inner.write().map_err(|e| {
                AppError::Internal(format!(
                    "Failed to acquire write lock on wallet client: {}",
                    e
                ))
            })?;
            *guard = Some(client.clone());
        }

        Ok(client)
    }

    pub async fn get_wallet(&self, user_id: &str) -> Result<wallet::WalletSummary, AppError> {
        let request = wallet::GetWalletRequest {
            user_id: user_id.to_string(),
        };

        grpc_call_with_retry!({
            let mut client = self.get_client().await?,
            client.get_wallet(tonic::Request::new(request.clone())).await,
            client = self.connect().await?,
            "Wallet"
        })
        .map(|resp| resp.into_inner())
    }

    pub async fn list_wallet_transactions(
        &self,
        user_id: &str,
        page: i32,
        page_size: i32,
    ) -> Result<wallet::ListWalletTransactionsResponse, AppError> {
        let request = wallet::ListWalletTransactionsRequest {
            user_id: user_id.to_string(),
            page,
            page_size,
        };

        grpc_call_with_retry!({
            let mut client = self.get_client().await?,
            client
                .list_wallet_transactions(tonic::Request::new(request.clone()))
                .await,
            client = self.connect().await?,
            "Wallet"
        })
        .map(|resp| resp.into_inner())
    }
}
