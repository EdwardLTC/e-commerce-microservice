#!/bin/bash

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"

source "$SCRIPT_DIR/common.sh"

require_command nohup
require_command bash
require_command dotnet
require_command cargo

GO_CMD="$(find_go_bin || true)"
if [ -z "$GO_CMD" ]; then
  echo "Go binary not found. Set GO_BIN or add go to PATH." >&2
  exit 1
fi

if [ -x "$ROOT_DIR/spring-boot-product/gradlew" ]; then
  GRADLE_CMD="./gradlew"
else
  require_command gradle
  GRADLE_CMD="gradle"
fi

if /usr/libexec/java_home -v 19 >/dev/null 2>&1; then
  JAVA_HOME_19="$("/usr/libexec/java_home" -v 19)"
else
  JAVA_HOME_19=""
fi

start_background "user-service" "$ROOT_DIR/asp-user" dotnet run
start_background "wallet-service" "$ROOT_DIR/asp-wallet" dotnet run
start_background "order-service" "$ROOT_DIR/golang-order-kratos" env KAFKA_BROKER="127.0.0.1:9092" "$GO_CMD" run ./cmd/order

if [ -n "$JAVA_HOME_19" ]; then
  start_background "product-service" "$ROOT_DIR/spring-boot-product" env JAVA_HOME="$JAVA_HOME_19" PATH="$JAVA_HOME_19/bin:$PATH" "$GRADLE_CMD" bootRun --no-daemon
else
  start_background "product-service" "$ROOT_DIR/spring-boot-product" "$GRADLE_CMD" bootRun --no-daemon
fi

start_background "inventory-service" "$ROOT_DIR/rust-inventory" cargo run -- start
start_background "api-gateway" "$ROOT_DIR/rust-api-gateway" cargo run

cat <<EOF
All backend services were started in the background.

Logs:
  $LOG_DIR/user-service.log
  $LOG_DIR/wallet-service.log
  $LOG_DIR/order-service.log
  $LOG_DIR/product-service.log
  $LOG_DIR/inventory-service.log
  $LOG_DIR/api-gateway.log

PIDs:
  $PID_DIR

Note:
  This script does not start PostgreSQL, Kafka, Redis, or Cassandra.
  Make sure the required dependencies are available at the addresses expected by each service.
EOF
