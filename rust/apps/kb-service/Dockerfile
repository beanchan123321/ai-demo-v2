FROM rust:1.83-bookworm AS builder

WORKDIR /app/rust
COPY Cargo.toml ./
COPY crates crates
COPY domains domains
COPY apps apps

RUN cargo build --release -p kb-service

FROM debian:bookworm-slim AS runtime

RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates libssl3 && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY --from=builder /app/rust/target/release/kb-service /app/kb-service
COPY --from=builder /app/rust/apps/kb-service/config/kb-service.toml /app/config/kb-service.toml

ENV RUST_LOG=info
EXPOSE 8092

ENTRYPOINT ["/app/kb-service"]
