#!/usr/bin/env bash
set -euo pipefail

# Initialize PostgreSQL database, role, and schemas on first boot
if [ ! -f /var/lib/postgresql/15/main/.ecommerce_initialized ]; then
  su - postgres -c "/usr/lib/postgresql/15/bin/pg_ctl -D /var/lib/postgresql/15/main -o '-c config_file=/etc/postgresql/15/main/postgresql.conf' -w start"

  su - postgres -c "psql -v ON_ERROR_STOP=1" <<'EOSQL'
DO $$
BEGIN
  IF NOT EXISTS (SELECT FROM pg_catalog.pg_roles WHERE rolname = 'edward') THEN
    CREATE ROLE edward WITH LOGIN SUPERUSER PASSWORD 'postgres';
  END IF;
END
$$;
EOSQL

  if ! su - postgres -c "psql -tAc \"SELECT 1 FROM pg_database WHERE datname='e_commerce_microservice'\"" | grep -q 1; then
    su - postgres -c "createdb -O edward e_commerce_microservice"
  fi

  su - postgres -c "psql -v ON_ERROR_STOP=1 -d e_commerce_microservice -f /opt/init-schemas.sql"
  su - postgres -c "/usr/lib/postgresql/15/bin/pg_ctl -D /var/lib/postgresql/15/main -m fast -w stop"
  touch /var/lib/postgresql/15/main/.ecommerce_initialized
fi

# Format Kafka KRaft metadata directory if not yet formatted
if [ ! -f /var/lib/kafka/data/meta.properties ]; then
  export JAVA_HOME=/opt/jdk-17
  CLUSTER_ID="$(/opt/kafka/bin/kafka-storage.sh random-uuid)"
  /opt/kafka/bin/kafka-storage.sh format -t "${CLUSTER_ID}" -c /opt/kafka/config/kraft/server.properties
fi

exec /usr/bin/supervisord -n -c /etc/supervisor/conf.d/ecommerce.conf
