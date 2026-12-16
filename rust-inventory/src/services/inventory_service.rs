use std::collections::BTreeMap;
use std::time::Duration;

use base64::{engine::general_purpose::STANDARD as BASE64, Engine as _};
use chrono::{Duration as ChronoDuration, Utc};
use sea_orm::sea_query::Expr;
use sea_orm::{
    ActiveModelTrait, ColumnTrait, DatabaseConnection, DbErr, EntityTrait, QueryFilter,
    QueryOrder, QuerySelect, Set, TransactionTrait,
};
use tracing::{info, warn};
use uuid::Uuid;

use crate::avro::{
    serialize_stock_reduction_failed, serialize_stock_reduction_success, OrderCreatedItem,
    StockReductionFailedEvent, StockReductionSuccessEvent,
};
use crate::models::{
    inventories, inventory_movements, kafka_outbox, movement_type, outbox_status,
    reservation_status, stock_reservation_items, stock_reservations,
};

pub const TOPIC_STOCK_REDUCTION_SUCCESS: &str = "stock.reduction.success";
pub const TOPIC_STOCK_REDUCTION_FAIL: &str = "stock.reduction.fail";
const MAX_OCC_RETRIES: u32 = 5;

#[derive(Debug, Clone)]
pub enum InventoryError {
    InvalidInput(String),
    NotFound(String),
    InsufficientStock(String),
    OptimisticConflict(String),
    Database(String),
}

impl std::fmt::Display for InventoryError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            Self::InvalidInput(msg) => write!(f, "Invalid input: {msg}"),
            Self::NotFound(msg) => write!(f, "Not found: {msg}"),
            Self::InsufficientStock(msg) => write!(f, "Insufficient stock: {msg}"),
            Self::OptimisticConflict(msg) => write!(f, "Concurrent modification conflict: {msg}"),
            Self::Database(msg) => write!(f, "Database error: {msg}"),
        }
    }
}

impl std::error::Error for InventoryError {}

impl From<DbErr> for InventoryError {
    fn from(err: DbErr) -> Self {
        Self::Database(err.to_string())
    }
}

/// Adjust available stock (positive for restock, negative for manual write-off).
/// Uses Optimistic Concurrency Control (`version`) with automatic retry, and
/// auto-upserts a new inventory row if none exists yet and `quantity_delta >= 0`.
pub async fn adjust_stock(
    db: &DatabaseConnection,
    variant_id: Uuid,
    quantity_delta: i32,
    reason: Option<String>,
) -> Result<inventories::Model, InventoryError> {
    for attempt in 0..MAX_OCC_RETRIES {
        match adjust_stock_once(db, variant_id, quantity_delta, reason.clone()).await {
            Err(InventoryError::OptimisticConflict(_)) if attempt + 1 < MAX_OCC_RETRIES => {
                tokio::time::sleep(Duration::from_millis(10 * (attempt as u64 + 1))).await;
                continue;
            }
            other => return other,
        }
    }

    Err(InventoryError::OptimisticConflict(format!(
        "Exhausted retries adjusting stock for variant {variant_id}"
    )))
}

