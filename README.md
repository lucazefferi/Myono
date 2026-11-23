# Myono — AI Personal Training Coach

Myono (renamed on 9 November 2026: the Java package is `app.myono` since 12 November, and since 14 November the old name is gone from the code and the documents, except what the installed build still needs until the new one, such as the mobile bundle id `app.‹nome-di-prima›.mobile`; see `docs/lavoro/REBRANDING.md` §3.2) is a server-rendered training application that imports workout data, combines it with the
athlete's profile and goals, and uses that context for training analytics and an AI coach.

Current stack: Java 21 · Spring Boot 4 · Thymeleaf · PostgreSQL 16 · TimescaleDB · pgvector.
The application is deployed as a modular monolith: one application process and one database, with
no Redis or message broker required for the core product.

## Current product scope

The current implementation includes authentication and account controls, athlete profile and goals,
workouts from `.FIT` files, from the phone's health store (Apple Health, Health Connect), written by hand or read
from a photo, activity history, training/readiness analytics,
gym planning and tracking, nutrition features, a tap-only daily check-in for sleep, fatigue, DOMS,
stress and motivation, AI chat and memory, EN/IT localisation, security controls, metrics and
production deployment configuration.

Access is invite-only while Myono is in closed beta: anyone of 16 or older can register, but a new account
is created `PENDING` and cannot sign in until `users.account_status` is set to `ACTIVE`. The sign-up page
says so before the form, not only after it (since 27/09), and a pending account that signs in with the right
password is told it is waiting. An admin (`ADMIN_ACCOUNTS`) lets it in from the «Utenti» page of the side menu, which
also sets the plan of each account (since 22/11); see [`OPERAZIONI.md` §1.1](OPERAZIONI.md) for that and the SQL fallback.

Current production behaviour, including privacy/account controls, is documented in
[`OPERAZIONI.md`](OPERAZIONI.md). Myono does **not** expose a self-service synchronous ZIP export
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
explicit requests. It is off by default (`app.health.enabled=false`), and on in production since 19/10 (`application-prod.properties`) for the first
TestFlight testers, with signed-device validation still to run: there is no background sync and no route import. **The same pages open in an ordinary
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
docker run -d --name myono-db -p 127.0.0.1:5432:5432 \
  -e POSTGRES_DB=myono -e POSTGRES_USER=myono -e POSTGRES_PASSWORD=myono \
  -v myono_pgdata:/home/postgres/pgdata timescale/timescaledb-ha:pg16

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
created `PENDING` while Myono is in closed beta, locally as well. Let yourself in:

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

`mvn verify` also runs SpotBugs with Find Security Bugs, and since 13/11 it blocks: a finding is an `[ERROR] Medium: …` or
`[ERROR] High: …` line and a `BUILD FAILURE`. The 1,067 findings of the code before were closed that day (`docs/DECISIONI.md` 2026-11-13
(3)-(20)); a false alarm gets an exclusion in `spotbugs-exclude.xml` only with Luca's OK.

## Production deployment

See [`OPERAZIONI.md`](OPERAZIONI.md) for deployment, backups, Railway configuration and required
environment variables. Railway is the only supported deployment: it builds the `Dockerfile` and runs
it with `SPRING_PROFILES_ACTIVE=prod`.

The connection to an external workout service left the application on 2026-10-19 (`docs/DECISIONI.md`, 2026-10-19
(9)): no connection and no variables; since 2026-11-13 the workouts imported through it are deleted too.

Never commit real credentials. `.env.example` contains names and generation guidance only.

## Code organisation

The Java code uses a conventional layered package structure under `app.myono`:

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
- CSRF remains enabled for every browser/session-authenticated route.
- Passwords are BCrypt-hashed and password input is length-bounded.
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
