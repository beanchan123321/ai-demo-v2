FROM rust:1.83-bookworm AS builder

WORKDIR /app/rust
COPY Cargo.toml ./
COPY crates crates
COPY domains domains
COPY apps apps

RUN cargo build --release -p data-bi-app

FROM debian:bookworm-slim AS runtime

RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates libssl3 && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY --from=builder /app/rust/target/release/data-bi /app/data-bi
COPY --from=builder /app/rust/apps/data-bi/config/data-bi.toml /app/config/data-bi.toml

ENV RUST_LOG=info
EXPOSE 9086

ENTRYPOINT ["/app/data-bi"]
