package db

import (
	"context"
	"errors"
	"fmt"
	"strings"
	"time"

	"github.com/gocql/gocql"
)

type Message struct {
	MessageID string    `json:"message_id"`
	RoomID    string    `json:"room_id"`
	SenderID  string    `json:"sender_id"`
	Body      string    `json:"body"`
	SentAt    time.Time `json:"sent_at"`
}

type MessageCursor struct {
	SentAt    time.Time `json:"sent_at"`
	MessageID string    `json:"message_id"`
}

type Room struct {
	RoomID    string    `json:"room_id"`
	PairKey   string    `json:"pair_key"`
	UserA     string    `json:"user_a"`
	UserB     string    `json:"user_b"`
	CreatedAt time.Time `json:"created_at"`
}

type Store struct {
	session *gocql.Session
}

const createChatMessagesTable = `
CREATE TABLE IF NOT EXISTS chat_messages (
  message_id text PRIMARY KEY,
  room_id text,
  sender_id text,
  body text,
  sent_at timestamp,
  persisted_at timestamp
)
`

const createChatRoomsByPairTable = `
CREATE TABLE IF NOT EXISTS chat_rooms_by_pair (
	pair_key text PRIMARY KEY,
	room_id text,
	user_a text,
	user_b text,
	created_at timestamp
)
`

const createChatRoomsByIDTable = `
CREATE TABLE IF NOT EXISTS chat_rooms_by_id (
	room_id text PRIMARY KEY,
	pair_key text,
	user_a text,
	user_b text,
	created_at timestamp
)
`

const createChatMessagesByRoomTable = `
CREATE TABLE IF NOT EXISTS chat_messages_by_room (
	room_id text,
	sent_at timestamp,
	message_id text,
	sender_id text,
	body text,
	PRIMARY KEY ((room_id), sent_at, message_id)
) WITH CLUSTERING ORDER BY (sent_at DESC, message_id DESC)
`

const createChatUserBlocksTable = `
CREATE TABLE IF NOT EXISTS chat_user_blocks (
	blocker_id text,
	blocked_id text,
	blocked_at timestamp,
	PRIMARY KEY ((blocker_id), blocked_id)
)
`

const insertChatMessage = `
INSERT INTO chat_messages (
  message_id,
  room_id,
  sender_id,
  body,
  sent_at,
  persisted_at
) VALUES (?, ?, ?, ?, ?, ?) IF NOT EXISTS
`

const insertRoomByPair = `
INSERT INTO chat_rooms_by_pair (
	pair_key,
	room_id,
	user_a,
	user_b,
	created_at
) VALUES (?, ?, ?, ?, ?) IF NOT EXISTS
`

const insertRoomByID = `
INSERT INTO chat_rooms_by_id (
	room_id,
	pair_key,
	user_a,
	user_b,
	created_at
) VALUES (?, ?, ?, ?, ?) IF NOT EXISTS
`

const insertChatMessageByRoom = `
INSERT INTO chat_messages_by_room (
	room_id,
	sent_at,
	message_id,
	sender_id,
	body
) VALUES (?, ?, ?, ?, ?)
`

func New(ctx context.Context, contactPoints []string, keyspace string) (*Store, error) {
	if err := ctx.Err(); err != nil {
		return nil, err
	}

	normalized := normalizeContactPoints(contactPoints)
	if len(normalized) == 0 {
		return nil, errors.New("at least one Cassandra contact point is required")
	}
	if strings.TrimSpace(keyspace) == "" {
		return nil, errors.New("cassandra keyspace is required")
	}

	cluster := gocql.NewCluster(normalized...)
	cluster.Keyspace = keyspace
	cluster.Consistency = gocql.Quorum
	cluster.Timeout = 10 * time.Second
	cluster.ConnectTimeout = 10 * time.Second

	session, err := cluster.CreateSession()
	if err != nil {
		return nil, fmt.Errorf("create Cassandra session: %w", err)
	}

	return &Store{session: session}, nil
}

func (s *Store) Close() {
	s.session.Close()
}

