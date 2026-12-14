#!/usr/bin/env bash
set -euo pipefail

BOOTSTRAP=127.0.0.1:9092
KAFKA_TOPICS=/opt/kafka/bin/kafka-topics.sh
TOPICS=(
  order.created
  order.placed
  stock.reduction.success
  stock.reduction.fail
  payment.success
  payment.fail
  chat.messages.v1
)

echo "Waiting for Kafka to be ready..."
for i in $(seq 1 30); do
  if "$KAFKA_TOPICS" --bootstrap-server "$BOOTSTRAP" --list >/dev/null 2>&1; then
    for topic in "${TOPICS[@]}"; do
      "$KAFKA_TOPICS" --bootstrap-server "$BOOTSTRAP" \
        --create --if-not-exists --topic "$topic" \
        --partitions 3 --replication-factor 1
    done
    echo "Kafka topics initialized."
    exit 0
  fi
  sleep 2
done

echo "Timed out waiting for Kafka to become ready." >&2
exit 1
