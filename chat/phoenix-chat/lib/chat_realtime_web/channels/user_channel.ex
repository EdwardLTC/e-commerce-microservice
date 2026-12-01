defmodule ChatRealtimeWeb.UserChannel do
  @moduledoc """
  Channel xử lý cả kênh cá nhân "users:<id>" (notification riêng) và
  kênh room "rooms:<id>" (chat 1-1 hoặc group).
  """
  use Phoenix.Channel

  alias ChatRealtime.{
    KafkaProducer,
    MembershipCache,
    Message,
    RoomValidator,
    Presence
  }

  alias ChatRealtimeWeb.{Endpoint}

  # ---------- JOIN ----------

  @impl true
  def join("users:" <> user_id, _payload, socket) do
    if socket.assigns.user_id == user_id do
      {:ok, socket}
    else
      {:error, %{reason: "forbidden"}}
    end
  end

  @impl true
  def join("rooms:" <> room_id, _payload, socket) do
    user_id = socket.assigns.user_id

    if MembershipCache.member?(room_id, user_id) do
      after_join(room_id, socket)
    else
      case RoomValidator.validate_room(room_id, user_id) do
        {:ok, members} ->
          if user_id in members do
            MembershipCache.put_members(room_id, members)
            after_join(room_id, socket)
          else
            {:error, %{reason: "forbidden"}}
          end

        {:error, _reason} ->
          {:error, %{reason: "forbidden"}}
      end
    end
  end

  defp after_join(room_id, socket) do
    socket = assign(socket, :room_id, room_id)
    send(self(), :track_presence)
    {:ok, socket}
  end

  @impl true
  def handle_info(:track_presence, socket) do
    {:ok, _} =
      Presence.track(socket, socket.assigns.user_id, %{online_at: System.system_time(:second)})

    push(socket, "presence_state", Presence.list(socket))
    {:noreply, socket}
  end

  # ---------- SEND MESSAGE ----------

  @impl true
  def handle_in("room:open", %{"peer_user_id" => peer_user_id}, socket) do
    user_id = socket.assigns.user_id

    with :ok <- validate_peer(user_id, peer_user_id),
         {:ok, false} <- RoomValidator.blocked?(user_id, peer_user_id),
         {:ok, %{"room_id" => room_id, "members" => members}}
         when is_binary(room_id) and is_list(members) <-
           RoomValidator.resolve_room(user_id, peer_user_id) do
      MembershipCache.put_members(room_id, members)
      {:reply, {:ok, %{room_id: room_id, topic: "rooms:#{room_id}"}}, socket}
    else
      {:ok, true} -> {:reply, {:error, %{reason: "blocked"}}, socket}
      {:error, reason} -> {:reply, {:error, %{reason: inspect(reason)}}, socket}
      _ -> {:reply, {:error, %{reason: "invalid_room_response"}}, socket}
    end
  end

  def handle_in("room:open", _payload, socket) do
    {:reply, {:error, %{reason: "invalid_peer_user_id"}}, socket}
  end

  @impl true
  def handle_in("user:block", %{"blocked_user_id" => blocked_user_id}, socket) do
    update_block(:block, blocked_user_id, socket)
  end

  def handle_in("user:unblock", %{"blocked_user_id" => blocked_user_id}, socket) do
    update_block(:unblock, blocked_user_id, socket)
  end

  def handle_in("user:block", _payload, socket) do
    {:reply, {:error, %{reason: "invalid_blocked_user_id"}}, socket}
  end

  def handle_in("user:unblock", _payload, socket) do
    {:reply, {:error, %{reason: "invalid_blocked_user_id"}}, socket}
  end

  @impl true
  def handle_in("message:history", payload, socket) when is_map(payload) do
    room_id = socket.assigns[:room_id]

    with room_id when is_binary(room_id) <- room_id,
         :ok <- validate_history_request(payload),
         {:ok, history} <-
           RoomValidator.message_history(room_id, socket.assigns.user_id, payload) do
      {:reply, {:ok, history}, socket}
    else
      nil -> {:reply, {:error, %{reason: "room_not_joined"}}, socket}
      {:error, reason} -> {:reply, {:error, %{reason: inspect(reason)}}, socket}
      _ -> {:reply, {:error, %{reason: "invalid_history_request"}}, socket}
    end
  end

  def handle_in("message:history", _payload, socket) do
    {:reply, {:error, %{reason: "invalid_history_request"}}, socket}
  end

  @impl true
  def handle_in("message:send", payload, socket) when is_map(payload) do
    case socket.assigns[:room_id] do
      nil ->
        {:reply, {:error, %{reason: "room_not_joined"}}, socket}

      room_id ->
        sender_id = socket.assigns.user_id
        payload = payload |> Map.put("sender_id", sender_id) |> Map.put("room_id", room_id)

        with :ok <- check_not_blocked(room_id, sender_id),
             {:ok, message} <- Message.build(payload),
             {:ok, encoded} <- ChatRealtime.AvroEncoder.encode(message),
             :ok <- KafkaProducer.publish_message(encoded, room_id) do
          deliver(message, socket)
          notify_recipients(message, socket)
          {:reply, {:ok, %{message: message, persistence: "queued"}}, socket}
        else
          {:error, reason} ->
            {:reply, {:error, %{reason: inspect(reason)}}, socket}
        end
    end
  end

  def handle_in("message:send", _payload, socket) do
    {:reply, {:error, %{reason: "invalid_payload"}}, socket}
  end

  @impl true
  def handle_in("typing:start", _payload, socket) do
    broadcast_from(socket, "typing:diff", %{user_id: socket.assigns.user_id, typing: true})
    {:noreply, socket}
  end

  @impl true
  def handle_in("typing:stop", _payload, socket) do
    broadcast_from(socket, "typing:diff", %{user_id: socket.assigns.user_id, typing: false})
    {:noreply, socket}
  end

  @impl true
  def handle_in("message:read", %{"message_id" => message_id}, socket) do
    broadcast_from(socket, "message:read", %{
      user_id: socket.assigns.user_id,
      message_id: message_id
    })

    {:noreply, socket}
  end

  # ---------- INTERNAL ----------

  @spec check_not_blocked(String.t(), String.t()) :: :ok | {:error, term()}
  defp check_not_blocked(room_id, sender_id) do
    room_id
    |> MembershipCache.members_of()
    |> Enum.reject(&(&1 == sender_id))
    |> Enum.reduce_while(:ok, fn peer_id, :ok ->
      case RoomValidator.blocked?(sender_id, peer_id) do
        {:ok, true} -> {:halt, {:error, :blocked}}
        {:ok, false} -> {:cont, :ok}
        {:error, reason} -> {:halt, {:error, reason}}
      end
    end)
  end

  defp validate_peer(user_id, peer_user_id)
       when is_binary(peer_user_id) and peer_user_id != "" and peer_user_id != user_id,
       do: :ok

  defp validate_peer(_user_id, _peer_user_id), do: {:error, :invalid_peer_user_id}

  defp validate_history_request(payload) do
    limit = Map.get(payload, "limit", 50)

    cond do
      not is_integer(limit) or limit < 1 or limit > 100 ->
        {:error, :invalid_limit}

      not is_nil(Map.get(payload, "before")) and not is_map(Map.get(payload, "before")) ->
        {:error, :invalid_cursor}

      true ->
        :ok
    end
  end

  defp update_block(action, blocked_user_id, socket) do
    user_id = socket.assigns.user_id

    with :ok <- validate_peer(user_id, blocked_user_id),
         :ok <- apply_block(action, user_id, blocked_user_id) do
      {:reply, {:ok, %{blocked_user_id: blocked_user_id}}, socket}
    else
      {:error, reason} -> {:reply, {:error, %{reason: inspect(reason)}}, socket}
    end
  end

  defp apply_block(:block, user_id, blocked_user_id),
    do: RoomValidator.block_user(user_id, blocked_user_id)

  defp apply_block(:unblock, user_id, blocked_user_id),
    do: RoomValidator.unblock_user(user_id, blocked_user_id)

  @spec deliver(Message.message(), Phoenix.Socket.t()) :: :ok
  defp deliver(message, socket) do
    broadcast_from(socket, "message:new", %{message: message})
  end

  # Notify riêng qua kênh cá nhân "users:<id>" cho các thành viên khác trong room -
  # để client tự động join "rooms:<id>" nếu chưa join (case chat lần đầu, room mới).
  @spec notify_recipients(Message.message(), Phoenix.Socket.t()) :: :ok
  defp notify_recipients(message, _socket) do
    message.room_id
    |> MembershipCache.members_of()
    |> Enum.reject(&(&1 == message.sender_id))
    |> Enum.each(fn recipient_id ->
      Endpoint.broadcast("users:#{recipient_id}", "room:invite", %{
        room_id: message.room_id,
        from: message.sender_id,
        preview: message.body
      })
    end)

    :ok
  end
end