func (s *Store) Migrate(ctx context.Context) error {
	if err := s.session.Query(createChatMessagesTable).WithContext(ctx).Exec(); err != nil {
		return err
	}
	if err := s.session.Query(createChatRoomsByPairTable).WithContext(ctx).Exec(); err != nil {
		return err
	}
	if err := s.session.Query(createChatRoomsByIDTable).WithContext(ctx).Exec(); err != nil {
		return err
	}
	if err := s.session.Query(createChatMessagesByRoomTable).WithContext(ctx).Exec(); err != nil {
		return err
	}
	return s.session.Query(createChatUserBlocksTable).WithContext(ctx).Exec()
}

func (s *Store) InsertMessage(ctx context.Context, message Message) error {
	persistedAt := time.Now().UTC()
	if err := s.session.Query(insertChatMessage,
		message.MessageID,
		message.RoomID,
		message.SenderID,
		message.Body,
		message.SentAt,
		persistedAt,
	).WithContext(ctx).Exec(); err != nil {
		return err
	}

	return s.session.Query(insertChatMessageByRoom,
		message.RoomID,
		message.SentAt,
		message.MessageID,
		message.SenderID,
		message.Body,
	).WithContext(ctx).Exec()
}

func (s *Store) ListMessages(ctx context.Context, roomID string, before *MessageCursor, limit int) ([]Message, error) {
	if strings.TrimSpace(roomID) == "" {
		return nil, errors.New("room id is required")
	}
	if limit < 1 || limit > 100 {
		return nil, errors.New("message limit must be between 1 and 100")
	}

	query := `SELECT room_id, sent_at, message_id, sender_id, body FROM chat_messages_by_room WHERE room_id = ?`
	args := []interface{}{roomID}
	if before != nil {
		if before.MessageID == "" || before.SentAt.IsZero() {
			return nil, errors.New("history cursor is incomplete")
		}
		query += ` AND (sent_at, message_id) < (?, ?)`
		args = append(args, before.SentAt, before.MessageID)
	}
	query += ` LIMIT ?`
	args = append(args, limit)

	iter := s.session.Query(query, args...).WithContext(ctx).Iter()
	messages := make([]Message, 0, limit)
	var message Message
	for iter.Scan(&message.RoomID, &message.SentAt, &message.MessageID, &message.SenderID, &message.Body) {
		messages = append(messages, message)
		message = Message{}
	}
	if err := iter.Close(); err != nil {
		return nil, err
	}
	return messages, nil
}

func (s *Store) ResolveRoom(ctx context.Context, userID, peerUserID string) (Room, bool, error) {
	userA, userB, pairKey, err := normalizeRoomParticipants(userID, peerUserID)
	if err != nil {
		return Room{}, false, err
	}

	room, err := s.getRoomByPairKey(ctx, pairKey)
	if err == nil {
		if err := s.ensureRoomByID(ctx, room); err != nil {
			return Room{}, false, err
		}
		return room, false, nil
	}
	if !errors.Is(err, gocql.ErrNotFound) {
		return Room{}, false, err
	}

	roomID := gocql.TimeUUID().String()
	now := time.Now().UTC()
	if err := s.session.Query(insertRoomByPair,
		pairKey,
		roomID,
		userA,
		userB,
		now,
	).WithContext(ctx).Exec(); err != nil {
		return Room{}, false, err
	}

	room, err = s.getRoomByPairKey(ctx, pairKey)
	if err != nil {
		return Room{}, false, err
	}

	if err := s.ensureRoomByID(ctx, room); err != nil {
		return Room{}, false, err
	}

	return room, true, nil
}

func (s *Store) ValidateRoom(ctx context.Context, roomID, userID string) (bool, error) {
	room, err := s.getRoomByID(ctx, roomID)
	if err != nil {
		if errors.Is(err, gocql.ErrNotFound) {
			return false, nil
		}
		return false, err
	}

	return room.UserA == userID || room.UserB == userID, nil
}

func (s *Store) RoomMembers(ctx context.Context, roomID string) ([]string, error) {
	room, err := s.getRoomByID(ctx, roomID)
	if err != nil {
		if errors.Is(err, gocql.ErrNotFound) {
			return nil, nil
		}
		return nil, err
	}
	return []string{room.UserA, room.UserB}, nil
}

