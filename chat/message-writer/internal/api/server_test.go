package api

import (
	"context"
	"net"
	"testing"
	"time"

	"chat-message-writer/gen/chatpb"
	"chat-message-writer/internal/db"
	"google.golang.org/grpc"
	"google.golang.org/grpc/codes"
	"google.golang.org/grpc/credentials/insecure"
	"google.golang.org/grpc/status"
	"google.golang.org/grpc/test/bufconn"
)

type memoryStore struct {
	members      map[string][]string
	blocks       map[string]bool
	messages     []db.Message
	historyCalls int
	lastCursor   *db.MessageCursor
	lastLimit    int
}

func newMemoryStore() *memoryStore {
	return &memoryStore{
		members: make(map[string][]string),
		blocks:  make(map[string]bool),
	}
}

func (s *memoryStore) ResolveRoom(_ context.Context, userID, peerUserID string) (db.Room, bool, error) {
	room := db.Room{RoomID: "room-1", UserA: userID, UserB: peerUserID}
	s.members[room.RoomID] = []string{userID, peerUserID}
	return room, true, nil
}

func (s *memoryStore) RoomMembers(_ context.Context, roomID string) ([]string, error) {
	return s.members[roomID], nil
}

func (s *memoryStore) ListMessages(_ context.Context, _ string, before *db.MessageCursor, limit int) ([]db.Message, error) {
	s.historyCalls++
	s.lastCursor = before
	s.lastLimit = limit
	if len(s.messages) > limit {
		return s.messages[:limit], nil
	}
	return s.messages, nil
}

func (s *memoryStore) ListConversations(_ context.Context, _ string, _ int) ([]db.Conversation, error) {
	return nil, nil
}

func (s *memoryStore) BlockUser(_ context.Context, blockerID, blockedID string) error {
	s.blocks[blockerID+":"+blockedID] = true
	return nil
}

func (s *memoryStore) UnblockUser(_ context.Context, blockerID, blockedID string) error {
	delete(s.blocks, blockerID+":"+blockedID)
	return nil
}

func (s *memoryStore) IsBlocked(_ context.Context, userID, peerUserID string) (bool, error) {
	return s.blocks[userID+":"+peerUserID] || s.blocks[peerUserID+":"+userID], nil
}

func TestResolveRoomReturnsCreatedRoomAndMembers(t *testing.T) {
	client, cleanup := newGRPCClient(t, newMemoryStore())
	defer cleanup()

	result, err := client.ResolveRoom(context.Background(), &chatpb.ResolveRoomRequest{UserId: "alice", PeerUserId: "bob"})
	if err != nil {
		t.Fatalf("resolve room: %v", err)
	}
	if result.RoomId != "room-1" || !result.Created || len(result.Members) != 2 {
		t.Fatalf("expected a created room with both members, got %#v", result)
	}
}

func TestRoomValidationReturnsMembersOnlyToMembers(t *testing.T) {
	store := newMemoryStore()
	store.members["room-1"] = []string{"alice", "bob"}
	client, cleanup := newGRPCClient(t, store)
	defer cleanup()

	result, err := client.ValidateRoom(context.Background(), &chatpb.ValidateRoomRequest{RoomId: "room-1", UserId: "alice"})
	if err != nil {
		t.Fatalf("validate room: %v", err)
	}
	if !result.Valid || len(result.Members) != 2 {
		t.Fatalf("expected valid room with both members, got %#v", result)
	}

	_, err = client.ValidateRoom(context.Background(), &chatpb.ValidateRoomRequest{RoomId: "room-1", UserId: "mallory"})
	if status.Code(err) != codes.PermissionDenied {
		t.Fatalf("expected PermissionDenied for non-member, got %v", err)
	}
}