async fn adjust_stock_once(
    db: &DatabaseConnection,
    variant_id: Uuid,
    quantity_delta: i32,
    reason: Option<String>,
) -> Result<inventories::Model, InventoryError> {
    let txn = db.begin().await?;
    let now = Utc::now().fixed_offset();

    let updated = match inventories::Entity::find()
        .filter(inventories::Column::VariantId.eq(variant_id))
        .one(&txn)
        .await?
    {
        Some(inv) => {
            let new_available = inv.available_quantity + quantity_delta;
            if new_available < 0 {
                return Err(InventoryError::InsufficientStock(format!(
                    "Cannot adjust variant {variant_id} by {quantity_delta}: available is {}",
                    inv.available_quantity
                )));
            }

            let res = inventories::Entity::update_many()
                .col_expr(
                    inventories::Column::AvailableQuantity,
                    Expr::value(new_available),
                )
                .col_expr(inventories::Column::Version, Expr::value(inv.version + 1))
                .col_expr(inventories::Column::UpdatedAt, Expr::value(now))
                .filter(inventories::Column::Id.eq(inv.id))
                .filter(inventories::Column::Version.eq(inv.version))
                .exec(&txn)
                .await?;

            if res.rows_affected == 0 {
                return Err(InventoryError::OptimisticConflict(format!(
                    "Version mismatch on adjust_stock for variant {variant_id}"
                )));
            }

            inventory_movements::ActiveModel {
                id: Set(Uuid::new_v4()),
                variant_id: Set(variant_id),
                order_id: Set(None),
                movement_type: Set(movement_type::ADJUST.to_string()),
                quantity_delta: Set(quantity_delta),
                available_after: Set(new_available),
                reserved_after: Set(inv.reserved_quantity),
                reason: Set(reason),
                created_at: Set(now),
            }
            .insert(&txn)
            .await?;

            inventories::Model {
                available_quantity: new_available,
                version: inv.version + 1,
                updated_at: now,
                ..inv
            }
        }
        None => {
            if quantity_delta < 0 {
                return Err(InventoryError::InsufficientStock(format!(
                    "Cannot adjust variant {variant_id} by {quantity_delta}: available is 0"
                )));
            }

            let created = inventories::ActiveModel {
                id: Set(Uuid::new_v4()),
                variant_id: Set(variant_id),
                available_quantity: Set(quantity_delta),
                reserved_quantity: Set(0),
                version: Set(1),
                created_at: Set(now),
                updated_at: Set(now),
            }
            .insert(&txn)
            .await?;

            inventory_movements::ActiveModel {
                id: Set(Uuid::new_v4()),
                variant_id: Set(variant_id),
                order_id: Set(None),
                movement_type: Set(movement_type::ADJUST.to_string()),
                quantity_delta: Set(quantity_delta),
                available_after: Set(quantity_delta),
                reserved_after: Set(0),
                reason: Set(reason),
                created_at: Set(now),
            }
            .insert(&txn)
            .await?;

            created
        }
    };

    txn.commit().await?;
    Ok(updated)
}

pub async fn get_stock_by_variant_ids(
    db: &DatabaseConnection,
    variant_ids: &[Uuid],
) -> Result<Vec<inventories::Model>, InventoryError> {
    if variant_ids.is_empty() {
        return Ok(vec![]);
    }

    let rows = inventories::Entity::find()
        .filter(inventories::Column::VariantId.is_in(variant_ids.to_vec()))
        .all(db)
        .await?;

    Ok(rows)
}

pub async fn get_stock_by_variant_id(
    db: &DatabaseConnection,
    variant_id: Uuid,
) -> Result<Option<inventories::Model>, InventoryError> {
    let row = inventories::Entity::find()
        .filter(inventories::Column::VariantId.eq(variant_id))
        .one(db)
        .await?;
    Ok(row)
}

/// Reserve stock for an `order.created` event using Optimistic Concurrency Control (`version`),
/// quantity aggregation by variant, atomic reservation + outbox enqueueing, and
/// idempotent order-level deduplication.
pub async fn reserve_stock_for_order(
    db: &DatabaseConnection,
    order_id: &str,
    temporary_price: f64,
    items: &[OrderCreatedItem],
    ttl_minutes: i64,
) -> Result<(), InventoryError> {
    for attempt in 0..MAX_OCC_RETRIES {
        match reserve_stock_once(db, order_id, temporary_price, items, ttl_minutes).await {
            Err(InventoryError::OptimisticConflict(_)) if attempt + 1 < MAX_OCC_RETRIES => {
                tokio::time::sleep(Duration::from_millis(15 * (attempt as u64 + 1))).await;
                continue;
            }
            other => return other,
        }
    }

    Err(InventoryError::OptimisticConflict(format!(
        "Exhausted OCC retries reserving stock for order {order_id}"
    )))
}

