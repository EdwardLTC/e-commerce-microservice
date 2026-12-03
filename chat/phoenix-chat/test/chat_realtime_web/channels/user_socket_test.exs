defmodule ChatRealtimeWeb.UserSocketTest do
  use ExUnit.Case, async: false

  alias ChatRealtimeWeb.UserSocket

  defmodule FakeVerifier do
    def verify_token("good-token"), do: {:ok, "user-123"}
    def verify_token(_), do: {:error, :unauthorized}
  end

  setup do
    previous = Application.get_env(:chat_realtime, :auth_verifier)
    Application.put_env(:chat_realtime, :auth_verifier, FakeVerifier)

    on_exit(fn ->
      if previous do
        Application.put_env(:chat_realtime, :auth_verifier, previous)
      else
        Application.delete_env(:chat_realtime, :auth_verifier)
      end
    end)

    :ok
  end

  test "connects with valid token in params and assigns verified user_id" do
    socket = %Phoenix.Socket{assigns: %{}}

    assert {:ok, %Phoenix.Socket{assigns: %{user_id: "user-123"}}} =
             UserSocket.connect(%{"token" => "good-token"}, socket, %{})
  end

  test "connects with valid Bearer token in x_headers" do
    socket = %Phoenix.Socket{assigns: %{}}
    connect_info = %{x_headers: [{"authorization", "Bearer good-token"}]}

    assert {:ok, %Phoenix.Socket{assigns: %{user_id: "user-123"}}} =
             UserSocket.connect(%{}, socket, connect_info)
  end

  test "rejects connection when token is missing or invalid" do
    socket = %Phoenix.Socket{assigns: %{}}

    assert :error = UserSocket.connect(%{"user_id" => "user-123"}, socket, %{})
    assert :error = UserSocket.connect(%{"token" => "bad-token"}, socket, %{})
    assert :error = UserSocket.connect(%{}, socket, %{})
  end

  test "rejects connection when optional user_id param does not match verified user_id" do
    socket = %Phoenix.Socket{assigns: %{}}

    assert :error =
             UserSocket.connect(
               %{"token" => "good-token", "user_id" => "other-user"},
               socket,
               %{}
             )
  end
end
