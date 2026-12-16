#!/usr/bin/env bash
set -euo pipefail

/opt/init-kafka.sh &
exec /etc/kafka/docker/run
