defmodule ChatRealtimeWeb.UserChannelTest do
  use ExUnit.Case, async: true

  alias ChatRealtimeWeb.UserChannel

  test "only the assigned user can join their user topic" do
    socket = %Phoenix.Socket{assigns: %{user_id: "alice"}}

    assert {:ok, ^socket} = UserChannel.join("users:alice", %{}, socket)

    assert {:error, %{reason: "forbidden"}} =
             UserChannel.join("users:bob", %{}, socket)
  end

  test "rejects a room-open request without a peer user ID on the user topic" do
    socket = %Phoenix.Socket{assigns: %{user_id: "alice"}}

    assert {:reply, {:error, %{reason: "invalid_peer_user_id"}}, ^socket} =
             UserChannel.handle_in("room:open", %{}, socket)
  end
end
