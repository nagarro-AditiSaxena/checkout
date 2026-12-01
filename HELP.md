# Checkout Service
## Summary

Run the Checkout service and its PostgreSQL database with Docker Compose. Compose starts only these two containers.

## Start

1. Start Docker Desktop or another Docker engine.
2. Copy `.env.example` to `.env`.
3. Replace `DB_PASSWORD` and `JWT_SECRET`. Use new local values. The JWT secret must contain at least 32 bytes. Do not commit `.env`.
4. Run `docker compose up --build -d`.
5. View status with `docker compose ps`.

The service listens on port `8081` by default. Change `CHECKOUT_PORT` in `.env` to use another host port.

## Logs and stop

- Follow service logs: `docker compose logs -f checkout`
- Stop containers and keep database data: `docker compose down`
- Stop containers and delete database data: `docker compose down -v`

The last command deletes the local PostgreSQL volume and all Checkout data.

## Run tests without containers

Run `./mvnw test` on macOS/Linux or `./mvnw.cmd test` on Windows. PostgreSQL integration tests use Testcontainers. They are skipped when Docker is not available.

