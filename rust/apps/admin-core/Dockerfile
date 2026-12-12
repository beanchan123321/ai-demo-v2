FROM rust:1.83-bookworm AS builder

WORKDIR /app/rust
COPY Cargo.toml ./
COPY crates crates
COPY domains domains
COPY apps apps

RUN cargo build --release -p admin-core

FROM debian:bookworm-slim AS runtime

RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates libssl3 && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY --from=builder /app/rust/target/release/admin-core /app/admin-core
COPY --from=builder /app/rust/apps/admin-core/config/admin-core.toml /app/config/admin-core.toml

ENV RUST_LOG=info
EXPOSE 8082

ENTRYPOINT ["/app/admin-core"]
