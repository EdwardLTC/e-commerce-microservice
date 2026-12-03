import Config

config :chat_realtime, ChatRealtimeWeb.Endpoint,
  server: true,
  http: [ip: {0, 0, 0, 0}, port: String.to_integer(System.get_env("PORT") || "4001")],
  check_origin: false,
  code_reloader: false,
  debug_errors: true,
  secret_key_base: "development-secret-key-base-for-chat-realtime-service"

config :chat_realtime, :kafka,
  brokers: System.get_env("KAFKA_BROKERS", "localhost:9092"),
  topic: System.get_env("CHAT_MESSAGES_TOPIC", "chat.messages.v1")

config :phoenix, :plug_init_mode, :runtime

config :chat_realtime,
       :message_writer_grpc_address,
       System.get_env("MESSAGE_WRITER_GRPC_ADDRESS") || "localhost:50051"

config :chat_realtime,
       :auth_gateway_url,
       System.get_env("AUTH_GATEWAY_URL") || "http://localhost:3000"
