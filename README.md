# Hybrx — AI Personal Training Coach

Hybrx is a server-rendered training application that imports workout data, combines it with the
athlete's profile and goals, and uses that context for training analytics and an AI coach.

Current stack: Java 21 · Spring Boot 3 · Thymeleaf · PostgreSQL 16 · TimescaleDB · pgvector.
The application is deployed as a modular monolith: one application process and one database, with
no Redis or message broker required for the core product.

## Current product scope

The current implementation includes authentication and account controls, athlete profile and goals,
`.FIT` import, Strava connection and automatic sync, activity history, training/readiness analytics,
gym planning and tracking, nutrition features, a tap-only daily check-in for sleep, fatigue, DOMS,
stress and motivation, AI chat and memory, EN/IT localisation, security controls, metrics and
production deployment configuration.

Access is invite-only while Hybrx is in closed beta: registration always succeeds, but a new account
is created `PENDING` and cannot sign in until `users.account_status` is set to `ACTIVE`. See
[`DEPLOYMENT.md` §1.1](DEPLOYMENT.md) for how that is done.

Current production behaviour, including privacy/account controls, is documented in
[`DEPLOYMENT.md`](DEPLOYMENT.md). Hybrx does **not** expose a self-service synchronous ZIP export
endpoint. Account deletion and recorded-data reset remain self-service and password-confirmed;
access/portability requests are handled through the contact channel described in the privacy notice.

`docs/SPEC.md` and `docs/DECISIONS.md` contain design history as well as current decisions. They are
useful context, but a historical statement that a feature was implemented does not override current
code or `DEPLOYMENT.md`.

## Running locally

Requirements: JDK 21, Maven and Docker.

```bash
# Database with the extensions used by production
docker compose -f compose.dev.yml up -d

# Application
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

Open `http://localhost:8080`, create an account and sign in.

Run verification with:

```bash
mvn verify
```

Integration tests use Testcontainers and skip themselves automatically where Docker is unavailable.

## Production deployment

See [`DEPLOYMENT.md`](DEPLOYMENT.md) for deployment, backups, Railway/VPS configuration and required
environment variables.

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


### Mobile health pilot

`mobile/` adds a Capacitor container that reuses the server-rendered application and reads daily
steps plus summary-only workouts from Apple HealthKit or Android Health Connect on separate,
explicit requests. Both gates are off by default pending signed-device validation; there is no
background sync and no route import. See [mobile setup and release gates](docs/MOBILE.md) before
enabling `HEALTH_SYNC_ENABLED` and then `HEALTH_WORKOUTS_ENABLED`.