async fn reserve_stock_once(
    db: &DatabaseConnection,
    order_id: &str,
    temporary_price: f64,
    items: &[OrderCreatedItem],
    ttl_minutes: i64,
) -> Result<(), InventoryError> {
    let txn = db.begin().await?;

    if let Some(existing) = stock_reservations::Entity::find()
        .filter(stock_reservations::Column::OrderId.eq(order_id))
        .one(&txn)
        .await?
    {
        info!(
            order_id = %order_id,
            status = %existing.status,
            "Duplicate order.created event ignored (reservation already exists)"
        );
        txn.commit().await?;
        return Ok(());
    }

    // Aggregate quantities by variant_id
    let mut aggregated: BTreeMap<Uuid, i32> = BTreeMap::new();
    for item in items {
        if item.quantity <= 0 {
            return record_failed_reservation(
                txn,
                order_id,
                format!(
                    "Invalid quantity {} for variant {}",
                    item.quantity, item.variant_id
                ),
            )
            .await;
        }
        let variant_id = match Uuid::parse_str(&item.variant_id) {
            Ok(id) => id,
            Err(_) => {
                return record_failed_reservation(
                    txn,
                    order_id,
                    format!("Invalid variant UUID: {}", item.variant_id),
                )
                .await;
            }
        };
        *aggregated.entry(variant_id).or_insert(0) += item.quantity;
    }

    if aggregated.is_empty() {
        return record_failed_reservation(
            txn,
            order_id,
            "Reserve stock request cannot be empty".to_string(),
        )
        .await;
    }

    let variant_ids: Vec<Uuid> = aggregated.keys().copied().collect();
    let existing_inventories = inventories::Entity::find()
        .filter(inventories::Column::VariantId.is_in(variant_ids))
        .all(&txn)
        .await?;

    let inv_map: BTreeMap<Uuid, inventories::Model> = existing_inventories
        .into_iter()
        .map(|m| (m.variant_id, m))
        .collect();

    let mut targets: Vec<(inventories::Model, i32)> = Vec::with_capacity(aggregated.len());
    for (variant_id, qty) in &aggregated {
        let Some(inv) = inv_map.get(variant_id) else {
            return record_failed_reservation(
                txn,
                order_id,
                format!("Inventory record not found for variant ID: {variant_id}"),
            )
            .await;
        };

        if inv.available_quantity < *qty {
            return record_failed_reservation(
                txn,
                order_id,
                format!(
                    "Insufficient stock for variant ID: {variant_id} (available: {}, requested: {qty})",
                    inv.available_quantity
                ),
            )
            .await;
        }

        targets.push((inv.clone(), *qty));
    }

    let now = Utc::now().fixed_offset();
    let expires_at = (Utc::now() + ChronoDuration::minutes(ttl_minutes)).fixed_offset();
    let reservation_id = Uuid::new_v4();

    stock_reservations::ActiveModel {
        id: Set(reservation_id),
        order_id: Set(order_id.to_string()),
        status: Set(reservation_status::RESERVED.to_string()),
        failure_reason: Set(None),
        expires_at: Set(Some(expires_at)),
        created_at: Set(now),
        updated_at: Set(now),
    }
    .insert(&txn)
    .await?;

    for (inv, qty) in targets {
        let variant_id = inv.variant_id;
        let new_available = inv.available_quantity - qty;
        let new_reserved = inv.reserved_quantity + qty;

        let res = inventories::Entity::update_many()
            .col_expr(
                inventories::Column::AvailableQuantity,
                Expr::value(new_available),
            )
            .col_expr(
                inventories::Column::ReservedQuantity,
                Expr::value(new_reserved),
            )
            .col_expr(inventories::Column::Version, Expr::value(inv.version + 1))
            .col_expr(inventories::Column::UpdatedAt, Expr::value(now))
            .filter(inventories::Column::Id.eq(inv.id))
            .filter(inventories::Column::Version.eq(inv.version))
            .filter(inventories::Column::AvailableQuantity.gte(qty))
            .exec(&txn)
            .await?;

        if res.rows_affected == 0 {
            return Err(InventoryError::OptimisticConflict(format!(
                "Version conflict reserving variant {variant_id} for order {order_id}"
            )));
        }

        stock_reservation_items::ActiveModel {
            id: Set(Uuid::new_v4()),
            reservation_id: Set(reservation_id),
            variant_id: Set(variant_id),
            quantity: Set(qty),
            created_at: Set(now),
        }
        .insert(&txn)
        .await?;

        inventory_movements::ActiveModel {
            id: Set(Uuid::new_v4()),
            variant_id: Set(variant_id),
            order_id: Set(Some(order_id.to_string())),
            movement_type: Set(movement_type::RESERVE.to_string()),
            quantity_delta: Set(-qty),
            available_after: Set(new_available),
            reserved_after: Set(new_reserved),
            reason: Set(Some("Order stock reservation".to_string())),
            created_at: Set(now),
        }
        .insert(&txn)
        .await?;
    }

    let success_payload = serialize_stock_reduction_success(&StockReductionSuccessEvent {
        order_id: order_id.to_string(),
        price: temporary_price,
    })
    .map_err(|e| InventoryError::Database(format!("Avro serialization error: {e}")))?;

    enqueue_outbox(
        &txn,
        TOPIC_STOCK_REDUCTION_SUCCESS,
        Some(order_id),
        &success_payload,
    )
    .await?;

    txn.commit().await?;
    info!(order_id = %order_id, "Reserved stock and enqueued stock.reduction.success");
    Ok(())
}

