use sea_orm_migration::prelude::*;

#[derive(DeriveMigrationName)]
pub struct Migration;

#[async_trait::async_trait]
impl MigrationTrait for Migration {
    async fn up(&self, manager: &SchemaManager) -> Result<(), DbErr> {
        let db = manager.get_connection();

        db.execute_unprepared(
            r#"
            CREATE SCHEMA IF NOT EXISTS inventory;

            CREATE TABLE IF NOT EXISTS inventory.inventories (
                id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                variant_id UUID NOT NULL UNIQUE,
                available_quantity INT NOT NULL DEFAULT 0 CHECK (available_quantity >= 0),
                reserved_quantity INT NOT NULL DEFAULT 0 CHECK (reserved_quantity >= 0),
                created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
                updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
            );

            CREATE INDEX IF NOT EXISTS idx_inventories_variant_id
                ON inventory.inventories (variant_id);

            CREATE TABLE IF NOT EXISTS inventory.stock_reservations (
                id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                order_id VARCHAR(36) NOT NULL UNIQUE,
                status VARCHAR(32) NOT NULL DEFAULT 'RESERVED',
                failure_reason TEXT,
                expires_at TIMESTAMPTZ,
                created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
                updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
            );

            CREATE INDEX IF NOT EXISTS idx_stock_reservations_status_expires_at
                ON inventory.stock_reservations (status, expires_at);

            CREATE TABLE IF NOT EXISTS inventory.stock_reservation_items (
                id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                reservation_id UUID NOT NULL REFERENCES inventory.stock_reservations(id) ON DELETE CASCADE,
                variant_id UUID NOT NULL,
                quantity INT NOT NULL CHECK (quantity > 0),
                created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
                CONSTRAINT uq_reservation_variant UNIQUE (reservation_id, variant_id)
            );

            CREATE TABLE IF NOT EXISTS inventory.inventory_movements (
                id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                variant_id UUID NOT NULL,
                order_id VARCHAR(36),
                movement_type VARCHAR(32) NOT NULL,
                quantity_delta INT NOT NULL,
                available_after INT NOT NULL,
                reserved_after INT NOT NULL,
                reason TEXT,
                created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
            );

            CREATE INDEX IF NOT EXISTS idx_inventory_movements_variant_id
                ON inventory.inventory_movements (variant_id, created_at DESC);

            CREATE TABLE IF NOT EXISTS inventory.kafka_outbox (
                id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                topic VARCHAR(255) NOT NULL,
                message_key VARCHAR(255),
                payload_base64 TEXT NOT NULL,
                status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
                attempts INT NOT NULL DEFAULT 0,
                error_message TEXT,
                published_at TIMESTAMPTZ,
                created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
                updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
            );

            CREATE INDEX IF NOT EXISTS idx_inventory_kafka_outbox_status_created_at
                ON inventory.kafka_outbox (status, created_at);
            "#,
        )
        .await?;

        Ok(())
    }

    async fn down(&self, manager: &SchemaManager) -> Result<(), DbErr> {
        let db = manager.get_connection();

        db.execute_unprepared(
            r#"
            DROP TABLE IF EXISTS inventory.kafka_outbox;
            DROP TABLE IF EXISTS inventory.inventory_movements;
            DROP TABLE IF EXISTS inventory.stock_reservation_items;
            DROP TABLE IF EXISTS inventory.stock_reservations;
            DROP TABLE IF EXISTS inventory.inventories;
            "#,
        )
        .await?;

        Ok(())
    }
}
