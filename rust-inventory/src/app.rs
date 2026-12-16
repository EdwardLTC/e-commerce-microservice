use std::net::SocketAddr;
use std::path::Path;

use async_trait::async_trait;
use axum::Router as AxumRouter;
use loco_rs::{
    app::{AppContext, Hooks, Initializer},
    bgworker::Queue,
    boot::{create_app, BootResult, StartMode},
    config::Config,
    controller::AppRoutes,
    environment::Environment,
    task::Tasks,
    Result,
};
use migration::Migrator;
use tonic::transport::Server;
use tracing::{error, info};

use crate::config::InventoryRuntimeConfig;
use crate::grpc::inventory_service::InventoryGrpcService;
use crate::grpc::pb::inventory_service_server::InventoryServiceServer;
use crate::kafka::{consumer, outbox_publisher};

pub struct App;

#[async_trait]
impl Hooks for App {
    fn app_name() -> &'static str {
        env!("CARGO_CRATE_NAME")
    }

    fn app_version() -> String {
        format!(
            "{} ({})",
            env!("CARGO_PKG_VERSION"),
            option_env!("BUILD_SHA").unwrap_or("dev")
        )
    }

    async fn boot(
        mode: StartMode,
        environment: &Environment,
        config: Config,
    ) -> Result<BootResult> {
        create_app::<Self, Migrator>(mode, environment, config).await
    }

    async fn initializers(_ctx: &AppContext) -> Result<Vec<Box<dyn Initializer>>> {
        Ok(vec![])
    }

    fn routes(_ctx: &AppContext) -> AppRoutes {
        AppRoutes::with_default_routes()
    }

    async fn after_routes(router: AxumRouter, ctx: &AppContext) -> Result<AxumRouter> {
        let runtime_cfg = InventoryRuntimeConfig::from_env();

        if let Err(error) = outbox_publisher::ensure_produced_topics(&runtime_cfg).await {
            let message = format!("Failed to ensure Kafka topics at startup: {error}");
            return Err(loco_rs::Error::string(&message));
        }

        // 1. Spawn Tonic gRPC server
        let grpc_addr: SocketAddr = format!("{}:{}", runtime_cfg.grpc_host, runtime_cfg.grpc_port)
            .parse()
            .expect("Invalid GRPC_HOST:GRPC_PORT");
        let grpc_db = ctx.db.clone();
        tokio::spawn(async move {
            info!("Starting Inventory gRPC server on {grpc_addr}");
            let svc = InventoryGrpcService::new(grpc_db);
            if let Err(e) = Server::builder()
                .add_service(InventoryServiceServer::new(svc))
                .serve(grpc_addr)
                .await
            {
                error!("Inventory gRPC server failed: {e}");
            }
        });

        // 2. Spawn Kafka consumer (order.created, payment.success, payment.fail)
        let consumer_db = ctx.db.clone();
        let consumer_cfg = runtime_cfg.clone();
        tokio::spawn(async move {
            consumer::run_consumer(consumer_db, consumer_cfg).await;
        });

        // 3. Spawn Kafka Transactional Outbox publisher only when polling fallback is enabled
        // (by default, Debezium CDC streams inventory.kafka_outbox via PostgreSQL WAL)
        if runtime_cfg.outbox_polling_enabled {
            let outbox_db = ctx.db.clone();
            let outbox_cfg = runtime_cfg.clone();
            tokio::spawn(async move {
                outbox_publisher::run_outbox_publisher(outbox_db, outbox_cfg).await;
            });
        } else {
            info!("Outbox polling publisher disabled (Debezium CDC mode)");
        }

        // 4. Spawn stale reservation expiration sweeper
        let sweeper_db = ctx.db.clone();
        let sweeper_cfg = runtime_cfg.clone();
        tokio::spawn(async move {
            outbox_publisher::run_reservation_sweeper(sweeper_db, sweeper_cfg).await;
        });

        Ok(router)
    }

    async fn connect_workers(_ctx: &AppContext, _queue: &Queue) -> Result<()> {
        Ok(())
    }

    fn register_tasks(_tasks: &mut Tasks) {}

    async fn truncate(_ctx: &AppContext) -> Result<()> {
        Ok(())
    }

    async fn seed(_ctx: &AppContext, _base: &Path) -> Result<()> {
        Ok(())
    }
}