/// Confirm reserved stock when `payment.success` arrives (OCC with `version`).
pub async fn confirm_stock_for_order(
    db: &DatabaseConnection,
    order_id: &str,
) -> Result<(), InventoryError> {
    for attempt in 0..MAX_OCC_RETRIES {
        match confirm_stock_once(db, order_id).await {
            Err(InventoryError::OptimisticConflict(_)) if attempt + 1 < MAX_OCC_RETRIES => {
                tokio::time::sleep(Duration::from_millis(15 * (attempt as u64 + 1))).await;
                continue;
            }
            other => return other,
        }
    }

    Err(InventoryError::OptimisticConflict(format!(
        "Exhausted OCC retries confirming stock for order {order_id}"
    )))
}

async fn confirm_stock_once(db: &DatabaseConnection, order_id: &str) -> Result<(), InventoryError> {
    let txn = db.begin().await?;

    let Some(reservation) = stock_reservations::Entity::find()
        .filter(stock_reservations::Column::OrderId.eq(order_id))
        .one(&txn)
        .await?
    else {
        warn!(order_id = %order_id, "No reservation found on payment.success; ignoring");
        txn.commit().await?;
        return Ok(());
    };

    if reservation.status != reservation_status::RESERVED {
        info!(
            order_id = %order_id,
            status = %reservation.status,
            "Reservation not in RESERVED state on payment.success; ignoring idempotently"
        );
        txn.commit().await?;
        return Ok(());
    }

    let now = Utc::now().fixed_offset();
    // Atomically transition reservation RESERVED -> CONFIRMED so concurrent calls can't double-confirm
    let res_update = stock_reservations::Entity::update_many()
        .col_expr(
            stock_reservations::Column::Status,
            Expr::value(reservation_status::CONFIRMED),
        )
        .col_expr(
            stock_reservations::Column::ExpiresAt,
            Expr::value(Option::<chrono::DateTime<chrono::FixedOffset>>::None),
        )
        .col_expr(stock_reservations::Column::UpdatedAt, Expr::value(now))
        .filter(stock_reservations::Column::Id.eq(reservation.id))
        .filter(stock_reservations::Column::Status.eq(reservation_status::RESERVED))
        .exec(&txn)
        .await?;

    if res_update.rows_affected == 0 {
        return Err(InventoryError::OptimisticConflict(format!(
            "Reservation state changed concurrently for order {order_id}"
        )));
    }

    let items = stock_reservation_items::Entity::find()
        .filter(stock_reservation_items::Column::ReservationId.eq(reservation.id))
        .all(&txn)
        .await?;

    for item in items {
        if let Some(inv) = inventories::Entity::find()
            .filter(inventories::Column::VariantId.eq(item.variant_id))
            .one(&txn)
            .await?
        {
            let new_reserved = (inv.reserved_quantity - item.quantity).max(0);
            let available_after = inv.available_quantity;

            let upd = inventories::Entity::update_many()
                .col_expr(
                    inventories::Column::ReservedQuantity,
                    Expr::value(new_reserved),
                )
                .col_expr(inventories::Column::Version, Expr::value(inv.version + 1))
                .col_expr(inventories::Column::UpdatedAt, Expr::value(now))
                .filter(inventories::Column::Id.eq(inv.id))
                .filter(inventories::Column::Version.eq(inv.version))
                .exec(&txn)
                .await?;

            if upd.rows_affected == 0 {
                return Err(InventoryError::OptimisticConflict(format!(
                    "Version conflict confirming variant {} for order {order_id}",
                    item.variant_id
                )));
            }

            inventory_movements::ActiveModel {
                id: Set(Uuid::new_v4()),
                variant_id: Set(item.variant_id),
                order_id: Set(Some(order_id.to_string())),
                movement_type: Set(movement_type::CONFIRM.to_string()),
                quantity_delta: Set(0),
                available_after: Set(available_after),
                reserved_after: Set(new_reserved),
                reason: Set(Some("Payment succeeded".to_string())),
                created_at: Set(now),
            }
            .insert(&txn)
            .await?;
        }
    }

    txn.commit().await?;
    info!(order_id = %order_id, "Confirmed stock reservation");
    Ok(())
}

