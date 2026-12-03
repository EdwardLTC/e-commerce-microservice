defmodule ChatRealtimeWeb.UserSocket do
  use Phoenix.Socket

  alias ChatRealtime.AuthVerifier

  channel("users:*", ChatRealtimeWeb.UserChannel)
  channel("rooms:*", ChatRealtimeWeb.RoomChannel)

  @impl true
  def connect(params, socket, connect_info) when is_map(params) do
    with {:ok, token} <- extract_token(params, connect_info),
         {:ok, user_id} <- auth_verifier().verify_token(token),
         :ok <- verify_optional_user_id(params, user_id) do
      {:ok, assign(socket, :user_id, user_id)}
    else
      _ -> :error
    end
  end

  def connect(_params, _socket, _connect_info), do: :error

  @impl true
  def id(socket), do: "users_socket:#{socket.assigns.user_id}"

  defp extract_token(%{"token" => token}, _connect_info) when is_binary(token) do
    case String.trim(token) do
      "" -> {:error, :missing_token}
      trimmed -> {:ok, trimmed}
    end
  end

  defp extract_token(_params, connect_info) when is_map(connect_info) do
    connect_info
    |> Map.get(:x_headers, [])
    |> Enum.find_value({:error, :missing_token}, fn
      {"authorization", value} when is_binary(value) -> parse_bearer_header(value)
      _ -> nil
    end)
  end

  defp extract_token(_params, _connect_info), do: {:error, :missing_token}

  defp parse_bearer_header(value) do
    case String.split(value, " ", parts: 2) do
      [scheme, token] ->
        trimmed = String.trim(token)

        if String.downcase(scheme) == "bearer" and trimmed != "" do
          {:ok, trimmed}
        else
          {:error, :invalid_authorization_header}
        end

      _ ->
        {:error, :invalid_authorization_header}
    end
  end

  defp verify_optional_user_id(%{"user_id" => claimed_id}, verified_id)
       when is_binary(claimed_id) and claimed_id != "" do
    if claimed_id == verified_id, do: :ok, else: {:error, :user_id_mismatch}
  end

  defp verify_optional_user_id(_params, _verified_id), do: :ok

  defp auth_verifier do
    Application.get_env(:chat_realtime, :auth_verifier, AuthVerifier)
  end
end
