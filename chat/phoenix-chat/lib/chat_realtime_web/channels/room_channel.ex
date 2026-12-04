defmodule ChatRealtimeWeb.RoomChannel do
  @moduledoc """
  Handles room membership, presence, and chat events on the "rooms:<id>" topic.
  """
  use Phoenix.Channel

  alias ChatRealtime.{KafkaProducer, MembershipCache, Message, Presence, RoomValidator}
  alias ChatRealtimeWeb.Endpoint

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

  @spec deliver(Message.message(), Phoenix.Socket.t()) :: :ok
  defp deliver(message, socket) do
    broadcast_from(socket, "message:new", %{message: message})
  end

  @spec notify_recipients(Message.message(), Phoenix.Socket.t()) :: :ok
  defp notify_recipients(message, _socket) do
    message.room_id
    |> MembershipCache.members_of()
    |> Enum.reject(&(&1 == message.sender_id))
    |> Enum.each(fn recipient_id ->
      Endpoint.broadcast("users:#{recipient_id}", "room:invite", %{
        room_id: message.room_id,
        from: message.sender_id,
        preview: message.body,
        sent_at: message.sent_at
      })
    end)

    :ok
  end
end
