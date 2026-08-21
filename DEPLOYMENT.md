# Deployment guide

Everything you need to run this application in production, and what it costs.

---

## 1. What you actually need

Four things. Only the first two are strictly required to go live.

| # | Service | Why | Cost |
|---|---------|-----|------|
| 1 | **A Linux server** with Docker (2 vCPU / 4 GB RAM) | Runs the app, the database and the reverse proxy | ~5-12 EUR/month |
| 2 | **A domain name** | Needed for HTTPS certificates | ~10 EUR/year |
| 3 | **An OpenAI API key** | Only for the AI coach features (not needed for the current phase) | pay per use, < 10 EUR/month at MVP volumes |
| 4 | **Off-site backup storage** (S3-compatible) | So a dead server does not mean lost data | ~1-5 EUR/month |

You do **not** need: a separate database service, Redis, a message broker, a
second runtime, or a Kubernetes cluster. The whole system is one application
plus one PostgreSQL instance, on purpose — the spec calls it "operable by a
single developer".

### Why not Heroku, Vercel or Railway?

The database needs two PostgreSQL extensions: **TimescaleDB** (time-series
telemetry) and **pgvector** (semantic memory for the AI coach).

- **Heroku Postgres** has neither TimescaleDB nor a usable path to it. Not viable.
- **Vercel / Netlify** host frontends and serverless functions; this is a
  long-running Java process. Not viable.
- **Railway / Render / Fly.io** can run the container, but you still need a
  Postgres with both extensions — so you would pair them with Timescale Cloud
  (see option B below).

### Recommended hosting

**Option A — one VPS, everything on it (recommended to start).**
Hetzner CX22, DigitalOcean, Scaleway, OVH: around 5-8 EUR/month. One
`docker compose up -d` and you have app + database + HTTPS. This is exactly what
the compose file in this repository describes, and it comfortably covers the
MVP target of 500 registered users.

