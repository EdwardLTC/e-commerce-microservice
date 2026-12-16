#!/usr/bin/env bash
set -euo pipefail

/opt/init-cassandra.sh &
exec docker-entrypoint.sh cassandra -f
