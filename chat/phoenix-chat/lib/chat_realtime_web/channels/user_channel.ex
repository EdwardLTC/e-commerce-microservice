defmodule ChatRealtimeWeb.UserChannel do
  @moduledoc """
  Handles user-scoped events on the "users:<id>" topic.
  """
  use Phoenix.Channel

  alias ChatRealtime.{MembershipCache, RoomValidator}

  @impl true
  def join("users:" <> user_id, _payload, socket) do
    if socket.assigns.user_id == user_id do
      {:ok, socket}
    else
      {:error, %{reason: "forbidden"}}
    end
  end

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

  def handle_in("conversation:list", payload, socket) when is_map(payload) do
    limit = Map.get(payload, "limit", 50)

    with true <- is_integer(limit) and limit in 1..100,
         {:ok, result} <- RoomValidator.list_conversations(socket.assigns.user_id, limit) do
      {:reply, {:ok, result}, socket}
    else
      false -> {:reply, {:error, %{reason: "invalid_limit"}}, socket}
      {:error, reason} -> {:reply, {:error, %{reason: inspect(reason)}}, socket}
    end
  end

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

  defp validate_peer(user_id, peer_user_id)
       when is_binary(peer_user_id) and peer_user_id != "" and peer_user_id != user_id,
       do: :ok

  defp validate_peer(_user_id, _peer_user_id), do: {:error, :invalid_peer_user_id}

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
end
