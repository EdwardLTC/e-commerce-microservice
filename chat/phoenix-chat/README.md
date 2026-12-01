# Phoenix Chat Realtime

Phoenix websocket service for realtime chat delivery.

## Socket API

Connect to:

```text
ws://localhost:4001/socket/websocket?user_id=<user-id>
```

Join your personal user topic for room opening, notifications, and block actions:

```text
users:<user-id>
```

Join a room topic (for group or private rooms):

```text
rooms:<room-id>
```

Send a message to a room:

```json
{
  "topic": "rooms:<room-id>",
  "event": "message:send",
  "payload": {
    "room_id": "room-1",
    "body": "hello"
  }
}
```

The client may send the text as either `body` or `content`; the server stores it as `body`.

If two users have never chatted before, the client should first request a room id from the writer service by asking Phoenix to open a room on its personal user topic. The `room:open` socket event calls the writer's room resolver and returns a canonical `room_id`; the client then joins `rooms:<room-id>`. Room opening uses the user topic because the client does not yet know the room ID required to join a room topic.

Example room-open request:

```json
{
  "topic": "users:<user-id>",
  "event": "room:open",
  "payload": {
    "peer_user_id": "other-user-id"
  }
}
```

Response:

```json
{
  "room_id": "room-uuid",
  "topic": "rooms:room-uuid"
}
```

After that, the client joins `rooms:<room-id>`. All subscribers to `rooms:<room-id>` get `message:new` immediately. The same message is published as Avro to Kafka topic `chat.messages.v1` for async persistence. The schema is defined at repository root in `.avro/chat_message_sent.avsc`.

Joining a room is validated against the writer; only a room member can join. Messages must be sent to a joined room, and a block in either direction prevents opening the room and sending new messages.

## History and blocks

Request the latest messages from a joined room with `message:history`:

```json
{
  "topic": "rooms:<room-id>",
  "event": "message:history",
  "payload": { "limit": 50 }
}
```

The limit defaults to 50 and must be between 1 and 100. The response includes `messages` and, when another page may be available, a `next_before` cursor. Send that cursor as `before` to retrieve older messages:

```json
{
  "topic": "rooms:<room-id>",
  "event": "message:history",
  "payload": {
    "limit": 50,
    "before": { "sent_at": "2026-12-01T09:00:00Z", "message_id": "message-id" }
  }
}
```

Block or unblock a peer from the user's personal topic (`users:<user-id>`):

```json
{ "topic": "users:<user-id>", "event": "user:block", "payload": { "blocked_user_id": "other-user-id" } }
{ "topic": "users:<user-id>", "event": "user:unblock", "payload": { "blocked_user_id": "other-user-id" } }
```

Blocking is persisted by the writer; either participant's block prevents both users from sending new messages. Existing history remains readable to room members.

## Environment

- `PORT`: HTTP/socket port, default `4001`
- `KAFKA_BROKERS`: Kafka bootstrap servers, default `kafka:9092` in Docker
- `CHAT_MESSAGES_TOPIC`: Kafka topic, default `chat.messages.v1`
- `MESSAGE_WRITER_GRPC_ADDRESS`: internal writer gRPC address; defaults to `localhost:50051` in development and `message-writer:50051` in production
- `SECRET_KEY_BASE`: required in production

Room resolution, membership validation, history, and block operations use the `chat.v1.ChatService` protobuf contract at `.proto/Chat.proto`.
