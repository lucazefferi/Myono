# Deployment guide

This is the authoritative guide for running Myono in production. It covers current product behaviour,
privacy/account controls, infrastructure, backups, Railway configuration, verification and
provider integrations.

Historical documents under `docs/` may describe features that existed earlier or design decisions
that were later changed. When a historical statement conflicts with current code or this guide, the
current code and this guide describe the production build.

---

## 1. Current production scope

Myono is a server-rendered Java 21 / Spring Boot application backed by PostgreSQL with TimescaleDB
and pgvector. The production application includes authentication, athlete profile and goals, `.FIT`
import, phone health sync, activity history, training/readiness analytics, gym planning/tracking, nutrition,
AI chat and memory, EN/IT localisation, metrics and account controls.

### 1.1 Account and privacy controls

**Registration succeeds, and since 31/12 the first ten accounts of the day are in at once.** (Registration is refused only past its limits: three
an hour from one network - an IPv6 /64 counts as one - and `APP_RATELIMIT_REGISTRATIONS_PER_HOUR`
across the platform. Since 2026-09-27 (taglio 10, D4) the three are counted on the forms that reach the
database: a form refused before - passwords that differ, under sixteen, a common password, a consent left
unticked - no longer spends the network's hour, and those refusals have a ceiling of their own, twenty an
hour per network (`app.ratelimit.registration-refusals-per-hour-per-ip`, in `application.properties` beside
the other limits, with no variable of its own). So the `SECURITY` log shows fewer «rate limit» lines for
registrations than before, and a line «Registration refused: below the minimum age» per refused date that is
counted, at most twenty an hour from a network: past the ceiling the visitor reads «Troppi tentativi» and no
line is written. Until 2026-10-02 the line was written before the ceiling, and a hundred forms wrote a hundred
lines.) **An account opens by itself while the day has places left** (`SIGNUP_DAILY_LIMIT`, 10, the day of Rome; DECISIONI
2026-12-31 (2)): the place is taken in the transaction that creates the account (`signup_days`, V311), and deleting the account
does not give it back. Past the places, with `SIGNUP_DAILY_LIMIT=0`, or with an email of `ADMIN_ACCOUNTS`, the account is
created `PENDING` and cannot sign in until somebody sets `users.account_status` to `ACTIVE`. The `SECURITY` log says
`New account registered userId=… status=…`. **Nobody writes to whoever waits: there is no email from the app**, so an admin
activates them and writes by hand. **The new accounts show themselves to every admin**: a red dot on «Admin» in the side menu, a
notice in the chat, and «Nuovi utenti» first in «Utenti» until that admin presses «OK, li ho visti» (`users.users_seen_until`,
one per admin). The email is not verified: ten strangers can fill the day, and each one starts a trial with its own AI ceiling -
at most ten trials a day. **The app for the phone is sent by hand** (since 31/12 the sign-up promises it, DECISIONI 2026-12-31 (3)): «Utenti» says
iPhone or Android beside each new account. For an iPhone invite the address from App Store Connect → TestFlight, and Apple writes the
email with the code; for Android write an email with the link to the APK of the pilot release. Whoever ticked the news of the beta is
`SELECT email FROM users WHERE news_consent_at IS NOT NULL` (V312, one empty column: nothing to watch); only they may be written to
for that. **Since V246 an admin does it from the app**: menu «Admin» → «Utenti», the row under «In
attesa», «Attiva» (`/admin/utenti`, only for `ADMIN_ACCOUNTS`; DECISIONI 2026-11-21 (8), regola 9). It writes one line in
`account_changes` (who, to whom, `STATUS`, `PENDING` → `ACTIVE`, when; ids only) and one `SECURITY` line
`Account activated by admin <id>: user <id>`. **«Attiva» refuses an account whose email is in `ADMIN_ACCOUNTS`** (Luca,
22/11): registration does not verify the email, so a stranger can register with the address of an admin who has no account
yet, and activated from the page they would be admin. The row says «Email admin: si attiva solo a mano» instead of the
button, and the server answers 403 to a POST all the same (`AdminUsers.activate`, `AdminAccounts.listed`). **That activation
stays an SQL command**, after asking the admin whether the account waiting is really theirs. The SQL below is the fallback,
for when the app is down, and the only way for an admin's email:

```sql
-- who is waiting
SELECT email, account_status, created_at FROM users WHERE account_status = 'PENDING';

-- let one in
UPDATE users SET account_status = 'ACTIVE' WHERE email = 'someone@example.com';
```

**Activating an account starts its 14-day trial** (of Premium until 24/11, of Pro since: V250, DECISIONI 2026-11-24 (6)) (since V245, DECISIONI 2026-11-22 (10), punto 3), for accounts
created after V245 only: they are born with `users.trial_owed = true`, and the first time the application reads the plan
of the account once it is `ACTIVE` - in practice the first sign-in after the activation, since every page asks for the
plan to know which functions it shows (`PlanFeaturesAdvice`) - it writes
`trial_ends_at = now + 14 days` and `trial_owed = false` in one statement (`AthletePlans`, `UserAccountRepository.startTrial`).
Nothing to do by hand, and it starts once: an account deactivated and reactivated does not get a second one. The accounts
that existed before V245 have `trial_owed = false` and get no trial (Luca: the testers are put on a plan by an admin, Pro since 24/11).
The length is `app.plan.trial-days` (`APP_PLAN_TRIAL_DAYS`, 14). The log says `Trial started for user <id> until <instant>`.
**The trial is only for an athlete on `FREE` who is not an admin**: a plan given by hand (`PRO`) wins over it, so
putting a tester on Pro during the trial gives them that plan at once. If the write fails (the log says `Trial not
started for user <id>`), the page still works and the trial starts at a later read; the write has a transaction of its own,
so it also starts from a read inside a read-only one.

**The plan of an account** is `users.plan`: `FREE` or `PRO` (V245; `PAID` became `PRO`; V250 turned `PREMIUM` into `PRO`
and the `CHECK` no longer takes it). **Since V246 an admin sets it from «Utenti»**: the athlete's row opens the sheet with
Gratuito and Pro, and the admin's own row also has
«Senza limiti» (a plan on one's own row writes `admin_lives_plan = true`, «Senza limiti» writes it `false` and leaves the
saved plan; an athlete's row leaves `admin_lives_plan` as it is). It writes `plan` and `plan_since = now()` and
`trial_owed = false` (a plan given by hand uses up a trial not started yet), and **Gratuito on an athlete in trial ends the
trial now** (`trial_ends_at = now()`; Luca, 22/11): the line in `account_changes` says `TRIAL` → `FREE`, and the Gratuito's
month starts there. It counts at once (`AthletePlans.forget`), leaves a line in `account_changes`
(`PLAN`, before and after) and a `SECURITY` line `Plan changed by admin <id> for user <id>: <before> -> <after>`. **The other
admin's row is read-only**, and the server refuses a change to it with a 403 (DECISIONI 2026-11-22 (10), punto 7): an admin
changes the other admin only by hand. Every row says the AI spend of today and of **the month of that athlete's plan**,
from its renewal day (`RenewalMonth`, Europe/Rome, the same month the cap counts; «Senza limiti» from the 1st), against the
plan's month cap from `app.ai.month-usd.*` (§8: 2,81 $ Pro, 0,34 $ Gratuito, 1,31 $ the trial; in dollars like the OpenAI invoice since 27/11, the same caps as the 2,50 € and 0,30 € of 24/11) - and the last
access with its hour, Europe/Rome («Oggi 18:42 · 35 nel mese»; `users.last_seen_at`, V247, below), with the
openings of today and of the same month (`app_opens`). Since 22/11 evening the row also shows **the account's email** (to the
admins only). Three queries a page, never one a row. Until the merge with the caps per plan (22/11) it was the calendar month for everybody, with the caps written in
`AdminUsers`.
**Deleting an account from «Utenti»** (22/11, Luca: *«la possibilità di eliminare account (droppa tutti i suoi dati)»*;
DECISIONI 2026-11-22 (10), the evening note). The athlete's plan sheet ends with the red row «Elimina l'account»; a row
without the plan sheet (waiting, suspended) opens the confirmation directly. The admin **types the account's email again**,
then answers «Sì, eliminalo». **It cannot be undone.** It goes down the athlete's own road (`GdprService.erase`): the import
jobs and health consents are taken first, so work in flight finishes and goes with the account; one `DELETE` cascades to
every table, with the remembered devices (`persistent_logins`, by email); the files after the commit; and the account's
sessions end at once. What remains is the test-agreement proof (ten years) and the backups made before. **Refused with a
403**: one's own account (that one goes from «I tuoi dati», with the password) and the other admin's; a pending account with
an admin's email *can* be deleted. At most ten deletions an hour per admin (`AdminUsers.DELETIONS_PER_HOUR`); a wrong email
deletes nothing and does not count. The `SECURITY` log says `Account deleted by admin <id>: user <id> (DELETED)` - ids only;
the database keeps no row of it (the account's `account_changes` go with it). `Files left on disk after an erasure userId=…`
means the same as for the athlete's deletion (below). The SQL fallback, for when the app is down, is two statements in one
transaction - the remembered devices by email first, since nothing cascades to them - and the sessions end within a minute
(`SessionTerminator`); a `.FIT` waiting in the queue stays on disk, under `/data/fit/<id>/`:

```sql
BEGIN;
DELETE FROM persistent_logins WHERE lower(username) = lower('someone@example.com');
DELETE FROM users WHERE email = 'someone@example.com';
COMMIT;
```

The SQL below is the fallback, with the day the month of the plan starts:

```sql
-- give a tester Pro, from today (a trial not started yet is used up)
UPDATE users SET plan = 'PRO', plan_since = now(), trial_owed = false WHERE email = 'someone@example.com';

-- back to Gratuito, its month from today, and a trial still running ends now
UPDATE users SET plan = 'FREE', plan_since = now(), trial_owed = false,
       trial_ends_at = CASE WHEN trial_ends_at > now() THEN now() ELSE trial_ends_at END
 WHERE email = 'someone@example.com';

-- an admin that lives its saved plan instead of «Senza limiti» (false again to go back)
UPDATE users SET admin_lives_plan = true WHERE email = 'admin@example.com';

-- who is on what, and who is on trial
SELECT email, plan, plan_since, trial_ends_at, trial_owed, admin_lives_plan FROM users ORDER BY created_at;
```

A plan changed by hand counts **within ten minutes** (the plan in force is kept that long per account, `AthletePlans`), or
at once after a restart. The plan in force is computed and never stored: an admin (`ADMIN_ACCOUNTS`) with
`admin_lives_plan = false` is «Senza limiti»; a trial running is «Prova Pro»; otherwise the saved plan. The athlete
reads it on «I tuoi consensi». Each plan has its own AI ceilings (`PlanCaps`, §8) and its own functions (`PlanFeatures`,
§8 «What each plan can do»). **The month of a plan** starts at `plan_since` for Pro (the registration if it is
empty), at the start of the trial for the trial, and for the Gratuito at the latest of `plan_since`, the end of a trial
already over and the registration: going back to Gratuito restarts its month. **V245 writes `plan_since = now()` on every
account that exists when it runs** (Luca, 22/11): the Gratuito accounts of today start their month on the day of the deploy,
not at the registration, so the AI they spent before the euro caps existed does not stop them from the first minute.

**Then write to the athlete**, at the address of the account, to say they can sign in. The registration page
promises it before the fields (taglio 10, T10-D16: «ti contattiamo all'indirizzo che ci lasci»), and nothing
in the application sends that message: an account activated in silence is one whose owner still thinks it is
waiting.

The value is case-sensitive and constrained to `PENDING`, `ACTIVE`, `SUSPENDED`. Anything the
application does not recognise is read as `PENDING`, so a hand-edited row fails closed rather than
open. `SUSPENDED` is the deliberate lock-out and is not undone by waiting. **What the athlete reads**
(since 2026-09-27, taglio 10, D3): with the right password, «Questo account è sospeso.» and, when
`SUPPORT_EMAIL` is set, «Scrivici a … per saperne di più.»; with a wrong one, «Credenziali non valide.» like
any other address. Until then a suspended account read that it was waiting to be activated. The sessions the account
already has open end within a minute, with no restart (scan S-114): `SessionTerminator` asks once a
minute which of the signed-in accounts are still `ACTIVE`, and the same goes for an account deleted
from another device. The column replaced
`users.enabled` in migration `V70`; when email confirmation arrives it will be the link in the email
that writes `ACTIVE`, and nothing around it has to change.

**Numbers saved ten times too big, to look at (taglio 10, D6; read-only, not run).** Until 2026-09-27 the
guided setup's weight, target weight and weekly kilometres were number fields, and Chromium in Italian drops
the comma typed on the keyboard: «39,5» kg was saved as 395, and as that day's weigh-in; «12,5» km as 125.
Height and circumferences ten times too big were out of bounds and refused. Nothing is corrected by the
release: whether to fix a row by hand or to ask the athlete is Luca's decision (DA-FARE §23), and the
kilometre threshold that looks wrong is Davide's.

```sql
-- body weights of 250 kg or more on the profile, and the weigh-ins that went with them
SELECT u.email, u.weight_kg, u.created_at FROM users u WHERE u.weight_kg >= 250;
SELECT u.email, w.weighed_on, w.weight_kg FROM weight_entries w JOIN users u ON u.id = w.user_id
 WHERE w.weight_kg >= 250 ORDER BY w.weighed_on;
-- target weights of 250 kg or more
SELECT email, target_weight_kg FROM users WHERE target_weight_kg >= 250;
-- weekly kilometres above a threshold Davide chooses (here 100: «12,5» saved as 125 is above it; with
-- 150, the example of the paragraph above was not found)
SELECT u.email, d.discipline, d.weekly_km FROM user_disciplines d JOIN users u ON u.id = d.user_id
 WHERE d.weekly_km > 100 ORDER BY d.weekly_km DESC;
```

Myono does **not** expose a synchronous self-service ZIP export endpoint. The former
`POST /privacy/export` route and ZIP-generation code were removed because a very large account should
not be able to turn a single browser request into an unbounded database, memory and filesystem job.

The following self-service controls remain:

- delete the account and its stored data after password confirmation. Since 2026-09-27 (taglio 9, after the
  verifications) the transaction takes the health consents and the import jobs first, like the reset, so a
  `.FIT` being imported or a phone upload half way through finishes and goes with the account (it was a
  deadlock, and the account stayed); the files on disk go **after** the commit.
  **If the `SECURITY` log says `Files left on disk after an erasure userId=…`**, the rows are gone and that
  athlete's folder could not be removed: delete `/data/fit/<userId>/` (`app.storage.path`) by hand. The same line comes from
  the reset;
- erase recorded history while keeping the account/profile after password confirmation. It clears
  every table of recorded history - the list is `AccountResetRepository`'s, and a test checks it
  against the schema - the weight log, the planned/proposed week (the proposals' tables stay, unread, since
  2026-10-09) and the health readings among
  them, **together with the health consent**, so the phone's health card asks for it again. What
  it deliberately keeps is the AI spending ledger, the profile photo, goals, disciplines and the
  hours, each for a reason stated in `AccountResetRepository`. *(This said "fifteen tables"
  until 2026-09-24, when they were twenty-six: scan S-129.)*
- delete individual activities and AI-memory notes through their normal product controls.

And an admin can delete an account from «Utenti», with the email typed again, by the same road (above).

Removing the ZIP button does not remove an individual's legal rights. Requests for access or data
portability are handled operationally through the contact channel stated in the privacy notice and
within the applicable legal deadlines (one month, GDPR art. 12.3).

**How to answer one (dal 25/09/2026, scan S-034).** `scripts/export-athlete.sql` writes everything
of one athlete as JSON Lines, one line per database row:

```
psql "$DATABASE_URL" -X -At -v ON_ERROR_STOP=1 -v FETCH_COUNT=2000 \
     -v uid=<athlete id> -f scripts/export-athlete.sql > export.jsonl
```

- The athlete id is `users.id`, found from the email the request came from. **Answer only to the
  address on the account**: a request from any other address is somebody asking for another
  person's health data.
- An empty file means the id does not exist.
- What stays out, and why, is written at the top of the script: the password hash,
  the claim token of an import, the path of a `.FIT` on disk, the vector of a note (the note itself
  is exported), and the remembered devices. `AnAthletesDataLeavesWholeIT`
  runs the script against a real database and fails when a new table is not in it.
- A year of per-second heart rate is millions of lines: expect tens to hundreds of MB. It reads one
  athlete's rows by index; run it outside the evening peak all the same. `FETCH_COUNT` keeps psql at
  about 10 MB whatever the size: keep it on the command line (without it, a million lines held 248 MB
  of the laptop's memory, and so did the script until 25/09, which began with `WITH` and made psql
  ignore it: S-236).
- The file is health data. Send it compressed and password-protected, give the password through
  another channel, and delete the local copy once sent.

`users.consented_policy_version` says which version of the privacy notice the account accepted at
sign-up (`V116`). Accounts created before 25/09/2026 have it empty: the version was not recorded.

**Before public registration is opened**, the privacy notice must contain real controller/contact
information. Placeholder company/contact details are not production-ready. As of 2026-08-31 the
notices name the controller as the team that runs Myono (the app's name since 2026-11-09), in Italy, with the old mailbox as
the contact route (`info@myono.it` since 2026-11-12, notice 1.28), and state that the legal name, registered office and VAT number will appear there
once Myono is a company. That is what has to be revisited at incorporation.

Current product, deployment and marketing copy must not claim that users can download a ZIP archive
inside the application.

---

## 2. What production needs

At minimum:

| Service | Why |
| --- | --- |
| Java application container | Runs Myono |
| PostgreSQL with TimescaleDB + pgvector | Primary data, telemetry and vector memory |
| HTTPS/public domain | Secure browser sessions |
| Off-site backups | Database recovery (`.FIT` files are deleted after import, §6.2) |
| OpenAI API key | Required for AI-backed coach/photo features |

You do **not** need Redis, a message broker, Kubernetes or a separate frontend runtime for the core
application.

The application is intentionally a modular monolith: one application process and one database are the
normal starting topology.

---

## 3. There is one deployment path, and it is Railway

**Removed on 2026-09-17: the VPS topology and both Compose files.** `compose.yml` (Caddy, app, db),
`compose.dev.yml` (the development database) and `deploy/Caddyfile` are gone, and so is this section's
former content — server preparation, DNS, `git clone` into a directory under `/opt`, `docker compose up -d --build`.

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

The `ENTRYPOINT` of the `Dockerfile` pins the heap at **1536 MB** (512 MB until 2026-09-23)
rather than a percentage of the container. The percentage looks like the right answer — it is the container-aware one — and it has a
fault that cost real money: it ties the heap to a number that is changed somewhere else. With
`MaxRAMPercentage=55` on an 8 GB container the JVM was entitled to 4.4 GB, and when the container
limit went from 8 GB to 4 GB the heap halved without anyone touching a line of code.

Railway bills memory **actually occupied**, not the limit, so that ceiling is the bill: mid-month,
with one active user, $3.96 of a $4.14 invoice was memory.

**Two settings, two places, and they are related:**

| what | where | value |
|---|---|---|
| how much the JVM may take | `Dockerfile`, the `ENTRYPOINT` (until 2026-10-03 `JAVA_TOOL_OPTIONS`, see below) | `-Xmx1536m` |
| how much the container may take | Railway → service → limits | **3 GB**, 2 vCPU (memory set 2026-09-23, it was 2 GB; 2 vCPU read on 2026-11-05 - 5 since 2026-09-23, 6 before) |
| how much the database may take | Railway → `Postgress + Timescale` → limits | **2 GB**, 2 vCPU (set 2026-11-05; it was 8 GB and 8 vCPU, the default, against 0.1 GB used) |

**Why the heap is in the `Dockerfile` and not in Railway.** Railway decides the size of the box; the
JVM does not read that panel. Left without an `-Xmx` it takes a percentage of whatever box it finds
(25% by default), so moving the Railway slider would move the heap — and the bill — without anyone
deciding it. In the `Dockerfile` the number is next to the code, changes in a reviewed commit, and is
the same locally, in CI and in production.

**On the command line, not in a variable** (since 2026-10-03, scan S-242). The six options (`-Xmx1536m`,
G1, the periodic GC, the two free ratios, `ExitOnOutOfMemoryError`) were in `ENV JAVA_TOOL_OPTIONS`,
and with it the JVM writes `Picked up JAVA_TOOL_OPTIONS: …` to stderr at every start, which Railway
files under **error**: 81 of the 87 error lines of a week were that one. Now they are in the
`ENTRYPOINT`, identical, and the error filter on Railway shows only real errors - a start that writes
an `error` line is worth reading again. Do not set `JAVA_TOOL_OPTIONS` or `JDK_JAVA_OPTIONS` on the
service to add an option: both print the same line (and `JAVA_TOOL_OPTIONS` would come *before* the
command line, so the `ENTRYPOINT` wins on any option set in both). A new option goes in the
`Dockerfile`, and `TheJvmOptionsAreOnTheCommandLineTest` lists them. Railway has no custom start
command on `Myono` (read 2026-10-03): one would replace the `ENTRYPOINT`, options included.

**Changing the database's limits restarts it.** On 2026-11-05 the change from 8 to 2 GB redeployed
`Postgress + Timescale`: PostgreSQL was down from 01:31:50 to 01:32:09 UTC, the application could not
connect until about 01:32:21 (the import poller logged `Connection is not available` every 8 s) and
then reconnected on its own. About half a minute without a database: do it at night, as that one was.

**Operator step with the 1536 MB heap** (done 2026-09-23): the service's memory limit is **3 GB** on
Railway. At 2 GB, 1.5 GB of heap plus 0.5–0.8 GB outside it can reach the container limit during a photo peak,
and the kernel kills the process instead of the JVM saying why.

**The container limit is not the saving, and it is worth being clear about which of the two is.**
The `-Xmx` is: it is what the JVM actually occupies, and occupancy is what is billed. The container
limit is a ceiling — lowering it does not by itself remove a byte from the invoice, it only decides
at what point the process is killed. That is why it is set *generously* rather than tightly: 3 GB
against a 1.5 GB heap. Metaspace, thread stacks, native buffers and the code cache live **outside**
the heap and no `-Xmx` governs them, and a 25 MB photo upload or a large FIT import passes through
them; a 1 GB ceiling would be close enough to turn one of those into an OOM kill that looks exactly
like a leak and is not one. 1.5 GB above the heap is far enough away to be quiet, and near enough
that a genuine runaway still stops — and 3 GB held full for a month is ~30 $ of RAM, which is the
worst case this setting allows. With the periodic GC below, an idle application still sits near
0.5 GB whatever the heap ceiling: the larger heap is paid for only during peaks.

**Why 1536 MB.** The legitimate peaks, added up: ~150 MB of baseline, ~600 MB for a six-photo diet
sheet (Spring AI round-trips the base64 through JSON, about ten times the photos' size — production
scan S-048), ~200 MB for a 50-megapixel profile picture. At 512 MB the diet sheet alone ended the
process. A larger heap moves S-048 rather than closing it; the fix is resizing photos before the
model.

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

**From V108 every migration starts with `SET LOCAL lock_timeout = '5s';`** (scan S-041,
`EveryNewMigrationSetsALockTimeoutTest`). During a deploy the old container is still serving: a
migration that queues behind a long request blocks everybody who arrives after it, and one that takes
two tables in an order a request takes them the other way is a deadlock. With the timeout it fails in
five seconds instead, the application does not start, and with the healthcheck of §6.4 in place the
previous deploy keeps serving. If it happens, redeploy at a quiet moment; do not raise the timeout.
One table per migration where it can be done.

**And every migration has its checksum in `src/test/resources/applied-migration-checksums.txt`**
(scan S-029): the test prints the line to add for a new one, and refuses an applied one that changed.
`flyway repair` runs at start-up only with `APP_FLYWAY_REPAIR_ON_BOOT=true` (§6.3).

**`V95__the_indexes_that_were_missing.sql`** adds seven indexes and nothing else. No row changes,
no column changes, every query that worked before works identically after, and `IF NOT EXISTS` makes
it repeatable. **The one thing to watch is the lock.** `CREATE INDEX` — not `CONCURRENTLY`, because
Flyway runs each migration in a transaction and `CONCURRENTLY` cannot — takes a lock that blocks
*writes* to that table while the index is built. Reads are unaffected. On the seven tables it
touches, at their current size, that is milliseconds and it happens once, at start-up, before the
application accepts traffic. **It stops being milliseconds when those tables get large**, and the
one to watch is `workout_exercise_notes`, which grows with every exercise of every gym session of
every athlete: past a few million rows, an index build on it is minutes of blocked writes, not
milliseconds. If a migration ever needs an index on a table that big, it goes in its own release
window, or as a `CONCURRENTLY` statement run by hand outside Flyway and then declared to Flyway as
applied.

What the seven fix, if a slow page or a slow deletion ever needs explaining: one of them,
`idx_chat_conversations_user`, is a read path — `chat_conversations` was the only table with a
`user_id` and no index starting from it, so opening the chat read *every athlete's* conversations to
find one athlete's latest. The other six are foreign key columns with no index, where the cost is
paid on **deletion** rather than on reading: PostgreSQL indexes the referenced side, never the
referencing side, so each deleted row triggered a full scan of the referencing table. Measured on a
real PostgreSQL 16 before writing them: 566 ms against 1.5 ms for twenty deletions with a 500,000-row
referencing table, and 19.8 ms against 0.040 ms for the chat lookup over 200,000 conversations.
`EveryForeignKeyIsIndexedTest` is what keeps the next one from being added without an index.

**`V134__what_an_answer_looked_at.sql`** (04/10, `docs/DECISIONI.md` 2026-10-04 (8)): one nullable column on
`chat_messages`, `looked_at varchar(400)`, with no default - no rewrite of the table, instant on any size. Nothing
to do by hand.

**`V133__a_race_and_its_run.sql`** (04/10, `docs/DECISIONI.md` 2026-10-04 (7)): two columns on `athlete_events`,
`activity_id uuid` and `activity_chosen boolean not null default false`, a foreign key to `activities(user_id, id)`
and a partial index. Instant on a populated table: the columns are empty, the default needs no rewrite, and the
foreign key validates nothing but nulls. **It needs PostgreSQL 15 or later**: the foreign key is `ON DELETE SET
NULL (activity_id)`, the column-list form, so that deleting a workout empties the race's run and leaves `user_id`
alone. Production and the tests are on 16 (§6.1); a restore onto an older major would fail on this migration.
Nothing to do by hand.

**`V132__one_conversation_per_athlete.sql`** (04/10, `docs/DECISIONI.md` 2026-10-04 (1)): one conversation per
athlete. The migration moves every athlete's messages to their most recent conversation, deletes the other
conversation rows (a proposal still pending on an old thread goes with them; it had expired anyway) and adds a
unique index on `chat_conversations(user_id)`. **Not reversible**: which thread a message came from is not
kept. Row counts to expect: `chat_messages` unchanged, `chat_conversations` down to one per athlete who ever
wrote. Nothing to do by hand.

**`V131__a_habit_says_its_numbers.sql`** (03/10, `docs/DECISIONI.md` 2026-10-03 (38)): one nullable column,
`ai_memory.habit_detail varchar(160)`, metadata only. The night fills it on its first run after the deploy with
the numbers behind each habit («7 sedute di forza saltate su 12 in agenda, ultime 4 settimane»); until then the
page and the prompt show the sentence alone. Nothing to do by hand.

**`V129__a_habit_has_a_key.sql`** (le abitudini, 03/10, `docs/DECISIONI.md` 2026-10-03 (26)): adds
`ai_memory.habit_key` with a partial unique index per athlete, `ai_memory.hidden_at`, makes
`ai_memory.embedding` nullable, and adds `planned_sessions.skip_note` - catalogue-only changes, no
rewrite. **The first night after the deploy** (`app.ai.insight-cron`, 03:00 Europe/Rome) rewrites
every active athlete's habits from their record and deletes the model-written `INSIGHT` rows that
have no key: expect `Habits complete: N athlete(s) with habits, W written or changed, D dropped` in
the log, with D counting the old rows. The job no longer calls the provider, so `ai_calls` stops
showing `service:insight` rows from that night on.

**`V117__what_the_provider_had_cached.sql`** (contesto del coach, passo 1, 25/09): adds
`ai_calls.cached_input_tokens`, nullable, no default - a catalogue-only change, no rewrite of the
table. Filled from the next call on; older rows stay empty, which means "not recorded", not zero.

**`V116__the_consent_says_which_text.sql`** (scan S-034): adds `users.consented_policy_version`,
nullable and without a default, so PostgreSQL changes only the catalogue and does not rewrite the
table. New sign-ups write it; existing accounts stay empty, and nothing reads it yet except the
export. When the privacy notice changes, `UserAccount.POLICY_VERSION` goes up with it (a test keeps
the two equal), and asking the athletes who consented to an older text again is a feature still to
build: this column is what makes it possible.

**`V115__a_race_takes_its_result_with_it.sql`** (scan S-176, decided by Luca on 2026-09-24): a race
removed from the calendar now takes its declared result with it. The migration **deletes the results
already left without a race** - every result is created from a race, so one without is always the
remains of a removed race, invisible on every page and still counted in the records - and switches
the foreign key from `SET NULL` to `CASCADE`. The old code keeps working during the deploy: nothing in it
needs a result without a race - the records simply stop counting the ones the migration deletes. The
rows deleted are gone; that is what was decided.

**`V113__columns_nobody_reads_stop_being_written.sql`, then `V114`**: the columns nobody reads
(scan S-164) go in two deploys, never one. V113 only drops the NOT NULL of the steps and sleep read
windows, and ships with the code that stops using all ten columns. **V114, with the `DROP`s, goes out
only after that deploy is `SUCCESS`**: during a deploy the previous container is still serving, and
code that still maps a dropped column fails on every read of it - tried on the bench, the previous
code does not even start. Dropping a column is instant in PostgreSQL (the space comes back with the
next rewrite of the table), and the data in it is gone: that is what was decided. **Done on
2026-09-24**: V113 went out with the merge `f6edb03` (deploy `SUCCESS`), V114 in the deploy after it.
If V114 ever fails in a new environment, the likely cause is an object created by hand that depends on
one of the columns: the previous deploy keeps serving, and the object is what to look for.

**`V112__a_consent_says_to_which_text.sql`** adds two columns to `health_consents`: `text_version
NOT NULL DEFAULT 1`, which is a catalogue change and rewrites nothing, and `renewed_at`, nullable.
Every consent already there becomes version 1, the text that said steps and sleep did not reach the
AI coach (scan S-130). **What the athletes see after the deploy**, only with the pilot
(`app.health.enabled`) on: whoever had consented is asked again on the Connections card, the reading on opening waits for
the answer, and until then their steps and sleep are not in the coach's prompt. Nothing is deleted,
and nobody needs to do anything by hand.

**`V110__two_indexes_nobody_reads.sql`** and **`V111__an_orphan_function.sql`** drop two indexes
no query uses (`idx_ai_memory_updated`, `idx_users_account_status`) and a function no trigger calls
(`touch_ai_memory_updated_at`), scan round 3. No row or column changes, and `IF EXISTS` makes them
repeatable. The one thing to know: `DROP INDEX` takes `ai_memory` and `users` exclusively for an
instant, so a request holding either at deploy time makes the lock timeout stop the deploy, and the
previous one keeps serving - redeploy, as above.

**`V107__what_an_exercise_loads.sql`** adds four columns to `training_plan_exercises`
(`muscle_load` with a `CHECK` against a closed list, `read_name`, `lighter_alternative`, and
`load_set_by_athlete NOT NULL DEFAULT FALSE`) and two to `workout_exercise_notes` (`left_out NOT
NULL DEFAULT FALSE`, `replaced_from`). No backfill in SQL: existing exercises start unread, and they
are read on the next write of their plan or the first time the home or a workout looks at them - a
name the table in `ExerciseTable` knows costs nothing, the others go to the model in one call per
athlete, through `AiBudgetGuard` under the feature name `exercise-load`. **To watch after the
deploy:** the log line `Exercise loads read for user … (n from the catalogue or the table, m asked)` (until 10/10 it
said `n from the table`: since then an exercise linked to the catalogue takes its load from the catalogue and is never
asked), and the ledger
rows for `exercise-load` - the first day after the deploy carries the backlog of every existing
plan, bounded to forty exercises per athlete per round and to one page-triggered round per athlete
every thirty minutes. `ExerciseTableTest` keeps the enum and the constraint in step.

**`V106__the_week_can_be_rearranged.sql`** adds four nullable columns and two `CHECK`s, no
backfill: `planned_sessions.session_kind` (the session's kind, written by the programme generator
from now on; older and hand-written rows stay NULL and the kind is derived in Java),
`users.separate_run_and_gym` and `users.never_train_days` (a 0–127 bitmask), and
`chat_conversations.rearrangement_undo` / `rearrangement_undo_at` (the inverse of the last
rearrangement confirmed in that conversation, overwritten by the next one — it does not grow).
Nothing to watch after the deploy. `WeekHabitsTest` keeps `SessionKind` and the constraint in step.

**`V105__what_kind_of_athlete.sql`** adds `users.athlete_type`, nullable, with a `CHECK` against a
closed list. Nothing to backfill and nothing to watch: NULL means "they have not said", which is a
legitimate answer the coach handles by saying nothing. `WhatKindOfAthleteTest` keeps the enum and
the constraint in step — the same guard as the consent scopes, written after a mismatch there
answered 500 on a screen that could only say "check your connection".

**`V104__every_row_says_when.sql`** adds `created_at` and `updated_at` where they were missing —
seventeen tables and thirty-one respectively — plus one `set_updated_at()` function and a
`BEFORE UPDATE` trigger on all forty-one. **No table rewrite:** the columns are added without a
default (a catalog change) and the default is set afterwards with `ALTER COLUMN ... SET DEFAULT`,
which only applies to new rows. A `NOT NULL DEFAULT now()` would have rewritten `activities` and
`chat_messages` row by row, holding the lock for the whole time — and the migration runs at boot,
so the application would not answer until it finished. Watch the boot log once on the first deploy;
on a populated database it should still be seconds, not minutes.

**Rows that existed before keep `NULL`**, which means "before this migration". They are not filled
in: writing `now()` would claim every row was created today, and a wrong date gets read and
believed. **`telemetry_samples` is deliberately out** — the hypertable's rows are immutable samples
that already carry `time`, inserted thousands at a time; sixteen bytes a row on hundreds of millions
of rows is disk and backup paid monthly for a column nothing reads. `EveryTableSaysWhenTest` refuses
the next table that arrives without the two columns and the trigger.

**`V103__when_a_record_was_written.sql`** adds one nullable column, `athlete_records.updated_at`.
`ADD COLUMN` with no default and no `NOT NULL` is metadata only on PostgreSQL 11+ — no table
rewrite, no lock worth the name, on a table that holds a few rows per athlete anyway. Nothing to
backfill: NULL means "never corrected since it was written", and filling it with `created_at` would
claim the opposite. **Retention:** it goes with the row it belongs to, cascading from `users`.

**`V102__a_record_the_athlete_does_not_want.sql`** creates `athlete_hidden_records`, empty at deploy
time and `ON DELETE CASCADE` from `users`. Nothing to watch. **Retention:** it is the athlete's own
decision — "do not count this record" — and it stays until the account goes, like their notes. No
nightly job touches it; it grows by one row each time somebody removes a computed record, which is
to say almost never.

**`V100__injuries_have_a_history.sql`** and **`V101__records_written_by_hand.sql`** create two
small tables, `athlete_injuries` and `athlete_records`, both empty at deploy time and both
`ON DELETE CASCADE` from `users`. Nothing to do and nothing to watch: a `CREATE TABLE` takes no
lock on anything that exists.

**Retention, since every new table owes an answer to it:** both are the athlete's own history and
stay until the account goes — an injury from two years ago is exactly the thing a coach needs to
know about, and a hand-written record is a number nobody can recompute. No nightly job touches
either, deliberately. They grow with what an athlete types by hand, which is a few rows a year,
not with what a device records.

**`V78__athlete_event_sport.sql`** adds a nullable `athlete_events.sport`. Nothing to do at deploy
time. Null is a real value here and not a gap to backfill: only a race, a test and a return to
training have a discipline — an operation does not, and "something else" cannot be known — and rows
written before the column existed stay null because nobody can guess for them. They are corrected
from the row's form on «Gare, eventi e obiettivi» (`/programma`), where a tap on the home's row
also lands.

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

### Imports of `.fit` files, and the two limits that keep them inside the heap

A `.fit` upload is refused over **4 MiB**, and the parser reads records in a stream, counting as it
goes: past the sample ceiling it stops reading and the job ends `FAILED` with a message the athlete
can act on. The ceiling in force is the smaller of `app.import.max-samples` (500,000) and what a
quarter of the heap can hold at 192 bytes per sample — about 2.1 million on `-Xmx1536m`, so the
configured 500,000 is the one in force — and the application logs the reduction at start-up when the
heap is what decides.

Both exist because the cap used to be checked *after* the SDK had materialised every record: a 7 MB
file needed 641 MB to get that far, so it killed the process instead of the job (security audit of
September 2026, C-2). Which is also why **a RUNNING import left behind by a restart is now failed
rather than retried**: if it took the process down once, retrying it takes the process down again,
every time it comes back. The athlete is told to upload the file again if it should be retried.

**What an import keeps, and how many a day** (scan S-088). A valid file could carry half a million
readings and every one was written: one upload of twenty such files filled the 500 MB volume and
PostgreSQL stopped writing for everybody. Now an activity keeps at most **3,600** readings - those
inside its own session, thinned evenly, three times what a chart draws - and the heart-rate zones
count the seconds between readings (up to 30) rather than the readings. And an athlete queues at most
**60 files in a rolling day**, counted in `import_jobs`; the file over the limit is not even stored,
and the athlete reads `import.upload.daily-limit`. Worst case, some tens of megabytes a day for the
most determined account, which the disk alert of S-008 would see.

---


## Time limits: the database, the provider, the background work

Nothing here had a limit, and each is a way for ten connections or twenty call permits to be held
until a restart.

- **Every database connection** carries `statement_timeout = 30s` and
  `idle_in_transaction_session_timeout = 60s` (`spring.datasource.hikari.data-source-properties.options`,
  scan S-135). A query stuck behind a lock - a migration holding `ACCESS EXCLUSIVE` during a deploy -
  used to keep its connection for as long as it liked. The two erasures that can take longer,
  resetting the data and deleting the account, lift the limit to ten minutes for their own
  transaction (`AccountResetRepository.allowALongErasure`); a migration that can take longer sets
  its own (`src/main/resources/db/CLAUDE.md`). In the log a hit reads *"canceling statement due to
  statement timeout"*: find the query, do not raise the limit for everybody.
- **The driver keeps the row out of its messages** (`logServerErrorDetail=false`, scan S-136): a
  violated constraint used to write *"Failing row contains (...)"* - the whole row, a check-up's text
  included - and exception messages reach the log.
- **The provider**: 5 s to connect, 60 s to answer (`AiConfig`). One retry on what a second attempt
  can fix - a 5xx, a 429, a refused connection - and **never on a read timeout** (scan S-134): a hung
  provider held a call permit and the athlete for 121 seconds, measured, instead of 60.
  Dal 18/10 (Spring AI 2) Chat Completions passa dall'SDK di OpenAI: le stesse regole le applica `ModelCallLimits`,
  e il ritentativo dell'SDK è spento (`spring.ai.openai.max-retries=0`, `spring.ai.openai.timeout=125s` come tetto
  dell'intera chiamata). Sono in `application.properties`: su Railway non si imposta niente.
- **The work behind `@Async`** - the memory's embeddings, the reading of a message for notes, the
  reading of exercise loads - runs on the `async-` executor: 4 at once, 100 waiting, and past that a
  task is dropped with `Background task dropped: N already waiting` in the log (scan S-096). It used
  to run on a new platform thread per task, with no ceiling. That line in the log means something is
  looping or the provider is slow; every one of those tasks is best effort, so nothing breaks, but
  it is worth a look.

## 4. Backups and recovery

A production deployment is not ready for real user data until backup **and restore** have been tested.
Back up the database: it is the only thing there is (the `.FIT` originals are deleted after import).

Example database dump. The connection string is the Postgres service's own, read from Railway rather
than typed here — it rotates, and a copy in a crontab is a credential nobody remembers having made:

```bash
30 2 * * * pg_dump -Fc "$MYONO_DATABASE_URL" > /backups/myono-$(date +\%F).dump
```

Copy backups off the machine that made them. A backup on the same disk as the database does not
protect against disk or server loss, and one that only ever lived on the deploy host does not protect
against losing the host.

**How long a backup is kept is not decided yet** (Luca, `docs/lavoro/DA-FARE.md` §23). It matters beyond the
disk: an account deleted today is still in the backups made before, and the deletion sheet and the privacy
notice (§7) say so without a number of days - they will say the number when there is one. A backup kept for
ever keeps every deleted account for ever.

Test restoring regularly, for example into a disposable database:

```bash
pg_restore -d "$MYONO_TEST_DATABASE_URL" --clean < /backups/myono-2026-09-24.dump
```

**Never with a dump inside the repository's folder.** A dump is every athlete's health data, and one
`git add -A` puts it in a history that is for ever. The `.gitignore` refuses `*.dump`, `/backups/`,
root-level `.sql` files, keys and heap dumps (scan S-181), but the safe place is a path outside the
checkout, as above.

There is no file storage to back up: uploaded `.FIT` files are deleted as soon as they are imported
(§6.2), and everything they carried is in the database.

> **2026-09-17.** These two commands used to run through `docker compose exec -T db` against a VPS
> that no longer exists. A backup procedure that names a container nobody runs is worse than none: it
> reads like a solved problem.

### Rolling back a deploy

Railway puts a previous deployment back from its Deployments list, and that is the rollback, with
one condition: the database. Migrations only go forwards and there is no down migration, so the old
code starts on top of the newer schema. Flyway lets it, because by default it ignores applied
migrations newer than the ones it knows; Hibernate's `validate` lets it only if every table and
column the old code maps is still there. So **an additive migration (a new table, a new nullable
column, an index) can be rolled back over; one that drops or renames something the old code reads
cannot**, and the old container fails validation and never starts. Verified on 2026-09-24 with
Flyway on PostgreSQL 16 (scan S-129). Hence the rule for writing them: a removal goes in a later
deploy than the code that stopped using it. A new `NOT NULL` column without a default is additive
in shape and not in effect, because the old code's inserts fail: give it a default. To undo a
migration, write a new one that goes forwards.

---

## 5. Local development and verification

```bash
cp .env.example .env

docker run -d --name myono-db -p 127.0.0.1:5432:5432 \
  -e POSTGRES_DB=myono -e POSTGRES_USER=myono -e POSTGRES_PASSWORD=myono \
  -v myono_pgdata:/home/postgres/pgdata timescale/timescaledb-ha:pg16

mvn spring-boot:run "-Dspring-boot.run.profiles=local"
```

The app is available at `http://localhost:8080`. Stop and start the database with
`docker stop myono-db` / `docker start myono-db`; the data is in the named volume and survives both.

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

`mvn test` needs no Docker. `mvn verify` adds the integration classes - every `*IT`, from
`SchemaMigrationIT` and `ActivityIsolationIT` to one per query that needs a real PostgreSQL - which
start the TimescaleDB image through Testcontainers. **Without a running
daemon they skip themselves silently**, and what goes with them is the only check that the migrations
apply and that an athlete cannot read another athlete's rows. CI runs `mvn -B verify` on every pull request
to `main` (since 2026-11-12; on every push until then), so the cover is not lost, only moved to the pull request. With `ddl-auto=validate`, a migration that is
wrong is not a red test — it is an application that will not boot.

**The test reports are uploaded only when the build fails** (since 2026-10-10), kept seven days, and the
upload can never fail the job. Until then they went up on every push - about 1,900 files, kept 90 days -
and the account's artifact storage filled: the CI on `main` was red with "Build and test" green, on
"Artifact storage quota has been hit" (run 1796). On the same day Luca had all 1,297 stored reports
deleted (2.4 GB); GitHub recalculates the usage within six to twelve hours. If the quota ever fills again,
the artifacts can be listed and deleted from the repository's Actions page or with the REST API
(`DELETE /repos/{owner}/{repo}/actions/artifacts/{id}`) - deleting is the owner's call.

---

## 6. Railway deployment

Railway can run the application container, but the database must provide **both TimescaleDB and
pgvector**. A plain PostgreSQL service is not sufficient for the current migrations.

### 6.1 Database

Use a PostgreSQL image/service that already includes both extensions. Migration `V1__init.sql`
requires TimescaleDB primitives, and later schema uses pgvector.

**Production runs an old TimescaleDB, and the tests run a newer one** (scan S-010). The Railway
service uses `ghcr.io/railwayapp-templates/timescale-postgis-ssl:pg16-ts2.13` - TimescaleDB 2.13, from
late 2023, on a tag that never moves, so PostgreSQL 16 does not get its quarterly fixes either. The
integration tests use `timescale/timescaledb-ha:pg16`, which follows the current release: every
migration is proven on a version production does not run.

Upgrading is an operator's job with a maintenance window, because it is the one change here that can
leave the database unable to start. In this order:

1. **A backup, and a restore of it** into a disposable database (§4). Not optional: the next steps
   change the files on the volume.
2. Pick the newest `pg16-ts2.x` tag the same template publishes - **the same PostgreSQL major**
   (16). A different major is `pg_upgrade`, not a tag change, and is a different procedure.
3. Change the image of the database service on Railway and redeploy it. The data volume stays.
4. As the **first** statement of a fresh session, before anything else touches TimescaleDB:
   `psql -X "$DATABASE_URL" -c "ALTER EXTENSION timescaledb UPDATE;"`. The library on disk is new
   and the catalogue is old until this runs; `-X` keeps a `.psqlrc` from loading it first.
5. Check `SELECT extversion FROM pg_extension WHERE extname IN ('timescaledb','vector');`, then
   redeploy the application: Flyway validates at start-up, so an application that starts has reached the database.

If step 4 fails, restore from step 1 on the old tag - which is why step 1 includes the restore.

### 6.1nonies «Annulla» in chat (V277, dal 08/12/2026)

Quattro colonne vuote sotto un `lock_timeout` di cinque secondi: `chat_conversations.pending_action_asked` (`BOOLEAN NOT NULL
DEFAULT FALSE`, se la proposta aperta l'ha chiesta l'atleta) e su `chat_messages` `done_card` e `undo` (testo, la carta del
«Fatto» e come rimetterlo) e `undone_at` (quando è stato annullato). Con un default costante PostgreSQL le aggiunge senza
riscrivere le tabelle. **Niente da fare a mano.** I messaggi di prima restano senza «Annulla». Se servisse vedere quanto si
annulla, in sola lettura: `SELECT count(*) FILTER (WHERE undo IS NOT NULL), count(*) FILTER (WHERE undone_at IS NOT NULL) FROM
chat_messages;` (DECISIONI 2026-12-08 (8)).

### 6.1octies Sette nomi di esercizio si collegano al catalogo (V276, dal 07/12/2026)

Due `UPDATE` sotto un `lock_timeout` di cinque secondi e uno `statement_timeout` di dieci minuti: gli esercizi delle schede e
delle sedute senza collegamento il cui nome, senza maiuscole e punteggiatura, è uno dei sette nuovi sinonimi del catalogo
prendono l'id di quell'esercizio. Nessuna riga nuova, nessun nome riscritto. **Niente da fare a mano.** Se servisse vedere
quante righe ha collegato, in sola lettura: `SELECT catalog_id, count(*) FROM training_plan_exercises WHERE catalog_id IN
('Crunches', 'Butterfly', 'Lying_Leg_Curls', 'Hammer_Curls', 'One-Arm_Dumbbell_Row', 'own_bulgarian_split_squat',
'Barbell_Incline_Bench_Press_-_Medium_Grip') GROUP BY 1;` (DECISIONI 2026-12-07 (2)).

### 6.1septies Una scheda sa se è importata (V275, dal 06/12/2026)

Una colonna su `training_plans` (`imported`, `BOOLEAN NOT NULL DEFAULT FALSE`) sotto un `lock_timeout` di cinque secondi: con un
default costante PostgreSQL la aggiunge senza riscrivere la tabella. **Niente da fare a mano.** Le schede di prima restano
`false`, cioè «Create da te» in «Scegli la scheda»: da dove venissero non lo sapeva nessuno, e non si indovina. Da adesso una
scheda nata da una foto letta (palestra o blocchi) è `true`. Se dopo il deploy servisse saperlo, in sola lettura:
`SELECT imported, myono_wrote, count(*) FROM training_plans GROUP BY 1, 2;` (DECISIONI 2026-12-06 (4)).

### 6.1sexies La marca di un allenamento del telefono, e il suo battito (V274, dal 05/12/2026)

Una colonna vuota su `activity_sources` (`device_brand`, con il suo `CHECK` sull'elenco chiuso di `DeviceBrand`), sotto un
`lock_timeout` di cinque secondi: nessuna riga riscritta. **Niente da fare a mano sul server.** Il server accetta da subito i
due campi nuovi - la marca nei riepiloghi, il battito su `POST /api/health/series` - e con le app installate non cambia
niente: non li mandano, e il corpo di prima resta valido.

**Serve una versione nuova dell'app, su iPhone e su Android**: la marca e il battito li legge il plugin nativo
(`readHeartRate`, `brandOf`), che non è stato compilato qui (né Swift né Kotlin). Da fare: il workflow `mobile` da `main` dopo
il merge, la build su TestFlight e su Play (il canale dei tester), e una prova su un telefono vero con un allenamento di Garmin
in Salute o in Health Connect: la riga dice «Garmin» (o «Myono+Garmin» se unita a una registrazione dal vivo) e la pagina
dell'allenamento ha il grafico del battito e le zone. Il foglio dei permessi di Salute non cambia (il battito era già fra i
tipi chiesti con gli allenamenti); cambia la frase del permesso in `prepare.mjs`, che dice anche l'andamento del battito
(DECISIONI 2026-12-05 (3)).

**Cosa guardare nel registro** (dal 13/12 la riga dice `Phone series on activity …`, 6.1septies): `Phone heart rate on activity … : WRITTEN (n readings)` a ogni serie arrivata, `ALREADY_THERE`
se l'allenamento l'aveva già (un `.FIT` prima), e `no workout of this athlete in the read` se l'id non corrisponde - solo id,
mai valori. Il tetto al minuto è quello dei lotti di allenamenti (`WORKOUTS_PER_MINUTE`, sei): tre serie e un lotto per
lettura ci stanno; un 429 lascia quell'allenamento senza grafico fino all'apertura dopo.

### 6.1tervicies Il passo delle ripetute (dal 26/12/2026)

Niente da fare su Railway e nessuna migrazione: le ripetute dal vivo mandano i metri ogni cinque secondi, come la corsa, e
l'allenamento ha il grafico del passo (DECISIONI 2026-12-26 (2)). Il tetto del corpo passa da 16 a 48 KiB. **Dopo il rilascio**:
il lettore severo rifiuterebbe il corpo di una pagina aperta prima, senza il passo; lo legge
`LiveWorkoutController.IntervalsBodyBefore` (`INTERVALS_READER_BEFORE`), con la riga `Live intervals sent with the body of before
26/12, without the trail` nel registro. **Si toglie dal 28/12**, 48 ore dopo il deploy `SUCCESS`, quando la riga non compare
più: il lettore, il record, la riga e il caso «quello senza il passo» di `TheIntervalsBodyCarriesTheRoundsTest`. **Nel registro**:
`Live workout … pace of N points, WRITTEN` anche dopo `Live intervals … saved`; `its trail did not hold` vuol dire un passo
lasciato fuori, e le ripetute salvate lo stesso.

### 6.1septvicies Una notte scritta a mano (V314)

V314 cambia il vincolo sulla fonte di `health_sleep_nights`: accetta anche `MANUAL`. Nessuna riga cambia; il controllo rilegge la tabella, una
riga per notte, in meno di un secondo. Niente da fare. Quante notti sono state corrette:
`SELECT count(*) FROM health_sleep_nights WHERE provider = 'MANUAL';`.

### 6.1sexvicies Un piano ricorda come sono state chieste le schede (V313)

V313 aggiunge a `macro_cycles` la colonna vuota `gym_asked` (400 caratteri): tabella di poche righe per atleta, non si riscrive, niente da
tenere d'occhio. Resta vuota per i piani di prima. Quanti la usano:
`SELECT count(*) FILTER (WHERE gym_asked IS NOT NULL), count(*) FROM macro_cycles;`.

### 6.1quinvicies Una scheda di un piano ha il suo giorno (V310)

V310 aggiunge a `macro_cycle_cards` la colonna vuota `weekday` con il suo controllo, e cambia l'indice che impedisce i doppioni: tabella di
poche righe per atleta, niente da fare. Durante il deploy l'istanza di prima continua a funzionare: scrive righe senza giorno.

### 6.1quatervicies La guida alla prima Home (V308)

V308 aggiunge a `users` la colonna vuota `plan_guide` con il suo controllo: un `ALTER TABLE` senza riscrittura, niente da fare su
Railway. Chi era già entrato resta vuoto e non vede la guida; tornare alla versione di prima regge, la colonna non la legge nessuno.

Quanti arrivano al piano, e in quanto tempo, si conta: `SELECT plan_guide, count(*) FROM users WHERE plan_guide IS NOT NULL GROUP BY 1;`
(`FIRST` non ha ancora aperto la guida, `AGAIN` l'ha aperta e il piano non è nato, `DONE` è finita).

### 6.1tervicies Il coach che rilegge i piani (V307, dal 28/12/2026)

V307 aggiunge a `macro_cycles` la colonna vuota `coach_review` (300 caratteri): i giorni e il giro delle corse dure che il coach ha
corretto in un piano nuovo (DECISIONI 2026-12-28 (6)). Un `ALTER TABLE` senza riscrittura, niente da fare su Railway; un piano di prima
resta vuoto e si riscrive come sempre. Tornare alla versione di prima dopo V307 regge: la colonna non la mappa nessuno, e i piani
corretti tornano ai giorni di Java alla prima riscrittura.

Da guardare i primi giorni: le righe «Plan review call» nel registro dell'applicazione (secondi, token in ingresso e in uscita) e
«Plan review for user …: days changed/kept, runs …, N exercise(s) changed», che dice quanto spesso il coach corregge. Quanti piani:
`SELECT count(*) FILTER (WHERE coach_review IS NOT NULL), count(*) FROM macro_cycles WHERE created_at > '2026-12-28';`. Se la proposta
aspetta troppo o il coach corregge male, `APP_AI_PLAN_REVIEW=false` torna subito ai piani scritti da Java, senza un deploy del codice.

### 6.1duovicies L'esito dei piani (V306, dal 26/12/2026)

V306 crea `plan_outcomes`, una riga per piano finito, lasciato o eliminato (DECISIONI 2026-12-26 (1)). Niente da fare su Railway e
nessuna variabile nuova; l'ora si cambia con `app.plan.outcomes-cron` (03:40 di Roma). **La prima notte** scrive l'esito di tutti i
piani già chiusi, in un'istruzione sola: per pochi atleti sono secondi, sotto lo `statement_timeout` di 30. **Nel registro**: `Plan
outcomes written: N` le notti in cui ne scrive; nessuna riga vuol dire nessun piano chiuso dal giorno prima. **Cosa costa al
deploy**: una tabella nuova, vuota. Tornare alla versione di prima regge: la tabella non la legge nessuno, e le righe scritte restano
valide. **Chi estrae dati per le analisi** prende le righe degli atleti con `research_consent_at IS NOT NULL` (6.1unvicies).

### 6.1unvicies Il consenso alle analisi (V305, dal 25/12/2026)

V305 aggiunge a `users` due colonne vuote, `research_consent_at` e `research_answered_at`: il consenso «Aiuta a migliorare i piani»
e l'ultima risposta (DECISIONI 2026-12-25 (9)). Niente da fare su Railway e nessuna variabile nuova. **Dopo il deploy** la Home
chiede una volta a ogni atleta che ha chiuso l'ingresso, e l'informativa è la 1.47 (nessuno deve riaccettarla). **Cosa costa al
deploy**: due colonne senza valore non riscrivono la tabella, sotto un `lock_timeout` di cinque secondi. **Chi estrae dati per le
analisi** prende solo le righe con `research_consent_at IS NOT NULL`, senza nome, email né foto, e mai su un servizio che il
coach legge. Tornare alla versione di prima regge: le colonne non le mappa nessuno, e la domanda ripartirebbe solo per chi non ha
risposto.

### 6.1vicies «Ricomincia da zero» lascia la sua ora (V304, dal 25/12/2026)

V304 aggiunge a `users` la colonna vuota `data_reset_at`, che «Ricomincia da zero» riempie con la sua ora: una risposta del modello
chiesta prima e arrivata dopo non si usa (DECISIONI 2026-12-25 (8)). Niente da fare su Railway e nessuna variabile nuova. **Cosa
costa al deploy**: una colonna senza valore non riscrive la tabella; il blocco su `users` dura un istante, sotto un
`lock_timeout` di cinque secondi. **Nel registro**: `the athlete started over while this was being written` accanto a una nota o a
una risposta non salvata è questo rifiuto, non un guasto. Tornare alla versione di prima regge: la colonna non la mappa nessuno.

### 6.1undevicies La sagoma ricorda il suo disegno (V303, dal 24/12/2026)

V303 aggiunge a `users` la colonna `anatomical_figure`, vero o falso, falso di partenza: è la scelta fra la sagoma piatta (2D) e
quella anatomica (HD) della Home di Vetro, che l'interruttore scrive con `POST /appearance/figure` (DECISIONI 2026-12-24 (13)).
Niente da fare su Railway e nessuna variabile nuova. **Cosa costa al deploy**: una colonna con un valore fisso di partenza non
riscrive la tabella; il blocco su `users` dura un istante e si prende sotto un `lock_timeout` di cinque secondi (se non arriva, la
migrazione fallisce, resta in piedi la versione di prima e si rilancia il deploy). Niente di personale. Tornare alla versione di
prima dopo V303 regge: la colonna non la mappa nessuno, e chi nasce nel frattempo prende il valore di partenza.

### 6.1duodevicies La variante di un esercizio (V302, dal 24/12/2026)

V302 aggiunge una colonna vuota, `variant` (40 caratteri), a `workout_exercise_notes` e a `training_plan_exercises`, ognuna con un
`CHECK` che la vuole pulita (mai vuota, senza spazi ai bordi, senza «|»), e un indice sulle sole righe di seduta con una variante
(DECISIONI 2026-12-24 (5)). Niente da fare su Railway e nessuna variabile nuova. **Cosa costa al deploy**: le due colonne non
riscrivono le tabelle, ma il vincolo legge le righe una volta e l'indice si costruisce dentro la migrazione, e per quel tempo le
due tabelle sono ferme, in lettura e in scrittura (chi apre una seduta o spunta una serie aspetta un attimo). Il blocco si prende
sotto un `lock_timeout` di cinque secondi: se non arriva, la migrazione fallisce, l'applicazione nuova non parte, resta in piedi
quella di prima e si rilancia il deploy. Da guardare, in sola lettura:
`SELECT count(*) FROM workout_exercise_notes WHERE variant IS NOT NULL;`. Tornare alla versione di prima dopo V302 regge: le
colonne non le mappa nessuno, e le sedute fatte in una variante tornano nello storico del loro esercizio.

### 6.1septendecies La scheda ricorda «Braccio singolo» (V301, dal 24/12/2026)

V301 non cambia lo schema: è un `UPDATE` solo, che mette `single_limb` a vero sugli esercizi di scheda la cui ultima seduta è stata
fatta un lato alla volta (DECISIONI 2026-12-24 (3)). Solo verso «sì», mai su una riga sostituita per oggi, e solo sulle schede
dello stesso atleta della seduta. Legge una volta `workout_exercise_notes` con le sue sedute e riscrive poche righe: la casella
c'è dal 10/12. Niente da fare a mano, niente nel registro. Tornare alla versione di prima regge: la colonna c'era già.

### 6.1sedecies Dove sta un infortunio sul corpo (V300, dal 23/12/2026)

V300 aggiunge ad `athlete_injuries` due colonne vuote, `read_place` e `read_side`, con i loro `CHECK`: un `ALTER TABLE` senza
riscrittura della tabella, niente da fare su Railway e nessuna variabile nuova (DECISIONI 2026-12-23 (10)). Dopo il deploy ogni
infortunio aperto si rilegge una volta, in sottofondo, alla prima apertura della Home o al primo giro dei messaggi: una chiamata per
infortunio sulla corsia del servizio (`service:injury-cadence`, al più tre al giorno per atleta), e intanto la sagoma lo disegna
com'era. Da guardare, in sola lettura: `SELECT read_place, count(*) FROM athlete_injuries WHERE resolved_on IS NULL GROUP BY 1;`
(le righe vuote scendono nei giorni dopo il rilascio; `NOWHERE` è «letto, senza un posto»). Nel registro le righe sono quelle di
prima, `Could not read how often to ask about an injury` e `Reading an injury failed`: dicono un fornitore giù, mai un nome. Tornare
alla versione di prima dopo V300 regge: le due colonne non le mappa nessuno.

### 6.1quindecies Da quanto si pratica ogni disciplina, e il test di corsa che scrive il suo risultato (V293, dal 16/12/2026)

**La V293** aggiunge `user_disciplines.experience`, vuota per tutti, con un vincolo sui cinque valori (`JUST_STARTED`,
`UNDER_A_YEAR`, `ONE_TO_TWO`, `TWO_TO_FOUR`, `OVER_FIVE`): un'istruzione rapida su una tabella piccola (`lock_timeout` di 5
secondi). Niente da fare a mano: chi non l'ha detta ha la fascia ricavata dagli anni (DECISIONI 2026-12-16 (6)).

**Il test di corsa** (DECISIONI 2026-12-16 (8)): una corsa salvata con «Inizia» sul test di un piano scrive da sola il risultato
del «Test» di quel giorno. **Cosa guardare**: `Running test <id> of user <id> written from the live run: WRITTEN` nel registro;
un altro esito (`NOT_FOUND`, `UNREADABLE`) vuol dire un risultato che l'atleta deve scrivere a mano. Le schede del test nate
prima restano negli archivi degli atleti, e la prossima seduta di test ne fa una nuova.

### 6.1quaterdecies Il battito ogni due ore e le fasi del sonno (V292, dal 15/12/2026)

**La V292** aggiunge due colonne vuote per tutti: `health_heart_days.bands` (il battito più basso e il più alto di ogni due ore,
«47-62,,55-108,…») e `health_sleep_nights.stages` (i tratti della notte, «C315-340,D340-385,…»), con un vincolo sulla forma di
ognuna; il vincolo che chiedeva al giorno del battito un valore fra riposo e HRV adesso accetta anche le sole fasce. Sono
istruzioni rapide su tabelle piccole (`lock_timeout` di 5 secondi). Niente da fare a mano: si cancellano con il giorno e la
notte, dopo l'anno come il resto (DECISIONI 2026-12-15 (15)).

**Serve la build nuova dell'app** su iPhone e su Android: fino ad allora le fasce e le fasi non arrivano, la casella «Battito»
della Home dice «—» e il sonno resta la linea di prima. Su Android il permesso del battito (`READ_HEART_RATE`) è già dichiarato
per gli allenamenti: niente da aggiungere nella Play Console.

**Cosa guardare**: la riga `Phone heart days` del registro dice anche quanti giorni portano le fasce (`with two-hour slots`): zero, con la build nuova installata, vuol dire che il telefono non ha il battito di quel giorno.

### 6.1terdecies Le note già scritte passano al tu (V291, dal 15/12/2026)

**La V291** aggiunge `users.notes_to_you_at`, vuota per tutti: è il segno di chi ha già avuto le note riscritte. Niente da
fare a mano. Cinque minuti dopo l'avvio, e poi ogni mezz'ora, `NotesSpeakToYou` prende al più venti atleti con almeno una
nota aperta e non ancora segnati, e per ognuno fa **una chiamata al modello** (corsia del servizio, `service:notes-to-you`,
fra quelle che lasciano al giorno sei chiamate: `AiBudgetGuard.NIGHT_SERVICE`) con tutte le sue note aperte, al più 40. Il
segno si mette dopo un tentativo, anche se la risposta non si tiene: non si paga due volte; resta vuoto solo se il budget
dice no o il fornitore non c'è, e si riprova al giro dopo. Il vettore delle note non si ricalcola: nessun costo di embedding.

**Cosa guardare**: `Notes rewritten to the athlete: N note(s) for M athlete(s)` a ogni giro che trova qualcuno (dopo i primi
giri non compare più); `not rewritten to them: the reply did not hold` per una risposta scartata. Solo id, mai il testo.

### 6.1duodecies Il feed sulla home (V290, dal 14/12/2026)

**La V290** aggiunge `users.workouts_hidden` (spenta per tutti: «Nascondi i miei allenamenti», a chi non ti segue) e crea
l'indice `idx_activities_start_time` su `activities (start_time DESC, id DESC)`, che il feed usa per leggere gli ultimi 14
giorni di tutti. **L'indice si costruisce su tutta la tabella degli allenamenti, e mentre si costruisce le scritture sugli
allenamenti aspettano** (un import, un allenamento salvato): con le righe di oggi sono secondi. Per questo la migrazione si
dà dieci minuti invece dei trenta secondi di ogni istruzione (`statement_timeout`); se il deploy si ferma lì, la migrazione
non è passata e l'applicazione resta quella di prima - si riprova con il deploy. Niente da fare a mano. La colonna esce
nell'export di un atleta con il resto di `users`.

**Cosa guardare**: niente registro nuovo. Il feed è una query per pagina (dieci post) e una per le facce di «Seguiti»; se la
home con il feed aperto rallenta, la prima cosa è guardare che l'indice ci sia (`\d activities`).

### 6.1undecies I flame e le notifiche dei follower (V289, dal 14/12/2026)

**La V289** crea `workout_fires` (un flame per persona e allenamento, con `owner_id`, chi ha fatto l'allenamento, e il suo
indice: «Notifiche» li legge da lì) e aggiunge `users.notices_seen_at`, vuota. Tabelle nuove e una colonna vuota: niente da
fare a mano. Nell'export di un atleta (`scripts/export-athlete.sql`) escono i flame che ha dato, con il nome di chi ha fatto
l'allenamento; quelli ricevuti no.

**Le notifiche sul telefono** di un flame e di un nuovo follower (`SocialPush`) usano le chiavi di quelle del coach (§6.3,
`MYONO_APNS_*`, `MYONO_FCM_SERVICE_ACCOUNT`, `MYONO_PUSH_ENABLED`): nessuna variabile nuova. La notifica porta due campi in più,
`kind` (`chat`, `flame`, `follow`) e `target` (l'id dell'allenamento per un flame), e il tocco apre l'allenamento o
«Notifiche» **solo con l'app nuova**: va lanciato il workflow `mobile` da `main` (Android e TestFlight). Con l'app di prima
le notifiche arrivano lo stesso, e il tocco apre la chat. La stessa build conosce già `activity`, `plan` e `notices`, per le
notifiche dell'«allena un tuo amico»: quando il server le manderà non servirà un'altra build.

**Cosa guardare nel registro**: `Push social platform=… outcome=… device=…` a ogni invio (l'impronta del codice, mai il codice
né il nome), `Push held back: hourly cap reached` (30 l'ora per atleta, `docs/prodotto/LIMITI.md`), `Push dropped: the queue is
full` se la coda delle notifiche è piena. Un flame tolto prima dell'invio non manda niente, e non scrive niente.

### 6.1decies Il passo della corsa registrata in Myono, e niente passo fatto a blocchi (V288, dal 13/12/2026)

**La V288 cancella** le serie del telefono che hanno velocità o cadenza, sugli allenamenti di Salute o Health Connect senza un
`.FIT` o un fornitore loro: sono passo e cadenza ricostruiti dai blocchi di minuti che Garmin Connect scrive nel telefono
(DECISIONI 2026-12-13 (8)). Al più qualche migliaio di righe, con `statement_timeout` di cinque minuti. Il telefono le rimanda
alla prossima apertura dell'app, senza quei due; il battito torna com'era. E aggiunge `activities.series_from_live`, vuota.
**Niente da fare a mano**, e nessuna versione nuova dell'app: `run.js` arriva dal server.

**Cosa guardare nel registro**: `dropped as chunks of minutes, not readings (speed, cadence)` - una serie del telefono che non si
disegna, ed è giusto; `Live run … : pace of N points` - una corsa di Myono che porta il suo passo; `its trail did not hold` - una
traccia che non ha passato i controlli, e la corsa salvata senza (se compare spesso, c'è un difetto in `run.js`). Solo id e
numeri di punti, mai una posizione: la traccia non ne ha.

**Dopo il rilascio:** il corpo di «Salva allenamento» ha due campi nuovi, e il lettore severo rifiuterebbe quello di una pagina
aperta prima: lo legge `LiveWorkoutController.RunBodyBefore` (`RUN_READER_BEFORE`), con la riga `Live run sent with the body of
before 13/12, without the trail`. **Si toglie 48 ore dopo il deploy `SUCCESS`** (la vita della copia sul telefono), quando la
riga non compare più: il record, il lettore, la riga e il caso `theBodyOfBeforeStillSaves`. Il corpo del lotto 1 (senza
`distanceTyped`) da oggi è un 400.

### 6.1duovicies «Il tuo 2026» (dal 27/12/2026)

Dal 27 dicembre al 15 gennaio la Home mostra la carta del riepilogo dell'anno, a chi ha almeno dieci allenamenti
(dal 27/12 sera al 28/12 solo agli admin; DECISIONI 2026-12-28 (2)). **Niente da fare a mano**, nessuna variabile e
nessuna migrazione; si spegne da sé. **Cosa guardare**: la pagina `/resoconto/anno` legge un anno di battito, da 1 a 3 secondi
misurati fuori produzione; se ne leggono due insieme (`YearRecapService.HEART_READS_AT_ONCE`) e il risultato resta in memoria 15
minuti, o fino al prossimo dato dell'atleta (dal 28/12 cade con la memoria della Home). Se in quei giorni il database resta alto di CPU, è la prima cosa da guardare. Le letture del battito si tengono 13 mesi:
la stagione (`FIRST_DAY`, `LAST_DAY`) non si allunga oltre fine gennaio, o gennaio dell'anno prima sparisce dal conto.

### 6.1septies Ogni serie di un allenamento dal telefono (dal 13/12/2026)

Nessuna migrazione. **Niente da fare a mano sul server**: `POST /api/health/series` accetta da subito gli elenchi nuovi
(velocità, cadenza, potenza, quota, distanza, dinamica di corsa) e l'invio vuoto; l'app installata manda ancora il solo battito,
e dal rilascio anche quando non ne trova (DECISIONI 2026-12-13 (5)).

**Serve una versione nuova dell'app, su iPhone e su Android** (`readWorkoutSeries`, non compilata qui: la compila il workflow
`mobile` sulla PR). **Nella Play Console**, quando l'app Android si pubblica (al 13/12 non lo è ancora), la dichiarazione dei permessi
di Health Connect elenca anche `READ_SPEED` (velocità), il solo permesso nuovo di questo lotto; il primo invio dopo l'aggiornamento apre la schermata di Health Connect per quello. Su iPhone il foglio di
Salute chiede i tipi nuovi una volta (velocità, potenza e dinamica di corsa, percorso), con la frase che c'è già.

**Cosa guardare nel registro**: `Phone series on activity … : WRITTEN (n readings; found heartRate, speed, …)` dice quali serie il
telefono ha trovato; `the phone found nothing in its store` dice che nel magazzino, per quell'allenamento, non c'era niente da
leggere (l'orologio non l'ha scritto, o la lettura è spenta nelle impostazioni del telefono). Solo id e nomi delle serie, mai
valori.

Dal 15/12 anche **i valori del giorno** (DECISIONI 2026-12-15 (11)): `Phone heart days: N sent, R with resting heart rate, H
with HRV (provider)` a ogni invio del battito a riposo e dell'HRV. Con H a zero il telefono non ha trovato l'HRV in Salute o in
Health Connect, e la casella HRV della Home resta «—»: non è un difetto del server. Solo conteggi, mai valori.

Dal 13/12 sera anche (DECISIONI 2026-12-13 (5), «Dopo il rilascio»): `Phone series for user … : N asked, M of K workouts still
without a series` a ogni lotto di allenamenti dice se il server ha chiesto le serie (con `0 asked` il motivo è sul server;
`none asked, no workout of the upload landed` se nessuno è stato salvato, per esempio con la lettura spenta);
`the phone could not read it (CODE)` dice che il telefono si è fermato, con il codice: `PERMISSION` (il foglio di Salute o di
Health Connect negato o non mostrato), `BUSY` (un'altra lettura in corso), `TIMEOUT`, `INVALID`, `UPDATE` (l'app installata è
di prima e non sa leggere le serie).

### 6.1quinquies AMRAP ed EMOM (V273, dal 04/12/2026)

Una colonna vuota su `training_plan_blocks` (`timing`: AMRAP, EMOM o niente) e una su `workout_block_reps` (`rounds`, i giri di
un AMRAP), con i loro `CHECK`, e due `UPDATE` che danno il segno ai blocchi delle schede già scritte dagli allenamenti AMRAP ed
EMOM del catalogo (`training_plans.from_workout`): poche righe, sotto un `lock_timeout` di cinque secondi. **Niente da fare a
mano.** **Dopo il rilascio:** il corpo delle ripetute dal vivo ha i giri (`g`) in ogni serie, e il lettore severo rifiuterebbe
quello di una pagina aperta prima: lo legge `LiveWorkoutController.IntervalsBodyBefore` (`INTERVALS_READER_BEFORE`), con la riga
`Live intervals sent with the body of before V273` nel registro. **Si toglie dal 06/12**, 48 ore dopo il deploy `SUCCESS` (la vita
della copia sul telefono), quando nel registro la riga non compare più: il lettore, il record, la riga e il caso «quello di
prima» di `TheIntervalsBodyCarriesTheRoundsTest` (DECISIONI 2026-12-04 (5)). *Tolto il 26/12* (6.1tervicies), quando il lettore è
diventato quello del corpo senza il passo.

### 6.1quater Ripetizioni e chili delle serie di un blocco (V272, dal 03/12/2026)

Due colonne in più, vuote, su `training_plan_block_sets` (`reps`, `weight_kg`) e la loro copia su `workout_block_reps`
(`plan_reps`, `plan_weight_kg`), con i loro `CHECK`. **Niente da fare a mano**: la migrazione aggiunge colonne che possono essere
vuote, senza riscrivere le righe, sotto un `lock_timeout` di cinque secondi. Le schede di Hyrox e di CrossFit scritte prima del
rilascio tengono ripetizioni e chili nel testo del passo, come prima: li porta nei campi solo una scheda scritta di nuovo da Myono
(DECISIONI 2026-12-03 (8)).

### 6.1ter Il bilancio di ogni giorno (V271, dal 01/12/2026)

`nutrition_day_balances` tiene, per atleta e giorno, l'obiettivo di calorie e le attive: i due numeri del grafico «Deficit e
surplus» dello storico che l'app non sapeva ricostruire dopo. **Niente da fare a mano**: la migrazione crea la tabella vuota e
il grafico parte dal giorno del rilascio. Una riga per atleta attivo al giorno (365 l'anno), che resta con l'account come i
pasti: se ne va con l'account e con «Ricomincia da zero», ed esce nell'export. La scrive la carta del cibo **dopo** la
richiesta, sull'esecutore degli `@Async` (la home gira in una transazione di sola lettura): da guardare, se mai, è la riga
`Nutrition day balance not recorded` nel registro, che vuol dire un giorno rimasto com'era all'ultima visita, non una pagina
rotta.

### 6.1bis Il catalogo degli esercizi si scrive all'avvio (dal 04/10/2026)

Il catalogo degli esercizi sta in un file del jar, `src/main/resources/catalogo/esercizi.json` (282 esercizi dal 24/11,
circa 270 KB), importato una volta da free-exercise-db (licenza Unlicense, pubblico dominio: nessun obbligo di citarla;
la fonte e il commit sono scritti in testa al file) più gli esercizi scritti da noi e, dal 24/11, 78 presi da RepDB (sotto): **l'applicazione non chiama mai GitHub**, e non c'è nessuna variabile da
impostare. A ogni avvio, dopo Flyway e prima di aprire la porta, `ExerciseCatalogLoader` scrive gli id e i due nomi
nella tabella `exercise_catalog` (`V138`), e nel registro compare una riga:

    Exercise catalogue: 282 exercises, 78 rows written

**Le immagini degli esercizi sono i disegni di RepDB (dal 24/11/2026)**: 266 dei 282 esercizi hanno il disegno, in
`static/img/esercizi/disegni/`; i sedici che in RepDB non hanno un equivalente tengono la foto di free-exercise-db, in
`static/img/esercizi/`. In tutto 8 MB. **Dal 24/11 anche 78 esercizi vengono da RepDB** (`source` `repdb`): i dati
oltre ai disegni, con la stessa licenza e gli stessi obblighi. Le immagini non si caricano a mano: le scarica `tools/exercise-photos.py` dal
catalogo, e `EveryCatalogPhotoIsThereTest` è rossa se un esercizio resta senza. La licenza di RepDB (Free Tier v1.0, in
testa al catalogo) ha tre obblighi che reggono finché i file ci sono:
- **la citazione resta visibile**: «Exercise data by RepDB (repdb.co)» nel piè di pagina dell'app. Chi ridisegna il piè
  di pagina la tiene (`TheDrawingsSayWhereTheyComeFromTest`);
- **il repository resta privato**: i file in un repository pubblico sarebbero una ridistribuzione della raccolta, che la
  licenza vieta. Prima di renderlo pubblico si tolgono, o si compra la licenza a pagamento;
- **le immagini non vanno a nessun modello generativo**, né per provarle né per farne altre a loro somiglianza.
Le domande sulla licenza: support@repdb.co.

**Al primo deploy le righe scritte erano 169, ai successivi 0**, finché il file non cambia: allora solo quelle cambiate. Al
primo deploy dopo l'aggiunta del 10/10 (Hyrox e CrossFit) le righe scritte sono le 35 nuove: `Exercise catalogue: 204
exercises, 35 rows written`. Le sette voci di prima ritoccate quel giorno non contano, perché nella tabella vanno solo l'id,
i due nomi e il ritiro, e i nomi non sono cambiati. Al primo deploy dopo l'aggiunta del 24/11 (RepDB) le righe scritte sono le
78 nuove, la riga qui sopra; ai successivi `282 exercises, 0 rows written`.
Cosa tenere d'occhio:
- **Se il caricamento fallisce, l'applicazione non parte**, come con una migrazione sbagliata: il registro dice
  `catalogo: …` (il file) o l'errore del database. Il file lo controlla `TheExerciseCatalogTest`, nella suite: un
  errore del file in produzione vuol dire un deploy partito senza la suite verde, che con «Wait for CI» spento (§6.4)
  Railway non ferma. Il deploy nuovo non passa il controllo di salute (`/actuator/health/readiness`) e resta attivo quello di prima: si corregge
  il file e si rilascia di nuovo.
- **Due container che partono insieme** (il deploy nuovo accanto a quello che sta per uscire) si mettono in fila su un
  lucchetto consultivo; un lucchetto della tabella si aspetta al più cinque secondi, poi l'avvio fallisce come sopra.
- **Un rollback non toglie niente**: le righe scritte da un'immagine più nuova restano, e nessun id si ritira perché
  manca dal file (un esercizio tolto si segna `retired` nel file). Un'immagine di prima del 04/10 la tabella non la
  conosce, e la `V138` è additiva (§4, «Rolling back a deploy»).
- **In memoria** il catalogo occupa qualche centinaio di KB, fisso: non cresce con gli atleti.

**Il catalogo degli allenamenti si controlla all'avvio, e non scrive niente** (dal 24/11/2026). Accanto a quello degli
esercizi c'è `src/main/resources/catalogo/allenamenti.json`, gli allenamenti di Hyrox e di CrossFit (e poi OCR) da cui
vengono i modelli di «Nuovo circuito»: sta in memoria, non va nel database, non ha variabili né migrazioni. **Se il file è
sbagliato l'applicazione non parte**, come sopra: il registro dice `allenamenti: <id> <livello>: <cosa non va>` per una
regola non rispettata, o l'errore di lettura del JSON per un campo scritto male; il deploy nuovo non passa il controllo di
salute e resta attivo quello di prima; si corregge il file e si rilascia. Lo controlla `TheWorkoutCatalogTest`, nella
suite. Un rollback non lascia niente indietro. **Gli allenamenti nominano gli esercizi per id**: un id tolto dal file degli
esercizi (invece di segnarlo `retired`) è la stessa applicazione che non parte, con «l'esercizio non è nel catalogo».

**`V251` è additiva** (24/11/2026): una colonna `catalog_id` nullabile su `training_plan_blocks` e su `workout_blocks`,
con la chiave esterna al catalogo degli esercizi, un CHECK e un indice parziale ciascuna. Tabelle piccole, nessun
riempimento. L'immagine di prima la colonna non la conosce e continua a scrivere i suoi blocchi: un rollback lascia
nel database i nomi già scritti, che l'immagine vecchia non legge e non tocca.

**`V252` è additiva, e da lì un piano scrive schede** (24/11/2026): `training_plans.from_workout`, nullabile, con un
indice parziale. Un piano di Hyrox o di CrossFit scrive per l'atleta una scheda per ogni allenamento del catalogo che usa
(al più una per allenamento del catalogo - ventisette di Hyrox, sei dei quali per chi non ha la palestra completa, e
sedici di CrossFit - e per livello; riusate dai piani dopo). **Non contano nel tetto delle cinquanta schede
dell'atleta**, e dal 25/11 non lo sentono nemmeno: chi è al tetto con le sue le riceve lo stesso. Anche un blocco verso
una gara di Hyrox ne scrive. Dopo un rollback le schede restano nella libreria dell'atleta come schede di Myono
qualunque, e le sedute già scritte continuano ad aprirle.

**`V253` è additiva** (25/11/2026): `users.training_place`, nullabile, con il suo CHECK sui quattro luoghi. Nessun
riempimento: chi non l'ha detto ha la scelta di prima. Un rollback lascia la colonna, che l'immagine vecchia non legge.

**`V255` è additiva** (26/11/2026, DECISIONI 2026-11-26 (5)): `users.last_seen_on`, nullabile, con il suo CHECK su
`IPHONE`, `ANDROID`, `WEB`: il dispositivo dell'ultimo accesso, che la pagina «Utenti» scrive accanto all'ora. Nessun
riempimento: le righe di prima restano senza «da» finché l'atleta non torna, e non è un difetto. Si scrive nella stessa
istruzione dell'ora (un errore è sempre `App opening not counted…` o `Last sign-in not written…`). L'informativa passa
alla **1.39**. Un rollback lascia la colonna, che l'immagine vecchia non legge né scrive: la riga terrebbe il dispositivo
di prima con un'ora più nuova, finché il rilascio non torna.

**`V256`, una tabella nuova** (27/11/2026, DECISIONI 2026-11-27 (2)): `pains_passed`, un dolore detto passato con zona, lato
e ora, una riga per zona e lato. La scrivono «passato» (lo 0 del quadro dei dolori, il sì al coach, la X di «Dolori e
infortuni») e un infortunio guarito; la cancella un dolore detto di nuovo sulla stessa zona; la notte toglie le righe più
vecchie di trenta giorni (`NightlyJobs.purgePassedPains`, alle 03:47, `app.passed-pains.purge-cron`), «Ricomincia da capo»
la svuota, l'account la porta via, l'export la porta. Nasce vuota: i dolori passati prima del rilascio non ci sono. Da
guardare dopo qualche giorno:

    SELECT count(*), count(DISTINCT user_id), max(passed_at) FROM pains_passed;

Un rollback lascia la tabella, che l'immagine vecchia non legge: «passato» torna a cancellare la riga e basta.

**`V257` rimette il riordino delle note per chi ha almeno due note aperte** (27/11/2026, DECISIONI 2026-11-27 (2)). *Il
riordino è tolto l'08/12 (DECISIONI 2026-12-08 (7)).* Azzera
`users.notes_tidied_at`, e il riordino della notte (`NotesSaidTwice`, alle 03:40, al più 40 atleti a notte) li riprende
una volta, come la prima notte del 08/11. **Cosa costa**: una chiamata al modello (`service:note-merge`, e
`service:note-split` per una nota con più zone) per ogni nota aperta che ha note più vecchie vicine, circa 2.000 token
ciascuna; per un atleta con una ventina di note di solito da 3 a 10 chiamate, mai più di
`AiBudgetGuard.SERVICE_CALLS_PER_DAY = 12` in un giorno (oltre, la notte dopo riprende da dove è rimasta). Con 40 atleti a
notte il giro finisce in tante notti quanti sono gli atleti con note diviso 40; poi un atleta torna nel giro solo quando una
sua nota è stata salvata senza unione perché il budget ha detto no (`AiMemoryRepository.markToTidy`, la riga `A note of
user … was stored without being merged` nel registro). *Dall'08/12 non c'è più
niente da guardare: il riordino è tolto, e il conteggio dei `notes_tidied_at` vuoti non scende più (DECISIONI 2026-12-08 (7)).*

**Niente più lavoro all'avvio sugli esercizi** (05/10): il collegamento con i sinonimi delle schede e delle sedute di
prima del catalogo (`CatalogBackfill`, la riga `Catalogue backfill: …` nel registro) ha fatto il suo giro al primo
avvio dopo il catalogo, e dal 05/10 è tolto - Luca: un nome libero è un esercizio a sé. Un nome si collega quando si
scrive. Se nel registro di un'immagine vecchia compare ancora quella riga, è l'immagine di prima.

**`V140`, da tenere d'occhio al primo avvio** (05/10): tre `UPDATE`, con `statement_timeout` di dieci minuti; con
le tabelle di oggi è un attimo.
- **Scioglie i collegamenti fatti a mano** con «Collega» e «Scollega» (`catalog_linked_by = 'ATHLETE'`), tolti lo
  stesso giorno: prima le sedute che «Collega» aveva collegato insieme alla voce (stessa voce, stesso esercizio, non
  sostituite), poi la voce. Il nome scritto dall'atleta resta.
- **Rinomina una volta** gli esercizi delle schede collegati per sinonimo con il nome standard del catalogo
  (`panca piana` → `Panca piana con bilanciere`), nella lingua salvata di ogni atleta. Non tocca i nomi delle sedute
  già fatte.

Se fallisce l'applicazione non parte (una migrazione fallita): resta attivo il deploy di prima, e il registro dice
l'errore di Flyway. Per controllare che abbia fatto il suo lavoro, in sola lettura, tutte e due devono dire 0:

    SELECT count(*) FROM training_plan_exercises e JOIN exercise_catalog c ON c.id = e.catalog_id
     WHERE e.catalog_linked_by = 'ALIAS' AND NOT c.retired AND e.name NOT IN (c.name_it, c.name_en);
    SELECT count(*) FROM training_plan_exercises WHERE catalog_linked_by = 'ATHLETE';

**`V143`, una tabella nuova** (05/10): `pain_reports`, i dolori detti alla chat (DECISIONI 2026-10-05 (27)). Nasce
vuota, nessuna riga cambia: niente da tenere d'occhio al primo avvio. Cresce al più di 68 righe per atleta (una per
zona e lato) e si svuota da sola: «passato» cancella la riga, come il reset e l'account; nessun lavoro notturno. I
tocchi sulle pillole e la proposta non chiamano il modello, quindi non spostano la spesa. In sola lettura, quanti
dolori aperti ci sono:

    SELECT count(*), count(DISTINCT user_id) FROM pain_reports;

**`V144`, una colonna** (06/10): `workout_exercise_notes.pain_eased`, annullabile e senza default, quindi solo metadato
anche sulla tabella delle serie: nessuna riga si riscrive. Niente da tenere d'occhio.

**`V145`, due colonne** (06/10): `athlete_injuries.body_area` e `body_side`, la zona e il lato di un infortunio nato da
un dolore (DECISIONI 2026-10-06 (14)). Annullabili e senza default; i tre `CHECK` guardano righe tutte nulle, su una
tabella di al più dieci infortuni aperti per atleta. Provata su PostgreSQL 16 con righe dentro. Niente da tenere d'occhio.
In sola lettura, quanti infortuni sono nati da un dolore:

    SELECT count(*) FROM athlete_injuries WHERE body_area IS NOT NULL;

**`V146`, una tabella nuova** (06/10): `planned_session_eases`, com'era una seduta alleggerita prima del primo
alleggerimento (DECISIONI 2026-10-06 (21)). Nasce vuota, nessuna riga cambia: niente da tenere d'occhio al primo avvio.
Una riga per seduta alleggerita, che se ne va con la seduta (cascata: la seduta cancellata, il reset, l'account);
nessun lavoro notturno. È nell'export di un atleta (`scripts/export-athlete.sql`), arrivandoci dalla seduta. Le sedute alleggerite prima del rilascio non hanno la riga: per loro un altro dolore conta
ancora da com'erano, una volta. In sola lettura, quante sedute alleggerite ci sono:

    SELECT count(*) FROM planned_session_eases;

**`V147`, due colonne e una copia** (06/10): `pain_reports.rated_at` (l'ultimo numero) e `added_proposed_at` (quando
la home ha proposto le sedute aggiunte), DECISIONI 2026-10-06 (23). Al primo avvio un `UPDATE` di tutta
`pain_reports` copia `updated_at` in `rated_at`: una tabella di al più 68 righe per atleta, con i dolori aperti e
basta; il trigger sposta `updated_at` di quelle righe all'ora della migrazione, ed è atteso. Provata sul banco con una
riga dentro. Niente da tenere d'occhio. In sola lettura, quanti dolori hanno avuto la proposta della home:

    SELECT count(*) FROM pain_reports WHERE added_proposed_at IS NOT NULL;

**`V148`, un `UPDATE`** (08/10): azzera `workout_exercise_notes.catalog_id` sulle righe con `replaced_from`, cioè gli
alleggerimenti delle gambe pesanti di prima di «Sostituisci per oggi» (DECISIONI 2026-10-08 (9)). Da questo rilascio una riga
sostituita porta l'id del *sostituto*, non quello dell'esercizio di prima; le vecchie, con l'id di prima, finirebbero nello storico di
quello che hanno sostituito. Tocca solo quelle righe (poche, una per esercizio alleggerito), niente lucchetti lunghi, e non si perde
niente: il nome resta. Provata in avanti su una copia del database locale. Niente da tenere d'occhio. In sola lettura, quante righe
sostituite ci sono:

    SELECT count(*) FROM workout_exercise_notes WHERE replaced_from IS NOT NULL;

**`V149`, una colonna, due vincoli e una tabella nuova** (08/10): le schede per ogni sport (DECISIONI 2026-10-08 (19),
DA-FARE §37 L1). `training_plans.sport` nasce `STRENGTH` per tutte le schede che ci sono (il default è una costante: la
tabella non si riscrive), con il `CHECK` delle discipline programmabili; `UNIQUE (user_id, id)` su `training_plans` costruisce
un indice su una tabella di al più 50 righe per atleta, un attimo sotto il lucchetto (5 secondi di `lock_timeout`). La tabella
`training_plan_blocks` nasce vuota: i blocchi di una scheda non di palestra, al più venti per scheda, che se ne vanno con la
scheda (cascata: la scheda cancellata, il reset, l'account); nessun lavoro notturno. È nell'export di un atleta e nel reset.
Provata in avanti sul banco locale. Niente da tenere d'occhio. In sola lettura, quante schede per sport:

    SELECT sport, count(*) FROM training_plans GROUP BY sport;

**`V150`, due colonne, quattro vincoli e una tabella nuova** (09/10): il piano fatto di schede (DECISIONI 2026-10-09 (3), DA-FARE
§37 L2). `macro_cycles.kind` nasce `GENERATED` per tutti i piani che ci sono (default costante: la tabella non si riscrive);
`UNIQUE (user_id, id)` su `macro_cycles` e l'indice parziale «un piano di schede aperto» costruiscono due indici su una tabella
di poche righe per atleta, un attimo sotto il lucchetto. `planned_sessions.plan_day` è una colonna nulla, senza riscrittura. La
tabella `macro_cycle_days` nasce vuota: al più quattordici righe per piano, che se ne vanno con il piano, con la scheda, con il
reset e con l'account; nessun lavoro notturno. È nell'export e nel reset. Provata in avanti sul banco locale. Niente da tenere
d'occhio. In sola lettura, quanti piani per tipo:

    SELECT kind, status, count(*) FROM macro_cycles GROUP BY kind, status;

**`V151`, una colonna** (09/10): «Carico che cresce» nei piani di schede (DECISIONI 2026-10-09 (4)). `macro_cycles.grows`, falso
per tutti i piani che ci sono (default costante, la tabella non si riscrive). Niente da tenere d'occhio.

**`V152`, un vincolo e un indice rifatti, cinque colonne e un indice** (09/10): «Sempre», la pausa e «Modifica il piano» nei piani
di schede (DECISIONI 2026-10-09 (5)). `PAUSED` entra nel `CHECK` dello stato e nell'indice «un piano di schede aperto» (rifatto su
una tabella di poche righe per atleta, un attimo sotto il lucchetto); `open_ended`, `written_through`, `paused_on`, `paused_weeks`
su `macro_cycles` e `touched` su `planned_sessions` sono colonne con un default costante o nulle, senza riscrittura. Da qui in poi
un piano di schede tiene in calendario al più quattro settimane: il resto lo aggiunge la notte (`app.plan.window-cron`, nella
tabella dei lavori notturni) e l'apertura della home. In sola lettura, i piani di schede e fin dove sono scritti:

    SELECT status, open_ended, min(written_through), max(written_through), count(*)
    FROM macro_cycles WHERE kind = 'SCHEDULES' GROUP BY status, open_ended;

Un rollback a un'immagine di prima del 05/10 trova le voci senza i collegamenti a mano: la vecchia pagina mostra
«Collega al catalogo» su quelle, e niente si rompe.

**Via «Programma una settimana», nessuna migrazione** (09/10, L7, DECISIONI 2026-10-09 (7)). La pagina `/programmazione`, la
settimana proposta dal coach e il passo della configurazione non ci sono più; «Nuova seduta» sta su `/planned`. **Le tabelle
`plan_proposals` e `plan_proposal_sessions` restano**, e nessun codice le scrive o le legge: toglierle è una decisione di Luca,
con una migrazione sua. Il reset e la cancellazione dell'account le svuotano ancora, come prima. Niente da fare su Railway.
Dopo il rilascio, per un giorno: una pagina aperta prima che manda a `/planned/propose*`, o un collegamento salvato a
`/programmazione`, arriva su «non trovato» - atteso; e una richiesta «aggiungi la settimana» rimasta in sospeso in chat (vive
24 ore) a un «sì» si chiude senza scrivere niente. In sola lettura, quante proposte sono rimaste nelle tabelle:

    SELECT count(*) FROM plan_proposals;
    SELECT count(*) FROM chat_conversations WHERE pending_action_type = 'TRAINING_WEEK_CREATE';

**V153: via le tabelle della settimana proposta e `same_day_as`** (09/10, decisa da Luca; DECISIONI 2026-10-09 (9)). Chiude le
conferme `TRAINING_WEEK_CREATE` rimaste in chat, toglie `plan_proposal_sessions`, `plan_proposals` e
`user_disciplines.same_day_as`. **Non si annulla**: le righe di quelle tabelle e gli abbinamenti salvati se ne vanno, e
nessun codice li leggeva. Un `DROP` prende il lucchetto esclusivo della tabella: su `user_disciplines` aspetta al più 5
secondi (`lock_timeout`) una richiesta in corso, e se non lo ottiene la migrazione fallisce e il container nuovo non parte -
il vecchio resta a servire, e si rilancia il deploy. **Un rollback a un'immagine di prima di V153 parte, ma è rotto**: il
codice di prima legge `same_day_as` con JDBC (`ddl-auto=validate` guarda solo le entità, e quella colonna non ne ha una), quindi
gli obiettivi, il profilo e la home risponderebbero 500, e il reset e la cancellazione dell'account cercherebbero
`plan_proposals`. Si torna indietro solo con un'immagine da V153 in poi. Niente da fare su Railway. Dopo, in sola lettura (la
prima riga due nulli, le altre due zero):

    SELECT to_regclass('plan_proposals'), to_regclass('plan_proposal_sessions');
    SELECT count(*) FROM information_schema.columns WHERE table_name = 'user_disciplines' AND column_name = 'same_day_as';
    SELECT count(*) FROM chat_conversations WHERE pending_action_type = 'TRAINING_WEEK_CREATE';

**V154: il tracker delle schede a blocchi** (09/10, DECISIONI 2026-10-09 (12)). Aggiunge `workout_sessions.sport` (default
`STRENGTH`, una costante: la colonna si aggiunge senza riscrivere la tabella, con il lucchetto per un istante) e due tabelle
vuote, `workout_blocks` e `workout_block_reps`, che vanno via con la seduta. Si annulla senza danni: un'immagine di prima
parte (le entità di prima non conoscono la colonna, e `validate` non guarda quelle in piu'), ma tratterebbe una seduta a
blocchi aperta come una seduta di palestra vuota. Niente da fare su Railway. Dopo, in sola lettura (tutte STRENGTH finche'
nessuno esegue una scheda a blocchi):

    SELECT sport, count(*) FROM workout_sessions GROUP BY sport;

**V155: il commento del coach su un blocco** (09/10, DECISIONI 2026-10-09 (13)). Aggiunge `workout_blocks.ai_feedback`, una
colonna `TEXT` vuota: si aggiunge senza riscrivere la tabella, con il lucchetto per un istante. Si annulla senza danni:
un'immagine di prima parte, e i commenti scritti nel frattempo restano nella colonna senza che nessuno li legga. Le chiamate
si vedono nel registro con l'etichetta `block-feedback`, e contano nei tetti come quelle della palestra (fino al 02/11: dal
2026-11-02 (20) la colonna non si scrive e non si legge più, qui sotto). Niente da fare su Railway. Dopo, in sola lettura (quanti blocchi hanno un commento):

    SELECT count(*) FILTER (WHERE ai_feedback IS NOT NULL), count(*) FROM workout_blocks;

**V156: il giro di una ripetuta** (09/10, DECISIONI 2026-10-09 (17)). Aggiunge `workout_block_reps.from_lap`, uno `SMALLINT`
vuoto con un `CHECK` (da 1 a 500): si aggiunge senza riscrivere la tabella. Si annulla senza danni: un'immagine di prima
parte, e le ripetute già riempite dai giri restano con il loro tempo. Niente da fare su Railway. Dopo, in sola lettura
(quante ripetute hanno un tempo dall'orologio):

    SELECT count(*) FILTER (WHERE from_lap IS NOT NULL), count(*) FROM workout_block_reps;

**V157: le serie dentro ai blocchi** (09/10, DECISIONI 2026-10-09 (18)). Crea `training_plan_block_sets` e la **riempie**
dalle schede che ci sono - una serie per ripetizione di ogni blocco: con poche centinaia di blocchi è un istante, sotto il
`lock_timeout` di cinque secondi. Aggiunge `training_plan_blocks.measure` (riscritta su tutti i blocchi: `TIME` dove c'era un
tempo) e un vincolo `UNIQUE (user_id, id)`, e quattro colonne vuote `plan_*` a `workout_block_reps`. **Le colonne vecchie dei
blocchi restano** (`repeats`, `distance_m`, `duration_s`, `target`, `recovery_s`): il contenitore di prima le legge ancora
mentre il nuovo parte, e da qui non si scrivono più. **Da fare dopo, in un rilascio a parte**, quando questo è `SUCCESS` da
qualche giorno: una migrazione che le toglie (è in `docs/lavoro/DA-FARE.md` §37). **Tornare indietro** a un'immagine di prima
funziona, ma vede le schede com'erano al momento di V157: le serie scritte dopo non le vede, e un blocco nato dopo le appare
vuoto. Niente da fare su Railway. Dopo, in sola lettura (le serie copiate, e nessun blocco senza serie):

    SELECT count(*) FROM training_plan_block_sets;
    SELECT count(*) FROM training_plan_blocks b
     WHERE NOT EXISTS (SELECT 1 FROM training_plan_block_sets s WHERE s.block_id = b.id);

**V158: la corsa dal vivo** (10/10, DECISIONI 2026-10-10 (11)). Aggiunge a `workout_sessions` quattro colonne vuote
(`moving_s`, `distance_m`, `pauses`, `client_key`) con i loro `CHECK`, un indice unico parziale `(user_id, client_key)` su
righe che non ci sono ancora (istantaneo), e rifà `chk_workout_sessions_sport` con CYCLING: quello rilegge la tabella delle
sedute, poche migliaia di righe, sotto il `lock_timeout`. Si annulla senza danni: un'immagine di prima parte, e le corse
salvate restano sedute finite che quell'immagine mostra senza la loro carta. Niente da fare su Railway: la pagina della corsa
non chiede variabili. **Dopo il rilascio:**
- **Un'app nuova da pubblicare** (`docs/prodotto/APP-MOBILE.md`, «The live run»): il permesso della posizione, solo davanti, e
  il comando che tiene acceso lo schermo. Con l'app di prima la corsa nell'app misura solo il tempo, e lo schermo si spegne;
  nel browser del telefono funziona da subito. Nelle schede privacy degli store la posizione resta **non raccolta**: non lascia
  il telefono.
- **L'informativa è alla versione 1.15** (la posizione della corsa e la bozza nella memoria del browser): vale per chi si
  registra da oggi, chi c'è già non deve riaccettare (non cambia una base giuridica, aggiunge una funzione che si usa solo
  scegliendola).

**V159: i km scritti a mano della corsa dal vivo** (10/10, lotto 1b, DECISIONI 2026-10-10 (13)). Aggiunge a `workout_sessions`
`distance_typed BOOLEAN NOT NULL DEFAULT false` (su PostgreSQL tocca solo il catalogo, la tabella non si riscrive) e il vincolo
`chk_workout_sessions_typed`, che rilegge le sedute una volta tenendo il blocco preso dall'aggiunta: alle misure di oggi
millisecondi, e il `lock_timeout` limita solo l'attesa del blocco, non la lettura (oltre i 30 secondi dello `statement_timeout`
la migrazione fallirebbe e l'applicazione non partirebbe; come i vincoli di V158, senza `NOT VALID`), e l'indice parziale
`idx_workout_sessions_typed` (solo le righe con i km a mano: oggi vuoto), che tiene corta la domanda dei record. **Annullare**:
un'immagine di prima ignora la colonna, e una corsa con i km a mano vi si vede come una corsa con il GPS; ma una pagina della
corsa aperta col lotto 1b manda `distanceTyped`, che il lettore severo di prima rifiuta (400, «eliminalo e riprova»): chi ha
una corsa a metà la perde. Si annulla quindi solo se serve davvero, e chi corre ricarica la pagina prima di salvare. Niente da
fare su Railway. **Dopo il rilascio:**
- *(Dal 13/12 `RunBodyBefore` legge il corpo del lotto 1b, e si toglie con la 6.1decies.)* **Il corpo di prima del salvataggio si toglie dal 13/10 alle 02:08** (48 ore dopo il deploy `SUCCESS` dell'11/10 alle 02:08,
  ora italiana: la vita della copia sul telefono), e quando nel registro non compare piu' `Live run sent with the body of before lot 1b`:
  `LiveWorkoutController.RunBodyBefore` e `RUN_READER_BEFORE`, che leggono «Salva allenamento» da una pagina aperta prima del
  lotto 1b; con la prova `theBodyOfBeforeStillSaves` e la riga del registro. Promemoria in `docs/lavoro/DA-FARE.md` §40.
- **Un'app nuova da pubblicare** (`docs/prodotto/APP-MOBILE.md`, «The live run»): Android dichiara `VIBRATE` (senza, nell'app non
  vibrava niente, nemmeno il tic dei bottoni) e iPhone ha il comando `haptic`. Con l'app di prima la corsa funziona, senza vibrare.
- **L'informativa è alla versione 1.17** (11/10: la posizione anche per una camminata o un trekking; DECISIONI 2026-10-11
  (6)); la 1.16: fra i dati della corsa che arrivano a Myono, se la distanza l'ha scritta l'atleta. Vale
  per chi si registra da oggi; chi c'è già non deve riaccettare.
- In sola lettura, le corse salvate e quante senza GPS:

      SELECT count(*), count(*) FILTER (WHERE distance_m IS NULL) FROM workout_sessions WHERE moving_s IS NOT NULL;

- La **Permissions-Policy** ora cambia con la pagina: `geolocation=(self)` sulla sola `/allenamento/corsa`. Per controllarla
  in produzione: `curl -sI https://<dominio>/login | grep -i permissions-policy` (la regola di sempre) e lo stesso su
  `/allenamento/corsa` (il rimando all'accesso porta già quella della corsa).

**V160: le ripetute dal vivo** (12/10, lotto 2, DECISIONI 2026-10-12 (3)). Aggiunge a `workout_block_reps`
`from_phone BOOLEAN NOT NULL DEFAULT false` (su PostgreSQL tocca solo il catalogo, la tabella non si riscrive): vero quando i
numeri della ripetuta li ha misurati il telefono, e i giri di un orologio li sostituiscono. **Annullare**: un'immagine di prima
ignora la colonna; le ripetute dal vivo salvate restano sedute con le loro serie, e «Esegui» torna ad aprire il tracker. Una
pagina delle ripetute aperta in quel momento manda il suo salvataggio a un indirizzo che non c'è più (404, «non sono riuscito a
salvare»): le ripetute restano sul telefono finché non si eliminano. Niente da fare su Railway. **Dopo il rilascio:**
- **L'informativa è alla versione 1.18**: fra i dati che arrivano a Myono con le ripetute, l'attività e i tempi, i metri e i
  recuperi di ogni serie. Vale per chi si registra da oggi; chi c'è già non deve riaccettare (aggiunge una funzione che si usa
  solo scegliendola).
- La **Permissions-Policy** con `geolocation=(self)` vale ora anche su `/allenamento/ripetute`: si controlla con lo stesso
  `curl -sI` su quell'indirizzo.
- In sola lettura, le ripetute salvate e quante serie misurate dal telefono:

      SELECT count(DISTINCT b.session_id), count(*) FILTER (WHERE r.from_phone)
        FROM workout_block_reps r JOIN workout_blocks b ON b.id = r.block_id;

**V161: il trail già fatto chiude la corsa** (13/10, DECISIONI 2026-10-13 (8)). Una volta sola, all'avvio: le sedute di corsa,
trail, camminata e trekking ancora da fare (`PLANNED`) delle ultime due settimane, con un allenamento dello sport gemello nello
stesso giorno dell'atleta che non ha già chiuso una seduta, diventano fatte (`DONE`, `done_activity_id`). Il fuso è quello
dell'account, o Europe/Rome se manca o non è valido (mai un errore: una migrazione che fallisce ferma l'avvio). Tocca poche
righe, con l'indice `idx_planned_sessions_user_day`. **Annullare**: un'immagine di prima lascia le sedute come sono (fatte, e
con il loro allenamento); per riaprirle a mano, `UPDATE planned_sessions SET status = 'PLANNED', done_activity_id = NULL
WHERE ...` sulle righe che si vogliono, non su tutte. Niente da fare su Railway. **Dopo il rilascio**, in sola lettura, le
sedute chiuse da un gemello nelle ultime due settimane:

      SELECT p.sport_type, a.sport_type, count(*)
        FROM planned_sessions p JOIN activities a ON a.id = p.done_activity_id
       WHERE p.status = 'DONE' AND p.planned_on >= CURRENT_DATE - 14 AND p.sport_type <> a.sport_type
       GROUP BY 1, 2;

**V164: l'altro allenamento del giorno chiude la seduta riaperta** (16/10, DECISIONI 2026-10-16 (1)). Una volta sola,
all'avvio, la regola di V161 allargata allo sport esatto: le sedute ancora da fare (`PLANNED`) delle ultime due settimane,
con un allenamento dello stesso giorno dello stesso sport o del gemello che non ha già chiuso una seduta, diventano fatte -
lo sport esatto prima. Ripara le sedute tornate da fare quando è stato cancellato l'allenamento che le chiudeva (la corsa
dell'app da 0,24 km cancellata accanto al trail del 15/10). Poche righe, lo stesso indice. **Annullare** come V161, riga per
riga. Niente da fare su Railway. **Dopo il rilascio**, in sola lettura, quante sedute delle ultime due settimane sono
chiuse dallo sport esatto e quante dal gemello:

      SELECT p.sport_type = a.sport_type AS stesso_sport, count(*)
        FROM planned_sessions p JOIN activities a ON a.id = p.done_activity_id
       WHERE p.status = 'DONE' AND p.planned_on >= CURRENT_DATE - 14
       GROUP BY 1;

**V162: un file per un allenamento scelto** (13/10, DECISIONI 2026-10-13 (9)). Aggiunge a `import_jobs` la colonna
`onto_activity_id` (nullable, `ON DELETE SET NULL`) e il suo indice parziale: nessuna riga riscritta, un'operazione sul
catalogo, istantanea. La scrivono i caricamenti dal «+» di un allenamento sulla home; tutti gli altri la lasciano vuota.
Niente da fare su Railway, nessuna variabile nuova. **Durante il rilascio** il container vecchio non conosce la colonna e
non la scrive: un file caricato dal «+» su una pagina di prima va in coda senza legame, e si unisce come sempre, per sport e
orario. **Dopo il rilascio**, in sola lettura, i file legati a un allenamento e come sono finiti:

      SELECT status, count(*) FROM import_jobs WHERE onto_activity_id IS NOT NULL GROUP BY 1;

**V163: la dinamica di corsa, e i grafici da uno screenshot** (14/10, DECISIONI 2026-10-14 (5)). Quattro colonne su
`activities` (tre nullabili e `series_from_photo BOOLEAN NOT NULL DEFAULT FALSE`, che su PostgreSQL 16 non riscrive la
tabella) e tre nullabili su `telemetry_samples`, la hypertable compressa: TimescaleDB 2.13 aggiunge una colonna nullabile
senza default anche ai chunk compressi, come operazione sul catalogo. Il `lock_timeout` di 5 secondi vale anche qui: se un
lavoro di compressione tiene la tabella, la migrazione fallisce e il rilascio non parte - si rilancia. Niente da fare su
Railway. **Durante il rilascio** il container vecchio non scrive le colonne nuove: un .FIT importato in quei minuti perde
la sua dinamica, i grafici no. **Una cosa nuova da sapere**: le serie stimate da uno screenshot si **cancellano** quando
arriva il .FIT dello stesso allenamento (fino al 19/10 anche il servizio esterno collegato) - l'unico `DELETE` su `telemetry_samples` fuori dalla cancellazione di un
allenamento o di un account, anche su un chunk compresso (supportato da TimescaleDB 2.11). **Dopo il rilascio**, in sola
lettura:

      SELECT count(*) FILTER (WHERE series_from_photo) AS stimati,
             count(*) FILTER (WHERE avg_ground_contact_ms IS NOT NULL) AS con_dinamica
        FROM activities WHERE start_time > now() - interval '30 days';

**V165: come si recupera** (12/10, DECISIONI 2026-10-12 (4)). Aggiunge a `training_plan_blocks` `recovery_mode VARCHAR(8)`,
nullable e senza default (tocca solo il catalogo), con `chk_training_plan_blocks_recovery_mode` (STANDING, WALKING, JOGGING),
che rilegge le righe una volta: tutte nulle, millisecondi. **Annullare**: un'immagine di prima ignora la colonna, e chi
aveva scelto come recuperare non lo vede più finché non si torna avanti; niente si rompe. Niente da fare su Railway.

**V166: la sostituzione dell'ultima volta** (19/10, DECISIONI 2026-10-19 (7)). Aggiunge a `workout_exercise_notes`
`past_swap_answer VARCHAR(8)`, nullable e senza default (tocca solo il catalogo), con
`chk_workout_exercise_notes_past_swap_answer` (NO, TAKEN, TODAY, FOREVER), che rilegge le righe una volta: tutte nulle. È la
tabella che cresce con ogni esercizio di ogni seduta, quindi il controllo è la lettura più lunga: secondi, non minuti, alle
misure di oggi. **Annullare**: un'immagine di prima ignora la colonna; le sedute aperte in quel momento rifarebbero la domanda
alla versione dopo, niente si rompe. Niente da fare su Railway.

**V174: le analisi** (25/10, DECISIONI 2026-10-25 (3)). Crea tre tabelle vuote: `lab_consents` (il consenso alle analisi,
una riga per atleta, ed è anche il cancello del salvataggio), `lab_reports` (un prelievo, con il nome che l'atleta gli dà) e `lab_values` (i suoi valori),
con gli indici che cominciano dall'atleta. Niente si riscrive, quindi parte in un attimo. Restano finché l'atleta non
elimina un referto, ritira il consenso da «I tuoi consensi», ricomincia da zero o cancella l'account: nessun lavoro
notturno le pota, e crescono di qualche referto l'anno per atleta, al più ottanta valori l'uno. **Annullare**: un'immagine
di prima ignora le tre tabelle, niente si rompe; le analisi salvate nel frattempo restano lì e tornano con la versione
dopo. La lettura delle foto va nella corsia delle foto (`photo:labs-scan`, `docs/prodotto/LIMITI.md`). Niente da fare su
Railway.

**V173: il segno della riunione delle note se ne va** (24/10, DECISIONI 2026-10-23 (13)). `DROP TABLE notes_tidied` (V170),
in un rilascio suo dopo quello in cui il reset ha smesso di svuotarla (`a94aa374`, `SUCCESS` il 24/10): il lavoro che la
scriveva era già tolto il 23/10. Nessuna entità la mappava, quindi un rollback del codice oltre questo punto parte lo
stesso. Niente da fare su Railway.

**V167: toglie le tabelle del collegamento esterno** (19/10, DECISIONI 2026-10-19 (9)). `DROP TABLE` di `provider_events`,
`provider_connections` e della tabella dell'iscrizione al webhook, e `DROP COLUMN activities.merged_external_id` con il suo
indice. **In due rilasci, non in uno.** Il primo porta il codice senza il collegamento: le tabelle e la colonna restano,
nessuno le legge più. Il secondo porta la sola V167, e parte **solo dopo che il primo è `SUCCESS`**. Il motivo: la
migrazione gira all'avvio della versione nuova, mentre la vecchia serve ancora e legge quelle tabelle e quella colonna (la
home, Connessioni, ogni `Activity` caricata da Hibernate) - nello
stesso rilascio sarebbero 500 per il minuto dell'avvio, e per sempre se l'avvio nuovo fallisse. **La regola, per ogni
rilascio**: una colonna o una tabella che il codice in produzione legge si toglie nel rilascio dopo quello che smette di
leggerla. **Non si torna indietro**: i token cancellati non si ricostruiscono, e dopo la V167 un'immagine di prima non parte
più (Hibernate valida lo schema e non trova la colonna): un rollback del codice oltre questo punto vuol dire ripristinare il
database. Il `lock_timeout` di 5 secondi vale anche qui: `activities` è la tabella più letta, e se una lettura lunga la tiene
la migrazione fallisce e il rilascio non parte - si rilancia. Togliere la colonna tocca solo il catalogo, niente riscrittura.
Le attività importate restavano, con le loro fonti, i giri e i campioni, fino al 13/11 (§9). **Su Railway**: le variabili del
collegamento sono già state tolte da Luca il 19/10; restano da togliere a mano `MOBILE_ANDROID_PACKAGE`, `MOBILE_ANDROID_FINGERPRINTS` e
`MOBILE_APPLE_APP_ID`, che dal primo rilascio nessuno legge più (lasciate, non fanno niente).

**V168: le calorie del giorno dal telefono** (20/10, DECISIONI 2026-10-20 (2)). Aggiunge a `health_daily_steps`
`active_kcal` e `basal_kcal`, `INTEGER` nullable senza default (toccano solo il catalogo), con due `CHECK` (0-20000 e
0-10000) che rileggono le righe una volta: poche, sette giorni per atleta al più per dodici mesi. Un rilascio solo: il
codice di prima non nomina le colonne. **Annullare**: un'immagine di prima le ignora, e le letture di quei minuti le
lasciano dove sono. Niente da fare su Railway. **Il consenso**: i consensi nuovi si scrivono al testo 3, che nomina le
calorie; quelli al testo 2 valgono ancora (`HealthConsentRepository.STILL_VALID_FROM`), e le calorie le chiede il telefono
con il suo popup di sistema. Fra il deploy delle 16 del 20/10 e quello che porta questa regola, il testo 2 non valeva e la
lettura di chi aveva il telefono collegato era ferma (i passi di Davide, DECISIONI 2026-10-20 (3) e (4)): con questo
deploy riparte da sola. Quanti consensi per testo, in sola lettura:

      SELECT text_version, count(DISTINCT user_id) FROM health_consents GROUP BY text_version;

**V169: un esercizio concluso** (21/10, DECISIONI 2026-10-21 (3)). Aggiunge a `workout_exercise_notes` `concluded_at
TIMESTAMPTZ`, nullable senza default e senza vincoli: tocca solo il catalogo, nessuna rilettura delle righe. Le righe di
prima restano non concluse, come sono. Un rilascio solo: il codice di prima non nomina la colonna. **Annullare**:
un'immagine di prima la ignora, e un esercizio concluso torna modificabile finché non si ripubblica. Niente da fare su
Railway.

**V170: le note dette due volte** (22/10, DECISIONI 2026-10-22 (2)). *Il lavoro che la usava è tolto il 23/10, il
24/10 il reset ha smesso di svuotarla, e la V173 l'ha tolta lo stesso giorno.*
Crea `notes_tidied`, vuota: una riga per atleta
le cui note di prima del 22/10 sono state riunite dal lavoro delle 03:40 (`app.ai.notes-tidy-cron`). Nessuna riga
riletta. Se ne va con l'atleta e con il reset, insieme alle note, ed esce nell'export (`scripts/export-athlete.sql`).
La prima notte dopo il deploy riunisce fino a 40 atleti, una chiamata al modello per ogni gruppo di note sullo
stesso argomento, sulla corsia della notte (al più il 30% del tetto di piattaforma): con le note di oggi, poche decine
di chiamate. Le note sostituite non si cancellano: si chiudono, e stanno fra le «non più vere» della pagina delle note.
Quante ne ha chiuse, in sola lettura:

      SELECT count(*) FROM ai_memory WHERE resolved_because = 'superseded';

**Annullare**: un'immagine di prima ignora la tabella. Una nota chiusa per sbaglio la riapre l'atleta dalla pagina, o:

      UPDATE ai_memory SET resolved_at = NULL, resolved_because = NULL WHERE id = '<id>' AND user_id = '<atleta>';

**V171: una seduta spostata** (22/10, DECISIONI 2026-10-22 (2)). Aggiunge a `planned_sessions` `moved BOOLEAN NOT NULL
DEFAULT FALSE` (solo catalogo, su PostgreSQL 11 e oltre) e segna spostate le sedute di un piano di schede che non stanno
più sul giorno per cui il piano le ha scritte: un `UPDATE` sulle sole righe con `plan_day`, che esistono
dai piani di schede (V150, 09/10), dentro lo `statement_timeout` di 30 secondi. Un rilascio solo: il codice di prima non nomina la colonna, e il default copre le sue
scritture. **Annullare**: un'immagine di prima la ignora. Niente da fare su Railway.

**V172: le letture spente** (23/10, DECISIONI 2026-10-23 (14)). Crea `phone_reads_off`, vuota: una riga per lettura che
l'atleta ha spento da «I tuoi consensi» (passi, calorie, sonno, allenamenti, GPS), al più cinque per atleta. Se ne va con
l'account; il reset la tiene, perché è una scelta e non un dato registrato; esce nell'export
(`scripts/export-athlete.sql`). Un rilascio solo: il codice di prima non la nomina. Quante letture spente ci sono, in sola
lettura:

      SELECT what, count(*) FROM phone_reads_off GROUP BY what;

**Annullare**: un'immagine di prima ignora la tabella, e chi aveva spento qualcosa torna a leggerlo tutto finché non si
ripubblica. Niente da fare su Railway.

**V175: le calorie hanno il loro consenso** (25/10, DECISIONI 2026-10-25 (6)). Allarga `chk_health_consent_scope` a
`energy` e dà a ogni atleta con il consenso dei passi quello delle calorie, con la stessa data e lo stesso testo: una riga
per atleta, copiata da quelle che ci sono (`INSERT … SELECT`, niente scritto a mano). Da qui un consenso per lettura,
dato dall'interruttore in «I tuoi consensi»; `POST /api/health/consent`, il sì unico di «Sincronizza», non c'è più (una
pagina aperta da prima riceve un 404 per qualche minuto). Quanti consensi per lettura, in sola lettura:

      SELECT scope, count(*) FROM health_consents GROUP BY scope;

**Annullare**: un'immagine di prima ignora le righe `energy` e torna al consenso unico. Niente da fare su Railway.

**V176: le analisi tengono il segno, e le chiavi di prima si rimettono a posto** (25/10, DECISIONI 2026-10-25 (13)). Aggiunge
a `lab_values` la colonna `qualifier` («<» o «>», nulla per un numero esatto) e riscrive con `UPDATE` le chiavi `analyte`
salvate con le regole di prima (la glicata, l'emoglobina delle urine, la formula leucocitaria, gli indici delle piastrine,
RDW-SD, LH, FSH, prolattina, vitamina D3, gli esami fuori catalogo in %). Nessun dato personale nel file, solo chiavi; la
tabella ha qualche decina di righe, quindi parte in un attimo. Quante righe per chiave dopo, in sola lettura:

      SELECT analyte, count(*) FROM lab_values GROUP BY analyte ORDER BY analyte;

**Annullare**: un'immagine di prima ignora la colonna, e legge le chiavi nuove come esami fuori catalogo (le pagine
funzionano, i gruppi cambiano); le chiavi non tornano indietro da sole. Niente da fare su Railway.

**V177: gli appunti di una voce delle analisi** (26/10, DECISIONI 2026-10-26 (4)). Aggiunge a `lab_reports` la colonna
`notes` (`VARCHAR(2000)`, nulla), senza valore di default: niente da riscrivere, parte in un attimo anche su una tabella
piena. Quante voci hanno appunti, in sola lettura (il testo non si guarda: sono parole dell'atleta sulla sua salute):

      SELECT count(*) FILTER (WHERE notes IS NOT NULL) AS con_appunti, count(*) FROM lab_reports;

**Annullare**: un'immagine di prima ignora la colonna; gli appunti scritti intanto restano nel database e tornano con
l'immagine nuova. Niente da fare su Railway.

**V178: il recupero torna nella serie** (26/10, DECISIONI 2026-10-26 (9)). Due cose. Aggiunge a `workout_blocks` la
colonna `recovery_mode` (`VARCHAR(8)`, nulla, con il suo `CHECK`), senza default: parte in un attimo. E riporta i blocchi
Recupero delle schede nel blocco prima di loro (il recupero dell'ultima serie), quando si può, poi rinumera le posizioni:
un ciclo sulle righe `RECOVERY` di `training_plan_blocks`, poche, quindi breve. Quanti Recupero restano (quelli che non si
potevano riportare: a distanza, di più serie, primi della scheda), in sola lettura:

      SELECT count(*) FROM training_plan_blocks WHERE kind = 'RECOVERY';

**Annullare**: un'immagine di prima ignora la colonna e legge le schede com'è: i recuperi riportati nella serie restano
lì (la pagina di prima li mostra nella colonna «Rec»), i blocchi tolti non tornano. Niente da fare su Railway.

**V179: il recupero ha una riga sua** (26/10, DECISIONI 2026-10-26 (15)). Solo colonne nuove, senza riscrivere tabelle:
`training_plan_blocks.recovery_measure` (`NOT NULL DEFAULT 'TIME'`, un default costante), `training_plan_block_sets.recovery_m`
e `.recovery_mode`, `workout_blocks.recovery_m`, `workout_block_reps.plan_recovery_m`, ognuna con il suo `CHECK`. Poi un
`UPDATE` copia il modo del blocco sulle sue sessioni che hanno un recupero: poche righe. Quanti recuperi a distanza ci
sono, in sola lettura:

      SELECT count(*) FILTER (WHERE recovery_m IS NOT NULL) AS a_distanza, count(*) FILTER (WHERE recovery_mode IS NOT NULL) AS con_modo
        FROM training_plan_block_sets;

**Da fare nel rilascio dopo**: `training_plan_blocks.recovery_mode` non la legge più nessuno, ma il codice di prima sì,
durante il minuto del rilascio; si toglie con una migrazione sua quando questo è `SUCCESS` (con il suo `CHECK`, e la riga
in `EveryStoredEnumFitsItsCheckIT.LITERALS`).

**Annullare**: un'immagine di prima ignora le colonne nuove e legge il modo dal blocco, che resta com'era alla V179; i
recuperi a distanza scritti intanto per lei non ci sono (la colonna «Rec» resta vuota). Niente da fare su Railway.

**V180: la settimana è di sette giorni** (29/10, DECISIONI 2026-10-29 (4)). Due tabelle nuove, `athlete_weeks` (una riga per
settimana scritta o confermata) e `athlete_week_days` (i suoi sette giorni), e la griglia di «Stile di vita e orari» tradotta
per chi l'aveva compilata: la settimana in vigore questa settimana, più ogni settimana futura salvata diversa da quella prima.
Poche righe, una tabella temporanea che se ne va al commit. Cosa è arrivato, in sola lettura:

      SELECT count(DISTINCT user_id) AS atleti, count(*) AS settimane FROM athlete_weeks;
      SELECT count(*) AS griglie_di_prima FROM athlete_lifestyle WHERE position('A' IN typical_grid) > 0;

**Fatto nel rilascio dopo**: `athlete_lifestyle` e `athlete_lifestyle_weeks` le toglie la V181, con il via di Luca del 29/10
(sotto).

**Annullare**: un'immagine di prima ignora le tabelle nuove e legge la griglia, che resta com'era alla V179; i giorni scritti
intanto nella pagina nuova non li vede. Niente da fare su Railway. Dopo la V181 le tabelle che un'immagine di prima della V180 leggeva
non ci sono più: si torna indietro al più fino al rilascio della V180.

**V181: le tabelle della griglia di prima se ne vanno** (29/10, DECISIONI 2026-10-29 (6); Luca: *«rimuovi vecchie tabelle degli
orari»*). `DROP TABLE athlete_lifestyle_weeks` e `athlete_lifestyle`: il codice dalla V180 non le legge. **Toglie dati e non si
torna indietro**: le fasce «lavoro» della griglia non sono passate nei sette giorni. Si guarda, prima, che il rilascio della V180
sia `SUCCESS`: è lui che ha smesso di leggerle.

**V182: i giorni in cui non ti alleni passano negli orari** (29/10, DECISIONI 2026-10-29 (7); Luca: *«unifica i giorni in cui non
mi alleno»*). Per chi aveva scelto dei giorni in «Come organizzi la settimana» (`users.never_train_days`), quei giorni
diventano «Non mi alleno» nei sette giorni da questa settimana in avanti; chi non aveva mai impostato gli orari riceve la sua
prima settimana, da confermare, con quei giorni di riposo e gli altri a 600 minuti con tutti i momenti (nessun limite). Le
settimane passate non si toccano. Provata su tre atleti finti in una transazione annullata (settimana di questo lunedì, mai
impostata, copiata da una passata). Cosa è arrivato, in sola lettura:

      SELECT count(*) AS con_giorni_fissi FROM users WHERE never_train_days BETWEEN 1 AND 126;
      SELECT count(DISTINCT user_id) AS atleti, count(*) AS settimane FROM athlete_weeks;

**Da fare nel rilascio dopo**: `users.never_train_days` (con il suo `CHECK`, V106) non la legge più nessuno, ma il codice di
prima sì, durante il minuto del rilascio; si toglie con una migrazione sua quando questo è `SUCCESS`. Una scelta salvata dal
codice di prima in quel minuto non passa negli orari. **Dal 13/11 va con le colonne delle ore**, nel rilascio dopo V227 (qui sotto).

**Annullare**: un'immagine di prima rilegge la colonna, che resta com'era; i giorni scritti negli orari dalla V182 restano, e
il riorganizzatore di prima li rispetta già come riposi. Niente da fare su Railway.

**V183: il controllo del mattino** (29/10, DECISIONI 2026-10-29 (8); Luca: *«Fai B e C»*). Una tabella nuova, vuota,
`week_adaptations`: una riga per atleta e giorno con l'impronta della proposta, il perché e com'è finita (`PROPOSED`, `APPROVED`,
`KEPT`). Solo `CREATE`, niente da aspettare né da fare su Railway. La scrive la prima apertura della home del giorno di chi ha
qualcosa da cambiare; la notte cancella le righe più vecchie di 30 giorni alle 3:45 di Roma (`NightlyJobs.purgeOldMorningChecks`, a fette;
la proprietà `app.morning-check.purge-cron`, su Railway `APP_MORNINGCHECK_PURGECRON`, per spostarla). Il modello si chiama al più una volta al giorno per atleta, nella corsia
`advice:week-adaptation` (`docs/prodotto/LIMITI.md`). Cosa succede, in sola lettura:

      SELECT state, count(*) FROM week_adaptations WHERE day >= current_date - 7 GROUP BY state;

**Annullare**: un'immagine di prima non legge la tabella, che resta; le sedute accorciate o tolte con «Approva» restano come
sono, come quelle cambiate dalla chat.

**V184: da dove riparte un blocco ripianificato** (29/10, DECISIONI 2026-10-29 (9); Luca: *«Fai B2 seconda parte»*). Una colonna
nuova, vuota, `macro_cycles.replanned_from` (date): la scrive «Ripianificare il resto del blocco», e il generatore conta le fasi
da lì invece che da `started_on`. Solo `ADD COLUMN` senza default, istantaneo; niente da fare su Railway. Quanti piani sono stati
ripianificati, in sola lettura:

      SELECT count(*) FROM macro_cycles WHERE replanned_from IS NOT NULL;

**V185: una seduta spostata a mano** (30/10, DECISIONI 2026-10-30 (5); Luca: *«Applica deve avvisare "hai spostato
manualmente delle sedute"»*). Aggiunge a `planned_sessions` `moved_by_hand BOOLEAN NOT NULL DEFAULT false` - con un default
costante, istantaneo anche su una tabella piena - e lo accende sulle sedute ancora da fare, da questa settimana, che `moved` dice
spostate: chi le abbia spostate prima non si sa, e chiedere una volta in più costa meno. L'`UPDATE` tocca poche righe per
atleta. Niente da fare su Railway. Quante sedute aspettano la domanda, in sola lettura:

      SELECT count(*) FROM planned_sessions WHERE moved_by_hand AND status = 'PLANNED';

**Annullare**: un'immagine di prima non legge la colonna e conta di nuovo da `started_on` alla prossima riscrittura del piano; le
sedute già riscritte restano come sono.

**V187: i km di una seduta saltata, ripresi una volta** (30/10, DECISIONI 2026-10-30 (10)). Aggiunge a `planned_sessions`
`volume_recovered BOOLEAN NOT NULL DEFAULT false` - con un default costante, istantaneo anche su una tabella piena - e lo accende
sulle sedute saltate da lunedì scorso in poi, poche righe per atleta. Niente da fare su Railway. Quante sedute saltate aspettano
ancora di essere riprese, in sola lettura:

      SELECT count(*) FROM planned_sessions WHERE status = 'SKIPPED' AND NOT volume_recovered
         AND macro_cycle_id IS NOT NULL AND planned_on >= date_trunc('week', now())::date;

**Annullare**: un'immagine di prima non legge la colonna e riprende solo i km che toglie la riorganizzazione, come prima.

**Un'app nuova da pubblicare, per salvare e condividere la cartolina** (27/11, DECISIONI 2026-11-27 (6)): nell'app «Salva
l'immagine» e «Condividi» li fa il telefono (`shareImage`), e con l'app di prima continuano a non fare niente. Arriva con lo
stesso workflow `mobile` da `main` della tastiera qui sotto. Da provare su TestFlight: «Salva l'immagine» chiede le Foto la prima
volta e dice «Immagine salvata»; «Condividi» apre il foglio di iOS; su iPad il foglio parte dal fondo della pagina.

**Un'app nuova da pubblicare, per la tastiera su iPhone** (27/11, DECISIONI 2026-11-27 (3), «Su iPhone la tastiera accorcia
la pagina»): con la tastiera aperta la pagina si accorcia invece di spostarsi, la barra in alto resta e la barra nera di iOS
sopra la tastiera non c'è più. Arriva solo con il workflow `mobile` lanciato a mano da `main`, TestFlight spuntato. Da
provare su TestFlight prima della revisione: «Registra un pasto» sulla Home e la chat, con la barra in alto che resta, le
barre in basso nascoste a tastiera aperta e di nuovo lì chiudendola. Con l'app di prima tutto resta com'era.

**Un'app Android nuova da pubblicare, per la fotocamera del pasto** (07/12, DECISIONI 2026-12-07 (5)): sulla home la macchina
fotografica del pasto apre la fotocamera nella pagina, e su Android il WebView la dà solo se l'app dichiara `CAMERA`, che entra
con il workflow `mobile` lanciato a mano da `main` (l'APK nella release pilota). Con l'app di prima il foglio dice «Fotocamera
non disponibile» e Galleria e File funzionano. Sull'iPhone e sul sito niente da fare. Niente su Railway: la pagina manda
`Permissions-Policy: camera=(self)` ovunque tranne che nelle pagine della corsa.

**Un'app nuova da pubblicare, per le vibrazioni** (02/11, DECISIONI 2026-11-02 (18)): il comando `haptic` ha lo stile `tap` su
iPhone ed esiste anche su Android. Arriva ai telefoni solo con il workflow `mobile` lanciato a mano da `main` (TestFlight con la
casella spuntata, l'APK nella release pilota). Con l'app di prima tutto funziona come prima: su iPhone il tic dei tocchi non
vibra, su Android vibra la WebView.

**Gli orari senza le fasce del giorno** (02/11, DECISIONI 2026-11-02 (19)): `athlete_week_days.moments` resta, con il suo vincolo;
l'applicazione ci scrive 31 (tutte e cinque le fasce, cioè «Indifferente») su un giorno con le ore e 0 sul riposo, e non la
legge più. Le fasce scritte prima restano nel database: toglierle, o togliere la colonna con una migrazione, lo decide Luca.
Quante righe hanno ancora una fascia scelta, in sola lettura:
`SELECT count(*) FROM athlete_week_days WHERE minutes IS NOT NULL AND moments <> 31;`. **Dal 13/11 (V227) la colonna non la
scrive né la legge più nessuno**, con le ore: si toglie nel rilascio dopo, vedi V227.

**Sotto gli esercizi non c'è più «Chiedi al coach»** (02/11, DECISIONI 2026-11-02 (20)): `workout_exercise_notes.ai_feedback`
(V12) e `workout_blocks.ai_feedback` (V155) restano, ma l'applicazione non le mappa più: non le scrive e non le legge, e i
commenti già scritti non si vedono più (né sotto la carta, né nella seduta finita). Le chiamate `gym-feedback` e
`block-feedback` spariscono dal registro; resta `gym-summary`, il commento a fine seduta. Toglierle, o svuotarle, è una
cancellazione di dati e la decide Luca. Si annulla senza danni: un'immagine di prima riprende a leggerle e a scriverle. Quanti
commenti restano, in sola lettura:
`SELECT (SELECT count(*) FROM workout_exercise_notes WHERE ai_feedback IS NOT NULL), (SELECT count(*) FROM workout_blocks WHERE ai_feedback IS NOT NULL);`.

**V200: le zone che carica un esercizio** (04/11, DECISIONI 2026-11-04 (4)). Aggiunge `training_plan_exercises.loaded_zones`,
vuota, con il suo `CHECK` (solo nomi di `BodyArea` separati da virgole): istantanea, nessuna riga riscritta. **Dopo il deploy
ogni esercizio con un nome libero già letto si rilegge una volta** (la colonna nulla è il segno): quelli che il catalogo
riconosce per nome gratis, gli altri con una chiamata `service:exercise-load` per giro di al più 40 esercizi, nella corsia di
servizio (`AiBudgetGuard.SERVICE_CALLS_PER_DAY = 12` per atleta), quando l'atleta salva una scheda o apre una pagina che le
legge. Una libreria grande si legge quindi in qualche giorno, non in uno: niente da fare su Railway, ma nel registro le
chiamate `service:exercise-load` salgono per qualche giorno. Si annulla senza danni: un'immagine di prima non mappa la colonna.
**Dal 10/12 (V281) il modello solo al salvataggio**: un nome libero si legge prima in Java, dal gruppo scelto dall'atleta o dal
catalogo; al modello va, una chiamata per salvataggio, solo quello che Java non sa, e una pagina non lo chiama più. Dopo il
deploy le righe `service:exercise-load` nel registro calano. V281
aggiunge tre colonne vuote (`muscle` su `workout_exercise_notes` e `training_plan_exercises`, `how_to` su
`workout_exercise_notes`): istantanea, niente da fare su Railway.
Quanti esercizi aspettano ancora le zone, in sola lettura:
`SELECT count(*) FROM training_plan_exercises WHERE catalog_id IS NULL AND loaded_zones IS NULL AND NOT load_set_by_athlete;`. V282 (11/12) aggiunge `training_plan_exercises.single_limb`, BOOLEAN NOT NULL DEFAULT FALSE: istantanea su
PostgreSQL, niente da fare.

**V283 (11/12): ogni test da oggi in poi ha la sua seduta** (DECISIONI 2026-12-11 (2)). Scrive una riga in `planned_sessions` per
ogni test con una disciplina, da oggi in poi, che nel suo giorno non ha una seduta di quella disciplina (da fare o fatta): poche
righe, un `INSERT ... SELECT` solo. Niente da fare su Railway; quante ne ha scritte, in sola lettura:
`SELECT count(*) FROM planned_sessions s JOIN athlete_events e ON e.user_id = s.user_id AND e.event_on = s.planned_on AND e.kind = 'TEST' AND e.sport = s.sport_type WHERE s.note = left(e.title, 300) AND s.created_at > now() - interval '1 day';`

**V297 (17/12): le serie del telefono con la distanza** (DECISIONI 2026-12-17 (4)). Un `UPDATE` delle attività dal 01/12 con
una fonte Salute o Health Connect e senza file: con tre `EXISTS` per attività (le fonti e le serie, che usano i loro indici) e
un `statement_timeout` di cinque minuti, come la V288. Niente da fare su Railway.

**V296 (17/12): passo e cadenza del telefono a blocchi** (DECISIONI 2026-12-17 (3)). Aggiunge `activities.series_phone_blocks`
(`BOOLEAN NOT NULL DEFAULT false`: nessuna riscrittura). Da lì il telefono rilegge una volta le serie che aveva mandato prima,
quando passa da quegli allenamenti: nel registro le righe `Phone series on activity … WRITTEN` saranno più del solito per un
giorno o due. **Tornare indietro** regge: la colonna resta e nessuno la legge. Niente da fare su Railway.

**V295 (17/12): il battito del telefono** (DECISIONI 2026-12-17 (1)). Aggiunge `activities.series_heart_from_phone`
(`BOOLEAN NOT NULL DEFAULT false`: un valore costante, nessuna riscrittura della tabella) e segna le serie dal 01/12 fatte solo
di battito: un `UPDATE` sulle attività da quel giorno, con due `EXISTS` su `telemetry_samples` per attività, che usano l'indice
per attività. Con il `lock_timeout` di 5 secondi si ferma se trova la tabella occupata, e l'applicazione non parte: si riprova il
deploy. **Durante il deploy** la versione di prima non legge la colonna. **Tornare indietro** regge: la colonna resta e nessuno la
legge. Niente da fare su Railway.

**V285 (12/12): la scheda di uno sport che l'app non ha** (DECISIONI 2026-12-12 (7)). Rifà il vincolo di `training_plans.sport`
con `OTHER`, aggiunge `training_plans.sport_name` (`VARCHAR(40)`, solo su una scheda `OTHER`) e `title`, `how` su
`training_plan_blocks` e `workout_blocks`, tutte vuote: istantanea, con `lock_timeout` di 5 secondi sul vincolo. Niente da fare
su Railway; quante schede «Altro» ci sono, in sola lettura: `SELECT count(*) FROM training_plans WHERE sport = 'OTHER';`

**V287 (13/12): «Follower» per nome** (DECISIONI 2026-12-13 (7)). Toglie `users.handle` con il suo indice e il suo `CHECK`, e
aggiunge `users.followers_seen_at`, vuota: istantanea, con il `lock_timeout` di 5 secondi. La versione di prima legge `handle`:
nei pochi secondi in cui le due versioni convivono durante il deploy, «Persone» della vecchia può rispondere con un errore, e
basta ricaricare. Niente da fare su Railway.

**V286 (13/12): «Persone»** (DECISIONI 2026-12-13 (6)). Aggiunge a `users` il nome utente (`handle`, vuoto, tolto da V287) e il codice del
link del profilo (`profile_code`, `NOT NULL` con un valore a caso per riga): il valore predefinito non è costante, quindi
**PostgreSQL riscrive la tabella `users`** sotto un blocco esclusivo. Con poche centinaia di account è questione di millisecondi,
con il `lock_timeout` di 5 secondi; se scade, la migrazione fallisce e l'app non parte: si rilancia il deploy. Crea `follows` e
`follow_blocks`, vuote. Niente da fare su Railway; in sola lettura, quante persone si seguono:
`SELECT count(*) FROM follows;`

**V202: ogni versione che parte ha un numero** (04/11, DECISIONI 2026-11-04 (20)). Crea `app_releases` (numero dalla
sequenza, `build_key` unico, `created_at` quando è partita), vuota: istantanea. All'avvio l'applicazione scrive la riga del suo commit
(`RAILWAY_GIT_COMMIT_SHA`, che Railway mette da sé a ogni deploy da GitHub; fuori da Railway l'ora della build) e il numero
compare in grigio accanto al logo: il primo deploy dopo questa migrazione è «v1», il push dopo «v2». Lo stesso commit
ridistribuito tiene il suo numero. Niente da fare su Railway; se la variabile mancasse, ogni build sarebbe comunque un numero
nuovo. Nessuno cancella le righe, di proposito (una per rilascio). Quale numero ha la versione in produzione, in sola lettura:
`SELECT number, build_key, created_at FROM app_releases ORDER BY number DESC LIMIT 3;`. Si annulla senza danni: un'immagine di
prima non legge la tabella, e il logo resta senza numero.

**V203: la cifra dopo il punto** (05/11, DECISIONI 2026-11-05 (4)). Aggiunge `major` e `minor` ad `app_releases` e scrive
`major = number, minor = 0` sulle righe che ci sono (qualche decina: istantaneo), così la versione in produzione si legge «v18.0»
come prima del punto. Da qui una versione **piccola** sale dopo il punto (v18.0 → v18.1), una **grande** prima e torna a .0
(→ v19.0), e grande è solo una funzionalità nuova o un cambio grosso delle logiche (Luca, 05/11: *«Non possiamo creare 4
versione principali al giorno»*; la regola per chi scrive il commit è nella skill `rilascio`). Grande la fa la riga
`Versione: grande` nel messaggio del commit che Railway mette in produzione: lo legge da
`RAILWAY_GIT_COMMIT_MESSAGE`, che Railway scrive da sé a ogni deploy da GitHub, come il commit. Niente da fare su Railway; senza
la variabile ogni versione è piccola. Con più commit in un merge conta quello in cima a `main`, l'unico che Railway costruisce: per questo una pull request si unisce con «Rebase and merge», che lascia in cima l'ultimo commit del ramo e non un «Merge pull request» (dal 12/11, §6.4b). In sola
lettura: `SELECT major, minor, build_key, created_at FROM app_releases ORDER BY number DESC LIMIT 3;`. Si annulla senza danni:
un'immagine di prima legge solo `number`, e il logo torna «v19».

**30/11: «Riorganizza la settimana», la scritta dei giorni cambia** (DECISIONI 2026-11-29 (6) e 2026-11-30 (11)). Nessuna
migrazione. In cima «Le tue attività programmate»; i giorni da spuntare restano, con `POST /planned/ripianifica/giorno`. Esce
l'alias `POST /orari/giorno`: **nel minuto del rilascio** un foglio aperto da prima del 13/11 che tocca un giorno riceve «Non
trovato», e ricaricando la pagina il foglio è quello nuovo.

**V227: un giorno è sì o no, e «Stile di vita e orari» se ne va** (13/11, DECISIONI 2026-11-13 (25)). Aggiunge
`athlete_week_days.trains` (nullabile, senza default: non riscrive la tabella) e la scrive `false` sulle sole righe di riposo
(`minutes IS NULL`): un giorno tolto negli orari resta tolto nella sua settimana, e da lì in avanti decidono i giorni «no» dei
piani (`macro_cycles.unavailable_days`) e i tocchi di «Riorganizza la settimana». Le righe con le ore restano con `trains` nullo,
e il codice nuovo non le conta. Pochi atleti, al più otto settimane l'uno: istantanea. Spariscono `/orari`, il passo 2 di
«Sistema la settimana» (`/settimana` porta al foglio) e il passo delle ore dell'ingresso (`/welcome/hours` torna a `/welcome`).
**Nel minuto del rilascio**: una pagina del foglio aperta prima del deploy tocca ancora `POST /orari/giorno`, che resta per
questo rilascio e fa solo il tocco *(uscito il 30/11, sotto)*; un giorno salvato dal codice di prima in quel minuto non passa (come in V182). **Da guardare
dopo il deploy**, in sola lettura: `SELECT count(*) FILTER (WHERE trains IS NOT NULL) AS toccati, count(*) AS righe FROM
athlete_week_days;`. **Annullare**: un'immagine di prima legge ancora le colonne delle ore, intatte; i tocchi fatti dopo il deploy
(`minutes` nullo) li leggerebbe come riposi.
**Da fare nel rilascio dopo**, con il via di Luca e dopo il deploy `SUCCESS` di questo: una migrazione che toglie
`athlete_week_days.minutes`, `moments`, `sport` e `kept_minutes` con i loro `CHECK` (`ck_athlete_week_days_rest`,
`ck_athlete_week_days_kept`, quelli di `minutes`, `moments` e `sport`), toglie le righe con `trains` nullo e rende `trains`
`NOT NULL`; e `users.never_train_days` con il suo `CHECK` (V106), che non legge nessuno da V182. Nello stesso rilascio esce
l'alias `POST /orari/giorno` (`WeekRequestController.touchDayFromBefore`: uscito il 30/11), e la voce `athlete_week_days.sport` di
`EveryStoredEnumFitsItsCheckIT`. È in DA-FARE §71. **Toglie dati e non si annulla**: le ore scritte negli orari, che nessuna
schermata mostra più.

**V225: gli esercizi di casa cambiano id** (12/11, DECISIONI 2026-11-12 (2)). Nessuna colonna nuova: tre scritture sui
dati. Crea in `exercise_catalog` le 35 righe `own_…` copiandole da quelle con gli id di prima, sposta `catalog_id` in
`training_plan_exercises` e in `workout_exercise_notes`, e segna ritirate le 35 di prima, che restano. Tocca solo le
righe con uno di quei 35 id (indici parziali di V139); su un database vuoto non fa niente. **Da guardare dopo il deploy**: il conto lo scrive l'applicazione nel registro a ogni avvio, subito dopo il catalogo -
`Exercise catalogue: N card rows and M session rows still name a retired exercise` - e si legge dai log del deploy
su Railway, senza aprire il database. All'avvio del rilascio di V225 dice quello che la migrazione ha lasciato (zero,
se è andata); **le righe scritte dall'istanza di prima nel minuto del rilascio le dice l'avvio dopo**. A mano, le
stesse due cifre: un `SELECT count(*)` su `training_plan_exercises` delle righe con uno dei 35 id di prima (V225 li elenca) e lo stesso su
`workout_exercise_notes`. Un numero piccolo sopra zero sono quelle righe: si leggono lo stesso, e le sposterebbe una migrazione con le stesse due `UPDATE`. **Il 12/11 non ce ne sono state**:
gli avvii della v1.12.7 e della v1.12.8 dicono zero e zero. **Un rollback
all'immagine di prima** non rompe niente: le righe con gli id di prima ci sono ancora, e quell'immagine le rimette non ritirate
all'avvio; le righe già spostate le leggerebbe senza zone e senza foto.

**V224: una nota per argomento, e la domanda dopo un mese** (09/11, DECISIONI 2026-11-09 (16)). Due colonne nullabili su
`ai_memory` (`follow_up_question`, `follow_up_at`), istantanee, e `UPDATE users SET notes_tidied_at = NULL`, una riga per
account: il riordino delle note delle 03:40 (`NotesSaidTwice`, V219; tolto l'08/12) ripassa una volta su tutti, al più 40 atleti per notte,
con la regola nuova - una nota per argomento con la sua data, e le note che mescolano più parti del corpo divise. **Da
guardare** (fino all'08/12, quando il riordino è tolto): nel registro della notte `Notes said twice: N athlete(s) tidied`; costa una chiamata per nota con note vicine o
mescolata (`service:note-merge`, `service:note-split`), una volta. Le note riunite e divise vanno in «Non più vere» (perché
`superseded` e `split`), e si riaprono. Si annulla senza danni: un'immagine di prima non legge le colonne nuove, e il segno
rimesso a null fa solo ripassare il riordino. In sola lettura: `SELECT count(*) FILTER (WHERE notes_tidied_at IS NULL) FROM
users;` e `SELECT count(*) FROM ai_memory WHERE follow_up_question IS NOT NULL AND resolved_at IS NULL;` (le note chieste e
ancora aperte).

**V223: l'apertura e la chiusura della giornata** (09/11, DECISIONI 2026-11-09 (15); dal 01/12 il buongiorno è di Java e la
risposta al check-up non c'è più: vale la nota di V269). Riscrive il `CHECK` di
`coach_nudges.kind` con tre motivi nuovi, `DAY_OPEN`, `DAY_CLOSE` e `CHECKUP_REPLY`. Istantanea. Si annulla senza danni:
un'immagine di prima non scrive quei motivi. **Da guardare, perché costa**: ogni cinque minuti (`app.day-bookends.every`) il
lavoro `DayBookends.writeDue` scrive, a chi è attivo negli ultimi sette giorni e non l'ha ancora avuto, il buongiorno (dalle
8 a mezzogiorno nel fuso dell'atleta) e la chiusura (dalle 20): due chiamate al modello al giorno per atleta attivo, tre con
la risposta al check-up, nella corsia del servizio (`service:day-open`, `service:day-close`, `service:day-checkup`), con il
contesto intero della chat. Si spegne senza un rilascio con la variabile `DAY_BOOKENDS_ENABLED=false` sul servizio (al
prossimo riavvio). In sola lettura: `SELECT kind, count(*) FROM coach_nudges WHERE kind IN ('DAY_OPEN','DAY_CLOSE',
'CHECKUP_REPLY') AND subject = to_char(current_date, 'YYYY-MM-DD') GROUP BY kind;` e, per la spesa, `SELECT feature, count(*)
FROM ai_calls WHERE feature LIKE 'service:day-%' AND created_at > now() - interval '1 day' GROUP BY feature;`. Nel registro, un
atleta che fallisce lascia `The day message for one athlete failed`, e gli altri continuano.

**V222: il nome di uno sport che l'app non ha** (08/11, DECISIONI 2026-11-08 (8)). Una colonna nullabile su
`planned_sessions`, `sport_name` (`VARCHAR(40)`), senza default. Istantanea. Si annulla con un'avvertenza: un'immagine di prima
non legge la colonna, e una seduta di «Altro» già scritta torna a dirsi «Altro» senza nome, e non si modifica da «Nuova seduta»
(il suo sport non è fra quelli del modulo); niente si perde. In sola lettura:
`SELECT count(*) FROM planned_sessions WHERE sport_name IS NOT NULL;`.

**V221: il giorno di una seduta in chat** (08/11, DECISIONI 2026-11-08 (7)). Riscrive il `CHECK` di `coach_nudges.kind` con
il motivo nuovo `TODAY_PLAN`. Istantanea. Si annulla senza danni: un'immagine di prima non scrive quel motivo. In sola lettura:
`SELECT count(*) FROM coach_nudges WHERE kind = 'TODAY_PLAN';`.

**V220: chi ha scritto una scheda** (08/11, DECISIONI 2026-11-08 (6)). Una colonna su `training_plans`, `myono_wrote`
(falsa di default), e un `UPDATE` che segna quelle già scritte da Myono: con il perché, la scheda del test di forza, quelle di
un piano in `macro_cycle_cards.myono_wrote`. Istantanea. In sola lettura: `SELECT myono_wrote, count(*) FROM training_plans
GROUP BY myono_wrote;`. Si annulla senza danni: un'immagine di prima non legge la colonna, e le schede nuove nascono false
finché si torna avanti. Niente da fare su Railway.

**V219: le note già superate, riordinate di notte** (08/11, DECISIONI 2026-11-08 (1)). *Il lavoro che la usava è tolto
l'08/12 (DECISIONI 2026-12-08 (7)): la colonna resta, non letta, ed esce con una migrazione nel rilascio dopo.* Una colonna su `users`,
`notes_tidied_at`: vuota negli account di oggi, che il lavoro delle 03:40 (`app.ai.notes-tidy-cron`) riordina una volta, al più
40 per notte; il default `now()`, messo dopo, segna gli account nuovi alla nascita. Istantanea. **Da guardare**: nel registro
della notte la riga `Notes said twice: N athlete(s) tidied, M merged note(s) written`; quando non compare più, il lavoro ha
finito e si toglie (tolto l'08/12; la colonna esce con DA-FARE §85). In sola lettura: `SELECT count(*) FILTER (WHERE notes_tidied_at IS NULL) FROM users;`. Si annulla senza danni:
un'immagine di prima non legge la colonna. Niente da fare su Railway.

**V218: le richieste della Home anche in chat** (08/11, DECISIONI 2026-11-07 (33)). Riscrive il `CHECK` di
`coach_nudges.kind` con due motivi nuovi, `WEIGH_TODAY` e `WEEK_SETUP`. Istantanea. Si annulla senza danni: un'immagine di prima
non scrive quei motivi. In sola lettura: `SELECT kind, count(*) FROM coach_nudges GROUP BY kind;`.

**V217: il benvenuto** (07/11, DECISIONI 2026-11-07 (31)). Due colonne su `users`: `welcome_done_at` (vuota: la carta di
benvenuto si vede) e `welcome_was_member` (falsa di default), e un `UPDATE` che segna «già iscritti» gli account del giorno del
rilascio, che hanno anche «L'ho già fatto». Istantanea. In sola lettura: `SELECT count(*) FILTER (WHERE welcome_done_at IS NULL),
count(*) FILTER (WHERE welcome_was_member) FROM users;`. Si annulla senza danni: un'immagine di prima non legge le colonne.

**V216: le copie delle date chiuse** (07/11, DECISIONI 2026-11-07 (26)). Un `UPDATE` su `ai_memory`: le note copiate da una data
segnata o da una seduta saltata prima del 03/10 vanno in «Non più vere» (`resolved_because = 'copy'`); niente si cancella, e
dalla pagina delle note si riaprono. In sola lettura: `SELECT count(*) FROM ai_memory WHERE resolved_because = 'copy';`.

**V215: tre cifre** (07/11, DECISIONI 2026-11-07 (12)). Aggiunge `patch` ad `app_releases` e riscrive le righe che ci sono con i
punti in mezzo: il numero prima del punto si divide in due e la cifra dopo il punto diventa l'ultima, `v18.9` → `v1.8.9`
(qualche decina di righe: istantaneo). Da qui una versione piccola sale l'ultima cifra (→ v1.8.10), `Versione: grande` quella in
mezzo (→ v1.9.0), `Versione: maggiore` la prima (→ v2.0.0). All'avvio il numero è nel log, `Release v1.8.10 running`: è da lì
che si legge dopo un rilascio. In sola lettura: `SELECT major, minor, patch, build_key, created_at FROM app_releases ORDER BY
number DESC LIMIT 3;`. **Non si torna indietro a un'immagine di prima di V215**: legge `major` e `minor` già riscritti e il
logo direbbe «v1.8» invece di «v18.9», senza altri danni.

**Dal 02/01 il percorso del test è spento** (`app.tester.gate=false` in `application.properties`, DECISIONI 2027-01-02 (5)): nessuno passa più dalle card né firma l'NDA, e quello che segue vale per gli accordi già firmati, che restano per i loro dieci anni. Si riaccende con `true` e un rilascio; non è una variabile di Railway.

**V214: il percorso del test, accettato** (07/11, DECISIONI 2026-11-07 (11)). Crea `agreements` (una riga per card accettata,
con la versione del testo, il momento, l'email dell'account e sull'NDA nome, cognome e data di nascita; **resta dopo la
cancellazione dell'account**, con `user_id` vuoto, per dieci anni dall'accettazione, poi la pulizia notturna alle 03:50) e aggiunge a `users` `tester_terms_accepted_at` e `tester_terms_version`, vuote:
istantanea. **Dopo il rilascio ogni account, anche chi ha finito l'onboarding da settimane, alla prossima pagina trova le
quattro card** (l'NDA per prima), e non entra finché non le accetta. In sola lettura: `SELECT kind, version, count(*), count(*) FILTER (WHERE
user_id IS NULL) AS di_account_cancellati FROM agreements GROUP BY 1, 2;` e `SELECT count(*) FROM users WHERE tester_terms_accepted_at IS NOT NULL;`. **Le variabili**, tutte
facoltative: `TESTER_INSTAGRAM` (l'account da taggare; «@myono_app» se non c'è, dal 12/11, e scritta vuota toglie la riga di Instagram; su Railway non c'è, quindi la produzione mostra quello), `TESTER_HASHTAG`
(«#betatester» se non c'è; scritta vuota, niente hashtag), `TESTER_CONTACT` (vuota: «Scrivici sul gruppo WhatsApp»), `TESTER_SIGNED` (vuota: «Il team di
Myono»). `TESTER_ENDS_ON` non c'è più. **Un testo che cambia** è un rilascio con la versione della sua card alzata
(`TesterAgreements.Card`) e la frase che dice cosa è cambiato: chi l'aveva accettato trova la nota in Home. Si annulla senza
danni: un'immagine di prima non legge né la tabella né le colonne, e lascia entrare tutti.

**V213: lo sforzo di un allenamento** (07/11, DECISIONI 2026-11-07 (8)). Due colonne vuote su `activities` (`effort` con il
suo `CHECK` da 1 a 10, `effort_at`) e il `CHECK` di `coach_nudges.kind` riscritto con `EFFORT`: istantaneo anche su una tabella
grande, perché le colonne nascono senza valore. Niente da fare su Railway. Si annulla senza danni: un'immagine di prima non legge
le colonne, e un messaggio `EFFORT` già scritto resta in chat come gli altri. In sola lettura, dopo: `SELECT count(*) FILTER (WHERE
effort IS NOT NULL), count(*) FROM activities WHERE start_time > now() - interval '7 days';`.

**V212: la scheda del test non è una palestra del piano** (06/11, DECISIONI 2026-11-06 (13)). Un `DELETE` su `macro_cycle_cards`
delle righe che puntano alla scheda del test di forza (`training_plans.strength_test`): le poche spuntate in «Uso le mie» fra la V211
e questo rilascio. Istantaneo, niente da fare su Railway. Si annulla senza danni: un'immagine di prima offrirebbe di nuovo la scheda
nel modulo. In sola lettura, prima: `SELECT count(*) FROM macro_cycle_cards WHERE plan_id IN (SELECT id FROM training_plans WHERE
strength_test);`. **Con lo stesso rilascio «Nuovo piano» propone prima di scrivere**: la proposta è la creazione fatta e annullata in
una transazione, a ogni apertura di `/piani/proposta` (una dozzina di query per settimana mostrata, al più 26 settimane); la
richiesta in attesa sta nella sessione.

**V211: la scheda del test di forza** (06/11, DECISIONI 2026-11-06 (12)). Aggiunge `training_plans.strength_test` (booleano,
falso per tutte le righe che ci sono: con il default è solo il catalogo, istantaneo) e un indice unico parziale sulle righe vere,
che sono zero al rilascio. Niente da fare su Railway, nessuna chiamata al modello: la scheda la scrive Java la prima volta che
un piano mette un test di forza. Da guardare: `SELECT count(*) FROM training_plans WHERE strength_test;` dice quanti atleti
hanno la scheda. Si annulla senza danni: un'immagine di prima non legge la colonna, e le schede scritte restano schede normali
nella libreria.

**V210: i messaggi che la chat preparata aveva segnato visti** (06/11, DECISIONI 2026-11-06 (7)). Un `UPDATE` su
`chat_conversations`: chi risulta visto fra le 22:00 UTC del 05/11 e le 6:50 UTC del 06/11 torna a «visto fino alle 22:00 del 05/11».
Qualche decina di righe, istantaneo. Niente da fare su Railway. Non si annulla del tutto: l'ora di prima di quelle righe non si
tiene, e un'immagine di prima lascia le righe come la V210 le ha messe - il danno è qualche «Nuovo» su messaggi già letti. In
sola lettura, prima del rilascio: `SELECT count(*) FROM chat_conversations WHERE coach_seen_at > '2026-11-05 22:00+00' AND
coach_seen_at < '2026-11-06 06:50+00';` dice quante righe tocca.

**V209: il test saltato** (06/11, DECISIONI 2026-11-06 (1)). Riscrive il `CHECK` di `coach_nudges.kind` con `TEST_MISSED`:
istantaneo. Niente da fare su Railway, nessuna chiamata al modello. Da guardare: `SELECT count(*) FROM coach_nudges WHERE kind =
'TEST_MISSED';` dice quanti test saltati il coach ha chiesto. Si annulla senza danni: un'immagine di prima torna a scrivere «Hai
fatto» per ogni test senza risultato. **Con lo stesso rilascio la Home scrive i messaggi prima di disegnarsi**, al più ogni dieci
minuti per atleta: una dozzina di query in più su quella apertura (DECISIONI 2026-11-06 (2)); e l'annuncio arriva di nuovo agli
account di `AI_CONTEXT_ACCOUNTS`, fino all'08/11.

**V208: l'annuncio del coach in chat** (05/11, DECISIONI 2026-11-05 (18)). Riscrive il `CHECK` di `coach_nudges.kind` con
`ANNOUNCEMENT`: la tabella ha qualche riga, istantaneo. Niente da fare su Railway, nessuna chiamata al modello. Da guardare:
`SELECT count(*) FROM coach_nudges WHERE kind = 'ANNOUNCEMENT';` dice quanti atleti l'hanno ricevuto. Dopo il 30/11 il motivo
non scrive più; con il primo rilascio di dicembre si toglie, con un'altra riga del `CHECK`. Si annulla senza danni: un'immagine
di prima non scrive il motivo, e le righe già scritte restano in chat.

**V207: fin dove l'atleta ha visto la chat** (05/11, DECISIONI 2026-11-05 (17)). Aggiunge
`chat_conversations.coach_seen_at` e la mette a adesso su tutte le conversazioni (una riga per atleta: istantaneo), così nessuno
trova il pallino sul fumetto per i messaggi già letti. Niente da fare su Railway, nessuna chiamata al modello. Ogni pagina fa una
lettura in più (`EXISTS` sui messaggi della conversazione, sull'indice che c'è), e aprire la chat un `UPDATE` di una riga. Si
annulla senza danni: un'immagine di prima non legge la colonna, e il pallino e «Nuovo» spariscono.

**V206: i messaggi che il coach scrive da solo** (05/11, DECISIONI 2026-11-05 (14)). Crea `coach_nudges`, vuota: il segno
che un motivo (la proposta di un dolore o dei DOMS, il risultato di un test, una notte corta, il cibo di un giorno di seduta, il
pasto non registrato) ha già scritto il suo messaggio in chat. Niente da fare su Railway, e nessuna chiamata al modello: le
frasi sono di Java. La pulisce di notte `CoachNudges.purgeOld` (alle 3:35, i segni oltre 30 giorni, a fette). Da guardare la
prima settimana: `SELECT kind, count(*) FROM coach_nudges WHERE created_at > now() - interval '1 day' GROUP BY kind;` dice quanti
messaggi al giorno per motivo. Si annulla senza danni: un'immagine di prima non legge la tabella, e il coach smette di scrivere
da solo; i messaggi già scritti restano in chat.

**V205: il piano tiene quello che l'atleta ha scritto** (05/11, DECISIONI 2026-11-05 (8)). Aggiunge
`macro_cycles.athlete_wishes`, vuota per tutti i piani: una colonna senza valore, istantanea, nessuna riga riscritta. Niente da
fare su Railway. Si annulla senza danni: un'immagine di prima non legge la colonna, e i piani tornano a non tenere i giorni del
riquadro (i giorni «no» restano, stanno in `unavailable_days`). Il riquadro chiama il modello una volta per piano creato
(corsia `plan-note`, `docs/prodotto/LIMITI.md`).

**V204: «Quando approvo io»** (05/11, DECISIONI 2026-11-05 (5)). Aggiunge `users.alike_asks`, falso per tutti: una colonna con un
valore costante, che PostgreSQL aggiunge senza riscrivere la tabella. Nessuna risposta di prima cambia. Niente da fare su Railway.
Si annulla senza danni: un'immagine di prima non legge la colonna, e «Quando approvo io» vale «Mai».

**V201: un giorno di riposo ricorda le ore** (04/11, DECISIONI 2026-11-04 (17)). Aggiunge `athlete_week_days.kept_minutes`,
vuota, con il suo `CHECK` (solo su un riposo, da 60 a 600 a mezz'ore): istantanea, nessuna riga riscritta, niente da fare su
Railway. Si annulla senza danni: un'immagine di prima non scrive la colonna, e i riposi dimenticano le ore come prima.

**V199: le note dei test dicono esattamente cosa fare** (03/11, DECISIONI 2026-11-03 (20)). Riscrive la nota delle sedute
`PLANNED` da oggi in poi e delle date `TEST` da oggi in poi che cominciano con uno dei testi vecchi dei sette test (italiano e
inglese), con il protocollo nuovo: riscaldamento, prova, dove parte e si ferma il cronometro, cosa si scrive nel risultato.
Una sostituzione ancorata all'inizio: il perché del giorno in coda resta, oltre 300 caratteri si taglia con i puntini. Le righe
passate e le note scritte dall'atleta non si toccano. Poche righe, nessuna tabella riscritta. Niente da fare su Railway. Quante
note sono già nuove, in sola lettura: `SELECT count(*) FROM planned_sessions WHERE planned_on >= current_date AND note LIKE
'Test · %Prova%';`.

**V198: gli alimenti di un pasto** (03/11, DECISIONI 2026-11-03 (18)). Crea la tabella vuota `nutrition_entry_items` (un
alimento per riga: nome, quantità, calorie e macro interi), con le chiavi verso `nutrition_entries` e `users` in `ON DELETE
CASCADE`, i suoi `CHECK` (i tetti del pasto, al più quindici posti), i due indici e il trigger di `updated_at`: istantanea,
nessuna tabella esistente riscritta. Il reset la svuota prima dei pasti, la cancellazione dell'account la porta via con la
cascata, `scripts/export-athlete.sql` la esporta. Niente da fare su Railway. I pasti registrati prima del rilascio non hanno alimenti, e il
foglio «Correggi il pasto» non mostra niente di nuovo per loro. Da guardare dopo il rilascio: la risposta della stima ha ora
un tetto di 1000 token (era 400), e il registro `ai_calls` dice quanto costa davvero un pasto; nel log, «Meal items not
written» è un elenco perso con il pasto salvato, e «Model answer on meal items withheld» un elenco tolto dal controllo. Quanti
pasti di oggi hanno gli alimenti, in sola lettura:
`SELECT count(DISTINCT entry_id) FROM nutrition_entry_items i JOIN nutrition_entries e ON e.id = i.entry_id WHERE e.logged_on = current_date;`.

**Annullare**: un'immagine di prima non legge né scrive la tabella, e il prompt di prima non chiede gli alimenti; le righe
restano finché c'è il pasto. Si toglie solo con una migrazione nuova.

**V197: quello che un test misura** (03/11, DECISIONI 2026-11-03 (16)). Aggiunge ad `athlete_results` sette colonne vuote:
`split_s` (il secondo tempo del test del nuoto, i 200 m) e chili e ripetizioni di squat, panca e stacco del test di forza, con
due `CHECK` (secondi da 1 a 36000; chili oltre 0 e fino a 500, ripetizioni da 1 a 30), e `pace_decision` (la risposta alla
proposta del passo dal test: `APPLIED`, `KEPT` o vuota, con il suo `CHECK`); e crea la tabella vuota `test_load_answers` (la
risposta ai carichi del test di forza, per test e scheda, in cascata dal risultato, dalla scheda e dall'atleta, con il trigger
di `updated_at`). Istantanea: colonne nullable senza
default, nessuna riga riscritta. Reset, account ed export come la riga del risultato; `test_load_answers` è nell'elenco del
reset e in `scripts/export-athlete.sql`. Niente da fare su Railway. Quanti test
hanno un risultato, in sola lettura:
`SELECT count(*) FROM athlete_results r JOIN athlete_events e ON e.id = r.event_id WHERE e.kind = 'TEST';`.

**Annullare**: un'immagine di prima non legge né scrive le colonne; restano vuote. Si tolgono solo con una migrazione nuova.

**V196: una seduta tolta ricorda per quale dolore** (03/11, DECISIONI 2026-11-03 (6)). Crea la tabella vuota
`planned_session_drops` (la seduta, la zona e il lato del dolore che l'ha tolta con «Toglile»), con la chiave verso
`planned_sessions` in `ON DELETE CASCADE`, i due `CHECK` degli elenchi di `pain_reports` e il trigger di `updated_at`:
istantanea, nessuna tabella esistente riscritta. Reset, account ed export come V146 (cascata dalla seduta;
`scripts/export-athlete.sql` porta la riga intera). Niente da fare su Railway. Le sedute tolte prima del rilascio **non**
hanno la riga, e un dolore che passa non le rimette: tornano da sole solo quelle tolte dopo. Da guardare dopo il rilascio:
una seduta tolta che non torna con «è passato», 1-2 o la X è in `WeekRearrangementService.restoreAfterPain`. Quante sedute
tolte aspettano un dolore che passa, in sola lettura:
`SELECT count(*) FROM planned_session_drops d JOIN planned_sessions s ON s.id = d.session_id WHERE s.status = 'SKIPPED' AND s.planned_on >= current_date;`.

**Annullare**: un'immagine di prima non legge né scrive la tabella; le sedute tolte restano tolte come prima, e le righe
restano finché la seduta c'è. Si toglie solo con una migrazione nuova.

**V195: la settimana di scarico più leggera** (03/11, DECISIONI 2026-11-03 (2)). Aggiunge `planned_sessions.lighter` e
`workout_sessions.lighter`, `BOOLEAN NOT NULL DEFAULT FALSE`: istantanee. Poi due `UPDATE` sulle sedute scritte dal 02/11 con la
nota dello scarico (italiana e inglese): prendono `lighter` e la frase nuova, senza il numero. Leggono `planned_sessions` per
intero (la nota non ha un indice), e per questo la migrazione si dà dieci minuti (`statement_timeout`); sono poche righe da
cambiare. Niente da fare su Railway. Quante sedute di scarico ci sono, e quante sedute di palestra sono partite leggere, in sola
lettura: `SELECT (SELECT count(*) FROM planned_sessions WHERE lighter), (SELECT count(*) FROM workout_sessions WHERE lighter);`.
**Annullare**: un'immagine di prima non legge le colonne; le sedute di scarico partono con i carichi di sempre e la nota dice
«carichi più leggeri» senza che lo siano. Le colonne restano, e si tolgono solo con una migrazione nuova. Dal 01/12 (DECISIONI 2026-12-01 (22)) una seduta prende `lighter` solo quando l'atleta preme «Abbassa» sotto la proposta
dello scarico: la seconda conta della query dice quante l'hanno accettata, non più quante sono partite leggere.

**V194: una seduta alleggerita ricorda per quale dolore** (03/11, DECISIONI 2026-11-03 (1)). Aggiunge a
`planned_session_eases` le colonne `pain_area` e `pain_side`, nullabili e senza default, con i loro `CHECK` (gli elenchi di
`pain_reports`, e la zona e il lato insieme): le colonne sono istantanee, i `CHECK` leggono la tabella una volta, piccola
(una riga per seduta alleggerita), sotto il `lock_timeout`. Niente da fare su Railway. Le sedute alleggerite prima del
rilascio hanno il nome vuoto, e un dolore che passa **non** le rimette: tornano da sole solo quelle di una proposta
confermata dopo. Reset, account ed export come V146 (cascata dalla seduta; `scripts/export-athlete.sql` porta la riga
intera). Da guardare dopo il rilascio: un «è passato» che non rimette le sedute di una proposta nuova è in
`WeekRearrangementService.restoreAfterPain`. Quante sedute aspettano un dolore che passa, in sola lettura:
`SELECT count(*) FROM planned_session_eases e JOIN planned_sessions s ON s.id = e.session_id WHERE e.pain_area IS NOT NULL AND s.status = 'PLANNED' AND s.planned_on >= current_date;`.

**Annullare**: un'immagine di prima non legge né scrive le due colonne (un suo alleggerimento riscrive la riga senza toccarle,
quindi un nome resta finché la riga c'è), e un dolore che passa non rimette niente, come prima.

**V193: le schede dell'atleta in un piano** (02/11, DECISIONI 2026-11-02 (40)). Crea la tabella vuota `macro_cycle_cards`
(piano, scheda, posizione, `myono_wrote`), con le chiavi esterne composte verso `macro_cycles` e `training_plans` in
`ON DELETE CASCADE`, i due indici da `user_id` e il trigger di `updated_at`: istantanea, nessuna tabella esistente riscritta. Il
reset dei dati la svuota (`AccountResetRepository`) e l'export di un atleta la porta (`scripts/export-athlete.sql`).
Niente da fare su Railway. Da guardare dopo il rilascio: `TrainingPlanService.delete` legge ora una query nativa
(`MacroCycleDayRepository.usedByAnOpenPlan`, due `EXISTS`) - una scheda che non si elimina più quando dovrebbe è lì. Quante
schede sono dentro un piano aperto, in sola lettura:
`SELECT count(*) FROM macro_cycle_cards k JOIN macro_cycles c ON c.id = k.cycle_id WHERE c.status IN ('ACTIVE', 'PAUSED');`.

**Annullare**: un'immagine di prima non legge la tabella: i piani creati con le schede restano con le loro sedute in
calendario (ognuna con la sua scheda), e riscritti da un'immagine di prima tornerebbero palestre del generatore. La tabella
resta, vuota o no, e si toglie solo con una migrazione nuova.

**V192: «Imposta il tuo piano»** (02/11, DECISIONI 2026-11-02 (31)). Aggiunge a `users` la colonna `plan_nudge_tapped_at
TIMESTAMPTZ`, nullabile e senza default: istantanea. Null vuol dire «mai toccata»: dopo il rilascio la carta grande compare
sulla home di tutti quelli che non hanno un piano aperto, anche di chi è iscritto da mesi, ed è voluto. Niente da fare su
Railway. Quanti l'hanno toccata e quanti non hanno un piano aperto, in sola lettura:
`SELECT count(*) FILTER (WHERE plan_nudge_tapped_at IS NOT NULL), count(*) FILTER (WHERE NOT EXISTS (SELECT 1 FROM
macro_cycles c WHERE c.user_id = u.id AND c.status IN ('ACTIVE', 'PAUSED'))) FROM users u;` (il secondo conta come aperti
anche i piani senza gara già scaduti che nessuna scrittura ha ancora chiuso: è una stima per difetto).

**Annullare**: un'immagine di prima non legge la colonna e non mostra la carta; i tocchi scritti restano, e tornano a valere con
l'immagine nuova.

**V191: il recupero a intervallo** (01/11, DECISIONI 2026-11-01 (3)). Aggiunge `training_plan_sets.rest_up_to_seconds` e
`workout_set_logs.planned_rest_up_to_seconds`, nullabili e senza default, con i loro `CHECK` (il primo più lungo del
recupero della serie). Le colonne sono istantanee; i due `CHECK` leggono le tabelle una volta, sotto il `lock_timeout` di
cinque secondi: se la migrazione cade lì, il deploy non parte e si rilancia. Niente da fare su Railway. Quante serie con un
intervallo, in sola lettura: `SELECT count(*) FROM training_plan_sets WHERE rest_up_to_seconds IS NOT NULL;`.

**Annullare**: un'immagine di prima non legge le colonne; una serie salvata con lei perde il «fino a» solo se le cambia il
recupero, e la seduta mostra il recupero solo.

**Il tetto delle foto è dieci al giorno dal 01/11** (`app.ai.daily-photo-cap`, era cinque): il costo per atleta delle foto
può raddoppiare. Si guarda nel registro delle chiamate, le righe `photo:`.

**V190: il livello di ogni disciplina** (31/10, DECISIONI 2026-10-31 (9)). Aggiunge a `user_disciplines` quattro colonne
nullabili e senza default, con i loro `CHECK`: `pace_100m_s`, `hyrox_full_s`, `hyrox_half_s`, `skill_level`. Istantanea,
le righe di prima restano null («non l'ha detto»). Niente da fare su Railway. Quanti l'hanno detto, in sola lettura:
`SELECT count(*) FILTER (WHERE pace_100m_s IS NOT NULL), count(*) FILTER (WHERE hyrox_full_s IS NOT NULL OR hyrox_half_s IS
NOT NULL), count(*) FILTER (WHERE skill_level IS NOT NULL) FROM user_disciplines;`.

**Annullare**: un'immagine di prima non legge le colonne, e un salvataggio delle discipline fatto con lei le svuota (cancella
e riscrive le righe senza di loro): i dati nuovi del livello si perdono, il resto no.

**V189: i piani di più discipline** (31/10, DECISIONI 2026-10-31 (8)). Aggiunge a `macro_cycles` la colonna
`discipline_mix VARCHAR(160)`, nullabile e senza default: istantanea. Null per ogni piano di una disciplina, cioè tutti quelli
di prima. Niente da fare su Railway. Quanti piani di più discipline, in sola lettura:
`SELECT count(*) FROM macro_cycles WHERE discipline_mix IS NOT NULL;`.

**Annullare**: un'immagine di prima non legge la colonna, e un piano di più discipline scritto nel frattempo resta con le sue
sedute in calendario; riscrivendolo con l'immagine di prima diventerebbe un piano della sola prima disciplina.

**V188: «Due attività uguali di fila»** (30/10, DECISIONI 2026-10-30 (13)). Aggiunge a `users` la colonna
`alike_days_apart BOOLEAN`, nullabile e senza default: istantanea. Null vuol dire «non l'ha detto», e vale «si può». Niente da
fare su Railway. Chi ha scelto «Mai», in sola lettura: `SELECT count(*) FROM users WHERE alike_days_apart;`. **Luca**, che
aveva chiesto «mai due attività consecutive», la sceglie lui in «Organizza»: la migrazione non tocca le righe degli atleti.

**V186: le tre bilirubine** (30/10, DECISIONI 2026-10-30 (8)). Tre `UPDATE` su `lab_values`, solo le righe della bilirubina
(chiave `bilirubin` o `x-bilirubin...`) che il nome dice diretta o indiretta: poche righe per atleta, in un attimo. Niente da
fare su Railway. Quante righe ha spostato, in sola lettura:

      SELECT analyte, count(*) FROM lab_values WHERE analyte LIKE 'bilirubin%' GROUP BY analyte;

**Annullare**: un'immagine di prima legge le chiavi nuove come esami che il catalogo non ha (una curva ciascuno, nel gruppo
«Altro»); niente si rompe. Rimetterle sulla totale non serve: era il difetto.

### 6.2 Uploaded files: no volume

`.FIT` files are written to `app.storage.path` (`/data/fit` in production) only for the import, and
deleted as soon as the import job ends. No volume is needed, and none should be mounted just in case:
a volume would keep nothing, because nothing is left to keep.

> **Today the `Myono` service (renamed on 2026-11-12) has no volume mounted** (scan S-005, read from Railway on 2026-09-23 and again on 2026-11-12), so
> the originals are lost at every deploy. Nothing re-reads an original after the import, and since
> 2026-09-23 an import that failed - for instance because its file was lost during a deploy - no
> longer blocks uploading the same file again. **Decided on 2026-09-23: no volume.** Each file is
> deleted as soon as its import job ends (`docs/lavoro/DA-FARE.md` §13.3), so `app.storage.path` only
> holds files for the few seconds between upload and import. A deploy in that window can still lose a
> file; the athlete sees a failed import and uploads it again.

### 6.3 Application variables

**Since 2026-10-23 production's values are in the repository, and Railway holds only what must not be**
(DA-FARE §44). Luca: *«Ma non posso tenere tutto su application properties? Tranne le variabili sensibili che invece
vanno messe nel server?»*, and the same day *«le email rimangono su railway»*. Until then the platform ceilings, the
model and the switches were Railway variables overriding the code: `docs/prodotto/LIMITI.md` said «2000 in the code,
1000 in production», and the value in force was known only by opening Railway. A change is now a commit and a deploy;
a variable restarted the service just the same, so the only thing given up is the second place.

> **Since 22/11 (branch `mobile-myono`) the names of before are not read at all**: a browser that still has only them signs
> in again once (DECISIONI 2026-11-22 (14)).
>
> **Rolling back across the release of 2026-11-12 (the cookies changed name).** The release before it reads only
> `‹nome-di-prima›-remember`. A browser that has already been given `myono-remember` is not recognised by the older code, so
> after a rollback those athletes sign in once more. Nothing is deleted and it is not treated as a stolen cookie.
> The same holds for the theme cookie (`myono_look`): the sign-in page goes back to the default palette until the
> athlete signs in.

**On Railway** (project `Myono`, service `Myono`, Variables tab; both had the app's old name until Luca renamed them on
2026-11-12; the older notes below, written before, mean the same service. The private addresses did not change:
`koraei` for the application, `timescaledb` for the database), the keys, the database and the emails:

| Variable | Value / purpose |
| --- | --- |
| `DB_URL` | `jdbc:postgresql://${{Postgres.PGHOST}}:${{Postgres.PGPORT}}/${{Postgres.PGDATABASE}}` |
| `DB_USER` | `${{Postgres.PGUSER}}` |
| `DB_PASSWORD` | `${{Postgres.PGPASSWORD}}` |
| `OPENAI_API_KEY` | OpenAI provider key |
| `SUPPORT_EMAIL` | Reachable support address, set by Luca on 2026-10-03 (scan S-243); `info@myono.it` since 2026-11-12. An email, so on Railway and not in the repository. |
| `ADMIN_ACCOUNTS` | **The admins**, comma-separated emails (22/11/2026, Luca: one role in place of `AI_UNLIMITED_ACCOUNTS` and `AI_CONTEXT_ACCOUNTS`, *«se manca quella variabile, semplicemente nessun account è admin, stop»*). Missing or empty is nobody, and the two old variables are read by nothing, even if they are still on Railway: **Luca removed them from Railway on 22/11/2026**, after the deploy that brought `AdminAccounts`. An admin is exempt from the per-athlete caps (§8) - since V245 only while `users.admin_lives_plan` is false, «Senza limiti»; with it true the admin has the caps of its saved plan, to try it (§1.1) - and sees, in a fold above every chat reply, the context the model was given and, in the menu, what the model has spent (below). Nothing in the app adds an account here, and **only an active account counts**: registration does not verify the email, so an address listed before its account exists could be taken by whoever registers it first - it becomes admin only once somebody activates it. **Put an email here only when its account is already active.** `users.role` (`ROLE_ADMIN`) grants nothing: only `AdminAccounts` decides. A change to the variable restarts the service and counts at once; a listed account activated by hand afterwards becomes admin within ten minutes, and **an admin suspended by hand loses the powers within ten minutes**, because the answer is kept per account ten minutes from the reading (`AdminAccounts`; until 22/11 twelve hours from the last use, so an admin at work never left the cache). «Utenti» does not activate a listed email (§1.1): that one is activated with SQL. **Since V246 an admin sees the menu «Admin» with «Utenti» and «App»** (§1.1), **and since 2026-12-01 «Costi»** (§8, «The spend of each day»); for anybody else every address under `/admin/` answers «Non trovato». **Set in production on 2026-11-22 with two accounts, Luca's and Davide's**, without a redeploy (the code before `AdminAccounts` does not read it). |
| `APP_PLAN_TRIAL_DAYS` | Optional, default `14`: how many days the trial of a new account lasts (of Pro since 24/11) (V245, §1.1). It starts at activation, once, and only for accounts created after V245; a change counts for the trials that start after it. At least 1, or the application does not start. |
| `MYONO_APNS_KEY_P8`, `MYONO_APNS_KEY_ID`, `MYONO_APNS_TEAM_ID` | **The notifications to iPhones** (27/11, DECISIONI 2026-11-28 (2)): the APNs key (.p8) made in the Apple developer portal - the PEM as it is or in base64 - its Key ID and the Team ID. **Secret**, so on Railway only, and never in a log. Missing, no iPhone is notified and nothing else changes; at start-up the log says «Push iOS: on/off». Optional: `MYONO_APNS_TOPIC` (default `app.myono.mobile`) and `MYONO_APNS_HOST` (default `api.push.apple.com`, the one TestFlight and the App Store use; `api.sandbox.push.apple.com` only for an app installed from Xcode). **«Push iOS refused» with `reason=BadDeviceToken` or `DeviceTokenNotForTopic` on every phone means the host or the topic is wrong**, not the phones: they are kept, and the fix is the variable. |
| `MYONO_FCM_SERVICE_ACCOUNT` | **The notifications to Android phones** (27/11): the JSON key of a Firebase service account with the role «Firebase Cloud Messaging API Admin», as it is or in base64. **Secret**. Missing, no Android phone is notified; the log says «Push Android: on/off». «Push Android refused» with `status=404` and no `code` on every phone means the project in the key is wrong; the phones are kept. «Push not registered on the phone: platform=… code=…» (08/12) is a phone that gave the page no code, with the reason: `DENIED` the permission refused in the dialog; `SETTINGS` the phone says notifications are off without asking (on Android also every page after a «Non consentire»: it does not mean the athlete went into the settings); `UNAVAILABLE` an app built without Firebase; `FAILED` no code from Google; `TIMEOUT` the phone silent for 30 s (only a warning: the answer can still come, and logs its own line), or on iPhone Apple silent for 10 s; `EMPTY` a yes without a code; `BUSY`, `ORIGIN`, `OTHER` rarer. The page tries again at the next full page load (opening the app; not between Home, Calendario and Chat), and after the second refusal the next day. The reply lost right after Home from the chat (09/12: the reply swapped into the page cleared its own notification) is expected to be fixed by the deploy, where the page sees itself hidden; the new builds of the `mobile` workflow, Android and TestFlight, make it hold also where the WebView still says it is visible. |
| `MYONO_PUSH_ENABLED` | Optional, default `true`: `false` switches every notification off at once, whatever keys are set. |
| `COACH_NUDGES_ROUND_ENABLED` | Optional, default `true` (08/12, DECISIONI 2026-12-08 (2)): il giro `CoachNudgeRound` scrive ogni dieci minuti, dalle 8 alle 22 dell'atleta, i messaggi di Java del coach per chi ha un telefono con le notifiche (delle piattaforme con le chiavi), l'account attivo e un fatto negli ultimi sette giorni, così la notifica parte all'ora del messaggio e non all'apertura dell'app. Due query per giro per tutti, poi per ogni atleta le letture della Home (qualche decina di query); al modello va solo, come alla Home, la finestra di un infortunio per la sua carta del dolore (`InjuryCadenceReader`, con il suo tetto). Oltre 5.000 atleti il registro dice `The coach's round is full`. **Da guardare**: nel registro `Coach messages written with the app closed: N` quando ne scrive, e `The coach's messages for one athlete failed` (il giro dopo riprova). `false` (al prossimo riavvio) li lascia all'apertura della Home e della chat, come prima. |
| `RAILWAY_*` | Injected by Railway. None is set by hand since 2026-11-12: the draining time is a setting of the service (§6.4). |

`SPRING_PROFILES_ACTIVE=prod` is not a Railway variable: the image sets it (`Dockerfile`), and with it Spring reads
`application-prod.properties`.

**In `application-prod.properties`**, what production does differently from `application.properties`:

| Property | Production | Elsewhere | Purpose |
| --- | --- | --- | --- |
| `app.ai.daily-platform-call-cap` | `1000` | `2000` | The whole deployment's AI calls in 24 hours. `1000` since 2026-09-23 for the beta (S-007 below), **confirmed by Luca on 2026-10-23**; a Railway variable, `AI_DAILY_PLATFORM_CALL_CAP`, until that day. At about 15 ledger rows per active athlete a day it runs out near **65 active athletes** (130 at `2000`), and past that chat, photos and plans are refused for everybody until enough of the day's calls are more than twenty-four hours old: the window rolls, it has no midnight (scan S-129). Raise it with the user base, together with the token ceiling (scan S-007); `0` switches it off. |
| `app.ai.daily-platform-token-cap` | `10000000` | `0` (off) | The whole deployment's ceiling for a day **counted in tokens**: a fuse at ten million since 2026-09-24 (scan S-006), **kept there by Luca on 2026-10-23**, to be raised when the active athletes approach forty. See *A call is not a call* below. |
| `app.health.enabled` | `true` | `false` | The single switch for the native health pilot: the Connections card, `/api/health/**` and its filter all read it, and with it off every one of them answers 404. **On in production since 2026-10-19** (Luca, *«attiva health»*), for the first TestFlight testers and before the signed-device matrix: DECISIONI 2026-10-19 (11). **Except the erasure** (27/09/2026, taglio 9): «Elimina i dati importati» on `/connections` and its route work with the pilot off too, so an athlete who synced before it was closed can still withdraw the consent and erase what the phone sent. |
| `app.health.most-at-once` (`APP_HEALTH_MOST_AT_ONCE`) | non impostata | `6` | Phone syncs in flight across the whole server (10/12/2026, DECISIONI 2026-12-10 (6)): beyond it `/api/health/**` answers 503 with `Retry-After: 5`, after the athlete's bucket in memory and before the database limit, and the phone asks again after the wait. Six of the ten database connections (`spring.datasource.hikari.maximum-pool-size`): **raise the two together**, or the pages lose the connections the syncs take. Many `503` on `/api/health` in the logs mean a crowd, not a failure. At least `1`: zero makes every sync busy. |
| `app.public-base-url` | `https://www.myono.it` | empty | The public origins, no trailing path, separated by commas: one since 22/11 (on the branch `mobile-myono`; two from 12/11, with the domain of before the change of name that the old build opened, which left with it: DECISIONI 2026-11-22 (14)). The old domain is still a custom domain of the service on Railway until Luca removes it, with the DNS, at the end of the cleanup. The application cannot infer it behind Railway's proxy, and two things read it: `ForwardedHeaderHygieneFilter` believes an `X-Forwarded-Host` only when it names one of these hosts (§12, scan S-111), and `StaleVisit` recognises a form sent from one of these origins. Empty means neither is believed, which is safe and leaves redirects on the `Host` header alone. |
| `app.storage.path` | `/data/fit` | `./data/fit` | Where a `.FIT` waits for its import (§6.2): the folder the image creates and gives to the user the application runs as. |

`TheProductionFileHoldsNothingSecretTest` refuses in that file a key, a password, an email or a value read from a
variable, and a property that `application.properties` does not have (a misspelt key would change nothing, silently);
`TheLimitsPageIsCurrentTest` reads the file through Spring Boot with the `prod` profile and holds `LIMITI.md` to it.

**In `application.properties`, the same everywhere** (Railway variables until 2026-10-23, with these same values):

- **The model**, `spring.ai.openai.chat.options.model=gpt-6-luna` (`APP_AI_CHAT_MODEL` until 2026-10-23): one for the
  chat, the photos, the cards and the second check, `gpt-6-luna` since 2026-10-05 (DECISIONI 2026-10-05 (18)). The code
  writes the parameters for the model it finds (`ModelParameters`): `gpt-4.1-mini` and `gpt-4o-mini` get the request
  they always had, so **going back is that line and a deploy**, if the log shows the model refusing calls (a 400 that
  names `temperature`, `max_completion_tokens` or `reasoning_effort`, and every AI feature failing for everybody).
  Changing it changes the bill per call (§8) - redo the arithmetic first. **A model without a row in
  `AiSpendMeter.PRICES` does not start** (since 22/11: `IllegalStateException` naming the model at boot, from
  `MonthlySpend`): the monthly caps are in dollars, and its calls would count as free. A dated version
  (`gpt-6-luna-2026-10-05`) takes its name's price; another name that only starts like one (`gpt-6-luna-pro`) does not.
  So a new model is its price in that table first, then this line. Reasoning is not this line: it is
  `APP_AI_REASONING`, below.
- **The night's schedule**, `app.ai.insight-cron=0 0 3 * * *`: when the nightly habits run, in `Europe/Rome` (the
  annotation's zone, not the server's). Spring cron, six fields.
- **The slow-request threshold**, `app.slow-request-ms=2000`: a request slower than this is logged as slow, with its
  path and duration. Lowering it to see production's real times (DECISIONI 2026-10-02) is a commit.

**A variable named after a property still wins over both files.** Spring reads `APP_STORAGE_PATH` as
`app.storage.path` - upper case, dots and dashes as underscores - and the environment comes before every file (checked
on 2026-10-23 on Spring Boot 4.1.1). That is why the eight moved variables were deleted from Railway, by Luca on the
evening of 2026-10-23 after the deploy: four of them (`APP_STORAGE_PATH`, `APP_PUBLIC_BASE_URL`, `APP_SLOW_REQUEST_MS`,
`APP_AI_INSIGHT_CRON`) would otherwise have gone on deciding in place of the files. **No variable named after a property
goes on Railway**: it would be the second place again, and one nothing in the repository mentions.

Read by the application and **almost never set**: each has a default that is the right value in
production, and the switches are there for an emergency. They are here because a variable only the code knows about is
found in the wrong place on the day it is needed (scan S-036); `EveryVariableIsDocumentedTest` keeps this table,
`.env.example` and `application.properties` in step.

| Variable | Default and purpose |
| --- | --- |
| `PRIVACY_EMAIL` | Optional, `info@myono.it` by default (the old mailbox until 2026-11-12; 27/09/2026, taglio 9). It is not set on Railway, so production names the default. The one address where the privacy notice's rights are exercised: the notice and the terms name it (they used to write it by hand, four times), and since the redesign of the same day the row «Chiedi una copia dei dati» on `/privacy` opens an email to it, with the subject already written. Change it only together with whoever answers those requests (§1.1): a copy asked there is prepared by a person. |
| `AI_DAILY_BOX_ADVICE_CAP` | `16`: the dashboard-advice cap (the home's cards, and since 26/09 the food card on `/diet`). |
| `AI_DAILY_PHOTO_CAP` | `10` (5 until 01/11): photographs per athlete per window, their own lane beside the twenty-five questions. The per-plan `AI_PAID_…`/`AI_FREE_…` values fall back to it (§8). |
| `AI_DAILY_ATHLETE_TOKEN_CAP` | `500000` by default (23/10, S-251): **tokens per athlete per window, every lane together**, on top of the counters. A typical day is about 230,000 and a chat question with tools 43,000-65,000, so it bites only on heavy use; it is what keeps one athlete from tripping the platform's token ceiling for everybody. `0` switches it off. Unlimited accounts are exempt. Refusals show in `ai.refusals` as `athlete_token_cap`. Nothing to set on Railway: the default is the decided value. |
| `AI_SECOND_CHECK_ENABLED` | `true` by default (25/09/2026, DA-FARE §13.10): after the rules, the model reads every answer written as advice and says whether it holds a diet, a medicine or a diagnosis. An answer it cannot give a verdict on is **withheld**, so a provider that is slow or failing for hours withholds answers too: `false` leaves the rules alone for that emergency. Not a way to save money: a check costs a tenth of an answer or less (the rules and the answer in, one word out). See *The second check* below. |
| `AI_MAX_TOOL_ROUNDS` | How many rounds of tool calls one chat turn may ask for, `5` by default. Lower it only with a reason: the coach answers with what it has when it runs out. **Above 5 the application does not start** (since 22/11, `BoundedToolRounds.MOST_ROUNDS`): a chat turn in flight is reserved at seven completions, five rounds plus two, and more rounds would spend more than the caps reserve. |
| `APP_AI_REASONING` | Since 2026-10-16 (DA-FARE §34, DECISIONI 2026-10-16 (2)). The reasoning of every model call that asks for at least 400 tokens - the chat with its tools, the cards, the photos, the meal estimate, the gym cards - through the Responses API (`ResponsesChatModel`): `minimal`, `low`, `medium` (**the default**) or `high`. The short calls (the second check, the reading of a goal) stay on Chat Completions without reasoning. **`none` turns it off**: every call goes back to Chat Completions as until 2026-10-15, with no deploy - the switch to use if the chat gets slow or the bill grows. A call the Responses API refuses (a 400) is redone on Chat Completions and the log says `Responses API refused a call`: one now and then is a curiosity, many in a row mean a field to fix in `ResponsesChatModel`, and `none` meanwhile. Each reasoning call may take up to 120 seconds (`AiConfig.REASONING_READ_TIMEOUT`) and holds one of the twenty call permits for that long. The reasoning is billed as output: watch `ai_calls` the first days (§8). |
| `APP_AI_REASONING_CHAT` | Since 2026-11-20 ("ci mette davvero troppo tempo a rispondere in chat"). The reasoning level of the chat's answers alone: `minimal`, `low` (**the default**), `medium` or `high`; a value the Responses API does not know leaves the level of `APP_AI_REASONING`. Lower than the others because a question typed to the coach does not wait for the thinking of a week plan; the cards and photos keep `APP_AI_REASONING`; the gym cards have `APP_AI_REASONING_CARDS` since 2026-12-04. The way to go back is `APP_AI_REASONING_CHAT=medium`, with no deploy. Watch the chat's answer time on Railway and `ai_calls` for the first days: if the answers get thinner, raise it. |
| `APP_VOICE_CHAT_AUDIENCE` | Since 2026-11-25, **a trial** (DECISIONI 2026-11-25). Who sees the voice chat in the coach's chat (`VoiceChat`): `off` nobody, `admins` (**the default**) only the accounts of `ADMIN_ACCOUNTS`, `plans` everybody, with the plan deciding (Pro and the trial; Free reads the plan's sentence). Any other value is `off`. It starts on `admins` because it has not been tried on a real iPhone yet and the privacy notice does not mention it: **before `plans`**, the notice gets its paragraph and a new `POLICY_VERSION` (§11), and a mobile build carries the new microphone sentences (`mobile/scripts/prepare.mjs`). The way to switch it off without a revert is `APP_VOICE_CHAT_AUDIENCE=off`, with no deploy: the button disappears and a spoken turn from a page left open is refused before anything is written. No audio reaches the server and there is no audio provider: recognition and speech are the phone's. Each spoken exchange is one `chat` row of `ai_calls`, in the same allowance as a typed question, so there is nothing new to watch on the bill. A phone that talks to itself is stopped by the pace of four spoken turns a minute per athlete (`LIMITI.md`): the refusal is a sentence in the thread, the phone reads it and closes the voice chat, and **it leaves no line in the log** - deliberately not done in the trial, so the place to look is `ai_calls`, for an athlete with `chat` rows a few seconds apart. |
| `APP_AI_REASONING_VOICE` | Since 2026-11-25, with the voice chat. The reasoning level of the answers the phone reads aloud: `minimal`, `low` (**the default**, the chat's), `medium` or `high`. Its own switch because somebody waits for a spoken answer in silence: lower it if the wait is too long, raise it if the answers get thin. The spoken answer's cap stays above 400 tokens on purpose, so that this variable - not a number - decides whether it reasons. |
| `APP_AI_REASONING_CARDS` | Since 2026-12-04 ("imposta il modello che legge e crea le schede su ragionamento alto"). The reasoning level of the reading of a photographed card (`ScheduleVisionService`): `minimal`, `low`, `medium` or `high` (**the default**). Until 2026-12-05 it was also the designer's: see the next row. |
| `APP_AI_REASONING_CARDS_DESIGN` | Since 2026-12-05. The reasoning level of the gym-card designer (`GymDesigner`: the card, the replacements, the addition of an asked exercise, and since 2026-12-23 the skeleton of two or more cards, which chooses their exercises): `medium` (**the default**), or `minimal`, `low`, `high`, with its own higher output cap (`GymDesigner.MAX_REPLY_TOKENS`, 8,000 since 2026-12-05). At `medium` a proposal takes 45-85 seconds (the log, before 2026-12-04). At `high` seven proposals stopped at the output cap (`Responses API answer cut short: max_output_tokens` in the log, after 78-95 seconds) and the athlete read "Myono non è riuscito a scrivere una scheda utilizzabile": do not set `high` without raising `GymDesigner.MAX_REPLY_TOKENS` and the model's 120-second read timeout together. Watch that warning on Railway. |
| `APP_AI_CARDS_SINGLE_IN_PARTS` | Since 2026-12-05 (DECISIONI 2026-12-05 (15)). `true` (**the default**): a proposal of **one** gym card is a skeleton and two halves written in parallel (`GymDesigner.inParts`), three calls instead of one. **`false` is the way back** to the single call of release v1.25.51 (commit `09763dc`: one call, reasoning `medium`, `GymDesigner.MAX_REPLY_TOKENS` 8,000), with no deploy. Each call writes a line `Gym call <step> for user <id>: <ms> ms, <n> tokens in (<n> cached), <n> out (<n> reasoning)`: compare the total of `skeleton` and the slower `half` with a `card` line of before (about 63 seconds on 2026-12-05). Set `false` if the halves do not shorten the wait, or if a `A gym proposal failed` or a card out of shape appears after the switch. Two or more cards are unaffected (they are written in parallel since 2026-12-05 (13)). |
| `APP_AI_REASONING_CARDS_SKELETON` | Since 2026-12-06 (DECISIONI 2026-12-06 (1)). The reasoning level of the skeleton that plans **one** gym card before it is written (`GymDesigner.inParts`): `low` (**the default**), or `minimal`, `medium`, `high`. The halves, the parts and the repairs stay on `APP_AI_REASONING_CARDS_DESIGN`. At `medium` the skeleton of one card took 25.7 of the 39 seconds of a proposal (06/12). **The way back**: if the cards come out worse, or the `asking to replace` / `asking to add` lines per proposal grow, set `medium`; no release needed. The log line says the level: `Gym call skeleton (low)`. **Since 2026-12-23 the skeleton of two or more cards is on `APP_AI_REASONING_CARDS_DESIGN`** (DECISIONI 2026-12-23 (6)): it chooses the exercises of the week, so expect `Gym call skeleton (medium)` and some seconds more on those proposals; if the wait gets too long, that is the line to compare. |
| `APP_AI_PLAN_REVIEW` | Since 2026-12-28 ("faglielo leggere al modello"). The coach reads every new plan - weeks and gym cards - before the athlete sees the proposal, and corrects it (`PlanReviewer`): `true` (**the default**), or `false` to go back to the plan as the server writes it. One call per proposal, about 0.3-0.4 US cents. |
| `APP_AI_REASONING_PLAN_REVIEW` | Since 2026-12-28. The reasoning level of that call: `medium` (**the default**), or `minimal`, `low`, `high`. Lower is faster on the waiting screen and looks at the plan less. |
| `PLAN_GENERATOR_ENABLED` | `true` by default. Set to `false` to switch the goal-first plan generator off. |
| `MOBILE_DOWNLOAD_URL` | Optional. Where the "available in the app" panel sends somebody who opened a phone-only section in a browser. Empty shows no link, which is the honest answer while there is no listing. |
| `APP_FLYWAY_REPAIR_ON_BOOT` | `false` by default, and it should stay unset. **Emergency only**: `true` runs `flyway repair` before migrating, which removes a failed entry from the history - the one case it is for - but also silently accepts an edited or renamed migration that was already applied. Set it for the one deploy that needs it, then remove it. Scan S-029. |
| `UPLOAD_TMP_DIR` | Where Tomcat spools an uploaded file before the controller sees it. The image sets `/dev/shm/myono-uploads` (memory); empty means the system temp directory, i.e. the disk. See *Uploads never touch the disk* below. |
| `APP_RATELIMIT_REGISTRATIONS_PER_HOUR` | `50`: sign-ups per hour across the whole platform, counted in the database before the password is hashed. Past it the form says to try again in an hour, and the security log says `Registration refused: the platform's hourly ceiling`. Raise it for the hour of a wave of invitations (scan round 3, GDPR-2). **It can also be filled from outside**: at three an hour per network, seventeen networks fill fifty, and every real sign-up then reads «try again in an hour» for as long as that lasts (scan round 4). If the security log shows the ceiling hour after hour with no invitations out, it is an attack: raising the ceiling only raises what the attacker must fill - block the networks, and look at the `PENDING` rows it left (`created_at` in that window). |
| `SIGNUP_DAILY_LIMIT` | `10`: accounts a day that open by themselves at sign-up (31/12); the others wait for «Attiva». `0`: every account waits, as before 31/12 - the switch to use if the day fills with strangers. |
| `PORT` | Injected by Railway; `8080` locally (§6.4). |
| `APP_ORIGIN_AUTH_SECRET` | **Required in production since 23/11**: with the `prod` profile - which the image sets, so also a `docker run` of the image on a laptop - the application does not start without it, and every request that does not carry it gets 403, without a page, except the GET of the three health pages (`SecurityConfig.originGate`; there is no `APP_ORIGIN_AUTH_REQUIRED` any more, as in Fedelix). Empty only locally. The secret that Cloudflare's Transform Rule «Myono production X-Origin-Auth» adds as `X-Origin-Auth` on `www.myono.it`: copy it from Cloudflare (Rules → Transform Rules → that rule → the header's value), never from a chat. With it, a request that carries it takes the athlete's address from `CF-Connecting-IP`; locally, without the profile, the others are read as before. At least 32 characters among letters, digits, `-` and `_`, or the application does not start; two values separated by a comma while it changes. Step 4 of §10ter. |
| `APP_REQUEST_BUDGET_REFUSE` | `true`. Since 22/11 the requests of one athlete past their limits get a 429 (`AthleteRequestBudget`, `docs/prodotto/LIMITI.md` §3); `false` only measures, as from 15/11 to 22/11. The switch for a limit that stops real use: off here at once, then the number is fixed in the code. |
| `APP_TURNSTILE_SECRET` | Empty (the check is off). The secret key of Cloudflare's Turnstile widget «Myono prod»: copy it from Cloudflare (Turnstile → Myono prod → Settings → Secret key), never from a chat. With it, the registration shows the security check and refuses a form whose token Cloudflare does not confirm, before the network's and the platform's hourly counts; the public key is `app.turnstile.site-key` in `application-prod.properties`. Without it, everything as before. §10ter. |

Replace `Postgres` with the actual Railway database service name. Keep references rather than copying
rotatable credentials where the platform supports references.

Railway does not read the repository `.env`; set the variables above in the service Variables tab.

#### Uploads never touch the disk, and the tmpfs has a size

Every multipart upload — a meal, a body, a referto — used to be written by Tomcat to
`java.io.tmpdir` before any code of ours ran, because Boot's in-memory threshold defaults to zero
bytes. The rule of the house and the privacy notice both say photographs are read and thrown away,
and that was true of the database and false of the filesystem (security audit of September 2026,
M-6). The image now points `spring.servlet.multipart.location` at `/dev/shm/myono-uploads` through
`UPLOAD_TMP_DIR`, and `UploadHygieneConfig` creates the directory at start-up — a tmpfs is empty at
every start, so a `mkdir` in the Dockerfile would do nothing. It also switches off ImageIO's disk
cache, which copied the original photograph — EXIF and GPS included — into a temporary file before
the re-encoding that strips them.

**Watch the size.** A container's `/dev/shm` is 64 MB by default, and **on Railway it has 61 MB
free** (start-up line of 2026-10-02, read in the scan of 2026-10-03). The largest request this
application accepts is **48 MB** (`spring.servlet.multipart.max-request-size`, since 2026-10-03; it
was 64, and a single request between 61 and 64 MB did not fit - scan S-241). The photographs the
application counts stop at 40 MiB per request (four at 10 MiB, `PhotoLimits`), just under it. Two
large uploads at the same moment can still fill the spool: a full tmpfs fails the upload rather than
falling back to disk, which is the correct direction, and the athlete gets a **413** page that says
«Foto troppo grandi - riprova con meno foto» (`GlobalMvcExceptionHandler.handleUpload`), not a 500
(the meal and the chat send with htmx, which swaps nothing on a 413: the form stays as it was, and
the chat puts the question back).
The log says it with a WARN, `Upload could not be received (IOException): the multipart spool may be
full`: one now and then is two athletes in the same second; many in a row mean the spool is too
small for the traffic. **But the same WARN beside a 408 and a `Slow request POST …` of two or three minutes is
not the spool**: it is a phone whose upload stopped on its network (2026-10-05, three in a row from one Android
on mobile data, with 61 MB free - DECISIONI 2026-10-05 (21)). Since that day photographs leave the phone at
2048 px (0.5-2 MB), and the meal and the chat close an upload that stops for 30 seconds and say so. If the platform lets you size the shared memory, give it a few hundred MB;
if it does not, lower `max-request-size` (environment variable
`SPRING_SERVLET_MULTIPART_MAXREQUESTSIZE`, e.g. `40MB`) - never above the free space the start-up
line reports.

**The start-up log says which case you are in** (scan S-117), so the check no longer needs a shell
on the running container. `Multipart uploads spool to /dev/shm/myono-uploads (tmpfs, … MB free)` is
the healthy line. An **ERROR** saying the spool *is not memory* means every photograph is written to
the container's disk before it is read - the platform's `/dev/shm` is not a tmpfs, or
`UPLOAD_TMP_DIR` points elsewhere; a **WARN** says the tmpfs has less room than **one** of the
largest requests (it said two until 2026-10-03, and in production it read «two uploads of the
largest size (64 MB) fill it» when not even one fitted - scan S-241), or that `UPLOAD_TMP_DIR` is
empty. The application starts in every case, on purpose: a start refused over the spool would hold
back every deploy, fixes included. Read on 2026-10-02: `tmpfs`, 61 MB free - memory, as intended;
with 48 MB the line is the healthy one.

**Screenshots of a workout arrive one per request (since 2026-10-14).** From the «+» of a workout, several
photos no longer travel in one request: each is a request of its own (well under 1 MB), and `PhotoBatches`
holds them **in the heap**, already shrunk, until the last one arrives - one batch per athlete, five minutes
at most, **96 MB for all batches together**. Nothing to configure. If uploads from the «+» fail with «Non sono
arrivate tutte le foto», batches are being evicted: many athletes uploading at the same moment, or a photo
that took longer than five minutes. Ten screenshots stalling at 28% in one request is what this replaced
(`docs/DECISIONI.md` 2026-10-14 (4)).

#### Turning the plan generator off without a deploy

`PLAN_GENERATOR_ENABLED=false` is the way back to the application as it was before the goal-first
generator. With it off, `MacroCycleService` does not read its tables at all: no "week 4 of 12" label
appears on the week strip, and every surface behaves exactly as it did before. A restart is enough —
no rebuild, no migration, no redeploy of an older image. **Since 2026-10-09 (L7, D4)** a plan created with the
generator off has no way to fill its weeks: «Proponi la settimana», which used to do it, is gone with the proposed
week, and nothing replaces it - the athlete writes sessions one at a time with «Nuova seduta».

**It hides, it does not delete.** Rows in `macro_cycles` stay where they are and come back when the
flag is turned on again. Nothing else reads that table, so an athlete's planned sessions, proposals
and marked dates are untouched either way.

`TheWayBackTest` is what keeps this true: a switch that is never exercised is a switch that is found
broken at the moment it is needed. With the flag off, `/programma` says the generator is off, the
agenda's "Manage your plans" row (a row since 26/09; shown, like the link before it, from two plans
up) leads to that page, and
nothing else on any page changes.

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

### 6.3bis Before launch: what only the operator can do

The production scan found these, and none of them is code; this session reads Railway and never
changes it. Each is a setting or a deletion, done once:

| Scan | What to do | Why |
| --- | --- | --- |
| S-004 | ~~Healthcheck `/healthz`, timeout 300, `RAILWAY_DEPLOYMENT_DRAINING_SECONDS=45` (§6.4)~~ **done 2026-09-23** on the `Myono` service, in force from the next deploy | a deploy that cannot start stays off, the old one keeps serving |
| S-002 | «Wait for CI» on: done 2026-09-23 (`checkSuites: true` on `Myono`, read from Railway), **turned off again on 2026-09-24** because the GitHub Actions minutes ran out and the jobs do not start; turned back on 2026-09-30 with the minutes still exhausted, which blocked every deploy, and **turned off again the same day**. Turn it back on only once the minutes or the spending limit are restored and a CI run on `main` is green (§6.4) | a red build is not deployed |
| S-003 | Remove the public TCP proxy of the database; `DB_URL` already uses the private host (checked 2026-09-23). **Postponed by decision on 2026-09-23**, see `docs/lavoro/DA-FARE.md` §13.9 | the health data is reachable only through the application |
| S-006 | ~~Set the token ceiling~~ **done 2026-09-24: `10000000`**, kept there by Luca on 2026-10-23 and written in `application-prod.properties` since that day (`app.ai.daily-platform-token-cap`); move it from a week of the ledger (§8). Scan round 2: with it off, the worst case at the 1000-row ceiling is $65–140 a day, not the ~$30 a month written in the row below; the provider's spending limit stops the money, and with it the coach for every athlete | a ceiling on what is said to the model, not only how often |
| S-007 | ~~Set `AI_DAILY_PLATFORM_CALL_CAP` for the launch user base~~ **done 2026-09-23: `1000`** on the `Myono` service, confirmed by Luca on 2026-10-23 and since that day `app.ai.daily-platform-call-cap` in `application-prod.properties`, for a beta of at most ten athletes (ten at every ceiling is about 800 a day). The "~$30 a month if a runaway bug spent it every day" written here counted $0.001 a row; a row can cost up to ~$0.14, see S-006. Raise it with the user count - about 15 rows a day per active athlete; the 80% alert is still not there | the coach does not switch off for everybody at 130 athletes |
| §44 | ~~Delete from the `Myono` service, after the deploy of 2026-10-23~~ **done by Luca on 2026-10-23**, read back from Railway the same evening: `AI_DAILY_PLATFORM_CALL_CAP`, `AI_DAILY_PLATFORM_TOKEN_CAP`, `APP_AI_CHAT_MODEL`, `APP_AI_INSIGHT_CRON`, `APP_PUBLIC_BASE_URL`, `APP_SLOW_REQUEST_MS`, `APP_STORAGE_PATH`, `HEALTH_SYNC_ENABLED`. Their values are in the repository since that deploy (§6.3); the connector of these sessions lists variables and cannot delete one, so it was a click each in the Variables tab. What stays: the keys, the database, the three emails and the `RAILWAY_*` | one place for each value: the four `APP_*` still override the files by name while they are there |
| S-008 | Grow the database volume beyond 500 MB, and an alert on disk use: a **monitor on the disk usage** of the database volume in Railway's Observability dashboard. **Since 2026-11-15 the application no longer refuses anything on an almost full disk** (Luca: the block at 425 MB removed, *«ogni tanto monitoro io»*): the monitor and the operator's look are the only warning | a full disk stops every write, sign-in included, until the volume is enlarged |
| — | **The address of before, the old mailbox (12/11):** Luca's decision the same evening - *«Deve sparire da front end, poi sparirà anche da Aruba»*. The first half is done: no page, sentence or default names it since notice 1.28 (`ProductNameTest` keeps it so). The second half is no longer followed here (13/11, Luca: *«dimentica»*): whether and when the mailbox closes on Aruba is not an open step. It replaces the note written here a few hours earlier («keep it alive, or forward it») | once it is closed, a message to the old address normally comes back to the sender as undeliverable: who still holds a copy of the notice up to 1.27 finds the new address in the privacy notice and the terms, linked from `/privacy` and from the footer, whose «write to us» links already use it |
| — | ~~**`SUPPORT_EMAIL` on Railway (12/11):** if it still holds an address on the old domain, change it to the new one~~ **done 2026-11-12**: set to `info@myono.it` on the `Myono` service, on Luca's word (*«Cambia tu»*), without reading the value it had. It is the address in the footer and on the sign-in page of a suspended account | the footer keeps showing the old name after the notice and the terms have changed |
| — | **App Store Connect and Google Play (12/11):** the support and privacy contacts of the listing, when the app is published under the new name (`docs/lavoro/REBRANDING.md` §4) | the store page names an address the app no longer names |
| S-009 | ~~Remove the load-test runner service~~ (done 23/09). **Closed by the owner on 2026-09-24**: the load-test account and the `AI_UNLIMITED_ACCOUNTS` list stay as they are, by decision | nothing in production that was built to hit production |
| S-117 | ~~After the next deploy, read the `Multipart uploads spool to …` line of the start-up log once~~ **read 2026-10-02**: `/dev/shm/myono-uploads (tmpfs)`, **61 MB free** - memory, and smaller than the 64 MB request limit of then; the limit is 48 MB since 2026-10-03 (S-241). Read the line again only if the platform or `max-request-size` changes: an ERROR or a WARN there means Railway's `/dev/shm` is not a tmpfs, or too small (§6.3, *Uploads never touch the disk*) | photographs are read in memory and never touch the container's disk |
| S-094 | Turn on **Dependabot alerts** in the GitHub repository (Settings → Code security) | Dependabot proposes new versions; between one pull request and the next (where Dependency-Check and Trivy read them since 2026-11-13), only the alerts say that a version already in production has an advisory |
| S-030 | Create a release keystore and load it into the **GitHub repository secrets** (names only: `MYONO_KEYSTORE_BASE64`, `MYONO_KEYSTORE_PASSWORD`, `MYONO_KEY_ALIAS`, `MYONO_KEY_PASSWORD` (the names since the new app, 22/11)), keep a copy wherever the other secrets live, then run the `mobile` workflow by hand **from `main`**. The pilot link becomes `…/releases/download/android-pilot/myono-pilot.apk`; tell the pilot athletes to **uninstall the debug pilot first** (different signature, Android refuses to install over it). Until the secrets exist the publishing job stops and no pilot is published (§9bis) | the athletes' phones stop running a debuggable build whose session can be read over ADB |
| — | **TestFlight (19/10):** on developer.apple.com and App Store Connect, the App ID `app.myono.mobile` (since 22/11; `app.‹nome-di-prima›.mobile` is build 55) with HealthKit and, since 22/11, Associated Domains for the passwords only (`webcredentials`, DECISIONI 2026-11-22 (13); the links that used it left on 19/10), an Apple Distribution certificate, an App Store profile made after both capabilities, the app record and an App Store Connect key with the **App Manager** role; then the repository **variable** `MYONO_IOS_TEAM_ID` and the **secrets** (names only) `MYONO_IOS_CERT_P12_BASE64`, `MYONO_IOS_CERT_PASSWORD`, `MYONO_IOS_PROFILE_BASE64`, `MYONO_ASC_KEY_ID`, `MYONO_ASC_ISSUER_ID`, `MYONO_ASC_KEY_P8_BASE64` (all set on 22/11; the `‹NOME_DI_PRIMA›_*` ones are deleted), and run the `mobile` workflow from `main` with **testflight** ticked. Step by step in `docs/prodotto/APP-MOBILE.md`, «TestFlight». The certificate and the profile expire after a year | the iPhone app reaches testers signed, with Apple Health, without anybody owning a recent Mac |
| — | **Le notifiche del coach (27/11, DECISIONI 2026-11-28 (2)), in quest'ordine.** **iPhone**: su developer.apple.com la capacità **Push Notifications** sull'App ID `app.myono.mobile`; una chiave **APNs** (Keys → «Apple Push Notifications service»), il file .p8 si scarica una volta sola; **un profilo App Store nuovo** dopo la capacità, caricato nel secret `MYONO_IOS_PROFILE_BASE64`; la **variable** del repository `MYONO_IOS_PUSH=true` (senza, la firma non chiede le notifiche, e con il profilo vecchio la build si fermerebbe); su Railway `MYONO_APNS_KEY_P8`, `MYONO_APNS_KEY_ID`, `MYONO_APNS_TEAM_ID` (§6.3). **Android**: un progetto Firebase con l'app Android `app.myono.mobile`, nessuna Analytics; dal file `google-services.json` le quattro **variables** del repository `MYONO_FCM_APP_ID` (mobilesdk_app_id), `MYONO_FCM_SENDER_ID` (project_number), `MYONO_FCM_PROJECT_ID`, `MYONO_FCM_API_KEY` (current_key: pubblici, stanno nell'app; tutti e quattro o nessuno, o la build si ferma); un **service account** con il ruolo «Firebase Cloud Messaging API Admin», la chiave JSON su Railway in `MYONO_FCM_SERVICE_ACCOUNT`. Poi il workflow `mobile` da `main`, e dopo il deploy il registro dice «Push iOS: on» e «Push Android: on». Senza tutto questo l'app e il server funzionano come prima, senza notifiche | il coach scrive e il telefono lo dice, senza aprire l'app |

### 6.4 Port and health check

Railway injects `PORT`; the application reads it through `server.port=${PORT:8080}`.

For Railway's health check use:

```text
/actuator/health/readiness
```

**Since 2026-11-12**, the same as Fedelix (Luca: *«Toglierei healthz e userei /actuator/health con la config che ti
ho detto e con un rate limit»*, then *«devi usare quelle e allineare il comportamento anche su Railway»*; DECISIONI
2026-11-12 (3)). Actuator exposes its health pages and nothing else, on the application's own port and without
signing in. There are three, the three Fedelix opens: `/actuator/health` answers
`{"groups":["liveness","readiness"],"status":"UP"}`, and `/actuator/health/liveness` and
`/actuator/health/readiness` answer `{"status":"UP"}`. No components, no details, no index at `/actuator`, and no
database query (`management.health.db.enabled=false`). A network may ask thirty times a minute across the three;
past that it gets `429` with `Retry-After` (`HealthPageThrottle`). There is no separate management port any more
(it was 9091, never published), and `/healthz`, our own page until that day, is gone.

**What it no longer says.** `/healthz` asked the database a `SELECT 1` and answered `503` when it did not reply;
this page does not. A deploy is still safe: Flyway runs before the application listens, so an application that
answers at all has reached its database, and one that cannot never passes the check. What is lost is the case of
a database that goes away *after* start-up and before the first check, a window of seconds.

**Rolling back to an image from before 2026-11-12** needs the healthcheck path put back to `/healthz` first:
those images do not answer `/actuator/health/readiness` on the public port, and the rollback would never pass the
check.

**Three settings on the Railway service, by hand** (S-004 and S-002 in `docs/lavoro/SCAN-PRODUZIONE.md`).
They are not in a file in this repository on purpose: Railway has deprecated `railway.json`, and its
replacement describes the whole project, which is more than a change to the deploy should be able to
touch.

| Setting | Value | Why |
|---|---|---|
| Healthcheck path | `/actuator/health/readiness`, as in Fedelix (`/healthz` until 2026-11-12) | A deploy that does not start (a failed migration, a cycle between beans, as on 23/09) never takes traffic, and the previous one keeps serving. Without it the site is down until someone notices. |
| Healthcheck timeout | `300` seconds | Flyway runs before the application listens; a long migration must not fail the deploy. |
| Teardown → draining seconds (`drainingSeconds`) | `40`, as in Fedelix | Spring shuts down gracefully in up to 30 s; the default of 0 cuts requests in flight, including a chat reply already paid for. **A setting of the service since 2026-11-12**, the way Fedelix does it; until then it was a variable set by hand, `RAILWAY_DEPLOYMENT_DRAINING_SECONDS=45`, removed that day. |
| Wait for CI (`checkSuites`) | **off** (again since 2026-09-30) | When on, a push with the CI red is not published. It was off from 2026-09-24 because the GitHub Actions minutes ran out. On 2026-09-30 it was turned back on with the minutes still exhausted: every CI on `main` ended `failure` in three seconds without a runner, Railway waited for a green that never came and nothing was deployed (`1d8eb9f` to `ee6585b`). Turned off again the same day; the next push to `main` deploys them all. **Turn it back on only after a CI run on `main` is green**, or it blocks every deploy again (S-002). **Luca, 2026-10-05: it stays off** - asked with the CI green on `main`, he chose to keep deploys not waiting for it (DECISIONI 2026-10-05 (9)). |

### 6.4b La CI e il merge su `main`

La guida passo per passo è [`docs/ci.md`](docs/ci.md), presa da Fedelix il 13/11; qui le regole di chi gestisce.

**Dal 2026-11-12, come in Fedelix** (Luca: *«la CI parte quando c'è una PR verso main e solo se è verde si mergia,
altrimenti no o si chiede il permesso»*; DECISIONI 2026-11-12 (6)). Per ora c'è solo `main`; un ramo `develop` con
un ambiente di test arriverà dopo (`docs/lavoro/DA-FARE.md` §91).

| Situazione | La CI parte? |
|---|---|
| Si apre una pull request verso `main` | sì |
| Una pull request di soli documenti (`docs/**` e i file `.md`) | solo Gitleaks, dal 22/11 (Luca): i lavori pesanti si saltano, perché l'app non legge nessun `.md` e le prove dei documenti girano nell'hook prima di ogni commit; si unisce con l'ok di Luca |
| Nuovo push sul ramo di una PR aperta | sì, ogni volta, e annulla la corsa di prima |
| Push su un ramo senza PR | no |
| Merge su `main` | no: GitHub ha già provato il ramo unito a `main` nella PR |

- **Su `main` si arriva solo con una pull request.** Nessun push diretto, nemmeno per un documento.
- **I controlli, dal 13/11** (DECISIONI 2026-11-13 (3)): i tre di Fedelix, `Test, SpotBugs, immagine e Trivy`,
  `Dependency-Check`, `Gitleaks (tutta la storia)`, e il nostro `Prove dell'app mobile`. SpotBugs blocca dal 13/11:
  una segnalazione nuova esce nel log di `mvn verify` come riga `[ERROR] Medium: …` o `[ERROR] High: …` e la build finisce `BUILD FAILURE`, in
  locale e nella CI. Si corregge; un falso allarme ha un'eccezione in `spotbugs-exclude.xml` solo con l'ok di Luca.
- **Le eccezioni**, ognuna con il motivo e l'ok di Luca: `.trivyignore.yaml` (anche con una scadenza: dopo, Trivy torna
  rosso), `.gitleaksignore` (un falso allarme per riga, nella forma `commit:file:regola:riga`), `spotbugs-exclude.xml` e, dal
  23/12, `dependency-check-suppressions.xml` (anche lui con una scadenza; una voce per CVE e per pacchetto). Le due di oggi scadono
  il 30/06/2027.
- **Dependency-Check solo quando la PR cambia il `pom.xml` o le sue eccezioni, e ogni lunedì** (dal 13/11, come in Fedelix; ogni notte fino
  al 21/11, poi il lunedì come Fedelix, per i minuti gratuiti di GitHub - Luca: *«cambia solo lo Scan il lunedì»*): il giro
  `vulnerabilities.yml` (il lunedì alle 2:17 UTC, o a mano da Actions → «Vulnerabilità» → «Run workflow») aggiorna il
  database NVD, lo salva e controlla `main`; le PR riprendono la sua copia. Una vulnerabilità uscita il martedì si vede
  quindi al più tardi il lunedì dopo, o alla prima PR che cambia il `pom.xml`. Un giro del lunedì rosso vuol dire una
  vulnerabilità da 7 in su in una libreria già in produzione, o un aggiornamento del database fallito: si legge il log,
  e si aggiorna la libreria con una PR. Va guardato subito anche per un altro motivo: finché il lunedì non rinnova la
  copia, le PR controllano con quella vecchia, senza avvisare. GitHub manda l'avviso di un giro rosso a chi ha cambiato
  per ultimo la riga del `cron`; chi guarda davvero è Luca, da Actions → «Vulnerabilità».
- **Il segreto `NVD_API_KEY`, in due posti**: Settings → Secrets and variables → **Actions** e → **Dependabot**, perché
  le PR di Dependabot vedono solo i secondi (tutti e due aggiunti da Luca il 13/11). Dal 14/11 il database NVD arriva dai
  file statici per anno di NVD (`nvdDatafeedUrl` nel `pom.xml`, come in Fedelix), e con i file la chiave non serve: resta
  configurata, ma senza il lavoro non si ferma più. La prima copia si scarica in pochi minuti, non in ore.
- **Le immagini di Trivy e Gitleaks** sono fissate per digest dentro i `docker run` del workflow, dove Dependabot non
  guarda: si aggiornano a mano, come in Fedelix, leggendo il digest del tag nuovo da due mirror.
- **Dependabot apre una PR per ecosistema** (`groups`, dal 13/11): ognuna fa girare tutta la CI. Una PR raggruppata
  rossa per una libreria: si toglie quella dal ramo, o la si ignora in `dependabot.yml` con il perché.
- **Si unisce con quattro cose insieme**: i quattro controlli verdi sull'ultimo commit, il ramo aggiornato a `main`, la
  revisione indipendente per le PR che cambiano codice, e l'ok di Luca dopo il riepilogo.
- **CI rossa, o non partita: non si unisce**, a meno che Luca lo dica dopo averlo saputo. Un'eccezione sola, decisa da
  lui il 13/11 mentre la CI non partiva: le PR dei lotti di SpotBugs le unisce Claude, dopo la revisione indipendente e
  la suite verde in locale (skill `rilascio`, passo 5). Non partita ha due cause.
  Una PR in conflitto con `main`: GitHub non riesce a preparare il ramo unito, e il rimedio è il rebase. Oppure i
  minuti di Actions finiti, o un pagamento non riuscito: i lavori muoiono in pochi secondi (24/09 e 11/11), e la
  corsa dice *«The job was not started because recent account payments have failed or your spending limit needs to
  be increased»*. Il conto si vede in Settings → Billing and plans; fino al 12/11 la CI partiva a ogni push, 2.131
  esecuzioni in tutto. Dal 13/11 una corsa costa circa 20-30 minuti fatturati (quattro macchine), non 7-10.
- **Il merge è «Rebase and merge»**: i commit del ramo arrivano su `main` in fila, e in cima resta l'ultimo. È il
  commit che Railway costruisce e da cui legge la riga `Versione:` (sopra, alla voce della versione).
- **Railway pubblica `main` a ogni merge e non aspetta la CI** (`checkSuites` spento, nella tabella qui sopra): la CI
  è già passata nella PR. Con la CI che non gira più su `main`, «Wait for CI» non avrebbe niente da aspettare: la
  condizione scritta per riaccenderlo («dopo una CI verde su `main`», S-002) non può più avverarsi così com'è, e la
  voce S-002 dello scan porta una nota; se riaccenderlo o chiuderla lo decide Luca.
- **Il `Dockerfile` si costruisce anche in CI** (dal 13/11), come in Fedelix, e Trivy legge quell'immagine: prima la
  costruiva per primo Railway, dopo il merge.

**Da fare da Luca su GitHub, quando c'è GitHub Pro** (su un repository privato la protezione dei branch lo chiede;
oggi non è attiva, quindi un controllo rosso si vede ma non blocca, e lo fa rispettare la regola qui sopra):
Settings → Branches → `main`:
- «Require a pull request before merging»;
- «Require status checks to pass before merging», con i quattro controlli scritti qui sopra;
- «Require branches to be up to date before merging».

### 6.5 Verify a Railway deploy

Verify in this order:

1. Open `/login` and confirm normal styling/static assets.
2. Register/sign in to prove database connectivity and migrations.
3. Confirm `timescaledb` and `vector` exist in `pg_extension`.
4. Upload a `.FIT`, and confirm the activity and its charts are there **and the file is gone from
   `/data/fit`** once the import job shows as completed.
5. Ask the coach a numeric question and compare its answer with the dashboard to verify tool-backed
   grounding.
6. Check production security headers and TLS.

> **[18/10] Il primo deploy su Spring Boot 4 e Spring AI 2** (`docs/DECISIONI.md` 2026-10-18 (1)). Nessuna variabile e
> nessuna migrazione nuova. Da guardare nel registro all'avvio e nelle prime ore: che il deploy arrivi a `SUCCESS` (Flyway
> 12 e Hibernate 7 validano lo schema all'avvio: un errore lì e l'applicazione non parte, e Railway tiene la versione di
> prima); che le pagine col menu si aprano da entrati (il telaio chiede alla sicurezza `isAuthenticated()`); che la chat
> risponda con i dati (gli strumenti girano nel client nuovo); e che `ai_calls` continui a scrivere token e cache.
> Tornare indietro è un revert del commit: lo schema non è cambiato.

> **[13/11] Spring Boot 4.1.2 e l'immagine di base nuova** (`docs/DECISIONI.md` 2026-11-13 (2)). Nessuna variabile e
> nessuna migrazione. È la prima build con il digest dell'11/11, e con Java 21.0.13 al posto di 21.0.12; Hibernate sale
> di otto versioni di correzione, e valida lo schema all'avvio. Da guardare: che il deploy arrivi a `SUCCESS` e che il
> registro d'avvio dica `Release v… running`. Tornare indietro è un revert del commit.

> **[23/12] Spring Boot 4.1.4 e l'immagine di base del 16/12** (`docs/DECISIONI.md` 2026-12-23 (3)). Nessuna variabile e nessuna
> migrazione. Java passa a 21.0.13.1 e Hibernate sale di cinque versioni di correzione. Da guardare le stesse due cose: il deploy
> `SUCCESS` e `Release v… running` nel registro d'avvio. Tornare indietro è un revert del commit.

---

## 7. Authentication/session production settings

Production session cookies are Secure, HttpOnly and SameSite=Lax — the session cookie through
`server.servlet.session.cookie.*`, the remember-me cookie through its own customiser (it had no
SameSite until 2026-09-20; security audit of September 2026, M-1). Keep TLS enabled and do not
disable the secure-cookie setting in production.

"Keep me signed in" uses Spring Security persistent login tokens stored in `persistent_logins`; it is
not a username-only signed cookie. Password changes revoke remembered sessions for that athlete, and
so does deleting the account (that table has no foreign key, so nothing else would have). A nightly
job at 03:55 Europe/Rome removes rows not used within `REMEMBER_ME_DAYS`, so the table and the
cookie agree on what thirty days means.

`REMEMBER_ME_DAYS` controls remembered-device lifetime. `COOKIE_SECURE` should remain true in
production. It sets `Secure` on the remember-me and language cookies; since 13/11 the theme cookie (`myono_look`, six
months) is `Secure` whatever it says, and on a developer's computer over plain http the theme is simply not remembered.

> **[2026-11-14]** Somebody who has not signed in **opens no session at all**: the CSRF token lives in the cookie
> `__Host-XSRF` (HttpOnly, Secure, SameSite=Lax, Path=/), as in Fedelix, a refused sign-in or a registration whose token
> is gone is drawn again from the same request (`/login/refused`, `/register/expired`), and a registration that worked
> goes to `/login?registered`. The two openings described below no longer exist; `ASessionOpensOnlyWhereItIsCountedIT`
> proves it on the real Tomcat. The first form sent after this release from a page opened before it says «scaduta» once,
> as at every release (DECISIONI 2026-11-14 (10)).

**What a session may hold, and how much** (scan rounds 4-5, and 10). Sessions live in the heap for thirty
minutes, with no ceiling of their own, so **somebody who has not signed in opens one in two places only**
(since 2026-10-03): the `GET` of the sign-in or registration page, which keeps the form's CSRF token (about
2.5 KB) and is counted per network - thirty a minute, then a 429 with no session (S-202); and a registration
sent from our own page after its session had gone, which comes back to the form with what was typed (a flash
in a new session). Nothing else opens one: not a refused anonymous `GET` (no request cache, S-192), not
`HEAD`, `/login/throttled` or the error pages (S-202, reopened in round 10: each opened one, uncounted), not a
refused `POST` without a cookie (S-238: five thousand were 5,663 sessions). `FormTokens` is where that is
decided. **A cookie for a session the server no longer has** (after a release, or thirty minutes) is cleared
(`Max-Age=0`) instead of being replaced by a new session: a public page comes back to itself, anything else
goes to `/login?expired`, whose form then opens its session under the count above. After a release, then,
athletes without «Mantieni l'accesso» reach the sign-in page through that count: thirty a minute from one
network (a gym's wifi) is the figure to remember if a 429 is ever reported there.
**A form posted to Myono by another site** (`Sec-Fetch-Site: cross-site`, or an `Origin` that is not
`app.public-base-url`) gets the 403 page and no `Set-Cookie` at all: before, the new session cookie of the
answer replaced the athlete's, and a page she merely visited signed her out (S-238). An athlete has at most
three sessions, each with at most five redirects' worth of flash attributes still unread
(`BoundedFlashMaps`, S-201: five maps, one per redirect, whatever each carries), and a
urlencoded form is read up to 256 KB (`server.tomcat.max-http-form-post-size`, S-203): a bigger one
arrives with no parameters, so its CSRF token is missing and it is refused with a 403. If a real form
ever gets there, that is the number to raise - uploads are multipart and have their own limits.

**A session closed by the three-session limit, by a password change or by the account's deletion on another
device** (2026-09-27): its next page goes to `/login?expired`, an htmx request gets `HX-Redirect`, and `/api/**`
answers 401 with `{"code":"SESSION"}`. Until then it was a 200 with Spring's English sentence in plain text.

To revoke all remembered devices operationally:

```sql
DELETE FROM persistent_logins;
```

---

## 8. AI budgets and operational limits

> **[2026-11-24] One reading for lab results and medical reports** (DA-FARE §107, points 7 and 8; DECISIONI 2026-11-24 (6)).
> The ledger rows `photo:labs-scan` and `photo:reports-scan` stop at this deploy: the reading is `photo:paper-scan`
> (`MedicalPaperReader`), from both pages and from «+ Integra referto», and a reading that gave nothing becomes
> `unread:paper-scan`. To see how often athletes upload the wrong thing:
> `SELECT feature, count(*) FROM ai_calls WHERE feature IN ('photo:paper-scan', 'unread:paper-scan') AND created_at > now() - interval '7 days' GROUP BY 1;`
> - many `unread:` against few `photo:` means the sorting or the photos are the problem, and it is paid for all the same.
> The log says `Read a medical paper for user <id> from N page(s): M lab value(s), report true|false`. Nothing to set.

> **[2026-11-24] Two plans, and the photos counted per day or per week** (DA-FARE §107, DECISIONI 2026-11-24 (6); Luca, 23/11:
> «Premium va via»). V250 moves every `PREMIUM` to `PRO`. **Pro** 25 questions and 15 photos a day, 2,50 € a month; **the
> trial** Pro's numbers with 2,50 € × 14 / 30 = 1,17 € (`PlanCaps.trialEuros`); **Gratuito** 5 questions and **3 photos a
> week**, 0,30 €. Token caps per day: 300,000 Gratuito, 2,500,000 Pro and trial. **The photos are no longer a bucket**: 15 a
> day (Rome) all usable at once, 3 a week, counted by `MonthlySpend` from the later of the day or week start and
> `plan_since`, so **a plan change gives the photos back at once**; **a photo the model did not read is moved to the
> `unread:` lane** (`AiBudgetGuard.photoUnread`) and gives the photo back, its tokens still counted in the spend. In the log:
> `AI request refused: photos_day_reached` / `photos_week_reached` (`photos_month_reached` and the `photo_cap` bucket are
> gone). The properties `app.ai.premium.*`, `app.ai.month-euro.premium`, `app.ai.month-euro.trial` and
> `app.ai.free.monthly-photo-cap` are gone, `app.ai.free.weekly-photo-cap` is new; none was ever set on Railway, so the new
> defaults count at the deploy. **What to watch the first week**: the spend per athlete on «Utenti» against 2,50 € and the
> platform fuse (10 M tokens a day, `app.ai.daily-platform-token-cap`) - 15 photos at about 25,000 tokens each are 375,000
> tokens for one Pro at the cap, so the fuse holds about 26 athletes all at their photo cap on the same day; reread it when
> the subscribers pass a few dozen (DA-FARE §107, point 10).

> **[2026-11-22] The caps are the plan's, and above them a month in euros** (lotto 4, DECISIONI 2026-11-22 (10), the note
> «dopo»). Every per-athlete number is now chosen by the plan in force (`PlanCaps`): Pro 15 questions and 3 photos a day,
> Premium and the trial 50 and 15, the Gratuito 5 questions **a week** and 3 photos **a month**; 16 home comments a day for
> all. Above the lanes, a **spend ceiling a month in euros** (Premium 3 €, Pro 1 €, Gratuito 0,20 €, the trial 1,50 € for its
> 14 days), split in equal weeks and, inside a week, with what a day leaves going to the next days (`MonthlySpend`,
> `RenewalMonth`). The platform fuse stays in tokens and is untouched. The old single caps (`app.ai.daily-user-call-cap`,
> `app.ai.daily-box-advice-cap` / `AI_DAILY_BOX_ADVICE_CAP`, `app.ai.daily-photo-cap` / `AI_DAILY_PHOTO_CAP`) and the
> `paid`/`free` groups are gone: none of them was set on Railway. The Gratuito's 5 questions a week are **chat messages
> only** (22/11, below). **What to read in the log**: `AI request refused:
> spend_day_reached` (or `spend_week_reached`, `spend_month_reached`, `questions_week_reached`, `photos_month_reached`) is
> an athlete at a ceiling of the plan, with no id; a run of them for paying athletes means the numbers need deciding again.
> What follows below the dated notes is older and is read with this one on top.

> **[2026-11-14] What changed, in short** (DECISIONI 2026-11-14 (10)).
> **The reasoning is on since 16/10, and it costs.** With `APP_AI_REASONING=medium` every call of at least 400 tokens goes
> to the Responses API, and up to 8,000 reasoning tokens are added to its ceiling (`ModelParameters.REASONING_ROOM`), paid
> as output: with gpt-6-luna 0.50 $ a million, ten times the input. A chat question that cost a few thousand output tokens
> can now cost up to 11,000. The ledger counts them all, and since 14/11 **reserves them before the call** at the lane's
> estimate (`docs/prodotto/LIMITI.md`); a call that fails keeps the estimate. Turning it off is one line
> (`app.ai.reasoning=none`).
> **«A day» is a bucket, not the V71 window**: since 04/11 each lane keeps three eighths of its daily number in a row and
> gives one back every day divided by that number, from the last 24 hours of the ledger (`AllowanceBucket`); the window
> described below survives only for the night work. **Photos: 10 a day, not 5** (`app.ai.daily-photo-cap`).
> **What to read in the log**: `AI platform calls/tokens past 80% of the 24h ceiling` is the warning; `… at the 24h ceiling`
> means the coach is off for everybody until the 24 hours roll; `AI credito del fornitore finito` means OpenAI refuses for
> credit or spending limit, and it is not retried. The production token fuse is worth at most 5 € a day at today's price
> (`TheFuseHasAPriceInEurosTest`): raising it or changing model means deciding that ceiling again. Unlimited accounts keep a
> token ceiling, four times an athlete's. The day's opening and closing messages ask the model at most twice a day each.

**The per-athlete daily allowance runs in a window that is written down, not recomputed.**
`users.ai_allowance_from` / `ai_allowance_until` are set when a window opens and left alone
while it is open, because the athlete controls their own time zone and a window recalculated
on every read is a window they can shorten to nothing (migration `V71`). A window is never
shorter than 20 hours. Nothing to operate here; it matters when reading the ledger, because
"today" for the cap is that window and not the calendar day.

The application has per-user, per-feature and platform-wide limits so one account cannot consume
unbounded provider capacity.

The plan's questions (`app.ai.<plan>.daily-user-call-cap`, the Gratuito's `app.ai.free.weekly-question-cap`) cover
athlete-triggered AI interactions. **On the Gratuito the 5 a week are chat messages only** (ledger rows `chat`; Luca, 22/11:
*«Solo i messaggi in chat»*): a meal typed in words, a note, a card or a plan written by the coach have no number of their
own on the Gratuito and stop only at the plan's month in dollars (and the token cap of the day); a chat message with a photo
is one of the 3 photos. So `questions_week_reached` in the log is always the chat. `app.ai.<plan>.daily-box-advice-cap` (`AI_DAILY_BOX_ADVICE_CAP` until 22/11)
controls the cards' advice separately: the home's cards and the food card, on «Alimentazione» (`/diet`)
since 26/09/2026 and on the home again since 27/09/2026 (one advice a day for both pages). `ADMIN_ACCOUNTS` (since
22/11/2026, in place of `AI_UNLIMITED_ACCOUNTS`) exempts the admins from the daily user cap, but rate/concurrency/platform
protections still apply, and they have no month of the plan.

Example:

```text
ADMIN_ACCOUNTS=founder@example.com,cofounder@example.com
```

This is configuration, not an account privilege that can be granted from the UI.

**The chat has a daily ceiling of its own, before any of these**: `app.ratelimit.chat-messages-per-day`,
300 per athlete. The fixed answers - off-topic, diet, "who are you" - never reach the model, so no AI
allowance counts them, and each still writes two rows: a script with a session filled the database
volume that way without spending anything (scan S-089). Over the ceiling the athlete reads
`chat.error.dailyLimit` - the chat opens again within twenty-four hours, because the bucket refills
whole a day after its first message, not a little at a time. Until round 3 of the scan the limiter
forgot every bucket after two quiet hours, so this was 300 every two quiet hours; a bucket is now
kept for its whole window (S-089). A restart still empties it, like every in-memory limit.

**The work nobody asked for this minute has a lane of its own** (scan S-113, S-007). The nightly
insight, the nightly compaction of the chat and the reading of exercise loads are written to the
ledger as `service:*`: at most 12 a day per athlete (`AiBudgetGuard.SERVICE_CALLS_PER_DAY`) and at
most 30% of the platform ceiling across everybody (`SERVICE_SHARE_PERCENT`) - with the ceiling at
1000 the night stops at 300 and the day keeps 700, where before the batch could spend all of it by
itself from about five hundred athletes up. They are no longer among the athlete's 25. In the log:
`AI service lane at its share of the platform ceiling`, and one line per refusal, `AI request refused:
service_share`, `service_cap` or `service_night_cap` (since 2026-12-08 the merging and splitting of notes at night, one
call per note, stops at 6 of the 12 and leaves the rest to the day: the night tidy of the notes, removed the same day, used to
fill the lane at 03:40 and the next day's 20:00 closing was refused; a counter, `ai.refusals`, until 2026-11-12: nothing could read it). Every lane's refusal leaves its line now - `photo_cap`,
`advice_cap`, `note_cap` as well; the note lane's was not (scan S-115).

The athlete's 25 are the ledger rows **without a lane**: a lane is a prefix ending in a colon
(`embed:`, `advice:`, `photo:`, `notes:`, `service:`), and the application refuses to write a colon
anywhere else. Reading the ledger by hand, `WHERE feature NOT LIKE '%:%'` is what the cap counts.

**Marking dates has a pace of its own**: `app.ratelimit.events-per-hour`, 30 per athlete (scan
S-097). Every marked date writes a row; without a limit a script grew `athlete_events` without end.
Since 25/09 the same bucket also counts `POST /programma/apri` - marking a date or opening a
programme from the one sheet of «Gare, eventi e obiettivi» - so the second door does not get around
the first.

**And a note from a form has a ceiling where its embedding is born**: 30 a day per athlete
(`AiBudgetGuard.FORM_NOTES_PER_DAY`, tagged `embed:form` in the ledger). A date marked or corrected,
a skipped session explained, a race marked by opening a plan: each turns what the athlete typed into
a note, an embedding and a row of about 6 KB that nothing prunes, with no completion above it. The
limiter above covered only the creation of a date, and a script correcting one date in a loop, or
explaining the same session again, paid for an embedding and wrote a row on every request (scan
S-097, reopened in round 3). Past the ceiling the note is not written and the log says `the notes
from forms are at today's ceiling`; the date and the skip themselves are saved as usual. Refusals
leave the line `AI request refused: form_note_cap`.

**A note the athlete corrects has the same ceiling since 2026-12-25**: 30 a day (`AiBudgetGuard.EDITED_NOTES_PER_DAY`, tagged
`embed:edit`; `note` in the rows before that day), twelve in a row and then one every 48 minutes. Those rows no longer count
in `app.ai.daily-platform-call-cap`: until then one athlete correcting a note a thousand times, about a hundred minutes and
a fraction of a cent, used it all up and the coach was refused to everybody. Refusals leave the line
`AI request refused: edited_note_cap`; a run of them from one evening is a script, not an athlete.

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
a few hundred out: about **$0.001 a call**. Card advice (the home's cards, and the food card on `/diet`)
is smaller and there are at most 16 a day.

> **2026-10-04: the chat is three times that, and the model is `gpt-4.1-mini`.** The production log of the
> prompt's weight (`Chat prompt, characters`) says a chat question now sends about 50,000 characters - the rules
> 29,000, the athlete's data 10,000-19,000, the last twenty messages 6,000-10,000 - so about **12,500 input
> tokens**, not 4,000. And `APP_AI_CHAT_MODEL` is `gpt-4.1-mini` since that day ($0.40 / $1M input, $0.10 cached,
> $1.60 output; third-party price lists, to check on OpenAI's page before relying on them): a chat question is about
> **$0.004-0.006** (the rules, the same for everybody, are mostly cached), where on `gpt-4o-mini` it was about
> $0.002. The table below is the `gpt-4o-mini` arithmetic: on `gpt-4.1-mini` multiply the spend by about 2.5-3.
>
> **And that is a question answered without tools.** Every tool the coach calls sends the whole prompt again, about
> 20,000 tokens a round once the tools' own descriptions are counted. The token figure then shown under each chat reply
> showed 43,000-65,000 on Luca's Sunday-evening questions on 2026-10-04, two or three rounds
> each: about **$0.01-0.025** a question, the low end when OpenAI serves the repeated prompt from its cache. Count a
> chat question at $0.005 without tools and up to $0.025 with them.

> **2026-10-05: the model is `gpt-6-luna`, without reasoning** (DECISIONI 2026-10-05 (18); in production once `APP_AI_CHAT_MODEL` said so on
> Railway, and since 2026-10-23 written in `application.properties`). $0.10 / $1M input, $0.01 cached, $0.50 output (the launch price lists of 22/09, to check on OpenAI's page). With the
> tokens above, a chat question is about **$0.0008-0.0015** without tools and **$0.002-0.007** with them, where on
> `gpt-4.1-mini` it was $0.0035-0.0056 and $0.010-0.025: about **a quarter**, and less than `gpt-4o-mini` too. On `gpt-6-luna`
> the table below, which is the `gpt-4o-mini` arithmetic, is about **×0.5-0.7**: the first row, the ceiling in force, about
> $15-20 a month instead of $75-90 on `gpt-4.1-mini`. The side menu (`AI_CONTEXT_ACCOUNTS`) prices it from the same day.
> **If reasoning is turned on** (DA-FARE §34) its tokens are billed as output: measure them in `ai_calls` before redoing this.

| | daily interactions | monthly AI spend |
|---|---|---|
| ceiling in force in production since 2026-09-23 (`application-prod.properties`, at most ten athletes) | 1000 platform-wide | ~$30 |
| the value of `application.properties`, outside production | 2000 platform-wide | ~$60 |
| 1000 accounts, ~25% active, a handful of questions each | ~2,500 | ~$75 |
| 1000 accounts, all active daily, moderate use | ~9,000 | ~$270 |
| 1000 accounts, every one at the full per-athlete cap: 25 questions + 16 advice + 5 photos + 30 note readings + 12 service calls = 88 rows | 88,000 asked, of which the platform cap lets 1000-2000 through | the platform cap's row above; the other 86,000 are refused *(until 2026-09-24 this row said «25 + 16 → 41,000 → ~$1,000»: scan, giro 5)* |

The last row is not a forecast, it is what the per-athlete caps would *permit* on their own - and the
reason the platform cap exists: the bill is bounded by configuration rather than by hoping. The price
of a row is not the same everywhere either: a photo or a chat turn with tools costs several times the
$0.001 average (S-006, no ceiling on tokens yet).

> **Scan round 2 (2026-09-24).** The $0.001 above is an average that nothing enforces, and the worst
> case is far from it. The fixed part of one chat completion alone is ~9,200 tokens (system prompt
> 5,109, tool schemas 4,120, measured); a turn is up to seven completions, and each can grow to the
> model's context window. At the 1000-row ceiling with `AI_DAILY_PLATFORM_TOKEN_CAP` off, a runaway
> costs **$65–140 a day**, not ~$30 a month. The account's spending limit stops the money, and with it
> the coach for every athlete until the next month. Set the token cap (S-006 in
> `docs/lavoro/SCAN-PRODUZIONE.md`).

**The provider account has no automatic recharge, on purpose** (Luca, 2026-10-03: *«assolutamente nessuna ricarica
automatica ma soglia di avviso»*). The prepaid credit is the hard ceiling on what the model can cost; when it runs out the
provider answers `429 insufficient_quota` (`credit_balance_exhausted`) and every coach surface says it cannot answer -
that happened on 2026-10-01 between 01:00 and 03:42 UTC (scan S-239). What stands between that and a surprise is **a
low-balance alert on the provider's console**, to Luca's address, at an amount he chooses: set it, and when it fires,
top up by hand. If the coach is silent for everybody, search the log for `insufficient_quota` first.

#### A call is not a call, and the token ceiling

The ceiling above counts ledger rows. A row is one athlete-facing call, but what it costs varies by
more than an order of magnitude: a turn in which the coach uses three tools is four completions on
one row, and a photograph is several thousand tokens in one. So the row cap bounds how often the
provider is spoken to, not how much is said to it — and the arithmetic above assumes an average that
nothing enforces.

`app.ai.daily-platform-token-cap` is the same ceiling counted in tokens, from the same ledger, across
every athlete. It is **off** (`0`) in `application.properties` on purpose: the right number depends on the models in use
and on what the month's bill is allowed to be, and a default guessed there would either do nothing or
refuse a working deployment at three in the morning. Production's fuse is `10000000` since 2026-09-24, in
`application-prod.properties` since 2026-10-23 (`AI_DAILY_PLATFORM_TOKEN_CAP` on Railway before). To move it, read a week of
`SELECT SUM(input_tokens + output_tokens) FROM ai_calls WHERE created_at > now() - interval '1 day'`
and put the ceiling comfortably above the busiest day — it is a fuse, not a quota. When it bites, the
`SECURITY` log says `AI platform daily token cap reached`, the athlete gets the ordinary "try again
shortly" message, and the log has `AI request refused: platform_token_cap`.

**Answers the server withheld** (2026-09-23): every answer the model writes for an athlete is checked
by `CoachTopicPolicy.screen` before it is shown - an attempt on the rules, a diet, a medicine (by
name, class or dose), the coach speaking as the provider. A refusal writes `Model answer on <surface> withheld: <reason>` at WARN (never the
text); until 2026-11-12 it also incremented a counter nothing could read. A steady trickle is the model testing the
rules; a jump after a prompt change means the prompt now asks for something the server refuses, and
the answers are being written twice (`SafeRewrite`, below) - or, where even the rewrite fails, athletes see
nothing on the home and *«Questa risposta toccava diete, farmaci…»* on the surfaces that still show it.
Nothing to set.
**Expect `reason=DIET` to rise after 2026-09-24**: the diet check reads substance since then (a menu
in a table, under headings, in JSON or in prose, scan S-090), and the medicine check brands, classes
and doses (S-091). Expect `reason=OFF_TOPIC` to fall: on answers it now fires only on an attempt on
the rules (S-103). Three surfaces are new in the counter from the same day - `chat summary` (the
nightly compaction, S-107), `marked date` (a date the chat proposes, S-127), `exercise reader` (the
lighter alternative, S-127) - and on the home a withheld reading is written down with its facts, so
one reason no longer means one withheld call per visit (S-105): a surface that keeps withholding
the same box is a note or an injury the model keeps tripping on, worth a look at the athlete's
notes rather than at the bill.
**`reason=NO_DATA` on `surface=chat`** (2026-10-04): not withheld for safety but **replaced** - the model said it had
no access to the athlete's training, or no data on it while giving no figure, and the athlete read the server's
question instead: whether to look further back (`Model answer on chat replaced: it said it had no training data`,
WARN). A few a day is the model being lazy with what it has; many after a prompt or model change means the coach has
stopped reading its context, and every athlete is being asked to look further back instead of answered.

The token columns are filled for every caller, including the tool rounds of a chat turn. **Read the
history with care before 2026-09-23**: from 2026-09-20 to that date a chat turn with tools was written
several times over - Spring AI already accumulates the usage of every round into the final response,
and the rounds were added on top (2.4 times the real figure with three rounds, scan S-052). So a
week of history that includes those days overstates the chat, and a ceiling set from it would be
set too high. Take the week from 2026-09-24 onwards. A turn cut short by the tool ceiling is billed
from its last round (S-050).

**Railway is the small half and stays small.** At rest the application sat near 0.3–0.5 GB with
`-Xmx512m`, and should stay there with `-Xmx1536m` because the periodic GC hands the heap back — to
be confirmed on the first week of metrics after the change (at rest under 0.8 GB, peaks under
2.5 GB); one replica and a database with real history land around $60–80 a month at that size. **One, and it
has to stay one** until the per-athlete limits move to the database: the rate limiter, the
concurrency slots and the per-athlete lock of the AI caps all live in memory, and a second replica
would double every one of them (scan S-036; S-119 is closed on this sentence, and reopens the day
somebody talks about a second replica). It is mostly
a fixed cost — the JVM, Tomcat, a connection pool fixed at 10 and bounded caches do not grow with the
number of athletes. **What grows per athlete is the provider bill, and it is not on the Railway
invoice.** Anyone reading the Railway dashboard to understand the cost of growth is reading the
wrong number.

### The plans and the AI caps

`users.plan` is `FREE` or `PRO` (migration `V73`, default `FREE`; `V245` turned `PAID` into `PRO` and added `PREMIUM`,
`V250` turned `PREMIUM` into `PRO` on 24/11). **Nothing writes it automatically** — payments are a placeholder, so it is set by hand (§1.1), the same
way `account_status` is set to `ACTIVE` while the beta is closed. What decides the caps is the plan **in force**
(`AthletePlans`): the saved plan, the 14-day trial, or «Senza limiti» for an admin who has not chosen to live a plan.

The AI caps are the plan's since 22/11 (lotto 4, `PlanCaps`; the numbers are DECISIONI 2026-11-21 (8), the token caps
its rule 2 widened by 2026-11-22 (10), point 2). The trial has the Pro's numbers and its own month (since 24/11; the Premium's before); an admin «Senza
limiti» has no lanes and no month, only a token ceiling. A number at zero means "this period does not count this lane"
(the Gratuito has no questions or photos a day): it is never a bucket of one. All are plain values in
`application.properties`, none set on Railway; changing one is a release, and `docs/prodotto/LIMITI.md` changes with it.

**The part the application spends on its own** (27/11, DECISIONI 2026-11-27 (9)): the Home comments (`advice:`), the day
messages in chat (`service:day-`) and the question on a note (`service:note-follow-up`) also stop at
`AiBudgetGuard.UNPROMPTED_SHARE_PERCENT` = 25% of one day's part of the week (since 01/12, DECISIONI 2026-12-01 (13):
2.5 cents a day for a Pro, counted on today's automatic spend only, from zero at midnight Rome; until then 25% of the week
with a day ahead, which left comments off for days), a constant and not a property. Until then the comments
were half of the AI bill. **A week after the release, run the cost-per-feature query again** (the third of DECISIONI
2026-11-27 (9): `feature`, calls per athlete per day, average output, dollars, over `advice:%` and `service:%` for 7 days):
the Last session and Plans boxes should be near one write a day per athlete, not three, the Load near two (the day, and once
after the good morning), and the comments well under 0.77 $ a week. If the 25% refuses often (the log line `AI request
refused: unprompted_spend_day_reached`, with Home boxes keeping their last comment over the grey line «I commenti della Home tornano …» on ordinary days), the share is too tight
for how often athletes open the app. The whole `advice:` lane counts, the eating card's own button included.

**Every limit counts from midnight Rome between 01/12 and 02/12/2026** (`RenewalMonth.LIMITS_COUNT_FROM`, DECISIONI 2026-12-01 (13); Luca:
reset everybody's limits from today, to see the new rules unskewed): month, week, today and the automatic part ignore the
calls before it, for everyone, with no SQL and no change to anyone's renewal day. Nothing to do on deploy; the «Utenti»
page counts the same way. From 01/01/2027 every athlete's month has started after it, and the constant can go.

**To restart one athlete's week from now** (28/11, Davide's Home stopped by the comments of the two days before the fix):
on «Utenti», open the athlete's row and choose the plan they already have. `plan_since` is written as now, so their month
and week start again from zero; the renewal day moves to today's day of the month, and the change is in the plan log
(«PRO → PRO»). No SQL and no deploy. The real start of the plan (`plan_anchor`, V259) does not move, and until that month
ends the row shows a «Mese vero» under «Mese»: what the athlete really spent in it, red above the cap. That is the way to
see whether a reset gave someone more AI than the plan gives (DECISIONI 2026-11-28 (5)).

**V259 (28/11)** adds `users.plan_anchor` and fills it from `account_changes` for accounts already reset the same day: a
column and one `UPDATE` over a few dozen rows, nothing to watch.

| Property | Gratuito | Pro (and the trial) |
|---|---|---|
| `app.ai.month-usd.<plan>` — spend ceiling a month, in dollars like the OpenAI invoice (until 27/11 `app.ai.month-euro.*`, 0.30 and 2.50 €) | `free` 0.34 | `pro` 2.81; the trial 1.31 for its 14 days, computed |
| `app.ai.<plan>.daily-user-call-cap` — questions a day: switched off since 28/11 (zero), only the spend counts | — | 0 |
| `app.ai.free.weekly-question-cap` — questions in the week: switched off since 28/11 | 0 | — |
| `app.ai.<plan>.daily-photo-cap` — photos a day: switched off since 28/11 | — | 0 |
| `app.ai.free.weekly-photo-cap` — photos in the week: switched off since 28/11 | 0 | — |
| `app.ai.<plan>.daily-box-advice-cap` — home comments a day: switched off since 28/11, the 25% unprompted share holds them | 0 | 0 |

**Since 28/11 the only per-athlete limit on the AI is the spend in dollars** (the month, the week, the day with the carry-over;
DECISIONI 2026-11-28). The brakes against spikes stay: `app.ratelimit.ai-per-minute`, `app.ratelimit.photos-per-hour`, the
concurrent calls, and the platform fuse. Putting a number back in one of the properties above turns that counter on again,
with no code change.
| `app.ai.<plan>.daily-athlete-token-cap` — tokens a day, every lane: switched off since 28/11 (zero), the dollars guard the week | 0 | 0 |

`app.ai.daily-athlete-token-cap` (`AI_DAILY_ATHLETE_TOKEN_CAP`, 500,000) is now only the base of the admin «Senza limiti»,
who has four times it (2,000,000 a day).

**The month of a plan** (`RenewalMonth`) runs from its starting day to the same day of the next month, on calendar days
(28-31), in the **Europe/Rome** zone for everybody (not the athlete's zone, which the browser sends); a day the month does
not have becomes its last, like Stripe, and every renewal is computed from the original day. The starting day: for Pro
`users.plan_since` (empty: `created_at`); for the Gratuito the end of the trial if there was one, else
`created_at`; for the trial its start. **To restart a Pro's month by hand** (a plan given with SQL), write `plan_since =
now()` with the plan: the month counts from that instant, and the spend before it does not. Three weeks of 7 days and a
fourth up to the renewal (7-10), each with an equal share of the ceiling; inside a week, day *i* of *L* stops when the week
has spent share × *i* / *L*. Nothing carries over to the next week or month.

**What it costs the database**: today's spend comes from the read the buckets already do (`momentsFor`); the days before
from one query per athlete (`spentInTheMonthBefore`, on the `(user_id, created_at)` index), kept in memory until midnight
(at most 10,000 athletes, six hours). A thousand athletes are a thousand small queries a day, not one per call. The ledger
keeps 90 days, so a month always fits.

One more lane sits outside the plans: `app.ai.daily-note-read-cap` (`AI_DAILY_NOTE_READ_CAP`, 30),
the reading of what an athlete writes for a note to remember. It used to be counted among the
twenty-five questions, which made every chat message cost two (scan S-053); it has its own ceiling
now and still counts against the platform cap. At the ceiling the note is skipped, never the answer.

The plan in force is read once per athlete every ten minutes (since V245: it also decides who is without limits, and
reading it is what starts a trial), not before every call; a plan changed by hand with SQL counts within those ten
minutes, one changed from the «Utenti» page at once. An admin living a plan has that plan's caps, like anybody else.

An unrecognised plan value, or an account that cannot be read, is treated as `FREE`.

**What each plan can do** (since 22/11, lotto 6 of DA-FARE §97, `PlanFeatures`; DECISIONI 2026-11-21 (6) «I piani» and (7)). From
Pro up — the trial counts as Pro, «Senza limiti» has everything: the home comments written by the model, the
good-morning / good-night / check-up reply written by the model in the chat, the morning card, the session proposals for a
pain or for DOMS, the skipped runs won back in «Riorganizza», rearranging the week through the coach in the chat, and the
uploaded eating plan (upload, edit, «Oggi mangi»), and since 24/11 a **new** plan with the purpose «Gara» (Premium only
until then). Everybody keeps
«Riorganizza la settimana» by hand, analyses, reports, supplements, food in words, and the phone reading (Salute / Health
Connect: the data still arrive and show; they reach the plan through the morning card).

> **At the deploy that brings this, every account in production is `FREE`, and loses those functions at once**: no
> home comments from the model (the «Oggi» card shows the Java note), no morning card and no pain proposals, no
> good-morning from the model (the Java morning messages come back), no chat rearranging, no new race plan, and the
> uploaded eating plan becomes read-only (it is not deleted). Nothing is lost from the database, and existing race plans
> keep their sessions. **Right after the deploy, put each tester on their plan from the «Utenti» page** (Premium, rule 7
> of DECISIONI 2026-11-21 (8)); the admins in `ADMIN_ACCOUNTS` are «Senza limiti» already. The plan counts at once from
> «Utenti» (`AthletePlans.forget`); one written with SQL within ten minutes. A refused function says which plan it needs
> and links to `PlanFeatures.PLANS_PAGE` (`/abbonamento`), the «I piani» page (`PlansController` answers on the same
> constant, and every «Vedi i piani» reads it).

### Three separate AI allowances

Per athlete, per day, counted in three lanes that do not borrow from each other:

- **The questions of the plan** (since 24/11: 25 a day on Pro and the trial, 5 a week on the Gratuito; 15 on Pro and 50 on
  Premium from 22/11 to 24/11; 25
  for everybody before) — everything the athlete starts by typing: chat, meal estimates, gym-card and training-plan
  generation.
- **16 card comments** (`advice:*`) — the four cards that write on their own: three on the home, with no
  ceiling per card (a workout recorded rewrites them), and, since 26/09/2026, the food card
  (`advice:box-nutrition`), at most 6 a day, on «Alimentazione» (`/diet`), where the food monitor moved. It is written the first time that page is opened after 04:00, no longer on the
  first visit to the home: **expect `advice:box-nutrition` to fall** after that deploy, to the athletes who
  open the food page. Nothing to set. **Since 27/09/2026 the food monitor is on the home again** (the same one,
  coach card included), and the morning advice is written on the first opening after 04:00 of the home *or*
  of `/diet`, once a day - the same rule on both pages, and the same re-check before paying: **expect
  `advice:box-nutrition` to rise back** after that deploy to about one a day per athlete who opens the home,
  which is what it was before 26/09. Still nothing to set; the plan's `daily-box-advice-cap` still bounds it.
- **The photographs of the plan** (`photo:*`; since 24/11 15 a day on Pro and the trial, all usable at once, and 3 a week on
  the Gratuito; a photo the model did not read moves to `unread:` and does not count) — `diet-scan`, `gym-scan`, `blocks-scan`, `meal-estimate`, and a chat message that
  carries images. An image is folded into the prompt as tokens and costs several times a sentence,
  so counting one as a question bounded the number of requests and not the bill.

Running out of photographs does not touch the questions: the athlete is told they can keep asking in
writing, and they can. Embeddings and note extraction are outside all three.

### Le schede di palestra progettate dal coach (dal 28/11): cosa guardare

Una proposta di schede è fino a **tre chiamate** nella corsia `gym-plan` (una che progetta, al più due che sostituiscono un
esercizio), con il catalogo intero nel prompt: circa 0,4-0,7 centesimi per una settimana di schede, contro circa 0,3 di prima.
Non c'è più una scheda di ripiego scritta da Java: con il fornitore giù l'atleta legge che non si può adesso, e riprova.
Nel registro:

- `Gym cards for user …: asking to replace N exercise(s), round R` - il coach ha scritto un esercizio che non c'è, doppio o
  rifiutato dall'atleta, e gli è stato richiesto. Ogni tanto è normale; su quasi ogni proposta vuol dire che il prompt o il
  catalogo vanno riguardati.
- `Gym card exercise dropped after the repairs: …` - dopo due richieste l'esercizio è uscito dalla scheda, e l'atleta non lo
  sa (scelta di Luca). Deve restare raro: è la riga da contare.
- `Gym card trimmed to its minutes` - la scheda superava di oltre un quinto i minuti chiesti.
- `Designing the gym cards failed for user …` - il fornitore non ha risposto: l'atleta ha letto di riprovare.
- `A gym proposal failed for user …` / `A gym proposal was refused for user …: the queue is full` - dal 05/12 la proposta
  chiesta dalla creazione guidata gira sul server (`GymProposals`, esecutore `gym-proposal-`, 8 insieme e 40 in attesa) e la
  pagina la riprende ogni due secondi. La seconda riga vuol dire più di 48 proposte insieme: l'atleta legge «occupato».
  **La proposta in corso sta in memoria**: un rilascio la perde, e la pagina dice di chiederla di nuovo (il lavoro già
  avviato finisce prima dello spegnimento, al più 60 secondi, ma nessuno lo prende).

### Reading what the AI actually costs

`ai_calls` carries one row per billed call: `user_id`, `feature`, `created_at`, and — since `V74` —
`input_tokens`, `output_tokens`, `model`; since `V117`, `cached_input_tokens`: how many of the input
tokens the provider already had cached and billed at half (the start of a request identical to a
recent one).

`chat_messages` also holds tokens: the answer's input on the question, its output on the reply. For a few
hours on 2026-10-04 the reply held the whole turn instead (shown under it), and those rows are not comparable;
`dashboard_comments.tokens_used` existed for the same hours (V135) and was dropped by V137, a metadata-only
`DROP COLUMN`, nothing to watch on deploy.

**What a call costs, in the menu** (04/10, for the accounts in `AI_CONTEXT_ACCOUNTS`; since 22/11 the admins, `ADMIN_ACCOUNTS`): tokens and an estimate in
dollars, like the OpenAI invoice (since 27/11; until then euros at a fixed rate of 1.124), the viewer's and all users' together (the bill), today (from the athlete's midnight) and this month (from the 1st), summed
per model from `ai_calls` by `AiSpendMeter`. **The prices live in the code**, in `AiSpendMeter.PRICES` with the day
they were read (`PRICES_OF`): when OpenAI changes a
price, or the chat model changes to one the table does not have, change the table and the date in the same commit.
Until then a model without a price counts in tokens and not in dollars, and the menu says «Senza prezzo». It is an
estimate; the bill is OpenAI's dashboard. Embeddings report no tokens and are not in it.

**The spend of each day, kept past the 90 days** (since 2026-12-01, V270; DECISIONI 2026-12-01 (15)). `ai_calls` is trimmed
to 90 days, so the history lives in **`ai_cost_days`**: one row per Rome day, written at 03:15 by `AiCostDays.snapshot`
(`app.ai.cost-days-cron`, above) - `dollars` priced by `AiSpendMeter` like the menu, `calls`, the tokens, and `pro_users`, the
accounts whose plan in force is Pro at that moment (saved plan `PRO`, minus an active admin of `ADMIN_ACCOUNTS` on «Senza
limiti»). No user id, nothing personal, nothing deletes it: 365 small rows a year. The days that were already in the ledger
when the table was born are filled with `pro_users` empty: **nobody knows how many Pro there were before 2026-12-01**, and the
page says so. The admins read it on **«Costi»** (`/admin/costi`, from «Storico dei costi» at the foot of the spend box in the
menu, and from the «Admin» group): the trend by day, week or month with the Pro users beside it, this month with the estimate
at the current pace and what share of the Pro cap (`app.ai.month-usd.pro`) is spent per Pro, and the months. Today, and
yesterday before the night has run, are counted live from `ai_calls`. **What to watch**: the log line every night,
`AI cost of 2026-12-01 written with 7 Pro user(s); 0 earlier day(s) filled from the ledger` - its absence means the job did
not run, and a day not written by 03:50 loses its oldest calls to the purge (the page still counts it live while it is in
the ledger, without the Pro count). **To read the last rows**:

```sql
SELECT day, round(dollars, 4) AS dollars, calls, input_tokens, cached_tokens, output_tokens, pro_users, updated_at
FROM ai_cost_days ORDER BY day DESC LIMIT 14;
```

A missing day can be written again by running the job once (the cron variable on a one-off time, as below): yesterday is
rewritten with the same figures, and a filled day is never touched. A price changed in `AiSpendMeter.PRICES` does not rewrite
the past rows: they keep the price of their night.

**What a call weighs**, per surface, averaged over the last week. Read before and after every change
to a prompt block (the plan in `docs/lavoro/CONTESTO-E-ABITUDINI.md` promises a saving in tokens,
and this is where it is either true or not):

```sql
SELECT feature, count(*) AS calls,
       round(avg(input_tokens))        AS avg_in,
       round(avg(cached_input_tokens)) AS avg_cached,
       round(avg(output_tokens))       AS avg_out
FROM ai_calls
WHERE created_at > now() - interval '7 days' AND input_tokens IS NOT NULL
GROUP BY feature ORDER BY calls DESC;
```

**How much the cache already saves**, per surface, over the last week:

```sql
SELECT feature, count(*) AS calls, sum(input_tokens) AS input, sum(cached_input_tokens) AS cached,
       round(100.0 * sum(cached_input_tokens) / nullif(sum(input_tokens), 0), 1) AS cached_pct
FROM ai_calls
WHERE created_at > now() - interval '7 days' AND cached_input_tokens IS NOT NULL
GROUP BY feature ORDER BY input DESC;
```

- **For a chat turn that used tools the figure is a floor**: Spring AI, adding up the rounds, drops
  the provider's cache detail, so the row carries the first round's. The later rounds repeat the
  same start seconds later and are nearly all cached.
- **Where the chat's characters come from**: one log line per question, `Chat prompt, characters:
  rules and tone=… language=… athlete facts=… athlete data=… history=… (n messages) question=…`.
  Sizes only, no id and nothing the athlete wrote. The rules are about 23,000 characters on every
  line; a jump there is a prompt change, and it should match a commit.

The three token columns are **nullable and stay null when the call never answered**: the row is
written before the provider is contacted, so a failed call has spent one of the athlete's attempts
and no tokens, and those are different facts. The token caps read them
(`app.ai.daily-platform-token-cap`, when it is above zero: `AiCallRepository.tokensByFeatureSince`), and a row
without them weighs its lane's estimate for the first fifteen minutes (`AiBudgetGuard.IN_FLIGHT`, a call that may
still be in flight: a whole chat turn, seven completions at the longest read of 120 s, plus a minute) and nothing after;
**a chat row weighs a whole turn** (seven times the estimate of one completion: a turn with tools is one row and up to
seven completions). **A row with a model and no tokens** is an answer that came without its usage block: it weighs its
estimate however old, because it was paid for (until 22/11 it wrote zero tokens and weighed nothing). Otherwise the
columns are there for analysis. A note the athlete edits (`note`) writes the input tokens of its embedding, with no
model.

Cost is not stored. Multiply the tokens by the price for the `model` on the row — that is why the
model is on the row rather than only in configuration, so history stays calculable across a change
of model.

The nightly purge keeps **90 days**, so that is the depth of the cost history. Raising it is one
constant (`KEEP_AI_CALLS_FOR` in `NightlyJobs`).

#### Il costo misurato per utente (21/11/2026)

Letto da Luca sulla scheda «Data» del database di produzione, il 21/11/2026, per il business plan (Luca: *«Salva
questi dati dei costi per poterli recuperare all'occorrenza»*). Ultimi 30 giorni, gpt-6-luna, prezzi di
`AiSpendMeter` e 1 € = 1,124 $. Sono **7 utenti con almeno una chiamata, tutti `FREE` in `users.plan`** (il
`PAID` non lo scrive nessuno, sopra), e ricevono tutto: i commenti automatici della Home, la chat, le foto.

| Chi | € in 30 giorni | Giorni attivi | € per giorno attivo |
|---|---|---|---|
| Il primo, senza limiti, ogni giorno (Davide) | 2,581 | 30 | 0,0860 |
| Il secondo | 0,304 | 24 | 0,0127 |
| Il terzo | 0,263 | 21 | 0,0125 |
| Il quarto | 0,109 | 17 | 0,0064 |
| Il quinto | 0,096 | 16 | 0,0060 |
| Tutti e 7 | ~3,44 (media 0,492, mediana 0,109) | media 17,6 | 0,0280 |

Dove va la spesa (le cinque funzioni più care): `advice:box-load` 1,30 € (481 chiamate), `advice:box-last_session`
0,61 € (368), `chat` 0,47 € (99), `advice:box-plans` 0,25 € (162), `advice:box-nutrition` 0,18 € (109). **I
commenti automatici della Home sono circa due terzi della spesa, la chat un settimo.** Il menu «Uso di oggi» di
Davide diceva lo stesso giorno 2,00 € per lui e 2,70 € per tutti dal 1° del mese.

Nel business plan diventano: Premium 2,50 € al mese (un uso come quello del primo), Pro 0,50 € (gli utenti
regolari stanno a 0,26–0,30 €, 0,38 € se usassero l'app ogni giorno), Gratuito 0,10 € se perde i commenti automatici. Il campione è di 7 persone: con gli
abbonamenti veri si rilegge. La query, che non restituisce né email né id; i prezzi sono quelli di gpt-6-luna,
quindi vale solo per le sue righe (`AND model LIKE 'gpt-6-luna%'` se nella finestra ce ne sono altre):

```sql
WITH c AS (
  SELECT user_id, (created_at AT TIME ZONE 'Europe/Rome')::date AS giorno,
         (GREATEST(COALESCE(input_tokens,0) - COALESCE(cached_input_tokens,0), 0) * 0.10
          + LEAST(COALESCE(cached_input_tokens,0), COALESCE(input_tokens,0)) * 0.01
          + COALESCE(output_tokens,0) * 0.50) / 1e6 / 1.124 AS eur
  FROM ai_calls WHERE created_at > now() - interval '30 days'
)
SELECT ROW_NUMBER() OVER (ORDER BY SUM(eur) DESC) AS posizione,
       ROUND(SUM(eur)::numeric, 3) AS eur_30g, COUNT(DISTINCT giorno) AS giorni_attivi,
       ROUND((SUM(eur) / COUNT(DISTINCT giorno))::numeric, 4) AS eur_per_giorno_attivo
FROM c GROUP BY user_id ORDER BY SUM(eur) DESC;
```

Per piano basta unire `users` su `user_id` e raggruppare per `plan`; per funzione, aggiungere `feature` alla `WITH`
e raggruppare per quella.

### The second check (since 25/09/2026)

Every answer written as advice - chat, home boxes and the gym coach, the two plan writers, the nightly
observation - goes through the rules and then through one more model
call that answers with one word: `OK`, `DIET`, `MEDICINE` or `NODOCTOR` (`DIAGNOSIS` until the evening of 01/12, now
gone: a model that still says it counts as `OK`; on the home boxes the call runs only when the text names food, a
medicine, a cream or a doctor) (the verdict is looked for among the
first three words, with room for 32 tokens). No verdict is asked once more; no verdict twice withholds
(`UNCHECKED`).

**`Second check on <surface> gave no verdict: finish <reason>, <n> characters`** (WARN, since 06/10, never the text):
the model answered the check with something that is not a verdict. It is what was behind Davide's home on 06/10:
eight `UNCHECKED` on `one-shot coach` from 21:08 the evening before, right after the switch to gpt-6-luna, with
the check's room still at 5 tokens. `finish length` with a few characters means the room is still too small for
the model; `finish stop` with many means it is writing sentences instead of a word. Either way the answers are
rewritten rather than lost, but each one costs a rewrite: worth a look if it repeats.

Since 02/10 an answer withheld for food, and since 06/10 for any reason - a medicine, a diagnosis, the provider,
off topic, or a check with no verdict (Luca: *«MAI un messaggio del genere»*) - is rewritten without what crossed
and checked again, once since 2026-11-30 (it was up to twice; `SafeRewrite`), in the chat, under the home boxes, in the gym coach and for the
effectiveness of a session: rows `check:chat rewrite` / `check:one-shot coach rewrite` in `ai_calls`, two per
rewrite (the rewrite and its check), not counted among the athlete's 25. And the description of a meal estimate
since 06/10, with its own instructions (the meal as logged, no other meals): `check:meal estimate rewrite`, one
row per rewrite - it is checked by the rules alone, no second check. Expect few. Many such rows mean the
coach's prompt keeps tripping on the same thing, and are worth a look. What fails twice is withheld as before -
except on the home, which shows nothing instead of the notice.

Since 02/10 the meal estimate writes no advice (Luca: it cost a sentence and a second check at every
meal). From the deploy on, `check:meal estimate` rows stop appearing in `ai_calls`, and the completion
tokens of `meal-estimate` / `photo:meal-estimate` rows should drop by about a third; the meal itself
still costs the athlete one interaction, as before.

- **In the ledger** as `check:<surface>`, with its tokens. Not counted among the athlete's 25, nor in
  `app.ai.daily-platform-call-cap` (it would halve it); the token ceiling sees it.
- **What it withholds** is in the log (`Model answer on <surface> second check withheld: DIET`) and in
  the metric of withheld answers, with the surface marked `second check`. A burst of `UNCHECKED` is
  the provider, not the athletes.
- **What it costs**, over the last week:

```sql
SELECT feature, count(*), sum(input_tokens) AS input, sum(output_tokens) AS output
FROM ai_calls WHERE created_at > now() - interval '7 days' AND feature LIKE 'check:%'
GROUP BY feature ORDER BY 2 DESC;
```

> **Since the evening of 01/12 there is no `DIAGNOSIS`** (DECISIONI 2026-12-01 (12)): the watch below is history. What to
> watch instead is that `check:one-shot coach` rows per day drop, now that pain words alone no longer start the check on
> the home boxes.

**After the deploy of the pain rule (15/11, DECISIONI 2026-11-15 (7)): what to watch.** The coach now reads a pain - the
muscle it suggests, what it might be - and must put the fixed sentence «Ricorda che non sono un dispositivo medico…»
in the answer. A reading without it is `DIAGNOSIS`: one rewrite (about 15,000 tokens) and one more check (about 3,000),
once each since 2026-11-30 (it was up to twice), in the `check:` lane, which has no per-athlete cap. Adapting training or giving ice and heat without
naming a structure stays `OK`. Two things to read in the first days:
- **How many `DIAGNOSIS` there are**, and on which surface: `Model answer on <surface> second check withheld: DIAGNOSIS`
  in the log, and the rewrites they cost:

```sql
SELECT feature, date_trunc('day', created_at) AS day, count(*)
FROM ai_calls WHERE created_at > now() - interval '7 days' AND feature LIKE 'check:% rewrite'
GROUP BY feature, day ORDER BY day, 3 DESC;
```

- **The threshold for a fifth verdict.** If the rewrites for a missing closing alone are more than a handful a day - an
  athlete with an open injury whose home boxes are rewritten all day is the likely shape -, the cheaper answer is a fifth
  verdict of the second check («only the closing is missing») on which Java appends the sentence instead of paying a
  rewrite. Not built: it is Luca's decision, with these numbers in hand.
- **Once, at the deploy**: the home boxes' fingerprint holds the new blocks, so every box of every athlete is written
  again at the first visit (one call per box), as after every prompt change (§9ter).

### Nightly batch schedules

The nightly jobs, all overridable by property or environment variable, all in `Europe/Rome` except
the one marked. *(This said "three scheduled jobs" until 2026-09-24, and there were six at night
plus four that repeat through the day: scan S-129.)*

| Property | Default | What it does |
|---|---|---|
| `app.ai.insight-cron` | `0 0 3 * * *` | Rewrites every habit the athlete's record supports, one row per key, and drops the ones it no longer supports (since 2026-10-03, no call to the model; until then at most one observation, written by the model). Since 2026-10-22 also the phone's average sleep and steps, under the consent that sends them to the coach, and the sessions moved often. Nightly (it was weekly, `0 0 3 * * MON`, from 2026-08 to 2026-09-03). |
| `app.ai.compaction-cron` | `0 30 3 * * *` | Replaces an athlete's oldest conversation with one summary note. Since 2026-10-22 the summary takes the place of the open notes on the same subject (`NoteMerger`, the night lane of the budget). |
| ~~`app.ai.notes-tidy-cron`~~ (second life) | — | **Removed on 2026-12-08** (DECISIONI 2026-12-08 (7)). Back on 2026-11-08, once per athlete, it merged the open notes already superseded by later ones (`NotesSaidTwice`), and from 27/11 it also took back the notes stored without a merge. For an athlete with many notes it never finished: every night it went through all of them again, one call per note, and filled the service lane of the next day, so the 20:00 closing was refused. The column `users.notes_tidied_at` (V219) stays, unread, and leaves with a migration in the next release. |
| ~~`app.ai.notes-tidy-cron`~~ (first life) | — | **Removed on 2026-10-23.** From 22/10, once per athlete, it merged the notes on the same subject written before that day (`NotesSaidTwice`). Its log of the night of 23/10 said every athlete with notes was done (4 athletes, 5 merged notes), and the job left with its code (DECISIONI 2026-10-23 (13)); its table `notes_tidied` leaves in the next release. |
| `app.health.readings-purge-cron` | `0 20 3 * * *` | Drops the days of steps older than twelve months, in slices (S-188, since 2026-09-25). Runs with the pilot off too. |
| `app.health.sleep-purge-cron` | `0 25 3 * * *` | The same for the nights of sleep. |
| `app.health.limits-purge-cron` | `0 45 3 * * *` | Drops the expired windows of the health API's rate limit. |
| `app.ai.cost-days-cron` | `0 15 3 * * *` | **Since 2026-12-01** (V270, DECISIONI 2026-12-01 (15)): writes yesterday's row of `ai_cost_days` - the model's spend of that Rome day in dollars, the calls and tokens, and how many accounts have Pro as their plan in force at that moment - and fills, without the Pro count, any day still in `ai_calls` that the table lacks (the first night: the last 89 days). It must stay **before** `app.ai.ledger-purge-cron`, or the oldest day is half gone when it is read. Never calls the model. See «The spend of each day» below. |
| `app.ai.ledger-purge-cron` | `0 50 3 * * *` | Trims `ai_calls` to the last 90 days, in slices. |
| `app.trash.purge-cron` | `0 35 3 * * *` | **Since 2026-11-20** (V242): drops the Bin's copies older than 30 days (`trash_items`, `TrashService.purge`), in slices. The log says `Purged N bin items older than 30 days`; a `Bin purge stopped with items … still there` resumes the next night. |
| `app.security.remembered-devices-purge-cron` | `0 55 3 * * *` | Drops the expired remembered devices ("mantieni l'accesso"). |
| `app.plan.window-cron` | `0 10 3 * * *` | Moves forward the window of the plans made of schedules (`SchedulePlanWindow`, since 2026-10-09): every open plan written less than three weeks ahead gets its sessions up to four weeks from today, in slices of 500 plans, one transaction per plan, within the two-minute budget of the nightly jobs. Never calls the model. An open-ended («Sempre») plan with sessions and none done in the last three weeks is closed here, with its sessions still to do. The log says `Schedule plan windows: N plan(s) looked at, M session(s) written`; a `Schedule plan window failed for plan <id>` is retried the next night. The same step runs when an athlete opens the home, for that athlete only. **Keep it between midnight and 10:59 in Rome** (22/11): it picks the plans with Rome's date, which is right for athletes in every zone only while no zone is already on the next day; at 23:00 a plan in Tokyo would skip a night (`TheNightWindowSeesEveryZoneTest` checks the default only). |

Through the day, on a fixed delay rather than a clock: the import queue (`app.import.poll-interval-ms`,
5 s) and its watchdog (`app.import.watchdog-interval-ms`, 2 min), the end of every session of an account that is no
longer active - suspended by hand, or deleted from another device (`SessionTerminator`, every
minute), and **the gym workouts left open** (`app.workout.forgotten-sweep-ms`, 10 min, since
2026-09-25, S-080): one idle for two hours since its last ticked set closes there, one with no set
ticked is deleted. It never calls the model. The log says `Workout session <id> closed by itself`
or `... deleted: open for two hours with no set ticked`; a `Could not close forgotten workout` is
retried at the next sweep, and a run of them is worth reading. V118 (the column behind it) stamps
"now" on the ticked sets of workouts open during the deploy, so nobody training through it is
closed at their start time.

These share one thread, one after the other. **Since 2026-12-25 the three rounds that call the model**
(`app.day-bookends.every`, `app.coach-nudges.every`, `app.notes.to-you-every`) run on three threads of their own, `coach-round-N`
in the log: a slow provider delays its own round and no longer the imports.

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
single row on the way in, because the week's totals are the distance summed and the days counted over
this table, and a duplicated session is twice the distance in everything downstream: the
acute:chronic ratio, the readiness ring, and the seven-day block in every coach prompt.

Nothing to configure. Two things worth knowing when reading the data:

- Every recording folded into a row is one row of `activity_sources` (provider, its id, what it
  said), with no limit on how many: a watch, the phone and the app can all be the same workout.
  The leftover from before V88, `activities.merged_external_id`, is read by nothing since 19/10 and dropped by V167 (scan S-021, S-164).
- Only recordings of the *same* workout are merged. Since 20/11 that is **the same discipline starting less than an hour
  apart**, always, whatever the duration, the distance or the source (two recordings of one external source become one
  row, the second without an observation). Two app sessions, two hand-written entries or two photos stay two, and two
  workouts of one sport an hour or more apart are never folded together. Duplicates stored before 20/11 are not
  touched: a re-sent workout is recognised by its id before any merge. Merges are logged: `Merged an incoming MANUAL workout into activity <id> for user <id>`.
- **Except a schedule run with «Esegui» and its watch** (since 2026-10-10). A gym, Hyrox, OCR or
  CrossFit session finished in the app joins the watch or phone recording of it even when the
  device names it another sport (gym, generic training, "other", CrossFit; Hyrox also running, OCR also
  running and trail: `SportType.recordedAs`), if they start within thirty minutes and share at least half
  of the longer recording. The merged row takes the schedule's sport and name; its `activity_sources`
  rows keep what each device said, so `activities.sport_type` and the observations can legitimately
  differ. When a merge or a rebuild changes the sport, the planned session the workout closes is
  re-evaluated (`ActivitySportChanged`). Nothing to configure, no migration. Duplicates of this kind
  stored before the release stay: same as below, the athlete deletes the extra one.
- **Except a trail from the app and the phone's run** (since 2026-10-26). Apple Health and Health Connect have no trail
  type, so a trail recorded by the phone or the watch arrives as running. A session from the app (live or with blocks)
  joins a device recording whose sport is another name for its own (`SportType.recordedAs`: trail is also running),
  with the live-session rule (twenty minutes, half of the shorter in common); the row stays a trail and takes the
  device's metres. Two devices stay at the identical sport. Duplicates stored before stay: the athlete deletes the
  phone's «Corsa», and the next sync either does not send it again or folds it into the trail.
- **Except one phone, which is many apps** (since 2026-09-25). Two sessions from the same
  `HEALTH_CONNECT` or `HEALTHKIT` are one workout when they also overlap for 80% of the shorter one —
  Garmin Connect and another fitness app writing the same run. The second gets no `activity_sources` row
  (one per provider per workout, V89) and only fills gaps; it is logged as `Folded a second
  HEALTH_CONNECT recording into activity <id> for user <id>: one phone, two apps`, once, and then
  silently at every sync that brings nothing new. No migration, nothing to configure.
- A weekly target of "three runs" is measured over the **days** the athlete ran, not the rows in
  `activities`, so two runs on a Tuesday are one session against the plan and two entries in the
  history. Both weekly queries do this and `WeeklySessionsAreDaysTest` keeps them in step.

Historical duplicates already in the table are **not** cleaned up by this — it only prevents new
ones. An athlete who sees a week overstated has to delete the extra activity from their history.

**The phone's duplicates stored before 2026-09-25: a decision for Luca.** Not counted yet: the count
needs a read of the production database that the session writing this could not make (the Railway
agent was out of calls, and the credentials do not go through a chat). The query below is read-only,
returns one number per athlete and nothing else - no id, no date, no figure - and was checked on a
test database: the second app's copy counts, two real runs on one day do not, an activity imported from another
service does not.

```sql
BEGIN TRANSACTION READ ONLY;
WITH doppioni AS (
  SELECT DISTINCT b.user_id, b.id
    FROM activities b
    JOIN activities a
      ON a.user_id = b.user_id AND a.id <> b.id
     AND a.sport_type = b.sport_type
     AND abs(extract(epoch FROM a.start_time - b.start_time)) <= 1200
   WHERE upper(b.source) IN ('HEALTH_CONNECT', 'HEALTHKIT')
     AND (upper(a.source) = upper(b.source)
          OR EXISTS (SELECT 1 FROM activity_sources s
                      WHERE s.user_id = a.user_id AND s.activity_id = a.id
                        AND s.provider = upper(b.source)))
     -- fra due righe del telefono, il doppione e' la seconda
     AND NOT (upper(a.source) = upper(b.source) AND (a.start_time, a.id) > (b.start_time, b.id))
     AND a.duration_s > 0 AND b.duration_s > 0
     AND extract(epoch FROM least(a.start_time + make_interval(secs => a.duration_s),
                                  b.start_time + make_interval(secs => b.duration_s))
                          - greatest(a.start_time, b.start_time))
         >= 0.8 * least(a.duration_s, b.duration_s)
     AND abs(a.duration_s - b.duration_s) <= greatest(300, 0.25 * greatest(a.duration_s, b.duration_s))
     AND (a.distance_m IS NULL OR b.distance_m IS NULL OR a.distance_m <= 0 OR b.distance_m <= 0
          OR abs(a.distance_m - b.distance_m) <= greatest(500, 0.15 * greatest(a.distance_m, b.distance_m)))
)
SELECT row_number() OVER (ORDER BY count(*) DESC) AS atleta, count(*) AS doppioni
  FROM doppioni GROUP BY user_id ORDER BY doppioni DESC;
ROLLBACK;
```

The proposed clean-up, if the number is not zero - **deleting data is Luca's decision, not a step
to run**:

1. **Through the application, not with a `DELETE`.** Deleting one of these rows by hand skips
   `ActivityRemovedEvent`: the planned session it ticked off would stay `DONE`, and the dashboard
   cache would keep counting it. `ActivityService.delete` does both, and the gym session behind it.
2. **Delete the duplicate, not the original**: the row the query returns (`b`, the later of two
   phone rows, or the phone row beside one from another source). What it alone knew - the power from the
   second app - comes back by itself at the next sync, as long as the session is still inside the
   phone's thirty days: it is no longer "already seen", and the new rule folds it into the original.
3. With a handful of athletes, the simplest path is telling them which days to delete from their
   history. With more, a one-off operator job that calls `ActivityService.delete` for those ids,
   written and tested like any change - never a Flyway migration, which is forever and cannot
   publish an event.

### Notes written from what the athlete types

`SelfReportNotes` reads three surfaces for facts worth keeping — a chat message, the check-up's
free-text box, and the notes written during a workout (read once, when it is finished). Nothing to
configure. Two operational facts:

- The call is written to the ledger as `notes:self-report`, in a lane of its own with its own
  ceiling, `AI_DAILY_NOTE_READ_CAP` (30 per athlete per window), and the platform cap on top. It
  does not spend the athlete's twenty-five questions: counted there it made every chat message cost
  two (scan S-053). It was once written as `embed:self-report`, uncapped, and that was a hole (audit
  C-1); rows with that name in an old ledger are from before.
- It runs asynchronously on the shared call pool, and takes a slot **before** it reserves, so a busy
  moment writes no row. Under load the log says `Did not read the <surface> of user <id> for notes:
  no call slot free`; at the ceiling it says `... for notes: DAILY_CAP_REACHED`. The athlete's own
  text is saved either way; only the derived note is skipped.
- **The check-up's words are read only when they change** (26/09, taglio 7). Saving the same words again
  - a corrected rating, a double tap, a second tab - reads nothing (`DailyCheckInRepository.writeFeedback`
  changes no row). So a reading skipped for a busy slot or the ceiling is **not** retried by saving the
  same check-up again; new words are, and so is anything the athlete writes elsewhere. Nothing to
  configure, no migration.

Migration `V72` widens the `ai_memory` source constraint to accept `SELF_REPORT`. Requires a restart
to apply, like every migration here.

### Every dashboard card is rewritten after a prompt change, by itself

Dashboard advice is not written by a job — the page writes it when the stored fingerprint no longer
matches the athlete's facts. **A prompt change moves no fact**, so new prompts used to reach
production and appear to do nothing: every card still matched. There was a manual lever for that
case, `ADVICE_GENERATION`, raised by hand; it was forgotten twice, so **there is nothing to raise
any more.** The prompt's own text is part of the key (`PROMPT_FINGERPRINT`), so a deploy that
rewords an instruction retires every sentence the previous one wrote, and each card is rewritten the
next time its athlete opens the dashboard. Not the food card on `/diet`: it is about one day of eating,
and for it only the day turning (or a mark) decides, not the fingerprint - it is rewritten the next morning.

Nothing to do, and nothing to remember. A deploy that does not touch the prompt text — a rename, a
refactor, a comment — leaves the fingerprint where it was and rewrites nothing.

Operationally: expect one completion per advice-writing card per athlete who visits after the
deploy, and nothing at all for athletes who do not. The per-box daily write cap still applies, so an
athlete who has already used up a card's rewrites today keeps the old sentence until tomorrow.

Single instance only. With two, both would generate the same observations; that is the point at
which a scheduler lock (ShedLock) becomes necessary. It is one of **three** independent reasons this
deployment runs a single instance — the other two are the AI caps and the in-memory HTTP session,
both in §12.

---

## 9. Gli allenamenti importati dal servizio esterno

Il collegamento è uscito il 19/10 (DECISIONI 2026-10-19 (9); le sue tabelle le toglie V167, §6). **Gli allenamenti che aveva
importato non ci sono più**: li ha cancellati all'avvio la v1.13.26, il 14/11 (DECISIONI 2026-11-13 (27)), con le loro fonti,
i giri e i grafici. Il registro di Railway del 14/11 dice 3 atleti e 43 righe tolte, nessun errore; al secondo avvio non
restava niente. Uno che anche un'altra fonte aveva visto è rimasto, ricostruito da quella; uno in cui un `.FIT` o una seduta
dell'app erano stati fusi prima del 21/09 se n'è andato intero, e quel `.FIT` non si ricarica (l'app lo riconosce come già
caricato). Tornare indietro si può solo dalla copia del database fatta prima di quel deploy (§4). La classe che li cancellava
è uscita con il rilascio dopo, il 14/11. Niente da fare su Railway. L'applicazione registrata sul sito del servizio si può
cancellare; era già inattiva (scan S-240).

---

## 9ter. The coach's advice rewrites itself once after a prompt change

The dashboard advice is stored in `dashboard_comments` and keyed, among other things, by a
fingerprint of the prompt text (`PROMPT_FINGERPRINT`). A deploy that changes the coach's
instructions changes that fingerprint, so every stored sentence stops matching and is rewritten —
**one model call per box per athlete, and only for athletes who open the home**. Two boxes since 2026-11-30
(the advice under the ring and the last session): the gym schedules' comment is gone, the volume card never
writes, and the food card is about one day, so a prompt change does not rewrite it - the day turning does.
An active athlete costs two completions once, then nothing until their own facts move. **The release of
2026-11-30 (DECISIONI 2026-11-30 (12)) is one of these**: removing the schedules' comment moved the fingerprint.
Rows with `box = 'plans'` stay in `dashboard_comments` until the account is deleted and are never read
(`DashboardBox.fromId` skips them); in read-only, to count them: `SELECT count(*) FROM dashboard_comments WHERE box = 'plans';`.

Nothing to do about it; it is the intended effect and the same cost the old hand-raised constant
had. It is written down because the shape of the spend after such a deploy is a burst and not a
leak, and the ledger (`ai_calls`) will show it. A deploy that does *not* touch the prompt text costs nothing:
renames, refactors and comments leave the fingerprint where it was.

**2026-11-02 (DECISIONI 2026-11-02 (27)).** The marked dates' instructions and the goals block entered the fingerprint
(a race already run settles its target; the next race ahead), so the release that carries them rewrites the home comments
once, for every athlete who opens the home: the expected burst, three completions per active athlete, then nothing.

## 9bis. Native health pilot (Apple Salute / Health Connect)

`app.health.enabled` is `false` in `application.properties`. **On in production since 2026-10-19** (DECISIONI 2026-10-19 (11);
`HEALTH_SYNC_ENABLED` on Railway until 2026-10-23, `application-prod.properties` since): turned on
for the TestFlight testers before the signed-device checks were run, by Luca's decision. The plan below was to enable it only on staging after the Java and native CI
and the signed-device checks in [docs/prodotto/APP-MOBILE.md](docs/prodotto/APP-MOBILE.md), then restart. The migrations run
whether or not the flag is on: V87 creates `health_daily_steps`; V88 creates `activity_sources` and
backfills one normalised observation for every existing activity; V89 enforces one observation per
activity and provider; V90 creates the shared rate-limit table; V91 gives that table a foreign key
to `users` and creates `health_consents`; V92 adds `last_read_at` to `health_consents`; V93
creates `health_sleep_nights`; V94 widens the consent-scope constraint on `health_consents` to
accept `'sleep'`.

**The day's calories (2026-10-20) need a new app.** Compiled on both sides and uploaded to TestFlight on 2026-10-20:
build 49 (the `mobile` workflow on `ff92e7b5`), then build 50 on `90a289b7`, the same native code. The first attempt of
build 50 was cancelled by GitHub before any step ran («The job was not acquired by Runner of type hosted», no macOS
runner free for fifteen minutes): a re-run of the failed jobs is the fix, nothing in the repository. That evening Railway
did not deploy `90a289b7` at all - no status on the commit, not even pending - and the next push to `main` is what
picked it up; if a push shows no «Myono - Myono» status within five minutes, deploy the latest commit by hand on Railway.
Build 51 or later is needed on both phones for the calories to have their own confirmation, like steps and sleep (the
evening of 2026-10-20, `readEnergy`); builds 49 and 50 ask for them together with the steps, and keep working. The Android pilot
was not published, because the four signing
secrets (`‹NOME_DI_PRIMA›_KEYSTORE_*`, `‹NOME_DI_PRIMA›_KEY_*`, [APP-MOBILE.md](docs/prodotto/APP-MOBILE.md)) are not set in the
repository - the job stops at once and says so. Until a tester installs the new build, the home shows what it showed
before: Luca's capture at 16:31 the same day, «Bruciate in allenamento 0 kcal» with 4587 steps, is the old app. The server
side (V168, the tile, the food monitor) works as soon as it is deployed, and with the installed apps it changes nothing:
they send steps only, and the tile keeps counting workouts. The new app reads the day's active and resting calories with
the steps (iOS: `activeEnergyBurned`, `basalEnergyBurned`; Android: `ActiveCaloriesBurnedRecord`,
`BasalMetabolicRateRecord`, with the new `READ_BASAL_METABOLIC_RATE` permission in the manifest), and a workout's
calories as the total on both (iOS 16+: active plus resting statistics instead of the deprecated `totalEnergyBurned`;
Android: `TotalCaloriesBurnedRecord`, new `READ_TOTAL_CALORIES_BURNED` permission). Play Console: the Health Connect
data declaration must list the two new data types (basal metabolic rate, total calories burned), or the release is
rejected. To check on the phones: on an iPhone, the home after a walk recorded by Apple
Health must show under the food box («Attive», since 30/12; «Bruciate oggi» until then) the same active calories that Health shows for the day; on Android, the permission
sheet must list «Metabolismo basale» and «Calorie totali bruciate», and the same walk must show the same calories as
on an iPhone, give or take what the two phones measure. A denied calorie permission is not an error: the steps still arrive.
`docs/DECISIONI.md` 2026-10-20 (2).

**Resting heart rate and HRV (2026-12-09, migration V278) need a new app, and the Swift and Kotlin have not been compiled
here.** The server side works on deploy, and the installed apps do not have `readHeartDays`: the page does not ask
for it, but «I tuoi consensi» offers the new switch to everybody, and with it on an installed app says «Battito: 0» until the
new one arrives. V278 creates `health_heart_days` (empty, no backfill) and widens the two `CHECK`s of
`health_consents.scope` and `phone_reads_off.what`; it runs alone at start-up, with the usual `lock_timeout`. Nothing to
configure: the nightly purge (`app.health.heart-purge-cron`, default 03:27) keeps twelve months like steps and sleep. Before
publishing the app: (1) the `mobile` workflow compiles both sides; (2) Play Console: the Health Connect data declaration must
add **resting heart rate** and **heart rate variability**, or the release is rejected; App Store: nothing new to declare
(HealthKit is already on, and the permission text names the two values); (3) on an iPhone with an Apple Watch and on an
Android with a watch that writes to Health Connect, «Sincronizza» must ask for the two new types once (the first time, in the
same sheet as the others), and Sincronizzazioni must say «Battito: N» (the days read). The privacy notice is 1.42: shown, nobody has
to sign again. `docs/DECISIONI.md` 2026-12-09 (5).

**The heart news on the home (2026-12-09, migration V279).** V279 adds `users.phone_reads_seen` (`SMALLINT NOT NULL DEFAULT
0`, instant on PostgreSQL) and sets it to 2 for whoever chose the phone reads in the setup since v1.25.83; one `UPDATE` on
`users`, small. From the deploy on, every athlete past the setup gets a pop-up on the home that does not close until they open
«I tuoi consensi». Nothing to configure. To ask everybody again for a future reading, raise
`UserAccount.PHONE_READS_NOW` in the release that adds it. `docs/DECISIONI.md` 2026-12-09 (7).

**The GPS of a run with the screen locked (lot 5, 2026-10-15) needs a new app, and the Swift has not been compiled.**
Nothing on the server changes and nothing needs configuring: the installed apps keep the page's GPS (screen on) until the
new one is installed. Before publishing it: (1) the `mobile` workflow compiles both sides (the Kotlin compiled here against
Android 14's classes; the Swift was written without a compiler); (2) on one Android and one iPhone, a run of ten minutes
with the screen locked for five of them and the music app in front for two: the distance must match a watch's within the
usual margin, the «Myono · Corsa in corso» notification (Android) or the blue indicator (iPhone) must be on during the run
and gone after Save; (3) Play Console: the foreground-service declaration for `FOREGROUND_SERVICE_LOCATION` (fitness
tracking of a run the user started, with a short video), or the release is rejected; App Store: the review note for
`UIBackgroundModes` `location`. A phone maker that kills foreground services to save battery (some Xiaomi, Huawei,
Samsung settings) can still stop it: the page then reopens the run paused at the last moment seen, as before.
`docs/DECISIONI.md` 2026-10-15 (1).

**Laps from the phone (2026-09-25) need a new app, and the native code has not been compiled yet.**
Deploying this repository adds V121 (a nullable `source` column on `activity_laps`: an `ALTER TABLE
... ADD COLUMN` without default, no rewrite, no backfill) and the server side; the laps arrive only
from a pilot built after it. The Kotlin and Swift for them were written where neither compiler was
available: before publishing a pilot, the `mobile` workflow must compile both, and one workout with
laps per platform must be seen on its activity page. Until then nothing changes for anyone: the
installed apps send no laps. Details in [docs/prodotto/APP-MOBILE.md](docs/prodotto/APP-MOBILE.md),
Workouts, point 7.

**The four palettes (2026-09-29) map every stored accent to the default.** V122 replaces the CHECK on `users.preferred_accent` with the four ids
(`atomic`, `lime`, `blueberry`, `chrome`), sets every row that still holds one of the old seven (`pink`, `green`, `orange`, `tiffany`,
`volt`, `ice`, `mono`) to `atomic`, aligns `preferred_theme` with the palette (two palettes are light, two dark), and changes the column
default. It is a constraint swap and an UPDATE over `users` - one row per athlete, seconds - and it cannot be undone row by row: an athlete
who had picked green sees the default the next time. Nothing to do on Railway; worth knowing if somebody asks where their colour went.

**Pink is back as the default (2026-09-29, V123).** The CHECK on `users.preferred_accent` allows five ids (`pink`, `atomic`, `lime`,
`blueberry`, `chrome`), every row holding `atomic` goes to `pink` (V122 had set all old rows to `atomic`, so nobody chose it on purpose),
and the column default is `pink`. A constraint swap and an UPDATE over `users`, seconds; nothing to do on Railway.

**Dark palettes only (2026-09-29, V124).** The CHECK on `users.preferred_accent` allows `pink`, `atomic`, `chrome`, `neon`, `tiffany`;
rows with `lime` go to `neon`, rows with `blueberry` go to `pink`, and `preferred_theme` becomes `dark` for everybody. A constraint swap
and two UPDATEs over `users`, seconds; cannot be undone row by row. Nothing to do on Railway.

**«Memorizza per prossime sedute» (2026-09-29, V125).** Two boolean columns with a constant default: `workout_exercise_notes.keep_in_plan`
and `workout_set_logs.added_during_session`. Metadata only on PostgreSQL 16, no table rewrite, seconds. Nothing to do on Railway. The
end-of-workout question «Li tieni nella scheda?» is gone, and with it every read of `workout_sessions.adoption_answered`: the column stays
(the old container still maps it during the deploy) and can be dropped by a later migration, once this one is in production. *(Dropped by
V127, 03/10, below.)*

**«Stile di vita e orari» (2026-09-30, V126).** Two new tables, empty at deploy: `athlete_lifestyle` (one row per athlete who saves the
page: the mode and the typical week) and `athlete_lifestyle_weeks` (one row per week with saved hours, each with its own grid; rows
written on 30/09 before the evening change may have no grid, and then read as the typical week). A grid is 84 characters. Both go with the account (`ON DELETE CASCADE`) and stay on «ricomincia da capo», like the
disciplines. Growth: at most 53 rows per athlete a year. Creating two empty tables takes milliseconds; nothing to do on Railway. The old
container ignores them during the deploy. Both are in `scripts/export-athlete.sql` since 02/10: until then an access request
would have left them out (`AnAthletesDataLeavesWholeIT` was red on `main` from the V126 commit).

**`workout_sessions.adoption_answered` goes (2026-10-03, V127).** The second half of V125: a `DROP COLUMN`, which on PostgreSQL removes
the column from the catalogue without rewriting the table - an instant, under the table lock that `lock_timeout = '5s'` bounds. **It
needs V125 in production first**, because a container older than V125 still maps the column and would fail on its first read of
`workout_sessions` once it is gone; V125 has been on `main` since 29/09 and V126 shipped after it. To be sure before deploying:
`SELECT version FROM flyway_schema_history WHERE version = '125' AND success;` must return a row. Nothing to do on Railway otherwise, and
it cannot be undone (the column only ever said whether a question that no longer exists had been answered). The athlete export reads
the whole row and follows by itself. `users.preferred_theme` does not go yet: two releases, `docs/lavoro/DA-FARE.md` §24.

**A plan stands on its own (2026-10-03, V128).** `macro_cycles.goal` becomes nullable (a plan without a race the
generator counts), four columns arrive (`title`, `purposes` with a default `'RACE'` and a `CHECK` on six names,
`discipline`, `sport_name`), the status `MERGED` joins the `CHECK`, and the partial index that allowed one open plan per
athlete (`uq_macro_cycles_one_active`) is replaced by one that allows one open **race block** per athlete
(`uq_macro_cycles_one_active_race`): several open plans, one of them at most with a race. A new table, `plan_events`
(which dates a plan prepares), goes with the plan, the date and the account (`ON DELETE CASCADE` on all three), is in
«ricomincia da capo» and in `scripts/export-athlete.sql`; at most 20 rows per plan and 6 open plans per athlete, by code.
The migration links the existing race blocks to their race where it is still on the calendar (same day, race or test).
All of it is metadata or a small table: seconds. The old container keeps working during the deploy (it never writes a
null goal, and the new index is narrower than the old one). Nothing to do on Railway, and nothing new costs model
calls: plans without a race fill their weeks through «Proponi la settimana», with its usual limits *(no longer: since
2026-10-03 every plan writes its weeks in Java, and «Proponi la settimana» is gone since 2026-10-09, L7)*.

**Every plan writes all its weeks when it is created (2026-10-03, no migration).** Creating a plan now writes its
sessions into `planned_sessions` for every week up to its end - at most 52 weeks, a few hundred rows per plan, in one
`saveAll` - and «Sostituisci il piano» deletes the replaced block's sessions still to come. Nothing calls the model: the
weeks are computed in Java (`PlanWriter`, `ProgrammeWriter`). `PLAN_GENERATOR_ENABLED=false` still turns it all off: no
plan writes sessions, and ~~the plan page offers «Proponi la settimana» again~~ since 2026-10-09 (L7) nothing takes their
place: the plan page shows what the plan is for and its dates. Nothing to do on Railway.

**Four purposes, one at a time (2026-10-03, V130).** The plan purposes go from six to four: rows written between V128
and V130 are rewritten (`IMPROVE_DISCIPLINE` becomes `IMPROVE_SPORT`; `GENERAL` is dropped, and a plan that had only
that becomes `ACTIVITY_RETURN`), and the `CHECK` on `macro_cycles.purposes` accepts the four names. A few rows at most:
seconds. During the deploy the old container could still try to save «Allenamento generico» or «Migliorare in una
disciplina» and get an error for that one request: nobody but the testers has seen those choices, and only for hours.
Nothing to do on Railway. To check it ran: `SELECT count(*) FROM macro_cycles WHERE purposes ~ 'GENERAL|IMPROVE_DISCIPLINE';`
must return 0.

**The Android container must be rebuilt for sleep to work at all.** `READ_SLEEP` was missing from
the plugin manifest, and Health Connect never grants a permission an app does not declare, so every
sleep read on Android failed silently — the page swallows a sleep failure on purpose, so that steps
and workouts still land. It is a container change, not a server one: deploying this repository does
nothing for it, and the currently installed APK will keep returning no nights however many times the
athlete presses Sync. Publish a new pilot APK (the `mobile` workflow, run by hand from `main` with **android** ticked)
before telling anyone sleep is available on Android.

**What the athletes have installed is still the 21/09 build, and none of the container fixes since
are in it** (read 2026-10-03, scan round 10). The only releases on GitHub are `android-debug` and
`ios-unsigned`, both from commit `b8775c8` of 2026-09-21, and the `mobile` workflow has not run from
`main` since: so the APK on the pilots' phones is still the **debug** build (S-030: its WebView
storage, session cookie included, can be read over ADB), without the transfer rules (S-031), the
`mailto:` links (S-033), the Android half of S-035, the WebView minimum (S-123) and `READ_SLEEP`; the
`.ipa` predates S-035, S-095, S-124 and S-125. They are corrected in `mobile/scripts/prepare.mjs`
and the plugin, and they reach a phone only with a run of the workflow by hand from `main` (the
S-030 row of §6.3bis comes first). Until then, "corrected" in the scan register means "in the
sources".

**The pilot APK is built as a signed release since 2026-09-24** (scan S-030; it was the debug build,
whose WebView storage - session cookie included - can be read over ADB). The workflow signs it only
in its publishing job, with the four repository secrets listed in §6.3bis; **without them it stops
and publishes nothing**, on purpose. It publishes only from `main` (scan S-122). The link moved from
the `android-debug` release to `android-pilot/myono-pilot.apk`, the old release is deleted by the
first run, and **whoever has the debug pilot uninstalls it before installing this one**: Android
does not install an app over one signed with a different key. Full procedure in
[docs/prodotto/APP-MOBILE.md](docs/prodotto/APP-MOBILE.md), "Release build and signing".

**On an iPhone, check once that the bridge on screen is ours** (scan S-035 iOS side and S-124,
reopened in round 10 and corrected on 2026-10-03). Capacitor 8's `SceneDelegate` builds the root
controller itself and replaced the one the storyboard named, so `MyonoBridgeViewController` - which
mutes `CapacitorCookies`/`CapacitorHttp` and keeps the cookies out of backups - never ran;
`prepare.mjs` now replaces that line too, and `mobile/tests/native-projects.test.mjs` reads it. None
of it has been compiled or run on a phone. On the first `.ipa` built after it (re-signed with a free
Apple ID is enough: HealthKit is not involved):

1. Sign in with «mantieni l'accesso» ticked, so that a persistent cookie exists.
2. **With a Mac**: run it from Xcode on the iPhone, *Debug View Hierarchy*: the root controller is
   `App.MyonoBridgeViewController`, not `CAPBridgeViewController`. Paused in the debugger,
   `po try FileManager.default.urls(for: .libraryDirectory, in: .userDomainMask)[0].appendingPathComponent("Cookies").resourceValues(forKeys: [.isExcludedFromBackupKey]).isExcludedFromBackup`
   prints `Optional(true)`; the same for `WebKit`.
3. **Without a Mac**: an unencrypted local backup of the iPhone (Finder/iTunes, or `idevicebackup2
   backup` from libimobiledevice on Linux), then look inside it at the `AppDomain-app.myono.mobile` (`AppDomain-app.‹nome-di-prima›.mobile` for build 55)
   domain (`idevicebackup2 unback`, or any backup browser): **no file under `Library/Cookies/` or
   `Library/WebKit/`**. Both fixes are in the same method of our controller, so cookies found there
   mean the stock controller is on screen and the cookie plugins are callable too.

Either way, a failure means the template changed under `prepare.mjs`: do not publish that `.ipa`.

**A phone whose Android System WebView is older than 120 opens the offline page**, which now says
to update it (scan S-123): below that version Capacitor injects its bridge into the HTML stream and
our pages would run without the server's CSP. It is a container setting, so it reaches the athletes
with the next pilot, not with a deploy of this repository.

**V94 is the fix for a live 500 and needs no operator action beyond deploying it.** V91 wrote
`CHECK (scope IN ('steps', 'workouts'))` when there were two sources; the single confirmation now
writes three scopes in one transaction, so `POST /api/health/consent` failed on the third, no row
survived, and the health card stayed on "never read" with every Sync ending in the generic
connection message. V94 drops and re-adds that constraint with `'sleep'` in it — V91 is applied and
therefore immutable, so the widening has to come from here. Two `ALTER TABLE` statements on a table
that holds at most three rows per athlete; no backfill, no data touched. **Once deployed, the
athletes who hit the 500 need nothing done for them**: they never got a consent row, so the next
time they confirm on the card it is written normally.

**V93 needs no operator action either.** One empty table with the same shape as
`health_daily_steps` — a row per athlete, provider and night, cleared by the account reset and by
the card's own delete button. Nothing backfills it: sleep arrives only when an athlete asks for a
reading.

**V92 needs no operator action and adds no configuration.** It is one nullable column on a table
that holds at most two rows per athlete. The column is what the card prints ("last read 21/09
14:32") and what the sync-on-open compares against, so a null there simply means the next time the
athlete opens the application inside the container it reads once. No backfill: never-read is exactly
what an existing consent row without it means.

> **These were V85–V89 on the feature branch and are V87–V91 on `main`.** The branch was cut before
> `V85__plan_summary.sql` and `V86__exercise_added_during_the_session.sql` existed, so merging put
> two files at each of those two numbers — and Flyway refuses to start at all when it finds a
> duplicate version, which makes it a deploy that comes up dead rather than a deploy with a bad
> table. Renumbered on the way in; the two `main` migrations were already applied in production and
> an applied migration is immutable, so they are the ones that stay. **If you ran the old numbers on
> a local database**, that database now has V85/V86 rows belonging to the health tables: drop it and
> let it rebuild, or delete those two rows from `flyway_schema_history` along with the tables they
> created. Production never saw them.

**Watch V88 on a populated database.** It backfills a row per existing activity and builds three
tenant/provider indexes plus a `(user_id, id)` constraint on `activities`. Nothing about it is
clever; it is simply proportional to the history already stored, so put it in the maintenance
window estimate rather than assuming it is instant. It does not enable native reads and does not
change the shape of any existing query: `activities` stays the projection everything reads.

Turning the flag off hides the card and closes the API; it does not delete anything already
imported. Erasure stays with the athlete - «Elimina i dati importati» on `/connections`, a form that works with
the pilot off too - with the data reset and with account deletion. Do not edit an applied migration.

**What the athlete sees on the web.** The same pages are served to the browser and to the
container. Sections that need the phone's health store say *available in the app* rather than
offering controls that reach no bridge, decided on the server from the container's User-Agent
marker. Imports already made stay readable and erasable from the browser.

**Consent is recorded, not just ticked.** `health_consents` keeps one row per athlete and scope with the
moment it was given — article 7(1) asks the controller to be able to demonstrate consent, and these are
article 9 data — and since taglio 9 (2026-09-27) that row, to the text of today, is the gate of every read:
without it `POST /api/health/context` and every upload answer `409 CONSENT`. Erasing deletes the rows first.

**Bounds, and what they cost.** Step uploads: 4 KiB and seven daily aggregates. Sleep and heart days: 96 KiB
(since 16/12: the night's stages went over 4 KiB, and every sync stopped at a 413 on `/api/health/sleep`). Workout uploads:
64 KiB and 100 summaries inside a server-issued 30-day window; a native read may return 500 and the
browser splits them. The API has no history reads since 2026-09-27 (T9-D7: `GET /api/health/steps`,
`/sleep` and `DELETE /api/health/imports` are gone, nothing called them); the page shows the last fourteen
rows of each. PostgreSQL holds a per-account budget
shared by every replica: six workout requests and twelve other health requests a minute. An account
keeps at most **5,000 workout summaries per provider** — a ceiling a phone cannot reach, there for a
client that is not the app. Expired rate-limit windows are dropped nightly at 03:45
(`app.health.limits-purge-cron`) rather than during each request.

Keep request-body logging off: no health payload and no ticket belongs in an operational log. The
`SECURITY` log and the ordinary counters carry everything needed to see abuse without them.

---

**Un allenamento che non arriva dal telefono si legge nel log** (30/11). Ogni invio degli allenamenti lascia una riga:
`Phone workouts for user … from HEALTHKIT: 5 received, 0 new, 0 merged, 5 already here; the newest ended 2850 min ago`.
Se l'ultimo è di giorni fa, il telefono non l'ha avuto da Salute o da Health Connect (l'app che l'ha registrato non l'ha
ancora scritto lì, o il permesso di lettura manca); se è di pochi minuti fa ed è «already here» o «merged», l'ha preso il
server e va cercato fra le attività unite. Si filtra su Railway con `Phone workouts` e l'id dell'atleta. Nato dalla corsa
col Garmin di Davide del 30/11: Strava e Salute la vedevano, la Home no, e i tre invii accettati non dicevano se c'era.

## 10. Production security checks

Before opening public registration, verify from the deployed environment rather than only from source:

- **The login throttle cannot be sidestepped with a forwarded-address header.** The application
  drops the RFC 7239 `Forwarded` header and keeps only the last hop of `X-Forwarded-For` (security
  audit of September 2026, A-2). This assumes the edge proxy appends the client's address as the
  last element, which Railway's does; confirm it on the deployed instance rather than trusting the
  assumption: send seven sign-in attempts for one address, each with a different
  `Forwarded: for=…` and `X-Forwarded-For: …` value, and expect a 429 by the sixth. If a 429 never
  comes, the edge is not appending and the assumption is wrong — say so here before anything else.
  **Behind Cloudflare (§10ter)** the last hop is Cloudflare's, and the address comes from `CF-Connecting-IP`, only on a request
  that carries the secret of `APP_ORIGIN_AUTH_SECRET` (`OriginGate`). Two checks then: the same seven attempts through
  `www.myono.it`, with a different `CF-Connecting-IP` on each, still give a 429 by the sixth (Cloudflare overwrites that header
  with the real address); and the `Login failed ip=…` line of a wrong sign-in names your own address, not one of Cloudflare's
  (§10ter, step 7) - a 429 alone does not tell a working gate from a broken one.
- **The host of a redirect is ours, whatever the request says** (scan S-111). `X-Forwarded-Host`
  counts only when every value in it is a host of `app.public-base-url` (two since 12/11), and `X-Forwarded-Port`
  never does. Railway sets `X-Forwarded-Host` itself, with the original host (its "Specs & Limits"
  page); what nobody documents is whether it overwrites one the client sent, or whether the `Host`
  header the container receives is the public one - which is why the header is checked against the
  configuration rather than dropped. **`app.public-base-url` must therefore be set in production**, and it is
  (`application-prod.properties`):
  without it no forwarded host is believed, and the redirects rest on the `Host` header alone. To
  confirm on the deployed instance: `curl -sI -H 'X-Forwarded-Host: example.invalid'
  https://www.myono.it/dashboard` must answer with a `Location` on `www.myono.it`, never on
  `example.invalid`.


- TLS is valid and HTTP redirects to HTTPS where applicable;
- session cookie is Secure + HttpOnly + SameSite as expected;
- CSP, HSTS, referrer policy and permissions policy are present;
- PostgreSQL is not internet-exposed;
- of Actuator only the three health pages answer, with the status and nothing else (`TheHealthPageSaysOnlyUpIT`);
- `server.error.include-stacktrace=never` remains effective;
- real secrets are only in the platform secret/configuration system;
- `.env` remains git-ignored;
- login/registration/upload/AI throttles behave as configured;
- account deletion/reset require the expected authentication/password confirmation;
- each user can access only their own resources;
- upload validation and image re-encoding remain enabled.

---

## 10bis. The safety nets of 2026-11-14 (lotto B): what to watch

From the analysis of 14/11 (DECISIONI 2026-11-14 (10)), the limits that do not depend on Cloudflare. All of them are in
`docs/prodotto/LIMITI.md`. Nothing to set on Railway (the disk check and its `APP_DB_VOLUME_BYTES` left on 2026-11-15,
§6.3bis S-008). What the log
says, all without personal data:

- `BCrypt slot refused a request` (at most one a minute): the one password-hashing slot is contended. Hashing runs one
  at a time (`BoundedPasswordEncoder`, as in Fedelix), waits at most 2 s, and then the sign-in, the registration or the
  password change answer 503 with `Retry-After: 5`; a network has at most one hashing waiting. Often means sign-ins in
  parallel from many networks. **The sign-in limit per network is now 10 a minute** (`app.ratelimit.login-per-minute-per-ip`),
  plus buckets per IPv6 /48: a Railway variable that raises it should be removed. `Login rate limit exceeded` lines are
  one per bucket per window, not one per attempt.
- `Upload refused: … KB already in flight`, `Upload refused: the athlete has another one in flight`: the upload gate
  (`UploadGate`, before the CSRF check) keeps the spool on `/dev/shm` from filling. A multipart passes only with a live
  session of an athlete or a remembered device that the token table recognises (read only: the remember-me filter signs
  in after it), to the paths that take files, one per athlete, 56 MB in flight in all; a multipart without a
  `Content-Length` (a body in chunks, which a proxy may send) counts as the largest, 48 MB, so it passes but alone
  (`UploadGate.SPOOL_BUDGET_KB`, tied to the ~61 MB free that `UploadHygieneConfig` prints at start-up: if the spool or
  `UPLOAD_TMP_DIR` changes, it changes too).
- `Photo not read: the image decoders are busy`, `Week search shortened to 20000 nodes`: at most two photo decodings and
  one full week search at a time; past the wait a photo says «riprova», a week search is made short instead of refused.
- `AI platform calls/tokens past 80% of the 24h ceiling` and `… at the 24h ceiling … the coach is off for everybody`:
  the coach's fuse, once per threshold every 24 hours. `AI credito del fornitore finito`: OpenAI refuses every call for
  credit or spending limit; it does not pass by itself, the account is topped up.
- `Request budget: athlete … refused, past …` and, once an hour, `Request budget (refusing), last hour: most in flight …`
  (`AthleteRequestBudget`, measured since 15/11, **refusing since 22/11**): how many requests one athlete makes, together and
  over time, and the ones past a limit answered 429 with `Retry-After` (9 in flight, one under the database pool of ten - 12 until 25/12 - and 6 of them prepared ahead, 60 in ten
  seconds, 240 a minute, 900 writes an hour, 3,000 a day; `docs/prodotto/LIMITI.md` §3). In the week of measuring the busiest
  athlete reached 8, 4, 22, 47, 107 and 181, and nobody would have been refused. **A `refused` line for a real athlete in a
  normal session means a number is too low**: set `APP_REQUEST_BUDGET_REFUSE=false` on Railway (measuring only, no release),
  then the number is changed in the code. A `refused` line is written once per limit and window, so one athlete writes at
  most about eight a minute. `Request budget not measured` means the counter itself failed: the request went through, never
  refused.
- Tomcat waits 20 s for the bytes of a request (`connection-timeout`) and 20 s between two requests (`keep-alive-timeout`):
  a client still for 20 s in the middle of an upload loses the connection. 8192 connections, on purpose high.
- **V231** creates two indexes, on `workout_sessions (user_id, created_at)` and `activity_laps (user_id, source,
  created_at)`, for the counts that fill the disk: seconds, with its own `statement_timeout` of 10 minutes.
- **After V230 and this release**, going back to a version up to v1.13.26 is not possible (they map the old column);
  going back to v1.13.27 works, but the sessions of anonymous visitors and the CSRF token change shape again.

## 10ter. Cloudflare davanti a `www.myono.it` (dal 21/11, DA-FARE §95)

Come Fedelix: Cloudflare davanti, Railway dietro, e l'app che risponde solo a chi passa da Cloudflare. Riletto il 21/11 da tre
revisioni indipendenti (codice, sistemista, sicurezza), e il piano qui sotto è quello corretto da loro.

### Cosa c'è già su Cloudflare (fatto il 21/11 dall'API, con il token «Claude myono.it» di Luca, che scade il 21/12)

- **La zona `myono.it`** nell'account di Fedelix, piano Free, **in attesa dei nameserver** (`destiny.ns.cloudflare.com` e
  `lou.ns.cloudflare.com`): finché Aruba non li cambia, non vale niente e non rompe niente. Una zona lasciata in attesa per
  settimane Cloudflare può cancellarla.
- **I record DNS**, letti da Aruba, **tutti grigi** (solo DNS, nessun proxy), `www` compreso: oggi la zona dice esattamente
  quello che dice Aruba. `www` diventa arancione solo al passo 4, quando il certificato di Cloudflare c'è (prima, chi arriva da
  Cloudflare vedrebbe un errore di certificato, e con l'HSTS dell'app non si aggira). La posta di Aruba (`mx`, `mail`, `pop3`,
  `smtp`, `imap`, `autoconfig`, `webmail`, l'MX, l'SPF, il DMARC) resta grigia sempre: arancione, si ferma. Tolti perché
  inutili o pericolosi: `localhost` (127.0.0.1: rendeva «stesso sito» qualunque servizio sul computer di chi visita), `ftp`
  (puntava a `www`), `_domainconnect` (serve solo con il DNS su Aruba), e come su Fedelix `admin` (la scorciatoia al
  pannello di Aruba) e i due SRV della chat XMPP di Aruba (Luca: *«ok togli»*). La webmail resta. **La scansione non vede tutto**: un DKIM di Aruba o un TXT di verifica con un nome non comune non ci sono.
- **Le impostazioni**, uguali a `fedelix.it`: SSL «Full» (non «Full (strict)», vedi sotto), HTTPS sempre, TLS minimo 1.2,
  offuscamento delle email spento (riscrive le pagine con uno script, che la CSP blocca), Bot Fight Mode spento (fermerebbe
  l'app sul telefono), HSTS di Cloudflare spento (lo manda l'app), Pseudo IPv4 spento (con lui `CF-Connecting-IP` di un IPv6
  diventa un 240.x.x.x, e il conto per /64 si perde). Livello di sicurezza «medium» e controllo del browser accesi come su
  Fedelix: dopo il passaggio si guardano gli eventi di sicurezza, perché una richiesta htmx o il telefono non risolvono una
  sfida.
- **Il limite** «Login e registrazione»: `/login` e `/register`, 20 richieste in 10 secondi per indirizzo, poi blocco per 10
  secondi. È la rete sotto ai limiti dell'app (10 al minuto per rete), che mordono prima.
- **La regola** «Myono production X-Origin-Auth»: su `www.myono.it` *imposta* (`set`, non `add`) `X-Origin-Auth` con un
  segreto di 64 caratteri, generato e scritto su Cloudflare senza passare da una chat. Si legge solo dal pannello (Rules →
  Transform Rules → la regola → il valore dell'intestazione).
- **Il widget Turnstile** «Myono prod» per `myono.it` e per il dominio di `www.‹nome-di-prima›.it` (la build 55 apre il dominio di prima), modalità Managed, chiave
  pubblica `0x4AAAAAAGL-TY-UsMFKtqbl` (in `application-prod.properties`). La chiave segreta è nel pannello (Turnstile → Myono prod) e
  va su Railway come `APP_TURNSTILE_SECRET`: da lì la registrazione mostra la verifica sopra «Crea account» e rifiuta un modulo
  senza un gettone buono, **prima** del conto della rete e del tetto della piattaforma, con la frase «Non siamo riusciti a
  completare la verifica di sicurezza. Riprova.»; se Cloudflare non risponde, la registrazione non passa. Le verifiche di una
  rete passano dal tetto dei suoi rifiuti (20 all'ora). **Dal 21/11 sera anche l'accesso** (`SignInCheck`): i primi dieci
  tentativi di una rete in un quarto d'ora (quelli passati dai limiti al minuto; un accesso riuscito restituisce il suo posto)
  passano come sempre; dall'undicesimo la pagina mostra la verifica sopra «Accedi» e un
  invio senza un gettone buono non arriva alla password (400, la stessa frase); oltre il trentesimo la rete aspetta il quarto
  d'ora (429, «Riprova fra un quarto d'ora»), accanto ai limiti al minuto di prima. Senza la chiave il gradino di mezzo non c'è,
  e restano i trenta. La CSP si apre a `challenges.cloudflare.com` sulla registrazione e sull'accesso, con i suoi inoltri
  (`PageContentSecurity`). Senza la chiave, tutto come prima. **Accesa il 21/11** (chiave su Railway, deploy della PR #152): il
  riquadro si spunta da solo nel browser del telefono e nell'app Android (provato da Luca). **Da guardare**: le righe `Turnstile
  refused N forms` nel registro, e un `ERROR` «private key on Railway is wrong» vuol dire chiave sbagliata; se la frase della
  verifica compare a qualcuno che non è un programma, si toglie la variabile.
- **Il reindirizzamento** «myono.it -> www.myono.it» (Luca: *«Miono dovrà funzionare anche solo scrivendo miono.it»*): 301 verso
  `https://www.myono.it` con lo stesso percorso e i parametri, come su Fedelix. Vale solo su un record arancione: si accende al
  passo 6, quando `myono.it` passa da Aruba (`A 62.149.128.40`, grigio) a `A 192.0.2.1` arancione, l'indirizzo finto che usa
  anche Fedelix.

**Rischio accettato, come in Fedelix: SSL «Full».** Fra Cloudflare e Railway il traffico è cifrato, ma Cloudflare non verifica il
certificato di Railway: lo chiede Railway, perché con «Full (strict)» durante il rinnovo del suo certificato gli atleti vedrebbero
un errore 526. Chi stesse su quel tratto leggerebbe il segreto e il traffico; l'accesso diretto a Railway lo chiude il segreto.

### Prima del passaggio, una volta

0. **L'informativa privacy nomina Cloudflare.** Cloudflare termina il TLS: vede in chiaro tutto il traffico, dati sanitari
   compresi, e l'indirizzo di ogni richiesta, anche fuori dallo SEE (piano Free). Va nel §6 dei fornitori (responsabile art. 28
   con il DPA di Cloudflare, DPF e clausole tipo), nei dati tecnici, e nei cookie (`cf_clearance`, se una sfida lo scrive), con
   una versione nuova del testo; Fedelix lo fa nei suoi testi legali (nel suo repository). **Senza questo i nameserver non si cambiano.**
   **Scritta il 21/11: la versione 1.34** (Luca: *«Scrivila ora»*), pubblicata con l'unione della PR #150. Nessun consenso
   nuovo da chiedere: Cloudflare è un fornitore che tratta per conto nostro, sull'interesse legittimo alla sicurezza, non
   uno scopo nuovo. Il suo accordo sul trattamento dei dati vale per ogni account Cloudflare, piano Free compreso: non c'è
   niente da firmare.
1. **Le chiamate lunghe.** Cloudflare chiude una richiesta dopo 100-125 secondi (524), e sul piano Free non si cambia: l'atleta
   vede un errore e il modello si paga lo stesso. Si guarda su Railway quante richieste passano i 90 secondi (`SlowRequestLog`);
   se ce ne sono, le chiamate al modello che una pagina aspetta vanno tenute sotto i 95 secondi in tutto, o in sottofondo.
2. **Una cattura di «Gestione DNS» su Aruba**, intera: si confronta con Cloudflare (un DKIM o un TXT che manca si aggiunge,
   grigio) e serve per tornare indietro.
3. **Il DNSSEC su Aruba**: se è acceso (un record DS al registro), si spegne e si aspetta che scada **prima** del passo 5, o il
   dominio intero - sito e posta - non risponde più ai resolver che lo controllano.

### Il passaggio, in quest'ordine

L'ordine conta: dietro Cloudflare l'ultimo passaggio di `X-Forwarded-For` è Cloudflare, e senza il passo 4 i limiti per rete di
accesso e registrazione scatterebbero per tutti gli atleti insieme.

4. **`APP_ORIGIN_AUTH_SECRET` su Railway** (**fatto il 21/11**, il deploy delle 20:05 è partito: il valore è stato accettato), con il valore della regola di Cloudflare (almeno 32 caratteri fra lettere, cifre,
   `-` e `_`: un valore diverso, virgolette comprese, ferma l'avvio e Railway tiene il deploy di prima). Da solo non cambia
   niente: nessuna richiesta porta ancora il segreto.
5. **I nameserver su Aruba** (**fatto il 21/11** alle 21:35 circa, con la posta lasciata su Aruba; il DNSSEC di Aruba era spento, e
   i tre record che la scansione non aveva visto - la firma DKIM `a1._domainkey`, `_railway-verify.www`, `_autodiscover._tcp` -
   copiati prima a mano dalle catture di Luca): `destiny.ns.cloudflare.com` e `lou.ns.cloudflare.com`. Fino a 72 ore di propagazione, con
   richieste dalle due strade: tutto il DNS è ancora grigio, quindi gli atleti vanno a Railway come prima.
6. **Quando Cloudflare scrive «Active» sulla zona e il certificato è attivo** (SSL/TLS → Edge Certificates, «Active»; o la GET
   di `ssl/certificate_packs`), **`www` arancione**, e **`myono.it` diventa `A 192.0.2.1` arancione** (il reindirizzamento a
   `www` si accende). Da qui gli atleti passano da Cloudflare. **Fatto il 21/11 alle 22:10**: zona attiva, certificato di Let's
   Encrypt (con quello di riserva di Google) per `myono.it` e `*.myono.it`. **I registri http di Railway non dicono quale strada
   ha fatto una richiesta** (verifica del 22/11): il loro `srcIp` è l'indirizzo dell'atleta anche dietro Cloudflare - Fedelix,
   tutto dietro Cloudflare, ha nei suoi solo indirizzi di telefoni. Quello che si era letto qui il 21/11 («arrivavano ancora
   dirette») non si poteva dire da lì.
7. **La prova che il segreto combacia**, entro un'ora: un accesso sbagliato da `www.myono.it` deve lasciare nel registro
   `SECURITY` una riga `Login failed ip=…` con il proprio indirizzo, non uno di Cloudflare (104.16.0.0/13, 172.64.0.0/13 e
   gli altri della sua pagina «IP ranges»). Una riga `Origin secret did not match` vuol dire valore sbagliato su Railway: si
   corregge subito, o `www` torna grigio. **Visto il 22/11 alle 7:40 UTC**, dalle 21:10 del 21/11: tre `Login failed`, tutti con
   indirizzi di atleti (nessuno di Cloudflare), nessun `Origin secret did not match` né `matched without a readable
   CF-Connecting-IP`, nessun `Login rate limit`. Con www arancione da dieci ore è il segno che il segreto combacia. **La prova
   da fuori, fatta il 22/11 dal telefono di Luca**: `https://myono.it/cdn-cgi/trace` risponde da Cloudflare con
   `h=www.myono.it` (passato dal reindirizzamento), `colo=MXP`, `visit_scheme=https`; e DNSViz vede `myono.it` delegato ai
   nameserver di Cloudflare, firmato. Le richieste passano da Cloudflare, e il segreto combacia.
8. **L'obbligo del segreto** - **dal 23/11 lo accende il profilo `prod`, non una variabile** (come in Fedelix: Luca, *«su Fedelix
   non c'è quindi non ci deve essere nemmeno qui»*; `APP_ORIGIN_AUTH_REQUIRED` non c'era su Railway, e l'obbligo era spento). Il
   rilascio che lo porta si fa solo quando sono vere le tre cose scritte qui sotto: **il dominio di prima su Railway prende 403 su
   tutto**, quindi prima va tolto (passo 10) o messo dietro Cloudflare con un reindirizzamento a `www.myono.it`. Le tre cose, come
   erano scritte per la variabile: la build 55 non è più in uso (l'app vecchia
   apre `www.‹nome-di-prima›.it`, che non passa da Cloudflare, e prenderebbe 403 su tutto: prima va tolto `www.‹nome-di-prima›.it`, passo 10, o
   messo anche il dominio di `www.‹nome-di-prima›.it` dietro Cloudflare con la stessa regola); il controllo da fuori ha visto la
   risposta di Cloudflare su `www.myono.it` (fatto il 22/11, passo 7; i registri HTTP di Railway non lo dicono, passo 6); e sono passate 72 ore dal passo 6. Da qui chi chiama Railway direttamente riceve
   403, senza pagina, e il registro dice `Origin gate refused N requests` al più una volta al minuto.
9. **Il DNSSEC** su Cloudflare, poi il record DS su Aruba (prima si verifica che Aruba accetti un DS con nameserver esterni).
   **Acceso su Cloudflare il 22/11** (Luca: *«Non possiamo accendere subito DNSsec?»*), 27 ore dopo che la zona era attiva: le
   cache con i nameserver di Aruba erano scadute, e fedelix.it aveva già fatto la stessa strada. Il record da mettere su Aruba è
   `myono.it. 3600 IN DS 2371 13 2 3AC978B46AAEDFDCAA7174C17DC4458D4A1C2166884FFE5A5B0F355CFDD7A9D0` (pubblico: è nel DNS di
   tutti). Finché il DS non c'è, Cloudflare dice `pending` e nessuno controlla le firme; dopo, `active`. **Attivo il 22/11**: Luca ha messo il DS su Aruba, e Cloudflare dice `active`. Se qualcosa va storto
   si toglie il DS su Aruba **prima** di spegnere il DNSSEC su Cloudflare, mai il contrario: senza le firme e con il DS, i
   resolver che controllano non trovano più myono.it.
10. **Via da Railway `www.‹nome-di-prima›.it`**, quando la build 55 non c'è più (§95).

### Tornare indietro

- **La strada veloce: `www` grigio** su Cloudflare (pochi minuti, il TTL è 300 secondi), o «Pause Cloudflare». **Dopo il passo
  8 non basta**: tutte e due mandano gli atleti direttamente a Railway, che con il profilo `prod` dà 403 a tutti, e dal 23/11
  non c'è una variabile che lo spenga (deciso come in Fedelix). Si torna indietro con un rilascio che spegne l'obbligo nel codice
  (`SecurityConfig.originGate`): una PR, minuti e non un istante.
- **I nameserver di Aruba** rimessi su Aruba riportano tutto com'era, con un'altra propagazione (fino a un giorno). Aruba
  potrebbe aver rifatto la sua zona con i record di serie: la cattura del passo 2 serve a rimetterla com'era. **Dopo il passo
  9**, prima si toglie il DS su Aruba, si aspetta, e solo dopo si cambiano i nameserver.

### Cambiare il segreto

`APP_ORIGIN_AUTH_SECRET` accetta due valori separati da una virgola. Quattro passi, senza un minuto di 403: su Railway il vecchio
e il nuovo (`vecchio,nuovo`); su Cloudflare la regola con il nuovo; un'ora dopo, su Railway solo il nuovo; e il vecchio non vale
più da nessuna parte.

## 11. Privacy/legal launch checks

Removing the synchronous export avoids a large-request resource problem, but it does not itself close
privacy/compliance work.

Before public registration:

- replace every placeholder in the EN/IT privacy notices with real controller/contact details;
- ensure the stated support/privacy address is monitored;
- confirm the notice accurately names the real hosting/provider setup;
- ~~document an operational process for access/portability requests~~ - done, §1 (`scripts/export-athlete.sql`, S-034);
- document an operational process for deletion requests that cannot be completed self-service;
- verify retention statements match the actual scheduled cleanup/retention jobs;
- verify third-party processing/DPA/transfer statements against the contracts and deployment actually
  being used.

The product must not promise an in-app ZIP export unless that feature is deliberately reintroduced
with a bounded/asynchronous architecture.

---

## 12. Known production limitations / open readiness items

These are intentionally explicit so they are treated as work rather than surprises:

- **Backups are deployment responsibility.** Configure an off-platform database backup and prove a
  restore before relying on it. There are no stored files to back up.
- **Single application instance is the safe default.** Scheduled jobs are not currently protected by
  a distributed scheduler lock; do not scale horizontally without addressing duplicate execution.
- **Full integration tests must be run in a Docker-capable environment** before treating a release as
  fully production-verified.
- **Dependency updates arrive through Dependabot** (`.github/dependabot.yml`, weekly): Maven, GitHub
  Actions, the Docker base images, the container's npm packages (Capacitor's as one group), the
  native health plugin's Gradle libraries, and htmx and Chart.js through `tools/vendor/package.json`.
  This line used to say CVE scanning "must remain part of release review", a process that had been
  removed from CI in August 2026 and never mechanised — the security audit of September 2026 (M-11)
  found three pinned libraries already behind and a fourth never pinned. **And until 2026-09-24 it
  said Dependabot proposed the pins, which it never had** (scan S-094): the security pins in
  `pom.xml` (Tomcat, Jackson, Log4j, Logback, PostgreSQL, kept by hand until Spring Boot 4) were
  properties only the parent's BOM reads, invisible to it, and on that day Tomcat and Jackson were a
  patch behind. They are named in `<dependencyManagement>` now, which is where Dependabot looks, and
  it proposes patches of the same line only: a new line belongs to the Boot 4 migration.
  `DependabotSeesEveryPinTest` refuses a pin it cannot see.
- **A vendored browser library is updated by replacing the file.** Dependabot's pull request raises
  the version in `tools/vendor/package.json` and stays red until the file matches it: take the path
  under `from` out of the package's npm tarball, copy it to `file`, and write its SHA-256 in the
  manifest. htmx and Chart.js are updates to try in a browser before merging - every page runs on
  the first.
- **Which of the current versions has a known advisory is checked on every pull request** since
  2026-11-13 (DECISIONI 2026-11-13 (3)): Dependency-Check reads the pom's libraries against NVD (red
  from CVSS 7), Trivy the built image with the jar (red on HIGH/CRITICAL with a fix), and the jar
  carries its SBOM (CycloneDX, `META-INF/sbom`). Still not automated: an advisory published after the
  last pull request - nothing re-reads `main` on a schedule; it shows at the next pull request, or in
  the **Dependabot alerts** (Settings → Code security, S-094) once on. `npm audit` in `mobile/` covers
  the container (clean on 2026-09-24, as were htmx 2.0.4 and Chart.js 4.4.7).
- **A second application instance needs a quota row in the database first.** The AI caps count and
  record under a lock held inside one process, which is exactly enough for the single instance this
  guide deploys and not enough for two: each would hand out the full daily allowance. Same shape as
  the scheduler-lock line above, and the same answer — do not scale horizontally until it is done.
- **And the HTTP session lives in the container's memory, which is the third reason and the one
  that bites first.** There is no `spring-session` dependency and no session store: a restart
  empties every signed-in session, and a second instance would not recognise the first one's
  cookies. The restart half is softened by "mantieni l'accesso" — a remembered device survives it,
  because its proof is a row in `persistent_logins` — so what an athlete without that box ticked
  sees after a deploy is a login page. **Moving the session into the database was considered and
  refused**, and the reasoning is in `docs/DECISIONI.md` under the entry of 21/09/2026: it would put
  a bearer credential at rest with neither of the two protections this project deliberately chose
  for remember-me. Sticky sessions at the proxy, or a hashed session id written by hand, are the
  answers for the day horizontal scale is actually needed.
- **Encryption at rest is not verified.** The database holds weight, check-ins, chat, notes,
  measurements and sex in clear text (GPS traces are not kept: uploaded `.FIT` files are deleted after
  the import). Volume encryption is a
  property of the platform, not of this repository, and the provider's public documentation does not
  state it for volumes or databases. Obtain it in writing and cite it in `docs/prodotto/SPECIFICA.md` §7.14 (A02),
  or treat the data as unencrypted at rest when answering a privacy question. Security audit of
  September 2026, B-11.
- **Privacy-policy placeholders/real provider terms must be closed** before unrestricted public
  registration.

---

## 12bis. Il marchio: cosa non si aggiorna da solo

Dal 09/11 le icone sono quelle di Myono (DECISIONI 2026-11-09 (3)), dai disegni ufficiali in
`docs/lavoro/logo-myono/ufficiale/`: `/img/icon-myono-192.png`, `/img/icon-myono-512.png`, `/img/icon-myono-maskable-512.png`,
`/img/apple-touch-icon-myono.png`, una favicon per tavolozza (`/img/favicon-myono-<tavolozza>-32.png`), `/favicon.ico`,
l'icona dell'app su iPhone (`mobile/assets/AppIcon-1024.png`) e quelle di Android (`mobile/assets/android-icons/`); e il
marchio della cartolina, `/img/myono-story.png`. Si rifanno tutte con `node tools/render-myono.mjs && python3
tools/build-icons.py` (servono Playwright e Pillow): se il marchio cambia, si cambiano i file ufficiali, e le immagini sotto
`/img` prendono un nome nuovo (restano in cache un anno). L'app nativa prende le sue, e il nome «Myono» sotto l'icona, alla
prossima build (`npm run native:prepare`): fino ad allora i telefoni dei tester hanno l'app con il nome di prima e l'icona dell'anello.

**Con il rilascio del 09/11 ogni tester rifirma l'accordo** (versione 2, il nome nuovo; DECISIONI 2026-11-09 (3)): al
primo accesso dopo il deploy ogni pagina porta alla card dell'accordo, con nome, cognome e data di nascita da riscrivere,
finché non la accetta. È voluto. Chi chiede perché: lo dice il paragrafo in cima all'accordo. Le accettazioni stanno in
`agreements` (la versione 1 e la 2 di ciascuno), e chi ha firmato la 2 ha `users.tester_terms_version = 'v2'`.

**Dal 09/11 il manifest ha l'impronta nel nome** (`/manifest-<hash>.json`, DECISIONI 2026-11-09 (5)): un manifest cambiato
è un indirizzo nuovo, e Chrome su Android aggiorna nome e icone dell'app installata da solo, nei giorni dopo. Prima aveva
un anno di cache, e restava quello vecchio.

**Chi ha gia' l'applicazione sulla schermata Home continuera' a vedere l'icona vecchia.** Non e' un
guasto del deploy: il sistema operativo copia l'icona al momento dell'installazione e non torna a
chiederla. Android la rinfresca da solo dopo qualche giorno, iOS di solito no. L'unico modo certo
e' togliere l'applicazione dalla schermata Home e rimetterla. Vale la pena saperlo prima che
qualcuno lo segnali come difetto.

La scheda del browser prende la favicon nuova da sola, perche' dal 22/10 le pagine la nominano con un nome nuovo
sotto `/img`. Fa eccezione `/favicon.ico`, un indirizzo fisso che i browser chiedono da soli: chi non apre mai una
nostra pagina puo' tenere quella vecchia in cache fino a un anno.

**V248: l'ultimo accesso senza le chiamate dell'app** (22/11 sera, DECISIONI 2026-11-22 (10)). Ricalcola `users.last_seen_at`
solo per le righe riempite da V247 (scritte prima della sua installazione), senza le chiamate al modello che l'app fa da
sola (`service:`, `embed:`, `check:`, `notes:`): V247 dava a chi aveva ricevuto il messaggio della sera l'ora delle 20:03.
Un solo `UPDATE` su `users`, istantaneo; chi resta senza niente legge «Nessun accesso registrato». Nessun passo a mano.

**V247: l'ora dell'ultimo accesso** (22/11 sera, DECISIONI 2026-11-22 (10), la nota della sera). Una colonna nuova e vuota
su `users`, `last_seen_at` (`TIMESTAMPTZ`, nullable: nessuna riscrittura della tabella), e un `UPDATE` che la riempie per chi
c'è già dall'ultimo segno con un'ora: l'ultima apertura di V246, l'ultimo uso di «Mantieni l'accesso»
(`persistent_logins.last_used`, letto in UTC) e l'ultima chiamata al modello. L'`UPDATE` tocca ogni riga di `users` (e il
loro `updated_at`) e legge `ai_calls` per ogni account: ha `statement_timeout` di dieci minuti, e con le righe di oggi è
questione di millisecondi. **Durante il deploy** la versione di prima non legge la colonna e non la scrive: niente si rompe.
**Dopo**: la pagina «Utenti» dice l'ora dell'ultimo accesso, e chi non ha nessun segno «Nessun accesso registrato» (non
più «Mai negli ultimi 90 giorni»). Si scrive a ogni apertura contata (nella stessa istruzione dell'apertura) e a ogni accesso
con la password; un errore è `Last sign-in not written for user <id>` o `App opening not counted for user <id>`, mai una
pagina rotta. Con lo stesso rilascio **le aperture si contano per dispositivo** (la mezz'ora di silenzio per atleta e
dispositivo: Safari e l'app sullo stesso iPhone sono due aperture, e la pagina «App» vede l'iPhone) e **il ritorno all'app dal
multitasking conta** (`POST /api/apertura`, dallo script, dopo mezz'ora nascosta): da qui i numeri di «Utenti» e «App»
salgono, e non è un difetto. L'informativa passa alla **1.38** (l'ora dell'ultimo accesso; l'eliminazione dalla pagina
«Utenti»). Niente da fare su Railway, nessuna variabile nuova. Tornare a una versione di prima regge: la colonna non la mappa
nessuno.

**V246: le pagine degli admin** (22/11, DECISIONI 2026-11-21 (8), regole 9 e 10; lotti 2 e 7 di DA-FARE §97). Tre tabelle
nuove e vuote, nessuna colonna su una tabella che c'è: `account_changes` (i cambi di piano e di stato fatti da un admin, per
id, che se ne vanno con l'account), `app_opens` (una riga per atleta e per giorno di Roma, con il numero di aperture) e
`feature_uses` (contatori per giorno e funzione, senza chi). Viene dopo la V245 (lotto 3); il lotto 4, i tetti per piano,
non ha migrazioni, e i due rami sono uniti (22/11). **Niente da fare su Railway** e
nessuna variabile nuova; le pagine le vedono le email di `ADMIN_ACCOUNTS` (§6.3). **Cosa guardare dopo il deploy**: le
due pulizie della notte, a fette, alle 04:20 (`Purged N feature-use counters older than 90 days`) e alle 04:25 (`Purged N
app-open days older than 90 days`), che i primi novanta giorni non tolgono niente; una riga `Feature uses not written, kept for
the next round` vuol dire il database che non risponde (i contatori si scrivono una volta al minuto da memoria, e un riavvio
brusco perde al più l'ultimo minuto); `App opening not counted for user <id>` un'apertura persa, mai una pagina rotta. Nei
primi giorni la pagina «App» ha pochi atleti attivi e «chi torna» a zero: le aperture partono con il deploy. L'informativa
passa alla **1.37** (le aperture e i contatori anonimi, 90 giorni). Tornare a una versione di prima regge: le tabelle nuove
non le legge nessuno.

**V269: il messaggio dopo un allenamento, e i messaggi della giornata che diventano due** (01/12, DECISIONI 2026-12-01 (14)).
Riscrive il `CHECK` di `coach_nudges.kind` con il motivo nuovo `WORKOUT_DONE`, tenendo `CHECKUP_REPLY` e `SLEEP_REPLY` che il
codice non scrive più ma che hanno ancora righe (le toglie la pulizia dei trenta giorni; dopo il 31/12 si possono togliere dal
`CHECK` con una migrazione), e crea l'indice `idx_activities_created_at` su `activities(created_at)`: la sola cosa che non è
istantanea - un indice su una tabella piena, con il suo `statement_timeout` di dieci minuti; su qualche decina di migliaia di
righe sono secondi. Si annulla senza danni: un'immagine di prima non scrive `WORKOUT_DONE` e non usa l'indice.
**Il lavoro nuovo, `WorkoutCheers.cheerDue`**, ogni minuto (`app.workout-cheers.every`, `PT1M`) su ogni istanza: una query
sola per tutti gli atleti sugli allenamenti entrati fra sei ore e cinque minuti fa, cominciati nelle ultime 24 ore, senza il
loro messaggio; il motivo in `coach_nudges` è il segno che con due istanze lo scrive una sola. Nessuna chiamata al modello.
**Da guardare**: nel registro `Workout messages written: N` quando ne scrive (niente quando non ce ne sono), e `The message
after a workout failed` per un allenamento che non è andato (il giro dopo riprova, finché è nelle sei ore). Si spegne senza
un rilascio con `WORKOUT_CHEERS_ENABLED=false` (al prossimo riavvio). In sola lettura: `SELECT count(*) FROM coach_nudges WHERE
kind = 'WORKOUT_DONE' AND created_at > now() - interval '1 day';`. **E i messaggi della giornata**: `DayBookends.writeDue`
scrive il buongiorno con Java (nessuna chiamata: `service:day-open`, `service:day-checkup` e `service:day-sleep` non compaiono
più in `ai_calls`) e la chiusura con il modello (`service:day-close`); la domanda su una nota è un messaggio suo dopo il
buongiorno (`service:note-follow-up`). Il parere sul cibo non si scrive più da solo: le righe `advice:box-nutrition` finiscono,
e al loro posto `nutrition-asked`, una per tocco di «Come sto andando oggi?», nella spesa dell'atleta e non nella parte
automatica. Per vedere se una giornata normale sta nel 25%: `SELECT feature, count(*) FROM ai_calls WHERE created_at >
now() - interval '1 day' AND (feature LIKE 'advice:%' OR feature LIKE 'service:day-%' OR feature = 'service:note-follow-up')
GROUP BY feature;`, e nel registro le righe `AI request refused: unprompted_spend_day_reached`, che dovrebbero diventare rare.
Niente da fare su Railway.

**V266, V267 e V268: la natura di un infortunio, i DOMS, e «ci convivo»** (30/11, DECISIONI 2026-11-30 (8), DA-FARE §115). V266 aggiunge
`athlete_injuries.nature` (nullabile, con il suo `CHECK`): istantanea; gli infortuni aperti si rileggono una volta, alla prima
apertura della Home o della chat (una chiamata per infortunio, sulla corsia del servizio, al più tre al giorno per atleta), e
finché non sono letti valgono come i più prudenti (90 giorni). V267 crea `doms_reports` (al più nove righe per atleta, con
`ON DELETE CASCADE`): vuota al rilascio, quindi i DOMS di un check-up di ieri non contano finché non si rifà il check-up. **Da
guardare dopo il deploy**, in sola lettura: `SELECT nature, count(*) FROM athlete_injuries WHERE resolved_on IS NULL GROUP BY 1;`. V268 aggiunge `athlete_injuries.lives_with` (`NOT NULL DEFAULT false`: istantanea).

**I DOMS ripartono dal primo check-up dopo il deploy** (revisione del 30/11, deciso da Luca: *«partiamo da domani e fine dei
problemi»*). `doms_reports` nasce vuota e V267 non la riempie dai check-up di prima: chi aveva detto i DOMS nel check-up del 30/11
non ha sedute alleggerite per quelli fino al check-up successivo. Non serve fare niente.

**V265: una seduta sa se è dura** (30/11, DECISIONI 2026-11-30 (2)). Aggiunge `planned_sessions.hard` (`BOOLEAN`) e
`planned_sessions.moved_from` (`DATE`, il giorno da cui l'atleta ha spostato a mano una seduta), vuote: colonne senza default
su una tabella grande, quindi nessuna riscrittura, e il `lock_timeout` di 5 secondi la ferma se il deploy
trova la tabella occupata. Si riempie per le sedute che i piani scrivono da qui in poi; quelle che ci sono restano vuote e si
leggono dal tipo, come prima, finché il piano non si riscrive. **Durante il deploy** la versione di prima non legge la colonna.
**Tornare a una versione di prima** regge: la colonna resta, nessuno la legge, e le sedute spostate a mano tornano a sparire alla
prima riscrittura. Niente da fare su Railway.

**V264: un piano accanto agli altri** (30/11, DECISIONI 2026-11-30). Aggiunge `macro_cycles.beside_others` e
`macro_cycles.hard_beside_ok` (`BOOLEAN NOT NULL DEFAULT false` tutte e due, in un `ALTER TABLE` solo): con un valore costante
PostgreSQL non riscrive la tabella, e tutti i piani che ci sono restano com'erano (i giorni occupati si saltano). Vere solo per un
piano creato dopo «Mettile lo stesso» sotto la proposta, o acceso dall'interruttore della sua pagina; `hard_beside_ok` dice se due
sedute dure nello stesso giorno sono approvate. **Durante il deploy** la versione di prima non legge le colonne. **Tornare a una
versione di prima** regge, ma alla prima riscrittura un piano messo accanto agli altri torna a saltare i giorni occupati, e quello
che c'era prima torna a perdere i giorni presi accanto. Niente da fare su Railway, nessuna variabile.

**V262: l'interruttore dei referti** (29/11, DECISIONI 2026-11-29 (2)). Aggiunge `report_consents.coach_off_at` (`TIMESTAMPTZ`,
vuota): una colonna senza default, nessuna riscrittura, e chi aveva già il consenso resta acceso, com'era. Dal 29/11 la colonna,
come `lab_consents.coach_off_at`, vuol dire «consenso spento»: niente di nuovo si salva e il coach non vede niente, quello che c'è
resta. **Durante il deploy** la versione di prima non legge la colonna: un atleta che spegne nel minuto dell'avvio è servito dalla
nuova. **Tornare a una versione di prima** regge, ma ignora gli interruttori spenti: il coach torna a vedere referti e analisi, e i
caricamenti tornano a salvare, anche a chi li ha spenti; e riporta «Ritira il consenso», che cancella. Niente da fare su Railway,
nessuna variabile.

**V261: la disciplina che l'app non ha** (28/11, DECISIONI 2026-11-28 (13)). Aggiunge `user_disciplines.sport_name`
(`VARCHAR(40)`, vuota) con un `CHECK` che la vuole solo sulla riga `OTHER` e non vuota: una colonna senza default, nessuna
riscrittura, e il `CHECK` vale su righe che oggi l'hanno tutte vuota. **Durante il deploy** la versione di prima non legge e non
scrive la colonna: un atleta che salva «Cosa alleni» o gli obiettivi da lì perde la sua disciplina scritta, se l'aveva appena
scritta nel minuto dell'avvio (nessuno l'ha prima del deploy). **Tornare a una versione di prima** regge: la riga `OTHER` si legge
come «Altro», e un salvataggio degli obiettivi da quella versione la toglie. Niente da fare su Railway, nessuna variabile.

**V250: via il Premium** (24/11, DECISIONI 2026-11-24 (6), DA-FARE §107). `users.plan = 'PREMIUM'` diventa `PRO` (i tester:
il mese non riparte, `plan_since` resta), il `CHECK` ammette solo `FREE` e `PRO`, e i contatori anonimi della pagina «App» del
Premium si sommano a quelli del Pro dello stesso giorno. **Durante il deploy** la versione di prima può ancora scrivere
`PREMIUM` da «Utenti»: il `CHECK` nuovo la rifiuta con un errore, nel minuto dell'avvio; si rifà dopo. Il `CHECK` di
`feature_uses` resta con i valori del Premium, apposta (un limite toccato nel minuto del deploy non è un errore), e si stringe
in una migrazione dopo. **Tornare a una versione di prima** regge: legge i `PRO` come prima. **Dopo il deploy**: niente da
fare su Railway; guardare la spesa dei Pro su «Utenti» nella prima settimana (§8).

**V245: tre piani e la prova** (22/11, DECISIONI 2026-11-22 (10), lotto 3 di DA-FARE §97). Il `CHECK` di `users.plan`
passa a `FREE`, `PRO`, `PREMIUM` (`PAID` diventa `PRO`: in produzione sono tutti `FREE`, l'`UPDATE` non tocca nessuno), e
quattro colonne nuove su `users`: `plan_since` e `trial_ends_at` vuote, `trial_owed` e `admin_lives_plan` false. Colonne
con un default costante: nessuna riscrittura della tabella. **Durante il deploy** la versione di prima legge un `PRO` come
`FREE` (il lato chiuso), e non scrive mai il piano: niente si rompe nel minuto dell'avvio. **Dopo il deploy**: gli iscritti
di oggi restano senza prova (`trial_owed` falso); un account registrato da qui in poi la riceve all'attivazione (§1.1); il
piano dei tester si dà con il comando di §1.1. Niente da fare su Railway; una variabile nuova facoltativa,
`APP_PLAN_TRIAL_DAYS` (14). **Un account registrato nel minuto del deploy** dalla versione di prima nasce con
`trial_owed` falso (il default) e non riceve la prova: dopo il deploy, `SELECT id FROM users WHERE created_at > '<ora del
deploy>' AND NOT trial_owed AND trial_ends_at IS NULL;`, e per quelle righe `UPDATE users SET trial_owed = true WHERE id =
'<id>';`. Tornare a una versione di prima dopo V245 regge (le colonne nuove non le mappa nessuno), ma un
`PREMIUM` scritto a mano la versione di prima lo legge `FREE`.

**V236: ogni quanti giorni chiedere un infortunio** (16/11, DECISIONI 2026-11-16 (4)). Due colonne nuove e vuote su
`athlete_injuries` (`check_every_days`, smallint con il `CHECK` da 2 a 30, e `check_read_of`, l'impronta del nome e della
nota): un `ALTER TABLE` senza riscrittura della tabella, niente da fare su Railway e nessuna variabile nuova. Dopo il deploy,
al primo giro dei messaggi di ogni atleta con infortuni aperti, una lettura per infortunio sulla corsia del servizio
(`service:injury-cadence`, al più tre al giorno per atleta): chi ne ha più di tre li vede letti in più giorni, e intanto valgono
sette giorni. Da guardare nel registro: `Could not read how often to ask about an injury` o `Reading an injury failed`, che
dicono un fornitore giù, mai un nome.

**V235: «com'è adesso?» su un dolore o un infortunio aperto, in chat** (16/11, DECISIONI 2026-11-16 (4)). Un valore in più
nel `CHECK` di `coach_nudges.kind` (`PAIN_CHECK`): niente da fare su Railway e nessuna variabile nuova. Dopo il deploy, alla
prima apertura della chat o della Home, chi ha un dolore senza un numero nuovo da due giorni o un infortunio aperto da più della
sua finestra (sette finché la lettura di V236 non c'è) riceve una carta con tre bottoni, al più una al giorno: chi ha infortuni
vecchi e mai chiusi la vede il giorno stesso (deciso, 16/11). Le righe
in `coach_nudges` sono due per carta (la cosa con la sua finestra, e il giorno) e se ne vanno con la pulizia dei trenta giorni:
per questo la finestra più lunga di un infortunio è trenta giorni (V236), e una più lunga va decisa insieme a
`CoachNudges.KEEP_FOR_DAYS`. Una carta rimasta senza risposta torna al primo giro del giorno dopo.

**V234: l'allenamento rimasto aperto, detto in chat** (15/11, DECISIONI 2026-11-15 (6)). Un valore in più nel `CHECK` di
`coach_nudges.kind` (`OPEN_WORKOUT`) e una tabella nuova, `open_live_recordings`, vuota: niente da fare su Railway e nessuna
variabile nuova. La tabella tiene, per atleta, la registrazione dal vivo che il telefono ha detto di avere aperta: la chiave,
lo sport, l'inizio e la seduta in programma - mai la posizione né una misura. Una riga al più per atleta; se ne va al
salvataggio, a «Elimina», quando chi la legge la trova più vecchia di 48 ore, e con l'account. Non ha un lavoro notturno suo.
Una pagina dal vivo aperta prima del rilascio non la scrive finché non si ricarica: per quelle registrazioni manca solo il
promemoria in chat. Con questo rilascio l'informativa passa alla 1.30 (`UserAccount.POLICY_VERSION`): dice cosa arriva al
server a START. La tabella è nell'esportazione dei dati di un atleta (`scripts/export-athlete.sql`).

**V233: la lettura dei nomi degli sport «Altro»** (14/11, DECISIONI 2026-11-15 (5)). Crea `named_sport_loads`, vuota: niente
da fare su Railway e nessuna variabile nuova. Dopo il deploy, il nome di una seduta «Altro» («Motocross») si legge con il
modello una volta per atleta e per nome, in sottofondo, sulla corsia del servizio (`service:sport-name` in `ai_calls`, nei 12
al giorno per atleta, e al più tre letture di nomi al giorno). La riga dice anche se lo sport si misura in distanza
(`by_distance`): la pagina dal vivo di una seduta «Altro» con quel nome usa il GPS e salva i km (dal 15/11, DECISIONI 2026-11-15 (6)). Le sedute scritte prima del deploy si leggono la prima volta che il coach o un conto le incontra.
Senza chiave del modello, o con il tetto pieno, non succede niente: «Altro» resta «come la corsa» (calorie e carico di un
allenamento: il ripiego di 6 MET, dal 15/11). **Quando una lettura si scrive** gli allenamenti «Altro» a mano e
dal vivo dell'atleta con quel nome si ricalcolano (calorie e carico, anche nella loro riga di `activity_sources`; nel registro
«Repriced N named workouts»), e i riquadri della Home si riscrivono una volta (DECISIONI 2026-11-15 (8)): gli allenamenti con
un nome già letto prima del deploy restano com'erano. Una lettura che Luca
trova sbagliata si toglie cancellando la sua riga (`DELETE FROM named_sport_loads WHERE user_id = … AND name_key = …`, una
cosa che decide Luca, e la lettura nuova ricalcola gli allenamenti con quel nome): il nome si rilegge alla prossima seduta, entro trenta minuti - tanto il processo ricorda la riga
di prima - o subito dopo un riavvio. Lo stesso per un nome rimasto «non letto» (`recognised = false`) per una risposta
inservibile. Al deploy i commenti della Home si riscrivono una volta per tutti: l'impronta del prompt cambia. La tabella se ne va con l'account e con «ricomincia da
capo», ed esce nell'export di un atleta (`scripts/export-athlete.sql`).

**Il rilascio del 14/11 («solo Myono», DECISIONI 2026-11-14 (2)) si fa la sera tardi, quando nessuno si allena.** L'impronta
che lega la copia di una corsa al suo atleta è nuova: una corsa o delle ripetute cominciate prima del deploy e finite dopo
ricevono 409 al salvataggio, e la copia sul telefono non si riprende. Nello stesso rilascio due migrazioni: **V228** toglie dal
catalogo i 35 id di prima degli esercizi di casa (dopo averne spostato le righe), **V229** apre la colonna `myono_wrote` con
un trigger che la tiene in pari con quella di prima. Niente da fare su Railway. Il rilascio dopo, lo stesso giorno, toglie
con **V230** il trigger e la colonna di prima (era in produzione `SUCCESS`, v1.13.27). **Dopo V230 non si torna a una
versione fino alla v1.13.26**: mappano ancora la colonna di prima, e con `ddl-auto=validate` non partono. Alla v1.13.27 si
torna, perché non la legge più. Il dominio di prima resta agganciato al servizio
finché esiste la build 55 (§89). E i tester trovano in Home una nota sull'accordo, alla versione 3 (la 2 senza il nome
di prima): si legge con «Ho letto», non si rifirma, e chi la legge ha in `agreements` la riga della versione 3.

**I referti medici, migrazione V237** (20/11, DECISIONI 2026-11-20 (2)). Due tabelle nuove, `report_consents` e `medical_reports`: la
migrazione si applica sola al deploy (`lock_timeout` di 5 s, tabelle vuote: niente da guardare), e un rollback a un'immagine di prima
le lascia dov'erano, senza che nessun codice le legga. **Sono dati sanitari (art. 9)**: il consenso si dà alla prima lettura e si ritira
da «I tuoi consensi», che cancella tutti i referti; il reset e la cancellazione dell'account li portano via. Niente variabili nuove.
Le chiamate al modello nuove si leggono nel registro `ai_calls`: `photo:reports-scan` (la lettura, nelle 10 foto al giorno) e
`report-explain` (la spiegazione, nelle 25 domande). Da guardare, in sola lettura, dopo i primi giorni:

**La carta «Novità» dei referti, migrazione V238** (20/11, DECISIONI 2026-11-20 (2), ultima aggiunta). Una colonna nuova e nulla, `users.report_notice_at`: la migrazione si applica sola al deploy (`lock_timeout` di 5 s, `ADD COLUMN` senza valore predefinito, senza riscrivere la tabella). Tutti gli atleti esistenti la vedono finché non rispondono; un rollback a un'immagine di prima lascia la colonna dov'era. **L'informativa è alla 1.31**: non c'è niente da fare a mano. Da guardare dopo i primi giorni: quanti hanno risposto (`SELECT count(*) FROM users WHERE report_notice_at IS NOT NULL`) e quanti hanno dato il consenso (`report_consents`).

**Referto collegato a un infortunio, migrazione V239** (20/11, DECISIONI 2026-11-20 (2), ultima aggiunta). Una colonna nuova e nulla, `medical_reports.injury_id`, con la chiave verso `athlete_injuries` (`ON DELETE SET NULL`) e un indice parziale: la migrazione si applica sola al deploy (`lock_timeout` di 5 s, tabella con pochi referti). Un rollback a un'immagine di prima lascia la colonna dov'era. Niente da fare a mano.

**Carta delle gambe e elenco in scheda, migrazione V240** (20/11, DECISIONI 2026-11-20 (2), ultima aggiunta). Solo il `CHECK` di `coach_nudges.kind` si allarga di un valore, `CHANGES_SEEN`: la migrazione si applica sola al deploy (`lock_timeout` di 5 s, la tabella è piccola). Un rollback a un'immagine di prima lascia le righe `CHANGES_SEEN` dov'erano, senza che il codice vecchio le legga. Niente da fare a mano.

**Via il segno, migrazione V244** (21/11, DECISIONI 2026-11-21). Toglie `activity_sources.in_phone_day`, aggiunta da V243 il giorno prima e mai riempita (nessuna build lo mandava): si applica sola al deploy, su una colonna vuota. La build del workflow `mobile` non serve più per questo.

**Il segno «già nella giornata del telefono», migrazione V243** (20/11 sera, DECISIONI 2026-11-20 (6)). Una colonna nuova, `activity_sources.in_phone_day`, senza default: niente riscrittura della tabella, si applica sola al deploy. Le attive di oggi diventano la giornata del telefono più gli allenamenti. **Da fare**: il segno lo manda solo il plugin iOS nuovo, quindi serve una build dal workflow `mobile` (iPhone su TestFlight; Android aspetta i segreti della firma, DA-FARE §64); fino ad allora un allenamento dell'Apple Watch si conta due volte, sapendolo.

**Il Cestino, migrazione V242** (20/11, DECISIONI 2026-11-20 (5)). Una tabella nuova, `trash_items`: la copia in JSON di quello che un atleta elimina (un allenamento, un pasto, una scheda, il piano alimentare), tenuta 30 giorni e tolta dalla pulizia della notte (`app.trash.purge-cron`, sopra). La migrazione si applica sola al deploy. **Da sapere**: la tabella cresce con le eliminazioni, non con gli allenamenti - qualche KB per cosa eliminata, al più trenta giorni; il ripristino rimette le righe con le colonne di oggi, quindi una migrazione che toglie o rinomina una colonna di quelle tabelle va provata con `TheBinRestoresWhatItKeptIT`. Il reset dell'account e la cancellazione la svuotano. Tre eccezioni nuove in `spotbugs-exclude.xml` per le query del Cestino, **da approvare** (Luca). Niente da fare a mano.

**La correzione «non carica le gambe» tolta, migrazione V241** (20/11, DECISIONI 2026-11-20 (2), ultima aggiunta). Un `UPDATE` di dati su `training_plan_exercises` (le voci con `load_set_by_athlete`, poche): carico e letture azzerati, tornano da leggere, e al primo giro il lavoro di lettura le rilegge - una chiamata al modello ciascuna, nella corsia del servizio. La colonna **non** si toglie in questo rilascio: il `DROP COLUMN` è un rilascio dopo, `docs/lavoro/DA-FARE.md`. Niente da fare a mano.

    SELECT feature, count(*), sum(total_tokens) FROM ai_calls WHERE feature IN ('photo:reports-scan', 'report-explain')
    GROUP BY feature;

Il testo di un referto non va mai nel registro dell'applicazione. L'informativa (`legal/privacy-policy-*.html`) ha il paragrafo nuovo
«I referti medici, facoltativi»; la versione dell'informativa (`UserAccount.POLICY_VERSION`) non è stata alzata: farlo chiederebbe
a tutti di rifirmare, ed è una decisione di Luca.

---

## 13. Operations quick reference

| Situation | Action |
| --- | --- |
| App does not start | Inspect application logs; check required DB/provider variables |
| Certificate/domain fails | Check DNS and platform/reverse-proxy configuration |
| Database full | Check disk/storage, database size and TimescaleDB policies |
| Need metrics | Read actuator metrics only from the private management network/port |
| Rotate OpenAI key | Rotate provider key, update platform secret, redeploy/restart app |
| An import fails after a deploy | Expected if the deploy happened between upload and import: the file was on the old container. Upload it again; a failed import no longer blocks it |
| Restore needed | Restore the database backup, then verify application integrity |
| «La scheda è cambiata da un'altra parte» on a meal of a diet plan, right after a deploy | Expected once, for a `/diet` page left open from before the deploy of taglio 6 (27/09: tagli 1-7 reached `main` and production together, deploy `870b221d`): its meal forms do not carry `writtenAt`, and the server reads a missing version as «not the current plan» rather than guess. Nothing is lost or written; reopening the page (or the meal) and saving again goes through. Not a fault |
| `POST /memory`, `/memory/{id}` or `/memory/photo` answered **204** with an `HX-Redirect` header, right after a deploy | Expected, for a `/memory` page left open from before the deploy of taglio 7 (27/09, the same deploy): its forms still post with HTMX, and a redirect would put the whole page inside the list, so HTMX is told to navigate instead and the page arrives whole, with the sentence (27/09, after the checks of the cut). The note is saved (or refused) as usual. The X of a note still answers HTMX with the list. Nothing to change on Railway for taglio 7: no variable, no migration |
| A hand-written record refused with «Scrivi il carico…» / «Scrivi la distanza…», right after a deploy | Expected once, for a `/storico/record` page left open from before the deploy of taglio 8 (al rilascio: the date is the merge's, written by whoever merges): its forms send the number as `value`, and since 27/09 the server reads `load` or `metres` (two fields called `value` were joined by Spring with a comma: a 1500 m swim was saved as 0,15 m - DECISIONI 2026-09-27 (1)). Nothing is written; the sheet comes back with the number field empty and the sentence, on the new page: typing the number again saves it. The records already saved wrong are a query for Luca in DA-FARE §23. Nothing to change on Railway for taglio 8: no variable, no migration |
| 422 on `POST /sessions/*/exercises/*/save`, or 204 on a `/sessions/*` action | Expected, not a fault (since 2026-09-26). The 422 is a load or rest the server does not take: nothing was written, and the page says so (a client past its own checks - a page left open from before, or a hand-made request - is the only way to get it; the log line reads "not saved ... a figure out of shape"). The 204 carries `HX-Redirect: /allenamento` (it was `/plans`, the library, removed on 2026-10-24) to a workout deleted under the page. The 422s count in the 4xx rate; a steady stream from one athlete is a page that cannot save, worth a look |
