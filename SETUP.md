# Developer Setup Guide

This guide takes you from a fresh laptop to a running Checkout service with PostgreSQL and Kafka, using Docker Compose. For an overview of what the service does, read [README.md](README.md).

**Conventions used in this guide**

- Commands marked `# host` run in your terminal on your own machine (WSL, Linux, macOS, or a Windows terminal). Everything here uses `bash` syntax. On Windows, run the commands in **WSL** (recommended) or Git Bash.
- Commands that use `docker compose exec ...` run a program **inside a container**. They are written as a single host command, and the part after the service name runs in the container.
- Text such as `<your-value>` is a placeholder. Replace it. Never paste real secrets into documents, chats, or commits.

## Table of contents

1. [Prerequisites](#1-prerequisites)
2. [Clone the repository](#2-clone-the-repository)
3. [Go to the project directory](#3-go-to-the-project-directory)
4. [Create the `.env` file](#4-create-the-env-file)
5. [Environment variables](#5-environment-variables)
6. [Build and start the application](#6-build-and-start-the-application)
7. [Verify the containers](#7-verify-the-containers)
8. [Check application logs](#8-check-application-logs)
9. [Verify Flyway migrations](#9-verify-flyway-migrations)
10. [Try the API](#10-try-the-api)
11. [Verify the Kafka event and outbox](#11-verify-the-kafka-event-and-outbox)
12. [Run the automated tests](#12-run-the-automated-tests)
13. [Stop and restart](#13-stop-and-restart)
14. [Troubleshooting](#14-troubleshooting)
15. [Manual replay of failed events](#manual-replay-of-failed-events)

## 1. Prerequisites

| Software | Needed for | Notes |
| --- | --- | --- |
| Git | Cloning | Any recent version |
| Docker Engine with the Compose plugin (v2) | Running the stack | Check with `docker compose version`. **Docker Desktop** on Windows or macOS includes it. On Linux or WSL you can install Docker Engine. |
| `curl` | Trying the API | Preinstalled on most systems |
| `openssl` (or Python 3) | Generating secrets | Preinstalled on most Linux, macOS and WSL systems |
| JDK 21 or later | **Only** for running tests outside Docker | Not needed to run the service. The Docker build uses its own JDK. |

On Windows, use **WSL 2** with Docker Desktop's WSL integration enabled (Docker Desktop → Settings → Resources → WSL integration), or Docker Engine installed inside WSL.

Check your tools:

```bash
# host
git --version
docker --version
docker compose version
```

Make sure Docker is running before you continue:

```bash
# host
docker info > /dev/null && echo "Docker is running"
```

## 2. Clone the repository

```bash
# host
git clone <repository-url>
```

Replace `<repository-url>` with the URL of this repository. In WSL, clone inside the Linux file system (for example `~/projects`) rather than under `/mnt/c/...`. It is much faster.

## 3. Go to the project directory

The Compose file, `Dockerfile` and `pom.xml` are in the `checkout` directory. Run all `docker compose` commands from there.

```bash
# host
cd <repository-folder>/checkout
ls
```

Expected: you see `compose.yaml`, `Dockerfile`, `.env.example`, `pom.xml`, `src`, `README.md`, `SETUP.md`.

## 4. Create the `.env` file

Docker Compose reads `.env` from this directory. The file is ignored by Git (`.gitignore`) and by Docker builds (`.dockerignore`). Never commit it.

```bash
# host
cp .env.example .env
```

### Generate `DB_PASSWORD` and `JWT_SECRET`

Generate two **different** random values. Hex strings are a good choice because they contain no characters that need quoting.

With `openssl` (Linux, macOS, WSL):

```bash
# host
openssl rand -hex 32   # use as DB_PASSWORD
openssl rand -hex 32   # use as JWT_SECRET
```

With Python 3:

```bash
# host
python3 -c "import secrets; print(secrets.token_hex(32))"
```

With Windows PowerShell (no `openssl`):

```powershell
$b = New-Object byte[] 32
[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
-join ($b | ForEach-Object { $_.ToString('x2') })
```

Each command prints 64 hexadecimal characters. The JWT secret must be at least 32 bytes; 64 characters satisfies this.

Open `.env` in an editor and replace the two placeholder values:

```dotenv
DB_PASSWORD=<paste-first-generated-value>
JWT_SECRET=<paste-second-generated-value>
JWT_ISSUER=https://checkout.local
JWT_ACCESS_TOKEN_TTL_SECONDS=900
CHECKOUT_PORT=8081
```

Rules for the values:

- No spaces and no quotes around the values.
- Do not reuse a password from anywhere else, and do not share `.env`.
- If a secret ever appears in a chat, screenshot or commit, treat it as leaked and replace it. (For `DB_PASSWORD`, see [change the password on an existing volume](#existing-docker-volume-keeps-an-older-database-password).)

## 5. Environment variables

### Set in `.env` (read by Compose)

| Variable | Default / example | Used by | Purpose |
| --- | --- | --- | --- |
| `DB_PASSWORD` | none, **required** | `postgres` (as `POSTGRES_PASSWORD`) and `checkout` (as `DB_PASSWORD`) | Password of the PostgreSQL role `checkout`. Compose stops with an error if it is not set. |
| `JWT_SECRET` | none, **required** | `checkout` (`security.jwt.secret`) | Key used to sign and verify HS256 access tokens. At least 32 bytes, otherwise the service fails at startup. |
| `JWT_ISSUER` | `https://checkout.local` | `checkout` | Issuer written into tokens and required when validating them. |
| `JWT_ACCESS_TOKEN_TTL_SECONDS` | `900` | `checkout` | Access token lifetime in seconds. |
| `CHECKOUT_PORT` | `8081` | Compose port mapping only | Host port mapped to the container's port 8081. Change it if 8081 is busy. |

### Set by `compose.yaml` (not in `.env`)

| Variable | Value | Purpose |
| --- | --- | --- |
| `DB_URL` | `jdbc:postgresql://postgres:5432/checkout` | JDBC URL used by the app. `postgres` is the Compose service name. |
| `DB_USERNAME` | `checkout` | Database role used by the app (also `POSTGRES_USER`). |
| `POSTGRES_DB` | `checkout` | Database created by the PostgreSQL image. |
| `KAFKA_BOOTSTRAP_SERVERS` | `kafka:9092` | Kafka address as seen from the `checkout` container. |
| `CHECKOUT_KAFKA_TOPIC` | `checkout-events` | Topic that receives `OrderRequested` events. |

### Application tuning (defaults live in `application.properties`)

These are **not** passed through by the supplied `compose.yaml`, so the container uses the defaults. To change one, add it to the `checkout` service's `environment:` list in `compose.yaml`, or use it when running the application outside Compose.

| Variable | Default | Purpose |
| --- | --- | --- |
| `OUTBOX_POLL_INTERVAL_MS` | 1000 | Delay between outbox polling runs |
| `OUTBOX_BATCH_SIZE` | 100 | Maximum events processed per run |
| `OUTBOX_SEND_TIMEOUT_MS` | 12000 | How long the app waits for one Kafka send (must exceed the delivery timeout) |
| `OUTBOX_RETRY_INITIAL_BACKOFF_MS` | 1000 | First retry delay |
| `OUTBOX_RETRY_MAX_BACKOFF_MS` | 300000 | Maximum retry delay |
| `OUTBOX_RETRY_MAX_ATTEMPTS` | 15 | Attempts before an event becomes `FAILED` |
| `OUTBOX_RETRY_MAX_CONSECUTIVE_FAILURES` | 3 | Retriable failures after which a batch stops |
| `OUTBOX_PUBLISHER_ENABLED` | `true` | Turns the polling job on or off |
| `KAFKA_PRODUCER_REQUEST_TIMEOUT_MS` | 5000 | Kafka `request.timeout.ms` |
| `KAFKA_PRODUCER_DELIVERY_TIMEOUT_MS` | 10000 | Kafka `delivery.timeout.ms` |
| `KAFKA_PRODUCER_MAX_BLOCK_MS` | 3000 | Kafka `max.block.ms` |
| `KAFKA_PRODUCER_RETRY_BACKOFF_MS` | 200 | Kafka `retry.backoff.ms` |
| `KAFKA_PRODUCER_RETRY_BACKOFF_MAX_MS` | 2000 | Kafka `retry.backoff.max.ms` |

Details of how these settings behave are in the README section [Kafka producer reliability](README.md#kafka-producer-reliability).

## 6. Build and start the application

From the `checkout` directory:

```bash
# host
docker compose config --quiet && echo "compose file and .env are valid"
docker compose up --build -d
```

- `docker compose config --quiet` fails with a clear message if `DB_PASSWORD` or `JWT_SECRET` is missing.
- `--build` builds the Checkout image from the `Dockerfile` (Maven build inside Docker). The first build downloads dependencies and can take several minutes.
- `-d` runs the containers in the background.

Startup order is enforced: `checkout` waits until `postgres` and `kafka` report healthy.

## 7. Verify the containers

```bash
# host
docker compose ps
```

Expected (names and timings vary):

```text
NAME                IMAGE                  SERVICE    STATUS                    PORTS
checkout-checkout-1 checkout-checkout      checkout   Up 30 seconds             0.0.0.0:8081->8081/tcp
checkout-kafka-1    apache/kafka:4.1.1     kafka      Up 45 seconds (healthy)
checkout-postgres-1 postgres:17-alpine     postgres   Up 45 seconds (healthy)
```

- `postgres` and `kafka` should say `(healthy)`. Checkout has no health check, so it shows only `Up`.
- Only Checkout publishes a port to your machine. PostgreSQL and Kafka are reachable only from inside the Compose network, so use `docker compose exec` to talk to them.
- If a service is `Exited` or restarting, go to [Troubleshooting](#14-troubleshooting).

Quick check that the service answers (an unauthenticated request returns `401`, which proves the app is up):

```bash
# host
curl -s -o /dev/null -w "%{http_code}\n" http://localhost:8081/api/cart
```

Expected: `401`.

## 8. Check application logs

```bash
# host
docker compose logs --tail=100 checkout     # last 100 lines
docker compose logs -f checkout             # follow (Ctrl+C to stop following)
docker compose logs -f kafka                # Kafka broker logs
docker compose logs -f postgres             # PostgreSQL logs
```

A healthy start contains lines similar to:

```text
Successfully applied 2 migrations to schema "public", now at version v2
Tomcat started on port 8081 (http)
Started CheckoutApplication in ... seconds
```

Outbox warnings such as `Outbox event ... publish attempt N failed; next attempt at ...` mean Kafka could not be reached and a retry is scheduled. See [Kafka problems](#kafka-connection-or-startup-problems).

## 9. Verify Flyway migrations

Flyway applies `V1__create_checkout_schema.sql` and `V2__outbox_retry.sql` automatically at startup. To confirm (this runs `psql` **inside the postgres container**):

```bash
# host (runs psql inside the postgres container)
docker compose exec postgres psql -U checkout -d checkout \
  -c "SELECT installed_rank, version, description, success FROM flyway_schema_history ORDER BY installed_rank;"
```

Expected:

```text
 installed_rank | version |       description        | success
----------------+---------+--------------------------+---------
              1 | 1       | create checkout schema   | t
              2 | 2       | outbox retry             | t
```

List the tables and check the V2 columns:

```bash
# host (runs psql inside the postgres container)
docker compose exec postgres psql -U checkout -d checkout -c "\dt"
docker compose exec postgres psql -U checkout -d checkout -c "\d outbox_events"
```

`outbox_events` should include `attempts`, `next_attempt_at`, `last_attempt_at` and `last_error`.

## 10. Try the API

All examples use `http://localhost:8081`. If you changed `CHECKOUT_PORT`, use that port. Request bodies match the DTOs in the code. The full route list is in the README [API reference](README.md#api-reference).

### Register (public)

The password must be at least 12 characters.

```bash
# host
curl -s -X POST http://localhost:8081/api/auth/register \
  -H 'Content-Type: application/json' \
  -d '{"email":"shopper@example.com","password":"LocalTestPassword123!"}'
```

Expected: HTTP 201 and

```json
{"user":{"id":"<uuid>","email":"shopper@example.com"},"accessToken":"<jwt>","tokenType":"Bearer","expiresInSeconds":900}
```

Registering the same email again returns `409` with `{"code":"email_already_registered",...}`. Use login instead.

### Log in and store the token

`jq` is not required. This `sed` command extracts the token:

```bash
# host
TOKEN=$(curl -s -X POST http://localhost:8081/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"shopper@example.com","password":"LocalTestPassword123!"}' \
  | sed -E 's/.*"accessToken":"([^"]+)".*/\1/')
echo "${TOKEN:0:20}..."
```

The `TOKEN` variable only exists in this terminal session. The token expires after 900 seconds by default; log in again when requests return `401`.

### Current user

```bash
# host
curl -s http://localhost:8081/api/auth/me -H "Authorization: Bearer $TOKEN"
```

### Add items to the cart

`PUT /api/cart/items/{sku}` sets the quantity to the given value and creates the active cart if needed:

```bash
# host
curl -s -X PUT http://localhost:8081/api/cart/items/SKU-123 \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"quantity":3}'
```

Expected:

```json
{"id":"<cart-uuid>","status":"ACTIVE","items":[{"sku":"SKU-123","quantity":3}]}
```

Other cart operations:

```bash
# host
curl -s http://localhost:8081/api/cart -H "Authorization: Bearer $TOKEN"                                    # active cart
curl -s -X POST http://localhost:8081/api/cart/items/SKU-123/increment -H "Authorization: Bearer $TOKEN"    # +1
curl -s -X POST http://localhost:8081/api/cart/items/SKU-123/decrement -H "Authorization: Bearer $TOKEN"    # -1
curl -s -X DELETE http://localhost:8081/api/cart/items/SKU-123 -H "Authorization: Bearer $TOKEN"            # remove line (204)
curl -s -X DELETE http://localhost:8081/api/cart/items -H "Authorization: Bearer $TOKEN"                    # clear cart (204)
curl -s "http://localhost:8081/api/carts?page=0&size=20" -H "Authorization: Bearer $TOKEN"                  # cart history
```

### Submit the checkout

First read the cart id, then submit it:

```bash
# host
CART_ID=$(curl -s http://localhost:8081/api/cart -H "Authorization: Bearer $TOKEN" \
  | sed -E 's/^\{"id":"([^"]+)".*/\1/')
echo "$CART_ID"

curl -s -X POST http://localhost:8081/api/checkouts \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d "{\"cartId\":\"$CART_ID\"}"
```

Expected:

```json
{"id":"<checkout-uuid>","sourceCartId":"<cart-uuid>","status":"SUBMITTED","createdAt":"2026-01-01T12:00:00.000000Z","items":[{"sku":"SKU-123","quantity":3}]}
```

Submitting the same cart again returns the same checkout session and does not create another event. An empty cart returns `409 empty_cart`.

### Read a checkout

```bash
# host
CHECKOUT_ID=<checkout-uuid-from-previous-response>
curl -s http://localhost:8081/api/checkouts/$CHECKOUT_ID -H "Authorization: Bearer $TOKEN"
```

Postman users can import `postman/checkout-local.postman_collection.json`.

## 11. Verify the Kafka event and outbox

After a checkout, the outbox poller publishes within about a second.

Check the outbox row (runs inside the postgres container):

```bash
# host (runs psql inside the postgres container)
docker compose exec postgres psql -U checkout -d checkout \
  -c "SELECT event_id, status, attempts, next_attempt_at, last_error FROM outbox_events ORDER BY created_at DESC LIMIT 5;"
```

Expected: `status` is `PUBLISHED`, `attempts` is `1` and `last_error` is empty.

Read the message from Kafka (runs the console consumer inside the kafka container):

```bash
# host (runs the consumer inside the kafka container)
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 --topic checkout-events \
  --from-beginning --max-messages 1 --timeout-ms 10000
```

Expected: one JSON line with `eventType":"OrderRequested"`, then `Processed a total of 1 messages`.

List topics:

```bash
# host (runs inside the kafka container)
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --list
```

## 12. Run the automated tests

Tests run on your machine with Maven, not inside Compose. You need **JDK 21 or later** and `JAVA_HOME` set.

Check Java:

```bash
# host
java -version
echo "$JAVA_HOME"
```

If Java is missing, in WSL/Ubuntu:

```bash
# host
sudo apt update && sudo apt install -y openjdk-21-jdk
export JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$(which java)")")")"
```

Add the `export` line to `~/.bashrc` to keep it. Then run the tests from the `checkout` directory:

```bash
# host (macOS, Linux, WSL)
./mvnw test
```

```powershell
# host (Windows PowerShell)
.\mvnw.cmd test
```

Expected summary (with Docker running, the 3 Testcontainers tests run too):

```text
Tests run: 42, Failures: 0, Errors: 0, Skipped: 3     # Docker not available: 3 skipped
Tests run: 42, Failures: 0, Errors: 0, Skipped: 0     # Docker available (expected)
BUILD SUCCESS
```

The first line was observed in a run without Docker. The second is the expected result when Docker is available; it has not been verified in this repository's environment. `DatabaseMigrationTests` and `CheckoutFlowIntegrationTests` start a temporary `postgres:17-alpine` container through Testcontainers and are skipped automatically without Docker. Stack traces about "Could not find a valid Docker environment" in the output are expected in that case.

Run one test class:

```bash
# host
./mvnw test -Dtest=OutboxEventPublisherTests
```

Tests never use your `.env` and do not touch your Compose database.

## 13. Stop and restart

| Goal | Command (run on the host in `checkout/`) | Data |
| --- | --- | --- |
| Stop and remove containers, **keep data** | `docker compose down` | Kept |
| Stop without removing containers | `docker compose stop` | Kept |
| Start again (no rebuild) | `docker compose up -d` | Kept |
| Rebuild after code changes | `docker compose up --build -d` | Kept |
| Rebuild only Checkout | `docker compose up --build -d checkout` | Kept |
| Apply a changed `.env` | `docker compose up -d` | Kept |
| **Delete everything including data** | `docker compose down -v` | **Deleted** |

Notes:

- `docker compose restart` does **not** re-read `.env`. After editing `.env`, use `docker compose up -d` so changed containers are recreated.
- `docker compose down -v` deletes the named volumes `postgres-data` and `kafka-data`. That removes all users, carts, checkouts, outbox rows and Kafka messages. Do not use it casually.

## 14. Troubleshooting

First, always look at the status and the logs:

```bash
# host
docker compose ps -a
docker compose logs --tail=100 checkout
```

### PostgreSQL password authentication failure

Symptom (in the Checkout logs, or in the Postgres logs):

```text
FATAL: password authentication failed for user "checkout"
HikariPool-1 - Exception during pool initialization
FlywayException: Unable to obtain connection from database
```

Most likely cause: the password in `.env` does not match the password stored in the database. See the next section.

### Existing Docker volume keeps an older database password

PostgreSQL applies `POSTGRES_PASSWORD` **only when it initializes an empty data directory**. The password is then stored inside the `postgres-data` volume. If you later change `DB_PASSWORD` in `.env` (or create `.env` with a new value after a first run), the new value is passed to the Checkout container, but the role inside the existing database still has the **old** password. The two no longer match, so logins fail.

Confirm the volume exists:

```bash
# host
docker volume ls | grep postgres-data
```

**Safe fix, no data lost.** Change the role's password inside the running database so it matches `.env`. The `psql` command inside the container connects over the local socket, which the official image trusts, so it works even if you no longer know the old password.

1. Start only PostgreSQL:

   ```bash
   # host
   docker compose up -d postgres
   ```

2. Open `psql` inside the container and set the password interactively. `\password` does not echo what you type and does not put it in the shell history. Type exactly the `DB_PASSWORD` value from `.env`:

   ```bash
   # host, then the prompt is psql inside the postgres container
   docker compose exec postgres psql -U checkout -d checkout
   ```

   ```text
   checkout=# \password checkout
   Enter new password for user "checkout":
   Enter it again:
   checkout=# \q
   ```

   Alternative, one command that reads the value from `.env` (works for the hex values generated above; do not use it if the password contains a single quote). It briefly exposes the value in the host process list, so use it only on a personal development machine:

   ```bash
   # host
   set -a; . ./.env; set +a
   docker compose exec -T postgres psql -U checkout -d checkout \
     -c "ALTER ROLE checkout WITH PASSWORD '$DB_PASSWORD';"
   ```

   Expected output: `ALTER ROLE`.

3. Recreate Checkout so it uses the matching password:

   ```bash
   # host
   docker compose up -d checkout
   docker compose logs --tail=50 checkout
   ```

   The logs should show the Flyway message and `Started CheckoutApplication`.

If you would rather keep the old password, put the old value back into `.env` and run `docker compose up -d`.

**Last resort (destroys data).** `docker compose down -v` deletes the PostgreSQL **and Kafka** volumes. Use it only when the local data is disposable, and never against data you need. After it, the next `docker compose up --build -d` initializes a fresh database with the password from `.env`.

Changing `JWT_SECRET` does **not** affect the database. It only invalidates tokens that were already issued.

### Docker permission issues in WSL / Linux

Symptom:

```text
permission denied while trying to connect to the Docker daemon socket at unix:///var/run/docker.sock
```

or `Cannot connect to the Docker daemon`.

Fixes:

- **Docker Desktop on Windows:** make sure Docker Desktop is running and WSL integration is enabled for your distribution (Docker Desktop → Settings → Resources → WSL integration), then open a new WSL terminal.
- **Docker Engine installed in WSL/Linux:** start the daemon (`sudo service docker start` in WSL, or `sudo systemctl start docker` on systemd distributions), then allow your user to use it:

  ```bash
  # host
  sudo usermod -aG docker "$USER"
  newgrp docker          # or close and reopen the terminal
  docker info
  ```

  Avoid running everything with `sudo`; files and volumes can end up with the wrong owner.
- `docker compose` not found: install the Docker Compose v2 plugin. The old `docker-compose` (v1) command is not tested with this project.

### Port conflicts

Symptom: `Bind for 0.0.0.0:8081 failed: port is already allocated` or `address already in use`.

Only the Checkout port is published to the host. Find what uses it:

```bash
# host (Linux / WSL)
ss -ltnp | grep 8081
```

```powershell
# host (Windows PowerShell)
Get-NetTCPConnection -LocalPort 8081 | Select-Object LocalAddress, State, OwningProcess
```

Fix: stop the other program, or choose another host port. Set `CHECKOUT_PORT=8082` in `.env`, run `docker compose up -d`, and use `http://localhost:8082` in the API examples. The container itself keeps listening on 8081.

### Kafka connection or startup problems

| Symptom | Cause and fix |
| --- | --- |
| `kafka` stays `starting` or `unhealthy` | Read `docker compose logs kafka`. Give Docker enough memory (Docker Desktop → Settings → Resources). Wait up to about two minutes (the health check retries 12 times, every 10 seconds). |
| `checkout` never starts, `dependency failed to start: container ... is unhealthy` | A dependency is not healthy. Run `docker compose ps -a` and check the logs of the failing service. |
| Console consumer prints `UNKNOWN_TOPIC_OR_PARTITION` | The topic is auto-created when the first event is published. Submit a checkout first, then run the consumer again. |
| Outbox row stays `PENDING` and Checkout logs `Outbox event ... publish attempt N failed` | Kafka cannot be reached or the send failed. Read `last_error` and `attempts` with the SQL in [step 11](#11-verify-the-kafka-event-and-outbox) and the Kafka logs. Retries use backoff (1 s up to 300 s), so the next attempt can be minutes away. Starting Kafka makes the next due attempt succeed. |
| Outbox row is `FAILED` | A non-retriable error occurred, or 15 attempts were used. Read `last_error`, fix the cause, then [replay](#manual-replay-of-failed-events). |
| `localhost:9092` refuses connections from the host | Expected. The Kafka port is not published and the broker advertises `kafka:9092`. Use `docker compose exec kafka ...` as shown above. |
| `Failed to construct kafka producer` | Check the Checkout logs for the cause. Make sure the image was rebuilt after code or dependency changes (`docker compose up --build -d`). |

### Application startup failures

| Symptom | Cause and fix |
| --- | --- |
| `required variable DB_PASSWORD is missing a value: Set DB_PASSWORD in .env` (same for `JWT_SECRET`) | `.env` is missing, empty, or in the wrong directory. Run Compose from the `checkout` directory and check `.env`. |
| `JWT_SECRET must contain at least 32 UTF-8 bytes.` | Generate a longer secret ([step 4](#4-create-the-env-file)) and run `docker compose up -d`. |
| Hikari or Flyway connection errors, `password authentication failed` | See [PostgreSQL password authentication failure](#postgresql-password-authentication-failure). |
| `Schema-validation: missing column ...` | The database schema does not match the code. Check [step 9](#9-verify-flyway-migrations). A volume created by an older build is migrated automatically by Flyway at startup; if it fails, read the Flyway error in the logs. |
| Image build fails while downloading Maven dependencies | Check your network or proxy and retry `docker compose up --build -d`. |
| `docker compose ps` shows `checkout` restarting | The container has `restart: unless-stopped`. Read `docker compose logs --tail=100 checkout` for the first error. |
| API returns `401` | The token is missing, empty (the `TOKEN` variable was not set), expired (default 900 s), or created with a different `JWT_SECRET` or `JWT_ISSUER`. Log in again. |
| API returns `400 invalid_request` on register | The email is not valid or the password is shorter than 12 characters. |
| `./mvnw test` says `JAVA_HOME ... not defined correctly` | Install JDK 21 and set `JAVA_HOME` ([step 12](#12-run-the-automated-tests)). |

## Manual replay of failed events

Events in `FAILED` status are never retried automatically. After fixing the cause, inspect and replay them (runs inside the postgres container):

```bash
# host (runs psql inside the postgres container)
docker compose exec postgres psql -U checkout -d checkout \
  -c "SELECT event_id, attempts, last_attempt_at, last_error FROM outbox_events WHERE status = 'FAILED';"
```

Replay all failed events, or a single one:

```bash
# host (runs psql inside the postgres container)
docker compose exec postgres psql -U checkout -d checkout -c \
  "UPDATE outbox_events SET status='PENDING', attempts=0, next_attempt_at=now(), last_error=NULL WHERE status='FAILED';"

docker compose exec postgres psql -U checkout -d checkout -c \
  "UPDATE outbox_events SET status='PENDING', attempts=0, next_attempt_at=now(), last_error=NULL WHERE status='FAILED' AND event_id='<event-uuid>';"
```

The next polling run publishes them. A replay can produce a duplicate message, so consumers must deduplicate by `eventId`.
