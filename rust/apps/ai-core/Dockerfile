FROM rust:1.83-bookworm AS builder

WORKDIR /app/rust
COPY Cargo.toml ./
COPY crates crates
COPY domains domains
COPY apps apps

RUN cargo build --release -p ai-core

FROM debian:bookworm-slim AS runtime

RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates libssl3 && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY --from=builder /app/rust/target/release/ai-core /app/ai-core
COPY --from=builder /app/rust/apps/ai-core/config/ai-core.toml /app/config/ai-core.toml

ENV RUST_LOG=info
EXPOSE 8093

ENTRYPOINT ["/app/ai-core"]
