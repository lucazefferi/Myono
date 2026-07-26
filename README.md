# Koræi — AI Personal Training Coach

A digital endurance coach: it ingests workout data from wearables (`.FIT`
files), turns it into training-load analytics, and answers questions about it in
plain language — grounded strictly in the athlete's own data.

Built as a **modular monolith**: Java 21 · Spring Boot 3 · Thymeleaf ·
PostgreSQL 16 with TimescaleDB and pgvector. One deployable artifact, one
database, no accessory infrastructure.

> Full functional and technical specification: *MVP "AI Coach Personale" —
> Documento Funzionale e Tecnico v1.0*. Section references in the code
> (`spec §7.6`, `RF-01`, …) point at that document. Where the implementation
> departs from it, the reason is recorded in
> [docs/DECISIONS.md](docs/DECISIONS.md).

---

## Status

The specification lays out seven phases. Where we are:

| Phase | Scope | State |
|-------|-------|-------|
| **F0 — Foundations** | Build, CI, Docker, full database schema, security baseline, error handling, logging | ✅ done |
| **F1 — Identity** | Registration, login with throttling, athlete profile, password change, EN/IT localization | ✅ done |
| **F2 — Import** | `.FIT` upload, database-backed job queue, Garmin SDK parser, batch telemetry insert, deduplication, watchdog | ✅ done |
| F3 — Browsing | Activity list and detail, charts, HR zones, dashboard | ⏳ next |
| F4 — AI coach | Spring AI, tool calling, RAG memory, output sanitizing, cost caps | ⏳ |
| F5 — Hardening | GDPR export/delete, audit log, load tests, backup drill | ⏳ |
| F6 — Beta | Bug fixing, privacy policy, pilot onboarding | ⏳ |

`index.html` at the repository root is the original design mockup that the UI
follows (dark theme, neon pink/cyan accents).

---

## Running it locally

Requirements: JDK 21, Maven, Docker.

```bash
# 1. Start the database (same image as production)
docker compose -f compose.dev.yml up -d

# 2. Start the application
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

Open <http://localhost:8080>, create an account and sign in.

```bash
mvn verify     # unit + architecture + integration tests
```

Integration tests use Testcontainers and skip themselves automatically when
Docker is unavailable.

Per aggiungere import automatico, webhook e un comando **Sincronizza ora** senza
un aggregatore a pagamento, vedere il piano incrementale in
[docs/AUTOMATIC_SYNC.md](docs/AUTOMATIC_SYNC.md). La proposta parte da Strava,
riusa la coda e la deduplica esistenti e mantiene l'upload `.FIT` come fallback.
L'integrazione Strava si attiva in due metà indipendenti: con `STRAVA_CLIENT_ID`,
`STRAVA_CLIENT_SECRET` e `STRAVA_TOKEN_ENCRYPTION_KEY` l'atleta collega l'account
e usa «Sincronizza ora»; l'import automatico via webhook richiede in più
`STRAVA_WEBHOOK_VERIFY_TOKEN` e l'id della subscription restituito da Strava.
Senza nessuna delle due resta l'upload `.FIT`. Dettagli in `.env.example` e nella
sezione 7.7 di [DEPLOYMENT.md](DEPLOYMENT.md).

For production deployment — hosting options, required services, backups —
see **[DEPLOYMENT.md](DEPLOYMENT.md)**.

---

## How the code is organised

Packages follow business capabilities, not technical layers (`spec §4.3`), so
each module can later be extracted by moving a folder rather than untangling it:

```
app.koraei
├── common/      shared types: CurrentUser, ids, i18n, filters, error handling
├── auth/        security config, registration, login throttling, passwords
├── user/        athlete profile, preferences, (later) GDPR export and deletion
├── importer/    .FIT upload, job queue, parsing, telemetry ingestion
├── activity/    activity storage; queries and chart series               [F3]
├── analytics/   training load (TRIMP); period comparison and trends      [F3]
├── ai/          chat orchestration, tools, RAG memory                    [F4]
├── scheduler/   nightly insights, aggregate refresh, cleanup             [F4]
└── web/         dashboard and other MVC entry points
```

Boundaries are enforced by ArchUnit tests, not by convention alone: the web
layer is a leaf, entities never reach templates, and repositories stay inside
their module.

---

## Design decisions you should know before changing things

Each of these is deliberate and tested. Reversing one without reading the
reasoning will break an assumption somewhere else.

**The user id never comes from a request.** Not from a form, a query string, a
path or a payload — only from the security context, through
`CurrentUserProvider`. Multi-tenant leaks come from one forgotten filter, so the
strategy is to make the mistake hard to write rather than to rely on care
(`spec §7.6`).

**CSRF protection stays on for `/api/**`.** Those endpoints are called by the
browser with the session cookie, which makes them exactly as forgeable as a
form. "They're APIs" is only a reason to disable CSRF when authentication is
bearer-token based (`spec §7.4`).

**Sessions, not JWT.** Same-origin server-rendered frontend: a session cookie
gives instant revocation and native CSRF handling, with no token to store in the
browser. JWT becomes relevant if a separate SPA arrives (`spec §1.6`).

**Flyway owns the schema; Hibernate only validates it.** Hypertables, HNSW
indexes and continuous aggregates cannot be expressed by an ORM, and
`ddl-auto=update` is how environments quietly drift apart (`spec §6.7`).

**No CDN.** Every asset is served by the application, which is what allows a
Content-Security-Policy with no `unsafe-inline` — and keeps user IP addresses
from reaching third parties (`spec §5.2`).

**Uploading the same file twice is harmless.** Every job is keyed by the content
hash, so re-uploading is a no-op rather than a duplicate. That turns "did I
already import this?" from a question the user must answer into a property of the
system — and it is what will let provider webhooks, which guarantee at-least-once
delivery, reuse the same pipeline unchanged (`spec §16.1`).

**The work queue is a database table.** `import_jobs` with `FOR UPDATE SKIP
LOCKED` gives durability, natural backpressure and retries with no broker to
operate. A restart loses no work, and the same pattern already works for several
instances (`spec §8.2`).

**Passwords: length over composition.** Minimum 10 characters, a blocklist of
common passwords, no "must contain a symbol" rule. Composition rules produce
`Password1!` without adding entropy (NIST SP 800-63B, `spec §7.2`).

---

## Localization

The interface ships in **English and Italian**. Language is resolved in this
order: an explicit `?lang=` parameter, then the `LANG` cookie, then the browser
preference, then English. Signed-in athletes have a preference stored on their
account which is applied at every login, on any device.

All strings live in `messages.properties` / `messages_it.properties` — adding a
language never means touching a template.
