// Package chatpb contains the protobuf messages and gRPC client/server bindings for chat.v1.
// The message definitions mirror the shared schema in .proto/Chat.proto.
package chatpb

import (
	context "context"

	proto "github.com/golang/protobuf/proto"
	grpc "google.golang.org/grpc"
)

const _ = proto.ProtoPackageIsVersion4

type ResolveRoomRequest struct {
	UserId     string `protobuf:"bytes,1,opt,name=user_id,json=userId,proto3" json:"user_id,omitempty"`
	PeerUserId string `protobuf:"bytes,2,opt,name=peer_user_id,json=peerUserId,proto3" json:"peer_user_id,omitempty"`
}

func (m *ResolveRoomRequest) Reset()         { *m = ResolveRoomRequest{} }
func (m *ResolveRoomRequest) String() string { return proto.CompactTextString(m) }
func (*ResolveRoomRequest) ProtoMessage()    {}
func (m *ResolveRoomRequest) GetUserId() string {
	if m != nil {
		return m.UserId
	}
	return ""
}
func (m *ResolveRoomRequest) GetPeerUserId() string {
	if m != nil {
		return m.PeerUserId
	}
	return ""
}

type ResolveRoomResponse struct {
	RoomId  string   `protobuf:"bytes,1,opt,name=room_id,json=roomId,proto3" json:"room_id,omitempty"`
	Created bool     `protobuf:"varint,2,opt,name=created,proto3" json:"created,omitempty"`
	Members []string `protobuf:"bytes,3,rep,name=members,proto3" json:"members,omitempty"`
}

func (m *ResolveRoomResponse) Reset()         { *m = ResolveRoomResponse{} }
func (m *ResolveRoomResponse) String() string { return proto.CompactTextString(m) }
func (*ResolveRoomResponse) ProtoMessage()    {}

type ValidateRoomRequest struct {
	RoomId string `protobuf:"bytes,1,opt,name=room_id,json=roomId,proto3" json:"room_id,omitempty"`
	UserId string `protobuf:"bytes,2,opt,name=user_id,json=userId,proto3" json:"user_id,omitempty"`
}

func (m *ValidateRoomRequest) Reset()         { *m = ValidateRoomRequest{} }
func (m *ValidateRoomRequest) String() string { return proto.CompactTextString(m) }
func (*ValidateRoomRequest) ProtoMessage()    {}
func (m *ValidateRoomRequest) GetRoomId() string {
	if m != nil {
		return m.RoomId
	}
	return ""
}
func (m *ValidateRoomRequest) GetUserId() string {
	if m != nil {
		return m.UserId
	}
	return ""
}

type ValidateRoomResponse struct {
	Valid   bool     `protobuf:"varint,1,opt,name=valid,proto3" json:"valid,omitempty"`
	Members []string `protobuf:"bytes,2,rep,name=members,proto3" json:"members,omitempty"`
}

func (m *ValidateRoomResponse) Reset()         { *m = ValidateRoomResponse{} }
func (m *ValidateRoomResponse) String() string { return proto.CompactTextString(m) }
func (*ValidateRoomResponse) ProtoMessage()    {}

type HistoryCursor struct {
	SentAt    string `protobuf:"bytes,1,opt,name=sent_at,json=sentAt,proto3" json:"sent_at,omitempty"`
	MessageId string `protobuf:"bytes,2,opt,name=message_id,json=messageId,proto3" json:"message_id,omitempty"`
}

func (m *HistoryCursor) Reset()         { *m = HistoryCursor{} }
func (m *HistoryCursor) String() string { return proto.CompactTextString(m) }
func (*HistoryCursor) ProtoMessage()    {}
func (m *HistoryCursor) GetSentAt() string {
	if m != nil {
		return m.SentAt
	}
	return ""
}
func (m *HistoryCursor) GetMessageId() string {
	if m != nil {
		return m.MessageId
	}
	return ""
}

