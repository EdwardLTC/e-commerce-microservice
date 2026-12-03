FROM rust:1.86-slim-bookworm AS builder

RUN apt-get update && apt-get install -y \
    cmake \
    g++ \
    pkg-config \
    libssl-dev \
    protobuf-compiler \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY .proto /app/.proto
COPY .avro /app/.avro
COPY rust-inventory /app/rust-inventory

WORKDIR /app/rust-inventory
RUN cargo build --release

FROM debian:bookworm-slim
RUN apt-get update && apt-get install -y \
    ca-certificates \
    libssl3 \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY --from=builder /app/rust-inventory/target/release/rust-inventory /usr/local/bin/rust-inventory
COPY rust-inventory/config /app/config

EXPOSE 3004 2004
ENV LOCO_ENV=production
CMD ["rust-inventory", "start"]
