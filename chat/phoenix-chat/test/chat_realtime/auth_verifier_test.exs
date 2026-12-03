defmodule ChatRealtime.AuthVerifierTest do
  use ExUnit.Case, async: true

  alias ChatRealtime.AuthVerifier

  test "returns {:ok, user_id} when gateway returns 200 with valid JSON" do
    http_get = fn url, headers ->
      assert url == "http://gateway.test:3000/auth/verify"
      assert {"authorization", "Bearer valid-jwt"} in headers
      {:ok, 200, ~s({"user_id":"user-123","email":"a@b.com","session_id":"sid-1"})}
    end

    assert {:ok, "user-123"} =
             AuthVerifier.verify_token("valid-jwt",
               gateway_url: "http://gateway.test:3000/",
               http_get: http_get
             )
  end

  test "returns {:error, :unauthorized} when gateway returns 401 or 403" do
    http_get = fn _url, _headers -> {:ok, 401, ~s({"error":"Unauthorized"})} end

    assert {:error, :unauthorized} =
             AuthVerifier.verify_token("expired-jwt",
               gateway_url: "http://gateway.test:3000",
               http_get: http_get
             )
  end

  test "returns {:error, :missing_token} for empty or non-binary tokens" do
    assert {:error, :missing_token} = AuthVerifier.verify_token("")
    assert {:error, :missing_token} = AuthVerifier.verify_token("   ")
    assert {:error, :missing_token} = AuthVerifier.verify_token(nil)
  end

  test "returns {:error, {:gateway_unreachable, _}} when HTTP call fails" do
    http_get = fn _url, _headers -> {:error, :econnrefused} end

    assert {:error, {:gateway_unreachable, :econnrefused}} =
             AuthVerifier.verify_token("valid-jwt",
               gateway_url: "http://gateway.test:3000",
               http_get: http_get
             )
  end
end
