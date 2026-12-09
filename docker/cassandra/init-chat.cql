CREATE KEYSPACE IF NOT EXISTS chat
WITH replication = {'class': 'SimpleStrategy', 'replication_factor': 1};

USE chat;

CREATE TABLE IF NOT EXISTS chat_messages (
  message_id text PRIMARY KEY,
  room_id text,
  sender_id text,
  body text,
  sent_at timestamp,
  persisted_at timestamp
);

CREATE TABLE IF NOT EXISTS chat_rooms_by_pair (
  pair_key text PRIMARY KEY,
  room_id text,
  user_a text,
  user_b text,
  created_at timestamp
);

CREATE TABLE IF NOT EXISTS chat_rooms_by_id (
  room_id text PRIMARY KEY,
  pair_key text,
  user_a text,
  user_b text,
  created_at timestamp
);

CREATE TABLE IF NOT EXISTS chat_messages_by_room (
  room_id text,
  sent_at timestamp,
  message_id text,
  sender_id text,
  body text,
  PRIMARY KEY ((room_id), sent_at, message_id)
) WITH CLUSTERING ORDER BY (sent_at DESC, message_id DESC);

CREATE TABLE IF NOT EXISTS chat_user_blocks (
  blocker_id text,
  blocked_id text,
  blocked_at timestamp,
  PRIMARY KEY ((blocker_id), blocked_id)
);

CREATE TABLE IF NOT EXISTS chat_conversations_by_user (
  user_id text,
  room_id text,
  peer_user_id text,
  last_message text,
  last_sender_id text,
  last_sent_at timestamp,
  PRIMARY KEY ((user_id), room_id)
);
