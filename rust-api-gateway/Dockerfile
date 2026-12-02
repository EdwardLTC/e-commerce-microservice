FROM rust:1.88-bookworm AS build

RUN apt-get update && apt-get install -y --no-install-recommends protobuf-compiler \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /workspace

COPY .proto ./.proto
COPY rust-api-gateway ./rust-api-gateway

WORKDIR /workspace/rust-api-gateway
RUN cargo build --release --locked

FROM debian:bookworm-slim

RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates \
    && rm -rf /var/lib/apt/lists/*

COPY --from=build /workspace/rust-api-gateway/target/release/rust-api-gateway /usr/local/bin/rust-api-gateway

EXPOSE 3000
ENTRYPOINT ["/usr/local/bin/rust-api-gateway"]