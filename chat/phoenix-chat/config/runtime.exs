import Config

if config_env() == :prod do
  port = String.to_integer(System.get_env("PORT") || "4001")

  config :chat_realtime, ChatRealtimeWeb.Endpoint,
    http: [ip: {0, 0, 0, 0}, port: port],
    check_origin: System.get_env("PHX_CHECK_ORIGIN", "false") == "true",
    secret_key_base: System.fetch_env!("SECRET_KEY_BASE")

  config :chat_realtime, :kafka,
    brokers: System.get_env("KAFKA_BROKERS", "kafka:9092"),
    topic: System.get_env("CHAT_MESSAGES_TOPIC", "chat.messages.v1")

  config :chat_realtime,
         :message_writer_grpc_address,
         System.get_env("MESSAGE_WRITER_GRPC_ADDRESS", "message-writer:50051")

  config :chat_realtime,
         :auth_gateway_url,
         System.get_env("AUTH_GATEWAY_URL", "http://rust-api-gateway:3000")
end
