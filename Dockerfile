# syntax=docker/dockerfile:1
# Hybrid build:
#   1. Run `./docker/build-local.sh` on your Mac first to build:
#      - spring-boot-product (JAR)
#      - asp-user, asp-wallet (.NET IL)
#   2. Then run `container build` / `docker build` to compile the native Linux
#      services (Rust, Go order-service + message-writer, Elixir/Phoenix)
#      and package the runtime.
#
# PostgreSQL, Redis, Kafka and Cassandra are NOT part of this image.
# Run them separately and pass the connections at runtime (see app.env.example).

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
# Stage 2: Build Go services (golang-order-kratos, chat message-writer)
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
# Stage 4: Unified Runtime (application services only)
# ==============================================================================
FROM mcr.microsoft.com/dotnet/aspnet:9.0-bookworm-slim AS runtime

ARG TARGETARCH

RUN apt-get update && apt-get install -y --no-install-recommends \
    ca-certificates \
    curl \
    wget \
    libssl3 \
    libstdc++6 \
    libncurses6 \
    librdkafka1 \
    supervisor \
    procps \
    && rm -rf /var/lib/apt/lists/*

# Install Temurin JRE 19 (for spring-boot-product)
RUN JRE_ARCH="$( [ "${TARGETARCH:-$(dpkg --print-architecture)}" = "arm64" ] && echo "aarch64" || echo "x64" )" \
    && wget -q "https://github.com/adoptium/temurin19-binaries/releases/download/jdk-19.0.2%2B7/OpenJDK19U-jre_${JRE_ARCH}_linux_hotspot_19.0.2_7.tar.gz" -O /tmp/jre19.tar.gz \
    && mkdir -p /opt/jdk-19 \
    && tar -xzf /tmp/jre19.tar.gz -C /opt/jdk-19 --strip-components=1 \
    && rm /tmp/jre19.tar.gz

# Prepare runtime directories
RUN mkdir -p /var/log/supervisor /opt/services/rust-api-gateway \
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

# Copy supervisord config and entrypoint
COPY docker/supervisord.conf /etc/supervisor/conf.d/ecommerce.conf
COPY docker/entrypoint.sh /usr/local/bin/entrypoint.sh
RUN chmod +x /usr/local/bin/entrypoint.sh /opt/services/message-writer/chat-message-writer

# Non-secret defaults (override with `-e ...` or `--env-file`)
# Required at runtime, no default: POSTGRES_HOST, POSTGRES_USER, POSTGRES_PASSWORD,
# REDIS_CONNECTION, KAFKA_BROKERS, CASSANDRA_CONTACT_POINTS
ENV POSTGRES_PORT="5432" \
    POSTGRES_DB="e_commerce_microservice" \
    CASSANDRA_KEYSPACE="chat" \
    CHAT_MESSAGES_TOPIC="chat.messages.v1"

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
