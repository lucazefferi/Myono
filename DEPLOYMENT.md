# Deployment guide

This is the authoritative guide for running Hybrx in production. It covers current product behaviour,
privacy/account controls, infrastructure, backups, Railway configuration, verification and
provider integrations.

Historical documents under `docs/` may describe features that existed earlier or design decisions
that were later changed. When a historical statement conflicts with current code or this guide, the
current code and this guide describe the production build.

---

## 1. Current production scope

Hybrx is a server-rendered Java 21 / Spring Boot application backed by PostgreSQL with TimescaleDB
and pgvector. The production application includes authentication, athlete profile and goals, `.FIT`
import, Strava sync, activity history, training/readiness analytics, gym planning/tracking, nutrition,
AI chat and memory, EN/IT localisation, metrics and account controls.

### 1.1 Account and privacy controls

**Registration always succeeds; signing in does not.** Every new account is created `PENDING` and
cannot sign in until somebody sets `users.account_status` to `ACTIVE`. Today that is a manual step:

```sql
-- who is waiting
SELECT email, account_status, created_at FROM users WHERE account_status = 'PENDING';

-- let one in
UPDATE users SET account_status = 'ACTIVE' WHERE email = 'someone@example.com';
```

The value is case-sensitive and constrained to `PENDING`, `ACTIVE`, `SUSPENDED`. Anything the
application does not recognise is read as `PENDING`, so a hand-edited row fails closed rather than
open. `SUSPENDED` is the deliberate lock-out and is not undone by waiting. The column replaced
`users.enabled` in migration `V70`; when email confirmation arrives it will be the link in the email
that writes `ACTIVE`, and nothing around it has to change.

Hybrx does **not** expose a synchronous self-service ZIP export endpoint. The former
`POST /privacy/export` route and ZIP-generation code were removed because a very large account should
not be able to turn a single browser request into an unbounded database, memory and filesystem job.

The following self-service controls remain:

- delete the account and its stored data after password confirmation;
- erase recorded history while keeping the account/profile after password confirmation. As of
  2026-09-02 this clears fifteen tables, the weight log and the planned/proposed week among
  them; what it deliberately keeps is the AI spending ledger, the profile photo, goals,
  disciplines and the Strava link, each for a reason stated in `AccountResetRepository`;
- delete individual activities and AI-memory notes through their normal product controls.

Removing the ZIP button does not remove an individual's legal rights. Requests for access or data
portability are handled operationally through the contact channel stated in the privacy notice and
within the applicable legal deadlines.

**Before public registration is opened**, the privacy notice must contain real controller/contact
information. Placeholder company/contact details are not production-ready. As of 2026-08-31 the
notices name the controller as the team that runs Hybrx, in Italy, with `info@hybrx.it` as the
contact route, and state that the legal name, registered office and VAT number will appear there
once Hybrx is a company. That is what has to be revisited at incorporation.

Current product, deployment and marketing copy must not claim that users can download a ZIP archive
inside the application.

---

## 2. What production needs

At minimum:

| Service | Why |
| --- | --- |
| Java application container | Runs Hybrx |
| PostgreSQL with TimescaleDB + pgvector | Primary data, telemetry and vector memory |
| Persistent storage mounted at `/data/fit` | Original uploaded `.FIT` files |
| HTTPS/public domain | Secure browser sessions and OAuth callbacks |
| Off-site backups | Database + original `.FIT` recovery |
| OpenAI API key | Required for AI-backed coach/photo features |

You do **not** need Redis, a message broker, Kubernetes or a separate frontend runtime for the core
application.

The application is intentionally a modular monolith: one application process and one database are the
normal starting topology.

---

## 3. There is one deployment path, and it is Railway

**Removed on 2026-09-17: the VPS topology and both Compose files.** `compose.yml` (Caddy, app, db),
`compose.dev.yml` (the development database) and `deploy/Caddyfile` are gone, and so is this section's
former content — server preparation, DNS, `git clone` into `/opt/hybrx`, `docker compose up -d --build`.

The reason is not that it did not work. It is that it was a second production topology nobody was
running: two sets of instructions to keep true, two places for a setting to be right in one and stale
in the other, and a security finding (`M-12`, a development database published on `0.0.0.0` with
credentials committed to the repository) that existed only because the unused half was there to
contain it. On a project operated by one person, the guide that describes a deployment nobody performs
is the guide that is wrong when somebody finally performs it.

**Docker did not go away, and could not.** Railway builds the `Dockerfile`; the integration tests need
a daemon for the TimescaleDB image. What went away is Compose.

Read **§6** for the deployment, and **§5** for running on your own machine. Section numbers below are
unchanged on purpose — the cross-references into this file from `.env.example`, `docs/` and the audit
all point at numbers, and renumbering would have broken every one of them silently.

If the VPS path is ever wanted back, it is in the history rather than lost: `git show 7048b5e:compose.yml`.

## Memory, and why the JVM has an explicit -Xmx

