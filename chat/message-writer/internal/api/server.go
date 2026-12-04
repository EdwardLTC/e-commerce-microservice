package api

import (
	"context"
	"errors"
	"log"
	"net"
	"strings"
	"time"

	"chat-message-writer/gen/chatpb"
	"chat-message-writer/internal/db"
	"google.golang.org/grpc"
	"google.golang.org/grpc/codes"
	"google.golang.org/grpc/status"
)

type Store interface {
	ResolveRoom(context.Context, string, string) (db.Room, bool, error)
	RoomMembers(context.Context, string) ([]string, error)
	ListMessages(context.Context, string, *db.MessageCursor, int) ([]db.Message, error)
	ListConversations(context.Context, string, int) ([]db.Conversation, error)
	BlockUser(context.Context, string, string) error
	UnblockUser(context.Context, string, string) error
	IsBlocked(context.Context, string, string) (bool, error)
}

type chatService struct {
	store Store
}

// Start serves the chat management gRPC API on addr (for example, 0.0.0.0:50051).
func Start(ctx context.Context, addr string, store Store) error {
	listener, err := net.Listen("tcp", addr)
	if err != nil {
		return err
	}

	server := grpc.NewServer()
	chatpb.RegisterChatServiceServer(server, &chatService{store: store})
	go func() {
		<-ctx.Done()
		stopped := make(chan struct{})
		go func() {
			server.GracefulStop()
			close(stopped)
		}()
		select {
		case <-stopped:
		case <-time.After(5 * time.Second):
			server.Stop()
		}
	}()

	log.Printf("chat: starting gRPC server on %s", addr)
	if err := server.Serve(listener); err != nil && !errors.Is(err, grpc.ErrServerStopped) {
		return err
	}
	return nil
}

func (s *chatService) ResolveRoom(ctx context.Context, req *chatpb.ResolveRoomRequest) (*chatpb.ResolveRoomResponse, error) {
	userID, peerUserID, err := distinctUserIDs(req.GetUserId(), req.GetPeerUserId())
	if err != nil {
		return nil, status.Error(codes.InvalidArgument, err.Error())
	}

	room, created, err := s.store.ResolveRoom(ctx, userID, peerUserID)
	if err != nil {
		return nil, status.Error(codes.Internal, "could not resolve room")
	}
	members, err := s.store.RoomMembers(ctx, room.RoomID)
	if err != nil {
		return nil, status.Error(codes.Internal, "could not load room members")
	}
	return &chatpb.ResolveRoomResponse{RoomId: room.RoomID, Created: created, Members: members}, nil
}

func (s *chatService) ValidateRoom(ctx context.Context, req *chatpb.ValidateRoomRequest) (*chatpb.ValidateRoomResponse, error) {
	roomID := strings.TrimSpace(req.GetRoomId())
	userID := strings.TrimSpace(req.GetUserId())
	if roomID == "" || userID == "" {
		return nil, status.Error(codes.InvalidArgument, "room_id and user_id are required")
	}

	members, err := s.store.RoomMembers(ctx, roomID)
	if err != nil {
		return nil, status.Error(codes.Internal, "could not validate room")
	}
	if !contains(members, userID) {
		return nil, status.Error(codes.PermissionDenied, "user is not a room member")
	}
	return &chatpb.ValidateRoomResponse{Valid: true, Members: members}, nil
}

func (s *chatService) GetMessageHistory(ctx context.Context, req *chatpb.GetMessageHistoryRequest) (*chatpb.GetMessageHistoryResponse, error) {
	roomID := strings.TrimSpace(req.GetRoomId())
	userID := strings.TrimSpace(req.GetUserId())
	if roomID == "" || userID == "" {
		return nil, status.Error(codes.InvalidArgument, "room_id and user_id are required")
	}

	limit := int(req.GetLimit())
	if limit == 0 {
		limit = 50
	}
	if limit < 1 || limit > 100 {
		return nil, status.Error(codes.InvalidArgument, "limit must be between 1 and 100")
	}

	var before *db.MessageCursor
	if cursor := req.GetBefore(); cursor != nil {
		if cursor.GetSentAt() == "" || cursor.GetMessageId() == "" {
			return nil, status.Error(codes.InvalidArgument, "before cursor requires sent_at and message_id")
		}
		sentAt, err := time.Parse(time.RFC3339Nano, cursor.GetSentAt())
		if err != nil {
			return nil, status.Error(codes.InvalidArgument, "before.sent_at must be an RFC3339 timestamp")
		}
		before = &db.MessageCursor{SentAt: sentAt, MessageID: cursor.GetMessageId()}
	}

	members, err := s.store.RoomMembers(ctx, roomID)
	if err != nil {
		return nil, status.Error(codes.Internal, "could not validate room")
	}
	if !contains(members, userID) {
		return nil, status.Error(codes.PermissionDenied, "user is not a room member")
	}

	messages, err := s.store.ListMessages(ctx, roomID, before, limit)
	if err != nil {
		return nil, status.Error(codes.Internal, "could not load message history")
	}
	response := &chatpb.GetMessageHistoryResponse{Messages: make([]*chatpb.ChatMessage, 0, len(messages))}
	for _, message := range messages {
		response.Messages = append(response.Messages, &chatpb.ChatMessage{
			MessageId: message.MessageID,
			RoomId:    message.RoomID,
			SenderId:  message.SenderID,
			Body:      message.Body,
			SentAt:    message.SentAt.Format(time.RFC3339Nano),
		})
	}
	if len(messages) == limit {
		last := messages[len(messages)-1]
		response.NextBefore = &chatpb.HistoryCursor{
			SentAt:    last.SentAt.Format(time.RFC3339Nano),
			MessageId: last.MessageID,
		}
	}
	return response, nil
}

