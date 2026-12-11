FROM rust:1.83-bookworm AS builder

WORKDIR /app/rust
COPY Cargo.toml ./
COPY crates crates
COPY domains domains
COPY apps apps

RUN cargo build --release -p data-core

FROM debian:bookworm-slim AS runtime

RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates libssl3 && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY --from=builder /app/rust/target/release/data-core /app/data-core
COPY --from=builder /app/rust/apps/data-core/config/data-core.toml /app/config/data-core.toml

ENV RUST_LOG=info
EXPOSE 9087

ENTRYPOINT ["/app/data-core"]
