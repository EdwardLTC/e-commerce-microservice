use std::time::Duration;

use rdkafka::config::ClientConfig;
use rdkafka::consumer::{CommitMode, Consumer, StreamConsumer};
use rdkafka::Message;
use sea_orm::DatabaseConnection;
use tracing::{error, info, warn};

use crate::avro::{
    deserialize_order_created, deserialize_payment_failed, deserialize_payment_success,
};
use crate::config::InventoryRuntimeConfig;
use crate::services::inventory_service;

const TOPIC_ORDER_CREATED: &str = "order.created";
const TOPIC_PAYMENT_SUCCESS: &str = "payment.success";
const TOPIC_PAYMENT_FAIL: &str = "payment.fail";

pub async fn run_consumer(db: DatabaseConnection, cfg: InventoryRuntimeConfig) {
    let consumer: StreamConsumer = match ClientConfig::new()
        .set("group.id", &cfg.kafka_group_id)
        .set("bootstrap.servers", &cfg.kafka_brokers)
        .set("broker.address.family", "v4")
        .set("enable.auto.commit", "false")
        .set("auto.offset.reset", "earliest")
        .set("session.timeout.ms", "10000")
        .create()
    {
        Ok(c) => c,
        Err(e) => {
            error!("Failed to create Kafka consumer: {e}");
            return;
        }
    };

    if let Err(e) = consumer.subscribe(&[
        TOPIC_ORDER_CREATED,
        TOPIC_PAYMENT_SUCCESS,
        TOPIC_PAYMENT_FAIL,
    ]) {
        error!("Failed to subscribe to Kafka topics: {e}");
        return;
    }

    info!(
        brokers = %cfg.kafka_brokers,
        group_id = %cfg.kafka_group_id,
        "Kafka inventory consumer started"
    );

    loop {
        match consumer.recv().await {
            Err(e) => {
                warn!("Kafka consumer receive error: {e}");
                tokio::time::sleep(Duration::from_secs(2)).await;
            }
            Ok(msg) => {
                let topic = msg.topic();
                let Some(payload) = msg.payload() else {
                    if let Err(e) = consumer.commit_message(&msg, CommitMode::Async) {
                        error!("Failed to commit empty Kafka message: {e}");
                    }
                    continue;
                };

                let result = match topic {
                    TOPIC_ORDER_CREATED => match deserialize_order_created(payload) {
                        Ok(evt) => {
                            inventory_service::reserve_stock_for_order(
                                &db,
                                &evt.order_id,
                                evt.temporary_price,
                                &evt.items,
                                cfg.reservation_ttl_minutes,
                            )
                            .await
                        }
                        Err(e) => {
                            error!("Failed to deserialize order.created Avro payload: {e}");
                            Ok(())
                        }
                    },
                    TOPIC_PAYMENT_SUCCESS => match deserialize_payment_success(payload) {
                        Ok(evt) => inventory_service::confirm_stock_for_order(&db, &evt.order_id).await,
                        Err(e) => {
                            error!("Failed to deserialize payment.success Avro payload: {e}");
                            Ok(())
                        }
                    },
                    TOPIC_PAYMENT_FAIL => match deserialize_payment_failed(payload) {
                        Ok(evt) => {
                            inventory_service::release_stock_for_order(
                                &db,
                                &evt.order_id,
                                Some(evt.fail_reason),
                            )
                            .await
                        }
                        Err(e) => {
                            error!("Failed to deserialize payment.fail Avro payload: {e}");
                            Ok(())
                        }
                    },
                    other => {
                        warn!(topic = %other, "Received message for unexpected topic");
                        Ok(())
                    }
                };

                match result {
                    Ok(()) => {
                        if let Err(e) = consumer.commit_message(&msg, CommitMode::Async) {
                            error!("Failed to commit Kafka offset: {e}");
                        }
                    }
                    Err(e) => {
                        error!(topic = %topic, "Error processing Kafka event: {e}");
                        tokio::time::sleep(Duration::from_secs(1)).await;
                    }
                }
            }
        }
    }
}