func (s *chatService) ListConversations(ctx context.Context, req *chatpb.ListConversationsRequest) (*chatpb.ListConversationsResponse, error) {
	userID := strings.TrimSpace(req.GetUserId())
	if userID == "" {
		return nil, status.Error(codes.InvalidArgument, "user_id is required")
	}
	limit := int(req.GetLimit())
	if limit == 0 {
		limit = 50
	}
	if limit < 1 || limit > 100 {
		return nil, status.Error(codes.InvalidArgument, "limit must be between 1 and 100")
	}

	conversations, err := s.store.ListConversations(ctx, userID, limit)
	if err != nil {
		return nil, status.Error(codes.Internal, "could not load conversations")
	}
	response := &chatpb.ListConversationsResponse{Conversations: make([]*chatpb.Conversation, 0, len(conversations))}
	for _, c := range conversations {
		response.Conversations = append(response.Conversations, &chatpb.Conversation{
			RoomId:       c.RoomID,
			PeerUserId:   c.PeerUserID,
			LastMessage:  c.LastMessage,
			LastSenderId: c.LastSenderID,
			LastSentAt:   c.LastSentAt.Format(time.RFC3339Nano),
		})
	}
	return response, nil
}

func (s *chatService) BlockUser(ctx context.Context, req *chatpb.BlockUserRequest) (*chatpb.EmptyResponse, error) {
	blockerID, blockedID, err := distinctUserIDs(req.GetBlockerId(), req.GetBlockedId())
	if err != nil {
		return nil, status.Error(codes.InvalidArgument, err.Error())
	}
	if err := s.store.BlockUser(ctx, blockerID, blockedID); err != nil {
		return nil, status.Error(codes.Internal, "could not block user")
	}
	return &chatpb.EmptyResponse{}, nil
}

func (s *chatService) UnblockUser(ctx context.Context, req *chatpb.BlockUserRequest) (*chatpb.EmptyResponse, error) {
	blockerID, blockedID, err := distinctUserIDs(req.GetBlockerId(), req.GetBlockedId())
	if err != nil {
		return nil, status.Error(codes.InvalidArgument, err.Error())
	}
	if err := s.store.UnblockUser(ctx, blockerID, blockedID); err != nil {
		return nil, status.Error(codes.Internal, "could not unblock user")
	}
	return &chatpb.EmptyResponse{}, nil
}

func (s *chatService) IsBlocked(ctx context.Context, req *chatpb.IsBlockedRequest) (*chatpb.IsBlockedResponse, error) {
	userID, peerUserID, err := distinctUserIDs(req.GetUserId(), req.GetPeerUserId())
	if err != nil {
		return nil, status.Error(codes.InvalidArgument, err.Error())
	}
	blocked, err := s.store.IsBlocked(ctx, userID, peerUserID)
	if err != nil {
		return nil, status.Error(codes.Internal, "could not check block status")
	}
	return &chatpb.IsBlockedResponse{Blocked: blocked}, nil
}

func distinctUserIDs(first, second string) (string, string, error) {
	first = strings.TrimSpace(first)
	second = strings.TrimSpace(second)
	if first == "" || second == "" {
		return "", "", errors.New("both user ids are required")
	}
	if first == second {
		return "", "", errors.New("user ids must be distinct")
	}
	return first, second, nil
}

func contains(values []string, value string) bool {
	for _, candidate := range values {
		if candidate == value {
			return true
		}
	}
	return false
}
