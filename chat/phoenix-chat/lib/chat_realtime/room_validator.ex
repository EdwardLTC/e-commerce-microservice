defmodule ChatRealtime.RoomValidator do
  @moduledoc """
  gRPC client for chat room, history, and block operations in message-writer.
  """

  alias Chat.V1.{
    BlockUserRequest,
    ChatMessage,
    ChatService.Stub,
    GetMessageHistoryRequest,
    HistoryCursor,
    IsBlockedRequest,
    ListConversationsRequest,
    ResolveRoomRequest,
    ValidateRoomRequest
  }

  @timeout 5_000

  def resolve_room(user_id, peer_user_id) do
    request = %ResolveRoomRequest{user_id: user_id, peer_user_id: peer_user_id}

    case rpc(&Stub.resolve_room/3, request) do
      {:ok, response} ->
        {:ok,
         %{
           "room_id" => response.room_id,
           "created" => response.created,
           "members" => response.members
         }}

      error ->
        error
    end
  end

  def validate_room(room_id, user_id) do
    request = %ValidateRoomRequest{room_id: room_id, user_id: user_id}

    case rpc(&Stub.validate_room/3, request) do
      {:ok, %{valid: true, members: members}} -> {:ok, members}
      {:ok, _} -> {:error, :invalid_response}
      error -> error
    end
  end

  def blocked?(user_id, peer_user_id) do
    request = %IsBlockedRequest{user_id: user_id, peer_user_id: peer_user_id}

    case rpc(&Stub.is_blocked/3, request) do
      {:ok, %{blocked: blocked}} when is_boolean(blocked) -> {:ok, blocked}
      {:ok, _} -> {:error, :invalid_response}
      error -> error
    end
  end

  def block_user(blocker_id, blocked_id) do
    update_block(:block_user, blocker_id, blocked_id)
  end

  def unblock_user(blocker_id, blocked_id) do
    update_block(:unblock_user, blocker_id, blocked_id)
  end

  def message_history(room_id, user_id, payload) do
    with {:ok, before} <- history_cursor(Map.get(payload, "before")) do
      request = %GetMessageHistoryRequest{
        room_id: room_id,
        user_id: user_id,
        limit: Map.get(payload, "limit", 50),
        before: before
      }

      case rpc(&Stub.get_message_history/3, request) do
        {:ok, response} -> {:ok, history_map(response)}
        error -> error
      end
    end
  end

  def list_conversations(user_id, limit) do
    request = %ListConversationsRequest{user_id: user_id, limit: limit}

    case rpc(&Stub.list_conversations/3, request) do
      {:ok, response} ->
        {:ok, %{"conversations" => Enum.map(response.conversations, &conversation_map/1)}}

      error ->
        error
    end
  end

  defp conversation_map(conversation) do
    %{
      "room_id" => conversation.room_id,
      "peer_user_id" => conversation.peer_user_id,
      "last_message" => conversation.last_message,
      "last_sender_id" => conversation.last_sender_id,
      "last_sent_at" => conversation.last_sent_at
    }
  end

  defp update_block(method, blocker_id, blocked_id) do
    request = %BlockUserRequest{blocker_id: blocker_id, blocked_id: blocked_id}

    result =
      case method do
        :block_user -> rpc(&Stub.block_user/3, request)
        :unblock_user -> rpc(&Stub.unblock_user/3, request)
      end

    case result do
      {:ok, _response} -> :ok
      error -> error
    end
  end

  defp history_cursor(nil), do: {:ok, nil}

  defp history_cursor(%{"sent_at" => sent_at, "message_id" => message_id})
       when is_binary(sent_at) and sent_at != "" and is_binary(message_id) and message_id != "" do
    {:ok, %HistoryCursor{sent_at: sent_at, message_id: message_id}}
  end

  defp history_cursor(_cursor), do: {:error, :invalid_history_cursor}

  defp history_map(response) do
    result = %{"messages" => Enum.map(response.messages, &message_map/1)}

    case response.next_before do
      nil -> result
      cursor -> Map.put(result, "next_before", cursor_map(cursor))
    end
  end

  defp message_map(%ChatMessage{} = message) do
    %{
      "message_id" => message.message_id,
      "room_id" => message.room_id,
      "sender_id" => message.sender_id,
      "body" => message.body,
      "sent_at" => message.sent_at
    }
  end

  defp cursor_map(%HistoryCursor{} = cursor) do
    %{"sent_at" => cursor.sent_at, "message_id" => cursor.message_id}
  end

  defp rpc(stub, request) do
    with {:ok, channel} <-
           GRPC.Client.Connection.get_channel(ChatRealtime.MessageWriterConnection) do
      case stub.(channel, request, timeout: @timeout) do
        {:error, %GRPC.RPCError{status: status, message: message}} ->
          {:error, {:grpc_error, status, message}}

        result ->
          result
      end
    end
  end
end