`JAVA_TOOL_OPTIONS` in the `Dockerfile` pins the heap at **512 MB** rather than a percentage of the
container. The percentage looks like the right answer — it is the container-aware one — and it has a
fault that cost real money: it ties the heap to a number that is changed somewhere else. With
`MaxRAMPercentage=55` on an 8 GB container the JVM was entitled to 4.4 GB, and when the container
limit went from 8 GB to 4 GB the heap halved without anyone touching a line of code.

Railway bills memory **actually occupied**, not the limit, so that ceiling is the bill: mid-month,
with one active user, $3.96 of a $4.14 invoice was memory.

**Two settings, two places, and they are related:**

| what | where | value |
|---|---|---|
| how much the JVM may take | `Dockerfile`, `JAVA_TOOL_OPTIONS` | `-Xmx512m` |
| how much the container may take | Railway → service → limits | 2 GB |

**The container limit is not the saving, and it is worth being clear about which of the two is.**
The `-Xmx` is: it is what the JVM actually occupies, and occupancy is what is billed. The container
limit is a ceiling — lowering it does not by itself remove a byte from the invoice, it only decides
at what point the process is killed. That is why it is set *generously* rather than tightly: 2 GB
against a 512 MB heap. Metaspace, thread stacks, native buffers and the code cache live **outside**
the heap and no `-Xmx` governs them, and a 25 MB photo upload or a large FIT import passes through
them; a 1 GB ceiling would be close enough to turn one of those into an OOM kill that looks exactly
like a leak and is not one. Four times the heap is far enough away to be quiet, and near enough that
a genuine runaway still stops.

`-XX:G1PeriodicGCInterval=300000` matters more here than it looks: the application is idle for most
of the day, and without a periodic GC, G1 never gets the chance to hand the heap back to the OS.
`-XX:+ExitOnOutOfMemoryError` makes a too-small heap loud — a container that dies and restarts beats
a live application that has stopped answering.

**When to raise it.** Not when the bill grows — when responses slow or memory sits steadily above
about 75% of the ceiling. Memory here is mostly a fixed cost: the JVM, Tomcat, a pool fixed at 10 and
bounded caches do not grow with the number of athletes. What grows per athlete is the AI spend, which
is not on this invoice.

Flyway owns schema migrations. Hibernate validates the schema rather than mutating it automatically.
Do not edit a migration that has already shipped; add a new forward migration.

**`V78__athlete_event_sport.sql`** adds a nullable `athlete_events.sport`. Nothing to do at deploy
time. Null is a real value here and not a gap to backfill: only a race, a test and a return to
training have a discipline — an operation does not, and "something else" cannot be known — and rows
written before the column existed stay null because nobody can guess for them. They are corrected
from the form on the home page.

**`V77__athlete_events.sql`** adds `athlete_events` — the dates an athlete marks: a race, a timed
test, coming back after a break, an operation. Nothing to do at deploy time: it creates an empty
table and touches no existing row. Two things worth knowing. It cascades from `users`, so account
deletion still removes everything, and it is in the list `AccountResetRepository` clears, so "start
again" empties it too. And it exists because a date written inside a note is right for one day only:
the coach read a note saying *"oggi ho una gara da 5 km"* two days later and wrote about *"the 5k
race coming up"* the day **after** the race. The days are now counted in Java and the direction of
time is spelled out in the prompt.

**`V76__why_the_session_was_skipped.sql`** adds `planned_sessions.skip_reason` — a nullable column
plus a CHECK constraint, nothing to do at deploy time. It records the category an athlete picks when
asked why a planned session did not happen; the free text they write goes into their notes
(`ai_memory`), not here.

**`V75__week_targets_are_not_retroactive.sql`** adds `week_targets`. Nothing to do at deploy time —
it creates an empty table and no existing row is touched — but it is worth knowing what it is for:
the weekly targets in force at the start of a week, written only when an athlete *changes* their
targets while that week is running. No row for a week means nobody changed anything that week, and
the current values are the ones it is judged against. So the table stays empty for most accounts,
and an empty table here is the healthy state, not a sign the feature is not working.

---

## 4. Backups and recovery

A production deployment is not ready for real user data until backup **and restore** have been tested.
Back up both the database and the original `.FIT` storage.

Example database dump. The connection string is the Postgres service's own, read from Railway rather
than typed here — it rotates, and a copy in a crontab is a credential nobody remembers having made:

```bash
30 2 * * * pg_dump -Fc "$HYBRX_DATABASE_URL" > /backups/hybrx-$(date +\%F).dump
```

Copy backups off the machine that made them. A backup on the same disk as the database does not
protect against disk or server loss, and one that only ever lived on the deploy host does not protect
against losing the host.

Test restoring regularly, for example into a disposable database:

```bash
pg_restore -d "$HYBRX_TEST_DATABASE_URL" --clean < backup.dump
```