type GetMessageHistoryRequest struct {
	RoomId string         `protobuf:"bytes,1,opt,name=room_id,json=roomId,proto3" json:"room_id,omitempty"`
	UserId string         `protobuf:"bytes,2,opt,name=user_id,json=userId,proto3" json:"user_id,omitempty"`
	Limit  int32          `protobuf:"varint,3,opt,name=limit,proto3" json:"limit,omitempty"`
	Before *HistoryCursor `protobuf:"bytes,4,opt,name=before,proto3" json:"before,omitempty"`
}

func (m *GetMessageHistoryRequest) Reset()         { *m = GetMessageHistoryRequest{} }
func (m *GetMessageHistoryRequest) String() string { return proto.CompactTextString(m) }
func (*GetMessageHistoryRequest) ProtoMessage()    {}
func (m *GetMessageHistoryRequest) GetRoomId() string {
	if m != nil {
		return m.RoomId
	}
	return ""
}
func (m *GetMessageHistoryRequest) GetUserId() string {
	if m != nil {
		return m.UserId
	}
	return ""
}
func (m *GetMessageHistoryRequest) GetLimit() int32 {
	if m != nil {
		return m.Limit
	}
	return 0
}
func (m *GetMessageHistoryRequest) GetBefore() *HistoryCursor {
	if m != nil {
		return m.Before
	}
	return nil
}

type ChatMessage struct {
	MessageId string `protobuf:"bytes,1,opt,name=message_id,json=messageId,proto3" json:"message_id,omitempty"`
	RoomId    string `protobuf:"bytes,2,opt,name=room_id,json=roomId,proto3" json:"room_id,omitempty"`
	SenderId  string `protobuf:"bytes,3,opt,name=sender_id,json=senderId,proto3" json:"sender_id,omitempty"`
	Body      string `protobuf:"bytes,4,opt,name=body,proto3" json:"body,omitempty"`
	SentAt    string `protobuf:"bytes,5,opt,name=sent_at,json=sentAt,proto3" json:"sent_at,omitempty"`
}

func (m *ChatMessage) Reset()         { *m = ChatMessage{} }
func (m *ChatMessage) String() string { return proto.CompactTextString(m) }
func (*ChatMessage) ProtoMessage()    {}

type GetMessageHistoryResponse struct {
	Messages   []*ChatMessage `protobuf:"bytes,1,rep,name=messages,proto3" json:"messages,omitempty"`
	NextBefore *HistoryCursor `protobuf:"bytes,2,opt,name=next_before,json=nextBefore,proto3" json:"next_before,omitempty"`
}

func (m *GetMessageHistoryResponse) Reset()         { *m = GetMessageHistoryResponse{} }
func (m *GetMessageHistoryResponse) String() string { return proto.CompactTextString(m) }
func (*GetMessageHistoryResponse) ProtoMessage()    {}

type BlockUserRequest struct {
	BlockerId string `protobuf:"bytes,1,opt,name=blocker_id,json=blockerId,proto3" json:"blocker_id,omitempty"`
	BlockedId string `protobuf:"bytes,2,opt,name=blocked_id,json=blockedId,proto3" json:"blocked_id,omitempty"`
}

func (m *BlockUserRequest) Reset()         { *m = BlockUserRequest{} }
func (m *BlockUserRequest) String() string { return proto.CompactTextString(m) }
func (*BlockUserRequest) ProtoMessage()    {}
func (m *BlockUserRequest) GetBlockerId() string {
	if m != nil {
		return m.BlockerId
	}
	return ""
}
func (m *BlockUserRequest) GetBlockedId() string {
	if m != nil {
		return m.BlockedId
	}
	return ""
}

type IsBlockedRequest struct {
	UserId     string `protobuf:"bytes,1,opt,name=user_id,json=userId,proto3" json:"user_id,omitempty"`
	PeerUserId string `protobuf:"bytes,2,opt,name=peer_user_id,json=peerUserId,proto3" json:"peer_user_id,omitempty"`
}

