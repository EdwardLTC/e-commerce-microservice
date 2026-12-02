pub mod dto;
pub mod routes;
pub mod session;

use axum::routing::post;
use axum::Router;

use crate::state::AppState;

pub fn router() -> Router<AppState> {
    Router::new()
        // Public routes
        .route("/auth/login", post(routes::login))
        .route("/auth/refresh", post(routes::refresh))
        .route("/auth/register", post(routes::register))
        // Protected routes
        .route("/auth/logout", post(routes::logout))
        .route("/auth/change-password", post(routes::change_password))
}
