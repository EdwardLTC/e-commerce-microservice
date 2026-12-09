#!/usr/bin/env bash
set -euo pipefail

export JAVA_HOME=/opt/jdk-17
export PATH="/opt/jdk-17/bin:${PATH}"

if [ -f /var/lib/kafka/data/.topics_initialized ]; then
  exit 0
fi

echo "Waiting for Kafka to be ready..."
for i in $(seq 1 30); do
  if /opt/kafka/bin/kafka-topics.sh --bootstrap-server 127.0.0.1:9092 --list >/dev/null 2>&1; then
    for topic in order.created order.placed stock.reduction.success stock.reduction.fail payment.success payment.fail chat.messages.v1; do
      /opt/kafka/bin/kafka-topics.sh --bootstrap-server 127.0.0.1:9092 \
        --create --if-not-exists --topic "${topic}" --partitions 3 --replication-factor 1
    done
    touch /var/lib/kafka/data/.topics_initialized
    echo "Kafka topics initialized."
    exit 0
  fi
  sleep 2
done

echo "Timed out waiting for Kafka to become ready." >&2
exit 1