/// Release reserved stock when `payment.fail` arrives or reservation expires (OCC with `version`).
pub async fn release_stock_for_order(
    db: &DatabaseConnection,
    order_id: &str,
    reason: Option<String>,
) -> Result<(), InventoryError> {
    for attempt in 0..MAX_OCC_RETRIES {
        match release_stock_once(db, order_id, reason.clone()).await {
            Err(InventoryError::OptimisticConflict(_)) if attempt + 1 < MAX_OCC_RETRIES => {
                tokio::time::sleep(Duration::from_millis(15 * (attempt as u64 + 1))).await;
                continue;
            }
            other => return other,
        }
    }

    Err(InventoryError::OptimisticConflict(format!(
        "Exhausted OCC retries releasing stock for order {order_id}"
    )))
}

async fn release_stock_once(
    db: &DatabaseConnection,
    order_id: &str,
    reason: Option<String>,
) -> Result<(), InventoryError> {
    let txn = db.begin().await?;

    let Some(reservation) = stock_reservations::Entity::find()
        .filter(stock_reservations::Column::OrderId.eq(order_id))
        .one(&txn)
        .await?
    else {
        warn!(
            order_id = %order_id,
            "No reservation found on release_stock_for_order; ignoring idempotently"
        );
        txn.commit().await?;
        return Ok(());
    };

    if reservation.status != reservation_status::RESERVED {
        info!(
            order_id = %order_id,
            status = %reservation.status,
            "Reservation already finalized ({}); ignoring release idempotently",
            reservation.status
        );
        txn.commit().await?;
        return Ok(());
    }

    let now = Utc::now().fixed_offset();
    // Atomically transition reservation RESERVED -> RELEASED
    let res_update = stock_reservations::Entity::update_many()
        .col_expr(
            stock_reservations::Column::Status,
            Expr::value(reservation_status::RELEASED),
        )
        .col_expr(
            stock_reservations::Column::FailureReason,
            Expr::value(reason.clone()),
        )
        .col_expr(
            stock_reservations::Column::ExpiresAt,
            Expr::value(Option::<chrono::DateTime<chrono::FixedOffset>>::None),
        )
        .col_expr(stock_reservations::Column::UpdatedAt, Expr::value(now))
        .filter(stock_reservations::Column::Id.eq(reservation.id))
        .filter(stock_reservations::Column::Status.eq(reservation_status::RESERVED))
        .exec(&txn)
        .await?;

    if res_update.rows_affected == 0 {
        return Err(InventoryError::OptimisticConflict(format!(
            "Reservation state changed concurrently for order {order_id}"
        )));
    }

    let items = stock_reservation_items::Entity::find()
        .filter(stock_reservation_items::Column::ReservationId.eq(reservation.id))
        .all(&txn)
        .await?;

    for item in items {
        if let Some(inv) = inventories::Entity::find()
            .filter(inventories::Column::VariantId.eq(item.variant_id))
            .one(&txn)
            .await?
        {
            let new_available = inv.available_quantity + item.quantity;
            let new_reserved = (inv.reserved_quantity - item.quantity).max(0);

            let upd = inventories::Entity::update_many()
                .col_expr(
                    inventories::Column::AvailableQuantity,
                    Expr::value(new_available),
                )
                .col_expr(
                    inventories::Column::ReservedQuantity,
                    Expr::value(new_reserved),
                )
                .col_expr(inventories::Column::Version, Expr::value(inv.version + 1))
                .col_expr(inventories::Column::UpdatedAt, Expr::value(now))
                .filter(inventories::Column::Id.eq(inv.id))
                .filter(inventories::Column::Version.eq(inv.version))
                .exec(&txn)
                .await?;

            if upd.rows_affected == 0 {
                return Err(InventoryError::OptimisticConflict(format!(
                    "Version conflict releasing variant {} for order {order_id}",
                    item.variant_id
                )));
            }

            inventory_movements::ActiveModel {
                id: Set(Uuid::new_v4()),
                variant_id: Set(item.variant_id),
                order_id: Set(Some(order_id.to_string())),
                movement_type: Set(movement_type::RELEASE.to_string()),
                quantity_delta: Set(item.quantity),
                available_after: Set(new_available),
                reserved_after: Set(new_reserved),
                reason: Set(reason.clone()),
                created_at: Set(now),
            }
            .insert(&txn)
            .await?;
        }
    }

    txn.commit().await?;
    info!(order_id = %order_id, "Released stock reservation");
    Ok(())
}

