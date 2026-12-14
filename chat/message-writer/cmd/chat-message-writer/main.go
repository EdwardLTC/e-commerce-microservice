package main

import (
	"context"
	"log"
	"os/signal"
	"syscall"
	"time"

	"chat-message-writer/internal/api"
	"chat-message-writer/internal/config"
	"chat-message-writer/internal/db"
	chatkafka "chat-message-writer/internal/kafka"
)

func main() {
	ctx, stop := signal.NotifyContext(context.Background(), syscall.SIGINT, syscall.SIGTERM)
	defer stop()

	cfg := config.Load()

	store, err := connectCassandra(ctx, cfg.CassandraContactPoints, cfg.CassandraKeyspace)
	if err != nil {
		if ctx.Err() != nil {
			return
		}
		log.Fatalf("connect Cassandra: %v", err)
	}
	defer store.Close()

	if err := store.Migrate(ctx); err != nil {
		log.Fatalf("migrate database: %v", err)
	}

	consumer, err := chatkafka.NewConsumer(cfg, store)
	if err != nil {
		log.Fatalf("create kafka consumer: %v", err)
	}
	defer consumer.Close()

	// Start the room and block management gRPC server.
	go func() {
		if err := api.Start(ctx, cfg.GRPCAddr, store); err != nil {
			log.Fatalf("chat gRPC server: %v", err)
		}
	}()

	log.Printf("chat message writer started topic=%s group=%s", cfg.Topic, cfg.GroupID)

	if err := consumer.Run(ctx); err != nil {
		log.Fatalf("run kafka consumer: %v", err)
	}
}

func connectCassandra(ctx context.Context, contactPoints []string, keyspace string) (*db.Store, error) {
	retryDelay := time.Second
	for {
		store, err := db.New(ctx, contactPoints, keyspace)
		if err == nil {
			return store, nil
		}
		if ctx.Err() != nil {
			return nil, ctx.Err()
		}

		log.Printf("Cassandra is not ready: %v; retrying in %s", err, retryDelay)
		timer := time.NewTimer(retryDelay)
		select {
		case <-ctx.Done():
			timer.Stop()
			return nil, ctx.Err()
		case <-timer.C:
		}

		retryDelay *= 2
		if retryDelay > 30*time.Second {
			retryDelay = 30 * time.Second
		}
	}
}