func (s *Store) BlockUser(ctx context.Context, blockerID, blockedID string) error {
	blockerID, blockedID, err := normalizeBlockParticipants(blockerID, blockedID)
	if err != nil {
		return err
	}
	return s.session.Query(`INSERT INTO chat_user_blocks (blocker_id, blocked_id, blocked_at) VALUES (?, ?, ?)`,
		blockerID, blockedID, time.Now().UTC()).WithContext(ctx).Exec()
}

func (s *Store) UnblockUser(ctx context.Context, blockerID, blockedID string) error {
	blockerID, blockedID, err := normalizeBlockParticipants(blockerID, blockedID)
	if err != nil {
		return err
	}
	return s.session.Query(`DELETE FROM chat_user_blocks WHERE blocker_id = ? AND blocked_id = ?`,
		blockerID, blockedID).WithContext(ctx).Exec()
}

func (s *Store) IsBlocked(ctx context.Context, userID, peerUserID string) (bool, error) {
	userID, peerUserID, err := normalizeBlockParticipants(userID, peerUserID)
	if err != nil {
		return false, err
	}
	blocked, err := s.hasBlock(ctx, userID, peerUserID)
	if err != nil || blocked {
		return blocked, err
	}
	return s.hasBlock(ctx, peerUserID, userID)
}

func (s *Store) hasBlock(ctx context.Context, blockerID, blockedID string) (bool, error) {
	var found string
	err := s.session.Query(`SELECT blocked_id FROM chat_user_blocks WHERE blocker_id = ? AND blocked_id = ? LIMIT 1`,
		blockerID, blockedID).WithContext(ctx).Scan(&found)
	if errors.Is(err, gocql.ErrNotFound) {
		return false, nil
	}
	if err != nil {
		return false, err
	}
	return true, nil
}

func (s *Store) getRoomByPairKey(ctx context.Context, pairKey string) (Room, error) {
	var room Room
	if err := s.session.Query(`SELECT pair_key, room_id, user_a, user_b, created_at FROM chat_rooms_by_pair WHERE pair_key = ? LIMIT 1`, pairKey).
		WithContext(ctx).
		Scan(&room.PairKey, &room.RoomID, &room.UserA, &room.UserB, &room.CreatedAt); err != nil {
		return Room{}, err
	}

	return room, nil
}

func (s *Store) getRoomByID(ctx context.Context, roomID string) (Room, error) {
	var room Room
	if err := s.session.Query(`SELECT room_id, pair_key, user_a, user_b, created_at FROM chat_rooms_by_id WHERE room_id = ? LIMIT 1`, roomID).
		WithContext(ctx).
		Scan(&room.RoomID, &room.PairKey, &room.UserA, &room.UserB, &room.CreatedAt); err != nil {
		return Room{}, err
	}

	return room, nil
}

func (s *Store) ensureRoomByID(ctx context.Context, room Room) error {
	return s.session.Query(insertRoomByID,
		room.RoomID,
		room.PairKey,
		room.UserA,
		room.UserB,
		room.CreatedAt,
	).WithContext(ctx).Exec()
}

func normalizeContactPoints(contactPoints []string) []string {
	normalized := make([]string, 0, len(contactPoints))
	for _, contactPoint := range contactPoints {
		contactPoint = strings.TrimSpace(contactPoint)
		if contactPoint != "" {
			normalized = append(normalized, contactPoint)
		}
	}

	return normalized
}

func normalizeRoomParticipants(userID, peerUserID string) (string, string, string, error) {
	userID = strings.TrimSpace(userID)
	peerUserID = strings.TrimSpace(peerUserID)
	if userID == "" || peerUserID == "" {
		return "", "", "", errors.New("both user ids are required")
	}
	if userID == peerUserID {
		return "", "", "", errors.New("cannot create a room with yourself")
	}

	userA, userB := userID, peerUserID
	if userA > userB {
		userA, userB = userB, userA
	}

	return userA, userB, userA + ":" + userB, nil
}

func normalizeBlockParticipants(blockerID, blockedID string) (string, string, error) {
	blockerID = strings.TrimSpace(blockerID)
	blockedID = strings.TrimSpace(blockedID)
	if blockerID == "" || blockedID == "" {
		return "", "", errors.New("both user ids are required")
	}
	if blockerID == blockedID {
		return "", "", errors.New("cannot block yourself")
	}
	return blockerID, blockedID, nil
}
