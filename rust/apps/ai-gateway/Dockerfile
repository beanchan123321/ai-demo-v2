FROM rust:1.83-bookworm AS builder

WORKDIR /app/rust
COPY Cargo.toml Cargo.lock ./
COPY crates crates
COPY domains domains
COPY apps apps

RUN cargo build --release -p ai-gateway

FROM debian:bookworm-slim AS runtime

RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates libssl3 && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY --from=builder /app/rust/target/release/ai-gateway /app/ai-gateway
COPY --from=builder /app/rust/apps/ai-gateway/config/gateway.toml /app/config/gateway.toml

ENV RUST_LOG=info
EXPOSE 8080

ENTRYPOINT ["/app/ai-gateway"]
