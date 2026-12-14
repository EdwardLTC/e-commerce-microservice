use std::time::Duration;

use base64::{engine::general_purpose::STANDARD as BASE64, Engine as _};
use chrono::Utc;
use rdkafka::admin::{AdminClient, AdminOptions, NewTopic, TopicReplication};
use rdkafka::client::DefaultClientContext;
use rdkafka::config::ClientConfig;
use rdkafka::error::RDKafkaErrorCode;
use rdkafka::producer::{FutureProducer, FutureRecord};
use sea_orm::{
    ActiveModelTrait, ColumnTrait, DatabaseConnection, EntityTrait, QueryFilter, QueryOrder,
    QuerySelect, Set,
};
use tracing::{error, info, warn};

use crate::config::InventoryRuntimeConfig;
use crate::models::{kafka_outbox, outbox_status};
use crate::services::inventory_service;

const MAX_ATTEMPTS: i32 = 10;

pub async fn ensure_produced_topics(cfg: &InventoryRuntimeConfig) -> Result<(), String> {
    let admin: AdminClient<DefaultClientContext> = ClientConfig::new()
        .set("bootstrap.servers", &cfg.kafka_brokers)
        .set("broker.address.family", "v4")
        .create()
        .map_err(|e| format!("Failed to create Kafka admin client: {e}"))?;

    let topics = [
        NewTopic::new(
            inventory_service::TOPIC_STOCK_REDUCTION_SUCCESS,
            3,
            TopicReplication::Fixed(1),
        ),
        NewTopic::new(
            inventory_service::TOPIC_STOCK_REDUCTION_FAIL,
            3,
            TopicReplication::Fixed(1),
        ),
    ];
    let options = AdminOptions::new().operation_timeout(Some(Duration::from_secs(10)));
    let results = admin
        .create_topics(&topics, &options)
        .await
        .map_err(|e| format!("Failed to create Kafka topics: {e}"))?;

    let mut failures = Vec::new();
    for result in results {
        match result {
            Ok(topic) => info!(topic = %topic, "Kafka topic created"),
            Err((topic, RDKafkaErrorCode::TopicAlreadyExists)) => {
                info!(topic = %topic, "Kafka topic already exists")
            }
            Err((topic, error)) => failures.push(format!("{topic}: {error:?}")),
        }
    }

    if failures.is_empty() {
        Ok(())
    } else {
        Err(format!(
            "Failed to ensure Kafka topics: {}",
            failures.join(", ")
        ))
    }
}

pub async fn run_outbox_publisher(db: DatabaseConnection, cfg: InventoryRuntimeConfig) {
    let producer: FutureProducer = match ClientConfig::new()
        .set("bootstrap.servers", &cfg.kafka_brokers)
        .set("broker.address.family", "v4")
        .set("message.timeout.ms", "10000")
        .set("acks", "all")
        .create()
    {
        Ok(p) => p,
        Err(e) => {
            error!("Failed to create Kafka producer for outbox: {e}");
            return;
        }
    };

    info!(
        brokers = %cfg.kafka_brokers,
        poll_interval_ms = cfg.outbox_poll_interval_ms,
        "Kafka outbox publisher started"
    );

    let poll_interval = Duration::from_millis(cfg.outbox_poll_interval_ms);

    loop {
        if let Err(e) = requeue_stale_processing(&db).await {
            warn!("Failed to requeue stale outbox rows: {e}");
        }

        match fetch_pending_batch(&db, cfg.outbox_batch_size as u64).await {
            Ok(rows) if !rows.is_empty() => {
                for row in rows {
                    publish_single_row(&db, &producer, row).await;
                }
            }
            Ok(_) => {}
            Err(e) => {
                warn!("Failed to poll kafka_outbox: {e}");
            }
        }

        tokio::time::sleep(poll_interval).await;
    }
}