Also back up the platform volume mounted at `/data/fit`. It contains the original uploaded `.FIT`
source files; losing it can leave database summaries intact while removing the source material needed
for reprocessing/recovery.

> **2026-09-17.** These two commands used to run through `docker compose exec -T db` against a VPS
> that no longer exists. A backup procedure that names a container nobody runs is worse than none: it
> reads like a solved problem.

---

## 5. Local development and verification

```bash
cp .env.example .env

docker run -d --name hybrx-db -p 127.0.0.1:5432:5432 \
  -e POSTGRES_DB=hybrx -e POSTGRES_USER=hybrx -e POSTGRES_PASSWORD=hybrx \
  -v hybrx_pgdata:/home/postgres/pgdata timescale/timescaledb-ha:pg16

mvn spring-boot:run "-Dspring-boot.run.profiles=local"
```

The app is available at `http://localhost:8080`. Stop and start the database with
`docker stop hybrx-db` / `docker start hybrx-db`; the data is in the named volume and survives both.

**`127.0.0.1:` in front of the port is not decoration.** `-p 5432:5432` binds every interface, and
Docker writes its own iptables rules ahead of the host firewall, so the database would be reachable
by anyone on the same network — a coffee-shop network included — with the credentials printed above.
That was finding `M-12` of the September 2026 audit, against the Compose file this command replaced.

