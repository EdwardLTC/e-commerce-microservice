package data

import (
	"context"
	"fmt"
	"time"

	"github.com/confluentinc/confluent-kafka-go/kafka"
)

type KafkaProducer struct {
	producer *kafka.Producer
}

func NewKafkaProducer(broker string) (*KafkaProducer, error) {
	producer, err := kafka.NewProducer(&kafka.ConfigMap{
		"bootstrap.servers": broker,
	})
	if err != nil {
		return nil, err
	}

	admin, err := kafka.NewAdminClient(&kafka.ConfigMap{
		"bootstrap.servers": broker,
	})
	if err != nil {
		producer.Close()
		return nil, fmt.Errorf("failed to create Kafka admin client: %w", err)
	}
	defer admin.Close()

	ctx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	results, err := admin.CreateTopics(ctx, []kafka.TopicSpecification{
		{Topic: "order.created", NumPartitions: 3, ReplicationFactor: 1},
		{Topic: "order.placed", NumPartitions: 3, ReplicationFactor: 1},
	}, kafka.SetAdminOperationTimeout(10*time.Second))
	if err != nil {
		producer.Close()
		return nil, fmt.Errorf("failed to create order Kafka topics: %w", err)
	}
	for _, result := range results {
		if code := result.Error.Code(); code != kafka.ErrNoError && code != kafka.ErrTopicAlreadyExists {
			producer.Close()
			return nil, fmt.Errorf("failed to create Kafka topic %q: %s", result.Topic, result.Error.String())
		}
	}

	return &KafkaProducer{producer: producer}, nil
}

func (p *KafkaProducer) Publish(topic, key string, value []byte) error {
	delivery := make(chan kafka.Event, 1)
	defer close(delivery)

	if err := p.producer.Produce(&kafka.Message{
		TopicPartition: kafka.TopicPartition{
			Topic:     &topic,
			Partition: kafka.PartitionAny,
		},
		Key:   []byte(key),
		Value: value,
	}, delivery); err != nil {
		return err
	}

	event := <-delivery
	message := event.(*kafka.Message)
	return message.TopicPartition.Error
}

func (p *KafkaProducer) Close() {
	p.producer.Close()
}