pub async fn run_reservation_sweeper(db: DatabaseConnection, cfg: InventoryRuntimeConfig) {
    let interval = Duration::from_secs(cfg.reservation_sweep_interval_secs);
    info!(
        interval_secs = cfg.reservation_sweep_interval_secs,
        "Stale reservation expiration sweeper started"
    );

    loop {
        tokio::time::sleep(interval).await;
        match inventory_service::expire_stale_reservations(&db).await {
            Ok(0) => {}
            Ok(n) => info!("Expired and released {n} stale stock reservation(s)"),
            Err(e) => warn!("Failed to sweep stale reservations: {e}"),
        }
    }
}

async fn requeue_stale_processing(db: &DatabaseConnection) -> Result<(), sea_orm::DbErr> {
    use sea_orm::ConnectionTrait;
    db.execute_unprepared(
        "UPDATE inventory.kafka_outbox \
         SET status = 'PENDING', updated_at = CURRENT_TIMESTAMP \
         WHERE status = 'PROCESSING' AND updated_at < CURRENT_TIMESTAMP - INTERVAL '60 seconds'",
    )
    .await?;
    Ok(())
}

async fn fetch_pending_batch(
    db: &DatabaseConnection,
    limit: u64,
) -> Result<Vec<kafka_outbox::Model>, sea_orm::DbErr> {
    kafka_outbox::Entity::find()
        .filter(kafka_outbox::Column::Status.eq(outbox_status::PENDING))
        .order_by_asc(kafka_outbox::Column::CreatedAt)
        .limit(limit)
        .all(db)
        .await
}

async fn publish_single_row(
    db: &DatabaseConnection,
    producer: &FutureProducer,
    row: kafka_outbox::Model,
) {
    let now = Utc::now().fixed_offset();
    let id = row.id;
    let topic = row.topic.clone();
    let message_key = row.message_key.clone();
    let attempts = row.attempts;

    let mut active: kafka_outbox::ActiveModel = row.clone().into();
    active.status = Set(outbox_status::PROCESSING.to_string());
    active.updated_at = Set(now);
    if let Err(e) = active.update(db).await {
        warn!(outbox_id = %id, "Failed to mark outbox PROCESSING: {e}");
        return;
    }

    let payload = match BASE64.decode(&row.payload_base64) {
        Ok(bytes) => bytes,
        Err(e) => {
            mark_failed(db, row, format!("Invalid base64 payload: {e}")).await;
            return;
        }
    };

    let mut record = FutureRecord::to(&topic).payload(&payload);
    if let Some(ref key) = message_key {
        record = record.key(key);
    }

    match producer.send(record, Duration::from_secs(10)).await {
        Ok(_) => {
            let mut done: kafka_outbox::ActiveModel = row.into();
            done.status = Set(outbox_status::PUBLISHED.to_string());
            done.published_at = Set(Some(Utc::now().fixed_offset()));
            done.updated_at = Set(Utc::now().fixed_offset());
            if let Err(e) = done.update(db).await {
                warn!(outbox_id = %id, "Published to Kafka but failed to mark PUBLISHED: {e}");
            }
        }
        Err((e, _)) => {
            let next_attempts = attempts + 1;
            let next_status = if next_attempts >= MAX_ATTEMPTS {
                outbox_status::FAILED
            } else {
                outbox_status::PENDING
            };
            let mut retry: kafka_outbox::ActiveModel = row.into();
            retry.status = Set(next_status.to_string());
            retry.attempts = Set(next_attempts);
            retry.error_message = Set(Some(e.to_string()));
            retry.updated_at = Set(Utc::now().fixed_offset());
            if let Err(db_err) = retry.update(db).await {
                warn!(outbox_id = %id, "Failed to update retry state: {db_err}");
            }
        }
    }
}

async fn mark_failed(db: &DatabaseConnection, row: kafka_outbox::Model, err: String) {
    let mut failed: kafka_outbox::ActiveModel = row.into();
    failed.status = Set(outbox_status::FAILED.to_string());
    failed.error_message = Set(Some(err));
    failed.updated_at = Set(Utc::now().fixed_offset());
    let _ = failed.update(db).await;
}
