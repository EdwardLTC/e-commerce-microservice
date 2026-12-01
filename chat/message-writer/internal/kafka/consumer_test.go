package kafka

import (
	"bytes"
	"testing"
	"time"

	"chat-message-writer/internal/db"

	"github.com/linkedin/goavro/v2"
)

func TestDecodeMessageSupportsPlainAndObjectContainer(t *testing.T) {
	codec, err := goavro.NewCodec(chatMessageSentSchema)
	if err != nil {
		t.Fatal(err)
	}

	record := map[string]interface{}{
		"message_id":        "message-1",
		"room_id":           "room-1",
		"sender_id":         "user-1",
		"body":              "hello",
		"sent_at":           "2026-12-01T03:41:57.584686Z",
		"client_message_id": nil,
	}

	plain, err := codec.BinaryFromNative(nil, record)
	if err != nil {
		t.Fatal(err)
	}

	var container bytes.Buffer
	writer, err := goavro.NewOCFWriter(goavro.OCFConfig{
		W:      &container,
		Schema: chatMessageSentSchema,
	})
	if err != nil {
		t.Fatal(err)
	}
	if err := writer.Append([]interface{}{record}); err != nil {
		t.Fatal(err)
	}

	sentAt, err := time.Parse(time.RFC3339Nano, record["sent_at"].(string))
	if err != nil {
		t.Fatal(err)
	}
	want := db.Message{
		MessageID: "message-1",
		RoomID:    "room-1",
		SenderID:  "user-1",
		Body:      "hello",
		SentAt:    sentAt,
	}

	consumer := &Consumer{codec: codec}
	for _, test := range []struct {
		name  string
		value []byte
	}{
		{name: "plain datum", value: plain},
		{name: "object container", value: container.Bytes()},
	} {
		t.Run(test.name, func(t *testing.T) {
			got, err := consumer.decodeMessage(test.value)
			if err != nil {
				t.Fatal(err)
			}
			if got != want {
				t.Errorf("decodeMessage() = %#v, want %#v", got, want)
			}
		})
	}
}

func TestDecodeMessageRejectsMultipleObjectContainerRecords(t *testing.T) {
	codec, err := goavro.NewCodec(chatMessageSentSchema)
	if err != nil {
		t.Fatal(err)
	}

	record := map[string]interface{}{
		"message_id":        "message-1",
		"room_id":           "room-1",
		"sender_id":         "user-1",
		"body":              "hello",
		"sent_at":           "2026-12-01T03:41:57.584686Z",
		"client_message_id": nil,
	}
	var container bytes.Buffer
	writer, err := goavro.NewOCFWriter(goavro.OCFConfig{
		W:      &container,
		Schema: chatMessageSentSchema,
	})
	if err != nil {
		t.Fatal(err)
	}
	if err := writer.Append([]interface{}{record, record}); err != nil {
		t.Fatal(err)
	}

	consumer := &Consumer{codec: codec}
	if _, err := consumer.decodeMessage(container.Bytes()); err == nil {
		t.Fatal("decodeMessage() succeeded for an OCF value containing multiple records")
	}
}