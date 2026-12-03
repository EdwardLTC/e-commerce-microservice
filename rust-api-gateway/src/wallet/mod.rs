pub mod dto;
pub mod routes;

use axum::routing::get;
use axum::Router;

use crate::state::AppState;

pub fn router() -> Router<AppState> {
    Router::new()
        .route("/wallet", get(routes::get_wallet))
        .route("/wallet/transactions", get(routes::list_wallet_transactions))
}
