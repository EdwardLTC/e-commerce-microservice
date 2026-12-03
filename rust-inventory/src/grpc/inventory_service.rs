use sea_orm::DatabaseConnection;
use tonic::{Request, Response, Status};
use uuid::Uuid;

use crate::grpc::pb::inventory_service_server::InventoryService;
use crate::grpc::pb::{
    AdjustStockRequest, AdjustStockResponse, GetStockByVariantIdsRequest,
    GetStockByVariantIdsResponse, StockItem,
};
use crate::services::inventory_service::{self, InventoryError};

pub struct InventoryGrpcService {
    db: DatabaseConnection,
}

impl InventoryGrpcService {
    pub fn new(db: DatabaseConnection) -> Self {
        Self { db }
    }
}

fn map_error(err: InventoryError) -> Status {
    match err {
        InventoryError::InvalidInput(msg) => Status::invalid_argument(msg),
        InventoryError::NotFound(msg) => Status::not_found(msg),
        InventoryError::InsufficientStock(msg) => Status::failed_precondition(msg),
        InventoryError::OptimisticConflict(msg) => Status::aborted(msg),
        InventoryError::Database(msg) => Status::internal(msg),
    }
}

#[tonic::async_trait]
impl InventoryService for InventoryGrpcService {
    async fn adjust_stock(
        &self,
        request: Request<AdjustStockRequest>,
    ) -> Result<Response<AdjustStockResponse>, Status> {
        let req = request.into_inner();
        let variant_id = Uuid::parse_str(&req.variant_id)
            .map_err(|_| Status::invalid_argument("Invalid variant_id UUID"))?;
        let reason = if req.reason.trim().is_empty() {
            None
        } else {
            Some(req.reason)
        };

        let inv = inventory_service::adjust_stock(&self.db, variant_id, req.quantity_delta, reason)
            .await
            .map_err(map_error)?;

        Ok(Response::new(AdjustStockResponse {
            variant_id: inv.variant_id.to_string(),
            available_quantity: inv.available_quantity,
            reserved_quantity: inv.reserved_quantity,
        }))
    }

    async fn get_stock_by_variant_ids(
        &self,
        request: Request<GetStockByVariantIdsRequest>,
    ) -> Result<Response<GetStockByVariantIdsResponse>, Status> {
        let req = request.into_inner();
        let mut uuids = Vec::with_capacity(req.variant_ids.len());
        for raw in req.variant_ids {
            let id = Uuid::parse_str(&raw)
                .map_err(|_| Status::invalid_argument(format!("Invalid variant_id UUID: {raw}")))?;
            uuids.push(id);
        }

        let items = inventory_service::get_stock_by_variant_ids(&self.db, &uuids)
            .await
            .map_err(map_error)?;

        Ok(Response::new(GetStockByVariantIdsResponse {
            items: items
                .into_iter()
                .map(|m| StockItem {
                    variant_id: m.variant_id.to_string(),
                    available_quantity: m.available_quantity,
                    reserved_quantity: m.reserved_quantity,
                })
                .collect(),
        }))
    }
}
