defmodule ChatRealtime.AvroEncoderTest do
  use ExUnit.Case, async: false

  alias ChatRealtime.{AvroEncoder, Message}

  test "encodes a plain Avro datum that the writer can decode" do
    start_supervised!(Avrora)

    message = %Message{
      message_id: "message-1",
      room_id: "room-1",
      sender_id: "user-1",
      body: "hello",
      sent_at: "2026-12-01T03:41:57.584686Z",
      client_message_id: "client-message-1"
    }

    assert {:ok, encoded} = AvroEncoder.encode(message)
    refute match?(<<"Obj", _::binary>>, encoded)

    assert {:ok, decoded} = AvroEncoder.decode(encoded)

    assert decoded == %{
             "message_id" => "message-1",
             "room_id" => "room-1",
             "sender_id" => "user-1",
             "body" => "hello",
             "sent_at" => "2026-12-01T03:41:57.584686Z",
             "client_message_id" => "client-message-1"
           }
  end
end
