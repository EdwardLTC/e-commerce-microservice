# Rust Inventory Service (`rust-inventory`)

Inventory & stock-reservation microservice built with **Rust**, **Loco.rs** (the Rails/Laravel-style Rust framework), **SeaORM** (PostgreSQL), **Tonic gRPC**, and **Kafka + Avro**.

## Responsibilities

- Owns the `inventory` PostgreSQL schema (`inventories`, `stock_reservations`, `stock_reservation_items`, `inventory_movements`, `kafka_outbox`).
- Tracks `available_quantity` and `reserved_quantity` separately per `variant_id` with full movement audit logs.
- Exposes **gRPC (`InventoryService` on port `2004`)**:
  - `AdjustStock` — manual restock / write-off (auto-upserts if variant has no inventory row yet).
  - `GetStockByVariantIds` — queried by `rust-api-gateway` (BFF).
- Participates in the **Order Saga via Kafka + Avro**:
  - Consumes `order.created` → aggregates & sorts items by `variant_id` (deadlock-free), locks `inventories` rows `FOR UPDATE`, reserves stock (`RESERVED` with TTL), and atomically enqueues `stock.reduction.success` or `stock.reduction.fail` in `kafka_outbox`.
  - Consumes `payment.success` → confirms reservation (`CONFIRMED`), deducting `reserved_quantity`.
  - Consumes `payment.fail` → releases reservation (`RELEASED`), returning stock to `available_quantity` (idempotent if already released or never reserved).
  - Background sweeper expires stale `RESERVED` holds past `RESERVATION_TTL_MINUTES`.

## Running Locally

```bash
cp .env.example .env
cargo run -- start
```

Run tests:

```bash
cargo test
```
