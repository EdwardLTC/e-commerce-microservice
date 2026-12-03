pub mod inventory {
    include!("../proto/inventory/com.ecommerce.rust.inventory.v1.rs");
}

use std::sync::Arc;
use tokio::sync::RwLock;
use tonic::transport::Channel;

use crate::config::AppConfig;
use crate::error::AppError;
use crate::grpc_call_with_retry;

#[derive(Clone)]
struct InventoryServiceClients {
    client: inventory::inventory_service_client::InventoryServiceClient<Channel>,
}

#[derive(Clone)]
pub struct InventoryClient {
    url: String,
    clients: Arc<RwLock<Option<InventoryServiceClients>>>,
}

impl InventoryClient {
    pub fn new(config: &AppConfig) -> Self {
        Self {
            url: config.inventory_service_url.clone(),
            clients: Arc::new(RwLock::new(None)),
        }
    }

    async fn connect(&self) -> Result<InventoryServiceClients, AppError> {
        let mut guard = self.clients.write().await;

        let channel = Channel::from_shared(self.url.clone())
            .map_err(|e| AppError::Internal(format!("Invalid inventory service URL: {}", e)))?;

        let connector = channel.connect().await.map_err(|e| {
            AppError::ServiceUnavailable(format!("Inventory service unavailable: {}", e))
        })?;

        let clients = InventoryServiceClients {
            client: inventory::inventory_service_client::InventoryServiceClient::new(connector),
        };
        *guard = Some(clients.clone());
        Ok(clients)
    }

    async fn get_clients(&self) -> Result<InventoryServiceClients, AppError> {
        {
            let guard = self.clients.read().await;
            if let Some(ref clients) = *guard {
                return Ok(clients.clone());
            }
        }
        self.connect().await
    }

    pub async fn get_stock_by_variant_ids(
        &self,
        variant_ids: Vec<String>,
    ) -> Result<Vec<inventory::StockItem>, AppError> {
        let request = inventory::GetStockByVariantIdsRequest { variant_ids };

        let response = grpc_call_with_retry!({
            let mut client = self.get_clients().await?.client,
            client
                .get_stock_by_variant_ids(tonic::Request::new(request.clone()))
                .await,
            client = self.connect().await?.client,
            "Inventory"
        })?;

        Ok(response.into_inner().items)
    }

    pub async fn adjust_stock(
        &self,
        variant_id: String,
        quantity_delta: i32,
        reason: String,
    ) -> Result<inventory::AdjustStockResponse, AppError> {
        let request = inventory::AdjustStockRequest {
            variant_id,
            quantity_delta,
            reason,
        };

        let response = grpc_call_with_retry!({
            let mut client = self.get_clients().await?.client,
            client
                .adjust_stock(tonic::Request::new(request.clone()))
                .await,
            client = self.connect().await?.client,
            "Inventory"
        })?;

        Ok(response.into_inner())
    }
}