func (m *IsBlockedRequest) Reset()         { *m = IsBlockedRequest{} }
func (m *IsBlockedRequest) String() string { return proto.CompactTextString(m) }
func (*IsBlockedRequest) ProtoMessage()    {}
func (m *IsBlockedRequest) GetUserId() string {
	if m != nil {
		return m.UserId
	}
	return ""
}
func (m *IsBlockedRequest) GetPeerUserId() string {
	if m != nil {
		return m.PeerUserId
	}
	return ""
}

type IsBlockedResponse struct {
	Blocked bool `protobuf:"varint,1,opt,name=blocked,proto3" json:"blocked,omitempty"`
}

func (m *IsBlockedResponse) Reset()         { *m = IsBlockedResponse{} }
func (m *IsBlockedResponse) String() string { return proto.CompactTextString(m) }
func (*IsBlockedResponse) ProtoMessage()    {}

type ListConversationsRequest struct {
	UserId string `protobuf:"bytes,1,opt,name=user_id,json=userId,proto3" json:"user_id,omitempty"`
	Limit  int32  `protobuf:"varint,2,opt,name=limit,proto3" json:"limit,omitempty"`
}

func (m *ListConversationsRequest) Reset()         { *m = ListConversationsRequest{} }
func (m *ListConversationsRequest) String() string { return proto.CompactTextString(m) }
func (*ListConversationsRequest) ProtoMessage()    {}
func (m *ListConversationsRequest) GetUserId() string {
	if m != nil {
		return m.UserId
	}
	return ""
}
func (m *ListConversationsRequest) GetLimit() int32 {
	if m != nil {
		return m.Limit
	}
	return 0
}

type Conversation struct {
	RoomId       string `protobuf:"bytes,1,opt,name=room_id,json=roomId,proto3" json:"room_id,omitempty"`
	PeerUserId   string `protobuf:"bytes,2,opt,name=peer_user_id,json=peerUserId,proto3" json:"peer_user_id,omitempty"`
	LastMessage  string `protobuf:"bytes,3,opt,name=last_message,json=lastMessage,proto3" json:"last_message,omitempty"`
	LastSenderId string `protobuf:"bytes,4,opt,name=last_sender_id,json=lastSenderId,proto3" json:"last_sender_id,omitempty"`
	LastSentAt   string `protobuf:"bytes,5,opt,name=last_sent_at,json=lastSentAt,proto3" json:"last_sent_at,omitempty"`
}

func (m *Conversation) Reset()         { *m = Conversation{} }
func (m *Conversation) String() string { return proto.CompactTextString(m) }
func (*Conversation) ProtoMessage()    {}

type ListConversationsResponse struct {
	Conversations []*Conversation `protobuf:"bytes,1,rep,name=conversations,proto3" json:"conversations,omitempty"`
}

func (m *ListConversationsResponse) Reset()         { *m = ListConversationsResponse{} }
func (m *ListConversationsResponse) String() string { return proto.CompactTextString(m) }
func (*ListConversationsResponse) ProtoMessage()    {}

type EmptyResponse struct{}

func (m *EmptyResponse) Reset()         { *m = EmptyResponse{} }
func (m *EmptyResponse) String() string { return proto.CompactTextString(m) }
func (*EmptyResponse) ProtoMessage()    {}

