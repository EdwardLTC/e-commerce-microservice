defmodule Chat.V1.ResolveRoomRequest do
  use Protobuf, syntax: :proto3

  field(:user_id, 1, type: :string, json_name: "userId")
  field(:peer_user_id, 2, type: :string, json_name: "peerUserId")
end

defmodule Chat.V1.ResolveRoomResponse do
  use Protobuf, syntax: :proto3

  field(:room_id, 1, type: :string, json_name: "roomId")
  field(:created, 2, type: :bool)
  field(:members, 3, repeated: true, type: :string)
end

defmodule Chat.V1.ValidateRoomRequest do
  use Protobuf, syntax: :proto3

  field(:room_id, 1, type: :string, json_name: "roomId")
  field(:user_id, 2, type: :string, json_name: "userId")
end

defmodule Chat.V1.ValidateRoomResponse do
  use Protobuf, syntax: :proto3

  field(:valid, 1, type: :bool)
  field(:members, 2, repeated: true, type: :string)
end

defmodule Chat.V1.HistoryCursor do
  use Protobuf, syntax: :proto3

  field(:sent_at, 1, type: :string, json_name: "sentAt")
  field(:message_id, 2, type: :string, json_name: "messageId")
end

defmodule Chat.V1.GetMessageHistoryRequest do
  use Protobuf, syntax: :proto3

  field(:room_id, 1, type: :string, json_name: "roomId")
  field(:user_id, 2, type: :string, json_name: "userId")
  field(:limit, 3, type: :int32)
  field(:before, 4, type: Chat.V1.HistoryCursor)
end

defmodule Chat.V1.ChatMessage do
  use Protobuf, syntax: :proto3

  field(:message_id, 1, type: :string, json_name: "messageId")
  field(:room_id, 2, type: :string, json_name: "roomId")
  field(:sender_id, 3, type: :string, json_name: "senderId")
  field(:body, 4, type: :string)
  field(:sent_at, 5, type: :string, json_name: "sentAt")
end

defmodule Chat.V1.GetMessageHistoryResponse do
  use Protobuf, syntax: :proto3

  field(:messages, 1, repeated: true, type: Chat.V1.ChatMessage)
  field(:next_before, 2, type: Chat.V1.HistoryCursor, json_name: "nextBefore")
end

defmodule Chat.V1.ListConversationsRequest do
  use Protobuf, syntax: :proto3

  field(:user_id, 1, type: :string, json_name: "userId")
  field(:limit, 2, type: :int32)
end

defmodule Chat.V1.Conversation do
  use Protobuf, syntax: :proto3

  field(:room_id, 1, type: :string, json_name: "roomId")
  field(:peer_user_id, 2, type: :string, json_name: "peerUserId")
  field(:last_message, 3, type: :string, json_name: "lastMessage")
  field(:last_sender_id, 4, type: :string, json_name: "lastSenderId")
  field(:last_sent_at, 5, type: :string, json_name: "lastSentAt")
end

defmodule Chat.V1.ListConversationsResponse do
  use Protobuf, syntax: :proto3

  field(:conversations, 1, repeated: true, type: Chat.V1.Conversation)
end

defmodule Chat.V1.BlockUserRequest do
  use Protobuf, syntax: :proto3

  field(:blocker_id, 1, type: :string, json_name: "blockerId")
  field(:blocked_id, 2, type: :string, json_name: "blockedId")
end

defmodule Chat.V1.IsBlockedRequest do
  use Protobuf, syntax: :proto3

  field(:user_id, 1, type: :string, json_name: "userId")
  field(:peer_user_id, 2, type: :string, json_name: "peerUserId")
end

defmodule Chat.V1.IsBlockedResponse do
  use Protobuf, syntax: :proto3

  field(:blocked, 1, type: :bool)
end

defmodule Chat.V1.EmptyResponse do
  use Protobuf, syntax: :proto3
end

defmodule Chat.V1.ChatService.Service do
  use GRPC.Service, name: "chat.v1.ChatService"

  rpc(:ResolveRoom, Chat.V1.ResolveRoomRequest, Chat.V1.ResolveRoomResponse)
  rpc(:ValidateRoom, Chat.V1.ValidateRoomRequest, Chat.V1.ValidateRoomResponse)

  rpc(:GetMessageHistory, Chat.V1.GetMessageHistoryRequest, Chat.V1.GetMessageHistoryResponse)

  rpc(:ListConversations, Chat.V1.ListConversationsRequest, Chat.V1.ListConversationsResponse)

  rpc(:BlockUser, Chat.V1.BlockUserRequest, Chat.V1.EmptyResponse)
  rpc(:UnblockUser, Chat.V1.BlockUserRequest, Chat.V1.EmptyResponse)
  rpc(:IsBlocked, Chat.V1.IsBlockedRequest, Chat.V1.IsBlockedResponse)
end

defmodule Chat.V1.ChatService.Stub do
  use GRPC.Stub, service: Chat.V1.ChatService.Service
end
