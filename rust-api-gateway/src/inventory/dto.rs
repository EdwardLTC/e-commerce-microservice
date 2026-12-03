use serde::{Deserialize, Serialize};
use utoipa::ToSchema;

#[derive(Debug, Deserialize, ToSchema)]
pub struct AdjustStockRequest {
    pub variant_id: String,
    pub quantity_delta: i32,
    pub reason: Option<String>,
}

#[derive(Debug, Serialize, ToSchema)]
pub struct InventoryResponse {
    pub variant_id: String,
    pub available_quantity: i32,
    pub reserved_quantity: i32,
}
