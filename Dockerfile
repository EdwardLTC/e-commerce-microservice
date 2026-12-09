# syntax=docker/dockerfile:1
# Hybrid build:
#   1. Run `./docker/build-local.sh` on your Mac first to build:
#      - spring-boot-product (JAR)
#      - asp-user, asp-wallet (.NET IL)
#      - chat/message-writer (Linux static Go binary)
#   2. Then run `container build` / `docker build` to compile only the native Linux
#      services (Rust, Go CGO order-service, Elixir/Phoenix) and package runtime.

# ==============================================================================
# Stage 1: Build Rust services (rust-api-gateway, rust-inventory)
# ==============================================================================
FROM rust:1-slim-bookworm AS rust-builder

RUN apt-get update && apt-get install -y --no-install-recommends \
    cmake \
    curl \
    g++ \
    make \
    pkg-config \
    libssl-dev \
    libprotobuf-dev \
    protobuf-compiler \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /workspace
COPY .proto ./.proto
COPY .avro ./.avro
COPY rust-api-gateway ./rust-api-gateway
COPY rust-inventory ./rust-inventory

RUN cd /workspace/rust-api-gateway && cargo build --release --locked
RUN cd /workspace/rust-inventory && cargo build --release

# ==============================================================================
# Stage 2: Build Go CGO service (golang-order-kratos)
# ==============================================================================
FROM golang:1.27.4-bookworm AS go-builder

RUN apt-get update && apt-get install -y --no-install-recommends \
    build-essential \
    pkg-config \
    librdkafka-dev \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /workspace/golang-order-kratos
COPY golang-order-kratos/go.mod golang-order-kratos/go.sum ./
RUN go mod download
COPY golang-order-kratos .
RUN CGO_ENABLED=1 go build -tags dynamic -o /out/order-service ./cmd/order

WORKDIR /workspace/chat/message-writer
COPY chat/message-writer/go.mod chat/message-writer/go.sum ./
RUN go mod download
COPY chat/message-writer .
RUN CGO_ENABLED=0 go build -o /out/chat-message-writer ./cmd/chat-message-writer

# ==============================================================================
# Stage 3: Build Elixir/Phoenix service (chat/phoenix-chat) on Debian Bookworm
# ==============================================================================
FROM elixir:1.18-otp-27 AS elixir-builder

RUN apt-get update && apt-get install -y --no-install-recommends \
    build-essential \
    cmake \
    git \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app
ENV MIX_ENV=prod

RUN mix local.hex --force && mix local.rebar --force

COPY chat/phoenix-chat/mix.exs ./
COPY chat/phoenix-chat/config config
COPY chat/phoenix-chat/priv priv
RUN mix deps.get --only prod && mix deps.compile

COPY chat/phoenix-chat/lib lib
RUN mix compile && mix release

# ==============================================================================
# Stage 4: Unified Runtime (Services + PostgreSQL + Redis + Kafka + Cassandra)
# ==============================================================================
FROM mcr.microsoft.com/dotnet/aspnet:9.0-bookworm-slim AS runtime

ARG TARGETARCH
ARG KAFKA_VERSION=3.9.0
ARG CASSANDRA_VERSION=4.1.8