type ChatServiceClient interface {
	ResolveRoom(context.Context, *ResolveRoomRequest, ...grpc.CallOption) (*ResolveRoomResponse, error)
	ValidateRoom(context.Context, *ValidateRoomRequest, ...grpc.CallOption) (*ValidateRoomResponse, error)
	GetMessageHistory(context.Context, *GetMessageHistoryRequest, ...grpc.CallOption) (*GetMessageHistoryResponse, error)
	BlockUser(context.Context, *BlockUserRequest, ...grpc.CallOption) (*EmptyResponse, error)
	UnblockUser(context.Context, *BlockUserRequest, ...grpc.CallOption) (*EmptyResponse, error)
	IsBlocked(context.Context, *IsBlockedRequest, ...grpc.CallOption) (*IsBlockedResponse, error)
	ListConversations(context.Context, *ListConversationsRequest, ...grpc.CallOption) (*ListConversationsResponse, error)
}

type chatServiceClient struct{ cc grpc.ClientConnInterface }

func NewChatServiceClient(cc grpc.ClientConnInterface) ChatServiceClient {
	return &chatServiceClient{cc: cc}
}

func (c *chatServiceClient) ResolveRoom(ctx context.Context, in *ResolveRoomRequest, opts ...grpc.CallOption) (*ResolveRoomResponse, error) {
	out := new(ResolveRoomResponse)
	if err := c.cc.Invoke(ctx, "/chat.v1.ChatService/ResolveRoom", in, out, opts...); err != nil {
		return nil, err
	}
	return out, nil
}

func (c *chatServiceClient) ValidateRoom(ctx context.Context, in *ValidateRoomRequest, opts ...grpc.CallOption) (*ValidateRoomResponse, error) {
	out := new(ValidateRoomResponse)
	if err := c.cc.Invoke(ctx, "/chat.v1.ChatService/ValidateRoom", in, out, opts...); err != nil {
		return nil, err
	}
	return out, nil
}

func (c *chatServiceClient) GetMessageHistory(ctx context.Context, in *GetMessageHistoryRequest, opts ...grpc.CallOption) (*GetMessageHistoryResponse, error) {
	out := new(GetMessageHistoryResponse)
	if err := c.cc.Invoke(ctx, "/chat.v1.ChatService/GetMessageHistory", in, out, opts...); err != nil {
		return nil, err
	}
	return out, nil
}

func (c *chatServiceClient) BlockUser(ctx context.Context, in *BlockUserRequest, opts ...grpc.CallOption) (*EmptyResponse, error) {
	out := new(EmptyResponse)
	if err := c.cc.Invoke(ctx, "/chat.v1.ChatService/BlockUser", in, out, opts...); err != nil {
		return nil, err
	}
	return out, nil
}

func (c *chatServiceClient) UnblockUser(ctx context.Context, in *BlockUserRequest, opts ...grpc.CallOption) (*EmptyResponse, error) {
	out := new(EmptyResponse)
	if err := c.cc.Invoke(ctx, "/chat.v1.ChatService/UnblockUser", in, out, opts...); err != nil {
		return nil, err
	}
	return out, nil
}

func (c *chatServiceClient) IsBlocked(ctx context.Context, in *IsBlockedRequest, opts ...grpc.CallOption) (*IsBlockedResponse, error) {
	out := new(IsBlockedResponse)
	if err := c.cc.Invoke(ctx, "/chat.v1.ChatService/IsBlocked", in, out, opts...); err != nil {
		return nil, err
	}
	return out, nil
}

func (c *chatServiceClient) ListConversations(ctx context.Context, in *ListConversationsRequest, opts ...grpc.CallOption) (*ListConversationsResponse, error) {
	out := new(ListConversationsResponse)
	if err := c.cc.Invoke(ctx, "/chat.v1.ChatService/ListConversations", in, out, opts...); err != nil {
		return nil, err
	}
	return out, nil
}

type ChatServiceServer interface {
	ResolveRoom(context.Context, *ResolveRoomRequest) (*ResolveRoomResponse, error)
	ValidateRoom(context.Context, *ValidateRoomRequest) (*ValidateRoomResponse, error)
	GetMessageHistory(context.Context, *GetMessageHistoryRequest) (*GetMessageHistoryResponse, error)
	BlockUser(context.Context, *BlockUserRequest) (*EmptyResponse, error)
	UnblockUser(context.Context, *BlockUserRequest) (*EmptyResponse, error)
	IsBlocked(context.Context, *IsBlockedRequest) (*IsBlockedResponse, error)
	ListConversations(context.Context, *ListConversationsRequest) (*ListConversationsResponse, error)
}

