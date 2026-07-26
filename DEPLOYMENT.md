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