RUN apt-get update && apt-get install -y --no-install-recommends \
    ca-certificates \
    curl \
    wget \
    libssl3 \
    libstdc++6 \
    libncurses6 \
    librdkafka1 \
    openjdk-17-jre-headless \
    postgresql \
    postgresql-contrib \
    redis-server \
    supervisor \
    procps \
    python3 \
    && rm -rf /var/lib/apt/lists/* \
    && ln -s /usr/lib/jvm/java-17-openjdk-* /opt/jdk-17

# Install Temurin JRE 19 (for spring-boot-product)
RUN JRE_ARCH="$( [ "${TARGETARCH:-$(dpkg --print-architecture)}" = "arm64" ] && echo "aarch64" || echo "x64" )" \
    && wget -q "https://github.com/adoptium/temurin19-binaries/releases/download/jdk-19.0.2%2B7/OpenJDK19U-jre_${JRE_ARCH}_linux_hotspot_19.0.2_7.tar.gz" -O /tmp/jre19.tar.gz \
    && mkdir -p /opt/jdk-19 \
    && tar -xzf /tmp/jre19.tar.gz -C /opt/jdk-19 --strip-components=1 \
    && rm /tmp/jre19.tar.gz

# Install Apache Kafka (KRaft mode)
RUN wget -q "https://archive.apache.org/dist/kafka/${KAFKA_VERSION}/kafka_2.13-${KAFKA_VERSION}.tgz" -O /tmp/kafka.tgz \
    && mkdir -p /opt/kafka /var/lib/kafka/data \
    && tar -xzf /tmp/kafka.tgz -C /opt/kafka --strip-components=1 \
    && rm /tmp/kafka.tgz \
    && sed -i 's|^log.dirs=.*|log.dirs=/var/lib/kafka/data|' /opt/kafka/config/kraft/server.properties \
    && sed -i 's|^#*listeners=.*|listeners=PLAINTEXT://:9092,CONTROLLER://:9093|' /opt/kafka/config/kraft/server.properties \
    && sed -i 's|^#*advertised.listeners=.*|advertised.listeners=PLAINTEXT://127.0.0.1:9092|' /opt/kafka/config/kraft/server.properties \
    && sed -i 's|^#*controller.quorum.voters=.*|controller.quorum.voters=1@127.0.0.1:9093|' /opt/kafka/config/kraft/server.properties \
    && sed -i 's|^num.partitions=.*|num.partitions=3|' /opt/kafka/config/kraft/server.properties \
    && sed -i 's|^offsets.topic.replication.factor=.*|offsets.topic.replication.factor=1|' /opt/kafka/config/kraft/server.properties \
    && sed -i 's|^transaction.state.log.replication.factor=.*|transaction.state.log.replication.factor=1|' /opt/kafka/config/kraft/server.properties \
    && sed -i 's|^transaction.state.log.min.isr=.*|transaction.state.log.min.isr=1|' /opt/kafka/config/kraft/server.properties \
    && printf '\ngroup.initial.rebalance.delay.ms=0\n' >> /opt/kafka/config/kraft/server.properties

# Install Apache Cassandra (use Java 11+ G1GC options so it runs cleanly on JDK 17)
RUN wget -q "https://archive.apache.org/dist/cassandra/${CASSANDRA_VERSION}/apache-cassandra-${CASSANDRA_VERSION}-bin.tar.gz" -O /tmp/cassandra.tar.gz \
    && mkdir -p /opt/cassandra /var/lib/cassandra \
    && tar -xzf /tmp/cassandra.tar.gz -C /opt/cassandra --strip-components=1 \
    && rm /tmp/cassandra.tar.gz \
    && cp /opt/cassandra/conf/jvm11-server.options /opt/cassandra/conf/jvm-server.options \
    && cp /opt/cassandra/conf/jvm11-clients.options /opt/cassandra/conf/jvm-clients.options

# Prepare runtime directories
RUN mkdir -p /var/lib/redis /var/log/supervisor /opt/services/rust-api-gateway \
    /opt/services/rust-inventory /opt/services/golang-order-kratos \
    /opt/services/spring-boot-product /opt/services/asp-user \
    /opt/services/asp-wallet /opt/services/message-writer \
    /opt/services/phoenix-chat

# Copy container-compiled services
COPY --from=rust-builder /workspace/rust-api-gateway/target/release/rust-api-gateway /opt/services/rust-api-gateway/rust-api-gateway
COPY --from=rust-builder /workspace/rust-inventory/target/release/rust-inventory /opt/services/rust-inventory/rust-inventory
COPY rust-inventory/config /opt/services/rust-inventory/config

COPY --from=go-builder /out/order-service /opt/services/golang-order-kratos/order-service
COPY --from=go-builder /out/chat-message-writer /opt/services/message-writer/chat-message-writer

COPY --from=elixir-builder /app/_build/prod/rel/chat_realtime /opt/services/phoenix-chat

# Copy locally pre-built services (from ./docker/build-local.sh)
COPY docker/artifacts/spring-boot-product/app.jar /opt/services/spring-boot-product/app.jar
COPY docker/artifacts/asp-user /opt/services/asp-user
COPY docker/artifacts/asp-wallet /opt/services/asp-wallet

# Copy PostgreSQL & Cassandra schema init, supervisord config, and entrypoint
COPY docker/postgres/init-schemas.sql /opt/init-schemas.sql
COPY docker/cassandra/init-chat.cql /opt/init-chat.cql
COPY docker/init-cassandra.sh /usr/local/bin/init-cassandra.sh
COPY docker/init-kafka.sh /usr/local/bin/init-kafka.sh
COPY docker/supervisord.conf /etc/supervisor/conf.d/ecommerce.conf
COPY docker/entrypoint.sh /usr/local/bin/entrypoint.sh
RUN chmod +x /usr/local/bin/entrypoint.sh /usr/local/bin/init-cassandra.sh /usr/local/bin/init-kafka.sh /opt/services/message-writer/chat-message-writer

# Default runtime environment variables (override with `-e ...` as needed)
ENV JWT_SECRET="4gSvCPHMSbB+MH/82iMzKqXGA1w22tgCJkKGyh9vGe1EJGBS42FcGxVi4vZVCC7W" \
    JWT_ISSUER="rust-api-gateway" \
    JWT_AUDIENCE="e-commerce-api" \
    JWT_ACCESS_TOKEN_TTL_SECONDS="900" \
    JWT_REFRESH_TOKEN_TTL_SECONDS="2592000" \
    PHX_CHECK_ORIGIN="false" \
    SECRET_KEY_BASE="dev-only-secret-key-base-change-in-production-at-least-64-bytes-long-123456"

# Expose ONLY API Gateway (3000) and Phoenix Chat (4001)
EXPOSE 3000 4001

ENTRYPOINT ["/usr/local/bin/entrypoint.sh"]
