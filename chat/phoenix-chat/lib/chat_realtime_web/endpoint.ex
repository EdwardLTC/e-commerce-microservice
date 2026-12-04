defmodule ChatRealtimeWeb.Endpoint do
  use Phoenix.Endpoint, otp_app: :chat_realtime

  socket("/socket", ChatRealtimeWeb.UserSocket,
    websocket: [connect_info: [:x_headers]],
    longpoll: false
  )

  plug(Plug.Static,
    at: "/",
    from: :chat_realtime,
    gzip: false,
    only: ~w(test_client.html chat_client.html)
  )

  plug(Plug.RequestId)
  plug(Plug.Telemetry, event_prefix: [:phoenix, :endpoint])
  plug(Plug.Parsers, parsers: [:json], json_decoder: Phoenix.json_library())
  plug(Plug.MethodOverride)
  plug(Plug.Head)
  plug(ChatRealtimeWeb.Router)
end
