use axum::extract::{Path, State};
use axum::http::StatusCode;
use axum::Json;

use crate::error::AppError;
use crate::inventory::dto::{AdjustStockRequest, InventoryResponse};
use crate::middleware::AuthenticatedUser;
use crate::state::AppState;

#[utoipa::path(
    get,
    path = "/inventory/{variant_id}",
    tag = "Inventory",
    params(
        ("variant_id" = String, Path, description = "Variant UUID"),
    ),
    responses(
        (status = 200, description = "Current stock for variant", body = InventoryResponse),
        (status = 404, description = "Inventory not found", body = crate::error::ErrorResponse),
    ),
)]
pub async fn get_stock(
    State(state): State<AppState>,
    _auth: AuthenticatedUser,
    Path(variant_id): Path<String>,
) -> Result<(StatusCode, Json<InventoryResponse>), AppError> {
    let items = state
        .inventory_client
        .get_stock_by_variant_ids(vec![variant_id.clone()])
        .await?;

    let item = items.into_iter().next().ok_or_else(|| AppError::GrpcError {
        code: tonic::Code::NotFound as u32,
        details: format!("Inventory not found for variant {}", variant_id),
    })?;

    Ok((
        StatusCode::OK,
        Json(InventoryResponse {
            variant_id: item.variant_id,
            available_quantity: item.available_quantity,
            reserved_quantity: item.reserved_quantity,
        }),
    ))
}

#[utoipa::path(
    post,
    path = "/inventory/adjust",
    tag = "Inventory",
    request_body = AdjustStockRequest,
    responses(
        (status = 200, description = "Adjusted inventory", body = InventoryResponse),
        (status = 400, description = "Invalid input", body = crate::error::ErrorResponse),
    ),
)]
pub async fn adjust_stock(
    State(state): State<AppState>,
    _auth: AuthenticatedUser,
    Json(req): Json<AdjustStockRequest>,
) -> Result<(StatusCode, Json<InventoryResponse>), AppError> {
    let resp = state
        .inventory_client
        .adjust_stock(
            req.variant_id,
            req.quantity_delta,
            req.reason.unwrap_or_default(),
        )
        .await?;

    Ok((
        StatusCode::OK,
        Json(InventoryResponse {
            variant_id: resp.variant_id,
            available_quantity: resp.available_quantity,
            reserved_quantity: resp.reserved_quantity,
        }),
    ))
}
