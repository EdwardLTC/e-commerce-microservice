#!/usr/bin/env bash
set -euo pipefail

if [ -f /var/lib/cassandra/.chat_initialized ]; then
  exit 0
fi

CQLSH="$(command -v cqlsh || echo /opt/cassandra/bin/cqlsh)"

echo "Waiting for Cassandra to be ready..."
for i in $(seq 1 60); do
  if "$CQLSH" 127.0.0.1 9042 -e "describe cluster" >/dev/null 2>&1; then
    echo "Cassandra is ready, initializing chat keyspace and tables..."
    "$CQLSH" 127.0.0.1 9042 -f /opt/init-chat.cql
    touch /var/lib/cassandra/.chat_initialized
    echo "Cassandra chat schema initialized."
    exit 0
  fi
  sleep 2
done

echo "Timed out waiting for Cassandra to become ready." >&2
exit 1
