# E-Commerce Microservices: Interview Presentation Guide

## 1. Project Summary

This repository is a polyglot e-commerce backend with a separate realtime chat pipeline. The core engineering story is how HTTP APIs, synchronous gRPC calls, and asynchronous Kafka events work together across service-owned data stores.

The order workflow demonstrates a choreography-based Saga: the order, inventory reservation, and wallet deduction happen in different services, so local transactions and compensating events are used instead of a distributed database transaction. Chat is a separate example of keeping low-latency WebSocket delivery apart from durable message persistence.

## 2. Current Architecture

![Current system architecture: commerce services, Kafka saga, and realtime chat](../public/system-overview.svg)

### Main components

| Component | Current implementation | Responsibility |
| --- | --- | --- |
| API Gateway | Rust, Axum, Tonic gRPC clients | HTTP API, JWT validation, Redis-backed login sessions, OpenAPI/Swagger UI, and proxying to commerce services |
| Order Service | Go, Go-Kratos, Ent, PostgreSQL | Order creation and queries, variant and price validation, transactional outbox, and saga status updates |
| Product Service | Kotlin, Spring Boot, Exposed, PostgreSQL | Product/variant catalog and gRPC integration with Inventory Service |
| Inventory Service | Rust, Loco.rs, SeaORM, Tonic, PostgreSQL | Stock levels (`available`/`reserved`), reservation lifecycle (`RESERVED`/`CONFIRMED`/`RELEASED`), audit movements, Kafka consumer, and outbox |
| User Service | C#, ASP.NET Core, EF Core, PostgreSQL | User accounts, credential checks, wallet deduction, Kafka consumer, and payment-event outbox |
| Realtime Chat | Elixir, Phoenix Channels | WebSocket connections, room membership checks, realtime delivery, and Avro event production |
| Chat Message Writer | Go, Kafka client, Cassandra | Kafka consumer, durable chat history, room/block data, and gRPC room/history operations |
| Messaging/contracts | Kafka, Protocol Buffers, Avro | Kafka transports domain events; `.proto/` defines gRPC contracts and `.avro/` contains event schemas |

The Rust gateway serves its OpenAPI/Swagger UI at `/swagger-ui` and a health endpoint at `/health`. Redis is used by the gateway for login-session state; it is not the system's general-purpose cache. The root `../compose.yaml` starts Kafka and Confluent Schema Registry; it does not start every application service or database.

## 3. Communication Paths

- **Commerce clients → gateway:** HTTP/JSON.
- **Gateway (BFF) → Order, Product, Inventory, and User:** synchronous gRPC over Protobuf. The gateway aggregates product catalog data (`ProductService`) with live stock (`InventoryService`) for product and variant read endpoints.
- **Order → Product:** gRPC variant lookup to validate IDs and current prices before accepting an order.
- **User → Order:** gRPC order lookup to obtain the authoritative total before wallet deduction.
- **Commerce events:** Kafka topics with Avro payloads drive the order Saga.
- **Chat clients → Phoenix:** WebSocket/Phoenix Channels.
- **Phoenix → message writer:** gRPC for room resolution, membership validation, history, and user-block operations; Kafka/Avro for asynchronous message persistence.

## 4. Order Saga Walkthrough

### Happy path

1. A client submits an order through the Rust gateway. The gateway uses the authenticated user ID when calling the Order Service.
2. The Go Order Service asks Product for the requested variants, checks the submitted prices against catalog prices, calculates totals, and persists the order with an `order.created` outbox event.
3. The Order Service's background dispatcher publishes the event to Kafka. Product consumes it, reserves stock in a local transaction, and records a `stock.reduction.success` outbox event.
4. User consumes the stock-success event, fetches the order total over gRPC, and deducts the wallet balance. The wallet update and `payment.success` outbox record are committed together.
5. Order consumes the payment event and updates the order lifecycle state.

### Failure and compensation

- If inventory cannot be reserved, Product emits `stock.reduction.fail`; Order consumes the event and records the inventory failure.
- If the wallet balance is insufficient, User emits `payment.fail`. Product consumes it and releases the reservation; Order consumes it and records the payment failure.
- These are business-level compensations. A service does not roll back another service's committed database transaction.

### Why choreography?

Each service reacts to events it owns or understands, rather than relying on a central Saga coordinator. That keeps the services loosely coupled, but the workflow is more distributed and takes more effort to observe and debug.

## 5. Outbox and Delivery Guarantees

Order, Product, and User persist outgoing events in their local databases and publish them asynchronously with background dispatchers. This reduces the dual-write risk: a service can commit its business change and event record together, then retry publication if Kafka is temporarily unavailable. Retry limits and handling after exhausted attempts are service-specific.

Describe this as **at-least-once delivery**, not exactly-once processing. A dispatcher can publish successfully and fail before recording that publication, so consumers must tolerate redelivery. The code has targeted safeguards—for example, wallet payment handling checks for an existing payment outbox event, stock release records a released state, and Cassandra message inserts use `IF NOT EXISTS`—but avoid claiming that every consumer has a universal deduplication mechanism.

## 6. Realtime Chat Flow

1. A client connects to Phoenix over WebSocket and uses a user or room channel.
2. Phoenix calls the Go message writer over gRPC to resolve rooms, validate membership, retrieve paginated history, and check or update blocks.
3. Phoenix fans out a new message to connected room subscribers and publishes the message as Avro on `chat.messages.v1`.
4. The Go writer consumes the Kafka event and persists messages in Cassandra. It also stores room, history-index, and block data.

