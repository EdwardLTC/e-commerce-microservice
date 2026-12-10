#!/usr/bin/env bash
set -euo pipefail

# PostgreSQL, Redis, Kafka and Cassandra run outside this container.
# Fail fast with a clear message if a connection variable is missing.
missing=()
for name in POSTGRES_HOST POSTGRES_PORT POSTGRES_DB POSTGRES_USER POSTGRES_PASSWORD \
            REDIS_CONNECTION KAFKA_BROKERS CASSANDRA_CONTACT_POINTS CASSANDRA_KEYSPACE; do
  if [ -z "${!name:-}" ]; then
    missing+=("${name}")
  fi
done

if [ "${#missing[@]}" -gt 0 ]; then
  echo "Missing required environment variables: ${missing[*]}" >&2
  exit 1
fi

exec /usr/bin/supervisord -n -c /etc/supervisor/conf.d/ecommerce.conf
