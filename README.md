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
  - [4. User & Payment Service](#4-user--payment-service)
  - [5. Realtime Chat System](#5-realtime-chat-system)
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
- **Polyglot services**: Rust/Axum for the HTTP gateway, Go for order processing and chat persistence, Kotlin/Spring Boot for the product catalog, Rust/Loco.rs for inventory & stock reservations, ASP.NET Core for accounts and wallet operations, and Elixir/Phoenix for realtime chat.
- **Choreography-based Saga**: Services perform local transactions and react to Kafka domain events, with compensating actions for business failures.
- **Transactional outbox**: Commerce services commit event records with business changes and publish them asynchronously.
- **Shared contracts**: [Protocol Buffers](.proto/) define gRPC APIs; [Avro schemas](.avro/) define Kafka event payloads.

---

## System Architecture Diagram

![Current system architecture: commerce services, Kafka Saga, and realtime chat](public/system-overview.svg)

### Extended End-to-End Topology

```mermaid
flowchart TD
    Client(["Client (Web / Mobile)"])

    subgraph Edge ["Edge & Ingress Layer"]
        Gateway["API Gateway & Auth\n(Rust / Axum + Redis + JWT)"]
        PhoenixChat["Chat Realtime\n(Elixir / Phoenix Channels)"]
    end

    subgraph Services ["Core Business Microservices"]
        OrderSvc["Order Service\n(Go / Kratos + Ent)"]
        ProductSvc["Product Service\n(Kotlin / Spring Boot + Exposed)"]
        InventorySvc["Inventory Service\n(Rust / Loco.rs + SeaORM)"]
        UserSvc["User Service\n(C# / ASP.NET Core 9 + EF Core)"]
        ChatWriter["Chat Message Writer\n(Go Kafka consumer + gRPC API)"]
    end

    subgraph Messaging ["Messaging & Schema Registry"]
        Kafka["Apache Kafka (Broker)"]
        SchemaRegistry["Confluent Schema Registry"]
    end

    subgraph Storage ["Databases & Persistence"]
        PG_Order[("PostgreSQL\norders schema")]
        PG_Product[("PostgreSQL\nproducts schema")]
        PG_Inventory[("PostgreSQL\ninventory schema")]
        PG_User[("PostgreSQL\nusers table")]
        Cassandra[("Apache Cassandra\nchat_messages")]
        Redis[("Redis\nAuth & Sessions")]
    end

    Client -->|HTTP / REST| Gateway
    Client -->|WebSocket| PhoenixChat

    Gateway -->|gRPC| OrderSvc
    Gateway -->|gRPC| ProductSvc
    Gateway -->|gRPC| InventorySvc
    Gateway -->|gRPC| UserSvc
    Gateway -.->|Tokens / Session| Redis

    OrderSvc -->|gRPC GetVariantsByIds| ProductSvc
    UserSvc -->|gRPC GetOrder| OrderSvc
    PhoenixChat -->|gRPC room / history / membership| ChatWriter

    OrderSvc --> PG_Order
    ProductSvc --> PG_Product
    InventorySvc --> PG_Inventory
    UserSvc --> PG_User
    ChatWriter --> Cassandra

    OrderSvc <==>|Avro Events| Kafka
    InventorySvc <==>|Avro Events| Kafka
    UserSvc <==>|Avro Events| Kafka
    PhoenixChat ==>|chat.messages.v1| Kafka
    Kafka ==>|chat.messages.v1| ChatWriter
    SchemaRegistry -.-> Kafka
```

---

## Technology Stack Summary

| Component | Framework / Language | Persistence / Storage | Role |
| :--- | :--- | :--- | :--- |
| **API Gateway** | [Rust, Axum, and Tonic](rust-api-gateway/) | Redis | HTTP API, JWT/session handling, OpenAPI/Swagger UI, and gRPC clients |
| **Order Service** | [Go-Kratos and Ent](golang-order-kratos/) | PostgreSQL | Order lifecycle, variant/price validation, outbox, and Saga event handling |
| **Product Service** | [Kotlin, Spring Boot, and Exposed](spring-boot-product/) | PostgreSQL | Product catalog, options, variants, and gRPC integration with Inventory Service |
| **Inventory Service** | [Rust, Loco.rs, SeaORM, and Tonic](rust-inventory/) | PostgreSQL | Stock levels (`available`/`reserved`), deadlock-free reservation/confirmation/release, audit movements, and Kafka outbox |
| **User Service** | [C#, ASP.NET Core, and EF Core](asp-user/) | PostgreSQL | User accounts, wallet deductions, Kafka consumer, and payment outbox |
| **Phoenix Chat** | [Elixir and Phoenix Channels](chat/phoenix-chat/) | Realtime channel state | WebSocket connections, room membership, fanout, and Avro event production |
| **Chat Message Writer** | Go | Cassandra | Kafka consumer, durable message history, and gRPC room/history/block operations |
| **Messaging** | Apache Kafka and Confluent Schema Registry | Kafka broker | Asynchronous domain events and Avro schema registration |
| **Shared contracts** | gRPC / Protocol Buffers and Avro | `.proto/`, `.avro/` | Synchronous RPC and asynchronous event schemas |

---

## Microservices Architecture

### 1. API Gateway & Authentication

The [Rust API Gateway](rust-api-gateway/) uses Axum for HTTP routing and Tonic clients for internal gRPC calls. It validates JWTs, uses Redis for login-session state, and exposes OpenAPI documentation at `/swagger-ui` plus a health endpoint at `/health`.

Authentication uses short-lived (15-minute by default) HS256 access tokens and opaque, single-use refresh tokens. `POST /auth/login` and `POST /auth/refresh` return both tokens plus `expires_in` and `token_type`; clients send the access token as `Authorization: Bearer <access_token>` and exchange the refresh token with `POST /auth/refresh` using `{"refresh_token":"<refresh_token>"}`. Each successful exchange invalidates the submitted refresh token and returns a replacement. Reuse of a rotated token revokes that login session. Refresh tokens are stored hashed in Redis, have a fixed 30-day session lifetime by default, and are invalidated on logout or password change. Set a unique `JWT_SECRET` of at least 32 bytes before starting the gateway; issuer, audience, and token lifetimes can be configured with the `JWT_ISSUER`, `JWT_AUDIENCE`, `JWT_ACCESS_TOKEN_TTL_SECONDS`, and `JWT_REFRESH_TOKEN_TTL_SECONDS` environment variables. Clients must store refresh tokens securely and use HTTPS in production.

### 2. Order Service

The [Go-Kratos Order Service](golang-order-kratos/) uses Ent and PostgreSQL. It validates requested variant IDs and prices against Product Service, creates orders with an `order.created` outbox event, and consumes Saga events to update order status.

### 3. Product Service

The [Kotlin Spring Boot Product Service](spring-boot-product/) uses Exposed and PostgreSQL (`products` schema) for product, option, and variant catalog data. Live stock aggregation for product/variant read endpoints happens in the Rust API Gateway (BFF).

### 4. Inventory Service

The [Rust Loco.rs Inventory Service](rust-inventory/) uses SeaORM and PostgreSQL (`inventory` schema) to manage `available_quantity` and `reserved_quantity`, reservation lifecycles (`RESERVED` → `CONFIRMED` or `RELEASED`, plus `FAILED` and TTL expiration), and movement audit logs. It exposes a Tonic gRPC API (`InventoryService`), consumes `order.created`, `payment.success`, and `payment.fail`, and publishes stock results through its transactional outbox.

### 5. User & Payment Service

The [ASP.NET Core User Service](asp-user/) uses EF Core and PostgreSQL for accounts and wallet operations. After a stock-reservation success, it queries Order Service over gRPC for the authoritative total, deducts the wallet when funds are available, and emits a payment result through its outbox.

### 6. Realtime Chat System

The [chat subsystem](chat/README.md) contains two decoupled components:

1. [Phoenix Chat](chat/phoenix-chat/README.md) uses Elixir/Phoenix Channels for WebSocket connections, room membership and realtime fanout. It also publishes Avro messages to Kafka topic `chat.messages.v1`.
2. The Go Chat Message Writer consumes that topic and persists messages in Cassandra. Its gRPC API handles room resolution, membership, history, and block operations used by Phoenix.

---

## Communication & Protocols

### Synchronous Communication (gRPC)
Synchronous inter-service requests use gRPC over HTTP/2 with Protocol Buffers v3:
- **API Gateway $\rightarrow$ Microservices**: The Rust gateway exposes HTTP/JSON routes and calls the Order, Product, and User services over gRPC.
- **Order Service $\rightarrow$ Product Service**: Order Service invokes `GetVariantsByIds` on Product Service to validate item prices and inventory existence before creating the order.
- **User Service $\rightarrow$ Order Service**: User Service calls `GetOrder` on Order Service to confirm the order amount before deducting the user wallet.
- **Phoenix Chat $\rightarrow$ Chat Message Writer**: Phoenix uses gRPC for room resolution, membership checks, history, and block operations.

### Asynchronous Communication (Kafka + Avro)
Commerce Saga events and chat persistence messages are published to Kafka using the corresponding Avro schemas. Commerce services use outbox dispatchers for their outgoing events.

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
    participant UserSvc as ASP.NET User Service
    participant Kafka as Kafka Broker

    Client->>Gateway: POST /orders
    Gateway->>OrderSvc: CreateOrder (gRPC)
    OrderSvc->>ProductSvc: GetVariantsByIds (gRPC validation)
    OrderSvc->>OrderSvc: Commit Order + Outbox (Local DB Tx)
    OrderSvc-->>Gateway: Order created (status: CREATED)
    Gateway-->>Client: Return order response

    Note over OrderSvc,Kafka: Outbox Dispatcher
    OrderSvc->>Kafka: Publish order.created (Avro)
    
    Kafka->>ProductSvc: Consume order.created
    ProductSvc->>ProductSvc: Reserve stock + Outbox (Local DB Tx)
    ProductSvc->>Kafka: Publish stock.reduction.success
    
    Kafka->>UserSvc: Consume stock.reduction.success
    UserSvc->>OrderSvc: GetOrder (gRPC to verify total)
    UserSvc->>UserSvc: Deduct wallet + Outbox (Local DB Tx)
    UserSvc->>Kafka: Publish payment.success
    
    Kafka->>OrderSvc: Consume payment.success
    OrderSvc->>OrderSvc: Update order lifecycle from payment result
```

1. **Order Creation:** Client submits an order through the gateway. Order Service validates variants with Product Service via gRPC, then inserts the order record (status: `CREATED`) and an `order.created` outbox event in the same transaction.
2. **Event Dispatch:** The Order Service outbox dispatcher publishes the event to Kafka topic `order.created`.
3. **Inventory Reservation:** Product Service consumes `order.created`. It checks variant stock availability, reserves the quantities, and inserts a `stock.reduction.success` outbox event in PostgreSQL.
4. **Wallet Deduction:** User Service consumes `stock.reduction.success`. It verifies the order amount via gRPC call to Order Service, deducts the amount from the user's wallet, and enqueues a `payment.success` event.
5. **Order Completion:** Order Service consumes the payment event and updates the order lifecycle state.

---

### Compensating Transactions (Rollback Flows)

If any stage in the saga encounters a business failure, compensating actions are automatically triggered:

#### Scenario A: Insufficient Inventory
```mermaid
sequenceDiagram
    participant OrderSvc as Order Service
    participant Kafka as Kafka Broker
    participant ProductSvc as Product Service

    Kafka->>ProductSvc: Consume order.created
    Note over ProductSvc: Inventory check fails
    ProductSvc->>Kafka: Publish stock.reduction.fail
    Kafka->>OrderSvc: Consume stock.reduction.fail
    Note over OrderSvc: Update status: INVENTORY_RESERVED_FAILED
```

#### Scenario B: Insufficient Wallet Balance
```mermaid
sequenceDiagram
    participant OrderSvc as Order Service
    participant ProductSvc as Product Service
    participant UserSvc as User Service
    participant Kafka as Kafka Broker

    Kafka->>UserSvc: Consume stock.reduction.success
    Note over UserSvc: Wallet balance insufficient
    UserSvc->>Kafka: Publish payment.fail
    
    par Compensate Inventory
        Kafka->>ProductSvc: Consume payment.fail
        ProductSvc->>ProductSvc: releaseStock(orderId) (Compensating action)
    and Update Order Status
        Kafka->>OrderSvc: Consume payment.fail
        OrderSvc->>OrderSvc: Update status: PAYMENT_FAILED
    end
```

---

### Kafka Topics & Event Routing

| Topic Name | Event Schema | Publisher | Subscribers | Trigger / Action |
| :--- | :--- | :--- | :--- | :--- |
| `order.created` | [`order.created.avsc`](.avro/order.created.avsc) | Order Service | Inventory Service | Triggers deadlock-free stock reservation (`RESERVED`) |
| `stock.reduction.success` | [`stock.reduction.success.avsc`](.avro/stock.reduction.success.avsc) | Inventory Service | User Service, Order Service | Triggers wallet deduction and updates order status |
| `stock.reduction.fail` | [`stock.reduction.fail.avsc`](.avro/stock.reduction.fail.avsc) | Inventory Service | Order Service | Records inventory failure |
| `payment.success` | [`payment.success.avsc`](.avro/payment.success.avsc) | User Service | Order Service, Inventory Service | Advances order lifecycle and confirms stock reservation (`CONFIRMED`) |
| `payment.fail` | [`payment.fail.avsc`](.avro/payment.fail.avsc) | User Service | Inventory Service, Order Service | Releases reserved stock (`RELEASED`) and records payment failure |
| `chat.messages.v1` | [`chat_message_sent.avsc`](.avro/chat_message_sent.avsc) | Phoenix Chat | Go Chat Message Writer | Persists chat messages asynchronously in Cassandra |

---

## Transactional Outbox Pattern

Directly writing to a database and publishing to Kafka in application code introduces dual-write hazards: if Kafka fails or the network drops after the database commit, the event is lost; conversely, publishing before commit risks phantom events if the transaction aborts.

The Order, Product, and User services use an outbox to reduce the risk of losing events between a local database commit and Kafka publication:
1. **Local atomic commit:** A service records its business change and outgoing event in its local database transaction.
2. **Asynchronous dispatch:** A background worker publishes pending events to Kafka and marks them as processed after broker acknowledgment.

This supports at-least-once delivery, not exactly-once processing: a published event can be redelivered if the dispatcher fails before recording the acknowledgment. Retry and idempotency behavior is service-specific.

```mermaid
flowchart LR
    subgraph ServiceTransaction ["Local DB Transaction"]
        BizOp["Insert / Update Business Record"]
        OutboxInsert["Insert Pending Outbox Event"]
    end

    subgraph OutboxWorker ["Background Dispatcher"]
        Poll["Poll Pending Outbox Events"]
        Publish["Publish Event to Kafka"]
        Ack["Mark Outbox Event as Processed"]
    end

    BizOp --- OutboxInsert
    OutboxInsert --> Poll
    Poll --> Publish
    Publish --> Ack
```

### Implementation Matrix

| Service | Outbox Table | Dispatcher Implementation |
| :--- | :--- | :--- |
| **Order Service** | `golang-order-kratos` | Go background dispatcher |
| **Inventory Service** | `rust-inventory` | Rust/Tokio background outbox publisher |
| **User Service** | `asp-user` | ASP.NET background service |

---

## Shared Contracts & Schemas

### Protobuf Definitions (`.proto/`)

The [shared Protobuf contracts](.proto/) define the gRPC APIs used by the gateway and internal service calls, including order, product, and user operations.

### Avro Event Definitions (`.avro/`)

The [shared Avro schemas](.avro/) define the commerce Saga events and the `chat.messages.v1` persistence event.

---

## Infrastructure & Endpoints

| Component | Purpose | Notes |
| :--- | :--- | :--- |
| **Rust API Gateway** | HTTP/JSON | OpenAPI UI at `/swagger-ui`; health endpoint at `/health` |
| **Internal services** | gRPC | Gateway and service listeners use their configured addresses |
| **Kafka & Schema Registry** | Event streaming and Avro schemas | Started by the root `compose.yaml` |
| **Redis and Cassandra** | Gateway sessions and chat persistence | Started by the root `compose.yaml` |
| **PostgreSQL** | Order, product, and user persistence | Runs on the host machine; configure a host-reachable address in `backend.env` |

---

## Getting Started & Local Development

### Start the services and shared infrastructure

The root Compose file starts the unified `backend-commerce` container alongside Kafka, Redis, and Cassandra. Before building the backend image, run `./docker/build-local.sh` to produce the Spring Boot and ASP.NET artifacts copied by the `Dockerfile`. PostgreSQL is intentionally not containerized; ensure your local PostgreSQL server is listening on port `5432` and has the `e_commerce_microservice` database and service schemas available. Set `POSTGRES_HOST` in `backend.env` to a hostname/address the container runtime can use to reach the Mac host (for Apple Container, configure host integration first).

```bash
docker compose up --build -d
```

The root Compose file starts Kafka, Redis, and Cassandra before the backend but does not wait for them to become ready; health checks are omitted because Apple Container does not support them. Services may log connection retries while dependencies initialize. Kafka broker auto-creation is enabled for topics requested by services. On Apple Container, Compose services use Kafka's internal listener at `kafka.e-commerce-microservice.applecontainer:9092`; host Kafka clients use the external listener at `localhost:9092`. The backend uses the `*.e-commerce-microservice.applecontainer` network aliases for Redis and Cassandra. Use `docker compose logs -f` to follow startup and `docker compose down` to stop the stack; Redis and Cassandra data are kept in named volumes.

### Run services

The gateway is available at `http://localhost:3000` (Swagger UI at `/swagger-ui`); chat WebSockets are available at `ws://localhost:4001/socket/websocket`. The internal gRPC ports are also published for local development. To run a component outside Compose, follow its service-specific instructions:

- [Rust API Gateway](rust-api-gateway/)
- [Go Order Service](golang-order-kratos/)
- [Kotlin Product Service](spring-boot-product/)
- [Rust Inventory Service](rust-inventory/)
- [ASP.NET User Service](asp-user/)
- [Realtime chat subsystem](chat/README.md)

For an interview-oriented walkthrough of the current architecture and Saga flow, see the [presentation guide](docs/interviewer-project-presentation.md).

For the Frontend UI/UX and BFF API flow for creating a product with variants and managing inventory, see the [Seller Product Creation UI/UX Flow](docs/seller-product-creation-ui-ux-flow.md).