**Option B — managed database.**
[Timescale Cloud](https://www.timescale.com/cloud) or
[Neon](https://neon.tech) (both support the required extensions) for the
database, plus any container host for the app. Costs more (~25-50 EUR/month)
and buys you managed backups and upgrades. Sensible once you have real users
and would rather not be the one on call for the database.

Start with A. Moving to B later is a change of `DB_URL`, nothing more — the app
never assumes the database is local.

---

## 2. First deployment, step by step

### 2.1 Prepare the server

```bash
# On a fresh Ubuntu/Debian server, as root
apt update && apt upgrade -y
curl -fsSL https://get.docker.com | sh

# Basic firewall: only SSH and web traffic
ufw allow OpenSSH
ufw allow 80/tcp
ufw allow 443/tcp
ufw enable
```

Note what is *not* opened: PostgreSQL (5432) and the management port (9091) are
never exposed to the internet. They are reachable only from inside the Docker
network.

### 2.2 Point the domain at the server

Create an **A record** for your domain (for example `coach.example.com`) with
the server's public IP address. Do this *before* the first start: Caddy proves
domain ownership to Let's Encrypt by answering a request on that name, so the
DNS must already resolve.

Verify with `dig +short coach.example.com` — it must print your server's IP.

### 2.3 Clone and configure

```bash
git clone https://github.com/lucazefferi/koraei.git /opt/koraei
cd /opt/koraei

cp .env.example .env
openssl rand -base64 32          # generate a database password
nano .env                        # fill in every value
```

`.env` must contain at least:

```bash
APP_DOMAIN=coach.example.com
ACME_EMAIL=you@example.com        # Let's Encrypt expiry notices go here
POSTGRES_PASSWORD=<the generated password>
```

`.env` is listed in `.gitignore` and must never be committed.

### 2.4 Start

```bash
docker compose up -d --build
docker compose logs -f app        # watch until "Started AiCoachApplication"
```

The first start takes a few minutes: it builds the image, runs the Flyway
migrations against an empty database, and obtains the TLS certificate. Then open
`https://coach.example.com` — the certificate is already valid, with no manual
step.

### 2.5 Verify

```bash
# Health, from the server itself (not reachable from outside)
curl -s http://localhost:9091/actuator/health

# Certificate and security headers
curl -sI https://coach.example.com/login | grep -iE "strict-transport|content-security"
```

Then register an account through the UI and sign in.

---

## 3. Updating

```bash
cd /opt/koraei
git pull
docker compose up -d --build
```

Downtime is a few seconds. Database migrations run automatically at startup and
are forward-only: a mistake is fixed by adding a new migration, never by editing
one that has already been applied.

**Rollback:** redeploy the previous Git tag. Because migrations are additive,
the older application version keeps working against the newer schema.

---

## 4. Backups

Losing the database means losing your users' training history. Set this up on
day one, not "later".

```bash
# Nightly database dump at 02:30 - add to the server's crontab
30 2 * * * cd /opt/koraei && docker compose exec -T db \
  pg_dump -U koraei -Fc koraei > /backups/koraei-$(date +\%F).dump
```

Two things to remember:

1. **Copy the dumps off the server** (S3, Backblaze B2, another machine).
   A backup on the same disk as the database does not survive the failure it
   exists for.
2. **Test a restore.** A backup nobody has ever restored is not a backup. Do it
   once a month:

```bash
docker compose exec -T db pg_restore -U koraei -d aicoach_test --clean < backup.dump
```

Also back up the `fit_storage` volume: it holds the original `.FIT` files, which
are the source data — with them, telemetry can be rebuilt even after a total
database loss.

---

## 5. Operations quick reference

| Situation | What to do |
|-----------|-----------|
| App does not start | `docker compose logs app` — usually a missing variable in `.env` |
| Certificate not issued | Check the DNS A record and that ports 80/443 are open; `docker compose logs caddy` |
| Database full | `docker system df`, check disk with `df -h`, verify TimescaleDB compression is running |
| Need to see metrics | `curl localhost:9091/actuator/prometheus` from the server |
| Rotate the OpenAI key | New key in the provider dashboard, update `.env`, `docker compose up -d app` |
| Restart everything | `docker compose restart` |

---

## 6. Local development

You do not need any of the above to work on the code:

```bash
docker compose -f compose.dev.yml up -d          # database only
mvn spring-boot:run "-Dspring-boot.run.profiles=local"
```

The app is on <http://localhost:8080>. Same database image as production, so
migrations and extensions behave identically.

### `.env` is not read when you run with Maven

`.env` is a Docker Compose feature — `compose.yml` passes it to the container
with `env_file`. Spring Boot does not read it, so a key sitting in `.env` has no
effect on `mvn spring-boot:run`, and the coach will report itself unavailable
with no indication why. Export it instead:

```bash
export OPENAI_API_KEY=sk-...
mvn spring-boot:run "-Dspring-boot.run.profiles=local"
```

Or, for a single run without leaving the key in your shell history:

```bash
OPENAI_API_KEY=sk-... mvn spring-boot:run "-Dspring-boot.run.profiles=local"
```

To confirm it worked, ask the coach a question. "Koræi is not available right
now" means no key reached the application; a real answer, or "could not answer
right now", means it did.

Run the tests with `mvn verify` (integration tests need Docker; they are skipped
automatically when it is unavailable).

---

## 7. Railway, step by step

Written for a repository already connected to Railway. Button names may shift
slightly between Railway releases; the concepts do not.

### 7.1 Three things that will break the first deploy

Worth reading before clicking, because each one fails in a way that does not say
what is wrong.

1. **The port.** Railway injects `PORT` and routes to it. The application used to
   listen on a fixed 8080, so the health check got no answer and the deploy was
   rolled back with nothing useful in the log. Fixed in `application.properties`
   (`server.port: ${PORT:8080}`) — no action needed, but this is why an older
   checkout will not deploy.

2. **There is no anonymous health endpoint.** `management.server.port` is 9091,
   deliberately never published (§7.11), and Railway exposes one port — so
   `/actuator/health` is unreachable from outside. It would not help if it were:
   measured, it answers **302** even on its own port, because the security chain
   requires authentication for every request. A health check pointed at it sees a
   redirect, not health.

   Use **`/login`** as the health check path: public, and measured at 200. Do not
   "fix" this by moving actuator onto the main port — that publishes the metrics
   and environment endpoints to the internet.

3. **`DATABASE_URL` is not a JDBC URL.** Railway hands you
   `postgresql://user:pass@host:port/db`; JDBC needs the `jdbc:` prefix, and this
   application reads `DB_URL`, `DB_USER`, `DB_PASSWORD` separately. Compose them
   from the database service's own variables — see 7.4.

### 7.2 The database service

The stock Railway PostgreSQL has neither TimescaleDB nor pgvector, and **the
application will not start without them**: migration `V1__init.sql` calls
`CREATE EXTENSION timescaledb`, `create_hypertable` and `add_compression_policy`
unguarded, so Flyway fails and takes the application down with it. Only V5 is
guarded.

So: add a database from a **template that already includes both extensions**
(search the Railway templates for TimescaleDB, or the "PostgreSQL Extensions"
image which bundles pgvector and TimescaleDB together). Do not add the plain
PostgreSQL service.

### 7.3 The volume

Railway containers have an ephemeral filesystem. Without a volume the uploaded
`.FIT` files disappear on every redeploy, and this fails *quietly*: the database
survives, the dashboard keeps working, and only the GDPR export silently stops
including the original files — the one thing nobody checks.

On the application service, add a Railway volume mounted at **`/data/fit`**.

The Dockerfile carries no `VOLUME` instruction, by necessity: Railway rejects the
build with *"docker VOLUME at line 33 is not supported, use Railway Volumes"*. It
was doing no work anyway — compose mounts the path from `compose.yml`, and Railway
mounts its own — so removing it costs nothing on either platform.

### 7.4 Variables

On the **application** service, set:

| Variable | Value |
| --- | --- |
| `DB_URL` | `jdbc:postgresql://${{Postgres.PGHOST}}:${{Postgres.PGPORT}}/${{Postgres.PGDATABASE}}` |
| `DB_USER` | `${{Postgres.PGUSER}}` |
| `DB_PASSWORD` | `${{Postgres.PGPASSWORD}}` |
| `APP_STORAGE_PATH` | `/data/fit` |
| `OPENAI_API_KEY` | your key |
| `SPRING_PROFILES_ACTIVE` | `prod` |
| `REMEMBER_ME_KEY` | optional; `openssl rand -base64 32`. Leave it unset and one is generated at startup — remembered devices still work and still survive restarts, because they are proved by their row in `persistent_logins` rather than by this key. Worth setting only when you run more than one instance, so they agree |
| `SUPPORT_EMAIL` | an address that answers; the footer shows a Support link only when it is set |
| `AI_DAILY_BOX_ADVICE_CAP` | optional; completions a day for dashboard advice (default 10) |
| `AI_UNLIMITED_ACCOUNTS` | optional; comma-separated emails exempt from the 25-a-day AI cap |

"Mantieni l'accesso" is on by default once the key is set, and it earns
its place here more than on most deployments: Railway restarts the
application on every release, sessions live in memory, so without a
remembered device an athlete is signed out by your own deploys several
times a week.

The cookie is a series and a rotating token in `persistent_logins`, not a
signed username: it can be revoked, and a stolen one is detected the next
time either party uses it. That is also why `REMEMBER_ME_KEY` is optional
— the key stamps the authentication inside one process and never reaches
the browser, so generating it costs nothing. `REMEMBER_ME_DAYS` (default
30) is how long a device is remembered, and `COOKIE_SECURE` is true unless
something sets it otherwise — leave it alone in production, where there is
TLS to be secure over.

To sign every remembered device out at once, empty the table:
`DELETE FROM persistent_logins;`. Changing an athlete's password already
does it for that athlete.

There are two AI budgets per athlete per day and they are deliberately
separate. `app.ai.daily-user-call-cap` (25) is what the athlete spends:
questions to the coach anywhere in the application, and photograph
uploads, one interaction per upload however many images it carries.
`AI_DAILY_BOX_ADVICE_CAP` (10) pays for the advice under the dashboard
boxes, which they never asked for — it appears because they finished a
run or because the week turned. Charging that to the first budget means
a day spent before anybody has typed anything.

Ten is five boxes at the two rewrites a day each of them is allowed.
Lower it if the bill or the provider's rate limits ask you to; nothing
else has to change. Both budgets sit under the platform-wide ceiling and
both are written to the `ai_calls` ledger, tagged `advice:*` for the
second, so the real split is a `GROUP BY` away.

`AI_UNLIMITED_ACCOUNTS` is for the people building the application. Testing a
coach means asking it things, and twenty-five interactions is an afternoon. Set
it to your own address and the daily cap stops applying to that account:

```
AI_UNLIMITED_ACCOUNTS=founder@example.com,tester@example.com
```

Matched case-insensitively against the account's email, spaces around the commas
are ignored, and an address that has no account yet simply matches nothing until
it does. Leave it unset and nobody is exempt.

It removes the **daily cap** and nothing else. The ten-a-minute limiter, the
concurrency slots and the platform-wide ceiling still apply, because those bound
abuse and stability rather than one person's spending — and every call an exempt
account makes is still written to the `ai_calls` ledger, so its real cost is as
visible as anyone else's. It is deliberately configuration rather than a column
on the account: no code path in the application can grant it, and no compromised
session can either.

`${{Postgres.…}}` is Railway's own reference syntax — replace `Postgres` with the
name your database service actually has. Referencing rather than copying means a
rotated password does not silently break the application.

`.env` is a Docker Compose feature and Railway does not read it. These go in the
Variables tab.

### 7.5 Health check and domain

- Health check path: **`/login`** (see 7.1, point 2).
- Generate a domain under the service's networking settings. HTTPS is automatic,
  which is also what makes `server.servlet.session.cookie.secure: true` in the
  prod profile correct rather than a lockout.

### 7.6 Verifying, in this order

Each step tells you something the next one cannot.

1. **The build finished and the container is alive.** Open the generated domain.
   The sign-in page should render *with its fonts* — if the type looks like the
   system default, static assets are not being served.
2. **The database is reachable and migrated.** Register an account. A failure
   here is Flyway or `DB_URL`; the deploy log will name which.
3. **The extensions are really there.** In the database service's logs or a psql
   session: `SELECT extname FROM pg_extension;` should list `timescaledb` and
   `vector`. If the application started, they are — V1 could not have run
   otherwise.
4. **The volume is mounted.** Import a `.FIT` file, then redeploy, then open the
   privacy page and export. If the ZIP still contains `fit-files/`, the volume is
   working. This is the check that catches the silent failure in 7.3, and it is
   the only way to catch it.
5. **The coach answers.** Ask it something with a number in the answer — "how far
   did I run this week?" — and compare with the dashboard. Matching figures mean
   it is calling the tools; a confident wrong number means it is not, and that is
   the one failure worth reverting for.

### 7.7 Connecting Strava (optional)

Skip this and the application works exactly as before, with manual `.FIT` upload.

The connector arrives in **two halves, switched on separately**, because the second
one cannot be configured until the first is already deployed:

| Half | Needs | What the athlete gets |
| --- | --- | --- |
| **Connect + "Sync now"** | `STRAVA_CLIENT_ID`, `STRAVA_CLIENT_SECRET`, `STRAVA_TOKEN_ENCRYPTION_KEY` | Links their Strava account, imports the last 30 days, and pulls new activities whenever they press the button — max 4 times a day, 15 minutes apart |
| **Automatic import** | additionally `STRAVA_WEBHOOK_VERIFY_TOKEN` and `APP_PUBLIC_BASE_URL` | Strava calls us the moment a workout is saved; no button |

With none of them set, the card says "not configured" and only `.FIT` upload works.
Stopping after the first half is a perfectly reasonable place to stop: the athlete
still gets everything, just by asking for it.

**On Strava**, at <https://www.strava.com/settings/api>, create an application and
set its **Authorization Callback Domain** to the bare Railway hostname — no
scheme, no path, e.g. `koraei-production.up.railway.app`. Strava validates the
domain of the callback, so getting this wrong shows up as a rejected redirect at
the moment the athlete presses *Connect*, not at deploy time.

**On Railway**, add to the application service:

| Variable | Value | Needed for |
| --- | --- | --- |
| `STRAVA_CLIENT_ID` | from the Strava application page | connecting |
| `STRAVA_CLIENT_SECRET` | from the same page | connecting |
| `STRAVA_TOKEN_ENCRYPTION_KEY` | `openssl rand -base64 32` — 32 bytes, base64-encoded | connecting |
| `STRAVA_WEBHOOK_VERIFY_TOKEN` | any string you choose; Strava echoes it back to prove the callback is yours | webhook |
| `APP_PUBLIC_BASE_URL` | the public origin, no trailing path, e.g. `https://koraei-production.up.railway.app` | webhook |

`STRAVA_TOKEN_ENCRYPTION_KEY` encrypts the OAuth tokens in the database. **Losing
it means every connected athlete has to reconnect** — the ciphertext is
unreadable without it, by design. Changing it has the same effect, so treat it
like a database password: back it up somewhere, and rotate it only deliberately.

**The webhook** is what makes the sync automatic; without it the athlete has to
press *Sync now*. **The application registers it for you.** Set
`STRAVA_WEBHOOK_VERIFY_TOKEN` and `APP_PUBLIC_BASE_URL`, deploy, and on startup it
asks Strava what is registered, adopts a subscription that already points at this
address, replaces one pointing somewhere else, and creates one when there is none.
The log line says which happened:

```
Strava push subscription 4242 created for https://.../webhooks/strava.
Workouts will now arrive as they are recorded.
```

This used to be a manual `curl` whose response you pasted into a
`STRAVA_SUBSCRIPTION_ID` variable, and it was the step that never got done: a
subscription can only be created against a deployment that is already answering, so
the id does not exist when the environment is written. The result was that push
notifications shipped switched off and looked like a feature that did not work. There
is no such variable any more — the id is discovered here and kept in the
`strava_subscription` table.

`APP_PUBLIC_BASE_URL` has to be set because the application cannot work it out:
behind a proxy the server sees an internal host, and at startup there is no request
to read it from. Without it, registration is skipped and the log says so — workouts
still arrive on a manual sync, which is a working state.

If Strava is unreachable the application still starts, logs a warning naming the
callback it tried, and retries on the next boot. The id it registered last time is
read back from the `strava_subscription` table, so an outage that happens to coincide
with a restart does not stop workouts arriving — that used to leave the callback
refusing every event, silently, until somebody restarted again. Only a deployment
that has *never* registered one answers **403 to every event**, deliberately: an
unsigned public endpoint with nothing to match against is not something to trust.

**How often does any of this run?** Once per boot. There is no schedule and no
polling: a subscription does not drift, and a restart is the only moment the answer
can have changed for a reason of ours — a new public address is a new deployment,
and a new deployment has just started. On an ordinary restart the stored id is
confirmed against Strava and left alone, and the row is not even rewritten. It moves
on the first registration, and on an address change that forces a new subscription.

To register by hand instead — a locked-down environment, a shared Strava
application — the old path still works. Insert the id Strava returns into the
`strava_subscription` table and the callback honours it from the next request:

```bash
curl -X POST https://www.strava.com/api/v3/push_subscriptions \
  -F client_id=YOUR_CLIENT_ID \
  -F client_secret=YOUR_CLIENT_SECRET \
  -F callback_url=https://YOUR-DOMAIN/webhooks/strava \
  -F verify_token=YOUR_VERIFY_TOKEN
```

The response contains `{"id": N}`. Put it in the table, and note that the next start
will still reconcile with Strava and correct the row if it disagrees:

```sql
INSERT INTO strava_subscription (only_row, id, callback_url)
VALUES (true, N, 'https://YOUR-DOMAIN/webhooks/strava')
ON CONFLICT (only_row) DO UPDATE
   SET id = excluded.id, callback_url = excluded.callback_url, updated_at = now();
```

**Before real athletes use it.** Two obligations from the API Agreement are only
partly met. The attribution and the links back to Strava are in place as text,
but the Brand Guidelines specify their **logo image** — download it from Strava's
brand kit, drop it in `src/main/resources/static/img/`, and use it in place of the
"Powered by Strava" text in `fragments/strava-card.html` and
`activity/detail.html`. And set `SUPPORT_EMAIL`: the Agreement requires reachable
end-user support, and without the variable the footer link is simply absent.

**What Strava gives us, and what it does not.** The API returns activity
*summaries*: duration, distance, average and maximum heart rate, power, cadence,
elevation, calories. It does not return the original `.FIT` file, and this
integration does not fetch per-second streams. So an activity imported from
Strava has a row, a training-load score and a place in the readiness calculation,
but **no second-by-second chart and no stored file** — and therefore nothing in
the GDPR export beyond its summary. Manual `.FIT` upload remains the higher-fidelity
path, which is why it has not been removed.

### 7.8 What this deployment does not have

Stated so it is a decision and not a surprise.

- **No backups.** Railway may snapshot volumes depending on plan; the database is
  not backed up by this project. Before real users, set up `pg_dump` somewhere
  off-platform and restore it once to prove it works.
- **A single instance.** `NightlyJobs` has no scheduler lock, so a second replica
  would generate duplicate insights. Do not scale the application past one
  without adding ShedLock.
- **Integration tests have never run** in this project (no Docker registry in the
  development environment), so the schema has only ever been exercised by the
  application itself.
