#!/bin/sh
set -eu

DEBEZIUM_URL="${DEBEZIUM_URL:-http://debezium.e-commerce-microservice.applecontainer:8083}"
POSTGRES_HOST="${POSTGRES_HOST:-host.container.internal}"
POSTGRES_PORT="${POSTGRES_PORT:-5432}"
POSTGRES_DB="${POSTGRES_DB:-e_commerce_microservice}"
POSTGRES_USER="${POSTGRES_USER:-edward}"
POSTGRES_PASSWORD="${POSTGRES_PASSWORD:-postgres}"

SCRIPT_DIR="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"

echo "Waiting for Debezium Connect at ${DEBEZIUM_URL}..."
i=1
while [ "$i" -le 60 ]; do
  if curl -fsS "${DEBEZIUM_URL}/connectors" >/dev/null 2>&1; then
    break
  fi
  i=$((i + 1))
  sleep 2
done

if ! curl -fsS "${DEBEZIUM_URL}/connectors" >/dev/null 2>&1; then
  echo "Timed out waiting for Debezium Connect at ${DEBEZIUM_URL}" >&2
  exit 1
fi

register_connector() {
  name="$1"
  file="$2"

  payload="$(sed \
    -e "s|__POSTGRES_HOST__|${POSTGRES_HOST}|g" \
    -e "s|__POSTGRES_PORT__|${POSTGRES_PORT}|g" \
    -e "s|__POSTGRES_DB__|${POSTGRES_DB}|g" \
    -e "s|__POSTGRES_USER__|${POSTGRES_USER}|g" \
    -e "s|__POSTGRES_PASSWORD__|${POSTGRES_PASSWORD}|g" \
    "${file}")"

  echo "Registering Debezium connector: ${name}"
  curl -fsS -X PUT \
    -H "Content-Type: application/json" \
    -d "${payload}" \
    "${DEBEZIUM_URL}/connectors/${name}/config" >/dev/null
  echo "Registered ${name}"
}

register_connector "orders-outbox-connector" "${SCRIPT_DIR}/orders-outbox-connector.json"
register_connector "inventory-outbox-connector" "${SCRIPT_DIR}/inventory-outbox-connector.json"
register_connector "wallets-outbox-connector" "${SCRIPT_DIR}/wallets-outbox-connector.json"

echo "All Debezium outbox connectors registered."
