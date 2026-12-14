# Chat Message Writer

Go Kafka consumer that persists realtime chat messages produced by `phoenix-chat` into Cassandra and manages chat rooms for two-user conversations.

Messages are decoded from Avro using the shared schema at repository root `.avro/chat_message_sent.avsc`.

## Environment

- `KAFKA_BROKERS`: Kafka bootstrap servers, default `localhost:9092`
- `CHAT_MESSAGES_TOPIC`: Kafka topic, default `chat.messages.v1`
- `CHAT_MESSAGES_GROUP_ID`: consumer group, default `chat-message-writer`
- `CASSANDRA_CONTACT_POINTS`: comma-separated Cassandra hosts, default `localhost:9042`
- `CASSANDRA_KEYSPACE`: Cassandra keyspace, default `chat`
- `GRPC_ADDR`: gRPC listen address, default `0.0.0.0:50051`

The configured keyspace must exist before startup. The root Compose setup creates the `chat` keyspace and its initial tables before starting the backend; standalone deployments must provision the keyspace themselves. The writer also creates its tables if they do not exist and retries Cassandra connections while the database is becoming ready.

## gRPC API

The writer exposes the `chat.v1.ChatService` defined in `.proto/Chat.proto`, which Phoenix uses for room and user operations:

- `ResolveRoom` finds or creates a room and returns its members.
- `ValidateRoom` checks membership and returns the room members; non-members receive `PERMISSION_DENIED`.
- `GetMessageHistory` returns newest-first history with a cursor, enforces membership, and accepts limits from 1 to 100 (default 50).
- `BlockUser` and `UnblockUser` persist or remove a directed user block.
- `IsBlocked` checks both directions and reports whether the users are blocked.

The service listens on `GRPC_ADDR` (default `0.0.0.0:50051`). The shared protobuf schema is the source of truth for both Go and Elixir clients.

Room, message history, and block data are stored in Cassandra. Message history uses a room-partitioned table with a `(sent_at, message_id)` cursor for stable pagination.