/// Sweep expired RESERVED stock reservations and return their stock to available_quantity.
pub async fn expire_stale_reservations(db: &DatabaseConnection) -> Result<usize, InventoryError> {
    let now = Utc::now().fixed_offset();
    let expired = stock_reservations::Entity::find()
        .filter(stock_reservations::Column::Status.eq(reservation_status::RESERVED))
        .filter(stock_reservations::Column::ExpiresAt.lt(now))
        .order_by_asc(stock_reservations::Column::ExpiresAt)
        .limit(50)
        .all(db)
        .await?;

    let mut count = 0;
    for res in expired {
        release_stock_for_order(
            db,
            &res.order_id,
            Some("RESERVATION_EXPIRED".to_string()),
        )
        .await?;
        count += 1;
    }
    Ok(count)
}

async fn record_failed_reservation(
    txn: sea_orm::DatabaseTransaction,
    order_id: &str,
    reason: String,
) -> Result<(), InventoryError> {
    let now = Utc::now().fixed_offset();
    stock_reservations::ActiveModel {
        id: Set(Uuid::new_v4()),
        order_id: Set(order_id.to_string()),
        status: Set(reservation_status::FAILED.to_string()),
        failure_reason: Set(Some(reason.clone())),
        expires_at: Set(None),
        created_at: Set(now),
        updated_at: Set(now),
    }
    .insert(&txn)
    .await?;

    let fail_payload = serialize_stock_reduction_failed(&StockReductionFailedEvent {
        order_id: order_id.to_string(),
        message: reason.clone(),
    })
    .map_err(|e| InventoryError::Database(format!("Avro serialization error: {e}")))?;

    enqueue_outbox(&txn, TOPIC_STOCK_REDUCTION_FAIL, Some(order_id), &fail_payload).await?;
    txn.commit().await?;

    warn!(order_id = %order_id, reason = %reason, "Stock reservation failed; enqueued stock.reduction.fail");
    Ok(())
}

async fn enqueue_outbox(
    txn: &sea_orm::DatabaseTransaction,
    topic: &str,
    message_key: Option<&str>,
    payload: &[u8],
) -> Result<(), DbErr> {
    let now = Utc::now().fixed_offset();
    kafka_outbox::ActiveModel {
        id: Set(Uuid::new_v4()),
        topic: Set(topic.to_string()),
        message_key: Set(message_key.map(str::to_string)),
        payload_base64: Set(BASE64.encode(payload)),
        payload: Set(Some(payload.to_vec())),
        status: Set(outbox_status::PENDING.to_string()),
        attempts: Set(0),
        error_message: Set(None),
        published_at: Set(None),
        created_at: Set(now),
        updated_at: Set(now),
    }
    .insert(txn)
    .await?;
    Ok(())
}