The split keeps database writes out of the immediate socket-delivery path and allows the WebSocket server and persistence worker to scale independently. It also means that realtime delivery and durable persistence are separate outcomes and should be monitored separately.

## 7. Interview Talking Points and Tradeoffs

### Strengths to highlight

- A real cross-service order workflow with variant validation, stock reservation, wallet deduction, and compensating actions.
- Explicit synchronous and asynchronous boundaries: gRPC/Protobuf for request-response, Kafka/Avro for events.
- Transactional outbox dispatchers in the commerce services.
- Independent service data ownership, plus a separate chat pipeline designed around realtime versus persistence workloads.
- A Rust/Axum gateway that centralizes HTTP endpoints, JWT/session handling, and OpenAPI documentation.

### Tradeoffs to explain honestly

- Choreography reduces central coordination but increases the effort needed to trace a workflow across services.
- Multiple languages and storage technologies demonstrate fit-for-purpose choices but add operational and maintenance overhead.
- Outbox delivery is at-least-once; consumers still need carefully scoped idempotency and retry behavior.
- The root Compose file only covers Kafka and Schema Registry. A unified environment, stronger cross-service integration/contract testing, deployment automation, and production observability are reasonable next steps.

## 8. Suggested Three-Minute Presentation

> This is a polyglot e-commerce backend focused on distributed workflows rather than a single CRUD application. A Rust/Axum gateway exposes HTTP APIs and calls Go, Kotlin, and .NET services over gRPC. Kafka carries Avro events between those services, and each service owns its local data.
>
> The core example is order creation. The Go Order Service validates product variants and prices, then commits the order and an outbox event. Product reserves stock and emits a result; User checks the authoritative order total and processes the wallet. If payment fails, Product releases the reserved stock and Order records the failure. The services converge through events instead of a distributed database transaction.
>
> The repository also has a separate realtime chat path: Phoenix handles WebSocket delivery, while a Go worker consumes Kafka events and persists chat data in Cassandra. Together, these flows show how I choose communication and storage boundaries for different workloads, as well as the tradeoffs in operating a polyglot event-driven system.

## 9. Questions to Prepare For

### Why use gRPC internally?

The service boundaries are defined with Protobuf, and gRPC provides typed request/response APIs across the different implementation languages. HTTP remains the client-facing interface at the gateway; Kafka is used where work should proceed asynchronously.

### What happens if Kafka is unavailable after a database commit?

The event remains in the service's outbox and the dispatcher can retry it. That protects against losing the event with the local business update, but it does not make publishing exactly once: after a publish/acknowledgement boundary failure, a duplicate can still occur.

### How is duplicate processing handled?

The honest answer is that delivery is at-least-once and protections are implemented per workflow, not as one universal framework. Point to concrete safeguards such as the payment outbox check, stock-reversal state, or Cassandra `IF NOT EXISTS`; then identify broader consumer idempotency and dead-letter/retry policies as areas to strengthen.

### How would you improve production readiness?

I would prioritize distributed tracing and structured logs across gRPC and Kafka boundaries, explicit retry/dead-letter policies, broader integration and contract tests, and an end-to-end local/deployment setup. For the chat path, I would separately monitor socket delivery, Kafka consumer lag, and persistence failures.

## 10. Repository References

- [Rust gateway bootstrap](../rust-api-gateway/src/main.rs), [authentication routes](../rust-api-gateway/src/auth/routes.rs), and [JWT/session middleware](../rust-api-gateway/src/middleware/mod.rs)
- [Order creation and variant validation](../golang-order-kratos/internal/biz/order.go), [atomic order and outbox write](../golang-order-kratos/internal/data/order_repo.go), [order outbox dispatcher](../golang-order-kratos/internal/worker/outbox.go), and [saga event consumer](../golang-order-kratos/internal/worker/consumer.go)
- [Inventory service logic (reservation, confirmation, release, TTL)](../rust-inventory/src/services/inventory_service.rs), [Inventory Kafka consumer](../rust-inventory/src/kafka/consumer.rs), [Inventory outbox publisher & sweeper](../rust-inventory/src/kafka/outbox_publisher.rs), and [Inventory gRPC server](../rust-inventory/src/grpc/inventory_service.rs)
- [Product catalog gRPC services](../spring-boot-product/src/main/kotlin/com/ecommerce/springboot/product/services/ProductService.kt) and [Inventory gRPC client](../spring-boot-product/src/main/kotlin/com/ecommerce/springboot/product/clients/InventoryServiceClient.kt)
- [User payment consumer](../asp-user/Consumers/UserConsumer.cs), [wallet and payment outbox handling](../asp-user/Services/UsersService.cs), and [user outbox dispatcher](../asp-user/Outbox/OutboxDispatchService.cs)
- [Phoenix user channel](../chat/phoenix-chat/lib/chat_realtime_web/channels/user_channel.ex), [Phoenix chat gRPC client](../chat/phoenix-chat/lib/chat_realtime/room_validator.ex), [message-writer gRPC API](../chat/message-writer/internal/api/server.go), and [Cassandra store](../chat/message-writer/internal/db/store.go)
- [Protobuf contracts](../.proto/) · [Avro event schemas](../.avro/) · [Updated system diagram](../public/system-overview.svg)
