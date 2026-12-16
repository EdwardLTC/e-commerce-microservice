use std::env;

#[derive(Clone, Debug)]
pub struct InventoryRuntimeConfig {
    pub grpc_host: String,
    pub grpc_port: u16,
    pub kafka_brokers: String,
    pub kafka_group_id: String,
    pub outbox_polling_enabled: bool,
    pub outbox_poll_interval_ms: u64,
    pub outbox_batch_size: i64,
    pub reservation_ttl_minutes: i64,
    pub reservation_sweep_interval_secs: u64,
}

impl InventoryRuntimeConfig {
    pub fn from_env() -> Self {
        Self {
            grpc_host: env::var("GRPC_HOST").unwrap_or_else(|_| "0.0.0.0".to_string()),
            grpc_port: env::var("GRPC_PORT")
                .ok()
                .and_then(|v| v.parse().ok())
                .unwrap_or(2004),
            kafka_brokers: env::var("KAFKA_BROKERS")
                .unwrap_or_else(|_| "127.0.0.1:9092".to_string()),
            kafka_group_id: env::var("KAFKA_GROUP_ID")
                .unwrap_or_else(|_| "inventory-consumer-group".to_string()),
            outbox_polling_enabled: env::var("OUTBOX_POLLING_ENABLED")
                .ok()
                .map(|v| matches!(v.trim().to_ascii_lowercase().as_str(), "1" | "true" | "yes"))
                .unwrap_or(false),
            outbox_poll_interval_ms: env::var("OUTBOX_POLL_INTERVAL_MS")
                .ok()
                .and_then(|v| v.parse().ok())
                .unwrap_or(2000),
            outbox_batch_size: env::var("OUTBOX_BATCH_SIZE")
                .ok()
                .and_then(|v| v.parse().ok())
                .unwrap_or(100),
            reservation_ttl_minutes: env::var("RESERVATION_TTL_MINUTES")
                .ok()
                .and_then(|v| v.parse().ok())
                .unwrap_or(15),
            reservation_sweep_interval_secs: env::var("RESERVATION_SWEEP_INTERVAL_SECS")
                .ok()
                .and_then(|v| v.parse().ok())
                .unwrap_or(30),
        }
    }
}
