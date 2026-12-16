# Polyglot E-Commerce Microservices Platform

A polyglot, event-driven e-commerce microservices platform demonstrating distributed transaction management, asynchronous messaging, and realtime communication.

---

## Table of Contents

- [System Overview](#system-overview)
- [System Architecture Diagram](#system-architecture-diagram)
- [Technology Stack Summary](#technology-stack-summary)
- [Microservices Architecture](#microservices-architecture)
  - [1. API Gateway & Authentication](#1-api-gateway--authentication)
  - [2. Order Service](#2-order-service)
  - [3. Product Service](#3-product-service)
  - [4. Inventory Service](#4-inventory-service)
  - [5. User Service](#5-user-service)
  - [6. Wallet Service](#6-wallet-service)
  - [7. Kotlin Multiplatform Client](#7-kotlin-multiplatform-client)
  - [8. Realtime Chat System](#8-realtime-chat-system)
- [Communication & Protocols](#communication--protocols)
  - [Synchronous (gRPC)](#synchronous-communication-grpc)
  - [Asynchronous (Kafka + Avro)](#asynchronous-communication-kafka--avro)
  - [Realtime (WebSockets)](#realtime-communication-websockets)
- [Distributed Transaction Management (Saga Pattern)](#distributed-transaction-management-saga-pattern)
  - [Happy Path Workflow](#happy-path-workflow)
  - [Compensating Transactions (Rollback Flows)](#compensating-transactions-rollback-flows)
  - [Kafka Topics & Event Routing](#kafka-topics--event-routing)
- [Transactional Outbox Pattern](#transactional-outbox-pattern)
- [Shared Contracts & Schemas](#shared-contracts--schemas)
  - [Protobuf Definitions](#protobuf-definitions-proto)
  - [Avro Event Definitions](#avro-event-definitions-avro)
- [Infrastructure & Endpoints](#infrastructure--endpoints)
- [Getting Started & Local Development](#getting-started--local-development)

---

## System Overview

In an e-commerce platform, operations such as order placement span multiple business domains: creating an order, verifying pricing, reserving inventory, and processing a customer's wallet balance. In a distributed environment, these steps cannot rely on a cross-service database transaction such as two-phase commit (2PC) without adding latency, availability, and coupling concerns.

This system demonstrates:
- **Polyglot services**: Rust/Axum for the HTTP gateway, Go for order processing and chat persistence, Kotlin/Spring Boot for the product catalog, Rust/Loco.rs for inventory and stock reservations, ASP.NET Core services for user accounts and wallets, and Elixir/Phoenix for realtime chat. A Kotlin Multiplatform app provides Android and iOS clients.
- **Choreography-based Saga**: Services perform local transactions and react to Kafka domain events, with compensating actions for business failures.
- **Transactional outbox**: Order, Inventory, and Wallet services commit event records with business changes and publish them asynchronously.
- **Shared contracts**: [Protocol Buffers](.proto/) define gRPC APIs; [Avro schemas](.avro/) define Kafka event payloads.

---

## System Architecture Diagram

### Current End-to-End Topology

```mermaid
flowchart TD
    Client(["Client (Web / Kotlin Multiplatform)"])

    subgraph Edge ["Edge & Ingress Layer"]
        Gateway["API Gateway & Auth\n(Rust / Axum + Redis + JWT)"]
        PhoenixChat["Chat Realtime\n(Elixir / Phoenix Channels)"]
    end

    subgraph Services ["Core Business Microservices"]
        OrderSvc["Order Service\n(Go / Kratos + Ent)"]
        ProductSvc["Product Service\n(Kotlin / Spring Boot + Exposed)"]
        InventorySvc["Inventory Service\n(Rust / Loco.rs + SeaORM)"]
        UserSvc["User Service\n(C# / ASP.NET Core 9 + EF Core)"]
        WalletSvc["Wallet Service\n(C# / ASP.NET Core 9 + EF Core)"]
        ChatWriter["Chat Message Writer\n(Go Kafka consumer + gRPC API)"]
    end

    subgraph Messaging ["Messaging"]
        Kafka["Apache Kafka (Broker)"]
    end

    subgraph Storage ["Databases & Persistence"]
        PG_Order[("PostgreSQL\norders schema")]
        PG_Product[("PostgreSQL\nproducts schema")]
        PG_Inventory[("PostgreSQL\ninventory schema")]
        PG_User[("PostgreSQL\nusers schema")]
        PG_Wallet[("PostgreSQL\nwallets schema")]
        Cassandra[("Apache Cassandra\nchat_messages")]
        Redis[("Redis\nAuth & Sessions")]
    end

    Client -->|HTTP / REST| Gateway
    Client -->|WebSocket| PhoenixChat

    Gateway -->|gRPC| OrderSvc
    Gateway -->|gRPC| ProductSvc
    Gateway -->|gRPC| InventorySvc
    Gateway -->|gRPC| UserSvc
    Gateway -->|gRPC| WalletSvc
    Gateway -.->|Tokens / Session| Redis

    OrderSvc -->|gRPC GetVariantsByIds| ProductSvc
    PhoenixChat -->|gRPC room / history / membership| ChatWriter

    OrderSvc --> PG_Order
    ProductSvc --> PG_Product
    InventorySvc --> PG_Inventory
    UserSvc --> PG_User
    WalletSvc --> PG_Wallet
    ChatWriter --> Cassandra

    OrderSvc -->|order.created / order.placed| Kafka
    Kafka -->|order.created| InventorySvc
    Kafka -->|order.created| WalletSvc
    InventorySvc -->|stock.reduction.*| Kafka
    WalletSvc -->|payment.*| Kafka
    Kafka -->|stock.reduction.* / payment.*| OrderSvc
    Kafka -->|payment.*| InventorySvc
    Kafka -->|stock.reduction.fail| WalletSvc
    Kafka -->|order.placed| WalletSvc
    PhoenixChat ==>|chat.messages.v1| Kafka
    Kafka ==>|chat.messages.v1| ChatWriter
```

---

## Technology Stack Summary

| Component | Framework / Language | Persistence / Storage | Role |
| :--- | :--- | :--- | :--- |
| **API Gateway** | [Rust, Axum, and Tonic](rust-api-gateway/) | Redis | HTTP API, JWT/session handling, OpenAPI/Swagger UI, and gRPC clients |
| **Order Service** | [Go-Kratos and Ent](golang-order-kratos/) | PostgreSQL | Order lifecycle, variant/price validation, outbox, and Saga event handling |
| **Product Service** | [Kotlin, Spring Boot, and Exposed](spring-boot-product/) | PostgreSQL | Product catalog, options, variants, and gRPC variant lookups for Order Service |
| **Inventory Service** | [Rust, Loco.rs, SeaORM, and Tonic](rust-inventory/) | PostgreSQL | Stock levels (`available`/`reserved`), deadlock-free reservation/confirmation/release, audit movements, and Kafka outbox |
| **User Service** | [C#, ASP.NET Core, and EF Core](asp-user/) | PostgreSQL | User accounts, authentication data, addresses, and seller profiles |
| **Wallet Service** | [C#, ASP.NET Core, and EF Core](asp-wallet/) | PostgreSQL | Wallet balances and transactions, order payment/refunds, seller payouts, and payment outbox |
| **Mobile Client** | [Kotlin Multiplatform](compose-multiplatform-app/) | Android / iOS | Shared Compose UI and app logic with platform-specific implementations |
| **Phoenix Chat** | [Elixir and Phoenix Channels](chat/phoenix-chat/) | Realtime channel state | WebSocket connections, room membership, fanout, and Avro event production |
| **Chat Message Writer** | Go | Cassandra | Kafka consumer, durable message history, and gRPC room/history/block operations |
| **Messaging** | Apache Kafka and Avro | Kafka broker | Asynchronous domain events and chat message persistence |
| **Shared contracts** | gRPC / Protocol Buffers and Avro | `.proto/`, `.avro/` | Synchronous RPC and asynchronous event schemas |

---

## Microservices Architecture

### 1. API Gateway & Authentication

The [Rust API Gateway](rust-api-gateway/) uses Axum for HTTP routing and Tonic clients for internal gRPC calls to Order, Product, Inventory, User, and Wallet services. It validates JWTs, uses Redis for login-session state, and exposes OpenAPI documentation at `/swagger-ui` plus a health endpoint at `/health`.

Authentication uses short-lived (15-minute by default) HS256 access tokens and opaque, single-use refresh tokens. `POST /auth/login` and `POST /auth/refresh` return both tokens plus `expires_in` and `token_type`; clients send the access token as `Authorization: Bearer <access_token>` and exchange the refresh token with `POST /auth/refresh` using `{"refresh_token":"<refresh_token>"}`. Each successful exchange invalidates the submitted refresh token and returns a replacement. Reuse of a rotated token revokes that login session. Refresh tokens are stored hashed in Redis, have a fixed 30-day session lifetime by default, and are invalidated on logout or password change. Set a unique `JWT_SECRET` of at least 32 bytes before starting the gateway; issuer, audience, and token lifetimes can be configured with the `JWT_ISSUER`, `JWT_AUDIENCE`, `JWT_ACCESS_TOKEN_TTL_SECONDS`, and `JWT_REFRESH_TOKEN_TTL_SECONDS` environment variables. Clients must store refresh tokens securely and use HTTPS in production.

### 2. Order Service

The [Go-Kratos Order Service](golang-order-kratos/) uses Ent and PostgreSQL. It validates requested variant IDs and prices against Product Service, creates orders with an `order.created` outbox event, and consumes Saga events to update order status.

### 3. Product Service

The [Kotlin Spring Boot Product Service](spring-boot-product/) uses Exposed and PostgreSQL (`products` schema) for product, option, and variant catalog data. Order Service calls it over gRPC to validate variants and prices. Live stock aggregation for product/variant read endpoints happens in the Rust API Gateway (BFF).

### 4. Inventory Service

The [Rust Loco.rs Inventory Service](rust-inventory/) uses SeaORM and PostgreSQL (`inventory` schema) to manage `available_quantity` and `reserved_quantity`, reservation lifecycles (`RESERVED` → `CONFIRMED` or `RELEASED`, plus `FAILED` and TTL expiration), and movement audit logs. It exposes a Tonic gRPC API (`InventoryService`), consumes `order.created`, `payment.success`, and `payment.fail`, and publishes stock results through its transactional outbox.

### 5. User Service

The [ASP.NET Core User Service](asp-user/) uses EF Core and PostgreSQL for user accounts, authentication data, addresses, and seller profiles. Wallet balances and transactions are owned by the separate Wallet Service.

### 6. Wallet Service

The [ASP.NET Core Wallet Service](asp-wallet/) uses EF Core and PostgreSQL (`wallets` schema) for wallet balances and transaction history. Its gRPC API serves wallet summaries and paginated transactions through the gateway. It consumes `order.created` to process wallet payment, emits `payment.success` or `payment.fail` through its outbox, refunds a completed debit when it receives `stock.reduction.fail`, and credits seller payouts from `order.placed`.

### 7. Kotlin Multiplatform Client

The [Kotlin Multiplatform app](compose-multiplatform-app/) targets Android and iOS, with shared Compose UI and business logic plus platform-specific implementations. See its [README](compose-multiplatform-app/README.md) for build, run, and test commands.

### 8. Realtime Chat System

The [chat subsystem](chat/README.md) contains two decoupled components:

1. [Phoenix Chat](chat/phoenix-chat/README.md) uses Elixir/Phoenix Channels for WebSocket connections, room membership and realtime fanout. It also publishes Avro messages to Kafka topic `chat.messages.v1`.
2. The Go Chat Message Writer consumes that topic and persists messages in Cassandra. Its gRPC API handles room resolution, membership, history, and block operations used by Phoenix.

---

## Communication & Protocols

### Synchronous Communication (gRPC)
Synchronous inter-service requests use gRPC over HTTP/2 with Protocol Buffers v3:
- **API Gateway $\rightarrow$ Microservices**: The Rust gateway exposes HTTP/JSON routes and calls the Order, Product, Inventory, User, and Wallet services over gRPC.
- **Order Service $\rightarrow$ Product Service**: Order Service invokes `GetVariantsByIds` on Product Service to validate requested variants and prices before creating the order.
- **Phoenix Chat $\rightarrow$ Chat Message Writer**: Phoenix uses gRPC for room resolution, membership checks, history, and block operations.

### Asynchronous Communication (Kafka + Avro)
Commerce Saga events and chat persistence messages are published to Kafka using the corresponding Avro schemas. Order, Inventory, and Wallet services use outbox dispatchers for their outgoing events.

### Realtime Communication (WebSockets)
Chat clients connect to Phoenix Channels over WebSockets. Phoenix handles realtime delivery while Kafka and the Go writer provide an asynchronous persistence path; delivery and durable persistence are separate outcomes.

---

## Distributed Transaction Management (Saga Pattern)

The system processes orders using a **choreography-based Saga**: each service performs local database operations and reacts to events, without a central Saga orchestrator.

### Happy Path Workflow

```mermaid
sequenceDiagram
    autonumber
    actor Client
    participant Gateway as Rust API Gateway
    participant OrderSvc as Go Order Service
    participant ProductSvc as Kotlin Product Service
    participant InventorySvc as Rust Inventory Service
    participant WalletSvc as ASP.NET Wallet Service
    participant Kafka as Kafka Broker

    Client->>Gateway: POST /orders
    Gateway->>OrderSvc: CreateOrder (gRPC)
    OrderSvc->>ProductSvc: GetVariantsByIds (gRPC validation)
    OrderSvc->>OrderSvc: Commit Order + Outbox (Local DB Tx)
    OrderSvc-->>Gateway: Order created (status: CREATED)
    Gateway-->>Client: Return order response

    Note over OrderSvc,Kafka: Outbox Dispatcher
    OrderSvc->>Kafka: Publish order.created (Avro)
    
    par Reserve inventory
        Kafka->>InventorySvc: Consume order.created
        InventorySvc->>InventorySvc: Reserve stock + Outbox (Local DB Tx)
        InventorySvc->>Kafka: Publish stock.reduction.success or stock.reduction.fail
    and Process wallet payment
        Kafka->>WalletSvc: Consume order.created
        WalletSvc->>WalletSvc: Debit wallet or record payment failure + Outbox
        WalletSvc->>Kafka: Publish payment.success or payment.fail
    end

    Kafka->>OrderSvc: Consume stock and payment results
    OrderSvc->>OrderSvc: Update order lifecycle
    Kafka->>InventorySvc: Consume payment.success or payment.fail
    InventorySvc->>InventorySvc: Confirm or release stock reservation
    opt Payment completed and seller payouts exist
        OrderSvc->>Kafka: Publish order.placed
        Kafka->>WalletSvc: Credit seller wallets
    end
```

1. **Order Creation:** Client submits an order through the gateway. Order Service validates variants with Product Service via gRPC, then inserts the order record (status: `CREATED`) and an `order.created` outbox event in the same transaction.
2. **Event Dispatch:** The Order Service outbox dispatcher publishes the event to Kafka topic `order.created`.
3. **Inventory Reservation:** Inventory Service consumes `order.created`. It checks variant stock availability, reserves the quantities, and publishes `stock.reduction.success` or `stock.reduction.fail` through its outbox.
4. **Wallet Payment:** Wallet Service consumes `order.created`, debits the customer's wallet when funds are available, and publishes `payment.success` or `payment.fail` through its outbox. If the inventory reservation fails after a debit, Wallet Service consumes `stock.reduction.fail` and issues an idempotent refund.
5. **Order Completion:** Order Service consumes stock and payment results to update the order lifecycle. Inventory Service confirms a reservation on `payment.success` or releases it on `payment.fail`. After a successful payment, Order Service may publish `order.placed` with seller payouts for Wallet Service to credit.

---

### Compensating Transactions (Rollback Flows)

If any stage in the saga encounters a business failure, compensating actions are automatically triggered:

#### Scenario A: Insufficient Inventory
```mermaid
sequenceDiagram
    participant OrderSvc as Order Service
    participant Kafka as Kafka Broker
    participant InventorySvc as Inventory Service
    participant WalletSvc as Wallet Service

    Kafka->>InventorySvc: Consume order.created
    Note over InventorySvc: Inventory check fails
    InventorySvc->>Kafka: Publish stock.reduction.fail
    Kafka->>OrderSvc: Consume stock.reduction.fail
    Note over OrderSvc: Update status: INVENTORY_RESERVED_FAILED
    Kafka->>WalletSvc: Consume stock.reduction.fail
    Note over WalletSvc: Refund an earlier debit, if one exists
```

#### Scenario B: Insufficient Wallet Balance
```mermaid
sequenceDiagram
    participant OrderSvc as Order Service
    participant InventorySvc as Inventory Service
    participant WalletSvc as Wallet Service
    participant Kafka as Kafka Broker

    Kafka->>WalletSvc: Consume order.created
    Note over WalletSvc: Wallet balance insufficient
    WalletSvc->>Kafka: Publish payment.fail
    
    par Compensate Inventory
        Kafka->>InventorySvc: Consume payment.fail
        InventorySvc->>InventorySvc: Release reserved stock
    and Update Order Status
        Kafka->>OrderSvc: Consume payment.fail
        OrderSvc->>OrderSvc: Update status: PAYMENT_FAILED
    end
```

---

### Kafka Topics & Event Routing

| Topic Name | Event Schema | Publisher | Subscribers | Trigger / Action |
| :--- | :--- | :--- | :--- | :--- |
| `order.created` | [`order.created.avsc`](.avro/order.created.avsc) | Order Service | Inventory Service, Wallet Service | Starts stock reservation and wallet payment processing |
| `stock.reduction.success` | [`stock.reduction.success.avsc`](.avro/stock.reduction.success.avsc) | Inventory Service | Order Service | Records successful stock reservation and updates order status |
| `stock.reduction.fail` | [`stock.reduction.fail.avsc`](.avro/stock.reduction.fail.avsc) | Inventory Service | Order Service, Wallet Service | Records inventory failure; Wallet Service refunds an earlier debit when applicable |
| `payment.success` | [`payment.success.avsc`](.avro/payment.success.avsc) | Wallet Service | Order Service, Inventory Service | Advances order lifecycle and confirms stock reservation (`CONFIRMED`) |
| `payment.fail` | [`payment.fail.avsc`](.avro/payment.fail.avsc) | Wallet Service | Inventory Service, Order Service | Releases reserved stock (`RELEASED`) and records payment failure |
| `order.placed` | [`order.placed.avsc`](.avro/order.placed.avsc) | Order Service | Wallet Service | Credits seller wallets from successful order payouts |
| `chat.messages.v1` | [`chat_message_sent.avsc`](.avro/chat_message_sent.avsc) | Phoenix Chat | Go Chat Message Writer | Persists chat messages asynchronously in Cassandra |

---

## Transactional Outbox Pattern (Debezium CDC + PostgreSQL WAL)

Directly writing to a database and publishing to Kafka in application code introduces dual-write hazards: if Kafka fails or the network drops after the database commit, the event is lost; conversely, publishing before commit risks phantom events if the transaction aborts.

The Order, Inventory, and Wallet services use an outbox paired with **Debezium Change Data Capture (CDC)** over **PostgreSQL Write-Ahead Log (WAL)** to eliminate polling latency across multi-step Saga hops:
1. **Local atomic commit:** A service records its business change and outgoing Avro-encoded event in its local database transaction (`orders.outbox_events`, `inventory.kafka_outbox`, `wallets.outbox_messages`).
2. **WAL streaming (`pgoutput`):** Debezium Connect (`debezium` in `compose.yaml`) reads committed `INSERT` records directly from PostgreSQL logical replication slots (`wal_level = logical`).
3. **Outbox Event Router:** Debezium's `io.debezium.transforms.outbox.EventRouter` SMT routes each outbox row directly to its target Kafka topic (`order.created`, `order.placed`, `stock.reduction.success`, `stock.reduction.fail`, `payment.success`, `payment.fail`) with `StringConverter` keys and `ByteArrayConverter` raw Avro binary payloads.

> **PostgreSQL prerequisite:** Enable logical replication on the host PostgreSQL instance before starting Debezium Connect by running [`docker/postgres/init-debezium-wal.sql`](docker/postgres/init-debezium-wal.sql) and restarting PostgreSQL.

```mermaid
flowchart LR
    subgraph ServiceTransaction ["Local DB Transaction"]
        BizOp["Insert / Update Business Record"]
        OutboxInsert["Insert Outbox Row (BYTEA Avro)"]
    end

    subgraph CDC ["Debezium CDC + PostgreSQL WAL"]
        WAL["PostgreSQL WAL (wal_level=logical)"]
        Debezium["Debezium Connect + EventRouter"]
        Kafka["Target Kafka Topics"]
    end

    BizOp --- OutboxInsert
    OutboxInsert --> WAL
    WAL --> Debezium
    Debezium --> Kafka
```

### Implementation Matrix

| Service | Outbox Table | CDC Connector | Polling Fallback Flag |
| :--- | :--- | :--- | :--- |
| **Order Service** (`golang-order-kratos`) | `orders.outbox_events` | [`orders-outbox-connector.json`](docker/debezium/orders-outbox-connector.json) | `OUTBOX_POLLING_ENABLED=false` |
| **Inventory Service** (`rust-inventory`) | `inventory.kafka_outbox` | [`inventory-outbox-connector.json`](docker/debezium/inventory-outbox-connector.json) | `OUTBOX_POLLING_ENABLED=false` |
| **Wallet Service** (`asp-wallet`) | `wallets.outbox_messages` | [`wallets-outbox-connector.json`](docker/debezium/wallets-outbox-connector.json) | `Outbox__PollingEnabled=false` |

---

## Shared Contracts & Schemas

### Protobuf Definitions (`.proto/`)

The [shared Protobuf contracts](.proto/) define the gRPC APIs used by the gateway and internal service calls, including order, product, inventory, user, wallet, and chat operations.

### Avro Event Definitions (`.avro/`)

The [shared Avro schemas](.avro/) define the commerce Saga events and the `chat.messages.v1` persistence event.

---

## Infrastructure & Endpoints

| Component | Purpose | Notes |
| :--- | :--- | :--- |
| **Rust API Gateway** | HTTP/JSON | Published on port `3000`; OpenAPI UI at `/swagger-ui`; health endpoint at `/health` |
| **Phoenix Chat** | WebSockets | Published on port `4001` at `/socket/websocket` |
| **Internal services** | gRPC | Order, Product, Inventory, User, Wallet, and Chat Message Writer listen on internal addresses; their gRPC ports are not published by root Compose |
| **Kafka** | Event streaming | Started by root `compose.yaml`; Avro contracts are maintained in `.avro/` |
| **Redis and Cassandra** | Gateway sessions and chat persistence | Started by root `compose.yaml` with named data volumes |
| **PostgreSQL** | Order, product, inventory, user, and wallet persistence | Runs separately from root Compose; provide a host-reachable database connection using the values in `compose.yaml` |
| **Kotlin Multiplatform app** | Android and iOS client | Run/build separately from the backend Compose stack; see [client instructions](compose-multiplatform-app/README.md) |

---

## Getting Started & Local Development

### Start the services and shared infrastructure

The root Compose file starts the unified `backend-commerce` container (gateway, commerce services, and chat services) alongside Kafka, Redis, and Cassandra. Build the image first; `make build-all` runs `./docker/build-local.sh` to produce the Spring Boot and ASP.NET artifacts, then builds the root `Dockerfile`. Use the same container runtime for building the image and running Compose. PostgreSQL is intentionally not containerized: provide a host-reachable PostgreSQL instance with the `e_commerce_microservice` database and update the database connection values in `compose.yaml` if they do not match your environment. The Compose defaults use `host.container.internal` for the database host.

```bash
make build-all
docker compose up -d
```

The root Compose file starts Kafka, Redis, and Cassandra before the backend but does not wait for them to become ready; services may log connection retries while dependencies initialize. Kafka topic auto-creation is enabled. Compose publishes only the gateway and chat ports; internal gRPC listeners are container-network-only. On Apple Container, the backend uses Kafka's internal listener at `kafka.e-commerce-microservice.applecontainer:9092`, while host Kafka clients use `localhost:9092`. Use `docker compose logs -f` to follow startup and `docker compose down` to stop the stack; Redis, Kafka, and Cassandra data are kept in named volumes.

### Run services

The gateway is available at `http://localhost:3000` (Swagger UI at `/swagger-ui`); chat WebSockets are available at `ws://localhost:4001/socket/websocket`. To start an individual backend service from the repository root, run its script under `.shell/services/` (for example, `bash .shell/services/inventory-service.sh`). The corresponding scripts are `api-gateway-service.sh`, `order-service.sh`, `product-service.sh`, `inventory-service.sh`, `user-service.sh`, and `wallet-service.sh`; each runs the selected service in the foreground. Use `bash .shell/start-all.sh` to launch all backend services in the background and `bash .shell/stop-all.sh` to stop them; logs and PID files are stored under `.shell/`. Ensure PostgreSQL, Kafka, Redis, and Cassandra are available before starting services. The Rust API gateway also requires a valid `JWT_SECRET` in its environment or `rust-api-gateway/.env`. To run a component outside Compose, follow its service-specific instructions:

- [Rust API Gateway](rust-api-gateway/)
- [Go Order Service](golang-order-kratos/)
- [Kotlin Product Service](spring-boot-product/)
- [Rust Inventory Service](rust-inventory/)
- [ASP.NET User Service](asp-user/)
- [ASP.NET Wallet Service](asp-wallet/)
- [Realtime chat subsystem](chat/README.md)
- [Kotlin Multiplatform client](compose-multiplatform-app/README.md)

Run the Android or iOS client separately from the backend. From `compose-multiplatform-app/`, use `./kotlin build`, `./kotlin run -m androidApp`, or `./kotlin run -m iosApp`; run its tests with `./kotlin test`.

For an interview-oriented walkthrough of the current architecture and Saga flow, see the [presentation guide](docs/interviewer-project-presentation.md).

For the Frontend UI/UX and BFF API flow for creating a product with variants and managing inventory, see the [Seller Product Creation UI/UX Flow](docs/seller-product-creation-ui-ux-flow.md).
