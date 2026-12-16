mod auth;
mod config;
mod error;
mod grpc;
mod inventory;
mod middleware;
mod orders;
mod products;
mod state;
mod swagger;
mod users;
mod wallet;

use std::net::SocketAddr;
use std::time::Instant;

use axum::body::Body;
use axum::http::{header, HeaderName, HeaderValue, Method, Request, StatusCode};
use axum::middleware::{self as axum_middleware, Next};
use axum::response::{IntoResponse, Response};
use axum::routing::get;
use axum::Json;
use axum::Router;
use tracing::{error, info, warn, Instrument};
use utoipa::OpenApi;
use uuid::Uuid;

use crate::config::AppConfig;
use crate::grpc::inventory_client::InventoryClient;
use crate::grpc::order_client::OrdersClient;
use crate::grpc::product_client::ProductsClient;
use crate::grpc::user_client::UsersClient;
use crate::grpc::wallet_client::WalletsClient;
use crate::state::AppState;
use crate::swagger::docs::ApiDocs;

#[tokio::main]
async fn main() -> Result<(), Box<dyn std::error::Error + Send + Sync>> {
    tracing_subscriber::fmt()
        .with_env_filter(
            tracing_subscriber::EnvFilter::from_default_env()
                .add_directive("rust_api_gateway=info".parse().unwrap()),
        )
        .init();

    // Load configuration
    let config = AppConfig::from_env()?;
    info!("Starting API Gateway on port {}", config.port);

    // Initialize Redis client (lazy - no connection test at startup)
    let redis_client = redis::Client::open(config.redis_url.clone())?;
    info!("Redis client configured (connection will be established lazily)");

    // Initialize gRPC clients (lazy - no connection at startup)
    let user_client = UsersClient::new(&config);
    let wallet_client = WalletsClient::new(&config);
    let product_client = ProductsClient::new(&config);
    let order_client = OrdersClient::new(&config);
    let inventory_client = InventoryClient::new(&config);
    info!("gRPC clients configured (connections will be established lazily)");

    // Create shared state
    let app_state = AppState::new(
        config,
        redis_client,
        user_client,
        wallet_client,
        product_client,
        order_client,
        inventory_client,
    );

    // Build router
    let app = Router::new()
        // Health check
        .route("/health", get(health_check))
        // Swagger UI
        .merge(
            utoipa_swagger_ui::SwaggerUi::new("/swagger-ui")
                .url("/api-docs/openapi.json", ApiDocs::openapi()),
        )
        // Merge module routers
        .merge(auth::router())
        .merge(users::router())
        .merge(wallet::router())
        .merge(products::router())
        .merge(orders::router())
        .merge(inventory::router())
        .layer(axum_middleware::from_fn(request_tracing_middleware))
        .layer(axum_middleware::from_fn(cors_middleware))
        // Share state
        .with_state(app_state.clone());

    // Start server
    let addr = SocketAddr::from(([0, 0, 0, 0], app_state.config.port));
    info!("API Gateway listening on http://{}", addr);
    info!(
        "Swagger UI available at http://localhost:{}/swagger-ui",
        app_state.config.port
    );

    let listener = tokio::net::TcpListener::bind(addr).await?;

    axum::serve(
        listener,
        app.into_make_service_with_connect_info::<SocketAddr>(),
    )
    .await?;

    Ok(())
}

#[utoipa::path(
    get,
    path = "/health",
    tag = "Health",
    responses(
        (status = 200, description = "Service is healthy"),
    ),
)]
pub async fn health_check() -> (axum::http::StatusCode, Json<serde_json::Value>) {
    (
        axum::http::StatusCode::OK,
        Json(serde_json::json!({
            "status": "ok",
            "service": "rust-api-gateway",
        })),
    )
}

async fn request_tracing_middleware(req: Request<Body>, next: Next) -> Response {
    let request_id = req
        .headers()
        .get("x-request-id")
        .and_then(|v| v.to_str().ok())
        .map(str::to_string)
        .unwrap_or_else(|| Uuid::new_v4().to_string());

    let method = req.method().clone();
    let path = req
        .uri()
        .path_and_query()
        .map(|pq| pq.as_str().to_string())
        .unwrap_or_else(|| req.uri().path().to_string());

    let start = Instant::now();
    let span = tracing::info_span!(
        "http_request",
        request_id = %request_id,
        method = %method,
        path = %path
    );

    let mut response = next.run(req).instrument(span).await;
    let latency_ms = start.elapsed().as_millis();
    let status = response.status();

    if status.is_server_error() {
        error!(
            request_id = %request_id,
            method = %method,
            path = %path,
            status = status.as_u16(),
            latency_ms = latency_ms,
            "HTTP request completed with server error"
        );
    } else if status.is_client_error() {
        warn!(
            request_id = %request_id,
            method = %method,
            path = %path,
            status = status.as_u16(),
            latency_ms = latency_ms,
            "HTTP request completed with client error"
        );
    } else {
        info!(
            request_id = %request_id,
            method = %method,
            path = %path,
            status = status.as_u16(),
            latency_ms = latency_ms,
            "HTTP request completed"
        );
    }

    if let Ok(val) = HeaderValue::from_str(&request_id) {
        response
            .headers_mut()
            .insert(HeaderName::from_static("x-request-id"), val);
    }

    response
}

async fn cors_middleware(req: Request<Body>, next: Next) -> Response {
    let mut response = if req.method() == Method::OPTIONS {
        StatusCode::NO_CONTENT.into_response()
    } else {
        next.run(req).await
    };

    let headers = response.headers_mut();
    headers.insert(header::ACCESS_CONTROL_ALLOW_ORIGIN, "*".parse().unwrap());
    headers.insert(
        header::ACCESS_CONTROL_ALLOW_METHODS,
        "GET, POST, PUT, DELETE, OPTIONS".parse().unwrap(),
    );
    headers.insert(
        header::ACCESS_CONTROL_ALLOW_HEADERS,
        "Authorization, Content-Type, X-Request-Id".parse().unwrap(),
    );
    headers.insert(
        header::ACCESS_CONTROL_EXPOSE_HEADERS,
        "X-Request-Id".parse().unwrap(),
    );
    response
}
