# Hybrx — AI Personal Training Coach

Hybrx is a server-rendered training application that imports workout data, combines it with the
athlete's profile and goals, and uses that context for training analytics and an AI coach.

Current stack: Java 21 · Spring Boot 4 · Thymeleaf · PostgreSQL 16 · TimescaleDB · pgvector.
The application is deployed as a modular monolith: one application process and one database, with
no Redis or message broker required for the core product.

## Current product scope

The current implementation includes authentication and account controls, athlete profile and goals,
`.FIT` import, Strava connection and automatic sync, activity history, training/readiness analytics,
gym planning and tracking, nutrition features, a tap-only daily check-in for sleep, fatigue, DOMS,
stress and motivation, AI chat and memory, EN/IT localisation, security controls, metrics and
production deployment configuration.

Access is invite-only while Hybrx is in closed beta: anyone of 16 or older can register, but a new account
is created `PENDING` and cannot sign in until `users.account_status` is set to `ACTIVE`. The sign-up page
says so before the form, not only after it (since 27/09), and a pending account that signs in with the right
password is told it is waiting. See [`OPERAZIONI.md` §1.1](OPERAZIONI.md) for how that is done.

Current production behaviour, including privacy/account controls, is documented in
[`OPERAZIONI.md`](OPERAZIONI.md). Hybrx does **not** expose a self-service synchronous ZIP export
endpoint. Account deletion and recorded-data reset remain self-service and password-confirmed;
access/portability requests are handled through the contact channel described in the privacy notice.

Every document, with its type and when it is updated, is listed in [`docs/README.md`](docs/README.md).
`docs/prodotto/SPECIFICA.md` and `docs/DECISIONI.md` contain design history as well as current
decisions. They are useful context, but a historical statement that a feature was implemented does
not override current code or `OPERAZIONI.md`; the dated files in `docs/archivio/` are snapshots and
say so at the top.

### Mobile health pilot

`mobile/` adds a Capacitor container that reuses this same server-rendered application and reads
daily steps plus summary-only workouts from Apple HealthKit or Android Health Connect, on separate
explicit requests. It is off by default (`HEALTH_SYNC_ENABLED=false`) pending signed-device
validation: there is no background sync and no route import. **The same pages open in an ordinary
browser show those sections as available in the app rather than hiding them**, because a feature
that simply is not there reads as a bug. See [mobile setup and release gates](docs/prodotto/APP-MOBILE.md).

## Running locally

Requirements: JDK 21, Maven and Docker.

```bash
# Configuration. Not optional: DB_URL, DB_USER and DB_PASSWORD have no default,
# so without this file the application stops during start-up.
cp .env.example .env

# Database, on the image production and the integration tests both use
# (TimescaleDB and pgvector in one official image)
docker run -d --name hybrx-db -p 127.0.0.1:5432:5432 \
  -e POSTGRES_DB=hybrx -e POSTGRES_USER=hybrx -e POSTGRES_PASSWORD=hybrx \
  -v hybrx_pgdata:/home/postgres/pgdata timescale/timescaledb-ha:pg16

# Application (the quotes are for PowerShell; harmless everywhere else)
mvn spring-boot:run "-Dspring-boot.run.profiles=local"
```

There is no Compose file: one container, started by hand, is the whole local topology.
Bound to `127.0.0.1` on purpose — `0.0.0.0` publishes the database to whatever network
the laptop is on, and Docker's own iptables rules step around the host firewall.

`.env` is read by the `local` profile and by nothing else — `application-local.properties`
imports it. Any other profile has to find the variables in the environment, and stops at
start-up when it does not, rather than running against a database nobody chose.

Open `http://localhost:8080` and register. **You will not be able to sign in yet** — every account is
created `PENDING` while Hybrx is in closed beta, locally as well. Let yourself in:

```sql
UPDATE users SET account_status = 'ACTIVE' WHERE email = 'you@example.com';
```

Run verification with:

```bash
mvn verify
```

`mvn test` needs no Docker. `mvn verify` adds the integration classes (every `*IT`) that start the database image
through Testcontainers, and **those skip themselves silently when no daemon is running** — which
takes with them the only check that the migrations apply and that one athlete cannot read another's
rows. A green `mvn verify` with Docker stopped is not the same green.

## Production deployment

See [`OPERAZIONI.md`](OPERAZIONI.md) for deployment, backups, Railway configuration and required
environment variables. Railway is the only supported deployment: it builds the `Dockerfile` and runs
it with `SPRING_PROFILES_ACTIVE=prod`.

Strava configuration is split deliberately:

- `STRAVA_CLIENT_ID`, `STRAVA_CLIENT_SECRET`, `STRAVA_TOKEN_ENCRYPTION_KEY` enable OAuth connection
  and manual sync;
- `STRAVA_WEBHOOK_VERIFY_TOKEN` plus the public application URL enable automatic webhook delivery.

Never commit real credentials. `.env.example` contains names and generation guidance only.

## Code organisation

The Java code uses a conventional layered package structure under `app.hybrx`:

```text
config/       application and security configuration
controller/   MVC and HTTP entry points
dto/          request/view/data-transfer records
exception/    error mapping
model/        persistent domain entities
repository/   database access
security/     authentication and authorization helpers
service/      application/business logic
util/         small shared utilities
```

Architecture tests enforce important boundaries, including tenant scoping and keeping request/web
objects out of business services where they do not belong.

## Security properties worth preserving

- The authenticated user id comes from the security context rather than a user-controlled request
  parameter.
- CSRF remains enabled for browser/session-authenticated application routes; provider callbacks are
  handled separately.
- Passwords are BCrypt-hashed and password input is length-bounded.
- Strava OAuth tokens are encrypted at rest with AES-GCM using an environment-supplied key.
- Flyway owns schema migrations; Hibernate validates rather than mutating production schema.
- Daily check-ins are scoped to the authenticated athlete and server-derived waking day; their
  subjective values remain separate from the objective load-readiness calculation.
- Uploaded files and images are validated/processed server-side rather than trusted by extension or
  browser MIME type alone.
- Security headers, throttling, stack-trace suppression and management-port separation are part of
  the production configuration.

## Localisation

The interface ships in English and Italian. User-facing application strings live in
`messages.properties` and `messages_it.properties`; legal notices are maintained as paired EN/IT
HTML documents because they need paragraph-level review rather than fragmented message keys.
