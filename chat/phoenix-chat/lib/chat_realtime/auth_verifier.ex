defmodule ChatRealtime.AuthVerifier do
  @moduledoc """
  Verifies WebSocket access tokens against the API gateway's `/auth/verify` endpoint.
  """

  require Logger

  @default_gateway_url "http://localhost:3000"
  @connect_timeout_ms 2_000
  @request_timeout_ms 5_000

  @spec verify_token(String.t(), keyword()) :: {:ok, String.t()} | {:error, term()}
  def verify_token(token, opts \\ [])

  def verify_token(token, opts) when is_binary(token) do
    trimmed = String.trim(token)

    if trimmed == "" do
      {:error, :missing_token}
    else
      do_verify_token(trimmed, opts)
    end
  end

  def verify_token(_token, _opts), do: {:error, :missing_token}

  defp do_verify_token(token, opts) do
    gateway_url = Keyword.get(opts, :gateway_url) || gateway_url()
    http_get = Keyword.get(opts, :http_get, &default_http_get/2)
    url = String.trim_trailing(gateway_url, "/") <> "/auth/verify"
    headers = [{"authorization", "Bearer #{token}"}, {"accept", "application/json"}]

    case http_get.(url, headers) do
      {:ok, 200, body} ->
        parse_verified_user(body)

      {:ok, status, _body} when status in [401, 403] ->
        {:error, :unauthorized}

      {:ok, status, _body} ->
        Logger.warning("Auth gateway returned unexpected status=#{status}")
        {:error, {:gateway_status, status}}

      {:error, reason} ->
        Logger.warning("Auth gateway request failed: #{inspect(reason)}")
        {:error, {:gateway_unreachable, reason}}
    end
  end

  defp parse_verified_user(body) when is_binary(body) do
    case Jason.decode(body) do
      {:ok, %{"user_id" => user_id}} when is_binary(user_id) and user_id != "" ->
        {:ok, user_id}

      {:ok, _payload} ->
        {:error, :invalid_auth_response}

      {:error, reason} ->
        {:error, {:invalid_json, reason}}
    end
  end

  defp gateway_url do
    Application.get_env(:chat_realtime, :auth_gateway_url, @default_gateway_url)
  end

  defp default_http_get(url, headers) do
    charlist_headers =
      Enum.map(headers, fn {k, v} -> {String.to_charlist(k), String.to_charlist(v)} end)

    request = {String.to_charlist(url), charlist_headers}
    http_opts = [connect_timeout: @connect_timeout_ms, timeout: @request_timeout_ms]

    case :httpc.request(:get, request, http_opts, body_format: :binary) do
      {:ok, {{_version, status, _reason}, _resp_headers, resp_body}} ->
        {:ok, status, resp_body}

      {:error, reason} ->
        {:error, reason}
    end
  end
end