**`.env` is read, and only under the `local` profile.** `application-local.properties` imports it
with `spring.config.import=file:.env[.properties]`. This guide said the opposite until 2026-09-17
("`.env` is a Docker Compose feature and is not automatically read by a Maven-launched Spring Boot
process") and told you to export keys into the shell; that was true then and is false now.

Two consequences worth knowing:

- The import is **not** marked `optional:`, so a missing `.env` stops the application under an
  `APPLICATION FAILED TO START` banner with `Config data resource 'file [.env]' via location
  'file:.env[.properties]' does not exist` — which names the file. Left optional, the same mistake
  surfaced as `'url' must start with "jdbc"` from Hikari, which names nothing: the binder leaves a
  placeholder it cannot resolve as literal text rather than failing on it.
- `DB_URL`, `DB_USER` and `DB_PASSWORD` have no defaults. Start any profile other than `local`
  without them in the real environment and the application stops during start-up. That is deliberate:
  the old default pointed at `localhost:5432`, which let a wrong profile come up against whatever
  database happened to be there.

Run verification with:

```bash
mvn verify
```

`mvn test` needs no Docker. `mvn verify` adds six integration classes — `SchemaMigrationIT`,
`WebSecurityIT`, `ActivityIsolationIT`, `ImportPipelineIT`, `MemoryPersistenceFlowIT`,
`RegistrationIT` — which start the TimescaleDB image through Testcontainers. **Without a running
daemon they skip themselves silently**, and what goes with them is the only check that the migrations
apply and that an athlete cannot read another athlete's rows. CI runs `mvn -B verify` on every push,
so the cover is not lost, only moved to after the push. With `ddl-auto=validate`, a migration that is
wrong is not a red test — it is an application that will not boot.

---

## 6. Railway deployment

Railway can run the application container, but the database must provide **both TimescaleDB and
pgvector**. A plain PostgreSQL service is not sufficient for the current migrations.

### 6.1 Database

Use a PostgreSQL image/service that already includes both extensions. Migration `V1__init.sql`
requires TimescaleDB primitives, and later schema uses pgvector.

### 6.2 Persistent volume

Railway application filesystems are ephemeral across redeploys. Mount a persistent volume at:

```text
/data/fit
```

Without it, uploaded `.FIT` files can disappear while the database and activity summaries continue to
look healthy.

### 6.3 Application variables

Typical Railway application variables:

| Variable | Value / purpose |
| --- | --- |
| `DB_URL` | `jdbc:postgresql://${{Postgres.PGHOST}}:${{Postgres.PGPORT}}/${{Postgres.PGDATABASE}}` |
| `DB_USER` | `${{Postgres.PGUSER}}` |
| `DB_PASSWORD` | `${{Postgres.PGPASSWORD}}` |
| `APP_STORAGE_PATH` | `/data/fit` |
| `OPENAI_API_KEY` | OpenAI provider key |
| `SPRING_PROFILES_ACTIVE` | `prod` |
| `SUPPORT_EMAIL` | reachable support address |
| `AI_DAILY_BOX_ADVICE_CAP` | optional dashboard-advice cap |
| `AI_UNLIMITED_ACCOUNTS` | optional comma-separated developer/test accounts |
| `PLAN_GENERATOR_ENABLED` | `true` by default. Set to `false` to switch the goal-first plan generator off. |
| `HEALTH_SYNC_ENABLED` | `false` by default. Enables the foreground mobile-health card only after signed-device validation. |
| `HEALTH_WORKOUTS_ENABLED` | `false` by default. Independently exposes native workout controls/API; keep false until the committed readers pass signed-device and store-permission review. |

Replace `Postgres` with the actual Railway database service name. Keep references rather than copying
rotatable credentials where the platform supports references.

Railway does not read the repository `.env`; set these in the service Variables tab.

#### Turning the plan generator off without a deploy

`PLAN_GENERATOR_ENABLED=false` is the way back to the application as it was before the goal-first
generator. With it off, `MacroCycleService` does not read its tables at all: no "week 4 of 12" label
appears on the week strip, and every surface behaves exactly as it did before. A restart is enough —
no rebuild, no migration, no redeploy of an older image.

**It hides, it does not delete.** Rows in `macro_cycles` stay where they are and come back when the
flag is turned on again. Nothing else reads that table, so an athlete's planned sessions, proposals
and marked dates are untouched either way.

`TheWayBackTest` is what keeps this true: a switch that is never exercised is a switch that is found
broken at the moment it is needed. With the flag off, `/programma` says the generator is off, the
link on the agenda page leads to that sentence, and nothing else on any page changes.

All three migrations were run against a real PostgreSQL 16 before release and every constraint
exercised one by one — the goal vocabulary, the one-active-cycle index, `race_on >= started_on`, the
volume factor range, and the cascade paths. A migration that fails here means an application that
does not boot, so this is not optional diligence.

**Migrations to watch: `V82__macro_cycles.sql`, `V83__programme_feedback.sql` and
`V84__planned_sessions_from_a_cycle.sql`.** Additive only — two new tables, three new columns whose
defaults (`volume_factor 1.00`, no unavailable days, no originating cycle) reproduce exactly the
behaviour before them, one partial unique index and one partial index, no column dropped and no
existing table altered. An application that boots with them applied and the flag off is the base
version in every respect that an athlete can see. Remember that migrations run at start-up and that a
failed one means the application will not boot at all.

#### What the flag does *not* undo: sessions already written to the calendar

`V84` adds `planned_sessions.macro_cycle_id`, which records the block a planned session was written
from when the athlete presses *put the programme in my calendar*. Those rows are ordinary planned
sessions: turning `PLAN_GENERATOR_ENABLED` off hides the programme page, but it does not remove
sessions an athlete has already accepted into their agenda, and it should not — they are on the
calendar because somebody put them there. They stay movable and deletable one by one like any other.

The column is what makes pressing the button twice safe: saving again deletes the still-future rows
carrying that cycle id and rewrites them, instead of doubling the agenda. It is `ON DELETE SET NULL`,
so closing a block leaves those sessions in place and merely unlinks them.

### 6.4 Port and health check

Railway injects `PORT`; the application reads it through `server.port=${PORT:8080}`.

The management server is deliberately on port 9091 and should not be published. For Railway's public
health check use:

```text
/login
```

Do not move the actuator endpoints onto the public application port simply to satisfy the platform
health check.

### 6.5 Verify a Railway deploy

Verify in this order:

1. Open `/login` and confirm normal styling/static assets.
2. Register/sign in to prove database connectivity and migrations.
3. Confirm `timescaledb` and `vector` exist in `pg_extension`.
4. Upload a `.FIT`, redeploy, and confirm the activity still works **and the original file still exists
   under `/data/fit`**.
5. Ask the coach a numeric question and compare its answer with the dashboard to verify tool-backed
   grounding.
6. Check production security headers and TLS.

---

## 7. Authentication/session production settings

Production session cookies are intended to be Secure, HttpOnly and SameSite=Lax. Keep TLS enabled and
do not disable the secure-cookie setting in production.

"Keep me signed in" uses Spring Security persistent login tokens stored in `persistent_logins`; it is
not a username-only signed cookie. Password changes revoke remembered sessions for that athlete.

`REMEMBER_ME_DAYS` controls remembered-device lifetime. `COOKIE_SECURE` should remain true in
production.

To revoke all remembered devices operationally:

```sql
DELETE FROM persistent_logins;
```

---

## 8. AI budgets and operational limits

**The per-athlete daily allowance runs in a window that is written down, not recomputed.**
`users.ai_allowance_from` / `ai_allowance_until` are set when a window opens and left alone
while it is open, because the athlete controls their own time zone and a window recalculated
on every read is a window they can shorten to nothing (migration `V71`). A window is never
shorter than 20 hours. Nothing to operate here; it matters when reading the ledger, because
"today" for the cap is that window and not the calendar day.

The application has per-user, per-feature and platform-wide limits so one account cannot consume
unbounded provider capacity.

`app.ai.daily-user-call-cap` covers athlete-triggered AI interactions. `AI_DAILY_BOX_ADVICE_CAP`
controls dashboard advice separately. `AI_UNLIMITED_ACCOUNTS` may exempt selected development/test
accounts from the daily user cap, but rate/concurrency/platform protections still apply.

Example:

```text
AI_UNLIMITED_ACCOUNTS=founder@example.com,tester@example.com
```

This is configuration, not an account privilege that can be granted from the UI.

### What it costs as the user base grows, and the one setting that blocks it first

**`app.ai.daily-platform-call-cap=2000` is a spending limit, not a safety detail.** It is the whole
deployment's ceiling for a day, counted across every athlete, and 2000 is twenty athletes using
their full allowance of 25. It is set for the size the application is now. Around **80 genuinely
active athletes** it starts refusing calls — and the refusal is indistinguishable, from the outside,
from a coach that has stopped working. Raise it *before* opening the doors, not after the first
report.

The arithmetic, so the next person can redo it with their own numbers rather than trusting this
paragraph. On `gpt-4o-mini` ($0.15 / $1M input, $0.60 / $1M output), one athlete-triggered
interaction is roughly 4,000 input tokens (system prompt, the athlete's own data, some history) and
a few hundred out: about **$0.001 a call**. Dashboard advice is smaller and there are at most 16 a
day.

| | daily interactions | monthly AI spend |
|---|---|---|
| ceiling actually in force today | 2000 platform-wide | ~$60 |
| 1000 accounts, ~25% active, a handful of questions each | ~2,500 | ~$75 |
| 1000 accounts, all active daily, moderate use | ~9,000 | ~$270 |
| 1000 accounts, every one at the full cap of 25 + 16 | 41,000 | ~$1,000 |

The last row is not a forecast, it is what the caps *permit*. The gap between the second row and the
fourth is the reason the caps exist: the bill is bounded by configuration rather than by hoping.

**Railway is the small half and stays small.** After `-Xmx512m` the application sits near 0.3 GB;
two replicas and a database with real history land around $60–80 a month at that size. It is mostly
a fixed cost — the JVM, Tomcat, a connection pool fixed at 10 and bounded caches do not grow with the
number of athletes. **What grows per athlete is the provider bill, and it is not on the Railway
invoice.** Anyone reading the Railway dashboard to understand the cost of growth is reading the
wrong number.

### Paying and non-paying athletes

`users.plan` is `FREE` or `PAID` (migration `V73`, default `FREE`). **Nothing writes it
automatically** — payments are a placeholder, so `PAID` is set by hand, the same way `account_status`
is set to `ACTIVE` while the beta is closed.

The AI caps are per plan. Every one falls back to the single cap that existed before the split, so
**out of the box the two plans are identical and nothing changes**:

| Property | Env var | Falls back to |
|---|---|---|
| `app.ai.paid.daily-user-call-cap` | `AI_PAID_DAILY_USER_CALL_CAP` | `app.ai.daily-user-call-cap` (25) |
| `app.ai.paid.daily-box-advice-cap` | `AI_PAID_DAILY_BOX_ADVICE_CAP` | `app.ai.daily-box-advice-cap` (16) |
| `app.ai.free.daily-user-call-cap` | `AI_FREE_DAILY_USER_CALL_CAP` | `app.ai.daily-user-call-cap` (25) |
| `app.ai.free.daily-box-advice-cap` | `AI_FREE_DAILY_BOX_ADVICE_CAP` | `app.ai.daily-box-advice-cap` (16) |
| `app.ai.paid.daily-photo-cap` | `AI_PAID_DAILY_PHOTO_CAP` | `app.ai.daily-photo-cap` (5) |
| `app.ai.free.daily-photo-cap` | `AI_FREE_DAILY_PHOTO_CAP` | `app.ai.daily-photo-cap` (5) |

While the two sets are equal the guard reads no account at all, so the split is free until you use
it. Set the free values lower and the per-athlete lookup begins — one indexed read before a call that
takes seconds, and deliberately not cached so an upgrade takes effect immediately.

An unrecognised plan value, or an account that cannot be read, is treated as `FREE`.

### Three separate AI allowances

Per athlete, per day, counted in three lanes that do not borrow from each other:

- **25 questions** — everything the athlete starts by typing: chat, meal estimates, gym-card and
  training-plan generation, the two nightly jobs.
- **16 card comments** (`advice:*`) — the four dashboard cards that write on their own, max 2 each.
- **5 photographs** (`photo:*`) — `photo-read`, `diet-scan`, `gym-scan`, and a chat message that
  carries images. An image is folded into the prompt as tokens and costs several times a sentence,
  so counting one as a question bounded the number of requests and not the bill.

Running out of photographs does not touch the 25: the athlete is told they can keep asking in
writing, and they can. Embeddings and note extraction are outside all three.

### Reading what the AI actually costs

`ai_calls` carries one row per billed call: `user_id`, `feature`, `created_at`, and — since `V74` —
`input_tokens`, `output_tokens`, `model`.

The three token columns are **nullable and stay null when the call never answered**: the row is
written before the provider is contacted, so a failed call has spent one of the athlete's attempts
and no tokens, and those are different facts. No cap reads them; they exist for analysis.

Cost is not stored. Multiply the tokens by the price for the `model` on the row — that is why the
model is on the row rather than only in configuration, so history stays calculable across a change
of model.

The nightly purge keeps **90 days**, so that is the depth of the cost history. Raising it is one
constant (`KEEP_AI_CALLS_FOR` in `NightlyJobs`).

### Nightly batch schedules

Three scheduled jobs, all in `Europe/Rome`, all overridable by property or environment variable:

| Property | Default | What it does |
|---|---|---|
| `app.ai.insight-cron` | `0 0 3 * * *` | Writes at most one long-term observation per athlete, and only when their record supports a fact. Nightly (it was weekly, `0 0 3 * * MON`, from 2026-08 to 2026-09-03). |
| `app.ai.compaction-cron` | `0 30 3 * * *` | Replaces an athlete's oldest conversation with one summary note. |
| `app.ai.ledger-purge-cron` | `0 50 3 * * *` | Trims `ai_calls` to the last 90 days, in slices. |

Six-field Spring cron (second first), so `0 15 20 3 9 *` is "20:15 on 3 September" — which is
how to make the insight job run once, on demand, without waiting for Monday: set the variable to
a one-off time a few minutes out, let the service restart, and **put the default back afterwards**.
Leaving it on a frequent schedule buys a model call per engaged athlete every time it fires.

The insight job costs nothing on an athlete with nothing to say about them: the facts are counted
from the database first and no completion is bought when there are none. Expect most athletes, most
nights, to produce no row at all — that is the designed behaviour, not a failure.

The closing log line names the outcomes, and it is the one to read:

```text
Habit insights complete: 3 athlete(s) had evidence, 1 written (already said 1, nothing worth keeping 1)
```

`already said` and `nothing worth keeping` are the system working. Two of them are not, and both
say so in capitals or as a warning:

- **`NO EMBEDDING MODEL`** — memory is switched off. Nothing can be stored *and nothing can be
  recalled*, so the chat has lost its long-term notes too. Check the AI provider configuration; this
  is an outage, not a quiet night.
- **`write failed`** / **`call failed`** — the embedding call or the insert threw. Retried the next
  night; a run of them is worth investigating.

`budget refused` and `no batch slot` mean the caps did their job.

### Duplicate workouts

One workout can reach the database from several places — a watch upload, a provider sync, a session
finished in the app, and the "add activity manually" box. `DuplicateWorkoutMerge` folds them into a
single row on the way in, because the week's totals are `count(*)` and `sum(distance_m)` over this
table and a duplicated session is two sessions and twice the distance in everything downstream: the
acute:chronic ratio, the readiness ring, and the seven-day block in every coach prompt.

Nothing to configure. Two things worth knowing when reading the data:

- A row that absorbed another carries the other recording's id in `merged_external_id`. That column
  is also the marker for "this row has already accounted for one duplicate" — a row is merged into
  at most once.
- Only recordings of the *same* workout are merged: same sport, different sources, twenty minutes
  apart at most. Two workouts of one sport on one day are never folded together — they are two
  workouts. Merges are logged: `Merged an incoming MANUAL workout into activity <id> for user <id>`.
- A weekly target of "three runs" is measured over the **days** the athlete ran, not the rows in
  `activities`, so two runs on a Tuesday are one session against the plan and two entries in the
  history. Both weekly queries do this and `WeeklySessionsAreDaysTest` keeps them in step.

Historical duplicates already in the table are **not** cleaned up by this — it only prevents new
ones. An athlete who sees a week overstated has to delete the extra activity from their history.

### Notes written from what the athlete types

`SelfReportNotes` reads three surfaces for facts worth keeping — a chat message, the check-up's
free-text box, and the notes written during a workout (read once, when it is finished). Nothing to
configure. Two operational facts:

- The call is written to the ledger as `embed:self-report`, **uncapped**. It does not spend the
  athlete's daily allowance of questions, deliberately: that allowance exists to bound what they can
  ask for, and this happens behind what they already said. It is still measured, so it shows up in
  any billing question.
- It runs asynchronously on the shared call pool. Under load a slot may be refused, and the log then
  says `Did not read the <surface> of user <id> for notes: no call slot free` — the athlete's own
  text is saved either way; only the derived note is skipped.

Migration `V72` widens the `ai_memory` source constraint to accept `SELF_REPORT`. Requires a restart
to apply, like every migration here.

### Forcing every dashboard card to be rewritten

Dashboard advice is not written by a job — the page writes it when the stored fingerprint no longer
matches the athlete's facts. **A prompt change moves no fact**, so new prompts reach production and
appear to do nothing: every card still matches. `DashboardCommentService.ADVICE_GENERATION` is the
manual lever for that case; raising it (`g2` → `g3`) retires every sentence the previous prompts
wrote, and each card is rewritten the next time its athlete opens the dashboard.

Operationally: expect one completion per advice-writing card per athlete who visits after the
deploy, and nothing at all for athletes who do not. The per-box daily write cap still applies, so an
athlete who has already used up a card's rewrites today keeps the old sentence until tomorrow.

Single instance only. With two, both would generate the same observations; that is the point at
which a scheduler lock (ShedLock) becomes necessary.

---

## 9. Strava

Strava is optional. Without it, manual `.FIT` upload continues to work.

The integration has two levels:

| Capability | Required variables |
| --- | --- |
| OAuth connection + `Sync now` | `STRAVA_CLIENT_ID`, `STRAVA_CLIENT_SECRET`, `STRAVA_TOKEN_ENCRYPTION_KEY` |
| Automatic webhook import | all above + `STRAVA_WEBHOOK_VERIFY_TOKEN`, `APP_PUBLIC_BASE_URL` |

### 9.1 OAuth variables

```text
STRAVA_CLIENT_ID=...
STRAVA_CLIENT_SECRET=...
STRAVA_TOKEN_ENCRYPTION_KEY=...
```

Generate the token-encryption key as 32 random bytes encoded in Base64, for example:

```bash
openssl rand -base64 32
```

The key encrypts stored Strava access/refresh tokens with AES-GCM. **Do not casually rotate or lose
it**: existing ciphertext cannot be decrypted with a different key, so connected athletes would need
to reconnect unless a deliberate key-migration mechanism is implemented.

### 9.2 Webhook variables

```text
STRAVA_WEBHOOK_VERIFY_TOKEN=...
APP_PUBLIC_BASE_URL=https://your-public-origin.example
```

`STRAVA_WEBHOOK_VERIFY_TOKEN` is used during Strava's subscription verification handshake.
`APP_PUBLIC_BASE_URL` is needed because the application cannot reliably infer its public origin at
startup behind a reverse proxy.

The application reconciles/registers the Strava push subscription on startup and stores the
subscription id in the database. `STRAVA_SUBSCRIPTION_ID` is no longer a deployment variable.

If webhook setup is unavailable, manual `Sync now` remains a functional fallback.

### 9.3 Current webhook trust model

The current `main` design validates the subscription id and rate-limits incoming events, then fetches
authoritative activity data from Strava for normal create/update processing. The webhook body itself
is not treated as authoritative activity data.

A known residual hardening item remains around destructive Strava webhook events (`delete` and
`authorized=false`): they are not currently confirmed through a separate provider lookup before the
local destructive action. This is an accepted residual risk for now and should be revisited before a
higher-risk/public-scale launch.

Do **not** introduce an undocumented `APP_STRAVA_WEBHOOK_SIGNING_SECRET` into production unless the
provider's supported signing-secret lifecycle is verified and intentionally adopted.

### 9.4 Strava product/compliance checks

Before public use with real athletes:

- use Strava-required attribution/branding according to the applicable brand/API terms;
- keep a reachable `SUPPORT_EMAIL`;
- confirm OAuth callback-domain settings match the deployed public hostname.

Strava imports currently store activity summaries; this integration does not provide the original
`.FIT` file or per-second streams. Manual `.FIT` upload remains the higher-fidelity path.

---

## 10. Production security checks

Before opening public registration, verify from the deployed environment rather than only from source:

- TLS is valid and HTTP redirects to HTTPS where applicable;
- session cookie is Secure + HttpOnly + SameSite as expected;
- CSP, HSTS, referrer policy and permissions policy are present;
- PostgreSQL is not internet-exposed;
- management port 9091 is not internet-exposed;
- `server.error.include-stacktrace=never` remains effective;
- real secrets are only in the platform secret/configuration system;
- `.env` remains git-ignored;
- login/registration/upload/AI throttles behave as configured;
- account deletion/reset require the expected authentication/password confirmation;
- each user can access only their own resources;
- upload validation and image re-encoding remain enabled.

---

## 11. Privacy/legal launch checks

Removing the synchronous export avoids a large-request resource problem, but it does not itself close
privacy/compliance work.

Before public registration:

- replace every placeholder in the EN/IT privacy notices with real controller/contact details;
- ensure the stated support/privacy address is monitored;
- confirm the notice accurately names the real hosting/provider setup;
- document an operational process for access/portability requests;
- document an operational process for deletion requests that cannot be completed self-service;
- verify retention statements match the actual scheduled cleanup/retention jobs;
- verify third-party processing/DPA/transfer statements against the contracts and deployment actually
  being used.

The product must not promise an in-app ZIP export unless that feature is deliberately reintroduced
with a bounded/asynchronous architecture.

---

## 12. Known production limitations / open readiness items

These are intentionally explicit so they are treated as work rather than surprises:

- **Backups are deployment responsibility.** Configure off-platform database and `/data/fit` backup and
  prove a restore before relying on them.
- **Single application instance is the safe default.** Scheduled jobs are not currently protected by
  a distributed scheduler lock; do not scale horizontally without addressing duplicate execution.
- **Full integration tests must be run in a Docker-capable environment** before treating a release as
  fully production-verified.
- **Dependency/CVE scanning must remain part of release review**, including transitive Maven
  dependencies and any suppression file.
- **Strava destructive webhook hardening remains open** as described above.
- **Privacy-policy placeholders/real provider terms must be closed** before unrestricted public
  registration.

---

## 12bis. Il marchio: cosa non si aggiorna da solo

Le icone dell'applicazione — `/img/icon-192.png`, `/img/icon-512.png`, `/img/icon-maskable-512.png`,
`/img/apple-touch-icon.png` — e le due favicon sono state rifatte con il marchio nuovo il 2026-09-11.

**Chi ha gia' l'applicazione sulla schermata Home continuera' a vedere l'icona vecchia.** Non e' un
guasto del deploy: il sistema operativo copia l'icona al momento dell'installazione e non torna a
chiederla. Android la rinfresca da solo dopo qualche giorno, iOS di solito no. L'unico modo certo
e' togliere l'applicazione dalla schermata Home e rimetterla. Vale la pena saperlo prima che
qualcuno lo segnali come difetto.

La scheda del browser si aggiorna da sola, ma puo' volerci un ricaricamento forzato: le favicon non
passano dal fingerprinting dei contenuti — stanno a `/favicon.ico` e `/favicon.svg`, indirizzi fissi
richiesti dal browser per nome — quindi non cambiano URL a ogni rilascio come fanno CSS e JS.

---

## 13. Operations quick reference

| Situation | Action |
| --- | --- |
| App does not start | Inspect application logs; check required DB/provider variables |
| Certificate/domain fails | Check DNS and platform/reverse-proxy configuration |
| Database full | Check disk/storage, database size and TimescaleDB policies |
| Need metrics | Read actuator metrics only from the private management network/port |
| Rotate OpenAI key | Rotate provider key, update platform secret, redeploy/restart app |
| Strava stops importing | Check OAuth connection, public base URL, subscription reconciliation and logs |
| `.FIT` files disappear after deploy | Verify the persistent `/data/fit` volume mount |
| Restore needed | Restore database backup and matching `.FIT` storage backup, then verify application integrity |

## Native health pilot (2026-09-15)

`HEALTH_SYNC_ENABLED` defaults to `false`. Enable only on staging after Java/native CI and signed
device checks, then restart the server. V85 creates `health_daily_steps`; V86 adds
`activity_sources` and backfills one normalized primary observation for every existing activity.
Both migrations run even when the flag is off. V86 does not enable native workout reads and leaves
the canonical `activities` rows in place, so existing reporting queries do not change shape. Its
three tenant/provider indexes are built during migration; on a very large activity table, observe
the deploy rather than assuming the backfill is instantaneous. V86 also builds the composite
`(user_id, id)` ownership constraint on `activities`, used by the source foreign key; include that
index build in the maintenance-window estimate. Disabling the flag hides the card
and disables its API, but does not delete existing rows. Re-enable to allow user erasure, or use
account reset/deletion. Do not edit an applied migration.

Build instructions, exact-origin configuration (`HYBRX_APP_URL`, `HYBRX_APP_ID`), signing, privacy
requirements, device acceptance checks and the remote URL/OAuth limitations are in
[docs/MOBILE.md](docs/MOBILE.md). These mobile variables are build inputs, not server secrets.
The workout endpoint has a second fail-closed switch, `HEALTH_WORKOUTS_ENABLED=false`. Even when
the steps pilot is enabled, `/api/health/workouts` stays 404 until that switch is explicitly set.
It accepts at most 100 normalized summaries and 64 KiB inside a server-issued 30-day window; it
does not accept samples, routes or a client-supplied user id. Native readers and separate consent UI
are committed, but keep it off until the signed-device matrix in `docs/MOBILE.md` is complete.
Generated native projects and configuration are ignored; the reproducible source is in `mobile/`.

For mobile Strava OAuth, register the exact public `HYBRX_APP_URL` hostname as the Strava
Authorization Callback Domain. Native generation registers
`hybrx://<that-host>/connections/strava/callback`; changing the host requires rebuilding the app.
The mobile authorization-start endpoint is an authenticated, CSRF-protected POST and its response is
`no-store`. Do not add the Strava client secret to the app, log OAuth URLs, or widen
`allowNavigation`. Before release, test success/refusal/partial scope and forged callbacks on cold
and warm starts. Verified Universal/App Links require the final signing identities and hosted
association files and are a later hardening option.

The mobile workflow performs npm audit, tests, Android build/lint and iOS simulator compilation;
the existing Java workflow remains required. A successful generation is not a native build.

Step uploads are limited to 4 KiB and seven daily aggregates; workout uploads to 64 KiB and 100
summaries. Step history queries return fourteen rows. The existing per-process rate limiter permits
twelve health API requests/minute/account.
A deployment with multiple instances needs a shared/edge budget. Keep request-body logging off,
use HTTPS and the existing secure session/CSP configuration, and protect database/backups with
access control and encryption. No health payload or ticket belongs in operational logs. Measure
staging latency before increasing any limit; this change provides bounds, not a p95 benchmark.
