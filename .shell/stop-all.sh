#!/bin/bash

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
ROOT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"

source "$SCRIPT_DIR/common.sh"

stop_background "product-service"
stop_background "api-gateway"
stop_background "inventory-service"
stop_background "order-service"
stop_background "wallet-service"
stop_background "user-service"

echo "All managed services have been stopped."
