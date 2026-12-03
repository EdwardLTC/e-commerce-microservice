pub mod dto;
pub mod routes;

use axum::routing::{get, post};
use axum::Router;

use crate::state::AppState;

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/inventory/{variant_id}", get(routes::get_stock))
        .route("/inventory/adjust", post(routes::adjust_stock))
}