func TestHistoryRequiresMembershipAndReturnsCursor(t *testing.T) {
	store := newMemoryStore()
	store.members["room-1"] = []string{"alice", "bob"}
	store.messages = []db.Message{{
		MessageID: "message-1",
		RoomID:    "room-1",
		SenderID:  "alice",
		Body:      "hello",
		SentAt:    time.Date(2026, 12, 1, 9, 0, 0, 0, time.UTC),
	}}
	client, cleanup := newGRPCClient(t, store)
	defer cleanup()

	_, err := client.GetMessageHistory(context.Background(), &chatpb.GetMessageHistoryRequest{RoomId: "room-1", UserId: "mallory"})
	if status.Code(err) != codes.PermissionDenied {
		t.Fatalf("expected PermissionDenied for non-member, got %v", err)
	}
	if store.historyCalls != 0 {
		t.Fatal("history was queried for a non-member")
	}

	result, err := client.GetMessageHistory(context.Background(), &chatpb.GetMessageHistoryRequest{
		RoomId: "room-1",
		UserId: "alice",
		Limit:  1,
		Before: &chatpb.HistoryCursor{SentAt: "2026-12-01T10:00:00Z", MessageId: "message-2"},
	})
	if err != nil {
		t.Fatalf("get history: %v", err)
	}
	if len(result.Messages) != 1 || result.NextBefore == nil || result.NextBefore.MessageId != "message-1" {
		t.Fatalf("expected one message and a pagination cursor, got %#v", result)
	}
	if store.lastCursor == nil || store.lastCursor.MessageID != "message-2" || store.lastLimit != 1 {
		t.Fatalf("history query did not receive cursor and limit: cursor=%#v limit=%d", store.lastCursor, store.lastLimit)
	}
}

func TestHistoryRejectsLimitsAboveMaximum(t *testing.T) {
	store := newMemoryStore()
	store.members["room-1"] = []string{"alice"}
	client, cleanup := newGRPCClient(t, store)
	defer cleanup()

	_, err := client.GetMessageHistory(context.Background(), &chatpb.GetMessageHistoryRequest{RoomId: "room-1", UserId: "alice", Limit: 101})
	if status.Code(err) != codes.InvalidArgument {
		t.Fatalf("expected InvalidArgument, got %v", err)
	}
	if store.historyCalls != 0 {
		t.Fatal("history was queried with an invalid limit")
	}
}

func TestBlockEndpointsApplyBidirectionalSendRestriction(t *testing.T) {
	store := newMemoryStore()
	client, cleanup := newGRPCClient(t, store)
	defer cleanup()

	_, err := client.BlockUser(context.Background(), &chatpb.BlockUserRequest{BlockerId: "alice", BlockedId: "bob"})
	if err != nil {
		t.Fatalf("block user: %v", err)
	}
	result, err := client.IsBlocked(context.Background(), &chatpb.IsBlockedRequest{UserId: "bob", PeerUserId: "alice"})
	if err != nil || !result.Blocked {
		t.Fatalf("expected reverse-direction block check to be true: result=%#v err=%v", result, err)
	}

	_, err = client.UnblockUser(context.Background(), &chatpb.BlockUserRequest{BlockerId: "alice", BlockedId: "bob"})
	if err != nil {
		t.Fatalf("unblock user: %v", err)
	}
	result, err = client.IsBlocked(context.Background(), &chatpb.IsBlockedRequest{UserId: "bob", PeerUserId: "alice"})
	if err != nil || result.Blocked {
		t.Fatalf("expected block removal to allow messaging: result=%#v err=%v", result, err)
	}
}

func TestBlockEndpointRejectsSelfBlock(t *testing.T) {
	client, cleanup := newGRPCClient(t, newMemoryStore())
	defer cleanup()

	_, err := client.BlockUser(context.Background(), &chatpb.BlockUserRequest{BlockerId: "alice", BlockedId: "alice"})
	if status.Code(err) != codes.InvalidArgument {
		t.Fatalf("expected InvalidArgument, got %v", err)
	}
}

func newGRPCClient(t *testing.T, store Store) (chatpb.ChatServiceClient, func()) {
	t.Helper()
	listener := bufconn.Listen(1 << 20)
	server := grpc.NewServer()
	chatpb.RegisterChatServiceServer(server, &chatService{store: store})
	go func() {
		_ = server.Serve(listener)
	}()

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	conn, err := grpc.DialContext(
		ctx,
		"bufconn",
		grpc.WithContextDialer(func(context.Context, string) (net.Conn, error) {
			return listener.Dial()
		}),
		grpc.WithTransportCredentials(insecure.NewCredentials()),
		grpc.WithBlock(),
	)
	if err != nil {
		server.Stop()
		_ = listener.Close()
		t.Fatalf("connect to in-memory gRPC server: %v", err)
	}

	return chatpb.NewChatServiceClient(conn), func() {
		_ = conn.Close()
		server.Stop()
		_ = listener.Close()
	}
}