func RegisterChatServiceServer(s grpc.ServiceRegistrar, srv ChatServiceServer) {
	s.RegisterService(&ChatService_ServiceDesc, srv)
}

func unaryHandler(method string, newRequest func() interface{}, call func(ChatServiceServer, context.Context, interface{}) (interface{}, error)) func(interface{}, context.Context, func(interface{}) error, grpc.UnaryServerInterceptor) (interface{}, error) {
	return func(srv interface{}, ctx context.Context, dec func(interface{}) error, interceptor grpc.UnaryServerInterceptor) (interface{}, error) {
		in := newRequest()
		if err := dec(in); err != nil {
			return nil, err
		}
		invoke := func(ctx context.Context, request interface{}) (interface{}, error) {
			return call(srv.(ChatServiceServer), ctx, request)
		}
		if interceptor == nil {
			return invoke(ctx, in)
		}
		info := &grpc.UnaryServerInfo{Server: srv, FullMethod: "/chat.v1.ChatService/" + method}
		return interceptor(ctx, in, info, invoke)
	}
}

var ChatService_ServiceDesc = grpc.ServiceDesc{
	ServiceName: "chat.v1.ChatService",
	HandlerType: (*ChatServiceServer)(nil),
	Methods: []grpc.MethodDesc{
		{MethodName: "ResolveRoom", Handler: unaryHandler("ResolveRoom", func() interface{} { return new(ResolveRoomRequest) }, func(s ChatServiceServer, ctx context.Context, r interface{}) (interface{}, error) {
			return s.ResolveRoom(ctx, r.(*ResolveRoomRequest))
		})},
		{MethodName: "ValidateRoom", Handler: unaryHandler("ValidateRoom", func() interface{} { return new(ValidateRoomRequest) }, func(s ChatServiceServer, ctx context.Context, r interface{}) (interface{}, error) {
			return s.ValidateRoom(ctx, r.(*ValidateRoomRequest))
		})},
		{MethodName: "GetMessageHistory", Handler: unaryHandler("GetMessageHistory", func() interface{} { return new(GetMessageHistoryRequest) }, func(s ChatServiceServer, ctx context.Context, r interface{}) (interface{}, error) {
			return s.GetMessageHistory(ctx, r.(*GetMessageHistoryRequest))
		})},
		{MethodName: "BlockUser", Handler: unaryHandler("BlockUser", func() interface{} { return new(BlockUserRequest) }, func(s ChatServiceServer, ctx context.Context, r interface{}) (interface{}, error) {
			return s.BlockUser(ctx, r.(*BlockUserRequest))
		})},
		{MethodName: "UnblockUser", Handler: unaryHandler("UnblockUser", func() interface{} { return new(BlockUserRequest) }, func(s ChatServiceServer, ctx context.Context, r interface{}) (interface{}, error) {
			return s.UnblockUser(ctx, r.(*BlockUserRequest))
		})},
		{MethodName: "IsBlocked", Handler: unaryHandler("IsBlocked", func() interface{} { return new(IsBlockedRequest) }, func(s ChatServiceServer, ctx context.Context, r interface{}) (interface{}, error) {
			return s.IsBlocked(ctx, r.(*IsBlockedRequest))
		})},
		{MethodName: "ListConversations", Handler: unaryHandler("ListConversations", func() interface{} { return new(ListConversationsRequest) }, func(s ChatServiceServer, ctx context.Context, r interface{}) (interface{}, error) {
			return s.ListConversations(ctx, r.(*ListConversationsRequest))
		})},
	},
	Metadata: "Chat.proto",
}
