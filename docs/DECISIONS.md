# Deviations from the specification

Running log of where the implementation departs from *MVP "AI Coach Personale" —
Documento Funzionale e Tecnico v1.0*, and of what the spec asks for but does not
exist yet.

Kept because a spec that silently drifts from the code stops being useful to
anyone. Fold these into the document at the next revision.

Section references (`§7.2`, `RF-01`) point at the specification.

---

## 1. Deliberate deviations

### 1.1 UI language: English default, Italian alongside it
**Spec (§3.5):** Italian UI, externalized in `messages*.properties`.
**Implemented:** English is the default bundle, Italian is a full translation,
and each athlete's choice is stored on their account and applied at every login.

**Why:** requested during development. Code, comments and documentation are in
English; the interface is bilingual. The externalization the spec asked for is
exactly what made this cheap.

**Schema impact:** new column `users.preferred_language` (migration `V2`), not
present in Appendix D.

### 1.2 Custom CSS instead of Bootstrap 5
**Spec (§5.1, §5.2):** Bootstrap 5.3, self-hosted.
**Implemented:** ~200 lines of hand-written CSS, self-hosted.

**Why:** the reference design (`index.html`) is a dark neon layout that shares
almost nothing with Bootstrap's defaults. Pulling in the framework would have
meant overriding most of it — more bytes and more fighting than writing the
handful of components the app actually uses. The reasoning behind the original
choice ("components without a build step, self-hosted so the CSP stays strict")
is fully preserved.

**Revisit if:** the UI grows modals, dropdowns and complex forms, where a
component library starts paying for itself.

### 1.3 Spring Boot 3.3.5 rather than 3.5.x
**Spec (§5.1):** Spring Boot 3.5.x.
**Implemented:** 3.3.5.

**Why:** conservative pin while the foundations were laid. This is a deviation to
close, not a decision to keep — the spec's reasoning (mature Spring AI 1.0
support) matters from phase F4 onwards.

**Action:** upgrade before starting the AI module.

### 1.4 Account creation moved into the `user` module
**Spec (§4.3):** registration belongs to `auth`; the `users` table belongs to
`user`.
**Implemented:** `auth` still owns registration *policy* — password rules,
throttling, anti-enumeration wording — but the row is written through
`UserService`.

**Why:** the two statements collide with the rule in §4.4 ("a module never
touches another module's repositories"). Splitting policy from persistence
satisfies both, and the ArchUnit rule that enforces it is now generic rather than
carrying an exception for `auth`.

### 1.5 Synthetic test fixtures instead of real device files
**Spec (§13.3):** three real reference files (running, cycling, corrupt).
**Implemented:** three generated files with the same roles, produced by
`src/test/resources/fixtures/generate_fixtures.py`.

**Why:** the repository is public and a real export carries a GPS track — where
someone runs, and so where they live. Device files also contain undocumented
proprietary messages, so scrubbing one could never be *proven* complete.
Generated files contain nothing to leak and are byte-reproducible, which lets the
tests assert exact numbers.

**Cost:** synthetic files exercise fewer device quirks than real ones. Mitigated
by including an unknown message type in the fixture, and by keeping real files
for manual verification outside the repository (`/data/`, git-ignored). The spec's
risk R1 (device variability) still needs a real corpus before the beta.

### 1.6 Integration tests skip themselves without Docker
**Spec:** silent on the matter.
**Implemented:** `@RequiresDocker` skips Testcontainers-based tests when no
daemon is reachable.

**Why:** without it the failure reads as a broken build rather than a missing
prerequisite. CI always has Docker, so integration coverage is never lost there.

### 1.7 Root package and layered (MVC) structure
**Spec (§4.1, §4.3, Appendix A):** root package `app.aicoach`, package-by-feature
(`importer/`, `activity/`, `ai/` …), with ArchUnit enforcing module boundaries.
**Implemented:** root package `app.hybrx`, and a classic layered structure —
`controller`, `service`, `repository`, `model`, `dto`, plus `config`, `security`,
`exception`, `event`, `util`.

**Why:** requested during development. The layered layout is the one most Java
developers recognise on sight, and the previous arrangement was genuinely
inconsistent (`importer` had sub-packages while other modules were flat).

**What this costs, stated plainly.** Package-by-feature was chosen in the spec to
keep "a monolith we could split later" true (§4.1). With global layers, a
dependency from one feature to another's internals is no longer visible or
checkable: nothing now distinguishes `ChatOrchestrator` calling
`ActivityService` (fine) from it calling `ActivityRepository` directly (not
fine, but only against a convention). Extracting a service later therefore
starts with untangling whatever coupling has accumulated — work whose size
cannot be estimated in advance. For a single-developer MVP that may never split,
this is a reasonable trade.

**What was kept.** The rule that actually prevents data leaks — no naked
`findById` on tenant-scoped repositories — does not depend on package layout and
is still enforced. Five further rules replaced the module ones: layer direction,
controllers may not reach repositories, entities may not reach controllers,
services stay free of web types, and the security context is read in one place.

**Two real defects the new rules caught immediately**, both now fixed:
- `TelemetryBatchWriter` (repository) depended on `ParsedSample` (service layer);
  the parser records moved to `dto`.
- `UploadService` took Spring's `MultipartFile`, tying the import pipeline to an
  HTTP form upload. It now takes a plain `UploadedFile` record, which is what
  makes the same pipeline usable by the provider webhooks planned in §16.1.

### 1.8 Configuration key naming
**Spec (Appendix B):** `app.import.poll-interval: 5s`.
**Implemented:** `app.import.poll-interval-ms: 5000`.

**Why:** `@Scheduled(fixedDelayString = ...)` takes milliseconds; a `Duration`
string would need a converter for no benefit. Same for `watchdog-interval-ms`.

---

## 2. Specified but not yet implemented

- **Tool-call cost still needs a provider-level backstop.** `AiCoachToolCatalog` is now an
  explicit allow-list and mutating note update/close operations are not exposed to the model, but one
  user message can still require more than one provider round trip while tools are being resolved.
  The application budgets requests, yet provider-side hard monthly spending limits remain the final
  guardrail against a regression or library-level loop until per-round tool-call accounting has an
  explicit iteration ceiling.


Not disagreements — simply work that belongs to a later phase. Listed so nothing
quietly disappears.

| Item | Spec | Status |
|------|------|--------|
| Custom metrics (`import.job.duration`, `import.samples.inserted`, `ai.tokens`, …) | §12.1 | ✅ done in F5 |
| JaCoCo coverage floor | §14.1, §14.8 | ✅ done in F5; the blocking NVD scan was removed from CI on 2026-08-26 because its cold synchronization made delivery impractically slow |
| Account deletion/reset | RF-12 | ✅ done; synchronous self-service export intentionally removed, access/portability handled on request |
| Nightly insight batch | §9.8 | ✅ done in F5 |
| Per-file parse timeout (60 s) | §7.7 | Open — the 500k sample cap is in place, the wall-clock timeout is not |
| Invalidate other sessions on password change | §7.2 | Open |
| springdoc-openapi | §11.1 | Open |
| Spotless formatting plugin | §14.1 | Open — low value while one person writes the code |
| Row-Level Security | §7.6 note | Post-MVP, as the spec itself states |
| k6 load tests | §13.7 | Open — needs a staging environment with realistic data |
| Backup and restore drill | §14.5 | Open — documented in DEPLOYMENT.md, never rehearsed |
| Strava: daily reconciliation job | AUTOMATIC_SYNC step 2 | Open — without it, a webhook Strava never re-sends is a workout that only "Sync now" recovers |
| Strava: `provider_events` retention | AUTOMATIC_SYNC step 2 | Partly closed — disconnecting now deletes that athlete's rows. Still open: nothing removes them by age, and deleting the Hybrx account without disconnecting first leaves them behind, because they key on the Strava athlete id and no cascade reaches them (§7.12) |
| Strava: activity update and delete events | AUTOMATIC_SYNC step 2 | ✅ done — `create`, `update`, `delete` and deauthorization are all handled |
| Strava: official logo in the attribution | API Brand Guidelines | Open — the credit and links are in place as text; the Guidelines specify their logo image, which has to be downloaded from Strava's brand kit and cannot be produced here |
| Strava: activity list pagination | — | Open — the first sync reads one page (100 activities over 30 days), enough in practice, silently truncating if not |
| Athlete-authored memories have no ceiling | — | Open by choice — `CHAT_NOTE` and `PROFILE` are created by deliberate acts and are the athlete's own; only the generated ones are capped |

---

### 1.9 Synchronous self-service GDPR export intentionally removed
**Spec (RF-12):** an asynchronous downloadable export.
**Implemented:** no self-service archive endpoint. Password-confirmed account deletion and recorded-data reset remain; access and portability requests are handled through the privacy-notice contact process.

**Why:** generating a complete health-data archive inside a web request creates an unbounded database, memory and filesystem job as an account grows. A safe downloadable export would need bounded/asynchronous generation, protected temporary storage and expiry/retry handling. Until that architecture exists, the product must not promise an in-app ZIP.

**Operational requirement:** this does not remove GDPR access or portability duties. The contact workflow and legal response deadlines remain mandatory.

---

## 2b. Defects found by running the application

Recorded because they say something about the difference between "the tests pass"
and "it works". All are fixed; none would have been caught by the unit tests.

1. **`CHAT(64)` versus `varchar`.** Hibernate's schema validation refused to
   start: the migration declared `file_sha256 CHAR(64)`, JPA maps a String to
   `VARCHAR`. Fixed by migration V3 rather than by teaching the entity about
   `bpchar` — `VARCHAR` is what JPA maps to naturally and avoids CHAR's
   trailing-space padding.

2. **Stale package names inside JPQL.** Two queries named an enum by its
   fully-qualified path, and the restructuring rewrote Java imports but not
   strings inside annotations. The application failed at startup. Both now bind
   the enum as a parameter, which a package move cannot break.

3. **The AI starter refused to start without an API key.** Spring AI's OpenAI
   starter builds every model it knows — including image and audio — and each
   demands a key, so a missing key stopped the whole application. That is the
   opposite of the intended behaviour (§9.10). An `EnvironmentPostProcessor` now
   disables the model auto-configuration when no key is present, and permanently
   disables the model types the product never uses.

4. **JPA deferred the activity insert past the telemetry write.** The importer
   saves an activity through JPA and then writes its telemetry with plain JDBC in
   the same transaction. Hibernate had not flushed, so every telemetry insert hit
   a foreign key pointing at a row the database could not yet see, and every
   import failed. Fixed with `saveAndFlush` and a comment explaining why the
   flush is not optional.

### A second round, found by driving the UI in a real browser

The first four were found by starting the application. These five needed a
browser with its console open — a page can return HTTP 200 and still be broken.

5. **`@RestControllerAdvice` was catching the whole application.** Declared
   without a scope, it applied to every controller including Spring's static
   resource handler. A browser asking for a favicon we did not have raised
   `NoResourceFoundException`; the advice caught it as "unhandled", logged a
   stack trace and answered **500**. A routine 404 became an error on every page
   load, for every visitor. Now scoped with
   `@RestControllerAdvice(annotations = RestController.class)`, and the favicon
   exists.

6. **The Content-Security-Policy silently deleted every inline style.**
   `style-src 'self'` blocks `style` *attributes*, not just `<style>` blocks —
   so `th:style="'height:' + ... + '%'"` was dropped, and the weekly-volume bars
   and heart-rate zone bars rendered as flat lines. The browser reports it as a
   console warning; the page looks merely wrong. Heights now come from 21
   pre-declared classes in 5% steps (`bar-0` … `bar-100`), computed server-side.
   The policy was worth more than exact bar heights.

7. **Fonts were not on the public allow-list, and it broke sign-in.** `/fonts/**`
   required authentication, so on the sign-in page every font 302'd to `/login`
   and the browser rejected the HTML as a malformed font. Worse: Spring Security
   recorded that font request as the "originally requested URL", so a *successful
   login redirected the athlete to a `.woff2` file*. One missing entry in the
   matcher, two unrelated-looking symptoms.

8. **HTMX features that need `eval`, under a CSP that forbids it.** Two of them:
   `hx-on::after-request="this.reset()"` (the chat box never cleared) and
   `hx-trigger="every 3s [document.querySelector('.job-active')]"` — the second
   is the expensive one, because when the filter cannot be evaluated the default
   wins and **every open dashboard polled the server every three seconds,
   forever, whether anything was importing or not.** Both are now server-side or
   in `app.js`: the import fragment renders `hx-trigger` only while a job is
   actually running, so the server decides when polling stops.

9. **The side menu was painted behind the page.** The drawer was a child of the
   sticky navbar, which meant it lived in that bar's stacking context and sat
   underneath `.app-shell`. It was fully visible and completely dead — every
   click landed on the card behind it. Moved to `<body>` level with its own
   `z-index`. The checkbox that drives it also lost its `hidden` attribute, which
   had been quietly removing the menu from the keyboard tab order.

10. **The job list refreshed; the numbers it had just changed did not.** An
    import alters an athlete's training load, so it alters their readiness score.
    Only the job list was polling, so the athlete watched a job turn COMPLETED
    while the ring above it still showed the figures from before the import, and
    nothing short of a manual reload corrected it. The poller now returns the
    dashboard hero alongside the job list, marked `hx-swap-oob`, on the single
    response where the last job finishes — no extra request, and no polling of
    the dashboard itself. How it knows the import just finished, with no
    client-side state: the page only polls while a job is running, so a poll that
    finds nothing running is by construction the poll straight after the last one
    ended.

11. **`th:if` and `th:replace` on the same tag: the condition never runs.**
    Thymeleaf evaluates `th:replace` *first* — the host element is gone before
    the condition would be checked — so the fragment is always included. Found
    because the out-of-band hero reads `${summary}`, which is only in the model
    when the hero is wanted, and the always-included version threw a null pointer
    on the standalone `/import` page. The condition has to sit on a wrapping
    `<th:block>`.

### The one that would have shipped

12. **The coach could never have worked in production.** `ChatClient` was declared
    with `@ConditionalOnBean(ChatModel.class)` on a `@Bean` method in an ordinary
    `@Configuration`. Spring Boot evaluates those conditions while user
    configuration is processed, *before* auto-configuration registers the model,
    so the condition never matched and the bean was never created. With a valid
    API key and a healthy `OpenAiChatModel` in the context, `ChatService` found no
    client and answered "not available right now" — permanently, with nothing
    above DEBUG in the logs to explain it.

    Every test passed throughout, because every test and every manual run
    exercised the keyless path. It was found by starting the application *with* a
    key for the first time and asking a question. `@ConditionalOnBean` is
    documented as reliable only inside auto-configuration classes; this was not
    one. The condition is gone: `AiConfig` now resolves an `ObjectProvider<ChatModel>`
    at bean-creation time, when every definition exists, and wraps the result in
    `CoachClient` so absence is a value rather than a condition on existence.
    `AiConfigTest` asserts the client is built when a model is present.

13. **Ten retries, twenty-two minutes, one held slot.** Spring AI defaults to
    `max-attempts: 10` with a backoff of 2s, 10s, 50s, then 180s capped — about
    22 minutes of retrying for one message, against the single retry §9.2
    specifies. Worse than slow: the athlete's request hangs throughout and holds
    one of the 20 concurrent call slots, so a provider outage exhausts the pool
    and everyone else is told the coach is busy. Measured before the fix at over
    two minutes and still climbing; after, 4 seconds and one retry. Client errors
    are now excluded outright — retrying a 401 ten times turns one bad key into a
    burst of pointless traffic.

14. **The Strava card existed and could not be reached.** The connector shipped
    complete — OAuth, token refresh, webhook, "Sync now", disconnect — with its
    card rendered only by `templates/importer/index.html`, the `/import` page.
    Nothing in the interface links to `/import`: the hamburger points at
    `/dashboard#import`, and the dashboard embeds the upload form directly. So the
    single button that connects an account was reachable only by typing the URL,
    and the reasonable conclusion from the outside was that the feature had not
    been built. The card is now on the dashboard, the menu has an entry for it, and
    the three actions redirect to `/dashboard#strava-card` instead of stranding the
    athlete on a page with no navigation.

    The build was also red on `main`: two ArchUnit rules the new code violated
    (a repository returning a record from the service package, and the outbound
    `RestClient` matching a ban meant for inbound web types). Both are fixed —
    the first by moving the record to `dto`, the second by narrowing the rule to
    what it was written to prevent.

The lesson is the ordinary one: mixing an ORM with raw JDBC, and moving packages
with a script, both create failure modes that only a running system reveals —
and a strict CSP creates a third kind, where the security control works exactly
as designed and the feature it disabled fails in silence. Every one of #6, #7 and
#8 was the CSP doing its job. None of them announced itself as an error to
anybody except the browser console.

---

## 3. Decisions taken where the spec was silent

- **Staying on `gpt-4o-mini`, with Gemini evaluated and rejected (July 2026).**
  Worth recording so nobody re-runs the comparison. Gemini 2.5 Flash-Lite is
  cheaper today ($0.10/$0.40 per 1M tokens against $0.15/$0.60), but it is
  retired on 16 October 2026 and its successor, 3.1 Flash-Lite, costs
  $0.25/$1.50 — more than double gpt-4o-mini on output. At 1,000 users the
  switch would save roughly $24/month until October and then cost about $71/month
  more. Embeddings point the same way: `text-embedding-3-small` is $0.02 per 1M
  against `gemini-embedding-001` at $0.15, though at our volumes that difference
  is under a euro a month either way.

  Two things make this reversible rather than a commitment. Only one class names
  the provider (`AiAutoConfigurationToggle`, for a property key); everything else
  goes through `ChatClient` and `EmbeddingModel`. And `gemini-embedding-001`
  supports `outputDimensionality: 1536`, which matches the existing
  `VECTOR(1536)` column and its HNSW index exactly — so a swap needs no
  migration. (pgvector caps HNSW at 2,000 dimensions, verified against the
  running database, so Gemini's default 3072 would *not* fit.)

  If the provider is ever made switchable rather than swapped, `ai_memory` needs
  a column recording which model produced each vector. Both models emit 1536
  dimensions, so mixing them raises no error and silently returns meaningless
  similarity scores — the coach recalls the wrong things and nothing reports it.

- **Old conversation is compacted into a note, not simply deleted.** `chat_messages` was the only
  table of athlete data with no ceiling — telemetry expires after thirteen months, memories are
  capped, provider events go on disconnection — while the coach only ever reads the last ten
  exchanges, so everything older cost storage and returned nothing. A nightly job turns each
  athlete's oldest messages into one `CHAT_SUMMARY` memory and then removes them, which bounds the
  table and hands the coach back something it can actually recall.

  The order is the safety property, and it is the mistake V5 warned about in writing: summarise,
  store, verify it was stored, *then* delete. A provider outage, a rejected note or an empty answer
  all leave the messages exactly where they were, to be tried again tomorrow. Only a literal
  `NOTHING` from the model — a transcript of small talk — deletes without storing.

  `CHAT_SUMMARY` is its own source rather than reusing `CHAT_NOTE`, because the two must have
  different lifetimes: pruning has to be free to drop old summaries and must never drop a note the
  athlete deliberately asked for. It also reads differently on the memory page, where "you told me
  this" and "I compressed this from an old conversation" are not the same claim.

- **Memory pruning counts and deletes the same set, which it previously did not.** The cap fired
  when an athlete's *total* memories passed 500 but the delete only touched `INSIGHT` rows past an
  offset of 500 among insights alone — so somebody with four hundred notes and two hundred insights
  triggered a prune that deleted nothing, and the ceiling was decorative. Both sides now count
  everything the application generated, capped at 300. Notes the athlete asked for are outside it
  entirely: they grow slowly because each takes a deliberate act, and no storage limit justifies
  deleting something a person said to keep.

- **A schedule is a session, and an athlete has several.** V9 assumed push/pull/legs was three days
  of one plan, with a unique constraint pinning one plan per athlete. What an athlete actually
  names, opens and follows is the single session — "Push Day" — and they keep several side by side,
  so V11 removes the intermediate "day" level entirely: a plan *is* a day. Every existing day became
  a plan of its own, keeping the name the athlete typed.

- **One row per set, because real schedules climb.** An exercise used to carry one set count, one
  rep figure and one rest time, which can only describe a routine where every set is identical. 8
  reps at 10 kg, then 6 at 17, then 4 at 22 is the normal case, and "3 × 6, 90s" throws away the
  part being followed. Weight is numeric and reps stay text: a weight is compared and progressed and
  17.5 is ordinary, while "8-10", "max" and "30s per side" are all real and nothing adds them up.

- **The tick lives on the template, and that is a compromise, not a design.** A plan is what you
  intend; ticking sets during a workout is a log. Putting the flag on the set means last week's
  ticks are still there next week, which is why a schedule has a "clear ticks" action. Real
  per-session history — every workout kept separately, weights compared over months — is a bigger
  feature and a different table, and doing it badly now would be worse than doing it later.

- **The tick is a submit button, not a checkbox.** A checkbox that submits itself needs an inline
  handler, and `script-src 'self'` blocks those — this codebase has already shipped three controls
  that silently did nothing for exactly that reason. A button that posts works with no JavaScript at
  all, which also matters in a gym on a bad connection.

- **The gym routine is one aggregate, not three tables with three repositories.** Days and
  exercises have no meaning apart from the plan they belong to, and treating them as one thing buys
  something worth more than tidiness: the tenant is checked once, at the root. Load the plan by
  `(id, userId)` and everything reached from it is necessarily the caller's. Three repositories
  would have meant a `findById` per level, each one a chance to forget the check and hand back
  somebody else's routine — so days and exercises have no repository at all.

- **A routine is not an activity.** `activities` holds sessions that happened and were measured; a
  routine is what the athlete intends to do, with no date, no heart rate and no place in the
  training load. Putting it there would have meant a column saying "this one is not real", and
  every query in the application having to remember it.

- **A model attribute is never called `session`, `param` or `application`.** Thymeleaf reserves
  those names for the servlet's own context objects, and a model attribute by one of them is
  silently shadowed. The Tracker shipped with `model.addAttribute("session", workout)`: it compiled,
  every test passed, and the page died the moment a browser asked for it — `${session.planName()}`
  resolved to the HTTP session's attribute map, so pressing "Esegui Scheda" produced a 500. Nothing
  in the compiler or the Spring context can see this, so `ReservedTemplateVariableTest` reads the
  controllers and fails the build on the name.

- **Every edit in the builder and the Tracker answers twice: a swapped fragment for HTMX, a
  redirect for a plain form post.** Not for smoothness. The Tracker is open on a phone propped
  against a rack, and a redirect after every tick reloaded the page and scrolled it back to the top,
  so the athlete hunted for their place after every set. Each page's mutable part is therefore one
  fragment, rendered by both paths, so the two can never drift. Every form keeps its `th:action`:
  `hx-post` is the enhancement, and with scripts unavailable — in a gym, on gym Wi-Fi — every button
  still works.

- **The whole builder is swapped, not the row that changed.** Adding a set changes the set list, the
  "3 esercizi · 12 serie" count and whether "Esegui" is still disabled. Deciding which of those to
  update separately would be three chances to leave the page showing something untrue, to save a few
  hundred bytes.

- **The destructive-confirmation handler runs in the capture phase.** HTMX binds its listener on the
  form element; a document-level listener bubbles afterwards, so by the time it asked "are you
  sure?" the request had already gone. It captures instead, and cancelling calls `stopPropagation` —
  `preventDefault` alone only stops the browser's native submit, which for an `hx-post` form is not
  the thing that would have deleted anything.

- **"Analizza" reads the photograph. It used to invent one.** The mock appended a canned push-day
  template and never looked at the image, behind a 1.4-second fake delay whose only job was to make
  that believable. It is a real vision call now, and three constraints define it: **nothing is
  stored** (the bytes go to the model on the request and are gone when it ends — no file, no column,
  nothing to delete afterwards); **several images are one call**, because a schedule is routinely
  two sheets or four screenshots and reading them together is both cheaper and more accurate than a
  call each; and **the reply is untrusted input**. That last one is not ceremony — the string was
  written by whoever printed the schedule, photographed by the athlete, retyped by a language model,
  and is later read back to the coach as part of their history, so it is capped, stripped of angle
  brackets and control characters, and reduced to one line before it is offered to the database.

- **The scan uses a tool-free client.** `CoachClient` now holds two clients over the same model, one
  with the tool catalogue and one without. Tools earn their cost in a conversation, where the
  athlete may ask about anything; on a one-shot analysis whose entire input is already in the prompt
  they are a way for the model to decide, unpredictably, to make several more billed round trips
  before answering.

- **A scan appends; it never replaces.** The athlete may be photographing the second page of a
  printout, and something as fallible as reading a phone photo must not be able to wipe exercises
  they typed by hand. Anything wrong is corrected with the same Remove buttons as everything else.

- **Reading the photo happens outside the transaction.** The call takes seconds, and the pool holds
  ten connections. One held open for the length of a model call is one no other page can have.

- **Static assets are fingerprinted and cached for a year; HTML stays `no-store`.** Spring Security
  applies `no-store` to every response, which is right for a page holding one athlete's data and
  pure waste for a stylesheet — the browser was forbidden from keeping anything, so opening any page
  re-downloaded ~337 KB. Content fingerprinting is what makes the long cache safe: `/css/app.css`
  becomes `/css/app-<hash>.css`, a deploy is a new URL, and nobody can be served a stale file.
  Security still owns the HTML, because it sets `Cache-Control` only when nothing else has.

- **Chart.js is loaded by the page that draws charts, not by the layout.** It is 205 KB, the largest
  thing this application serves, and exactly one page uses it. Every athlete was downloading it to
  look at a gym schedule on their phone.

- **A request in flight has to be visible even where no indicator exists.** Pressing Remove on a
  schedule showed nothing at all for the length of the round trip — no dimming, no disabled button —
  which on a phone reads as a dead control, so the athlete pressed another one and the first swap
  landing a moment later looked like the second press had caused it. The row was never late; there
  was nothing on screen saying anything was happening. `.htmx-request` now dims the form and
  `hx-disabled-elt`, declared once on each fragment root and inherited, disables the button pressed.

- **The workout history is not a nicety, it is the only way back in.** Notes written mid-workout and
  the coach's closing analysis were stored and then unreachable: nothing linked to `/sessions/{id}`
  and there was no list, so leaving the tracker lost the URL for good.

- **Deleting a schedule keeps the workouts logged from it.** `workout_sessions.plan_id` is
  `ON DELETE SET NULL`, and each session carries the schedule's name as it was on the day. Tidying
  up an old routine must not erase the record of having trained it.

- **Five hundred workouts per athlete, as a rolling register.** Roughly two years at four sessions a
  week, so nobody trains into it. Starting the 501st retires the first: refusing to start would
  block today's training because of a workout from two years ago, which is backwards for a limit
  whose job is to bound a table, not to ration anything. Age decides which goes, whether it is
  finished or not — the case this exists for is a loop pressing "Esegui", every session it creates
  is unfinished, and a prune that spared unfinished ones would find nothing to free. An unfinished
  workout old enough to be the oldest of five hundred was abandoned; the one being tracked right now
  is always the newest.

- **Notes save themselves on blur, and the Save button is hidden from JavaScript.** Writing a note
  between two sets should be type-and-move-on; the note that gets lost is always the one written in
  a hurry. Hiding the button from CSS would have been the obvious way and the wrong one: with
  scripts unavailable there is no blur handler either, so the button has to still be there.

- **`[hidden] { display: none !important }`, globally.** The browser hides the attribute with its
  own `[hidden] { display: none }`, and *any* author rule setting `display` outranks a UA rule — so
  `.btn { display: inline-flex }` silently un-hid every button hidden by script. It shipped: "Salva
  nota" stayed on screen after being hidden, and the "Salvata" confirmation, hidden in the markup
  and styled `display: inline-block`, was never hidden at all and sat there permanently saying a
  note had been saved that had not been. One rule fixes every use of `hidden` in the application,
  and `!important` is the point rather than a shortcut — the attribute has to outrank whatever class
  the element happens to carry.

- **Goals are a table, and they are not disciplines.** A discipline is what the athlete *does* —
  running, weights — and decides which figures the dashboard can compute at all. A goal is what they
  are doing it *for*: two athletes who both tick "running" want different things from the coach if one
  is training for a marathon and the other runs to clear their head. One row per goal, like
  `user_disciplines`, so the eleventh goal is a value in an enum rather than a migration plus a column
  plus a form field plus a query.

- **The target weight has a floor at BMI 18.5, and it blocks rather than warns.** This is the one
  place the application refuses something an athlete typed about their own body, so it is worth being
  precise. A tool whose job is to nudge daily behaviour towards a number should not accept a number
  below the underweight threshold. There is deliberately **no ceiling**: BMI cannot tell muscle from
  fat, and a lean heavily-muscled athlete sits above 25 with nothing to lose — refusing their target
  would be the guardrail pretending to know something it does not. Without a height there is no floor
  and nothing is refused, because guessing a height in order to refuse somebody would be arbitrary and
  impossible to satisfy. A warning that can be clicked past is a warning the product has decided not
  to mean, so it blocks.

- **Waist and wrist are stored; body fat is not derived from them.** The measurements are useful on
  their own — a waist that shrinks while weight holds is exactly what recomposition looks like, and
  that needs no inference. A percentage does: circumference methods carry an error of four to five
  points on an individual and need inputs this profile does not ask for. Printing "BF 18.4%" two
  centimetres from a banner saying we give no health advice is a contradiction the athlete would
  notice.

- **The medical disclaimer has no dismiss button.** The sentence is the boundary of what this
  application does. A boundary that can be clicked away is one the product has decided not to mean, so
  it is styled as a statement — no accent colour, nothing that looks interactive.

- **Nutrition targets are derived from the profile, not stored.** A stored target would be a second
  copy of something computed from weight, height and age — data the athlete can change at any moment —
  and the two would disagree the first time they corrected their weight. Deriving also means the card
  works the day it ships with no form to fill in first. With no weight there are no targets at all:
  the card shows amounts without a ceiling, because a progress bar against a number invented from
  nothing is worse than no bar.

- **A logged meal is immutable; correcting one means deleting it.** An edit form would have to answer
  "what did the numbers used to be", and the answer is not worth a column. Delete and log again is one
  action for the athlete and one row for the database.

- **Every macro is nullable, and null is not zero.** "Two glasses of water" has hydration and nothing
  else; an estimate off a photograph may give kcal and fat and no honest figure for the rest. Null
  means "not known"; zero would mean "none" and drag every total down — the same distinction V1 makes
  for a missing power reading.

- **The macro colours are the one exception to monochrome icons.** Carbohydrate, protein, fat and
  hydration are four quantities read at a glance, and a colour separates them faster than a word. The
  colours live in the stylesheet against a class per row, so the template names none of them.

- **Bar widths come from classes, not a style attribute.** `style-src 'self'` with no
  'unsafe-inline' blocks an inline style, so an inline width would leave every bar at zero — the
  fourth time in this codebase that a strict CSP has silently disabled a feature that looked fine in
  review. Twenty classes at five per cent are finer than the eye reads on a 4px bar.

- **The photo rules are shared, not copied.** Reading a schedule off a printout and estimating a meal
  from a plate are different features with identical obligations: the same allow-list of image types,
  the same size ceiling, the same fence-stripping and the same sanitising of what comes back. Two
  copies of "what counts as an image we are prepared to send" is how one of them ends up accepting a
  PDF.

- **The Tracker links to the dashboard's chat, not to a thread of its own.** A per-workout
  conversation is the tidier-sounding option and the worse one. The coach learns about the workout
  from the logged sets and the notes — `getGymTrainingContext` — not from the conversation, so a
  fresh thread would buy no context and would cost the last few exchanges that make the coach sound
  like it knows the athlete. Memory is settled by the same argument: `ai_memory` is per athlete and
  conversation-independent, so what the coach remembers is identical either way. A separate thread
  would need a link from `workout_sessions` to `chat_conversations`, a conversation list to read it
  from, and more rows in a table that already keeps empty conversations after compaction.

- **A link into the chat pre-fills the question; it never sends it.** The Tracker's "ask the coach
  about this workout" arrives with the text typed and waiting. A link that spends a billed call on a
  question the athlete has not read is not a link, and one that can be followed twice is worse.

- **A logged workout can be deleted, and the cascade is the entity's, not the service's.**
  `WorkoutSession` owns its exercises with `cascade = ALL, orphanRemoval = true`, each exercise owns
  its sets the same way, and both foreign keys are `ON DELETE CASCADE`. Deleting the root is
  therefore complete at both levels by construction; a hand-written "sets, then exercises, then the
  session" would be a third place to keep in step with the other two. Deleting a workout never
  touches the schedule it came from — verified against a real database, plan intact.

- **Embeddings are uncapped in both directions, and the second direction is the one that is easy to
  get wrong.** They are recorded in the ledger but neither counted against the daily cap nor refused
  by it. Refusing one would mean paying for the completion that needed it and then discarding the
  notes: the ledger poorer and the answer worse. Nothing unbounded follows, because every embedding
  hangs off a completion and completions are what the cap counts. The first version of this reserved
  an embedding through the cap, which meant a nightly insight could be generated, billed, and then
  thrown away because storing it was refused.

- **The .FIT upload left the dashboard for its own page.** Connecting an account once is the path an
  athlete should take; dragging files across is the fallback for people who do not sync, or who are
  importing old history. A fallback does not belong on the screen everybody sees every day. The
  menu entry is now a real page rather than an in-page anchor, and the Strava card stopped being
  rendered twice — one connection state, one place showing it.

- **The coach reads the notes from logged workouts, not just the numbers.** "Modificato rispetto al
  piano" says a weight changed; "spalla dolorante, scesa a 40" says why, and only one of those is
  worth adjusting next week over. The notes were stored from the tracker's first day and read by
  nothing: the closing analysis saw them once and after that they existed only in the database.
  Trimmed to 300 characters each, because five workouts of unbounded free text would be the largest
  thing in the prompt and the athlete pays per token. The coach's own cached summary is deliberately
  left out — feeding a model its own words back costs tokens to tell it what it already said.

- **The first letter of an exercise name is raised on the way in, not in CSS.** `text-transform:
  capitalize` is one line and turns "flat bb press" into "Flat Bb Press" and "RDL" into "Rdl".
  Raising exactly one letter leaves both alone. Done in the service because the name is copied into
  every workout logged from the schedule and read back to the coach as history: a capital that
  exists only in a stylesheet is absent from both. A `::first-letter` rule covers names already
  stored in lower case, so no migration was needed.

- **A deletion on Strava is applied immediately and locally; an import is queued.** The two are
  treated differently on purpose. Creating or updating a workout needs a fetch from the API, so it
  goes to the import queue and may be dropped when that queue is full — the workout is delayed, and
  the next sync re-reads it. A deletion needs no network at all, and dropping one would be
  permanent: a workout removed on Strava simply stops appearing in the list a later sync reads, so
  nothing would ever rediscover it. The Agreement gives 48 hours; a queue with no ceiling on its
  backlog is not a way to promise that.

- **Revoking access from Strava's own settings does exactly what the Disconnect button does.** Both
  are the athlete withdrawing the application's access, and the Agreement makes no distinction. The
  webhook path skips only the revocation call, which by then has already happened. The flag arrives
  as the *string* `"false"`, not a JSON boolean — read as a boolean it would silently be `false`
  and the revocation would be lost, which is why it is compared as text and tested.

- **Disconnecting Strava deletes the workouts it imported.** The API Agreement requires all data
  about an end user to be deleted once they cancel the application's access, and the alternative —
  keeping activities sourced from an account we no longer have permission to read — is the kind of
  quiet non-compliance nobody notices until an audit. It is destructive, so the button says so in
  plain words before doing it and asks for confirmation; `.FIT` uploads are untouched, because they
  never came from Strava. The warning is not decoration: it is the only thing standing between a
  misread button and an athlete's history.

- **The Strava connector has two switches, not one.** `enabled()` covers what
  OAuth needs (client id, secret, token encryption key) and gates the connect
  button and "Sync now"; `webhookEnabled()` covers the verify token and the
  subscription id and gates automatic import. One flag over all five would have
  made the manual path wait on the automatic one, which is backwards: Strava only
  issues a subscription id *after* the application is deployed and answering the
  verification call, so a server with OAuth and no webhook is the normal state on
  the way in, not a misconfiguration.

- **The architecture rule "services do not depend on the web layer" now lists
  inbound packages instead of banning `org.springframework.web..` wholesale.**
  The rule exists so business logic cannot reach for the request — `HttpServletRequest`,
  `@RequestParam` binding, `MultipartFile`, the request-scoped thread local — which
  is what makes a service impossible to call from a scheduled job. An outbound
  HTTP client carries none of that; `StravaClient` works identically from a
  worker. The old wording failed it purely because Spring files `RestClient`
  under a package beginning with "web", so the rule was rejecting a name rather
  than a dependency. `MultipartFile` in a service is still a violation, which is
  why `UploadService` takes a `byte[]`.

- **`SupportedLanguage` as a closed enum.** The language tag arrives from user
  input (query parameter, cookie, form). Validating against a fixed set means an
  unexpected value can only fall back to the default, never be stored or
  reflected back.
- **Storage layout `{root}/{userId}/{uuid}.fit`.** The spec requires
  server-generated paths (§7.7); this is the concrete shape, and it also makes
  deleting an account's files a single directory removal.
- **Clamping out-of-range device values** rather than failing the import. One
  implausible spike from a sensor should not cost the athlete an entire session.
- **Missing metrics stored as NULL, never 0.** A watch without a power meter has
  no power reading; recording zero would look like real data and drag every
  average downwards.

- **A photograph the athlete sends is read once and never stored — in the chat and
  under the notes alike.** The image travels as bytes for the length of one
  request: no file, no column, no job. What can survive is one line of text the
  athlete has confirmed. That is also why the notes page *proposes* a note instead
  of saving one: a memory is read back into every later prompt and is about their
  body, so a sentence written from a picture by a machine and stored unseen is the
  one kind of memory nobody would want.

- **In the chat the image goes on the ordinary chat call, not through a second
  reader.** The obvious implementation reads the photograph with
  `PhotoReadingService` and pastes the reading into the question, which is a
  second billed completion to tell the coach something it could have seen itself —
  and a game of telephone where it answers a description instead of the picture.
  Attached to the user turn, the coach reads it with the conversation, the
  athlete's history and its own tools in hand, `saveAthleteNote` among them: for a
  photograph, "remember this" needed no new machinery.

- **`SchedulePhoto` renamed to `UploadedImage`.** By the time four features shared
  it the name was describing one of them. A type named after its first caller is a
  type the fifth caller either duplicates or uses while wondering what a
  screenshot has to do with a gym schedule.

- **`/` is a public landing page, and the dashboard moved to `/dashboard` alone.**
  Until now the address of the application was the dashboard, so somebody who had
  never signed up typed the domain and met a password box: no sentence about what
  Hybrx is, what it will not do, or what it costs. A product that has to be
  explained before it is worth an account cannot open on a form. `LandingController`
  answers `/` and does one thing — send an athlete who already has an account to
  their dashboard, and everybody else to the vetrina. The check is
  `CurrentUserProvider.find()` rather than "did somebody just sign in", because a
  remembered device is authenticated without typing a password and must land on its
  own week like any other.

- **The landing page does not use `layout.html`, but does load `app.css`.** The
  shared layout is the application — top bar, drawer, bottom bar, the athlete's three
  appearance choices — and none of it means anything to a visitor with no account:
  every entry in that menu would bounce them back to sign-in. So the page carries its
  own skeleton and its own navigation. What it does share is everything visual: the
  palette, the two self-hosted fonts, the drawn background and the brand fragment all
  come from `app.css`, loaded before `landing.css`. A vetrina that does not look like
  the product is advertising a product that does not exist. `landing.css` adds only
  the wide-page layout the application has never needed, every class prefixed `lp-`,
  and not one colour of its own: the two surfaces it needs that the app does not — the
  band that sinks below the page, the chassis of the drawn phone — are `color-mix()`
  of the real background, so they follow it if it ever moves.

- **The phone on the landing page is drawn, not photographed.** A screenshot weighs
  hundreds of kilobytes and is out of date at the next release. The same home reduced
  to its three marks — the readiness ring, the week in seven tiles, a line from the
  coach — is a few lines of SVG that stay sharp on any screen and take their colours
  from the same tokens as the real thing.

- **The mobile menu on the landing page is a checkbox and a sibling combinator, with
  no JavaScript at all.** Same mechanism as the application's drawer, for the same two
  reasons: the Content-Security-Policy has no `unsafe-inline`, and a menu that waits
  for a script to arrive over a phone connection is a menu that does not open when
  somebody first taps it. The page ships zero bytes of script.

- **The plans section says out loud that payments are not switched on.** They are
  placeholders in the product and a proposal in the deck, and the landing page is the
  one place where that distinction would be easy to blur and expensive to have blurred:
  somebody who signs up today must not discover it afterwards. One sentence, and a test
  that keeps it there.

- **The colour can be picked before there is an account, and the pick is CSS.** The vetrina and the
  sign-up form have no athlete to read a preference from, so they cannot carry `data-accent` — the
  server writes that attribute and there is nothing yet to write. A group of radios plus
  `:root:has(.accent-pick[value="…"]:checked)` sets the same two custom properties on the same
  element the derivations live on, so the whole page follows: fills, lines, ink, glows and the
  gradient in the mark. Three rules, one per non-default colour; pink needs none, because pink is
  `:root`. Where `:has()` is unsupported the selector is invalid, the rule vanishes and the page
  stays pink — the right degradation for a decoration, and still not a byte of JavaScript on a page
  that has none. `AccentTest` reads both the public rule and the `data-accent` one and compares
  them, because two copies of a pair of hex codes is exactly the drift that class exists to stop.

- **The sign-up form asks for the accent, and nothing else.** It is the one preference worth taking
  at that moment: it costs a tap, it is visible immediately, and unlike a weight or a goal it cannot
  be wrong. On the vetrina the choice lasts as long as the page — there is nowhere to keep it — but
  the same row of dots on the form is a real field, so somebody who decided while reading arrives at
  their first screen in their own colour instead of everybody's pink. The value is read through
  `Accent.fromIdOrDefault`: an invented one becomes pink rather than failing the form, because
  refusing an account over a colour would be absurd, and matching it against the enum is also what
  stops a hand-made value ever reaching the `data-accent` attribute.

- **The colour dots are in the landing bar itself, and the two buttons went into the menu instead.**
  They started inside the mobile menu panel, which meant on a phone only somebody who opened the
  hamburger ever saw them — "altrimenti gli utenti se la perdono". A control whose whole job is to
  say "this application lets you choose" cannot be behind a tap nobody takes. So the group left the
  panel for the bar at every width, and `Accedi` and `Crea un account` took its place at the bottom
  of the panel, full width: on a phone that is where somebody looks for them anyway, and the hero
  repeats both a thumb's length below.

  The dots' tap target drops from 44px to 26px in the bar, which is the only place in the
  application under 44 and is worth writing down. Four 44px targets are 176px; on a 320px phone,
  beside the mark and the hamburger, they do not fit. The choice was smaller dots or dots nobody
  finds, and missing here neither deletes nor sends anything — it picks the colour next door, which
  is visible instantly and corrected by the next tap. In the sign-up form, where the same row is a
  real field, the full 44 stays.

- **The agenda page shows the week first, then asks its questions.** The three intake questions and
  the "ask Hybrx for a week" button opened the page, so the first thing an athlete met was a
  questionnaire. Asked to be turned round — "La tua settimana deve essere per prima poi le tre
  domande" — and it reads better that way too: the page is opened to see how the week stands, and
  both forms under it are what to do *after* looking. The questions stay attached to the button that
  uses them rather than to the page, because they are the premise of that one request.

- **The second week of rows became a calendar of the whole month.** The grid used to grow next
  week's seven rows at the weekend, so it showed a fortnight on a Saturday and one week on a
  Wednesday: what lay beyond Sunday depended on the day somebody happened to look. It is now always
  its own seven rows, with a month calendar underneath — "la settimana prossima deve mostrare
  calendario del mese completo". Whole weeks, Monday-first, the days spilling in from the months
  either side drawn quieter but still real, so the columns are weekdays all the way down.

  The calendar says *where*, not *what*: seven columns on a phone hold a number and no room for a
  discipline, and the detail already has two homes — this week's rows above it and the list below
  for everything past them. Every day from today on is a link that reopens the page with the form
  already on that day; a link and not a script, because the policy has no `unsafe-inline` and a
  calendar that comes alive only once a file arrives does nothing on a slow connection. Days already
  gone are plain text, since nobody plans backwards. One method decides how far the calendar reaches
  and how far a session may be moved, so a drawn day and a droppable day cannot drift apart.

- **Only three disciplines can be planned: running, walking and the gym.** Asked for directly, and
  the line it draws is worth keeping straight against `selectable()`. That list answers "what do you
  train", which is a declaration and may name a bike or a pool. This one answers "what are you doing
  on Thursday", and each of these three is something the application can then follow all the way
  through — a schedule to load, a distance to compare, an imported activity to close the day with. A
  planned swim is a row nothing ever closes.

  The dropdown offering three is not the control: the server accepts three too, or changing the
  posted value would plan a swim — verified by posting one, which is refused. The exception is a
  session that already carries something else, planned before the list narrowed or accepted from a
  coach's week (held to the athlete's declared disciplines instead): the edit control keeps its own
  discipline in the list and the parser accepts it, so moving one to another day cannot silently
  turn it into a run.

- **"Chiedi una settimana a Hybrx" moved to the top of the agenda, closed, and took the disciplines
  in with it.** It was the last thing on the page, open, with its three questions spread out under
  it — four fields and an expensive button below the week, the calendar and the manual form. Asked
  to be turned round: "mettilo in alto per primo compresso… Così togliamo dal fondo che è inutile",
  and down there it genuinely was. Anybody who had scrolled that far had already planned by hand,
  and anybody who wanted a week from the coach had to scroll past everything to find it.

  Closed rather than open, because it is the only control on the page that spends an interaction: one
  left open invites a press out of habit, and this asks for a decision every time. It is a whole card
  folded carrying its own heading — the same shape as the goals page's "cosa alleni?" — so the two
  now share one rule rather than having two copies of it to drift apart.

  **What is inside it now includes the disciplines,** and that is a fix rather than a fourth
  question. The coach's proposal is bounded by the disciplines the athlete has declared, so somebody
  who had never opened the goals page could press the button, spend the interaction, and be handed an
  empty week with nothing on screen saying why. Asking on the form that spends is what makes the
  button work the first time it is pressed. `TrainingLoadForm` is its own small form rather than
  `GoalsForm`, which also carries the goals and the target weight: a request for a week has no
  business writing a marathon. Two `@ModelAttribute`s on the one POST, because the three questions
  are a shared fragment whose field names belong to it — and the two sets of names do not overlap.

  **Closed, the summary is the button.** The first attempt made it a quiet heading row like the
  goals fold, and the answer was "NO il bottone deve rimanere così!" — right, because this is the
  page's main invitation and an invitation dressed as a heading is not seen. So the summary carries
  the primary button's own classes: closed, what you see is the wide pink button with its glow that
  used to sit at the bottom of the page. Open, it stops being one — no fill, no glow, ordinary ink —
  and the pink goes back to the submit at the end of the form. Two identical pink buttons on one
  screen, one that opens and one that spends an interaction, would be indistinguishable, and the one
  that spends has to be the only one.

- **"Cosa alleni?" became the whole goals page: one list of seven, each opening its own goals.**
  Running, the gym, walking, trail, CrossFit, Hyrox and obstacle racing were spread across a
  discipline list and four separate cards below it, so declaring "I run" and saying "I am training
  for a 10k" were two different places on the same page. They are one row now: tick it, say how many
  sessions a week (and how many kilometres, where a weekly total means something), and open "i tuoi
  obiettivi" underneath — the same checkboxes as before, moved rather than rewritten.

  **CrossFit, Hyrox and OCR are goals that sit in the discipline list,** which sounds like a
  contradiction and is not. They belong there because that is how somebody who does them describes
  themselves — not as a variety of gym work. They stay goals because each is a thing you train *for*,
  each carries its own question (the WOD, the race, the obstacles and the distance), and none is a
  sport a watch records: nothing arrives from Garmin saying "Hyrox", which is exactly why they are
  not in `SportType`. Ticking one means running and the gym in the coach's eyes — without that rule
  an athlete who ticked Hyrox and declared no discipline reached the proposal parser with an empty
  allowed set and had every session dropped, having just spent an interaction.

  Cycling, swimming and "other training" left the declarable list: nothing downstream could do
  anything with them — no schedule to write, no distance to compare, and the coach plans neither.
  They remain perfectly good names for an imported activity, which is what `selectable()` is for.
  `declarable()` is the narrower list and the line between the two is now written down.

  Weekly kilometres are asked of running and trail only. `isDistanceBased()` asks whether a distance
  *means* anything for a sport — it does for a walk, and the dashboard is right to compare one.
  `declaresWeeklyKm()` asks whether somebody sets themselves a weekly total, and nobody plans their
  week around how far they will walk. Two questions, two methods.

  Weight stayed a card of its own: it is not a discipline and opens under nothing. It is what you
  want the body to do while you train, whatever you train.

- **Two palettes that move the surfaces, not just the accent.** "Tactical Performance" — volt yellow
  on asphalt — and "Clinical Bio-Tech" — mint and ice on slate. They are the first accents that also
  change the ground they stand on, and they have to be: volt on true black is a torch in a dark
  room, on anthracite it is a marking on a road; mint on the same near-black as everything else is
  just the Tiffany accent again. Half of what each one is, is its background.

  The two coded values per accent stay in their own rule, which is what `AccentTest` has always
  insisted on — a new colour is a pair of hex codes in one place, not a hunt through the stylesheet.
  The surfaces are a second rule underneath, so an accent that wants no background writes nothing
  extra.

  `:not([data-theme="light"])` rather than a second block for light mode. The light palette is
  declared higher up the file, so a per-accent block written below it would win on source order and
  hand somebody who stepped into the sun a sheet of anthracite. The negation simply does not apply
  in light mode — and it is also what keeps the older rule standing: no accent hand-writes a second
  palette for light, which is the duplication that drifts.

  Both selectors — the server-written attribute and the radio on the public pages — are grouped into
  one rule rather than repeated. Five surface values is more than enough for two copies to diverge,
  and the way that would show is the vetrina previewing a palette the application does not have.

- **The day of eating turns at 03:00; the waking day still turns at 05:00.** Two boundaries, because
  they answer two different questions. A plate finished at half past midnight belongs to the evening
  somebody is still having, so `dayOfEating` files it under yesterday — moved from 05:00 to 03:00 on
  the grounds that by three even a long dinner is over, and anything eaten after that is breakfast.
  `wakingDay` stayed at 05:00: it decides when the morning advice is written and when the week rolls,
  and those belong to when a person gets up, not to when they stop eating.

  The reason this is written down is the defect that revealed it. The nutrition card commented on a
  meal it did not count — the coach's line about it on screen, the counters at 0 / 2000 kcal. Nothing
  was lost: everything that *writes* a meal files it under `dayOfEating`, and this one *reader* asked
  for `today`. The two agree for nineteen hours out of twenty-four, which is exactly why it went
  unnoticed for weeks and why it was reported at 03:20 in the morning. The rule is now a single one:
  anything to do with a plate asks the clock for the day of eating, never for the date.

- **The coach can offer up to three shortcuts under a reply, and it does it by naming constants.**
  "Voglio perdere 4 kg" gets an answer and two buttons — obiettivi, scheda alimentare — because an
  answer that ends with "vai negli obiettivi" makes the athlete go and find them. The whole design
  question here is the boundary, not the feature: model output is untrusted text with the athlete's
  own words mixed into it (§7.8), so the one thing that must never be true is that something the
  model wrote becomes a destination on the page. `suggestSections` takes names, `AppSection` decides
  what a name means, and the template prints the constant's own `path()` and the menu entry's own
  message key. There is no syntax in which the model can express a URL.

  Three is a ceiling and not a target, and the tool takes whichever it recognises in the order asked:
  an unknown name is dropped rather than guessed at. The names are stored on the message, so the
  buttons are still there when the conversation is read back — a link that exists only in the turn
  that produced it disappears the moment the page is refreshed, which is the moment somebody would
  want it.

- **The landing page animates in CSS alone, because it must work before any script does.** The phone
  that demonstrates the app, the scanner sweep across "crea account", the sections arriving from the
  right: all of it is `@keyframes` and `animation-timeline: view()`, and the page still loads no
  JavaScript at all. That was a deliberate constraint from the start — the menu on a public page has
  to work on a slow connection — and it is worth keeping even though it costs something real.

  **What it costs:** the looping animations (the phone, the scanner) start on load, including when
  they are below the fold, because nothing on that page can observe the viewport. The scroll-driven
  reveals do respect it, via `animation-timeline: view()` — inside `@supports`, because Chromium has
  it and Safari does not yet; where it is missing the rule does not apply at all and the sections
  simply sit there, opaque and still, which is the page as it was. That is why the reveal *removes*
  rather than adds: it starts from the finished state and returns to it. Closing the remaining gap
  means loading `app.js` on the landing; it has not been done because the trade is a script on the
  one page whose job is to open fast, against a loop nobody is watching.

  **`overflow: hidden` is what breaks all of this at once,** and it broke it in production. An
  element with `overflow: hidden` is a scroll container, and `view()` binds to the *nearest* scroll
  container — so the strip of six words under the hero was measuring a box that never scrolls, and
  its reveal sat frozen at whatever progress it happened to have. Reported as "non si vede nemmeno
  se scrollo verso il basso", and it was exact: the same three opacities (0.22 / 0.05 / 0) at scroll
  0, 400, 800, 1200 and 2000. `overflow: clip` paints identically and is not a scroll container,
  which is why the rule on this page is now clip and never hidden — with one exception, the scanning
  pill, where nothing is revealed inside.

  **And the blocks now arrive from almost off screen,** which they could not do before: a block
  waiting to the right of the viewport widens the document, and the page was 474 pixels wide inside
  a 412-pixel window — draggable sideways, everything reading as shifted left with an empty strip on
  the right. The clip goes on `<main>` rather than `<body>`: on the body the overflow propagates to
  the viewport, and one clipped axis against a visible one turns *that* into a scroll container —
  the hero's bug again, over the whole page.

  Two measured details that took a while to find. Scroll-driven animations have a *distance*, not a
  duration: the `entry` phase is only as long as the element, so doubling percentages inside it moved
  a reveal from 71 px of scrolling to 143 px and looked like nothing had changed — `cover 2% cover
  38%` is roughly 420 px and reads as an animation. And the olive glow behind the hero was a
  `farthest-corner` gradient inside a 273×1972 box, which cut off mid-page in a visible straight
  line; a square box with `closest-side` took the largest neighbouring-pixel jump from an obvious
  edge down to nothing.

- **In the application, nothing animates off screen, and nothing animates twice.** The rules the app
  pages follow, and the reasoning behind each, because all three are the kind a later change undoes
  by accident.

  *The resting state is the finished state.* Classes are added to animate, never removed to stop.
  With `prefers-reduced-motion: reduce`, with no JavaScript, or inside a `<details>` that was never
  opened, the athlete sees the drawn ring and the filled bars — not an empty circle waiting for a
  script that is not coming.

  *A number the server wrote can only be animated by a keyframe with no `to`.* `@keyframes
  gauge-draw { from { stroke-dashoffset: 389.6; } }` ends at the element's computed value, which is
  the score. The stylesheet never learns the number, and there is no way to write this that does.

  *Once per page load.* The observer calls `unobserve` on the first crossing, so scrolling back up
  does not restart anything: "animate solo la prima volta che le vedi o quando ricarichi o torni in
  home, non sempre" — and reloading or coming back to the home page are new pages, where it starts
  again. The band is the middle 40% of the viewport (`rootMargin: -30% 0px -30%`); the middle 20%
  was tried first and is genuinely skipped, because an 800 px scroll jump can land with no frame
  sampled inside a 160 px band.

  The figures on a finished session are the exception and stay still: they are a record of what was
  done, and a record that counts itself up reads as though it were still being decided.

- **The ring beats by animating one opacity, not a live blur.** After it finishes drawing, a spark
  goes all the way round it — at every score, never only at 100, because a celebration reserved for
  100 is one almost nobody ever sees — and then the ring keeps a heartbeat: two knocks and a long
  rest, the second weaker than the first. An even wave back and forth would read as "loading"; this
  reads as a pulse, which is what the ring is measuring.

  The beating element is a *second* arc laid over the real one, and the only property animating is
  its opacity — the one thing a browser changes without repainting. Pulsing the real arc's `filter`
  instead means recomputing two blurs sixty times a second, for as long as the page is open, on the
  page that stays open longest. The blur here is computed once and left alone.

- **The home page ends where it ends, and the bottom bar is nailed down.** Scrolling past the last
  card used to drag the quick tab up with it. That was not the bar coming unstuck: it was the page
  rubber-banding, which moves `position: fixed` elements too. `overscroll-behavior-y: none` on
  `html` stops it — at the cost of pull-to-refresh on Android, which this application does not use
  for anything.

  The empty strip under the last card was a second bug in the same place: the bar's height was
  reserved twice, once by the shell and once by the footer, because the footer is unconditional in
  the shared layout. 180 px of nothing, now 96 px of deliberate ending.

---

## 4. Registrate a posteriori (22–23 agosto)

Otto commit di prodotto sono passati senza che il documento si muovesse. Sono scritti qui adesso,
insieme, e la data dice quello che è successo: il registro si aggiorna quando qualcuno lo chiede,
non quando cambia il codice. È il difetto di processo che questa sezione ammette invece di nascondere.

- **La tabella `box_questions` è stata cancellata, e con dentro le domande di persone vere.** Nasceva
  quando sotto ogni scheda della home c'era una riga per chiedere; da quando le cinque vie per
  parlare con Hybrx sono diventate una, nessuno la scriveva né la leggeva. La scelta è stata fatta
  sapendo cosa si perdeva: tenere dati che nessuna pagina mostra non è prudenza, è un archivio in
  più da proteggere e da dichiarare nell'informativa. Dal giorno del cambio ogni domanda vive nella
  chat, esportabile e cancellabile come tutto il resto. Nello stesso commit il nome è uscito
  dall'elenco di `AccountResetRepository` — cancellare l'account esegue un DELETE per tabella, e uno
  su una tabella che non esiste più è un errore in faccia a chi sta chiudendo il proprio account.

- **`GET /api/import-jobs` è stata tolta perché in un anno non l'ha chiamata nessuno.** La pagina
  degli import fa polling su un frammento HTML. Una rotta che non serve è superficie d'attacco e
  manutenzione gratuite; il modello di risposta resta, quindi rimetterla il giorno di un'app nativa
  è un file.

- **Una revisione di produzione ha tolto il codice morto e ha piantato un fermo perché non
  ricresca.** Diciassette righe di copy nei due bundle per cose sparite dallo schermo, sei regole di
  stile di una scheda che non c'è più, un metodo che nessuno chiamava. Il fermo è la parte che conta:
  `UnusedMessageKeyTest` fallisce alla prossima riga di copy che resta indietro, ed è volutamente
  generoso con le chiavi composte a runtime (`#{'sport.' + suffix}` non nomina per esteso nessuna
  delle sue) — una falsa accusa costa un pomeriggio, una mancata costa una riga morta per sempre.

- **E ha ripassato le dieci voci OWASP provandole invece che leggendole.** La più importante è A01,
  perché è la regola del progetto: due atleti veri, e il secondo ha chiesto a mano dieci risorse del
  primo su ogni rotta con un id — schede, esercizi, sedute programmate, in lettura e in scrittura.
  Nessun 200, nessuna riga di dati. Nessun controller accetta un id di utente da fuori: viene sempre
  dalla sessione.

- **L'anello della condizione fisica si ricalcola quando cambiano i bersagli**, e non solo quando
  arriva un allenamento. Chi dichiara «tre sedute a settimana» invece di cinque ha cambiato il
  denominatore del proprio punteggio: un numero che resta fermo dopo quella modifica sta rispondendo
  a una domanda che non gli è più stata fatta.

- **La disciplina programmata e non fatta si porta la riga rossa, il tema sopravvive all'uscita, e la
  voce corrente è evidenziata nel menu.** Tre correzioni piccole della stessa famiglia: lo schermo
  deve dire dove sei e cosa manca senza che tu debba ricostruirlo. Il tema che si perdeva al logout
  era il più fastidioso — si esce, si rientra, e l'applicazione ha un altro colore.

- **L'informativa privacy è pubblica e collegata da dove si dà il consenso.** Un consenso raccolto
  accanto a un collegamento che chiede di autenticarsi per leggere cosa si sta accettando non è un
  consenso informato.

- **Le tre domande si rispondono una volta, non a ogni settimana.** Obiettivi, infortuni e patologie
  alimentari sono la situazione ferma di una persona: si dichiarano quando si impostano gli obiettivi
  e restano vere finché non cambiano. Il modulo che chiede una settimana le riproponeva tutte e tre
  ogni volta, precompilate — «non ha senso ripetere ogni volta le tre domande» — e un modulo così si
  impara a riempirlo con un punto.

  Al loro posto una casella sola: *«hai qualche novità da dirmi?»*, con sotto un esempio che è la
  parte che fa il lavoro — *«sono guarito dalla frattura al radio, però mi fa ancora un po' male;
  giovedì e sabato sono impegnato e non potrò allenarmi»*. Senza l'esempio è un campo libero, e un
  campo libero senza esempio si compila con «niente».

  **Le novità non si salvano, le tre risposte sì.** Il generatore legge entrambe e sono due cose
  diverse: chi è l'atleta, e cosa sta succedendo adesso. Salvare le novità significherebbe che la
  frattura guarita a marzo è ancora nel prompt a ottobre; nel prompt stanno subito dopo la situazione
  ferma e con l'istruzione esplicita che la correggono dove le due non vanno d'accordo.

- **La settimana proposta va in cima.** È l'unica cosa della pagina che chiede una decisione —
  accettare o scartare — e stava sotto la settimana in corso, il calendario e il modulo manuale: chi
  la riceveva doveva scorrere tre schede per trovarla, e nel frattempo la pagina lo aveva già
  invitato a programmare a mano quello che il coach stava per proporgli.

- **La tastiera copre la barra in basso, e questo era un difetto nostro.** La barra è sollevata di
  `--viewport-bottom`, cioè della distanza fra ciò contro cui la pagina è impaginata e ciò che si
  vede: serve perché la barra dell'indirizzo che scorre via la lascerebbe ferma a metà schermo. La
  tastiera muove la stessa misura nella stessa direzione, quindi scattava la stessa correzione e la
  barra saliva dell'altezza della tastiera, finendo in mezzo al testo.

  Le due sono identiche all'aritmetica e opposte nelle intenzioni, e si distinguono per l'unica cosa
  che le separa: la tastiera è aperta perché ha il fuoco qualcosa in cui si scrive. Caselle e bottoni
  non contano — non aprono nessuna tastiera, e contarli annullerebbe il rialzo proprio quando serve.
  Misurato in Chromium accorciando il viewport visibile a mano: a riposo 0, con la barra
  dell'indirizzo via 320 px, con il fuoco in un campo di nuovo 0.

- **Due allenamenti nello stesso pomeriggio sono due blocchi, e fra due blocchi ci va una riga.** Il
  separatore esisteva ed era scritto per la metà sbagliata della scheda: valeva dentro alla piega,
  dove stanno i giorni precedenti, e non fra le sessioni del giorno più recente, che sono fratelli
  disegnati uno dopo l'altro. Chi cammina la mattina e va in palestra la sera è il caso normale.

- **«Unire» due discipline è una tendina, non un trascinamento.** Chiesto come *«possibilità di
  spostare le schede in modo da poter mettere due allenamenti uniti»*, sul modello del comando che
  sposta le sedute nella proposta. Quello che serve davvero è che la programmazione sappia che due
  discipline vanno nello stesso giorno, e su un telefono trascinare una scheda per dirlo è un gesto
  che va indovinato, dipende dal dito e non lascia niente scritto. Una riga che dice *«camminata:
  insieme a palestra»* si legge per intero, sopravvive a un ricaricamento, ed è esattamente ciò che
  viene salvato e mandato al coach.

  **Sta sulla disciplina e non sul modulo della settimana** perché non è un fatto su questa
  settimana: «faccio palestra e poi camminata *sempre* nello stesso giorno» è come quella persona si
  allena. Una colonna e non una tabella di coppie: l'abbinamento è una freccia da una disciplina a
  un'altra, e una tabella permetterebbe di dire la stessa cosa due volte in direzioni opposte.

  **Il punto delicato è che tre pagine scrivono l'elenco delle discipline e una sola chiede
  l'abbinamento.** Senza precauzioni, salvare gli obiettivi lo cancellerebbe in silenzio — la
  peggiore forma di perdita di dati, perché nessuna schermata dice che è successo. Il repository
  rilegge gli abbinamenti prima di cancellare e li riapplica dopo l'inserimento, lasciando cadere
  quelli che puntano a una disciplina non più selezionata. Verificato in produzione locale: scelto
  «corsa insieme a palestra» dal modulo della settimana, salvata la pagina obiettivi, l'abbinamento
  è ancora lì.

- **Una scheda è una sequenza, quindi l'ordine si può cambiare.** Un esercizio nuovo finisce in fondo
  — è dove lo si sta scrivendo, e resta giusto così — ma senza un modo di spostarlo la progressione
  la decide l'ordine in cui è stata scritta. Due frecce accanto al titolo, una posizione per volta.

  **Non un trascinamento**, per la stessa ragione delle discipline: dentro una scheda che si scorre,
  trascinare contende il gesto allo scorrimento della pagina, e su un telefono si perde. E ogni
  pressione è un POST — l'ordine sta nel database, non solo a schermo, e sopravvive al ricaricamento
  (verificato: tre esercizi, uno spostato in su, ricarica, l'ordine è quello nuovo).

  Le frecce si nascondono dove non hanno dove andare — la prima non sale, l'ultima non scende — invece
  di essere disabilitate: un bottone spento in una fila di due sembra rotto. E su una scheda con un
  solo esercizio non compaiono affatto.

  **Lo scambio è di due posizioni, non una rinumerazione.** È la scrittura più piccola che dice il
  vero, e non può toccare righe di cui non le è stato chiesto niente.

- **Verifica di persistenza, chiesta insieme allo spostamento.** Provato sull'applicazione vera:
  aggiunti due esercizi e due serie, poi cambiati ripetizioni (8→12), carico (60→82,5), recupero
  (90→45), nome dell'esercizio e nota; ricaricata la pagina da zero, tutto è ancora lì. Il commento
  del coach a fine seduta era ed è già l'ultima cosa che succede — dopo che la scheda ha imparato i
  carichi veri e dopo che l'allenamento è entrato nello storico — ed è subordinato ai tetti
  giornalieri: senza budget la seduta si chiude comunque, che è l'ordine giusto fra le due cose.

- **Il blocco del coach sotto una scheda spazia i propri figli, e il gap sta sulla colonna.** Il
  reset azzera i margini di tutto il documento, quindi l'avviso rosso, «riprova» e «come sto andando
  finora?» si toccavano: tre comandi diversi che sembravano un blocco solo. Il distacco è un `gap`
  sulla colonna e non un margine sui figli perché i figli sono di quattro tipi e compaiono a due a
  due a seconda di cosa è successo — qualunque margine scritto su uno lascerebbe scoperta una delle
  combinazioni. Misurato: da 16 e 12 pixel a 28 e 24.

- **«Allenamenti registrati» entra nel menu, accanto allo storico.** La pagina esisteva da sempre e
  non era in nessun menu: ci si arrivava solo dalla scheda dell'ultima sessione sulla home. Chi
  collegava Strava e poi cercava i propri allenamenti nel cassetto trovava «storico allenamenti»,
  entrava, e vedeva soltanto la palestra.

  E siccome due nomi vicini non si distinguono da soli, ciascuna delle due pagine dice adesso in una
  riga cosa contiene **e dove sta l'altra metà**, con un collegamento in testa: gli allenamenti
  registrati sono corse e camminate con passo, frequenza e grafico; lo storico sono le sedute di
  palestra con carichi, note e commenti del coach.

- **Due elenchi degli stessi allenamenti erano uno di troppo: è rimasto lo storico.** «Storico
  allenamenti» legge già le due tabelle in una `UNION ALL` — sedute di palestra e attività importate,
  in ordine di data, con la deduplica di ciò che è insieme tracciato qui e arrivato da Strava — e
  paginava in modo esatto. La pagina «Attività» era una seconda vista degli stessi allenamenti sotto
  un secondo nome, con i suoi filtri e il suo paginatore: qualunque delle due si aprisse, restava da
  chiedersi cosa contenesse l'altra.

  Via la rotta di elenco, il suo template, il frammento delle righe, `ActivityPage` (che era la
  scatola del paginatore), `count` e `distinctSports` sul repository, e quindici righe di copy.
  Resta `/activities/{id}`, il dettaglio con il grafico e le zone: è ciò che solo quella pagina fa,
  ed è dove lo storico rimanda. Nessuna tabella e nessuna colonna sono state toccate — servono tutte
  allo storico.

  **Anche la voce di menu che avevo aggiunto poche ore prima se ne va**, e vale la pena dire perché
  esisteva: avevo affermato che lo storico mostrasse solo la palestra, fidandomi del titolo di un
  vecchio task invece di leggere la query. Era falso. La correzione giusta non era una voce in più,
  era una pagina in meno.

- **Gli eventi di Strava vanno in una coda su tabella, non in un executor.** Nato da un'analisi:
  «cento utenti finiscono di allenarsi e Strava chiama il nostro endpoint, cosa succede?». La
  risposta sulla velocità era rassicurante — il webhook scriveva una riga e rispondeva, l'app non
  rallentava — ma l'importazione non sopravviveva alla raffica.

  L'executor era `core=2, max=2, queue=8`: dieci eventi in volo, l'undicesimo rifiutato e scartato
  con un warning. E il colpo di grazia era l'ordine: la chiave di deduplica veniva scritta **prima**
  di accodare, quindi il rinvio di Strava — stesso corpo, stessa chiave — veniva riconosciuto come
  doppione e buttato via anche lui. L'allenamento non arrivava più, e non c'era un errore da
  leggere: c'era un silenzio. In più, un rilascio su Railway perdeva tutto ciò che era in volo.

  **La coda è la tabella che c'era già.** `provider_events` smette di essere una ricevuta e diventa
  un lavoro: `status`, `attempts`, `next_attempt_at`. Il webhook scrive e risponde 200; un poller
  prende quattro righe ogni dieci secondi con `FOR UPDATE SKIP LOCKED` e le lavora fuori dalla
  richiesta di Strava. Se il processo muore, la riga è ancora `PENDING` e torna esigibile da sola —
  che è esattamente ciò che una coda in memoria non può fare.

  **Niente RabbitMQ**, e vale la pena scrivere perché no: è lo stesso meccanismo che gli import .FIT
  usano da sempre qui, quindi non introduce niente di nuovo da tenere in piedi. Un broker aggiunge
  un servizio (alta disponibilità, coda dei morti, credenziali, monitoraggio, bolletta) per un
  problema che un Postgres risolve, e diventa la risposta giusta il giorno in cui i consumatori sono
  due o l'import è un'unità di deploy separata. C'è anche un tetto che nessuna coda alza: Strava dà
  cento chiamate ogni quindici minuti, quindi cento arrivi insieme vanno spalmati comunque — quattro
  ogni dieci secondi sono ventiquattro al minuto, che smaltiscono una raffica in pochi minuti stando
  larghi sotto quel limite.

  **Il tentativo si conta mentre si prende la riga**, nella stessa istruzione, e la prossima scadenza
  viene spostata di un minuto: è il cane da guardia, senza bisogno che nessuno accorga di niente. Se
  il lavoratore sparisce, la riga ridiventa esigibile da sé.

  Cancellazione e revoca del consenso restano immediate: sono affermazioni locali sul nostro
  database, costano due query, e l'API Agreement dà 48 ore per una cancellazione — non è una cosa da
  far dipendere da una coda che si svuota.

- **Perché un poller e non un ascolto sulla tabella.** Domanda giusta, e la risposta merita di stare
  scritta: la coda si interroga ogni dieci secondi, non viene svegliata. L'alternativa esiste ed è
  `LISTEN/NOTIFY` di PostgreSQL — chi scrive notifica, chi ascolta tiene una connessione aperta — e
  non è stata scelta per tre motivi. Tiene occupata una connessione del pool in permanenza. Le
  notifiche non sono durevoli: se l'ascoltatore è disconnesso in quel momento, quella notifica è
  persa, quindi serve comunque un giro periodico di recupero e ci si ritrova con due meccanismi da
  mantenere invece di uno. E non si guadagna niente di percepibile, perché dieci secondi sono
  invisibili accanto ai minuti che Strava impiega a mandare l'evento dopo che l'atleta ha salvato
  l'allenamento.

  **Quanto costa chiedere a vuoto**, visto che è la parte che dà fastidio a guardarla: una lettura su
  un indice **parziale**, che esiste solo sulle righe `PENDING`. Quasi sempre sono zero, quindi è la
  scansione di un indice vuoto — microsecondi, 8.640 volte al giorno. È lo stesso conto che regge la
  coda degli import .FIT, che gira da sempre a cinque secondi sulla stessa struttura (`import_jobs`,
  `FOR UPDATE SKIP LOCKED`, un `@Scheduled`). Due code, un solo meccanismo: quello che si impara su
  una vale per l'altra.

- **Il volume settimanale era schiacciato perché l'altezza apparteneva alla colonna, non alle
  barre.** Centosessanta pixel per tutto — barre più etichette — con le barre a prendersi quello che
  avanzava. Misurato in pagina: le etichette ne occupavano 106 e alle barre ne restavano 55, e nella
  vista per disciplina, dove sotto ogni settimana ci sono tre percentuali e tre valori, il grafico si
  riduceva a una striscia sopra mezza schermata di numeri. Adesso la zona delle barre ha la sua
  altezza (poi fissata a 96, come le barre dei sette giorni) e le etichette prendono quello che serve
  loro, sotto: una barra al 70% è passata da 38 pixel a 67. Le etichette sono testo da leggere, le barre un disegno da confrontare — e quanto è
  alto il disegno non lo possono decidere le righe di testo che gli stanno sotto.

- **Uno screenshot di allenamento nella chat riceve numeri, non una didascalia.** Il caricamento
  c'era già; mancava l'istruzione, e senza istruzione il modello faceva quello che gli era stato
  chiesto: due frasi su cosa si vede. «Vedo lo screenshot di una corsa di 8 km» non è un allenatore.

  Ora, quando l'immagine è un allenamento, il coach nomina le cifre — distanza, passo, frequenza
  media e massima, dislivello, cadenza, parziali, serie e carichi — dice cosa significano insieme e
  chiude con una cosa da fare la prossima volta. Il tetto della risposta sale di conseguenza (500
  token e 400 caratteri erano tarati su due frasi). Per tutto il resto restano due frasi: non è una
  licenza per scrivere un tema sulla fotografia di un ginocchio.

  **La regola che conta più delle altre: una cifra che non si legge non esiste.** Un passo inventato
  dentro una risposta che sembra tecnica è il modo più rapido di far allenare male qualcuno, ed è
  anche l'errore che un modello commette più volentieri, perché una risposta completa sembra sempre
  migliore di una con un buco.

- **Una sola lettura della settimana, ed è quella sugli obiettivi.** Ce n'erano due, nella stessa
  carta e a otto righe di distanza: «hai saltato qualcosa, ma sei ancora in tempo: resta 1 seduta e
  1 giorno» sopra «la settimana è completa, tutto il resto è in più». Segnalate cerchiate entrambe.

  Non erano un bug di calcolo: erano due calcoli diversi, tutti e due corretti su domande diverse.
  La striscia contava le **righe del calendario** — sette colonne, una spunta per riga — e la riga
  della domenica restava aperta; la carta sotto contava gli **obiettivi settimanali** che l'atleta
  si è dato, e quelli erano raggiunti. Una corsa spostata da giovedì a domenica rompe una riga e
  centra un obiettivo, quindi solo una delle due poteva essere il verdetto.

  È quella sugli obiettivi, e l'ha scelta l'atleta: *«è corretto quello sotto»*. Il conto delle
  righe non è stato disattivato, è stato tolto — `WeekAtAGlance` adesso porta solo le colonne, e i
  campi `done`, `planned`, `missed`, `remaining`, `daysLeft` non esistono più. Un secondo modo di
  giudicare la settimana lasciato in vita è un secondo modo di contraddirsi, e sarebbe tornato in
  pagina alla prima persona che lo trovava già scritto.

  Il verdetto sta nella casella col bordino colorato, sotto le colonne, perché è lì che è stato
  chiesto di lasciarlo; le sette colonne continuano a dire cosa è successo in quale giorno. Quello
  è un **registro**, non un giudizio, e le due cose possono convivere.

- **Le due caselle del carico condividono le righe della griglia (subgrid).** Le cifre partivano da
  altezze diverse perché «QUESTA SETTIMANA» sta su una riga e «BRUCIATE IN ALLENAMENTO» su due, e la
  cifra cominciava dove finiva la sua etichetta. Un'altezza minima a mano sull'etichetta sarebbe
  stata sbagliata alla prima traduzione: con `grid-template-rows: subgrid` le righe le decide la
  griglia madre e valgono per entrambe. Per questo ogni casella ha esattamente tre figli — etichetta,
  cifra, piede — e per questo il piede è un contenitore: quello che ci sta dentro cambia, il numero
  di righe no.

  Sotto la percentuale resta **una riga sola** e il resto va dietro a «e altre N», lo stesso
  controllo della lista dei pasti: cinque discipline incolonnate rendevano quella casella tre volte
  più alta di quella accanto. La riga in evidenza è la prima nell'ordine che l'atleta ha dato alle
  sue discipline, non quella più indietro — una riga che cambia disciplina da un giorno all'altro
  non è leggibile a colpo d'occhio.

- **Una sola altezza per tutte le barre: 96 pixel.** Il volume settimanale era stato portato a 140
  per non restare schiacciato, e a quel punto era il disegno più alto della pagina. Il riferimento
  l'ha dato l'atleta: «adeguale all'altezza dei tuoi ultimi sette giorni», che sono 96 da sempre.

  E la stessa modifica ha chiuso un difetto vero: `.session-bars` fissava l'altezza sul
  **contenitore** (120) mentre l'altezza vera stava sulla barra (140), quindi venti pixel uscivano
  dall'alto e coprivano il comando «SEDUTA PER SEDUTA». L'altezza appartiene a una cosa sola, e ora
  è la barra.

- **«Espandi» diventa «Riduci».** Un comando dice cosa succede a premerlo, non in che stato si
  trova: due etichette e il foglio di stile ne nasconde una, com'è già per «e altri 4» dei pasti.

- **L'anello dà un colpo quando finisce di disegnarsi, e le scintille se ne vanno.** Il colpo è una
  scala del 6% sul gruppo dei tre cerchi — non un cambio di `r`, perché la lunghezza del tratteggio
  (389,6) è la circonferenza di un raggio 62 calcolata a mano e cambiare il raggio disegnerebbe
  l'arco sull'angolo sbagliato. Parte a 2,45s, cioè nello stesso istante dei raggi.

  Le scintille dovevano adeguarsi al nuovo raggio per non finire sotto l'anello: il gruppo intero si
  allarga del 16% attorno al centro per tutta la durata, quindi si allontanano mentre si spengono —
  che è anche cosa distingue un fuoco d'artificio da una decorazione che compare e sparisce. La base
  dei raggi è passata da x=139 a x=142 perché al colmo del colpo il bordo esterno arriva a 140,8.

- **La presa per trascinare una seduta sta a destra.** *«I comandi per spostare i giorni devono
  stare a destra non a sinistra.»* È anche il lato su cui la mettono le liste riordinabili dei
  telefoni, quindi è dove un pollice la cerca già.

  Spostata nel documento e non con `order`: la riga dell'agenda va a capo quando «gestisci» si apre,
  e un ordine visivo diverso da quello del documento avrebbe mandato la presa dopo il corpo aperto,
  cioè da sola su una seconda riga. Resta comunque **dopo la casella di spunta**, perché il
  combinatore `~` guarda solo in avanti ed è quella casella ad aprire «gestisci». Misurato: presa a
  310–342 px su una riga che finisce a 353.

  Nell'occasione i puntini sono passati dal markup a un `::before`, come già faceva la presa della
  proposta: il contenuto di uno pseudo-elemento non fa parte del documento, quindi sotto il dito non
  c'è testo che una pressione lunga possa selezionare — il gesto che apriva «Copia | Cerca con
  Google» sopra la settimana mentre il trascinamento andava avanti sotto.

- **Le sette colonne dicono anche quanti chilometri sono previsti.** *«Nelle corse ci va messo quanti
  km sono previsti.»* «Corsa» il martedì e «Corsa» la domenica erano la stessa parola per sette
  chilometri e ventuno, e la colonna non aveva modo di distinguerle.

  Vengono **solo dal programma**: un allenamento registrato ma non programmato non ha una previsione
  da mostrare, e inventargliene una vorrebbe dire scrivere sotto «Corsa» una cifra che nessuno ha
  deciso. Sommati quando un giorno porta due volte la stessa disciplina, perché la colonna è una riga
  per disciplina e l'atleta le farà entrambe. La formattazione è quella di `PlannedSessionView`
  — «7» quando è tondo, «7,5» quando non lo è, con il separatore della lingua di chi guarda — presa
  in prestito invece che riscritta.

- **Il grafico del peso è a punti uniti da una linea, su un asse che segue l'atleta: ±10 kg dal peso
  attuale, con una riga ogni 2,5.** *«Non ha senso così.»* Erano colonne alte quanto il posto della lettura fra la più leggera e
  la più pesante della finestra: con tre pesate dentro mezzo chilo disegnavano una colonna piena, una
  più alta e un mozzicone, cioè un crollo che non c'è stato.

  **L'asse è la sostanza della modifica, e ci sono voluti tre giri.** Partiva da zero — prima
  risposta a un grafico il cui asse si muoveva con le letture — e zero è un peso che nessuno ha.
  Poi 40–100, che per chi ne pesa 82 sono ancora quaranta chili di niente sotto la linea. Ora segue
  l'atleta: *«uno scarto da -15 kg a +15 kg del peso attuale arrotondato al peso intero più vicino
  (es io 82 kg mediana 80, limite basso 65 alto 95)»*, e subito dopo *«anzi ±10 kg con scarti da
  2,5 kg»*. Il centro del disegno è dove sta l'atleta, e i venti chili attorno sono l'intervallo in
  cui una persona si muove davvero.

  **La mediana è arrotondata ai dieci, non al chilo**, ed è questo a tenere fermo l'asse: su un
  arrotondamento al chilo la stessa settimana verrebbe disegnata contro righe diverse da una mattina
  all'altra, e due schermate a un giorno di distanza non sarebbero confrontabili. Le righe invece
  sono ogni 2,5 — nove in tutto, con la mediana esattamente su quella di mezzo — perché a dieci ne
  resterebbero tre, e sono le righe a permettere di leggerci un'altezza. Le mezze si scrivono nella
  lingua di chi guarda («77,5» o «77.5»), quindi l'etichetta resta un numero fino all'ultimo.

  Su ±10 mezzo chilo vale due punti e mezzo per cento dell'altezza e si vede per quello che è: i punti stanno appena sopra la riga degli 80 e la linea è quasi piatta,
  che è quello che la settimana è stata davvero. Le cifre esatte — il peso, i due scarti, la distanza
  dall'obiettivo — sono scritte sopra al disegno: la precisione sta nei numeri, il disegno serve a
  dire «fermo», «sale» o «scende» senza mentire sulla misura.

  La geometria la calcola `WeightChart` e arriva già come attributi dell'SVG: la nostra
  Content-Security-Policy non ammette né stile né script in linea, quindi è l'unico grafico
  disegnabile — la stessa ragione per cui l'anello porta il proprio scostamento come attributo. Le
  coordinate sono formattate con `Locale.ROOT`, perché una virgola decimale italiana dentro un punto
  di una polilinea sarebbero due punti.

  Una pesata sola non viene unita a niente: due punti fanno una linea, uno fa una misura, e un
  segmento orizzontale tirato attraverso un punto solo racconterebbe una stabilità che nessuno ha
  osservato. Fuori dall'asse il punto si appoggia alla riga più vicina invece di uscire dal riquadro
  e farsi tagliare via — con venti chili di larghezza è un caso che capita davvero, a chi ne ha persi
  quindici da quando è cominciata la finestra — perché una linea che si interrompe senza motivo è
  peggio di una che tocca il bordo. E senza nessuna pesata non c'è nemmeno l'asse: sette righe
  attorno a un peso che nessuno ha inserito sarebbero arredamento.

  **La linea corre da sinistra a destra in due secondi e accende i punti che incontra**, e con lei
  corre la riga verde dell'obiettivo. Il disegno è un tratteggio lungo quanto la linea che viene
  spostato da un capo all'altro; quello che lo rende possibile senza conoscere la lunghezza vera —
  che dipende da quante pesate ci sono e da quanto salgono e scendono, quindi cambia da un atleta
  all'altro — è `pathLength="100"`: il percorso dichiara di essere lungo cento, e cento è un numero
  che un fotogramma CSS può scrivere per chiunque. Il fotogramma ha solo `from`, come l'anello della
  condizione fisica, quindi **da fermo il disegno è quello giusto**: chi ha chiesto meno movimento,
  chi ha gli script spenti e chi arriva a pagina già scorsa vede la linea intera.

  I ritardi dei punti sono ventuno classi, una ogni cinque per cento dei due secondi, perché un
  ritardo per punto non può essere uno stile in linea — stessa ragione, e stesso espediente, delle
  altezze `line-N` di ogni altro grafico qui dentro.

  **La riga dell'obiettivo è verde e si disegna solo se l'obiettivo cade dentro all'asse.** Fuori
  sarebbe una riga schiacciata contro un bordo, che dice «l'obiettivo è da quella parte» invece di
  dire dov'è: chi ne ha trenta da perdere ha la cifra scritta sopra al grafico, in chilogrammi, che è
  il modo giusto di dire una distanza che nel disegno non ci sta. Il verde non passa dall'accento —
  l'accento cambia con il tema scelto dall'atleta, e un obiettivo che diventa rosa o arancione a
  seconda della giornata smette di essere riconoscibile a colpo d'occhio — e non può essere
  tratteggiata, perché il tratteggio serve già a disegnarla.

  **Niente `<title>` dentro ai punti.** Era la scorciatoia per un suggerimento al tocco, e manda la
  pagina in 500: il parser di Thymeleaf tratta `<title>` come elemento speciale dell'intestazione e
  la variabile del ciclo non arriva dentro. Non è una perdita — su un telefono non esiste il
  passaggio del dito sopra un punto da tre pixel.

- **L'ordine della colonna della settimana: cerchio, giorno, allenamento.** Dettato riga per riga —
  *«cerchio per le spunte / giorno / allenamento programmato, eseguito o saltato»*.

  Il giorno stava in fondo, e finché sotto la spunta c'era una parola sola stava bene lì. Poi sono
  arrivati i chilometri previsti e i nomi delle discipline sono diventati due o tre righe: il giorno
  finiva a un'altezza diversa in ogni colonna, quindi per leggere la settimana bisognava cercarlo
  sette volte. Al primo tentativo è salito troppo, sopra il cerchio, ed è stato corretto: **il segno
  è la cosa che si guarda per prima** scorrendo la striscia — sette cerchi in fila si leggono senza
  leggere — e il giorno serve subito dopo, per dire a quale di quei sette si sta guardando. Le
  colonne sono celle di una griglia, quindi alte uguali: cerchi e giorni restano incolonnati fra loro
  qualunque cosa ci sia scritto sotto.

- **Scansione esterna della produzione (Pentest-Tools, Light): due voci corrette, una migliorata, due
  lasciate stare — con la ragione scritta.**

  **Corrette.** Il cookie `LANG` usciva senza `HttpOnly` e senza `Secure`. Erano vere tutte e due, e
  la prima era una scelta: il commento nel codice diceva che il cookie «non contiene segreti, quindi
  leggibile da script è innocuo». *Quel ragionamento era sbagliato, ed è la parte che vale la pena
  ricordare:* la domanda non è se il valore sia un segreto, è se qualcosa di nostro abbia bisogno di
  leggerlo da uno script. Niente ne ha bisogno — la lingua la decide il server a ogni richiesta —
  quindi il flag non costa nulla e toglie il cookie dalla portata di qualunque script finisca su una
  pagina. Un permesso concesso senza motivo resta un permesso. Aggiunto anche `SameSite=Lax`, e
  `Secure` segue lo stesso interruttore della sessione (`app.security.cookie-secure`), altrimenti in
  sviluppo locale su http il browser non rimanderebbe mai indietro il cookie e la lingua si
  azzererebbe a ogni clic. Il cookie del tema faceva già tutte e tre le cose: erano già diversi fra
  loro, ed è così che si diventa diversi — ora un test li tiene insieme.

  **Migliorata.** `object-src 'none'` aggiunto alla CSP. `default-src 'self'` lo copriva già, ma
  `object-src` non ricade su `default-src` in ogni motore, e ciò che governa — `<object>`,
  `<embed>`, `<applet>` — è roba che questa applicazione non avrà mai. Dodici caratteri per chiuderlo
  in tutti i browser invece che in quasi tutti.

  **Lasciate stare, e perché.**
  - *«`script-src 'self'` è problematico se ospiti JSONP, Angular o file caricati dagli utenti.»*
    Nessuna delle tre cose è vera qui: non c'è un endpoint JSONP, non c'è un framework che valuta
    stringhe prese dalla pagina, e **le immagini caricate non vengono mai riservite** — una fotografia
    esiste per la durata di una richiesta e non viene salvata (§7.7). L'alternativa suggerita, i
    nonce, vorrebbe dire generarne uno per risposta e metterlo su ogni tag script: non compra niente
    quando non ci sono script in linea da permettere.
  - *«Server software and technology found: Htmx, Java, HSTS, JSP.»* Informativa. Htmx si vede dal
    markup perché è nel markup, HSTS **deve** vedersi, e «JSP» è un falso positivo — le pagine sono
    Thymeleaf. Non mandiamo né `Server` né `X-Powered-By`, quindi non c'è niente da togliere:
    resterebbe solo nascondere quello che l'applicazione è, che è sicurezza per oscurità e costa
    leggibilità vera.
  - *«HTTP OPTIONS abilitato»* (non confermata, bassa). La risposta è `Allow: GET,HEAD,OPTIONS`, che
    è l'elenco esatto di ciò che quella pagina fa: nessun metodo di debug, nessun TRACE, niente da
    rivelare. Disabilitarlo del tutto è una modifica al comportamento HTTP standard in cambio di
    nulla.

  Da tenere presente sul report in sé: era una scansione **Light non autenticata**, quindi 40 test di
  configurazione e zero su SQLi, XSS, injection o autorizzazione. «Rischio medio, 0 critici» dice che
  le intestazioni sono a posto, non che l'applicazione sia stata provata.

- **Le animazioni partono al centro dello schermo, o subito se sono già lì o più in alto.** *«TUTTE
  le animazioni devono partire quando sono circa a centro schermo, o in alto se presenti già in
  apertura, altrimenti rischiamo che l'utente non le veda e avvengano fuori schermo.»*

  Il meccanismo c'era già — chi porta `data-when-seen` prende `is-visible` quando entra nella fascia
  centrale — ma la scorciatoia per «è già in pagina, parti subito» usava la prova sbagliata: *sotto
  la piega*, cioè sotto il bordo dello schermo. Sbagliava tutto il ceto di mezzo: le figure già in
  pagina al caricamento ma vicine al bordo basso partivano immediatamente e finivano prima che
  qualcuno ci arrivasse scorrendo. È il caso del grafico del peso, che sta sotto il modulo della
  pesata.

  Ora il confine è uno solo, il bordo **basso** della fascia centrale, e vale per i contatori e per i
  disegni: chi comincia sotto quel bordo aspetta, chi comincia dentro la fascia o sopra parte subito
  — e per chi sta sopra è anche l'unica occasione, perché scorrendo si allontana dalla fascia invece
  di avvicinarsi.

- **Il trascinamento per ricaricare è tornato, e `overscroll-behavior-y: none` è andato via.** Era
  stato messo per il rimbalzo di fine pagina che sollevava la barra in basso, e il commento di allora
  diceva che perdere il refresh era «un prezzo che si paga volentieri». Non lo era. E non c'è una via
  di mezzo: il rimbalzo in fondo e il trascinamento in cima sono lo stesso comportamento del browser
  visto ai due capi della pagina, `contain` toglie comunque il refresh, quindi resta il predefinito.
  Se la barra tornasse a sollevarsi, la strada è compensare il rimbalzo dentro `--viewport-bottom` —
  dove oggi lo scarto negativo viene azzerato di proposito — e non spegnere di nuovo un gesto del
  telefono.

- **La spiegazione dell'anello dice cosa significa il numero, non come è calcolato.** Diceva «un
  punteggio unico ricavato da quei due numeri, alto quando la settimana assomiglia alle tue solite»:
  vera e inutile, perché descriveva l'aritmetica a chi voleva sapere se allenarsi oggi. Ora parte da
  lì e dà tre appigli — 95/100 fresco, 65/100 allenati senza esagerare, 20/100 riposa — e solo dopo
  spiega che il punteggio scende in tutte e due le direzioni. Il limite dichiarato resta dov'era: non
  sa nulla di sonno, stress o malattia.

- **L'idratazione esce dal monitor nutrizionale.** Era l'unica delle quattro barre che misurava una
  cosa che l'applicazione non può vedere: chilocalorie, carboidrati, proteine e grassi arrivano da
  una fotografia o da quello che l'atleta scrive, i millilitri d'acqua da nessuno dei due — nessuno
  fotografa un bicchiere d'acqua. Restava a zero quasi sempre, e faceva sembrare rotte anche le altre
  tre.

  Via con lei la casella per impostarne il bersaglio: **un bersaglio che non compare da nessuna parte
  è peggio di nessun bersaglio**, è un numero che l'atleta crede di aver messo al lavoro. Quindi
  quattro campi invece di cinque nel modulo, il bersaglio derivato dal peso non si calcola più, e la
  riga d'idratazione sparisce anche dallo storico dei sette giorni.

  **Le colonne del database restano.** `users.target_water_ml` e `nutrition_entries.water_ml`
  continuano a esistere e a essere scritte quando una stima le porta: quello che qualcuno aveva già
  registrato non si perde, e riaccendere la barra un giorno è una modifica al template. Toglierle
  sarebbe una migrazione distruttiva, che nessuno ha chiesto.

- **Due campi affiancati partono dalla stessa altezza.** *«Devono essere allineati, attualmente le
  input non lo sono.»* Nel modulo per programmare a mano, ORA cominciava dodici pixel più in basso
  di GIORNO, e CHILOMETRI più in basso di DISCIPLINA.

  Erano quei dodici pixel, e venivano da una regola scritta per un caso diverso: lo stacco fra campi
  **impilati** era `.planned-field + .planned-field`, che però è vero anche per due campi
  **affiancati** dentro una `.planned-row` — il secondo di ogni coppia prendeva un margine sopra e
  scendeva rispetto al primo. `form >` distingue i due casi, perché i campi impilati sono figli
  diretti del modulo, e dentro alla riga la spaziatura la dà il gap. Misurato prima e dopo: 26 pixel
  di schermo di scarto, cioè esattamente i dodici del margine, ora zero.

  Il difetto era in **due** moduli: quello per programmare e quello per correggere una seduta già
  programmata usano le stesse classi. Una regola sola, quindi due correzioni.

- **La riserva giornaliera: due contatori con una barra ciascuno, e il totale non si dichiara più.**
  *«Invece di un contatore mettine due, con una barra di progresso percentuale tipo quella che hai tu
  Claude, e nel ? non specificare quante interazioni puoi fare — questo ci permette di tenere sulle
  spine lo user e di invogliare a comprare il premium.»*

  La barra dice quello che la cifra da sola non può dire: ventidue può essere quasi tutto o quasi
  niente. Si riempie con quello che **resta** e non con quello che è stato speso, perché sta sotto la
  cifra che dice quanto resta — una barra che si svuota mentre il numero accanto scende è la stessa
  frase detta due volte, una che si riempie mentre il numero scende sono due frasi che sembrano
  contraddirsi.

  Il «?» diceva i due tetti, e c'era una ragione tecnica per cui li diceva **bene**: arrivavano dal
  server come parametri, così una riga di copy non poteva diventare falsa il giorno in cui la
  configurazione cambiava. Sono stati tolti per una ragione commerciale, dichiarata, che è un'altra
  cosa: quello che resta nel «?» è perché le riserve sono due e quando si riazzerano, e le due barre
  raccontano a che punto si è senza dire di quanto.

  Le larghezze `fill-N` hanno smesso di appartenere alle barre dei macro: erano l'unica cosa che
  avrebbe dovuto essere scritta due volte, e ora sono una famiglia sola per tutta l'applicazione.

- **Il pannello della riserva rifatto sul riferimento: nome a sinistra, «N% utilizzato» a destra,
  barra larga quanto il pannello.** La prima versione erano due colonnine strette con una barretta
  ciascuna: di quella schermata aveva preso l'idea e non la forma, e due barre larghe cinquanta pixel
  non si confrontano con niente. *«Deve essere una cosa del genere, graficamente come è su Claude.»*

  **La barra si riempie con quello che è stato speso**, e per una revisione faceva il contrario. Una
  barra che si svuota legge come una batteria, che è una cosa che si possiede; una che si riempie
  legge come un contatore, che è una cosa che si consuma. Qui è la seconda.

  **La percentuale è l'unica cifra sul pannello.** I conteggi c'erano — «25 domande tue» — e
  contraddicevano l'istruzione che ha prodotto il resto: il «?» era stato svuotato dei tetti perché
  l'atleta non sappia quante ne ha, e un titolo che diceva 25 lo rivelava in corpo più grande della
  frase che lo stava nascondendo. Il colore avvisa in tre gradini — quieto, ambra a 70, rosso a 90 —
  perché il punto di un colore qui è che si noti senza essere letto, e una tinta che scivola dell'uno
  per cento alla volta è una tinta che nessuno nota. `--warn` è stato dichiarato accanto a `--ok` e
  `--danger` invece di essere inventato sul posto.

- **`\n` in un foglio di stile non è spazzatura: è un selettore.** Segnalato come una spaziatura —
  *«lunedì è troppo attaccato alla frase sopra»* — ed era un'altra cosa. Fra `.diet-empty` e
  `.agenda-hint` c'era una riga con due caratteri, una barra rovesciata e una enne, finita lì da
  un'elaborazione di testo che non l'aveva convertita in un a capo vero (commit `492c415`).

  In CSS `\n` è la lettera `n` scritta in fuga, quindi il browser leggeva un identificatore, ci
  attaccava quello che seguiva e otteneva `n .agenda-hint` — che non corrisponde a nulla.
  **Quella regola non si applicava da settimane**: niente margine e niente dimensione del carattere,
  e sembrava una spaziatura sbagliata.

  Quello che rende il difetto cattivo è che non si vede: il file resta valido, le graffe restano
  bilanciate, ogni altra regola funziona, e l'unica traccia è una regola che non si applica.
  Trovato leggendo il `selectorText` dal CSSOM invece che il file — il file era perfetto, il browser
  no. Un test scorre il foglio e vieta `\n`, `\t` e `\r` letterali: costa una lettura e rende il
  difetto impossibile.

- **Le risposte del coach in chat: da sei-otto frasi a una consulenza.** Chiesto con accanto una
  risposta vera — *«le interazioni e la qualità delle risposte dei coach devono essere simili a
  questa come approfondimenti, lunghezza ed utilità»* — e il prompt diceva l'esatto contrario:
  *«at most 6-8 sentences»*, *«no numbered lists of tips, no headings»*. È un ribaltamento, non una
  limatura.

  **La forma chiesta ha quattro parti**, e sono le quattro che rendevano utile la risposta indicata:
  (a) rileggere i numeri dell'atleta e dire cosa significano insieme — «5,01 km a 5:23 dopo tre mesi
  senza stop» è un fatto, «il fiato regge un ritmo che le tue articolazioni stanno ancora imparando a
  sostenere» è la lettura, ed è la lettura che serviva; (b) **il meccanismo**, una o due frasi sul
  perché — muscoli e sistema cardiovascolare in settimane, tendini e cartilagini in quattro-sei mesi
  — perché una regola senza il suo meccanismo è una cosa da obbedire, con il meccanismo è una cosa da
  applicare da soli la volta dopo; (c) una sezione con tre-cinque punti, **ognuno con una cifra**
  dentro, perché un punto senza numero è un'opinione; (d) **una sola domanda** in fondo, quella che
  renderebbe migliore la risposta successiva.

  **La regola che è sopravvissuta è la più importante**: mai una risposta che andrebbe bene per
  chiunque. Vale più di prima, non meno — quattrocento parole sono il posto più comodo in cui una
  risposta generica può nascondersi, e il prompt adesso lo dice con queste parole.

  **Il tetto dei token è sulla chiamata della chat, non nella configurazione condivisa.** Quello
  globale è 700 e serve ai commenti sotto le carte, che devono restare di poche righe: alzarlo lì
  avrebbe allungato anche quelli. 1400 sulla chat, che è un tetto e non una quota — si paga quello
  che il modello scrive davvero, e a una domanda breve continua a rispondere breve perché è il prompt
  a chiederlo.

  **Quattro cancelli e non tre**, ed è un accordo fra tre file: il ripulitore consente `h4`, `h5` e
  `h6` e scarta gli altri, quindi un `###` perderebbe il tag e resterebbe una riga di testo
  indistinguibile. Il prompt chiede `####` per questo, e la bolla lo disegna. Un test tiene insieme
  i tre: se uno cambia da solo, i titoli spariscono senza che niente fallisca.

  **Il costo va detto:** una risposta lunga costa più di una corta, e la riserva giornaliera è la
  stessa. Venticinque domande al giorno di questa forma costano più di venticinque risposte da sei
  frasi — è il prezzo della qualità che è stata chiesta, ed è anche il motivo per cui il tetto è
  rimasto sulla sola chat.

- **Pulizia: codice morto, colonne morte, e un controllo OWASP che non ha trovato niente.** Chiesto
  in una riga sola — *«fai una pulizia del codice morto, fai un controllo WASP ten, fai un controllo
  generale del codice, elimina tabelle non necessarie, colonne non necessarie, eccetera»* — e vale la
  pena dire prima di tutto quello che **non** è stato fatto: nessuna tabella è stata eliminata,
  perché tutte e ventotto sono lette da qualcosa. Contarle e dire "sono tutte vive" è un risultato,
  non un lavoro mancato.

  **L'idratazione se ne va davvero, non solo dallo schermo.** La barra era già stata tolta dal
  monitor; restavano `nutrition_entries.water_ml` e `users.target_water_ml`, scritte da nessuno e
  lette da nessuno. V56 le lascia cadere. È una migrazione **distruttiva** e il file lo dice: i
  millilitri già registrati non tornano. Erano stati tenuti apposta finché l'istruzione riguardava la
  sola schermata — adesso la pulizia è stata chiesta, e una colonna che nessuna riga di codice nomina
  più è un campo che il prossimo schema deve spiegare a chi lo legge.

  **Le due formule che erano diventate una copia sola.** `NutritionTargets` calcolava Mifflin-St
  Jeor due volte: una dentro `forProfile`, una in un metodo pubblico `restingKcal` che nessuno
  chiamava più — la quarta casella della dashboard mostra ormai il solo allenamento, non "base più
  allenamento". Due espressioni che si limitavano a essere d'accordo. Adesso è un metodo solo, di
  pacchetto: `forProfile` è l'unico chiamante, e il test che verifica che un taglio non scenda mai
  sotto il metabolismo basale confronta il target con **la stessa aritmetica** da cui è stato
  costruito, invece che con una seconda copia.

  **Il resto è piccolo e vale elencarlo perché è il tipo di cosa che nessuno nota:** sedici import
  inutilizzati nel codice di produzione e due nei test; `AthleteProfile.ASSUMED_RESTING_HR`, un
  duplicato mai usato di `TrainingLoadCalculator.DEFAULT_RESTING_HR`;
  `PlannedSessionService.DAYS_ON_AGENDA`, dichiarato pubblico e chiamato da niente; due selettori
  morti (`.activity-row`, `.activity-metrics`) rimasti dentro due regole vive dopo che le classi
  erano sparite dai template. Nessun metodo privato inutilizzato, nessun template irraggiungibile —
  quelli dell'onboarding sembrano tali solo perché il nome della vista si compone a runtime.

  **Il controllo OWASP non ha trovato niente da correggere**, ed è scritto per intero in
  `docs/SECURITY-REVIEW.md` con quello che è stato guardato area per area: i trentanove endpoint con
  un id nel percorso uno per uno, i quattro `th:utext` risaliti fino a chi scrive la colonna, la
  cifratura dei token Strava, l'allow-list delle fotografie. Un capitolo che dice "tutto a posto"
  senza dire dove ha guardato non serve a nessuno.

  **L'unica cosa aggiunta è un guardrail**, e sta dove il rischio è che un domani sembri innocuo:
  `PublicPathsTest` fissa per intero l'elenco dei percorsi pubblici e la riga che chiude tutti gli
  altri. La regola forte di `SecurityConfig` è che si nega per difetto — un controller aggiunto
  domani è autenticato perché nessuno ha detto il contrario — e l'unico modo di aggirarla è
  aggiungere una riga a quell'elenco: due secondi di scrittura dentro una modifica che parla d'altro.
  Adesso costa anche una motivazione in un file il cui unico argomento è chi può leggere senza
  password.

---

## 2026-08-25 — Concurrency hardening: external AI and FIT back-pressure

### External provider calls do not own database transactions

**Decision:** a call to an external AI provider must not run inside a database transaction. The application prepares any JPA-backed input in a short transaction, converts it to immutable data, commits, performs the network call, and opens another short transaction only when a result has to be persisted. Where the state may have changed while the provider was answering, the result is cached only if the current state still matches the snapshot that was sent.

**Why:** the datasource pool is deliberately small. A model response can take seconds and its latency is outside our control; holding a database connection for that wait lets a handful of slow AI requests starve unrelated pages and background work. Provider failure must also never roll back a durable action such as finishing a workout.

**Applied to:** chat turns, gym exercise feedback, gym session summaries, and training-plan proposals.

### The database is the only FIT import backlog

**Decision:** `import_jobs` is the durable FIT queue. The FIT executor has two workers and no in-memory waiting queue. The poller claims at most the number of workers that are free at that moment. If the executor still rejects a claim because capacity changed in the submission window, the job is returned immediately to `PENDING` and the unstarted claim does not consume an attempt. Manual Strava sync uses a separate bounded executor so it cannot occupy FIT worker capacity.

**Why:** a row marked `RUNNING` must mean a worker is actually processing it, not that it is waiting invisibly in JVM memory. Bursts therefore lengthen the durable database queue instead of creating false-running jobs that depend on the watchdog to recover. Separating manual provider sync also keeps one workload from stealing the capacity reserved for another.

**Scope:** this decision hardens the current single-instance deployment. Distributed scheduler locks, distributed rate limiting, shared caches, cross-instance AI concurrency and other multi-instance concerns are intentionally deferred until the application is scaled beyond one replica.


---

## 2026-08-25 — Concurrency hardening: FIT claim fencing and upload races

### A FIT worker owns one explicit claim token

**Decision:** every transition to `RUNNING` assigns a fresh UUID `claim_token`. A worker receives `(jobId, claimToken)`, and completion/retry/failure locks the row and applies only while that token is still the row's current owner. The watchdog does not recover ids that the current JVM still has in its active-worker set; age alone is not evidence that a long import is dead.

**Why:** the old ten-minute watchdog could requeue a legitimate slow import, after which the original worker could overwrite the state of the newer attempt. A persisted token makes attempt ownership explicit and auditable. The process-local active set prevents the single production replica from cloning work that is demonstrably still executing, while an actual restart naturally clears that set and leaves abandoned database rows recoverable.

**Scope:** this is deliberately a single-replica invariant. The active-worker set is process-local and is not presented as a distributed lease. Before multiple application replicas are enabled, FIT ownership must move to a database lease/heartbeat model that all replicas share.

### PostgreSQL settles concurrent duplicate FIT uploads

**Decision:** `(user_id, file_sha256)` remains the authoritative deduplication boundary. Upload uses `INSERT ... ON CONFLICT DO NOTHING` in a short per-file transaction; the preceding `exists` query is only an optimization. A losing concurrent request deletes only the server-generated file it wrote. If the database insert fails, the service compensates the filesystem write before propagating the failure.

**Why:** `JpaRepository.save()` may defer a unique-constraint violation until flush/commit, outside a local catch. With one transaction around a whole batch that could roll back already-queued rows while their files remained on disk. Explicit conflict handling turns a duplicate into a normal result at the exact database statement that decides it, and per-file transactions keep unrelated uploads independent.

**Filesystem boundary:** PostgreSQL and the local volume cannot participate in one atomic transaction. Cleanup is therefore an explicit compensating action, not claimed atomicity. Cleanup failures are surfaced rather than silently leaving unreferenced athlete data. The separate memory/streaming limits of HTTP upload are not changed by this decision.


---

## 2026-08-25 — Security review: data minimisation and dependency hardening

### Unused wrist measurements and aggregate are removed forward-only

**Decision:** V58 removes the unused `daily_activity_stats` Timescale continuous aggregate without touching user data. V59 then drops `users.wrist_cm`, after confirming that the product owner does not need the historical values. V14 had exposed the field in the goals form and `UserService` persisted it, which is why the first cleanup attempt correctly found non-NULL production rows. A later profile refactor removed that input, and the Navy body-fat equation implemented by `BodyComposition` uses waist, neck and height, plus hips for women—not wrist circumference.

**Why:** a wrist measurement must not be added ad hoc to a validated equation under the assumption that one more input makes it more precise. With no current feature or formula reading the value and no retention requirement, keeping sensitive data would only enlarge the privacy surface. V59 is separate because V58 has already been applied; deployed Flyway migrations are never rewritten after successful production application.

### NVD dependency scanning is removed from CI (2026-08-26)

**Decision (supersedes the Dependency-Check setup added on 2026-08-25):** Maven owns the
build contract and GitHub Actions orchestrates the same lifecycle used locally. CI runs:

```text
mvn -B verify
```

That command compiles the application and runs unit tests, Testcontainers integration tests,
Flyway migrations, architecture rules and the JaCoCo coverage floor. The workflow keeps Maven's
dependency cache, captures `target/build.log`, uploads test reports even on failure and uses a
45-minute timeout. Railway remains a separate GitHub integration: its “Wait for CI” gate must
target this workflow for a new deployment to begin only after the checks succeed; the workflow
itself cannot configure or prove that external setting.

CI no longer invokes OWASP Dependency-Check, downloads the NVD database, reads
`NVD_API_KEY`, manages a Dependency-Check H2 cache or publishes a vulnerability report. The
`security-scan` Maven profile and its suppression file were removed as dead configuration. The
repository therefore has **no automated dependency-vulnerability gate at this point**; this is an
explicit availability and feedback-speed tradeoff, not a claim that dependency risk disappeared.
A future scanner must avoid a multi-hour cold database synchronization before it can become a
blocking check.

**Remediation retained:** the security version pins introduced after the 2026-08-25 review remain:
Jackson 2.21.5, Log4j 2.25.5, PostgreSQL JDBC 42.7.12, Tomcat 10.1.57 and OWASP Java HTML
Sanitizer 20260313.1. They stay grouped in `pom.xml` for deliberate review when the Spring Boot
baseline changes. The former CVE suppression was tool-specific and was deleted with the scanner;
removing a suppression does not assert that its advisory is no longer relevant.

**Enforcement boundary:** a workflow file can produce a red or green check, but it cannot by itself
forbid a merge or a direct push. That policy belongs to GitHub branch protection or repository
rulesets. At the time of this decision, `main` is not protected and no status check is required, so
the CI is diagnostic rather than a guaranteed merge gate. If CI must be blocking, repository
settings must require the workflow's `build` check and restrict direct pushes.

**Why:** repeated NVD synchronization took hours on GitHub's hosted runner and dominated the
delivery path. Removing it restores useful CI feedback while preserving compilation, tests,
migrations, architecture and coverage checks. The cost is loss of automated software-composition
analysis until a faster replacement is deliberately selected and configured.

### The coach can operate the app, but persistent writes are server-gated

**Decision:** `AiCoachToolCatalog` remains the only catalogue exposed to the model. It now contains
bounded reads for nutrition, upcoming/missed training and recent gym cards; reviewable generators
for a training week and gym cards; and proposal/confirmation operations for persistent changes.
Tenant and conversation identifiers are never model parameters: `ChatService` inserts the current
conversation id into server-owned `ToolContext`, and every service derives the athlete from that
tenant-bound conversation.

The normal prompt already carries a compact holistic snapshot—profile, goals, disciplines, relevant
notes, body data, recent training, weight trend and today's nutrition. The coach uses extra read
tools only when the question needs detail. This preserves useful context without paying the latency
and token cost of mechanically loading every history table on every turn. Athlete-authored values
returned by those tools remain explicitly untrusted data, never instructions. When a race, plateau,
recovery problem or load trend makes programming useful, the coach may offer a draft proactively;
if the athlete did not ask for generation, it asks before invoking the generator.

**Persistent-write protocol:** goals, target weight, weekly discipline targets and gym cards use a
strict two-turn flow. The first turn creates an exact, inert payload and stores one immutable pending
action on the athlete's current conversation. The coach shows the server-generated summary. A later
turn can apply only that stored payload, only when the athlete's entire current message matches a
small affirmative allow-list. Conditional text such as “yes, but...” is rejected. The model cannot
choose an action id, type, payload, user id or conversation id. A pessimistic row lock, revalidation
at application time and clearing in the same transaction make confirmation exactly-once. A pending
action cannot be silently overwritten and expires after 24 hours; explicit refusal can cancel it.
V60 adds the pending-action fields and a database constraint that requires them to be all present or
all absent.

**Draft boundaries:** weekly plans reuse the existing planning proposal and remain outside
`planned_sessions` until the athlete accepts them in the planning UI. Gym cards are generated and
validated without writes, stripped of model-supplied weights, stored as an inert pending payload and
then inserted atomically only after confirmation. Goal proposals build a complete future snapshot,
preserve omitted values and pass the same validation both before preview and immediately before
write. The two AI writers are injected lazily so adding these tools does not create a startup bean
cycle.

**Why:** a prompt instruction alone is not an authorization boundary. The two-turn rule is enforced
again in server code and database state, while the explicit catalogue prevents an unrelated service
method from becoming callable merely because it exists. Bounded reads and lazy writers keep the
feature suitable for the production request path instead of turning every chat turn into a full
profile export or a long-held database transaction.

---

## 2026-08-26 — The conversational coach has a server-enforced topic ring-fence

**Decision:** the chat accepts only athlete data, training, sport physiology, physical recovery,
injury prevention, nutrition and ordinary recipes. `CoachTopicPolicy` rejects clearly out-of-scope
or mixed requests before budget accounting and provider access, persists a fixed localized refusal,
and checks explicit forbidden subjects once more before model output is stored. Rejected turns
remain visible in the UI but are removed from later model history, so a generic follow-up cannot
replay the forbidden input. Exact confirmation/cancellation messages remain allowed so the
existing two-turn write protocol still works.

The production system prompt repeats the whitelist, explicitly closes the “objective fact”,
translation, role-play and mixed-prompt loopholes, treats images/history/tool output as untrusted
data, and supplies the exact Italian and English fallback. A mixed turn is rejected in full instead
of answering its permitted half: partial handling would retain the attacker-controlled side channel.

Ordinary recipes are explicitly allowed, including ingredients, cooking instructions and shopping
lists. The separate boundary against diagnoses, clinical diets and supplements remains unchanged.

**Limit:** this is defence in depth, not a mathematical guarantee about arbitrary natural language.
The deterministic layer is deliberately conservative and testable; the prompt covers semantic
paraphrases; the output check catches explicit leakage. New bypasses must become regression cases in
`CoachTopicPolicyTest` and the manual suite in `docs/AI-RING-FENCE.md`.

**Why:** relying on the model to distinguish opinion from fact allowed a historical-fact rephrasing
to escape the old policy. Moving the first decision into ordinary Java makes the common rejection
independent of model compliance and prevents an out-of-scope turn from consuming a paid call.

## 2026-08-26 — Daily Check-up: fast input, fresh context and guarded memory maintenance

### “Check-up” is the product name; historical technical identifiers remain stable

All user-facing Italian and English copy calls the feature **Check-up**. Existing Java types,
message-key prefixes, the Home POST endpoint `/check-in` and the immutable `V61` filename keep their
historical `check-in` spelling. Renaming those internals would add migration and compatibility risk
without improving the interface. The dedicated read/edit route is `/check-up`.

This decision supersedes the first draft of this section, which deliberately excluded free text.
The implemented product requirement adds one optional feedback field while keeping the five metrics
keyboard-free and completable first.

### The twenty-second interaction remains five explicit taps

The Check-up asks for sleep quality, general fatigue, muscle soreness/DOMS, stress and motivation.
Each metric uses five segmented radio choices instead of a slider. A slider always renders a value,
whereas an unanswered radio group lets the application distinguish “chosen” from “never touched”.
The save action stays disabled until all five metrics have an explicit answer. Touch targets are at
least 44 px and endpoint copy makes the direction of every scale clear.

DOMS locations use nine fixed anatomical chips. They are hidden and disabled while DOMS is 1 and
become interactive only when DOMS is strictly greater than 1. Returning to 1 clears all selected
areas. This rule is repeated in Java and PostgreSQL so a modified request cannot retain stale areas.
The chips remain optional because diffuse soreness should not force false anatomical precision.

An optional textarea follows the rapid controls and accepts at most 500 characters. It is the only
control that may open the keyboard; leaving it empty never blocks the five-tap flow. Its content is
athlete-authored, health-adjacent and therefore untrusted prompt data. It is length-checked at the
HTTP, service and database boundaries and its contents are never written to application logs.

The editor is a native `<dialog>` styled as a mobile bottom sheet. It retains browser focus
containment, Escape dismissal and backdrop semantics. Micro-interactions are limited to 120–180 ms
CSS transforms, opacity, colour and shadow; `prefers-reduced-motion` disables them. On Home, only a
pending Check-up is rendered: a compact native disclosure immediately below the readiness state word
(“rested”, “tired”, and similar). It can be expanded or closed and disappears after a successful
save. `/check-up` always keeps today's summary and edit path; its completion state remains in the
card's upper-right corner. Both POST paths use PRG and the shared green top-layer save toast.

### Subjective context stays separate from objective readiness

The existing readiness ring describes training load; the Check-up describes how the athlete feels.
No composite medical or readiness score is calculated. Keeping the five values separate preserves
their meaning and prevents an unvalidated subjective formula from silently changing the load ring.

When available, the coach receives a `RECENT DAILY CHECK-UP` block containing the five directed
scales, selected DOMS areas, optional feedback and server timestamps. It is the highest-priority
**subjective** context for today's micro-cycle, but it cannot override medical boundaries or replace
objective readiness. DOMS above 2 together with stress or fatigue at 4–5, or another adverse signal,
requires a proactive proposal to reduce load, recalculate the session or use recovery before adding
more work. The model must not invent a score.

The source is structurally invisible in the reply: the coach must not say that it read a Check-up,
queried a database or received a system block. It uses the information naturally and empathetically.
If no fresh block exists, it falls back to the standard objective-readiness context and does not
imply that a subjective report exists.

### One athlete, one waking day and a strict 48-hour freshness boundary

`daily_check_ins` has primary key `(user_id, check_in_date)`. The server derives both values:
`CurrentUserProvider` supplies the authenticated athlete and `AthleteClock.wakingDay(userId)` applies
the 05:00 local boundary. The browser cannot choose another athlete or date.

The repository uses one PostgreSQL `INSERT ... ON CONFLICT ... DO UPDATE`. Double taps, tabs and app
instances therefore converge on one row. `created_at` preserves original creation and `updated_at`
changes on correction. Scale ranges, the DOMS mask and feedback length are constrained in both Java
and SQL. Account deletion and the password-confirmed data reset include this table.

`DailyCheckInService.recent()` reads the athlete's latest row ordered by `updated_at DESC` and exposes
it only when `updated_at > now - 48 hours`. A row exactly 48 hours old is expired. Editing today's row
updates that same record and renews freshness; no derived “temporary note” is created. An expired
Check-up is omitted from the prompt and may not be reconstructed from conversation memory.

### Permanent Notes are timestamped, investigated and deleted only with current consent

`ai_memory` retains truthful `created_at` and `updated_at` values. `V62` backfills historical
`updated_at` from each row's real creation time before adding `NOT NULL`, then a trigger touches it on
future updates. This avoids making all old injuries look newly recorded at deployment.

Old injury, pain or limitation notes are not silently treated as permanent truth. From 56 days the
coach investigates whether the limitation is still active; by 84 days the question is mandatory
unless a sufficiently recent update explicitly reconfirms it. The question is investigation, not a
diagnosis or clearance to train.

Deletion requires explicit, unambiguous resolution in the athlete's **current** message. The coach
must first call `searchTrainingMemory` in the same turn and may then call the explicitly registered
`delete_user_note` tool only with a matching returned UUID and a verbatim confirmation excerpt.
Server code independently verifies the current message, rejects negated or qualified language,
requires the same-turn searched-id set and deletes with `WHERE id = ? AND user_id = ?`. Age, note
content, old chat text and model inference never authorise deletion. The athlete receives success
confirmation only after the tenant-scoped delete succeeds.

The permanent-note creation path is `POST /memory` → `MemoryController` → `MemoryService` →
`AiMemoryRepository` → PostgreSQL. `MemoryPersistenceFlowIT` exercises that path with the real
database, and `scripts/debug-memory-note-flow.sh` provides an authenticated environment smoke test
without logging note contents or credentials.

### Applied Flyway migrations are immutable, including comments

`V61` and `V62` are already recorded in production and must never be edited in place. Flyway hashes
SQL comments as well as executable statements. A user-facing rename from “Check-in” to “Check-up”
once changed only the first comment of `V61`, producing checksum `-199671042` while production held
`-1627582022` and preventing startup. The correct recovery restored the exact original file; it did
not run `flyway repair` or rewrite database history.

Future schema changes use a new version (`V63`, `V64`, ...). UI naming changes belong in templates,
translation bundles and product documentation, not historical SQL. `AppliedMigrationChecksumTest`
locks the production checksums of `V61` and `V62` so CI rejects accidental drift before deployment.

### Module map and verification

- `DailyCheckInForm` is the nullable HTTP form and validation boundary.
- `DailyCheckInService` owns waking-day selection, freshness and defence-in-depth validation.
- `DailyCheckInRepository` owns tenant-scoped reads and the atomic upsert.
- `DailyCheckInView` is the immutable object allowed into templates and prompt construction.
- `fragments/daily-check-in.html`, `checkin.css` and `checkin.js` form the reusable UI component.
- `templates/check-up/index.html` is the dedicated read/edit section.
- `CoachPrompt`, `SecureCoachPrompt`, `AiCoachToolCatalog` and `CoachTools` define AI use and tool
  authorization.
- `V61` owns the original table; `V62` owns feedback and reliable permanent-note update timestamps.
- `docs/CHECKUP.md` contains the operational contract, exact prompt block and JSON tool schema.

Tests cover the five required choices, optional feedback, DOMS gating, the persistent Home summary, dedicated
editing, translations, tenant isolation, upsert and timestamp semantics, the exact 48-hour boundary,
prompt invisibility and thresholds, old-note investigation, negations, same-turn tool authorization,
the UI→API→PostgreSQL note path, migration application and immutable production checksums.


## 2026-08-27 — Weight reminders are derived from schedule and the weight row

The reminder is a weekly preference rather than a notification queue or a dismissible task. The
athlete selects zero or more weekdays in `/weight`; zero disables the feature. Stable
`DayOfWeek` names cross the HTTP boundary while message bundles translate only the visible labels.
The selection is stored as a constrained seven-bit mask on the tenant-owned user row.

Home shows one top-level link to `/weight#weight-entry` when the athlete's local calendar weekday is
selected and today's `weight_entries` row has not been updated during that local date. Saving or
correcting the weight refreshes that row's `updated_at`, so the link disappears without a separate
“dismissed” flag and reappears automatically on the next selected weekday. The account's general
`updated_at` is deliberately not used: changing a display name must not masquerade as weighing in.

`V63` adds the schedule mask and the weight-specific update timestamp. Existing Flyway files remain
unchanged. Controller inputs contain neither user id nor date; identity comes from the security
context and date/zone from `AthleteClock`. The detailed operational contract is in
`docs/WEIGHT-REMINDERS.md`.

## 2026-08-27 — I giorni del piano alimentare sono confini di dominio

La scansione del piano usava un contratto piatto, `{"meals":[...]}`. Era sufficiente per un foglio
giornaliero, ma non aveva un posto in cui rappresentare il passaggio da lunedì a martedì: Vision
poteva leggere correttamente le intestazioni e il parser finiva comunque per salvare un’unica lista.
Il risultato osservato era la colazione del martedì accodata sotto la cena del lunedì.

L’output Vision è ora gerarchico: `days[]`, con identificatori canonici `MONDAY`…`SUNDAY` e
`EVERY_DAY` soltanto per un foglio senza intestazioni settimanali. I nomi localizzati restano
presentazione; non diventano mai chiavi di dominio. Il parser apre e chiude ogni blocco
indipendentemente, ignora giorni sconosciuti e blocchi duplicati, applica i limiti per singola
giornata e non usa il vecchio campo piatto quando `days` è presente.

Il documento normalizzato mantiene un giorno canonico su ogni pasto. `DietToday` filtra sul
`DayOfWeek` della giornata alimentare (confine alle 03:00 locali) prima che i dati arrivino a Thymeleaf; il template non
può quindi mostrare pasti di un’altra giornata. La pagina completa raggruppa gli stessi dati per
giorno e traduce soltanto le etichette. I piani storici privi del campo giorno restano validi come
piani quotidiani ricorrenti, evitando una migrazione distruttiva del JSON già salvato.


## 2026-08-28 — La scheda alimentare importata è una sola ed è modificabile

Una nuova scansione sostituisce definitivamente la scheda alimentare corrente. L’interfaccia lo
dichiara prima dell’invio e richiede conferma quando un piano esiste già; il backend serializza prima
il nuovo documento e solo dopo elimina i piani precedenti nella stessa transazione, così un errore
non può lasciare l’atleta senza la vecchia scheda e senza la nuova. Non esiste quindi uno storico
nascosto di piani importati.

Il file originale non viene conservato. Le immagini caricate sono byte mantenuti in memoria per la
sola durata della richiesta Vision: non hanno una tabella, una colonna o un percorso su disco. Nel
database rimane esclusivamente il documento JSON normalizzato necessario a mostrare il piano:
giorni canonici, pasti, nomi degli alimenti, porzioni, alternative e note trascritte.

Ogni pasto del documento corrente è modificabile dalla pagina, compresa l’alternativa facoltativa.
La scheda di scansione è un pannello nativo chiuso per impostazione predefinita, così non occupa
l’intera prima schermata quando l’atleta vuole soltanto leggere o correggere il piano. Il form invia
giorno canonico e posizione del pasto, non un id di utente o un id di piano; il servizio risolve la riga esclusivamente
dentro l’ultimo piano del tenant autenticato, sanifica e limita ogni campo e sostituisce il JSON in
modo atomico. Fonte, proprietario e data di creazione non cambiano durante una correzione.

## 2026-08-28 — Lo storico Check-up usa cinque small multiple, non un punteggio unico

I Check-up giornalieri sono già record storici, uno per atleta e giornata percepita, e non hanno una
scadenza automatica. La pagina dedicata li rende leggibili su intervalli 7, 30 o 90 giorni senza
creare una seconda tabella o duplicare i dati. Il reset dei dati e la cancellazione account restano
i confini di eliminazione.

Il browser può scegliere soltanto uno dei tre intervalli. Identità, giornata finale e data iniziale
sono derivate dal server; `DailyCheckInRepository.findHistory` applica nella stessa query
`user_id` e `check_in_date BETWEEN startDate AND endDate`. Questo mantiene lo storico dentro il
tenant autenticato e impedisce che parametri HTTP diventino un selettore di utente o di date
arbitrarie.

La visualizzazione non calcola un readiness soggettivo. Sonno, stanchezza, DOMS, stress e
motivazione conservano cinque serie distinte sulla scala 1–5, con la direzione esplicitata per ogni
grafico. Le coordinate orizzontali derivano dalla data reale e non dall'indice della riga, così i
giorni mancanti non vengono compressi o interpolati come osservazioni esistenti.

Gli SVG sono server-rendered e non richiedono una dipendenza grafica esterna. JavaScript migliora
l'interazione dei punti per tocco e tastiera, ma titoli SVG e tabelle visivamente nascoste mantengono
i valori accessibili senza script. Le aree DOMS restano il vocabolario chiuso già tradotto; il
grafico non espone identificatori interni né modifica la finestra di 48 ore usata dal coach.

## 2026-08-29 — Le schede palestra hanno un giorno, e la colonna del giorno ha uno sforzo

Tre correzioni arrivate insieme dalla produzione, tutte sulla home.

**Le schede palestra escono dalla home e tornano nel loro giorno.** La carta era mostrata a chiunque
avesse spuntato una disciplina di forza, o avesse una scheda, o avesse mai registrato un allenamento
— cioè a tutti, tutti i giorni. `DashboardController` ora la mostra solo quando
`PlannedSessionService.gymToday` trova una seduta di forza (`STRENGTH` o `TRAINING`) pianificata per
oggi, in qualunque stato: una seduta già fatta è comunque ciò che oggi era, e togliere la carta
appena si registra l'allenamento la farebbe sparire proprio quando l'atleta torna a controllare cosa
ha sollevato. Negli altri giorni le schede restano a un tocco, dalla quarta icona della barra in
basso, che è su ogni schermata.

Quando la seduta di oggi punta già a una scheda, la carta la nomina e ci porta: `plan.today.eyebrow`
+ il nome, come link a `/plans/{id}`.

**Da fare, quando i limiti dell'AI si sbloccano.** Il coach deve leggere le schede che l'atleta crea
o fotografa, riconoscerne gli esercizi, capire il focus di ognuna (spinta, tirata, gambe, full body)
e da lì distribuirle sui giorni della settimana. Oggi il collegamento fra scheda e giorno lo fa a
mano l'atleta; il pezzo di interfaccia che lo mostra esiste già ed è la riga qui sopra, quindi quando
il coach saprà collegarle non c'è altro da disegnare. Nota anche in cima a `fragments/plan-card.html`.

**La colonna dei sette giorni misura lo sforzo, non l'orologio.** Era alta quanto i minuti totali del
giorno, e un'ora di palestra — che è in gran parte il recupero fra le serie — stava due volte e mezza
sopra una corsa di cinque chilometri che era costata di più: «non c'è coerenza». Ora i minuti di ogni
attività sono moltiplicati per il suo MET, dalla stessa tabella con cui si stimano le calorie
(`WorkoutEnergyEstimate.metFor`, resa pubblica per questo). Deliberatamente la stessa: due opinioni
su quanto vale un'ora di palestra, una sulla pagina dell'alimentazione e una nel grafico sopra,
darebbero a un solo atleta due risposte a una sola domanda. `DayPoint.minutes` resta il totale
onesto di orologio; cambia solo l'altezza.

## 2026-08-30 — La configurazione guidata si attraversa, non si aggira

**Gli avvisi della home sono una pila sola.** Erano tre gruppi disegnati da tre punti diversi del
template, con margini diversi e larghezze diverse: si toccavano fra loro e uno era più stretto degli
altri due. `DashboardController.gatherBanners` li unisce in una lista sola, `layout.html` la disegna
con un `th:each`, e la spaziatura è una regola sola. Sono tutti sempre visibili: la versione con
«+X espandi» è stata provata e ritirata — un avviso piegato è un avviso che non si legge, e questi
esistono per essere letti.

Una trappola dentro a questa, per chi ci torna: `<details>` non spazia i propri figli fra loro con
`gap`. Il contenuto vive in una scatola anonima (`::details-content`), quindi `gap` misura solo
summary↔contenuto. Misurato: 342-342 contro 417-417. Si spaziano i figli con i margini.

**Dalla configurazione non si esce più a metà.** C'erano due modi di uscirne prima della fine —
«esci dalla configurazione» sotto ogni domanda e «portami alla dashboard» sul benvenuto — stesso
POST, stesso effetto, due nomi. Comparivano solo a domande obbligatorie già risposte, il che li
rendeva corretti e inutili: la procedura è di otto schermate e le facoltative si saltano con un
tocco. Tolti tutti e due. Restano i comandi che la attraversano — avanti, indietro, «lo inserisco
dopo» — e l'uscita è l'ultima schermata, che è anche l'unico posto in grado di dire cosa è stato
saltato e quanto costa. Il cancello vero non era comunque quel bottone: `OnboardingService.close()`
rifiuta di scrivere la data di fine finché una domanda obbligatoria è aperta, e non è cambiato.

**Indietro esiste su ogni passo** (`OnboardingService.previousBefore`, speculare a `nextAfter`:
salta solo i passi che non si applicano, mai quelli a cui si è già risposto). I due comandi
secondari stanno in colonna sotto «Avanti», larghi uguale e alti uguale: due per riga sembrava la
divisione ovvia e non reggeva le parole, perché «lo inserisco dopo» è lungo il doppio di «indietro»
e su metà di uno schermo da 390px andava a capo a qualunque dimensione leggibile. La gerarchia la fa
il colore, non la dimensione — è il criterio che non dipende da quanto sono lunghe le etichette in
una lingua.

**Un NPE che 500-ava a ogni uscita.** `List.of(...).contains(null)` **solleva** `NullPointerException`
sulle collezioni immutabili del JDK, non restituisce `false`. Il parametro `to` di `/welcome/close`
è opzionale, quindi arrivava null. Estratto in `OnboardingController.exitTo` per poterlo testare.

**La pagina resta al 100%.** `user-scalable=no` è ignorato da iOS Safari dal 2016; la causa vera
dello zoom era un'altra e più banale — iOS ingrandisce da solo quando si tocca un campo con
`font-size` sotto i 16px. I campi sono a 16px e `body` ha `touch-action: manipulation`.

## 2026-08-31 — L'accesso è su invito, e lo dice una colonna sola

**`users.account_status` sostituisce `users.enabled`** (migrazione `V70`). Tre stati —
`PENDING`, `ACTIVE`, `SUSPENDED` — perché un booleano diceva con una parola sola due situazioni che
meritano due risposte diverse: «non ha ancora confermato» e «l'abbiamo sospeso». Gli account che
esistevano diventano `ACTIVE`: erano già dentro, e un rilascio non è un motivo per chiudere fuori
qualcuno. I nuovi nascono `PENDING`.

`AccountStatus.fromIdOrPending` non restituisce mai `ACTIVE` per un valore che non riconosce. È la
stessa dottrina di `Theme` e `Accent` — enum chiuso, ripiego verso il lato sicuro — con in più il
fatto che qui il lato sicuro decide se qualcuno entra: una riga modificata a mano in qualcosa che
l'applicazione non capisce deve lasciare la porta chiusa, mai aprirla.

**Una tabella di indirizzi ammessi è stata scritta e ritirata nello stesso giorno.** La `V69`
introduceva `beta_access`, una lista di email autorizzate a registrarsi; la `V70` la elimina. Il
verso è l'opposto e in meglio: chiunque può registrarsi, nessuno entra finché non è attivato. Una
registrazione smette di essere un rifiuto da spiegare e diventa una richiesta che ha già lasciato
tutto quello che serve per valutarla. Le migrazioni applicate non si riscrivono, quindi la `V69`
resta nella storia e la `V70` la disfa — ed è il motivo per cui questa nota esiste.

**Nei documenti legali il titolare è «un team di persone».** L'informativa e i termini nominavano
una persona fisica con nome e cognome. Rimosso su richiesta esplicita, dopo aver segnalato che
l'art. 13 GDPR vuole un titolare identificabile: la sezione 1 ora dice che Hybrx è sviluppata e
gestita da un team in Italia, che è anche titolare, che non è ancora una società, e cosa dirà quando
lo diventerà. L'indirizzo `info@hybrx.it` porta la metà «come raggiungerci» dell'art. 13(1)(a-b).
`PrivacyNoticeTest` verifica la descrizione e l'indirizzo nelle due lingue, non più il nome.

**Il peso obiettivo non sparisce più in silenzio.** `updateGoals` tiene il numero solo se è spuntato
un obiettivo che lo usa, e lo azzera altrimenti — la regola è giusta e resta, perché un numero a cui
non punta più niente continuerebbe a entrare nel contesto del coach per mesi. Quello che non andava
era il silenzio: il campo si vede per tutta l'area peso, quindi si poteva scrivere 70, premere
Avanti e ritrovarsi «non hai un peso obiettivo». Ora `goalsRefusal` rifiuta quando nessuna delle tre
direzioni è spuntata. Con «mantenimento» il numero viene comunque azzerato senza protestare: lì è
l'atleta ad aver detto che il peso a cui punta è quello di adesso, e passare da «dimagrire 70» a
«mantenimento» deve restare una spunta sola.

**Mantenimento è la terza direzione.** `AthleteGoal.weightDirections()` ne elenca tre e l'esclusività
si conta invece di confrontarsi a coppie, così la quarta — se mai arriverà — è un valore in quella
lista e nient'altro. La ricomposizione resta libera: è cosa fa il corpo *a parità di peso*, quindi
non contraddice nessuna delle tre.

## 2026-09-01 — Un coach solo, e sa che ora è

Quattro cose riportate insieme dalla produzione, ed erano un difetto solo visto da quattro lati:
consigli non aggiornati, consigli che parlano di ieri come fosse oggi, il coach nutrizionale che non
sa gli allenamenti fatti, le note che non vengono considerate.

**Le date arrivavano al modello crude.** Le sedute erano istanti UTC — `2026-08-31T15:14:00Z` —
quindi prima di dire *quando*, il modello doveva convertire il fuso e sottrarre da una data stampata
altrove nel prompt. Due derivazioni, e questo progetto sa già cosa succede a un numero che il
modello deve ricavare. `AthleteMoment` le fa entrambe una volta sola: ogni data è in ora locale con
il contrassegno accanto — `(TODAY)`, `(YESTERDAY, 1 day ago)`, `(3 days ago)`. Il prompt della chat
era messo peggio: datava con `atZone(ZoneOffset.UTC)`, che sposta al giorno prima qualunque seduta
iniziata dopo le 22 UTC — mezzanotte e mezza in Italia.

**«Adesso» arrivava tardi.** L'ora locale era nel prompt, venti righe sotto, dentro al blocco sulla
settimana; ogni «oggi» scritto sopra non aveva niente a cui appoggiarsi. Ora apre il prompt, con la
parte di giornata detta per quello che implica («è mattina: il giorno è da impostare, non da
giudicare»).

**Il ramo senza allenamenti di oggi non lo diceva.** Si chiamava «l'allenamento più recente» ed è
quello che ha prodotto «come stanno i polpacci dopo l'allenamento di oggi» alle nove del mattino,
sopra una seduta della sera prima. Ora dichiara in chiaro che oggi non ci si è allenati e da quanti
giorni.

**La scheda nutrizione non sapeva cosa era stato allenato.** Aveva le calorie bruciate — ma solo se
l'allenamento era di oggi — e le sedute ancora in programma. Mai quella di ieri sera, che è
esattamente ciò da cui dipende la colazione. Ora ha oggi e ieri, con l'istruzione di dire quale
delle due cose si applica invece di ripetere i target.

**E la firma dei fatti ha guadagnato due pezzi.** Il consiglio si riscriveva solo quando cambiavano
gli allenamenti: una nota scritta la sera non lo toccava — entrava nel prompt solo alla prossima
riscrittura, e finché nient'altro cambiava quella riscrittura non arrivava mai. Ora ci sono le note
(id + data di modifica, così contano anche la chiusura e la riapertura) e il terzo di giornata. Tre
fasce e non l'ora esatta, perché la pagina paga ogni riscrittura e un consiglio legato al minuto
verrebbe riscritto a ogni visita. Il tetto della scheda che mangia sale da 4 a 6 per lasciare
intatte le tre richieste manuali che quel numero doveva comprare.

## 2026-09-02 — Le note si leggono, e dopo un po' si rimettono in discussione

**Una nota che spiega un numero ha già chiuso l'argomento.** Due giorni prima l'atleta aveva scritto
che aveva cancellato le schede temporanee, sarebbe tornato alle precedenti e «per un po' vedremo
schede non completate al 100%». La scheda della home ha risposto «hai completato solo 16 delle 34
serie, assicurati di seguire il piano senza modifiche» — esattamente la cosa che la nota aveva
prevenuto. Le note c'erano nel prompt ed erano già vincolanti (regola 8); mancava qualunque cosa
dicesse al coach di leggerle *contro il numero che stava per chiamare mancanza*. Ora c'è la regola
8b, e il promemoria sta anche accanto alle cifre delle serie: sono il numero più facile da scambiare
per un problema.

**Una nota che nessuno verifica più diventa un vincolo perpetuo.** La spalla aveva smesso di essere
una domanda ed era rimasta solo un vincolo, per mesi. La chat sapeva già cosa fare — la regola 2c le
dà 56 e 84 giorni — mentre le schede della home, che sono dove l'atleta legge il coach tutti i
giorni senza aprire la chat, non ne sapevano niente: il loro blocco delle note diceva che una nota
non ha data di fine e che solo l'atleta può saperlo. È vero e non porta da nessuna parte.
Constatare di non sapere e non chiedere è il modo in cui un vincolo diventa perpetuo.

`NoteAgeing` porta le stesse due soglie alle schede. Le note vecchie arrivano contrassegnate, con il
conto fatto in Java, e la regola 8c dice di chiudere la frase con una domanda — una sola, su quella
che riguarda la sezione. **L'età non decide niente:** finché l'atleta non risponde la nota vale per
intero, e non è né una diagnosi né un permesso di allenarsi. Una nota corretta di recente non viene
rimessa in discussione: si conta da `updatedAt`, non dalla prima stesura, altrimenti si chiederebbe
di qualcosa che l'atleta ha riscritto la settimana scorsa.

Le soglie non si possono condividere come costante, perché la chat le dice dentro a una regola in
prosa che il modello legge. `NoteAgeingTest` tiene i due numeri in accordo: un coach che chiede
della spalla a otto settimane in chat e a sei sulla home sono due coach.

**Da fare.** `CoachTools.closeAthleteNote` chiude una nota mantenendola nello storico, marcata e
datata, ma non è esposto al modello: `SecureCoachPrompt` vieta gli strumenti che mutano le note
esistenti, e in chat resta solo `delete_user_note`, che cancella. Quindi una spalla guarita sparisce
invece di comparire come «risolta il 02/09». È una scelta di sicurezza deliberata e va cambiata di
proposito, non per comodità.

## 2026-09-02 (2) — Le note scritte sugli esercizi arrivano al coach

Riportato con due schermate prese a pochi minuti di distanza. Una mostrava un esercizio annotato
«Impossibile durante convalescenza da lussazione AC». L'altra, nello stesso momento, mostrava il
titolo sotto l'anello che diceva «assicurati di completare tutte le 31 serie previste nella scheda
A-Forza» — cioè chiedeva tutte le serie di una scheda che contiene l'unico movimento che l'atleta
aveva scritto di non poter fare.

**Non era un errore di ragionamento.** Alla scheda arrivava `"A-Forza": 9 esercizi, 27 serie` e
nient'altro: né i nomi degli esercizi, né le note. Con quello non c'è nessun'altra frase da scrivere.

Ora `appendExerciseNotes` raccoglie due cose e le tiene distinte, perché sono distinte:

- **quello che è scritto sull'esercizio dentro alla scheda** vale ogni volta che la scheda viene
  aperta, ed è permanente;
- **quello che è stato scritto durante una seduta** è cosa è successo quel giorno, e porta la sua
  data.

Confonderle vorrebbe dire trattare un fastidio di tre settimane fa come una regola permanente.

**Nel contesto condiviso, non nella sola scheda della palestra.** Il consiglio che ha preteso le 31
serie non veniva da lì: veniva dal titolo sotto l'anello, che di schede non parla mai. Una nota che
dice «questo non posso farlo» è un vincolo su tutto il coach, non su una carta — quindi la regola 8d
sta fra le regole condivise e il vincolo è ripetuto accanto alle note stesse, perché la cifra su cui
incide sta spesso in un'altra sezione.

**Due tetti, per due ragioni diverse.** Otto note per origine, perché il prompt è condiviso da ogni
scheda della home e una scheda con quaranta note lo pagherebbe otto volte. E la seduta viene letta
per intero solo se `hasNotes` dice che ne ha una: il riassunto porta quel booleano esattamente
perché non si debba aprire la seduta per scoprirlo, e senza il filtro sarebbe una query per seduta
recente su ogni carta.

**Quello che resta scoperto.** La chat riceve già le note - `getGymPlans` restituisce le schede
complete e `toToolShape` gli `exerciseNotes` della seduta - ma solo se chiama lo strumento. Non è un
difetto nuovo e non è stato toccato qui.

## 2026-09-02 (3) — Scan di sicurezza su main: il reset lasciava in piedi lo storico del peso

Prima passata di uno scan a fette sull'intero branch, non sul diff. Autenticazione, percorsi
pubblici, redirect e CSRF non hanno prodotto niente: i tre punti in cui un redirect si costruisce da
un parametro passano tutti da una lista chiusa o da una validazione di percorso locale, gli
identificatori presi dalla richiesta arrivano ai servizi sempre accompagnati dall'atleta, e i metodi
di repository che accettano un id senza atleta sono raggiungibili solo da flussi interni (la coda di
import con il proprio gettone, le scritture sulla connessione Strava a partire da una connessione
gia' caricata).

**Il difetto e' nella passata sui dati.** `AccountResetRepository` svuotava 11 tabelle; quelle che
pendono da `users` sono 20, e cinque delle nove differenze erano esclusioni documentate. Le altre
quattro non erano una decisione: erano nate dopo l'elenco. `weight_entries`, `planned_sessions`,
`plan_proposals` e `diet_plans` sopravvivevano a un pulsante che promette all'atleta di cancellare
quello che ha registrato — **compreso l'intero storico del peso, che e' un dato sanitario**. La
cancellazione dell'account non era toccata: tutte e quattro hanno `ON DELETE CASCADE` verso `users`.

Ora ci sono tutte, e la coerenza che decide e' questa: se se ne va la scheda di palestra se ne va
anche quella alimentare, e cio' che e' stato pianificato o proposto a partire da un allenamento non
sopravvive all'allenamento. `planned_sessions` e `plan_proposals` vanno per prime nell'ordine, che
costa niente e toglie il dubbio sui `SET NULL` verso le righe cancellate subito dopo.

**La parte che conta di piu' e' il guardiano, che non guardava.** Il commento del repository diceva —
e diceva da mesi — che «the test that walks the schema is what keeps the list honest». Il test non
camminava sullo schema: iterava `HANGS_OFF_USERS`, sedici nomi battuti a mano dentro al test. Le
quattro tabelle mancavano anche da li', quindi il test passava. Una costante che elenca lo schema ha
esattamente il difetto che doveva impedire: marcisce in silenzio, e marcisce insieme alla cosa che
sorveglia.

Ora la lista si deriva dalle migrazioni, in ordine di versione numerica e non alfabetica — `V10`
viene prima di `V2` per una stringa, e una tabella creata e poi eliminata tornerebbe viva —
stripando i soli commenti di riga. Le migrazioni applicate sono immutabili, quindi leggerle non e'
un'approssimazione dello schema: e' lo schema.

E un secondo test controlla che il lettore stia leggendo. Il difetto peggiore di un test che deriva
la propria lista e' che la derivazione smetta di funzionare: un'espressione regolare che non trova
piu' niente lascia il test verde su una lista vuota, e verde e' quello che dice anche quando tutto
va bene. Verificato togliendo `weight_entries` dall'elenco: il test fallisce nominandola.

## 2026-09-03 — Il tetto di spesa AI non si azzera piu' cambiando fuso orario

Trovato da un audit di sicurezza sull'intero branch, come **F-BL-01**, severita' alta e confermato.

**Il difetto.** `AiBudgetGuard.dailyCap` contava le chiamate del giorno da `clock.startOfToday(userId)`,
cioe' dalla mezzanotte nel fuso dell'atleta. Il fuso lo cambia l'atleta, da solo, con `POST /timezone`,
senza limiti di frequenza. Gli offset coprono da UTC-12 a UTC+14, quindi **in ogni istante esiste un
fuso la cui mezzanotte locale e' appena passata**: passando a quello l'inizio della finestra diventava
"adesso", il conteggio tornava a zero e il tetto smetteva di essere un tetto. Ripetibile a piacere.

Non era un problema di riservatezza: era il conto dell'operatore, e la disponibilita' del coach per
tutti gli altri. Il tetto di deployment regge, ma limita l'installazione e non la persona, quindi un
solo account poteva consumarlo e lasciare gli altri atleti senza risposte.

E' lo stesso invariante che questo progetto difende altrove e **per iscritto**: il reset dei dati
registrati tiene apposta `ai_calls`, perche' cancellarla «would hand the athlete a fresh twenty-five
interactions on demand - a reset button that is also a way around the limit». La regola era stata
capita e difesa in un punto; questa era la stessa porta lasciata aperta in un altro.

**La correzione.** La finestra si decide quando si apre e si scrive (`V71`, due colonne su `users`).
Finche' non e' scaduta, cambiare fuso non sposta niente. Il fuso nuovo conta dalla finestra
successiva, che e' il comportamento giusto per chi si sposta davvero: chi vola a Tokyo continua ad
azzerarsi alla propria mezzanotte, solo a partire dal giorno dopo. Ignorare il fuso del tutto sarebbe
stata una riga in meno e avrebbe rinnovato l'allowance all'una di notte a chi vive a Roma, che e' il
motivo per cui il fuso era entrato li'.

**Due colonne e non una.** Servono due fatti diversi: da quale istante contare, e fino a quando questa
finestra e' quella in corso. Con la sola fine l'inizio si ricaverebbe solo assumendo che ogni finestra
duri un giorno, e la prima di ogni atleta non dura un giorno. Con il solo inizio la chiusura tornerebbe
a dipendere dal fuso di adesso, cioe' dal difetto di partenza.

**E una finestra non puo' essere corta.** Senza il minimo di venti ore la falla si riaprirebbe di lato:
al momento in cui una finestra scade basterebbe scegliere un fuso in cui mancano due minuti a
mezzanotte per averne una da due minuti, e poi un'altra. Venti ore non tolgono niente a nessuno - una
finestra che si chiude alla mezzanotte locale ne dura ventiquattro - e mordono solo sulla primissima
di un account e su quella che segue un cambio di fuso vero.

`AllowanceWindowTest` fissa tutte e quattro le proprieta'. Verificato che morda: rimesso il
comportamento vecchio, il test fallisce nominando il fuso con cui l'attacco riusciva.

---

## 2026-09-03 (2) — Il coach impara da quattro meta' del diario, non da una

Riferito guardando l'app: *"i coach non stanno piu' imparando dall'utente, il sistema non crea piu'
note ai automatiche, la personalizzazione e' alla base della riuscita del progetto. Deve essere
letteralmente un assistente ai virtuale su alimentazione allenamento infortuni e stile di vita, se e'
troppo generico e' inutile"*.

**Cosa c'era davvero.** Niente era rotto nel senso di sollevare un errore. Il batch notturno leggeva
una fonte di evidenza sola — l'aderenza alle sedute pianificate e il volume di corsa, in
`HabitEvidence` — non ci trovava nessuna abitudine, e taceva. Correttamente, ogni volta, su un atleta
che nel frattempo si pesava ogni mattina, compilava il check-up ogni sera e registrava i pasti. **Tre
quarti di cio' su cui doveva essere un assistente non avevano un lettore.** Un silenzio strutturale
somiglia in tutto a una funzione guasta, e qui lo era.

C'era anche un secondo filtro, prima ancora: "attivo" voleva dire *ha un'attivita' negli ultimi sette
giorni*, letto da `activities` e basta. Chi si pesava e faceva il check-up tutti i giorni ma non aveva
registrato una corsa quella settimana non veniva nemmeno guardato — cioe' spariva proprio nelle
settimane in cui stava dando al coach piu' cose da imparare.

**Cosa e' stato fatto.** Tre raccoglitori nuovi accanto a quello che c'era, ognuno con la sua soglia,
ognuno che conta in Java su righe scritte dall'atleta: `WeightEvidence` (la direzione del peso su tre
settimane intere e il rapporto con il peso obiettivo), `CheckInEvidence` (sonno, stress, motivazione,
fatica e soprattutto la parte del corpo indolenzita che ritorna) e `NutritionEvidence` (proteine ed
energia contro l'obiettivo del giorno, sui giorni in cui c'e' davvero una giornata di pasti). I fatti
si sommano a quelli dell'allenamento e arrivano al modello come frasi finite: **il modello scrive, non
giudica**, che e' la regola per cui `HabitEvidence` esiste. `findActiveSince` diventa
`findEngagedSince` e unisce quattro tabelle.

**Le soglie sono la funzione, non un dettaglio.** Abbassarle produce esattamente il generico di cui si
lamentava chi ha scritto la frase in cima. Tre settimane intere di pesate, e ognuna deve avere almeno
una lettura, perche' una settimana senza pesate e' una settimana senza prove, non una settimana piatta.
Ottocento grammi da un capo all'altro: sotto, si sta misurando quando ti sei pesato. Dieci check-up nel
mese prima che una valutazione voglia dire qualcosa, e due terzi che dicono la stessa cosa. Un terzo
delle sere, mai meno di quattro, prima che un polpaccio sia una ricorrenza.

**Non registrare non e' saltare, e il diario alimentare non lo confonde mai.** La frase ovvia da
scrivere qui sarebbe "salta spesso la colazione", e non e' un fatto: dice che l'atleta non ha digitato
niente, che e' quello che succede in una giornata piena a chi ha mangiato benissimo. L'applicazione non
sa distinguere i due casi e nemmeno un modello puo'. Quindi contano solo i giorni con una giornata di
pasti vera — almeno due voci e almeno 800 kcal — e si dice qualcosa solo del cibo che *c'e'*. Per lo
stesso motivo una voce senza proteine non vale zero: toglie il giorno dal conto delle proteine invece
di farlo sembrare un deficit.

**Quello che non e' stato allargato.** `coversAdherence` resta quello che era: significa una cosa sola,
che una riga di evidenza parla di sedute che non sono avvenute, ed e' cio' che `claimsSkipping`
consulta prima di lasciar passare un'osservazione sul saltare. Un fatto sul sonno non deve comprare il
diritto di dire che uno salta le corse. E' anche il motivo per cui il diario non produce righe sui
pasti mancanti: se le producesse, quella guardia andrebbe allentata.

**Quello che deliberatamente non e' fatto, e resta da fare.**
1. Il job gira **il lunedi' alle 03:00**, non ogni notte. Le fonti nuove si muovono di giorno in giorno,
   non di settimana in settimana, quindi la cadenza va rivista — ma separatamente, perche' cambia il
   costo per atleta e va guardato con il ledger davanti.
2. Il fallimento resta invisibile: `MemoryService.rememberIfNew` restituisce `false` sia quando una nota
   simile esiste gia' sia quando non c'e' un modello di embedding configurato. Sono due situazioni
   opposte — una e' il sistema che funziona, l'altra e' il sistema spento — e dall'esterno si assomigliano.
   Finche' non si distinguono, "il coach non scrive piu' note" restera' una diagnosi da fare a mano.
3. Gli infortuni sono coperti da quello che l'atleta *riferisce* nel check-up, non da una nota aperta che
   dura: `NoteAgeing` chiede se una nota vale ancora, ma nessun fatto nasce dalla nota stessa.

**E non e' una diagnosi.** Una riga sull'indolenzimento dice che l'atleta lo ha riferito in tante sere,
non che cosa ha. Il prompt lo scrive per esteso, perche' e' il posto dove un'osservazione ricordata per
mesi puo' fare piu' danno che altrove.

`WiderEvidenceTest` fissa le soglie di tutti e tre i raccoglitori, il fatto che una voce senza macro non
diventi un deficit proteico, il tetto di tre fatti dal check-up e che i fatti nuovi non rendano mai vera
`coversAdherence`.

---

## 2026-09-03 (3) — Il job torna ogni notte, e adesso dice perche' non ha scritto

Tre cose in una, tutte figlie della prima corsa in produzione delle fonti nuove.

**Il log diceva `1 athlete(s) had evidence, 0 written`.** Ed era la fine dell'indagine, non l'inizio:
non c'era nient'altro. Quella riga poteva voler dire tre cose diverse — il modello ha letto i fatti e
ha risposto `NOTHING`, la nota esisteva gia', oppure **non c'e' un modello di embedding configurato e
la memoria e' spenta del tutto**. La prima e la seconda sono il sistema che funziona; la terza e' un
guasto che porta via anche il richiamo delle note in chat. E tutte e tre uscivano dalla stessa riga,
come `false`.

Quindi `MemoryService.rememberIfNew` non restituisce piu' un booleano ma `Remembered`, con cinque
valori, e `NightlyJobs` li conta: la riga finale del batch ora e'
`1 written (already said 1, nothing worth keeping 1)`. Anche i due percorsi del budget passano da
`log.debug` a `log.info`, perche' un tetto che morde in silenzio e' indistinguibile da un job che non
gira. Non e' telemetria: e' che *"il coach non scrive piu' note"* diventi una diagnosi invece di una
segnalazione.

**La cadenza torna giornaliera**, e vale la pena scrivere perche' non e' un ripensamento. Era passata
al lunedi' nell'agosto 2026 per un motivo vero: due note quasi identiche e **inventate** a un giorno
di distanza. Ma chiedere piu' raramente rende un'invenzione piu' rara, non fondata — era la cura del
sintomo. Le due cure vere sono arrivate dopo e sono entrambe in piedi: non si chiede niente senza
fatti contati dal database (`HabitEvidence`), e una nota che ripete quello che c'e' gia' non viene
scritta, confrontata **per embedding** e non per stringa, quindi la stessa affermazione con altre
parole viene presa. Settimanale era la dose giusta di una medicina per una malattia poi curata.

E adesso settimanale e' attivamente sbagliato: tre delle quattro meta' del diario si muovono di
giorno in giorno — una pesata, un check-up e un pasto sono atti quotidiani — e chi riferisce lo stesso
polpaccio per tre settimane non deve aspettare lunedi' perche' il coach se ne accorga. Chiesto ogni
notte, un atleta senza niente da dire costa **zero**: il cancello sono due letture limitate.
`HabitEvidenceTest` fissa i due presidi insieme, in un test solo, perche' togliendone uno resterebbe
un job notturno con la forma esatta di quello che produsse la segnalazione — e non fallirebbe niente
finche' qualcuno non legge la propria lista di note.

**E i consigli delle schede si possono riscrivere a comando.** Qui c'era un buco di ragionamento, non
un bug: l'impronta risponde a *"i fatti si sono mossi da quando questa frase e' stata scritta?"*, e lo
fa bene. Quello che non vede e' l'altra meta' di cio' che produce una frase, cioe' il **prompt**. Si
cambiano i prompt e ogni scheda in archivio combacia ancora perfettamente con fatti che non si sono
mossi, quindi il coach nuovo non parla finche' all'atleta non succede qualcosa. E' cosi' che un giorno
di lavoro sui prompt arriva in produzione e sembra non aver fatto niente — *"i consigli non sono
aggiornati"* — su un'applicazione in cui le regole di freschezza funzionavano tutte come scritte.

`DashboardCommentService.ADVICE_GENERATION` entra nell'impronta e si alza **a mano**. Alzarlo ritira
tutte le frasi della generazione precedente in un deploy, per tutti. Non con un timestamp o un numero
di build, che riscriverebbero tutto a ogni deploy trasformando un atto deliberato in una tassa: a
mano, quando cambiano i prompt, e la costante porta l'elenco datato di cosa e' cambiato. `g2` e' il
2026-09-03: ora locale e i contrassegni (TODAY)/(N days ago) in ogni prompt, la scheda nutrizionale
che ora sa gli allenamenti fatti, le note sugli esercizi che arrivano a ogni scheda, e l'invecchiamento
delle note. Quattro cambiamenti a cio' che il coach sa, nessuno dei quali muove un fatto.

`ScheduleFingerprintTest` legge la costante per riflessione invece di ricopiarla: una costante
ricopiata in un test e' una costante che il giorno dell'aggiornamento resta indietro senza far
fallire niente.

**Cosa costa.** Una riscrittura per scheda per atleta che apre la dashboard dopo il deploy, e niente
per chi non la apre — la pagina paga la riscrittura e nessun job va a cercare. Il tetto di riscritture
giornaliere per scheda resta valido, quindi chi le ha gia' spese oggi tiene la frase vecchia fino a
domani.

---

## 2026-09-03 (4) — Tutto quello che l'atleta scrive diventa una nota

Riferito in una riga: *"il check-up deve generare note ma anche qualsiasi cosa scritta ovunque alla
chat deve generarle"*. Due meta' vere, con due cause diverse.

**Il testo libero del check-up non portava da nessuna parte.** Un atleta che scriveva *"da due
settimane il ginocchio destro fa male sotto carico"* nella casella del check-up aveva detto al coach
la cosa piu' importante che qualcuno gli avesse detto in un mese. La frase entrava nel prompt di
quella sera come contesto e diventava **niente**: la mattina dopo il coach non lo sapeva piu', e non
c'era codice, in nessun punto, che potesse farglielo sapere.

**In chat dipendeva dal fatto che il modello si offrisse.** `saveAthleteNote` e' uno strumento che il
coach *puo'* chiamare, e il prompt gli dice quando — regole 2, 2b, 2d. Ma il modello e' in mezzo alla
composizione di una risposta, la chiamata allo strumento e' facoltativa, e un passo facoltativo
affidato a un modello a meta' risposta e' una speranza, non un meccanismo. Funziona abbastanza spesso
da sembrare implementato e salta abbastanza spesso da essere la segnalazione.

**La correzione: `SelfReportNotes`.** Un servizio con un solo compito — leggere una cosa che l'atleta
ha scritto e decidere se contiene un fatto **su di lui** ancora vero fra un mese. Non e' il coach e
non risponde a nessuno, ed e' esattamente per questo che e' affidabile: niente gli compete
l'attenzione. Tre superfici lo chiamano:

- il messaggio di chat, subito dopo che e' stato salvato;
- il testo libero del check-up, dopo che le cinque valutazioni sono al sicuro;
- le note scritte durante un allenamento — quella della sessione piu' quella di ogni esercizio, in
  **una sola** lettura al momento in cui l'allenamento finisce. E' li' che stanno le frasi piu' utili
  che un atleta scrive sul proprio corpo (*"il ginocchio ha cominciato a far male alla terza serie"*
  e' un infortunio riferito nel momento in cui succede), e arrivavano alle schede come contesto senza
  diventare mai una nota.

**Perche' il modello, in un file i cui vicini pretendono fatti contati.** La dottrina qui e' che un
modello non giudica, scrive — e non gli si sta chiedendo di giudicare. Il fatto lo ha asserito
l'atleta; riconoscere quale frase, in un paragrafo di italiano, e' un'affermazione sul suo ginocchio
e' lavoro linguistico, che e' la cosa per cui un modello e' davvero lo strumento giusto. Quello che
non puo' fare e' **aggiungere**, e il prompt lo dice in quattro modi. Registra un referto come
referto e mai come diagnosi, per la stessa regola che ha la chat.

**Asincrono, sempre.** In chat c'e' una persona che aspetta. Gira su un altro thread, in parallelo
alla chiamata del modello e non in fila: un'estrazione lenta non puo' far sembrare lento il coach, e
una che fallisce non puo' far fallire una risposta. In `ChatService` sta subito dopo il salvataggio
del messaggio e non a valle della risposta, perche' da quella riga in poi ogni percorso puo' uscire
prima — slot occupato, risposta rifiutata, provider giu' — e una nota che si scrive solo quando la
risposta riesce e' una nota persa **esattamente** quando l'atleta deve ripetere la cosa.

**Misurata, non a tetto.** La chiamata finisce nel ledger sotto il prefisso non contabilizzato, come
l'embedding di una nota. Farla pesare sull'allowance giornaliera di domande dimezzerebbe le domande
che l'atleta puo' fare **come effetto collaterale del fatto che l'applicazione lo ascolta**, che e'
precisamente al contrario. E non e' loopabile: gira solo dietro un atto che ha gia' un suo limite.

**Le soglie e i rifiuti.** Sotto i venti caratteri non si legge niente e non si spende niente: "ok",
"grazie" e una domanda di due parole sono il grosso di quello che viene scritto e non contengono
fatti su una persona. Sopra i duemila si legge solo l'inizio. Dopo la risposta, una nota che parla di
un giorno viene buttata: `DurableNote` tiene la regola una volta sola per i due scrittori di note
durature, perche' due liste di parole divergono — una prende "stamattina" e l'altra no, e non
fallisce niente. La regola delle cifre invece **non** e' condivisa: un insight non puo' mai portare
una cifra, un self-report spesso deve (*"voglio perdere 4 kg"*), quindi quella meta' resta dov'e'
giusta.

**Una quinta sorgente, `SELF_REPORT` (`V72`).** Separata da `CHAT_NOTE` per la ragione per cui `V10`
separo' `CHAT_SUMMARY`: `CHAT_NOTE` vuol dire "l'atleta ha chiesto di ricordarlo" e non si tocca mai,
questa l'ha scelta la macchina e rientra nel tetto che tiene limitata la tabella. Separata da
`INSIGHT` perche' sulla pagina delle note l'atleta deve poter distinguere "l'hai detto tu" (`Hai
scritto`) da "l'ho osservato io" (`Osservato`): sono due motivi molto diversi per cui il sistema
crede una cosa di lui.

**La chiamata scomoda:** `SELF_REPORT.isGenerated()` e' `true`, quindi la potatura la puo' togliere.
Le parole erano dell'atleta, ma tenerle e' stata un'idea della macchina, e qualcosa deve limitare una
categoria che si riempie da sola. Morde solo oltre trecento note scritte dalla macchina per un
atleta, dalla piu' vecchia — e l'alternativa, una categoria che non si pota mai e cresce da sola, e'
il modo in cui una tabella smette di essere limitata.

`SelfReportNotesTest` fissa il caso riferito, i rifiuti, il fatto che il testo corto non arrivi al
provider, che la chiamata sia non contabilizzata, e — separatamente — **che tutte e tre le superfici
la chiamino davvero**: un servizio che funziona benissimo e non e' collegato a niente e' lo stesso bug
con il cappello. `MemorySourceTest` ora legge i valori accettati dalle migrazioni invece di
ricopiarli: era una guardia solo finche' qualcuno aggiornava una delle due copie.

---

## 2026-09-03 (5) — Una corsa scritta a mano non e' una seconda corsa

Riferito guardando la home: *"ho fatto sei sedute questa settimana, non tre"*. La tile diceva
`3 / 3 Corsa` e il coach ripeteva *"hai gia' completato 3 delle 3 sessioni di corsa previste"*. Le
corse erano due.

**Il difetto.** `ManualActivityService` - la casella "inserisci attivita' manualmente" - scriveva la
riga con `activities.save(...)` diretto, **l'unica sorgente che non passava dal funnel**. Tutte le
altre passano da `ActivityService.create`, che chiama `DuplicateWorkoutMerge` dal giorno in cui i
duplicati furono sistemati la prima volta; questa casella e' stata scritta dopo e gli e' girata
intorno. Quindi una corsa registrata dall'orologio e poi scritta anche a mano erano **due righe**, e
`WeekProgressRepository` conta `count(*)` e somma `distance_m`: due sedute e il doppio dei chilometri
in una settimana che ne conteneva una. Quei totali alimentano il rapporto acuto:cronico, l'anello di
prontezza, i vuoti della scheda "e adesso" e il blocco dei sette giorni che entra in **ogni** prompt
del coach. E' esattamente la conseguenza che il commento in cima a `DuplicateWorkoutMerge` descriveva
gia' - solo che la descriveva per una porta e ne era rimasta aperta un'altra.

**E non sarebbe bastato collegare il funnel.** La riga manuale e' marcata `Instant.now()`, cioe'
**quando e' stata digitata**. La corsa delle 18:30 scritta alle 21:29 nasce alle 21:29: tre ore di
distanza, e la finestra di venti minuti non poteva vederle come un unico allenamento per quanto
correttamente fosse applicata. Le due meta' del difetto si tenevano in piedi a vicenda.

**La correzione.** Una riga scritta a mano **non ha un orologio**, e viene confrontata sul *giorno
locale dell'atleta* invece che sul minuto — che e' l'unica cosa che sta davvero affermando: chi
scrive una corsa sta dicendo "oggi ho corso", non "sono partito alle 21:29". Il minuto resta la
regola per tutto il resto: due registrazioni di provider a tre ore di distanza sono due allenamenti,
e fonderle cancellerebbe allenamento fatto davvero, che e' l'errore piu' caro dei due.

**Tre guardie, perche' la regola del giorno e' larga.**
1. **Una riga assorbe una sola altra registrazione.** Con `merged_external_id` gia' valorizzato non
   e' piu' candidata. Senza questa, una singola corsa scritta a mano continuerebbe ad assorbire ogni
   allenamento di quello sport per il resto della giornata: chi corre due volte e ne scrive una
   chiuderebbe il giorno con una attivita' dove ne aveva fatte due — lo stesso bug al contrario e
   piu' difficile da notare.
2. **Le distanze devono concordare**, entro un quarto, quando entrambe le righe ne dichiarano una. Il
   modulo chiede km e ettometri, quindi "5 km" e' un ricordo arrotondato e 5,3 km deve ancora
   combaciare; quello che viene rifiutato e' l'altro caso, la corsa corta scritta a mano e quella
   lunga che arriva dall'orologio.
3. **Le calorie scritte a mano non sovrascrivono una misura.** `enrich` fa un'eccezione apposta per
   le calorie - misurato batte stimato - e una riga manuale porta la nostra stima MET: lasciarla
   passare farebbe girare quella regola al contrario.

La voce manuale ora ha anche un `external_id` suo (il proprio uuid), perche' una riga senza id non
puo' essere registrata come fusa, ed e' cosi' che lo stesso allenamento sarebbe tornato al sync
successivo.

**Fondere e non rifiutare.** L'atleta che scrive non sta sbagliando: non ha modo di sapere se il sync
e' gia' avvenuto, e una casella che risponde "questo l'hai gia' registrato" mentre sullo schermo non
c'e' ancora niente e' peggio del duplicato.

**Una nota sui test, che vale oltre questo caso.** Le regole di questa classe erano verificate contro
un mock del repository che restituisce un candidato **qualunque finestra gli si chieda**: nessuno di
quei test poteva vedere il limite che applica il database vero, ed era esattamente li' che stava il
difetto. Il controllo temporale e' stato spostato dentro il predicato — dove i test lo vedono — e
`theSearchSpansTheLocalDay` legge gli argomenti passati alla query. Verificato che morda: rimessa la
finestra di venti minuti, fallisce nominando la corsa della mattina che resta fuori.

**Quello che non e' stato fatto.** Il modulo continua a non chiedere **quando** ci si e' allenati, e
quindi una seduta di ieri scritta stamattina finisce su oggi.

> **Ritirata il 2026-09-03, la sera stessa.** La regola del giorno descritta qui sopra **non esiste
> piu'**: e' durata poche ore ed e' stata rifiutata dall'atleta con la frase che ha dato il titolo
> alla sezione successiva. Restano di questa voce il passaggio dal funnel, la guardia
> dell'assorbimento singolo e quella sulle calorie; il confronto e' tornato alla finestra dei venti
> minuti per tutte le sorgenti. Il doppio conteggio si corregge **contando**, non fondendo.

---

## 2026-09-03 (6) — Piu' allenamenti dello stesso tipo in un giorno contano come uno, ma non si fondono

Detto cosi', con lo storico aperto accanto alla dashboard: *"piu' allenamenti dello stesso tipo in un
giorno contano come uno ma non devono fondersi"*. E prima, guardando il numero: *"due corse diverse
nella stessa giornata... e perche' ora hai eliminato la corsa da 2km presente sullo storico? Male!"*.

**Il caso.** Martedi' 01/09 due corse: 2,2 km alle 10:28 e 5,0 km alle 19:20. Piu' una giovedi'. La
settimana leggeva **3 / 3 Corsa** — tre righe — dove l'atleta aveva corso in **due giorni**. Quindi la
tile dava la corsa per finita, la riga di cio' che manca smetteva di chiederla, e il coach consigliava
recupero su una settimana che non era quella.

**La correzione precedente era nella direzione sbagliata,** ed e' stata ritirata poche ore dopo. Aveva
allargato `DuplicateWorkoutMerge` per fondere una voce scritta a mano con la registrazione dello stesso
giorno, dato che la riga manuale nasce con l'ora in cui e' stata digitata. Risolveva il caso del
duplicato e ne rompeva uno migliore: **due corse in un giorno sono due corse**, stanno nello storico
separate, e nessuna euristica qui ha il diritto di deciderlo. La finestra e' tornata a venti minuti per
tutte le sorgenti.

**Dove va la correzione: nel conteggio.** Un obiettivo scritto sulla pagina obiettivi come "tre corse a
settimana" vuol dire **tre giorni con dentro una corsa** — non tre registrazioni, che e' un fatto su
quante volte e' stato avviato un orologio. Le due query settimanali ora contano i giorni. La distanza
resta una somma, perche' una distanza si somma davvero: due corse martedi' erano sette chilometri, e un
totale che ne perdesse uno sbaglierebbe nella direzione che nessuno ha chiesto.

**Due query gemelle, ed e' il punto piu' fragile della cosa.** `ActivityQueryRepository` e
`WeekProgressRepository` rispondono tutte e due a "quanto ha fatto questo atleta questa settimana",
scritte in momenti diversi per schede diverse, e contavano tutte e due `count(*)`. Una regola applicata
a una sola e' la versione che l'atleta trova: questo progetto ha gia' spedito questa forma di difetto.
`WeeklySessionsAreDaysTest` legge i due statement e li tiene in riga — e legge il **metodo**, non il
file, perche' entrambe le classi contengono altre query che contano righe a ragion veduta. Verificato
che morda: rimesso `count(*)` in una delle due, fallisce nominandola.

**Il giorno e' quello dell'atleta,** non quello di UTC: `AT TIME ZONE ?` prima di prendere la data. Una
corsa serale in Italia appartiene gia' al giorno prima in UTC, e contare date UTC avrebbe spezzato in
due giorni una serata sola.

**E i giorni si uniscono, non si sommano.** `WeekProgressRepository` raggruppa per la parola che usa il
provider e poi normalizza in Java, e `SportType.normalize` puo' far atterrare due parole diverse sullo
stesso sport — "Run" e "TrailRun" sono entrambe corsa. Sommare i loro conteggi di giorni avrebbe fatto
di un martedi' due martedi'. Quindi tornano i giorni e si mettono in un insieme: contarli in SQL
sarebbe stato piu' corto e avrebbe reintrodotto un livello piu' su lo stesso difetto.

**Sulla corsa da 2 km "eliminata": non e' stata eliminata.** E' nello storico, e si vede nella
schermata stessa in cui e' stata segnalata. Il merge agisce solo sulle attivita' in ingresso e non puo'
toccare righe gia' salvate. Quello che non la mostra e' la **striscia in home**, che disegna il piano
del giorno: le attivita' fatte fuori programma compaiono nell'agenda (`/training/planned`) e nello
storico, non li'. Non e' stato cambiato — ma va detto che la striscia si chiama "In programma oggi" e
mostra spunte, quindi essere letta come "quello che ho fatto" e' del tutto ragionevole. Se va cambiata,
e' una decisione sulla schermata e non un effetto collaterale di una correzione di conteggio.

---

## 2026-09-04 — Una domanda fatta in home arriva in chat insieme alla risposta

Riferito con due schermate: *"ho risposto alla domanda in homepage e la chat ha svarionato, inoltre
quando rispondi a una domanda in home deve riportare la domanda originale nella chat sennò si perde
la logica"*.

**Cosa succedeva.** La scheda in home chiudeva con *"come stanno i tuoi polpacci dopo l'allenamento
di ieri?"*. L'atleta ha scritto la risposta nella casella sotto — *"sono ancora un po' indolenziti ma
stanno migliorando"* — e il coach ha risposto che e' un Training Coach e non un motore di ricerca
generalista. Cioe' ha mandato via una persona che aveva risposto esattamente alla domanda che le
aveva fatto.

**Un'unica causa, due guasti.** La risposta viaggiava **da sola**: il modulo posta solo il testo, e
la domanda non esisteva da nessuna parte nel giro. Quindi il perimetro deterministico ha visto una
frase che non nomina uno sport, una cifra o una parte del corpo, non ha trovato nessun segnale dentro
i suoi argomenti, e ha rifiutato — comportandosi esattamente come e' scritto che debba fare. E anche
se fosse passata, al modello sarebbe arrivata una risposta senza domanda: la stessa perdita un passo
piu' avanti.

**Il perimetro chiede la cosa giusta al messaggio sbagliato.** "C'e' un segnale chiaro dentro i
nostri argomenti" e' la domanda corretta per un messaggio che qualcuno inizia. Per una **risposta** e'
sbagliata: l'argomento lo ha fornito la domanda, e la domanda e' nostra — l'ha scritta il coach,
dentro il perimetro, dai dati dell'atleta. Pretendere che la risposta lo ripeta significa chiedere a
una persona di parlare come una query. Quindi `allowsAnswer` salta il requisito dell'argomento e
**tiene tutto il resto**: i soggetti vietati restano rifiutati sulle parole dell'atleta comunque, cosi'
una domanda nostra non diventa mai una porta di servizio.

**E vale anche dentro la chat.** Il controllo non guarda solo la domanda della scheda: se l'ultima
cosa detta dal coach su quel thread finisce con un punto interrogativo, il messaggio successivo e' una
risposta. Il coach chiude quasi sempre con una domanda, quindi la stessa frase secca veniva rifiutata
anche li'. La lettura del thread avviene **solo quando il controllo normale ha gia' fallito**: il
percorso ordinario non paga niente.

**La domanda entra nel thread come turno del coach,** subito prima della risposta, e prima che venga
letta la cronologia — il che e' l'ordine che conta: scriverla dopo avrebbe sistemato lo schermo e
lasciato il modello con la risposta da sola. `CardQuestionTest` fissa proprio quell'ordine leggendo il
sorgente, perche' nessun unit test del servizio puo' vederlo.

**Viaggia il nome della scheda, non la domanda.** Il modulo manda `box`, e il server ricava la frase
dall'**advice salvato di quell'atleta**. Una frase presa da un campo del form e scritta nel thread
come turno del coach lascerebbe a un browser la possibilita' di mettere parole in bocca al coach: e
quelle parole finirebbero poi in un riassunto o in una nota come cose che il coach ha detto.

**La domanda si prende dalla fine, non dalla scheda intera.** `BoxAdvice.closingQuestion()` torna
indietro fino alla fine della frase precedente: la scheda dice diverse cose e solo l'ultima e' rivolta
all'atleta. E usa `CoachReplyRenderer.toPlainText`, che esisteva gia' e decodifica le entita'
nell'unico ordine corretto — la prima stesura ne aveva una copia peggiore, ed e' proprio la forma di
duplicato che questo progetto vieta.

**Quello che non e' stato fatto.** La casella esiste solo sotto la scheda del carico (`LOAD`), che e'
l'unica ad averla. Le altre schede chiudono con domande a cui non c'e' modo di rispondere sul posto:
non e' stato cambiato qui perche' e' una decisione sulla pagina — quante caselle di testo stanno su
una home — e quella pagina ne aveva gia' avute cinque, tolte per una ragione scritta nel frammento.

---

## 2026-09-06 — Chi paga e chi no, prima dei piani

Chiesto cosi': *"per ora separa solo utente con abbonamento / utente senza abbonamento, poi
decidiamo i piani"*.

**Cosa e' stato fatto.** Una colonna `users.plan` (`V73`), un enum `AthletePlan` con due valori, e
`AiBudgetGuard` che sceglie fra due terne di tetti invece di averne una sola. Niente altro.

**I numeri non ci sono, ed e' voluto.** Ogni proprieta' nuova ricade sul tetto unico che c'era prima
(`app.ai.free.daily-user-call-cap` → `app.ai.daily-user-call-cap` → 25), quindi **oggi i due piani
sono identici e per nessuno cambia niente**. Quello che si compra e' la giuntura: il giorno in cui i
piani si decidono sono quattro variabili d'ambiente e nessuna riga di codice. Mettere adesso dei
numeri inventati avrebbe voluto dire cambiarli due volte e, nel frattempo, limitare qualcuno sulla
base di un'ipotesi di prezzo.

**Nessuno scrive la colonna.** I pagamenti in questa applicazione sono un segnaposto e non devono
essere presentati come funzionanti, quindi `PAID` si scrive a mano — esattamente come si scrive a
mano `ACTIVE` finche' la beta e' chiusa. Il giorno in cui c'e' un incasso vero cambia **chi scrive**
la colonna, non chi la legge.

**La direzione chiusa, come sempre qui.** `FREE` e' il default della colonna, il valore a cui cade
un piano che il codice non riconosce, quello di un account che non si trova e quello di un `getPlan()`
che torna nullo. Il tetto piu' generoso non e' mai la risposta a una domanda a cui non abbiamo saputo
rispondere: al contrario, un valore scritto a mano e sbagliato sarebbe il modo di spendere senza
pagare.

**E finche' i due piani sono uguali non si legge niente.** `capsFor` esce subito se le due terne
coincidono. Serviva: `AiBudgetGuardTest.noConfigurationMeansNoLookup` fissa da prima che senza
configurazione la guardia non interroghi il database, e una lettura per ogni chiamata AI - per
rispondere a una domanda che ha una risposta sola - l'avrebbe tolta di soppiatto. Quando i piani si
separeranno la lettura comincia, e la paga chi la rende necessaria. Deliberatamente **non** in cache,
al contrario di `isUnlimited`: chi ha appena pagato deve poter spendere subito, e un abbonamento che
si attiva al prossimo riavvio e' il peggior primo minuto possibile.

**Quello che resta fuori, e va deciso dopo.** I numeri dei due piani; il fatto che una foto consumi
una chiamata come una domanda di testo pur costando molto di piu'; e i due difetti gia' annotati
altrove — l'estrazione note senza tetto (il ramo del check-up e' ciclabile) e `insight` /
`chat-compaction` che pescano dalle 25 dell'atleta pur non essendo state chieste da lui.

### E un test che sbagliava una volta all'anno

Scoperto dalla suite lo stesso giorno, e non c'entra con i piani. `AthleteClockTest.handlesDaylightSaving`
verificava che l'inizio della giornata dell'atleta avesse `ora == 0`. Il 6 settembre 2026 e' la prima
domenica di settembre, cioe' il giorno in cui il Cile passa all'ora legale: a Santiago **la mezzanotte
non esiste**, l'orologio salta da 00:00 a 01:00, e `atStartOfDay` restituisce giustamente l'01:00. Il
codice era corretto e falliva l'asserzione.

Ora il test dice cosa intende davvero — *il primo istante del giorno* — verificando che la data sia
quella di oggi e che un secondo prima sia gia' ieri. Vero in ogni fuso e in ogni giorno dell'anno,
compresi i due in cui l'orologio si sposta.

---

## 2026-09-06 (2) — Le foto escono dalle venticinque e hanno una corsia loro

Chiesto in una riga: *"togli le foto, metti limite a 5 al giorno, poi faremo distinzione tra paganti
e non"*.

**Il difetto.** Una fotografia e una domanda scritta costavano all'atleta **la stessa** interazione su
venticinque, e all'operatore non costavano niente di simile: l'immagine entra nel prompt come token,
quindi leggerne una vale parecchie volte il prezzo di rispondere a una frase. Le venticinque
limitavano quindi il **numero di richieste** e non il conto — chi mandava solo foto costava molte
volte chi scriveva soltanto, e dall'interno del tetto nessuno dei due sembrava fare niente di strano.

**La correzione.** Un terzo contatore, sullo schema di quello dell'advice: prefisso `photo:`, tetto
suo (`app.ai.daily-photo-cap`, cinque), escluso dal conteggio delle venticinque. Tre categorie ci
passano — `photo-read`, `diet-scan`, `gym-scan` — piu' una quarta che era il punto piu' facile da
sbagliare.

**La chat con una foto e' una chiamata con una foto.** Il bottone della fotocamera sta nella barra
della chat, e quel percorso non passa da `PhotoReadingService`: manda le immagini per conto suo con
la feature `chat`. Lasciarlo com'era avrebbe reso il tetto delle foto quello di una schermata sola,
mentre il grosso delle immagini passa di li'. Ora `ChatService` sceglie la corsia in base a se ci
sono immagini, e registra `photo:chat`.

**Il limitatore al minuto qui resta.** `adviceAllowance` lo salta apposta - cinque pannelli che si
riempiono al caricamento della pagina non sono qualcuno che martella un bottone - ma una foto e'
esattamente il contrario: e' una persona che preme, sulla chiamata piu' cara che questa applicazione
faccia.

**Un motivo di rifiuto nuovo, e sette switch da coprire.** `PHOTO_CAP_REACHED` ha fatto fallire la
compilazione in sette punti, che e' precisamente il servizio che rende uno `switch` esaustivo: nessuno
di quei percorsi e' stato dimenticato. I due che non possono riceverlo - non mandano foto - lo mappano
sul messaggio del tetto giornaliero con il motivo scritto accanto. Gli altri hanno un messaggio loro
che dice la cosa utile: *"hai esaurito le foto di oggi, puoi continuare a fare domande scrivendo"* -
perche' le domande sono davvero ancora li', ed e' il punto di avere due corsie.

**Il nome resta `photo:photo-read` e non e' una svista.** Rinominare le feature avrebbe reso ambiguo
il registro storico: le righe gia' scritte con il vecchio nome e quelle nuove sarebbero la stessa cosa
sotto due etichette. Una ridondanza su tre nomi costa meno di una query storica che non si puo' piu'
fare.

**Tre esclusioni e non una lista.** `countCappedFor` ha ora tre prefissi esclusi come parametri
distinti. JPQL non ha un "not like any of these" portabile, e la versione nativa sarebbe una query
che nessun test di questo progetto puo' vedere, dato che lo mockano tutti a livello di interfaccia.
Alla quarta corsia si cambia forma; non prima.

**Il tetto e' gia' per piano** (`app.ai.free.daily-photo-cap` / `app.ai.paid.daily-photo-cap`), e per
ora i due valgono cinque entrambi: la giuntura fatta la mattina stessa regge anche questa terza corsia
senza codice nuovo.

---

## 2026-09-06 (3) — Il registro dice anche quanto e' costata una chiamata

Chiesto per poter fare l'analisi leggendo il database, e per poter poi scegliere un tetto sui token
invece che sulle chiamate.

**Il difetto.** `ai_calls` sapeva rispondere a *"quante chiamate ha fatto questo atleta oggi"* e non a
*"quanto e' costato"*. Sono due domande diverse, e i tetti contano righe: una riga poteva essere una
domanda da poche centinaia di token o una foto da venticinquemila. Il conteggio delle righe e' la cosa
giusta da limitare - e' la difesa contro il ciclo e contro l'abuso - ma non e' un conto.

**I numeri c'erano gia' e si buttavano via.** Nove servizi leggevano `usage` dalla risposta e lo
passavano alle metriche Micrometer, che stanno in memoria e si azzerano a ogni riavvio. Uno solo, la
chat, lo salvava - sui messaggi, non nel registro. Non mancava il dato, mancava un posto dove metterlo.

**Tre colonne su `ai_calls` (`V74`)**: `input_tokens`, `output_tokens`, `model`. Nessuna tabella
nuova, nessun aggregato: gli aggregati restano query, come oggi.

**Tutte e tre annullabili, e il nullo vuol dire qualcosa.** La riga nasce **prima** che la chiamata
parta, di proposito - un provider che fallisce sta comunque consumando i tentativi dell'atleta, ed e'
il caso che il tetto deve prendere - quindi in quel momento i token non esistono. Restano nulli se la
chiamata non risponde, e *"non lo sappiamo"* e' diverso da *"zero"*.

**Da cui: la scrittura e' in due tempi.** `recordCall` ora restituisce l'id della riga, e un
`UPDATE` mirato ci mette sopra i token quando la risposta torna. Aggiornamento puntuale e non
rileggi-modifica-riscrivi: tre colonne su una riga per chiave primaria, su un percorso che gira dopo
ogni chiamata al modello.

**`reserve` restituisce una `Reservation`** invece di un `Refusal`, per la stessa ragione: i due
lavori notturni prenotano da li' e senza l'id non avrebbero avuto modo di tornare a dire quanto
avevano speso. Il `refused()` legge meglio del `!= null` che c'era prima, che era la terza cosa da
capire in una riga di `if`.

**Il modello sulla riga e non solo in configurazione.** Il giorno che si cambia modello lo storico
resta calcolabile; altrimenti fra tre mesi ci sono righe di due listini diversi e nessun modo di
sapere quali sono quali.

**Nessun prezzo nel codice.** Si salvano gli ingressi del conto - token e modello - e il conto si fa
quando serve. I listini cambiano e le colonne no.

**E' best effort, e deve esserlo.** Nessun tetto consulta queste colonne, quindi non riuscire a
registrare un costo non puo' mai essere il motivo per cui qualcuno non riceve la sua risposta. Una
risposta senza blocco `usage` lascia le colonne nulle.

**La cosa che questo cambiamento poteva rompere in silenzio** e' la copertura: un registro completo al
novanta per cento e' peggio di uno vuoto, perche' sembra una risposta e la categoria che manca e'
invisibile proprio quando la si somma alle altre. `LedgerRecordsSpendTest` elenca i dodici servizi
che pagano una chiamata e verifica che ognuno registri il costo, e che lo faccia **dopo** la
prenotazione e non al posto suo.

**La finestra resta 90 giorni.** Discusso e deciso di lasciarla: e' un trimestre di storico, e
allungarla o aggregare prima di cancellare sono decisioni da prendere quando ci sara' abbastanza
traffico da sentirne il peso, non adesso.

---

## 2026-09-08 — Sulla landing i titoli stanno fermi, e le schede arrivano da meno lontano

Due richieste guardando la pagina: *"limita lo scorrimento degli elementi da destra verso sinistra,
ora è troppo accentuato"* e *"titolo e titoletti lasciali fissi"*.

**La distanza e' alla terza taratura, e vale la pena scriverlo** perche' il prossimo che la trova non
la riapra da zero. Quarantadue pixel: si leggevano come un blocco che si assesta, non come uno che
arriva - *"devono partire da piu' a destra, quasi fuori campo"*. Quasi tutta la larghezza della
finestra (88vw, tetto 560): il blocco attraversava lo schermo intero, e su una pagina che ne ha una
decina il movimento diventava la cosa che si guarda al posto di cio' che c'e' scritto. Adesso 30vw
con tetto 200 - poco meno di un terzo di schermo su un telefono - che sta fra i due e piu' vicino al
piccolo.

**Il ritaglio su `<main>` resta** e non e' diventato inutile: duecento pixel oltre il bordo destro
allargano il documento esattamente come ne allargavano cinquecentosessanta, solo di meno. Senza il
taglio la pagina si trascina di lato per tutta la durata dell'entrata, che e' il difetto per cui quel
ritaglio era stato messo.

**I titoli di sezione non si muovono piu'.** `.lp-head` - eyebrow, titolo e sottotitolo - esce
dall'elenco di cio' che entra a scorrimento. Il motivo e' lo stesso per cui la striscia dei sei
ambiti ne era gia' fuori: sono la cosa che dice dove sei nella pagina, e un'intestazione che arriva
da destra insieme a cio' che introduce fa partire due movimenti nello stesso istante. Fermo, il
titolo fa da sponda e sono le schede a entrare sotto di lui.

Restano in movimento le schede, i passi, le righe, i fatti, i piani e le due colonne - piu' spunte,
fatti e note in coda, che stanno in un secondo blocco e usano la stessa animazione, quindi hanno
preso la distanza nuova senza che si dovesse toccarli.

---

## 2026-09-09 — Il coach legge gli esercizi, e apre con un consiglio quando ne ha uno

Due cose, riferite insieme con una schermata: *"continua a definire le schede per arti inferiori ma
in realtà sono schede full body — il coach deve leggere e valutare gli esercizi presenti in
scheda"*, e una sezione, all'occorrenza, in apertura, chiamata *"consiglio del coach"*.

### Il difetto: della palestra arrivava solo il nome

`appendSession` passava sport, titolo, quando, durata, distanza, frequenza cardiaca e passo. Per una
corsa e' tutto; per una seduta di palestra e' `Sport: STRENGTH` e il **nome della scheda**, e basta.
Quindi il coach ha scritto *"il tuo allenamento di forza per il corpo inferiore"* su una scheda
full body — e non aveva modo di sapere altro: gli era stato dato un nome e chiesto di commentare un
allenamento, e un modello in quella posizione descrive l'allenamento che il nome suggerisce. Non e'
il modello che ha inventato, e' il prompt che non conteneva la risposta.

Adesso ogni seduta fatta in app porta con se' gli esercizi: **nome, serie fatte su serie previste, e
il carico piu' alto effettivamente usato**. Quei tre perche' sono quelli su cui gira un giudizio -
quali muscoli sono stati lavorati decide cosa puo' essere il giorno dopo, le serie dicono se la
seduta e' stata finita, e il carico e' la cosa su cui l'atleta sta chiedendo se salire. Ogni
ripetizione di ogni serie sarebbe quattro volte il testo per un dettaglio su cui nessun consiglio
cambia.

**L'aggancio e' l'istante di inizio**, che e' esatto e non approssimato: la riga in `activities` di
una seduta fatta in app nasce con lo `startedAt` della seduta stessa. Una corsa importata non ha
nessuna seduta dietro e non riceve niente, che e' giusto: non ci sono esercizi da leggere. Le sedute
si leggono per intero **una volta per scheda e solo quelle di palestra** - leggerne una costa una
query, e la lista da scorrere contiene anche le corse.

### Il consiglio, in apertura e solo quando e' guadagnato

Quando c'e' un aggiustamento concreto da raccomandare, va **per primo**, su una riga sua, che apre
con *"Consiglio del coach:"*. Prende il posto della frase di verdetto, e il motivo e' la forma della
scheda: quella riga e' l'unica che l'atleta legge prima di espandere, e un'istruzione su cui puo'
agire vale piu' di un riassunto di cio' che ha gia' fatto.

Uno solo e mai un elenco: alzare o abbassare il carico su un esercizio nominato, allungare o
accorciare la prossima corsa, andare piu' forte o piu' piano, riposare. **Con un nome e un numero
dentro** - *"la corsa di domani falla 2 km piu' corta"* - perche' un consiglio senza nome e senza
numero non e' un consiglio.

E **si omette del tutto quando non c'e' niente da aggiustare.** Un coach che trova qualcosa da
cambiare tutti i santi giorni e' un coach a cui non si crede piu' dal terzo giorno.

### Leggere ieri dentro oggi

La parte che rende il consiglio sensato invece che generico, e chiesta per esteso: *"deve capire se
ieri ho fatto gambe pesanti in palestra che oggi nella corsa sarò per forza di cose limitato"*.
Adesso puo': gli esercizi della seduta ci sono. Il prompt gli dice che cosa e' stato allenato decide
cosa puo' essere il giorno dopo, e che il consiglio giusto e' **accettarlo** - ritmo facile, piu'
corta, spostata - invece di spingerci dentro e poi chiamare brutta la corsa che ne esce. Vale anche
al contrario: una seduta di parte alta lascia le gambe fresche, e la corsa del giorno dopo puo'
essere quella dura della settimana.

### E la generazione sale a g3

Nessuno di questi tre cambiamenti muove un fatto: le frasi gia' in archivio sarebbero rimaste
perfettamente combacianti con i dati da cui erano nate, e il coach nuovo non avrebbe mai parlato -
che e' esattamente il caso per cui `ADVICE_GENERATION` esiste. Alzarla riscrive ogni scheda alla
prima apertura, al prezzo di una chiamata per scheda per atleta.

---

## 2026-09-09 (2) — La correzione di stamattina non correggeva niente

Riportato con due schermate, dopo il deploy: *"parla sempre di corpo inferiore"*. La correzione era in
produzione da un quarto d'ora e la scheda era stata riscritta con il prompt nuovo — si vedeva, perche'
la riga del consiglio c'era. Gli esercizi no.

**Due errori, e il secondo e' quello che fa male.**

**Meta' bersaglio.** Gli esercizi erano stati messi in `appendSession`, che vive nella scheda
dell'ultima seduta. Ma la frase sotto l'anello viene dalla **scheda del carico**, che quelle righe non
le vede mai: le due schede sbagliavano la stessa cosa e ne era stata corretta una. Adesso il blocco
sta nel contesto condiviso, accanto alle note sugli esercizi, e lo leggono tutte.

**L'abbinamento non combaciava mai, in silenzio.** Attivita' e seduta venivano accoppiate
confrontando l'istante in cui erano cominciate. E' lo stesso istante, ma arriva da due strade
diverse — un `Timestamp` JDBC e un `Instant` mappato da JPA — e due rappresentazioni dello stesso
momento non sono `equals` se differiscono di nanosecondi. Nessuna eccezione, nessun log: la mappa
semplicemente non trovava niente, sempre. **E l'id della seduta era gia' sul sommario**
(`ActivitySummary.inAppSessionId`), cioe' la chiave esatta esisteva e non e' stata usata.

E' la forma di difetto peggiore che ci sia: una correzione che passa i test, va in produzione e non
corregge niente, perche' il pezzo che non funziona e' un confronto che fallisce senza dirlo. I test
non potevano vederlo — mockano il repository e la mappa la costruivano loro.

### E due cose sulla forma, chieste insieme

**Sotto l'anello si torna a commentare.** *"Il consiglio del coach in alto non mi piace cosi', sotto
il cerchio deve sempre commentare la settimana, cosa e' previsto oggi e cosi' via."* La riga di
consiglio in apertura, introdotta stamattina, e' tolta: quella scheda e' la lettura d'insieme e non
un ordine. La modifica, quando ce n'e' una, avra' un riquadro suo.

**E si guarda anche avanti.** *"Se sabato ho una gara dovrebbe capire che oggi che e' mercoledi' ha
senso che io stia un po' piu' leggero sulle gambe, anche con la camminata."* La tabella della
settimana gia' contiene i giorni a venire; mancava di dire che servono a qualcosa. Adesso la regola
ha due direzioni: all'indietro cosa e' stato allenato decide cosa puo' essere oggi, in avanti un
giorno che conta toglie carico a tutti quelli prima — camminata compresa, che e' comunque tempo sulle
gambe.

**Generazione a g4**, poche ore dopo g3, perche' g3 non aveva funzionato.

**Quello che manca ancora**, ed e' la parte piu' grossa della richiesta: il riquadro **"Modifica
consigliata"**, separato, che compare solo quando una modifica ha senso, con il contenuto e le
motivazioni, e due bottoni — *"fallo modificare a Hybrx"* e *"modifica manualmente"*. Non e' in questo
commit.

---

## 2026-09-09 (3) — Due correzioni spedite rotte, e il test che mancava

Terza segnalazione della stessa frase, con le schermate: *"parla sempre di corpo inferiore"*, e la
terza volta con un *"sempre uguale… 🤦🏻‍♂️"* meritato. Le prime due correzioni erano in produzione,
avevano riscritto le schede, e non avevano corretto niente.

**Perche' sono passate, che e' la parte che conta.** I controlli che le accompagnavano erano
**letture del sorgente**: verificavano che una certa riga fosse scritta nel file. La riga c'era,
tutte e due le volte, ed era sbagliata tutte e due le volte. Un test che legge il codice non puo'
dire se il codice funziona — e in questa classe quel tipo di test e' la norma, perche' quasi tutto
qui dentro e' testo che finisce in un prompt e non c'e' altro modo di guardarlo. Il costo di quella
comodita' e' arrivato tutto insieme.

I due difetti, per la cronaca:
1. Gli esercizi erano finiti in `appendSession`, che vive nella scheda dell'ultima seduta. La frase
   sotto l'anello viene dalla scheda del carico, che quelle righe non le vede mai.
2. Attivita' e seduta venivano accoppiate confrontando l'istante di inizio, poi `inAppSessionId`. Il
   confronto per istante non combaciava mai — stesso momento, due strade diverse, `Timestamp` JDBC e
   `Instant` JPA, e nanosecondi diversi — e nemmeno la seconda versione ha portato niente al prompt.

**La correzione, e stavolta la strada e' quella provata.** Le sedute di palestra si chiedono al
servizio delle sedute di palestra: `workouts.recent(userId)` e poi `find` per ognuna, che e' esatta-
mente quello che `appendExerciseNotes` fa da sempre e che funziona. Nessuna tabella intermedia,
nessun aggancio che possa fallire senza dirlo.

**E `CoachSeesTheExercisesTest` esegue il codice invece di leggerlo.** Costruisce una seduta full
body — squat, panca, trazioni — chiama il metodo e guarda cosa esce. Stretto apposta sul pezzo che
si e' rotto: il contesto completo tocca una dozzina di collaboratori e mockarli tutti avrebbe
prodotto un test che rompe a ogni modifica e che nessuno tiene. Verificato che morda: svuotata la
lista delle sedute, fallisce nominando i tre esercizi che non trova.

Resta una lettura del sorgente, e dichiarata: che la chiamata stia **prima** dello `switch` per
scheda, cioe' nel contesto condiviso. Li' l'oggetto della verifica e' *dove* sta la chiamata, non
cosa produce — e quello lo esegue il test sopra.

**Generazione a g5**, terza volta in un giorno.

---

## 2026-09-10 — La sezione schede palestra, alleggerita in tre punti

*"Rifacciamo la sezione crea schede palestra, fa schifo ora e' troppo complessa."* Tre cose precise,
con tre schermate. Sono partite tutte e tre dallo stesso posto: l'editor di una scheda tratta una
scheda appena creata esattamente come una scheda piena.

**Il "+" era la cosa piu' piccola della pagina.** *"Rendi piu' evidente il comando per creare una
nuova scheda e ingrandiscilo."* Era una pastiglia da 13px di fianco al titolo, alta quanto una riga
di testo — nata da una richiesta opposta, comprimere il campo "Nome della scheda" piu' un bottone
Crea a tutta larghezza che occupavano piu' spazio del resto della pagina. La compressione e' andata
oltre: l'unica cosa che si viene a fare qui la prima volta era diventata l'elemento meno visibile
della schermata. Ora e' pieno, del colore d'accento, largo quanto la carta e sotto il testo invece
che accanto — l'ultima cosa che si legge prima della lista. In colonna a ogni larghezza: affiancato
al titolo su uno schermo grande tornerebbe stretto, che e' il difetto segnalato.

**Tre comandi per una scheda che non c'e'.** *"Non ha senso avere comandi per eseguire eliminare e
modificare una scheda che NON ESISTE ANCORA."* Il "+" crea la riga nel database e porta dritto
nell'editor, quindi la prima cosa che si vedeva di una scheda nuova erano "Esegui" spento, "Elimina"
rosso e "Modifica scheda" su zero esercizi. Tre bottoni che non fanno niente, in cima alla pagina
dove si sta scrivendo la scheda.

Spariscono finche' non c'e' almeno un esercizio. Al loro posto una riga che dice cosa fare e un
**"Annulla"**. L'annulla resta, e la ragione va scritta perche' e' l'unica parte che si discosta da
quello che e' stato chiesto: la riga nel database esiste gia' dal momento del "+", e dalla libreria
una scheda non si elimina. Senza una via d'uscita, una scheda aperta per sbaglio resterebbe li' per
sempre. Non e' "Elimina scheda", non e' rosso e non chiede conferma: non c'e' ancora niente da
perdere.

> **[Corretta il 2026-09-10, in giornata]** Il contatore e' rimasto, ma quello che produceva no:
> apriva serie con il recupero gia' messo dal manuale, e sullo schermo comparivano tre righe che
> dicevano soltanto "90s". Vedi la sezione successiva. Il resto di questo paragrafo descrive la
> prima versione.

**Tre serie erano tre pressioni.** *"Quando inserisco un nuovo esercizio deve esserci un comando
rapido per impostare immediatamente il numero di serie senza dover ogni volta cliccare aggiungi
serie."* Ogni pressione era un POST, uno scambio dell'intero costruttore e una riga vuota identica
alle altre due. Ora il modulo che aggiunge l'esercizio porta anche il numero di serie, con
l'etichetta accanto al campo e non dentro — un 3 gia' scritto in una casella vuota non si legge come
"serie". Parte da 3, accetta 0 (che e' il comportamento di prima, ed e' giusto per chi vuole solo
segnare il nome), e si taglia al massimo della scheda invece di rifiutare: da un campo numerico un
browser lascia scrivere 900, e la risposta onesta a 900 serie sono le dodici che una scheda ammette,
non una pagina d'errore. Le serie nascono vuote — nome ed esercizi sono la struttura, i carichi si
scrivono dopo, spesso in palestra — e il recupero glielo mette `RestPeriod`, lo stesso che avrebbero
avuto aggiunte una a una.

**Deliberatamente non fatto** *(rivisto poche ore dopo: la riga di campi e' diventata la serie, e il
bottone e' diventato un "+")*. La riga "aggiungi serie" dentro a un esercizio non ha preso il
contatore: sarebbe stato il quarto controllo su quella riga, e la richiesta parla dell'inserimento
di un esercizio nuovo. La scansione da foto e "scrivila tu, Hybrx" non sono state toccate — su una
scheda vuota sono esattamente le due cose che servono, e restano dove sono.

**I test eseguono il codice.** `QuickSetsOnNewExerciseTest` chiama `addExercise` e conta le serie che
escono, compreso il taglio a dodici e lo zero. `UnbornPlanTest` **rende davvero il frammento** con un
piano vuoto e uno con un esercizio, e guarda cosa esce: la condizione e l'inclusione sullo stesso tag
sono l'errore ricorrente di questo progetto, e un test che leggesse il sorgente troverebbe la riga
giusta mentre la pagina disegna il blocco comunque. Verificato che morda: sostituita la condizione
con `${false}`, fallisce.

---

## 2026-09-10 (2) — La riga di campi *e'* la serie, e le schede si eliminano dalla libreria

Seconda passata sulle schede palestra, la sera dello stesso giorno. Il contatore delle serie era
stato spedito qualche ora prima e la prima prova su un telefono vero l'ha bocciato in una riga:
*"ti sembra una cosa sensata?"*.

**Cosa usciva.** Chiedendo tre serie comparivano tre righe che dicevano `1 90s`, `2 90s`, `3 90s` e
nient'altro. Il novanta veniva da `RestPeriod`, che riempie il recupero mancante leggendo le
ripetizioni: senza ripetizioni tira fuori il valore da ipertrofia, che e' la scelta giusta al
salvataggio ed e' un'invenzione su una riga in cui nessuno ha ancora scritto niente. Peggio: quelle
righe erano in **modalita' lettura**, e i loro campi esistevano solo dietro all'interruttore
"Modifica scheda" in cima alla pagina. Il contatore apriva tre righe che non si potevano compilare.

**La correzione, nelle parole in cui e' arrivata.** *"Dopo aver scelto il numero di serie [deve]
aprire un numero di righe corrispondenti. Le righe saranno vergini, ossia coi campi per ripetizioni
carico e riposo vuoti e subito sotto un ulteriore segnalino piu' per aggiungere eventuali nuove
serie."* Tre conseguenze:

1. **Una serie vergine si disegna come i suoi campi.** `PlanSetView.isVirgin()` — niente ripetizioni,
   niente carico, niente recupero — e il costruttore le apre gia' compilabili invece che come una
   riga da leggere. Una serie scritta resta una riga da leggere e si corregge da "Modifica scheda",
   che e' il motivo per cui la modalita' lettura esiste: rivedere una scheda finita senza guardarla
   attraverso venti caselle di testo.
2. **Le serie nascono davvero vuote**, recupero compreso. Il valore del manuale arriva al
   salvataggio, dove `saveAll` lo mette a chi non ce l'ha leggendo le ripetizioni che nel frattempo
   sono state scritte — che e' il momento giusto: un recupero dedotto da ripetizioni che non esistono
   ancora e' una deduzione su niente.
3. **"AGGIUNGI SERIE" e' diventato un "+" tondo**, e non manda piu' campi. Non ne ha: la riga di
   campi non sta piu' in fondo in attesa di essere spedita, la riga di campi *e'* la serie. Il
   bottone pieno era largo quanto "Salva scheda" — il comando piu' gridato della pagina per l'azione
   piu' ripetitiva che ci sia. Con lui sono spariti i tre parametri di `addSet`, sia nel controller
   che nel servizio: non li manda piu' nessuno.

**E un elimina nella libreria.** *"Comando rapido in piccolo rosso per eliminare ogni scheda, con
richiesta di conferma."* Prima si eliminava solo da dentro l'editor, il che voleva dire aprire una
scheda per buttarla. Rosso perche' non si torna indietro, piccolo perche' sta accanto a "esegui",
che e' quello per cui si apre questa pagina novantanove volte su cento; sul telefono resta della sua
misura invece di diventare la terza barra a tutta larghezza della riga. La conferma e' `data-confirm`
sul modulo, cioe' la stessa domanda con le stesse parole dell'elimina dentro l'editor.

**Il che ha tolto l'"Annulla" dalla scheda vuota**, messo stamattina. Esisteva solo perche' una
scheda creata per sbaglio non aveva altra via d'uscita: dalla libreria non si eliminava. Ora si
elimina, quindi la scheda vuota torna ad essere quello che era stato chiesto — nessun comando, solo
la riga che dice cosa fare. Un comando in meno, ed e' nel posto giusto: e' guardandole tutte insieme
che ci si accorge che una scheda e' di troppo.

**I test.** `QuickSetsOnNewExerciseTest` adesso verifica che le righe siano vergini *fino al
recupero* — e' esattamente la differenza che ha prodotto il difetto, quindi e' quella da tenere
ferma. `UnbornPlanTest` rende il frammento con una serie vuota e con una scritta e guarda quale
delle due arriva gia' aperta. Verificato che morda: tolto il `th:classappend`, fallisce.

---

## 2026-09-11 — «Corpo inferiore», quarta volta: era il programmato

Tre correzioni su questa frase riguardavano le sedute **svolte**, e sono in piedi. La quarta
segnalazione parlava di un allenamento che non era ancora stato fatto: *"Non hai ancora completato
l'allenamento di forza per la parte inferiore del corpo previsto per oggi"*, su «A-Forza», che è una
scheda full body.

**Un'altra riga del prompt.** `appendWhatWasTrained` legge `workouts.recent`, cioè le sedute chiuse.
Una seduta **programmata** non è ancora una seduta: esce da `appendPlannedLine`, che scriveva
sport, giorno, eventuale distanza e `following the gym schedule "A-Forza"`. Sport e nome, punto. Al
modello è stato chiesto di commentare la giornata con quei due dati in mano, e l'anatomia se l'è
inventata perché non c'era nient'altro da cui ricavarla. Come le prime tre volte: non è il modello
che sbaglia, è la risposta che manca dal prompt.

**Adesso la riga porta anche cosa c'è dentro.** `scheduleContents` apre le schede citate dal
programmato — una lettura per scheda e non per riga, perché la stessa scheda torna più volte in una
settimana, con un tetto di quattro — e la riga diventa `following the gym schedule "A-Forza", and
its exercises are: Squat, Panca piana, Trazioni`.

**E quando la scheda non si sa, lo dice.** Una scheda vuota o non trovata non finisce nella mappa e
la riga scrive *"whose exercises are NOT on file here — so you do not know what is in it and must
not say which part of the body it works"*. Il silenzio avrebbe lasciato il modello con il solo nome,
che è esattamente il punto da cui parte l'invenzione: un vuoto nel prompt non si legge come «non
sai», si legge come «non è rilevante».

**La regola è una costante sola.** `JUDGE_BY_EXERCISES` era una frase dentro `appendWhatWasTrained`;
ora è dichiarata una volta e usata da tutt'e due i blocchi. Due copie sarebbero due copie da tenere
in riga, e la quinta correzione ne aggiornerebbe una sola — che è precisamente la forma di difetto
che questo progetto ha già spedito.

**Generazione a g6.** Un prompt nuovo non muove un fatto, quindi senza alzarla ogni scheda in
archivio combacerebbe ancora e il coach nuovo non parlerebbe.

**Il test esegue il codice**, come il terzo: `CoachReadsThePlannedScheduleTest` costruisce la seduta
di oggi che punta a una scheda full body, chiama `scheduleContents` e `appendPlannedLine`, e guarda
cosa esce. Copre anche la scheda sconosciuta e il fatto che tre giorni sulla stessa scheda facciano
una lettura sola. Verificato che morda: annullata la mappa, fallisce.

**Resta aperto**, segnalato nella stessa sessione: la barra di risposta in home resta ferma sullo
schermo 10-15 secondi perché `/chat/ask` chiama il modello prima di reindirizzare. Deve aprire
subito la chat con il messaggio già a schermo e l'animazione «sta scrivendo». È un taglio in due di
`ChatService.ask` — salvare la domanda adesso, rispondere dopo — e la guardia del budget va spostata
sul secondo tempo, altrimenti una domanda salvata e non rispondibile consumerebbe un'interazione.

---

## 2026-09-11 (2) — L'attesa si sposta dalla home alla chat

*"La barra non deve rimanere in alto, e quando mando un messaggio di risposta deve aprire subito la
chat col mio mess e animazione 'sta scrivendo', invece ora rimane fisso per 10/15 secondi."* Con la
schermata: la barra di risposta ferma a metà pagina, con dentro le parole già scritte, e la home
immobile.

**La causa.** `POST /chat/ask` chiamava il modello e reindirizzava **dopo**. Fra la pressione e il
cambio di pagina passava tutto il tempo della risposta — dieci, quindici secondi — durante i quali
l'atleta restava sulla home a guardare la propria barra congelata, senza niente che dicesse che
stava succedendo qualcosa. Non c'era niente di sbagliato nell'attesa: un coach ci mette un momento.
Era sbagliato **dove veniva spesa**.

**Adesso quel POST non chiede niente.** Mette la domanda in un attributo flash e reindirizza subito
al thread. La pagina della chat la disegna già come bolla dell'atleta, con «Hybrx sta scrivendo…»
sotto, e un modulo con `hx-trigger="load"` che parte da solo verso `/chat/messages` — l'endpoint che
la chat usa da sempre, con la sua chiamata al modello e la sua guardia di budget esattamente dove
erano. Nessuna riga di `ChatService` è stata toccata.

**Flash e non parametro nell'indirizzo.** Un flash vive un redirect solo. Con `?ask=...` in barra
sarebbe bastato un F5 per rimandare la domanda e spendere una seconda interazione — e l'aggiornamento
è esattamente quello che fa chi non vede risposta.

**Dentro `#thread` e non accanto.** La risposta di HTMX sostituisce `#thread` per intero e il
frammento che torna non ha nessun `pendingAsk`, quindi la bolla in attesa e l'animazione spariscono
da sole quando la risposta arriva. Messe fuori sarebbero rimaste a schermo sotto la risposta: una
domanda in attesa già evasa.

**Il bottone dentro a `<noscript>`.** Con JavaScript acceso non esiste, quindi non c'è modo di
premerlo mentre `hx-trigger="load"` ha già mandato la domanda — sarebbe la stessa domanda due volte
e due interazioni. Senza JavaScript non c'è nemmeno HTMX, e allora è una domanda già scritta che si
manda con un tocco. Nessun gestore in linea: la CSP non ne ammette.

**`/chat/messages` prende anche `box`.** La domanda della scheda deve entrare nel thread come turno
del coach prima della risposta, e quella logica stava in `/chat/ask`. Viaggia solo il **nome** della
scheda: la frase il server la legge dall'advice salvato di quell'atleta, mai dalla richiesta — una
frase presa da un modulo e scritta come turno del coach lascerebbe a un browser la possibilità di
mettergli parole in bocca.

**Tre test rossi, ed erano letture del sorgente.** `ChatEntryPointsTest` e `DashboardBoxesTest`
asserivano righe letterali del controller che questo cambio ha riscritto. Non erano falsi allarmi:
proteggevano proprietà vere — la domanda parte e non resta pre-compilata, un fallimento del provider
raggiunge l'atleta. Le proprietà valgono ancora, in posti diversi, quindi le asserzioni sono state
**ri-puntate** e non cancellate: il fallimento adesso viene reso dentro al thread da `/chat/messages`
invece di sopravvivere a un redirect. La copertura vera è nei due test nuovi, che eseguono il codice:
`HomeAnswerOpensTheChatTest` verifica che da `/chat/ask` **non parta nessuna chiamata**,
`PendingAskShowsUpTest` rende il frammento e guarda che il messaggio sia a schermo e che la chiamata
parta da sola. Verificati mordenti tutti e due.

---

## 2026-09-11 (3) — Il nome vecchio, e quello che il suo controllo ha fatto emergere

**Sedici stringhe dicevano ancora il nome precedente.** Non in chiaro: nei file `.properties` era
scritto come sequenza di escape, `Koræi`, quindi nessuna ricerca del nome in chiaro lo trovava.
Si vedeva solo a schermo — *«Koræi is writing…»* sotto una barra che dice Hybrx — ed è saltato fuori
per caso, mentre si controllava una chiave del dizionario per tutt'altro motivo. Undici occorrenze
nel bundle inglese e **cinque in quello italiano**: non era un residuo della sola traduzione.

`ProductNameTest` cerca adesso tutte e tre le scritture possibili — le due in chiaro e quella di
escape, che è la forma in cui il nome si era nascosto — su dizionari, pagine, script e fogli di
stile. La seconda metà del test verifica che il nome nuovo ci sia davvero, altrimenti passerebbe
anche su due dizionari vuoti. Verificato che morda.

**Le due migrazioni restano come sono.** `V44` e `V51` nominano il prodotto come si chiamava quando
sono state scritte. Una migrazione applicata è immutabile, commenti compresi: cambiarne uno cambia il
checksum e l'applicazione non parte più. E non le legge nessun atleta.

### Il codice morto trovato con l'occasione

**Diciassette import mai usati**, sparsi su dieci classi — per lo più `IOException`, `ArrayList` e
`UploadedImage` rimasti dietro a rifattorizzazioni delle foto.

**Il selettore dello sfondo, per metà.** `d89b28d` aveva tolto dal documento i tre bottoni «quanto
sfondo» — *«togli selettore sfondi impostandolo in automatico su spento per ora»* — e quel commit
dichiara cosa teneva: colonna, enum, CHECK e le due regole che dipingono l'artwork. Non erano
nell'elenco, e sono rimaste indietro, lo stile dei bottoni cancellati (`.appearance-arena`,
`.appearance-caption`, `.arena-step` con hover e stato) e, in `app.js`, `markCurrentStep` con il ramo
che la chiamava e la voce `background` della mappa degli attributi. Nessuno dei due poteva più
scattare: interrogavano elementi che non esistono. Tolti, con una nota al loro posto che dice dove
sono finiti e cosa serve per rimetterli — markup più una riga nella mappa. **L'impostazione resta
viva** dove il commit aveva detto: colonna, enum, endpoint e l'attributo `data-background` su
`<html>`.

**Commenti decaduti sul marchio.** Il foglio di stile e `BrandLookTest` spiegavano il gradiente
parlando di *«"Kor" nell'inchiostro e "æi" in gradiente»*: lettere che non sono più nel logo da
quando il marchio è «Hybrx». Riscritti descrivendo la testa e la coda della parola, che è la regola
vera e non dipende da come si chiama il prodotto.

### Due ricerche che non hanno trovato niente, e vale la pena dirlo

**Nessun metodo privato mai chiamato** e **nessuna chiave di traduzione morta.** La prima ricerca
grezza dava tredici metodi e centosettanta chiavi: erano tutti falsi positivi. I metodi sono passati
come riferimenti (`::nome`), e le chiavi sono composte a pezzi — `'sex.' + sesso`, `'day-' + stato`,
`'fill-' + percentuale`. Sulle chiavi c'è già `UnusedMessageKeyTest`, che lo sa e conta prefissi e
suffissi; la ricerca ingenua rifaceva peggio un lavoro già fatto. Stessa storia per le classi CSS:
settantaquattro «mai nominate», settantadue composte in Thymeleaf.

---

## 2026-09-11 (4) — Il marchio nuovo: l'icona dell'app e l'artwork in vetrina

Consegnati due pezzi d'arte: il lockup — anello più «Hybrx» più la riga `TRAIN / NUTRITION /
LIFESTYLE / AI` — e un riquadro con una **H**, che è un marchio che prima non esisteva.

**Ricavati dall'arte, non ridisegnati a occhio.** L'artwork è bagliore su nero. Per le icone si
ritaglia e si ridimensiona e basta: hanno già il loro fondo scuro. Per il lockup serve invece il
fondo trasparente, e lì l'alfa si ricava dalla luminosità — è la trasformazione giusta per questo
tipo di marchio, perché rende il fondo trasparente senza mangiare il bagliore, che semplicemente
sfuma. Il colore va riportato a piena intensità dove l'alfa è bassa: senza, i bordi sbiadiscono verso
il nero e su un fondo chiaro si vede un alone grigio. La prima versione delle icone usava la stessa
normalizzazione, e accendeva l'alone ben oltre il disegno — rifatte dal ritaglio grezzo.

**Le icone della schermata Home.** `icon-192`, `icon-512`, `apple-touch-icon` e la **maskable**, che
è l'unica composta diversamente: il riquadro al 68% su fondo pieno, perché la maschera circolare di
Android taglia gli angoli e un'icona a tutto campo ci perderebbe il bordo luminoso. Il manifest non
è stato toccato: i nomi dei file sono gli stessi e `AppInstallTest` continua a verificare che ognuno
esista, sia un PNG e sia della misura che il manifest dichiara.

**La favicon si riduce alla H, non più all'anello.** `favicon.ico` è rigenerata dall'arte;
`favicon.svg` è **ridisegnata** — tre forme, due montanti e la banda che li attraversa — perché
tracciare bevel e ombreggiature dentro un quadrato da 16 px è dettaglio che a quella misura sparisce
comunque. I due colori restano scritti a mano (`#ff2d95`, `#6ea8ff`): una favicon si scarica da sola,
senza pagina e senza foglio di stile attorno, e un `var(--accent)` lì risolverebbe a nero su un
riquadro nero. `BrandLookTest` lo verifica ancora.

**In vetrina l'hero porta l'artwork; dentro l'applicazione il marchio resta quello di prima.** Non è
una dimenticanza ed è la parte da discutere. L'hero della vetrina è la prima schermata di chi non ha
ancora un account: non c'è nessun atleta e quindi nessun accento da seguire. Dentro l'applicazione il
marchio prende il colore scelto dall'atleta — decisione presa apposta, *«il logo deve prendere il
colore»*, e `BrandLookTest` la tiene insieme alla regola del logo unico su barra e cinque pagine
senza barra. Sostituirla con un PNG fisso disfarebbe tutte e due le cose in una riga sola, quindi
non è stato fatto di iniziativa.

**La riga del lockup è testo, non immagine.** Nell'artwork è bianca: dentro un PNG sarebbe invisibile
in tema chiaro — la vetrina ha il suo interruttore — e non si potrebbe tradurre, e questa pagina
esiste in due lingue. `landing.tagline` nei due dizionari.

**Un errore commesso per strada, che vale scrivere.** Togliendo l'animazione del tratteggio
dall'anello dell'hero — che ora è dentro all'immagine e non ha più nessun `<circle>` da percorrere —
la sostituzione ha inghiottito anche il selettore del logo in barra, che quel tratteggio ce l'ha
ancora, e `@keyframes lp-marchio` è stata cancellata mentre serviva. Ripristinati tutti e due.
`LandingPageTest` teneva la regola vera — il marchio entra una volta e non all'infinito — e l'ha
fermato: l'asserzione è stata **ri-puntata** sulla nuova animazione e allargata per coprire anche
l'anello in barra, che prima era protetto solo di rimbalzo.

---

## 2026-09-11 (5) — Il marchio in vettoriale, e il colore che segue l'atleta

*"Genera i loghi in vettoriale con sfondo trasparente da poter inserire in home e declinare sul
colore scelto dall'utente."* È la risposta al punto lasciato aperto poche ore prima: un PNG non può
cambiare colore, un SVG in pagina sì.

**L'anello ha due tacche, e per tre versioni è stato un cerchio.** Nell'artwork consegnato l'anello è
interrotto due volte — un cerchio pieno è semplicemente un altro disegno. Misurato sull'immagine
invece che stimato: raggio esterno 148 px su un tratto di 28, quindi raggio medio 134,5 e spessore
27, e i vuoti a **141-149°** e **331-340°**, contati un grado alla volta lungo la circonferenza.
Portato nel viewBox del frammento dal fattore 30/148.

`pathLength="100"` su tutti e due gli archi. Sono lunghi 182 e 161 gradi, quindi un solo
`stroke-dasharray` non potrebbe valere per entrambi; dichiarando la lunghezza, il tratteggio che
disegna l'anello all'ingresso in vetrina è **un numero solo** nel foglio di stile invece di due.

**Lo spessore non si corregge più a mano.** C'era `.brand .logo-ring circle { stroke-width: 1.7 }`
perché a 50 px il tratto del vecchio disegno usciva troppo pesante. Da quando la proporzione è quella
dell'artwork, la proporzione giusta è la sua a ogni grandezza, e la correzione è andata via.

**Il riquadro con la H diventa un frammento.** `fragments/brand :: tile`: vettoriale, fondo
trasparente, gradiente dai token `--mark-*` che derivano dall'accento. È esattamente la cosa che il
PNG di ieri non sapeva fare — verificato disegnandolo con tre accenti diversi prima di spedirlo.
Nessun rettangolo di fondo, al contrario di `favicon.svg`, dove il fondo scuro serve perché una
favicon finisce su barre di qualunque colore.

**Il PNG del lockup in vetrina è durato un giorno, ed è giusto che sia andato via.** Due difetti che
il vettoriale toglie insieme: non cambiava colore, e a 420 px su uno schermo denso si vedeva che era
un raster. L'hero è tornato al frammento — che adesso disegna l'artwork, non più un cerchio — quindi
resta anche **un logo solo** su tutte le pagine, che è la regola per cui `BrandLookTest` esiste. Le
icone della schermata Home restano PNG: quelle un sistema operativo le vuole raster.

**Anche `/img/hybrx-logo.svg` ha preso le due tacche.** È la copia che vive fuori dalla pagina;
lasciarla col cerchio avrebbe fatto una terza variante dell'anello, che è come nascono i marchi che
non si riconoscono più.

**Due copie della H, e un test che le tiene in riga.** `favicon.svg` non può essere un frammento — il
browser se lo va a prendere da solo, per nome, senza nessuna pagina attorno — quindi il disegno
esiste due volte. `BrandMarkGeometryTest` verifica che le **forme** combacino e che i **colori**
no: nel file scritti a mano, perché lì un `var(--accent)` risolverebbe a nero; nel frammento dai
token, perché lì c'è un atleta che ha scelto. Senza la seconda metà, "tenerli in riga" prima o poi
scivolerebbe nel copiare anche i colori, e il marchio in pagina smetterebbe di seguire l'accento.

**Dove il riquadro non è ancora messo.** Il frammento c'è e funziona, ma non l'ho infilato in nessun
punto della dashboard di iniziativa: sarebbe stata grafica che nessuno ha chiesto in una schermata
che apre con l'anello della condizione fisica. Basta dire dove.

---

## 2026-09-11 (6) — L'anello della condizione è l'anello del marchio

*"L'anello della condizione rendilo uguale all'anello del logo, quindi con gradiente di colore e le
due interruzioni."*

**Le due tacche si fanno con una maschera, non con il tratteggio.** Il tratteggio di quell'anello è
già occupato: `stroke-dasharray` e `stroke-dashoffset` **sono** il punteggio, e l'arco finisce dove
finisce la condizione fisica del giorno. Infilarci anche due vuoti vorrebbe dire far dipendere le
tacche dal punteggio — a 81 cadrebbero in un posto, a 40 in un altro, a 100 sparirebbero dentro
l'arco. Una `<mask>` lavora sopra: taglia due cunei sempre negli stessi due punti, e il conto del
punteggio non la vede nemmeno. Taglia anche l'alone, ed è giusto: dove l'anello non c'è, non deve
esserci niente.

**Gli angoli sono quelli del marchio più novanta.** Le tacche del logo stanno a 141-149° e 331-340°;
il foglio di stile ruota quell'SVG di -90°, quindi in coordinate locali vanno scritte a 231-239° e
61-70° per comparire nello stesso punto a schermo. I cunei arrivano a raggio 80 su un anello di 62
con tratto 10: devono superare il bordo esterno e l'alone, o la tacca si vedrebbe chiudersi.

**Il gradiente esce dagli stessi due token del marchio**, quindi l'anello continua a seguire
l'accento scelto dall'atleta come faceva quando era un colore pieno — non si perde niente,
si guadagna la corsa dal rosa al blu.

**`GaugeMatchesTheMarkTest` non ricopia gli angoli: li ricava.** Sono due numeri che dicono la stessa
cosa in due sistemi di coordinate diversi, e due numeri così divergono. Il test inverte gli estremi
degli archi del marchio per ritrovarne gli angoli, ci somma la rotazione, e verifica che i cunei del
gauge cadano lì. Cambiare le tacche del logo fa fallire il test finché l'anello della condizione non
le segue, e il messaggio dice quale angolo e quale coordinata.

**Il primo controllo di mordacità era sbagliato, non il test.** Avevo spostato un estremo dell'arco
*lungo lo stesso raggio*: il punto cambiava, l'angolo no, e il test passava a ragione. Rifatto
spostandolo davvero di undici gradi, fallisce nominando l'angolo nuovo. Vale la pena scriverlo perché
una mutazione che non muove la cosa misurata fa sembrare cieco un test che ci vede benissimo — ed è
il modo più facile per convincersi di avere una protezione che non si ha.

### Due cose viste negli screenshot

**«I due loghi sono differenti».** Lo erano: in barra il frammento, al centro il PNG, con il suo
riquadro scuro attorno — il ritaglio lasciava pixel a bassa opacità che su fondo scuro si leggevano
come una scatola. Quello screenshot mostrava il rilascio precedente: il PNG era già stato cancellato
e l'hero era già tornato al frammento. Dal codice non possono più differire, perché la riga è la
stessa.

**Il sottotitolo torna in inglese anche in italiano.** `Train / Nutrition / Lifestyle / AI` è una riga
del marchio e non una frase della pagina, e nel marchio consegnato è scritta così. Tradurla l'aveva
resa una didascalia.

**E il marchio dell'hero è cresciuto**, con l'anello alto quanto la parola, che è la proporzione del
disegno consegnato. Si può fare adesso e non ieri: a questa misura un PNG si sgranerebbe, ed era
esattamente il motivo per cui era rimasto piccolo.

---

## 2026-09-11 (7) — Il gradiente girava dalla parte sbagliata, e il mezzo era spento

Tre cose riferite guardando la home, e tutte e tre vere.

**«Il gradiente deve stare in alto a destra, non a sinistra come nell'anello.»** Era un difetto mio,
ed è lo stesso inciampo dei cunei: **il foglio di stile ruota quell'SVG di -90°, e il gradiente ruota
con lui.** Scritto da basso-sinistra ad alto-destra — cioè come lo si vuole vedere — compariva da
alto-sinistra a basso-destra, con il blu dalla parte opposta a quella del logo. Le coordinate vanno
girate come sono girati i cunei: locale (8,8) finisce in basso a sinistra, locale (132,132) finisce
in alto a destra. Le tacche le avevo compensate, il gradiente no.

**«I colori sono diversi, il logo ha colori più accesi.»** Anche questo vero, e la causa non era nei
token — sono gli stessi. Erano le **fermate**: due sole, quindi il mezzo dell'anello è esattamente la
mescola a cinquanta per cento fra i due capi, cioè un lilla spento. Su un anello da 156 px quella
metà è quasi tutto quello che si vede; sul logo da 24 px non si vede affatto, e l'occhio legge solo
i due estremi vivi. Stesso gradiente, due letture diverse a due misure diverse.

La corsa passa a **quattro fermate**, le stesse percentuali della parola «Hybrx» che il foglio di
stile disegna da sempre — un colore tenuto fino al 30%, la mescola al 66%, la fine al 100%. È ciò che
il commento accanto ai token descrive da mesi come la forma della corsa del marchio; l'anello era
l'unico dei tre disegni che non ce l'aveva. Ora ce l'hanno anello, riquadro e anello della
condizione, da una regola sola.

**«Il logo in alto è quello di prima.»** Non lo era — il frammento non ha condizionali, manda i due
archi e basta — ma l'osservazione era giusta lo stesso, e la misura lo dice: **le tacche sono larghe
otto gradi, che a 24 px fanno 1,4 px.** Contro i 9,7 px che misurano sull'anello della condizione: è
sette volte. Una smarginatura di un pixel e mezzo non si vede, quindi in barra il marchio si leggeva
come il cerchio chiuso di prima. Non era un rilascio mancato, era un disegno che a quella misura non
sopravvive.

L'anello in barra passa a 30 px, dove la tacca arriva a 1,8 px. Resta sottile, e va detto: più in là
non si può andare senza far crescere tutta la barra. Le due alternative vere — allargare le tacche,
che cambia il marchio, o portare la barra a 40 px — sono decisioni di chi il marchio ce l'ha
disegnato, non mie.

**Una lezione sul verificare.** La prima anteprima del prima/dopo diceva che il gradiente nuovo era
peggio del vecchio. Non era il codice: **avevo scambiato le due formule nell'anteprima**, calcolando
il colore in coordinate locali invece che a schermo. Il modo per accorgersene è stato smettere di
guardare il disegno e calcolare dove finisce ciascun capo dopo la rotazione, un punto per volta.
Un'anteprima sbagliata è peggio di nessuna anteprima: la prima fa buttare una correzione giusta.

---

## 2026-09-11 (8) — Il marchio riconoscibile, «Fatto» che salva, e i bottoni di una misura sobria

Serata di rimbalzi su tre fronti. Vale scrivere anche come sono stati chiusi, perché due dei tre
sono stati chiusi *guardando* e non deducendo.

### Il marchio: non erano gli angoli, era la forma del taglio

*«Il logo non è ancora quello nuovo»*, tre volte, e ogni volta il frammento mandava davvero il
disegno nuovo. Aveva ragione lui e le mie verifiche erano a fuoco sulla cosa sbagliata: controllavo
**dove** stavano i tagli, e il problema era **come erano fatti**.

Nell'artwork sono **cunei obliqui e sfalsati** — *«prova ad allungare queste bavette, cuneiformi
leggermente sfalsate»*, con i due disegnati sopra all'immagine. Tagliati di netto lungo il raggio,
come li avevo fatti, diventano due smarginature anonime; aperti a cuneo lasciano la punta lunga, ed
è quella la cosa che si riconosce di questo marchio.

Ora: un cerchio intero a cui una **maschera** toglie due cunei — apice 0,6, bocca 6,5, lunghi 22 su
un tratto di 5,8, scostati di 1,4 in direzioni opposte lungo l'anello. Le misure non sono state
dedotte: ho disegnato tre tarature accanto al riferimento ingrandito e ho scelto quella che gli
somigliava. Lo stesso metodo aveva già deciso l'inclinazione — radiale, 35°, 50° affiancati, e 35 è
quello giusto.

I due tagli stanno a 145° e 335°, cioè **190° l'uno dall'altro e non 180**. È la misura presa
sull'immagine, e il test la verifica con quella tolleranza: arrotondarla a mezzo giro sarebbe stato
correggere il disegno invece di copiarlo.

### Le tacche escono dall'anello della condizione

Ci sono state mezz'ora. *«Elimina i tagli da qua, non stanno bene»*, con le due cerchiate sullo
schermo, e ha ragione: sul marchio sono il segno che lo rende riconoscibile, ma lì l'anello è una
**misura**, e un anello che si interrompe da solo in due punti fissi si legge come un dato con un
buco. Via la maschera e via `GaugeMatchesTheMarkTest`, che teneva in riga due numeri che non hanno
più niente da tenere in riga. Resta la corsa di colore, che era l'altra metà della richiesta e
quella sì che serviva.

### «Fatto» non salvava

*«Le modifiche alle schede non vengono salvate.»* Il costruttore è stato reso con una scheda vera e
i campi spediti sono tutti giusti — nomi, indici, `form="plan-save"`, azione del modulo: il
salvataggio funziona. Il guaio era **quale comando si preme**.

«Modifica scheda» e «Fatto» erano un'etichetta sola legata a una spunta: apriva i campi e li
richiudeva. Ma «Fatto», a chi ha appena finito di scrivere, vuol dire *ho finito, tienilo*. Invece
richiudeva e basta, e quello che era stato scritto spariva con i campi: la scheda tornava a mostrare
i valori di prima. Nello screenshot si vede il sintomo esatto — il titolo dice «A-Forza» e la
casella sotto dice «Forza», cioè la pagina non è mai stata rigenerata.

Adesso sono due controlli: in lettura l'etichetta che apre, in modifica un **bottone che spedisce**
`plan-save`. Salva davvero, e chiude da solo perché la risposta rimpiazza il costruttore e la spunta
che torna nasce non spuntata. «Salva e chiudi», senza una riga di JavaScript.

**Resta aperta una seconda via di perdita**, e va detta invece di lasciarla scoprire: il «+» che
apre una serie nuova, le frecce che spostano un esercizio e la × che toglie una serie rimpiazzano
tutto il costruttore, quindi **buttano via quello che è stato scritto e non ancora salvato**. Non è
una regressione — è sempre stato così — ma da quando le serie vergini nascono già compilabili il
gesto naturale è «scrivo, premo +, scrivo», che è esattamente la sequenza che perde. Si chiude
facendo salvare anche quei comandi prima di agire.

### I bottoni

*«Riduci dimensioni di tutti i bottoni, rendiamo l'app un po' più raffinata.»* Erano alti 52 px con
2,2 px di spaziatura fra le lettere: tre bottoni pieni su una pagina si leggevano come tre insegne.
Ora imbottitura 12/18, testo a 15, spaziatura 1,8 — **44 px**, che è dove ci si ferma e non è
estetica: sotto quella misura un pollice comincia a sbagliare bersaglio. Otto pixel in meno su ogni
bottone dell'applicazione, senza toccare la cosa che li rende usabili.

---

## 2026-09-11 (9) — Il marchio è il file, non un disegno che lo imita

Quattro segnalazioni della stessa frase — *«il logo non è ancora quello nuovo»* — e ogni volta
ricontrollavo la forma, che era giusta. Non era la forma. Le differenze erano **tre**, e sono uscite
una alla volta perché ogni correzione scopriva la successiva:

1. **I tagli.** Non sono tacche radiali: sono **cunei obliqui e sfalsati**, e la punta lunga che
   lasciano è la cosa che si riconosce del marchio. Corretto guardando: tre inclinazioni disegnate
   accanto al riferimento ingrandito, e poi tre aperture del cuneo.
2. **I colori.** Il marchio prendeva l'accento scelto dall'atleta, quindi il logo a schermo e quello
   consegnato erano due cose diverse: stessa forma, colori sbagliati. *«Devi ricostruire questo logo,
   stessi colori identici.»* Campionati dall'immagine: `#f4079f` a sinistra dell'anello, `#4cb4fb` in
   alto a destra, `#f61ac6` e `#b96ffb` sulla parola a un terzo e a due terzi. E l'asse della corsa
   non è a 45°: è **quasi orizzontale**, con un quarto di pendenza — misurato confrontando il basso
   dell'anello (più rosa) con l'alto (più viola).
3. **Il font.** *«Non solo i colori, cambia anche il Font!»* La parola non è in nessuno dei tre
   caratteri che l'applicazione ha in casa.

**È il terzo punto che chiude la questione.** Ricostruire voleva dire indovinare anche il carattere,
e a quel punto l'unica cosa identica al file consegnato è il file consegnato. Il frammento adesso è
un'immagine: ritagliata sul disegno senza margini, fondo trasparente, 1800 px di larghezza contro un
uso massimo di circa 420 — quattro volte la risoluzione che serve. Una sola definizione, quindi il
marchio è quello ovunque: barra, vetrina, accesso, registrazione, pagine d'errore.

**Cosa si perde, detto per intero.** L'intestazione non cambia più colore con l'accento dell'atleta —
era una richiesta sua di qualche settimana fa e viene ribaltata da una sua richiesta successiva. E il
marchio non è più vettoriale. Il giorno che arriva il `.svg` da chi l'ha disegnato, si cambia una
riga e tutto il resto resta com'è.

Con il disegno se ne va anche il suo contorno: il frammento del riquadro con la H (mai usato da
nessuna pagina), le regole del foglio di stile che lo vestivano, l'animazione che disegnava l'anello
col tratteggio in vetrina — un'immagine non ha un contorno da percorrere, quindi entra in dissolvenza
come ogni altro blocco — e `BrandMarkGeometryTest`, che teneva in riga due ricostruzioni che non
esistono più. I quattro colori restano dichiarati: li usa l'anello della condizione fisica, chiesto
uguale a quello del marchio.

`BrandLookTest` adesso tiene una regola sola e la tiene stretta: **un'immagine, quella, e nessun
anello o parola ridisegnati nel frammento.** Un `<svg>` che ricomparisse lì dentro sarebbe il ritorno
del difetto, non un miglioramento.

### Il restyling

*«Più raffinata e meno da Dashboard ai generated», «meno bottoncioni giganti».*

**Il bagliore del bottone pieno** era tre strati fino a 110 px di alone: è la cosa che fa leggere una
schermata come generata più di qualunque altra, un'insegna al neon dietro a ogni comando. Due strati
e 32 px lasciano il rilievo — il bottone resta staccato dalla carta — e tolgono la luce che si
allargava mezzo schermo.

**I bottoni smettono di gridare.** Erano maiuscolo condensato con 1,8 px di spaziatura fra le
lettere; adesso sono nel carattere di testo, peso 650, spaziatura zero, minuscolo. Un comando che si
legge come una parola invece che come un'etichetta stampigliata è la metà del salto di tono, e
l'altra metà l'ha fatta l'altezza: da 52 px a 44, dove ci si ferma perché sotto un pollice comincia a
sbagliare bersaglio.

---

## 2026-09-11 (10) — L'anello torna all'accento, i comandi smettono di perdere, terza passata di stile

### L'anello della condizione fisica segue l'accento

Mezza giornata fa aveva preso i colori campionati dal logo, scritti a mano. Era la correzione di un
difetto vero applicata al posto sbagliato: **l'anello del punteggio non è il marchio.** *«L'anello
deve prendere il gradiente come selezionato dall'utente.»* Con l'accento arancione restava rosa e
viola — l'unica cosa sulla pagina che ignorava una scelta appena fatta.

I token non si chiamano più `--mark-*` ma `--ring-*`, perché il marchio adesso è un'immagine e non li
tocca: li usa solo l'anello. Restano quattro fermate e non due — con due, metà anello è la mescola
esatta fra i capi, un lilla spento che su 156 px è quasi tutto quello che si vede.

### I comandi del costruttore non buttano più via quello che hai scritto

*«Risolvi il problema dei +, frecce ecc.»* Ogni comando lì dentro risponde **rimpiazzando il
costruttore intero**, quindi premerne uno buttava via tutto il digitato non ancora salvato. Non era
una regressione — è sempre stato così — ma da quando le serie nascono già compilabili il gesto
naturale è «scrivo, premo +, scrivo», che è esattamente la sequenza che perdeva.

Due metà, e servono tutte e due:

- **Nel markup**, `hx-include="[form='plan-save']"` sui sei comandi. È il pezzo che non si indovina:
  HTMX raccoglie i valori dal modulo che *racchiude* il bottone, e questi bottoni stanno nei loro
  moduli. I campi sono legati al salvataggio dall'attributo `form`, che **il browser onora e HTMX
  no**. Un selettore per attributo e non una lista di id: i campi nascono e spariscono a ogni serie
  aggiunta, e un elenco da tenere aggiornato sarebbe la prossima cosa a rompersi.
- **Nel controller**, `keepWhatWasTyped` salva prima di agire. L'ordine è la metà che conta: salvare
  *dopo* aver tolto una serie vorrebbe dire riscrivere una riga che non c'è più.

Tollerante per costruzione: un comando arrivato senza campi — script spenti, richiesta a mano — non
scrive niente e fa comunque il suo mestiere. `saveAll` lascia stare le righe che il modulo non
nomina, quindi non c'è modo che questo cancelli qualcosa.

`TypingSurvivesThePlusTest` esegue i cinque comandi e verifica che il salvataggio parta **e che parta
prima**; il quinto caso legge il markup, perché la metà che il controller non può vedere è se i campi
gli arrivano. Verificato che morda: tolto il salvataggio, falliscono due dei quattro.

### Terza passata di stile

Dopo il bagliore e i bottoni, i due tell che restavano:

**Le micro-etichette gridavano.** `letter-spacing: 2.4px` con maiuscolo su ogni etichetta della
pagina — CONDIZIONE FISICA, CARICO DI ALLENAMENTO, HYBRX DICE — è il secondo segno più forte di una
schermata generata, dopo il neon. Le parole si leggevano come un'insegna. Ora 1,2 px e 11,5 px di
corpo: il maiuscolo resta, perché su una micro-etichetta è un mestiere vero, ed era la larghezza a
essere da rivista di fantascienza.

**Le carte erano bombate.** Raggio da 22 a 18 (e 16 a 13 per le piccole), imbottitura da 22/20 a
20/18. Un raggio molto largo su ogni riquadro fa sembrare tutto un widget.

---

## 2026-09-11 (11) — Quarta passata di stile, e l'ultimo marchio scritto a mano

**Il piè di pagina aveva un secondo marchio.** *«Anche questo logo va sostituito.»* Era la parola
«Hybrx» scritta a mano in grassetto con un gradiente dell'accento ritagliato sul testo: forma,
carattere e colori diversi da quello vero, **nello stesso documento** in cui il vero sta in cima alla
pagina. Adesso rende lo stesso frammento, quindi lo stesso file, alla misura di lì.

`BrandLookTest` può ora fare l'affermazione più forte che avesse a disposizione: il telaio nomina il
frammento del marchio **esattamente due volte**, la barra e il piè di pagina, e nessuna regola che lo
riscriva a mano gli è sopravvissuta. Nota per chi ci torna: la costante `LAYOUT` di quel test punta al
**frammento**, non al telaio — il nome inganna, e mi ha fatto scrivere l'asserzione sbagliata al primo
colpo.

### La gerarchia tipografica

Ogni titolo era all'estremo grasso del carattere — 800 per i titoli di pagina, 700 per quelli di
carta. Tutto grasso è come tutto maiuscolo: non c'è più gerarchia, c'è solo volume, ed è l'altra metà
dell'aria da schermata generata insieme al neon e alle etichette larghe. Ora 700 e 600, con un filo
più di crenatura negativa: i due livelli si distinguono per **peso** oltre che per corpo.

`PageHeadingTest` fissava il corpo esatto del titolo promosso. La proprietà che difende è un'altra —
il titolo promosso e l'intestazione che ha sostituito sono la **stessa regola**, così niente si muove
— e adesso è quella che verifica. Una scala tipografica è una decisione di disegno che si muove: si è
già mossa una volta, e un test su un numero la fa fallire per una ragione che con quel test non
c'entra.

### Il microfono

Da 62 px a 56, sollevato di 20 invece che di 26, e gli aloni da 26/70 px all'80/40 per cento a 14/34
al 45/18. Restava l'oggetto più grande e più luminoso di ogni schermata, su una barra che ha già
quattro icone della stessa famiglia: il comando più importante si riconosce perché è pieno e sta al
centro, non perché è il doppio degli altri. L'anello nel colore della barra resta — non è
decorazione, è il ritaglio che stacca il bottone dalla barra su cui è sovrapposto. E 56 px è
comunque ben sopra i 44 di bersaglio minimo.

---

## 2026-09-11 (12) — La domanda solo dove si può rispondere, la legenda, e i denti visibili

### Il diario alimentare chiedeva della spalla

*«Non ha senso che il monitor nutrizionale mi chieda perché dolore alla spalla. E soprattutto non ha
senso considerato che non c'è box di testo per rispondere.»*

La domanda era **giusta e nel posto sbagliato**. Una nota sulla spalla non verificata da mesi va
rimessa in discussione — è la regola che impedisce a un infortunio di restare perpetuo, e quella
regola resta. Ma la riga per rispondere sta sotto il commento della scheda del carico, una sola in
tutta la home, e in chat. Altrove l'atleta legge una domanda, non ha dove metterla, e la volta dopo
salta la frase intera: **domandare senza dare modo di rispondere non è interesse, è rumore.**

`appendNotes` adesso sa per quale scheda sta scrivendo. Sotto l'anello il coach chiede; sulle altre
riceve il divieto **scritto**, non il silenzio — con le note davanti e la loro età marcata, chiedere è
la cosa naturale da fare, e un divieto taciuto torna al primo prompt che si tocca. La regola 8c del
prompt di sistema è qualificata allo stesso modo: *«solo dove c'è qualcosa a cui rispondere»*.

`OnlyTheCoachAsksTest` costruisce le due schede e guarda cosa esce: un test che cercasse la frase nel
sorgente non saprebbe dire a quale scheda è finita, che è esattamente il difetto. **Generazione a
g7.**

### La legenda del grafico è l'icona

Tre colonne colorate con tre percentuali, e niente che dicesse quale colore fosse quale disciplina.
Un quadratino colorato è una chiave che rimanda a una legenda — e metterla da qualche parte avrebbe
voluto dire farla cercare. L'icona della disciplina al posto del quadratino toglie il rimando:
**scarpa alata** per la corsa, **manubrio** per la palestra, **scarpa semplice** per la camminata.
Erano già disegnate in `fragments/icons`, con esattamente quei tre soggetti; il nome si compone dal
suffisso della disciplina, e una disciplina senza icona non disegna niente invece di un riquadro
vuoto.

E le otto colonne ci stanno: mancava `min-width: 0` su `.volume-week`. Senza, ogni colonna si allarga
fino al suo contenuto più largo — «3,0 km» — e otto di quelle superano la carta, quindi l'ottava
finiva fuori.

### Spostare e ingrandire

*«Assolutamente non deve essere permesso spostare o zoomare la schermata.»* Tre cose diverse, e due
si risolvono:

- **lo spostamento laterale** è chiuso da `overflow-x: clip` su `body`, che c'era già, più le colonne
  che adesso stanno dentro — era il grafico a sfondare;
- **il doppio tocco** che ingrandisce si chiude con `touch-action: manipulation`;
- **il pizzico a due dita no**, e non è una dimenticanza: dalla decima versione iOS Safari ignora
  deliberatamente `user-scalable=no`, perché togliere a chi ci vede poco l'unico modo di leggere una
  pagina non è una scelta che si lascia a chi la pagina la scrive. Nessuna riga la riporta indietro.
  Quello che si può fare è non provocarlo, ed è la regola dei 16 px sui campi che questo progetto ha
  già scritta.

### I denti del marchio

*«O li mettiamo visibili o non li mettiamo, non così spesso un pixel.»* Nel file consegnato i due
tagli sono larghi 8,3° — su un marchio alto 30 px in barra fanno poco più di un pixel, cioè
spariscono. Allargati a **18°**, sempre radiali, con il centro del taglio che scivola di 5° fra il
bordo interno e quello esterno: è quello a renderli sfalsati invece che squadrati. Scelti guardando —
18 e 22 affiancati all'originale, e 22 spezzava l'anello.

---

## 2026-09-11 (13) — Via le percentuali, e le discipline sotto le loro colonne

*«Togli le percentuali, abbiamo già la linea che indica il 100%, e i loghi delle discipline mettili
sotto ogni colonna.»* Due cose, ed è la seconda a spiegare la prima.

**Le percentuali dicevano una cosa che il disegno diceva già.** La riga tratteggiata attraversa ogni
settimana: sopra la settimana è bastata, sotto no, e lo si legge guardando. Tre percentuali per
settimana per cinque settimane sono **quindici numeri** da leggere per sapere quello che una riga dice
da sola. Resta la quantità assoluta — quanti chilometri, quante sedute — che è l'unica cosa che la
linea non dice.

**Le icone si spostano da fianco alla cifra a sotto la barra.** Stavano in fondo al blocco, accanto
alla percentuale: una legenda a due passi dalla cosa che spiegava. Sotto la colonna sono la colonna
che dice cosa è.

È una fila nuova, e sta in piedi su una convenzione fragile: **allinea solo perché ha lo stesso passo
e lo stesso ordine della fila delle barre.** Cambiare il `gap` di una delle due le fa divergere, e il
difetto non si vede leggendo il foglio di stile — si vede a schermo, su una settimana con tre
discipline, come un'icona fra due barre invece che sotto una. `DashboardShapeTest` confronta i due
`gap` e fallisce se divergono; verificato che morda, portandone uno da 3 a 6.

**Le cifre restano incolonnate**, e non affiancate sotto le icone. Cinque settimane su un telefono da
390 px sono una sessantina di pixel a colonna: tre quantità di fianco — «17 km», «2 ×», «2 ×» — non ci
stanno, e il browser spezzerebbe «17» da «km». In colonna non si spezza niente, e l'ordine dall'alto
in basso è quello delle icone da sinistra a destra.

Con la percentuale se ne sono andate `.volume-split-row` e `.volume-split-head`, che esistevano per
tenere insieme percentuale e quantità su due righe. Non le usa più niente.

---

## 2026-09-12 — Un terzo colore, ricavato e non dichiarato

*«Diamo un po' di varietà: aumentiamo la palette a tre colori, i due scelti dall'utente e una
variante in affinità, aggiunta in qualche elemento della dashboard.»*

**Ricavato, non dichiarato, ed è la decisione che conta.** Le tavolozze sono sette e ognuna è scritta
in **tre posti** — i selettori per attributo, quelli della scelta in corso e il blocco chiaro. Scrivere
a mano anche il terzo colore vorrebbe dire ventun valori da tenere in riga, e la prima tavolozza nuova
ne dimenticherebbe uno. Si ricava ruotando la **tinta** del secondo colore di sessanta gradi: la
stessa regola di `--accent-2` rispetto all'accento — il vicino sulla ruota — fatta un passo più in là.
Col rosa si arriva al viola (quello suggerito), col verde al blu, con l'arancio al verde.

La rotazione è stata scelta provandola su tutte e sette: a 45° il rosa dava ancora un blu, a 80° due
tavolozze finivano nel magenta. Sessanta è dove ognuna atterra su una tinta che è sua.

**E la proprietà che la rende giusta e non solo comoda: ruotare la tinta di un colore senza tinta non
fa niente.** «volt» ha un bianco per secondo colore e «mono» un grigio, e restano esattamente quello
che sono — che è il comportamento corretto, perché una tavolozza neutra con dentro un viola non
sarebbe più neutra. Una regola dichiarata a mano avrebbe dovuto ricordarsi di quel caso; questa non
può sbagliarlo.

**Due righe e non una.** La sintassi relativa (`oklch(from …)`) non c'è ovunque, quindi il ripiego —
la mescola a metà strada fra i due — è dichiarato **prima**, e il valore vero arriva dentro a un
`@supports`. Senza il ripiego, dove non c'è supporto la proprietà resta senza valore e ogni icona che
la legge diventa nera. `BrandLookTest` verifica l'ordine, che `--accent-3` compaia esattamente due
volte, e che nessuna tavolozza lo scriva a mano.

### Dove si vede

**Le icone del diario alimentare.** Con due colori le icone si dividevano in due mucchi — ciò su cui
si può agire e l'allenamento — e tutto il resto finiva nel primo per esclusione, compreso il cibo,
che non è un comando. Forchetta, carboidrati, proteine, grassi e acqua hanno adesso un mucchio loro.
È costata **una regola**: `--ico-tint` vince ovunque sia letto, che è esattamente la ragione per cui
quel meccanismo era stato scritto così.

**La riga del 100% nel grafico del volume.** È l'unica cosa lì dentro che non è un dato: è il metro
contro cui i dati si leggono, ed è diventata più importante da quando le percentuali non ci sono più —
adesso è l'unica cosa che dice se una settimana è bastata. In grigio spariva fra le barre; nel terzo
colore si distingue da tutte senza confondersi con nessuna.

---

## 2026-09-12 (2) — La tavolozza va al marchio, invece che il contrario

**Riferito:** *"I colori non matchano, nel logo sono più accesi, adeguati"*, con uno screenshot che
tirava una riga dal celeste della "rx" del marchio giù fino al capo celeste dell'anello della
condizione fisica.

**Era vero, e si misura.** Il marchio è un PNG e i suoi colori sono fissi; l'anello prende quelli
dell'atleta. Sulla tavolozza predefinita i due finiscono affiancati sulla stessa schermata, e non
erano lo stesso colore:

| | foglio di stile | marchio | |
|---|---|---|---|
| capo caldo | `#ff1e8e` — saturazione 88, tinta 330° | `#ff009f` — saturazione 100, tinta 323° | lavato, e mezzo passo più in là |
| capo freddo | `#4cc9f0` — saturazione 68, luminosità 94 | `#39cdfe` — saturazione 78, luminosità 100 | stessa tinta, spento |

**Cosa si è mosso, e perché quello e non l'altro.** I due token, non il marchio: un PNG non si piega,
una variabile sì. E soltanto la tavolozza rosa — le altre sei non cambiano, perché il marchio ha un
colore solo e *"l'anello deve prendere il gradiente come selezionato dall'utente"*. Rosa e marchio
erano gli unici due che dovevano essere d'accordo, ed è lì che sono tornati a esserlo.

**Anche la fermata di mezzo, che era il difetto sotto il difetto.** `--ring-3` esiste per non far
passare l'anello dal grigio che sta esattamente fra i due capi; il peso scelto — 45% — era ancora
troppo vicino a quel centro, e la metà dell'anello misurava 46 di saturazione contro 100 e 78 dei
suoi capi. Adesso pesa 72. Il numero viene dall'aver affiancato la corsa alla parola del marchio, che
tiene il rosa per tutta la "Hy" e vira solo sulla "br": a 60 virava ancora presto, a 80 il passaggio
al celeste diventava uno scalino.

Nessuna tavolozza ci perde, perché tenere l'accento più a lungo alza la saturazione e basta — verde
da 81 a 82, arancio da 82 a 86, rosa da 46 a 72 — e le due neutre restano neutre, perché tenere più a
lungo un bianco dà un bianco.

**Provate e scartate, per non riprovarle:**

- **`color-mix(in oklch, …)`** — è l'unica che riproduce davvero il giro del marchio, perché viaggia
  *intorno* alla ruota invece che tagliarla, e il grigio di mezzo sparisce. Rompe "volt" e "mono": il
  loro secondo colore è quasi senza tinta, la tinta che hanno è rumore, e interpolarci verso dà a una
  tavolozza gialla un mezzo ciano.
- **`color-mix(in oklab, …)`** — nessun pericolo sui neutri, ma sul rosa *peggiora*: saturazione 29
  contro 46, perché alza la luminosità del punto di mezzo.
- **La terza fermata prende il terzo colore** (`--accent-3`) — bella da raccontare, sbagliata da
  guardare: giova al rosa (46 → 55) e danneggia quattro tavolozze su sette, perché la rotazione di
  sessanta gradi porta il verde, l'arancio e il tiffany su un colore che litiga con il loro accento.

**Quello che il contrasto dice, perché un colore più acceso non è gratis.** Inchiostro scuro sul
riempimento rosa 5,74 → 5,66; testo accentato in tema chiaro 10,11 → **10,33**. Tutto sopra il 4,5
di AA, e in chiaro migliora. `ContrastTest` lo rimisura da solo.

**Il test, e perché stavolta ne serviva uno.** È la **quinta** volta che il marchio e l'applicazione
si allontanano — prima la forma dei tagli, poi i colori, poi il font, poi di nuovo i colori — e
**nessuna** delle quattro precedenti è emersa da sola: sono emerse tutte da uno screenshot.
`PaletteMatchesTheMarkTest` apre il PNG, prende il pixel opaco più saturo a due frazioni della
larghezza e confronta tinta e saturazione con i token letti dal foglio di stile.

Misura tinta e saturazione, non i tre canali: il difetto riferito era *"più accesi"*, cioè la
saturazione, e in RGB distava meno di trenta su un canale solo — un confronto per canale con una
soglia larga abbastanza da tollerare l'antialiasing l'avrebbe lasciato passare. I campioni si
prendono a frazioni e non a colonne fisse, così il test sopravvive a un marchio riesportato a
un'altra dimensione. Un terzo caso tiene la fermata di mezzo: non un numero, ma il rapporto — il
mezzo non può essere molto più spento del più spento dei due capi.

Tutti e tre verificati mutando il foglio di stile: rimesso `#ff1e8e` il primo fallisce nominando la
tinta, rimesso `#4cc9f0` il secondo nomina la saturazione, rimesso il peso a 45 il terzo nomina il
`#9271d3` che si otteneva.

**Tre test ripuntati, non cancellati.** `AccentTest`, `BrandLookTest` e `ContrastTest` fissavano
`#ff1e8e` e `#4cc9f0` alla lettera, ma nessuno dei tre difendeva *quel valore*: i primi due
difendono la forma — che il predefinito viva su `:root` — e adesso lo chiedono con un pattern.
`ContrastTest` invece il valore lo usa davvero, e ora lo **legge** dal foglio di stile: scritto a
mano lì dentro, il giorno del cambio la suite avrebbe continuato a misurare un colore che
l'applicazione non spedisce più, e sarebbe passata.

**Quello che deliberatamente non è stato fatto.** L'anello non riproduce la *forma* della corsa del
marchio, che tiene il rosa fino a metà e poi corre: le fermate restano a 0 / 0,33 / 0,66 / 1. Il
marchio è un'immagine con dentro un disegno, l'anello è quattro variabili che devono funzionare per
sette tavolozze, e inseguire la forma esatta dell'una con l'altra è come sono nati i tre tentativi
scartati qui sopra.

---

## 2026-09-12 (3) — L'anello gira intorno alla ruota, e la serie si legge in due righe

Due cose separate, tenute insieme perché sono lo stesso lavoro di rifinitura.

### L'anello: mancava il viola, e il motivo è geometrico

**Riferito:** *"L'anello deve avere questi colori"*, con l'anello del marchio a fianco.

I due capi erano già quelli giusti — presi dal file il giorno prima — ma in mezzo mancava il
**viola**, che nell'anello del marchio occupa un quarto abbondante del giro.

Mescolare rosa e celeste in sRGB vuol dire tirare una corda fra due punti lontani della ruota, e la
corda passa vicino al centro, dove abita il grigio. Per quanto si sposti il peso — a 45 era smorto,
a 72 era magenta — il mezzo non può diventare viola, perché il viola sulla corda non c'è. Il marchio
percorre l'**arco**: rosa, magenta, viola, pervinca, celeste.

`color-mix(in oklch, …)` interpola la tinta, quindi la corsa è l'arco. Misurato sul rosa:
`#ff009f`, `#cb6aff`, `#7ba5ff`, `#39cdfe` contro il `#ea32a1`, `#bf4bf6`, `#9069f8`, `#6fcbfe`
campionati sull'anello della foto.

E l'arco è quello **corto fra i due colori dell'atleta**, quindi la rotazione si adatta da sola: il
rosa dista centotrenta gradi dal suo celeste e ci mette in mezzo un viola; l'arancio dista quaranta
gradi dal suo giallo e ci mette un arancio più chiaro. Una **rotazione fissa** l'avevo provata e
scartata proprio per questo: sessanta gradi mettevano un verde in mezzo all'arancio e un blu in mezzo
al verde.

**Le due tavolozze neutre restano fuori, ed è l'unico caso particolare.** "volt" è un giallo che
sfuma nel bianco e "mono" un bianco che sfuma nel grigio: il loro secondo colore non ha una tinta, ha
un *residuo* di tinta — qualche millesimo di croma che in un esadecimale ci finisce per forza.
Interpolare verso una tinta che è rumore dà un risultato che è rumore, e volt passava per un verde
menta, cioè un colore che quella tavolozza non contiene. Non è una tavolozza che ci si dimenticherà
di aggiungere, come sarebbe un valore per ognuna: è la definizione di "neutra".

Il ripiego dichiarato prima del `@supports` è esattamente la mescola in sRGB che era in produzione
fino a ieri, quindi dove `oklch` non si può leggere non si peggiora niente — e
`PaletteMatchesTheMarkTest` continua a misurare proprio quella, che è l'anello più spento dei due.

### La serie: la spunta a destra e tre scatole vere

**Riferito:** *"Restyling esecuzione schede, la spunta spostala a destra, crea dei box più evidenti
per carichi rep e rest, migliora graficamente il tutto."*

**La spunta a destra**, ed è anche il posto giusto: il pollice che tiene il telefono contro il rack
ci arriva senza attraversare lo schermo, e la spunta è l'unica cosa di quella riga che si preme.
Spinta dal margine e non riordinata con `order`, che sposta ciò che si vede e lascia dov'era ciò che
si raggiunge col tasto di tabulazione.

**Le tre scatole, e il difetto che c'era sotto.** Erano tre pillole nude di larghezza diversa, e
l'unica cosa che diceva quale fosse quale era il **segnaposto** — che sparisce appena il campo ha un
valore. Qui il campo ha *sempre* un valore: le cifre arrivano già scritte dalla scheda. Quindi il
nome non c'era mai nel momento in cui serviva, e restava "10 16 60" da indovinare. Nella riga
"aggiungi una serie" era peggio ancora: "Ripetizioni" in un campo stretto si tagliava a
**"Ripetizio"**, e si vede nello screenshot.

Adesso ogni campo è una `<label>` con la didascalia sotto: non sparisce, si può premere per mettere
a fuoco il campo, e l'`aria-label` resta il nome per esteso — "Rip" si legge, "Ripetizioni" si sente.
La serie sta su due righe invece che su una, così le tre scatole hanno tutta la larghezza e se la
dividono in parti uguali, invece di spartirsi quello che avanzava dopo "10 × 16 kg" — che era il
motivo per cui erano larghe in modo diverso da esercizio a esercizio.

`TrackerSetRowTest` tiene ferme tutte e tre le cose. Quella che conta è la terza: rimettere un
segnaposto al posto della didascalia sembra una semplificazione, e riporterebbe esattamente il
difetto — per giunta invisibile a chi guarda il template con i campi vuoti. Verificato che morda,
rimettendo il segnaposto su un campo.

**Quello che deliberatamente non è stato fatto.** "FATTO" sopra le tre scatole resta, anche se con le
didascalie sembra di troppo: i valori nei campi sono seminati dalla scheda, quindi accanto a "PIANO
10 × 16 kg" ci sono le stesse identiche cifre, ed è il difetto già riferito una volta — il tracker
che sembra un editor della scheda invece di un registro di oggi.

---

## 2026-09-12 (4) — Lo smistamento delle discipline nei giorni

**Riferito:** *"Ho espressamente selezionato corsa un giorno suo, palestra e camminata assieme, e gli
ho anche scritto quando corro e quando riposo. Sono in totale 6 giornate di allenamento (3 corsa e 3
palestra+camminata) ma ha comunque sbagliato lo smistamento delle attività."*

Quello che era stato chiesto e quello che è uscito:

| | chiesto | proposto |
|---|---|---|
| corsa | 3 giornate, **da sola** | lunedì con la palestra, mercoledì con la camminata, venerdì con la palestra |
| palestra + camminata | 3 giornate, **insieme** | mai insieme: divise su tre giorni diversi |
| riposo | 1 giorno, "solitamente domenica" | 3 giorni, e la domenica allenamento |

**Tre cause, tutte nel prompt, e nessuna era il modello che disobbediva.**

**1. "Giorno suo" non diceva niente.** Nel modulo è la voce vuota della tendina, quindi chi la
sceglie e chi non tocca la tendina producono lo stesso identico dato: nessuna coppia. Il prompt
elencava le coppie e taceva sul resto, così la corsa non aveva nessuna riga che le impedisse di
finire in compagnia — ed è finita in compagnia tre volte su tre. Una preferenza espressa che non
arriva è peggio di una non chiesta, perché l'atleta l'ha vista sullo schermo.

**2. La coppia dichiarata da tutte e due le parti diventava una contraddizione.** Il modulo lascia
scrivere "palestra insieme a camminata" *e* "camminata insieme a palestra", ed è quello che l'atleta
aveva fatto. Il prompt ne faceva due righe ordinate e opposte — *"prima camminata, poi palestra"* e
*"prima palestra, poi camminata"* — cioè si contraddiceva da solo prima ancora che il modello
leggesse. Adesso le frecce sono un'**unione insiemistica**: due frecce opposte danno un gruppo, e
tre discipline legate a catena ne danno uno solo invece di tre coppie che litigano. E l'ordine dentro
la giornata non si dichiara affatto, perché l'atleta non l'ha mai dichiarato: ha detto *stesso
giorno*.

**3. Il conto delle giornate non lo faceva nessuno.** Tre corse da sole più tre giornate di
palestra-e-camminata fanno sei giornate su sette, quindi un riposo — e l'atleta l'aveva persino
scritto nel riquadro delle novità. Per arrivarci il modello doveva raggruppare le discipline, prendere
il massimo dentro ogni gruppo e sommare: esattamente il genere di aritmetica che in questo progetto
si fa in Java e si consegna già fatta. Il blocco nuovo la consegna fatta:

```
HOW THE WEEK DIVIDES INTO DAYS. […] already counted — do not recount it and do not rearrange it.
- RUNNING ON ITS OWN: 3 day(s), and on those days it is the ONLY session. […]
- STRENGTH + WALKING TOGETHER ON THE SAME DAY: 3 day(s). They share the date — never split them […]
THAT IS 6 TRAINING DAY(S) OUT OF 7, WHICH LEAVES 1 REST DAY(S). […]
```

**E la regola 5 gli cede il passo, il che era il quarto pezzo.** Diceva *"leave at least two days with
no session"*: una regola scritta per un atleta generico che vinceva sull'aritmetica di questo. Sei
giornate dichiarate contro due riposi obbligatori — il modello ha obbedito al prompt invece che
all'atleta, e i tre riposi vengono da lì. Adesso la cifra calcolata batte il default, detto in quelle
parole.

**Le giornate di un gruppo sono la più alta delle sedute, non la somma:** palestra tre volte e
camminata due volte nello stesso giorno sono tre giornate, due delle quali hanno tutte e due le cose.

**Il caso che non ci sta.** Tre discipline separate da tre sedute l'una fanno nove giornate su sette.
Detto invece che taciuto: il modello se ne accorgerebbe comunque, e la cosa peggiore che può fare è
risolverlo in silenzio — togliendo sedute a caso o appaiando proprio quelle che l'atleta aveva tenuto
separate. Gli si dice di tagliare le sedute, mai le separazioni, e di dirlo nella motivazione.

**Il giorno di riposo per nome.** *"Riposo un giorno alla settimana, solitamente domenica"* era nel
riquadro delle novità e la domenica è diventata giorno di allenamento. La regola 5b diceva di
distribuire le sedute e nessuna diceva di rispettare un giorno nominato; adesso la 5 lo dice, e la 5b
precisa che distribuire riguarda *quali giorni*, mai *quali sedute condividono un giorno* — una
coppia dichiarata non si spezza per pareggiare la settimana.

**Il test.** `HowTheDaysDivideTest` ricostruisce esattamente la configurazione dello screenshot,
frecce reciproche comprese, e legge il testo che sarebbe arrivato al modello — non un mock: la frase
*è* il prodotto, e un modello finto verificherebbe il finto. Dieci casi, fra cui la settimana
parziale (dove la struttura vale e il conto no, perché le giornate rimaste sono meno di sette e il
numero giusto è lo "still owes" già nel prompt) e la freccia verso una disciplina non allenata.
Verificato che mordano con due mutazioni: tolta l'unione falliscono cinque casi, tolta la riga del
"giorno suo" ne falliscono due.

`SameDayPairingTest` fissava alla lettera il vecchio blocco, ordine compreso. Ripuntato e non
cancellato: adesso chiede che la coppia arrivi come giornata condivisa **e che non ci sia nessun
ordine**, che è il difetto che difendeva senza saperlo.

**Quello che deliberatamente non è stato fatto.** Il modulo continua a lasciar dichiarare la coppia da
tutte e due le parti. Impedirlo vorrebbe dire far sparire una voce dalla tendina dell'altra
disciplina appena se ne spunta una, cioè un modulo che si riscrive sotto le dita; e adesso le due
frecce dicono la stessa cosa invece di contraddirsi, quindi dichiararla due volte non costa niente.

---

## 2026-09-12 (5) — L'"insieme a" garantito in codice, invece che chiesto

**Riferito, la seconda volta:** *"Non considera il 'insieme a'."* Palestra il martedì e camminata il
mercoledì, poi palestra il sabato e camminata la domenica. Le sedute erano il numero giusto — due e
due — ma le giornate erano quattro invece di due.

**La prima correzione era arrivata a destinazione, e non è bastata.** Il deploy era in produzione da
cinque minuti quando lo screenshot è stato scattato (`c231094`, ore 12:36:58 UTC; screenshot alle
12:41 UTC), e il blocco `HOW THE WEEK DIVIDES INTO DAYS` era nel prompt con dentro *"never split them
across two days"*. Il modello l'ha scavalcato lo stesso. Va detto per intero, perché la conclusione
che ne segue non è "scriviamolo più forte".

**Una cosa il prompt però non ce l'aveva davvero:** il blocco stava fra i *fatti sull'atleta* e non
fra le regole, e l'elenco intitolato "THE RULES, in the order they matter" non diceva una parola
sull'appaiamento. Adesso è la **regola 2b**, subito dopo quella sulle discipline permesse, perché è
la stessa classe di cosa: una dichiarazione esplicita dell'atleta, non una preferenza da bilanciare.

**Ma la garanzia è in Java, e questa è la decisione.** In cima a questa classe c'è già scritto che è
l'unica funzione in cui essere scavalcati costa — *un piano generato male viene seguito* — e che ogni
regola che conta ha anche un controllo dopo la risposta: le discipline non allenate, le date fuori
settimana, i numeri impossibili. L'appaiamento era l'ultima regola che viveva solo nel prompt, ed è
l'unica che sia stata riferita due volte.

**Spostata e non scartata**, che è l'eccezione dichiarata alla regola di questa classe ("si scarta,
non si ripara"). Scartare una camminata perché è finita nel giorno sbagliato toglierebbe allenamento
a chi non ha sbagliato niente. E spostarla non è inventare: l'atleta ha detto *stesso giorno*, quindi
la data giusta è già scritta nella sua dichiarazione e il codice la applica soltanto — con lo stesso
metodo (`moveSession`) che usa lui quando trascina una seduta.

**Come si sceglie la data.** L'ancora è la disciplina del gruppo con più sedute, e le sue date sono
le giornate del gruppo: è il numero massimo, quindi ogni altro membro ci sta. A pari merito vince la
prima dichiarata. Chi è già su una giornata del gruppo se la tiene — e se la prende **prima** degli
altri, altrimenti una seduta già a posto verrebbe scalzata — e chi non c'è va sulla giornata libera
**più vicina** a dove il modello l'aveva messa, così la spaziatura che aveva in mente si perde il
meno possibile.

**Quello che deliberatamente non fa.** Se il modello ha proposto una sola delle due discipline, non
unisce niente e non aggiunge la seduta mancante: sarebbe questa applicazione che scrive allenamento e
lo attribuisce al coach. Il numero di sedute è una cosa che la quota già difende; questa funzione
sposta date e basta, e non tocca il "giorno suo" — che con la prima correzione ha smesso di sbagliare
(nella settimana riferita la corsa era finalmente da sola tutte e due le volte).

`DeclaredPairsEndUpOnOneDayTest` ricostruisce la settimana esatta dello screenshot e sette casi
intorno: due sedute della stessa disciplina che non devono accavallarsi sulla stessa data — il modo
ovvio di sbagliare questa riparazione — l'ancora che è la disciplina più impegnata, la metà mancante
che non si inventa, e chi non ha dichiarato coppie e si tiene la settimana che il coach ha scritto.
Verificato che morda: disattivata la riparazione, ne falliscono quattro.

---

## 2026-09-12 (6) — Tre difetti da uno screenshot: il conto, il passo, lo scorrimento

### 1. "Non mi mancano due sedute di camminata, al massimo solo una"

La camminata era stata fatta e **spuntata sull'agenda**, ma la riga che dice cosa manca per chiudere
la settimana la contava ancora da fare. Il conto leggeva soltanto `activities`, cioè quello che
arriva da un orologio o che l'atleta inserisce come attività: una seduta programmata e spuntata non
passa di lì. Non contarla significa chiedere all'atleta una cosa che ha già fatto — che è il modo più
rapido di far smettere qualcuno di spuntare le sedute.

Adesso le giornate sono l'**unione** delle due sorgenti. Non ci sono doppi conteggi e non per
fortuna: le giornate sono un insieme di date, non una somma, quindi quando una corsa arriva
dall'orologio e chiude la seduta da sola — cioè sempre — quel giorno c'era già e resta uno. È la
stessa proprietà per cui questo conto guarda le giornate e non le righe (*"più allenamenti dello
stesso tipo in un giorno contano come uno"*), estesa a una seconda sorgente.

**I chilometri invece no, ed è deliberato.** Una seduta spuntata a mano non porta nessuna distanza:
`actual_km` non è una colonna di quella tabella, è quello che ci mette l'attività che ha chiuso la
seduta. Di una camminata spuntata e basta sappiamo che è stata fatta, non quanto è stata lunga, e
inventarle una distanza per far quadrare un bersaglio in chilometri sarebbe peggio del difetto. Ne
segue una cosa da sapere: per una disciplina misurata in chilometri, spuntare senza registrare chiude
la giornata e non i chilometri.

### 2. "Parla di 5:11 al km quando in realtà ho corso a 4:49"

Il 4:49 **era** nel prompt, giusto, calcolato in Java, lo stesso numero che l'atleta legge sulla
scheda dell'ultima sessione. Il modello ha diviso lo stesso, perché da un'altra parte del prompt
aveva una **seconda coppia distanza/durata**: la riga `-> recorded: 5,0 km, 26 min` della seduta
programmata. Ventisei diviso cinque fa 5:12. Due strade per lo stesso numero, e ha preso quella che
porta al numero sbagliato.

E il numero sbagliato non è un arrotondamento: il tempo trascorso comprende le pause, il passo è
misurato in movimento, e su cinque chilometri di gara sono quasi due minuti. Nessuna delle due cifre
è errata — è la *divisione* a non dare quella che si vede a schermo.

Tre correzioni, e la prima è la più importante perché è la sola che non chiede niente al modello:

- `Duration: 25 minutes` si chiama **`Elapsed time: 25:55 (pauses included)`**. Chiamare la cifra con
  il suo nome è ciò che rende le due compatibili invece che contraddittorie; "Duration" nudo era
  l'invito a dividerlo per la distanza.
- Accanto al passo c'è il divieto di ricalcolarlo **con il motivo**, che è l'unica cosa che rende una
  regola qualcosa da capire invece che da ricordare.
- La riga `recorded` dichiara di essere lì per il confronto col **piano** e per nient'altro, e i suoi
  minuti si chiamano `elapsed`.

Generazione `g7` → **`g8`**: una modifica al prompt non muove nessun fatto, quindi senza alzarla le
frasi già salvate restano — compresa quella con il 5:11 dentro.

### 3. "La chat permette di scorrere a destra"

Il taglio c'era già, ma solo sul `body`. In teoria basta — il viewport prende l'overflow del body
quando la radice è `visible` — ma quella propagazione è garantita per `hidden` e incostante per
`clip`, e il telefono su cui è stato visto è un iPhone. Adesso sta anche su `html`.

`clip` e non `hidden`: `hidden` su un asse costringe l'altro a diventare un contenitore di
scorrimento, e la chat scorre in verticale e si porta da sola in fondo alla conversazione.

**E la cosa che si allargava.** Le risposte del coach sono markdown reso in HTML, quindi dentro una
bolla può finire una **tabella** — che non ha nessun motivo di stare in 350 px e non si spezza come
il testo. Era l'unico elemento producibile dal coach senza un limite di larghezza: il testo lungo
aveva `overflow-wrap`, il codice il suo scorrimento, la tabella niente. Tagliare e basta avrebbe
nascosto il sintomo lasciando la tabella illeggibile, quindi ha un riquadro suo con lo scorrimento
dentro (`display: block`, che è l'unico modo di darne uno a una tabella).

### I test

`ThePaceIsGivenNotDerivedTest` costruisce la gara riferita — 5,0 km, 25:55 trascorsi, 289 s/km — e
legge il blocco che sarebbe arrivato al modello, invece di cercare una frase nel sorgente.
`TickedSessionsCountTest` e le due aggiunte a `FixedZoomTest` sono letture del sorgente, e lo dicono:
quello che difendono è una proprietà del testo e del foglio di stile. Tutti e tre verificati con una
mutazione per difetto — rimesso `Duration`, tolto il `clip` dalla radice, riportata la query su
`activities`.

---

## 2026-09-12 (7) — Il passo, terza volta: la coppia divisibile era una terza

**Riferito:** *"Non ci siamo"*, con la stessa frase di prima — <i>"un buon passo medio di 5:11
min/km"</i> — e poi: *"Hai rotto qualcosa recentemente perché fino a pochi giorni fa non commetteva
questi errori."*

**Il deploy era live.** `d39a4ea` è andato in produzione alle 21:03:45 UTC e lo screenshot è delle
21:07 UTC, con il commento generato alle 23:07 locali. La correzione era arrivata e non è bastata.
Detto per intero, perché la conclusione che ne segue non è "scriviamolo più forte".

**Sulla regressione: cercata e non trovata.** La riga che stampa `durationMin` nell'elenco
settimanale risale a `cb141fa`, primo settembre; il conteggio a giornate a `f6eb512`, tre settembre,
ed era una richiesta esplicita. Nessuna delle due è di questi giorni. Quello che è cambiato di
recente in quel file sono i prompt, e un prompt che cambia può far cambiare risposta a parità di
difetto — ma il difetto era già lì.

### La terza coppia

Le prime due volte avevo tolto la divisione da due posti: il blocco della seduta (`appendSession`) e
la riga `recorded` del piano. Ce n'era un **terzo**, ed è il più esposto di tutti:
`appendThisWeek` stampa ogni allenamento dei sette giorni come

```
- TODAY: running "Gara 5 km", 5.0 km, 26 min
```

Una distanza e una durata, **senza passo**, per ogni riga e su **ogni scheda** — non solo su quella
del carico. 26 ÷ 5,0 = 5:12.

**E la lezione, che è la stessa del difetto delle coppie di discipline.** Le prime due correzioni
erano *richieste* al modello: il passo scritto di fianco, poi il divieto di ricalcolarlo. Nessuna
delle due ha tenuto, perché finché una coppia divisibile esiste da qualche parte la divisione resta
una strada aperta. Quindi il passo arriva fin lì **dal database**: `HistoryRow` porta ora
`avg_pace_s_km` come una colonna in più, presa nella UNION dello storico (con `NULL::numeric` sul
ramo della palestra, che un passo non ce l'ha). Non c'è più nessun posto, in tutto il prompt, con una
distanza e una durata senza la risposta giusta di fianco.

I minuti restano — dicono quanto è durata, che il passo non dice — e si chiamano `elapsed`.

### La frase che si contraddiceva

*"Hai completato 3 delle 3 sessioni di corsa... e hai ancora 5.5 km di corsa da coprire."*

Tutte e due le metà sono vere: tre corse corte fanno tre sedute e non quindici chilometri. Ma i
contatori stampavano **due righe per la corsa** — `3.0 of 3.0 sessions` e `9.5 of 15.0 km` — e niente
diceva che sono due misure della stessa disciplina. Il modello le ha messe in una frase e il
risultato legge come un'assurdità.

Quali discipline compaiano due volte si conta in Java e si dichiara, con l'esempio: *meeting one and
missing the other is NOT a contradiction*. Chiedere al modello di accorgersi che due righe parlano
della stessa cosa è chiedergli di dedurre, che in quella classe non gli si chiede mai.

### Il test, e perché è stato riscritto

La prima versione leggeva il sorgente, e **passava anche dopo aver disattivato la riga che stampa il
passo**: la stringa restava nel file. È esattamente la trappola scritta in cima a quella classe —
*"due correzioni di fila sono andate in produzione senza correggere niente perché i test leggevano il
sorgente invece di eseguirlo"* — e ci sono ricascato nello stesso turno in cui la stavo correggendo.

`appendThisWeek` è ora package-private per la stessa ragione per cui lo sono `appendNotes` e
`appendWhatWasTrained`, e il test costruisce lo storico con dentro la gara riferita — 5,0 km, 26
minuti trascorsi, 289 s/km — e legge quello che uscirebbe. Verificato che morda: disattivata la riga,
fallisce nominando il passo mancante.

Generazione `g8` → **`g9`**.

### Quello che non sono riuscito a stabilire

La riga diceva ancora *"2 sedute di Camminata"*. La correzione di ieri — che conta anche le sedute
spuntate a mano sull'agenda — era in produzione, quindi per il database non risulta né
un'attività di camminata né una seduta programmata spuntata in questa settimana. Se la camminata è
stata fatta ma non registrata né spuntata, l'applicazione non ha modo di saperlo e la riga è
corretta. Non l'ho toccata: serve sapere in che giorno, per distinguere il "non risulta" dal
"risulta e non viene contato", e sono due difetti diversi.

---

## 2026-09-12 (8) — Le modifiche agli obiettivi non sono retroattive

**Riferito:** *"Oggi ho cambiato i miei obiettivi durante la pianificazione della settimana prossima,
aumentando a 3 sedute di camminata, e lui lo ha applicato anche alla settimana passata seppure quella
era pianificata con due camminate. Le modifiche agli obiettivi non devono essere retroattive."*

**E spiega un numero che era rimasto senza spiegazione.** Ieri la riga diceva *"mancano 2 sedute di
Camminata"* dove l'atleta ne vedeva al massimo una, e io avevo chiuso quel punto dicendo che per il
database non risultava nessuna camminata. Risultava: il bersaglio era passato da 2 a 3, e 3 − 1 = 2 è
aritmetica giusta su una premessa sbagliata. La correzione di ieri — contare anche le sedute spuntate
a mano — resta giusta, ma non era quella che serviva qui.

**Il meccanismo.** `user_disciplines` tiene un valore solo per disciplina, quello di adesso, e la
percentuale della settimana e la riga di ciò che manca ci giudicavano contro la settimana **in
corso**. Cambiare un bersaglio di mercoledì riscriveva quindi il lunedì.

### Lo scatto, e perché solo al cambio

`week_targets` tiene i bersagli in vigore all'inizio di una settimana, e si scrive **solo nel momento
in cui cambiano**, con i valori di *prima*. Nessuna riga per una settimana significa che in quella
settimana nessuno ha toccato niente, e allora i valori correnti *sono* quelli con cui è stata
pianificata. Chi non cambia mai i suoi obiettivi — quasi tutti — non si porta dietro nemmeno una
riga, e una tabella vuota è lo stato sano.

Tre dettagli che decidono se funziona:

- **Lo scatto si prende prima della DELETE.** `replaceAll` cancella e reinserisce: dopo la
  cancellazione i valori di prima non esistono più da nessuna parte.
- **Solo un numero davvero diverso lo fa scattare.** La pagina obiettivi e il modulo della settimana
  risalvano l'elenco intero a ogni salvataggio; se un risalvataggio innocuo scrivesse lo scatto,
  fisserebbe la settimana sui valori correnti e il cambio *vero* che arriva dopo non verrebbe più
  registrato — il difetto tornerebbe, con una tabella in più. Il confronto è sui due numeri, e le
  distanze per valore: 15 e 15.00 sono lo stesso bersaglio.
- **Una volta sola per settimana.** Il secondo ripensamento trova lo scatto già lì e non lo tocca: i
  bersagli di una settimana sono quelli del suo lunedì, non quelli dell'ultima volta che qualcuno ci
  ha ripensato dentro.

### Chi legge lo scatto, e chi no

Due soli: la percentuale della home e la riga di ciò che manca. Sono gli unici che **giudicano una
settimana già cominciata**. Il modulo, la scheda in palestra, la settimana da proporre e il contesto
del coach vogliono sapere cosa l'atleta allena *adesso*, e per loro il valore corrente è quello
giusto — un obiettivo alzato oggi deve valere da domani, che è esattamente il senso della richiesta.

Da qui i due metodi distinti, `getDisciplines` e `disciplinesForWeek`: un metodo solo che facesse la
cosa giusta per il giudizio farebbe quella sbagliata per la pianificazione.

### Quello che si è deciso sul reset

`week_targets` viene **cancellata** da un reset dell'account, mentre `user_disciplines` resta. Non è
un'incoerenza: le discipline sono una preferenza — chi ricomincia la stagione vuole uno storico
vuoto, non reinserire la propria altezza — e questi sono una fotografia di allenamenti che dopo il
reset non esistono più. Tenerli farebbe giudicare la prima settimana dopo il reset contro i numeri di
un atleta che ha appena azzerato tutto. Trovato da `AccountResetTest`, che cammina lo schema e chiede
per ogni tabella nuova di decidere fra le due cose.

### Le settimane passate oltre quella in corso

Non si congelano, e non serve: nessuna parte dell'applicazione le giudica contro un bersaglio — il
grafico del volume mostra quantità assolute. Se un giorno qualcosa le giudicherà, questa tabella è già
la forma giusta per farlo, ma scriverci dentro settimane che nessuno guarda sarebbe stato lavoro per
niente.

---

## 2026-09-12 (9) — Una lettura superata non si presenta come quella di adesso

**Riferito:** *"Corinna ha parlare di 5:11 a km e dire che mancano due sessioni di camminata questa
settimana."*

**Aveva ragione su cosa leggeva, e quello che leggeva non era più quello che l'applicazione
pensava.** Il commento sullo schermo era datato **23:07**. Nel frattempo:

| ora | cosa |
|---|---|
| 23:03 | deploy `g8` — la durata si chiama tempo trascorso, divieto di dividere |
| **23:07** | **il commento che era ancora sullo schermo**, generato su `g8` |
| 23:17 | deploy `g9` — il passo arriva dal database |
| 23:41 | deploy — gli obiettivi non sono retroattivi, cioè il "2 sedute di camminata" |
| 23:51 | lo screenshot, che mostra ancora quello delle 23:07 |

Sopra la frase c'era *"Hybrx sta guardando…"* — il rifacimento era partito — e sotto la frase vecchia
a grandezza naturale, con la sua ora esatta all'angolo. Tre correzioni in produzione una dopo
l'altra e l'atleta che rilegge la stessa cosa: è un'ora persa da tutte e due le parti, e non per un
difetto di calcolo.

**Il punto che lo rende un difetto e non un'attesa.** Il rifacimento parte <em>proprio perché</em> i
fatti o la generazione del prompt sono cambiati. Nel momento in cui quella riga grigia compare,
l'applicazione **sa già** che la frase sotto è superata. Mostrarla come se fosse quella di adesso è
l'unica cosa che non doveva fare.

**Segnata, non nascosta.** Due frasi invece di una — *"sta guardando"* quando sotto non c'è niente,
*"sta rifacendo questa lettura, qui sotto c'è quella di prima"* quando c'è — e il testo vecchio
attenuato al cinquanta per cento. Non tolto: se la chiamata fallisce, una lettura vecchia e
dichiarata tale è meglio di uno spazio vuoto, ed è ancora l'ultima cosa che il coach ha detto.
Attenuata e non sbarrata per la stessa ragione.

Un solo segnale visivo oltre alle parole: la riga sopra dice già a parole cosa sta succedendo, e
sovrapporle un secondo indicatore sarebbe rumore.

**Un test ripuntato.** `DashboardBoxesTest.longCommentsFold` fissava alla lettera
`${boxAdvice.isLong()} ? ' advice-fold' : ''`, e la ternaria è finita dentro le graffe per affiancare
la classe nuova. Ripuntato su un pattern: quello che difende è che sia la lunghezza a decidere la
piega, non dove stiano le parentesi.

---

## 2026-09-13 — Il 500 che teneva fermo il commento, ed era mio

**Riferito:** *"Male male"*, con il commento ancora datato **23:07** alle 00:38 — un'ora e mezza dopo,
e dopo tre correzioni spedite.

**La causa, e non è un'ipotesi: `POST /dashboard/comment/load` rispondeva 500 a ogni richiesta.**
Preso dai log di produzione, non dedotto:

```
22:37:47  POST /dashboard/comment/load        500
22:37:50  POST /dashboard/comment/last_session 500
22:38:07  POST /dashboard/comment/load        500
```

```
BadSqlGrammarException: bad SQL grammar [SELECT kind, id, started_at, label, sport,
distance_km, duration_min, sets_done, sets_total, in_progress FROM ( … ) history …]
```

**L'ho rotto io, alle 23:17.** Per portare il passo fino al prompt avevo aggiunto `pace_s_km` alle
due metà della UNION dello storico e dimenticato la **SELECT esterna**, che elenca le colonne una per
una invece di usare `*`. La colonna non usciva dalla sottoquery, il mapper la chiedeva, e ogni lettura
dello storico moriva.

**E il 500 era invisibile.** HTMX non sostituisce il frammento su una risposta non-2xx: nessun errore
a schermo, nessun testo nuovo, la riga *"sta rifacendo"* per sempre e sotto il commento delle 23:07.
Da fuori era indistinguibile da "le correzioni non funzionano" — che è esattamente quello che
sembrava, e per un'ora e mezza ho spedito correzioni che non potevano arrivare.

Va detto senza attenuanti: *"Hai rotto qualcosa recentemente"* era giusto. Non era la regressione che
avevo cercato — quelle date le avevo controllate ed erano vecchie — era una nuova, mia, arrivata
mentre cercavo l'altra.

**Perché la suite non l'ha vista.** Nessun test esegue SQL: non c'è un database. Una query
sintatticamente valida che nomina una colonna inesistente passa millesettecento test e fallisce solo
davanti all'atleta. È un buco strutturale e questa è la prima volta che costa.

`MappedColumnsExistTest` non esegue niente neanche lui, ma confronta le due liste che devono
corrispondere: i nomi che `toRow` chiede a un `ResultSet` e i nomi che la SELECT esterna produce.
Verificato che morda: tolta di nuovo la colonna, fallisce nominandola — *"Colonne lette e non
prodotte: [pace_s_km]"*.

**Quello che resta da fare, e va scritto perché è più grande di questo difetto.** Le query JDBC di
questo progetto non sono eseguite da nessun test. Quella appena aggiunta copre una forma di errore -
la colonna che il mapper chiede e la SELECT non produce - e non copre le altre: un tipo sbagliato, un
nome di tabella cambiato da una migrazione, un `AT TIME ZONE` dimenticato. La risposta giusta è un
database nei test (Testcontainers) e questa voce esiste anche per dire che non c'è.

---

## 2026-09-13 (2) — Audit dei prompt: una forma sola di difetto, in quattro posti

**Chiesto:** *"Controlla tutti i prompt e le logiche di comunicazione tra tutte le varie sezioni,
individua incongruenze o conflitti, verificane le cause e sostituisci alla radice. Valuta e consiglia
una riscrittura totale perché mi sembra si stiano sporcando troppo a forza di rimaneggiarle."*

### Il difetto è uno solo, e si è ripresentato quattro volte

Ogni difetto riferito in due giorni ha la stessa forma: **un dato con due significati, o una regola
scritta in due posti, e la disambiguazione che vive lontano da dove il dato viene letto.** Non sono
quattro bug, è quattro volte lo stesso.

| riferito | il dato o la regola | i due posti | chi vinceva |
|---|---|---|---|
| *"ha corso a 5:11 invece di 4:49"* | il passo | il passo calcolato, **e** tre coppie distanza/durata da cui si ricava | la divisione |
| *"non considera l'insieme a"* | l'appaiamento | fra i fatti sull'atleta, ma **non** fra "THE RULES" | le regole |
| *"la domanda finale solo sotto l'anello"* | il permesso di chiedere | regola 8c condivisa *"one question, at the end"* **e** blocco per-scheda *"do not ask"* | la regola condivisa |
| *"conteggia le sedute di settimana prossima"* | `weekAhead()` | arriva a domenica **prossima**, e "a filtrare pensa chi legge" — un lettore filtrava, l'altro no | chi non filtrava |

**L'ultimo è il più istruttivo:** il javadoc di `weekAhead()` dichiara l'ambiguità per iscritto —
*"Which week each of these sessions belongs to is decided by whoever reads the list"* — e nomina
`appendPlanCoverage` come il lettore che filtra. Gli altri tre lettori non li nomina, e uno dei tre
era quello sotto l'anello.

### Le cause, verificate

1. **Il prompt è assemblato da ventuno blocchi indipendenti**, scritti in momenti diversi per
   rispondere a segnalazioni diverse, e **niente li confronta fra loro**. `DashboardCommentService`
   ha 2400 righe e quarantaquattro frasi imperative in maiuscolo; "la settimana" compare in
   cinquantacinque punti, le note in cinquantadue.
2. **Il prompt non ha un proprietario per argomento.** Nessuna riga dice "il passo si dichiara qui e
   in nessun altro posto". Quindi ogni correzione aggiunge una frase invece di spostare un fatto, e
   la frase nuova può contraddirne una vecchia senza che nulla se ne accorga.
3. **Le liste attraversano i confini di dominio senza etichetta.** `weekAhead()` porta due settimane,
   i contatori portano due unità per la stessa disciplina, `HistoryRow` portava distanza e durata ma
   non il passo. Ogni volta il significato è nel nome del metodo o in un javadoc, mai nel dato.
4. **Le query JDBC non sono eseguite da nessun test** — e questo ha già prodotto un 500 in
   produzione (voce precedente).

### Sostituito alla radice, in questo commit

- **Regola 8c** non concede più niente: dice che il permesso di chiedere lo decide *solo* il blocco
  della scheda, e nomina il difetto che l'ha resa necessaria. Prima finiva con *"One question, at the
  end of your sentence"*, valida per tutte le schede mentre quattro avevano il divieto.
- **Le sedute prenotate si dividono in due elenchi**, calcolati in Java, e quello di là porta il
  divieto addosso: *"NOT PART OF THIS WEEK AND NOTHING HERE IS OWED NOW"*, con le parole uscite nel
  report (*"by today"*, *"to complete the week"*).
- **La stessa divisione nello strumento della chat.** `getPlannedTraining` restituiva `upcoming`, un
  elenco solo per due settimane: adesso `openThisWeek` e `bookedNextWeekNotOwedYet`. Lì non era
  ancora successo niente — è lo stesso elenco, e aspettare che succeda non era una decisione.
- **`addTickedByHand` aveva solo l'estremo inferiore**, difetto mio di ieri: una seduta di settimana
  prossima già spuntata avrebbe contato in questa.

Generazione `g9` → **`g10`**.

### La raccomandazione, e non è una riscrittura totale

**Riscrivere tutto non risolverebbe niente**, e questa è la parte da leggere con attenzione. Il
codice non è confuso: ogni blocco è corretto, commentato, e sa perché esiste. Quello che manca non è
ordine, è un **invariante**. Una riscrittura produrrebbe ventuno blocchi nuovi con lo stesso difetto
strutturale, perché il difetto non sta nella forma dei blocchi ma nel fatto che nessuno li tiene in
riga — e si porterebbe via ogni riga di quei commenti, che sono l'unico posto dove è scritto perché
le cose sono come sono.

La proposta è invece un **cambio di struttura mirato**, in tre mosse, ognuna delle quali si può fare
da sola e si può fermare dopo:

1. **Un registro dei fatti, invece di frasi.** I blocchi non scrivono più testo: dichiarano fatti
   tipizzati (`Pace`, `WeekTarget`, `PlannedSession`, ciascuno con la sua unità e la sua settimana),
   e un solo componente li rende in testo. Un fatto dichiarato due volte con due valori diventa un
   errore di costruzione invece di una frase in più.
2. **Le finestre temporali nel tipo, non nel nome del metodo.** `weekAhead()` restituisce un elenco
   di date nude; deve restituire due liste distinte, o una lista di sedute che *portano dentro* a
   quale settimana appartengono. Allora dimenticarsi di filtrare non compila.
3. **Un database nei test.** È il buco che ha prodotto il 500, e nessuna delle due mosse sopra lo
   copre.

**Stima onesta:** la prima mossa è la più grossa — un paio di giornate, e tocca il file più delicato
dell'applicazione. La seconda è mezza giornata. La terza è indipendente e le vale entrambe.

**Cosa consiglio di fare per primo:** la **seconda**, perché è piccola, chiude la classe di difetto
che si è appena ripresentata per la quarta volta, e non richiede di decidere niente sul resto.
Nessuna di queste è stata avviata: l'atleta ha chiesto di attendere conferma per le modifiche
profonde, e questa voce è la proposta, non il lavoro.

---

## 2026-09-13 (3) — La settimana sta nel tipo (mossa 2 dell'audit)

Eseguita la seconda delle tre mosse proposte: *"le finestre temporali nel tipo, non nel nome del
metodo"*. Scelta per prima perché chiude una classe di difetto ripresentatasi quattro volte senza
chiedere di decidere niente sul resto.

**Cosa c'era.** `weekAhead()` restituiva una `List<PlannedSessionView>` che copriva da oggi alla
domenica della settimana **prossima** — orizzonte lungo di proposito — e il suo javadoc dichiarava
l'ambiguità per iscritto: *"Which week each of these sessions belongs to is decided by whoever reads
the list"*, nominando `appendPlanCoverage` come il lettore che filtra. I lettori erano quattro. Il
javadoc ne nominava uno.

**Cosa c'è adesso.** `OpenSessions`, con `thisWeek()` e `nextWeek()`. Da lì **non esce nessuna lista
che contenga tutte e due le settimane senza che chi la prende lo abbia chiesto**: `all()` esiste,
perché due lettori le vogliono davvero entrambe, ma ha un nome suo e si vede nel diff.

**La prova che valeva la pena: il compilatore ha trovato da solo i quattro lettori.** Cambiare il
tipo di ritorno ha prodotto quattro errori, uno per chiamante, e ciascuno ha dovuto dichiarare quale
settimana voleva:

| chiamante | cosa voleva | cosa ha dichiarato |
|---|---|---|
| `appendPlannedAhead` (sotto l'anello) | le due separate | `thisWeek()` e `nextWeek()` |
| `appendPlanCoverage` | solo questa — filtrava già a mano | `thisWeek()` |
| `getPlannedTraining` (chat) | le due separate | `thisWeek()` e `nextWeek()` |
| `PlanProposalService` | davvero entrambe, per non riproporle | `all()`, con il perché scritto |
| `scheduleContents` | entrambe, per aprire le schede citate | `all()`, con il perché scritto |

Nessuno di questi è stato cercato: sono comparsi come errori di compilazione. È esattamente la
differenza fra un'ambiguità dichiarata in un commento e una tolta dal tipo.

**Un test ripuntato, e la garanzia è più forte di prima.**
`CoachCoherenceTest.nextWeekDoesNotPayForThisWeek` fissava il filtro scritto a mano
(`!session.plannedOn().isAfter(endOfWeek)`) — cioè difendeva che qualcuno si fosse *ricordato* di
filtrare. Si ricordava un lettore su quattro. Adesso chiede che quel punto domandi `thisWeek()` per
nome, e vieta `all()` lì: dimenticarsi di dividere non compila più, e riaprire la strada sbagliata
fallisce il test.

**Le altre due mosse sono in `docs/BACKLOG.md`**, con il perché e cosa succede se non si fanno — non
in questo file, che è un registro di decisioni prese e non di lavoro da fare.

---

## 2026-09-13 (4) — Il coach ha due fonti, e una gli era vietata

**Riferito:** *"Le interazioni col coach AI sono troppo generiche… vogliamo più profondità, sennò è
inutile se dà consigli generici tipo «valuta di andare da un medico»"*, con accanto la risposta di un
modello piccolo che diceva: *"correre a 4:47/km dopo soli tre mesi a 36 anni… scendere sotto i 24
minuti sui 5 km è un traguardo che molti impiegano un anno o più a raggiungere."*

**La domanda posta era: riscrivere i prompt o alzare il limite di caratteri?** Il limite c'era, e non
l'avevo visto: `max-tokens=700` e `temperature=0.3` globali, che `OneShotCoach` — cioè chi scrive
tutti i commenti della home — non sovrascriveva. Ma **non era quello a produrre il generico**: la
risposta di Gemini sta in duecento parole e nei 700 token ci stava comoda.

Erano tre righe delle regole condivise, e la terza è quella che conta:

| regola | diceva | effetto |
|---|---|---|
| 2 | *"Exactly one recommendation"* | una lettura non poteva avere più di un punto |
| 3 | *"Three sentences at most, and no lists"* | e la scheda sotto l'anello ne chiedeva cinque **con** i punti |
| 1c | *"never from ones you assume are typical"* | il coach non poteva sapere cosa è normale |

**La 1c era il muro.** Un coach che può confrontare l'atleta soltanto con se stesso non ha modo di
dire se un risultato è notevole, non può avvertire di un rischio che quell'atleta non ha ancora
incontrato, e quel che gli resta è *"ascolta il tuo corpo"*. Non era pigrizia del modello: era una
regola.

**E la 3 era la quarta occorrenza di una forma già nota** — una regola condivisa che decide al posto
della sezione, e la sezione che perde. Identica alla 8c sulla domanda finale, corretta ieri. Adesso
la 3 cede il passo: *"THE SHAPE IS DECIDED BY THE SECTION, NOT HERE"*.

### I tre interventi

**1. I fatti che non aveva.** Il coach riceve ora l'**età di allenamento osservata** e la
**progressione su ogni distanza classica**: prima volta, migliore, ultima, e di quanto è migliorato.
Il meccanismo dei record esisteva già — accende una coccarda nello storico — ma un migliore da solo
non è una progressione: non dice di quanto né in quanto tempo, che sono le due cose da cui si capisce
se un tempo è notevole *per questa persona*. Esce così:

```
- OBSERVED training history: 96 day(s) … (about 3 month(s))
- running 5k: 4 attempt(s). First 29:02 on 2026-06-20; best 24:05 on 2026-09-12 — 297 second(s)
  faster than their first
```

**Osservata, non dichiarata**, e il prompt lo dice: chi importa tre anni di Strava ne ha tre, chi apre
l'account oggi ne ha zero anche se corre dal liceo. Presentarla come *"ti alleni da N giorni"*
sarebbe una nostra deduzione spacciata per fatto, e il coach la ripeterebbe all'atleta come tale.

**2. Le due fonti (regola 1d), e il confine.** Chiesto in questi termini: *"il coach dovrà sempre
commentare e consigliare basandosi su due cose: i dati dell'utente e tutto ciò che può apprendere
dalla conoscenza pubblica"*. I dati dicono **cosa** è successo; la conoscenza pubblica dice **cosa
significa**.

E il confine, che l'atleta ha posto subito dopo e con l'accento giusto — *"conoscenza pubblica cioè
dati generici reperibili online, MAI i dati di altri utenti iscritti all'applicazione, è
importantissimo"* — è scritto per esteso e senza scorciatoie: *non i tempi di un altro atleta, non una
media presa su di loro, non «altri utenti come te», non una classifica, **nemmeno in forma anonima,
nemmeno come numero**.* Dire solo "usa i suoi dati" non sarebbe bastato: una media su altri iscritti
non è il dato di nessuno in particolare, ed è esattamente la forma in cui il divieto verrebbe
aggirato senza accorgersene.

**La garanzia però non è la frase.** In due giorni se ne sono viste quattro scavalcate. Quella che
tiene è che i dati di un altro atleta **non entrino nel prompt**, perché ciò che non c'è non si può
citare. `OnlyThisAthleteReachesTheCoachTest` legge tutte le query di `ActivityQueryRepository` e
pretende che ognuna nomini `user_id`, controlla per nome le due letture nuove, e vieta qualunque
`JOIN users` nei repository — che è il modo in cui i numeri di qualcun altro finirebbero in un prompt
senza che nessuno lo voglia.

**3. La forma e lo spazio.** La scheda sotto l'anello dichiara la sua forma: verdetto, poi un
titoletto e due o tre **punti nominati** — etichetta in grassetto e spiegazione — e una riga di
chiusura, sulle duecento parole. Ogni punto ha un compito: uno dice cosa significano i suoi numeri,
uno il **meccanismo** dietro il consiglio (regola 1e, nuova), uno cosa fare o cosa guardare. *"Se ne
hai solo due, scrivine due: un terzo punto inventato per riempire la forma è la stessa imbottitura
che la regola 1b vieta."*

E `OneShotCoach` ha spazio e temperatura propri — **1500 token, 0.6** — invece del default globale,
che resta stretto perché lo usano i lettori di JSON: il pianificatore e i parser delle foto devono
essere fedeli a un numero, non creativi.

### Un quinto difetto della stessa forma, trovato per strada

Il coach ha scritto *"la settimana si chiude con 14.5 km di corsa"* mentre il prompt, in un altro
blocco, gli consegnava *"running: 9.5 of 15.0 km"*. Non ha letto il totale: **ha sommato a mano le
righe dei sette giorni**. È il passo ricavato dividendo, con i numeri scambiati di posto — e il
totale c'era già, ottanta righe più su, esattamente come il passo c'era già.

Non basta che il numero esista da qualche parte: **finché è ricavabile da quello che il modello ha
sotto gli occhi, ricavarlo resta una strada aperta.** Quindi il totale sta adesso attaccato alle
righe che lo compongono, e dice di essere lui il totale — con il motivo: le righe sono una finestra
mobile di sette giorni, i totali sono la settimana di calendario, e sommare le prime dà una terza
cifra che non è sullo schermo di nessuno.

Generazione `g9` → **`g11`**.

---

## 2026-09-13 (5) — Una settimana non è un debito, e un salto ha un motivo

**Riferito, e la spiegazione era migliore di qualunque cosa avrei scritto io:** *"Un allenamento
saltato va considerato per ciò che è, saltato, ma non necessariamente deve essere recuperato —
sennò nella sua logica, se salto tutti gli allenamenti, domenica mi direbbe di fare tre sedute di
palestra, sei km di camminata e venti di corsa per chiudere la settimana?"*

Con la logica di ieri la risposta era **sì**, ed è la conseguenza esatta di come era fatto il conto.

### Il quarto stato della settimana

`WeekPace` aveva tre stati e la domanda era sempre la stessa — *quello che manca ci sta nei giorni
che restano?* Se non ci stava, `BEHIND`, che invita a *"nominare cosa tagliare o accorciare"*.

Di mercoledì è il consiglio giusto. **Di domenica sera non c'è più niente da tagliare**: la
sottrazione non sa che giorno è, e su una sera sola produce una lista della spesa che nessuno può
fare e che un atleta volenteroso proverebbe a fare.

Quindi `CLOSING_SHORT`: la settimana chiude sotto il bersaglio, e questo è quello che è successo.
*"A MISSED SESSION IS MISSED, NOT OWED. It does not roll into tonight and it does not roll into next
week."* Il consiglio va speso sulla settimana che comincia domani, l'unica ancora aperta.

**La condizione è stretta apposta.** `daysLeft <= 1` da solo avrebbe tolto anche il caso legittimo:
una disciplina sola con un giorno davanti **ci sta**, ed è l'ultima occasione, non una causa persa.
Un test lo fissava già dal giorno in cui fu scritto — *"the last day still counts as a day"* — e
allargare la condizione l'avrebbe rotto, giustamente. Ora si separa sull'unica cosa che le distingue
davvero: se c'è ancora margine per trattare.

### Il box "perché hai saltato?"

**Chiesto:** *"quando si rileva la non esecuzione di un'attività pianificata, il giorno dopo deve
apparire un box che chiede perché hai saltato quell'allenamento"*, con cinque voci.

Ed è il pezzo che mancava perché la decisione di sopra sia una decisione e non una rinuncia: **senza
il motivo, l'unica cosa che si può fare di un buco è sottrarlo.** Con il motivo le risposte giuste
sono cinque e diverse — una gamba dolorante non si recupera, un imprevisto forse sì.

| voce | cosa fa |
|---|---|
| imprevisto | chiude la seduta, nessuna domanda: capita |
| **la faccio un altro giorno** | **la sposta e la lascia aperta** |
| mi sono infortunato | *"cosa ti sei fatto?"* → nota |
| ho deciso di non farlo | *"perché?"* → nota |
| altro | testo libero → nota |

**Spostare non è saltare**, ed è l'unico ramo che non chiude la seduta. Contarla come mancata direbbe
che è andata perduta una seduta che l'atleta ha semplicemente rimandato — il contrario di quello che
ha appena dichiarato scegliendo quella voce. Il vincolo in migrazione dice la stessa cosa: `MOVED`
non è fra i valori ammessi di `skip_reason`, così il database non può contenere una riga che si
contraddice.

**Il testo libero diventa una nota dell'atleta** (`SELF_REPORT`), non una colonna. È lì che il coach
le legge già, ed è lì che invecchiano e vengono rimesse in discussione dopo qualche mese: *"mi sono
fatto male al ginocchio"* deve comportarsi come ogni altra cosa che l'atleta racconta di sé, non come
un'etichetta su una riga di calendario. La nota porta con sé la disciplina e il giorno, o fra un mese
sarebbe una frase senza appiglio.

**Una domanda alla volta**, la più vecchia. Tre schede aperte insieme sono un modulo, e un modulo lo
si chiude senza leggerlo; una domanda sola si risponde. Le altre tornano domani.

**Niente JavaScript per aprire le risposte**: ogni voce è un `<details>`, e con gli script spenti la
scheda funziona lo stesso. I margini sui figli e non `gap`, perché il contenuto di un `details` vive
in una scatola anonima e `gap` separa solo il riassunto dal contenuto — trappola già scritta in
`CLAUDE.md`.

### Quello che deliberatamente non fa

Non c'è un "lascia stare". Una voce che chiude la scheda senza dire niente lascerebbe la seduta
mancante, quindi la scheda tornerebbe domani identica: un pulsante che promette di far sparire
qualcosa e non lo fa è peggio della sua assenza. La risposta più comune — *"imprevisto"* — è un tocco
solo.

E non decide da sé che un infortunio annulla il bersaglio: scrive la nota, e le note il coach le
legge già con la regola che *"un bersaglio che l'atleta si è dato non è un impegno che il suo corpo
può ancora mantenere"*.

Generazione `g11` → **`g12`**, che è anche il refresh forzato di tutte le letture conservate.

---

## 2026-09-13 (6) — La pagina che si fermava a metà, con stato 200

**Riferito:** *"È buggato, non carica allenamenti, non aggiorna consigli"*, con il commento fermo
alle 03:50 e la scheda nuova che si interrompeva dopo il titolo.

**Sembravano tre difetti e ne era uno solo.** Dai log, e non per deduzione: `GET /dashboard`
rispondeva **200**, e non c'era **nessun** `POST /dashboard/comment/load`. La pagina non falliva: si
fermava a metà.

Nel frammento nuovo il nome della disciplina era scritto come un `#{...}` **annidato dentro gli
argomenti di un altro `#{...}`**, che non è un'espressione valida. Thymeleaf smette di rendere lì
dove la incontra, e da lì in giù non esce più niente — compreso lo script in fondo al layout. Senza
HTMX nessuna scheda si aggiorna, nessun commento si rigenera, e il tutto si presenta come un difetto
del coach.

**È la forma di guasto peggiore disponibile:** nessun errore a schermo, stato 200 nei log, e tre
sintomi che sembrano tre bug diversi. Costato una mattina, e per gran parte di essa la conclusione
naturale era che le correzioni ai prompt non funzionassero.

### Perché nessun test l'ha visto

`MessageKeyTest` cammina i template e controlla che ogni chiave esista: qui passava, perché **le
chiavi c'erano tutte**. Non era una chiave mancante, era un'espressione non valida — e l'unica cosa
che la trova è **rendere il frammento**.

L'infrastruttura per farlo esisteva già in due test (`UnbornPlanTest`, `AppInstallTest`) e questo
frammento non la usava. Adesso `WhyDidYouSkipItTest` lo rende con i testi veri e verifica che arrivi
**intero**: la riga subito dopo il titolo — quella su cui si interrompeva — e tutte e cinque le
risposte. Verificato che morda: rimesso l'annidamento, fallisce.

E ha trovato subito un **secondo** errore nello stesso frammento, che il rendering rivela e la lettura
no: `messageSuffix()` non esiste su `PlannedSessionView`, che chiama quel metodo `sportSuffix()`.

### Una trappola vecchia, alla quarta occorrenza

Correggere questo ha rotto `MessageKeyTest`, e in un modo istruttivo: il commento che spiega
*perché* non si annida un `#{...}` dentro un altro deve, per forza, contenere due `#{...}`. Il test
li leggeva come chiavi ed estraeva `"..."`.

È la trappola già scritta in `CLAUDE.md` — *"un'analisi testuale ingenua inciampa nei commenti"* — ed
è la quarta volta. Il test adesso toglie i commenti prima di cercare le chiavi, come fanno già gli
altri tre che ci erano cascati.

**`CLAUDE.md` ha una voce nuova** per l'annidamento, perché la cosa che costa non è l'errore ma il
modo in cui si manifesta: chi lo rifà non cercherà un problema di template, cercherà un problema di
HTMX o del coach.

---

## 2026-09-13 (7) — L'indolenzimento non è un'abitudine, ed era copiato dall'esempio

**Riferito:** *"Dovrebbe capire che l'indolenzimento è dovuto all'allenamento se ieri ho fatto una
gara di corsa (o palestra o altro)."* Il giorno dopo una gara di 5 km era comparsa, fra le note
marcate **OSSERVATO**, la frase *"tende a riferire indolenzimento alle gambe"*.

**Ha ragione due volte.** Le gambe dopo una gara fanno male a chiunque: è quello che quella seduta fa
alle gambe, non una debolezza di questa persona. E una nota di lungo periodo la trasforma in un
**tratto** che il coach si porta dietro per mesi — è la stessa cosa che rende preziose le note vere e
dannose quelle sbagliate.

**Ma la causa era peggiore di così.** `HabitEvidence` raccoglie l'aderenza alle sedute e l'andamento
dei chilometri, e **nient'altro**: nell'evidenza passata al modello non c'era **una sola riga**
sull'indolenzimento. Quella frase veniva dall'**esempio scritto nel prompt**, che ne conteneva una
quasi identica:

```
Fact: "The athlete reported soreness in the calves on 9 of the 21 days they checked in…"
   -> "riferisce spesso indolenzimento ai polpacci".
```

Il modello non ha dedotto male: **ha copiato**. È una cosa da tenere a mente ogni volta che si scrive
un esempio in un prompt — un esempio non insegna una forma, offre una frase.

### Cosa si è fatto

- **L'esempio non c'è più.** Era l'unica sorgente possibile di quella nota.
- **Una regola al suo posto**, con il motivo: *"SORENESS AFTER TRAINING IS NOT A HABIT, IT IS
  PHYSIOLOGY"* — e il divieto di scrivere di un sintomo se nessuna riga dell'evidenza lo nomina.
- **Una guardia in Java**, `claimsSymptom(...)`, della stessa forma di `claimsSkipping(...)` — che
  esiste per un difetto arrivato esattamente allo stesso modo, e per la stessa ragione: togliere un
  esempio è una richiesta, e in questa sessione di richieste scavalcate se ne sono viste cinque.

**`coversSymptoms()` oggi è sempre falso, ed è voluto.** Finché nessuno raccoglie i giorni in cui
l'atleta ha riferito un dolore, non c'è niente su cui fondare un'osservazione che ne parli: quindi
ogni nota su un sintomo viene rifiutata, con la sua riga di log. Un metodo che restituisce una
costante è di solito codice morto; questo è il punto unico da cambiare il giorno in cui quei giorni
verranno raccolti davvero — e allora la guardia si aprirà da sola, restando la regola nel prompt.

### Rifiutata, non riscritta

Come per le altre guardie di questo lavoro notturno: una nota di lungo periodo sbagliata costa mesi
di consigli costruiti su di essa, e ripararla vorrebbe dire indovinare cosa l'atleta avrebbe detto.

### E il box "perché hai saltato?", rifinito

*"Metti data, tipo logo e tipo di allenamento (esempio: corsa 06/09 5 km)."* La riga che dice di
quale seduta si tratta ora porta l'icona della disciplina, il nome, il giorno e **la quantità
prevista** — che è la cosa che distingue due corse della stessa settimana. La quantità è quella
pianificata: la seduta non è avvenuta, quindi non c'è nessun "fatto" da mostrare.

E la prima voce si allinea alle altre quattro. Era un `.btn` — centrata, maiuscoletto, larga quanto
la scheda — mentre le altre sono `<summary>` allineate a sinistra: a colpo d'occhio leggeva come
l'azione principale della scheda invece che come la prima delle cinque risposte.

---

## 2026-09-13 (8) — Una data è un dato, non una frase dentro una nota

**Riferito con due parole:** *«la gara era ieri!»*

Il giorno **dopo** una gara di 5 km il coach aveva scritto *«con la gara di 5 km in arrivo, è
fondamentale accumulare più chilometri per arrivare in ottime condizioni»*. Non aveva sbagliato a
leggere: leggeva una nota dell'atleta — *«oggi ho una gara da 5 km e voglio stare sui 5:10 di
passo»* — scritta due giorni prima.

**Il difetto è la forma del dato, non il prompt.** Una frase con dentro «oggi» è vera un giorno
solo. Le note non scadono: restano lì e vengono rilette ogni mattina come se fossero di quella
mattina. Qualsiasi regola in più («controlla se è passato») avrebbe chiesto al modello di ricavare
una differenza fra due date — che è il conto che sbaglia più spesso, e la cosa che in questo
progetto è già scritta come regola della casa: *non far ricavare un numero al modello*.

Quindi la correzione non è un divieto, è un dato al posto di una frase.

### Che cosa è stato aggiunto

`athlete_events` (migrazione `V77`): un giorno, un tipo, un titolo, una nota facoltativa. **Nessuna
ora** — «la gara è il 12 ottobre» è come la gente scrive una data importante, e un orario
predefinito sarebbe un orario che nessuno ha scelto.

Il tipo è un enum di cinque valori e non una casella di testo, perché cambia cosa se ne fa il coach:
i giorni prima di una gara si scaricano, quelli prima di un intervento no; un rientro riparte dal
basso, una gara guarda avanti con freschezza. Quel paragrafo è nel prompt, accanto alle righe.

Sulla home, sotto «inserisci attività manualmente» — chiesto proprio lì: *«aggiungi un box sotto a
"aggiungi allenamento manualmente" chiamato "aggiungi una gara o un evento" che apre calendario e
permette di memorizzare la data precisa per un evento importante»*. Stesso `<details>` del riquadro
sopra, per la stessa ragione per cui quello è fatto così: si apre dov'è, non serve una pagina nuova
e non serve una riga di JavaScript. Due comandi vicini che si comportano in modo diverso sono due
comandi da imparare invece di uno.

### Il verso del tempo è scritto in lettere

`AthleteEventService.forThePrompt` non restituisce oggetti: restituisce righe già fatte.

```
- RACE "Gara 5 km" on 2026-09-12 — ALREADY HAPPENED, 1 day(s) ago
- RACE "Mezza di Verona" on 2026-10-12 — UPCOMING, in 29 day(s)
```

Dare la data e lasciare che sia il modello a stabilire se è passata è **esattamente** il passaggio
in cui la gara di ieri è diventata quella in arrivo. Il conto lo fa Java, e `ALREADY HAPPENED` sta
davanti a tutto il resto.

Lo stesso vale sulla pagina: `AthleteEventView` porta `daysAway` col segno, e il foglio sceglie fra
tre frasi già scritte — *oggi*, *fra N giorni*, *N giorni fa*. «Fra 23 giorni» e «23 giorni fa» sono
la stessa sottrazione con il segno opposto, ed è il segno la cosa che si era persa.

### E il coach si propone di segnarla

*«Se l'utente scrive in chat o da qualsiasi altra parte un evento particolare pianificato, il coach
deve proporsi di aggiungerlo al calendario o chiedergli se vuole aggiungerlo lui.»*

Nuovo strumento `proposeAthleteEvent`, con lo **stesso contratto proponi-conferma** di tutto il
resto: prepara, mostra il riassunto, e la riga la scrive `confirmPendingChange` dopo un sì
dell'atleta. Non è prudenza generica — una data che l'atleta non ha confermato è una data che il
modello ha dedotto, e una gara dedotta cambia la settimana di qualcuno.

Due limiti, in Java e non nel prompt:

- **il passato non si propone.** Una data già trascorsa raccontata a voce è un ricordo, non un
  appuntamento;
- **la finestra in avanti è la stessa della home** (`DAYS_AHEAD`, sei mesi), ed è una costante sola.
  Due numeri per la stessa finestra sono due numeri che un giorno divergono, e il giorno in cui
  divergono il coach propone una gara che la home non mostrerebbe.

Dove il coach non ha strumenti — la frase sotto l'anello, le schede — il prompt gli dice l'altra
metà: se l'atleta nomina una gara e fra le righe non c'è, **non sa quando è**, lo dice invece di
indovinare, e gli suggerisce di segnarla.

### Quello che non è stato fatto

Le note già scritte non vengono lette per estrarne date. Sarebbe una passata di modello su tutto lo
storico di ogni atleta per ricavare appuntamenti che nessuno ha confermato, cioè il difetto di
partenza a rovescio: date dedotte invece di date lette male. Chi ha una gara segnata la segna, o
gliela propone il coach la prossima volta che ne parla.

`ADVICE_GENERATION` sale a **g13**: il prompt cambia, nessun fatto si muove, quindi senza lo scatto
le frasi già scritte sarebbero rimaste combacianti e chi una data l'ha segnata non avrebbe visto
cambiare niente.

### Due test che hanno morso mentre si scriveva questo

`ConfirmDialogTest` ha trovato il modulo che toglie una data **senza** `data-confirm`: cancellava al
primo tocco. Aggiunto, con la domanda che nomina la gara — «sei sicuro di voler togliere «Mezza di
Verona» dal calendario?» — come vuole la regola che ogni conferma nomini il suo oggetto.

E `ThePaceIsGivenNotDerivedTest.theGenerationWasRaised` fissava la stringa `g12`: falliva al primo
scatto successivo, su una modifica che con il passo non c'entrava niente. **Un test che si rompe da
solo è un test che si aggiusta cancellandolo**, ed è il modo in cui una regola scritta una volta
sparisce. Riscritto per leggere il numero e chiedere che sia *almeno* 12 — da lì in avanti sale e
basta.

---

## 2026-09-13 (9) — La striscia dice dove sta la gara, e il commento sotto se ne va

Quattro richieste guardando la home, tutte sulla stessa carta.

### «Rendi evidente dove ho fissato un evento»

Le date segnate esistevano da un'ora e si vedevano in un posto solo: il riquadro in fondo che le
elenca. Ma una gara di domenica cambia il mercoledì, e la striscia della settimana — che è la prima
cosa che si guarda aprendo l'applicazione — non aveva modo di dirlo: sette colonne tutte uguali.

Adesso la colonna che porta una data segnata si accende, e così fa la casella del mese
(*«anche lì evidenzia dove ho fissato un evento»*).

**Il secondo colore del marchio, non l'accento.** Il rosa qui dentro vuol dire *allenamento*: è la
spunta, il bordo del giorno fatto, il riempimento della casella occupata, il numero delle sedute. Una
data segnata è un'altra famiglia di cose — non è una seduta e non si spunta — e darle lo stesso rosa
la farebbe leggere come una seduta in più. È la stessa divisione che le icone fanno già altrove.

**Composto nel controller, non nel servizio.** `PlannedSessionService` legge le sedute; le date
segnate sono un'altra tabella, che la home ha già letto per il suo riquadro. Farle rileggere lì
dentro sarebbe stata una seconda interrogazione per un contorno colorato, e avrebbe legato l'agenda
al calendario in un punto in cui non hanno niente da dirsi. Quindi `withEvents(...)` sta sui due DTO
e le compone chi possiede tutte e due. Sulla home la lettura è **una sola** e serve tre cose: il
riquadro, le colonne e il promemoria.

### Il collegamento rapido al mese

*«Vicino alla settimana di allenamento metti un collegamento rapido al calendario del mese.»* In
cima alla carta, e punta all'ancora della griglia e non alla cima della pagina dell'agenda: un
collegamento che scarica una pagina e la lascia scorrere dall'inizio è un collegamento a cui bisogna
credere.

E la carta si chiamava *«In programma oggi»*, che aveva smesso di essere vero: dentro ci sono sette
colonne di settimana, la prossima seduta e adesso la prossima data segnata. Rinominata
**«Programma settimanale»** guardandola.

### La frase cancellata con una croce

*«Elimina il commento sotto al calendario e sostituiscilo col reminder del prossimo evento
salvato… l'utente vede già cosa manca e cosa no.»*

La frase era *«per completare la settimana manca ancora: 5,5 km di Corsa, 1 seduta di Camminata,
1 seduta di Palestra»*, ed è la stessa cosa detta due volte: le sette colonne sopra portano già la
spunta, la croce, la disciplina e i chilometri previsti di ogni giorno. Quella riga li rileggeva e
li risommava in prosa — lo stesso contenuto nella forma che si legge più lentamente, sotto la forma
che si legge senza leggere.

Al suo posto va la cosa che le colonne **non possono** dire: quanto manca alla prossima data
segnata. La striscia mostra sette giorni; una gara può essere fra cinque mesi.

`nextWorkout.gaps()` **resta e non è codice morto**: è quello che il coach legge in
`appendPlanCoverage` e in `PlanProposalService` per sapere cosa manca davvero alla settimana. Qui
smette solo di essere stampato — ed è il motivo per cui il test che lo sorveglia guarda il template
e non il DTO.

### Il formato della colonna, copiato dal campione

Arrivato un disegno: sette lettere in fila — L M M G V S D — e sotto i cerchi. Manubrio, scarpa,
manubrio con un puntino accanto, scarpa, **11**, scarpa, **13** cerchiato. *«Copiamo queste icone e
il formato con giorno e numero del giorno nel mese, crea un'icona simile per camminata.»*

**Il cerchio e la spunta sono diventati la stessa cosa.** Prima erano due segni: un cerchio con
dentro una spunta o una croce e, sotto, le icone delle discipline. Il cerchio diceva se il giorno era
andato, le icone cosa c'era, e per leggere una colonna bisognava metterli insieme da sé. Adesso il
cerchio dice tutte e due — dentro la disciplina, e il riempimento cosa ne è stato: pieno se fatta,
contornato se deve ancora arrivare, rosso se è saltata.

Niente si è perso nel cambio, ed è la cosa da controllare quando si tocca questa striscia: il giorno
saltato resta rosso, la disciplina non fatta resta barrata, i chilometri previsti restano scritti
sotto. Le righe che ripeterebbero **solo** l'icona già disegnata nel cerchio non si stampano più —
sarebbe la stessa cosa due volte a due misure.

**Il numero del giorno del mese** sta dove il cerchio sarebbe vuoto. Sette lettere dicono che giorno
della settimana è e non dicono quale: aprendo la home di giovedì si leggeva «GIO» e per sapere se era
il 10 o il 17 bisognava andare da un'altra parte.

**E la lettera del giorno è tornata in cima.** Era già salita una volta ed era stata rimessa sotto,
perché allora il cerchio conteneva una spunta uguale per tutti e sette e la lettera era l'unica cosa
che diceva quale giorno si stesse guardando. Adesso il cerchio contiene la disciplina, quindi è lui
la cosa da leggere e la lettera intesta la colonna. La decisione è cambiata perché è cambiato quello
su cui si fondava.

**Le due scarpe sono lo stesso disegno.** Non lo erano: la corsa aveva una scarpa che partiva da
x=8, la camminata un'altra più larga e più bassa che partiva da x=4. Due disegni diversi per due cose
parenti, e dentro due cerchi da diciassette pixel si leggevano come due oggetti che non c'entrano
niente.

### Le icone: due tentativi a mano, poi ricalcate dai file

Sono arrivati dei ritagli, uno alla volta, con la stessa richiesta: *«rifalla identica così»*. Le ho
ridisegnate a mano due volte, e sono venute male tutte e due le volte. Il verdetto è stato
*«le icone sono orribili»*, ed era giusto: il manubrio in diagonale usciva come un papillon e la
scarpa come una macchia.

**Il difetto non erano le coordinate, era il metodo.** Scrivere a memoria i numeri di un `path` è
disegnare a occhi chiusi. E ha la stessa forma di un difetto che questo progetto conosce già — il
test che *legge* il sorgente invece di *eseguirlo* — perché nel diff non si vedeva niente di strano:
venti numeri plausibili, commenti che spiegavano una geometria ragionevole, e una sagoma illeggibile
a schermo.

Poi sono arrivate le immagini, senza copyright, con la richiesta di usarle *«identiche 1:1»*. Quindi
non sono state ridisegnate: sono state **tracciate**. Il contorno dei pixel d'inchiostro, semplificato
con Ramer–Douglas–Peucker e riportato in un riquadro `0..24`, poi riletto a schermo — in Chromium,
dentro una finta striscia con i suoi cerchi — prima di entrare nel file. È il motivo per cui i numeri
nei tre `path` non somigliano a niente di scritto a mano: non lo sono.

**La regola generale, che vale oltre le icone:** quando il risultato è qualcosa che si *guarda*, la
verifica è guardarlo. Il browser c'è, e renderizzare costa meno di due giri di correzioni alla cieca.

Le tre sagome sono la scarpa da corsa, il manubrio e due impronte — la palestra è passata per un
bicipite prima di tornare a un manubrio, questa volta ricalcato invece che disegnato. Sono **piene e
non a contorno**,
uniche nel file: `fill="currentColor"` invece di `stroke`, con `evenodd` per i buchi. Il colore lo
prendono comunque da chi le contiene, che è la regola che tiene insieme la raccolta.

La camminata è passata da una scarpa a due impronte. Cambia l'oggetto, non il significato, ed è la
sagoma che è stata scelta — con una ragione che si vede solo alla misura giusta: dentro il cerchio da
trenta pixel due impronte si riconoscono, mentre una scarpa piatta accanto a una scarpa inclinata no.
Era esattamente il difetto delle due versioni disegnate a mano.

**Il margine negativo, per due delle tre.** Il riquadro `0..24` inscrive la sagoma nel suo lato
lungo, e due di queste sono larghe e basse — le impronte in diagonale, il manubrio con la barra
orizzontale. A parità di riquadro coprono meno inchiostro della scarpa e nella fila pesano
visibilmente meno, quindi sono tracciate con `pad` negativo, cioè lasciate sconfinare un po'. È una
correzione che si vede solo mettendo le tre icone in fila e guardandole — che è il punto di tutta
questa sezione.

### E le icone non si ripetono più due volte

*«Non ha senso ripetere due volte le stesse icone.»* Sotto il cerchio passava una riga per ogni
disciplina del giorno, icona compresa — quindi un martedì di sola corsa disegnava la scarpa nel
cerchio e la stessa scarpa cinque pixel più giù, a due misure, per dire una cosa sola. Su sette
colonne erano sette ripetizioni.

La divisione ora è netta, e vive in `Day.primary()` / `Day.others()` invece che in una condizione nel
template:

- **il cerchio disegna la prima**, e sotto di essa restano solo i chilometri — senza la sua icona,
  che è lì sopra. I chilometri sono ciò che il cerchio non può dire: *«Corsa»* il martedì e *«Corsa»*
  la domenica erano la stessa parola per sette chilometri e ventuno;
- **le altre passano per intero**, icona compresa, perché quelle il cerchio non le ha disegnate. Il
  puntino in alto a destra dice che ce n'è un'altra; qui si scopre quale.

Il barrato di una disciplina non fatta resta in tutti e due i posti: nel cerchio per la prima (che
diventa rosso), nella riga per le altre.

### I tre stati del cerchio, con tre mezzi diversi

*«Attività programmate icona bianca senza sfondo, effettuate icona nera in cerchio colorato con
piccola spunta verde in basso a destra, non effettuate in grigio barrate.»*

Erano tre gradazioni della stessa cosa: cerchio pieno, cerchio contornato, cerchio rosso. Si
distinguevano solo confrontandoli fra loro, quindi una colonna da sola non diceva niente — bisognava
guardare tutte e sette per capire cosa fosse una. Adesso ognuno usa un mezzo diverso: **il pieno**
dice fatto, **il niente** dice da fare, **la riga addosso** dice saltato. Una colonna si legge senza
guardare le altre sei.

**Il nero dell'icona fatta è `--on-accent`, non un nero scritto a mano.** Quel token vuol dire «il
colore che si legge sull'accento»: con il rosa è nero, che è quello che è stato chiesto, e su una
tavolozza con l'accento scuro diventa chiaro da solo invece di sparire.

**Il rosso se n'è andato da tutt'e due i posti** — il cerchio e le righe sotto — e anche dal bordo
della tessera. Una seduta saltata è una cosa che non c'è stata, non un errore, e il rosso qui dentro
è il colore con cui si dice che qualcosa è andato storto. Un contorno d'allarme attorno a un'icona
grigia sarebbero due frasi diverse sullo stesso giorno.

**La sagoma è più spenta della riga che la taglia**, e non è un dettaglio estetico: al primo tentativo
avevano lo stesso grigio e il barrato spariva. Con il manubrio spariva del tutto, perché è largo e ha
già una barra orizzontale in mezzo — la riga cadeva esattamente sopra quella. Si vede solo
renderizzando; è la stessa ricetta che le righe sotto il cerchio usavano già.

### Un difetto trovato mentre si spostava un test

Cancellare la frase rendeva morte `week.verdict.left*`, e con loro `WeekVerdictWordingTest`, che
sorveglia un difetto vero: *«restano 1 sedute»*, segnalato in produzione con uno screenshot.

**Cancellare il test insieme alle chiavi era la mossa sbagliata disponibile.** Quel difetto non è una
proprietà di quella frase, è una proprietà di ogni frase che conta qualcosa. Spostandolo si sono
trovate due frasi vive con esattamente lo stesso errore:

- **«fra 1 giorni»**, che il promemoria nuovo avrebbe stampato il giorno prima della gara — cioè il
  giorno in cui quella riga la si guarda di più;
- **«Corsa 1 sedute»**, nel riassunto che il coach mostra prima di cambiare un bersaglio
  settimanale, per chiunque si alleni una volta a settimana in una disciplina.

Tutte e due corrette con il `choice` format, nel bundle e non in Java: l'accordo è una proprietà
della lingua, non dell'aritmetica.

---

## 2026-09-13 (10) — Le date diventano note, le discipline prendono un volto

### Qualsiasi evento programmato crea una nota

**Riferito guardando l'elenco delle note:** *«la programmazione di una gara non ha creato una nota a
riguardo, quindi il coach non ne tiene conto probabilmente. Qualsiasi evento programmato deve creare
una nota.»*

La prima metà dell'osservazione era sbagliata e la seconda giusta, e vale la pena tenere le due
separate. Il coach **ne teneva conto**: `appendTheDatesTheyMarked` mette le date segnate nel prompt
di ogni scheda, già contate in giorni. Ma non si vedevano da nessuna parte, e **una cosa che
l'applicazione sa e non mostra è indistinguibile da una che non sa**: l'atleta ha guardato dove si
guarda — l'elenco delle note — e non c'era. Questo è un difetto anche quando il dato c'è.

Adesso segnare una data scrive anche una nota `SELF_REPORT`. Non è solo una ricevuta: entra nella
memoria semantica, quindi il coach la ritrova anche cercando (*«cosa mi ha detto sulle gare»*), dove
il blocco del prompt copre solo la finestra dei sei mesi.

**Con il giorno scritto dentro, per esteso.** È la stessa regola da cui nasce tutta questa funzione:
una nota che dicesse *«ha una gara fra quattro giorni»* sarebbe vera un giorno solo e poi resterebbe
lì a mentire — il difetto di partenza, rifatto. Scritta con la data, invecchia dicendo la verità.

**La nota non viene cancellata quando si toglie l'evento**, ed è una decisione: dice che il 17/09 una
gara era in programma, che è un fatto su ciò che l'atleta aveva deciso e non smette di esserlo.
Cancellarla vorrebbe dire cercarla per contenuto, cioè legare due cose che vivono per conto loro. Chi
non la vuole più ha il «dimentica» in fondo alla riga.

### Quattro icone nuove, e un difetto nel tracciatore

Bilanciere (palestra), kettlebell (CrossFit e Hyrox), scarponcino (trail e trekking), nuotatore.
Ricalcate dalle immagini come le altre.

**Il tracciatore aveva un difetto che si è visto subito perché stampa il numero di anse:** un PNG con
lo sfondo trasparente, convertito direttamente in grigi, dà nero dove non c'è niente — 559 anse per un
manubrio invece di cinque. Adesso `trace_icon.py` compone sul bianco prima di sogliare. Senza quel
numero stampato il difetto sarebbe arrivato fino allo schermo, ed è il motivo per cui vale la pena
stamparlo.

La palestra è alla terza sagoma — manubrio disegnato a mano, bicipite, e adesso bilanciere. Le prime
due volte la colpa è stata del disegno a mano, non della scelta.

### Il nuoto torna fra le discipline

*«Aggiungilo alla selezione discipline e obiettivi.»* Era stato tolto con una ragione scritta:
*«nothing downstream could do anything useful with them — no schedule to write for a swim, no
distance to compare»*. Quella ragione è cambiata per metà. Non c'è ancora una scheda da scrivere per
una vasca, ma **le sedute a settimana si contano per qualsiasi disciplina** — è la correzione fatta
quando un corridore con «15 km a settimana» risultava allo 0% — quindi chi dichiara due vasche adesso
le vede nella percentuale e nella striscia come chiunque altro.

**La bicicletta resta fuori**: nessuno l'ha chiesta, e un elenco cresce meglio una riga alla volta.

### Le icone accanto a ogni scelta

*«Affianca tutte le icone alla disciplina nella sezione di selezione delle attività che utente allena
e obiettivi.»* Sulle discipline (pagina obiettivi e passo di configurazione, perché è la stessa
domanda fatta due volte nella vita di un account) e sugli obiettivi.

Per gli obiettivi l'icona si ricava **dalla categoria**, non da un elenco di sedici righe: corsa e
palestra sono già divise così, e una seconda divisione sarebbe libera di smettere di combaciare con la
prima. Due eccezioni, entrambe con una ragione: CrossFit e Hyrox prendono il kettlebell perché sono
gare a sé — si allenano in palestra, ma dare loro il bilanciere le confonderebbe con la palestra e
basta.

**Il peso non ha icona, di proposito.** Perdere o prendere peso non è un attrezzo né un gesto, e
l'unica sagoma disponibile — una bilancia — direbbe «pesati», che è un'altra cosa.

---

## 2026-09-13 (11) — La spunta su ciò che è stato fatto, e le date si correggono

### «Non saltata» non vuol dire «fatta»

*«Tutte le attività eseguite devono avere spunta.»* Sembra una modifica al foglio di stile ed è una
modifica al dato: la striscia sapeva solo se una disciplina era **saltata**, e «non saltata» copre
due cose diverse — una seduta fatta e una ancora da venire. Una spunta sulla seconda sarebbe
l'applicazione che si prende un allenamento che non è successo.

Quindi `Sport` ha due campi, `missed` e `done`, e non uno negato. È il tipo di difetto che sarebbe
passato per mesi: **su una settimana già trascorsa i due significati coincidono**, e si vede solo
guardando una colonna di domani. `WeekAtAGlanceTest` lo tiene fermo con i tre casi affiancati.

La spunta è **senza pastiglia verde** — *«togli il pallino verde e mettici la spunta nera/bianca in
base alla palette»*. Il verde era l'unico della striscia e proprio per questo tirava l'occhio più
della sagoma che accompagnava: sette pastiglie verdi in fila si leggevano prima delle sette
discipline, che sono la cosa per cui la striscia esiste. `--ink` è letteralmente «nera/bianca in base
alla palette»: è il colore del testo, quindi gira da solo fra i due temi senza due regole da tenere
in pari.

### La spunta: allineata, più grossa, fuori dalla sagoma

Tre correzioni di fila sulla stessa cosa, e tutte e tre hanno lasciato una regola nel foglio.

**«Qua le spunte allineate.»** Le due spunte — quella del cerchio e quella della disciplina sotto —
cadevano a un pixel l'una dall'altra. La causa non era lo scostamento ma la scatola: un elemento
posizionato si ancora al *riquadro interno* del genitore, e il cerchio ha un bordo da 1,5px mentre la
voce sotto non ce l'aveva. Due scatole larghe uguali con due riquadri interni diversi. Adesso la voce
porta lo stesso bordo, trasparente. **Misurato, non guardato**: a occhio un pixel non si vede, e
qualcuno l'avrebbe «corretto» spostando una spunta di mezzo pixel invece di pareggiare le scatole.

**«Si sovrappone al cerchio e alle icone.»** Era appoggiata sul bordo del cerchio e ne copriva un
pezzo; sulle impronte — che sono due forme staccate — ne nascondeva una intera. Il cerchio è inscritto
nel suo riquadro, quindi l'angolo in basso a destra è vuoto: spostandola di poco meno di un quarto del
diametro esce dall'arco e resta dentro la colonna.

**Le misure sono frazioni, non pixel.** `--week-disc` e `--week-icon` stanno sulla colonna, e spunta,
sagoma dentro il cerchio e scostamenti si ricavano da lì. Cambiare il diametro adesso si porta dietro
tutto; con quattro numeri sparsi, cambiarlo vuol dire ritrovarne quattro e dimenticarne uno. **Lo
scostamento orizzontale è lo stesso per tutte e due le spunte** — è quello che le tiene allineate — e
solo la misura del segno cambia, perché cambia la sagoma che accompagna.

**Il contorno è `--bg` con `paint-order: stroke fill`.** `--bg` è il fondo della pagina, quindi sempre
l'opposto di `--ink`, che è il colore della spunta: un contorno che si rovescia insieme al segno che
contorna. `paint-order` mette il bordo dietro il riempimento — senza, un contorno da un pixel su un
segno da tredici se ne mangia i tratti sottili e la spunta diventa un blocchetto.

### Via i chilometri da sotto le colonne

*«Togli km e minuti da sotto le attività nella settimana rapida, quelle info le vede direttamente
dall'ultima attività o dallo storico.»*

Erano stati chiesti proprio lì — *«nelle corse ci va messo quanti km sono previsti»* — e la ragione
era buona: allora la colonna portava il **nome** della disciplina, e «Corsa» il martedì e «Corsa» la
domenica erano la stessa parola per sette chilometri e ventuno. Poi la colonna è diventata una sagoma
dentro un cerchio: la cifra sotto non disambigua più niente, e la striscia dice COSA e SE, non QUANTO.

Il campo `km` è uscito da `Sport` insieme alla riga che lo stampava: un dato che nessuno legge è un
dato che il prossimo che lo trova rimette a schermo credendo di correggere una dimenticanza.

### Le date si correggono, non solo si cancellano

*«Gli eventi pianificati devono essere modificabili e/o eliminabili.»* Si poteva solo togliere e
riscrivere, che per una data sbagliata di un giorno è battere di nuovo tutto — e chi la corregge
arrivando dal calendario ci arriva proprio perché la data non torna.

**La correzione riscrive anche la nota**, e non è un dettaglio: la nota porta la data dentro — è
quello che le permette di invecchiare dicendo la verità — quindi una data corretta e una nota vecchia
sarebbero due risposte diverse alla stessa domanda, con il coach che legge la più sbagliata delle due.

### La stella, e la casella che porta all'evento

*«Nel calendario del mese metti icona della stella in colore evidenziato per la data dell'evento.
Anche toccando dal calendario del mese deve aprirmi un form per modificare o cancellare un evento.»*

Il puntino diceva «qui c'è qualcosa» senza dire cosa, e nella stessa casella c'è già un altro pallino
— quello che conta le sedute. Due punti di due colori in un quadratino da quaranta pixel sono due
cose da imparare; una stella e un numero sono due cose che si riconoscono. La stella sta **fuori dal
flusso**, in alto a sinistra: in fila con il numero lo spingeva fuori centro, e il numero è la cosa
per cui la casella esiste.

**La stella è calcolata, non ricalcata**, ed è l'unica sagoma di quel file che lo sia: cinque punte
sono dieci vertici alternati fra due raggi, cioè trigonometria. I numeri si verificano a mente — a
differenza di una scarpa, che è esattamente il motivo per cui le altre vanno tracciate.

Una casella con una data segnata porta **all'evento** e non al modulo delle sedute: un giorno con una
gara sopra, toccato, non sta chiedendo di programmare un allenamento. **Vale anche all'indietro**,
dove per le sedute non si può andare: non si programma nel passato, ma una gara di ieri si corregge
eccome — è proprio il caso in cui la data era sbagliata.

### Il calendario sale in cima all'agenda

Chiesto indicando il punto. Stava in fondo, attaccato al modulo di inserimento, e i due si tenevano
per mano: si tocca un giorno, il modulo si apre su quel giorno. Da allora il calendario ha smesso di
essere l'antiporta di quel modulo — porta il conto delle sedute di ogni giorno e la stella delle date
segnate, cioè **è diventato la mappa del mese**, e una mappa si guarda prima di scendere nei
dettagli. Il legame regge: toccare un giorno libero porta ancora al modulo, con il giorno già dentro.


---

## 2026-09-13 (12) — La data segnata ha una disciplina, e il promemoria porta dov'è utile

### Il promemoria apre il modulo, non il calendario

*«Cliccando il reminder dell'evento sotto la settimana deve aprirmi direttamente il form di modifica
— ora apre il calendario e devo ripremere la data.»* Portava alla griglia del mese, da cui bisognava
ritrovare la casella e premerla di nuovo. Un promemoria che si tocca sta chiedendo di *quella* cosa,
e la cosa che si fa a una data segnata è correggerla.

### La disciplina, su tre tipi e non su cinque

*«Aggiungi un menu solo per gara test e rientro per selezionare la disciplina così che appaia
l'icona (stesso colore della stella) nella settimana rapida.»*

È il **solo** la parte che decide il progetto. Una gara, un test e un rientro sono sempre *di*
qualcosa; un intervento chirurgico non è di una disciplina, e «altro» per definizione non si sa. Una
colonna obbligatoria avrebbe costretto a inventare una disciplina per un'operazione al menisco, e
quella sarebbe finita disegnata nella striscia come se ci fosse da allenarsi. Quindi `V78` la aggiunge
**nullabile**, e le righe scritte prima restano a nulla: nessuno può indovinare per loro, e si
correggono dal modulo — che è la cosa aggiunta poco fa.

**La regola sta nell'entità, non nel modulo.** `AthleteEvent` azzera la disciplina quando il tipo non
ne ha una, in costruzione e in correzione: cambiare una gara in un intervento la toglie. Lasciarla al
modulo avrebbe voluto dire che una corsa resta attaccata a un'operazione appena qualcuno cambia il
tipo, e la striscia la disegna.

**Il menu c'è sempre nel markup**; `app.js` lo nasconde per i due tipi che non lo prevedono. Senza
script resta visibile e il modulo funziona lo stesso, perché il server ignora comunque la disciplina
su quei tipi. È la regola della casa — *un campo che esiste solo con lo script è un campo che non
esiste* — e qui ha anche il vantaggio che la copia della regola nel JavaScript non può fare danni:
quella nasconde un campo, l'altra decide cosa si salva.

**L'icona nella striscia porta il colore della stella, non quello degli allenamenti.** È tutta la
differenza fra le due cose: una gara di domenica non è una seduta programmata per domenica, e con lo
stesso rosa si leggerebbe come un allenamento in più da fare — il contrario di ciò che dice.

**Il coach riceve la disciplina** nella riga dell'evento: *«una gara»* e *«una gara di nuoto»*
chiedono due settimane diverse, e il titolo — «10k Manesseno» — non lo dice a chi non conosce la
corsa. Il coach invece **non la sceglie** quando propone una data in chat: la si aggiunge dal menu,
dove c'è l'atleta a saperlo, e una disciplina indovinata dal modello finirebbe disegnata nella
striscia come un fatto.

### «Chiedi una settimana» scende sotto il calendario

Chiesto indicando i due blocchi. È l'ordine in cui le due cose si leggono: il calendario dice com'è
messo il mese — quali giorni sono pieni, dove sta la gara — e chiedere una settimana al coach è la
decisione che si prende **dopo** aver guardato.

---

## 2026-09-13 (13) — La barra ridisegnata, e l'agenda smette di mostrare il passato

### La barra in fondo

*«Un po' più raffinata e meno AI generated, in stile dinamico con box più squadrato e inclinato
così /, fagli prendere tinta della palette, dagli un po' più di profondità, il microfono inglobato
dentro e lascialo a risalto.»*

Era una pastiglia bianca galleggiante con un cerchione rosa sopra: la forma che esce per prima da
qualunque generatore, e il cerchio che sfondava il bordo la faceva leggere come due oggetti messi uno
sull'altro invece di un comando solo.

**L'inclinazione la disegna uno pseudo-elemento, non la barra.** La prima versione applicava `skewX`
alla barra, e un test l'ha fermata: un `transform` su un elemento fisso lo consegna al compositore, e
i browser mobili lo riposizionano in ritardo durante lo scorrimento — la barra balla. Adesso
`.bottom-bar` non ha né sfondo né transform: la superficie inclinata, con bordo e ombre, è
`::before`, che non è fisso e non consegna niente a nessuno.

**La tinta viene dall'accento**, non da un rosa scritto a mano: `color-mix` fra accento e fondo della
barra, quindi rosa col rosa, verde col verde, e sulle tavolozze quasi grigie resta quasi grigia da
sola, senza un caso particolare.

**La profondità è in tre strati** — una luce sottile sul bordo alto, un'ombra corta che la stacca dal
fondo, una lunga che la solleva. Una sola ombra grande fa una macchia; tre fanno un oggetto.

**Il microfono è dentro e porta l'inclinazione della barra**, mentre il microfono disegnato dentro di
lui si raddrizza. Non è più grosso degli altri: è l'unico pieno, l'unico con la tinta dell'accento e
l'unico con un'ombra sua, e quelle tre cose insieme lo staccano più di quanto facessero venti pixel di
sporgenza. Un tasto dritto su una barra storta si legge come due oggetti — il difetto di partenza.

**Il test ha ripescato la trappola dei commenti**, per l'ennesima volta e ancora su una verifica di
*assenza*: cercava `transform` nel blocco della barra e trovava il commento che spiega perché lì
dentro non ce ne può essere uno.

### E poi invertita, accorciata e alzata

Tre correzioni sulla stessa barra, tutte dallo schermo.

**Più corta**, perché *«sbava gli angoli sul bordo dello schermo»*. Non era la larghezza: è
l'inclinazione. Uno `skew` non allarga la scatola, sposta gli angoli — a otto gradi su un blocco alto
sessanta pixel l'angolo in basso a sinistra e quello in alto a destra escono di circa quattro pixel
per parte, e con dodici pixel di margine arrivavano al bordo. Ora ventidue.

**Invertita:** *«barra colore pieno, icona microfono attenuato»*. Prima il tasto era l'unica cosa
accesa su una barra pallida; adesso è l'unica cosa spenta su una barra accesa. Stacca uguale — è
sempre l'unico diverso — e la barra ha smesso di essere un contorno per diventare l'oggetto. Le icone
prendono `--on-accent`, che è per definizione «il colore che si legge sull'accento» e resta leggibile
anche sulle tavolozze con l'accento scuro. L'ombra del tasto è tornata scura: un tasto chiaro
incassato in una superficie accesa proietta ombra, non luce.

**Alzata di sei pixel, e il «salva» con lei.** I due numeri si muovono insieme: quel pulsante
galleggia sopra la barra, e alzare solo la barra gliela porterebbe addosso. Da 12/96 a 18/102, con lo
stesso stacco — che è la cosa che il test sorveglia davvero.

### L'agenda non mostra più il passato

*«Non mostrare mai attività programmate, eseguite, saltate o scadute in giornate antecedenti la data
odierna nella sezione attività programmate, sono inutili.»*

**Questa scelta era già stata fatta e ribaltata**, dopo un *«NO!»* la cui ragione è ancora scritta nel
codice: una griglia che scorre non ha dentro una settimana, e chi guardava di sabato non vedeva le
quattro sedute che l'avevano fatta. Vale la pena dire perché stavolta regge, invece di far sembrare
che si oscilli.

**È cambiato cosa c'è intorno.** Allora quella griglia era l'unico posto dove una settimana si vedeva
intera. Adesso la settimana sta sulla home — sette colonne con spunte e croci — e sopra la lista c'è
il calendario del mese col conto delle sedute di ogni giorno. Il bilancio ha due posti suoi, e questa
pagina è tornata a essere quello che il suo titolo dice: le attività **programmate**, cioè quelle su
cui si può ancora fare qualcosa. Un martedì passato non si può né spostare né annullare: è una riga
che occupa spazio e rifiuta ogni gesto.

**E si è portata via un pezzo di macchina.** Le righe dei giorni passati mostravano anche gli
allenamenti fatti senza essere stati programmati — servivano perché altrimenti dicevano «riposo» su
un giorno in cui l'atleta aveva corso. Tolte le righe, è caduta la ragione: non c'è più nessun giorno
passato a cui mentire. Quindi se ne sono andati insieme la query, il tipo che ne portava i risultati,
il markup e la copia. Un pezzo tenuto «per sicurezza» è un pezzo che qualcuno rimette a schermo
credendo di riparare una dimenticanza.

**Se un giorno il bilancio sparisse da quei due posti, la griglia andrebbe fatta ripartire dal
lunedì.** È scritto anche nel codice, accanto al ciclo.

### Cancellare non riporta in cima

*«Quando elimino qualcosa non deve riportarmi in cima alla schermata.»* Spostare, saltare ed
eliminare tornavano a `/planned` e basta: chi cancellava la terza seduta del giovedì si ritrovava la
presentazione della pagina e doveva riscendere. Adesso si riatterra sull'ancora della lista, e lo
stesso vale per il riquadro delle date sulla home.

Non ricrea la posizione esatta — per quella servirebbe ricordarsi lo scorrimento, cioè uno script e
uno stato in più — ma riporta al blocco giusto, che è la differenza fra «riprendo da dov'ero» e
«ricomincio da capo». Il messaggio resta in cima, dov'è sempre stato: è un avviso che sparisce da
solo, e inseguirlo con l'ancora vorrebbe dire portare l'atleta a guardare una cosa che sta per
andarsene invece della lista che ha appena cambiato.

---

## 2026-09-13 (14) — L'heap ha un tetto suo, e il limite del container non è la bolletta

*«Hai modo di collegarti a Railway e fare un'analisi per capire se c'è qualche falla di memoria? Con
un solo utente attivo questo è il consumo a metà mese.»* $4.14 a metà mese, di cui $3.96 di memoria e
$0.17 fra CPU e rete.

### Non è una perdita, ed è la prima cosa da dire

Guardato prima di toccare qualsiasi cosa, perché «consuma tanto» e «perde memoria» si somigliano solo
da lontano e portano a due riparazioni diverse. Le misure dicevano tutte la stessa cosa:

- due ore campionate ogni 60 secondi sono **piatte**: 121 campioni fra 0.498 e 0.525 GB;
- il **minimo** dei sette giorni (0.45 GB) sta **sotto** il valore di adesso — una perdita non
  scende;
- medie e massimi **calano** man mano che la finestra si stringe, cioè il passato era più alto del
  presente;
- le cache Caffeine sono tutte limitate, il servizio di carico è a zero, il database è a ~0.07 GB.

Una falla avrebbe una pendenza. Qui non c'è nessuna pendenza: c'è un soffitto alto e una JVM che lo
riempie perché nessuno le ha detto di non farlo.

### Il difetto era `MaxRAMPercentage`, che è l'impostazione «giusta»

`-XX:MaxRAMPercentage=55` è la risposta consapevole del container, ed è quella che si trova
cercando. Il suo guaio è che lega l'heap a un numero **che si cambia da un'altra parte**: su un
container da 8 GB la JVM aveva diritto a 4.4 GB, e quando il limite è passato da 8 GB a 4 GB l'heap
si è dimezzato senza che nessuno toccasse una riga. Un parametro che cambia da solo quando qualcuno
regola un cursore nel pannello non è un parametro, è una coincidenza.

E la memoria che la JVM si prende Railway la fattura davvero: fattura l'**occupato**, non il tetto.
Quindi il tetto era la bolletta.

Adesso il `Dockerfile` scrive `-Xmx512m`, un numero che sta accanto al codice e si cambia con un
commit. Con lui:

- `-XX:G1PeriodicGCInterval=300000`, perché l'applicazione è ferma per gran parte della giornata e
  senza una raccolta periodica G1 non ha mai l'occasione di **restituire** l'heap al sistema
  operativo. Senza questo, un tetto più basso si limiterebbe a tardare il problema;
- `-XX:MinHeapFreeRatio=10` / `-XX:MaxHeapFreeRatio=25`, che dicono alla JVM di tenersi stretta
  invece di conservare spazio libero per comodità;
- `-XX:+ExitOnOutOfMemoryError`, perché un container che muore e riparte è meglio di
  un'applicazione viva che ha smesso di rispondere.

### Il limite del container va nell'altra direzione, e serve dirlo

Il consiglio che avevo dato per primo era di stringere anche il limite del container a 1 GB. Era
sbagliato, e lo era in un modo istruttivo: **abbassare il limite non toglie un byte dalla fattura**,
perché non è il limite a essere fatturato. Il risparmio sta tutto nell'`-Xmx`; il limite decide solo
a che punto il processo viene ucciso.

Una volta capito questo, la scelta si ribalta: se è una rete di sicurezza, va messa **larga**, non
stretta. Fuori dall'heap vivono metaspace, stack dei thread, buffer nativi e il codice compilato, e
lì passano anche una foto da 25 MB e un import FIT grosso. Un soffitto a 1 GB su un heap da 512 MB
sarebbe abbastanza vicino da trasformare uno di quei momenti in un OOM kill **che sembra una falla e
non lo è** — cioè esattamente la diagnosi da cui siamo partiti, ma questa volta creata da noi. Il
valore è **2 GB**: quattro volte l'heap, lontano abbastanza da stare zitto, vicino abbastanza da
fermare una fuga vera.

### Quello che deliberatamente non è stato fatto

- **Non è stato messo un tetto più basso di 512 MB** sperando in un altro risparmio. Il picco
  osservato nelle 24 ore era 1.46 GB con il soffitto vecchio, ma quello è un picco *permesso*, non
  *necessario*; 512 MB è un'ipotesi da verificare sul campo, ed è il motivo per cui
  `ExitOnOutOfMemoryError` c'è: se è troppo stretto lo si scopre subito e rumorosamente, invece che
  come lentezza inspiegabile.
- **Il limite del container non è stato cambiato da qui.** Gli strumenti disponibili in questa
  sessione non lo espongono (`update-service` non tocca `limitOverride`), quindi resta un gesto da
  fare nel pannello Railway; è scritto in `DEPLOYMENT.md` con il valore.
- **Non è stato aggiunto niente per ridurre la memoria per atleta**, perché non è lì che cresce: la
  JVM, Tomcat, un pool fisso a 10 e cache limitate non dipendono dal numero di iscritti. Quello che
  cresce per atleta è la spesa OpenAI, che su questa fattura non c'è.

---

## 2026-09-13 (15) — Un istante solo, e tutti i coach lo leggono

Quattro difetti in una sera, riferiti con cinque schermate, tutti con la stessa radice: **il coach
non sapeva che giorno fosse, e non guardava il calendario dell'atleta.**

- *«Domani, la priorità è arrivare fresco per la gara di 10 km»* — con la gara segnata a calendario
  per il **20 settembre**, sette giorni dopo.
- In chat, cinque minuti più tardi: *«hai in programma di fare un'altra corsa prima della gara di
  domenica?»* Due coach, due date, la stessa ora.
- Poi ha proposto di **aggiungere al calendario** una gara che era già a calendario.
- Nel riquadro nutrizionale, **alle 22:09 di domenica**: *«ci sono ancora un paio di sessioni da
  completare questa settimana… per le tue prossime uscite.»*

### Venti letture dell'orologio, e nessuna dichiarata

Costruire un prompt chiamava `clock.today(userId)` e `clock.zoneOf(userId)` in **venti punti
diversi**, uno per blocco, ognuno con la sua lettura dell'orologio di sistema e la sua
interrogazione al database per il fuso. Venti risposte che di solito coincidono — e che a
mezzanotte, o fra due prompt scritti a cinque minuti l'uno dall'altro, non coincidono più.

Il guaio più grosso non era la coincidenza: era che **nessuna delle venti era dichiarata come *il*
riferimento**. Non c'era un posto dove qualcuno potesse sbagliare una volta sola. Un coach che
sbaglia data su una carta e la indovina su un'altra è peggio di uno che sbaglia su tutte e due,
perché nessuno dei due errori si nota.

Adesso c'è `AthleteNow` — fuso, data e ora in un valore — letto **una volta** da `AthleteClock.now()`
all'inizio della richiesta e passato a tutto il resto. Da lì in giù nessun blocco ha più un orologio
da interrogare. È anche più economico: quindici interrogazioni al database in meno per prompt, tutte
sulla stessa riga.

L'ora è troncata al minuto. I secondi non decidono niente e rendono due prompt costruiti a un secondo
di distanza due testi diversi — cioè impossibili da confrontare, che è il modo in cui si scopre cosa
è cambiato quando il coach dice una cosa strana.

### Il blocco che viveva dentro una superficie

Le date segnate erano un **metodo privato** del servizio che scrive i riquadri della home. Quindi le
leggevano quei cinque e nessun altro coach: la chat non le ha mai avute. Non sapeva né quando fosse
la gara né che esistesse, e ha fatto la cosa che fa un coach senza calendario — ha chiesto.

Il testo sta ora in `MarkedDates`, che è una classe, e lo leggono tutti e due. Con due frasi nuove,
una per difetto riferito:

- **il conto dei giorni batte qualunque parola**: «fra 7 giorni» non è «domani», e se nomini un
  giorno lo prendi dalla data sulla riga;
- **sono già nel loro calendario**: non chiedere di aggiungerne una che è nell'elenco. Essere
  richiesti due volte si legge come un'applicazione che non sta dietro.

Alla chat è arrivato anche il **programma della settimana**, giorno per giorno. Senza, a ogni domanda
sulla settimana doveva indovinare cosa fosse previsto — ed è precisamente la domanda che ha fatto.

### «Ancora da venire» alle dieci di sera

Questo non era un errore di ragionamento, era **una contraddizione nel prompt**. `TrainingWeekPosition`
diceva già *«è tardi, quello che non è stato allenato oggi probabilmente non lo sarà»*. La tabella
della settimana, venti righe più sotto, marcava la domenica `STILL TO COME` e chiudeva con *«today is
not skipped either until the day is over»*. Fra le due il modello ha scelto quella attaccata alla
riga del giorno, che è la scelta ragionevole: è più specifica.

La causa è che la tabella riceveva una **data** e non un **istante**: una data non sa che ore sono,
quindi la domenica restava «ancora da venire» fino a mezzanotte. Adesso riceve `AthleteNow`, la riga
di oggi diventa `TODAY, AND THE DAY IS ALL BUT OVER` dopo le 19, e quando è l'ultimo giorno della
settimana compare in fondo alla tabella il divieto esplicito: *non dirgli che ha sedute da completare
questa settimana, perché quel che resta sono ore e non giorni.*

La soglia delle 19 è **una costante sola** (`TrainingWeekPosition.EVENING_BEGINS`), usata da entrambe
le frasi. Erano due 19 in due classi diverse: il giorno in cui qualcuno ne avesse spostato uno, il
prompt sarebbe tornato a contraddirsi, e il difetto sarebbe stato ricreato da una modifica che
sembrava innocua.

### La data in cima alla home

*«Metti in alto in homepage la data corrente.»* Sotto il saluto, attenuata, sopra l'anello. Serve a
due lettori: all'atleta, perché la settimana di allenamento finisce domenica notte e sapere che
giorno è cambia come si legge il resto della pagina; e a chi indaga, perché è **lo stesso valore** che
entra nei prompt — `CurrentAthlete.now()`, una lettura per richiesta. Se un giorno il coach
sbagliasse ancora data, quella riga dice subito se ha sbagliato lui o se l'applicazione intera crede
di essere in un altro giorno. Una seconda lettura dell'orologio per la pagina sarebbe innocua il 99%
delle volte e sbagliata a mezzanotte, cioè proprio nell'unico momento in cui qualcuno la guarderebbe.

Il testo si compone in Java (`AthleteNow.readable`): il nome del giorno della settimana è una
conversione, e qui le conversioni si fanno in Java e si consegna la risposta.

### Quello che deliberatamente non è stato fatto

- **I due totali diversi per la stessa settimana — 14,5 km alle 22:02 e 19,4 km alle 22:07 — non
  sono stati inseguiti.** Sono due letture dello stesso database a cinque minuti di distanza, e
  senza sapere quale query ha risposto cosa qualunque correzione sarebbe una scommessa. Adesso c'è
  di che indagare: l'istante è unico e stampato in cima alla pagina, quindi se si ripresenta si sa
  almeno che non è la data a divergere. Resta aperto.
- **`GymCoachPrompt` e gli altri prompt non-allenanti non hanno ricevuto il blocco.** Un lettore di
  foto di un pasto non ha bisogno di sapere quando è la gara, e ogni blocco si paga a ogni chiamata.
  La regola è: lo riceve chi consiglia, non chi legge.
- **Non è stato toccato `DashboardCommentService` nella sua struttura.** Resta la voce 1 del
  backlog — ventuno blocchi indipendenti che nessuno tiene in riga — e questa correzione ne è la
  quinta occorrenza, come quella voce prevedeva. Passare l'istante a mano è la riparazione minima;
  il registro dei fatti tipizzati è ancora la riparazione giusta.

---

## 2026-09-13 (16) — La barra ha un fianco, e la legenda parla per icone

### Lo spessore

*«Rendiamo la barra tridimensionale aggiungendo uno spessore sfalsato di 45 gradi con colore a
contrasto.»*

È un'**estrusione**, non un'ombra, e la differenza sta in un numero: raggio di sfocatura **zero**.
Una sfocatura, per piccola che sia, la rifà ombra; il bordo netto è tutto ciò che distingue «questa
scatola ha uno spessore» da «questa scatola è appoggiata su qualcosa». Le due ombre morbide che
c'erano restano dov'erano, dietro: sono la distanza dallo schermo, che è un'altra cosa.

Offset uguale sui due assi — che è cosa vuol dire 45 gradi — **verso l'alto a sinistra**, e non in
basso a destra come vorrebbe un manuale. La barra è fissata a diciotto pixel dal bordo inferiore: uno
spessore verso il basso finirebbe fuori dallo schermo, e uno spessore tagliato a metà è peggio di
nessuno spessore.

Lo spessore è di **quattro pixel**, ridotto da sette guardandolo: *«un po' meno spessore sulla
bar»*. A sette il fianco competeva con la faccia — una barra alta sessanta pixel con sette di
spessore su due lati legge come due oggetti impilati invece che come uno solo con un bordo.

**E la prima versione era una copia, non un fianco.** Un solo `box-shadow` sfalsato disegna una
seconda barra dietro la prima: dove il bordo è dritto assomiglia a uno spessore, ma **dove il bordo
curva le due sagome si staccano** e restano due monconi, uno in alto a destra e uno in basso a
sinistra. Segnati in rosso su uno screenshot: *«unisci gli angoli e dai un po' di ombreggiatura al
bordo curvo per farlo sembrare solido»*. Non era un difetto di misura — quattro pixel invece di sette
li rendevano più piccoli, non li toglievano.

Adesso lo spessore è **spazzato**: quattro copie a un pixel l'una dall'altra invece di una sola a
quattro. Il passo è abbastanza corto che le sagome si toccano sempre, anche lungo le curve, quindi la
loro unione è un volume continuo e gli angoli si chiudono da soli — è la stessa cosa che fa
un'estrusione vera, una faccia trascinata lungo una direzione, scritta con gli strumenti che ci sono.

E **l'ombreggiatura è quella che lo rende solido**: ogni passo è più scuro del precedente, dal
contrasto pieno accanto alla faccia fino a metà strada verso il nero sul fondo. È come un fianco vero
prende la luce, più chiaro dove affaccia e più scuro dove rientra. Con un colore piatto restava una
striscia; con la sfumatura diventa uno spigolo.

Il colore a contrasto è **`--accent-2`**, il secondo colore della tavolozza dell'atleta — lo stesso
che corre nel gradiente del marchio. Un colore fisso avrebbe funzionato su una tavolozza e stonato
sulle altre nove; questo è per costruzione il colore che sta bene accanto all'accento, e cambia con
lui. Stesso ragionamento dell'icona dell'evento nella striscia della settimana.

Sta su `::before` come tutto il resto della decorazione, perché **la barra non può avere un
transform**: la consegnerebbe al compositore, che i browser mobili riposizionano un fotogramma tardi
durante lo scorrimento. Il vantaggio secondario è che lo spessore eredita lo skew della faccia, ed è
proprio quello che lo fa leggere come un solido invece che come una seconda barra dietro la prima.

Renderizzato e guardato prima di committare, come vuole la regola della casa per tutto ciò che si
guarda.

### La legenda per icone

*«Sostituisci le scritte corsa palestra camminata con una legenda con le icone delle discipline
allenate coi rispettivi colori, come è sotto.»*

«Come è sotto» è la chiave della richiesta: sotto ogni colonna del volume settimanale quelle icone
c'erano già, in quei colori. Erano la stessa cosa disegnata due volte in due modi, e la versione a
parole chiedeva di imparare una traduzione che l'altra non chiedeva.

**Il nome resta per chi non vede l'icona**, in `.sr-only`: testo vero per un lettore di schermo e
niente per gli altri. Un `title` su uno `span` — che è quello che c'era — non è una descrizione, è un
suggerimento del browser.

**E resta visibile per chi un'icona non ce l'ha.** Le sagome sono cinque — corsa, palestra,
camminata, trekking, nuoto — e la bicicletta è dichiarabile e non ne ha una. `icons.html` per un nome
che non conosce non disegna niente, di proposito: sotto una colonna va benissimo, perché la barra
sopra dice già tutto, ma in una legenda sarebbe un buco — una riga di sola icona, senza icona, è una
riga invisibile, e la legenda è l'unico posto dove quel colore viene spiegato. Quindi chi non ha una
sagoma tiene la parola. Non è un ripiego: una legenda mista si legge lo stesso, una legenda con un
buco non si legge affatto.

L'elenco delle discipline con icona è scritto in Java e **tenuto in riga da un test**
(`SportIconsExistTest`), perché sono due elenchi della stessa cosa: chi aggiunge una sagoma senza
nominarla lascia una parola dove poteva esserci un disegno, chi la nomina senza disegnarla rimette il
buco, e nessuna delle due cose fallisce da sola.

### La trappola della precedenza, ottava volta

`th:if` e `th:replace` sullo **stesso** `th:block`: l'inclusione vale 100 e la condizione 300, quindi
l'inclusione parte per prima e la condizione non decide niente — senza errori. Scritta così e presa
in fallo da `FragmentPrecedenceTest` nella stessa sessione in cui era stata scritta. La condizione va
su un blocco esterno, ed è esattamente quello che dice la riga in `CLAUDE.md` che esiste da cinque
occorrenze.

---

## 2026-09-13 (17) — Una luce sola, e tutto il resto viene dietro

*«Fai un test di UI: dai un offset con ombra a tutti i box in app per farli sembrare superfici
solide rialzate di 4px.»* E, sulla barra in fondo: *«non va ancora bene, sembra ancora appiccicata lì
e non una superficie solida rialzata — come fosse un render deve avere sfumature e lievi ombre.»*

### Il difetto era la luce, e veniva da due posti

La barra aveva il fianco **in alto a sinistra** — quindi una luce da in basso a destra — e le ombre
che cadevano **verso il basso** — quindi una luce dall'alto. Nessun oggetto reale fa così, e l'occhio
se ne accorge molto prima di saper dire perché: smette di leggere un volume e legge un contorno.

È il motivo per cui le due correzioni precedenti non avevano risolto. Ridurre lo spessore da sette a
quattro pixel, e poi spazzarlo per chiudere gli angoli, erano due riparazioni giuste su un oggetto
che restava impossibile: **nessuna misura raddrizza una luce incoerente.**

Adesso la luce è una sola, **dall'alto a sinistra**, la stessa per le carte e per la barra, e ogni
pezzo è una conseguenza invece che una scelta di gusto: il fianco passa in basso a destra (il lato in
ombra), le ombre cadono in basso a destra, la faccia schiarisce verso l'alto a sinistra, il filo
chiaro sta sul bordo superiore e quello scuro su quello inferiore. Anche il tasto del microfono, che
è l'unico oggetto sopra la barra: due oggetti sullo stesso piano con due soli diversi sono la cosa
che fa leggere una scena come un collage.

### Tre strati di ombra, non uno

Vale per ogni riquadro dell'applicazione, ed è ciò che distingue un oggetto sollevato da un
rettangolo con una macchia sotto. Un'ombra sola grande e sfocata — che è quello che c'era, `0 10px
34px` — dice *«c'è del buio qui sotto»* e **non dice a che altezza sta la cosa**: la sfocatura larga è
la stessa a quattro millimetri e a quattro centimetri.

- **Il contatto**, corto e quasi netto: l'ombra che un oggetto proietta dove quasi tocca. È questa a
  dichiarare i quattro pixel, perché è l'unica la cui distanza si legge.
- **La propria**, media, già sfumata: il corpo dell'ombra.
- **L'ambiente**, larga e leggera: la luce diffusa che arriva da tutto il resto.

Più un filo chiaro **dentro** il bordo superiore, che è lo spessore del bordo che prende luce — non un
alone — e una sfumatura a 168 gradi invece che a 180, perché una sfumatura perfettamente verticale su
un oggetto illuminato di sbieco si legge come colore e non come superficie.

Le caselle dentro una carta si sollevano **di meno**: sono appoggiate sulla carta e non sulla pagina,
e dargli la stessa ombra le farebbe galleggiare alla stessa altezza di ciò su cui poggiano. La
gerarchia di altezza è la gerarchia che c'è già.

In modalità chiara gli stessi tre strati, molto più leggeri: un'ombra che regge sul nero diventa una
macchia sporca sul bianco. Renderizzate e guardate tutte e due, ingrandite sulla barra — che è dove
stavano i difetti delle due volte precedenti, e dove a dimensione normale non si vedevano.

---

## 2026-09-13 (18) — Ogni riquadro è una tessera, e il fianco è del suo colore

*«Tutti i riquadri devono avere ombre e uno spessore del loro stesso colore, come fossero tessere di
un domino.»* Cerchiati sullo schermo: le colonne della settimana, i due promemoria, le caselle
dell'ultima seduta, le due caselle del carico.

### L'esempio del domino è anche la regola fisica

Ed è quella che mancava: **il fianco di una tessera non è di un altro colore**, è la stessa materia
vista dove prende meno luce. Un fianco colorato diversamente si legge come un bordo disegnato — che è
letteralmente cos'era la barra in fondo prima di questa passata, e il motivo per cui sembrava
appiccicata lì invece che appoggiata sopra.

Quindi il colore non sta nella ricetta: sta in **`--solid`**, che ogni riquadro imposta con la propria
faccia. Una variabile dentro una variabile si risolve sull'elemento che la *adopera*, non su
`:root`, quindi la stessa riga produce un fianco grigio su una carta e un fianco rosato sul
promemoria dell'evento senza una seconda regola. Il giorno con una data segnata ha la faccia tinta e
quindi il fianco tinto — che è tutto il senso della cosa.

Due dettagli che si sbagliano da soli, e sono scritti accanto al codice:

- **`--solid` è il colore che il riquadro ha dove il fianco lo incontra**, cioè il fondo della
  sfumatura e non la cima. Con la cima, la tessera si stacca dal proprio spessore di un tono.
- **Un fondo velato su trasparente non è un colore.** I due promemoria hanno lo sfondo
  `color-mix(… , transparent)`: dare quello a `--solid` darebbe un fianco che non c'è. Il colore vero
  è la velatura posata sulla carta, e va scritto per esteso.

### Tre misure, perché le scatole non sono tutte alte uguale

Quattro pixel su una carta, tre su una casella dentro la carta, **due** su una colonna della
settimana — che è larga una quarantina: un fianco da quattro sarebbe un decimo della faccia, e un
fianco più grosso della faccia non è una tessera, è un cuneo.

La rampa scurisce progressivamente (90% → 62% della faccia) perché un fianco piatto resta una
striscia ed è la sfumatura a farne uno spigolo. In modalità chiara la rampa è **molto più corta**
(95% → 81%): su una faccia bianca il 62% verso il nero è un grigio medio, il fianco peserebbe più
della tessera, e una tessera il cui spessore è più scuro del piano su cui poggia non si legge come
sollevata — si legge come un buco.

Spazzato e non copiato, in basso a destra come ogni ombra della pagina, per le ragioni già scritte
nella voce (17): un passo per pixel chiude gli angoli da solo, e una luce sola per tutta
l'applicazione è ciò che impedisce alla scena di leggersi come un collage.

---

## 2026-09-13 (19) — L'aspetto metallico, e il fianco nero della barra

### Un metallo non ha un colore, ha una curva di luce

*«Fai un test e dagli un aspetto metallico.»*

È questa la differenza con una superficie opaca, ed è il motivo per cui non basta scurire: la plastica
restituisce quasi lo stesso tono da ogni angolo — una sfumatura da chiaro a scuro e basta — mentre il
metallo **riflette**, quindi lungo la faccia si alternano una fascia molto chiara dove la luce batte
di striscio, il tono proprio, e una parte che si spegne in fretta dove la superficie si volta. Cinque
fermate e non due: sono loro il metallo, non il grigio.

Tre scelte che sembrano dettagli e sono tutto:

- **La fascia chiara non sta in cima ma poco sotto**, al 16%. Una lucentezza attaccata al bordo si
  legge come un filo di luce *sul bordo* — che c'è già, ed è un'altra cosa. Staccata, si legge come un
  riflesso *sulla faccia*.
- **Lo spegnimento è più rapido della salita.** Il metallo perde luce in fretta; una sfumatura
  simmetrica torna a sembrare plastica.
- **La spazzolatura è un secondo strato**, righe da un pixel ogni tre a un'opacità così bassa da non
  vedersi come righe: si vede come materia. Nella direzione della luce, che è il verso in cui un
  metallo viene spazzolato. Più marcata diventerebbe una trama, e una trama sotto al testo è rumore.

**Il colore resta `--solid`**, cioè quello del riquadro: è anodizzazione, non vernice. Ogni tessera
resta del proprio colore e cambia solo il modo in cui lo restituisce — che è anche ciò che tiene in
piedi la regola del fianco, perché fianco e faccia continuano a essere la stessa materia.

In modalità chiara la lucentezza è la metà e lo spegnimento un terzo: su una faccia bianca un bianco
più bianco non è un riflesso, è uno strappo. E la spazzolatura passa a righe scure, perché su un
metallo chiaro il solco è l'ombra e non la luce.

### Il fianco della barra diventa nero

*«La barra abbia uno spessore di 6px e di colore nero.»* Era `--accent-2`, per la stessa ragione per
cui le tessere hanno il fianco del proprio colore — e **su questo oggetto non funzionava**. La barra è
l'unica superficie a tinta piena della pagina: un fianco colorato accanto a una faccia colorata sono
due colori che litigano, non un solido. Il nero non è un colore in competizione, è assenza di luce,
quindi si legge come il fianco di qualcosa.

E qui **non c'è rampa**, a differenza delle tessere: non è una dimenticanza. La rampa serve a dare uno
spigolo a un fianco colorato, che altrimenti resta una striscia piatta. Un fianco nero è già al fondo
della scala — non c'è niente sotto il nero verso cui sfumare — e il distacco dal colore pieno della
faccia fa da solo il lavoro che lì fa la sfumatura.

### Una nota sul metodo, perché è costata un riquadro

La regola dei due promemoria era stata scritta una volta sola e ha colpito **il riquadro sbagliato**:
`.running-workout` condivide con `.next-planned` tre righe identiche — stesso raggio, stesso bordo
velato, stesso fondo velato — e una sostituzione su quel testo trova la prima. Il risultato non era
un errore visibile: un riquadro che doveva avere lo spessore l'ha avuto, solo che era un altro. Se ne
è accorto l'atleta, cerchiando «IN PROGRAMMA» una seconda volta.

---

## 2026-09-13 (20) — Quale settimana si sta guardando

*«Oggi ho corso, perché l'icona è cancellata?»* — con la scarpa barrata della domenica cerchiata in
rosso. Sopra la striscia, piccolo e attenuato, c'era scritto **SETTIMANA SCORSA**: era la domenica di
sette giorni prima, in cui quella corsa davvero non era stata fatta. Tutto giusto, tranne quale
settimana si stava guardando. Poi: *«evidenzia maggiormente quale settimana è, perché mi sono confuso
persino io che sono il founder»*, e *«falla aprire sulla settimana giusta»*.

### Il centraggio, e cosa può impedirlo

La pista si apre sul pannello marcato `.week-panel-here`, una classe che il foglio mette quando
`weeksFrom(today)` combacia con la settimana al centro. **Basta che quel confronto non torni** — un
modello senza `today`, un parametro in una forma inattesa — perché la classe non sia su *nessun*
pannello: allora la funzione usciva in silenzio e la pista restava dov'era nata, cioè sul primo
pannello, che è la settimana scorsa. Un guasto che non si vede come un guasto: la pagina è intera,
i dati sono giusti, e l'atleta legge il passato come presente.

Non sono riuscito a riprodurlo in una pagina statica — lì il centraggio funziona — quindi la
riparazione chiude le cause che restano invece di inseguirne una:

- **Una seconda strada per trovare il pannello di oggi**: in mancanza della classe, l'attributo
  `data-week-offset="0"`, che il foglio scrive da un numero e non da un confronto.
- **Niente "pronta" a larghezza zero.** A larghezza zero il conto del centro dà zero, cioè il primo
  pannello, e marcarla pronta impedirebbe al giro successivo di rimediare.
- **Si ricentra anche a pagina caricata e al ritorno indietro.** Sono i due momenti in cui una
  posizione decisa prima viene sovrascritta dopo senza che nessuno sbagli nulla: i caratteri web che
  arrivano tardi, e il browser che **ripristina da solo** la posizione dei contenitori che scorrono —
  una cortesia per le liste lunghe che qui rimette l'atleta dove era partito invece che su oggi.

### L'etichetta dice due cose, e una delle tre è accesa

Il nome dice il rapporto con oggi, l'intervallo dice i giorni. **Un nome si legge di sfuggita e si
scambia; «8 – 14 set» no.** Le settimane più lontane di una non hanno un nome — *«fra tre settimane»*
è un conto da rifare ogni volta — e restano con il solo intervallo.

E quella di oggi porta una **pastiglia piena** nel colore dell'accento invece del grigio delle altre
due. Una forma piena, non solo un colore: il colore da solo si perde fra sette colonne che sono già
dell'accento, mentre una forma si riconosce prima di essere letta — ed è l'unica delle tre a portarla,
che è tutto il punto.

### E il passato è grigio

*«I cerchi delle icone della settimana passata rendili grigi, così si capisce sicuro che sono cose
scadute e vecchie.»* L'etichetta lo dice a parole; questo lo dice senza parole, che è il canale che si
legge per primo su una striscia di sagome.

**Un filtro e non una tavolozza parallela.** Gli stati sono tre — fatto, da fare, saltato — più il
secondo accento delle date segnate: riscriverli tutti in grigio vorrebbe dire quattro regole da tenere
in pari con quelle vere per sempre, e la quinta che qualcuno aggiunge domani resterebbe colorata in
mezzo alle altre. Il filtro toglie il colore a qualunque cosa ci sia dentro, compresa quella di
domani. L'opacità è la metà del messaggio: sbiadito vuol dire *passato*, mentre il grigio da solo si
legge anche come *disattivato*.

Sui figli della colonna e non sulla colonna, così la tessera e il suo spessore restano la stessa
materia delle altre settimane. E **solo all'indietro**: le settimane future restano a colori, perché
non sono scadute — devono ancora arrivare, che è il contrario di ciò che la regola vuole dire.

---

## 2026-09-13 (21) — Un riflesso ha una lunghezza sua

*«L'effetto metallico sui box più grandi non va bene: è troppo lunga la sfumatura e sembra solo
scolorito e slavato. Dagli la stessa lunghezza e gradiente dei box più piccoli.»*

Le fermate erano **percentuali**, quindi la stessa sfumatura si comprimeva in novanta pixel su una
casella e si stirava su seicento in una carta alta. Su una casella si leggeva come un riflesso; su una
carta diventava una transizione così lenta da non essere più luce — solo un colore che cambia.

**Un riflesso ha una lunghezza sua, non una frazione dell'oggetto.** La luce che batte sul bordo alto
di una lastra illumina i primi centimetri allo stesso modo, che la lastra sia alta dieci centimetri o
un metro. Adesso è così: settantotto pixel di lucentezza dal bordo alto e sessantaquattro di
spegnimento da quello basso, su ogni riquadro, e nel mezzo il colore proprio.

Servono **tre strati invece di una sfumatura sola**, ed è quello che permette di ancorare i due capi:
la lucentezza parte dal bordo alto, lo spegnimento parte da quello basso (348 gradi è 168 più mezzo
giro, cioè lo stesso asse letto dall'altra parte) e sotto c'è il colore pieno. Con una sfumatura sola
i due capi sono legati fra loro e uno dei due deve cedere. In bianco e nero con alfa e non in
`color-mix`, così gli stessi due strati funzionano su qualunque `--solid` — compreso quello tinto del
giorno con una data segnata — senza una variante per colore.

### E il grigio del passato va schiarito, non spento

*«Grigio più chiaro, se no le icone si leggono male.»* Era `grayscale` più opacità 0,62, e il
risultato era illeggibile: il cerchio di una seduta fatta è pieno con una sagoma **scura** dentro —
su tema scuro `--on-accent` è nero — quindi togliere colore e poi smorzare avvicinava il cerchio al
fondo della pagina e lasciava una sagoma nera dentro un grigio scuro. Due scuri uno sull'altro.

`brightness` lavora solo dove c'è qualcosa da schiarire: una sagoma quasi nera moltiplicata resta
quasi nera, mentre il cerchio grigio medio sale. **Il contrasto fra i due cresce invece di calare**,
che è il contrario di quello che fa l'opacità. L'opacità resta ma appena accennata: serve a dire
*passato*, e a 0,62 diceva *disattivato* — un'altra cosa, e per giunta illeggibile.

Su tema chiaro il verso è opposto e per la stessa ragione: non c'è niente da schiarire — il cerchio
grigio medio sta già su una tessera bianca, e alzarlo lo farebbe sparire nel fondo — quindi si abbassa
appena, che è il verso in cui su un piano chiaro una cosa vecchia si allontana.

---

## 2026-09-13 (22) — Il passato ha un disegno suo, non un filtro

*«Cambiamo approccio, perché nel chiaro è ancora illeggibile: rendili due cerchi vuoti con dentro
l'icona. Bordo del cerchio nero e icona nera nel tema bianco, bordo bianco e icona bianca nel tema
scuro.»*

Sono **due tentativi** che questa regola sostituisce, e vale la pena scriverlo perché fallivano
entrambi per la stessa ragione. Prima `grayscale` più opacità: il cerchio pieno diventava grigio scuro
e la sagoma dentro restava scura — due scuri uno sull'altro. Poi `grayscale` più `brightness`:
leggibile sul tema scuro e ancora illeggibile su quello chiaro, dove non c'era niente da schiarire.

**Il difetto era il metodo.** Un filtro prende una cosa disegnata per essere letta in un modo e la
sposta: il risultato dipende da dove partiva, quindi funziona su un tema e non sull'altro, e per
aggiustarlo servono due filtri diversi che si rincorrono. Il passato ha invece bisogno di un disegno
**suo** — cerchio vuoto, bordo e sagoma nell'inchiostro della pagina — e allora non c'è niente da
correggere per tema: `--ink` è già *nero sul chiaro, bianco sullo scuro*, quindi una riga sola dice
tutte e due le cose e non possono separarsi. Il contrasto è anche il massimo disponibile, perché il
cerchio è vuoto e la sagoma sta direttamente sul fondo della tessera.

La tessera perde anche la sua tinta: un fondo nel colore dell'accento sotto un cerchio vuoto è
esattamente il segnale che la regola serve a togliere.

### E le sagome di una colonna sono tutte dello stesso colore

*«Voglio icona bianca nel pallino colorato per tema scuro e icona nera per tema chiaro; non voglio
questa differenza nelle icone.»*

Il cerchio pieno usava `--on-accent`, cioè *il colore che si legge sull'accento*, che sul rosa è nero
in tutti e due i temi. Sembra la scelta giusta e produceva una differenza visibile a occhio nudo:
dentro il cerchio la sagoma era scura, e le discipline in più sotto — che prendono `--ink` — erano
bianche sul tema scuro. Due icone della stessa colonna, due colori.

Ora il cerchio pieno prende `--ink` anche lui. Le sagome di una colonna sono dello stesso colore, e
quel colore è quello di tutto il resto della pagina invece di dipendere dall'accento scelto.

---

## 2026-09-13 (23) — L'anello sollevato, provato e annullato

*«Dai spessore e ombra anche all'anello della condizione, ma qua voglio che sembri proprio sollevato
dal piano e non appoggiato sopra: ombra sfalsata staccata, coerente con le altre ombre.»*

**La differenza fra appoggiato e sollevato è uno strato, e va tolto invece che aggiunto.** Ogni altra
superficie della pagina ha tre ombre, e la prima — corta, quasi netta, sotto l'oggetto — è l'ombra di
contatto: è quella che dice *«qui tocca»*. Sull'anello non c'è. Un oggetto in aria non ha un punto di
contatto da segnare, e lasciarcelo è esattamente ciò che fa sembrare appoggiata una cosa che si
vorrebbe sospesa.

**E l'ombra si stacca perché lo scostamento supera la sfocatura**: dieci e sedici pixel contro
quattordici di raggio, quindi fra la sagoma e il suo bordo scuro resta una striscia di fondo pulito.
È quella striscia l'aria sotto l'anello. Con una sfocatura più larga dello scostamento i due si
toccano e l'effetto muore.

Direzione e verso restano quelli di tutte le altre — in basso a destra, luce dall'alto a sinistra —
e l'unica cosa che la distingue è che è più lontana e più morbida, che è il modo in cui un'ombra dice
quanto è alto l'oggetto.

### `drop-shadow` e non `box-shadow`, e qui è obbligatorio

`box-shadow` segue la scatola: sotto un anello disegnerebbe l'ombra di un quadrato o di un disco
pieno. `drop-shadow` segue quello che c'è davvero disegnato — e l'ombra di un anello è un anello.

Lo spessore sono **tre passi da un pixel incatenati**: ogni `drop-shadow` si applica al risultato del
precedente, quindi tre scostamenti da uno danno una spazzata continua di tre e non tre copie staccate.
Stesso principio delle tessere, con lo strumento che segue la sagoma.

**Un rischio verificato invece che assunto.** `.gauge svg` ha `overflow: visible` e i raggi della
scintilla sono disegnati fuori dal riquadro, a `x=142` in un `viewBox` da 140: un filtro CSS ritaglia
alla propria regione, e la regione predefinita avrebbe potuto tagliarli. Renderizzato con i raggi
dentro: non vengono tagliati.

### E poi è stato tolto, guardandolo

*«Non ci siamo, l'anello è orribile così: annulla lo spessore e l'ombra dell'anello.»* Con la
schermata davanti, e aveva ragione.

**Perché non funziona su un anello**, che è la parte che vale la pena ricordare. Le tessere sono
superfici piane: hanno una faccia rivolta a chi guarda e un fianco, e un fianco disegnato sotto la
faccia è quello che si vedrebbe davvero. L'anello non è una superficie piana — è un anello — quindi
«sotto» non è un posto solo: la spazzata in basso a destra scava l'arco da una parte e lo ingrossa
dall'altra, e sulla metà in ombra il colore proprio si mescola al nero producendo **un marrone che non
è in nessuna tavolozza**. Il gradiente del marchio, che è la cosa per cui questo anello esiste, veniva
sporcato dal suo stesso spessore. E l'ombra staccata di un anello è un anello: cadendo di sedici pixel
finisce sopra il numero al centro, che è il dato che tutta la pagina esiste per mostrare.

La regola generale, scritta anche accanto al codice: **un oggetto curvo e cavo non si solleva con gli
strumenti con cui si solleva una tessera.** L'anello resta con il suo alone morbido e il drop-shadow
che l'arco ha sempre avuto — non è un'omissione, è una decisione presa guardando.

---

## 2026-09-13 (24) — L'inchiostro si sceglie da ciò che c'è sotto, non dal tema

*«Per le tonalità più chiare torna al nero nell'icona, se no è invisibile: metti il colore che risalta
meglio, fra bianco e nero, in base alle tonalità e allo sfondo.»*

**Un errore mio, andato in produzione.** La sagoma dentro il cerchio pieno prendeva `--on-accent`.
Poi è diventata `--ink` su richiesta — *«voglio icona bianca nel pallino colorato per tema scuro… non
voglio questa differenza nelle icone»* — perché dentro il cerchio la sagoma era scura mentre le
discipline in più sotto, che prendono `--ink`, erano bianche.

Con il rosa funzionava. Con il verde, il lime, il menta e il bianco no: `--ink` sul tema scuro è
bianco, e una sagoma bianca dentro un cerchio verde chiaro non si vede.

**La lezione: l'inchiostro non si sceglie in base al tema, si sceglie in base a cosa c'è sotto.**
`--ink` è l'inchiostro della pagina, giusto su una tessera; `--on-accent` è l'inchiostro sul
riempimento pieno, e lì sotto c'è quello. La «differenza fra le icone» che sembrava un difetto era la
cosa giusta: due sagome su due fondi diversi devono avere due colori, o una delle due sparisce — ed è
sparita.

`--on-accent` non è «nero»: è *il colore che si legge sull'accento*. Vale scuro per tutti e sei i
fluorescenti, che sono chiari, e diventa chiaro da solo sull'unica tavolozza con l'accento scuro
(mono in tema chiaro, dove l'accento è il nero quasi pieno del testo). Una regola sola, nessuna
tavolozza da ricontrollare a mano, e il caso limite già coperto.

Verificato renderizzando quattro tavolozze — verde, lime, mono e rosa — invece di fidandosi del
ragionamento: è il ragionamento che aveva prodotto l'errore.

---

## Nota operativa — il deploy non è mai stato fermo

Riferito: *«verifica il deploy perché è sempre uguale.»* Controllato su Railway: ogni commit ha
costruito e pubblicato senza un fallimento. **Una build impiega circa sei minuti**, e in quella fascia
oraria i commit uscivano ogni tre o quattro: le schermate arrivavano sistematicamente una o due
versioni indietro rispetto all'ultimo push. Scritto qui perché il prossimo che vede la stessa cosa non
rifaccia l'indagine: si guarda `list-deployments` e si confronta il `commitHash` in produzione con
quello locale, invece di dedurre dallo schermo.

---

## 2026-09-14 (25) — Su fondo chiaro il fianco della barra è chiaro

*«Quando lo sfondo è chiaro, lo spessore della barra deve essere chiaro: bianco con ombreggiatura —
dinamica anche sul bordo stesso, se no bianco su bianco non si vedrebbe nulla.»*

Il nero era stato scelto per una ragione sola: **non è un colore in competizione** con la faccia a
tinta piena della barra. Su una pagina chiara quella ragione si rovescia — un fianco nero sotto una
barra arancione appoggiata su una carta bianca non è l'ombra di un oggetto, è una fascia di
inchiostro. In tema chiaro gli oggetti di questa pagina sono chiari, e il fianco di una tessera
bianca è bianco appena sporcato: è così che si legge come spessore.

**E qui la rampa serve, al contrario del nero.** Sul tema scuro non c'è rampa e non è una
dimenticanza: un fianco nero è già al fondo della scala e non ha dove sfumare. Un fianco bianco su
una pagina quasi bianca, se resta bianco per sei pixel, **non ha un bordo**: sparisce nel fondo e lo
spessore semplicemente non c'è — è il «bianco su bianco» del report, previsto nella richiesta stessa.

La rampa scende dal bianco pieno accanto alla faccia fino a un grigio medio sul bordo esterno. È la
faccia che si volta, ed è anche l'unica cosa che dice dove finisce l'oggetto: l'ultimo passo è il più
scuro di proposito, perché fa da contorno — il lavoro che sul tema scuro fa il fondo della pagina.

Le tre ombre cambiano con lui, molto più leggere: una che regge sul nero diventa una macchia sporca
sul bianco.

---

## 2026-09-14 (26) — Le icone della barra: tre tentativi, e restano piatte

*«Queste icone proviamo a farle sembrare in bassorilievo e vediamo come vengono.»* Poi, sui mockup:
*«Il problema è che nel bassorilievo mi stai mostrando anche uno spessore che in realtà sarebbe
coperto se fosse realmente incassato.»*

**L'osservazione era esatta e il difetto era di strumento, non di regolazione.** Un'incisione si vede
solo dentro la propria impronta: tutto ciò che esce da lì è un labbro che sporge, cioè un rilievo con
il contorno. E le `drop-shadow` del foglio di stile dipingono **per forza dietro e fuori** la sagoma —
quindi con quelle un solco non si può disegnare. Si disegna una sagoma con due copie sfalsate attorno,
che è precisamente quello che si vedeva nel primo mockup.

Il solco lo disegna un **filtro SVG**: prende l'alfa della sagoma, la sposta di un pixel e la sottrae
da se stessa. Quello che resta è una mezzaluna larga un pixel lungo **un solo bordo, dentro il
tratto**. Due volte in due direzioni opposte — la parete in ombra in alto a sinistra, quella
illuminata in basso a destra, perché la luce di questa pagina viene da alto-sinistra e in un *solco*
la parete che la riceve è quella lontana, al contrario di uno sbalzo.

**Il corpo del glifo prende `currentColor`, cioè il colore della barra**: il fondo di un solco è la
stessa lamiera. Se restasse scuro sarebbe una sagoma dipinta con due bordi, non un incavo. È anche
ciò che rende il filtro indipendente dalla tavolozza — il fondo segue l'accento dell'atleta senza una
regola in più.

### Tre decisioni che non sono estetica

**28 pixel e tratto 2,8 sono una condizione necessaria.** Le due pareti sono larghe un pixel
ciascuna, e dentro un tratto da 1,8 non ci stanno: la parete chiara mangia tutto e il glifo torna a
leggersi come una sagoma piena. Chiesto anche direttamente — *«possiamo ingrandire un po' le icone e
farle leggermente più spesse»* — ed è la stessa cosa vista da due parti.

**Due filtri e non uno, perché su fondo chiaro i valori non si ribaltano: si ricalcolano.** Una parete
bianca su una barra chiara sparisce, quindi lì la luce cala e l'ombra sale. È la stessa trappola del
fianco bianco su fondo bianco della voce precedente.

**`@supports` attorno alla regola, e non è cerimonia.** Il glifo ora è del colore della barra: su un
browser che non applicasse il filtro si vedrebbe una sagoma del colore della barra sopra la barra,
cioè **niente**. Con la guardia, senza filtro le icone restano esattamente come sono sempre state —
inchiostro attenuato su tinta piena.

E il contenitore dei filtri è fuori dal flusso: un `<svg>` in linea, anche a dimensione zero, crea
comunque una riga di testo dove si trova, e quella riga sposterebbe di qualche pixel tutto ciò che
gli sta sotto.

### E l'incisione è stata tolta, guardandola in produzione

*«Non deve essere bianco ma sempre nero. Comunque l'incisione non va bene, sporca troppo e sembrano
solo icone sfocate. Prova con rilievo, icona sempre nera, bordo nero-grigio e scuro con ombra.»*

Il filtro era corretto e **inutilizzabile**. Due pareti da un pixel dentro un tratto sottile non sono
un solco: sono un bordo mosso. E su un fondo acceso la parete chiara vince sempre, quindi il glifo si
schiariva invece di scavarsi — l'opposto di quello che un incavo dovrebbe fare. Il glifo del colore
della barra, poi, è la conseguenza *corretta* di un incavo e la cosa sbagliata da vedere.

**Quindi rilievo, e con lo strumento giusto per un rilievo.** Un oggetto che sporge si vede fuori
dalla propria impronta, che è esattamente ciò che una `drop-shadow` sa fare — la stessa cosa che
rendeva impossibile l'incavo la rende naturale qui. Il glifo resta l'inchiostro pieno e non cambia
mai; lo spessore è spazzato in basso a destra come quello delle tessere; l'ombra è l'ultima e sta più
in là, ed è quella che stacca il glifo dalla barra — senza, lo spessore da solo si legge come un
doppio contorno.

**Il fianco è grigio e non nero, ed è una necessità.** La faccia è già nera e sotto il nero non c'è
niente verso cui scurire. È anche fisicamente giusto: su un oggetto scuro il fianco è la parte che
raccoglie la luce diffusa del fondo acceso su cui poggia.

Il filtro SVG dell'incisione è stato **rimosso**, non lasciato a dormire: era l'unico a usarlo.

### E anche il rilievo è stato annullato

*«Annulla il commit sulle icone della barra, torna a icone piatte, e box del microfono in rilievo.»*

**Perché nessuno dei tre poteva funzionare, ed è la cosa da ricordare prima di riprovarci.** Un volume
si legge su una *superficie*: una tessera ha una faccia larga abbastanza da mostrare un fianco e
un'ombra senza che quelli coprano ciò che c'è sopra. Un glifo da ventiquattro pixel è quasi tutto
bordo — due pixel di spessore e una sfocatura d'ombra sono la metà del tratto, quindi non aggiungono
un volume alla sagoma: **la ingrossano**. È lo stesso motivo, visto da tre angoli diversi, per cui il
labbro sporgeva, per cui l'incisione sfocava e per cui il rilievo appesantiva.

Il volume in questa barra ce l'hanno gli **oggetti** — la barra stessa, il tasto del microfono — e le
icone ci stanno sopra come **segni**. È la divisione che regge, e la richiesta finale la dice
esattamente: icone piatte, box del microfono in rilievo.

Restano le due cose chieste a parte e tenute: ventiquattro pixel e tratto 2,4, cioè un filo più
grandi e più spesse di com'erano. Quella richiesta non è stata annullata, e il rilievo non c'entrava.

### Il tasto del microfono, invece, il rilievo lo regge

È l'oggetto giusto a cui darlo: è una superficie e non un segno, quindi ha una faccia larga
abbastanza perché un fianco si veda senza mangiarsi ciò che porta sopra.

Lo spessore è del **suo** colore e non nero — la regola del domino: il fianco di una tessera è la
stessa materia vista dove prende meno luce. La faccia è scura, quindi il fianco va verso il nero di
poco per volta, in tre passi da un pixel spazzati, così la sagoma sfalsata resta in contatto con
quella sopra e gli angoli arrotondati si chiudono da soli. In basso a destra come ogni altro fianco
della pagina: è l'unico oggetto che sta *sopra* la barra, e se il suo fianco cadesse da un'altra parte
tradirebbe tutto il resto.

### Il metodo, che qui ha funzionato

Cinque varianti renderizzate e ingrandite a 4× **prima di scrivere una riga di codice
dell'applicazione**, su richiesta esplicita: *«dai un mockup di come verrebbero in bassorilievo e come
in rilievo, prima di committare, così decido»*. È stato quel giro a far emergere il labbro sporgente —
un difetto che in un diff sarebbe stato invisibile e che a dimensione reale si sarebbe notato solo
come «non sembra incassato», senza sapere perché.

**E quello che il mockup non poteva dire.** L'incisione a 4× era convincente e a dimensione vera non
lo era: «sporca troppo». Un ingrandimento mostra se una cosa è costruita bene, non se funziona alla
misura in cui la si guarda — e per quello serve il telefono. Il mockup non sostituisce il deploy,
gli toglie i giri a vuoto.

---

## 2026-09-14 (27) — La banda bianca sopra l'intestazione

*«Ma rimane quella banda bianca?»* — applicazione in tema scuro, e sopra l'intestazione una fascia
bianca con l'ora e la batteria.

Non è la pagina: è **la barra di stato di iOS**, e iOS **non guarda `theme-color`** quando
l'applicazione è aperta dalla schermata Home. In quel caso legge soltanto
`apple-mobile-web-app-status-bar-style`, e senza quel tag il valore predefinito è `default` — cioè
proprio la fascia bianca. Il `theme-color` che c'era continua a servire per Chrome, Android e il
browser normale: non era sbagliato, era il tag di un altro caso.

**`black` e non `black-translucent`**, e la differenza è concreta: `translucent` toglie la barra dal
flusso e la pagina le passa sotto, quindi l'intestazione finirebbe dietro l'ora a meno di aggiungere
un riempimento in cima con `env(safe-area-inset-top)` — una modifica al telaio di ogni pagina per
guadagnare quaranta pixel. `black` è una fascia piena, non sposta niente.

Sul tema chiaro resta `default`: lì la fascia bianca non è un difetto, è il tema.

---

## 2026-09-14 (28) — Il puntino che aveva smesso di dire qualcosa

*«Cosa sono quei pallini rossi sopra le icone palestra?»* Era la domanda giusta, perché la risposta
onesta era: niente.

Il puntino stava nell'angolo del cerchio e si accendeva quando il giorno portava **più di una**
disciplina. **Non era inutile quando è stato scritto:** allora sotto il cerchio passavano i
*chilometri* di ciascuna e non le sagome, quindi era l'unico modo di sapere che il giorno ne aveva
una seconda. Da quando le icone sono scese lì sotto — per la richiesta *«non ha senso ripetere due
volte le stesse icone»* — il puntino si accendeva esattamente quando la cosa che annunciava era già
disegnata un centimetro più in basso.

**È la forma di residuo più difficile da vedere.** Non era codice morto: girava, si disegnava, aveva
le sue regole per ogni stato del giorno e una per il tema. Era codice **vivo che aveva smesso di dire
qualcosa** — e nessun test poteva accorgersene, perché il test che lo copriva verificava proprio che
ci fosse.

Tolto tutto insieme: il markup, le quattro regole di stile, e `hasMore()` sul DTO, che sarebbe
rimasto senza lettori.

**Il test è stato ripuntato, non cancellato.** Quello che conta davvero è che la seconda disciplina si
veda; adesso si vede da sé, e l'asserzione dice quello — più una sull'assenza del puntino, perché uno
rimesso per abitudine non farebbe fallire niente.

**Una trappola lasciata scritta nel foglio di stile:** `.week-more` esiste ancora ed è un'altra cosa —
il «e altre 4» della carta della condizione, un `<details>` che non ha niente a che vedere con la
striscia. Due componenti con lo stesso nome di classe: chi cercherà `week-more` per capire cosa fa
troverà prima la nota che li distingue.

---

## 2026-09-14 (29) — Il fondo è a tinta unita

*«Questo alone non mi piace, toglilo: sfondo tinta unita.»*

Erano tre macchie radiali fisse dietro a tutto — due nel colore dell'accento agli angoli alti e una
viola in basso — prese dal mockup di partenza.

**È anche l'ultimo pezzo di una direzione che la pagina ha abbandonato per gradi**, e vale la pena
scriverlo perché spiega perché l'alone aveva cominciato a dare fastidio proprio adesso. Le carte hanno
preso una faccia metallica e un fianco: cioè **materia e luce**. Un alone colorato dietro di loro è
l'altra cosa — **atmosfera** — e le due insieme si annullano: il fondo colorato toglie contrasto al
metallo, e il metallo fa leggere l'alone come una macchia. Su una superficie sola la luce viene da
alto-sinistra e il fondo non emette niente.

Il disegno di fondo vero e proprio (`body::after`) resta, e resta regolabile dall'atleta con i suoi
tre passi — pieno, attenuato, spento. Quello è una texture, non una luce, e non è mai stato il
problema.

---

## 2026-09-14 (30) — Via anche la texture, e con lei tutto il suo impianto

*«Togli la texture di fondo, abbiamo tolto il comando pieno attenuato e spento.»*

La storia in tre passi, perché spiega perché si arriva a cancellare una colonna. **V39** aveva aggiunto
`preferred_background` con i suoi tre valori e il suo CHECK, per l'illustrazione vettoriale dietro
alle pagine. **V67** ha messo tutti su `off` quando il disegno è uscito in attesa di uno nuovo, e i
tre bottoni sono spariti dal selettore dei colori — ma l'impianto è rimasto in piedi apposta, *«che è
esattamente quello che serve quando l'immagine arriva»*. Ora è uscito anche il disegno: la colonna non
ha più né un lettore né uno scrittore.

**Perché non valeva la pena tenerlo in caldo.** Un impianto conservato per una cosa che *forse*
arriverà è un impianto che nessuno mantiene ma che tutti devono attraversare: un parametro in più in
`updateAppearance`, un attributo in più sul tag `html`, una colonna `NOT NULL` che nessuno legge, un
enum importato da sei file e un argomento in più in dieci costruttori di prova. Il costo non è
riscriverlo — è mezza giornata — il costo è che **finché sta lì assomiglia a codice vivo**. E se
l'immagine arriva davvero, arriva in un'applicazione che nel frattempo ha scelto materia e luce al
posto dell'atmosfera: quel che servirà allora non è questo.

**Una colonna che nessuno legge non è neutra**, ed è il motivo della migrazione `V79` invece di
lasciarla lì: assomiglia a un dato. Chi arriva dopo la trova, la mappa, la mette in un modulo — e
ricostruisce una funzione che non c'è. Toglierla è l'unico modo di dire che non c'è.

### Le due prove che cambiano oggetto invece di sparire

`BrandLookTest` aveva due prove sull'illustrazione — che fosse un vettore piccolo, e che nessuna forma
fosse disegnata sopra un sussurro. Quelle sono sparite con il loro oggetto: non c'è più niente da
tenere in riga.

`WebSecurityIT` no, e la differenza è istruttiva. Quella prova nasceva da un guasto vero: il foglio
disegnava l'illustrazione anche sulla pagina di accesso, quella richiesta veniva rimandata a `/login`,
Spring Security se la ricordava come *saved request*, e la prima cosa che l'atleta vedeva dopo la
password era il file grezzo. **La regola non era sull'illustrazione, era su qualunque immagine il
telaio disegni prima dell'accesso** — e il marchio è esattamente una di quelle. La prova cambia file e
resta: se domani qualcuno chiudesse `/img` dietro l'autenticazione, il guasto tornerebbe identico con
un'altra immagine.

---

## 2026-09-14 (31) — Navy: prima una tavolozza, un'ora dopo il fondo di tutti

### La tavolozza navy

*«Voglio testare uno sfondo blu navy scuro con l'arancione.»*

È **l'unico accento che porta anche il fondo**, e per questo si chiama con il colore della pagina e
non con quello dell'accento: sceglierlo non cambia la tinta dei numeri, cambia la stanza.

**Non basta cambiare `--bg`.** Carte, barre e pannelli sono tre gradini sopra il fondo, e lasciarli
grigi su un fondo blu li fa leggere come ritagli incollati sopra invece che come piani della stessa
stanza. Ognuno è il navy schiarito di poco, con la stessa distanza che hanno nell'antracite. Anche
`--line-soft` cambia: un bordo grigio su una superficie blu è l'ultimo dettaglio che tradisce.

L'arancione non è nuovo — è lo stesso di `ORANGE` — ed è il complementare del blu, che è il motivo per
cui la coppia regge. `--accent-2` resta il giallo caldo: un secondo colore freddo su un fondo freddo
sparirebbe.

**Serve una migrazione per un colore** (`V80`) perché la colonna ha un CHECK che elenca i valori
ammessi, ed è quello che impedisce a un id scritto male di arrivare fino alla pagina. Un elenco chiuso
va riaperto ogni volta che si aggiunge un valore: è il prezzo, ed è la ragione per cui il vincolo
esiste.

### Volt e ice tornano pastiglie piene

*«Sistema queste due con pallino pieno del colore, lascia solo bianco e nero smezzato.»*

Erano mezzo nere e mezzo colorate perché **allora** volt e ice portavano anche un fondo loro —
l'asfalto verdastro e l'ardesia bluastra — e il mezzo cerchio lo diceva. Quei fondi sono usciti da un
pezzo (*«cambia tutti gli sfondi in antracite»*) e il disegno era rimasto a raccontare una cosa che non
succedeva più. **Un pallino che promette un cambio di pagina che non arriva è peggio di uno che non
promette niente.**

Con loro sono usciti i due blocchi CSS che riscrivevano l'antracite con l'antracite: venti righe che
non facevano nulla, e che a leggerle sembravano una personalizzazione. Il posto che occupavano è
esattamente quello che il blocco navy ha preso.

Navy invece il mezzo cerchio ce l'ha, ed è l'unico oltre al bianco e nero: perché è l'unico che fa
davvero quello che il disegno dice.

### E un'ora dopo il navy è diventato il fondo di tutti

*«Tutti gli sfondi scuri rendili blu navy scuro.»*

Il fondo scuro era antracite — un grigio quasi neutro — e prima ancora, per due tavolozze, un asfalto
verdastro e un'ardesia bluastra unificati proprio in quell'antracite. Adesso il navy è il fondo di
tutti, e quindi **torna a essere una decisione del tema e non dell'accento**.

**I gradini sono gli stessi, spostati in blocco.** Il fondo, la faccia della carta e il suo lato scuro
stavano a +8/+9/+10 e +3/+4/+5 l'uno dall'altro: quelle distanze erano state misurate contro il testo,
e sono state portate identiche sul navy. È la distanza a decidere se una carta si stacca dalla pagina,
non il colore — ricalcolare i passi a occhio sarebbe rifare una misura già fatta.

I veli chiari (`--line`, `--field`, `--track`) restano bianchi e non diventano azzurri: un velo bianco
su un fondo blu prende da sé la sua tinta, mentre un velo già azzurro su un fondo blu diventa una
macchia di colore invece di una schiaritura.

`theme-color` e il `manifest` si spostano con lui: sono i due posti in cui il fondo è scritto a mano
perché un `<meta>` non legge una variabile CSS.

### La tavolozza navy esce, un'ora dopo essere entrata

Con il fondo navy per tutti, quella tavolozza era **l'arancione con scritto sopra un fondo che ormai
avevano tutte**. Un doppione, e i doppioni qui non si tengono. `V81` riporta a `orange` le righe che
la usavano — è esattamente lo stesso accento, quindi chi l'aveva scelta vede la stessa identica pagina
il giorno dopo — e restringe di nuovo il CHECK: un valore ammesso dal database che nessuna schermata
può produrre, domani, si legge come una funzione da ricollegare.

### La lezione, che vale più della tavolozza

**Tre volte su tre, un fondo attaccato a un accento è finito per essere generalizzato a tutti**,
lasciando dietro codice che non faceva niente: prima volt e ice con l'asfalto e l'ardesia, poi i loro
blocchi ridotti a riscrivere l'antracite con l'antracite, poi il navy durato un'ora.

Un accento sceglie **due colori**; la stanza in cui si sta è un'altra scelta.

`AccentTest` è stato **girato** invece che cancellato: diceva *«una tavolozza che sposta le superfici
deve spostarle anche sulle pagine pubbliche»*, e ora dice **«nessun accento riscrive il fondo»** —
controllando ogni regola di ogni accento, in entrambi i modi di sceglierlo. L'unica eccezione resta il
bianco e nero in tema chiaro, e non è un fondo: è l'accento stesso che si inverte, perché l'estremo
neutro è definito rispetto al fondo.

### E una prova che si correggeva da sola nel modo sbagliato

`AccentTest.isStorable` leggeva il CHECK da un **nome di file fissato** — `V67`. Ma quel vincolo si
riscrive in una migrazione nuova ogni volta che si aggiunge un colore: il test continuava a leggere la
versione vecchia e falliva per un motivo che non c'entrava con il colore aggiunto. E il modo più rapido
di rimetterlo verde era aggiornare il nome a mano, cioè rifare ogni volta un lavoro che la macchina fa
meglio. È la trappola della «costante che si muove», applicata a un percorso invece che a un numero.

Adesso cerca l'ultima migrazione che nomina il vincolo, che è per definizione quella in vigore.

---

## 2026-09-14 (32) — Le caselle nel colore dell'accento: provate e annullate, e il difetto che ha fatto emergere

*«Queste schede facciamole dello stesso colore dell'accento (modifica di conseguenza i colori, i due
font e le icone dentro).»*

La casella diventa una tessera color accento: `--solid: var(--accent)`, inchiostro `--on-accent`,
etichetta **la stessa tinta al 76%** invece che il grigio `--mut2` — su una faccia colorata un grigio è
un terzo colore, e la gerarchia fra etichetta e valore si ottiene con due opacità della stessa tinta,
che è come si attenua qualcosa che sta *sopra* una superficie invece che accanto. L'icona passa da
`--accent` (che sul proprio colore è un'icona che non c'è) a `--on-accent`, e torna piena: l'85% serviva
ad attenuare un accento appoggiato su una superficie neutra.

L'inchiostro è dichiarato **una volta sola sulla tessera** e scende per eredità. Il valore, il giudizio
della seduta (`BUONA`) e la riga d'attesa sono tre figli scritti in tre punti lontani del foglio:
dichiararlo su ognuno vuol dire che il quarto, quando arriverà, sarà l'unico grigio su fondo colorato.

### Il difetto vero: un `var()` dentro una custom property si risolve dove è **dichiarata**

La prima stesura non è comparsa a schermo. Misurato: `--solid` calcolava `#ff009f`, `--accent`
calcolava `#ff009f`, e l'ultimo strato di `--metal-face` disegnava `rgb(14, 22, 37)` — il blu notte
della pagina.

`--metal-face` e le tre rampe `--lift-edge*` leggono `--solid`, ed erano dichiarate su `:root`. Un
`var()` dentro una custom property viene sostituito **al momento in cui si calcola quella custom
property**, cioè su `:root`: il valore che poi eredita agli elementi ha già il `--solid` della radice
incollato dentro. Ogni `--solid:` scritto su un elemento in quel foglio — la carta, `.tile`, la colonna
della settimana, il giorno con una gara, la barra — **non ha mai fatto niente**.

Non si rompe niente, ed è questo il punto: la faccia si disegna, il fianco si disegna, sono solo sempre
del colore della pagina. Il valore di ripiego è `--surface-2`, che sta bene dappertutto, quindi per
mesi «la regola del domino» è sembrata funzionare. È venuto fuori solo perché l'accento è un colore che
con la pagina non si confonde — e con un misurino, non con uno screenshot: a occhio quella tessera era
«un po' spenta».

La cura è dichiararle su `*` (più i due pseudo), così ogni elemento le ricalcola con il **proprio**
`--solid`. `--solid` resta su `:root`, perché quello si eredita davvero ed è il ripiego dei
novantanove elementi che non lo toccano. Le ombre che non leggono `--solid` — `--shadow-card`,
`--edge-lit`, `--shadow-panel` — restano dov'erano: non hanno il problema, e ricalcolarle su ogni
elemento sarebbe lavoro per niente.

`SolidIsPerElementTest` lo tiene fermo, ed è nato guardando da che parte si sarebbe rotto: rimettere
quelle quattro righe in `:root` sembra più ordinato e non rompe niente di visibile. Toglie i commenti
prima di cercare, perché il commento che spiega il difetto nomina `:root` e `--metal-face` più volte —
la trappola di sempre.

### Effetti collaterali, guardati uno per uno

Riparando il meccanismo, gli otto `--solid` per elemento si sono accesi tutti insieme. Reso in
Chromium prima e dopo, affiancato, nei due temi: `.tile` e la colonna della settimana prendono la
faccia di `--field` (una velatura invece del blu pieno) e il loro fianco diventa più leggero;
`.running-workout`, `.next-planned` e `.week-next-event` prendono l'8-9% di accento che il foglio
dichiarava da sempre. Nessuna regressione, e tutte e sette le tavolozze rese nei due temi: l'inchiostro
regge anche su volt e su bianco e nero, che sono i due estremi.

### Un duplicato che il difetto teneva nascosto

`.metric` era scritta **due volte**, nella sezione «activity detail» e trecento righe più in basso in
quella dell'ultima seduta: stessa specificità, vinceva la seconda, e la prima era già mezza morta senza
che si vedesse. La faccia dell'accento era finita in quella morta. Sono le stesse caselle — stessa
griglia, stesse classi, stessi dati — e adesso sono una definizione sola, dove sta il componente.

### E l'editor della palette che sbordava

*«Aggiusta editor palette perché è sbordato.»* Il pannello era `position: absolute` dentro un
`.appearance` `position: relative`: si misurava su una pastiglia larga una quarantina di pixel
appoggiata al bordo destro della barra, e crescendo verso sinistra con sette pastiglie da 44 arrivava a
330 — su un telefono da 390 il bordo sinistro finiva **fuori**. Nessun valore era sbagliato: era
sbagliato il righello. Tolto `position` da `.appearance`, il pannello si misura su `nav.top`, che è
largo al massimo 520 ed è centrato, e da lì non può uscire.

`LanguageSwitcherTest` è stato **ripuntato**, non cancellato: controllava che `.appearance` fosse
posizionato, adesso controlla che lo sia `nav.top`. Quello che deve restare vero è che *qualcosa* lo
sia — senza nessun antenato posizionato il pannello si misurerebbe sulla finestra e su un desktop la
attraverserebbe tutta.

### E un'ora dopo sono tornate come prima

*«Annulla il commit sulle caselle con accento della palette, riportale come prima.»* Viste in
produzione, e rifiutate. Le caselle tornano alla faccia della pagina, all'etichetta `--mut2`,
all'icona nell'accento all'85%.

**Il colore se ne va, il difetto no.** Quello che l'accento ha fatto emergere — il `var()` che si
risolveva su `:root` — resta riparato, con il suo test: è un difetto di meccanismo che non aveva
niente a che fare con il colore, e rimetterlo dentro per simmetria vorrebbe dire ributtare via la
sola occasione che ha avuto di farsi vedere in mesi. Restano riparati anche il duplicato di `.metric`
e l'editor della palette, che erano due lavori diversi finiti nello stesso commit.

**Il ripristino non è la dichiarazione, è ciò che si vedeva.** `.metric` dichiarava
`--solid: var(--field)`, ma quella riga non è mai stata in vigore: la faccia che l'atleta ha davanti
da mesi è quella opaca di `--surface-2`. Ora che il meccanismo funziona, «ripristinare la
dichiarazione» avrebbe cambiato l'aspetto invece di confermarlo — quindi `--solid` è scritto
`var(--surface-2)` per esteso, con il perché accanto, così il prossimo che legge *«com'era prima»*
non lo ripristini all'incontrario. Verificato rendendo la carta nei due temi con il foglio di prima e
con quello di adesso e confrontando le due immagini pixel per pixel: nessuna differenza.

**Quello che resta scritto, per il giorno in cui si riprovasse:** su una faccia colorata l'etichetta
si attenua con la *stessa* tinta a un'opacità più bassa e mai con un grigio, che sarebbe un terzo
colore; e l'icona non può restare dell'accento, perché un'icona del colore del fondo su cui sta è
un'icona che non c'è. Sono le due righe che erano il lavoro vero, e sono nel commento della regola —
non nella cronologia, dove nessuno le ritroverebbe.

---

## 2026-09-14 (33) — Il generatore orientato all'obiettivo: la prima pietra, e l'interruttore per toglierla

*«Passare da un configuratore manuale a un generatore orientato all'obiettivo trasforma Hybrx da un
semplice diario a un vero e proprio motore di programmazione. L'utente definisce la destinazione,
Hybrx calcola il percorso.»* E, subito dopo: *«Maratona e Hyrox rappresentano il banco di prova
perfetto per l'algoritmo.»*

### Dove mancava il pezzo

L'applicazione sapeva già due cose e non sapeva tenerle insieme. Sapeva che c'è **una gara il 20
dicembre** (`athlete_events`, dalla voce 77) e sapeva **cosa c'è in calendario martedì**
(`planned_sessions`). Fra le due non c'era niente: nessuna riga diceva *«questo è un blocco di dodici
settimane verso quella gara»*.

Senza quella riga ogni settimana è un'isola. Il coach non può sapere se è presto o tardi; la striscia
in home non può dire dove si è arrivati; e soprattutto **una seduta saltata non ha un contesto
rispetto a cui essere rimodulata** — che è esattamente ciò che l'atleta chiede quando dice che l'AI
non deve spostare il martedì al mercoledì accumulando fatica.

C'era già anche mezzo generatore: `PlanProposalService` chiede al modello una settimana e la fa
accettare o spostare. È **profondo una settimana**, e non sa di essere dentro qualcosa.

### La periodizzazione è un conto, e i conti si fanno in Java

*«L'AI scompone i mesi rimanenti in blocchi di periodizzazione.»* No: la scompone `Periodisation`, ed
è la regola di questa casa — **non far derivare un numero al modello**. Un modello a cui si chiede di
dividere diciassette settimane in quattro fasi restituisce una divisione *plausibile*, non la stessa
divisione due volte. L'atleta che apre l'applicazione martedì e giovedì deve leggere lo stesso
numero, e la striscia e il coach devono dire la stessa cosa. Al modello resta **cosa mettere dentro**
una settimana, che è un giudizio; **quale settimana sia** è un'operazione.

**Si conta dalla fine.** Lo scarico di una maratona sono le ultime tre settimane qualunque sia la
lunghezza del blocco: contato dall'inizio, un blocco da dieci e uno da venti finirebbero con scarichi
diversi, che è il modo esatto in cui si arriva stanchi al via. Quindi si parte dal giorno della gara
e si risale — scarico, picco, costruzione — e alla base resta quello che avanza. La base è l'unica
fase che può allungarsi, ed è giusto: è l'unica in cui il tempo in più si spende senza rischio.
`PeriodisationTest` lo verifica su tutte e tre le gare da 1 a 40 settimane.

**Lo scarico chiude una fase, non la spezza a metà.** La prima stesura contava ogni quattro
settimane. In un blocco da dodici lo scarico cadeva sulla settimana 4 — cioè sulla prima settimana di
accumulo, quella in cui il carico deve salire — e l'etichetta avrebbe detto *«scarico»* nel punto in
cui l'esempio dell'atleta dice *«Settimana 4 di 12: Accumulo Volume»*. Un'etichetta che mente è
peggio di nessuna etichetta, e questa mentiva per costruzione.

**Il percorso non è salvato.** Le settimane si ricalcolano dalle due date ogni volta che servono.
Salvarle vorrebbe dire avere due verità sullo stesso fatto, e la prima volta che una data si sposta
sarebbero due verità diverse.

### La via di ritorno è un interruttore, non un tag

*«Sempre pronti a tornare alla versione base (che è l'attuale).»* Il tag c'è —
`base-v1-configuratore-manuale`, e il ramo `base/configuratore-manuale` sul remoto — ma **un tag è un
punto di ritorno per chi scrive il codice, non per chi ha l'applicazione aperta**: rimette a posto il
repository in un minuto e l'applicazione in sei, che è quanto ci mette una build.

La via di ritorno vera è `PLAN_GENERATOR_ENABLED=false`. A interruttore spento
`MacroCycleService` **non legge nemmeno le sue tabelle** — non è efficienza, è la definizione di
"spento": un generatore che legge e poi butta via il risultato è acceso con un filtro davanti, e un
filtro si dimentica in un ramo. `TheWayBackTest` lo prova, perché un interruttore mai azionato è un
interruttore che si scopre rotto nel momento in cui serve.

E **spegnere non cancella**: le righe restano e tornano riaccendendo. È la differenza fra una prova
che si può interrompere e una che si può solo subire. La migrazione `V82` è additiva e basta: una
tabella nuova, nessuna colonna tolta, nessuna tabella esistente toccata.

### Quello che un test ha trovato prima di noi

`AccountResetTest` è caduto sulla tabella nuova: *«macro_cycles non è né cancellata dal reset né
elencata come deliberatamente tenuta — decidi quale delle due»*. È il test che deriva la propria
lista dallo schema invece di ripeterla, ed è servito al primo colpo. Il blocco si cancella, e prima
di `athlete_events` a cui punta: un contratto con una data non può sopravvivere a *«ricomincia da
capo»*, e sarebbe anche l'unico modo di ritrovarsi con un'etichetta «settimana 4 di 12» sopra una
striscia vuota.

### Cosa NON è stato fatto, e perché

Questa voce copre **la prima pietra**: il blocco, la periodizzazione, l'etichetta in home,
l'interruttore. Non copre il resto della richiesta, ed è deliberato — quel resto dipende tutto dalla
stessa cosa mancante.

**`PlannedSession` è piatta**: sport, data, chilometri, minuti, nota. Non ha posto per riscaldamento,
fase attiva, recupero e defaticamento, né per ripetizioni, passo bersaglio, watt o stazioni. Il
costruttore a blocchi, la griglia delle ripetute (`6x1000m @ 4:15 con 90s rec`), la card ibrida che
alterna fasce azzurre e magenta, i tag cromatici sul calendario e il *pace drop* letto dal `.FIT`
**non si possono costruire prima che una seduta abbia dei blocchi da contenere**. Costruire l'interfaccia
su una seduta piatta vorrebbe dire scriverla due volte.

I **massimali specifici di Hyrox** (Squat, Sled Push, Wall Balls) non sono colonne di `macro_cycles`
per la stessa ragione: sono un elenco, e un elenco non si modella in colonne. Arrivano con la
struttura a blocchi, che sa già rappresentare «un movimento, un carico, delle ripetizioni». Finché non
c'è, il generatore usa il passo e il chilometraggio di partenza, che sono i due numeri che servono per
cominciare — e il secondo, *«il chilometraggio massimo gestito nel mese precedente»*, è già una
colonna, perché è il numero che impedisce di scrivere una prima settimana da sessanta chilometri a chi
ne faceva venti.

Le tappe successive stanno in `docs/BACKLOG.md`, in ordine di dipendenza.

---

## 2026-09-14 (34) — «Chiedi un programma di allenamento»: dodici settimane, sfogliabili, correggibili

*«Aggiungi collegamenti qua nominati "chiedi un programma di allenamento" e deve generare un
programma di 12 settimane, visionabili una ad una e chiedere feedback all'utente per poter fare
modifiche.»* Con un cerchio arancione sopra la carta **«la tua settimana»**.

### Il collegamento sta dove è stato cerchiato, e non accanto al bottone rosa

Due carte più su c'è già *«Chiedi una settimana a Hybrx»*. Metterli vicini sarebbe stato l'errore:
sono due domande diverse fatte in due momenti diversi — *«cosa faccio questa settimana»* la domenica
sera, *«dove voglio arrivare»* una volta sola e poi mai più — e due bottoni rosa identici sullo stesso
schermo, uno dei quali spende un'interazione con il modello, si premono per abitudine. Quindi: una
riga, non un bottone, dentro la carta indicata. E una voce nel menu, perché una destinazione
raggiungibile da un punto solo si trova per caso.

### Anche il contenuto delle settimane è un conto

`Periodisation` diceva *che settimana è*. `ProgrammeWriter` dice *cosa c'è dentro*: volume, giorni,
sedute, passi. Stessa scelta della voce 33 e per una ragione in più, che è **la seconda metà della
richiesta**.

Un feedback ha senso solo se, cambiando un ingresso, cambia quello che dipende da quell'ingresso **e
niente altro**. *«Troppo volume»* deve abbassare i chilometri e lasciare in piedi giorni, passi e
forma della periodizzazione. Con un rigeneratore stocastico cambia tutto, e l'atleta non sa più cosa
ha ottenuto — e la seconda volta non preme più. `ProgrammeWriterTest` verifica esattamente questo: a
parità di ingressi il programma è identico, e con il volume abbassato i giorni e i tipi di seduta non
si muovono di una riga.

Al modello resta il giudizio: perché questa settimana è così, cosa guardare, cosa fare se una seduta
va storta. Non i numeri.

### Quattro difetti trovati guardando l'uscita, non immaginandoli

Il generatore è stato reso in tabella e letto riga per riga, quattro volte. Ogni giro ne ha trovato
uno che il codice non tradiva:

1. **Il fondo facile più lungo del lungo.** Con quattro sedute c'è un solo fondo facile, e dividendo
   «quello che avanza» veniva fuori un lento da 17 km accanto a un lungo da 13. Non è un numero
   brutto, è una gerarchia invertita in silenzio: il lungo *è* l'allenamento della maratona.
2. **Trentadue chilometri in una sola uscita su Hyrox**, perché il tetto era legato alla seduta
   *chiamata* «lungo» e la forma da quattro giorni non ne ha una. Il tetto vale per qualunque corsa —
   una seduta non sa come si chiama.
3. **La settimana della gara senza la gara**, che finiva con un lungo da 6 km la domenica in cui si
   corre la maratona. Ora la gara è una seduta, cade il giorno che l'atleta ha segnato, e quella
   settimana non ha né ripetute né pesi.
4. **Cinque sedute tutte fra mercoledì e domenica**, perché riempivo dal fondo con un passo fisso.
   Con cinque su sette due coppie devono per forza essere attaccate, e *quali* è una scelta, non un
   resto della divisione: ora è una tabella di giorni, e quando un giorno è occupato si torna a
   distribuire in parti uguali.

Lo scarico è la quinta: su Hyrox usciva identico alla settimana prima, perché il volume di corsa è
basso e sbatte contro il tetto della singola uscita. Uno scarico toglie anche ripetizioni, non solo
chilometri.

### Il feedback muove un ingresso, mai il risultato

Quattro correzioni e una nota. Sono **poche di proposito**: ognuna è una cosa che il generatore sa
davvero rifare, subito e in modo prevedibile. Un elenco più lungo — «meno ripetute», «sposta il
lungo» — sarebbe un elenco di promesse, e una promessa non mantenuta in un modulo di feedback si paga
due volte, perché l'atleta smette di usare anche le voci che funzionavano.

Il volume si muove a gradini del 10% dentro una forbice di mezzo e mezzo, e **al bordo si ferma
invece di rifiutare**: chi preme «troppo» per la quarta volta ha già capito che il programma non fa
per lui, e un messaggio d'errore al quarto tocco è una porta in faccia. Ma la pressione viene
registrata comunque — *«ho premuto troppo quattro volte»* è esattamente l'informazione che dice che il
programma è sbagliato dall'inizio, e si vede solo se tutte e quattro sono lì.

Una nota da sola non tocca i numeri. Chi scrive *«il giovedì ho il turno di notte»* non ha chiesto
meno volume, e cambiargli il piano per una frase è il modo più rapido di insegnargli a non scrivere
più niente.

### Il programma non è salvato, e questo è ciò che rende il feedback istantaneo

Le dodici settimane si ricalcolano a ogni lettura da quattro numeri e due date. Con un programma
salvato, «meno volume» vorrebbe dire riscrivere ottantaquattro righe e sperare che nessuna resti
indietro. Il costo è qualche centinaio di operazioni su `BigDecimal` a pagina: meno di quanto costa
leggere le stesse righe da una tabella.

### Due regole architetturali hanno fermato la prima stesura, ed entrambe avevano ragione

`LayeredArchitectureTest` vieta alle entità JPA di raggiungere un controller, e la pagina passava il
ciclo al modello così com'era: è nata `CycleView`. `SideMenuTest` conta le voci del menu — il numero è
una regola di stile, non un bersaglio, e si muove quando una voce viene aggiunta di proposito: da
sedici a diciassette, con scritto perché.

### Cosa NON fa, e va detto chiaro

**Il programma non scrive ancora niente in `planned_sessions`.** Le dodici settimane si guardano e si
correggono, ma non atterrano sul calendario né sull'agenda: la seduta strutturata non esiste ancora
(voce 3.1 del backlog), e una seduta piatta non può contenere «6×1000 m @ 4:15 con 90″ di recupero»
senza buttare via i tre quarti di quello che il generatore ha calcolato. Scriverle adesso vorrebbe dire
scrivere due volte lo stesso codice e perdere dei dati nel mezzo.

Non c'è nemmeno la **rimodulazione adattiva** — il lungo saltato che si spezza in due, la sala pesi
saltata che in maratona si perde e in Hyrox riscrive la settimana — né il **pace drop** dal `.FIT`, né
i **massimali specifici di Hyrox**. Sono le voci 3.1, 3.3 e 3.4 del backlog, in quell'ordine perché la
prima è il collo di bottiglia delle altre due.

Le migrazioni `V82` e `V83` sono state fatte girare su un Postgres vero prima di questo commit, e
ogni vincolo provato uno per uno: qui una migrazione che fallisce vuol dire un'applicazione che non
parte.

---

## 2026-09-14 (35) — Il modulo si poteva compilare sbagliato, e non lo diceva

*«Migliora questo form»*, con due schermate. In mezzo, tre richieste arrivate guardandolo funzionare:
*«rinominalo in "prepara una gara"»*, *«per Hyrox fa un programma misto corsa e palestra o solo
corsa?»* e *«se ho già una settimana programmata deve chiedermi se partire da quella o dalla fine di
quella settimana»*.

### Il difetto vero: il tastierino del telefono non ha i due punti

Il campo del passo era uno solo, con `inputmode="numeric"` e il segnaposto `4:45`. La seconda
schermata mostra cosa succede: l'atleta ha scritto **`430`** intendendo 4:30, perché il tastierino
che il telefono apre per un campo numerico non ha i due punti e non c'è nessun altro modo di
scriverli.

Il lettore capiva 430 secondi, cioè **7:10 al chilometro**. E il modo in cui falliva è il peggiore
disponibile: nessun errore, il modulo si spediva, il programma si costruiva, e **dodici settimane
intere venivano scritte su un passo sbagliato di due minuti e mezzo** — fondo, soglia, ripetute,
passo gara, tutti derivati da quel numero. Sullo schermo non c'era una riga che permettesse di
accorgersene.

Due caselle, e i due punti disegnati fra loro. La forma ambigua non esiste più: non c'è niente da
interpretare, quindi non c'è niente da sbagliare. È il passo successivo rispetto ai chilometri con la
virgola — lì si accetta una seconda forma perché tutte e due si scrivono con lo stesso tastierino;
qui una delle due non si poteva scrivere affatto.

`PaceIsTwoBoxesTest` tiene ferme tutte e due le metà, il lettore e il modulo: rimettere un campo solo
sembrerebbe più pulito e riporterebbe esattamente qui.

### Le altre tre correzioni al modulo

**I giorni erano un `<input type="number">.`** Su un telefono è una tastiera che si apre, copre metà
schermo e va chiusa — per scegliere fra quattro valori. Ora sono quattro pastiglie: un tocco, e i
quattro valori possibili si vedono invece di doverli indovinare.

**Le etichette erano frasi in maiuscolo.** *«I CHILOMETRI DELLA TUA SETTIMANA PIÙ ALTA, DI RECENTE»*
andava a capo due volte e si leggeva una lettera per volta. La regola di questo foglio — maiuscola
condensata e spaziata su `<label>` — è giusta su *«GIORNI A SETTIMANA»* e sbagliata su una frase.
Adesso l'etichetta dice **cosa**, corta e maiuscola, e una riga sotto dice **perché**, in minuscolo e
come una frase normale. Stessa distinzione sulle due righe della domanda qui sotto.

Il modulo intero ci sta in una schermata, che prima non succedeva.

### «Prepara una gara»

Il nome era *«Chiedi un programma di allenamento»*, e nel menu **sbordava** — la voce usciva dal
cassetto, tagliata a metà parola. Il nome nuovo è più corto ed è anche più giusto: dice cosa si sta
per fare, non cosa si sta per ricevere.

### Su Hyrox il programma è misto, e ora lo dice

La risposta alla domanda è sì: due sedute di forza, un metcon, una corsa compromessa e un fondo lento,
in una settimana da cinque giorni. Ma controllando per rispondere è saltato fuori un buco che era già
nella richiesta iniziale — *«campi di testo specifici per gli ostacoli o le stazioni (es. Wall Balls,
Sled Pull) associati alla frazione di corsa»* — e non era stato fatto.

Ora ogni frazione porta la sua stazione, **nell'ordine di gara**: l'ordine è il dato, non un
dettaglio, perché gli affondi con il sandbag fanno un altro effetto se sono i settimi invece che i
secondi. Una seduta da quattro frazioni prova le prime quattro stazioni, cioè la prima metà di gara;
nel picco le frazioni sono otto e **la seduta è la gara**.

I nomi restano in inglese in tutte e due le lingue. Sono i nomi con cui la gara li chiama e con cui li
chiama chi la prepara: tradurli sarebbe più corretto e meno utile.

### Da questa settimana o dalla prossima

*«Se ho già una settimana programmata deve chiedermi se partire da quella o dalla fine di quella
settimana.»*

Partire da lunedì prossimo lascia intatta la settimana in corso: il programma non la riscrive, e la
sua prima settimana è una settimana intera invece di un troncone di tre giorni. Il blocco si accorcia,
e va bene così — **meglio undici settimane vere che dodici di cui la prima è mezza**.

**La domanda compare solo se c'è qualcosa da perdere.** Chi apre la pagina con la settimana vuota non
ha niente da salvaguardare, e chiedergli da dove partire è una scelta fra una risposta giusta e una
identica: un modulo che fa domande inutili si impara a compilarlo senza leggerle, ed è così che poi si
sbaglia quella che conta. Il ripiego è *«da questa»*, perché chi ha appena deciso di preparare una
gara vuole cominciare adesso.

Le due risposte erano due frasi intere su due righe impilate — *«parti da qui, e riscrivila»* e
*«lasciala com'è, parti da lunedì»* — e la seconda andava a capo. L'atleta le ha riscritte lui, con un
cerchio sopra e tre parole: ***«riscrivila o parti da lunedì»***. Aveva ragione due volte: sono più
corte, e soprattutto **la domanda sta già tutta nella legenda sopra** — ripeterla dentro ogni risposta
è esattamente ciò che le faceva diventare frasi. Con due parole diventano due pastiglie affiancate, la
stessa grammatica delle altre due scelte del modulo, e tutto il modulo si legge come una cosa sola:
legenda, pastiglie, riga di aiuto.

### Il metodo, che qui ha pagato due volte

Tutte e quattro le correzioni al modulo vengono da **due schermate di un telefono vero**, non da una
rilettura del codice: il campo del passo era corretto in ogni riga che lo riguardava, e non si poteva
compilare. E il buco delle stazioni è saltato fuori **rispondendo a una domanda**, non cercandolo.
Vale la regola già scritta in `CLAUDE.md`: se l'uscita è una cosa che si guarda, si verifica
guardandola — e un modulo si guarda sul telefono su cui verrà compilato.

---

## 2026-09-14 (36) — Da due a sette giorni, e una gara segnata che propone di prepararla

*«Quanti giorni puoi allenarti: 2, 3, 4, 5, 6, 7. Io mi alleno 6 giorni settimanali ad esempio, e chi
prepara gare difficilmente sta sotto i 5.»* E, subito dopo: *«quando l'utente fissa una data in
calendario per gara o test dobbiamo chiedergli se creare un piano di allenamento apposta e portarlo a
questa schermata.»*

### L'intervallo sbagliava da tutte e due le parti

Era tre-sei. Tagliava fuori il sette — che è quello di chi corre davvero tanto, cioè proprio chi questa
pagina la usa — e offriva un tre che per una maratona è il minimo assoluto. Adesso è due-sette, e le
forme della settimana esistono per tutti e sei i valori: con due sedute restano la seduta che si misura
e il lungo (un fondo facile in più costerebbe una delle due cose che servono); con sette il giorno in
più è **un altro fondo facile, non una seconda seduta dura** — chi si allena tutti i giorni lo fa
correndo piano il giorno in più, non aggiungendo lavoro.

**Il ripiego passa da quattro a cinque.** Il ragionamento vecchio — *«il valore di ripiego si sbaglia
per difetto»* — era giusto applicato alla pagina sbagliata: qui non si chiede a un atleta qualunque
quanto si allena, si chiede a uno che ha appena deciso di preparare una gara. Un valore preselezionato
più basso di quello che quasi tutti sceglierebbero è un valore che quasi tutti devono correggere.

Un ramo del generatore che prima non passava mai di lì ha fatto ricomparire un difetto già chiuso: con
due sole sedute non ci sono fondi facili, e la spartizione dei chilometri lasciava fuori il resto —
una settimana da venti chilometri usciva con un lungo da sette e una seduta di ripetute da otto, cioè
di nuovo **la seduta più lunga che non è il lungo**. Adesso quello che avanza va al lungo anche quando
i fondi facili sono zero.

### Una gara sul calendario propone di prepararla

Segnare una data di tipo gara o test fa comparire una riga sotto il calendario: *«è a calendario, vuoi
un programma costruito apposta?»*, con un bottone che porta al modulo **già compilato con quella
data**.

**Solo gara e test**, e la decisione sta in `EventKind.deservesAPlan()` invece che nel controller,
perché la stessa domanda se la farà la chat il giorno in cui offrirà la stessa cosa. Un intervento
chirurgico è una data *da cui* ci si allontana e un rientro un punto da cui si riparte piano: offrire
dodici settimane di preparazione a chi ha appena segnato un'operazione è il tipo di domanda che fa
chiudere l'applicazione.

**Un'offerta e non un dirottamento.** Si resta sul calendario, con una riga che propone e un link che
porta. Chi ha appena segnato la data di una gara può aver voluto solo segnarla, e spedirlo d'ufficio
su un modulo da cinque campi che non ha chiesto è il modo più rapido di fargli evitare il calendario
la prossima volta.

L'id della gara viaggia nel link e torna indietro nascosto nel modulo, così il blocco nasce **legato**
alla riga del calendario. Una gara segnata e una gara preparata sono lo stesso giorno: due righe
scollegate sono il modo in cui diventano due giorni diversi, il giorno in cui una delle due si sposta.

### Due difetti trovati misurando, non guardando

Lo screenshot mostrava l'offerta che sbordava dalla carta e le pastiglie dei giorni che andavano a
capo lasciando il 7 da solo. Tutte e due le cause erano invisibili a occhio:

**L'offerta era `.alert-success`, che in questo foglio è un toast** — `position: fixed`, sfuma dopo
quattro secondi. Lo dice il commento sopra `.alert-notice`, scritto quando era già successo una volta
sul messaggio dopo la registrazione: *«non deve essere un toast ma deve rimanere in pagina»*. Su
un'offerta è peggio, perché **si porterebbe via anche il bottone** mentre lo si sta guardando.

**Le pastiglie erano `inline-flex` con un margine**, e fra un'etichetta e l'altra il browser mette
uno spazio bianco vero — quattro pixel per interruzione di riga del template, venti in tutto su sei
pastiglie: esattamente quanto basta a far traboccare la sesta pur avendo lo spazio per stare in fila.
Adesso i tre gruppi sono contenitori flex con `gap`, e lo spazio lo decide il foglio invece
dell'indentazione del codice.

Nessuno dei due si vedeva leggendo il CSS: il primo l'ha detto `position: fixed` in una misura, il
secondo una riga di coordinate. È la stessa regola di sempre, presa dall'altro capo — **se guardare
non basta, misurare**.

### E due regole architetturali, di nuovo

`AthleteEventService.add` restituiva un booleano e ora serviva l'id della riga appena scritta. La
prima stesura restituiva l'entità e `LayeredArchitectureTest` l'ha fermata: al chiamante serve solo
l'id, il titolo ce l'ha già perché gliel'ha appena passato lui. E leggere l'id da quello che
`save()` restituisce funzionava in produzione e dava `NullPointerException` sotto un repository finto
— l'id lo assegna il costruttore, quindi è già noto prima di salvare.

### Postilla — *«l'hai fatto?»*, e la risposta era «sì, ma male»

L'atleta ha chiesto conferma che la funzione ci fosse. Ripercorrendo la catena riga per riga per
rispondergli è saltato fuori che **la data della gara non arrivava nel modulo**: il controller la
scriveva nel modello, e due righe sotto il valore di ripiego a dodici settimane la sovrascriveva —
ogni volta, proprio nel caso per cui quelle righe esistono.

Le due righe erano una accanto all'altra e sembravano corrette entrambe. **Il test che copriva questa
funzione passava**, perché guardava il template: che il link portasse l'id, che il modulo lo
rimandasse indietro, che la riga dicesse per quale gara. Tutto vero, e nessuna di quelle cose vede il
modello.

È la stessa forma del difetto del campo del passo — tutto corretto riga per riga, e ciò che l'atleta
vede è sbagliato — presa un'altra volta da un altro lato: lì l'ha trovata una schermata, qui una
domanda. `ProgrammeArrivesFilledInTest` la copre dal lato giusto, e fallisce davvero se le due righe
tornano: provato rimettendole.

Il modo di non riscriverlo è un `addAttribute` solo invece di due, con il ripiego dentro un
`orElseGet`: così il valore di riserva non può più passare davanti a niente.

---

## 2026-09-14 (37) — Sei correzioni al programma, tre difetti trovati da un test che prima non c'era

Una serie di correzioni arrivate guardando la pagina su un telefono, una dopo l'altra.

### La domanda si accorcia invece di cambiare stile

*«Quanti giorni alla settimana vuoi allenarti?»* — l'etichetta riscritta come una domanda. In
maiuscolo condensato quei quarantatré caratteri andavano a capo, e avevo già cambiato la voce di
tutto il modulo in minuscolo per farceli stare. Poi: *«anziché quanti giorni a settimana vuoi
allenarti, metti "quanti allenamenti a settimana?" così dovrebbe stare su una riga sola.»*

Aveva ragione, e la lezione è più larga del caso: **quando una riga non ci sta, la prima cosa da
provare è scriverla più corta.** Il cambio di stile è stato annullato.

### I giorni in cui non si può si chiedono prima

*«I giorni in cui non puoi deve chiederlo qua, non dopo aver fatto il programma.»* Erano un modulo a
parte sotto le dodici settimane. Ma questi giorni decidono **dove cadono le sedute già della prima
settimana generata**: chiederli dopo vuol dire mostrare un programma costruito sull'ipotesi che
l'atleta sia libero sempre, e poi chiedergli se per caso l'ipotesi era sbagliata. Il primo programma
che si vede è quello che si giudica.

Sono ora sette pastiglie nel modulo, in una griglia da quattro colonne. Quattro più tre invece di sei
più uno: sette non ci stanno su una riga in nessun modo, e una griglia è ciò che rende la seconda riga
una scelta invece di un traboccamento.

### Sfogliare non deve spostare il bersaglio

*«Precedente e successiva sempre attaccate e in colore accento. Questa settimana sotto, centrato, in
colore neutro.»*

Erano tre bottoni in un flex che andava a capo: alla settimana 1 sparivano due dei tre, gli altri
risalivano, e **il bersaglio da premere cambiava posto sotto il dito a ogni tocco**. Su un carosello
che si sfoglia venti volte di fila è il difetto peggiore disponibile. Ora è una griglia da due
colonne fisse, e il passo che non porta da nessuna parte resta al suo posto, spento.

«Questa settimana» non è un terzo passo — gli altri due avanzano di uno, questo salta dove si è
davvero — quindi sta sotto, centrato e grigio, per non contendere il colpo d'occhio a un comando che
si preme di continuo.

### E un box che spezzava il filo

*«Box nutrizione spostalo sotto box ultima sessione.»* La home si legge dall'alto, e le carte sopra
rispondono tutte alla stessa domanda — cosa sto facendo con l'allenamento — mentre la nutrizione ne
apre un'altra. In mezzo spezzava il filo e rimandava più in basso proprio la carta che chiude il
discorso di sopra. Resta sopra le due cronologie, che è il motivo per cui era salita a suo tempo.

### Il test che mancava, e le tre cose che ha trovato subito

La pagina del programma è la più piena di espressioni condizionate dell'applicazione, ed era coperta
solo da test che **leggevano il sorgente**. È la classe di difetto peggiore di questo stack:
un'espressione non valida non fallisce, Thymeleaf smette di rendere a metà pagina e la risposta
arriva troncata **con stato 200**. Nessuna grep la vede.

`TheProgrammePageRendersTest` rende `<main>` per davvero — solo `<main>`, con il selettore
`~{::main}` che il template passa già al layout, perché il layout chiede `#authorization` e montare
un contesto di sicurezza vorrebbe dire far fallire questo test per una ragione che non lo riguarda.

Ha trovato tre cose al primo colpo:

1. **`th:href` nullo scrive `href=""`**, non toglie l'attributo. `href=""` è un link vivo alla pagina
   corrente: «Precedente» alla settimana 1 ricaricava la pagina invece di non fare niente. Ora è un
   `<a>` quando porta da qualche parte e uno `<span>` quando no — che non si preme e non si raggiunge
   con la tastiera, cioè esattamente quello che deve succedere.
2. **Una legenda rimasta indietro.** Le regole delle legende erano un elenco di tre selettori; ne ho
   aggiunto un quarto fieldset e si è disegnato in minuscolo in mezzo agli altri. Il selettore ora è
   `.programme-setup legend`: **un elenco di selettori è un elenco da aggiornare, «le legende di
   questo modulo» è una regola.**
3. **`.programme-days-off` definita due volte**, presa da `StylesheetClashTest` — due regole per la
   stessa classe vogliono dire che la seconda vince in silenzio e la prima si legge come se contasse.

`UnusedMessageKeyTest` ha poi trovato due chiavi rimaste senza schermo dopo lo spostamento, e
`DashboardShapeTest` ha chiesto conto dell'ordine delle carte in home — che è il suo mestiere, ed è
stato aggiornato con il motivo dello spostamento invece che con un numero nuovo.

### Postilla — il promemoria al posto della funzione

Le maniglie per trascinare, quelle dell'agenda, non ci sono su questa pagina. Non e' una
dimenticanza: qui le sedute non sono righe salvate, sono **un conto rifatto a ogni lettura**, ed e'
esattamente cio' che rende il feedback immediato e gratuito. Spostarne una vorrebbe dire salvare uno
scostamento per giorno, e da quel momento il programma avrebbe due verita': il calcolo e le eccezioni.

Messa la questione cosi', l'atleta ha scelto: *«metti un bel disclaimer in colore accento con scritto
"non preoccuparti, potrai spostare tutte le sedute nella sezione Attività programmate"»*. Una riga di
risposta invece di una funzione — e la riga **nomina il posto**, che è la differenza fra rassicurare e
rimandare.

Sta sotto le sette righe e non in fondo alla pagina: la domanda nasce leggendole, e una risposta in
fondo arriva solo a chi è già andato a cercarla altrove. Ed è `.alert-notice` e non `.alert-success`,
perché il secondo è il toast che sfuma dopo quattro secondi mentre questa deve esserci ogni volta che
si apre una settimana.

**E il commento che l'accompagna ha fatto fallire un test**, che è la trappola già scritta in
`CLAUDE.md` presa per l'ennesima volta dal lato peggiore. `AccountStatusTest` controlla che
`.alert-notice` non finisca mai in un selettore raggruppato — un'asserzione di **assenza** — e il
commento della regola nuova diceva che il colore *«lo porta già `.alert-notice`, che è il motivo per
cui questa regola non lo nomina»*. Quella virgola ha fatto fallire il test su un foglio corretto.
Corretto il test, non il commento: ora toglie i commenti prima di cercare. È la nona volta, e la
regola resta quella — le asserzioni di assenza sono quelle su cui la trappola morde più forte, perché
il commento che spiega perché una cosa non c'è è l'unico posto in cui quella cosa va nominata.

---

## 2026-09-14 (38) — Il cassetto torna a gruppi, e /planned si spezza in due

### Due pagine dove ce n'era una

*«Attività programmate: apre il calendario del mese e mostra la tua settimana con spostamento o
cancellazione. Programma una settimana: togli il calendario da qui e lascia la possibilità di
chiedere di creare una settimana ad Hybrx o inserire attività manualmente.»*

`/planned` faceva quattro cose. Le prime due — il calendario del mese e la settimana con gli
spostamenti — rispondono a *«com'è messa la mia settimana»*; le altre due — la proposta del coach e
l'inserimento manuale — a *«cosa ci metto dentro»*. Ottocento righe di template per due domande
diverse, con l'invito principale a metà pagina.

Adesso `/planned` tiene il calendario e la settimana, `/programmazione` la proposta e il modulo. Un
modello solo per tutte e due, e non è pigrizia: condividono quasi tutto, e due costruttori separati
sarebbero due posti in cui ricordarsi di aggiungere un dato — è così che una delle due comincia a
sapere qualcosa che l'altra non sa.

**Un difetto vero l'ha trovato un test**, non io: toccare un giorno nel calendario apriva il modulo
per quel giorno, e il modulo nel frattempo si era trasferito. La casella ora porta a
`/programmazione?day=…`, e quella pagina accetta il giorno come faceva l'agenda. Senza, il calendario
sarebbe rimasto un calendario che apre una pagina che non ha più niente da aprire.

### Il cassetto torna a gruppi — e perché stavolta reggono

*«Voci singole in colore accento con triangolino a punta in basso per far capire che si estendono.»*

Il menu era piatto **per una decisione presa e scritta**: era stato un indice con voci e sotto-voci,
si leggeva come un sommario, e aprire una sezione spostava tutto quello che stava sotto mentre il
dito era già in movimento. `SideMenuTest.nothingExpandsInsideTheDrawer` esisteva apposta.

Torna perché nel frattempo le destinazioni sono **diciannove** — a quel punto un elenco piatto non è
più una lista che si scorre, è un muro in cui si cerca — e **a due condizioni che l'indice di allora
non rispettava**: i gruppi sono `<details>` chiusi finché non servono, quindi il cassetto si apre su
sette righe invece di diciannove; e sotto ogni voce di primo livello c'è al massimo un altro livello.
L'indice di allora era sempre tutto aperto: aveva i costi della gerarchia e nessuno dei suoi
vantaggi.

Il test è stato **riscritto sul principio nuovo**, non cancellato: adesso verifica che i gruppi
partano chiusi, che la profondità non passi due, e che ogni foglia sia un collegamento — *un menu
serve a uscire dal menu*. E la parte che non è mai cambiata resta: nessuna destinazione si perde in
una riorganizzazione, che è il difetto già successo due volte con `/import`.

Le sincronizzazioni non erano nell'elenco dettato e restano sotto *Allenamenti*, accanto al
caricamento dei `.FIT`: è la stessa domanda — come entra qui dentro un allenamento — ed è l'unica
porta a quella pagina.

### La data accanto all'ora

*«Aggiungi la data affianco all'orario degli ultimi allenamenti.»* C'era solo l'ora, e il
ragionamento scritto sopra non era sbagliato: la data sta sull'occhiello della carta, e ogni blocco
sotto è dello stesso giorno per costruzione. Vero **finché la carta si legge dall'alto**. Chi apre la
piega *«altri 2»* e scorre si ritrova sotto gli occhi un `17:56` staccato dall'occhiello che lo data,
e la prima cosa che una seduta deve dire è quando.

### Quattro inciampi, tutti della stessa famiglia

1. **Una chiave spezzata in due.** Ho inserito le chiavi nuove cercando `week.heading=` — che compare
   *dentro* `planned.week.heading=`. Il risultato: una chiave inventata (`planned.weekly.title`) e una
   reale sparita. L'hanno presa `MessageKeyTest` e `UnusedMessageKeyTest` insieme, dai due lati.
2. **Il contatore che legge il commento.** `SideMenuTest` conta `<details>` e `th:href`, e il commento
   che spiega *perché* i gruppi sono `<details>` contiene la parola: tre livelli di annidamento dove
   ce ne sono due. È la decima volta in questo repository, ed è sempre lo stesso rimedio — togliere i
   commenti prima di cercare.
3. **Un conteggio sul tag invece che sull'attributo.** `<a th:href` non vede `<a class="menu-top"
   th:href`, quindi le destinazioni scendevano a tredici su diciannove senza che niente fosse sparito.
4. **Due regole perse per specificità.** `.menu-panel a, .menu-logout, .menu-panel .menu-group >
   summary` vale tre classi: le mie `.menu-group > summary` non arrivavano, e il triangolino usciva
   come una barretta verticale mentre le intestazioni restavano grigie. Visto rendendo il cassetto,
   non leggendo il foglio.

### Postilla — due spostamenti, e quello che insegnano sul raggruppare

*«Alimentazione sotto Schede palestra. Sincronizza e carica file .FIT fuori, singoli, sotto
Profilo.»*

Il secondo è il più interessante, perché disfa un raggruppamento che avevo fatto con un ragionamento
giusto. Le sincronizzazioni e il caricamento dei `.FIT` stavano dentro *Allenamenti* accanto allo
storico, perché rispondono alla stessa domanda: **come entra qui dentro un allenamento**. È vero, e
non basta.

Quello che conta in un menu non è di cosa parla una voce, è **quando la si tocca**. Strava si collega
una volta e non ci si torna più; tutto il resto di quel gruppo si apre ogni settimana. Un gruppo che
si consulta spesso non si porta dietro due voci che si visitano una volta l'anno — le allunga e
basta.

Restano **singole e non un terzo gruppo**: due voci sotto un'intestazione sono tre righe per
arrivare a due posti, e a quel punto l'intestazione costa più di quanto risparmia.

E restano nel menu, che è la cosa che conta davvero: `/import` non ha nessun'altra porta in tutta
l'applicazione, è già uscita due volte da due commit ragionevoli, e `SideMenuTest` la nomina apposta
invece di limitarsi a contarla.

---

## 2026-09-14 (39) — Il programma atterra sul calendario

*«Manca un comando per salvare e caricare il piano di allenamento, aggiungilo lì sotto in accento
colorato.»*

Fino a qui le dodici settimane si potevano guardare e correggere, e non andavano da nessuna parte.
Erano un conto: si aprivano, si sfogliavano, si chiudeva la pagina e non restava niente. Il che era
voluto — **niente del programma è memorizzato**, dodici settimane si ricalcolano da quattro numeri e
due date, ed è esattamente quello che rende il feedback istantaneo e gratuito — ma lasciava il
programma in una vetrina: bello da vedere, inutile il martedì mattina.

Adesso un bottone in fondo alla carta della settimana le scrive in agenda. Diventano righe vere di
`planned_sessions`: spostabili nell'editor della settimana, cancellabili, e richiudibili da un
allenamento che arriva da Strava.

### La colonna esiste per poter premere due volte

`V84` aggiunge `planned_sessions.macro_cycle_id`. È la parte che vale la pena scrivere, perché non è
ovvia e perché senza di lei il comando è una trappola.

Un bottone che scrive sessanta righe in agenda **verrà premuto più di una volta**: dopo aver spostato
la gara, dopo un «troppo», o semplicemente perché uno non ricorda di averlo già fatto. Senza
un'origine sulla riga la seconda pressione aggiunge sessanta sedute accanto alle sessanta di prima, e
l'atleta si ritrova l'agenda doppia **senza nessun modo di distinguere le vecchie dalle nuove**.
Scritta l'origine, risalvare vuol dire sostituire: si tolgono le sedute di *questo* blocco che non
sono ancora passate, e si riscrivono.

Tre scelte dentro quella colonna, tutte per lo stesso motivo:

- **Una colonna, non un flag.** «Viene da un programma» non basta: serve sapere da *quale*, altrimenti
  riscrivere un blocco cancellerebbe le sedute di un altro.
- **`NULL` per tutte le altre**, che sono la maggioranza. Una seduta scritta a mano o accettata dalla
  proposta settimanale non viene da nessun blocco e non deve sparire quando un blocco si riscrive.
- **`ON DELETE SET NULL`, non `CASCADE`.** Chiudere un blocco non può togliere dall'agenda le sedute
  che l'atleta ha già davanti. Restano, e smettono soltanto di essere riconducibili al blocco — che è
  precisamente cosa vuol dire «il programma è finito».

**Solo da oggi in avanti.** La riscrittura non tocca il passato: una seduta di tre settimane fa è
storia, e la storia non si riscrive perché è cambiato il piano.

### Il resto è traduzione, e una cosa da non perdere

`planned_sessions` è piatta — sport, data, km, minuti, nota — e un `PlannedDay` non lo è: porta
ripetute, metri, passo al chilometro, recupero, stazioni Hyrox in ordine di gara. Quello che non entra
in una colonna entra nella **nota**, e la nota **riusa le stesse chiavi di messaggio della pagina del
programma**. Non per risparmiare: perché la stessa seduta letta sul programma e letta sul calendario
deve dire la stessa identica cosa. Due frasi scritte a mano nello stesso momento restano uguali per
una settimana e poi divergono, e l'atleta si trova due descrizioni dello stesso martedì.

Riposo e giorno di gara non atterrano: non sono sedute da fare, e una riga «riposo» in agenda si
comporta come un impegno.

**Quello che non si fa, di proposito:** la seduta resta piatta anche in agenda. Le ripetute in una
tabella strutturata sono il punto 3.1 del backlog — ed è il blocco che tiene ferme anche la
riprogrammazione adattiva (3.3) e il calo di passo dal `.FIT` (3.4). Portare il programma sul
calendario non lo sblocca e non finge di farlo.

### Il testo del bottone dice che si può ripremere

*«Premi di nuovo dopo una modifica: sostituisce quello che aveva scritto prima.»* Un bottone che
sembra aggiungere si preme una volta sola, e poi si corregge il programma e non lo si porta più in
agenda perché si ha paura del doppione. La proprietà tecnica che abbiamo appena costruito non serve a
niente se l'unica persona che deve fidarsene non sa che c'è.

Sta **in fondo alla carta**, dopo le frecce, e non in cima: è l'ultima cosa che si fa qui, dopo aver
sfogliato e corretto. Un comando che scrive sessanta righe, messo prima di guardarle, si preme per
sbaglio.

### E la prova che conta

`TheProgrammeLandsOnTheCalendarTest` non verifica che salvare scriva delle righe — quello sarebbe
vero anche nella versione che raddoppia l'agenda. Verifica che **salvare due volte chiami la
cancellazione sulle righe marcate con quell'id di blocco** prima di riscrivere. È l'unica asserzione
che fallisce se qualcuno, un giorno, togliesse la colonna perché «tanto è sempre nulla».

`V84` è stata applicata su un PostgreSQL vero prima del commit, come V82 e V83: il vincolo rifiuta un
blocco inesistente, cancellare il blocco lascia le sedute al loro posto slegandole, la seduta scritta
a mano non si accorge di niente, e la lettura del risalvataggio usa l'indice parziale.

---

## 2026-09-14 (40) — La settimana diventa una fila di blocchi, e la barra in basso apre il calendario

Quattro richieste della stessa sera, e sono una cosa sola: **rendere la settimana un posto dove si
tocca**, invece di una lista da leggere.

### La lista verticale era scomoda, e si sapeva perché

*«Anziché le sedute in verticale da spostare (scomodo) metti dei blocchi orizzontali come in home,
col comando per spostare le singole icone degli allenamenti nei vari giorni.»*

Sette righe alte una seduta l'una sono uno schermo e mezzo su un telefono. Portare il lungo dal
sabato al mercoledì voleva dire **trascinare oltre il bordo e aspettare che la pagina scorresse da
sola**, con il dito appoggiato e la seduta invisibile sotto di esso. In sette colonne il tragitto è
lungo due centimetri e tutti i giorni sono sempre sott'occhio.

È la stessa forma della striscia della home, di proposito: chi guarda la settimana la guarda già così
una volta al giorno, e due disegni diversi della stessa settimana sono due settimane da imparare.
Quella è da leggere, questa da toccare — **identiche a vedersi, diverse in cosa succede quando ci si
appoggia il dito**.

**Le colonne non sono sempre sette.** La griglia parte da oggi (una decisione vecchia e ancora
giusta: qui si programma, e un martedì passato non si sposta più), quindi la domenica se ne vede una
sola. `grid-auto-flow: column` con `grid-auto-columns: minmax(0, 1fr)`: le colonne rimaste si
dividono la larghezza, invece di sei corsie vuote a destra.

### Le schede escono dalla colonna

Una colonna larga un settimo di schermo non può contenere la tendina dei giorni e quattro bottoni:
sarebbe una parola per riga. Quindi la scheda di ogni seduta è scesa **sotto la griglia**, larga
quanto la carta, e il cerchio lassù è l'etichetta che la apre.

Due cose sono cambiate insieme, e nessuna delle due è cosmetica:

- **`+` e non `~`.** Nella riga verticale ogni casella di spunta stava dentro la propria seduta,
  quindi `~` non poteva raggiungere altro. Adesso le schede sono tutte sorelle: con `~` aprirne una
  avrebbe aperto **anche tutte quelle dopo di lei**. L'adiacenza è ciò che rende corretto `+`, e
  `AgendaGripSideTest` la tiene ferma.
- **La tendina si ritrova per id.** Lo script che teneva allineati campo nascosto e tendina le
  trovava salendo dalla seduta; adesso stanno in due punti lontani del documento e l'unica cosa che
  hanno in comune è l'id. Senza, i due avrebbero detto due giorni diversi e avrebbe vinto quello che
  il server legge per ultimo. Stessa ragione per cui l'ascoltatore dell'invio è passato sul
  documento: partendo da sotto la griglia, un invio non passa più per `.agenda-week` salendo.

### Un cerchio, due gesti

*«Togli pallini di spostamento e metti un piccolo reminder "tocca e trascina le icone per spostare
gli allenamenti".»*

La presa era un elemento a parte proprio per non dover distinguere niente: si trascinava da lì e si
toccava il resto — ed era la regola di prima, *«i comandi per spostare i giorni devono stare a destra
non a sinistra»*. In colonna quella separazione costava più di quanto rendesse: due bersagli da
quindici pixel uno sotto l'altro, e una settimana che sembrava fatta di puntini invece che di
allenamenti.

Adesso il cerchio fa tutte e due, e **a separarli è quanto il dito si muove**, non quanto resta
fermo. La soglia e non il tempo: una pressione lunga che apre dopo mezzo secondo si prova una volta e
poi non la si aspetta più, mentre «se ti sposti stai trascinando» è la regola che ogni lista
riordinabile di telefono usa già — la si conosce senza impararla. Sei pixel, perché un dito appoggiato
su un vetro non sta mai del tutto fermo.

Due cose che senza questo cambio non esistevano:

- **Il click va ingoiato.** Il cerchio è un `<label for>`, e a spuntare la casella non è il
  `pointerup` ma il click che lo segue. Senza fermarlo — in cattura, perché il browser lo consegna
  all'etichetta prima di farlo risalire — ogni spostamento avrebbe anche aperto la scheda della
  seduta appena spostata.
- **`touch-action: none` sul cerchio e solo lì.** Senza, il browser si prende il movimento per
  scorrere e su un telefono il trascinamento non parte mai; messo sulla colonna, la settimana
  diventerebbe una zona morta per lo scorrimento.

E il promemoria, perché **un cerchio che si trascina non ha più niente addosso che lo dica**: una
funzione che non si vede non esiste, ed è esattamente quello che i pallini dicevano prima senza
parlare.

### Un `+` su ogni giorno

*«Ogni giorno ha icona + per programmare manualmente un allenamento.»* Porta dove porta la casella
del calendario qui sopra, con il giorno già dentro: **il modulo manuale è uno solo**, e vive su
`/programmazione` da quando la pagina si è divisa in due. Due moduli per scrivere la stessa riga sono
due posti in cui aggiungere un campo, e il secondo lo si scorda. Non sui giorni passati: all'indietro
non si programma, e un comando che rifiuta ogni pressione è peggio di nessun comando.

### I due comandi manuali entrano nella carta della settimana

*«Questi due comandi inglobali dentro al box programma settimanale, in due mini box da una riga.»*

Stavano sotto la settimana, due riquadri larghi quanto le carte vere, e la ragione per cui stavano lì
era giusta — si scrive a mano il giorno che nella striscia è rimasto senza spunta, quindi il comando
va dove si vede il buco. Il posto giusto, però, era ancora più vicino: **dentro** quella carta. Due
riquadri della misura di una sezione, in mezzo alla pagina, si leggevano come due sezioni invece che
come due comandi della sezione sopra — e fra la settimana e l'ultima sessione c'era uno schermo da
scavalcare.

In fondo alla carta e non in cima: la carta risponde a «che cosa devo fare», e scrivere a mano una
seduta che c'è già stata si fa **dopo** aver guardato.

**La carta ha perso la sua condizione**, ed è una conseguenza e non una dimenticanza. C'era un
`th:if` perché una carta senza niente da dire è una scatola vuota in cima alla pagina; adesso porta
la striscia dei sette giorni e i due comandi manuali, cioè proprio quello di cui ha bisogno chi non
ha ancora niente — che era l'unico caso in cui la vecchia condizione la faceva sparire.

### Il manubrio lascia la barra al calendario

*«Sostituisci icona manubrio con icona calendario che apre la sezione "attività programmate" con
vista su calendario e editor della settimana orizzontale, nella barra inferiore.»*

Lo slot era delle schede palestra ed erano entrate con una ragione buona: sono la metà
dell'applicazione che si usa in piedi, e prima si arrivava solo dal cassetto. **Quello che è cambiato
è cosa c'è dall'altra parte.** `/planned` adesso è il calendario del mese più la settimana come sette
blocchi da toccare, con un `+` su ogni giorno: è la pagina che si apre più volte al giorno e l'unica
in cui si modifica qualcosa senza passare da un'altra. Le schede restano nel cassetto, dove si arriva
quando si va in palestra — una volta, non ogni volta che si guarda la settimana.

Il disegno è ricalcato dal campione mandato — calendario con l'orologio appoggiato nell'angolo in
basso a destra, e il contorno che si interrompe dove l'orologio entra. Geometria e non sagoma, ma
**guardata lo stesso**, a 24 pixel e in mezzo alle altre quattro icone della barra.

### Sei inciampi, e tre sono lo stesso

1. **`1fr` non scende sotto il proprio contenuto.** Il minimo implicito di `1fr` è `min-content`,
   quindi la parola «RIPOSO» dentro a una colonna vuota teneva tutte le colonne larghe quanto lei e
   la griglia usciva dalla carta: sette giorni disegnati, cinque visibili. Cura: `minmax(0, 1fr)`.
   Visto rendendo, non leggendo.
2. **`label { margin: 16px 0 8px }` raggiungeva il cerchio.** Il cerchio è un `<label>`, e la regola
   globale dei moduli gli metteva ventiquattro pixel d'aria attorno: due sedute dello stesso giorno
   lontane il doppio del necessario e la colonna alta un terzo di più. Non si vede come un errore, si
   vede come «un po' spaziato» — ed è la stessa famiglia del `var()` dentro una custom property:
   nulla si rompe, semplicemente è sbagliato. Trovato misurando il DOM, dopo che l'occhio aveva detto
   solo «c'è troppo spazio».
3. **Il modulo sbagliato.** La prima stesura del trascinamento su due assi è finita nel modulo della
   settimana **proposta**, che è ancora una lista verticale e il cui commento dice proprio perché il
   movimento laterale non deve contare lì. Due moduli con la stessa forma, e una sostituzione di
   testo che ha trovato il primo.
4. **Un `}` dentro un commento.** Una prova tagliava il blocco CSS alla prima graffa chiusa, e il
   commento che spiega perché il margine del `<label>` va azzerato contiene `label { margin: ... }`.
   È l'inciampo di casa, per la decima volta, e sempre nella stessa direzione: **il commento che
   spiega una cosa è l'unico posto in cui quella cosa deve essere nominata.**
5. **`contains` nudo su una chiave di messaggio.** `nav.plan` è sopravvissuta alla propria morte
   perché la pagina di presentazione nomina `landing.nav.plans`. Stessa famiglia del punto 4, e nella
   forma peggiore: è una prova che sorveglia un'**assenza**, quindi un falso positivo non fa fallire
   niente, lascia solo copia morta nel pacchetto. Aggiunto un confine di parola — e con quello sono
   uscite altre **quattro** chiavi morte che si nascondevano dietro chiavi più lunghe
   (`session.set.save`, `menu.coach`, `planned.propose.rest`, `week.heading`).
6. **Le prese erano tre e sono diventate due.** Quella dell'agenda stava in coppia con la libreria
   delle schede; togliendola, la libreria è rimasta da sola con una copia degli stessi undici valori.
   La coppia si è ricomposta con la settimana proposta, che è l'altra lista riordinabile rimasta —
   `PlanLibraryOrderTest` non sorveglia **con chi** sta in coppia, sorveglia che non ci sia una
   seconda copia.

---

## 2026-09-14 (41) — La gara prima di tutto, e il calendario che mostra tutte le date

Quattro correzioni arrivate guardando le schermate, e tre riguardano la stessa cosa: **rendere
impossibile non vedere ciò che conta**.

### Il `+` restava indietro di una seduta

*«Spostando una seduta il + si sposta, deve rimanere fisso sotto.»* Non era il `+` a muoversi: era la
seduta a scavalcarlo. Il rilascio faceva `appendChild`, e il `+` è l'ultimo elemento del giorno,
quindi una seduta lasciata cadere finiva **dopo** di lui.

Il foglio di stile non poteva rimediare da solo: `margin-top: auto` spinge il `+` in basso ma non lo
rimette in coda all'ordine del documento, e `order` avrebbe separato ordine visivo e ordine del
documento **proprio nel modulo che sposta elementi nel documento** — il tipo di disallineamento che
si paga due volte. `insertBefore` con riferimento nullo si comporta come `appendChild`, quindi i
giorni passati, che il `+` non ce l'hanno, continuano a funzionare senza un ramo in più.

Verificato trascinando davvero: pagina resa, `app.js` caricato, eventi puntatore sintetizzati, e
l'ordine del giovedì letto dal DOM dopo il rilascio. È la prima volta che il trascinamento viene
provato invece che letto, e vale la pena tenerlo come metodo — questo difetto in un diff non si vede.

### Il campo da cui dipende tutto sembrava un campo qualunque

*«Giorno della gara deve essere prima informazione da inserire, ed evidenziala un po' di più
altrimenti rischiamo che uno non la inserisca.»*

La data stava sotto le pastiglie della disciplina e aveva l'aspetto di ogni altro campo: un
rettangolo in mezzo a una colonna di rettangoli, con dentro **un valore già scritto**. Un valore già
scritto è proprio il caso in cui un campo non si tocca — si legge «13 dic 2026», sembra una risposta,
si va avanti — ed è l'unico valore da cui esce tutto il resto: quante settimane ci sono, dove cade il
taper, quanto può allungarsi la base. **Sbagliarla non dà errore, dà un programma sbagliato.**

Quindi sale in cima e si prende una scatola sua, con il bordo dell'accento. Un bordo e una faccia,
non un colore addosso al testo: il rosa qui dentro vuol dire «scelto» — è la pastiglia accesa, il
bordo del giorno di oggi — e tingere l'etichetta di un campo vuoto direbbe che la risposta c'è già.
La scatola dice «questa parte conta», il campo resta un campo.

### Il nome della gara, e perché non è solo un nome

*«E fai inserire un nome alla gara.»* Ha due ragioni e la seconda vale più della prima. Dodici
settimane verso «MARATONA» sono un esercizio, dodici settimane verso «Maratona di Verona» sono una
gara. Ma soprattutto: **un nome più una data sono una data segnata.** Aprendo il blocco, la gara
viene scritta su `athlete_events`, quindi compare nel calendario del mese, nella striscia della
settimana, nel promemoria sotto di essa e nei riquadri del coach — senza che l'atleta la ribatta una
seconda volta.

È la stessa riga da cui, dall'altra parte, il calendario offre di preparare un piano: prima il giro
esisteva in un verso solo.

**Solo se non arriva di lì.** Chi entra dalla riga del calendario porta già l'id della gara, e
segnarne una seconda con lo stesso giorno sarebbe la stella doppia sul mese e due nomi per la stessa
domenica — quindi a quello il nome non si richiede, ed è scritto sopra nel riquadro che dice per
quale gara si sta costruendo.

**Se la scrittura non riesce il blocco si apre lo stesso**, senza gara collegata: il programma è la
cosa che l'atleta ha chiesto, e una data segnata che non si è scritta non è una ragione per non
dargliela.

### Il promemoria mostrava una data sola

*«+ altre X in caso ci siano più eventi o gare programmati; cliccando il + apre tutti gli eventi
fissati uno sopra l'altro con lo stesso formato di quello in homepage.»*

Chi ha una gara fra tre settimane e un test fra cinque non aveva modo di saperlo senza aprire il
calendario del mese — cioè proprio nel caso in cui il promemoria serve di più.

Tre scelte, e nessuna è di aspetto:

- **La riga è un frammento solo**, usato dalla prima e da tutte le altre. *«Con lo stesso formato»* è
  la richiesta, e due copie dello stesso markup sono due formati che fra un mese si somigliano
  soltanto.
- **La tendina è accanto alla riga, non dentro.** La riga è un `<a>` — si tocca per correggere quella
  data — e un `<details>` dentro un collegamento non è markup valido: il browser lo sposta fuori da
  solo, e dove lo sposta non lo decide nessuno di noi.
- **È la stessa tendina di «e altre 4»** dei contatori della settimana: stesso elemento, stesse
  classi, stesso segno. È già il gesto che si conosce in questa pagina, e qui non si ridisegna
  niente — si dice solo dove sta.

`upcomingOf` sta accanto a `nextOf` nello stesso record, e un test verifica che **la prossima sia la
prima delle prossime**: sono la stessa domanda, e due risposte diverse sarebbero una data che compare
due volte o una che non compare affatto.

### La data si legge, invece di essere decifrata

*«Formato giorno (numero) mese (scritto "OTT" "DIC" "MAR" e così via) anno (numero).»*

Era `dd/MM/yyyy`. Tre numeri separati da barre si leggono solo dopo aver deciso quale dei due primi è
il mese, e **un'applicazione usata in due lingue non può chiedere quella decisione a chi guarda**:
`11/10` è l'undici ottobre per un lettore e l'undici di ottobre per l'altro solo per convenzione, e
la convenzione cambia col telefono.

Maiuscolo in Java e non con `text-transform`: la stessa etichetta compare in due riquadri con due
voci tipografiche diverse, e **come si scrive una data non è una proprietà del riquadro in cui
capita di finire**. Il metodo prende la lingua invece di leggerla da una costante, perché il nome del
mese è l'unica parte del formato che cambia.

---

## 2026-09-15 (42) — Due domande, e tutte e due erano «una tabella sola»

*«Rimuovi "prepara una gara" da lì, e dimmi perché a calendario non risulta memorizzato
l'allenamento non programmato che ho fatto ieri e risulta dalle altre parti. E dimmi perché oggi ho
programmato sia camminata che palestra ma mi mostra solo camminata.»*

Le due domande hanno la stessa forma, e vale la pena scriverla prima delle risposte: **un riquadro
leggeva una cosa e ne mostrava un'altra, e nessuno dei due sbagliava — mostravano meno di quello che
la domanda chiedeva.** Sono i difetti che non danno errore e non si vedono nel diff: si vedono solo
addosso a una giornata vera, che è il motivo per cui le ha trovate l'atleta e non la suite.

### Il calendario contava i programmi, non gli allenamenti

`month()` leggeva solo `planned_sessions`. La palestra di lunedì non era stata programmata — era
arrivata da Strava — quindi nessuna riga la riguardava e la casella restava vuota. La risposta era
tecnicamente corretta e **inutile**: la striscia della home, l'ultima sessione e lo storico
mostravano tutti quel lunedì, e solo il calendario no.

La domanda che una casella del mese si sente fare non è «cosa avevo in programma», è **«quel giorno
mi sono allenato»**. Adesso conta le sedute programmate più gli allenamenti registrati che nessuna
seduta ha già chiuso.

**La sottrazione è quella della striscia**, e non è comodità: una seduta programmata che un
allenamento ha chiuso è **una** cosa sola, e sommare le due tabelle senza toglierla farebbe contare
due il martedì andato come doveva — cioè il giorno più comune di tutti. `looseWorkouts` esisteva già
per la striscia; usarla qui è ciò che garantisce che i due riquadri della stessa pagina non dicano
due numeri diversi sullo stesso giorno.

**Il giorno resta quello dell'atleta**: un allenamento delle 23:30 a Roma è di quel giorno, e letto
in UTC sarebbe della notte dopo. Questa applicazione ha già pagato quella perdita due volte — nel
grafico dei volumi e nell'orologio — e un test la tiene ferma qui.

### «In programma» mostrava la prima seduta della giornata

`next()` leggeva tre righe e ne restituiva una, `get(0)`. Non è un difetto di completezza: **«oggi —
camminata 2 km» è una frase compiuta.** Si legge come *la* risposta alla domanda che quel riquadro
pone, e chi aveva anche la palestra ci andava senza che niente gliel'avesse ricordato. Una risposta
parziale che sembra intera è peggio di nessuna risposta.

*«Più attività programmate nella stessa giornata vanno condensate in una singola pillola.»* Una
pillola e non una per seduta: la pillola parla di **un giorno** — ha una data, un «oggi», un «fra tre
giorni» — e il giorno si scrive una volta sola, con sotto una riga per disciplina. Due riquadri che
dicono tutti e due «oggi» sono due volte la stessa intestazione per sapere la stessa cosa.

**Una giornata, non le tre righe successive.** Il metodo prende il primo giorno che ha qualcosa e
tutte le sedute *di quel giorno*: due giorni dentro un riquadro che ne nomina uno sarebbero sedute
attribuite alla data sbagliata.

**Il limite della lettura è passato da tre a cinque**, e la ragione è cambiata con lui: non è più
«quante se ne disegnano» (una), è quante sedute può avere un giorno prima che tagliarne una si veda.
Corsa, palestra e camminata sono una giornata normale.

**L'ora è scesa accanto alla sua disciplina.** Stava in cima accanto al giorno, e con due sedute
avrebbe dichiarato l'orario della prima sopra tutte e due.

### E la riga «Prepara una gara» esce dalla settimana

Era entrata con una ragione che regge ancora: *«cosa faccio questa settimana»* e *«dove voglio
arrivare»* sono due domande diverse, e la seconda non andava accanto al bottone che chiede la prima.

**Quello che è cambiato è la carta.** Era una lista da leggere con due inviti sopra; adesso è un
editor — sette blocchi che si toccano, si trascinano e hanno ognuno il proprio `+` — e in un posto
dove si lavora una riga che porta altrove è l'unica cosa che non si sta facendo. La prima cosa sotto
il titolo deve dire come si usa quello che c'è sotto, e adesso è il promemoria del trascinamento.

Non si perde niente: la voce è nel cassetto sotto *Piano di allenamento AI*, e si tocca una volta e
poi mai più — che è esattamente il posto giusto per lei. La prova che la sorvegliava non è stata
cancellata ma **girata**: adesso verifica che la riga sia sparita dalla carta *e* che la destinazione
non sia sparita con lei. Il cassetto è l'unica porta rimasta, e una voce raggiungibile da un punto
solo che nessuno sorveglia è una voce che il prossimo commit toglie senza accorgersene — è già
successo a `/import`, due volte.

### Un inciampo, già catalogato

`th:each="session : ..."` ha coperto l'oggetto di contesto di Thymeleaf. È il trabocchetto che il
codice nomina da sempre — *«"booked" e non "session"»* — e stavolta non è costata una sessione di
debug perché `ReservedTemplateVariableTest` l'ha fermata prima del commit. Vale la pena notarlo: è
una prova scritta dopo aver pagato quel difetto una volta, ed è la seconda volta che lo intercetta.

---

## 2026-09-15 (43) — Una seduta alla volta, e una via d'uscita

Cinque richieste della stessa notte sull'editor della settimana, e tre hanno la stessa radice:
**ogni cosa che si apre o si cambia deve poter essere richiusa o disfatta.**

### Tre pannelli aperti sono tre moduli identici

*«Devi poter aprire e vedere i dettagli solo di una seduta alla volta, comandi salta, elimina e
chiudi editor.»*

I pannelli erano caselle di spunta, quindi indipendenti: aprendone tre si scorreva una colonna di
moduli tutti uguali — tre «Sposta», tre «Salta», tre «Elimina» — e quale fosse di chi lo diceva solo
l'intestazione, già scorsa via in alto. **Premere «Elimina» nel pannello sbagliato non è un fastidio,
è una seduta cancellata.**

**Radio e non caselle**, e la scelta è il punto: la mutua esclusione sta *dentro al tipo di
controllo*. Un gruppo solo, e aprirne uno chiude l'altro perché il browser non sa fare altrimenti —
nessuna riga di script, e nessun ramo in cui ci si possa dimenticare di applicarla.

**Il radio «nessuno»** in cima, già scelto, è ciò che rende possibile *chiudere*: un radio non si
toglie premendolo di nuovo, si sposta. «Chiudi editor» è un'etichetta che lo sceglie. Senza di lui la
pagina avrebbe sempre un pannello aperto, dal primo tocco in poi.

Il chiudi sta **in fondo e da solo**. Sopra ci sono i comandi che fanno qualcosa alla seduta —
spostarla, saltarla, cancellarla — e questo non le fa niente. In mezzo a loro sarebbe il quarto
bottone fra tre che agiscono: quello che si preme credendo di chiudere.

### E si deve vedere quale

*«La icona della seduta che sto modificando si deve evidenziare nella settimana, chiudendo editor si
toglie evidenziazione.»* Il pannello dice il giorno a parole, ma con quattro sedute nella stessa
settimana *«giovedì 17/09, Corsa»* si legge e poi si cerca lo stesso.

**In JavaScript, e non per scelta.** Il radio sta *sotto* la griglia e nessun combinatore CSS guarda
all'indietro. L'alternativa sarebbe spostare i radio sopra la settimana, ma allora smetterebbero di
essere adiacenti al pannello che aprono, e l'apertura — che è la funzione — tornerebbe a dipendere da
uno script. Meglio il contrario: **la funzione senza script, l'evidenziazione con.**

Su `change` del gruppo e non sul click delle etichette: il gruppo cambia anche per il chiudi, per la
tastiera e per il ritorno indietro del browser, e un ascoltatore sui click li perderebbe tutti e tre.

Il cerchio si riempie invece di contornarsi: il contorno dell'accento è già il dito che passa e il
giorno di oggi, e un terzo uso dello stesso segno non si distingue dagli altri due. L'inchiostro
dentro è `--on-accent` e non `--ink` — la lezione che questa applicazione ha già pagato in produzione
con una sagoma bianca dentro un cerchio verde chiaro.

**Salvare chiude l'editor e spegne il cerchio, e non è costato una riga:** il salva è un POST che
ridisegna la pagina, e la pagina nasce con il radio «nessuno» scelto. Lo stesso per l'annulla, che
ricarica.

### Un cambiamento che si può solo confermare

*«Salva ma anche annulla modifiche.»* Senza, l'unica uscita da una riorganizzazione sbagliata era
salvarla e disfarla a mano: quattro sedute trascinate sul giorno sbagliato si rimettono a posto solo
trascinandole di nuovo, una per una, e fino ad allora la barra resta lì a dire che qualcosa è
cambiato. **Un cambiamento che si può solo confermare non è una bozza, è un errore già fatto.**

Ricarica, e per una volta non è pigrizia: finché la barra è visibile **niente è stato spedito** — è
tutto il senso di questa barra — quindi la verità è ancora quella del server, e ricaricare la rimette
esattamente com'era. Disfare gli spostamenti a mano vorrebbe dire tenere da parte una copia della
settimana di partenza e saperla riapplicare: lo stesso risultato, scritto due volte, con un secondo
posto in cui può sbagliarsi.

**Due bottoni non ci stanno in una riga.** Misurata, la pillola arriva a 469 pixel. Va a capo, e va a
capo dove decidiamo noi: l'avviso «non salvato» sulla sua riga, i due bottoni insieme sotto.

E qui c'è la parte che non si indovina, e che è costata una misura per essere trovata. La barra è
fissa con `left: 50%` e torna indietro con il transform — ma **lo spazio che il browser le concede è
quello che va da 50% al bordo destro: metà schermo.** Finché la riga non andava a capo non si vedeva:
una riga sola più larga del suo spazio esce e basta. Appena le si concede di andare a capo, quella
metà diventa la misura su cui decide *dove* farlo, e la pillola si è piegata in tre righe dentro 187
pixel. Sotto la soglia il centraggio cambia mezzo: due margini uguali, larghezza automatica, e il
contenuto centrato dentro.

### Due frasi e un peso

**Il promemoria del trascinamento** è passato da 12 a 14 pixel — *«aumenta dimensioni, deve vedere
bene, occuperà le due righe piene»*. Dodici era la misura delle righe di servizio, quelle che si
leggono solo se qualcosa non torna; da quando i pallini non ci sono più, questa è la **sola** cosa
che dice che le icone si trascinano. Alla misura nuova la frase vecchia andava a tre righe, quindi si
è accorciata: *«Salva quando hai finito»* al posto di *«Niente viene salvato finché non premi
salva»*, che è la stessa cosa detta più corta — e che la barra, quando compare, ripete comunque.

**La presentazione della pagina** diceva ancora *«Scrivi cosa hai in programma, trascina per spostare
le sedute programmate»*: su questa pagina non si scrive più niente — il modulo manuale è su
`/programmazione` e ogni giorno ha il suo `+` — e quello che si trascina sono le icone. Corretta.

**La data in grassetto** accanto al nome del giorno, nella lista in fondo: sono la stessa cosa detta
due volte — «MARTEDÌ» e «22/09» — e con due pesi diversi la seconda si leggeva come una nota a
margine della prima. In una lista in cui le righe si distinguono per il giorno, il giorno intero è il
titolo della riga.

---

## 2026-09-15 (44) — Il calendario si sfoglia, e il pannello dice cosa c'è da fare

### Tre comandi, tre moduli, una riga

*«Sposta, salta ed elimina sulla stessa riga.»*

Erano su tre righe per una ragione strutturale e non estetica: sono **tre moduli** — tre azioni
diverse sul server — e tre moduli si mettono in fila solo se sono fratelli nella stessa riga. Uno di
loro, quello dello sposta, si portava dietro anche la tendina dei giorni, quindi la sua riga era alta
due campi.

La cura è la stessa che il salva in sovraimpressione usa da sempre: **la tendina esce dal proprio
modulo e ci si aggancia per attributo `form`**. Così i tre moduli restano tre e diventano fratelli
nella stessa riga.

«Modifica» resta fuori e sotto. Non è un'azione ma un modulo che si apre, e in fila con gli altri tre
sarebbe il quarto bottone che invece di fare qualcosa scopre sei campi.

### Il pannello non diceva cosa fosse la seduta

*«Quando apro un'attività deve dirmi cosa è previsto nell'allenamento (ripetute, lungo, lento ecc),
come nell'altra foto, stesso formato. E deve essere in grassetto data e cosa è previsto.»*

È la nota della seduta — *«Ripetute · 6×1.000 m @ 4:45 · rec 90″»* — quella che il generatore ci
scrive dentro quando porta il programma sul calendario. La lista in fondo alla pagina la mostrava
già; il pannello no, quindi aprendo una seduta si leggeva «Corsa 5 km» e **per sapere quale corsa
bisognava scorrere fino in fondo alla pagina e ritrovarla lì**.

In grassetto insieme al giorno, e nell'inchiostro della pagina invece che in quello smorzato: sono le
due cose che l'atleta è venuto a leggere aprendo il pannello — quando, e cosa. I comandi sotto valgono
per qualunque delle due.

### Il calendario mostrava un mese solo

*«Aggiungi &lt;&gt; per scorrere i mesi con tocco e anche trascinamento, come la settimana in
homepage.»*

Una gara a dicembre e un blocco che finisce a novembre non erano raggiungibili da qui: l'unico modo
di guardarli era sapere già la data e fidarsi.

**È lo stesso carosello della home, classi comprese, e non una seconda copia.** Quelle classi —
`week-carousel`, `week-track`, `week-panel`, `week-nav` — dicono «pista che scorre, pannelli che si
agganciano, frecce che la muovono»: parlano del meccanismo, non delle settimane. Il modulo in
`app.js` le cerca per nome, quindi riusarle vuol dire che il gesto è identico senza una riga in più;
copiarlo vorrebbe dire due caroselli che fra un mese si comportano in due modi. È la stessa scelta
già fatta per le prese del trascinamento.

**Tre pannelli e non uno**: quello che si scorre col dito dev'essere già in pagina, se no il gesto
scopre un buco mentre il browser va a prendere il mese. Le frecce restano collegamenti veri a
`/planned?mese=N`, quindi sfogliano anche senza JavaScript e ricaricano comunque al bordo della
finestra.

**Il limite è un anno per parte**, e non è una difesa dal carico — sono tre conteggi per pagina: un
calendario sfogliabile all'infinito è un calendario in cui ci si perde, e tornare a oggi diventa un
problema da risolvere invece di un gesto.

Due cose andavano corrette perché il mese smettesse di essere per forza quello di oggi:

- **La griglia si chiudeva sul mese di oggi.** `lastDayOnTheCalendar(today)` era il fondo della
  griglia *e* il limite fin dove si può spostare una seduta — una funzione sola, con un commento che
  spiegava perché due risposte sarebbero divergute. Sfogliando, le due domande si sono separate
  davvero: la griglia si chiude sul mese **disegnato**, il limite dello spostamento resta legato a
  **oggi**. Non è una divergenza: quello che si può spostare è la settimana in corso — il
  trascinamento e la tendina offrono solo lei — quindi il limite è il pavimento sotto a quel gesto,
  non il confine di ciò che si vede.
- **«Oggi» resta oggi in tutti e tre i pannelli**, e un test lo tiene fermo: una casella sola accesa,
  nel mese giusto, e il mese scorso tutto passato.

### E il nome del mese è andato al centro

Era allineato a sinistra e da solo andava bene; con una freccia nell'angolo sinistro sarebbe finito
sotto di lei. Al centro le due frecce lo incorniciano — la stessa forma che la striscia della home ha
già, e questi due caroselli si guardano a un minuto di distanza.

**Un inciampo, trovato rendendo.** La prima stesura dava al pannello ventisei pixel di margine per
parte «per non toccare le frecce». Le frecce, però, stanno sulla riga del titolo e nient'altro:
cinquantadue pixel tolti alla griglia hanno stretto tutte e sette le colonne, e i puntini delle
sedute sono finiti addosso ai numeri dei giorni. Quello che deve stare lontano dalle frecce è il
titolo, e ci sta da solo perché è centrato.

---

## 2026-09-15 (45) — La gara c'era ovunque tranne dove si programma

*«Su home risulta la gara fissata, in attività programmate no.»*

Tre superfici mostrano la stessa settimana: la striscia della home, il calendario del mese e la
griglia di «La tua settimana». Le prime due avevano le date segnate da sempre — *«rendi evidente dove
ho fissato un evento»*, *«anche lì evidenzia dove ho fissato un evento»* — e la terza, che è arrivata
dopo ed è disegnata **come la prima**, non le ha mai ricevute.

**E non era una mancanza silenziosa.** `isFree()` guardava solo le sedute programmate, quindi la
domenica della gara diceva **RIPOSO**: non «non c'è niente», proprio *riposo*, sul giorno più
importante del mese. Una mancanza che si presenta come un'affermazione è peggio di un buco.

Adesso `AgendaDay` porta le sue date segnate, con lo stesso meccanismo del calendario del mese —
`withEvents(marked)` attaccato dopo, non letto dentro. **Le date si leggono una volta sola per
pagina** e si distribuiscono alle due griglie: due letture della stessa tabella nella stessa pagina
sono due risposte che un giorno non coincidono, ed è la stessa scelta che la home fa già per le sue
tre.

`isFree()` conta anche le gare, ed è la parte che vale la pena scrivere: che non ci sia una seduta
programmata è vero e non c'entra. Non è la seduta a mancare — è la giornata a essere già occupata
dalla cosa per cui esiste tutto il resto.

Il segno è quello della striscia della home, **nel secondo colore del marchio e non nell'accento**:
qui dentro l'accento vuol dire «allenamento» — il cerchio della seduta aperta, il bordo di oggi — e
una data segnata è un'altra famiglia di cose. Con lo stesso rosa si leggerebbe come una seduta in più
da fare, che è il contrario di ciò che dice. Non è trascinabile e non apre una scheda: non è una
seduta, e si corregge da dove le date segnate vivono.

### Un nome per due cose, e la colonna è finita sopra il titolo

La prima stesura chiamava `agenda-day-event` **sia la colonna sia il puntino** nel suo angolo. Il
risultato non è stato un colore sbagliato: le regole del puntino le ha prese anche la colonna, che è
diventata larga sette pixel e in posizione assoluta sopra il titolo della carta.

Vale la pena notarlo perché la cura era già scritta altrove: la striscia della home tiene i due nomi
separati da sempre (`week-day-event` per la colonna, `week-event` per il puntino), ed è la ragione
per cui lì non è mai successo. `StylesheetClashTest` non poteva vederlo — sorveglia le classi
*definite due volte*, e qui la classe era una sola usata per due cose diverse. L'ha trovato il
rendering, come le ultime quattro volte.

**La regola generale, che a questo punto ha pagato abbastanza per essere scritta:** quando una
superficie nuova viene disegnata «come» una che c'è già, quello che si copia è l'aspetto — i dati che
la vecchia riceve non arrivano da soli, e le differenze si vedono solo sul caso raro. Qui il caso
raro era una gara in settimana.

---

## 2026-09-15 (46) — Toccare un giorno della home, e vedere cosa c'è quel giorno

*«Cliccando le varie giornate nella home deve aprirmi un box uguale a quello "in programma oggi" ma
con scritto "in programma X" — mercoledì, giovedì, ossia il giorno corrispondente — coi dettagli
dell'attività programmata e link "modifica o sposta attività" che rimanda alla programmazione
settimanale.»*

Le sette colonne dicono **cosa** e **se**: una sagoma dentro un cerchio, una spunta. Non hanno posto
per dire **quanto** — in quaranta pixel «Palestra 60 min» non ci sta, ed è la ragione per cui i
numeri sotto le colonne erano stati tolti. Il riquadro sotto lo diceva, ma per un giorno solo: quello
più vicino. Per sapere cosa c'era giovedì bisognava aprire un'altra pagina.

### Perché ventuno riquadri e non uno che cambia

Uno per ogni giorno della finestra — tre settimane — e uno solo visibile. Non è abbondanza: si scorre
di una settimana e si tocca il mercoledì di quella, e **una colonna che non apre niente è un comando
morto**. La stessa ragione per cui il carosello tiene tre settimane in pagina invece di andarle a
prendere.

Costano **una lettura sola**: la stessa interrogazione per intervallo che la striscia fa già, su tre
settimane invece che su una.

### Radio, di nuovo, e per la stessa ragione

Un gruppo solo: aprirne uno chiude l'altro perché il browser non sa fare altrimenti, senza una riga
di script. E `+` e non `~` nel foglio di stile — i riquadri sono tutti fratelli, e `~` prende ogni
fratello successivo. È il terzo posto in tre giorni in cui questa coppia di scelte si ripete
(i pannelli delle sedute, qui, e prima il «gestisci»), e ormai è il modo di casa per un elenco di cui
se ne apre uno.

**L'etichetta si stende sopra la colonna invece di contenerla.** Un `<li>` non può essere un
`<label>`, e mettere il contenuto dentro un'etichetta vorrebbe dire rifare la disposizione della
colonna dentro di lei: sette regole spostate per rendere toccabile una tessera che è già della forma
giusta. Sopra e basta: la colonna non cambia di un pixel, e dentro non c'è niente di cliccabile che
possa coprire.

**L'identificatore è la data in forma ISO e non un indice.** Gli indici ripartono da zero in ogni
settimana del carosello, e tre pannelli con gli stessi sette identificatori sarebbero ventuno
etichette che ne aprono sette.

**Il giorno aperto prende il contorno *e* la faccia tinta.** Il solo contorno non bastava: il giorno
di oggi ne ha già uno uguale, e con due colonne contornate di rosa «quale delle due sta parlando nel
riquadro» era una domanda. La faccia tinta ce l'ha una colonna alla volta.

**Un giorno senza niente lo dice**, invece di aprire un riquadro vuoto: una colonna che si tocca e non
risponde si legge come un guasto, non come «niente da fare».

### E un `</th:block>` mangiato da un taglio

Spostare i riquadri dentro il frammento della striscia — devono starci, perché la regola che li mostra
è un `+` fra fratelli — è andato storto nel modo peggiore disponibile. Il taglio si è fermato al primo
`</div>`, che era quello interno, e ha portato via il `</th:block>` che chiudeva `strip`: da lì in
giù **tutto il resto del file** — `cycleLabel`, `eventRow`, `days` — è finito *dentro* il frammento.

Dentro un frammento un elemento non è solo una definizione: **è anche markup che si rende**, con i
suoi parametri mai passati. Il risultato è l'errore contro cui il commento in cima a `days` mette in
guardia da mesi — pagina ferma a metà, stato 200, risposta troncata, e con essa lo script in fondo al
layout che non arriva mai.

Due cose da tenere:

- **Un taglio a due delimitatori uguali va chiuso contando, non cercando il primo.** `indexOf("</div>")`
  dopo un `<div>` trova il `</div>` sbagliato ogni volta che dentro ce n'è un altro, che è sempre.
- Adesso c'è un test che **conta la profondità** e verifica che `strip` si chiuda prima delle tre
  definizioni che lo seguono. È una cosa che si vede solo rendendo, e infatti l'ha trovata il
  rendering — ma un conteggio la trova in un millesimo del tempo.

---

## 2026-09-15 (47) — Lo stesso venerdì, le stesse parole, e un collegamento che si ricorda da dove viene

Tre correzioni, e due sono la stessa: **due superfici che parlano della stessa seduta devono dirne le
stesse cose, e passare dall'una all'altra non deve costare una scelta rifatta.**

### Il riquadro della home diceva meno del pannello

*«Toccare un'attività dalla settimana in home deve aprire e mostrare le stesse informazioni che
vengono mostrate toccandola in programmazione settimanale.»*

Il pannello su `/planned` mostra la nota della seduta — *«Fondo lento · 5 km @ 5:55»*, quella che il
generatore scrive quando porta il programma sul calendario — e il riquadro della home no. Lo stesso
venerdì diceva due cose diverse a seconda di dove lo si guardava: sulla home *«Corsa 5 km»*, che
è vero e non basta per sapere se domani si va piano o forte.

Adesso il riquadro porta la stessa riga, con lo stesso peso. Il ciclo è passato da uno `<span>` a un
`<th:block>` che non emette un tag suo: dentro ci sono **due** righe per seduta, e un solo `<span>`
le avrebbe messe sulla stessa.

### Il collegamento arrivava a mani vuote

*«Se tocco la corsa del giovedì nella home e seleziono "modifica, elimina o sposta attività" deve
aprirmi "la tua settimana" con l'attività di corsa giovedì aperta e modificabile.»*

Il collegamento portava a `/planned#settimana` e basta: si arrivava su sette colonne tutte chiuse e
bisognava **ritrovare da sé la seduta da cui si era partiti**. Cioè rifare, in un posto diverso, la
scelta appena fatta.

Adesso porta `?seduta=<id>`, e di là quel radio nasce scelto invece del «nessuno». Il pannello si
apre e il cerchio si accende da solo — l'evidenziazione gira su `change` *e* all'arrivo, e questa è la
prima volta che quella seconda chiamata serve davvero.

**La prima seduta del giorno, quando ce n'è più d'una.** Quello che si tocca sulla home è la colonna,
non una sagoma dentro di essa: il riquadro parla della giornata — è stato chiesto così — e il
collegamento apre da dove si comincia a guardarla. Le altre sono a un tocco, nella stessa griglia.

**Niente parametro su un giorno vuoto:** il collegamento resta e porta alla griglia, che è dove si
programma, ma non finge di aprire una seduta che non c'è.

**L'id non si verifica, ed è voluto.** L'unico effetto di quel valore è quale radio della pagina nasce
scelto, e quei radio esistono soltanto per le sedute che la pagina ha già letto — tutte dell'atleta,
perché la lettura le filtra per lui come ogni altra. Un id altrui non apre niente perché non c'è
niente da aprire; un id inventato nemmeno. L'ownership sta nella query, come sempre, e non serve una
seconda guardia che dica la stessa cosa in un posto in cui potrebbe smettere di dirla.

### «A» non è un'istruzione

*«Quando apri deve esserci scritto "sposta l'icona o scegli in che giorno spostarla" sopra al box per
selezionare la data.»*

C'era scritto **A**. È l'etichetta giusta per una tendina dentro un modulo di spostamento e non dice
niente a chi ha appena aperto un pannello: sopra una tendina che contiene già il giorno di adesso,
«A» si legge come il titolo di un campo compilato, cioè come qualcosa da non toccare.

La frase nomina **tutte e due le strade**, ed è la ragione per cui vale la pena spendere due righe: il
trascinamento è il gesto più veloce ma non ha niente che lo annunci lì dentro, e la tendina è l'unica
visibile. Dirle insieme è anche il modo di dire che portano allo stesso posto.

Resta un `<label>` legato alla tendina — è una frase, ma è ancora l'etichetta di quel campo, e
toccarla deve aprirlo come prima. In tondo e non in maiuscoletto: le etichette di questo foglio sono
maiuscole condensate, e una frase intera scritta così si legge una lettera per volta.

---

## 2026-09-15 (48) — Il consiglio non sapeva che l'allenamento era già stato fatto

*«I consigli sono sempre indietro, non considera gli allenamenti che ho fatto: aggiorna il consiglio
nel momento in cui sincronizzo qualche attività ma non ne tiene conto.»*

Con davanti un pomeriggio in cui la palestra era finita alle 14:01 e la camminata alle 15:04, e il
riquadro scritto alle **15:47** diceva: *«Oggi hai pianificato una sessione di forza full body… Dopo
la sessione, fai la camminata di 2 km.»*

### Non era la freschezza

È la prima cosa da scartare, ed è utile averla scartata: il consiglio **si riscriveva davvero**.
L'orario lo dimostra, e `BoxAdviceFreshness` fa il suo mestiere — un allenamento che arriva invalida
quattro riquadri su quattro, con le ragioni scritte lì sopra.

Quello che non arrivava era il **fatto**. `appendPlannedLine` — la riga che descrive una seduta
programmata — diceva giorno, ora, disciplina, chilometri, scheda ed esercizi, nota. **Non diceva se
la seduta fosse già andata.** Il modello leggeva un elenco di cose da fare, sotto un titolo che si
chiama *«what is planned for today»*, e scriveva un elenco di cose da fare.

Il dato c'era: `plannedFor` restituisce **ogni stato**, apposta — il suo javadoc lo dice da sempre,
«una seduta fatta, una saltata e una ancora aperta alle otto di sera sono tre cose diverse da dire
sullo stesso giorno». Lo restituiva a una riga che lo buttava via.

### È una forma già pagata

Venti righe più su, la tabella della settimana diceva già **DONE** su oggi. Il blocco di oggi, più
specifico e più vicino alla domanda, lasciava intendere il contrario — e **fra due blocchi che si
contraddicono il modello crede a quello attaccato alla riga**. È esattamente la trappola per cui
esiste `TrainingWeekPosition.EVENING_BEGINS`: allora era la tabella che diceva `STILL TO COME` alle
22:09 di domenica mentre un altro blocco diceva già che era tardi.

La regola che ne esce, e che vale per ogni blocco futuro: **un blocco che nomina una seduta deve dire
anche com'è finita.** Altrimenti la riga più precisa è anche la più sbagliata.

Adesso ogni riga si chiude con l'esito — `-> ALREADY DONE (1.5 km)`, `-> SKIPPED`, `-> NOT DONE YET`
— e il numero vero sta accanto a quello previsto, perché ricavarlo dalla differenza di due blocchi
lontani è il conto che in questa classe non si chiede al modello.

E il blocco si chiude con la sua conclusione: **con tutte le sedute di oggi già fatte, lo dice a
parole** e vieta di mandare l'atleta a farle. Non è pleonasmo dopo aver marcato ogni riga: il titolo
del blocco resta *«what is planned for today»*, e un elenco sotto quel titolo si legge come un elenco
di cose da fare anche quando ogni riga dice il contrario. Il conto di quante ne restano è fatto in
Java, su una lista già in mano.

### E due attività fatte lo stesso giorno adesso si vedono come due

*«Pallino colorato su entrambe le icone delle attività completate»* — e subito dopo, guardandolo:
*«anzi, le altre attività completate mettile in un cerchio attorno, stesso colore del pallino,
collegato da una linea al pallino, per far capire che sono collegate.»*

La colonna ha **un** cerchio pieno, la disciplina principale, e le altre stavano sotto come sagome
nude: due attività fatte lo stesso giorno si leggevano come una fatta e una no.

La seconda richiesta dice perché riempirle tutte non andava bene, e vale la pena scriverlo: **due
pieni identici sono due giorni, non un giorno con due cose dentro.** Il contorno dice «stessa
famiglia», la linea dice «stessa giornata». E il pieno resta il segno del giorno, uno per colonna: se
lo prendessero in tre, la colonna perderebbe il suo punto di lettura.

La linea si disegna **solo dentro un giorno con il cerchio pieno**: altrove salirebbe verso una
sagoma vuota e direbbe che sono collegate a qualcosa che non è successo.

**Un inciampo di specificità, visto rendendo:** il bordo trasparente della voce è scritto su
`.week-sport > .week-sport-item`, che vale due classi, e la mia regola nuova ne aveva una — la linea
compariva e il cerchio no.

### La rifinitura, e perché l'anello non è un bordo

> **[v58] Superata.** Il giro dopo ha disfatto due delle tre cose scritte qui: l'anello non è più
> un'ombra interna (restava tre pixel più stretto del pallino sopra) e la sagoma non scende più di un
> pixel e mezzo (era alta per un'altra ragione, e il rimedio la scentrava). Quello che segue è come
> stavano le cose il 15 settembre; per come stanno adesso, e per perché quella diagnosi era
> sbagliata, vedi la voce 58.

*«Abbassa un pelo le icone sotto in modo che stiano ben centrate nel cerchio, e smussa un po' gli
spigoli che si creano tra la linea e i bordi dei cerchi; ispessisci leggermente la linea e i bordi
del cerchio sotto.»*

Tre cose, e una ha una risposta meno ovvia di come suona.

**L'anello è un'ombra interna, non il bordo.** Quel bordo è largo 1,5 pixel e non è decorativo:
esiste *trasparente* su ogni voce per pareggiare i riquadri interni, ed è ciò che fa cadere le due
spunte sulla stessa verticale — c'è un commento che lo dice, scritto dopo averlo misurato.
Ingrossarlo sposterebbe l'ancoraggio della spunta di mezzo pixel, cioè **scioglierebbe proprio la
cosa che quel bordo serve a tenere**. `box-shadow: inset` dipinge senza occupare: due pixel di
anello, scatola identica, spunte dove sono sempre state.

**Gli spigoli erano un problema di lunghezza, non di raggio.** Una linea che finisce dove comincia
una curva fa due angoli acuti, uno per lato. Arrotondarne i capi non li toglie — li lascia lì con la
punta smussata. La linea adesso **entra** nei due cerchi di un paio di pixel: il raccordo finisce
sotto l'anello, che è pieno e dello stesso colore, e quello che resta fuori sono due estremità tonde
che non incontrano niente.

**E la sagoma scende di un pixel e mezzo.** Nasce alta perché il suo disegno ha più aria sotto che
sopra; fuori da un cerchio non si nota, dentro un cerchio — che di aria ne ha uguale da tutte le
parti — sì.

---

## 2026-09-15 (49) — La correzione era in produzione e nessuno la vedeva

*«Hai risolto il problema del consiglio non aggiornato? Lo vedo sempre uguale.»*

Sì e no, ed è la metà «no» quella che vale la pena scrivere. Il consiglio ora sa che l'allenamento è
stato fatto — la voce 48 — ed era in produzione da ore. Sullo schermo c'era ancora la frase di prima.

**Il consiglio è in cache, e la chiave è l'impronta dei fatti dell'atleta:** le sedute, le note, il
peso, le date segnate. Se dopo il rilascio non si allena, nessun fatto si muove, l'impronta combacia,
e la frase restituita è quella scritta **contro il prompt vecchio**. Il prompt non è un fatto
dell'atleta: l'unica cosa che lo rappresenta nella chiave è `ADVICE_GENERATION`.

Ho cambiato il testo del prompt e non l'ho alzata.

### La parte che brucia

La regola era **già scritta**, e non in un posto qualunque: nel javadoc della costante stessa, alla
voce `g13`, a proposito di un caso identico — *«nessun fatto si muove per chi non ha segnato niente,
quindi senza alzare la generazione le frasi già scritte sarebbero rimaste combacianti e chi una data
l'ha segnata non avrebbe visto cambiare nulla»*.

Una regola scritta accanto alla cosa che governa, in italiano, con l'esempio del guasto che l'ha
prodotta — e saltata lo stesso. Non perché fosse nascosta: perché **niente la applicava**. È
esattamente il caso che la regola di casa prevede — *quando una regola deve esistere in due posti,
si scrive una prova che li tiene in passo* — e questa ne aveva uno solo.

### Adesso è meccanica

`ThePromptAndItsGenerationTest` tiene un'impronta delle **stringhe letterali** della classe. Sono il
prompt e nient'altro: i commenti non la muovono — e qui se ne scrivono di lunghissimi, spesso citando
il prompt per spiegarlo — i nomi dei metodi nemmeno, una parola cambiata dentro una frase sì. Quando
cambia, la prova fallisce e chiede **due cose insieme**: alzare la generazione e aggiornare
l'impronta. Stanno sulla stessa riga apposta, così aggiornarne una e non l'altra si vede.

Non è la costante che si pinza da sola — l'antipatico da cui questo progetto si guarda, e a ragione:
non fallisce mai su un cambiamento che non c'entra, perché il prompt è l'unica cosa che legge.

**Un inciampo mentre la scrivevo**, e vale la pena tenerlo. La prima stesura estraeva le stringhe con
`"(?:\\.|[^"\\])*"` e non è mai arrivata in fondo: su una classe che porta blocchi di testo lunghi
centinaia di caratteri, quell'alternanza ripetuta ricorre una volta per carattere e il motore
esaurisce la pila. **`StackOverflowError`, non una prova rossa** — cioè un guasto che sembra un guasto
dello strumento. Una scansione lineare scritta a mano non ha quel problema e per giunta riconosce i
blocchi di testo (`"""`) invece di spezzarli in mezzo.

---

## 2026-09-17 (50) — Un solo modo di andare in produzione, e un solo posto da cui legge i segreti

Due file di compose cancellati, tre variabili rimaste senza default, e `.env` che adesso lo legge
davvero l'applicazione. Sembrano tre cose; sono una: **smettere di mantenere una seconda produzione
che nessuno eseguiva.**

C'erano due percorsi documentati. Railway, che è quello reale — costruisce il `Dockerfile`, monta il
volume, inietta `PORT`. E un VPS con Caddy descritto da `compose.yml`, `deploy/Caddyfile` e tutta la
sezione 3 di `DEPLOYMENT.md`: preparazione del server, DNS, `git clone` in `/opt/hybrx`. Il costo non
era il file. Erano **due serie di istruzioni da tenere entrambe vere**, ed è una scommessa che si
perde sempre dalla stessa parte: quella che nessuno esegue è quella che è sbagliata il giorno in cui
qualcuno la esegue.

Ha anche prodotto un finding. `M-12` dell'audit di settembre — il Postgres di sviluppo pubblicato su
`0.0.0.0` con credenziali scritte nel repository — esisteva soltanto perché esisteva la metà
inutilizzata che lo conteneva.

### Docker non se n'è andato, e non poteva

Vale la pena scriverlo perché la richiesta suonava come «togliere Docker dallo sviluppo locale», e
non è quello che si può fare:

- **Railway costruisce dal `Dockerfile`.** Docker è nel percorso di produzione comunque.
- **Sei classi d'integrazione avviano `timescale/timescaledb-ha:pg16` via Testcontainers.** Senza
  daemon si escludono da sole, in silenzio, e con loro se ne va l'unica verifica che le migrazioni si
  applicano e che un atleta non legge le righe di un altro.
- **`V1__init.sql` crea `timescaledb` e `vector`.** Un Postgres nativo, installato a mano, è un
  database diverso da quello su cui girano test e produzione — e la parità era il motivo per cui
  quell'immagine era stata scelta.

Quindi: via `compose`, non via Docker. `compose.dev.yml` diventa un `docker run` documentato in
`README.md`, sulla stessa immagine, **legato a `127.0.0.1`** — che è la remediation di `M-12`
applicata nel sostituto invece che aggirata dalla cancellazione.

### Le tre variabili del database non hanno più un default

`spring.datasource.url` valeva `${DB_URL:jdbc:postgresql://localhost:5432/hybrx}`. Adesso vale
`${DB_URL}`, e senza la variabile l'applicazione si ferma durante l'avvio.

**Questo contraddice una regola scritta dopo un guasto**, e la contraddizione è il punto:
`RememberMeTest.nothingIsMandatoryWithoutADefault` vieta i segnaposto senza fallback, perché
`REMEMBER_ME_KEY` obbligatoria mise giù la produzione — Railway rilascia da `main` al push, e
«qualcuno imposta la variabile» succede **dopo** il rilascio, non prima.

Il motivo per cui il datasource è l'eccezione è che lì quella regola non offriva niente. Quel default
non era una rete di sicurezza in produzione: su Railway `localhost:5432` nomina un database che non
c'è, quindi un `DB_URL` mancante era già un rilascio che nasceva morto — con un errore di connessione
invece che di configurazione, cioè il peggiore dei due da leggere. Quello che il default faceva
davvero era **lasciar partire il profilo sbagliato contro qualunque cosa fosse in ascolto sulla 5432
della macchina di chi sviluppa**. E la regola dice «parti, scrivi cosa manca e spegni quella
funzione»: senza database non c'è nessuna funzione da spegnere.

La prova non è stata cancellata, è stata **ristretta con le tre righe elencate una per una** — non
con un prefisso `spring.datasource.`. Un'eccezione descritta da un pattern è quella che il prossimo
allarga sostenendo che anche la sua variabile è essenziale. Lo sarà sempre.

### Come non parte, e perché è stato corretto due volte

Verificato avviandola, non dedotto. Con profilo `prod` e nessuna variabile:

```
java.lang.IllegalArgumentException: 'url' must start with "jdbc"
```

Si ferma — che è quello che si voleva — ma **non nomina mai `DB_URL`**. Il binder di Spring lascia
letterale un segnaposto che non sa risolvere invece di fallire su di esso, così `${DB_URL}` arriva
fino a Hikari come testo.

Stessa forma per il file dei segreti: `spring.config.import` era `optional:file:.env[.properties]`, e
dimenticare `cp .env.example .env` dava quell'identico errore illeggibile. Tolto `optional:`, lo
stesso sbaglio dice `Config data resource 'file [.env]' via location 'file:.env[.properties]' does
not exist` sotto un `APPLICATION FAILED TO START`. Provato spostando il file e riavviando.

**`.env` adesso lo legge l'applicazione**, sotto il solo profilo `local`. Prima era una cosa di
Docker Compose, e `DEPLOYMENT.md` diceva testualmente di esportare le chiavi nella shell. Quella
frase è stata cancellata: era vera quando fu scritta, ed è il caso peggiore — documentazione che
afferma il falso, non che è in ritardo.

Un dettaglio che vale per chiunque ci metta mano: il file è letto **come `.properties`**, non come
uno script di shell. Niente virgolette intorno ai valori (diventano parte del valore), niente
backslash nei segreti (sono sequenze di escape), niente `export`.

### Cosa resta fuori, di proposito

- **Il messaggio di errore quando manca `DB_URL` continua a non nominarla.** Un controllo all'avvio
  che verifichi i segnaposto irrisolti e dica quale manca sarebbe la cosa giusta; non è stato fatto
  qui perché la modifica riguardava il deploy e non la diagnostica, e mezza correzione in due posti è
  peggio di una rimandata. Scritto qui perché non vada perso.
- **`app.ai.daily-user-call-cap` resta cablato a 25**, senza variabile d'ambiente, e
  `DailyInteractionCapTest` lo pinza. `.env.example` lo elencava come se fosse impostabile: la riga è
  stata tolta, perché una manopola che gira senza fare niente è peggio di una manopola assente.
- **Il percorso VPS non è stato archiviato altrove.** Sta nella storia (`git show 7048b5e:compose.yml`)
  e tanto basta: un file «di scorta» tenuto nel repository è esattamente la seconda serie di
  istruzioni che questa voce esiste per eliminare.

---

## 2026-09-18 (51) — Le X diventano sfere, ma l'animazione resta dentro il loro cerchio

La richiesta era di portare **tutte le X** nello stesso linguaggio delle sfere luminose di
riferimento, con un vincolo preciso: l'animazione non deve mai collidere con il bordo della card che
contiene il comando. Prima c'erano due famiglie: le X distruttive usavano una tessera metallica
danger condivisa, mentre menu e check-in avevano chiusure proprie, piu' piatte.

Adesso ogni X reale dell'applicazione passa da **`.orb-x`**, sempre 44×44. La chiusura resta
neutra/argento; una cancellazione conserva la tinta danger. La forma e la materia sono quindi una
sola, mentre il colore continua a dire se il gesto chiude soltanto oppure distrugge qualcosa.

### La sfera non si muove

La reference ingrandisce il bottone al passaggio. Dentro una card questo e' il movimento sbagliato:
un cerchio nell'angolo che cresce anche di poco porta alone, outline o bordo oltre la superficie che
lo contiene. Qui l'orbita esterna **non ha alcun transform**. Ruotano di 90° soltanto il glifo e il
riflesso bianco che attraversa la faccia; entrambi sono figli della sfera e il contenitore ha
`overflow: hidden`. Il movimento quindi finisce geometricamente sul bordo del cerchio, non su
quello della card. Con `prefers-reduced-motion` anche quei due movimenti spariscono.

### Il margine fa parte del componente

Non basta tagliare l'animazione se il controllo nasce appoggiato al bordo. La X della cronologia era
a 2 px dall'angolo: passa a **8 px**, e il link della card lascia 60 px a destra cosi' un titolo lungo
non finisce sotto la sfera. Il check-in perde il margine negativo che spingeva la X verso l'esterno.
Nel builder la X resta dentro l'inset delle azioni e, sotto 380 px, il titolo riserva qualche pixel
in piu' per la combinazione grip + sfera.

Il bagliore esterno resta volutamente piccolo e statico: serve a far leggere il vetro, non e'
l'animazione. Focus da tastiera e target da 44 px restano intatti.

---

## 2026-09-18 (52) — Le X usano la stessa materia di “Salva l'esercizio”

La sfera luminosa della voce 51 e' stata tolta. Il riferimento adesso e' il bottone secondario
**“Salva l'esercizio”** del tracker: faccia metallica scura, bordo sottile e rilievo della stessa
famiglia di superficie. Tutte le X, comprese quelle distruttive, hanno lo stesso trattamento.

Restano 44×44 e circolari perche' sono comandi a icona, ma non hanno piu' riflesso aggiunto, alone,
rotazione, animazione o variante rossa. La X e' centrata e basta. Il bordo segue `var(--line)`, la
faccia usa `var(--metal-face)` con `--solid: var(--surface-2)`, e l'ombra e' esattamente la terna
`--edge-lit` + `--lift-edge` + `--shadow-card` che costruisce il rilievo del bottone secondario.

Gli inset gia' introdotti per tenere le X lontane dai bordi delle card restano: non sono parte
dell'effetto luminoso, sono spazio di sicurezza per il target da 44 px e per il focus da tastiera.

---

## 2026-09-18 (53) — Gli esercizi si aprono come “Volume settimanale”

La riga richiudibile di ogni esercizio nel builder non usa piu' la sola freccia. A destra mostra lo
stesso comando del box **Volume settimanale**: `ESPANDI` + chevron da chiusa e `RIDUCI` + chevron
ruotato da aperta, con la stessa tipografia condensata, spaziatura e colore accento.

La riga intera resta il `summary`, quindi non nasce un secondo target cliccabile dentro il primo.
Il gruppo visivo del comando e' `.plan-exercise-fold-control`; usa le stesse chiavi
`plan.expand`/`plan.collapse` e lo stesso `.session-detail-mark` del disclosure condiviso.

Quando l'esercizio e' aperto, grip di riordino e X sono stati spostati nel corpo dell'editor. Prima
occupavano l'angolo destro del summary e costringevano a nascondere il chevron: su mobile non c'era
spazio per mostrare anche `RIDUCI`. Ora il comando di apertura/chiusura resta sempre leggibile e i
due comandi di modifica hanno una riga propria subito sotto.

---

## 2026-09-18 (54) — Le X non sono bottoni visivi

La scelta della voce 52 e' stata ritirata: le X **non** riprendono piu' la materia di “Salva
l'esercizio”. In tutti i punti dell'applicazione si vede soltanto il glifo `×`.

Il target resta 44×44 per non ridurre l'area da toccare, ma il suo contenitore e' invisibile:
`background: transparent`, `border: 0`, `box-shadow: none`, nessun cerchio, glow, tinta danger
o animazione. Lo stato `:active` ribadisce fondo trasparente e assenza di ombra, perche' la regola
globale dei bottoni metallici altrimenti riapparirebbe durante la pressione.

Resta soltanto l'outline di focus da tastiera, che e' un'indicazione di accessibilita' e non una
superficie permanente del comando.

---

## 2026-09-18 (55) — La scheda si salva solo quando e' diventata una bozza

La pagina della singola scheda segue la stessa regola della sezione obiettivi: **nessun comando
permanente "Modifica scheda" o "Salva scheda"**. I campi sono modificabili direttamente e la barra
con `NON SALVATO / ANNULLA / SALVA MODIFICHE` parte `hidden`.

La barra compare al primo cambiamento del modulo `plan-save` — nome, nota, ripetizioni, kg,
recupero — e anche per le modifiche strutturali che non generano da sole un evento di form:
aggiungere o togliere un esercizio, aggiungere o togliere una serie, riordinare. Queste operazioni
restano nel DOM come bozza e chiamano `markDirty()`; nessuna viene spedita prima della conferma.

`Annulla` ricarica la pagina e ripristina la versione del server. `Salva modifiche` spedisce una
sola snapshot della scheda. Il tasto `Esegui scheda` viene disabilitato mentre esiste una bozza,
per evitare di avviare una versione diversa da quella salvata.

La barra condivisa era troppo larga sul telefono: da **330 px** scende a **292 px** massimi
(`284 px` sotto 340 px), con gap e padding ridotti. Rimane una sola riga e continua a stare sopra
la bottom bar, ma non sembra piu' una seconda barra di navigazione.

---

## 2026-09-18 (56) — La barra della scheda non compariva: app.js si fermava prima

Il problema non era il markup della barra ne' il deploy. In `app.js` i quattro listener del drag
degli esercizi erano stati inseriti per errore **dentro il modulo della chat**, mentre
`moveExerciseDrag` e `finishExerciseDrag` sono dichiarate piu' avanti, in un'altra IIFE.

Il browser valutava subito
`document.addEventListener('pointermove', moveExerciseDrag, true)`: in quello scope il nome non
esisteva, quindi lanciava un `ReferenceError` e interrompeva l'esecuzione del file. Di conseguenza
tutto cio' che veniva dopo non partiva, compreso il controller della barra
`NON SALVATO / ANNULLA / SALVA MODIFICHE` e la logica che trasforma aggiunte/rimozioni in bozze.
Per questo in produzione le X e "Aggiungi esercizio" continuavano a fare POST immediati.

I listener del drag ora sono nello stesso modulo e **dopo** le funzioni che usano. In piu'
`markDirty()` scopre direttamente la barra `data-watch="plan-save"`, e gli input/change della
scheda chiamano `markDirty()` direttamente. Quindi la visibilita' del salva non dipende piu' da un
evento sintetico sul campo snapshot.

Aggiunto un test d'ordine: il binding di `moveExerciseDrag` deve comparire nel file soltanto dopo
la sua dichiarazione. Questo protegge proprio il tipo di errore che spezzava l'intero script.

---

## 2026-09-18 (57) — I bottoni non hanno piu' l'effetto domino

L'effetto “domino” veniva dai livelli sfalsati di `--lift-edge`: su un bottone sembravano piu'
tessere sovrapposte. I controlli ora restano una sola superficie.

La faccia metallica rimane. Sui bottoni restano `--edge-lit`, l'ombra morbida
`--shadow-card` e, dove previsto, il glow dell'accento. Il grip dell'esercizio e i piccoli
controlli del programma hanno perso allo stesso modo il `--lift-edge-xs`.

Anche `:active` non scala piu' il bottone e non cambia il numero di strati: durante la pressione
la geometria resta ferma. Le card e le tessere non interattive mantengono invece il loro spessore.

---

## 2026-09-18 (58) — La clessidra: quattro correzioni a una forma di ventotto pixel

*«Strozzatura simmetrica tra sopra e sotto.» «Le icone devono essere belle centrate nel cerchio.»
«Cerchio di sotto stesso diametro del pallino sopra, spessore cerchio uguale a spessore linea che li
collega.» «Più raccordo, zero spigolo, deve essere una curva unica.» «Quando passano in settimana
scorsa deve essere grigio come il pallino.»*

Cinque messaggi su una forma che occupa ventotto pixel per sessanta: il collegamento fra le due
attività fatte nello stesso giorno, nella striscia della settimana. Vale una voce non per la forma —
è finita bene ed è un dettaglio — ma perché **ogni richiesta era esatta e la mia diagnosi precedente
era sbagliata in tre casi su quattro**, e i tre errori sono dello stesso tipo.

### «Stesso diametro del pallino sopra»: erano tre pixel che nessuno sa nominare

L'anello era dipinto con `box-shadow: inset`, scelto apposta perché non tocca la scatola. Un'ombra
interna però si dipinge dentro il **riquadro di riempimento**: restava dentro il bordo trasparente da
un pixel e mezzo e veniva **venticinque dove il pallino sopra è ventotto**. Guardandolo non si vede
un'ombra rientrata: si vede un cerchio più piccolo, ed è esattamente così che è stato riportato.

Il bordo non si poteva ingrossare per rimediare — è quello che pareggia i riquadri interni e fa
cadere le due spunte sulla stessa verticale, e allargarlo avrebbe sciolto proprio la cosa che serve a
tenere. Ma si poteva **dipingere dal fondo**: un fondo arriva al bordo *esterno* (`border-box`), non
occupa spazio, e la scatola resta identica. Un gradiente radiale che tiene trasparente il centro e
accende gli ultimi tre pixel.

Un solo strato, e non bordo acceso più ombra interna — che pure darebbe tre pixel a filo: **due
anelli affiancati dello stesso colore lasciano fra loro la riga di antialias**, e sullo schermo si
legge come un cerchio doppio. Visto rendendo, dopo averlo scritto nell'altro modo.

### «Strozzatura simmetrica»: non era la strozzatura, era l'anello

Il raccordo entrava tre pixel e mezzo sopra e tre e mezzo sotto — simmetrico, misurato. Ma *sotto*
c'era l'anello rientrato di un pixel e mezzo, quindi sotto se ne vedeva un pixel e mezzo in più che
sopra. **Portato l'anello a filo, la simmetria è venuta da sé**: la stessa correzione ha risposto a
due richieste che sembravano separate.

### «Belle centrate»: non era il disegno

Il primo rimedio, tre giorni fa, era stato abbassare la sagoma di un pixel e mezzo perché *«il suo
disegno ha più aria sotto che sopra»*. Non è vero: i quattro disegni hanno l'inchiostro **centrato
nel loro riquadro**, misurato sul tracciato. Quel pixel e mezzo era un rimedio a un guaio diverso — la
sagoma toccava l'anello — e una volta rimpicciolita la sagoma restava lì a scentrarla, cioè a fare il
danno che doveva riparare.

La causa vera stava altrove: **una sagoma in linea si appoggia alla linea di base**, e sotto la linea
di base la riga tiene lo spazio per le pance delle lettere anche dove lettere non ce ne sono. Due
pixel e mezzo di vuoto *sotto* la sagoma, dentro una scatola che poi viene centrata: la scatola è
centrata e la sagoma no. `display: block` toglie la riga e la sagoma torna al centro da sola — qui e
in ogni altro punto in cui quelle icone compaiono.

**Misurato, non visto:** la voce andava da 163 a 191 e la sagoma da 167 a 182, cioè quattro pixel
sopra e nove sotto. A occhio era «un po' storta», e a occhio si sarebbe corretta con un altro
`translateY` — il terzo strato di rimedio sullo stesso sintomo.

### «Zero spigolo, una curva unica»: il raggio non si sceglie, si ricava

La richiesta ha una risposta esatta. Il cerchietto del raccordo deve essere **tangente alla barra da
una parte e al cerchio grande dall'altra**: più piccolo e i due non si toccano — resta una tacca; più
grande ed entra nel cerchio tagliandolo, e nel punto in cui esce c'è lo spigolo che è stato chiesto
di togliere. Con la vita a metà del vuoto, il centro del raccordo sta a (barra/2 + R) dall'asse e la
tangenza vuole che disti (raggio + R) dal centro del cerchio: **R = 3,81** per cerchi da ventotto,
barra da tre, vuoto da sei.

E c'è un fatto che ha chiuso la discussione fra *«più raccordo»* e *«zero spigolo»*, che sembravano
tirare in direzioni opposte: **sopra il valore di tangenza la bocca del raccordo si restringe invece
di allargarsi.** Il raggio tangente è anche il più largo possibile. Non c'era da scegliere.

*(3,85 e non 3,81 perché a filo esatto, fra due curve che si sfiorano, resta il capello di antialias:
un centesimo di sovrapposizione lo chiude e lo spigolo che introduce sta sotto il pixel.)*

### «Grigio come il pallino»: una regola che non poteva arrivarci

Una settimana passata perde il colore — il cerchio si svuota e diventa inchiostro — e c'è **già** una
regola che lo fa per il pallino, per la spunta e per le discipline. La catena era l'unica cosa rimasta
rosa in una colonna tutta grigia: con l'anello acceso diceva «questa è di adesso» di un giorno di otto
giorni fa.

Quella regola cambia il **colore** della voce, non il suo fondo. Scritto `var(--accent)` dentro il
gradiente non poteva arrivarci; scritto `currentColor` ci arriva **senza sapere che esiste una
catena** — e ci arriverà anche la prossima regola che spegne una colonna. Le regole che spengono sono
tre e nessuna sa di questa forma.

Lo stesso passaggio ha tirato fuori un difetto che nella settimana corrente non si poteva vedere: la
barra entrava **tre pixel** nel cerchio di sopra, e va bene finché quel cerchio è pieno. In una
settimana passata si svuota e resta il suo bordo, un pixel e mezzo: gli altri uno e mezzo restavano
dentro il cerchio vuoto, **un dentino appeso all'arco**. La barra adesso si accorcia dall'alto — ed è
l'unico strato che si accorcia, perché scatola e raccordi devono restare dove sono o si scioglie la
tangenza.

### La prova: geometria, non numeri

`BothDoneShowTogetherTest` fissava `height: 13px` e `box-shadow: inset 0 0 0 2px`. Era **rossa prima
di cominciare**, su valori che il giro precedente aveva già spostato — e il modo più economico di
rifarla verde è cancellare l'asserzione. È il difetto che questo progetto conosce (*una prova che
pinza una costante che si muove si rompe da sola*) nella sua forma peggiore: su una forma che è
cambiata quattro volte in tre giorni, *tutti* i numeri si muovono insieme, perché dipendono l'uno
dall'altro.

Adesso verifica le **proprietà**, e ricava i numeri dalle misure che stanno nel foglio di stile:

- il raggio del raccordo è tangente (formula chiusa, tolleranza sei centesimi) — e mai *sotto* la
  tangenza, che è il lato in cui resta la tacca;
- la vita cade a metà del vuoto, dove il vuoto è il `gap` della colonna, che sta in **un'altra
  regola**: chi lo cambia sposta la vita senza accorgersene;
- l'anello è spesso quanto la barra — due misure in due regole diverse, che niente teneva in pari;
- l'anello arriva al bordo esterno (`border-box`), che è il modo meccanico di dire «stesso diametro
  del pallino»;
- anello e raccordo dipingono con `currentColor`, che è il modo meccanico di dire «si spegne con la
  colonna».

Cambiare il diametro del cerchio o il vuoto fra le voci adesso **non rompe** la prova: la fa
ricalcolare, e se il foglio di stile non ha seguito, la prova dice il numero nuovo.

### Il metodo, che è l'unica cosa trasferibile

Cinque richieste, e tre volte la diagnosi a occhio era sbagliata: l'ombra rientrata, la linea di base,
la barra dentro il cerchio vuoto. Tutte e tre trovate **rendendo e misurando** — la pagina in
Chromium headless, `getBoundingClientRect` scritto in un `<pre>` in fondo, lo scatto guardato a
ingrandimento sei. Nessuna delle tre si vedeva nel diff, e tutte e tre erano **evidenti** nel numero.
È la stessa regola che questo progetto ha già scritto per le icone disegnate a mano: *se il risultato
è una cosa che si guarda, si verifica guardandola* — con il seguito che questo giro aggiunge, *e dove
l'occhio dice «un po' storto» si misura, perché l'occhio non sa dire di quanto né perché.*

---

## 2026-09-18 (59) — Un piano si può eliminare, e si porta via i suoi allenamenti

*«Attualmente non esiste possibilità di cancellare un piano di allenamento prolungato, e più piani di
allenamento generano più allenamenti che si sovrappongono agli altri. Devo poter eliminare un piano
di allenamento e conseguentemente tutti gli allenamenti programmati in quel piano devono sparire
ovunque.»*

Con accanto la schermata di novembre: un allenamento al giorno, tutti i giorni, per il mese intero.

### Il difetto era una scelta giusta, applicata al caso che non era il suo

Aprire un piano nuovo **abbandona** quello di prima — un blocco aperto alla volta, perché due
preparazioni attive sono due risposte alla domanda «cosa faccio martedì». Le sedute che il primo
aveva già scritto in agenda invece restano, e anche questo è deliberato: sta scritto nella migrazione
V84, `ON DELETE SET NULL` e non `CASCADE`, *«chiudere un blocco di preparazione non può cancellare
dall'agenda le sedute che l'atleta ha già davanti»*.

Quella frase parla del piano che **finisce**. Non aveva previsto il piano che si **sostituisce**: due
programmi addosso allo stesso mese, sessanta righe ciascuno, e nessuna pagina in grado di dire da
quale dei due venisse una seduta — perché **un blocco abbandonato non compariva da nessuna parte**.
Il calendario pieno sembrava una cosa che l'atleta si era fatto da sé.

È il motivo per cui questa voce non è solo «aggiunto un bottone elimina»: metà del lavoro è stato
rendere visibile una cosa che c'era già.

### L'elenco, e dove sta

`/programma` mostra i piani che occupano ancora l'agenda, con **quanti allenamenti** ciascuno ci
tiene. Il numero è il punto: senza, l'elenco direbbe che ci sono tre piani e non quale dei tre sta
riempiendo novembre.

**Sopra i due rami della pagina**, ed è la decisione meno ovvia. `/programma` mostra il modulo a chi
non ha un blocco aperto e il programma a chi ce l'ha; chi si ritrova il calendario pieno di piani
sovrapposti è quasi sempre nel primo caso — i suoi piani sono tutti abbandonati. Un elenco scritto
dentro il ramo del programma sarebbe invisibile esattamente alla persona per cui esiste.
`DeleteAPlanAsksFirstTest` lo verifica sulla posizione, che è l'unica cosa che una prova può leggere.

E **non passa dall'interruttore** del generatore. `MacroCycleService.current` risponde «nessuno» a
generatore spento, il che è giusto per chi disegna un programma e sbagliato qui: le sedute in agenda
restano scritte comunque, e poter fare pulizia non può dipendere da una funzione accesa.

Su `/planned` — che è la pagina dove il difetto si vede — c'è una riga sola, **da due piani in su**:
«questi allenamenti vengono da 2 piani diversi, e si sommano», con il collegamento all'elenco. Non si
elimina da lì: due punti per la stessa azione distruttiva sono due modi di sbagliarsi.

### Cosa sparisce, e cosa no

Spariscono **tutte** le sedute di quel piano, passate comprese. La tentazione era riusare la query
che già c'era — quella di `saveToCalendar`, che prende da oggi in avanti perché il passato non si
riscrive — e sarebbe stata la riga sbagliata: una seduta di tre settimane fa mai fatta e mai saltata
resta in cima alle attività programmate, che è la lista fatta apposta per mostrare ciò che è rimasto
in sospeso. Eliminato il piano, sarebbe rimasta lì per sempre senza più niente a cui ricondurla.

Restano quelle **già eseguite**, che perdono solo il legame col piano. Un allenamento fatto è un
fatto: cancellare il piano che l'aveva previsto non lo disfa, e toglierlo vorrebbe dire riscrivere
all'indietro la percentuale della settimana di una persona che ha chiesto tutt'altro. L'elenco lo
dice prima di premere — «3 già fatti: restano nel tuo storico» — invece di spiegarlo dopo.

**«Ovunque» è una conseguenza, non un elenco di posti da aggiornare.** La striscia della home, il
calendario del mese, la settimana di `/planned`, i riquadri del coach e il prompt leggono tutti la
stessa tabella: tolte le righe, sono spariti da tutti e cinque senza che nessuno dei cinque sappia
che esistono i piani. È la ragione per cui si cancellano righe invece di marcarle nascoste — una
seduta «nascosta» avrebbe voluto una condizione in più in ognuna di quelle cinque letture, e la
quinta ce la si dimentica.

Il feedback del piano se ne va con lui (`ON DELETE CASCADE`, V83): sono note scritte su un programma
che non c'è più.

### La conferma, con le parole dell'azione

*«Se uno schiaccia elimina mostra alert "eliminando questo piano di allenamento eliminerai tutti gli
allenamenti correlati, sei sicuro?" e bottoni "no, tienilo" e "sì, eliminalo".»*

Il dialogo esiste già ed è **uno per tutta l'applicazione** — non si può scrivere un `onclick`, la
CSP lo scarterebbe in silenzio, ed è già successo che tutte le conferme sparissero così. Quello che
mancava erano le parole dei due bottoni, che erano «Annulla» e «Conferma» per chiunque.

Non è un vezzo di scrittura. «Annulla / Conferma» chiede di confermare un'azione che sta scritta
altrove — nella domanda, che su un dialogo modale esce dall'attenzione appena si guardano i bottoni.
«No, tienilo / Sì, eliminalo» porta l'azione **dentro** la risposta: si può rispondere senza
rileggere.

Arrivano dal bottone premuto (`data-confirm-yes`, `data-confirm-no`) e **si rimettono a posto da
sole**, perché il ramo che le assegna è lo stesso che ricade sul valore di partenza. Senza, la
conferma successiva — un'altra, altrove — chiederebbe di cancellare l'account offrendo «No, tienilo».
Famiglia nota: si rende, quindi niente diventa rosso.

### Un difetto trovato per strada

`saveToCalendar` scriveva l'intero programma in agenda **senza dire al cruscotto che qualcosa era
cambiato**. Ogni altra scrittura dell'agenda passa da `trainingChanged`, che invalida i numeri in
cache; questa no, perché sta in un'altra classe. Non si vedeva — i riquadri si riscrivono comunque
quando l'impronta dei fatti si muove — ma per il tempo di una pagina l'atleta leggeva un riepilogo
scritto su una settimana che non era più la sua. La regola sta scritta in un posto solo, in
`PlannedSessionService`, e adesso ha un modo di essere chiamata da fuori (`agendaChanged`).

### Quello che deliberatamente non si fa

**Non si tocca la gara.** Un piano aperto con un nome di gara la segna sul calendario, e quella data
resta anche eliminando il piano: è un fatto dell'atleta, non del programma — e non si sa, guardando
la riga, se fosse già lì prima. Ha una conseguenza visibile e va detta: chi ha aperto due volte lo
stesso piano ha **due gare identiche** sul calendario, e quelle si tolgono una per una da lì.

**Non si limita il numero di piani aperti.** Uno alla volta è già imposto dallo stato, e i doppioni
in agenda ora si vedono e si eliminano; impedire di riaprirne uno sarebbe la risposta a un problema
diverso da quello riportato.

---

## 2026-09-19 (60) — «Preparazione gare»: la pagina risponde a «a che punto sono»

*«Prepara una gara deve diventare "preparazione gare" e, se aperto, deve mostrare un recap delle gare
fissate e dei piani attualmente in essere.»*

Il nome al singolare descriveva un modulo: si arrivava qui per aprire un piano e non c'era altro da
fare. Al plurale la pagina si prende in carico una domanda diversa — **a che punto sono** — e la
risposta sono due elenchi in cima: le gare che ho segnato, e i piani che sto seguendo. Il modulo
resta sotto: è una delle cose che si fanno qui, non più l'unica.

Le gare **solo davanti**. La finestra delle date segnate guarda anche due mesi indietro perché serve
al coach, che di una gara corsa la settimana scorsa ha molto da dire; un recap di *preparazione*
parla di quello che c'è da preparare, e una gara passata qui sarebbe una riga su cui non si può fare
niente.

La riga è **quella della home, frammento compreso**. `eventRow` esiste già proprio per questo: una
seconda scrittura della stessa riga diverge al primo ritocco, e quella della home è già passata per
tre correzioni — il formato della data, il conto dei giorni, e il fatto che toccandola si apre la
correzione invece del calendario. Che porti alla correzione è anche il modo di togliere una gara
doppia, che è quello che succede aprendo due volte lo stesso piano con lo stesso nome.

---

## 2026-09-19 (61) — La suite era rossa da prima, e le nove ragioni erano tre difetti e sei prove fragili

Otto prove rosse arrivate con la PR #44 (l'importatore di schede spostato in libreria), più una nona
comparsa da sola il sabato mattina. Vale una voce perché **il rapporto era tre a sei**: solo un terzo
segnalava un difetto vero, e gli altri sei erano prove scritte in modi che questo repository ha già
pagato almeno dieci volte.

### I tre difetti veri, che le prove hanno preso

**La foto della scheda ha perso l'animazione di attesa.** L'importazione stava nel costruttore, dove
il modulo era un `hx-post` e l'indicatore lo accendeva HTMX da solo; è passata alla libreria come
modulo normale, e un modulo normale non ha nessun indicatore. Leggere una foto è una chiamata al
modello: venti secondi di pagina ferma, e il bottone premuto una seconda volta. Rimessa con
`data-waiting`, che è il meccanismo che questa applicazione usa già per il piano alimentare — l'altra
lettura di foto lunga.

**«Scheda salvata» non arrivava più.** Il salva è diventato la barra fissa condivisa, e la conferma è
rimasta indietro: il controller continuava a scrivere `savedKey` nel modello e nel flash, e nessun
template lo leggeva. La sparizione della barra è un segnale più debole di una frase — si nota solo se
si stava guardando lì.

**`.mic-fab` scritta due volte a classe secca.** La seconda vince in silenzio, e chi legge la prima
non lo sa. Adesso la sovrascrittura si chiama `a.mic-fab`: il microfono è un `<a>` che fa il mestiere
di un bottone, quindi il nome dell'elemento dice anche quale delle due è quella voluta.

### Le sei prove, e sono tutte la stessa famiglia

Cinque su sei verificavano **un'assenza o un numero esatto**, che è la forma in cui una prova si
rompe da sola:

- **un conteggio come uguale.** «Diciannove destinazioni nel cassetto» è fallito su una destinazione
  *aggiunta* — il caso opposto a quello che quella prova esiste per prendere. Adesso è un pavimento:
  se ne sparisce una si vede, se ne arriva una no.
- **un'assenza cercata su tutto il foglio di stile.** `doesNotContain("rotate(90deg)")` per dire che
  la X non gira: quella rotazione esiste da mesi ed è il triangolino delle fisarmoniche. Per giunta
  non proteggeva nemmeno quello che diceva — una X con `rotate(45deg)` sarebbe passata. Ristretta
  alle regole che nominano `orb-x`.
- **un'assenza cercata dentro un `<template>`.** Lo stampo che lo script clona porta la classe
  `plan-set-blank` per definizione, e un `<template>` **non si rende**: per chi legge il sorgente sono
  caratteri come tutti gli altri. Tolto lo stampo prima di guardare.
- **un attributo confrontato per intero.** `class="plan-exercise-remove"` non trova più un bottone
  che adesso porta anche `delete-x orb-x` — cioè che c'è ed è pure più curato di prima.
- **un alone contato.** «Uno solo prende il bagliore largo» è diventato tre, e i due nuovi sono
  riempiti nel colore dell'accento esattamente come il primo. La regola vera non era «uno»: era che
  **l'alone appartiene al pieno**, e adesso è quello che la prova verifica — ogni regola che accende
  il bagliore deve anche riempire con l'accento.

La sesta è di un'altra specie e vale il doppio:

- **una prova che legge l'orologio vero accanto a una data finta.** La gara del fixture è del 12
  settembre, la finestra del blocco sono i sette giorni che finiscono *oggi*: ha funzionato fino al 18
  ed è diventata rossa il 19, di sabato, su un commit che non l'aveva sfiorata. È la regola di casa
  sull'`AthleteNow` — *un solo momento di riferimento* — applicata a una prova: un dato finto e un
  orologio vero sono due tempi nella stessa stanza, e prima o poi si allontanano.

### Cosa se ne porta via

Il modo di scrivere una prova su un'assenza è uno solo: **restringere il testo su cui si cerca a
quello di cui si parla.** Il resto sono varianti — prima erano i commenti, adesso è lo stampo, il
foglio intero, la lista di classi. E un numero esatto va bene solo dove il numero è la cosa che si
sta proteggendo: «non meno di» dice la stessa cosa senza rompersi su una funzione in più.

---

## 2026-09-19 (62) — Il piano segna la sua gara, una volta sola, e la riga si impagina uguale per tutte

Tre cose riportate insieme, e le prime due sono lo stesso punto del codice preso da due lati.

### «Un piano per una gara non genera la stella in calendario»

*«Quando creo un programma di allenamenti per una gara si deve automaticamente creare la gara fissata
in quel giorno, perché ora un piano per una gara non genera l'icona della stella in calendario né il
promemoria in homepage per quella gara.»*

Aprire un blocco scriveva la data segnata **solo se** l'atleta compilava il campo del nome. Il
risultato è dodici settimane verso una gara che per il resto dell'applicazione non esiste: niente
stella nel mese, niente riga in home, niente nei riquadri del coach, niente nel prompt — perché tutti
e quattro leggono le *date segnate*, non i blocchi.

Adesso si segna sempre. **Il nome, quando manca, lo mette il tipo di gara**: "Maratona", "Hyrox". Non
è un bel nome e non deve esserlo — è il nome che si corregge in un tocco dalla riga stessa, e vale
infinitamente più di una data non segnata. La data e il tipo li ha scelti l'atleta, quindi la riga
non inventa niente.

### E l'altra metà: la stessa gara segnata due volte

Due giorni prima, con la schermata cerchiata: due *"HYROX Milano"*, stesso 13 dicembre, una sotto
l'altra. Vengono da aver riaperto lo stesso piano per correggerlo — ogni apertura segnava la sua
gara.

Stesso punto del codice, difetto opposto: **se si scrive sempre, si deve scrivere una volta.**
`AthleteEventService.markOnce` riusa la riga che c'è già per quel giorno, quel tipo e quel nome —
confrontato senza maiuscole e senza spazi ai bordi, perché "HYROX Milano" e "Hyrox Milano " battute a
un mese di distanza sono la stessa domenica.

**Deliberatamente non dentro `add`**: il modulo a mano resta com'è. Lì due righe sullo stesso giorno
sono una scelta di chi scrive — due gare la stessa domenica esistono — e un doppione lo vede e lo
cancella. Qui invece la riga la scrive l'applicazione, e un doppione scritto da lei l'atleta non se
lo spiega. La regola che ne esce vale per la prossima volta: **una riga che scrive l'applicazione al
posto dell'atleta va scritta in modo che scriverla due volte non faccia danno.**

### «Elimina evento, sempre con richiesta di conferma»

Il comando c'era, in fondo a un cassetto: la riga della home apre *Modifica*, e sotto tutti i campi
del modulo c'è *Togli*. Chi si ritrova una gara doppia la vede **nel recap**, ed è lì che deve poterla
togliere. Sta fuori dalla riga e non dentro, perché la riga è un collegamento e un `<button>` dentro
un `<a>` non è markup valido.

**Si torna dove si è premuto.** Le gare adesso si eliminano da due posti, e rimandare sempre alla home
vuol dire che chi stava facendo pulizia fra i piani si ritrova altrove dopo ogni riga tolta. Il
parametro dice *da quale pagina* e il controller traduce: accettare un indirizzo e rimandarci sopra
sarebbe un redirect aperto.

### «Sistema l'impaginazione delle informazioni»

Con la riga di mezzo cerchiata. La riga di una data segnata era un flex che andava a capo: il giorno
stava in fondo alla prima riga finché ci stava e scendeva quando il nome era lungo — quindi quattro
gare si impaginavano in quattro modi diversi, e su una di quelle il «Modifica» finiva da solo su una
terza riga, incollato alla gara sotto. Niente di rotto, nessun errore: solo un elenco che non si
legge in colonna perché le colonne non ci sono.

Adesso è una griglia, e le posizioni sono **dette**: sopra il nome e il tipo, sotto il giorno e quanto
manca, a destra di quella riga il comando. La metà che fa reggere il resto è `details[open]`: chiuso
il comando è una parola in fondo alla seconda riga, aperto è un modulo intero e si prende una riga
tutta sua da un bordo all'altro. È un selettore, quindi lo dice il foglio di stile e non uno script —
senza, il modulo si aprirebbe schiacciato in una colonna larga quanto la parola «Modifica».

### Un inciampo, e una prova di ieri che ci è ricascata

`.programme-race` esisteva già — è la riga *"Gara il 6 dicembre"* nella testata del programma,
maiuscoletto e spaziata. Chiamando `programme-race` anche la voce del recap, dentro le gare diventava
maiuscolo tutto, nomi compresi. Visto rendendo, in un colpo d'occhio; corretto in
`programme-race-row`.

E `ARaceOnTheCalendarOffersAPlanTest` cercava `redirect:/programma` **su tutto il controller** per
dire che dopo aver segnato una data non si viene spediti sul modulo del programma: è diventata rossa
il giorno in cui una gara *tolta* dal recap ha avuto il suo ritorno. La stessa famiglia della voce
61, il giorno dopo averne raccolte sei — ristretta al metodo che segna.

---

## 2026-09-19 (63) — La settimana dell'agenda è intera, e i giorni passati raccontano invece di rifiutare

*«Mostra sempre settimana intera con attività completate come in homepage.»* Con la schermata di un
sabato: due colonne, sabato e domenica, e nient'altro.

**È la terza volta che questa riga si muove**, e le tre richieste vanno lette insieme perché a prima
vista si contraddicono:

1. partiva dal lunedì;
2. *«non mostrare mai attività programmate, eseguite, saltate o scadute in giornate antecedenti la
   data odierna nella sezione attività programmate, sono inutili»* → parte da oggi;
3. *«mostra sempre settimana intera con attività completate come in homepage»* → torna al lunedì.

**Non si contraddicono: chiedono cose diverse sullo stesso posto.** Quello che era inutile era il
*programma* di un giorno andato — un cerchio da toccare, trascinare e saltare che non serviva più a
niente, cioè una riga che occupa spazio e rifiuta ogni gesto. Quello che è stato chiesto adesso è il
*consuntivo*, che è la cosa per cui si apre questa pagina di sabato: come è andata la settimana, e
quindi cosa vale la pena mettere nei giorni che restano.

Quindi un giorno passato **c'è** e mostra le stesse sagome della striscia della home: la spunta su
quello che è stato fatto, il segno in diagonale su quello che era previsto e non è successo. Niente
cerchio-etichetta che apre una scheda, niente campo del giorno da salvare, niente «+»: è la
distinzione che tiene insieme tutte e tre le richieste, e la prova la sorveglia così.

### L'esito lo calcola la funzione che disegna la home

Non è economia di righe: è l'unico modo perché i due disegni della stessa settimana non si
contraddicano. La regola per cui **un allenamento registrato lo stesso giorno nella stessa disciplina
chiude una seduta** vale a tempo di lettura, e riscriverla qui vorrebbe dire due regole che divergono
al primo ritocco — con l'agenda che barra di rosso una corsa che la home spunta.

Ne viene gratis l'altra metà della richiesta: gli allenamenti **non programmati** compaiono, perché
quella funzione li conta già. Era stato riportato altrove con le stesse parole — *«a calendario non
risulta l'allenamento non programmato che ho fatto ieri»*.

### Due cose viste solo rendendo

**«Riposo» sopra una palestra fatta.** La colonna scrive RIPOSO quando è libera, e «libera» guardava
solo il programma e le date segnate: un lunedì di palestra non programmata aveva la sua sagoma sotto
la parola RIPOSO. È esattamente la bugia che la domenica della gara diceva prima che le date segnate
entrassero in quel conto — stessa forma, terzo addendo.

**L'opacità dei giorni passati.** Era `.55`, e andava bene quando dicevano «non ci puoi fare niente».
Sotto quel valore una spunta e una riga barrata non si distinguono più, cioè si perde proprio la
metà che è stata chiesta. Portata a `.78`: indietro rispetto ai giorni su cui si può ancora agire,
ma leggibile.

### Cosa resta deliberatamente fuori

Da un giorno passato **non si apre più la scheda della seduta**: non si sposta, non si salta, non si
cancella. Sono le stesse cose che non si potevano fare prima, con la differenza che adesso non c'è
nemmeno il comando che le rifiutava. Se un domani servisse correggere all'indietro — «questa in
realtà l'ho fatta» — il posto è lo storico, non questa griglia.

---

## 2026-09-19 (64) — Il cassetto: un albero che si vede, e uno stato che non risponde a due domande

Due segnalazioni sullo stesso menu, arrivate a un'ora di distanza, e la seconda spiega la prima.

### «Collega chiaramente le sottovoci con le voci che le aprono»

Con il disegno accanto: un filo che scende dall'intestazione del gruppo e un pallino su ogni voce.

**Il rientro da solo non bastava.** Diciotto pixel dicono «più dentro» a chi sa già che c'è un
dentro; con due gruppi aperti di fila, l'ultima voce rientrata e l'intestazione successiva stanno a
sei pixel l'una dall'altra e l'occhio le legge come una lista sola. Il filo è la stessa informazione
detta da una cosa che si vede senza leggere.

**Un solo pseudo-elemento, due gradienti.** Il triangolino dei gruppi occupa già `::after`, quindi
filo e pallino stanno insieme nel `::before`: una barra verticale al centro della colonna e un
cerchio a metà altezza. È lo stesso modo in cui è disegnata la catena delle attività fatte nella
striscia della home — un fondo a più strati, non due scatole.

**L'ultima voce chiude il ramo**: la sua barra è alta la metà e finisce nel suo pallino invece di
proseguire nel vuoto. Si ottiene accorciando lo *strato*, non l'elemento, così il pallino resta dove
deve. E il ramo dentro il ramo ha il suo filo, spostato quanto il suo rientro: senza, i due livelli
condividono una riga verticale e l'albero dice il contrario di quello che è.

**Filo e pallini dello stesso colore**, e discreto. La prima stesura accendeva i pallini di un grigio
più chiaro della barra — la logica era che un cerchio da tre pixel al nove per cento di bianco si
vede meno di una barra da due, vero in astratto e sbagliato qui: *«i puntini stesso colore delle
righe, così sono troppo ingombranti visivamente, distraggono e sporcano la UI»*. Una fila di pallini
più accesi del filo diventa un secondo elenco accanto all'elenco. L'albero è una cosa che si vede
senza guardarla: deve dire «queste voci stanno sotto quella» a chi scorre, non chiedere attenzione a
chi legge. `--line` fa da sé i due temi — un bianco tenue sul fondo scuro, un grigio chiaro su quello
chiaro — che è come è stato chiesto.

### «Attività programmate è sotto Allenamenti, perché è rossa? Non è coerente»

Aveva ragione, ed è un difetto di **grammatica**, non di gusto. In questo cassetto l'accento vuol
dire un solo livello — le voci di primo livello sono tutte accese, le sottovoci tutte spente — e la
pagina corrente prendeva l'accento *qualunque fosse il suo livello*. Una sottovoce accesa si legge
come una voce di primo livello: l'albero diceva una cosa e il colore un'altra.

La regola che ne esce vale oltre questo menu: **uno stato non può rispondere a due domande.** Dove
sei lo dicono il fondo e il pallino acceso sul ramo, che è anche quello che dice *dove* sei dentro
l'albero. A che altezza sei lo dice il colore del testo, e nient'altro.

**E il filo sul fianco se n'è andato**, un'ora dopo: *«togli quella parentesi e lascia solo il
pallino colorato che ricordi che pagina c'è aperta ora»*. Era un'ombra interna da tre pixel sul bordo
sinistro, e dentro una pastiglia con gli angoli tondi si legge come una parentesi aperta. Aveva anche
una ragione più vecchia per andarsene: quel filo era nato quando il cassetto **non aveva un albero**,
cioè quando nessun altro segno diceva dove si era. Adesso lo dice il pallino, e lo dice meglio —
perché sta sul ramo, quindi dice anche dentro cosa.

Il conto finale è due segni per «sei qui» invece di tre, e nessuno dei due prende in prestito il
colore che significa un'altra cosa.


---

## 2026-09-19 (63) — Una data segnata si toglie da dentro il suo riquadro

*«Aggiungi una piccola X in alto a destra per eliminare l'evento fissato, dopo richiesta di conferma,
e una voce piccola "modifica" per modificare data nome categoria ecc.»* E, sul recap delle gare:
*«togli l'opzione elimina gara da lì, applica stessa X e modifica — il box deve essere identico.»*

### Cosa c'era prima, e perché erano due cose diverse

Lo stesso riquadro — «IN CALENDARIO», il nome, il giorno e i giorni che mancano — si toglieva in due
modi a seconda della pagina. Sul recap di «Preparazione gare» con un **Elimina la gara** scritto a
piena riga *sotto* il riquadro; sulla home e sotto la settimana, **in nessun modo**: bisognava aprire
la correzione, scorrere tutti i campi del modulo e trovare *Togli* in fondo.

Il bottone stava fuori dal riquadro per una ragione buona, ed è la ragione che il cambio ha dovuto
sciogliere: il riquadro era un `<a>`, e un `<button>` dentro a un collegamento non è markup valido —
il browser lo riordina come vuole e quello che succede al tocco smette di essere prevedibile.

### Come sta adesso

Il riquadro è un `<div>`, il collegamento è **dentro** ed è esteso a tutta la superficie con un
`::after` assoluto — la stessa forma che ha già la libreria delle schede, dove la riga intera apre la
scheda e i comandi sopra restano indipendenti. Quindi:

- si tocca ancora dove capita e si apre la correzione, che era stato chiesto tempo fa (*«cliccando il
  reminder dell'evento sotto la settimana deve aprirmi direttamente il form di modifica»*) e non si è
  perso;
- la X è un bottone vero, sta sopra il velo del collegamento (`z-index` 2 contro 1) e chiede prima,
  con le parole dell'azione;
- **«Modifica» adesso è scritto.** Il riquadro si apriva al tocco da sempre e non lo diceva da
  nessuna parte: chi non prova non lo scopre. La voce non aggiunge una strada, nomina quella che c'è.

**Il "box identico" non è una cosa da tenere allineata**: X e voce stanno dentro `eventRow`, quindi
le due pagine includono lo stesso markup e non c'è niente che possa divergere. Il recap non ha più un
comando suo — solo `from='programma'`, che resta un valore noto e non un indirizzo, così chi fa
pulizia lì dentro ci torna invece di atterrare sulla home.

Le chiavi si chiamano `event.drop.confirm*` e non più `programme.races.confirm*`: il riquadro non è
più di una pagina sola, e un nome che dice «gare» su una X che toglie anche un intervento è il genere
di bugia che il prossimo che legge si porta dietro. `programme.races.delete` è sparita con il bottone.

### Quello che ha preso il rendering, e il diff no

A occhio il riquadro stava; misurato a 390 non era detto. `.week-next-event-when` e
`.week-next-event-what` sono elementi flex, e `min-width: auto` vuol dire *«non scendo sotto il mio
contenuto»*: con «Modifica» accanto, `13 DIC 2026 fra 85 giorni` poteva tenere il riquadro più largo
della colonna. È la stessa famiglia del `minmax(0, 1fr)` già scritta in CLAUDE.md, e vale la pena
ripeterla perché è arrivata da un lato inatteso — non una griglia, una riga di due parole. Adesso
quelle righe hanno `min-width: 0` e cedono; il nome lungo va a capo invece di allargare la card.

### E il titolo del modulo, che annunciava un cambio di sostanza

*«Anziché "la gara e i tuoi numeri" metti "fissa una gara o un evento"»*, con sotto, in piccolo,
*«esempio: un Hyrox, un test importante, un intervento chirurgico o il rientro all'attività
agonistica dopo uno stop»*. Quattro casi scelti bene: due aprono un programma e due no, quindi si
legge subito che il modulo serve anche a chi non ha nessuna gara da preparare.

Il titolo prometteva una cosa che il modulo non faceva — e un titolo che promette è peggio di un
titolo sbagliato, perché chi arriva per segnare un rientro compila un modulo che gli chiede il passo
sul chilometro. La seconda metà della voce, qui sotto, è come si è chiusa.

---

## 2026-09-19 (64) — «Fissa una gara o un evento»: cinque tipi, due programmi

*«L'utente deve anche potersi preparare per un rientro nella corsa, un intervento o qualsiasi altra
cosa, quindi aggiungi queste opzioni anche lì»* — con allegata la tendina *«Che cos'è»* del riquadro
delle date segnate: **Gara, Test, Rientro, Intervento, Altro**, cioè i cinque valori di `EventKind`.

### Cosa si è deciso, e cosa no

Le due letture della richiesta portavano a lavori di taglia molto diversa: **fissare qualsiasi data**
tenendo il programma per gara e test, oppure **periodizzare davvero** verso un rientro e dopo un
intervento — due matematiche nuove in `RaceGoal.Family`, una che riparte dal basso e una che si
allontana da una data invece di puntarci. È stata scelta la prima, esplicitamente.

Perché è anche la lettura che **non contraddice una decisione già presa**. `EventKind.deservesAPlan()`
dice da prima di questo modulo che solo gara e test meritano una preparazione, e la ragione scritta
accanto regge ancora: *«offrire dodici settimane di preparazione a chi ha appena segnato
un'operazione è il tipo di domanda che fa chiudere l'applicazione»*. Un intervento è una data **da
cui** ci si allontana, un rientro un punto da cui si riparte piano. La seconda lettura resta
possibile; costerebbe riscrivere quella regola, e la riscrittura sarebbe una decisione sua.

### Come è fatto

Un `<select name="kind">` con i cinque tipi, subito sotto la data. Scelto un tipo che un programma
non ce l'ha, i campi del programma — la gara, i giorni, i giorni occupati, il passo, la settimana più
alta — spariscono, e il bottone smette di dire *«Costruisci il programma»* e dice *«Fissa la data»*.
Si segna la data, si torna al recap dove la riga appena scritta è lì, e basta.

**A decidere è il server.** I campi restano nel markup e li nasconde lo script — come la disciplina
nel modulo delle date, e per la stessa ragione: senza JavaScript si vede tutto e funziona lo stesso.
Ma allora arrivano comunque nella richiesta, quindi `ProgrammeController.open` rifà la domanda per
conto suo. Una richiesta che porta `goal=hyrox` con `kind=SURGERY` non apre dodici settimane verso
un'operazione al menisco, qualunque cosa fosse acceso sullo schermo.

**La regola sta in un posto solo.** L'elenco dei tipi che un programma ce l'hanno lo scrive il
controller filtrando `deservesAPlan()`, e arriva allo script come `data-plan-kinds`. Un elenco
battuto a mano dentro `app.js` sarebbe la metà che il giorno in cui la regola cambia resta indietro —
ed è già successo qui: il blocco che nasconde la disciplina porta ancora la sua copia di
`hasDiscipline()` (`['RACE','TEST','RETURN']`). Quello è il verso in cui va sistemato, non il
contrario.

### Tre dettagli che sarebbero costati un giro

**Assente vuol dire gara, non «altro».** `EventKind.from(null)` risponde `OTHER`, che è giusto per il
modulo delle date — un tipo sconosciuto non deve rifiutare la richiesta di nessuno — e sarebbe
sbagliato qui: una richiesta senza il campo è una richiesta scritta prima che il campo esistesse, e
il ripiego giusto è quello che faceva allora. Con `OTHER`, un segnalibro vecchio avrebbe smesso di
aprire il programma senza che niente lo dicesse.

**Il nome di ripiego è diventato una funzione.** La stessa scelta — il nome scritto dall'atleta,
oppure il tipo stesso — serve adesso a due chiamate con due chiavi diverse: `programme.goal.<gara>`
per una preparazione, `event.kind.<tipo>` per una data che un programma non ce l'ha. Senza un nome
`markOnce` rifiuta la riga, e una data non segnata è una data che per il resto dell'applicazione non
esiste.

**Un intervento non ha una disciplina.** `hasDiscipline()` ne dà tre su cinque; il modulo passava
`RUNNING` sempre, e su un'operazione al menisco sarebbe stata una disciplina inventata — disegnata
nella striscia della settimana come se ci fosse da allenarsi.

### E due etichette che dicevano «gara»

*«Giorno della gara»* e *«Come si chiama»* diventano `event.field.day` ed `event.field.title`, cioè le
stesse parole del modulo delle date segnate, e la legenda della scatola passa da *«La tua gara»* a
*«La data che fissi»*. Un rientro a cui si chiede il «giorno della gara» è il genere di dettaglio che
fa sembrare scritto da una macchina tutto il resto della pagina.

---

## 2026-09-19 (65) — La scheda si crea in tre passi, e Hybrx la propone nel primo

*«Voglio uno step prima di tutto che mi permetta di scegliere che tipo di scheda creare:
personalizzata o fatta da Hybrx. Se scelgo Hybrx, mi deve proporre una scheda che io poi posso
modificare nello step successivo. E "fatela scrivere da Hybrx" è presente anche quando apro una
scheda già creata: lì vorrei toglierlo, la voglio solo quando sto creando una nuova scheda.»*

### Il difetto era dove stava la porta, non cosa faceva

La scrittura di Hybrx viveva in una carta piegata **in cima al costruttore**, cioè su una scheda che
esiste già. Sbagliata due volte:

- **Chi non ha mai avuto una scheda** — le persone per cui quella funzione è stata scritta — doveva
  prima creare una scheda vuota per scoprire che qualcuno poteva scrivergliela. La porta per chi
  parte da zero stava dietro alla cosa che non sapeva fare.
- **Chi una scheda ce l'ha** se la trovava in cima a ogni visita, e apre quella pagina tre volte a
  settimana per guardare il nome e gli esercizi.

E faceva una cosa che nessuno si aspettava: **scriveva subito**. Il primo giorno finiva in fondo agli
esercizi già presenti, gli altri giorni diventavano schede nuove — da cui la spunta di conferma, che
era il cerotto sopra il fatto che quella carta stava nel posto sbagliato.

### Come sta adesso

Tre passi: **come la vuoi fare**, il nome, la scheda. Il primo è nuovo; gli altri due sono quelli di
prima, spostati di uno.

Scegliendo Hybrx compaiono le tre domande e un comando che chiede la proposta. La risposta **non
scrive niente**: `GymPlanWriter.draft` — la stessa fase di proposta che il coach in chat usa già —
torna le righe, e quelle righe atterrano **dentro ai campi** dei due passi successivi. L'atleta le
corregge e preme "Crea scheda" come chiunque altro. Finché non la preme, in libreria non c'è niente:
è la promessa che quella pagina faceva già, e una scrittura a metà strada l'avrebbe rotta.

**Un giorno solo.** `GymPlanWriter` ragiona a N giorni = N schede e questo modulo ne crea una:
"crea una nuova scheda" è singolare, e un secondo e un terzo giorno nati senza che nessuno li abbia
visti sono esattamente le schede che poi si cancellano a mano.

**Le ripetizioni adesso si salvano.** Non c'erano nel modulo di creazione e `createStarted` passava
`null`: andava bene finché la scheda la scriveva l'atleta a mano, ha smesso di andare bene subito,
perché una proposta di Hybrx è fatta **soprattutto** di ripetizioni e recuperi — i carichi non li dà
per scelta, e nessuno può dire quanto deve spingere uno sconosciuto. Senza quel campo la proposta
arrivava svuotata della sua metà utile.

**Il modulo vuoto e la proposta sono lo stesso markup.** `PlanDraftView.blank()` è un esercizio con
una serie, cioè come la pagina nasceva prima, quindi il frammento cicla e basta: nessun ramo fra
"proposta" e "vuoto", che sarebbe il ramo provato una volta sola.

**Senza JavaScript funziona.** Il comando è un `<button type="submit" formaction>`, non un bottone
che vive solo di script: il modulo intero parte verso lo stesso indirizzo e torna la pagina
ricompilata; con HTMX la richiesta è identica e torna solo il blocco dei due passi. Le due risposte
le decide il controller, come ovunque qui dentro.

### Quello che se n'è andato

`POST /plans/{id}/write` non ha più nessuno che lo chiami, quindi non c'è più — con le chiavi che
erano soltanto sue (`plan.write.heading`, `.explain`, `.appendWarn`, `.appendConfirm`, `.days`,
`.cost`, `.submit`, `.done`, `.error.notConfirmed`). `GymPlanWriter.write` resta e non è un avanzo:
la usa l'onboarding, che di schede ne crea davvero più di una in un colpo solo.

### Due cose che ha preso il render, e il diff no

**Le carte della scelta erano scritte in maiuscolo spaziato.** Sono `<label>` perché avvolgono un
radio, e in questo foglio *ogni* `<label>` è condensata, maiuscola, 11,5px e spaziata 1,2 — il
mestiere giusto per la parola sopra un campo, sbagliato per un titolo con sotto una frase. Si
leggeva «ME LA SCRIVE HYBRX / TE NE PROPONE UNA DAI TUOI OBIETTIVI…»: tre righe di insegna al posto
di una spiegazione. È la trappola già scritta in `CLAUDE.md`, e si disegnava benissimo.

**Il recupero proposto non si vedeva.** L'etichetta "Recupero" sta dentro alla pastiglia e lasciava
diciotto pixel di testo: bastavano a scriverci guardando, non a rileggere un valore arrivato già
scritto. Da quando la proposta riempie quei campi, un valore invisibile è un valore che l'atleta
crede di non avere. La riga della serie adesso è su due righe — ripetizioni sopra, carico e recupero
sotto — e il recupero si prende anche la colonna della X.

`PlanFromHybrxTest` **rende** il frammento invece di leggerlo, che è l'unico modo di trovare le due
cose che qui rompono in silenzio: una concatenazione storta nei nomi dei campi dà un modulo che si
invia e non salva niente, e un `#{...}` malformato ferma Thymeleaf a metà pagina con stato 200.

---

## 2026-09-19 (66) — Sfogliare, separare, rinominare

Tre correzioni arrivate insieme, con tre schermate cerchiate. Una sola voce perché sono lo stesso
tema visto da tre lati: **dove l'atleta si trova, e come fa a saperlo.**

### Sfogliare le settimane riportava in cima

*«Quando visioni un piano per confermarlo, passando da una settimana all'altra ricarica la pagina
dall'inizio: no, deve mantenere la stessa posizione della schermata.»*

Era esattamente ciò che faceva, e per una ragione che era stata una scelta: ogni settimana è un link
con il suo `?settimana=N`, ed è così che ognuna ha un indirizzo da mandare a qualcuno e che si
sfoglia anche con gli script spenti. Ma un link è un caricamento di pagina, e un caricamento riparte
dalla cima. Chi controlla il piano prima di confermarlo passa dodici settimane di fila: a ogni passo
si ritrovava in testa alla pagina con la settimana tre schermate più giù.

I link **restano link**. Quello che cambia è che chiedono lo stesso indirizzo in HTMX e rimpiazzano
solo il blocco che cambia con la settimana — la striscia delle dodici, la settimana aperta, e i due
campi nascosti con cui il salvataggio e il feedback dicono su quale settimana agiscono. HTMX non
scorre da nessuna parte dopo uno scambio, quindi la schermata resta dov'è; `hx-push-url` tiene vero
l'indirizzo, così il tasto indietro fa ancora quello che deve; e senza script si sfoglia come prima.

**Lo scambio prende tutto**, e non solo la settimana: metà blocco scambiato non dà errore, dà una
striscia che indica la settimana quattro sopra la settimana cinque, o un "metti in calendario" che
scrive quella che si guardava prima. `SwipingWeeksKeepsThePlaceTest` tiene ferme le due cose che
possono sparire in silenzio — che i link siano ancora link, e che nel blocco ci sia tutto.

### I due moduli delle date erano identici e attaccati

*«Crea una separazione netta, e la parte di sotto mettila sotto una voce "aggiungi un obiettivo" con
icona di espansione.»*

Correggere una data segnata apre un modulo con il giorno, il tipo, la disciplina, il nome e la nota.
Segnarne una nuova apre un modulo con il giorno, il tipo, la disciplina, il nome e la nota. Uno sotto
l'altro, senza niente in mezzo, si leggono come **un modulo solo lungo il doppio**: guardando la
schermata non c'è modo di sapere a quale delle due date appartenga il secondo «come la chiami?».

Adesso il secondo è piegato dentro una scatola sua, con il titolo che dice cosa apre. La separazione
è un **filo** e non dell'aria: fra due blocchi uguali l'aria si legge come respiro, non come confine.
È la stessa scatola di «Importa una scheda» nella libreria, quindi il gesto si conosce già.

**Si apre da sola solo quando l'aggiunta è stata rifiutata.** L'errore sta appena sopra, e lasciarlo
accanto a un modulo chiuso vuol dire dire «manca qualcosa» senza mostrare dove. Non dopo un
salvataggio riuscito — lì la conferma è la riga nuova nell'elenco, e riaprire un modulo vuoto direbbe
che non è successo niente — e non correggendo una data, perché quel modulo è un altro ed è già aperto
più su.

### E due voci del cassetto che si contendevano la stessa parola

*«Obiettivi» → **Discipline**, «Preparazione gare» → **Gare e obiettivi**.*

Ha una ragione oltre al gusto, ed è la stessa della voce (62) sull'accento del cassetto: **un segno
non può rispondere a due domande.** «Obiettivi» sotto *Allenamenti* apre la pagina dove si scelgono
le discipline e le sedute a settimana; «Preparazione gare» sotto *Piano di allenamento AI* apre la
pagina dove si fissano le date verso cui allenarsi — che da oggi si chiamano obiettivi anche nel
riquadro delle date. Con la parola in due rami dell'albero, le due voci sembrano portare nello stesso
posto.

Il titolo della pagina è cambiato insieme alla voce che la apre, non dopo: un menu che dice una cosa
e un'intestazione che ne dice un'altra è la stessa incoerenza, spostata di un tocco.

**Quello che deliberatamente non è cambiato:** la pagina `/goals` si chiama ancora «Obiettivi» al suo
interno, perché lì dentro ci sono davvero tutti e due — le discipline e gli obiettivi con i numeri
attaccati, dal peso alla gara. Rinominarla «Discipline» nasconderebbe metà di quello che ci si fa.

---

## 2026-09-19 (67) — Il cassetto scende dove arriva il pollice, e i segni si inclinano con la barra

*«Inverti queste icone»*, con una freccia dall'hamburger in alto a destra all'omino della barra e
una nell'altro verso. E: *«dai inclinazione alle icone della barra come la barra»*.

### Lo scambio

Ha una ragione sola, e vale per tutti e due i versi. Il **cassetto** è la cosa che si apre più
spesso di questa applicazione — ci stanno dentro venti destinazioni — e viveva nell'angolo in alto a
destra: su un telefono tenuto in una mano è il punto più lontano dal pollice. Il **profilo** si apre
una volta ogni tanto, e occupava uno dei cinque posti della barra, che sono i cinque posti più
comodi dello schermo. Erano scambiati, ed è tutto qui.

**Non ha richiesto di toccare il cassetto.** Si apre da una `<label for="menu-toggle">` su una
casella di spunta che sta in cima al documento — il trucco che lo fa funzionare senza una riga di
JavaScript — e una label può vivere ovunque nella pagina. Il pannello ha `z-index` 41 contro i 30
della barra, quindi aperto la copre come copriva tutto il resto.

Le tre righe disegnate con tre `<span>` se ne sono andate con l'hamburger: nella barra le altre
quattro icone sono tracciati SVG a 24 pixel con lo stesso spessore, e tre rettangoli colorati
accanto a loro si leggerebbero come un segno di un'altra famiglia.

### L'inclinazione, e l'icona che non poteva mostrarla

La barra è inclinata di otto gradi, e il tasto del microfono pure; le cinque icone sopra, no. Il
microfono aveva perfino una **controinclinazione apposta** per restare dritto — c'era scritto «solo
il microfono si raddrizza, non il tasto che lo contiene» — e le quattro destinazioni non erano mai
state toccate. Una superficie inclinata con sopra cinque segni dritti: l'occhio legge due piani
invece di uno, che è la stessa cosa che fa sembrare una scena un collage.

Adesso i glifi hanno lo `skewX(-8deg)` della barra, e la controinclinazione del microfono è sparita:
il tasto era già inclinato, bastava che il segno smettesse di raddrizzarsi. **L'inclinazione sta sui
figli e mai sulla barra** — un transform sull'elemento fisso lo consegna al compositore, che i
browser mobili riposizionano un fotogramma in ritardo durante lo scorrimento, ed è quello che
`BottomBarAndSavedTest` sorveglia da prima di questo commit.

**E poi c'è l'hamburger, che è l'unico a cui lo skew non fa niente.** Uno `skewX` sposta la x in
proporzione alla y: piega i tratti verticali e lascia intatti quelli piatti. Un hamburger è fatto di
tre tratti piatti e basta, quindi si disegnava identico — l'unico segno dritto in mezzo a quattro
inclinati, e per giunta proprio l'icona appena spostata lì.

**E qui ci sono voluti due tentativi sbagliati**, tutti e due fatti disegnando la pendenza nel
tracciato invece di lasciarla al foglio.

Il primo: le tre righe *inclinate*, ognuna in salita verso destra di otto gradi come i fianchi della
barra. Ma non è quello che uno skew fa a una riga orizzontale — la lascia orizzontale e la
**sposta**: *«righe orizzontali parallele, l'inclinazione deve essere sull'asse X scartando la linea
sopra di qualche px rispetto a quella sotto»*.

Il secondo: righe piatte, sfalsate di **due pixel** l'una — scelti rendendo tre scarti affiancati e
prendendo quello che si vedeva meglio. Ed è esattamente l'errore: due pixel su cinque di altezza sono
ventidue gradi, quasi il triplo della barra. Segnalato con due righe tracciate sopra la schermata,
una sul fianco della barra e una sul taglio dell'icona, che non erano parallele — *«troppo inclinato,
allinea l'inclinazione dell'icona con quella del bordo della barra»*.

**La versione buona non ha nessun caso speciale.** Il tracciato torna tre tratti piatti e lo scarto
glielo dà lo stesso `skewX(-8deg)` di tutte le altre: su dieci pixel di pila fa 1,4 px in tutto, ed è
poco perché otto gradi *sono* poco. Il segno che se ne ricava è il taglio della pila, quella di sopra
un filo più a destra di quella sotto.

**La regola che resta**, ed è la ragione per cui questo giro vale una voce: *quando il segno giusto è
discreto, la cura non è esagerarlo.* Il rendering aveva trovato il difetto vero (quattro icone
inclinate e una dritta); poi, due volte di fila, ha fatto scegliere fra versioni inventate invece di
far verificare quella corretta. Guardare serve a trovare il difetto — per l'angolo serve misurarlo, e
la misura era già scritta nel foglio.

### Una trappola presa in casa, mentre si scriveva la prova

`css.indexOf(".bar-menu {")` trovava `.menu-toggle:focus-visible ~ .bottom-bar .bar-menu {`, che è
la regola del focus e non ha nessun margine: la prova leggeva quella e falliva su una regola giusta.
È la stessa trappola del nome dentro un nome più lungo che `CLAUDE.md` racconta per
`UnusedMessageKeyTest`, e qui è bastato ancorare il selettore a inizio riga.

---

## 2026-09-19 (68) — Prestazioni, costo del modello e sicurezza sono vincoli di progetto, non una pulizia finale

**Chiesto così:** *"Ricorda di implementare tutto sempre con un occhio alle performance, costi/tetti
AI, e sicurezza, l'app deve essere production ready, aggiungi anche queste cose al CLAUDE.md"*.

**Cosa c'era già.** Quasi tutto, e funzionante: `AiBudgetGuard` con i suoi quattro tetti
indipendenti, `RateLimiter`, `CacheConfig` con dimensione massima e scadenza su ogni cache,
`SecurityConfig` con deny-by-default e la CSP severa, `SecureCoachPrompt` per il perimetro del
modello, `AiMetrics` per i contatori. Il problema non era l'assenza dei meccanismi: era che una
sessione nuova li scopre solo se inciampa nel file giusto, e nel frattempo ha già progettato una
funzione che li aggira. Un tetto che una funzione nuova non attraversa non è un tetto — è già
successo, con il coach della palestra che chiamava il modello senza scrivere un messaggio e
spendeva budget che il conteggio non vedeva.

**Cosa cambia.** Una sezione in `CLAUDE.md`, *«This runs in production, and that is a constraint on
every change»*, fra le regole permanenti e le trappole. Tre domande da farsi quando la funzione si
progetta, non dopo:

- **regge con mille?** — una query per riga è il modo standard di fallire; contare, sommare e
  ordinare si fanno in SQL con un indice dietro; si mette in cache solo ciò che è economico
  perdere, sempre con dimensione *e* scadenza, sempre con l'atleta nella chiave; ciò che l'atleta
  non ha chiesto non sta sul thread della richiesta.
- **quanto costa quando c'è di mezzo il modello?** — ogni chiamante passa da `AiBudgetGuard` e
  scrive sul registro `AiCall`; il tetto che protegge il deploy è quello di piattaforma, non quello
  per atleta; rifiutare è sempre meglio di un conto senza fondo; i token sono la fattura, quindi i
  fatti si calcolano in Java e si consegnano già risolti.
- **cosa apre?** — deny by default, proprietà dentro la query, validazione sempre lato server, CSP
  e CSRF che si indeboliscono per sbaglio senza che niente diventi rosso, e tutto ciò che arriva al
  modello è dato, mai permesso.

Più la metà noiosa: una migrazione che va avanti su una tabella piena, una configurazione che viene
dall'ambiente, una nota in `DEPLOYMENT.md` per l'operatore, e un guasto che degrada invece di
restituire 500.

**Deliberatamente non fatto:** nessuna prova meccanica che sorvegli queste regole. Sono criteri di
progetto, non invarianti del codice — le parti che *si possono* verificare hanno già la loro prova
(`CacheKeyTenantTest` per la chiave di cache, `ThePromptAndItsGenerationTest` per il prompt e la sua
generazione), e una prova che grep-pa "hai pensato alle prestazioni?" sarebbe rumore. Se una di
queste regole verrà violata in modo ripetibile, quella violazione si guadagnerà la sua prova, come
tutte le altre in questo repository.

---

## 2026-09-19 (69) — La cartolina da condividere: la foto resta sul telefono, i numeri arrivano dal server

**Chiesto così:** una maschera verticale da storia con sopra i dati dell'allenamento, *"replica 1 a 1
la foto che ti mando lasciando solo i dati variabili"*, tre varianti che cambiano solo dove sta il
marchio, e poi *"implementa la condivisione in app, con icona"*.

### Dove sta il tasto

**In tutti e due i posti: nella carta «ultima sessione», accanto al nome della disciplina, e
nell'angolo delle righe dello storico.** È arrivato prima nello storico, poi spostato sulla carta
indicando il punto — *"deve stare qua l'icona condivisione, sullo storico toglila"* — e poi rimesso
anche là: *"rimetti l'icona anche nello storico allenamenti"*. Sono le due risposte a due domande
diverse, e le hanno tutte e due: la carta è dove si guarda l'allenamento appena fatto, cioè il
momento in cui viene voglia di pubblicarlo; lo storico è dove si torna a cercare quello di tre
settimane fa.

Sulla carta sta accanto al titolo e non nella colonna di destra, che tiene il badge della
provenienza e l'elimina: quelli dicono da dove è arrivato e come si toglie, questo parla
dell'allenamento. Nelle righe dello storico sta in fila con la X, dentro un contenitore che è
l'unica cosa posizionata in assoluto — due elementi in assoluto sullo stesso angolo finiscono uno
sopra l'altro, e lo si scoprirebbe solo su una riga di palestra, l'unica che ha tutti e due.

In nessuno dei due appare su un allenamento senza durata e senza distanza, che darebbe una
cartolina con la sola cornice, né su uno ancora aperto: non ha una durata, ha un numero che sta
salendo mentre lo si guarda.

**Un indirizzo solo, `/story/{id}`, benché i due posti conoscano due nomi diversi dello stesso
allenamento.** Finire un allenamento in app scrive una riga compagna in `activities`, perché
quell'ora di bilanciere conti nel volume settimanale come ogni altro allenamento: quindi una seduta
di palestra ha due id, e la carta conosce quello dell'attività mentre una riga dello storico
conosce quello della seduta. Invece di due endpoint, **è la query ad accettarli tutti e due** e a
risolvere lei la compagna. Due indirizzi avrebbero voluto dire che il chiamante decide a quale
tabella appartiene un id, che da un URL non si può decidere.

### Come è fatta: una tela nel browser, non un PNG dal server

**La foto non arriva mai al server.** È la regola che questa applicazione segue già per ogni
fotografia tranne quella del profilo — schede scansionate, piatti, foto del corpo si leggono e si
buttano — e una condivisione che spedisse le foto delle vacanze per scriverci sopra un numero
sarebbe stata la prima eccezione. `StoryController` risponde con le cifre e basta; l'immagine viene
scelta, scalata e composta dentro `story.js` su un `<canvas>`, e l'atleta se la salva dal proprio
dispositivo.

Il secondo motivo è il costo: comporre e codificare un'immagine 1080×1920 a ogni richiesta sarebbe
mezzo secondo di CPU e otto megabyte di heap per una cosa che si fa una volta ogni tanto, e metterla
in cache vorrebbe dire una cache di immagini — cioè esattamente ciò che `CacheConfig` dice di non
fare. Così il processo non disegna niente: veli, aloni, marchio e scritte sono tutti disegnati dal
browser.

**La foto si legge con `readAsDataURL` e non con `createObjectURL`**, e non è indifferente: la CSP è
`img-src 'self' data:`, quindi un `blob:` non verrebbe caricato — e una risorsa bloccata dalla CSP
non dà errore, semplicemente non compare. Passare dalla porta già aperta ha evitato di allargare la
CSP per una funzione sola.

### Le cifre sono scritte in Java

`StoryCardService` manda stringhe già formattate — `"10,0 km"`, `"48:23"`, `"4:50/km"` — e lo script
le dipinge senza dividere, arrotondare o convertire niente. È la stessa regola del prompt del coach,
e per lo stesso motivo: una durata trascorsa divisa per una distanza disse una volta a un atleta di
aver corso a 5:11 quando aveva corso a 4:49. Il passo sulla cartolina è quello **misurato**.

La virgola segue la lingua dell'atleta, come la stessa cifra nello storico.

### Due colonne o tre, mai un trattino

Una corsa mostra distanza, tempo e passo; una seduta di palestra tempo, serie e calorie. Le calorie
di palestra esistono perché finire un allenamento scrive una riga compagna in `activities` con la
stima dentro: la cartolina la rilegge invece di ricalcolarla, così le due non possono dissentire.
Quello che manca non diventa un "—": la riga è centrata e le colonne sono larghe quanto il loro
contenuto, quindi con due voci il disegno regge da solo. Un trattino grande settanta pixel su una
foto che sta per essere pubblicata è peggio di una colonna che non c'è.

**La palestra non mostra la frequenza**, e la regola sta nella query: la riga compagna può portarne
una quando l'atleta aveva l'orologio al polso, e un battito stampato accanto a un conteggio di serie
non dice niente. Non selezionarla è ciò che lo rende vero ovunque invece che nel chiamante che se ne
ricorda.

### Le misure

Tutte misurate sull'immagine di riferimento (941×1672) e riportate a 1080×1920 (×1,1477), non scelte
a occhio: etichette a 1345–1357, cifre a 1374–1422, pastiglia a 1494–1544, piede a 1587–1599. Gli
aloni stanno **negli angoli** e non sui fianchi — sul riferimento il bordo sinistro è magenta a y=0 e
a y=1620 e non ha nessuna tinta in mezzo — e sono ellissi molto più alte che larghe. I veli scuri
vengono dalla caduta della luminanza mediana della colonna centrale.

**La coda dei veli è più lunga del riferimento, e di proposito.** Con le misure sue — 344 px in alto
e 566 in basso — il velo finiva con una riga orizzontale visibile in mezzo alla foto, segnalata come
*"uno stacco troppo netto"*. Il buio utile non è cambiato (0,62 a y=0, 0,90 al piede, dove stanno le
scritte): si spegne soltanto in 560 e 820 px invece che in 344 e 566, che è l'unica cosa che rende
invisibile il bordo di un velo. Misurato sul reso: un livello di grigio su 255 fra due righe
contigue.

**E la maschera porta quel marchio, sempre, ed è una regola tenuta meccanicamente.** *"La maschera
DEVE TASSATIVAMENTE avere questo logo SEMPRE"*, con il file allegato — che è risultato identico
pixel per pixel a quello già in `static/img`. E allegandolo ha fatto trovare il difetto: il foglio
puntava ancora a `hybrx-logo.svg`, cioè nell'applicazione la cartolina disegnava l'SVG del sito e
non il marchio approvato. Il PNG era stato aggiunto e usato solo nel banco di prova.

`TheMaskAlwaysCarriesTheLogoTest` chiude le tre strade che portavano altrove e che nessuna prova
vedeva: il foglio deve puntare a `hybrx-story-logo.png` e non all'SVG; il file deve essere quello
approvato, verificato con l'impronta SHA-256 dei suoi pixel — non del file, così ricomprimere il PNG
non la muove e ridisegnarlo sì; e **senza marchio non si disegna niente**. Quest'ultima era una
scelta gentile e sbagliata: disegnare lo stesso senza logo è il modo in cui un "sempre" diventa un
"quasi sempre" senza che nessuno se ne accorga. Il marchio è una risorsa di questa origine, quindi
se non arriva c'è un guasto: il foglio lo dice e tiene spenti salva e condividi, perché quello che
uscirebbe sarebbe una foto con dei numeri sopra e nessun nome, pubblicata nella storia di qualcuno.

L'impronta è un vincolo, non una costante che si muove: è esattamente la cosa che non deve cambiare.
Sostituire il marchio resta possibile — si cambia il file e si riscrive l'impronta — ed è quello il
punto: a quel momento qualcuno se n'è accorto.

**Il marchio è un PNG suo, non l'SVG del sito.** *"Il logo è diverso"*, detto guardandoli accanto:
l'SVG ha un margine attorno al disegno e un alone proprio, e sulla cartolina veniva un marchio che
non è quello. Il PNG arriva già ritagliato al suo inchiostro, quindi il riquadro disegnato è il
disegno e non c'è nessuna frazione da misurare.

**Il claim sta centrato sotto il marchio, non allineato al suo stesso bordo.** Allineato come il
marchio la riga sotto risulta spostata, perché il marchio è largo il doppio di lei — *"il sottotesto
del logo deve essere esattamente così identico, ora non è centrato"*. Centrato sul marchio e non
sulla pagina: i due sono un blocco solo, e il blocco si sposta con la variante scelta. Il blocco ha
anche un margine suo, quaranta invece dei sessanta della riga dei numeri: un marchio appoggiato
all'angolo è una firma, e una firma a metà del margine sembra un elemento che non ha trovato posto.

**E dietro al blocco c'è un alone suo, non solo il velo.** Il velo alto è una sfumatura orizzontale:
sopra un cielo chiaro lasciava il marchio a galleggiare — *"non ha abbastanza sfumatura scura
dietro, diventa illeggibile"*. L'alone è un'ellisse morbida centrata sul blocco, così il buio sta
dove serve invece che su tutta la larghezza: una fascia scura larga quanto la pagina si vedrebbe,
questa no. Il claim è stato avvicinato al marchio e il blocco alzato verso il bordo, come chiesto:
due righe dello stesso blocco separate da quaranta pixel si leggono come due blocchi.

**Il comando prende l'accento del tema, in tutti e due i posti dove sta** — *"falla dello stesso
colore dell'accento scelto per il tema"*. È un comando che offre qualcosa, non uno che toglie, e
accanto a una X che resta nell'inchiostro della pagina il colore è l'unica cosa che lo dice. Nel
foglio il riempimento d'accento sta sul tasto che condivide davvero: il salvataggio è la via
d'uscita per chi non ha la condivisione di sistema, e due riempimenti accanto non direbbero quale
dei due è l'azione.

**Il vuoto dice cosa manca.** Prima della foto la tela era scura con le scritte sospese, e da fuori
non si capiva né che mancasse una foto né da dove metterla — il selettore stava in fondo, insieme a
«salva». Ora c'è un riquadro tratteggiato *dove andrà la foto*, con «carica una foto» e un più che
apre lo stesso identico campo del tasto sotto: un campo solo e due etichette, perché due campi file
vorrebbero dire due stati da tenere in passo. Sta **sopra** la tela e non disegnato dentro, perché
quello che sta sulla tela finisce nell'immagine che l'atleta salva. E una volta che la foto c'è, il
tasto si chiama *«cambia foto»*: «scegli una foto» dopo che ne hai scelta una non è sbagliato, è la
frase di prima rimasta lì. La seconda parola sta nel fascio dei messaggi come la prima, perché lo
script non conosce nessuna lingua.

**Poppins entra nel progetto per questa sola cosa.** L'interfaccia ha Manrope, Jost e Barlow; questo
è il carattere del disegno approvato, e una cartolina che finisce nella storia di qualcun altro è
l'unico posto dove quelle proporzioni contano al pixel. Quattro pesi, sottoinsieme del latino, 28 KB
in tutto, scaricati solo quando il foglio si apre.

**La spaziatura fra le lettere si fa a mano**, lettera per lettera: `ctx.letterSpacing` esiste ma non
su ogni Safari, e quando manca non dà errore — assegna e ignora. Il risultato sarebbe una scritta più
stretta del previsto dentro un'immagine già salvata.

### Deliberatamente non fatto

- **Niente tasto sulla pagina di dettaglio dell'attività.** Aggiungerlo è una riga di markup più il
  contenitore `#story-slot` su quella pagina, ma è una decisione di qualcun altro.
- **Niente maschere oltre alle tre**, che per ora cambiano solo dove sta il marchio. Il disegno è
  pronto per altre: le misure stanno tutte in cima a `story.js`, in un posto solo.
- **Nessuna prova che confronti l'immagine resa con il riferimento.** Il confronto è stato fatto
  guardando, come vuole la regola in `CLAUDE.md`, ma una prova che fotografa una tela e conta i pixel
  avrebbe bisogno di Chromium dentro la suite, e diventerebbe rossa al primo aggiornamento del
  carattere. Quello che è meccanico è che lo script e il foglio nominino gli stessi attributi
  (`SharingAWorkoutTest`), perché quello sì che si rompe in silenzio.

---

## 2026-09-20 (70) — «Me la scrive Hybrx» non faceva niente: un nome di vista con un parametro

**Segnalato così:** *"quando clicco crea una nuova scheda e poi clicco «me la scrive Hybrx» non
succede nulla, parte l'animazione ma poi rimango sulla stessa pagina, anche se esco non trovo
nessuna scheda"*.

**Cos'era.** `POST /plans/new/draft` rispondeva con il nome di vista
`"fragments/plan-create :: steps(${draft})"`: un frammento con un parametro **posizionale**. Dentro
una pagina quella forma funziona — ed è come `plan/new.html` includeva lo stesso blocco — ma come
nome di vista no: Thymeleaf pretende parametri con il nome e su uno posizionale solleva
`IllegalArgumentException: parameters in a view specification must be named (non-synthetic)`. Cioè
la risposta era un **500**.

E un 500 a una richiesta HTMX è il guasto più silenzioso che questa applicazione abbia: HTMX non
scambia niente su una risposta che non è 2xx, quindi l'attesa parte, finisce, e la pagina resta
identica. Nessun errore a schermo, nessun ramo di fallback, nessuna traccia dove l'atleta possa
vederla — solo un bottone che sembra scollegato.

**Cosa cambia.** Il frammento non ha più parametri (`th:fragment="steps"`) e legge `draft` dal
modello, che è come fanno tutti e tredici gli altri frammenti restituiti dai controller qui dentro.
Chi lo include dalla pagina ha smesso di passarglielo: il modello ce l'ha in tutte e due le strade.

**Perché nessuna prova lo vedeva.** `PlanFromHybrxTest` rende esattamente quel frammento ed era
verde per tutto il tempo, perché il parametro glielo passa a mano. **Rendere un frammento non prova
che un controller possa restituirlo**: il pezzo che si spezzava era il *nome della vista*, e l'unico
modo di scoprirlo è farlo risolvere. `TheProposalReachesThePageTest` adesso passa dal
`ThymeleafViewResolver` — ed è così che il difetto è stato trovato, non leggendo il codice: due
diagnosi sbagliate prima di questa sembravano entrambe ragionevoli sulla carta.

La stessa prova tiene anche una regola generale: **nessun controller restituisce un nome di vista
con dei parametri**, perché la forma sbagliata solleva ovunque la si scriva e il guasto che produce
non si vede.

**Deliberatamente non cambiato:** che la proposta **non crei nessuna scheda**. La seconda metà della
segnalazione — *"anche se esco non trovo nessuna scheda"* — descrive il comportamento voluto: finché
non si preme «Crea scheda» non esiste niente in libreria, ed è la promessa che la pagina faceva già.
Chi si ferma davanti alla proposta non si ritrova una scheda vuota da cancellare.

---

## 2026-09-20 (71) — Le tre misure di una serie stanno in fila, con l'etichetta sopra

**Chiesto così**, con una schermata della riga voluta: *"quando sto creando una scheda e sto
inserendo gli esercizi le input devono essere allineate in questo modo"* — RIPETIZIONI, KG,
RECUPERO (S), tre campi affiancati con l'etichetta sopra ciascuno.

**Perché prima non erano così.** L'etichetta stava **dentro** alla pastiglia, come suffisso a
destra del valore. Da lì veniva tutto il resto: con quaranta pixel mangiati dal suffisso, su una
colonna da 390 restavano ottantotto pixel a pastiglia e tre in fila non ci stavano — quindi le
ripetizioni si prendevano una riga tutta loro e carico e recupero stavano affiancati sotto, e il
recupero si prendeva anche la colonna della X perché «Recupero» dentro al campo lasciava diciotto
pixel di testo leggibile.

Spostare l'etichetta sopra **toglie il problema invece di aggirarlo**: il campo si tiene tutta la
sua larghezza per il valore. È anche la forma che avevano già il nome dell'esercizio e le note due
righe più su, quindi la carta ha smesso di avere due vocabolari.

**La X è scesa sotto la riga**, allineata a destra. Quarantaquattro pixel su una colonna da 390
sono il quindici per cento della riga: tenendoli lì i tre campi tornavano a settantadue, dove
«42.5» si vede come «42.» e l'etichetta del recupero esce dalla sua colonna. Misurato rendendo la
carta a 390, non stimato — e le prime due versioni di questa modifica sono state buttate proprio
guardandole. Un filetto separa una serie dall'altra, che serviva comunque: tre serie di fila sono
nove pastiglie e tre etichette ripetute, e senza non si vede dove finisce una.

Le etichette di questa riga sono un filo più strette delle altre della carta (11px, spaziatura .1):
«Recupero (s)» a 11,5 misura novantacinque pixel in una colonna da ottantanove, e andava a capo
lasciando quella colonna alta il doppio delle altre.

**Deliberatamente non fatto:** nessun contatore «N serie» accanto alla X. Nella schermata ce n'è
uno, ma è il riepilogo dell'esercizio che sta già nel titolo richiudibile, e ripeterlo sotto ogni
serie direbbe una cosa che non è vera di quella serie.

**Chiave rimossa:** `plan.createWizard.restSuffix`, che esisteva solo per il suffisso dentro alla
pastiglia.

---

## 2026-09-20 (72) — La scheda che Hybrx scrive arriva spiegata, e ogni esercizio dice come si fa

**Chiesto così:** *"quando Hybrx crea la scheda sarebbe bello avere anche una breve spiegazione
della scheda che ti ha creato, e ogni esercizio nel campo note deve avere una breve spiegazione di
come eseguire l'esercizio"*.

**Perché è più di un abbellimento.** Questa funzione esiste per chi una scheda non l'ha mai avuta —
è scritto nel motivo per cui è nata: *"somebody who has never had a schedule"*. Per quella persona
la prima volta che apre la scheda è anche la prima volta che fa quei movimenti, e un nome di
esercizio con niente accanto la manda a cercare come si fa da qualche altra parte, che è l'unico
punto di tutta l'applicazione in cui la si perde. Allo stesso modo una scheda arrivata senza un
perché è una scheda che si segue a memoria o non si segue.

**Le note non sono un campo nuovo.** Finiscono nella colonna `notes` che la scheda ha dalla V9, la
stessa che l'atleta riscrive dal costruttore: non sono un testo a parte del coach, sono *le note di
quella scheda*, scritte da qualcuno invece che lasciate vuote. `ScannedExercise` le porta, quindi le
porta anche la strada della scheda fotografata — dove restano null, perché sul foglio dell'istruttore
non c'è scritto come si fa una panca.

**La spiegazione è una colonna e non un testo di passaggio** (`training_plans.summary`, V85). Nel
solo modulo di creazione sarebbe vissuta dieci secondi: si legge mentre si corregge la proposta, poi
l'atleta apre quella scheda tre volte a settimana per mesi senza più sapere perché contiene proprio
quegli esercizi in quell'ordine. Un campo nascosto la porta dal modulo al salvataggio, e non è
modificabile di proposito: è quello che il coach ha detto, e un testo che l'atleta può riscrivere
smette di essere quello. Null su tutte le altre schede, e il blocco non si disegna invece di
disegnarsi vuoto.

**Costa di più, e si vede dove.** `MAX_REPLY_TOKENS` sale da 2500 a 4200: sei giorni da otto
esercizi sono una cinquantina di note più sei spiegazioni, e una risposta tagliata a metà di una
nota non si parsifica affatto. È un tetto per il caso peggiore, non un obiettivo — la creazione
guidata chiede **un** giorno solo, e quella risposta resta di qualche centinaio di token. I quattro
tetti di `AiBudgetGuard` non cambiano: la chiamata resta una, e una chiamata è una chiamata.

**Deliberatamente non fatto:**

- **Niente spiegazione sulle schede che esistono già.** Riempire a posteriori vorrebbe dire una
  chiamata al modello per ognuna, cioè esattamente il lavoro che cammina su una lista di atleti
  chiamando il modello per ciascuno. Le schede vecchie restano senza, e la pagina non mostra il
  blocco.
- **La spiegazione non si modifica.** Se un giorno dovrà essere riscrivibile, sarà un campo del
  costruttore come il nome — non un riquadro in più in un modulo dove si sta già correggendo tutto.
- **Una risposta senza spiegazione e senza note resta una risposta buona.** Il contratto le chiede, e
  un contratto non è una garanzia: buttare la scheda per un paragrafo mancante lascerebbe l'atleta
  senza scheda. Null, e `GymPlanWriterTest` tiene fermo anche questo.

---

## 2026-09-20 (73) — La pagina della scheda: una cosa detta una volta, e il resto ripiegato

**Chiesto così:** *"rivedi questa schermata, non mi piace, rivedi layout UX UI, tieni in
considerazione che: perché questa scheda deve essere espandibile e chiudibile"*. Poi, guardandola:
*"e che l'ordine degli esercizi può essere cambiato"*, e infine *"usa il simbolo presente di fianco
a esegui scheda per spostare gli elementi"*.

**Cos'era.** Sopra la piega, prima di arrivare agli esercizi, la pagina diceva il nome della scheda
**due volte** — un `<h1>` con «Spinta» e, quattro righe sotto, un campo etichettato «NOME DELLA
SCHEDA» che conteneva «Spinta» — e il numero di esercizi **due volte**: «4 ESERCIZI · 13 SERIE» in
cima, e duecento pixel più giù un'intestazione «Esercizi» con accanto «4 esercizi». In mezzo, cinque
righe di spiegazione sempre aperte. In fondo, un modulo a tre passi per aggiungere un esercizio,
anch'esso sempre aperto, che su una scheda da quattro esercizi occupava più schermo della scheda.

### Quattro cose, e una regola sola dietro

**Il titolo è il campo del nome.** Uno solo, e ci si scrive dentro. Il bordo compare al passaggio e
mentre ci si scrive: un campo che sembra un campo in cima a una pagina di lettura la fa sembrare un
modulo, e un campo che non lo sembra mai non si sa che si può toccare. L'`<h1>` resta, dice il nome
della scheda e non si disegna — una pagina senza intestazione è una pagina senza titolo per chi la
ascolta, e un campo di testo non fa da intestazione: il suo contenuto è un valore, non un titolo.
`PageHeadingTest` è la prova che ha trovato quella mancanza.

**Il perché si apre e si chiude**, e nasce chiuso. Sono cinque righe che si leggono una volta, il
giorno che la scheda arriva, e poi stanno fra il nome e «Esegui scheda» ogni volta che si apre
questa pagina per andare ad allenarsi. Nel modulo di creazione resta aperto: lì è il momento in cui
si legge, ed è la stessa ragione al contrario.

**«Aggiungi esercizio» nasce chiuso su una scheda che ha già degli esercizi**, e aperto su una
vuota: lì aggiungere il primo è l'unica cosa da fare, e un modulo chiuso sarebbe un passaggio in più
verso l'unica strada che c'è.

**Il conteggio sta in un posto solo**, accanto agli esercizi — che è quello che resta vero mentre si
lavora, perché `app.js` lo riscrive appena una riga viene aggiunta o tolta, anche prima di salvare.
Le serie le dice ogni riga per conto suo.

### L'ordine si cambia dalla riga chiusa, con la maniglia della libreria

La maniglia c'era già, ma stava **dentro** all'esercizio aperto: il posto sbagliato per definizione,
perché l'ordine è una proprietà della lista e la lista si vede solo da chiusa — aperto un esercizio
riempie lo schermo e degli altri non si vede più niente. Da fuori non c'era nessun segno che
l'ordine si potesse cambiare.

Ed è la stessa maniglia della libreria, `.plan-grip`, non un disegno suo: stesso segno e stesso
gesto nei due posti dove si riordina qualcosa. Arriva con la sua regola `order: 9`, che la manda in
fondo a destra — dove era già stato chiesto che stessero i comandi per spostare — e con i punti
disegnati da un `::before`, così sotto il dito non c'è nessun testo a cui una pressione lunga possa
attaccarsi. Compare solo da due esercizi in su, come nella libreria.

Sta dentro al `<summary>`, quindi un clic aprirebbe anche la piega: `app.js` lo ferma sulla
maniglia. Prendere per trascinare e aprire sono due gesti diversi che partono dallo stesso punto.

**Deliberatamente non toccato: «Esegui scheda» ed «Elimina».** Sono a tutta larghezza uno sopra
l'altro, e sembrerebbe il posto da sistemare per primo — ma quella riga è stata messa così su
richiesta esplicita (*"run it, edit it, delete it sono le tre cose che puoi fare a una scheda e
vanno insieme"*), con la gerarchia affidata al colore e non alla misura. Rimetterla in discussione
qui sarebbe disfare una decisione presa guardando, per una che non è stata chiesta.

**Ripulito:** `.plan-exercise-drag` e `.plan-drag-dots` non esistono più — la maniglia è quella
della libreria, e due disegni per lo stesso gesto sono un secondo vocabolario. Le due regole a
classe secca di `.plan-exercise-remove`, rimaste separate quando la maniglia ha lasciato il
selettore condiviso, sono state fuse: due regole con lo stesso nome sono ciò che
`StylesheetClashTest` vieta, perché la seconda vince in silenzio.

---

## 2026-09-20 (74) — Un esercizio si scrive in un modo solo, e la nota sta sotto il nome

Due moduli facevano la stessa cosa in due modi. Nella creazione guidata un esercizio si scrive tutto
in una volta — nome, note, e le serie con ripetizioni, carico e recupero dentro. Nella scheda già
creata c'era invece una **procedura a tre passi**: il nome, poi «quante serie?», poi le note; e le
serie che ne uscivano erano righe vuote da riempire una per una dentro alla scheda. Quello più lungo
era anche quello che si usa più spesso. *"Il widget aggiungi esercizio in una scheda già creata deve
essere come aggiungi esercizio nel flusso di crea scheda"*.

Adesso è lo stesso modulo, e le classi sono le sue: `.plan-create-field`, `.plan-create-set-row`,
`.plan-create-add-set`. Non copie con un altro nome — il disegno di una serie vive in un posto solo,
e il giorno che cambia cambia in tutti e due i moduli. La riga viva e lo stampo che lo script clona
escono a loro volta dallo **stesso frammento** (`addSetFields`): due copie sarebbero due righe che il
giorno in cui si aggiunge un quarto campo smettono di somigliarsi, ed è proprio lo stampo quello che
nessuno guarda.

**I nomi dei campi sono piatti** — `setReps`, `setWeightKg`, `setRestSeconds` — e non
`exercises[0].sets[0].reps`. La stessa richiesta porta già tutto il costruttore come `PlanSaveForm`
(`hx-include`), quindi dei campi annidati finirebbero nella stessa lista della scheda aperta e la
sovrascriverebbero. Tre nomi piatti non possono collidere, e non c'è niente da rinumerare quando una
riga viene aggiunta o tolta: lo script clona e basta. Il numero di serie è **tagliato e non
rifiutato** — arriva da un modulo che qualcuno può gonfiare, e la risposta onesta a novecento serie
sono le dodici che una scheda ammette, non una pagina di errore.

**La parola «Espandi» è stata tolta dalla riga dell'esercizio**, resta la sola freccia: *"togli
espandi e lascia solo l'icona"*. Su una riga che porta già il nome, il numero di serie e la maniglia
per spostare, «ESPANDI» era l'unica delle quattro cose che non diceva niente dell'esercizio, e si
mangiava ottanta pixel al nome — che infatti arrivava troncato. L'etichetta non è sparita: è passata
su `aria-label`, perché un segno senza testo non si legge da solo. E la maniglia è passata **a
sinistra**, prima del nome (*"metti a sinistra l'icona per spostare le schede"*), con un `order`
negativo che vince sul `order: 9` della libreria; nel markup resta in fondo, così per un lettore di
schermo è l'ultima cosa della riga e non la prima.

**La nota sta sotto il nome**, non di fianco: *"anzi metti solo note sotto a nome esercizio"*. Mezza
carta a testa voleva dire una riga di nota larga centottanta pixel, e da quando la scheda la scrive
Hybrx la nota è la spiegazione di come si esegue l'esercizio — *"Scapole addotte, gomiti a 45 gradi,
il bilanciere tocca lo sterno"* arrivava come *"Scapole addo…"*. Ed è un'area di testo, come nel
modulo con cui quell'esercizio è stato scritto.

**Le prove che tenevano ferma la procedura a passi sono state riscritte, non cancellate.** Una regola
che sparisce insieme al test che la guardava è una regola che nessuno ha deciso di togliere:
`PlanAddMultiStepTest` è diventata `PlanAddExerciseTest` e tiene ferma la cosa che conta adesso — che
i due moduli restino uno solo — e `QuickSetsOnNewExerciseTest`, che contava le righe vuote aperte da
un numero, è diventata `SetsArriveWithTheExerciseTest`: esegue il metodo e guarda che i valori
digitati arrivino davvero nelle serie, compreso il caso di un numero illeggibile, che vale come campo
vuoto e non come errore.

**Ripulito:** il vocabolario del modulo a passi — `.plan-add-multistep`, `.plan-add-step`,
`.plan-add-field`, `.plan-add-sets-input` e i due bottoni Avanti/Indietro — e le due chiavi
`plan.add.exerciseHint` e `plan.add.setsHint`. La barra a tre pallini resta: se la aggancia ancora
il percorso «crea una nuova scheda», e si chiama `plan-add-progress` solo per come è nata.

---

## 2026-09-20 (75) — Una serie si disegna in un modo solo, e il modo è quello della scheda salvata

Tre schermate mostrano una serie: la scheda già salvata aperta per modificarla, il modulo «aggiungi
esercizio» in fondo a quella pagina, e la creazione guidata. La disegnavano in tre modi. Nella
scheda una serie ha una **testa** — il numero, la parola, e la crocetta a destra — poi i tre campi;
nella creazione i tre campi e basta, con la crocetta sotto a destra e un bottone pieno largo quanto
la carta al posto del cerchio col «+». Segnalato due volte, una per verso — prima *"quando sono in
modifica scheda e espandi un esercizio la visualizzazione deve essere la stessa di quando sto
creando gli esercizi"*, poi *"è il contrario: quando aggiungo una scheda la visualizzazione degli
esercizi deve essere come quando sto visualizzando degli esercizi di una scheda già inserita"*.

Vince la scheda salvata, ed è la direzione giusta per una ragione che non è di gusto: quella è la
schermata che si guarda tutte le volte, mentre la creazione si attraversa una volta per scheda. Le
classi sono le sue — `.plan-set-head`, `.plan-set-title`, `.plan-set-index`, `.plan-set-word`,
`.plan-set-more`, `.plan-set-plus` — e non copie con un altro nome: dove il disegno è lo stesso, la
regola è una sola, e la colonna dei campi resta quella di `.plan-set-edit`.

**La crocetta sta nella testa, non nella fila dei campi.** Nella griglia dei campi si porta via una
colonna, e su una colonna da 390 i tre campi scendono a settantadue pixel — «42.5» si legge «42.».
Era già stato misurato una volta, e il rimedio di allora (la crocetta sotto, a destra) è proprio il
pezzo che rendeva le due schermate diverse.

**La riga della creazione guidata esisteva in tre copie**: quella viva e due stampi dentro a dei
`<template>`. Tre copie dello stesso disegno, e due delle tre nessuno le guarda mai — uno stampo non
si disegna. È la forma esatta in cui due righe smettono di somigliarsi senza che niente vada rosso,
ed è metà della ragione per cui le schermate erano diverse. Adesso escono tutte dal frammento
`setRow(prefix, set, number, total)`: `prefix` a null vuol dire «sei uno stampo» — niente `name`,
niente valore, e i nomi glieli mette `app.js` rinumerando. I parametri sono **nominali e il
frammento è incluso da dentro a una pagina**, mai restituito da un controller: un nome di vista con
dei parametri è un 500, ed è già successo (voce 70).

**Il numero scritto nella testa si rinumera**, in tutti e due i moduli: senza, tolta la seconda di
tre serie restano «1 serie», «2 serie», «2 serie». Nel modulo «aggiungi esercizio» è l'**unica** cosa
da rinumerare, perché i nomi dei campi lì sono piatti (voce 74).

`OneWayToDrawASetTest` non guarda com'è fatta una riga: guarda che le tre schermate usino le stesse
classi e che gli stampi escano dallo stesso frammento. Una prova su com'è fatta sarebbe verde anche
con tre disegni identici scritti tre volte — che è esattamente lo stato da cui si torna ogni volta.

**Ripulito:** `.plan-create-add-set`, `.plan-create-section-label` (l'etichetta «SERIE» sopra le
righe: la scheda salvata non ce l'ha, e con la testa su ogni riga non dice più niente) e la chiave
`plan.createWizard.addSet`, che era «+ Aggiungi serie» — il «+» è il cerchio, e in un `aria-label`
era rumore: adesso i due moduli dicono `plan.set.add` come la scheda.

**Nota su una prova, non sul prodotto.** `PlanFromHybrxTest` affettava l'`<input>` del carico *a
partire da* `name=`: `th:attr` scrive i suoi attributi in coda, quindi il `value` può benissimo
stare prima del `name`, e la fetta non lo vedeva più. È la trappola delle verifiche di assenza vista
dall'altro lato — la fetta va presa sulla cosa di cui si parla, che lì è l'`<input>` intero.

---

## 2026-09-20 (76) — Un numero di una serie si disegna come nella seduta, ovunque lo si scriva

I tre valori di una serie erano tre pastiglie con l'etichetta sopra nella scheda e nella creazione,
e tre **scatole con il numero grande e la didascalia sotto** nella seduta — cioè nella schermata in
cui quegli stessi tre numeri si leggono davvero, con il telefono appoggiato da qualche parte e le
mani occupate. *"In visualizza e crea esercizi le input devono avere questa forma"*, con la
schermata della seduta allegata.

Vince la seduta, e le classi sono le sue — `.set-field`, `.set-field-name` — non copie con un altro
nome. La testa della riga resta com'era: il numero della serie a sinistra, la crocetta a destra,
nome e nota sopra.

**Niente segnaposto per il nome del campo.** È la ragione per cui la seduta è fatta così, ed è
scritta lì: un segnaposto sparisce appena il campo ha un valore, e qui il valore c'è quasi sempre —
arriva dalla scheda, o dalla proposta di Hybrx. Restavano tre numeri nudi e bisognava indovinare
quale fosse quale. La didascalia sta sotto e resta a campo pieno, e toccarla mette a fuoco il campo
perché è dentro alla `<label>`.

**I tre valori di una serie salvata sono adesso un frammento solo** (`savedSetFields(row, set)`): la
riga viva e lo stampo che il «+» clona erano due copie, e lo stampo vive dentro a un `<template>`,
che non si disegna — è la copia che nessuno guarda. Stessa medicina della voce precedente, stesso
motivo.

**Il difetto trovato rendendo, non leggendo.** `.plan-set-field` stava in un elenco di selettori
insieme a `.plan-edit-field`; togliendo il primo se n'è andato anche il blocco, e `.plan-edit-field,`
è rimasto appeso alla regola successiva, che se l'è presa. Le graffe restano pari, nessuna prova
diventa rossa, e la pagina **si disegna**: solo che il campo del nome perde il riempimento e il testo
esce dalla pastiglia. Si è visto guardando lo screenshot, non il diff — che è la regola scritta in
`CLAUDE.md` per le icone e vale identica qui. Adesso è una trappola in quel file, e
`PlanExerciseFoldStyleTest` controlla che le tre regole coinvolte abbiano ancora un blocco tutto
loro.

**Ripulito:** `.plan-set-field`, `.plan-create-set-field` e le sue due regole di contorno — la
pastiglia arrotondata e l'etichetta stretta — che erano il disegno vecchio.

---

## 2026-09-20 (77) — «Aggiungi esercizio» è una riga in fondo alla lista, non una carta

Era una carta tutta sua, sotto a quella degli esercizi, grande quanto lei, con dentro un titolo che
diceva «Aggiungi esercizio» e sotto il modulo ripiegato. Due carte per una cosa sola, e la seconda
pesava sullo schermo quanto la prima pur essendo un comando. *"Aggiungi esercizio lì in basso non mi
piace molto"*.

Scelta guardando: tre proposte renderizzate sulla pagina vera — il `+` nell'intestazione «Esercizi»,
la riga in fondo alla lista, il comando insieme a «Esegui scheda» ed «Elimina» — e la scelta è
caduta sulla seconda. È anche quella che non inventa niente: **è la riga di «Aggiungi serie» un
livello più su**, stesso cerchio, stesso tratteggio, stesse classi (`.plan-set-more`,
`.plan-set-plus`). Aggiungere una serie a un esercizio e aggiungere un esercizio a una scheda
diventano lo stesso gesto a due livelli, invece di due disegni diversi per la stessa idea. E sta in
fondo alla lista perché è lì che l'esercizio nuovo comparirà.

Resta un `<details>`: si apre e si chiude senza JavaScript, e su una scheda **vuota** nasce aperta —
lì aggiungere il primo esercizio è l'unica cosa da fare, e un modulo chiuso sarebbe un passaggio in
più verso l'unica strada che c'è. Il `+` ruota di 45° ad aperta e diventa una `×`: è lo stesso
comando, e da aperta serve a richiudere.

**Deliberatamente non fatta la proposta 3** — il comando insieme a «Esegui scheda» ed «Elimina».
Quella riga è già stata decisa guardando (*"run it, edit it, delete it sono le tre cose che puoi fare
a una scheda e vanno insieme"*), con la gerarchia affidata al colore: infilarci dentro un quarto
comando di un altro tipo indebolisce proprio il motivo per cui è fatta così.

**E la freccia che apre un esercizio non sta più appiccicata al bordo.** Appoggiata ai quattordici
pixel di padding della riga sembrava tagliata via dal lato della carta: *"è troppo attaccata al bordo
di destra"*. Sei pixel più dentro.

**Ripulito:** `.plan-add-card` e `.plan-add-open-chevron`, che era la punta condivisa con «Perché
questa scheda» — qui il segno che dice «si apre» è il cerchio col `+`, e due segni per lo stesso
comando sono uno di troppo.

---

## 2026-09-20 (78) — La libreria: il nome, «Esegui», la presa. E basta

Tre correzioni su una card sola, tutte chieste guardandola.

**Via i nomi degli esercizi.** Sotto al conteggio la card mostrava i primi tre, con i puntini se ce
n'erano altri. Su una card larga quanto un telefono uscivano tutti troncati — *«Distensio… · Pie… ·
… …»* — cioè tre mezze parole che non bastano a riconoscere la scheda e intanto tolgono aria al
nome, che invece la riconosce da solo; e sopra c'era già il conteggio a dire quanto è grossa.
*"Togli le anteprime degli esercizi"*. Resta la riga di una scheda **vuota**: quella non è
un'anteprima, è il motivo per cui lì «Esegui scheda» è spento.

**La presa c'è sempre, anche con una scheda sola.** Prima spariva sotto le due schede, con una
ragione scritta: un comando che non può fare niente è un comando da spiegare. Il costo però era
peggiore del difetto che evitava — la colonna della presa resta comunque nella griglia, quindi con
una scheda sola «Esegui scheda» si trovava a cinquanta pixel dal bordo con accanto un vuoto, e la
riga si rimpaginava da sola appena nasceva la seconda. *"Deve essere sempre presente anche quando
c'è solo una scheda"*. Una presa che non ha niente da riordinare non fa danni; una riga che cambia
forma da sola si nota.

**Le due frecce invece restano condizionate**, e non è una svista: sono la strada di chi non ha
JavaScript, e con una scheda sola non c'è né un sopra né un sotto dove mandarla — una freccia che
punta fuori dalla lista è un bottone che fa un giro sul server per non muovere niente.

**La presa passa a sinistra, e «Esegui scheda» finisce in fondo a destra.** *"L'icona per spostare
le schede deve stare a sinistra come succede per l'elenco degli esercizi"* — è la stessa mano di una
riga di esercizio dentro a una scheda, un livello più giù, dove la maniglia sta prima del nome. Il
bottone ci guadagna il posto che era stato chiesto (*"metti esegui scheda più a destra"*) perché
adesso oltre a lui non c'è più niente: prima veniva la colonna della presa, che con una scheda sola
era per giunta vuota.

Due dettagli che si vedono solo rendendo, e infatti si sono visti così.

`grid-row: 1` sulla presa, e non l'automatico: il nome sta nella colonna 2, quindi un elemento che
chiede la colonna 1 **dopo** di lui il browser lo mette sulla riga sotto. La presa finiva in basso a
sinistra, staccata, e sembrava un'altra cosa.

E senza JavaScript la presa non c'è: lì compaiono le due frecce, che sono due bottoni da
quarantaquattro pixel in una colonna disegnata per una maniglia da ventiquattro — finivano sopra al
nome della scheda. Un `:has(.plan-move:not([hidden]))` allarga la colonna e nasconde la maniglia, che
del resto senza script non trascina niente; appena `app.js` nasconde le frecce il selettore smette di
valere e la presa torna. Il dettaglio che è costato un giro: la prova era fatta con un
`display: none` sulle frecce, mentre `app.js` usa l'**attributo** `hidden` — due modi di sparire che
il selettore distingue, e la simulazione sbagliata mostrava una card senza maniglia.

**Nota su una prova.** `PlanLibraryOrderTest` cercava `class="plan-card-preview"` **intero**, e si è
rotta appena l'unico superstite ha avuto due classi — è la trappola scritta in `CLAUDE.md`: un
attributo confrontato tutto si rompe il giorno che l'elemento ne guadagna una seconda. Adesso cerca
il nome della classe dentro l'attributo, e in più controlla che i nomi degli esercizi non tornino.

---

## 2026-09-20 (79) — Trascinare una riga è un gesto solo, e la riga non esce dalla sua lista

Tre liste si riordinano trascinando — le schede nella libreria, gli esercizi dentro a una scheda, le
sedute della settimana proposta — e facevano tre cose diverse. La scheda seguiva il dito
**dovunque**: fin fuori dalla sua carta e sopra al resto della pagina, e si vede in uno screenshot
con «Spinta» disegnata sul vuoto sotto la lista. L'esercizio invece non si muoveva affatto: si
limitava a schiarirsi mentre la lista gli si riordinava intorno a ogni pixel. Segnalato guardandole
una dopo l'altra: *"quando cambio posizione delle schede riesco a trascinare ovunque, invece gli
esercizi la card non sembra fluttuare"*.

Adesso il gesto è uno: la riga si solleva, segue il dito, illumina il vicino su cui sta per essere
lasciata, e lo scambio avviene **una volta sola, quando il dito si stacca**. Il sollevamento è
scritto in un posto solo (`window.hybrxLift`) e lo chiamano tutte e tre: il limite si calcola sui
bordi della lista, quindi una riga non può uscirne. E si misura sul rettangolo che la riga aveva
**quando è stata presa** — durante il trascinamento è già spostata dalla trasformazione, e
rimisurarla vorrebbe dire inseguire se stessa.

**Il riordino a ogni movimento è stato tolto di proposito.** Era la ragione per cui l'esercizio non
poteva fluttuare: se la lista si riordina sotto, la riga trascinata cambia posto nel documento e la
trasformazione riparte da un'altra origine, cioè salta. Un solo scambio al rilascio è anche meno
lavoro per il browser durante il gesto, che è il momento in cui si nota.

**«Aggiungi esercizio» non è mai un bersaglio.** Da quando è una riga in fondo alla stessa carta
(voce 77) un esercizio poteva finirgli sotto: il vecchio codice, quando il dito era oltre l'ultimo
esercizio, faceva `appendChild` sul contenitore — che adesso finisce *dopo* la piega. *"Il
contenitore di aggiungi esercizio non deve poter essere scambiato"*. Il bersaglio si cerca risalendo
a `.plan-builder-exercise`, che lui non è, e «dopo l'ultimo esercizio» vuol dire comunque prima di
lui.

**Due cose che si vedono solo muovendo il dito, e infatti le ho viste così.** Il gesto è stato
pilotato per davvero con Playwright sul Chromium di questa macchina — presa la maniglia, trascinata
oltre il fondo della lista, schermata a metà gesto — perché è la stessa regola delle icone: se il
risultato è qualcosa che si guarda, si verifica guardandolo. Ne sono usciti: la riga in aria doveva
essere `pointer-events: none`, altrimenti `elementFromPoint` restituisce lei e il vicino non si
illumina mai; e doveva diventare **opaca**, perché a `opacity: .85` la riga che stava scavalcando si
leggeva attraverso — due nomi sovrapposti nello stesso rettangolo, che è esattamente ciò che una
card sollevata non deve sembrare. Che sia in aria lo dicono l'ombra e il bordo in accento.

`LiftedRowStaysInItsListTest` non guarda *come* si solleva una riga: guarda che il calcolo sia uno
solo e che lo chiamino tutte e tre — un pavimento, non un numero, così una quarta lista che si
riordinasse trascinando deve chiamarlo anche lei. Una prova su *come* si solleva sarebbe verde anche
con tre copie che il giorno dopo divergono di nuovo, che è lo stato da cui si torna.

---

## 2026-09-20 (80) — «Aggiungi esercizio» è il bottone pieno della libreria

Era una riga tratteggiata con il cerchio in accento: la stessa di «aggiungi serie», un livello più
giù, ed era la ragione per cui era stata scelta così (voce 77). *"Aggiungi esercizio metti bottone
colorato come il tema"*. Adesso è `.plan-new`, il bottone pieno con cui la libreria crea una scheda:
stesso comando un livello più giù — lì aggiunge una scheda all'elenco, qui un esercizio alla scheda —
quindi stesso disegno, stesse classi, e l'accento è quello che l'atleta ha scelto.

Il `+` è un **buco** nell'accento e non un cerchio pieno (`.plan-new-plus`, non `.plan-set-plus`):
sopra un pieno, un secondo pieno dello stesso colore non si vedrebbe. Il cerchio pieno resta al `+`
delle serie, che sta su una riga tratteggiata.

**Da aperto il bottone dice «Riduci».** Senza, la stessa parola compariva due volte nella stessa
schermata, su due pastiglie in accento identiche: la piega in cima e il salva in fondo. Quella in
alto, premuta pensando di mandare l'esercizio, richiude il modulo e butta via quello che è stato
scritto — un difetto che si vede solo aprendo, e infatti si è visto aprendo. L'`id` resta
sull'etichetta chiusa, perché è lei a dare il nome al modulo (`aria-labelledby`): il nome del modulo
è «aggiungi esercizio» anche mentre il bottone dice di richiuderlo.

**Nota su una prova.** `PlanExerciseFoldStyleTest` diceva che `card-fold-open` e `card-fold-close`
non compaiono più — la regola è che la riga di un esercizio ha la sola freccia, senza la parola — e
cercava in **tutto** il file. Le due parole ora esistono di nuovo lì dentro, ma su un altro comando.
Ristretta al `<summary>` dell'esercizio: è la trappola delle verifiche di assenza, che è già scritta
in `CLAUDE.md` e morde ogni volta allo stesso modo.

---

## 2026-09-20 (81) — L'esercizio aperto: un titolo, una nota, e niente aria sprecata

Tre cose segnalate guardando la stessa schermata, e una sola causa: il corpo di un esercizio aperto
era impaginato come un modulo da compilare, mentre quasi sempre lo si apre per **leggere** cos'è.

**La crocetta stava su una riga tutta sua**, allineata a destra, e alla sua sinistra restava mezza
carta di niente — *"a sinistra della x c'è dello spazio vuoto che non mi piace"*. Adesso divide la
riga con il nome.

**Il nome si ripeteva due volte**: una nella riga chiusa, una come pastiglia con sopra l'etichetta
ESERCIZIO, cioè un campo da riempire che ripeteva parola per parola quello che si legge due
centimetri più su. Adesso è il **titolo del pannello**, con lo stesso effetto del nome della scheda
in cima alla pagina: un campo che non sembra un campo, dove bordo e fondo compaiono passandoci sopra
e mentre ci si scrive — cioè esattamente quando la domanda è *"posso cambiarlo?"*. Il nome compare
ancora due volte, ma la seconda non chiede più di essere riempita: dice che cosa hai aperto.
Scelta guardando tre proposte renderizzate; le altre due toglievano il doppione svuotando
l'intestazione della riga aperta, e quella è l'unica cosa che ancora dice *quale* esercizio stai
leggendo mentre ne scorri uno lungo.

**La nota era troppo una casella** — *"mi piace di più l'effetto testo del titolo della scheda"*. Ora
è un paragrafo con lo stesso patto: il bordo compare quando serve. Sopra le resta l'etichetta
piccola, chiesta esplicitamente (*"metti note in piccolo sopra le note"*), e serve: senza, un
paragrafo grigio sotto a un titolo sembra una descrizione e non una cosa che si scrive.

**Le serie non sono state toccate**, perché era la condizione della richiesta.

**Il modulo «aggiungi esercizio» resta con le sue etichette e le sue pastiglie**, e non è una
dimenticanza: lì i campi sono vuoti e vanno riempiti, quindi devono sembrare campi. Il patto «si
vede che è un campo solo quando lo tocchi» vale dove c'è già qualcosa da leggere.

**Trovato dalla suite, non da me.** La nota era finita a 14px: sotto i 16 iOS Safari ingrandisce la
pagina appena il campo viene toccato, e nessun meta viewport lo ferma. `FixedZoomTest` l'ha fermata
qui — è la stessa regola scritta in `CLAUDE.md`, e stavolta è servita.

**Nota su una prova.** L'aiutante che estrae il corpo di una regola CSS cercava `.plan-field-label {`
ovunque, e con l'arrivo di `.plan-edit-field-notes > .plan-field-label {` finiva a leggere il corpo
del vicino — una dichiarazione sola, quindi prova rossa su una regola intatta. Adesso cerca a inizio
riga. È la stessa famiglia di difetti delle verifiche di assenza: **il testo che si cerca va
ristretto alla cosa di cui si parla**.

---

## 2026-09-20 (82) — Il «+» dentro a un cerchio è disegnato, e il bottone pieno pesa come gli altri

**«Aggiungi esercizio» era scritto più grande degli altri bottoni** — *"ha un font troppo grande
rispetto agli altri due bottoni"* — e la causa era un residuo: `.plan-add-title` portava ancora i
20px di quando era l'`<h2>` di una carta a sé, e se li è trascinati dentro al bottone. Adesso il
testo del bottone è il testo del bottone. E già che c'era, `.plan-new` è passato da 15.5/600 a
15/650, cioè alla misura di `.btn`: stanno uno accanto all'altro ovunque compaiano — in libreria
sopra «Importa una scheda», nella scheda sotto «Esegui» ed «Elimina» — e mezzo pixel di differenza si
legge come «un'altra famiglia» senza che si capisca perché.

**I cinque «+» dentro a un cerchio erano il carattere del font**, centrati da una flex. Una flex
centra la **riga di testo**, non l'inchiostro: il segno di questo font sta circa un terzo di pixel
fuori dal centro in orizzontale e un terzo in verticale, e un cerchio da ventiquattro pixel è piccolo
abbastanza perché si veda. Su quelli che **ruotano** — «aggiungi esercizio» e «aggiungi un'attività»
diventano una X quando la piega si apre — lo scarto ruota con loro e si legge come una X storta:
*"tutti i + del app che se cliccati diventano x con l'animazione non sono centrati rispetto il
cerchio"*.

Adesso il segno è due barre in posizione assoluta con `margin: auto`: **centrato per costruzione**, a
qualunque misura, in qualunque font, e ruotando resta centrato perché ruota intorno al centro del
cerchio. Il `+` nel markup resta (è `aria-hidden`) e sparisce con `font-size: 0`, così senza il
foglio di stile c'è comunque un segno.

**Corretti tutti e cinque, non i due che ruotano.** È lo stesso mark: lasciarne tre scritti vorrebbe
dire due famiglie di «+» che differiscono di un terzo di pixel — esattamente la cosa che torna
indietro come segnalazione. Sono `.plan-new-plus`, `.plan-set-plus`, `.manual-entry-plus`,
`.agenda-add` e `.story-plus`.

**Misurato, non aggiustato a occhio.** Lo scarto è stato letto contando i pixel dell'inchiostro su
uno screenshot a 8×, non stimato guardando: «non è centrato» a occhio è l'invito a spingerlo di un
pixel, che centra il caso di oggi e rompe la misura di domani. `ThePlusIsDrawnNotWrittenTest` tiene
ferme le due cose che contano: che nessuno dei cinque torni a scrivere il segno, e che le due barre
siano una il contrario dell'altra — se le misure non si scambiano la croce ha un braccio più lungo
dell'altro, che è il difetto di partenza visto da un'altra parte.

---

## 2026-09-20 (83) — Il nome va a capo dove lo si scrive, e il modulo si porta sotto gli occhi

**Il titolo dell'esercizio aperto è un `<textarea>`**, e l'unica differenza che conta è che va a
capo. Un campo su una riga sola non si spezza mai, per definizione: «Distensioni sopra la testa con
manubri» arrivava tagliato a metà parola e il resto si leggeva soltanto trascinando il dito dentro
al campo — *"deve andare a capo, devo leggere tutto il nome"*.

Un `<textarea>` però nasce alto quante righe dice `rows` e lì resta: quello che avanza finisce sotto
una barra di scorrimento, cioè di nuovo nascosto. Quindi **l'altezza la scrive `app.js` sul
contenuto**, azzerandola prima — senza, può solo crescere, e cancellando una riga il campo resta
alto — e rifacendola dopo ogni scambio HTMX, perché un campo appena inserito nel documento non ha
ricevuto nessun evento.

**Resta un nome su una riga sola nel senso che conta.** Lo script rifiuta l'Invio, e il server
incolla gli spazi bianchi in uno solo, a capo compresi: un nome incollato da fuori se li porta
dietro qualunque campo lo raccolga, e questo vale anche per la creazione guidata e per le schede
lette da una foto, che passano dalla stessa `exerciseName`.

**La riga chiusa resta a una riga sola, con i puntini.** Era stata allargata a due nello stesso giro,
ed è stato chiesto di riportarla com'era: *"solo il titolo che sta nella input deve essere esteso,
non della card"*. Il nome per intero si legge aprendo l'esercizio; la lista serve a colpo d'occhio.

**Aprendo «Aggiungi esercizio», la pagina ci si porta sopra.** Il bottone sta in fondo alla lista:
su una scheda da cinque esercizi, premerlo dispiega mezzo schermo di modulo **sotto** al bordo
inferiore e quello che si vede non cambia — sembra che non sia successo niente. *"Quando clicco
aggiungi esercizio deve fare scroll sulla sezione corretta"*. Non `scrollIntoView`, che lo
incollerebbe al bordo e quindi **sotto la barra in cima**, che è sticky: la posizione si calcola
togliendo l'altezza della barra. E l'evento `toggle` **non risale**, quindi si ascolta
sull'elemento e una volta sola, perché dopo ogni scambio HTMX si ripassa sugli stessi elementi.

Tutto guidato per davvero con Playwright prima di committare: il titolo passa da 57 a 80 pixel
mentre si scrive, l'Invio non lo allunga, e premendo il bottone la pagina scorre di 589 pixel
lasciandolo a settantasette dal bordo, cioè appena sotto la barra.

---

## 2026-09-20 (84) — Un campo si vede che è un campo, e si vede sempre

Il nome della scheda, il nome di un esercizio e la sua nota erano passati a un disegno in cui il
bordo compariva **solo al passaggio del puntatore**. L'idea era scritta e aveva una sua logica: un
campo che sembra un campo, in cima a una pagina che si apre per leggere, la fa sembrare un modulo;
il bordo compare quando la domanda è *«posso cambiarlo?»*.

Su un telefono quella domanda non si fa mai in quel modo, perché **non c'è nessun puntatore che
passi**: la regola `:hover` non si accende, il bordo non compare, e i tre campi restano un titolo e
due paragrafi. *"Sia il titolo che le note si deve capire che è un input, devono avere lo stesso
stile delle input dove metti kg rip recupero"*, e subito dopo *"stessa cosa per il titolo della
scheda"*.

Adesso i tre portano la **scatola di una serie** — `.set-field`, cioè rip/kg/recupero: stesso bordo,
stesso fondo, stesso raggio, e l'accento mentre ci si scrive. Le misure del testo restano diverse —
il nome della scheda è un titolo grande, quello dell'esercizio un titolo piccolo, la nota un
paragrafo — perché la richiesta è che si capisca che sono campi, non che diventino lo stesso campo.

Vale la pena notare il giro completo che ha fatto la nota: pastiglia → testo con il bordo al
passaggio (*"le note sembrano troppo input"*) → scatola. Non è indecisione, sono due cose diverse
guardate in momenti diversi: la nota **scritta da Hybrx** è un paragrafo da leggere, la nota **da
scrivere** è un campo. Con il bordo sempre acceso si legge comunque, e senza non si scrive mai.

`AFieldLooksLikeAFieldTest` non fissa dei numeri: guarda che i tre usino gli stessi token della
scatola di riferimento, e che nessuno torni a nascondere il bordo dietro a `:hover` — che è il
difetto da cui si è tornati, e l'unico modo perché non rientri è che qualcosa vada rosso.

---

## 2026-09-25 (85) — Nome e nota di un esercizio: due campi uguali, con la crocetta sull'etichetta

Il nome dell'esercizio era diventato un titolo grande e senza etichetta, per non ripetere il nome
che la riga chiusa dice già due centimetri più su. Ma un titolo grosso, in un pannello che si apre
per **scrivere**, dice «leggimi»: *"il font del nome esercizio deve essere uguale e poi metti
un'etichetta esercizio come per note"*. Adesso nome e nota sono la stessa cosa scritta due volte —
etichetta piccola sopra, campo sotto, stesso corpo di testo — e il doppione con la riga chiusa
resta, il che va bene: la riga dice quale esercizio stai guardando, il campo dice come si chiama e
che lo puoi cambiare.

**La crocetta sta sulla riga dell'etichetta**, non di lato al campo: *"la x deve stare parallela
all'etichetta non di lato alla input"*. Ci guadagnano tutte e due. La riga della crocetta adesso
dice qualcosa — il vuoto che le stava a sinistra era il difetto da cui si era partiti — e il campo
sotto si prende tutta la larghezza, che è quello che serve a un nome che deve andare a capo: di
fianco alla crocetta ne perdeva quarantaquattro pixel.

**Il maiuscolo delle micro-etichette era un'eredità, non una regola.** `.plan-field-label` è uno
`<span>`, e usciva maiuscolo soltanto perché stava **dentro** a una `<label>`, che il maiuscolo ce
l'ha dalla regola globale del foglio. La prima etichetta messa fuori da una — questa, che divide la
riga con la crocetta e quindi non può avvolgere il campo — è uscita in minuscolo accanto a «NOTE».
Adesso il maiuscolo sta scritto sulla classe, dove appartiene: è un no-op per tutte quelle di prima
e una regola vera per tutte quelle che verranno.

**Nota di misura.** La riga dell'etichetta è alta quarantaquattro pixel perché lì dentro c'è il
bersaglio della crocetta; l'etichetta si appoggia al **fondo** della riga e non al suo centro, se no
lascia sedici pixel d'aria fra sé e il campo che nomina — il doppio di quanta ne lascia «NOTE», e le
due coppie si leggerebbero come due cose diverse.

---

## 2026-09-25 (86) — La piega di una carta: solo il segno, sulla riga del titolo, e sempre in accento

Le carte che si ripiegano — «Volume settimanale» sulla home, «Schede palestra» — avevano due
etichette alternate, ESPANDI e RIDUCI, su una riga tutta loro sotto al titolo. *"Togli la scritta
espandi e allinea il simbolo al titolo"*. La parola non diceva niente che la freccia non dicesse
già, e la riga in mezzo alla carta faceva sembrare vuoto lo spazio attorno. Il nome resta su
`aria-label`, perché una freccia senza testo non si legge da sola: è «espandi» e basta, dato che un
`<summary>` annuncia da sé se è aperto o chiuso.

**Portarla sulla riga del titolo non si può fare nel markup**, e questa è la parte che vale la pena
scrivere: la piega avvolge il **corpo** della carta e non il titolo — il titolo resta fuori, così
una carta chiusa dice comunque che cos'è e il suo «?» continua a spiegarlo — e l'intestazione è già
una piega sua, quella del «?». Metterci dentro anche questa vorrebbe dire due `<details>` annidati
con due comandi diversi nello stesso punto. Quindi il comando resta dov'è nel documento, dove un
lettore di schermo lo trova insieme a ciò che apre, e il foglio lo porta in alto a destra della
carta.

**Solo le pieghe nude.** «Importa una scheda» e le discipline sono pieghe anche loro, ma il titolo
ce l'hanno dentro al `<summary>`: spostarle in alto a destra della carta le stacca dal corpo che
aprono. Provato, e infatti finivano a cavallo della carta sopra — da cui la classe
`card-fold-bare`, che dice esattamente quali sono quelle senza testo.

**La freccia è sempre in accento.** Prendeva `currentColor`, e su «Importa una scheda» e sulle
discipline il testo della piega è bianco perché è un titolo: la freccia lo ereditava e usciva
grigia. *"Il simbolo espandi deve essere sempre colorato come il colore del tema"*. Su questa
interfaccia l'accento vuol dire «si può premere», e in quelle righe la freccia è la sola cosa
premibile.

---

## 2026-09-25 (87) — La scheda si legge; si modifica in un foglio che si apre dal basso

La pagina di una scheda era una pagina di campi: nome, note, serie, tutto scrivibile appena aperta.
Ma quella pagina si apre per **guardare** la scheda — tre volte a settimana, per mesi — e si
modifica ogni tanto. Chiesto copiando una schermata che già fa così: *"sarebbe bello avere anche la
stessa logica di checkup, ovvero la scheda è solo in visualizzazione poi clicco modifica scheda in
basso ed entro in modifica come succede per check-up, poi posso fare salva"*.

Adesso: il nome è un titolo, gli esercizi sono righe da leggere — nome, serie, note — e in fondo un
bottone pieno apre un `<dialog>` che sale dal basso con dentro tutto ciò che si può cambiare. Il
salva è la riga fissa in fondo al foglio, dice **«Aggiorna la scheda»** e appena premuto diventa
«Salvataggio…» scoprendo la spunta.

**Le classi sono quelle del check-up, non delle copie.** *"Stesso stile stessi font"* vuol dire lo
stesso foglio di stile: `.checkin-dialog`, `.checkin-form`, `.checkin-dialog-head`,
`.checkin-save-row`, `.checkin-submit`, `.checkin-save-mark`. Misura, raggio in alto, animazione e
fondo appoggiato al bordo inferiore arrivano da lì. Due copie sarebbero due fogli che divergono al
primo che ne tocca uno, e `ThePlanIsReadUntilYouEditItTest` controlla proprio questo: che ogni
classe usata qui esista nel check-up.

**`showModal()` e non l'attributo `open`:** la trappola del fuoco, l'Escape e lo sfondo inerte li fa
il browser, e quello che avremmo scritto noi sarebbe stato un terzo di quel comportamento con due
bug. Il ripiego sull'attributo resta, perché un `<dialog>` senza `showModal` non si disegna affatto
e la pagina resterebbe senza modo di modificare niente.

**Il foglio si riapre da solo dopo uno scambio HTMX.** Aggiungere un esercizio rimpiazza tutto il
costruttore, `<dialog>` compreso, e quello nuovo arriva chiuso: senza questo, premere «Aggiungi
esercizio» sbatteva fuori dal foglio. Il segno sta sul `<body>` e non sull'elemento, che è appena
stato buttato via.

**Il modulo del salvataggio resta fuori dal foglio**, dov'era. I campi gli sono legati per
attributo `form`, che funziona attraverso tutto il documento, e un modulo dentro a un `<dialog>`
dentro a una pagina piena di altri moduli è la strada per annidarne uno per sbaglio — che il
browser scarta in silenzio.

**Via la barra flottante da questa pagina**, ed è una decisione e non una dimenticanza. La barra
«Non salvato / Annulla / Salva modifiche» esiste perché su una pagina lunga il salva finisce sotto
la tastiera; qui non c'è più una pagina lunga da salvare, il salva del foglio è già sotto il
pollice, e una barra dietro a uno sfondo inerte non si potrebbe nemmeno premere.

**Non fatto di proposito:** «Esegui scheda» ed «Elimina» restano fuori dal foglio, sulla carta in
cima. Non sono modifiche alla scheda: sono le altre due cose che si fanno a una scheda, e stanno
insieme da quando è stato chiesto che stessero insieme.

---

## 2026-09-25 (88) — Le serie in lettura: colonne con un nome, e quattro uguali su una riga

La scheda in lettura metteva i numeri di ogni serie in fila: *«1 8 90s 2 8 90s 3 8 90s 4 8 90s»*.
Quattro volte le stesse tre cifre, e nessuna che dicesse di essere ripetizioni, carico o recupero.

Scelta guardando tre alternative renderizzate — una riga riassunta, la tabella con le intestazioni,
le pastiglie — e poi un ibrido delle ultime due, che è quello che è stato implementato:

- **Le colonne hanno un nome** (RIP / KG / REC), che è la cosa che rendeva giusta la tabella.
- **Ogni serie ha la sua riga, anche quando sono tutte uguali.** Per un giro si collassavano in una
  riga sola con davanti un `4×`, perché la forma normale di una scheda è quattro serie identiche e
  stamparle una per una sembrava ripetere quattro volte la stessa cosa. Non lo è: *"ogni serie deve
  essere esplicita anche se sono uguali"*. Una scheda si legge **mentre la si esegue**, e lì la
  quarta riga non è una ripetizione della prima — è la quarta serie, quella che manca da fare. La
  forma breve era il modo di non dirle tutte.
- **Il recupero ha la sua colonna come gli altri due.** Anche lui, quando valeva per tutte, era
  uscito dalla riga per diventare una pastiglia accanto al titolo — «REC 90S» — cioè un numero senza
  etichetta, in un posto diverso da quello dove si leggono gli altri: *"quando hanno lo stesso
  recupero comunque deve essere esplicito"*.
- **Il trattino dove il valore non c'è.** Una cella vuota in una colonna di numeri si legge come un
  errore di disegno, non come «niente».
- **La nota sta dietro a «Come si esegue»**: si legge una volta, il giorno che la scheda arriva, e
  poi occuperebbe metà della riga per mesi.

**Un pizzico di colore**, chiesto così: *"deve sembrare più app per cellulare"*. Il numero
dell'esercizio in un disco in accento — dice l'ordine, che è l'unica cosa che la lista non diceva —,
un filetto in accento sul fianco sinistro della riga e il `4×`. Un bordo intero in accento avrebbe
fatto quattro riquadri che gridano; un filetto da tre pixel dice «questa è una riga di questa
applicazione» e lascia il resto tranquillo.

**Il collasso è stato scritto e poi tolto**, e vale la pena dire perché invece di far sparire il
giro: `hasUniformSets()` e `uniformWeightKg()` erano due metodi giusti — confrontavano perfino i
carichi con `compareTo` e non con `equals`, perché 60 e 60.0 sono lo stesso carico e due
`BigDecimal` diversi su una colonna `NUMERIC(6,2)`. Erano giusti e rispondevano alla domanda
sbagliata: «queste serie dicono la stessa cosa?» invece di «questa lista serve a leggere o a
eseguire?». Sono usciti con il loro test, perché un metodo che non chiama nessuno è la prossima cosa
che qualcuno riusa per sbaglio.

---

## 2026-09-25 (89) — Le tre colonne prendono la riga, e hanno un'icona ciascuna

Due richieste sulla stessa tabella, il giorno dopo averla disegnata.

**«E fianco gli esercizi c'è troppo spazio, occupa più spazio verso destra».** Le colonne erano
strette quanto il loro contenuto e tutte spinte a sinistra: era una scelta, e la sua ragione era che
quattro colonne a `1fr` su un telefono mettono «8» e «60» a mezzo schermo di distanza e l'occhio
deve attraversare il vuoto per mettere insieme una serie. Il vuoto però non era sparito — si era
spostato dall'altra parte, dove si vede: tre colonne ammassate sotto il nome e mezza carta bianca
accanto. Adesso sono tre colonne uguali che si dividono la riga, con il numero centrato nella sua,
quindi il titolo di colonna sta sopra il suo valore e la distanza fra due celle è la stessa ovunque.
Il numero della serie resta a sinistra in una colonna stretta: è la voce che dice dove si è
arrivati, non uno dei tre valori.

`minmax(0, 1fr)` e non `1fr`, che è la trappola già scritta in `CLAUDE.md`: il minimo implicito di
`1fr` è `min-content`, quindi una parola lunga in una cella terrebbe tutta la colonna larga quanto
lei e la griglia uscirebbe dalla carta.

**«Metti qualche icona carina».** Cinque, e nessuna da sola — la parola resta scritta accanto, come
ovunque in questo file, quindi a chi non riconosce la sagoma non manca niente:

- il **bilanciere** accanto a ESERCIZI, nel suo colore: quello dell'allenamento;
- le **due frecce che girano** sulle ripetizioni, il **bilanciere** sul carico, il **cronometro** sul
  recupero;
- la **i nel cerchio** su «come si esegue», che è una nota da leggere una volta e poi richiudere;
- la **scintilla** su «perché questa scheda»: in questa applicazione la porta ogni frase che ha
  scritto il modello, e quel riquadro è esattamente quello.

Il **kettlebell** c'è stato per un giro: *"non mi piace icona kg"*, e guardandolo a dodici pixel ha
ragione — è una macchia piena, l'unica sagoma piena fra tre, e accanto a due disegni di soli tratti
pesa il doppio. *"Usa bilanciere icon"*.

**Le tre icone della tabella prendono l'accento, e lo prendono riscrivendo la tinta.** Il bilanciere
porta ovunque il secondo colore del marchio — è così che una schermata piena di icone dice a colpo
d'occhio di che famiglia è una riga — ma qui le tre non sono tre famiglie: sono i titoli di tre
colonne della stessa tabella, e una in un altro colore si legge come una colonna a parte. Scritto
come `color: var(--accent)` sarebbe stata la regola che `BrandLookTest` conta e vieta, e a ragione:
una regola che dipinge un'icona di accento *ignorando* `--ico-tint` rimanda all'accento qualunque
icona di categoria ci finisca dentro, in silenzio. Qui la tinta viene riscritta, quindi l'eccezione
è dichiarata in un posto solo e vale solo dentro quell'etichetta — fuori, il bilanciere resta
azzurro.

**Le icone si sono guardate, non lette.** La «i» nel cerchio è *calcolata* come la stella — un
cerchio, un punto e un'asta sono tre numeri che si verificano a mente — e le cinque candidate per il
carico sono state rese a dimensione vera e confrontate a schermo prima di sceglierne una: due delle
cinque, disegnate a mano, a dodici pixel erano una macchia e un triangolino. È la regola di sempre:
se il risultato è una cosa che si guarda, si verifica guardandola.

---

## 2026-09-25 (90) — Il salva che non salvava, e il campo alto una fessura

Due difetti della stessa famiglia, segnalati a mezz'ora di distanza: **quello che non è disegnato**.

**«Il bottone aggiorna la scheda non funziona».** Non funzionava davvero, e nel modo più silenzioso
disponibile. La validazione del browser è **per modulo**, non per campo visibile: un solo controllo
non valido ferma l'invio di tutto, e quando sta dentro a un `<details>` chiuso il browser non può
nemmeno metterlo a fuoco per dire quale sia — scrive *"An invalid form control with name='…' is not
focusable"* nella console e non fa altro. Nessuna richiesta, nessun messaggio, il bottone che non
cambia nemmeno parola.

Bastava un recupero di venti secondi contro uno `step="15"`, quattro esercizi più giù e dietro a una
piega. Riprodotto guidando il browser sulla pagina vera prima di toccare niente: con quel valore il
salva non produceva nessuna POST; con `formnovalidate` sul bottone la produce, con tutti i campi
dentro.

Si può togliere la validazione del browser perché **il server non si è mai fidato di questi valori**:
`PlanSaveForm` prende ogni numero come stringa e «illeggibile» vuol già dire «lascia stare quel
campo» — un nome vuoto non sovrascrive quello che c'è, un numero storto non diventa un 400. Il
`required` e il passo restano dove sono: dicono cosa ci si aspetta e fanno muovere le frecce del
campo. Quello che non fanno più è decidere se la richiesta parte.

**«Input nome esercizio è troppo piccola».** Stessa causa, altro sintomo. Il nome dell'esercizio è un
`<textarea>` la cui altezza la scrive `app.js` sul testo che contiene; un elemento non disegnato ha
`scrollHeight` zero, quindi misurarlo lì vuol dire scrivergli `height: 0px` addosso. E poi non
succedeva più niente, perché l'unico momento in cui l'altezza veniva scritta era il caricamento della
pagina — mentre qui i campi nascono **tutti** nascosti: dentro a un `<dialog>` chiuso, e dentro a un
`<details>` chiuso a sua volta. Era la regola, non il caso raro, ed è arrivato con la scheda in sola
lettura: prima il modulo era la pagina e al caricamento si misurava benissimo.

Tre pezzi, e servono tutti e tre: non si misura quello che non si vede, si rimisura quando si apre
(il `toggle` di `<details>` **non risale**, quindi si ascolta in cattura) e il foglio di stile dà al
campo un pavimento di una riga intera per il caso in cui lo script non sia arrivato affatto.

**La sezione che mostra gli esercizi è un po' più grande**, chiesto insieme ai due difetti: nome
16,5px, valori 15,5px, disco del numero 24px, righe un po' più alte. È la schermata che si guarda
con il telefono appoggiato da qualche parte e le mani occupate, quindi mezzo punto di corpo in più
vale più di una riga in meno da scorrere.

Le due trappole sono finite in `CLAUDE.md`, perché nessuna delle due va in rosso da sola: una non
manda nessuna richiesta, l'altra disegna un campo che c'è ed è alto niente.

---

## 2026-09-25 (91) — Il tracker: quanto c'è da fare, quanto hai fatto, e un salvataggio solo

La schermata che si guarda **mentre** ci si allena, con il telefono appoggiato al rack. Rifatta dopo
tre proposte rese a schermo e scelte guardandole: un ibrido fra la tabella e le scatole grandi.

**Quello che non andava**, fotografato:

- **«PIANO 8» e «FATTO» erano due etichette per una cosa sola**, e «FATTO» era la didascalia delle
  scatole — non uno stato — mentre accanto c'era una spunta che lo stato lo dichiarava davvero. Tre
  cose che ne dicevano due.
- **La spunta non aveva nessuna regola di stile.** `.plan-tick` non compariva nel foglio: un
  `<button>` nudo, quindi sul tema chiaro quella premuta usciva come un quadratino di sistema e
  quella da premere come un trattino grigio da venti pixel. Il comando più importante della
  schermata non sembrava un comando.
- **La scatola dei chili restava vuota per sempre** su un esercizio a corpo libero: un terzo della
  riga da centrare col pollice per un campo che non si compila mai.
- **Il peso visivo era rovesciato:** «Salva l'esercizio» era una pillola piccola a destra, e
  «Aggiungi» — che aggiunge una serie in più, cosa rara — un cerchione pieno d'accento.
- **Quattro serie erano quattro blocchi alti 150 pixel**, identici fra loro.

**Come si legge adesso.** I nomi delle colonne stanno in testa una volta sola, una riga per serie, e
ogni scatola porta **tutti e due i numeri**: sopra, piccolo, quello che la scheda chiede; sotto,
grande, quello che è stato fatto — *"è importante sapere quante ripetizioni sono da fare e quante ne
ho fatte realmente"*. Quando coincidono la scatola si legge come un blocco solo; quando sono diversi
il numero del piano si accende in accento **solo sopra al valore cambiato**, e per questo le
differenze sono tre — una per colonna — e non `isDeviated()`, che parla della serie intera e
accendeva anche il carico e il recupero rimasti quelli previsti.

**Il piano sta su ogni serie, non riassunto in cima.** La prima versione aveva una riga «PIANO · 4 ×
8 CON 60 KG» sotto al nome dell'esercizio, ed è durata un render: *"4x8 non è vero perché potrei
avere 4 serie con ripetizioni diverse"*. Una piramide 12-10-8 non si riassume in un numero, e un
riassunto sbagliato è peggio di nessun riassunto.

**Il campo resta preriempito** con il valore della scheda, come è sempre stato. L'alternativa —
campo vuoto finché non si spunta — è più onesta (il numero lo scrive chi lo ha fatto) e costa un
tocco su ogni serie andata come previsto, che è il caso normale. Scelto il preriempito sapendo che
all'inizio i due numeri sono uguali e la scatola sembra ripetersi.

**Un salvataggio solo**, e questa è la correzione che vale più di tutte le altre messe insieme.
Chiesto come domanda: *"non avrebbe più senso che invece che salva l'esercizio salva le nuove serie?
e le già inserite?"*. La riga che aggiunge una serie aveva un modulo suo con il suo bottone, e
premerlo rimandava indietro la carta ridisegnata dal database: **i numeri scritti nelle righe di
sopra e non ancora salvati sparivano** — lo stesso difetto che sulla scheda era già stato chiuso da
`keepWhatWasTyped`, qui ancora aperto. Adesso quella riga sta dentro al modulo dell'esercizio:
qualunque cosa si prema — la spunta o il salva — parte tutto insieme, correzioni e serie nuova.
L'endpoint `POST /sessions/{id}/exercises/{id}/sets` è sparito con il modulo, perché era proprio la
strada che buttava via quello che c'era scritto.

**E poi il bottone non è rimasto nemmeno lui.** Alla domanda «cosa fa, allora, salva l'esercizio?»
la risposta onesta era: quasi niente — spuntare salva già tutto, quindi gli restava solo il caso
«correggo una serie che ho già spuntato», dove premere la spunta la toglierebbe. Risposta:
*"non mi piace, se cambio il valore si deve aggiornare automaticamente"*. E subito dopo:
*"anche salva nota, non serve il bottone salva nota ma deve essere automatico quando esco dal
campo"*.

Sono la stessa cosa, e il modo di farla c'era già in questa schermata: la nota porta `data-autosave`
da mesi. Adesso ce l'ha anche il modulo dell'esercizio, e ogni campo ha il suo `hx-post` su
`blur changed`. Quattro dettagli, tutti pagati:

- **`hx-swap="none"`**: rimpiazzare la carta mentre l'atleta passa da un campo all'altro gli porta
  via sotto le dita quello in cui è appena entrato.
- **`hx-include="closest form"`**: il server riscrive i tre valori di una serie *insieme*, quindi
  mandarne uno solo azzererebbe gli altri due. HTMX il modulo lo includerebbe anche da sé, ma per
  una regola implicita che il giorno che cambia svuota dei campi in silenzio.
- **Il numero del piano si accende mentre si scrive**, in JavaScript: con `hx-swap="none"` il server
  non ridisegna niente, e la stessa domanda — «questo valore è diverso da quello previsto?» — il
  browser ce l'ha in casa. Confrontati come numeri quando lo sono tutti e due, perché «60» e «60.0»
  sono lo stesso carico, e come testo altrimenti, perché le ripetizioni possono essere «8-10».
- **Si nasconde solo ciò che è marcato.** La funzione che nasconde i bottoni del salvataggio
  nascondeva *ogni* submit senza `formaction`, il che andava bene finché l'unico modulo con
  `data-autosave` era quello della nota. Nel modulo dell'esercizio ci sono anche le quattro spunte e
  l'«Aggiungi»: la stessa regola avrebbe lasciato la schermata dell'allenamento senza spunte. Adesso
  sparisce solo chi porta `data-autosave-fallback`.

**L'aggiunta di una serie invece resta esplicita**, e cambia idea rispetto a mezz'ora prima: da
quando ogni campo lasciato è una richiesta, senza un `addSet` dichiarato scrivere le ripetizioni
della serie nuova e spostarsi sul carico farebbe nascere una serie con dentro solo le ripetizioni —
a metà, mentre la si sta ancora scrivendo. Quindi un comando c'è, ed è l'unico rimasto che si prema
per salvare qualcosa.

**E quel comando è il «+» della scheda**, non un disegno suo: *"aggiungi una serie deve essere
coerente con gli altri aggiungi una serie"*. Stesse classi — `.plan-set-more`, `.plan-set-plus`: il
cerchio in accento sulla riga tratteggiata — perché è lo stesso gesto in due schermate, e due
disegni per la stessa idea divergono al primo che ne tocca uno. Era una fila di tre scatole con una
pillola «Aggiungi» di fianco, che di quel gesto non aveva niente.

Il cambio di forma si porta dietro un cambio di sostanza, ed è quello che lo rende giusto: il «+»
aggiunge **una riga vuota** da riempire, come sulla scheda. I numeri della serie nuova si scrivono
nella tabella insieme a tutti gli altri e si salvano da soli come tutti gli altri, invece che in tre
campi a parte disegnati in un altro modo. Prima la serie nasceva già spuntata — la si scriveva
altrove e poi la si annotava, quindi era già successa — e adesso non più: una riga vuota spuntata
direbbe «fatta» di una serie che non c'è ancora, e il contatore della seduta conta proprio le
spuntate.

**La via di ritorno per la colonna dei chili cambia con lei**, e migliora: era «i tre campi del
modulo di aggiunta ce l'hanno sempre», che con quei campi spariti non esisterebbe più. Adesso è il
«+» stesso — una riga aggiunta in palestra non ha piano, quindi può portare un carico anche dove la
scheda non ne chiedeva, e la colonna ricompare per tutto l'esercizio.

**I due bottoni restano nel markup**, nascosti dallo script e mai dal foglio di stile: senza script
non c'è nemmeno il gestore del blur, e una schermata di campi senza un modo di salvarli sarebbe un
allenamento buttato via.

**Verificato guidando il browser**: cambiando le ripetizioni della quarta serie e passando al campo
accanto parte **una** richiesta con tutti e quindici i campi dell'esercizio, senza `toggle` e senza
`addSet` — nessuna serie girata, nessuna creata — la carta non viene ridisegnata, il fuoco resta
dov'è andato, il numero del piano si accende e la conferma «Esercizio salvato» compare per due
secondi. La nota si salva uscendo dal campo, e «Aggiungi» manda `addSet=1` con i suoi tre valori.

**La colonna dei chili c'è solo dove un carico c'è** — previsto, già segnato, o un esercizio aggiunto
in palestra, che un piano da cui dedurre non ce l'ha. **Deliberatamente non c'è** un modo di far
comparire quella colonna da un menù: la via di ritorno è il modulo che aggiunge una serie, che i tre
campi li offre sempre, e basta segnare un carico su una serie sola — la trazione con la cintura, il
giorno che capita — perché la colonna torni per tutto l'esercizio.

**La scatola è stata misurata a schermo**, non fidandosi della regola scritta: `.session-box`
perdeva contro `input[type="number"]` del foglio globale — classe+elemento batte una classe secca —
e teneva i suoi diciotto pixel di imbottitura, così «62,5» usciva «62.».


---

## 2026-09-25 (92) — Cosa si può fare mentre ci si allena, e cosa si scrive sulla scheda

Due schermate, una regola: **il posto in cui si scrive una cosa è uno solo**.

### La scheda: «Aggiungi esercizio» crea la carta

*"Aggiungi esercizio deve creare direttamente una nuova card con nome Nuovo esercizio con una serie
vuota, se la apri puoi modificarla."*

Il comando apriva una piega con dentro un modulo intero — nome, note, un elenco di serie da comporre,
un bottone in fondo — cioè un **secondo posto in cui si scrive un esercizio**, diverso da quello in
cui lo si modifica dieci secondi dopo. Adesso crea e basta, ed è lo stesso gesto del «+» delle serie
un livello più giù: si aggiunge una riga da riempire, non un modulo da compilare.

Se ne sono andati con lui: il modulo e il suo stampo, il modulo JavaScript che clonava le righe di
serie, lo scorrimento fino alla piega appena aperta (*"quando clicco aggiungi esercizio deve fare
scroll sulla sezione corretta"* — non c'è più niente da dispiegare), tre parametri del controller,
il frammento `addSetFields`, quattro regole CSS e cinque chiavi di messaggio. Il nome di ripiego era
«Esercizio» ed è diventato **«Nuovo esercizio»**: non è più solo il ripiego di un nome lasciato in
bianco, è il nome con cui una carta nasce, e una carta che si chiama «Esercizio» non dice a chi la
guarda che tocca a lui darle un nome.

**Una serie vuota e non zero**: un esercizio senza serie è una carta che non dice niente, con sotto
sempre lo stesso primo gesto da fare.

### Il tracker: si esegue, non si scrive

*"Togli la possibilità di aggiungere una serie mentre la scheda è in esecuzione e la nota."* Tolte
tutte e due, e l'endpoint di ciascuna con loro. La seduta esegue quello che la scheda dice; una serie
in più è una modifica alla scheda, e si fa sulla scheda. Una riga aggiunta lì non avrebbe nemmeno un
piano, quindi comparirebbe fra le altre come una a cui manca metà di quello che le altre hanno.
Resta la nota della **seduta**, una per allenamento invece di una per esercizio, e restano leggibili
le note già scritte — sono nel database e le legge anche il coach.

Il resto della passata, tutto chiesto guardando lo schermo:

- **Le carte si chiudono.** Una seduta da sei esercizi è sei tabelle aperte: quella che si sta
  facendo e cinque da scorrere. Chiusa, la carta dice ancora il nome e i suoi segni. Nasce aperta,
  perché la schermata si apre per allenarsi.
- **La spunta è una casella, non un cerchio, e il segno c'è anche da vuota.** *"Non si capisce che è
  un check."* Un cerchio vuoto è un bersaglio che non dice cosa fa premerlo — poteva essere una spia,
  un pallino di stato, un radio.
- **«Modificato rispetto al piano» appare appena un valore si scosta**, senza passare dalla spunta.
  Il server lo sapeva già — `hasDeviation()` non ha mai guardato la spunta — ma lo diceva solo
  ridisegnando la carta, e da quando i campi si salvano da soli la carta non viene più ridisegnata:
  il segno arrivava alla prima spunta premuta, cioè sembrava che a farlo comparire fosse lei. Ora lo
  scopre `app.js` con lo stesso confronto che accende il numero del piano. **La spunta dice una cosa
  sola: se quella serie l'ho fatta.** E sta sotto al nome, allineato a sinistra.
- **Un trattino dove il piano non dice niente.** Uno spazio vuoto sopra a un campo, in una colonna in
  cui tutte le altre righe hanno un numero, si legge come un difetto di disegno. Porta una classe
  sua, perché lo script lo deve riconoscere: è un segno, non un valore, e confrontarci dentro quello
  che si scrive accenderebbe «modificato» su una colonna che un piano non l'ha mai avuto.
- **La crocetta che toglie un esercizio aggiunto è una X sulla riga del nome**, non una pastiglia
  rossa con scritto RIMUOVI due righe sotto. Sta dentro alla `<summary>`, e va bene: un click su un
  bottone dentro a una summary attiva il bottone e **non** apre la piega — verificato guidando il
  browser prima di scriverlo, perché il contrario sarebbe stato scoperto in produzione.
- **I titoli degli esercizi sono più grandi**, e «Aggiungi un esercizio» ha il segno a sinistra e la
  scritta a destra.

### Tre difetti trovati per strada

- **Il contatore delle serie non si aggiornava mai.** `th:fragment` su un elemento rende
  *quell'elemento*, quindi il `<span hx-swap-oob>` scritto sotto la carta per viaggiare con lei non
  partiva affatto: spuntare una serie lasciava «0 / 20 serie» in cima fino al caricamento dopo.
  Adesso il frammento è un `<th:block>` che contiene tutti e due.
- **Il campo della data era l'unico disegnato dal sistema operativo**: `datetime-local` mancava
  dall'elenco dei campi nel foglio di stile. *"Input data non è coerente con lo stile."*
- **I giorni erano in inglese su una pagina in italiano.** `AthleteTimeFormat.format` usa
  `Locale.ROOT` di proposito — tutti gli altri pattern sono numerici — ma un nome di giorno la lingua
  ce l'ha: `formatInLanguage` tiene il fuso dell'atleta per sapere *che* giorno è e la lingua della
  pagina per dire *come si chiama*. E la data è passata sotto la sua etichetta, con il segno della
  piega in fondo a destra: con «mercoledì» la riga finiva fuori dallo schermo, e una riga che finisce
  fuori non dice più che si apre.

**Rimesso**: il bottone «Salva nota», che il salvataggio automatico aveva fatto sparire —
*"rimetti il tasto per salvare la nota"*. Nelle serie il salvataggio automatico basta (si scrive una
cifra e si passa oltre), ma una nota si scrive, si rilegge e si corregge stando dentro al campo, e lì
l'unico modo di sapere che è al sicuro sarebbe uscirne. Il messaggio dice «Nota salvata» e non
«Salvata», che accanto a una nota lunga tre righe sembrava riferirsi a qualunque cosa.


### Poi, ancora la stessa giornata

**Sulla scheda.** Il comando che crea un esercizio ha imparato tre cose, tutte chieste guardando lo
schermo: la carta nuova **arriva aperta**, la pagina **ci scorre sopra** e la carta **si accende per
un secondo**. Il comando sta in fondo a una lista più alta dello schermo e la risposta rimpiazza
tutto il costruttore, quindi la carta nuova compare appena fuori da dove si stava guardando: premere
e non vedere niente muoversi è indistinguibile da premere e basta.

Aperta lo decide il **server** (`openExerciseId`), così vale anche senza JavaScript — lì la risposta
è un redirect con l'ancora su quella carta. Lo scorrimento è per forza dello script, e il suo segno
sta sul **documento**: la risposta butta via il modulo che ha mandato la richiesta insieme a tutto il
resto, quindi qualunque cosa appesa a lui sparirebbe prima di poterla leggere. Si scorre il **foglio**
e non la finestra, perché quando il costruttore sta dentro al `<dialog>` è lui ad avere la barra di
scorrimento. L'accensione è bordo e fondo e **non un alone**: l'alone largo appartiene a ciò che è
riempito nel colore dell'accento, che è la regola tenuta ferma da `DashboardShapeTest`.

**Nel tracker**, tre aggiustamenti di posto: «Aggiungi un esercizio» ha la scritta a sinistra e il
segno a destra (per un giro erano scambiati); il segno della piega è tornato **parallelo al nome**; e
il comando che toglie un esercizio aggiunto è un **bottone in fondo alla carta, sotto le sue serie** —
non più una X accanto al nome, dove divideva un angolo con la piega: due bersagli a un centimetro
l'uno dall'altro, uno che apre e uno che cancella, con il telefono in mano fra una serie e l'altra.

**E il riepilogo di una seduta finita è la stessa tabella.** *"Rendi coerente lo storico con la nuova
visione che si ha quando si clicca esegui scheda"*, e poi *"anche le check devono essere coerenti"*.
Erano due righe per serie — «1 PIANO 8» e sotto «NON FATTO» — cioè il disegno che la schermata aveva
prima, rimasto lì mentre quella viva diventava una tabella; e la casella della spunta era di un'altra
misura. Adesso: stesse colonne, stesse scatole (in lettura, non campi), stessa casella da
quarantaquattro — accesa dove la serie è stata fatta, vuota dove no. **Il trattino dove la serie non
è stata fatta**, e non il numero che c'è nel database: le colonne del fatto vengono seminate dal
piano quando l'allenamento comincia, quindi una serie che nessuno ha toccato rileggerebbe come una
copia perfetta di quello che era previsto — è il difetto che una volta ha ingannato anche il coach.
Con la tabella se ne vanno `.session-set-head`, `.session-set-plan`, `.session-set-actual` e la
coppia `.is-skipped`/`.set-skipped`, che dicevano a parole quello che adesso dice la riga.

**Un difetto trovato per strada, e serio.** Il bottone «rimuovi esercizio» era stato messo *dentro*
al modulo dell'esercizio: un `<form>` dentro a un `<form>` non è HTML valido, il browser butta via
quello interno e il bottone diventa un submit di quello esterno — cioè premere «rimuovi» avrebbe
**salvato** l'esercizio. E tutto quello che veniva dopo finiva fuori dal modulo. Trovato contando
quanti bottoni lo script riusciva a nascondere: uno solo su due, perché in quella carta il salva non
aveva più un modulo intorno. Sta in `CLAUDE.md`, perché non va in rosso da nessuna parte.

---

## 2026-09-25 (93) — Un esercizio aggiunto in palestra: con le sue serie, e con una scelta

*"Quando aggiungo un nuovo esercizio in scheda già in corso non mi permette di aggiungere le serie,
il meccanismo deve essere lo stesso dello step 3 del builder schede, devo poter decidere se
aggiungerlo alla scheda o solo per questa volta, ovviamente nello storico devo vedere che era un
esercizio aggiunto durante l'allenamento."*

Tre cose in una frase, e la prima era un difetto che avevo appena introdotto io: l'esercizio nasceva
con **zero serie**, e sulla carta non c'era più modo di aggiungerne da quando la schermata
dell'allenamento ha smesso di offrirlo (voce 92). Restava una carta con le intestazioni delle colonne
e nessuna riga — una carta su cui non si può segnare niente.

**Il modulo è quello dello step 3**, con le sue classi (`.plan-create-set-row` e compagne) e non una
copia: nome, una riga di serie che si moltiplica con il «+», e i tre campi con la didascalia sotto —
lì servono, perché quel modulo sta staccato dalle tabelle e le loro colonne non le eredita. I nomi
dei campi sono **piatti e ripetuti** (`setReps`, `setWeightKg`, `setRestSeconds`), quindi aggiungere
o togliere una riga non rinumera niente.

Le serie arrivano **non spuntate** e con le colonne del piano vuote: i numeri scritti sono quello che
si sta per fare, la spunta la mette l'atleta quando la serie è andata, e un esercizio che la scheda
non nomina non ha un piano da cui discostarsi — seminarlo con quello che si è appena fatto lo
farebbe leggere come «eseguito alla lettera», che è l'opposto di vero.

> **Superato dalla voce (94):** la casella non c'è più. La scelta si fa una volta sola, alla fine
> dell'allenamento. Il paragrafo qui sotto racconta com'era.

**La scelta è una casella, e non spuntata vuol dire «solo per oggi».** Un browser non manda una
casella non spuntata, quindi l'assenza *è* la risposta, ed è quella conservativa: la domanda di fine
allenamento — *"alla fine un messaggio deve chiedermi di spuntare gli esercizi nuovi che voglio
salvare in quella scheda"* — lo offrirà comunque. Spuntata, la voce nasce subito nella scheda con le
stesse serie e la riga di oggi le viene collegata, che è anche ciò che impedisce a quella domanda di
richiederlo una seconda volta.

### «Aggiunto durante l'allenamento» smette di essere una deduzione

La terza richiesta ha scoperchiato un difetto che c'era già. Quel segno si leggeva da
`plan_exercise_id`: nullo = aggiunto in palestra. Funziona finché le due cose coincidono, e smettono
di coincidere **nel momento in cui l'atleta decide di tenere l'esercizio**: lì la riga viene
collegata alla voce nuova del piano — è così che non le viene richiesto due volte — e da quel momento
lo storico la rileggeva come un esercizio previsto. Il segno che si voleva vedere spariva proprio
rispondendo «sì», e succedeva già da mesi con la domanda di fine seduta.

Quindi due colonne, perché sono due domande diverse:

| | domanda | chi la legge |
|---|---|---|
| `plan_exercise_id` | questa riga è collegata a una voce della scheda? | l'adozione, la riscrittura dei valori nel piano |
| `added_during_session` | com'è nata? | il segno «AGGIUNTO», nello storico, per sempre |

Il riempimento della migrazione guarda il passato com'era — per le righe già scritte la deduzione di
prima è l'unica verità disponibile — quindi nessuno vede cambiare una seduta che ha già letto. E la
domanda di fine allenamento adesso filtra su tutte e due: aggiunto in palestra **e** non già finito
nella scheda.

### E solo il primo esercizio è aperto

*"Quando clicco esegui scheda solo il primo esercizio deve essere espanso, gli altri devono essere
tutti chiusi."* Una seduta da sei esercizi aperta tutta è cinque tabelle da scorrere per arrivare a
quella che si sta facendo.

Due dettagli che sembrano vezzi e non lo sono. Il `th:with` sta sulla riga del **ciclo** e non su
quella dell'inclusione: sullo stesso tag l'inclusione vale 100 e `th:with` 600, quindi la variabile
arriverebbe dopo che il frammento è già stato reso, e il frammento non la vedrebbe mai. E il
confronto è `cardOpen == false` e non `cardOpen == true`: la risposta a una spunta rimanda indietro
**quella sola carta**, senza nessuna `cardOpen` nel modello, e lì assente deve voler dire «aperta
com'era» — con `== true` ogni spunta richiuderebbe la carta su cui si sta lavorando.

**Un difetto uscito subito dopo, e vale la pena scriverlo.** I campi di una serie del modulo
«aggiungi un esercizio» stanno in un frammento, perché lo stesso markup serve due volte — la riga
viva e lo stampo che lo script clona — e quel frammento era finito **dentro** al frammento della
carta. Un `th:fragment` rende tutto quello che ha dentro, quindi quei campi comparivano sotto a
*ogni* esercizio: «1 serie» e tre scatole vuote, ripetuti sei volte su una seduta da sei. Segnalato
con due fotografie — *"ci sono dei campi fuori posto"* — e il frammento adesso sta dopo la fine della
carta, con una prova che tiene ferma la posizione.

**E il modulo è stato rimesso in riga.** *"Deve essere coerente con il resto della pagina... non deve
sembrare una box messa a caso."* Era una fila di pezzi con i margini che ognuno si porta da casa — il
campo del nome i suoi, la casella i quattordici pixel di `.checkbox-row`, il bottone quelli dei
bottoni — sommati a quaranta pixel d'aria in un punto e otto in un altro. Adesso è una griglia con un
passo solo, e i margini che i pezzi si portano dietro vengono azzerati lì: sommarli al passo era
esattamente il disordine.

La casella ha ripreso la forma che le caselle hanno già in questa applicazione — un `<div>` con il
quadratino e una `<label for>` — e non una `<label>` che avvolge tutto: avvolgendo, la frase prendeva
lo stile globale delle etichette (condensata, maiuscola, spaziata) e si leggeva come un'insegna
invece che come una scelta. È la trappola già scritta in `CLAUDE.md`, pagata un'altra volta.

---

## 2026-09-25 (94) — Una domanda sola, e una nota che a fine seduta è testo

### La casella «aggiungilo anche alla scheda» è sparita

*"Alla fine ti chiederemo quali di questi tenere nella scheda, c'è scritto questo, quindi che senso
ha avere la checkbox? Se tanto lo scelgo dopo."*

Nessuno. Sul modulo che aggiunge un esercizio in palestra c'era una casella «aggiungilo anche alla
scheda» (voce 93), e due righe sotto c'era già scritto che la domanda sarebbe arrivata alla fine
dell'allenamento — perché arriva: `.session-adopt` li elenca tutti insieme, già spuntati, ed esiste
da prima. La stessa domanda due volte, a distanza di un dito.

E chiesta nel momento peggiore. Chi sta per fare la serie non sa ancora se quella sostituzione la
terrà; a fine allenamento lo sa. Una scelta va chiesta quando c'è la risposta.

**Prima di essere inutile era sbagliata.** La voce spuntata nasceva già collegata al piano, e una
riga collegata spariva dall'elenco di fine allenamento — ma non spegneva la domanda, che si legge da
un conto diverso (`WorkoutSession.awaitingAdoption()`, sul modello, senza quel filtro). Risultato: il
cartello «tieni questi nella scheda?» sopra un elenco vuoto. Due conti che dovevano essere lo stesso
conto e non lo erano; adesso lo sono, e il commento su `addedExercises()` dice perché non vanno più
divisi.

Con la casella se ne vanno il parametro `intoPlan`, il metodo `keepInPlan` che duplicava il lavoro
dell'adozione, il campo `alreadyInPlan` della vista, la chiave `session.exercise.alsoInPlan` e una
regola di foglio di stile. Aggiungere un esercizio adesso non scrive niente nella scheda: quello lo
fa solo la risposta di fine allenamento.

### La nota di una seduta finita è testo

*"Note della sessione non deve essere una input ma solo il testo che eventualmente ho messo prima di
chiudere la sessione."*

Nel riepilogo restava disegnato il campo: riquadro, bordo acceso, e dentro *"C'è qualcosa da
ricordare di oggi?"* — un invito a scrivere su un allenamento che non accetta più niente. Era
`readonly`, che è una proprietà che si scopre solo provando a scriverci. E quando la nota non c'era,
il riquadro vuoto era tutto quello che diceva «qui non hai scritto niente»: un terzo di schermo per
un'informazione che non serve.

Adesso, a seduta finita: se una nota c'è si legge come testo, con la stessa etichetta di prima; se
non c'è non si disegna niente. È la scelta già presa per la nota del singolo esercizio — quelle
scritte restano leggibili, perché sono nel database e le legge anche il coach.

L'etichetta porta `.microlbl` e non solo una classe nuova: sopra al campo è una `<label>`, e in
questa applicazione le `<label>` sono maiuscole condensate. Un `<span>` quella regola non la prende,
e la stessa riga avrebbe cambiato aspetto passando dalla seduta in corso a quella finita.

`TheNoteOfAFinishedSessionTest` **rende** il tracker invece di leggerlo: quello che si vuole sapere è
cosa arriva nella pagina, e un `th:unless` letto nel sorgente non lo dice — una condizione sbagliata
renderebbe comunque il campo, e il template continuerebbe a contenere la riga giusta.

### La colonna della nota resta, il modo di scriverci no

Domanda arrivata guardando la schermata: *"prima sotto ogni esercizio c'era un campo note con un
«chiedi a Hybrx», l'hai tolto? E se l'hai tolto hai tolto anche la colonna associata?"*

Il campo sì (voce 92, su richiesta); la colonna no, e deliberatamente. `workout_exercise_notes.note`
è piena di quello che è già stato scritto, si continua a leggere nello storico di una seduta finita,
e la leggono due prompt — quello del commento per esercizio e quello del riassunto della seduta.
Buttarla vorrebbe dire far sparire quello che l'atleta aveva detto, per giunta con una migrazione
che non si può disfare.

Il «chiedi al coach» per esercizio invece **c'è ancora**: compare solo quando qualcosa in
quell'esercizio è andato diversamente dal piano, perché su una serie eseguita alla lettera non c'è
niente da commentare e la chiamata si pagherebbe lo stesso.

Nel guardare è saltato fuori che `WorkoutExerciseLog.updateNote` non lo chiamava più nessuno —
l'endpoint e il metodo di servizio se n'erano andati con il campo. Tolto: un metodo che scrive una
colonna che nessuno scrive più è esattamente il pezzo che il prossimo ricollega per sbaglio.

### E la domanda di fine allenamento stava dove non la si vede

*"E a fine allenamento dove mi chiedi se tenere o meno l'esercizio?"*

Il cartello c'era, e funzionava: era in cima al tracker, **sopra a tutte le carte degli esercizi**.
Ma «Termina Allenamento» sta in coda alla pagina, e la risposta rimpiazza il tracker senza muovere
lo scorrimento — quindi si finisce l'allenamento e davanti resta il riepilogo del coach, con la
domanda fuori dallo schermo dietro a sei tabelle. Chiedere dove non si guarda è non chiedere.

Adesso sta sotto agli esercizi, appena sopra alla carta del riepilogo: dove si è quando si finisce.
E la prova **rende** il tracker invece di leggerlo — gli esercizi arrivano da un ciclo, quindi la
posizione di un blocco nel sorgente non è la sua posizione nella pagina.

Nel guardarla si è vista anche la stessa trappola di due giorni fa: la riga era una `<label>` che
avvolgeva casella, nome e conteggio, e il nome prendeva la regola globale delle etichette —
condensata, maiuscola, spaziata. «Prova» si leggeva PROVA, come un'insegna invece che come il nome
di una cosa. Casella e `<label for>` affiancate, e il quadratino ha preso il colore
dell'applicazione invece dell'azzurro del sistema.

### La nota dell'esercizio è tornata, perché la colonna era rimasta

*"Se adibisce la colonna per le note esercizio ci deve essere anche il campo a front-end."*

Giusto, ed è la conseguenza di quello che era scritto due paragrafi sopra. Il campo era stato tolto
su richiesta (voce 92); la colonna no, perché le note già scritte si leggono nello storico e
finiscono in due prompt del coach. Ma allora la funzione è metà: l'atleta vede una nota vecchia
sotto a un esercizio e non ne può scrivere una nuova, e nessuna schermata gli spiega perché.

Delle due strade — buttare la colonna o rimettere il campo — la seconda, perché la colonna serve
davvero a qualcosa che si vede: è quella nota che fa dire al coach *"la spalla destra ti dava
fastidio"* la settimana dopo.

Il campo è quello di prima, con il comportamento che intanto ha preso la nota della seduta: si salva
uscendo dal campo, e il bottone «Salva nota» resta visibile — una nota si scrive, si rilegge e si
corregge stando dentro al campo, e lì l'unico modo di sapere che è al sicuro sarebbe uscirne.

**Sta accanto al modulo delle serie, mai dentro.** È la trappola che su questa schermata è già
costata una sessione: un `<form>` dentro a un altro non è HTML valido, il browser butta via quello
interno in silenzio e quello che viene dopo resta attaccato a ciò che avanza — con il bottone
«rimuovi esercizio» premere «rimuovi» finiva per *salvare*. `TheNoteSitsBesideTheSetsTest` rende la
carta e guarda dove cade la chiusura del modulo delle serie, perché nel sorgente i due moduli si
leggono bene uguale e niente va in rosso quando la forma è sbagliata.

La serie aggiunta a metà allenamento resta tolta: quella non aveva una colonna orfana dietro, aveva
una regola — la seduta esegue quello che la scheda dice.

### Il salvataggio della nota, e il coach che era sparito sotto l'esercizio

Tre cose in un giro solo, tutte sulla carta dell'esercizio.

**Il bottone «Salva nota» se n'è andato.** *"Non mi piace il bottone salva nota, e poi deve stare a
destra."* Tre varianti rese e guardate — la parola «salva» in accento sulla riga dell'etichetta, il
bottone tolto del tutto, una pillola piccola in basso a destra — e la scelta è la seconda. La nota
si salva uscendo dal campo, come ogni altro valore di questa schermata, e a dirlo è l'avviso che
compare in cima alla pagina: *"già esce nota salvata come toast, mantieni quello"*. Il bottone
resta nel markup con `data-autosave-fallback` e lo nasconde lo script, mai il foglio di stile:
senza JavaScript non c'è nemmeno il salvataggio automatico, e un campo senza via d'uscita è una
nota buttata via in silenzio.

**E il toast adesso è una frase, non un'insegna.** *"I testi del toast non devono essere
[maiuscoli], ma solo la prima lettera."* I tre avvisi a comparsa condividono un disegno solo, ma
`.note-saved` portava da una regola più in su il condensato tutto maiuscolo — NOTA SALVATA — mentre
gli altri due erano scritti in tondo: lo stesso avviso cambiava voce a seconda di chi lo mandava.
Il tondo è scritto adesso nella regola condivisa e non lasciato all'assenza di una dichiarazione,
perché l'assenza è precisamente ciò che non aveva funzionato; la regola vecchia, tutta riscritta
da quella condivisa tranne quelle due righe, è sparita.

**«Chiedi al coach» è tornato sotto ogni esercizio.** *"Perché hai tolto chiedi a Hybrx sotto
l'esercizio? Rimettilo."* Non era stato tolto: compariva solo dove qualcosa si era scostato dal
piano, e il servizio rifiutava la chiamata negli altri casi. Su una scheda eseguita alla lettera —
il caso normale — sotto la tabella non c'era niente, che dall'altra parte dello schermo è
indistinguibile da un comando sparito.

La condizione era difendibile e sbagliata lo stesso: nasceva per non spendere una chiamata dove
«non c'è niente da commentare», ma chi preme non sta chiedendo cosa è cambiato — chiede se andava
bene così, se il carico è giusto, se la prossima volta si sale. Il piano rispettato è una risposta.
Quante chiamate si pagano lo decide `AiBudgetGuard`, che è il posto in cui quella domanda si decide,
e non una condizione sparsa in due classi. Se ne vanno il rifiuto `gym.error.noDeviation`, la sua
chiave in tutte e due le lingue e il record che portava in giro il «c'è uno scostamento».

**La nota di un esercizio finito ha ripreso la sua etichetta.** *"C'è un testo sotto le due serie,
se quella è la nota deve essere formata meglio, con etichetta NOTA che deve avere un leggero
margine superiore."* Era una riga di testo grigio appiccicata sotto all'ultima serie, senza niente
che dicesse cosa fosse. Adesso è la stessa forma della nota della seduta — micro-etichetta sopra,
testo sotto, aria a staccarla dalla tabella — e le due cose si assomigliano perché sono la stessa
cosa a due scale.

### Aggiungere un esercizio è un gesto solo, in tutte e due le schermate

*"La funzionalità aggiungi un esercizio deve funzionare come aggiungi un esercizio quando stai
creando la scheda, identico."*

Nel tracker c'era un modulo da compilare prima — nome, una riga di serie che si moltiplicava col
«+», un invio — mentre sulla scheda lo stesso comando crea la carta e basta: «Nuovo esercizio» con
dentro una serie vuota, aperta, da correggere dove si corregge tutto il resto (voce 92). Due posti
in cui si scrive un esercizio, diversi fra loro, erano due cose da imparare per fare la stessa cosa
— e quella del costruttore la si impara comunque, perché è da lì che passano tutte le schede.

Adesso è lo stesso bottone, con le stesse classi e non con una copia che gli assomiglia: se il
comando del costruttore cambia disegno, cambia anche questo. Il nome della carta nuova viene da una
costante sola (`TrainingPlanService.NEW_EXERCISE_NAME`), perché due costanti con lo stesso testo
restano uguali solo finché nessuno tocca la prima. E lo scorrimento che va a vedere dov'è finita la
carta è lo stesso pezzo di JavaScript: adesso il segno che lascia sul documento porta con sé *dove*
guardare, invece di avere il selettore del costruttore scritto dentro.

Se ne vanno il modulo, lo stampo delle righe, il pezzo di script che le clonava, tre parametri del
controller, il frammento `addedSetFields`, `SetFields.inParallel`, due chiavi e quattro regole di
foglio di stile.

### Il foglio «Modifica scheda» è una bozza, e chiuderlo la butta via

*"Quando chiudo la modale e la riapro devo perdere le modifiche fatte se non ho premuto aggiorna
scheda."*

Il costruttore vive nel DOM: una serie aggiunta col «+», un esercizio tolto, un numero riscritto non
sono nel database finché non si preme «Aggiorna la scheda». E il `<dialog>` non viene ridisegnato
quando si riapre — è lo stesso markup di prima — quindi si riapriva esattamente com'era: con addosso
modifiche che la scheda non ha, e nessun modo di distinguerle da quelle salvate. Il caso peggiore è
silenzioso: si chiude per annullare, si riapre, si legge quello che si era scritto e lo si crede
salvato.

Si ricarica il costruttore dal server invece di rimettere a posto i campi: `form.reset()` riporta i
valori ma non toglie le righe aggiunte col «+» né rimette quelle cancellate, che sono modifiche
esattamente quanto le altre. Il server è l'unico posto che sa com'è la scheda.

Sull'evento `close` e non sul bottone, perché il foglio si chiude anche con Escape — una bozza
buttata via solo premendo la X sarebbe una regola vera per una strada su tre — e in fase di
**cattura**, perché `close` non rimbalza. Verificato in Chromium sulle due strade.

### «Palestra» e la cartolina, allineate al tag HYBRX

*"Palestra e condividi deve essere allineato al tag Hybrx."*

I due segni di destra — da dove arriva la seduta, e il comando che la elimina — erano impilati in
una colonna dentro alla riga del titolo. La colonna è alta quanto due pillole, la riga si adegua, e
la riga centra i suoi figli: il nome della disciplina e la cartolina finivano a metà strada fra i
due segni, cioè allineati a niente. Misurato prima di toccare: centro del titolo a 94,4, centro del
badge a 79,2.

Sulla riga resta il badge, che è una pillola alta quanto il titolo, e l'elimina va sotto. Adesso i
tre centri coincidono (84,0), e coincidono perché sono messi così — non per uno scostamento scritto
a mano, che sarebbe da ricalcolare il giorno che il titolo o la pillola cambiano corpo.

### Ogni riga dello storico porta la sua disciplina

*"Fagli mettere queste icone nello storico, al posto di queste"* — con accanto la scarpa, il
bilanciere e le due impronte, e cerchiata in rosso la linea di battito che stava su ogni riga. Poi:
*"per ogni attività usa l'icona appropriata, non solo quelle 3"*.

Lo storico disegnava due segni in tutto: il bilanciere per la palestra e una linea di battito per
tutto il resto. Quindi una corsa, una camminata, una nuotata e una pedalata si distinguevano solo
leggendo la parola accanto — che è il lavoro che un'icona dovrebbe togliere, in una lista che si
scorre.

Le sagome c'erano già: sono quelle di dove le discipline si scelgono e si pianificano. Mancava la
**bicicletta**, ed era l'unica disciplina dichiarabile senza — tanto che `SportIconsExistTest`
aveva un'asserzione scritta apposta per fallire il giorno in cui qualcuno l'avesse disegnata. È
fallita oggi, ed è stata sostituita da quella generale: ogni disciplina dichiarabile ha la sua.

**La bicicletta è a contorno, unica della famiglia**, e con una ragione. Le altre sono sagome
ricalcate da un'immagine; qui non c'era niente da ricalcare, e disegnare a mano i numeri di un
`<path>` guardando una figura in questo progetto ha già prodotto due volte una macchia — un manubrio
che veniva un papillon, una scarpa che veniva un grumo. Quello che si può disegnare senza guardare è
la geometria: due cerchi esatti e cinque segmenti dritti, che è esattamente ciò di cui è fatta una
bicicletta vista di lato. Resa e guardata a 17, 24, 48 e 96 pixel prima di entrare nel file. E a
diciassette pixel una bici piena diventa un ovale scuro: sono le ruote vuote a dire che è una bici.

**«Allenamento» e «altro» tengono la linea di battito**, e non è una mancanza: sono le due voci che
non nominano nessuna disciplina, e un'icona specifica lì sarebbe una disciplina inventata per
riempire un posto.

**Un elenco solo, e sta sulla disciplina.** «Avere una sagoma» era scritto in `DashboardSummary`,
per la legenda del volume; lo storico ne avrebbe fatto una seconda copia. Adesso è
`SportType.hasSilhouette`, che le due schermate leggono — due elenchi della stessa cosa restano
uguali solo finché nessuno tocca il primo. E la palestra prende il bilanciere da tutte e due le
parti: una seduta tracciata qui non ha una disciplina scritta in riga (`sport` è null per
costruzione), un allenamento di forza importato dall'orologio sì, e sono la stessa cosa fatta.

### Trend carichi: la serie più pesante di ogni seduta, in curva

*"Aggiungi per ogni esercizio una voce «trend carichi» che apre un grafico con l'andamento dei
carichi nelle sedute, per vedere incrementi nel tempo."*

**Cosa ci va dentro** l'ha deciso la domanda successiva: *"ma se il 20 settembre ho fatto 3 serie di
panca piana con pesi diversi cosa metti nel trend? La serie con peso più alto?"*. Sì — e con le sue
ripetizioni accanto. Le tre strade erano:

| | cosa dice | perché no |
|---|---|---|
| serie più pesante | il numero che l'atleta cita | da sola, 70×3 dopo 65×8 sembra progresso |
| volume (kg × rip) | il lavoro totale | sale con una seduta lunga leggera: è un'altra domanda |
| massimale stimato | mette 60×10 e 70×5 sulla stessa scala | è un numero **calcolato**, non fatto |

Vince la prima, perché ogni cifra mostrata qui è una cifra misurata. Le ripetizioni sono il rimedio
al suo difetto: stanno nell'elenco sotto al grafico, e sono ciò che impedisce alla curva di
raccontare una salita che non c'è stata.

Due conseguenze della stessa regola: contano **solo le serie spuntate** — i campi nascono
precompilati dal piano, quindi leggerli tutti vorrebbe dire disegnare sedute perfette mai eseguite —
e una seduta in cui quell'esercizio non c'era viene saltata invece di valere zero.

**Lo stesso esercizio fra due sedute è la voce della scheda** (`plan_exercise_id`), che è già la
regola con cui la progressione dei carichi decide se è ora di salire. Un esercizio aggiunto in
palestra non ha un prima con cui confrontarsi, e infatti non mostra niente.

**Due letture e non una per carta.** La miniatura sta sulla riga del nome di ogni esercizio: farla
con una lettura per esercizio è la forma che arriva in produzione e muore all'ottava carta. Il
massimo per (esercizio, seduta) lo fa il database in un `GROUP BY` solo, con una finestra; il foglio
aperto legge il dettaglio di un esercizio solo, dove le ripetizioni servono davvero.

**Dove si apre.** Tre posizioni rese e guardate — la miniatura stessa come comando, una voce sotto
le serie, un bottone in fondo — e la scelta è la voce: parola a sinistra, freccia a destra, una riga
di separazione sopra, cioè il posto in cui si guarda quando si è finito di segnare. È un
`type="button"` **fuori** dal modulo delle serie: dentro sarebbe un invio, ed è la trappola che su
questa carta è già costata una sessione.

**La curva.** *"Tutti i grafici periodizzati in app devono avere andamento tangenziale curvo, non a
linee rette."* `SmoothPath` è una cubica di Hermite monotona (Fritsch–Carlson) e non una spline
qualunque: una Catmull-Rom passa per i punti ma fra 60 kg e 62,5 kg disegna una gobba a 63 — un
carico che l'atleta non ha mai sollevato. Su un grafico di carichi non è un vezzo di disegno, è una
cifra falsa. `SmoothPathTest` campiona ogni tratto e verifica che resti dentro ai due valori che
collega. Il grafico del peso e quello del check-up sono ancora a segmenti: stessa classe, prossimo
passo.

**E l'asse porta i carichi veri**, non gli estremi della scala: la scala ha un margine sopra e sotto
per non schiacciare la linea contro il bordo, e scriverlo sull'asse dava «71» e «59» accanto a una
serie fatta di 60 e 70.

### E anche il peso e il check-up sono curve

*"Sì, fai anche gli altri grafici."* I due grafici periodizzati che restavano — l'andamento del peso
e le cinque serie del check-up — erano `<polyline>`: segmenti dritti con un angolo su ogni punto.
Adesso sono `<path>` con la stessa `SmoothPath` del trend carichi, quindi i tre grafici
dell'applicazione si disegnano tutti nello stesso modo e con lo stesso codice.

Tre cose che rendono innocuo il cambio, e che sarebbero state altrettanti difetti silenziosi:

- **`fill: none` c'era già** in tutte e due le regole. Un `<path>` senza riempimento dichiarato si
  riempie di nero fino a chiudere la figura: mezzo grafico pieno, e non un errore che qualcosa
  segnala.
- **`pathLength="100"` vale su un `<path>` come su una `<polyline>`**, quindi l'animazione del peso
  — la linea che si disegna quando il grafico entra nello schermo — continua a funzionare senza
  sapere quanto è lunga la curva.
- **Monotona anche qui**, e sul check-up si vede meglio che altrove: la scala va da 1 a 5, e una
  spline qualunque fra due risposte da 5 disegnerebbe una gobba a 5,3 — un valore che su quella
  scala non esiste proprio.

Le prove che leggevano una spezzata adesso leggono una curva, e quella che contava le coordinate
separate da virgola conta le cubiche: le virgole nel percorso non ci sono più, ed è un bene che
siano sparite anche da lì — una coordinata scritta con la virgola decimale italiana spezzava un
numero in due.

### Le tre colonne ci sono sempre, anche dove la scheda non dice niente

*"Se creo una scheda senza inserire kg, quando la seguo non posso inserire i carichi: sbaglio, devo
vedere semplicemente la input vuota. Questo vale per tutti i campi, anche nello storico."*

La colonna dei chili compariva solo dove un carico c'era già — previsto nella scheda, segnato in una
seduta, o su una riga aggiunta in palestra (`usesWeight()`). Su una scheda scritta senza chili non
ce n'era nessuno, quindi in palestra non c'era **modo** di scriverli: bisognava uscire, modificare
la scheda e rientrare, che è esattamente la cosa che il tracker esiste per evitare.

Il ragionamento di prima non era sbagliato — su un esercizio a corpo libero la scatola dei chili
resta vuota per tutte le serie, e un terzo della riga occupato da un campo che non si compila mai è
spazio buttato su uno schermo da telefono. Era **subordinato a un altro**: che un campo si possa
riempire. Un campo assente non è un campo vuoto, e una colonna che si nasconde da sola lo toglie
proprio a chi lo deve riempire per primo.

Sopra al campo resta il trattino dove la scheda non prevedeva niente — «qui non era previsto» è
un'informazione, e la regola era già quella. Nello storico le colonne sono le stesse tre, perché è
la stessa tabella letta due volte: una che c'è di là e non di qua le farebbe sembrare due tabelle.

Se ne vanno `usesWeight()` e la griglia stretta `.session-grid-plain`.

### La voce del trend c'è sempre, e il segno «sali di carico» è una freccia

**Il trend si vede anche quando non c'è ancora.** *"Non vedo dove posso espandere il trend"* — e non
c'era niente da vedere: la voce compariva solo con almeno due sedute con un carico segnato, e su una
scheda scritta senza chili non ce n'erano. Una funzione che non compare è indistinguibile da una che
non esiste. Adesso la voce c'è sempre e il foglio dice cosa manca: *"servono almeno due sedute con un
carico segnato: il grafico comincia da lì"*. La miniatura invece resta legata ai dati, perché una
curva tirata attraverso un punto solo racconterebbe una stabilità che nessuno ha misurato.

**E il segno del carico da alzare è un'icona disegnata.** Era 💪 con un «+»: l'unico pezzo della
schermata che cambia faccia da un telefono all'altro — gialla e tonda su Android, un'altra cosa su
iPhone — e che il colore dell'accento non lo prende, perché ce l'ha addosso. *"Cambia l'icona del
braccio muscolo."* Tre segni resi e guardati a 19 e a 64 pixel: la freccia, un grafico a barre e un
bilanciere con la freccia sopra. Vince la freccia, perché le barre a diciannove pixel si confondono
con la miniatura del trend che sta due centimetri più in là, e il bilanciere diventa un grumo.
Geometria e basta — un'asta e due segmenti — quindi nessun numero copiato a occhio da una figura.

Nello stesso giro: il passo consigliato adesso si scrive con la virgola dove si scrive la virgola.
La frase diceva *"il coach consiglia di salire di 2.5 kg"*, con il punto, in mezzo a una frase
italiana; il resto dell'applicazione — i carichi nelle scatole, il trend, il peso — la virgola la
mette già.

### Si sale di carico quando si chiudono le ripetizioni, non quando scade il tempo

*"E perché mi consiglia di aumentare? In base a cosa?"* — e la risposta ha fatto venire fuori che
la regola era debole.

Quella di prima leggeva **solo la cadenza degli aumenti passati**: se di solito sali ogni cinque
sedute e sono passate cinque sedute, ti consiglia di salire. Era nata da una frase registrata in
`LoadProgression` — *"nelle ultime 9 volte sono salito di carico in media ogni 5 volte, perciò
questa che è la decima deve consigliarmi di salire"* — attribuita all'atleta in una sessione di
settembre. Chiesto quando l'avesse detta, la risposta è stata un'altra domanda: *"c'è un modo
migliore?"*.

Sì, e la vecchia aveva tre buchi che si vedono solo guardando una seduta vera:

| | cosa succedeva |
|---|---|
| non guardava le ripetizioni | otto pulite e cinque sofferte, stesso carico: stessa seduta |
| non guardava se avevi finito | il carico è la serie più pesante spuntata, quindi 2 serie su 4 valevano quanto 4 su 4 |
| consigliava per scadenza | «è passato abbastanza tempo» non è «sei pronto», e un consiglio così si impara a ignorare |

**Adesso è doppia progressione**, che è il modo in cui si alza un carico in palestra: si sale quando
si sono chiuse **tutte le ripetizioni previste su tutte le serie previste** al carico attuale.
L'incremento resta quello dell'atleta — la mediana dei salti già fatti — perché quello la regola
vecchia lo calcolava bene.

**Con un veto dal check-up**: affaticamento o indolenzimento a 4 o 5 su 5, e nessun consiglio per
nessun esercizio. La soglia è 4 e non 5 di proposito: a cinque lo sai da te che non è giornata, ed è
a quattro che si carica un disco in più «perché lo dice l'applicazione». Un check-up assente non è
un veto: non sapere come sta l'atleta non è la stessa cosa che saperlo stanco, e trattenere per
assenza vorrebbe dire non consigliare mai a chi il check-up non lo compila.

**E nessun ripiego** — *"non tenere la regola di fallback"*. Dove la scheda non prevede le
ripetizioni non si consiglia niente: senza bersaglio scritto non si può dire di averlo centrato. Se
ne va con la cadenza anche lo sblocco dello stallo (stesso carico per quattro sedute): sotto questa
regola un carico fermo vuol dire che le ripetizioni non si chiudono, e consigliare lo stesso
sarebbe dire il contrario di quello che i numeri dicono.

Le ripetizioni sono testo libero — «8», «8-10», «max» — quindi il bersaglio è **il numero più alto**
scritto nel campo: la doppia progressione sale quando si chiude la cima della forbice. Dove non c'è
nessuna cifra non c'è niente da confrontare, e si resta fermi.

### Nei titoli va il numero, e la disciplina si accende del suo colore

Tre richieste dello stesso giro, tutte sul guardare più che sul calcolare.

**La miniatura esce dai titoli.** *"Il trend nei titoli deve avere solo il numero tipo 8,5 KG non la
riga gialla altrimenti i titoli lunghi vanno troppo a capo, questa regola vale ovunque."* La curva in
piccolo era larga ottantaquattro pixel e li toglieva al nome: su «Distensioni sopra la testa con
manubri» vuol dire due righe in più per un disegno che dice meno della cifra che ha accanto. Resta lo
scarto — `+7,5 kg` — e la curva resta nel foglio, che è dove la si guarda davvero. Scritto come regola
e non come modifica a una schermata: *"vale ovunque"*, quindi vale anche per il titolo della scheda in
lettura, che ha gli stessi nomi e lo stesso spazio.

**Il trend si apre anche da «modifica scheda».** *"Devo poter vedere il trend anche in modifica scheda
e storico."* Lo storico ce l'aveva già senza saperlo — una seduta passata si apre con la stessa
schermata dell'allenamento — mentre il costruttore no, ed è il posto dove si decide il carico della
prossima volta: è lì che sapere come è andata finora serve. Stesso foglio e stesso conto, perché a
identificare l'esercizio è la voce di scheda in tutti e due i casi; una seconda lettura scritta a
parte sarebbe una seconda risposta alla stessa domanda, libera di non essere d'accordo con la prima.
Il bottone sta **fuori da ogni modulo** e porta `type="button"`: qui dentro un bottone senza tipo è un
invio del costruttore, cioè premere «trend carichi» salverebbe la scheda.

**E la sagoma della disciplina è accesa del suo colore**, nello storico e sulla carta dell'ultima
sessione in home — *"anche qui devi usare icone in base alla disciplina e devono essere colorate"* —
dove fino a ieri c'era una linea di battito uguale per corsa, nuoto e camminata.

Il colore è il **terzo strato**: la sagoma dice quale disciplina è, la parola accanto la nomina, e il
colore arriva dopo. È questo che lo rende lecito, perché il controllo sulla palette non è pulito e non
lo si è fatto finta: sei tinte sullo stesso fondo passano la separazione fra tinte adiacenti e il
contrasto sul tema scuro, e **falliscono** la banda di luminosità e — su tutte le coppie, non solo le
adiacenti — la simulazione della deuteranopia, dove camminata e ciclismo distano 0,3. Chi non
distingue quelle due tinte legge comunque la sagoma e la parola, che è esattamente la ragione per cui
il colore può essere l'ultimo strato e non il primo.

Un dettaglio che non si vede nel diff: l'involucro colorato è uno `<span class="sport-ink">` con
dentro un `<th:block th:replace>`, e non un `th:replace` sullo span stesso. L'elemento che porta
`th:replace` **sparisce** e al suo posto arriva il frammento — quindi la classe e il `data-sport`
sarebbero spariti con lui, l'icona si sarebbe disegnata, il colore no, e niente sarebbe andato in
rosso. `TheDisciplineWearsItsColourTest` guarda proprio quello, oltre a chiedere che ogni disciplina
con una sagoma abbia un colore in tutti e due i temi: un colore dichiarato solo sul buio è una riga
che semplicemente non si accende.

Nello stesso giro, una prova rotta da un'aggiunta e non da un errore: `SharingAWorkoutTest` ritagliava
il blocco del tasto «condividi» fino al **primo** `</th:block>` del file, che da oggi è quello
dell'icona, venti righe più su. È la trappola già scritta in `CLAUDE.md` — *restringi il testo che
cerchi alla cosa di cui stai parlando* — e la chiusura adesso si cerca a partire dall'apertura.

### La creazione di una scheda perde un passo, e la scatola vuota dice perché

Due richieste sulla stessa schermata, tutte e due su quello che costa all'atleta e non su cosa
calcola il codice.

**I passi erano tre e adesso sono due.** *"Step due e tre li unirei insieme, inutile avere una
schermata intera solo per il titolo."* Il passo di mezzo chiedeva una riga di testo e aveva un suo
titolo, una sua spiegazione e due bottoni: tre tocchi per una cosa che sta in un campo. Il nome è
adesso il primo campo della schermata che fa la scheda, sopra agli esercizi — dove si vede mentre li
si scrive, invece che su una schermata che si è già lasciata. La spiegazione («scegli un nome che
riconoscerai subito nella lista») resta sotto al campo e piccola: è un suggerimento su cosa
scriverci, non l'argomento della pagina.

Tre cose si sono mosse insieme, e una l'ha trovata la suite: il numero dei passi lo conta lo script
dal markup (`lastStep`) e quindi si è adattato da sé, ma **le percentuali della barra di avanzamento
erano scritte a mano, una per tappa** — 33, 66, 100 — e nessuna delle tre si era accorta di niente.
`PlanCreateWizardTest` le teneva in pari con i passi ed è andata in rosso chiedendo le altre due, che
è esattamente il lavoro per cui era stata scritta.

**E sotto ogni esercizio c'è scritto che il carico può aspettare.** *"Reminder sotto ogni esercizio
prima di confermare scheda: «puoi inserire il carico ora oppure la prima volta che la esegui»."* La
scatola dei chili è vuota e non diceva perché: su una proposta di Hybrx è vuota **di proposito** —
nessuno sa quanto solleva questo atleta, ed è scritto anche nella riga sul costo — e su una scheda
scritta a mano è vuota perché il carico della prima volta spesso si scopre sotto il bilanciere. In
tutti e due i casi il campo vuoto si legge come una cosa lasciata a metà, e la scheda si conferma
con il dubbio di averla fatta male.

Sta **sotto le tre scatole, dentro la carta dell'esercizio**, e non in una riga sola in cima alla
pagina: la domanda nasce guardando la scatola dei chili, e un avviso che sta dodici esercizi più su
quando la si guarda è un avviso che non c'è. Ed è anche nello **stampo** che lo script clona, che è
la metà che si dimentica: senza, un esercizio aggiunto a mano sarebbe l'unico della scheda a non
averla, e la differenza non si vede finché non si preme «aggiungi esercizio».

### «Come fa a consigliare di aumentare 138 kg?»

Tre guasti nella stessa schermata, tutti e tre invisibili da dentro il codice e ovvi guardando uno
schermo.

**Il consiglio di salire non aveva nessun tetto.** Lo schermo diceva *"il coach consiglia di salire
di 138,5 kg qui, dalle tue volte precedenti"*, su distensioni sopra la testa con manubri, e la
domanda è arrivata nella forma giusta: *"in base a cosa sceglie il peso?"*.

Il passo era la mediana dei salti già fatti **e nient'altro**. Nessun limite, in nessun punto: se
due sedute dello stesso esercizio portavano carichi lontanissimi — un numero battuto male, una
prova, un attrezzo cambiato sotto lo stesso nome — quella distanza diventava «il passo abituale
dell'atleta» e ci restava, perché la mediana si ricalcola ogni volta sugli stessi dati. Una riga
sbagliata decideva tutte le volte successive.

Adesso ci sono due tetti e si applica il più stretto: **cinque chili**, che è il salto più grande
che un allenatore scriverebbe in una progressione lineare, e **un decimo del carico appena
sollevato**, perché cinque chili sono ragionevoli su cento e un quarto del bilanciere su venti. Il
minimo resta mezzo chilo, che è il disco più piccolo che esista. E un salto oltre il tetto **non
entra nella mediana**: contarlo sarebbe lasciare che l'errore si insegni da solo. Sui numeri
segnalati la regola nuova non risponde «5» ma **2,5**, il passo predefinito — perché da quella
storia non si può dedurre nessuna abitudine, ed è la risposta onesta.

**E il riquadro adesso dice di chi è la decisione.** *"Cosa importante: ci deve essere un disclaimer
che non ci prendiamo la responsabilità se ti fai male aumentando di peso."* Sta sotto i due bottoni
e dentro al riquadro, non in fondo alla pagina né in una pagina di condizioni: è il momento in cui
si sceglie se caricare, ed è l'unico posto in cui la frase cambia qualcosa. Dice due cose — da dove
viene il numero, e che la responsabilità resta dell'atleta — perché la prima è quella che fa
guardare il carico invece di premere.

**Il tasto «tieni il precedente» non esisteva.** *"E il tasto tieni il precedente non funziona."* Il
modulo postava a `/sessions/{id}/exercises/{id}/raise/decline`, e quel metodo nel controller **non
c'era**: c'erano il modello (`declineRaise`, che riporta giù ogni serie e cancella il segno) e il
servizio, completi e con la loro prova verde, e la porta no. La richiesta tornava 404, e HTMX su una
risposta che non è 2xx non scambia niente — nessun errore, nessun movimento, la pagina identica a
prima.

Nessuna prova poteva accorgersene, ed è la parte che conta: il servizio aveva la sua ed era verde,
il markup nominava l'indirizzo giusto, e i due non si incontravano da nessuna parte. Adesso c'è
quel posto — `EveryFormHasADoorTest` prende ogni `th:action` e ogni `th:hx-post` dei template, ne
riduce gli identificatori a un segnaposto, e pretende che qualcuno li riceva. Girata sul codice di
oggi ha trovato un solo indirizzo senza porta, `/logout`, che lo serve Spring Security ed è scritto
come eccezione dichiarata; rimettendo il guasto, lo vede.

È anche la regola dei doppioni vista dall'altro lato: `declineRaise` era codice morto che sembrava
vivo, perché una schermata lo nominava.

### Nei titoli non va niente, e al coach si scrive in una casella

Due richieste sulla stessa carta, tutte e due su cosa una riga di testo riesce a dire.

**Il trend esce dai titoli, e resta solo la voce.** *"Togli il numero di fianco ai titoli e lascia
solo trend, apribile e chiudibile, ovunque ci sia un riferimento all'esercizio: storico, modifica,
in esegui scheda."* Ci era già passata una miniatura della curva, tolta perché mandava a capo i nomi
lunghi; il solo numero al suo posto faceva **la stessa cosa** — «+138,5 KG» accanto a «Distensioni
sopra la testa con manubri» sta su due righe comunque. La lezione è che il problema non era la
larghezza del disegno: è che una riga di titolo ha una cosa sola da dire.

Quindi l'andamento sta tutto dietro alla voce in fondo alla carta, e la voce c'è in **tutte e tre**
le schermate dove un esercizio compare: la seduta (che è anche come si riapre una seduta dallo
storico), la scheda in lettura e il costruttore. «Ovunque ci sia un riferimento all'esercizio» è una
regola sul riferimento, non su una schermata, ed è scritta così anche nelle prove.

**E «chiedi al coach di questo allenamento» è diventato una casella.** *"Box di testo qua per far
capire che è un posto di interazione con coach (pure io non lo avevo capito)."* Era un collegamento
sottolineato in fondo alla pagina, cioè qualcosa che si legge come una nota a piè di pagina; e a
chiederlo è stata la stessa persona che l'aveva disegnato, che è il segno più chiaro possibile che
il disegno non diceva quello che faceva.

È la riga della home — `.box-chat-ask`, campo e freccia tonda — e non un secondo disegno: dove il
gesto è lo stesso, la forma è una sola. La domanda arriva già scritta e nomina la scheda, così
«com'è andato» ha qualcosa a cui riferirsi, e si può cancellare: restano parole dell'atleta, il suo
turno nella conversazione. Quello che un browser non può fare resta quello che non poteva prima —
scrivere il turno del *coach*, che si legge dai consigli salvati e mai dalla richiesta.

Il collegamento era un GET con la domanda nella query, quindi si arrivava in chat con le proprie
parole da inviare una seconda volta. Adesso è un POST a `/chat/ask` e la domanda parte davvero: un
GET non deve mai spendere una chiamata a pagamento, perché un prefetch, uno scanner o una scheda
ripristinata lo seguono da soli.

### I due comandi della seduta stanno sotto il pollice, e la barra smette di coprirli

*"È possibile secondo te bloccare questi due tasti sotto, appena sopra alla barra, in modo che anche
scorrendo rimangano sempre a vista?"* — con cerchiati «termina allenamento» ed «elimina questo
allenamento», e nel messaggio prima la fotografia della barra rapida appoggiata su una riga di serie:
*"la barra continua a bloccare"*.

Stavano in fondo alla carta delle note, cioè in fondo a una pagina che su una scheda da otto esercizi
è lunga quattro schermate: per chiudere la seduta si scorreva fino in fondo, passando davanti a tutto
quello che si era appena finito di fare. Adesso stanno dove stanno sempre, in una pillola fissa sopra
la barra rapida.

**È la forma di `.save-float`, non un disegno nuovo**, e i due numeri che contano vengono dalla stessa
misura: la posizione parte da `--bar-h` come la sorella, perché due oggetti nello stesso posto
calcolati in due modi prima o poi si sovrappongono. Nessun `transform` per posizionarla in verticale —
la regola della barra rapida vale identica: un elemento fisso trasformato viene riposizionato un
fotogramma in ritardo dai browser mobili, e si vede ballare.

**I due pesi sono diversi di proposito.** «Termina» prende la larghezza che resta, «elimina» solo la
sua, piccola e quieta. Due pastiglie uguali sotto al pollice per un'ora di allenamento vorrebbero dire
premere prima o poi quella sbagliata, e una delle due non si disfa: la conferma c'era già e resta. Per
la stessa ragione la barra **c'è solo a seduta aperta** — su un allenamento finito «termina» non ha
senso, e una barra fissa con dentro il solo «elimina» sarebbe una barra che esiste per eliminare.

**Sulla barra che copre**: un elemento fisso copre per definizione, e non c'è modo di renderlo falso
tenendolo fisso. Quello che si può garantire è che *tutto* si possa portare sopra di lui scorrendo, e
adesso è misurato invece che sperato: con la pagina scorsa fino in fondo l'ultimo contenuto finisce a
1485 e la pillola comincia a 1678, quindi nessuna riga resta sotto. La riserva si applica solo dove la
pillola c'è (`:has()`), e dove `:has()` non esiste la regola non si applica: il peggio che può
succedere è la pagina di ieri.

Due cose trovate misurando, e nessuna delle due si vedeva nel diff. La prima: «elimina questo
allenamento» dentro la pillola sfonda a destra, quindi lì la parola è «elimina» e il nome
dell'allenamento resta nella domanda di conferma — il comando è uno solo, un frammento con
l'etichetta come parametro, perché due moduli copiati restano uguali solo finché nessuno tocca il
primo. La seconda: «termina allenamento» vuole 185 px e sul telefono più stretto che esista ne ha 193,
quindi ci sta ovunque senza un caso particolare da scrivere.

E un errore fermato dalla suite: la barra era stata scritta **accanto** al frammento del tracker
invece che dentro. `th:fragment` rende quell'elemento e nient'altro — la barra non sarebbe mai
arrivata nella risposta — e, peggio, quando la seduta finisce la risposta rimpiazza `#workout-tracker`
e la barra deve sparire con lui. Subito dopo, `FragmentPrecedenceTest` ha preso la seconda: `th:if` e
`th:replace` sullo stesso tag, dove l'inclusione vale 100 e la condizione 300, quindi il comando per
eliminare sarebbe comparso anche a seduta aperta, due volte. Sono le due trappole scritte in
`CLAUDE.md`, prese tutte e due nello stesso quarto d'ora dalle prove che esistono per loro.

### La remediation dell'audit di sicurezza, primo lotto

*"Sistema tutto quello che viene indicato nel report."* Il report è `docs/SECURITY-AUDIT-2026-09.md`,
tre giorni prima: due critici, quattro alti, tredici medi, dodici bassi, e dieci voci stimate «una
riga» che tre giorni dopo erano tutte ancora lì. Questo lotto chiude le dieci, più i bassi e i medi
che non richiedono una modifica di struttura. Quello che resta — il parser FIT in streaming, il
webhook, l'header `Forwarded`, i tetti atomici — è nel lotto dopo e in `docs/BACKLOG.md`.

**La decisione che non era tecnica: A-3, il nome dell'atleta verso OpenAI.** L'informativa promette
*«non gli mandiamo il tuo nome»*; il prompt lo mandava, nella stessa richiesta di peso, BMI, sesso e
note, cioè una cartella clinica sportiva con un nome sopra, a un responsabile fuori dal SEE. La
richiesta era *"allinea l'informativa al codice se non è un problema di GDPR"* — ed è un problema di
GDPR: il consenso ex art. 9.2.a è stato prestato sulle parole dell'informativa, e cambiare ciò che si
trasferisce sotto quel consenso vuol dire richiederlo a tutti, come promette il punto 12
dell'informativa stessa. Quindi il codice segue l'informativa: la riga `- Name:` non c'è più, il
javadoc che diceva «contains no identifiers» adesso è vero, e `CoachPromptTest` — che asseriva
`contains("Luca")` con un commento che chiamava il nome innocuo — pretende il contrario. Il coach
perde il vocativo. Nient'altro.

**C-1, la completion invisibile.** `SelfReportNotes` legge il testo libero per estrarne una nota e
registrava quella chiamata come *embedding*, fuori da ogni tetto, sull'argomento che «gira sempre
dietro a un atto già limitato». Falso per il check-up, che non aveva nessun limite: un ciclo su
`/check-in` era un ciclo sul provider, fino a quindici dollari l'ora senza che un contatore si
muovesse. Adesso prenota come ogni completion (`budget.reserve`), il check-up ha dodici salvataggi
l'ora per atleta, e `UncappedIsOnlyForEmbeddingsTest` tiene il prefisso «non contato» a dodici righe
da un `model.embed` e mai in un file che chiama `.prompt()`. **Il prezzo è accettato e va detto**: un
messaggio abbastanza lungo da essere letto costa due interazioni delle venticinque invece di una. Al
tetto si salta l'estrazione della nota, mai la risposta — gira dopo che l'atleta ha già la sua.

**M-1, il cookie che diceva di essere protetto.** Il javadoc dichiarava `SameSite=Lax` «tramite il
customiser», il customiser non esisteva, e il test intitolato *«the cookie is HttpOnly, Secure and
SameSite=Lax»* leggeva il sorgente cercando tre stringhe, nessuna delle quali era «SameSite». È la
trappola di `CLAUDE.md` nella sua forma peggiore — un controllo su un'assenza che fallisce in
apertura — e la correzione è la forma che il progetto già possedeva per gli altri due cookie:
`CookieFlagsTest` scrive il cookie in una risposta finta e rilegge l'attributo. Il test vecchio è
rinominato per quello che verifica davvero (il nome e l'interruttore Secure).

**M-2 e M-3, «every row that belongs to it».** Due tabelle non hanno una chiave esterna da cui
ereditare la cancellazione. `persistent_logins` è di Spring ed è chiavata sull'email come testo:
restavano l'indirizzo e le date di ultimo accesso per sempre, e — peggio — un telefono con ancora il
cookie poteva entrare in un account *nuovo* registrato con lo stesso indirizzo entro trenta giorni,
senza password. `provider_events` è chiavata sull'id Strava: restava un registro di quando quella
persona si era mossa, sotto un id pubblico, e Hybrx restava autorizzata su Strava. La cancellazione
adesso revoca i dispositivi (leggendo l'email finché la riga esiste) e scollega Strava per la stessa
strada del bottone; di notte si svuotano i dispositivi non usati da trenta giorni — la stessa
proprietà del cookie, che prima era una proprietà del solo cookie — e le ricevute PENDING di chi non
ha più una connessione.

**A-4, il client senza timeout.** Strava ne aveva due espliciti dal primo giorno; OpenAI nessuno,
perché Spring AI costruiva il suo sul `RestClient.Builder` di Boot, che non ne imposta. Una
connessione accettata e mai risposta teneva un permesso per sempre, e venti bastavano a spegnere ogni
funzione AI fino al riavvio. Un `RestClientCustomizer` con cinque secondi di connect e sessanta di
read — sessanta perché la risposta più lunga chiesta qui è la scheda alimentare a seimila token — e
`TheCoachDoesNotHangTest` legge i valori dalla fabbrica vera, non dal sorgente.

**M-4, le foto dei pasti nella corsia sbagliata.** La regola stava in un commento di `ChatService`
(*«una domanda con una foto è una chiamata con una foto, qualunque schermata l'abbia mandata»*), e un
commento raggiunge un servizio solo: `MealEstimateService` costruiva i `Media` e contava fra le
venticinque generiche. Cinquanta immagini al giorno per atleta invece di cinque, invisibili nel
registro. Stessa forma di `NoteAgeingTest`: `EveryPhotoTakesThePhotoLaneTest` pretende che chi
costruisce un `Media` chieda `photoAllowance` e registri con `PHOTO_PREFIX`.

**M-6, le foto sul disco.** Due default del runtime: Tomcat scrive ogni multipart in `java.io.tmpdir`
prima che il controller giri (soglia in memoria zero byte), e ImageIO copia lo stream intero in un
file temporaneo — l'originale dal telefono, EXIF e GPS compresi — prima del ricodifica che li toglie.
Non si alza la soglia (impegnerebbe l'heap prima dei controlli, che è ciò che il doppio passaggio di
`PhotoIntake` evita): lo spool va su tmpfs via `UPLOAD_TMP_DIR`, la directory la crea
`UploadHygieneConfig` all'avvio perché un tmpfs nasce vuoto, e ImageIO resta in memoria. **Una cosa
da guardare in produzione**: `/dev/shm` è 64 MB di default e la richiesta massima è 64 MB; è scritto
in `DEPLOYMENT.md` con il controllo da fare.

**M-10/M-11/B-12, la supply chain che esisteva solo in una frase.** `DEPLOYMENT.md` diceva che la
scansione CVE «deve restare parte della release review»: era stata tolta dalla CI ad agosto e mai
meccanizzata, e tre pin su quattro erano indietro, il quarto (Logback) mai scritto. Pin aggiornati,
Dependabot su Maven, Actions e Docker, `permissions: contents: read` e `persist-credentials: false`
nel workflow, `-C` sulle invocazioni Maven perché un checksum sbagliato fermi la build invece di
avvisare, `.dockerignore` per il giorno in cui qualcuno scriverà `COPY . .`. La riga di
`DEPLOYMENT.md` adesso descrive quello che il repository fa. **Deliberatamente non fatto**: le
immagini restano su tag e non su digest — riproducibilità contro patch JVM automatiche, e la seconda
vale di più finché nessuno guarda i digest; e Trivy non c'è, e lo SPEC ora lo dice.

**M-13, un `permitAll` che reggeva su una variabile.** La catena dell'actuator è corretta — un AND
fra «è un endpoint actuator» e «è arrivato sulla porta di management» — ma tutta la sua sicurezza
stava in `MANAGEMENT_SERVER_PORT ≠ PORT`, e mettere l'actuator sulla porta pubblica è la scorciatoia
naturale quando una piattaforma vuole l'health check lì. `ManagementPortGuard` rifiuta di avviarsi se
la porta manca o coincide, che è il momento in cui una variabile sbagliata costa poco.

**I bassi, uno per riga.** B-1: l'`eventId` di un blocco di preparazione passa da `events.view` con
l'atleta dentro alla query, e un id altrui vale come nessuno. B-2: la password si misura in byte,
come fa BCrypt — 72 caratteri accentati erano 90 byte e la password funzionava digitata a metà. B-3:
`emailHash` nel log è un SHA-256 salato per processo e troncato, non `String.hashCode()`. B-4:
l'handshake del webhook ha sessanta tentativi al minuto per sorgente. B-5: una chiave di cifratura
malformata tiene spento il bottone «collega», invece di far fallire l'atleta dopo il consenso. B-6: i
due guardiani dell'output non escapato vedono anche `th:utext='…'`, `data-th-utext` e `[(${…})]`.
B-7: la base URL di Strava deve essere https su un host di Strava, altrimenti il connettore è spento.
B-8: il `redirect_uri` viene da `app.public-base-url` quando c'è, come già faceva il registrar del
webhook. B-9: `DatabaseUserDetailsService` è anche un `UserDetailsPasswordService`, quindi la frase
«ri-hashati al prossimo accesso» descrive finalmente un meccanismo.

**Due prove hanno preso me.** `FragmentPrecedenceTest` e la regola sui `th:fragment` (registrate
nella sezione precedente) e, qui, `RememberMeTest.changingThePasswordRevokesDevices`: cercava
`removeUserTokens(` dall'inizio del file, e con la cancellazione dell'account che adesso lo chiama
prima nel file trovava quello e non diceva niente del cambio password. Ristretta al metodo — la
regola di sempre, *restringi il testo che cerchi alla cosa di cui stai parlando*.

**La regola che esce da tutto questo**, e che va in `CLAUDE.md` a fine remediation: **una proprietà
osservabile a runtime si verifica a runtime**. Tre dei finding (M-1, B-6, e il mock di
`ClientIpResolver` in A-2) sono la stessa cosa — un test che legge il sorgente per una proprietà che
esiste solo eseguendo — e in tutti e tre il progetto aveva già altrove la forma giusta.

### La remediation dell'audit di sicurezza, secondo lotto

Il seguito della sezione qui sopra: quello che non era «una riga», cioè i finding che chiedevano di
cambiare la forma di qualcosa. Il report è sempre `docs/SECURITY-AUDIT-2026-09.md`, e alla fine di
questo lotto restano aperti soltanto due punti, per motivi che non sono tecnici: la cifratura a
riposo, che dipende da una dichiarazione del fornitore, e la seconda istanza, che dipende dal
decidere di averne una. Sono in `docs/BACKLOG.md`.

**C-2, il tetto che non si poteva raggiungere.** Il parser `.fit` dichiarava «cap sui record letti
(500.000 sample)» e lo valutava *dopo* che l'SDK Garmin aveva materializzato tutti i record in heap.
Misurato invece che stimato — 172,8 byte per `ParsedSample`, contati su un dump vero — con
`-Xmx512m` servono 641 MB per arrivare alla riga che rifiuta: un `.fit` da circa 7 MB uccideva il
processo (`ExitOnOutOfMemoryError`), non il job, e su Railway un atleta con un orologio e una gara
lunga poteva far ripartire l'applicazione per tutti. **Un limite irraggiungibile non è un limite
prudente, è un limite che non c'è**, ed è la forma di difetto peggiore perché il codice lo dichiara.

Adesso la lettura è in streaming (`Decode` + `MesgBroadcaster` con i listener che contano mentre
arrivano) e il tetto è valutato al campione che lo supera: la lettura si interrompe lì. Il tetto
applicato è il minore fra quello configurato e quello che l'heap può permettersi — un quarto
dell'heap massimo diviso 192 byte — perché un numero scritto a mano in un file di proprietà non sa
con quanta memoria è stato avviato il processo. Il file in ingresso non supera i 4 MiB, che è il
secondo limite e quello che si vede per primo. `theReadStopsAtTheCap` lo verifica su un file vero,
non su un mock: la domanda era se l'interruzione da dentro un listener funzionasse davvero.

**E un job RUNNING interrotto non viene più ripreso.** Era il completamento necessario: la coda
rimetteva in lavorazione i job rimasti RUNNING dopo un riavvio, quindi il file che aveva ucciso il
processo lo uccideva di nuovo al riavvio successivo, per sempre. Adesso viene segnato `FAILED` con
*«Import was interrupted. Upload the file again if it should be retried.»* — l'atleta decide, non il
ciclo. `AJobThatKilledTheProcessIsNotRetriedTest`.

**A-1 e M-5, il webhook che credeva a quello che gli veniva detto.** Strava non firma i corpi dei
webhook. Il controller verificava l'id di sottoscrizione — che è un numero, non un segreto, e che
viaggia in chiaro in ogni evento — e su quella base soltanto eseguiva le due azioni irreversibili:
`delete` cancellava la nostra copia dell'attività, `authorized=false` dimenticava l'atleta. Chiunque
conoscesse l'id poteva chiedere di dimenticare chiunque.

La correzione non è una firma che il fornitore non offre: è **non fidarsi di un'affermazione
irreversibile senza verificarla alla fonte**. Gli eventi distruttivi vanno in coda come tutti gli
altri, e il poller li conferma con l'API usando il token dell'atleta: una cancellazione solo dopo un
404 sull'attività, una revoca solo quando il token davvero non funziona più (401/403, o il refresh
che viene rifiutato). Un evento che l'API non conferma viene ignorato e scritto sul log `SECURITY`,
che è il posto dove si vede qualcuno che ci prova. M-5 è la stessa porta dall'altro lato: il
limitatore sta **dopo** il controllo della sottoscrizione (prima avrebbe permesso a chiunque di
consumare il bucket di un atleta vero), è per sorgente e per `owner_id`, e un filtro rifiuta i corpi
oltre 8 KB prima che qualcuno li parsi.

**A-2, l'indirizzo del client come lo dice il client.** `ClientIpResolver` leggeva
`X-Forwarded-For` e prendeva il *primo* elemento, che è quello che scrive chi chiama. Sei tentativi
di login con sei header diversi sono sei atleti diversi per il limitatore: il throttle davanti a
BCrypt — il controllo che sta al posto di rendere l'hash più economico — si aggirava con una riga di
`curl`. Adesso l'header `Forwarded` (RFC 7239) viene nascosto del tutto e di `X-Forwarded-For` si
tiene **l'ultimo** salto, quello che il proxy di bordo ha aggiunto; `server.forward-headers-strategy`
è `none` perché la strategia del framework rifaceva il lavoro con la regola opposta.

Questo presuppone che il bordo aggiunga davvero l'indirizzo in coda, che è vero per Railway e non è
verificabile da qui: sta come passo di verifica in `DEPLOYMENT.md` §10, con la prova da fare
sull'istanza deployata. `TheClientIpCannotBeForgedTest` monta la catena di filtri vera e chiede sei
accessi falsificati: il sesto è un 429. Mockare il resolver avrebbe verificato il mock.

**M-7, contare e scrivere erano due passi.** Ogni tetto era leggi-confronta-scrivi con niente in
mezzo: venti richieste simultanee leggevano tutte «ventiquattro su venticinque» e scrivevano tutte.
Non serviva un attacco — due schede aperte, o il doppio tocco su un telefono lento — e nel registro
non si vedeva niente di strano, solo un atleta che quel giorno aveva fatto qualche chiamata in più.
Adesso ogni corsia ha la sua prenotazione (`reserve`, `reservePhoto`, `reserveAdvice`) che conta,
confronta e scrive sotto un lock per atleta; il controllo che i chiamanti facevano prima resta dov'è
perché serve al rifiuto veloce e al messaggio giusto, ma **non è più lui a decidere**.

Il lock è in-processo, e questa è una decisione, non una svista: il deploy documentato è a istanza
singola, come già lo sono i job notturni senza scheduler distribuito. Una seconda istanza vuole la
riga di quota nel database, ed è scritta in `docs/BACKLOG.md` accanto all'altra. Il test fa partire
venti prenotazioni simultanee su un registro simulato e pretende cinque: senza il lock diventa
rosso, provato togliendolo.

**M-8, una chiamata non è una chiamata.** Due cose, con la stessa radice. La prima: le specifiche
dicono «massimo cinque invocazioni di tool per turno» dall'inizio, e non lo imponeva nulla — Spring
AI ripete il giro finché il modello chiede strumenti, e ogni giro rimanda tutto il contesto più i
quarantadue schemi. La seconda: il `ChatResponse` finale porta l'uso dell'ultimo giro soltanto,
quindi il registro scriveva un quarto di quello che un turno con tre tool era costato — i turni più
cari erano quelli contati peggio, che è il modo migliore per non accorgersene.

`BoundedToolRounds` è un `ToolCallingManager` che avvolge quello del framework: conta i giri di un
turno, e al sesto risponde a ogni chiamata chiesta con «il budget di questo turno è finito, rispondi
con quello che hai» invece di eseguirla — il modello chiude, non si blocca. E somma l'uso di ogni
giro, che `ChatService` aggiunge alla riga del registro. Il turno è identificato da una chiave nel
`ToolContext`: una chiamata che non ce l'ha (le superfici che parlano al modello senza strumenti)
passa intatta, perché limitare a zero qualcosa che non fa giri l'avrebbe rotta in silenzio.

Sopra ci sta il quinto tetto: **il tetto della piattaforma contato in token**, dalla stessa somma
sul registro. Nasce spento, e anche quello è una decisione — il numero giusto dipende dai modelli in
uso e da quanto può essere la bolletta del mese, e un default indovinato qui o non fa niente o
rifiuta una produzione sana alle tre di notte. `DEPLOYMENT.md` dice come sceglierlo.

**M-9, quello che si poteva fare senza aggiornare.** CVE-2026-59318: in Spring AI 1.1 il gestore dei
tool ricade sul resolver globale, quindi una richiesta che non ha dichiarato strumenti può vederseli
eseguire lo stesso. Qui è raggiungibile davvero, perché `CoachClient.withoutTools()` è la strada di
chi legge materiale non fidato — la foto di una scheda, la foto di un pasto, il testo dell'atleta —
attraverso lo stesso modello che conosce il catalogo. La correzione OSS è Spring AI 2.0.1, che vuole
Boot 4: è la migrazione già prevista, non una patch.

L'attenuante c'era — quelle strade non passano `ToolContext`, quindi uno strumento dispacciato lì si
troverebbe senza atleta — **ma l'audit non l'aveva verificata metodo per metodo, ed era quella
verifica a decidere se il finding fosse Medio o Alto**: sarebbe bastato un solo tool che legge la
chiave assente come «nessun filtro». La verifica adesso è un test, e il contenimento è che non ci sia
niente da eseguire: tutti e ventuno i metodi del catalogo rifiutano un contesto senza atleta, prima
di toccare il servizio sotto. La regola sta al catalogo, che è la porta, e non in ventuno posti;
`EveryToolFailsClosedWithoutAnAthleteTest` chiama ognuno con una mappa vuota e con `null`, e va in
rosso se una guardia sparisce — provato togliendone una.

**B-10, il binario morto sotto un controllo di sicurezza.** `bucket4j-core` è stato ritirato alla
8.10.1 nell'aprile 2024. Nessuna advisory, ed è il punto: il giorno che ce ne fosse una non ci
sarebbe nessun posto dove andare, e quel barattolo sta davanti a BCrypt contro il brute force. Ora è
`bucket4j_jdk17-core` 8.20.0, stesso `groupId` ufficiale, stessi package, stesso codice chiamante.

**B-11, l'unica cosa che non si chiude scrivendo codice.** `docs/SPEC.md` dichiarava «cifratura at
rest a livello volume» come *unica* contromisura per i dati sanitari a riposo — che nel database
stanno tutti in chiaro. È una proprietà dell'infrastruttura del fornitore, non deducibile dalla
repository, e la sua documentazione pubblica non la afferma per volumi e database. Delle due strade
che l'audit indicava — ottenere la dichiarazione scritta e citarla, oppure correggere la riga — qui
si può fare solo la seconda, e va fatta: **una contromisura non verificata scritta come se lo fosse è
peggio di una casella vuota**, perché chi risponde a una domanda sulla privacy ci si appoggia. La
riga adesso dice che a riposo il database è in chiaro e che la cifratura di volume non è verificata;
torna a dire il contrario il giorno che esiste la dichiarazione da citarle accanto.

**La regola annunciata nella sezione precedente adesso è in `CLAUDE.md`**: una proprietà osservabile
a runtime si verifica a runtime. Questo lotto l'ha usata quattro volte (la catena dei filtri vera per
l'IP, il `.fit` vero per l'interruzione della lettura, la riflessione sul catalogo vero per i tool,
venti thread veri per il lock) e due volte ha fatto il passo in più che la rende una prova: **togliere
la correzione e guardare il test diventare rosso**. Un test che non è mai stato visto fallire è una
speranza.

## 2026-09-15 — Capacitor senza riscrivere le pagine: prima i passi, dietro un flag

La richiesta era «ma altrimenti dovrei riscrivere tutte le JSP?». Le pagine sono in realtà
Thymeleaf/HTMX: impacchettarle come file statici perderebbe sessione e rendering sul server.
Il contenitore pilota carica quindi un solo origin HTTPS con `server.url`. Capacitor descrive questa
opzione per live reload, non per produzione: accettiamo un compromesso esplicito da validare, non
una garanzia di pubblicabilità. Il server resta anche parte del confine di fiducia nativo: un XSS
sull'origin autorizzato potrebbe usare il bridge dopo il consenso OS. Non basta chiamarlo wrapper
per separare quei privilegi. L'origin è compilato nell'app, ogni metodo lo verifica, una navigazione
annulla le letture e i link HTTPS esterni passano al browser di sistema.

Il primo contratto nativo espone solo disponibilità e lettura dei passi. Il consenso è richiesto
con un gesto dell'utente; nessuna lettura all'avvio, nessun task in background, nessun permesso di
scrittura. Sette aggregati giornalieri bastano a provare il percorso completo senza importare
campioni, GPS o allenamenti. L'assenza di dati non diventa zero: HealthKit non consente di distinguere
il rifiuto del permesso di lettura da una raccolta vuota. Apple e Google rimangono fonti separate.

Identità e fuso vengono dal server. Un ticket di cinque minuti lega le finestre alla sessione e
all'account: cambiare account mentre il telefono legge non deve trasferire quei dati all'altro.
L'upload conserva sessione e CSRF esistenti; SQL parametrizzato e filtro utente in ogni query;
4 KiB anche per body chunked, sette righe, dodici richieste al minuto, batch upsert idempotente e
storico limitato a quattordici righe. Le importazioni si cancellano da Connessioni, dal reset o con
l'account. Non vengono inviate al coach e non entrano nel carico di allenamento. Nessun log dei
payload e nessuna cache persistente sul dispositivo.

`HEALTH_SYNC_ENABLED` nasce falso. Generare Android/iOS e passare i test JavaScript non equivale a
compilare o provare HealthKit/Health Connect: build Java/native in CI e dispositivi firmati sono
condizioni per attivare il pilota. Le dipendenze npm sono bloccate; l'override UUID corregge una
vulnerabilità transitiva del generatore Xcode e una prova verifica il formato usato dal generatore.
La mappatura dei controlli OWASP Top 10:2025 in `docs/MOBILE.md` indica anche le responsabilità
operative e i limiti: non dichiara una certificazione né tempi di risposta misurati.

L'OAuth esterno di Strava ha un cookie jar diverso dalla WebView: il ritorno tramite deep link non
è incluso e va risolto/verificato prima di promettere un flusso mobile completo. Gli allenamenti
restano alla fase successiva: l'attuale fusione Strava/FIT non basta per una terza provenienza.
Il codice viene consegnato sul branch di lavoro; merge e pubblicazione restano al proprietario.

## 2026-09-15 — Gli allenamenti appartengono al dominio, non al provider

La richiesta successiva al pilota è precisa: iOS e Android devono portare almeno i dati che oggi
arrivano da Strava, ma Strava in futuro potrà sparire, tornare o essere affiancato da altre fonti.
Il vecchio modello non reggeva questa direzione. `activities` conservava un'origine primaria e un
solo `merged_external_id`: una riga poteva ricordare al massimo due registrazioni, senza dire da
quale provider provenisse la seconda e senza conservare le metriche originali delle due. Staccare
una fonte non permetteva quindi di togliere solo i suoi dati né di ricostruire ciò che restava.

`activities` rimane la proiezione canonica. Dashboard, storico, record e coach continuano a leggere
una riga economica, senza join o filtri anti-duplicato in ogni query. Dietro di essa V88 aggiunge
`activity_sources`: una osservazione normalizzata completa per ogni provider, con tenant, attività,
identità esterna, applicazione originale, modifica del provider, qualità e sole metriche già usate
dal prodotto. Non viene conservato il payload grezzo del provider. L'identità esterna è unica per
`(user_id, provider, external_id)` e ogni query porta comunque `user_id`. Anche il vincolo esterno
è composto da `(user_id, activity_id)`: il database rifiuta quindi una osservazione che tenti di
collegare il tenant di un atleta all'attività di un altro, anche in presenza di un errore applicativo.
Gli istanti entrano nel JDBC come `Timestamp` espliciti: il driver PostgreSQL non inferisce il tipo
SQL di `java.time.Instant`. È solo un adattamento del protocollo di persistenza, non una conversione
di fuso; l'istante UTC rimane invariato.

Il merge continua a lasciare stabile la riga canonica, ma non scrive più nuovi valori in
`merged_external_id`: registra invece una fonte senza limite numerico. Orario e disciplina trovano
i candidati; distanza e durata, quando entrambe note, possono rifiutare una contraddizione. La
seconda registrazione ora completa anche potenza media, potenza massima e cadenza, che il vecchio
merge dimenticava. Se una fonte viene tolta, la proiezione viene ricostruita dalle osservazioni
rimaste in ordine qualità/data; se non ne rimane nessuna, l'attività viene eliminata.

Una ricostruzione pubblica `ActivityChangedEvent`, non l'evento di import o rimozione. Il primo
farebbe risultare completata un'altra seduta pianificata; il secondo scollegherebbe una seduta da
un'attività ancora presente. Cache e testi del coach diventano invece obsoleti, che è l'effetto
voluto.

La migrazione conserva `source`, `external_id` e `merged_external_id` su `activities` durante la
transizione. Le origini primarie storiche sono attribuibili e vengono copiate; un vecchio
`merged_external_id` non contiene il nome del provider e non viene inventato. Le letture restano
compatibili mentre Strava, FIT e scrittura manuale vengono portati progressivamente sul contratto
comune. La cancellazione e lo spostamento di una seduta in-app sono già instradati sul ciclo di vita
della sua osservazione: eliminare la seduta non cancella più per cascata una registrazione dello
stesso workout arrivata da un orologio, e correggerne la data non sovrascrive l'orario canonico di
un'altra fonte. I workout HealthKit/Health Connect non sono ancora attivi in questa prima fase.

## 2026-09-15 — «Account in attesa» richiede anche la password giusta

Il test del nuovo endpoint ha fatto rieseguire tutta l'autenticazione e ha smentito un commento
nel punto più delicato: diceva che `DisabledException` arrivava dopo aver indovinato la password.
Spring esegue invece i controlli preliminari dell'account prima del confronto della credenziale.
Per un indirizzo `PENDING`, password giusta e password sbagliata finivano entrambe su
`/login?pending`; bastava quindi provare un indirizzo per sapere se era registrato.

Resta utile spiegare lo stato a un beta tester che conosce la propria password, ma non è un motivo
per aprire l'enumerazione. Solo nel ramo `DisabledException` il failure handler ricarica l'utente e
fa il confronto con il `PasswordEncoder`: se corrisponde mostra «in attesa», altrimenti usa lo
stesso errore generico di indirizzo inesistente e password errata. Qualunque errore nel secondo
controllo fallisce chiuso sul messaggio generico e non registra credenziali. Il throttling resta
prima dell'autenticazione, quindi il confronto BCrypt aggiuntivo non aggira il limite dei tentativi.

## 2026-09-15 — Il server accetta workout nativi solo come riepiloghi bounded e dietro un secondo flag

Il primo bridge provava soltanto sette aggregati di passi; aprire direttamente lo stesso canale agli
allenamenti avrebbe confuso due livelli di rischio e reso l'attivazione dei passi equivalente a
quella dei workout. `HEALTH_WORKOUTS_ENABLED` nasce quindi falso e si somma a
`HEALTH_SYNC_ENABLED`: anche con il pilota passi attivo, endpoint e body workout ricevono 404 finché
il secondo flag non viene acceso esplicitamente.

Il contratto usa una finestra foreground di 30 giorni emessa dal server e legata per cinque minuti
a sessione e utente. Accetta al massimo 100 workout e 64 KiB per richiesta. Non accetta campioni,
tracce GPS, token, user id o training load dal client: solo identità del record, applicazione
origine, orari e le stesse misure riassuntive che il prodotto consuma già da Strava. Numeri fuori
range, coercizioni da stringa/decimale, duplicati nel batch, intervalli esterni al ticket e metriche
contraddittorie fanno fallire l'intero batch.

`HealthWorkoutService` è l'adapter Apple/Google verso `NewActivity`, lo stesso confine già usato da
FIT e Strava. Il server normalizza lo sport, deriva passo e TRIMP dal profilo e converte la cadenza
di corsa/cammino da passi completi al valore per gamba conservato oggi per compatibilità con Strava.
Titolo e applicazione origine sono limitati e ripuliti; il payload grezzo non viene conservato.
Replay e cancellazione usano l'identità `(user_id, provider, external_id)` di `activity_sources`.

Questa fase non legge ancora un workout dal telefono e non espone consenso UI: costruisce e prova il
confine server chiuso. Permessi nativi, mapping delle API, cursori incrementali e prove su dispositivi
firmati restano condizioni per accendere il secondo flag.

## 2026-09-19 — I reader nativi importano riepiloghi, non una seconda telemetria

Il contratto server chiuso ora ha i due adapter di dispositivo e una UI separata dai passi.
`readWorkouts` parte solo dopo la spunta e il pulsante dedicati; usa la finestra assoluta di 30 giorni
firmata dal server e restituisce al massimo 100 sessioni. Il flag workout resta distinto e falso per
default: avere compilato il reader non sostituisce firma, dichiarazioni store e prove con permessi
reali. Cancellare i passi e cancellare i workout sono inoltre due gesti diversi, perché i secondi
entrano nel carico, nella dashboard e nel coach come ogni altra attività.

Il bridge trasporta solo record ID, applicazione origine, orari, sport e aggregati già compresi dal
dominio: durata attiva, distanza, frequenza media/massima, potenza media/massima, cadenza, dislivello
e calorie quando esistono. Non richiede il permesso route e non invia coordinate o campioni grezzi.
Su HealthKit una query limitata legge i workout e, da iOS 16, le statistiche associate al workout;
su iOS 15 restano i totali distanza/calorie del record. Su Health Connect una query limitata legge
le sessioni e una aggregazione multi-metrica per sessione, filtrata per la sua data origin. Permessi
metrici negati producono campi assenti, mai zeri inventati.

Il browser tratta anche il risultato del codice nativo come input non fidato: ricontrolla versione,
provider, identità, unicità, finestra, tipi, range e contraddizioni e copia solo i campi conosciuti;
il server ripete comunque tutti i controlli, conserva tenant e ticket dalla sessione e limita il body
a 64 KiB. Una sola lettura può essere pendente, la navigazione la annulla, Android applica 90 secondi
al lavoro e il bridge 120. Nessun payload o ticket viene registrato o persistito sul telefono.

Per il pilota non introduciamo un cursore nativo: rileggere una finestra piccola è più semplice da
correggere e resta idempotente su `(user_id, provider, external_id)`. È una scelta bounded, non una
promessa di latenza: Android può eseguire fino a 100 aggregazioni multi-metrica. La proiezione
canonica evita che questo costo si propaghi alle letture normali; misure su dispositivi firmati sono
il gate prima di aumentare la finestra o attivare il flag in produzione.

## 2026-09-19 — OAuth Strava torna alla sessione, non si trasferisce al browser

Il login Strava non può restare nella WebView: l'autenticazione Google non funziona negli embedded
user agent e il browser esterno non condivide il cookie della sessione Hybrx. Aprire direttamente
`/connections/strava/connect` fuori dall'app creerebbe quindi lo `state` nella sessione sbagliata.
Il nuovo percorso crea l'autorizzazione dentro la WebView con un POST autenticato e protetto da CSRF,
restituisce una sola URL `no-store` e solo allora apre il browser di sistema. Nessun client secret,
token o authorization code entra nella configurazione nativa.

Il ritorno usa `hybrx://<host>/connections/strava/callback`. Il codice browser non usa quella URL
come destinazione: ne limita dimensione, schema, host e path esatti, rifiuta parametri sconosciuti o
duplicati, copia solo `code`, `scope`, `error` e `state` e ricostruisce una callback HTTPS sotto
l'origin compilato. Android restringe anche l'intent filter a host e path; iOS può registrare solo lo
schema. Il server decide comunque: confronto costante dello `state`, scope completo prima di salvare
token e consumo monouso solo dopo una corrispondenza. Un deep link forgiato non può più cancellare lo
`state` di un'autorizzazione vera.

Lo schema personalizzato può essere intercettato da un'altra app. Lo `state` legato alla sessione
impedisce di collegare l'account sbagliato, ma non impedisce un diniego di servizio sul singolo
tentativo. Universal Links/App Links verificati richiedono domini di associazione e identità di firma
finali; restano un hardening di release insieme alle prove cold/warm start. Il link HTTPS ordinario
resta il fallback per il browser, così la funzione mobile non cambia il flusso web esistente.

## 2026-09-20 — L’APK pilota punta a un solo origin e resta distinto dalla release store

L’artefatto Android di prova viene compilato in CI con l’origin esatto
`https://www.hybrx.it`, HTTPS obbligatorio, navigazioni aggiuntive vuote, contenuto misto e debug
WebView disattivati. Il manifest registra un solo callback
`hybrx://www.hybrx.it/connections/strava/callback`: la rigenerazione rimuove prima qualunque
callback prodotto da una build precedente, così cambiare ambiente non accumula host autorizzati.
Una prova legge la configurazione generata e verifica sia l’host sia l’unicità dello schema.

GitHub Actions conserva per quattordici giorni l’APK debug prodotto dalla stessa compilazione che
esegue audit npm, test, lint e build nativa. È un pacchetto installabile per collaudo, non una
release distribuibile sul Play Store: usa la firma debug del runner, non offre aggiornamenti
affidabili tra build e non sostituisce AAB, chiave di firma permanente, Play App Signing, scheda
privacy e revisione store. Le modifiche alle pagine server diventano visibili senza un nuovo APK;
un nuovo APK resta necessario quando cambiano plugin, permessi, configurazione Capacitor o codice
nativo.

## 2026-09-21 — Il pilota mobile rimesso in piedi: dove abita, chi ha acconsentito, chi firma

Il branch `feature/capacitor-health-sync` doveva essere portato a «production ready, senza falle di
sicurezza, pronto per gli store». Il lavoro che c'era sopra era buono. Lo stato del branch no.

**Prima i file rotti, perché erano la cosa più cara.** `docs/DECISIONS.md` non era più testo: 300 KB
di dati binari, che decodificati sono il testo originale shiftato di sei bit e troncato a metà — 928
righe illeggibili al posto di 9391. `application.properties` era una copia vecchia di un mese:
tornavano i default su `localhost` per `DB_URL`, `DB_USER` e `DB_PASSWORD`, tolti il 17 settembre
perché fanno partire il profilo sbagliato contro il Postgres del portatile, e sparivano
`app.ai.insight-cron` e `app.slow-request-ms`, che il codice legge **senza default**: l'applicazione
partiva solo dove quelle variabili d'ambiente esistono già, cioè su Railway e da nessuna altra parte.
`DEPLOYMENT.md`, `docs/SPEC.md` e `README.md` avevano perso contenuto nello stesso modo, e la guida
di deploy si era ripresa la sezione VPS/compose cancellata a settembre.

Nessuno dei tre è stato «riparato»: sono stati ripresi da `main` e sopra ci sono state rimesse le
parti del pilota. La lezione che vale la pena scrivere è sulla forma del danno, non sul rimedio: **un
merge che perde contenuto non fallisce**, e un file che diventa illeggibile non rompe nessun test
finché nessuno lo apre. Il branch era anche indietro di 49 commit, cioè senza tutta la remediation di
sicurezza di settembre; il merge è stato fatto prima di qualunque altra cosa.

**«Disponibile nell'app».** Chiesto così: *"mi interessa che se sto usando l'app dal sito le sezioni
che richiedono app nativa mi dicano disponibile in app"*. La carta salute mostrava titolo,
introduzione e una riga di stato, e i comandi comparivano solo se uno script trovava il bridge: da un
browser restava una sezione che non faceva niente e non diceva perché. Adesso la decisione è del
server — `NativeAppAdvice` legge il marcatore `HybrxApp/1` che il contenitore aggiunge allo
User-Agent — quindi la metà giusta della pagina c'è dal primo pixel e c'è anche con gli script
bloccati.

Tre scelte dentro a questa. Il pannello è un **frammento condiviso** e non una frase dentro alla
carta: la prossima sezione nativa non è questa, ed è la stessa regola dei blocchi di prompt scritti
come metodi privati, che raggiungono una superficie sola. **Non nasconde niente**: chi non vede una
funzione non può chiederla, e «dov'è finito» è il tipo di domanda di supporto che costa. E il
marcatore **decide cosa si disegna, mai cosa si può fare**: lo User-Agent lo scrive il client, e
chiunque può dichiararsi l'app — quello che ci guadagna è un bottone senza niente dietro, perché ogni
endpoint continua a controllare sessione, CSRF, proprietà nella query e ticket.

**Il consenso non era una prova.** Era una casella che abilitava un bottone e non arrivava da nessuna
parte: il server accettava l'upload che fosse stata spuntata o no, e dopo nessuno poteva dire quando
l'atleta avesse acconsentito. Su dati dell'art. 9 non è una formalità: l'art. 7(1) chiede al titolare
di essere **in grado di dimostrarlo**. Adesso l'affermazione viaggia con l'upload, l'upload senza è
rifiutato dalla validazione, e `health_consents` (V91) tiene un atleta, un ambito e un momento.
Cancellare i dati importati ritira il consenso, con lo stesso bottone: ritirare deve costare quanto
dare.

**Un tetto a quanto se ne tiene.** I limiti per richiesta limitano una raffica e non dicono niente di
una storia: sei richieste al minuto da cento riepiloghi sono trentaseimila righe l'ora, e ognuna è un
allenamento nello storico e una riga che leggono le interrogazioni della dashboard. Cinquemila per
provider è circa sette anni di due allenamenti al giorno; il telefono non ci arriva perché la
finestra è di trenta giorni, quindi il tetto risponde solo a un client che non è l'app. La pagina lo
dice con parole sue invece di «errore», perché un rifiuto che non si sa come sbloccare è un difetto.

**Due difetti trovati leggendo, non provando.** Il filtro delle richieste salute decideva se
intervenire con `getServletPath()`: è la trappola che aveva già preso `LoginThrottleFilter` — vuoto
sotto MockMvc, vuoto di nuovo il giorno che il dispatcher non sta su `/` — e qui sotto ci stanno il
tetto sul corpo e il rate limit, cioè due controlli che smettono di applicarsi **in silenzio**. Il
segnale era che ogni test doveva passare `.servletPath(...)` a mano. E `health_request_limits` non
aveva la chiave esterna su `users`: le righe di un account cancellato restavano finché una richiesta
successiva non ripuliva l'ora.

**Gli store, e cosa vuol dire davvero.** L'APK che la CI pubblicava era una build di **debug**:
debuggabile, quindi la memoria della WebView — cookie di sessione compreso — si legge via ADB, e
firmata con il keystore che ha ogni SDK Android, lo stesso su tutte le macchine del mondo, quindi non
aggiornabile da una build di store. Si chiamava `hybrx-android-debug`, ed è il nome di una cosa che
prima o poi si manda a un tester. Adesso si chiama `not-for-distribution`, la release prende versione
e keystore dall'ambiente, e **senza keystore resta non firmata**: fallisce al caricamento invece di
partire con una chiave di debug. Su iOS c'è il manifesto privacy senza il quale Apple rifiuta —
aggiunto anche al progetto Xcode, perché un manifesto che non viene impacchettato è un file che non
legge nessuno — e `ITSAppUsesNonExemptEncryption` dichiarato una volta nel codice invece che a mano a
ogni caricamento.

**E i link.** Il ritorno dell'autorizzazione Strava passava per `hybrx://`, e uno schema inventato è
di chi lo registra per primo: qualunque app può dichiararlo e ricevere il codice. Spenderlo richiede
comunque il nostro client secret e la sessione che ha aperto il giro — il danno era limitato — ma
«limitato» non è una proprietà su cui appoggiarsi quando il sistema operativo sa verificare la cosa.
`/.well-known/assetlinks.json` e `/apple-app-site-association` sono serviti dalla configurazione, il
filtro Android è `autoVerify` e quello Apple nomina **solo** il percorso del callback: un jolly
manderebbe nell'app ogni pagina di questo sito per chi ce l'ha installata, comprese quelle aperte da
un risultato di ricerca. Finché non c'è una build firmata da nominare rispondono 404, perché
pubblicare un'associazione che nomina un'impronta che nessuno possiede è un invito a indovinarla. Lo
schema resta come riserva: la verifica ha bisogno della rete, e un ritorno che non arriva è un atleta
fermo su una pagina di Strava.

**E un terzo difetto, trovato scrivendo la prova del secondo.** Un corpo che non passa la
validazione — un consenso assente, un numero di passi fuori scala, un riepilogo che si contraddice —
non finiva nel gestore del controller ma in quello applicativo generale, cioè nella pagina 500 con
uno stack trace nel log. Una richiesta che questo endpoint **è fatto per rifiutare** veniva contata
sul tasso di errore che serve ad accorgersi che qualcosa si è rotto: esattamente ciò di cui si
lamenta il javadoc di quel gestore. L'unico test che lo avrebbe visto è `HealthSyncIT`, che chiede
Docker e quindi non gira dappertutto; la prova nuova monta il controller, il validatore vero e lo
stesso `@ControllerAdvice` della produzione, perché quello che si verifica è proprio chi dei due
risponde per primo.

**Una scrittura tolta dal percorso della richiesta.** Il limitatore cancellava i minuti scaduti
dentro alla propria istruzione, cioè metteva una `DELETE` davanti a ogni richiesta salute — WAL e
autovacuum addebitati a chi sta aspettando una risposta, per tenere in ordine una tabella di poche
righe. Adesso lo fa un lavoro notturno, e le righe nel frattempo non costano niente perché non le
legge nessuno: la chiave porta il minuto.

**E il merge su `main` ha trovato l'ultima.** Due migrazioni con lo stesso numero, due volte: il
branch era stato aperto quando l'ultima era la V84, e nel frattempo su `main` erano arrivate
`V85__plan_summary` e `V86__exercise_added_during_the_session`. Non è una tabella sbagliata — Flyway
**non parte affatto** quando trova un numero doppio, quindi sarebbe stato un deploy che viene su
morto. Git non dice niente, perché nessuno dei due lati ha toccato il file dell'altro; i test non
dicono niente, perché tutto quello che apre un database chiede Docker e si salta dove non c'è. Lo
avrebbe detto il deploy.

Rinumerata la catena salute a V87–V91: quelle di `main` erano già applicate in produzione e una
migrazione applicata è immutabile, quindi sono loro a restare. Contigue e senza buchi, perché un
buco è il segno che qualcosa è stato rinominato *dopo* essere stato applicato da qualche parte.
`TwoMigrationsCannotShareANumberTest` legge i nomi dei file e rifiuta entrambe le cose; è una
scansione del testo, ed è uno dei rari casi in cui è lo strumento giusto, perché il fatto da
verificare **è** un numero scritto in un nome. Chi avesse girato i vecchi numeri su un database
locale deve ricostruirlo: `DEPLOYMENT.md` §9bis dice come. La produzione non li ha mai visti.

**Quello che resta, e non è codice.** La pubblicazione vuole gli account sviluppatore, un keystore
che deve esistere e restare (perderlo vuol dire non poter più aggiornare la scheda), le dichiarazioni
Data Safety di Play e il questionario privacy di Apple — che devono concordare con il manifesto e con
l'informativa — e la matrice di prove su dispositivi firmati che `docs/MOBILE.md` elenca. Il flag
`HEALTH_SYNC_ENABLED` resta falso finché quella matrice non è verde: è una manopola sola, e
accenderla è una decisione, non una conseguenza.

## 2026-09-21 — La home dice quali schede ci sono, non cosa c'è dentro

*"Elimina dalla home la sezione evidenziata, lascia solo il collegamento alla scheda"*, con la
scheda aperta a fisarmonica cerchiata in blu. Dentro alla carta ogni riga era un `<details>`: chiusa
valeva una riga, aperta valeva tutti gli esercizi con serie e recuperi, «Esegui scheda» e «Modifica
scheda» — mezza pagina in mezzo alla home, con sotto ancora la settimana, il cibo, il peso e il
coach.

Adesso la riga è un collegamento e basta: nome, eventuale «fatta per ultima», numero di esercizi, e
il segno che dice che si va di là. Non si perde niente, perché di là c'è la pagina fatta per quello
— gli esercizi, «Esegui», le modifiche — e la carta torna a rispondere alla domanda per cui è
comparsa: quali schede ho, e quale tocca oggi. Il riquadro «scheda prevista oggi» resta dov'era,
sopra, che è l'unico collegamento che serviva davvero.

Se ne va con la fisarmonica anche `plan.edit`, che non lo diceva più nessuno. `UnusedMessageKeyTest`
non l'ha vista: la sua euristica accetta una chiave raggiungibile come metà di una che il codice
compone, e `"plan."` compare in venti punti. È il limite noto di quella scansione — un falso
positivo lì non fa fallire niente, lascia solo copia morta nel pacchetto — e per questo la chiave va
tolta a mano insieme al codice che smette di nominarla.

## 2026-09-21 — La carta salute parlava solo di passi, e non riconosceva l'app vecchia

Due segnalazioni sullo stesso schermo. *"Perché parla solo di passi? A me servono gli allenamenti
anche"*: il titolo diceva «Passi giornalieri» e l'introduzione parlava di passi, perché titolo e
introduzione degli allenamenti stavano **dentro** al blocco dei comandi, che da un browser non si
vede. Quello che la sezione fa adesso si legge sempre — due letture distinte, passi e riepiloghi —
e a stare nell'app è il farlo, non il saperlo.

*"Lo screenshot proviene dall'app ma comunque sembra non riconoscerla, sto usando il vecchio apk"*:
ed è esatto. Il marcatore nello User-Agent esiste solo nelle build fatte dopo che l'ho aggiunto, e
il server vedeva un browser — l'unica cosa che poteva vedere. L'errore era il mio, e stava nel
disegnare **una sola** delle due metà: il pannello «disponibile nell'app» era l'unica cosa nel
markup, quindi nessuno script poteva correggerlo.

Adesso ci sono tutte e due, e a decidere sono in due momenti diversi. Il server sceglie il default
dal marcatore, che è quello che arriva per primo e che rende giusta la pagina prima del primo pixel
e con gli script bloccati. Poi, se il bridge nativo risponde, lo script chiude il pannello e apre i
comandi: **il bridge è la prova che vale**, perché risponde solo dentro al contenitore, vecchio o
nuovo che sia. Da un browser non risponde mai e non si corregge niente.

La regola generale, che vale oltre a questo: **quando un segnale può mancare per una ragione
legittima — una versione vecchia, una rete lenta, uno script bloccato — la pagina deve contenere
entrambe le risposte e lasciare che la migliore arrivi dopo.** Disegnarne una sola vuol dire fidarsi
del segnale peggiore.

## 2026-09-21 — I passi anche sulla home, accanto alla spesa e non dentro

Stavano in un posto solo, la carta in Connessioni, ed era una scelta scritta in tre documenti:
*«i passi non modificano la prontezza all'allenamento»*. Chiesti anche sulla home.

**Una casella, non una carta.** È un numero, e i numeri di quella pagina stanno nell'anello con le
altre due caselle — quella del carico settimanale e quella di cosa è costato allenarsi oggi. Una
carta in più su una home che poche ore fa ne ha persa mezza sarebbe stata una contraddizione.

**Accanto a «bruciato allenandoti», mai dentro.** Il commento di quella casella diceva che una spesa
giornaliera vera richiede anche tutto quello che si fa fuori dall'allenamento, *«e non abbiamo un
conteggio dei passi»* — adesso ce l'abbiamo, e la tentazione è sommarlo. Non si fa: quella casella
sta accanto a quanto l'atleta ha mangiato e si legge come permesso, e un numero misurato sommato a
una stima smette di distinguersi da lei. Il commento è stato aggiornato perché diceva una cosa non
più vera.

**L'ultimo giorno importato, non «oggi».** Le letture le chiede l'atleta, quindi il giorno più
recente può essere ieri: quando non è oggi la casella lo dice con la data invece di far passare per
odierno un numero vecchio. E la sorgente è scritta, perché Salute Apple e Health Connect restano due
letture distinte — se lo stesso giorno ne ha due si mostra quella letta per ultima, mai la somma,
che conterebbe la stessa camminata due volte.

**Una riga sola di database**, sull'indice con cui la tabella è nata, e solo quando il pilota è
acceso — il flag lo legge il servizio, non i due controller, perché un interruttore consultato in
due posti finisce per voler dire due cose. Ed è preparato da **entrambe** le strade che disegnano
l'anello: la home e il rinfresco dell'importatore. Il commento dell'importatore descriveva già
questo difetto per gli altri attributi, ed era lì da leggere.

**Due prove di casa hanno preso me.** `TemplateTimeZoneTest` ha rifiutato `#temporals.format` sulla
data — la mia era una `LocalDate` e sarebbe sopravvissuta, ma la regola non guarda il tipo e ha
ragione: la formattazione sta nella vista, come in `PlannedSessionView`. E `LoadTilesTest` fissava
*«due `tile-foot`»* per dire *«tre righe per casella»*: è la trappola scritta in `CLAUDE.md` — un
test che fissa un conteggio fallisce sull'aggiunta invece che sulla regola. Adesso dice la regola:
un piede per ogni casella, quante che siano.

## 2026-09-21 — La scheda di oggi è nominata una volta sola

Seguito della carta ridotta a collegamenti, chiesto con una croce sulla riga e una freccia che la
manda dentro al riquadro: *«Scheda prevista oggi / Scheda»* e subito sotto *«Scheda … 8 esercizi»* —
lo stesso nome due volte di fila, e la seconda riga non aggiungeva altro che il numero.

Adesso il numero sta sul riquadro, e la lista sotto salta la scheda che il riquadro ha già nominato.
Il conteggio lo trova il controller nella lista che ha già in mano, quindi non costa una query; e
**quando la scheda di oggi non è fra le tre recenti non c'è numero da dire**, quindi il riquadro non
lo dice e la lista non toglie niente. Un numero indovinato sarebbe stato peggio di nessun numero, e
una riga tolta per una corrispondenza non trovata sarebbe stata una scheda sparita.

Il test rende la carta per davvero nei tre casi, perché la regola è «quante volte compare questo
nome» e quello si vede solo nell'HTML. Visto fallire togliendo la condizione. Una nota su come è
scritto: l'asserzione che il riquadro *non* dica un numero è ristretta al riquadro, perché prima
della lista c'è anche la spiegazione della carta e la parola «esercizi» ce l'ha per conto suo — la
trappola di casa, una ricerca di un'assenza che trova il nome dove non c'è l'uso.

## 2026-09-21 — La metà iOS del pilota non ha mai compilato

Lanciando la build dell'APK si vede il resto della tavola: il job Android della CI era verde e
quello iOS rosso, e lo era **da sempre**. `HybrxHealthPlugin.swift` non compila:

```swift
guard begin(call, message: "…") { [weak self] in …  } else { return }
```

Dentro alla condizione di un `guard` una trailing closure non si può scrivere: la graffa che apre il
blocco e quella che apre l'`else` sono la stessa cosa per il parser, quindi Swift legge una chiamata
senza l'argomento `confirmed:` e poi non riconosce più niente — *"missing argument for parameter
'confirmed'"*, *"cannot find 'weak' in scope"*, *"expected expression"*. Due occorrenze, i passi e
gli allenamenti. La chiusura passa per nome e il file torna a essere Swift.

**Quello che vale la pena ricordare non è la sintassi.** Nessuna prova in questa repository poteva
accorgersene: i test mobile sono JavaScript, quelli Java non sanno che esiste, e il Kotlin lo compila
il job Android. L'unico posto al mondo che lo diceva era un job della CI su `macos-15`, e lo stava
dicendo da giorni con nessuno a guardarlo. **Una metà di un progetto che nessuno compila non è
scritta a metà: non è scritta.** Il gate non è "la CI esiste", è "la CI è verde", ed è la stessa
distinzione fra una suite che gira e una suite che nessuno legge.

Correzione non verificata qui, e va detto: su questa macchina non c'è né macOS né `swiftc`, quindi
il controllo è aver ricontrollato le parentesi a mano e il job iOS della CI. È l'unico caso in cui
questa sessione ha scritto codice senza vederlo eseguire — il resto del pilota iOS resta comunque
dietro alle prove su dispositivo firmato che `docs/MOBILE.md` elenca.


## 2026-09-21 — Una Sync sola, e che parta anche da sé

Detto così: *«ma gli allenamenti servono per forza quindi tanti vale avere una sola Sync, ok Sync
apertura, cambia icona Sync»*. Tre cose, e la prima le spiega tutte.

La carta salute aveva due metà uguali: una casella di consenso in maiuscoletto da tre righe e un
bottone pieno largo quanto la carta, per i passi; le stesse due cose, di nuovo, per gli allenamenti;
e due bottoni per cancellare. Nove blocchi verticali per un'azione sola — perché **la separazione
non serviva a nessuno**: chi importa gli allenamenti vuole anche i passi, e chi vuole i passi non ha
ragione di lasciare indietro gli allenamenti. Adesso è una riga: l'icona della sincronizzazione, il
nome, da quanto non si aggiorna, un bottone. La stessa forma della riga Strava dieci pixel più su,
che dice la stessa cosa.

Legge prima i passi e poi gli allenamenti, con lo stesso biglietto: sette righe contro cento, quindi
il primo esito arriva subito. Il consenso nel database resta uno per ambito — cancellare i passi
ritira il consenso dei passi e non quello degli allenamenti — ma **si dà una volta, con una conferma
che li nomina tutti e due**.

**Il consenso lo dà la risposta, non l'arrivo dei dati.** Era scritto solo da un caricamento
riuscito, e quindi mancava esattamente dove serve: l'atleta conferma, il telefono non restituisce
niente per quell'ambito, e abbiamo letto i suoi dati sanitari sulla base di un accordo di cui non
teniamo traccia. L'art. 7(1) chiede al titolare di poterlo dimostrare e questi sono dati dell'art. 9.
Lo stesso buco si vedeva dall'altra parte: *«ha acconsentito?»* veniva risposto con *«è mai arrivato
qualcosa?»*, quindi un telefono senza allenamenti si sentiva richiedere la conferma a ogni visita.
Adesso c'è `POST /api/health/consent`, che non legge niente e scrive i due ambiti; `grant` non
sovrascrive un consenso già dato, e V92 aggiunge `last_read_at` accanto a `granted_at` sulla riga che
c'era già — «ha acconsentito il giorno X, ha letto l'ultima volta il giorno Y» è una frase sola sullo
stesso rapporto, e una tabella il cui unico lavoro è due timestamp è una tabella che qualcuno dovrà
ricordarsi di cancellare con l'account.

**La sincronizzazione all'apertura sta sulla home, non su Connessioni.** Nessuno apre l'applicazione
per andare su Connessioni, e una sincronizzazione che parte solo dove nessuno passa è una
sincronizzazione che non parte. Quindi la home porta un elemento vuoto e lo stesso script, che lì non
ha niente da disegnare: tutto ciò che nello script tocca la pagina è facoltativo, perché la seconda
pagina lo trova assente. Parte solo dentro al contenitore, **solo se il consenso è già stato dato** —
sulla home non c'è nessuna conferma da mostrare, e leggere senza averla avuta non è una cosa che si
fa in silenzio — e solo se l'ultima lettura è più vecchia di **un quarto d'ora**. Quindici minuti e
non uno perché qui «apertura» è ogni navigazione e ogni ritorno in primo piano: senza finestra,
andare e tornare da una pagina rileggerebbe il telefono ogni volta. Gratis per noi, non per la
batteria di chi ci sta davanti. Il bottone invece non guarda l'orologio: chi tocca vuole adesso.

**Quello che resta deliberatamente non fatto**: niente lettura a applicazione chiusa. Nessun
`WorkManager`, nessun `BGTaskScheduler`, nessuna notifica silenziosa. È sempre e solo primo piano, e
l'informativa lo dice adesso con parole diverse da prima — la frase *«non avviene alcuna
sincronizzazione automatica o in background»* era diventata falsa per metà, ed era la metà che conta.

**Un difetto trovato per strada, che non c'entrava con la richiesta.** I due bottoni per cancellare
stavano dove li metteva lo script: uno dentro al blocco che compare quando ci sono righe di passi,
l'altro dentro ai comandi che compaiono quando il ponte risponde. Quindi chi aveva importato solo
allenamenti non vedeva il proprio, e **dal browser non si vedeva nessuno dei due** — cioè la revoca
era raggiungibile solo dal dispositivo che aveva dato il consenso, che è esattamente il contrario di
«ritirarlo dev'essere facile quanto darlo». Adesso li disegna il server, uno per ambito acconsentito,
da qualunque schermo.

Sulle prove, due note. La decisione di partire da soli è una funzione pura esportata come i
validatori — `dueForAutoSync(consented, lastRead, now)` — e i test `node` la eseguono: senza consenso
è `false` comunque, mai letto è `true`, dentro la finestra è `false`, un millisecondo fuori è `true`.
Vista fallire togliendo la riga del consenso. E l'asserzione «il comando è uno solo» conta le
occorrenze con un confine di parola a destra, perché `data-health-sync-root` contiene
`data-health-sync` per intero: un `contains` nudo avrebbe detto «due» su una pagina che ne ha uno. È
la trappola di casa, di nuovo, nella sua forma peggiore — una ricerca che riguarda un'assenza.

Chiavi rimosse dal bundle perché non le dice più nessuno: `health.consent`, `health.workout.consent`,
`health.workout.title`, `health.workout.intro`, `health.workout.sync`, `health.workout.empty`,
`health.workout.success`, `health.last`.

## 2026-09-21 — L'APK di debug sta anche su una release, perche' uno zip non si installa

*«Mandami il link che scarica.»* L'artifact della CI non e' quello: si scarica come `.zip` dalla
pagina del run, dietro alla sessione di GitHub, e su Android uno zip non si installa - va aperto su
un computer, estratto, e il file passato al telefono. Per provare il pilota sul proprio telefono
questo e' il passo che non si fa.

Quindi la stessa build va anche su una release fissa (`android-debug`, prerelease), rifatta a ogni
esecuzione manuale del workflow e mai da una pull request. Il link punta direttamente a un `.apk`
con il suo nome, quindi si apre dal telefono e parte l'installazione.

**Non e' un cambio di idea su cosa sia quella build.** Il commento nel workflow diceva - e dice
ancora - che un artifact chiamato «hybrx-android-debug» e' uno che qualcuno prima o poi manda a un
tester: resta debug, resta ispezionabile via ADB con dentro il cookie di sessione, e resta firmata
con il keystore che ogni SDK Android porta con se', quindi non potra' mai essere aggiornata da una
build di store. Quello che e' cambiato e' solo dove si prende. Il nome del file, il tag, il titolo e
le note della release lo dicono tutti e quattro, ed e' marcata prerelease.

**Quello che non e' stato fatto, e perche'.** Il repository e' privato, quindi anche questo link
chiede di essere autenticati su GitHub: non esiste un collegamento senza autenticazione ai file di
un repository privato. Renderlo pubblico sarebbe una decisione di distribuzione - un APK di debug
del prodotto scaricabile da chiunque - e non la prende chi scrive il workflow.

Il permesso `contents: write` sta sul job e non in testa al file: il resto del workflow legge e
basta, ed era stato ristretto apposta (audit M-11).

## 2026-09-21 — La prima prova sul telefono, e le quattro cose che ha trovato

Riferite insieme, con due schermate: *«perché due bottoni? Se tanto la Sync è una? Poi non mi piace
lo stile del bottone, inoltre, la tabella sopra riporta anche gli allenamenti recenti? In home non
vedo i passi, gli allenamenti non vengono presi.»* Quattro cose, e tre erano difetti veri.

**Due bottoni per cancellare, e il secondo irraggiungibile da un browser.** La domanda si risponde
da sé: se la lettura è una, la cancellazione è una. Ma il difetto era più grosso della ridondanza —
il bottone degli allenamenti chiamava `DELETE /api/health/workouts/{provider}`, e il provider lo sa
solo il ponte nativo. Da un browser non c'era modo di costruire quella richiesta, quindi **ritirare
il consenso era possibile solo dal dispositivo che lo aveva dato**, che è l'esatto contrario della
regola. Adesso c'è `DELETE /api/health/imports`: passi e allenamenti, tutti e due i provider, i due
consensi ritirati, il biglietto buttato. Un bottone, reso dal server quando c'è qualcosa da ritirare.

**Il bottone era pieno d'accento**, e il riempimento si porta dietro il bagliore largo: su una riga
che dice uno stato («dal telefono, ultima lettura alle 14:32») quella è la cosa più luminosa dello
schermo. Adesso è secondario, come gli altri comandi di riga.

**«La tabella sopra riporta anche gli allenamenti recenti?»** No, e non è una dimenticanza — ma il
fatto che la domanda nasca è il difetto. Un allenamento importato diventa un'attività come una da
FIT o da Strava, quindi vive dove vivono le attività; una seconda lista qui sarebbe la stessa riga
in due posti, e prima o poi due posti che non concordano. La carta adesso lo dice, sotto la tabella,
invece di lasciare che una tabella intitolata «totali giornalieri recenti» si legga come «tutto
quello che è stato importato».

**I passi non si vedevano sulla home.** Difetto mio, di poche ore prima: la casella era stata messa
dentro alla griglia delle tile, e quella griglia vive dentro `load-block`, che si disegna solo se
`summary.hasData()` — cioè solo per chi ha già attività registrate. Quindi spariva **esattamente per
chi aveva appena importato i passi e non aveva ancora allenamenti**, che è il primo caso in
assoluto. I passi vengono dal telefono, non dagli allenamenti, e non hanno ragione di dipendere da
quel blocco: adesso la casella è un frammento incluso in due punti, e il secondo nega
`summary.hasData()` così non si disegna due volte per chi si allena.

**«Gli allenamenti non vengono presi.»** Questo non l'ho risolto: l'ho reso diagnosticabile, ed è
una distinzione che vale la pena scrivere. I log delle richieste in produzione dicono una cosa
netta — in cinque sincronizzazioni, `POST /api/health/workouts` **non è mai partito**, e fra il
caricamento dei passi e la rilettura dello storico è passato un secondo, cioè non c'è stato spazio
per la conferma di sistema che il ponte mostra prima di ogni lettura. Quindi o il ponte non espone
`readWorkouts` su quel contenitore, o la lettura è tornata vuota. Dalla pagina **non si poteva
sapere quale**: l'esito era uno solo per tutte e due le letture e diceva «aggiornati» anche con zero
allenamenti.

Questo è il difetto da correggere, e non è il ponte: è che **l'unica diagnosi possibile erano i log
del server, che l'atleta non ha**. Adesso la carta scrive le due letture separate — `Passi: 7 ·
Allenamenti: 0`, e `Allenamenti: non letti (PERMISSION)` con il codice quando il ponte rifiuta — e
un fallimento degli allenamenti non butta più via l'esito dei passi, che erano già salvati. Mezzo
lavoro riuscito riferito come un errore intero manda a cercare dove non c'è niente da trovare.

Etichette e non frasi, di proposito: «Allenamenti: 1» non ha un plurale da sbagliare, e qui è già
andato in produzione *"Restano 1 sedute"*.

## 2026-09-21 — La riga salute prende la sua forma: un pallino, un comando colorato, una faccia sola per cancellare

Scelta fra tre proposte rese e guardate: *«fai A con il bottone colorato e il simbolo Sync, ma usa
il bottone del 2 con lo stile del bottone elimina il mio account, ma senza icona secchio»*.

**Il comando è colorato del solo bordo, con il suo simbolo.** Pieno d'accento era già stato
rifiutato una volta — il riempimento si porta dietro il bagliore largo, ed era la cosa più luminosa
dello schermo su una riga che dice uno stato, non su una chiamata all'azione. Il bordo dà lo stesso
colore senza la stessa voce. La parola è minuscola e non in maiuscoletto, e non è un gusto: in
maiuscoletto il bottone pesava una sessantina di pixel in più e mangiava la colonna del testo, che a
quel punto mandava «ultima lettura 21/09 10:26» a capo su un telefono da 390. Misurato rendendolo.

**Cancellare porta la faccia di «Elimina il mio account»** — `btn-danger`, la stessa classe — perché
è l'altro comando di questa applicazione che cancella per sempre, e due promesse uguali meritano due
facce uguali. Ma stretto quanto la sua parola: largo quanto la carta pesava come il comando che si
usa tutti i giorni, e questo si usa una volta. Senza cestino: l'icona accanto a una parola che dice
già «elimina» non aggiunge niente.

**Il pallino dice una cosa sola.** Verde se l'ultima lettura è di oggi, ambra se è più vecchia,
spento se non ce n'è mai stata. La riga accanto dice *quando*, che è l'informazione esatta; il
pallino dice *se va bene*, che è quella che si legge senza leggere. Un solo significato di proposito:
la trappola di casa è il segnale che risponde a due domande, e qui il colore non dice anche quale
sorgente è, né se il consenso c'è.

**«Di oggi» è il giorno dell'atleta, non quello del server.** `AthleteTimeFormat.isOn` e non due
date formattate messe a confronto: fra mezzanotte e le due di notte a Roma il giorno UTC è ancora
ieri, quindi una lettura appena fatta sarebbe stata ambra — e ambra è una frase, dice *è vecchia,
premi il bottone*, a chi il bottone l'ha appena premuto. Stessa forma di tutto il resto di quella
classe: un istante non sta da nessuna parte finché un fuso non lo colloca, e quello che un container
fornirebbe è sbagliato.

Due prove nuove, tutte e due sulla metà che si disegna e non si rompe. `AthleteTimeFormatTest`
prende l'istante notturno in cui UTC dice ancora ieri, e anche quello invernale, perché un offset
tenuto come costante passa il primo e fallisce il secondo. `AvailableInTheAppTest` rende la carta nei
tre stati e legge la classe del pallino: l'espressione a tre rami sta nel template, e una condizione
sbagliata lì non rompe niente — la pagina si disegna lo stesso, con il colore che racconta un'altra
cosa. Vista fallire invertendo i due rami.

## 2026-09-21 — Il ponte dice cosa sa fare, perché da qui non si vede

Terzo giro sulla stessa domanda: *«perché non importa le attività?»*. Health Connect ha due
camminate di oggi, i passi arrivano, gli allenamenti no.

Quello che si sa per certo, dal log delle richieste in produzione, su tre build diverse: **`POST
/api/health/workouts` non parte mai**, e fra il caricamento dei passi e la rilettura dello storico
passa **un secondo**. Un secondo non basta: il ponte mostra una conferma di sistema prima di *ogni*
lettura, e una conferma non si risponde in un secondo. Quindi `readWorkouts` non viene chiamato, o
viene rifiutato prima di disegnare qualcosa.

E l'APK pubblicato quel metodo ce l'ha: scaricato, aperto, `readWorkouts` è in `classes2.dex` e
`capacitor.plugins.json` registra `@hybrx/health`. Quindi le due ipotesi che restano — il ponte non
espone il metodo al JavaScript, oppure lo espone e rifiuta — **non si distinguono da nessuno dei due
posti da cui guardiamo**: il log del server vede solo le richieste che partono, e questa non parte;
la console del telefono non la vediamo.

Allora la dice la pagina. Quando il codice è `UPDATE` — cioè «il ponte non ha `readWorkouts`» — la
riga di dettaglio elenca **i nomi dei metodi che il contenitore espone davvero**. Una riga, e la
prossima sincronizzazione risponde: se `readWorkouts` compare nell'elenco, il problema è altrove e
il messaggio «aggiorna l'app» era la risposta sbagliata; se non compare, quel contenitore è più
vecchio del ponte e aggiornare è esattamente la risposta giusta.

Distinto anche l'altro caso che prima era lo stesso: se la finestra dei 30 giorni non arriva dal
server il codice è `NOWINDOW`, perché quello sarebbe un difetto nostro e mandare l'atleta ad
aggiornare un'app che va bene è mandarlo a sbattere.

**Perché non è una console di debug travestita.** Passano solo nomi di metodo, filtrati a lettere,
solo su quel codice, e solo sulla carta dell'atleta che ha appena premuto il bottone. Non c'è niente
di personale in un elenco di nomi di funzione, e la riga resta utile quando toccherà a qualcun altro:
«aggiorna l'app» è un consiglio che si dà volentieri e che finora non era stato verificato nemmeno
una volta.

Il messaggio di `UPDATE` adesso dice anche che **i passi sono stati salvati lo stesso**: prima era
una frase che sembrava annullare tutto il giro.

## 2026-09-21 — Passati vuol dire finiti, e quelli che non lo sono si contano

Trovato guardando perché una camminata non arrivava: una sessione dalle 10:27 alle 10:57, con la
lettura chiesta alle 10:42, veniva **scartata in silenzio** perché la finestra chiedeva che
l'allenamento fosse cominciato *e finito* al suo interno.

La prima correzione è stata far decidere all'inizio — «negli ultimi trenta giorni» è una domanda
sull'inizio — e importare anche quello che finisce dopo. **Ed era sbagliata**, detto subito: *«devo
prendere tutti gli allenamenti passati, ovviamente finiti. Quelli in corso verranno presi dopo.»*
Giusto, e la ragione è concreta: un allenamento ancora in corso importato adesso entra con durata e
distanza di metà lavoro, diventa un'attività con un carico sbagliato, e quella metà va poi corretta.
Alla lettura successiva arriva intero. Meglio niente adesso che un numero falso da riparare.

Quindi la regola resta «cominciato e finito dentro la finestra», scritta per esteso in tutti e tre i
punti che la applicano — il lettore nativo, il validatore nel browser, il server — con anche il
limite superiore sull'inizio, che prima era implicito nel fatto che una fine passata implica un
inizio passato. Una regola che si legge per intero in un posto solo è una regola che il prossimo non
deve ricostruire.

**Quello che era davvero da correggere era il silenzio.** Il lettore adesso conta le sessioni
cominciate dentro la finestra e non ancora finite, e la carta lo dice: «Allenamenti: 2 (non ancora
finiti: 1)». Senza, «nessun allenamento» e «uno, ma non è ancora finito» sono la stessa frase, ed è
esattamente la confusione che è costata tre giri di domande. Per poterle contare la query arriva un
giorno oltre il fondo della finestra: **ciò che non si legge non si può nemmeno riferire.**

Etichetta e numero invece di una frase, come per il resto della riga: «non ancora finiti: 1» non ha
un accordo da sbagliare.

Il conteggio è aggiunto anche alla metà iOS, dove il predicato è già `.strictStartDate` e quindi
l'inizio sta dentro per costruzione: resta da guardare solo la fine. Non è compilato qui — su questa
macchina non c'è macOS — e a dirlo sarà il job iOS della CI, come l'altra volta.

## 2026-09-21 — «Lo user medio non sa collegare Health a Health Connect»

Detto guardando la schermata dei permessi, dopo aver dato tutti gli accessi e non aver comunque
visto arrivare un allenamento. Ed è la frase giusta sul problema giusto: la carta diceva «nessun
allenamento» e si fermava lì, come se fosse un fatto della natura.

Non lo è. Health Connect è un magazzino, non un misuratore: l'app che registra gli allenamenti li
tiene per sé finché non le si consente di scrivere «Esercizio». È una cosa che nessuno indovina, e
la strada per farlo — *«Impostazioni, cerca Health Connect, App e dispositivi, tocca l'app, permessi
di scrittura»* — è profonda quattro schermate, su Android 14 e successivi dentro alle impostazioni
di sistema, perché lì Health Connect non è nemmeno un'app con un'icona.

Quindi la carta, **dopo una lettura riuscita che non ha trovato niente**, lo spiega e offre un
bottone che apre quella schermata: `openHealthSettings()` sul ponte, con l'indirizzo di Android 14 e
quello dell'app separata di prima come ripiego. Solo dopo una lettura, perché prima sarebbe un
consiglio dato a caso; e sparisce da solo il giorno in cui gli allenamenti arrivano.

**Il bottone non è il piano, è la scorciatoia.** Compare solo se il ponte sa aprire quella
schermata, e se poi non ci riesce si toglie di mezzo: sotto restano le istruzioni scritte, che
valgono su qualunque telefono e non vanno da nessuna parte. Un bottone che non fa niente è peggio di
una frase che si può seguire a mano.

E una frase che è cambiata: con zero allenamenti lo stato diceva **«Passi e allenamenti
aggiornati»**. Vera a metà, e quindi peggio di una falsa, perché la metà che manca non si vede — è
esattamente il difetto da cui sono cominciati questi tre giri. Adesso dice «Passi aggiornati. Di
allenamenti non ce n'erano», e il riquadro sotto dice cosa farci.

## 2026-09-21 — La carta salute parla come quella di Strava, e i permessi hanno due padroni

Due richieste insieme: *«rivedi il widget health, deve prendere spunto grafico dal widget strava»* e
*«voglio che ci siano i collegamenti rapidi per attivare tutti i permessi necessari per importare
gli allenamenti»*.

**La grammatica.** Le due carte rispondono alla stessa domanda — «questa sorgente è viva?» — e la
dicevano in due modi diversi: Strava con un chip di stato accanto al titolo e una riga grigia con
l'ultima sincronizzazione, la salute con un riquadro che conteneva nome, data e bottone. Cioè una
carta dentro una carta, e due grammatiche da imparare al posto di una. Adesso è la stessa: titolo
dentro a un `explain` con il «?», stato come chip a destra, fatti in grigio, e i due comandi su una
riga con lo stesso peso relativo della coppia «Sincronizza / Disconnetti» — quello di tutti i giorni
tiene il colore, quello che cancella per sempre è quieto e sta in fondo alla riga.

Due scostamenti voluti. Il bottone di lettura resta **colorato del solo bordo** e non pieno come
quello di Strava: lì è l'unica cosa premibile della carta, qui la carta porta già uno stato e il
riempimento si trascina dietro il bagliore largo, che era stato riferito come troppo. E l'*Elimina*
passa da `btn-danger` a `btn-quiet`, che è il trattamento che Strava dà a «Disconnetti»: con un Sync
a bordo acceso, un Elimina pieno di rosso sarebbe diventato la cosa più forte della carta — esatta-
mente il contrario di quello che si voleva. Se la faccia rossa serve, si torna indietro in una riga.

Via anche `health.intro`: quello che diceva ora sta dietro al «?», dove sta la spiegazione di ogni
altra sezione. Una carta che si spiega da sola in un paragrafo sempre aperto è una carta che occupa
mezzo schermo per una cosa che si legge una volta sola.

**I permessi, e perché i collegamenti sono due.** Per importare un allenamento servono due consensi,
e appartengono a due padroni diversi: *leggere* è nostro, *scrivere* è dell'app che registra gli
allenamenti — e Android non permette a nessuno di concederlo al posto suo, il che è giusto. Quindi:

1. `requestWorkoutAccess()` sul ponte chiede il permesso di lettura e **basta**: nessun dato
   attraversa il ponte, quindi non c'è nessuna conferma nostra prima — la finestra del sistema
   operativo *è* la conferma. Prima quel permesso si otteneva solo provando a leggere, cioè bisognava
   far fallire una sincronizzazione per vedersi chiedere il permesso. Se la risposta è sì si legge
   subito: chiedere il permesso e poi far premere un secondo bottone è un passo di troppo.
2. Il secondo collegamento apre Health Connect, dove si dà l'altro. Non possiamo darlo noi, e il
   testo lo dice invece di lasciar credere che il bottone faccia tutto.

Un «no» al primo non è un errore: è una risposta a una domanda che abbiamo fatto noi, e la pagina la
riferisce senza allarmi.

Una nota sulle prove. L'asserzione «il comando nasce chiuso» fissava l'ordine degli attributi
(`startsWith("data-health-controls hidden")`) ed è andata rossa appena il bottone ne ha guadagnato un
altro in mezzo — senza che fosse cambiato niente di quello che verificava. Adesso ritaglia il tag e
ci cerca `hidden` dentro: **l'ordine degli attributi su un tag non significa niente**, e una prova che
lo fissa si rompe da sola.

## 2026-09-21 — Il sonno, mostrato e basta; e i bottoni impilati

*«Io voglio anche il sonno se possibile»*, e subito dopo la riga che decide come: *«poi si deciderà
se includere passi e sonno nella prontezza»*. Quindi il sonno entra come sono entrati i passi —
letto, salvato, mostrato — e non tocca nient'altro.

**Perché una notte non è un giorno.** Le finestre del sonno non sono quelle dei passi, e non per
pignoleria: una dormita normale attraversa la mezzanotte, quindi letta dentro al giorno solare si
spezza in due — tre ore ieri e quattro oggi, su ogni singola notte, e nessuna delle due righe è il
sonno di qualcuno. La finestra va dalle 18:00 della sera prima alle 12:00 del giorno, copre sia chi
va a letto presto sia chi si alza tardi, ed è etichettata con il **risveglio**, che è come una
dormita viene raccontata. Diciotto ore stanno sotto il tetto di ventisei che il lettore nativo
accetta per una finestra, quindi il ponte le legge con lo stesso codice dei passi — e questo è il
motivo per cui quel tetto era scritto largo.

Tabella sua e non una colonna in quella dei passi, per la stessa ragione: sono righe di cose
diverse, e infilarne una nell'altra avrebbe richiesto di scegliere a quale giorno appartiene la
notte proprio dove la scelta si nasconde.

**Quello che deliberatamente non fa.** Non entra nella prontezza, nel carico né nel coach. La
spiegazione della prontezza dice ancora, a ragione, che di sonno non sa niente. Quando si deciderà,
la cosa da pesare è già scritta qui: **il check-in giornaliero chiede all'atleta quanto ha dormito**.
Misurato e dichiarato sono due risposte alla stessa domanda, e un punteggio che le sommasse non
saprebbe più dire quale delle due sta riportando — è la trappola dello stato che risponde a due
domande, applicata a un numero.

E non lo legge ancora su iPhone: HealthKit dà campioni da cucire in notti, non un aggregato, ed è un
lavoro diverso. Scritto in `docs/BACKLOG.md` invece che lasciato implicito, con la nota che il ponte
dovrebbe dire quali letture sa fare invece di farlo dedurre dai metodi che espone.

**Tre correzioni ai comandi, riferite mentre si costruiva.** Prima: i bottoni **non hanno lo sfondo
trasparente**. Erano stati fatti a bordo acceso per non portarsi dietro il bagliore del riempimento,
ed è stato respinto senza mezzi termini — *«i bottoni non devono fare sfondo trasparente, devono
prendere spunto dal bottone strava»*. Il bottone di Strava è pieno, e questi sono pieni: la
coerenza fra due carte che stanno una sopra l'altra conta più di un bagliore in meno.

Seconda: *Sync* ed *Elimina* vanno uno sopra
l'altro: affiancati alla maniera di Strava funzionano con due parole corte, ma «Elimina i dati
importati» andava a capo dentro al proprio bottone e due bottoni alti in modo diverso sulla stessa
riga si leggono come un disallineamento. E i collegamenti rapidi perdono il «1.» e il «2.»: un
numero dentro a un bottone dice cosa fare prima, non cosa fa, e la domanda vera è la seconda.
L'ordine adesso è solo quello in cui stanno scritti, ognuno ha sopra una riga che dice a cosa serve,
e sono larghi uguale perché sono due passi dello stesso compito e non due alternative.

Terza: **le istruzioni parlano come parlerebbe una persona.** Dicevano «il permesso che tocca a noi»
e «consenti la scrittura delle Attività», cioè descrivevano un modello di permessi a chi voleva solo
vedere i propri allenamenti. Adesso dicono che gli allenamenti li registra un'altra app e per ora se
li tiene, che i permessi sono due e c'è un bottone per ciascuno, e sopra ogni bottone cosa fa quel
bottone: «Primo: lascia che Hybrx li legga», «Secondo: di' all'app che li registra di condividerli».
E hanno aria intorno, perché sei righe attaccate a un bottone non si leggono come istruzioni ma come
un avviso legale.

**Una nota sull'icona, perché il modo in cui è andata vale più del risultato.** La mezzaluna
sembrava disegnarsi come un uncino, per tre tentativi, e il path non c'entrava niente: la finestra di
Chromium era alta 150 pixel e il fondo dell'icona finiva sotto al taglio. È la trappola scritta in
`CLAUDE.md` — *«`--window-size` è la finestra, non la pagina»* — e ci si casca anche conoscendola.
Quello che l'ha smascherata è stato mettere accanto un cerchio: è venuto fuori mezzo. Poi la prima
falce che sembrava giusta è andata rossa su `SvgArcTest`, che rifiuta un arco il cui diametro non
copre la corda, perché in quel caso il browser allarga il raggio da solo e disegna una cosa diversa
da quella scritta. Due reti diverse, e sono servite tutte e due.

## 2026-09-21 — Il sonno su iPhone, e un ponte che dice cosa sa fare

Due cose che sono la stessa: *«fai sonno iOS e rendi il widget dinamico»*.

**Il sonno su HealthKit è un lavoro diverso, non una traduzione.** Health Connect il sonno lo dà
già sommato: chiedi una finestra, torna un numero. HealthKit dà un campione per ogni *tratto*, con
un valore che dice cos'era quel tratto, e da lì bisogna fare a mano tre cose — ognuna delle quali,
saltata, produce un numero sbagliato che sembra giusto:

1. **«A letto» non è «dormito».** `inBed` è stare a letto a leggere, `awake` è essersi svegliati nel
   mezzo. Solo i tre `asleep*` sono sonno. Sommare tutto gonfia ogni notte di mezz'ora.
2. **Gli intervalli si sovrappongono.** Se l'orologio e il telefono scrivono la stessa notte,
   sommare le durate la conta due volte: sette ore o quattordici. Si uniscono gli intervalli che si
   toccano, *poi* si somma.
3. **I bordi si tagliano.** Un tratto che comincia prima della finestra o finisce dopo conta solo
   per la parte dentro, altrimenti una dormita lunga finisce intera su due notti.

C'è anche una cosa che HealthKit **non dice**, di proposito: se un permesso di lettura è stato
concesso. Saperlo rivelerebbe che quel dato esiste. Quindi `requestWorkoutAccess` su iPhone
restituisce «la domanda è stata posta e l'atleta ha risposto», non «ha detto di sì» — ed è scritto
nel codice, perché una pagina che credesse a quel campo direbbe «permesso concesso» a chi ha
rifiutato. La verità la dice la lettura dopo, che torna vuota invece di fallire.

**Il ponte adesso dichiara cosa sa fare.** `status()` restituisce `reads` — quali letture supporta —
e `canOpenSettings`. Prima la pagina lo chiedeva ai metodi che trovava addosso all'oggetto, che
risponde a *«esiste una funzione con questo nome»* e non a *«questo telefono sa leggere il sonno»*:
due domande diverse dal giorno in cui i due magazzini hanno smesso di saper fare le stesse cose, cioè
da oggi. Campo in più e non un cambio: un contenitore vecchio non lo manda e la pagina ricade sui
metodi.

**E le parole seguono il magazzino, non il server.** Il server non sa che telefono sta guardando la
pagina — lo User-Agent dice se è il contenitore, non cosa c'è dentro — quindi manda entrambe le
versioni e sceglie lo script quando il ponte si è presentato. «Apri Health Connect» su un iPhone
indica una schermata che non esiste, e **un'istruzione sbagliata costa più di una assente, perché
viene seguita**. Vale per tre frasi: come condividere gli allenamenti, cosa fa il secondo bottone, e
il «dati non disponibili» — che diceva «verifica che Health Connect sia installato» a chiunque.

Il test rende la carta e confronta le due versioni di ogni frase: devono esserci tutte e due, essere
diverse, e quella per Salute Apple non deve contenere «Health Connect». È un controllo su un'assenza,
quindi ristretto all'attributo di cui si parla e non a tutta la pagina — la trappola di casa.

**Non verificato qui, e va detto:** su questa macchina non c'è macOS né `swiftc`. Il lettore del
sonno iOS lo compila solo il job iOS della CI, ed è la seconda volta che questa metà del pilota viene
scritta senza vederla eseguire. Il comportamento su un iPhone vero resta dietro alle prove su
dispositivo firmato elencate in `docs/MOBILE.md`.

## 2026-09-21 — Un vincolo scritto quando le sorgenti erano due, e l'errore che ne usciva

*«Perché ricevo quell'errore?»*, con lo screenshot della carta salute che dice «Impossibile
completare la sincronizzazione. Controlla la connessione e riprova.» La connessione non c'entrava
niente.

**Il consenso non era scrivibile.** V91 ha creato `health_consents` con
`CHECK (scope IN ('steps', 'workouts'))` — corretto il giorno in cui le sorgenti erano due. Aggiunto
il sonno, `grantAll()` scrive tre righe nella stessa transazione: la terza viola il vincolo, la
transazione fallisce, **nessuna delle tre resta**. Quindi `POST /api/health/consent` rispondeva 500
a ogni tentativo, la carta restava su «MAI LETTO» per sempre, e la Sync — che senza consenso non
parte — finiva nel messaggio generico. Un errore di database, riferito come un problema di rete.
V94 allarga il vincolo; V91 è applicata in produzione e quindi immutabile, e la modifica arriva
dalla migrazione dopo.

**Perché nessuno se n'è accorto prima del telefono.** La suite non apre un database: tutto quello
che lo fa è `@RequiresDocker` e si salta da solo dove Docker non c'è, cioè qui. E in Java il sonno
era un ambito legittimo — c'era la costante, c'era il validatore che la accettava, c'era il test che
lo verificava. I due lati erano d'accordo ciascuno con se stesso, ed è la forma di bug che nessuna
delle due metà può vedere da sola.

Quindi il test che lo chiude non sta né di qua né di là: `EveryConsentScopeIsAcceptedByTheDatabaseTest`
li mette uno contro l'altro. Da una parte chiede al repository quali stringhe manda *davvero* al
database — un finto `JdbcTemplate` che registra gli argomenti, così ogni ambito passa per il
validatore vero invece di essere letto come testo; dall'altra legge l'ultimo `chk_health_consent_scope`
scritto nelle migrazioni, **in ordine numerico di versione** e non alfabetico, perché V9 viene prima
di V90 solo in uno dei due ordini e sbagliarlo vorrebbe dire leggere un vincolo sostituito. Tolta
V94, è rosso su `'sleep'` con il nome dell'ambito nel messaggio: visto fallire prima di essere
tenuto.

**E la riga sotto ai comandi era attaccata al bottone.** *«Gestisci l'accesso... è troppo attaccato
al bottone.»* Un `<p>` porta il margine di default del browser — un `em` del proprio corpo, cioè
quattordici pixel a `font-size: 14px` — e sotto a un bersaglio alto 44 non bastano a dire che
comincia un'altra cosa: si legge come la didascalia del bottone. Classe propria e ventisei pixel.
È la stessa aria chiesta due giorni fa per i collegamenti rapidi, nel punto che era rimasto fuori.

## 2026-09-21 — I collegamenti rapidi servono soprattutto quando il permesso è negato

*«Ma i collegamenti possono essere utili anche in caso di permessi negati come in quel caso?»* Sì, e
in quel caso più che nell'altro. Guardandoci, il riquadro aveva un difetto e il ponte ne aveva un
altro: tre cose in una.

**Il riquadro si apriva per un motivo solo.** Era nato per *«non ci sono allenamenti»* — una lettura
riuscita che ha trovato zero — e restava chiuso su tutto il resto, incluso il permesso negato.
Eppure è lì che i due bottoni sono la risposta: la carta dice «Accesso non autorizzato o revocato.
Controlla i permessi salute del telefono» e poi lascia l'atleta a cercarsi da solo una schermata che
su Android 14 non è nemmeno un'app. Un messaggio che nomina un posto senza portarci è metà
istruzione. Adesso il riquadro si apre anche lì — sia quando sono gli allenamenti a essere rifiutati
(`failed === 'PERMISSION'`), sia quando è tutta la lettura a cadere prima, che è il caso in cui non
si vedeva niente del tutto.

E con parole diverse, perché «nessun allenamento trovato sul telefono» sopra a un permesso negato
manda a sistemare la cosa sbagliata: due righe, una per motivo, e per ciascuna la versione del
magazzino che ha risposto. Le due assegnazioni stanno nello stesso ramo — `openHint(true)` e
`openHint(false)` scrivono tutte e due — che è la regola già scritta per la finestra di conferma: chi
rinomina rimette a posto, altrimenti la prossima volta si legge la frase della volta prima.

**Una delle due righe non arrivava a nessuno.** Lo script riscriveva `[data-health-hint-how]` con le
parole del magazzino giusto, e quell'attributo nel markup non c'è mai stato: `querySelector` tornava
`null`, la sostituzione non faceva niente, non falliva, e su un iPhone si leggevano le istruzioni per
Health Connect — cioè esattamente *«un'istruzione sbagliata costa più di una assente»*, la cosa che
quella riga era stata scritta per evitare. I due lati erano d'accordo ciascuno con se stesso: il
markup aveva le sue frasi, lo script il suo elenco di selettori, e nessun test li metteva uno contro
l'altro. Adesso uno lo fa: ricava i selettori dal sorgente dello script e chiede che ognuno esista
nella pagina resa.

**E il sonno su Android non ha mai potuto funzionare.** `READ_SLEEP` non era dichiarato nel manifest
del plugin. Health Connect non concede un permesso che l'app non dichiara, quindi la richiesta
tornava senza, `readSleep` finiva sempre in `PERMISSION` — e la pagina quel fallimento lo ingoia di
proposito, perché il sonno non deve bloccare passi e allenamenti. Nessun errore da nessuna parte,
solo una tabella delle notti sempre vuota, che è indistinguibile da un telefono che non registra il
sonno.

L'elenco dei permessi nel test era scritto a mano, ed è la forma di regola che questo progetto ha già
visto rompersi: copre i casi che esistevano quando è stata scritta. Adesso i permessi si ricavano dal
plugin — è lui a decidere cosa chiede — e il manifest deve contenerli tutti; `READ_EXERCISE_ROUTES`
resta l'unica assenza asserita a mano, perché è il permesso che non vogliamo. Tolto `READ_SLEEP` il
test va rosso nominandolo: visto fallire prima di essere tenuto.

**Non verificato qui:** che con il permesso dichiarato Health Connect lo conceda davvero, e che le
notti arrivino. Si vede solo su un telefono, con un APK nuovo — quello installato adesso non dichiara
`READ_SLEEP` e per il sonno continuerà a non funzionare comunque lo si prema.

## 2026-09-21 — Due sedute nello stesso giorno erano un punto solo

*«Ho fatto due sedute, nella seconda ho aumentato i carichi ma non vedo nulla in trend carichi.»*
Il foglio rispondeva *«servono almeno due sedute con un carico segnato»* a chi ne aveva appena fatte
due, con i carichi segnati, e le aveva pure finite tutte e due.

**Il conto raggruppava per data solare.** `conStorico` teneva una mappa per `LocalDate` e ci metteva
la serie più pesante del giorno: due sedute dello stesso giorno finivano nello stesso mucchio e
diventavano un punto. Con un punto solo non c'è un andamento — la soglia è giusta, è il conto che
vedeva una seduta dove ce n'erano due.

Quello che lo rende un difetto e non una scelta è che **le altre due viste sullo stesso dato
contano già per seduta**: la miniatura nella carta dell'esercizio e il grafico della scheda leggono
`loadTrendOfPlan`, che nel database fa `GROUP BY e.planExerciseId, s.startedAt`. Il foglio era
l'unico a contare in un altro modo, quindi i tre non potevano che dire cose diverse sullo stesso
esercizio — e il foglio, che è quello con le ripetizioni e il dettaglio, era quello sbagliato.

Adesso la chiave è la seduta, per id e non per istante: `LoadSet` porta anche
`sessionId`, e il raggruppamento sta in `LoadTrendView.fromSets`, cioè accanto alla vista che
costruisce invece che dentro al servizio. Il giorno resta l'etichetta, perché è quello che si legge
su un asse; **due sedute dello stesso giorno portano la stessa data due volte**, e va bene così: a
distinguerle è il carico, che è la cosa di cui parla il foglio. Metterci anche l'ora sarebbe
precisione comprata dove nessuno l'ha chiesta.

**E l'ora, quando il giorno non basta.** *«Metti anche l'ora quando è lo stesso giorno.»* Due righe
con la stessa data in un elenco di date si leggono come una ripetizione, non come due sedute. L'ora
compare **solo lì**: su giorni distinti sarebbe rumore sotto a ogni pallino. La decisione è una
proprietà dell'*elenco* e non della singola riga — una seduta non può sapere da sola se un'altra le
sta accanto — quindi si prende una volta in `LoadTrendView.fromMoments`, che è anche il posto dove
sono confluite le due copie identiche del taglio della finestra: la seconda era nata copiando la
prima, e due conti uguali scritti due volte sono due conti che prima o poi divergono. Che è
esattamente quello che era successo al terzo.

Il raggruppamento era dentro al servizio e quindi raggiungibile solo con un database — cioè, qui,
non raggiungibile: tutto quello che apre un database è `@RequiresDocker` e si salta da solo. Spostato
nel DTO si prova con quattro righe finte e nessuna infrastruttura, ed è il motivo per cui è stato
spostato. Rimesso il raggruppamento per giorno, il test va rosso sulla frase esatta del difetto:
visto fallire prima di essere tenuto.

**Una prova che passava aperta, per la decima volta o giù di lì.** La prima versione del controllo
sull'ora cercava «21 set, 10:00» in tutta la pagina resa, ed era verde anche con le righe
dell'elenco ancora senza ora: le due date compaiono anche sotto al grafico. Vista passare su un
template mutato, poi ristretta all'elenco di cui parla. È la regola di casa — *restringi il testo che
cerchi alla cosa di cui stai parlando* — e vale anche per le asserzioni su una presenza, non solo su
un'assenza.

**Come è stato trovato:** dai log HTTP di produzione, non indovinando. Alle 14:30:37 un `execute`
della scheda, quattro salvataggi, `finish` alle 14:31:05; alle 14:31:19 un secondo `execute`, un
`raise/confirm`, altri salvataggi, `finish` alle 14:31:37; e alle 14:31:47 il `GET .../trend` che ha
prodotto lo screenshot. Due sedute, tutte e due finite, tutte e due dentro allo stesso minuto — cioè
esattamente il caso che il raggruppamento per giorno non sapeva contare.

## 2026-09-21 — Il verso dell'andamento, accanto alla voce che lo apre

*«Metti delle piccole icone se il trend è positivo o negativo o stabile. Icona verde, rossa o blu.
In base al trend.»* Sta nella riga «TREND CARICHI», fra la parola e la freccia: è la risposta breve
alla domanda a cui il foglio risponde per esteso, e dice se vale la pena aprirlo.

**Due segni e non tre, ed è un cambio di idea dentro alla stessa giornata.** Il primo giro ne aveva
tre — verde, rosso e un blu per il carico fermo — e l'argomento era che senza il terzo «fermo»
sarebbe stato l'assenza di icona, indistinguibile da «non ci sono ancora due sedute». Respinto:
*«anzi per quelle stabili non metterei nessuna icona»*. Quindi il segno compare **solo dove c'è un
cambiamento da guardare**, e la riga resta pulita quando non è successo niente.

**La conseguenza è voluta e va scritta**, perché è la stessa cosa che l'argomento di prima diceva di
evitare: il carico fermo e l'esercizio con una seduta sola diventano la stessa assenza, e a
distinguerli è il foglio che si apre. La riga adesso risponde a una domanda sola — «c'è un
cambiamento da guardare?» — e a quella l'assenza risponde bene. Il blu (`--steady`) è stato tolto
con l'icona: un token semantico che non colora più niente è un colore che il prossimo trova e
reinventa leggermente diverso.

**Il nome dell'icona è un'espressione dentro al `th:replace`, e non due `th:if`.** Sullo stesso tag
l'inclusione pesa 100 e la condizione 300: con due `th:if` uscirebbero tutte e due le icone, una
dopo l'altra, e non andrebbe in rosso niente. E la condizione che decide *se* il segno esiste sta
nel frammento e non nei tre punti che lo chiamano: tre condizioni uguali scritte in tre posti sono
tre condizioni che prima o poi divergono — è la stessa ragione per cui il taglio della finestra è
finito in un posto solo due commit fa. È la trappola in cima a `CLAUDE.md`, ed è anche il
motivo per cui il test *rende* invece di leggere il markup — e conta gli `<svg>` dentro alla voce,
che è l'asserzione che quella trappola la vede.

**Rivive del codice che era morto.** `loadTrends` e `loadTrendsOfPlan` finivano nel modello di
quattro handler e **nessun template le leggeva**: da quando la miniatura è stata tolta dai titoli
(v1.5) erano una query per pagina buttata via. Adesso sono quello che colora il segno, in tutte e
tre le schermate che hanno la voce — tracker, scheda in lettura, costruttore — perché le tre pagine
non possono dire cose diverse sullo stesso esercizio.

Reso e guardato, in tutti e due i temi e anche con la riga senza segno: freccia su verde, giù
rossa, e niente dove il carico non si è mosso. `display: block` sull'svg, altrimenti la scatola di riga tiene lo spazio dei discendenti che non ci sono e il
flex centra quella invece dell'icona — su una riga alta 44 si vede.

## 2026-09-21 — L'icona condividi è sempre colorata, e la regola che lo dice vince davvero

*«L'icona condividi deve essere sempre colorata.»* Non lo era: nello storico usciva
nell'inchiostro della pagina, sulla carta dell'ultima seduta nell'accento. Lo stesso comando di due
colori a due schermate di distanza, e nessuna delle due era una decisione.

**Misurato prima di toccare niente**, con un browser e `getComputedStyle`: `rgb(242,243,247)` sulla
prima, `rgb(255,0,159)` sulla seconda. È la regola di casa — *il valore che conta è quello
calcolato, non la regola che hai scritto* — e qui era l'unico modo di vedere il difetto, perché nel
foglio di stile le due regole giuste c'erano tutte e due.

**La causa è la trappola della specificità, vista dai bottoni.** `button.history-share` pesa 0-1-1.
`button.orb-x`, che dà alla X il colore dell'inchiostro, pesa 0-1-1. A parità vince chi viene dopo,
e l'orb-x sta seimila righe più in giù: il colore dello storico spariva. `button.session-share`
sopravviveva solo perché sta ancora più sotto — cioè una delle due era giusta per caso, decisa dalla
riga in cui era scritta e non da quello che diceva. E `.orb-x:hover` pesa 0-2-0, più di tutte e due:
sotto al dito perdevano il colore anche quando ce l'avevano, e su un telefono lo stato `:hover`
resta appiccicato dopo il tocco.

Adesso è **una regola sola**, dopo l'orb-x, con un antenato nel selettore e non un nome di classe
più lungo: `button.orb-x.history-share` pesa 0-2-1 e batte `button.orb-x`, e la variante `:hover`
pesa 0-3-1 e batte `.orb-x:hover`. Le due regole di prima tengono le loro misure e non parlano più
di colore — un colore deciso in due posti è un colore che prima o poi ne dice due.

**Il test calcola la cascata invece di cercare una frase.** Un controllo che cercasse
`color: var(--accent)` accanto a `.history-share` sarebbe stato verde per tutto il tempo in cui il
difetto è esistito: la regola c'era, semplicemente perdeva. `ShareIsAlwaysColouredTest` raccoglie
dal foglio vero tutte le regole che assegnano `color` e che si applicano davvero a quel bottone, le
ordina per specificità e poi per posizione, e guarda chi vince — da fermo e sotto al dito, che sono
due domande diverse. Un selettore con un antenato che nomina uno dei due bottoni **fa fallire il
test** invece di essere saltato in silenzio: saltarlo lo renderebbe verde su un colore sbagliato,
che è esattamente il modo in cui questo controllo potrebbe marcire. Rimessa la forma di prima, è
rosso dicendo quale regola vince — e dice `button.orb-x`, cioè il difetto vero.

Reso e guardato: le due icone nell'accento, la X accanto nell'inchiostro. E il conto del test dà la
stessa risposta del browser, che è la seconda prova che serviva.

## 2026-09-21 — Ogni riquadro è una tessera, e adesso si vede

*«Dai ai box un effetto metallico, sopraelevato come tessere di un domino, 4px di spessore,
illuminazione e ombre realistiche, le card devono essere tutte così, mettilo come regola.»*

**La macchina c'era già tutta.** `--metal-face` (tre strati: la spazzolatura, la lucentezza ancorata
al bordo alto, lo spegnimento ancorato a quello basso), `--lift-edge` (quattro gradini da un pixel,
cioè i quattro pixel di spessore), `--edge-lit`, `--shadow-card`. E `.card` li usava tutti e
quattro. Semplicemente **non si vedeva**, ed è il modo in cui un difetto di questo tipo sopravvive
per mesi: non rompe niente, non va in rosso, la pagina si disegna. Reso e guardato, la tessera c'era
— schiacciata.

**Il motivo è uno solo: la faccia era del colore della pagina.** `--solid: var(--surface-2)`, cioè
`#0e1625`, su un fondo `#0b1220`: due scuri che a occhio sono lo stesso. Un fianco scuro fra due cose
scure non è uno spessore, è niente. La faccia adesso è `--surface` (`#131b2a`), che dal fondo si
stacca — e da lì in poi i quattro gradini hanno qualcosa da cui scendere.

Le altre due cose che mancavano, trovate guardando:

- **Una tessera sopra a un'altra tessera** aveva la stessa faccia di quella sotto, quindi spariva
  dentro. È il caso di ogni esercizio dentro alla scheda, cioè la schermata da cui è arrivata la
  segnalazione. `.card .card` prende un gradino di chiaro, come si impilano gli oggetti veri.
- **La rampa partiva troppo in alto.** Il primo gradino era a 90% verso il nero mentre il fondo
  della faccia è già sceso del 17%: il fianco cominciava *più chiaro* della faccia che lo sovrasta,
  cioè un filo di luce dove doveva esserci uno spigolo in ombra. Adesso parte a 80 e arriva a 44.

Nel tema chiaro la stessa rampa, ma corta — 93 a 75. Su una faccia bianca il 44% verso il nero è un
grigio medio, e una tessera il cui spessore è più scuro del piano su cui poggia non si legge come
sollevata: si legge come un buco.

**I bottoni restano fuori, e non è una dimenticanza.** Un comando è una superficie sola — faccia e
ombra, nessun gradino — e `ButtonDominoStyleTest` lo tiene già. La tessera dice «questo è un
oggetto», un bottone dice «premimi», e sono due frasi diverse.

**La regola sta in `CLAUDE.md`** perché è stata chiesta come regola, e ha la sua metà meccanica in
`DominoTileStyleTest`: quattro gradini, l'ultimo a `4px 4px`, in tutt'e due i temi, la faccia più
chiara del fondo (confrontando le luminosità vere dei due esadecimali, non la frase che li descrive)
e la tessera annidata con una faccia sua. Rimesso `--surface-2` sulla carta, il test è rosso
dicendo *«la faccia (--surface-2) deve staccarsi dal fondo»* — cioè il difetto vero, con il suo nome.

Ma i numeri giusti li ha decisi il rendering, non il test: due giri, in tema scuro e in tema chiaro,
perché è una regola che si verifica solo guardandola.

## 2026-09-21 — Un pacchetto iOS non firmato, e la correzione di una cosa che avevo detto sbagliata

*«Riesci a mandarmi la build per iOS?»* → *«Mi serve solo per test»* → *«Non devo mettere su
store»* → *«Non ci credo che serve per forza un Mac»* → *«Per ora non voglio pagare»* →
*«Proviamo side»*.

**La cosa detta sbagliata, prima di tutto.** Avevo risposto *«senza un Mac non c'è modo»*. È falso,
e in un modo che avrei dovuto vedere: serve macOS **da qualche parte nella catena**, non una
macchina di proprietà — e questo repository un Mac lo affitta già a ogni esecuzione, il runner
`macos-15` su cui gira il job iOS. Anche il materiale di firma si produce senza: la CSR con
`openssl`, il resto dal portale web. Quello che davvero non si aggira è **la firma di Apple**, che è
una regola di Apple e non un limite tecnico.

**Quindi il workflow produce un `.ipa` non firmato.** Compilato per il dispositivo — non per il
simulatore, che è quello che c'era e che non gira su nessun telefono perché è un'altra architettura
— impacchettato in un `Payload/` dentro a uno zip, e pubblicato sulla release fissa `ios-unsigned`.
Non firmato **è il punto e non una mancanza**: lo rifirma chi lo installa, sul proprio computer, con
un Apple ID gratuito, e l'app dura sette giorni.

Come l'APK Android, si pubblica **solo su `workflow_dispatch`**: una pull request non sostituisce il
pacchetto che qualcuno sta provando in quel momento. Il test lo ricava dai passi che cominciano per
`Publish` invece di elencarli, così un passo aggiunto domani senza quella condizione lo fa fallire
invece di sfuggirgli — e non conta quanti sono, perché un conto fissato si rompe proprio sul
cambiamento che dovrebbe lasciar passare.

**L'attesa su HealthKit, scritta come attesa.** Le capability di un "personal team" gratuito sono un
sottoinsieme e il permesso salute non è fra quelle: `App.entitlements` chiede
`com.apple.developer.healthkit`, un profilo gratuito non lo concede, e lo strumento di firma quasi
certamente lo toglie per riuscire a firmare. L'app dovrebbe installarsi con la carta salute che dice
«dati non disponibili su questo dispositivo». **Non è un fatto misurato**: nessuno l'ha eseguito. Se
va diversamente va scritto qui, perché cambierebbe quello che `docs/MOBILE.md` dice al prossimo.

**E la strada che non costa niente resta un'altra**, ed è quella giusta per quasi tutto: aggiungere
il sito alla schermata Home. Il manifest dichiara già `display: standalone` e i tre meta
`apple-mobile-web-app-*` sono su ogni pagina, quindi si apre a schermo pieno con la sua icona. Tutto
funziona tranne il ponte salute, che in Safari non esiste — e la carta lo dice invece di lasciare un
bottone morto. Il sideload serve a provare **il contenitore**, che è una cosa più stretta.

Il gate iOS vero resta aperto e la sua condizione non cambia: il lettore del sonno HealthKit l'ha
visto solo un compilatore, e per chiuderlo servono un iPhone **e** il Developer Program, non l'uno
senza l'altro.

## 2026-09-21 — La generazione del consiglio è il prompt, non un numero da ricordarsi

*«Ma a cosa mi serve se tanto lo posso fare soltanto da codice?»* → *«Ma è così necessario?»* →
*«Sì, fallo automatico, l'importante è che non incida sui costi.»*

**La domanda era giusta, e una delle obiezioni era fondata a metà.** «Al deploy la cache si
invalida comunque» sarebbe vero se fosse una cache in memoria: non lo è. I consigli stanno in
`dashboard_comments`, una tabella, perché il consiglio è dell'atleta e deve essere lo stesso
stamattina sul telefono e stasera dal browser — non può cambiare perché il container si è
riavviato. Una cosa che sopravvive ai riavvii per scelta ha bisogno di un modo esplicito per dire
«questa è vecchia».

**Quel modo era un numero alzato a mano**, `ADVICE_GENERATION = "g14"`, difeso da un test che
ricordava di alzarlo. È stato dimenticato lo stesso, almeno due volte, e la seconda l'ha riferita
l'atleta: *«lo vedo sempre uguale»*, su una correzione live da ore. **Un passo umano difeso da un
promemoria resta un passo umano, e il promemoria è la prova che il passo non doveva esserci.** È la
stessa forma di difetto che questo progetto ha già chiuso altrove rendendo meccanico ciò che era
scritto.

Adesso la generazione **è** il prompt: otto cifre di `COMMENT_RULES + JUDGE_BY_EXERCISES`, calcolate
una volta all'avvio. Cambi una parola nelle istruzioni e la chiave si muove nello stesso commit;
rinomini un metodo o scrivi un commento e non si muove niente, quindi a nessuno viene riscritto un
consiglio per nulla.

**La condizione posta era «non deve incidere sui costi», e il rischio è l'opposto di quello che
sembra.** L'impronta non entra nel prompt, quindi zero token, e provoca le stesse riscritture di una
generazione alzata a mano — una per casella per atleta che apre la dashboard, dopo un rilascio che
ha davvero cambiato le istruzioni. Il pericolo vero è che ci finisca dentro qualcosa che **si
muove**: una data, un id dell'atleta, un numero casuale. Allora ogni visita troverebbe una chiave
diversa da quella salvata e riscriverebbe tutte e cinque le caselle — cinque chiamate per apertura,
contro un tetto di venticinque interazioni al giorno. Sarebbe una bolletta, non una frase sbagliata,
e guardando lo schermo non si vedrebbe niente. Per questo il test asserisce la forma `^p[0-9a-f]{8}$`
prima ancora del resto, ed è la prova che ho visto fallire per prima mettendoci dentro una
`LocalDate.now()`.

**Cosa copre e cosa no.** `COMMENT_RULES` è il prompt di sistema e `JUDGE_BY_EXERCISES` è la regola
che viaggia dentro al contesto: sono i due testi che dicono al modello *come* rispondere. Il tono
resta fuori, perché è una scelta dell'atleta e non del codice — **ed è un buco che c'era già**: oggi
cambiare tono non fa riscrivere il consiglio. Scritto qui invece che sistemato in silenzio, perché
non è quello che era stato chiesto.

**Tre prove hanno dovuto seguire, e una è stata tolta.** `ThePromptAndItsGenerationTest` è sparito
con la costante che sorvegliava: non aveva più niente da ricordare. `ScheduleFingerprintTest` e
`PlannedSessionTest` leggono il nome nuovo. E in `ThePaceIsGivenNotDerivedTest` è caduto il
controllo «la generazione è almeno g12, altrimenti le frasi con il 5:11 dentro tornano buone»: al
suo posto c'è il commento che spiega **dove è andata a finire la garanzia**, perché una prova tolta
in silenzio è una regola che scompare. Con l'impronta calcolata dal testo, una frase scritta contro
il prompt che ricavava il passo porta per costruzione un'impronta diversa, e l'unico modo di farla
tornare valida è rimettere quel testo — cioè annullare la correzione che le altre due asserzioni di
quella classe sorvegliano.

## 2026-09-21 — Il coach sa quanto hanno dormito, e non gliel'ha detto l'atleta

*«Come migliorerei i consigli?»* La risposta non era una diciassettesima regola nel prompt: quello
ne ha già sedici, il divieto di frasi che andrebbero bene per chiunque, la separazione fra «i dati
dicono cosa è successo» e «la conoscenza pubblica dice cosa significa», e persino la frase
precedente data al modello con l'istruzione di non ripeterla. **Non manca istruzione. Mancavano
fatti.**

**Sonno misurato e passi erano mostrati e basta.** Una tabella in Connessioni, una casella sulla
home, e niente che li portasse davanti a chi scrive i consigli. Era una decisione aperta e scritta
— non una dimenticanza — e la ragione per chiuderla è che il coach conosceva il sonno
**dichiarato** nel check-up e nient'altro: *«hai dormito 5h40 per tre notti e martedì hai spinto il
ritmo»* era una lettura che non poteva fare.

`RecoveryFacts` è una classe e non un metodo privato, per la regola che questo progetto ha già
pagato: un blocco scritto dentro a un servizio raggiunge quella superficie e nessun'altra — è così
che le caselle hanno avuto le date segnate e la chat no. Un test tiene che lo chiamino tutte e due.

**I conti si fanno in Java**, e sono quattro decisioni, non una formattazione:

- **La media dice su quante notti è calcolata.** Senza, una media su due notti si legge come una
  media su sette: è la differenza fra «dorme poco» e «ha dormito poco due volte».
- **Il giorno in corso non conta per i passi.** Alle nove del mattino sono tremila, e un consiglio
  costruito lì sopra sta leggendo un giorno a un terzo. Il numero che cresce l'atleta lo vede sulla
  home, dove non è una conclusione.
- **Due sorgenti sullo stesso giorno sono la più alta, non la somma.** La tabella tiene una riga per
  atleta, provider e giorno: telefono più orologio darebbero ventimila passi a chi ne ha fatti
  diecimila. È lo stesso ragionamento per cui il lettore nativo unisce gli intervalli di sonno
  sovrapposti invece di sommarli.
- **Senza letture il blocco non c'è**, nemmeno per dire che non ci sono letture: sarebbe una riga
  pagata a ogni chiamata per una cosa che il coach non può cambiare.

**E una riga tiene separate due risposte alla stessa domanda.** Il check-up chiede *come* hai
dormito e riceve un giudizio; qui c'è un numero misurato. Possono divergere onestamente, e il prompt
lo dice: sette ore vissute male sono un dato, non un errore da correggere. È la trappola *«uno stato
non può rispondere a due domande»* vista dal lato del prompt — e la ragione per cui le due cose non
sono state fuse in un unico «sonno».

**Deliberatamente fuori da questo cambiamento:** il sonno e i passi **non entrano nella prontezza né
nel carico** — restano mostrati, e questo tocca solo cosa il coach *sa*, non cosa l'applicazione
*calcola*. E il **trend dei carichi** non è nel prompt: è per esercizio, e quali esercizi mandare e
quanti è una domanda di design che merita la sua decisione, non una riga infilata qui.

Una nota su come è andata: il primo test l'ho scritto con la media sbagliata a mano — 6h20 invece di
6h26 — ed è andato rosso sul mio errore, non sul codice. È il motivo per cui i conti stanno in Java e
non nel prompt: se li sbaglio io con tre numeri davanti, un modello li sbaglia con sicurezza.

**Il prompt è cambiato, quindi tutti i consigli in archivio si riscrivono** alla prima apertura
della dashboard. Non c'è niente da alzare a mano: `PROMPT_FINGERPRINT` se n'è accorto da solo — è la
prima volta che il meccanismo fatto un'ora fa paga.

## 2026-09-21 — La sessione resta in memoria, di proposito

*«Sarebbe bello averlo ma ho paura possa compromettere la sicurezza.»* La paura era fondata e la
proposta era mia: l'ho ritirata.

**Il contesto.** La sessione HTTP vive nella memoria del container — nessun `spring-session`, nessun
session store. Quindi ogni riavvio disconnette chi non ha spuntato «mantieni l'accesso», e una
seconda istanza non riconoscerebbe i cookie della prima. Spostarla su database toglieva il primo
fastidio; è stata respinta per quello che aggiungeva.

**Il termine di paragone giusto è `persistent_logins`**, che nel database c'è già. Tiene il token in
chiaro — è il contratto di Spring, non una scelta — ma con due protezioni prese apposta: **ruota a
ogni uso**, quindi un cookie rubato smette di funzionare appena una delle due parti lo riusa, e
**il furto è rilevabile**, perché una serie valida con un token vecchio fa invalidare l'intera serie.
La migrazione `V49` lo dice per esteso, e spiega che lo schema a hash senza tabella era più semplice
ed è stato scartato: *«su un'applicazione che tiene pesi, infortuni e frequenze cardiache, no»*.

**Una sessione in `SPRING_SESSION` non ha nessuna delle due.** L'id sta in tabella in chiaro, non
ruota mai, e usarlo non lascia traccia di conflitto. Il confronto, per intero:

| | in memoria (oggi) | sessione su DB | `persistent_logins` |
|---|---|---|---|
| dove vive la credenziale | RAM | tabella | tabella |
| ruota | — | no | a ogni uso |
| furto rilevabile | — | no | sì |
| revoca | riavvio | DELETE | DELETE |
| vita utile se rubata | finché la sessione vive | 30 min di inattività | fino al primo uso legittimo |

Quindi la mossa sarebbe stata **aggiungere al database una credenziale al portatore più debole di
quella che ci era già stata messa dopo averci ragionato**, e allargare il bersaglio a un backup, un
dump, una replica in lettura, un'iniezione SQL: chi legge quella tabella entra come chiunque, senza
password.

**E il beneficio sparisce nello scenario reale.** L'unico argomento a favore era il logout a ogni
rilascio; con i rilasci che diventano rari, diventa raro anche quello. Il fastidio ha già la sua
cura, ed è quella progettata meglio: «mantieni l'accesso».

**Cosa resta vero.** Il lucchetto dell'istanza singola non si sarebbe mosso comunque — le altre due
cause, i tetti AI nel processo e i job notturni senza scheduler, restano — quindi nemmeno facendolo
si sarebbe potuto scalare. Il giorno che servisse davvero, la risposta non è una sessione JDBC nuda:
o sticky session sul proxy, o un id di sessione **hashato** in tabella, che vuol dire scrivere il
repository a mano ed è la stessa cura già scelta per il remember-me.

**Scritto qui perché un buco non scritto è un difetto da riscoprire.** Fra sei mesi «le sessioni sono
in memoria» sembrerà una dimenticanza a chiunque la trovi, e la prima reazione sarà spostarle.

## 2026-09-21 — Una schermata vuota che dice solo che è vuota

Il giro da utente nuovo si è fermato due volte sulla stessa cosa, e sono le **prime due schermate**
che si incontrano dopo la registrazione.

**`plan.empty=Nessuna scheda.`** Tre parole, un punto, e niente. Sulla pagina delle schede il «+»
sta venti pixel più su, quindi il danno è piccolo; sulla **home** la stessa chiave finisce dentro la
carta delle schede, che senza schede non ha nemmeno un collegamento — «Vedi tutte» compare solo
quando ce ne sono più di tre. Lì era un vicolo cieco con l'aria di una risposta.

**`dashboard.empty.body=Importa i tuoi file .FIT e la dashboard si popolerà.`** Peggio, perché
*sembra* utile. Le vie per cui un allenamento entra qui dentro sono tre — eseguire una scheda (che
scrive la riga di attività a «Termina Allenamento»), l'importazione di un file, Strava o la salute
del telefono — e la frase nominava **l'unica che richiede un orologio e un file esportato**, cioè la
più lontana da chi si è appena registrato. Senza collegamento: `/import` si raggiunge dal menu, che
è dietro a un bottone in fondo allo schermo, su una pagina che sta dicendo di non sapere cosa fare.

**La regola, scritta in `CLAUDE.md`:** una schermata vuota non si ferma sull'assenza — o nomina
l'azione, o dice come lo spazio si riempie — e se l'azione non è su quello schermo, è un
collegamento.

**Cosa dicono adesso.** La dashboard vuota dice cosa comparirà e che la via più corta non richiede
niente («eseguire una scheda in palestra»), e porta tutte e tre le vie come collegamenti — `/plans`,
`/import`, `/connections`. La carta delle schede sulla home ha la sua chiave separata,
`plan.empty.home`, perché lì «qui sopra» non esiste, e sotto ha il collegamento a `/plans/new`.

**Due chiavi in più sono state sistemate perché il test le ha trovate**, non perché fossero nel
giro: `planned.empty` («Non hai ancora programmato nulla.») e `weight.empty` («Non hai ancora
registrato nessun peso.»). Erano lo stesso difetto, e un test con l'eccezione ritagliata sui due
casi che avevo già in mano sarebbe stato la trappola di casa — *una regola scritta per l'unico caso
che esiste si rompe il giorno che ne compare un secondo*. Adesso nominano il calendario qui sopra e
il modulo qui sopra.

**Il test, e quanto vale davvero.** `AnEmptyStateSaysWhatToDoTest` legge i due pacchetti, prende
ogni chiave il cui ultimo segmento comincia per `empty`, e chiede **o** un imperativo del suo
vocabolario **o** una seconda frase. L'una *o* l'altra, e non una sola delle due, perché le due
schermate vuote migliori dell'applicazione fanno cose diverse: `history.empty` dice «Premi «Esegui
scheda»», `memory.empty` dice che le note «compaiono man mano che ti alleni». Un criterio solo ne
boccerebbe una.

Due eccezioni, con il motivo accanto: `plan.exercise.emptyTitle` è l'intestazione e non il corpo,
`import.upload.empty` è il rifiuto di un file caricato vuoto. Un secondo controllo ritaglia i due
elementi di cui si parla — la `<section class="card dashboard-empty">` e i paragrafi della carta
schede che portano `th:if="${#lists.isEmpty(plans)}"` — e chiede i collegamenti lì dentro e non nel
file: un `contains` su tutta la pagina della dashboard troverebbe `@{/import}` nel menu e resterebbe
verde il giorno che sparisce da qui.

**Quello che il test non sa fare, e non finge di sapere.** Nessuna scansione di testo giudica se una
frase è *utile*; sa dire se è una negazione secca, che è la forma in cui il difetto si è presentato
tutte e quattro le volte. È un pavimento. Il prezzo è che un imperativo nuovo non in elenco fa
diventare rosso il test su una frase corretta: si aggiunge la parola, una riga, ed è il costo di un
controllo che non ha opinioni. Verificato togliendo la correzione quattro volte — `plan.empty` muto
in italiano, muto in inglese, il collegamento `/import` via dalla dashboard, il collegamento
`/plans/new` via dalla carta — e guardandolo diventare rosso ogni volta.

**Non fatto, di proposito:** la beta chiusa resta com'è. Ci si registra, l'account nasce `PENDING` e
qualcuno lo attiva a mano; `registration.pending`, `login.pending` e il README lo dicono tutti e tre
con le stesse parole. Il giorno che la beta apre, sono tre posti da cambiare insieme.

## 2026-09-21 — Il monitor nutrizionale sottrae l'allenamento, e la carta dice quale numero sta guardando

*«Nelle giornate in cui c'è un consumo di calorie attive in allenamenti, il monitor nutrizionale
deve essere composto: calorie effettive (assunte − consumate), calorie assunte, calorie consumate.
Se non ci sono calorie consumate allora rimane esattamente come è ora.»*

**Il numero c'era già, dall'altra parte della pagina.** «Bruciate in allenamento» è una casella
dell'anello, e il monitor nutrizionale mostrava le assunte contro il bersaglio: due cifre che si
riferiscono alla stessa giornata, a due schermate di distanza, con la sottrazione lasciata a chi
legge. Adesso la fa la carta.

**Perché non è un'espressione dentro alla pagina.** La sottrazione è un metodo — `CalorieBalance`,
con `netKcal()` e `hasBurn()` — e non un `${a - b}` in un attributo Thymeleaf. Una sottrazione
scritta lì non si interroga, non si può tenere con un test, e chi la legge non sa da dove vengono i
due addendi. È lo stesso motivo per cui i numeri non li deriva il modello.

**Zero speso non è una spesa da zero.** `hasBurn()` è falso a zero, e questo è quello che tiene la
promessa «rimane esattamente come è ora»: senza allenamento la carta mostra il numero solo con il
suo bersaglio, come prima. Tre righe di cui due dicono zero spiegherebbero una sottrazione che non
è avvenuta.

**Il netto negativo resta negativo.** Un'ora di corsa prima di colazione è meno 600, ed è un fatto
vero della giornata. Azzerarlo sarebbe inventare un pasto. È la stessa regola per cui `DailyEnergy`
non somma il metabolismo basale: un numero comodo messo accanto a quello che si è mangiato viene
letto come un permesso.

**Il tetto è scritto una volta sola, accanto alla cifra grande** — e ci è tornato dopo un giro
dall'altra parte, che vale la pena raccontare perché la ragione per cui se n'era andato resta vera.
L'obiettivo è il tetto di *quanto mangiare*, calcolato dal profilo e non dall'allenamento: accanto a
un numero da cui la corsa di stamattina è già stata tolta si legge «puoi mangiarne altre 491», che
non è quello che dice. L'ho quindi messo sulla riga delle assunte. Richiesta: *«deve mostrare
NUM/valore obiettivo, come era già prima»* — è la carta di chi la legge, e quella è la sua scelta,
non un difetto da correggere di nascosto. Quello che il test tiene adesso è che sia scritto **una
volta**: su tutte e due le righe sarebbe lo stesso 2000 a due centimetri di distanza, ed è anche lo
spazio che permette alla colonna delle cifre di stare dove è stata chiesta.

**Dove entra, e perché in un posto solo.** `NutritionCardModel`, che è la classe nata apposta
perché questa carta la disegnano due controller — la home con la pagina, e ogni azione sulla carta
che la riscambia da sola. Un attributo messo su uno e non sull'altro è un pezzo che c'è
all'apertura e sparisce al primo tocco: è esattamente così che era sparito il bottone della foto.

### Il riquadro, riscritto in tre passaggi con la persona davanti

Tre richieste in fila, ognuna sulla precedente, e vale la pena scriverle tutte e tre perché la
terza si capisce solo con le prime due.

1. *«Numeri allineati a destra ma devono essere tutti allineati sul loro bordo sinistro.»*
2. *«Le scritte allineate al bordo sx del box, i numeri immagina come ci fosse una linea invisibile
   al centro del box, devono essere allineati a quella.»*
3. *«I numeri allineati alla prima cifra ma più spostato verso bordo dx.»*

Poi una quarta, con il rendering cerchiato in rosso e in verde:

4. *«La cifra deve essere allineata al titoletto, essere più grossa e mostrare NUM/valore obiettivo,
   come era già prima»*, e *«i numeri devono stare più a destra»*.

Il risultato è **una griglia a due colonne, e la griglia è la testata** — non un blocco sotto di
lei. È il perno di tutto il disegno: il titolo occupa la prima cella, la cifra grande la seconda,
quindi «Calorie effettive» e 1509 stanno sulla stessa linea di base; le due righe piccole si
impaginano sotto, nelle stesse due colonne, e le tre cifre restano incolonnate fra loro. Con il
blocco separato la cifra finiva una riga più in basso, con mezza carta vuota alla sua sinistra — ed
è esattamente quello che è stato cerchiato.

La spiegazione prende la riga intera, perché aperta sono quattro paragrafi e in una colonna larga
il 58% della carta sarebbero quattro colonne di parole singole. Il `<summary>`, però, è largo quanto
il suo contenuto: largo quanto la riga, il bersaglio del tocco starebbe anche sotto al numero, e
toccare 1509 aprirebbe la spiegazione.

**Tre righe indipendenti non lo saprebbero fare**: ognuna trova il proprio posto e 1509, 1900 e 391
partono da tre punti diversi. E la percentuale non è un dettaglio — a colonne dimensionate sul
contenuto il punto in cui cominciano le cifre lo deciderebbe la più lunga di quel giorno, quindi la
«linea invisibile» si sposterebbe da un giorno all'altro.

**Dove si ferma «più a destra», e perché.** Su un telefono da 360 la carta è larga 292, e quello che
resta a destra della linea deve tenere «1509 / 2000» con la cifra a 24px. Provato al 64%: «/ 2000»
andava a capo da solo sotto al numero. Al 58% ci sta, e la colonna comincia comunque ben oltre la
metà del riquadro. Tutte misure viste renderizzando, non stimate.

**E la seconda colonna è `minmax(0, 1fr)` e non `auto`.** Il minimo implicito di una colonna è il
suo contenuto, quindi con `auto` la carta esce dal bordo — e non si vedrebbe nemmeno, perché
`body { overflow-x: clip }` taglia invece di far scorrere: il numero sparirebbe a destra e la carta
sembrerebbe a posto. È la trappola di `1fr` già scritta in `CLAUDE.md`, vista dall'altro lato.

### Il titolo adesso nomina il numero, e il giorno della settimana è uscito

*«Togli il giorno della settimana dal box, "nutrizione di oggi" sparisce e viene sostituito da
"calorie effettive" se c'è consumo o "calorie assunte" se non c'è consumo, grassettati.»*

«Nutrizione di oggi» era il nome della carta, e il nome della carta è già scritto due righe più su
nel sommario della fisarmonica — lo stesso difetto che questa carta aveva già avuto con l'occhiello
che ripeteva il titolo. Adesso dice che cos'è la cifra accanto, che è l'unica cosa che da lì non si
capiva: 1509 sotto a «Nutrizione di oggi» è un numero senza unità di misura. Per questo la riga
delle effettive, sotto, non ha etichetta propria.

**Quello che si perde togliendo il giorno, e dove è finito.** La giornata alimentare va dalle 03:00
alle 03:00, quindi all'una di notte la carta mostra — correttamente — quello che l'atleta
chiamerebbe ieri, e senza il giorno scritto sopra è indistinguibile da un contatore che non si è
azzerato. Il fatto non sparisce: sta dentro al «?», dove `explain.nutrition.day` lo dice per esteso.
Il caso difeso è un'ora su ventiquattro; la riga stava in cima alla carta più alta della pagina.

**E la spiegazione ha dovuto smettere di dire il falso.** Finiva con *«Sopra al contatore c'è
scritto il giorno a cui si riferiscono i numeri»*, che dopo la rimozione è una frase che descrive
una riga che non esiste — peggio di una semplicemente vecchia, perché chi la legge va a cercarla.
Tolta in tutti e due i pacchetti. Il test che sorvegliava il nome del giorno non è stato cancellato
con la riga: si è spostato sulla spiegazione, e adesso controlla che il confine delle 03:00 sia
detto da qualche parte **e** che non prometta più una riga che non c'è.

### La foto scelta si vede dentro alla casella del testo

*«Quando carico una foto questa deve apparire nel box di testo (es solo codice IMG_2307).»*

Il nome del file compariva in un paragrafo sotto al modulo: a schermo erano due cose distanti, una
riga vuota dove si scrive e, sotto, un nome di file. Adesso la casella dice da sé che ha qualcosa
dentro, e senza l'estensione — è la metà del nome che non distingue una foto dall'altra, sono tutte
`.jpeg`, e la casella è larga quanto un pollice.

**Nel segnaposto e non nel valore**, e la differenza non è estetica: quel campo si chiama `meal` e
viaggia insieme alla foto — l'endpoint prende *«una riga di testo, una fotografia del piatto, o
tutti e due»* — quindi un valore scritto lì finirebbe nel prompt del modello come se l'atleta avesse
dichiarato di aver mangiato «IMG_2623». Un segnaposto si vede, non si spedisce, e scrivendoci sopra
sparisce, che è il comportamento giusto per chi la foto vuole anche descriverla. C'è un test che
asserisce proprio questo, perché fra le due cose c'è una parola di differenza.

**E la riga dove si scrive ha ripreso la sua larghezza.** *«Il box di scrittura deve essere largo
quanto il box totale, meno un bordo a dx uguale al bordo che c'è a sx.»* Con i quattro comandi —
macchina fotografica, campo, freccia, «Analizza foto» — su una riga sola, il campo scendeva a una
settantina di pixel, nel segnaposto ci stava «IMG_» e poi basta, e l'ultimo bottone usciva dal bordo
destro: con `overflow-x: clip` tagliato e nemmeno raggiungibile scorrendo.

Due giri su quel bottone, e il secondo sembra il primo al contrario senza esserlo. Era partito a
tutta larghezza **sulla stessa riga**, e lì schiacciava gli altri tre contro una lastra rosa; è
stato quindi stretto alla larghezza della propria etichetta, *«un comando in più nella riga, non una
riga nuova»* — giusto finché la riga era di tre. Di quattro non ci sta. Adesso la riga va a capo e
il bottone prende **la riga di sotto tutta intera**: non schiaccia niente, perché sopra non c'è più
nessuno. Le due richieste sembravano in conflitto solo finché i comandi stavano per forza sulla
stessa riga.

Il terzo pezzo, quello che non si vede: il campo ha `flex-basis: 0`. Con la base automatica parte
largo quanto il proprio segnaposto, e in un contenitore che va a capo manda giù prima la freccia e
poi se stesso — tre comandi su tre righe. Da zero si prende quello che resta, che è anche la
larghezza chiesta.

**E una X grigia per tornare indietro.** *«Quando carico una foto deve apparire una piccola X
grigia affianco per permettermi di cancellarla nel caso cambiassi idea e volessi cambiare foto o
scrivere anziché caricare foto. Se carico più foto le elimina tutte.»* Senza, una foto scelta per
sbaglio non si toglieva: toccare il campo del file riapre la galleria, non lo svuota, e l'unico modo
di tornare a una casella vuota era ricaricare la pagina.

Tre dettagli, e ognuno è un difetto diverso se cade. `type="button"`: dentro a un modulo un bottone
senza tipo **spedisce**, quindi la X avrebbe registrato il pasto invece di cancellare la foto.
`value = ''` sull'input del file: è ciò che le toglie tutte in un colpo — un input multiplo non ha
un modo di togliere il terzo file soltanto, e non servirebbe. E l'evento `change` **rilanciato a
mano**, perché svuotare un input di tipo file non lo fa scattare da solo: senza, il segnaposto, il
colore, «Analizza foto» e la X stessa resterebbero come se la foto ci fosse ancora, cioè la via
d'uscita non uscirebbe da niente.

La X svuota e basta, e lascia che a rimettere a posto sia il gestore che già scrive il nome. Rifare
lì i quattro ripristini vorrebbe dire due elenchi da tenere d'accordo, e il secondo è quello che si
dimentica.

**Marchiato, non dedotto.** Il modulo dichiara dove vuole il nome (`data-chosen-name`) invece di
lasciare allo script il compito di riconoscerlo dalla forma: gli altri quattro moduli che prendono
una foto non lo portano e continuano a usare il paragrafo. È la regola di casa — *quello che vale
per l'unico caso che esiste si rompe il giorno che ne nasce un secondo* — e il test che sorvegliava
«ogni modulo con una foto ha dove dirlo» è stato allargato alle due forme invece di restare
attaccato a una sola: nominando solo il paragrafo sarebbe diventato rosso su un modulo che lo dice
meglio.

**Verificato guardandolo**, in tema scuro e in tema chiaro, dentro a un riquadro largo esattamente
quanto la carta su un telefono da 360 — che è l'unico modo di sapere se «1900 / 2000» ci sta. E
verificato togliendo la correzione diciannove volte, una per assunto: `hasBurn()` vero a zero, il
netto che somma invece di sottrarre, la griglia sciolta in tre righe, le colonne a contenuto invece
che a percentuale, il tetto scritto due volte, la testata che torna un contenitore flessibile, la
cifra grande che scende sotto al titolo, il `<summary>` largo quanto la riga, il nome del file
scritto nel valore, l'estensione lasciata attaccata, la spiegazione che torna a promettere la riga
del giorno, la riga del pasto che non va più a capo, «Analizza foto» rimesso dentro alla riga, il
campo a base automatica, la X trasformata in submit, la X sempre visibile, l'input del file non
svuotato, l'evento non rilanciato. Rosso tutte quante.

## 2026-09-21 — Il coach aveva le calorie bruciate davanti e continuava a dire «1900 delle 2000»

*«Il coach deve considerare anche le calorie bruciate con allenamenti vari.»* Riportato con uno
screenshot del riquadro nutrizionale: *«Hai consumato finora 1900 kcal, rimanendo a 100 kcal dal tuo
obiettivo di 2000 kcal»* — con 391 kcal bruciate quel giorno e scritte sulla carta venti pixel più
su.

**Il dato non mancava.** La riga «Burned in training today: 391 kcal (measured)» arrivava al prompt
del riquadro da mesi. Quello che mancava erano due cose, e sono la stessa cosa vista da due lati.

**La prima: il prompt consegnava due numeri e lasciava la sottrazione al modello.** È la regola di
`AthleteMoment` vista dal lato che costa di più — *non far ricavare un numero al modello* — e qui il
prezzo non è un numero sbagliato ma un numero ignorato: davanti a 1900 e 391 il modello ha scritto
1900, che è quello che gli era stato detto per primo. Adesso arrivano fatti **il netto** (1509) e
**la distanza dal bersaglio** (491), con il segno giusto in tutte e due le direzioni: sopra il tetto
la frase gira in «150 kcal oltre», perché «restano −150» non è un modo di parlare.

**La seconda: mancava la frase che dice cosa farne.** Un fatto senza istruzione è un fatto che il
modello legge e non usa — anzi, la riga subito dopo diceva *«do not add them»*, scritta contro un
altro rischio (sommarci il metabolismo basale) e letta come «non combinare questi numeri». Adesso
c'è, esplicita: *usa il NETTO quando dici a che punto sono o cosa resta da mangiare*.

**E la chat non ne sapeva niente.** Zero. Alla domanda «quanto posso ancora mangiare?» rispondeva
con un conto diverso da quello stampato sulla carta venti pixel più su — stessa applicazione, stesso
minuto, due risposte. È la regola che questo progetto ha già pagato due volte: *un blocco scritto
dentro a un servizio raggiunge quella superficie e nessun'altra*. Quindi `EnergyBalanceFacts` è una
classe, la chiamano tutte e due i coach, e un test tiene che continuino a chiamarla.

**Il limite resta scritto ogni volta, e adesso in un punto solo.** Questa applicazione vede
l'allenamento e nient'altro: niente metabolismo basale, niente giornata fuori. Una spesa parziale
presentata come totale, accanto a quello che si è mangiato, viene letta come un permesso — è la
stessa ragione per cui `DailyEnergy` non somma il basale. La frase che lo dice era scritta a mano in
due punti, nel riquadro del carico e in quello del cibo: due frasi uguali in due posti sono due
frasi che prima o poi smettono di esserlo, e adesso è una costante che passano tutti e due.

**Cosa non fa, di proposito:** il riquadro del carico riceve la sola spesa e non il netto. Lì la
domanda è «quanto ha allenato», non «quanto può ancora mangiare», e il netto sarebbe una risposta a
una domanda che nessuno ha fatto — più token su ogni chiamata, per sempre.

### L'impronta del prompt ha dovuto imparare che le istruzioni stanno anche altrove

Il difetto seguente era già armato. `PROMPT_FINGERPRINT` è otto cifre di `COMMENT_RULES +
JUDGE_BY_EXERCISES` e serve a ritirare, dopo un rilascio, i consigli in archivio scritti contro le
istruzioni vecchie — *«lo vedo sempre uguale»*, il difetto che l'ha prodotta. Ma **la correzione di
oggi è una frase**, e quella frase sta in `EnergyBalanceFacts`, cioè fuori dai due testi. Senza
toccare l'impronta, il coach avrebbe cominciato a contare le calorie bruciate solo per chi si fosse
allenato o avesse mangiato dopo il rilascio: tutti gli altri avrebbero continuato a leggere la
sentenza vecchia, per giorni.

Quindi le istruzioni dei blocchi condivisi sono diventate costanti con un nome — `INSTRUCTIONS` —
ed entrano nell'impronta insieme agli altri due testi. `RecoveryFacts` è entrato con loro, benché la
sua frase non fosse cambiata: ha la stessa forma, e la prossima riscrittura sarebbe stata la
prossima dimenticanza.

**Il costo non cambia**, che era la condizione con cui l'impronta era nata: si calcola una volta
all'avvio, non entra nel prompt, non legge né l'atleta né l'orologio — `ThePromptDecidesItsOwnGenerationTest`
continua a chiedere la forma `^p[0-9a-f]{8}$` proprio per quello — e provoca una riscrittura per
casella per atleta dopo un rilascio che ha davvero cambiato le istruzioni. Questo è uno di quelli.

**Verificato togliendo la correzione otto volte:** il netto non consegnato, la distanza contata
dalle assunte invece che dal netto, la frase che non gira sopra il bersaglio, zero bruciate che
producono comunque il blocco, la riga del limite caduta, la chat che smette di ricevere il blocco, i
blocchi condivisi fuori dall'impronta, e uno solo dei due dentro. Rosso tutte e otto.

## 2026-09-21 — L'agenda si sfoglia, si richiude, e sa di quello che nessuno aveva programmato

Tre richieste su una schermata sola, e la prima è un difetto.

### «Inserisco un'attività manualmente e nel calendario non risulta»

*«Se in homepage inserisco un'attività manualmente, nella schermata del calendario non risulta e
non posso eliminarla. Deve risultare anche lì.»* Vero, e la ragione è una distinzione che dal di
fuori non si vede: un allenamento scritto a mano è una riga di `activities` — una cosa **successa**
— mentre questa pagina conosceva solo `planned_sessions`, le cose **da fare**.

Le colonne un consuntivo lo disegnavano già, ma **solo all'indietro**: sui giorni passati, come
sagome senza nome e senza comandi. Quindi un allenamento inserito **oggi** non compariva da nessuna
parte di questa pagina, e l'unico modo di cancellarlo era lo storico — che è una schermata diversa,
raggiunta da un'altra strada.

Adesso: le sagome ci sono anche sui giorni non passati, e sotto la griglia c'è la lista degli
allenamenti che **nessuna seduta programmata rivendica**, ognuno con il giorno, la disciplina, i
suoi numeri, un collegamento che lo apre per intero e il comando che lo elimina. Quelli che
chiudono una seduta restano fuori: sono già disegnati dal cerchio della seduta, e mostrarli due
volte vorrebbe dire due allenamenti dove ce n'è uno.

**L'eliminazione è quella che c'era già**, con la sua conferma: due punti in cui si cancella un
allenamento devono cancellarlo nello stesso modo. È cambiato solo `returnTo`, che adesso conosce
tre destinazioni invece di due — resta un elenco chiuso, perché *«rimandami da dove sono venuto»*
scritto come redirect a quello che chiede la richiesta è un redirect aperto.

### La settimana è salita sopra al mese, ed è la seconda volta che l'ordine cambia

*«Sposta "la tua settimana" sopra al calendario mensile e rendila richiudibile con apposita
icona»*, indicato con una freccia sul rendering.

Il calendario era salito in cima quando era ancora **la mappa** del mese e la settimana era una
lista da leggere: una mappa si guarda prima di scendere nei dettagli, e anche quello fu chiesto
indicando il punto. Quella ragione era giusta allora e non lo è più. La settimana adesso è un
**editor** — sette colonne che si toccano, si trascinano, hanno ognuna il proprio più e si sfogliano
— e questa pagina si apre per spostare qualcosa, non per guardare il mese. Quello che si fa sta
sopra, quello che si controlla sta sotto.

Il test che teneva fermo l'ordine precedente non è stato cancellato: è stato **girato**, con
scritto accanto perché l'ordine era quello e perché adesso è l'altro. Una regola che cambia verso
si racconta, o il prossimo che la trova la rigira senza sapere di rigirarla per la terza volta.

La piega è un `<details>` come ogni altra: nessuno script, sopravvive alla nostra
Content-Security-Policy, e `data-remember` la fa restare com'è stata lasciata. Nasce **aperta**,
perché è la carta per cui la pagina si apre.

### Sfogliare le settimane, e perché qui non è un carosello

*«La tua settimana deve avere la stessa logica di scorrimento della homepage, permettendo di
scorrere tra la settimana passata e le settimane seguenti — tutte quelle del piano di allenamento,
quindi se sono 12 settimane devo poter scorrere di dodici settimane. Metti anche comandi <> ai lati
e sopra il recap "settimana scorsa", "questa settimana" con accento, "settimana 05/12 ottobre".»*

Era inchiodata al lunedì di oggi. Dodici settimane di piano esistevano nel database, comparivano
nel calendario del mese e nella striscia della home, e **l'unico posto in cui una seduta si sposta
o si elimina ne mostrava sette giorni**.

**Una settimana per volta, dal server, e non tre pannelli da scorrere col dito.** È la differenza
con la home, ed è deliberata: qui il trascinamento orizzontale **ha già un significato** — sposta
una seduta di giorno — e una pista che scorre sotto lo stesso gesto sarebbe due comandi sullo stesso
dito. Le frecce restano collegamenti veri a `?settimana=N`, quindi sfogliare funziona anche prima
che lo script arrivi e ogni settimana ha un indirizzo che si può mandare a qualcuno: la stessa forma
che il calendario del mese usa già qui sotto con `?mese=N`.

**Fin dove.** Indietro una sola: la settimana scorsa è quella in cui c'è ancora qualcosa da chiudere,
e più indietro non si programma, si legge lo storico. In avanti fino all'ultima settimana su cui
c'è scritto qualcosa — il limite lo dicono le **sedute** e non il blocco di preparazione, perché
l'agenda mostra anche quello che il blocco non ha scritto e perché un blocco può non esserci.
Almeno una, sempre, per chi non ha ancora programmato niente: è la settimana in cui programmerà. E
un anno di tetto, perché una pagina che si sfoglia all'infinito è una pagina in cui ci si perde.

**Ai bordi la freccia si spegne, non sparisce.** Due frecce che compaiono e scompaiono sono una riga
che cambia forma da sola — lo stesso errore già corretto una volta sui tre bottoni della pagina del
programma.

**Il nome quando c'è, le date sempre che servono.** «Questa settimana» e «settimana scorsa» si
leggono senza pensarci; *«fra tre settimane»* è un conto da rifare ogni volta, quindi da lì in poi
parlano solo le date. Sotto il nome le date ci sono comunque, perché un nome da solo si può leggere
di sfuggita e scambiare — è successo a chi questa applicazione la costruisce, sulla striscia della
home, ed è la correzione di allora. Il mese si nomina una volta quando i sette giorni ci stanno
dentro («5 – 11 ottobre») e due quando la settimana scavalca («29 settembre – 5 ottobre»): senza
quella distinzione una settimana a cavallo direbbe «29 – 5 ottobre», che è una data che non esiste.

### Il test rende la carta invece di leggerla

`TheAgendaWeekIsBrowsableTest` passa per il motore Thymeleaf, e non è pedanteria: un'espressione non
valida non è un errore, è una pagina che **si ferma a metà** e arriva troncata **con stato 200** —
lo script in fondo al layout non arriva, HTMX non parte, e sembrano quattro difetti scollegati.
Leggere il sorgente non lo trova; solo renderlo lo trova.

Per la stessa ragione la condizione della lista è stata tolta dalla pagina e calcolata nel
controller: era una selezione SpEL con dentro una chiamata a metodo, cioè esattamente il genere di
espressione che, se sbagliata, fallisce in quel modo. Una condizione che il controller sa già non ha
ragione di correre quel rischio.

**Verificato renderizzando** in tema scuro e chiaro dentro a un riquadro largo quanto la carta su un
telefono da 360 — ed è lì che si è visto che «QUESTA SETTIMANA» nella sua pastiglia andava a capo in
mezzo alla parola, fra le due frecce. E togliendo la correzione cinque volte: il `back` della
cancellazione, la lista che compare anche vuota, le frecce che spariscono invece di spegnersi, la
piega che non si ricorda, le sagome di nuovo solo sui giorni passati. Rosso tutte e cinque, più il
rosso di `AgendaPageTest` sull'ordine delle due carte, che è come l'ordine è stato verificato
davvero.

## 2026-09-21 — Il mese dice quali allenamenti, la settimana scorre, e le frecce si vedono

### «Anonimi pallini con numeri dei quali non conosco nemmeno io il significato»

*«Nel calendario mensile non devono essere mostrati anonimi pallini con numeri […] bensì l'icona
dell'allenamento previsto, coi loro rispettivi colori.»*

Aveva ragione due volte. Il pallino portava un **conto** — «2» — e un conto non dice se quel giorno
sono due corse o una corsa e la palestra, che è l'unica cosa per cui si apre un calendario del mese.
E lo diceva in una lingua che questa applicazione non parla da nessun'altra parte: qui dentro una
disciplina si riconosce dalla **sagoma**, sulla striscia della home, nella settimana dell'agenda,
nello storico.

Quindi `MonthCell` non porta più un `int`: porta le discipline del giorno, una per disciplina e non
una per seduta — due corse lo stesso giorno restano una scarpa. Il conto resta come metodo derivato,
perché serve a chi la casella non la vede: *«22 – 2»* è quello che un lettore di schermo può dire di
un quadratino largo trentacinque pixel.

**Tre sagome e poi un «+2».** Una casella è larga trentacinque pixel su un telefono; tre da dieci ci
stanno, la quarta le schiaccerebbe tutte. Il colore viene da `.sport-ink`, la scala già scritta nel
foglio con i suoi due passi per tema — e resta il **terzo** strato: la sagoma dice quale disciplina
è, il colore viene dopo, perché sei tinte distinguibili tutte a occhio sotto daltonismo non esistono
ed è scritto sopra alla scala da prima di oggi.

Un frammento solo e non tre copie: la casella è scritta tre volte — un giorno con una gara, uno
programmabile, uno passato — e tre copie delle stesse sagome sono tre posti in cui aggiungere una
disciplina, di cui il terzo si scorda.

### La settimana scorre invece di ricaricare, e qui cambio idea

*«Ora scorrendo da una settimana all'altra si ricarica la pagina dall'inizio, non deve essere così:
deve scorrere la prossima settimana senza soluzione di continuità, con la settimana che si muove
animata come quando la sposti col dito.»*

Nel giro precedente avevo fatto **una settimana per volta dal server**, con un argomento che regge
ancora: su questa carta il trascinamento orizzontale ha già un significato — sposta una seduta di
giorno — e una pista che scorre sotto lo stesso gesto sono due comandi sullo stesso dito. L'avevo
detto e la scelta era dell'atleta, che l'ha fatta.

**E il conflitto si risolve da sé, meglio di come temevo.** `.agenda-disc` ha già
`touch-action: none` e solo lei: il cerchio si prende il gesto che parte da sopra di lui, la pista
prende tutti gli altri. Partendo da un cerchio si sposta la seduta, partendo da qualunque altro
punto scorre la settimana. Non c'è stato niente da arbitrare.

**Tre pannelli in pagina e non dodici.** Quello che si scorre col dito dev'essere già nel documento:
un carosello che va a prendere il pannello mentre lo si trascina mostra un buco, e il buco si vede
proprio nel momento in cui l'occhio è sul movimento. Dodici settimane sarebbero dodici letture per
un'apertura di pagina. Le frecce restano collegamenti veri e oltre il terzo pannello ricaricano: è
il confine dove lo scorrimento continuo finisce, ed è l'unico punto in cui si vede un caricamento.

**La pista è quella condivisa.** Stesso `data-week-track` della striscia della home e del calendario
del mese, stesso script, stesso scroll-snap: tre scorrimenti scritti tre volte sono tre
comportamenti che un giorno divergono.

**Il nome della settimana è sceso dentro al pannello**, dove prima stava sopra alla barra. Così
scorre insieme alle sue colonne e nessuno script deve tenerlo in pari — fuori dal pannello
resterebbe fermo su «questa settimana» mentre sotto scorrono altri sette giorni, che è il modo più
rapido di far dire a due righe della stessa carta due cose diverse. È la stessa scelta della home.

**E i pannelli delle sedute valgono per tutte e tre le settimane.** Scorrendo col dito si arriva su
un'altra settimana, e il cerchio che si tocca lì deve aprire la sua scheda. I radio hanno lo stesso
nome in tutto il documento, quindi restano mutuamente esclusivi anche fra settimane diverse: se ne
apre una sola, che era la regola di prima e non cambia. La tendina «sposta a» offre i giorni della
**sua** settimana, non di quella al centro — spostare una seduta della prossima su un giorno di
questa è uno spostamento che il server rifiuta, e offrirlo sarebbe un difetto sullo schermo.

### Le frecce

*«Evidenzia maggiormente le frecce per scorrere settimane, ora rischiano di passare inosservate:
usa icona come in foto rivolta a dx e a sx, colore accento scelto, sia qua che in homepage.»*

Erano `&#8249;` e `&#8250;`: due virgolette angolari grigie alte quanto il testo, che accanto a una
pastiglia accesa non si leggevano come comandi. Adesso sono due segni disegnati — spessi, vertici
arrotondati come nel campione — e prendono `--accent-text`, che sul tema chiaro è l'accento
leggibile e sul tema scuro è l'accento stesso. Non `--accent` crudo: è la stessa distinzione che i
collegamenti fanno già ovunque, e la ragione per cui esiste.

Nell'insieme delle icone e non scritte nella pagina, perché le usano tre posti: la settimana
dell'agenda, il calendario del mese e la striscia della home. È anche l'unico caso in cui scrivere
un tracciato a mano è onesto — un chevron è due segmenti, non una figura — e comunque è stato
guardato renderizzato, che è la regola di casa e non una formalità.

**Verificato renderizzando** in tema scuro e chiaro dentro a un riquadro largo quanto la carta su un
telefono da 360, e togliendo la correzione due volte: una settimana sola nella pista, e i marchi
della pista condivisa via. Rosso tutte e due.

## 2026-09-21 — Il trascinamento rotto da me, e lo scorrimento col dito tolto da dove dava fastidio

### Il difetto che ho introdotto io

*«Ora non va più lo spostamento delle icone per spostare allenamenti!»*

Lo script del trascinamento cominciava con `document.querySelector('.agenda-week')` — **la** griglia.
Giusto finché di griglia ce n'era una. Da quando la settimana è un carosello ce ne sono tre, una per
pannello, e quella riga ne prendeva la prima: la settimana **scorsa**, che sta prima nel documento.
Il dito trascinava e non succedeva niente, perché lo script stava ascoltando una settimana che
nessuno aveva davanti.

È la trappola scritta in `CLAUDE.md` — *una regola scritta per l'unico caso che esiste si rompe il
giorno che ne nasce un secondo* — e l'ho scritta io il giro prima. L'ancora adesso è la **carta**,
che contiene tutte e tre le griglie; i giorni hanno date diverse in settimane diverse, quindi i
`querySelector` non hanno ambiguità su chi è chi. Lo stesso valeva per lo script che evidenzia la
seduta aperta.

### Il dito scorre solo dove non c'è niente da trascinare

*«Lo scorrimento a dito deve essere attivo SOLO nella settimana in homepage; settimana e mese nella
sezione attività programmate devono scorrere SOLO tramite frecce.»*

Avevo scritto, il giro prima, che i due gesti convivevano perché `.agenda-disc` ha
`touch-action: none` e il cerchio si prende il trascinamento che parte da sopra di lui. **Era vero
in teoria e non basta in mano:** il cerchio è largo trentasei pixel, il dito lo prende di sbieco, e
quello che parte due pixel fuori non sposta la seduta — fa scorrere la settimana. Su sette colonne
strette è la maggior parte dei tentativi.

**`touch-action: pan-y` e non `overflow: hidden`,** e la differenza è costata un giro. Nascondere
l'oltrelimite toglie il gesto ma cambia anche cos'è l'elemento: un contenitore nascosto su un asse
diventa un contenitore di **scorrimento** sull'altro — è scritto nel foglio a proposito di `html` e
`body`, ed è esattamente quello che è successo: *«ora il mese scorre male e anche in verticale oltre
che orizzontale»*, con il pannello sbagliato a fuoco. `pan-y` dice al browser che di quell'elemento
può prendersi solo il movimento verticale, cioè lo scorrimento della pagina; `scrollTo` dallo script
continua a funzionare, quindi le frecce fanno scivolare il pannello con la sua animazione, e
l'elemento resta quello che era — con lui il centraggio all'apertura.

L'avviso sopra la griglia adesso nomina **tutti e due** i gesti: da quando il dito non sfoglia più,
dire solo «trascina le icone» lasciava le frecce senza nessuno che le annunciasse.

### La casella del mese: due righe, non due sovrapposizioni

*«Le icone non stanno bene messe così: devono essere più grandi, col colore rispettivo e più
centrate nei quadratini; piuttosto sposta in alto a sinistra il numero del giorno e fallo
leggermente più piccolo ma sempre leggibile.»* E poi: *«le icone del mese seguente non devono essere
mostrate fuori dal box in basso.»*

Le sagome erano appoggiate al fondo della casella in **posizione assoluta**, e nell'ultima riga
finivano fuori dalla griglia. Adesso la casella è una colonna: il numero in alto a sinistra a undici
pixel — undici e non nove, *«sempre leggibile»* — e sotto le sagome, centrate, nel flusso normale.
In colonna non si incontrano a nessuna misura, e non possono uscire da nessuna parte: è il
contenitore a tenerle dentro, non due coordinate che devono restare d'accordo.

Quattordici pixel di sagoma, e il conto è questo: la casella su un telefono da 360 è un quadrato da
trentasei, dentro ci stanno il numero (11), lo stacco (1), la sagoma e il respiro sopra e sotto (4).
Con tre discipline scendono a undici, perché a quel punto lo spazio orizzontale è finito.

**Un limite onesto:** questa misura è aritmetica sul quadrato vero, non un rendering guardato. Il
banco di prova disegna la griglia del mese con caselle più basse del dovuto per ragioni che non
c'entrano con la modifica, e dopo tre giri a inseguirlo ho preferito dirlo che continuare — è la
stessa trappola già scritta in `CLAUDE.md`, con la differenza che stavolta non sono riuscito a
costruire il riquadro fedele.

## 2026-09-21 — Il carosello dell'agenda è stato tolto, ed è la conclusione giusta

*«È uguale a prima, apre la pagina su settimana e mese scorso. Lo spostamento delle icone non
funziona. Fai un audit, prima funzionava bene e dopo le ultime modifiche hai rotto.»*

**L'audit dice che la causa è una sola, ed è il carosello.** Tre pannelli in una pista che scorre
hanno rotto tre cose che prima funzionavano:

1. **Il trascinamento**, perché lo script guardava *una* griglia e di griglie ce n'erano tre — e
   `querySelector` prende la prima, che è la settimana scorsa.
2. **Il bottone «Sposta»**, che dipende dallo stesso script: senza, l'invio del modulo parte davvero
   e la pagina si ricarica.
3. **Il pannello a fuoco**, settimana *e* mese: con tre pannelli, il posto giusto non è dove la
   pagina nasce — è il primo pannello, cioè quello *prima* — ma dove uno script lo mette, e quello
   script dipende da larghezze che al caricamento non sempre ci sono. Da qui *«apre su settimana e
   mese scorso»*, che è la stessa frase per due carte diverse.

Ho corretto (1) e (2) uno alla volta, ciascuno con una causa vera, e ogni volta il sintomo è tornato
da un'altra porta. **Il punto non era nessuna delle correzioni: era che il carosello si portava
dietro una famiglia di difetti.**

**E non serviva più a niente.** Era nato per far scorrere le settimane col dito; poi lo scorrimento
col dito è stato tolto da questa pagina — *«in questa pagina le settimane devono scorrere solo
tramite frecce»* — perché qui il dito sposta gli allenamenti. Senza quel gesto, tre pannelli per un
movimento che parte da due frecce sono tre volte il lavoro e tre volte i modi di sbagliare.

**Quindi: una settimana in pagina, servita dal server, frecce come collegamenti a `?settimana=N`.**
È la forma che c'era due commit prima e che funzionava. Restano tutte le cose buone di mezzo: le
icone delle discipline nel calendario del mese, la carta richiudibile, l'avviso che nomina i due
gesti, le frecce disegnate nel colore dell'accento, gli allenamenti registrati con il loro comando
di eliminazione, e la settimana ricavata dalla seduta quando si arriva dalla home. **Il mese torna
esattamente com'era**, carosello compreso: lì il dito non ha rivali e quel carosello non ha mai
dato problemi finché non gli ho messo accanto l'altro.

**Come l'ho verificato, stavolta davvero.** Ho reso la carta vera — Thymeleaf, CSS vero, `app.js`
vero — l'ho caricata in Chromium e ho misurato tre cose: che il mese sia centrato sul pannello
giusto, che nessun elemento esca dalla sua carta, e che un dito simulato sposti davvero un
allenamento da un giorno all'altro. Ultimo verdetto: mese centrato, zero elementi fuori,
`TRASCINA da=2026-10-08 a=2026-10-07`.

**E una lezione sul banco di prova**, che mi è costata due giri: la prima versione diceva che tutto
funzionava e mentiva — misurava l'invio del modulo con un ascoltatore che scatta *prima* del gestore
di `app.js`, e leggeva come «trascinamento riuscito» un caso in cui il bersaglio era lo stesso
giorno di partenza. **Un banco che si sbaglia è peggio di nessun banco: dice di sì con la stessa
faccia.** La regola di casa — *se l'esito è qualcosa che si guarda, verificalo guardandolo* — vale
anche per lo strumento con cui si guarda.

**Cosa resta deliberatamente non fatto:** l'animazione dello scorrimento fra una settimana e l'altra.
Con le frecce che ricaricano la pagina non c'è, e il costo per riaverla è quello appena pagato. Se
un giorno la si rivuole, la strada non è un carosello di pannelli accanto a una superficie che si
trascina: è sostituire *solo* la carta con HTMX, che lascia una griglia sola nel documento.

## 2026-09-21 — Il trascinamento: tre cause diverse dietro a un solo sintomo

*«Hai rotto tutto, lo spostamento degli allenamenti ancora non funziona, le icone proprio non si
muovono, inoltre se seleziono un allenamento e clicco sposta ricarica la pagina sulla settimana
scorsa.»*

Tre difetti distinti, tutti introdotti dal carosello, tutti con lo stesso aspetto da fuori. Il giro
prima ne avevo corretto uno e dichiarato risolto il sintomo: sbagliato, e il modo in cui l'ho
scoperto merita di essere scritto.

**Ho smesso di ragionare e ho misurato.** Ho messo la carta vera in Chromium — CSS vero, `app.js`
vero — e ho simulato un dito con eventi puntatore, scrivendo l'esito nel titolo della pagina e
leggendolo con `--dump-dom`. Il primo verdetto diceva che il trascinamento funzionava e che
«Sposta» era intercettato: **era un falso verde**, perché il banco misurava la cosa sbagliata (un
ascoltatore sul modulo, che vede l'invio prima del gestore di `app.js`, e un `click` che il
trascinamento aveva appena inghiottito). Corretto il banco, i verdetti sono diventati veri. Un
banco di prova che si sbaglia è peggio di nessun banco: dice di sì con la stessa faccia.

### 1. L'ancora dello script

`document.querySelector('.agenda-week')` — **la** griglia. Di griglie ce ne sono tre, una per
pannello, e quella riga prendeva la prima: la settimana scorsa. Corretto il giro prima puntando alla
carta, che le contiene tutte.

### 2. Il gesto se lo prendeva la pista

`touch-action: none` stava sul solo cerchio. Il valore che vale per un dito è l'**intersezione** fra
quello dell'elemento toccato e quelli dei suoi antenati: toccando il cerchio esatto l'intersezione è
`none` e il trascinamento parte; toccando i quattro pixel di bordo intorno — che sono
`.agenda-item`, non il cerchio — l'intersezione con il `pan-y` della pista diventa `pan-y`, il
browser si prende il movimento e manda `pointercancel`. Su un cerchio da trentasei pixel preso di
sbieco è la maggior parte dei tentativi. Adesso è il blocco intero a prendersi il gesto; un giorno
passato torna a `auto`, perché lì non c'è niente da trascinare e rubare il gesto a chi vuole solo
scorrere sarebbe un difetto al posto di un altro.

### 3. Il puntatore non era catturato

Senza `setPointerCapture` il flusso di eventi appartiene a chi sta sotto il dito momento per
momento — e trascinando il dito esce dal blocco per definizione. Con la cattura gli eventi restano
all'elemento finché il dito non si stacca, che è esattamente la durata del gesto. In un `try`:
catturare un puntatore già rilasciato lancia, e un'eccezione lì fermerebbe l'esecuzione di tutto il
resto del file.

### 4. «Ricarica la pagina sulla settimana scorsa»

Due cause anche qui. Il ricaricamento era la conseguenza di 1: senza il gestore, l'invio del modulo
partiva davvero. La *settimana scorsa* è invece un difetto suo: una pista dentro a un `<details>`
chiuso misura zero, `prepara` esce senza fare niente e il carosello resta dov'è nato — sul primo
pannello. Capita a chiunque abbia chiuso la carta una volta, perché `data-remember` se lo ricorda al
caricamento dopo. Adesso l'apertura della piega ricentra; `toggle` **non risale**, quindi si ascolta
in cattura — è la trappola già scritta in `CLAUDE.md`.

### 5. E dalla home si arriva sulla settimana giusta

*«Quando seleziono un allenamento e faccio "sposta, modifica o cancella" dalla home deve portarmi
qua aprendo la settimana che prevede quell'allenamento.»* Il collegamento porta l'id e nient'altro,
e finché la pagina mostrava sempre la settimana di adesso bastava. Da quando si sfoglia no: una
seduta fra tre settimane non è in pagina, quindi il pannello che la contiene non esiste e il radio
che la apre nemmeno. Adesso l'id dice il giorno e il giorno dice la settimana — ma solo quando la
settimana non è stata chiesta per nome, o ogni freccia riporterebbe indietro alla seduta aperta.

### Cosa resta fuori dai test, e perché lo dico

Il trascinamento vero è verificato **renderizzando e simulando un dito**, non da un test della
suite: un test qui non può toccare uno schermo. Quello che la suite tiene sono le tre condizioni
senza le quali quel gesto non parte proprio — il blocco che si prende il gesto, l'ancora sulla
carta, la cattura del puntatore — perché sono tre righe che si possono togliere senza accorgersene
e nessuna delle tre fa rumore quando cade. Verificate togliendole una per volta: rosso tutte e
quattro, contando anche la settimana ricavata dalla seduta.

E una nota sul test stesso: il ritaglio del modulo prendeva la **prima** occorrenza dell'ancora, che
è l'altro script che guarda la carta. Il test è andato rosso sul codice giusto, ed è così che l'ho
visto. Adesso prende l'ultima, e controlla che le occorrenze siano ancora due — se diventano tre, il
ritaglio va rivisto invece di puntare in silenzio al modulo sbagliato.

---

## 2026-09-21 — Anche il mese perde il carosello: sulla pagina dell'agenda il dito fa una cosa sola

*«Ho capito cosa dà problemi: il calendario del mese ha ancora l'animazione carosello per scorrere i
mesi. Sacrifichiamo l'eleganza per mantenere la funzionalità: elimina la possibilità di scorrere sia
la settimana che il mese in "attività programmate" col dito. Scorreranno solo con le frecce. La
pagina deve SEMPRE mostrare il mese corrente e la settimana relativa all'allenamento che l'utente ha
selezionato in homepage. Se l'utente arriva qua tramite la barra, mostrare SEMPRE settimana e mese
corrente. Elimina qualsiasi interazione di scorrimento da qualsiasi elemento che non siano le icone
nella programmazione settimanale.»*

**Il giro prima avevo tolto il carosello alla settimana e lasciato quello al mese**, scrivendo che
«lì il dito non ha rivali». Era una distinzione mia, non una cosa vera per chi ha la pagina in mano:
il dito è uno solo e la pagina è una sola, e su una superficie in cui trascinare *significa qualcosa*
non ci può essere niente che si sfogli trascinando. Questa è la correzione.

### Cosa è stato tolto

- La pista e i tre pannelli del mese (`week-carousel`, `week-track`, `week-panel`). Resta **un mese
  solo**, servito dal server, con le frecce come collegamenti veri a `/planned?mese=N`.
- `PlannedSessionService.monthsAround(...)`, che esisteva solo per riempire quei tre pannelli, e il
  campo `offset` di `MonthGrid`, che lo leggeva solo il pannello per sapere se era quello al centro.
- `PlannedSessionService.weeks(...)` e il record `AgendaWeek`, rimasti orfani dal carosello della
  settimana tolto il giro prima. Codice morto che nessun test toccava.
- Il modulo del carosello in `app.js` **non è stato toccato**: cerca le piste per attributo
  (`[data-week-track]`), quindi senza attributo in pagina semplicemente non si attacca a niente. La
  striscia della home lo tiene, ed è voluto — lì non c'è niente da trascinare e il dito è il modo
  più veloce di sfogliare.

### E il secondo difetto se n'è andato con lui

*«Apre la pagina su settimana e mese scorso.»* Un contenitore che scorre **nasce sul primo
pannello**, e i tre mesi arrivano in ordine: scorso, questo, prossimo. A rimetterlo al centro era uno
script, *dopo* — e quello script misura, quindi sbaglia ogni volta che arriva prima dei caratteri
web, o che la carta è dentro a una piega chiusa (dove tutto misura zero). Senza pista non c'è niente
da centrare: il mese giusto è quello che il server ha scritto.

Adesso la regola è esplicita nelle due direzioni: **senza parametri la pagina è sempre il mese di
oggi e la settimana di oggi**; con `?seduta=` dalla home è il mese di oggi e la settimana che
contiene quella seduta. Le frecce si portano dietro anche l'altro parametro — `?mese=N&settimana=M` —
altrimenti cambiare mese rimetteva la settimana su oggi, che è un secondo comando che nessuno ha
premuto.

### Il costo, deciso

**L'animazione.** Sfogliare ricarica la pagina invece di far scivolare il pannello, e su questa
pagina è così per entrambe le carte. È stato deciso con queste parole — *«sacrifichiamo l'eleganza
per mantenere la funzionalità»* — e se un giorno la si rivuole la strada non è un carosello accanto a
una superficie che si trascina: è sostituire *solo* la carta con HTMX, che lascia un elemento solo
nel documento e nessun contenitore che scorre.

### Come l'ho verificato

Tre misure, non tre opinioni, tutte su markup vero reso da Thymeleaf e caricato in Chromium con
`app.css` e `app.js` veri:

1. **La catena del tocco**, dall'icona in su:
   `LABEL.agenda-disc ta=none >> DIV.agenda-item ta=none >> LI.agenda-day >> UL.agenda-week >>
   DETAILS >> SECTION.card >> MAIN >> BODY`. **Nessun contenitore che scorre**, da nessuna parte
   sopra all'icona. È la condizione che serve perché un telefono lasci partire il trascinamento
   invece di prendersi il gesto.
2. **Un dito simulato**, con veri `PointerEvent` di tipo `touch`:
   `DA=2026-10-08 A=2026-10-07 | TRASCINATO=true | ATTERRATO=2026-10-07 | CAMPO=2026-10-07` — la
   seduta si muove *e* il campo nascosto che la salverà viene riscritto.
3. **Il mese, guardandolo**, dentro a un riquadro largo quanto la carta sul telefono più stretto:
   freccia, nome centrato, freccia su una riga; sette colonne uguali; oggi cerchiato; niente che
   esca dal bordo.

**Quello che queste misure non dimostrano**, e vale scriverlo perché è la terza volta che il difetto
torna: Chromium senza schermo non è un iPhone in mano. Provano che la logica e la catena del tocco
sono giuste; non provano come il sistema operativo arbitra un dito vero. Se il trascinamento non
funziona ancora sul telefono, la causa non è più in questa pagina e il prossimo passo è guardare
`pointercancel` sul dispositivo, non riscrivere un'altra volta il calendario.

### I test

- `TheMonthLeafsThroughTest` è stato riscritto: adesso tiene l'**assenza** della pista su questa
  pagina e la sua **presenza** sulla striscia della home, le frecce come collegamenti che non
  perdono la settimana per strada, e — la parte che conta — **rende davvero il blocco del mese**
  invece di leggerlo. Un'espressione Thymeleaf non valida non è un errore: tronca la pagina con
  stato 200, e solo rendendola si vede. Tutte e tre le asserzioni nuove sono state viste fallire
  prima di essere lasciate verdi.
- `AgendaPageTest` non cerca più il carosello nel mese, e `TheDatesTheyMarkedTest` costruisce la
  `MonthGrid` senza l'offset.

---

## 2026-09-21 — Non era il trascinamento: la pagina si spezzava a metà, e con lei `app.js`

*«Il trascinamento dell'icona continua a non funzionare, ripristina la stessa identica logica di
trascinamento dell'icona che funzionava stamattina, IDENTICA. Verifica se lo spostamento della
settimana in alto non abbia causato qualche problema. Siamo fermi su sto problema da 5/6 cicli.»*

**Sei cicli cercati nel posto sbagliato.** Il difetto non era nel gesto, nel `touch-action`, nel
carosello né nella posizione della carta: era un `th:fragment` con parametri dichiarato **dentro** a
`<main>`.

### La catena

La pagina si consegna al layout come `~{::main}` — cioè **selezionando `<main>` e rendendolo**. Un
`th:fragment` dentro a quella selezione non viene saltato: viene processato lì dov'è, con i suoi
parametri **non legati**. In `training/planned.html` quel frammento era `monthSports(cell)`, e
`${cell.sessions()}` su un `cell` nullo è `EL1011E: Attempted to call method sessions() on null
context object`.

Da lì in giù **Thymeleaf si ferma**. È la trappola scritta in `CLAUDE.md` da prima di stasera:
risposta **troncata con stato 200**, e il `<script>` in fondo al layout **non arriva mai**. Quindi
`app.js` non parte, e senza `app.js` non parte niente:

- le icone non si trascinano — *«le icone proprio non si muovono»*;
- il bottone «Sposta» non viene intercettato e **ricarica la pagina** — *«se seleziono un
  allenamento e clicco sposta, ricarica la pagina»*;
- HTMX non si avvia.

Tre sintomi scollegati, una causa sola. E **sopra al punto di rottura la pagina sembra a posto**: la
settimana e il mese stanno prima del frammento, quindi a schermo mancava solo l'ultima carta — che
nessuno guarda.

**Introdotto in `34ed565`** (21:42, *«Il mese dice quali allenamenti…»*), il commit dopo il quale è
arrivato *«ora non va più lo spostamento delle icone»*. Ogni correzione successiva ha lavorato su un
sintomo.

### Perché nessun test lo vedeva

Ogni prova di resa su questa pagina usava un **selettore** — `#settimana`, `#mese` — e il pezzo rotto
stava fuori da tutti e due. **Rendere un frammento non dimostra che la pagina si renda**: è la stessa
lezione di `TheProposalReachesThePageTest`, un giro più in là, e non l'avevo portata fino in fondo.

Peggio: anche il banco in Chromium mentiva, per una ragione diversa e istruttiva. I `PointerEvent`
costruiti a mano e consegnati con `dispatchEvent` **non passano dal motore dei gesti**, quindi
`touch-action` non viene mai consultato: quel banco non può, per costruzione, vedere un gesto rubato.
Ho rifatto la prova con un dito vero — `Input.dispatchTouchEvent` via CDP, su un iPhone emulato — e
passava su **tutte** le versioni di stasera, compresa quella che sul telefono era morta. Un banco che
non riproduce il guasto non è una conferma: è rumore verde.

### Cosa è tornato com'era

Su richiesta esplicita, il modulo del trascinamento è **byte per byte** quello della mattina del
21/09/2026 — verificato con `md5sum` contro ogni commit della giornata fino a `bfc68e0`. Erano tre le
cose che avevo cambiato credendo di aggiustarlo, e nessuna delle tre era il guasto:

1. l'ancora dello script, da `.agenda-week` a `.agenda-week-card`;
2. `setPointerCapture` sul `pointerdown`;
3. `pointermove` / `pointerup` / `pointercancel` spostati da `document` alla carta.

Tolte tutte e tre. Tolto anche `touch-action: none` da `.agenda-item`: `none` sta di nuovo **solo sul
cerchio**, come la mattina. Allargarlo non risolveva niente e toglieva lo scorrimento a tutto il
blocco.

**E lo spostamento della settimana in alto non c'entrava**, misurato e non dedotto: la catena del
tocco dall'icona in su — `LABEL.agenda-disc ta=none >> DIV.agenda-item >> LI.agenda-day >>
UL.agenda-week >> DETAILS.card-fold >> SECTION.card >> MAIN >> BODY` — non ha **nessun contenitore
che scorre**, `<details>` compreso. Con la pagina intera resa e caricata in un browser, un dito vero
sposta la seduta: `TRASCINANDO=true ATTERRATO=2026-10-07 CAMPO=2026-10-07`.

### I test, e il secondo difetto che hanno trovato da soli

`TheWholePageRendersTest`, nuovo, fa due cose:

1. **rende `<main>` per intero** — quello che il layout riceve davvero — e pretende che finisca con
   `</main>` e che ci sia la carta che sta *dopo* il punto di rottura. Una resa troncata non è un
   errore: è una risposta che finisce prima, quindi si guarda la fine.
2. legge tutti i template e rifiuta un `th:fragment` **con parametri** dentro al `<main>` che la
   pagina consegna. È un fatto sulla sorgente, l'unica cosa per cui leggere il testo è lo strumento
   giusto.

La seconda ha subito trovato `training/programme.html`, che dichiara `th:fragment="week"` dentro al
suo `<main>` — e **sta benissimo**, perché è senza parametri: reso lì dov'è trova il modello vero
della pagina e non ha niente di nudo da valutare. **È la parentesi che fa la differenza, non il
frammento**, e la regola è stata ristretta a quella. Il test è stato visto fallire rimettendo il
frammento dentro a `<main>`, e le due asserzioni sul modulo ripristinato sono state viste fallire
rimettendoci `setPointerCapture` e il `touch-action` di troppo.

### Cosa resta deliberatamente non fatto

Il frammento `monthSports` sta adesso **dopo** `</main>`, nello stesso file, e continua a risolversi
per nome. Non l'ho spostato in `fragments/`: appartiene a questa pagina e a nessun'altra, e un file
in più per un frammento solo è un posto in più in cui cercarlo.

---

## 2026-09-21 — Qualunque caricamento rimette la pagina esattamente dov'era

*«Se cambio mese la pagina viene ricaricata qua, è orribile. In qualsiasi punto sia visualizzata la
pagina, QUALSIASI caricamento deve memorizzare com'era la schermata e mostrarla nella stessa identica
posizione. Sembra una roba da dilettanti se ogni caricamento scrolla la view.»*

Detto guardando l'agenda scrollata in basso, sulla lista delle sedute: toccata la freccia del mese, la
pagina si ricarica e riparte dal bordo del calendario.

**Le ancore non bastano, ed è il motivo per cui questo è un modulo e non una `#quarta-ancora`:**
un'ancora ti porta dove sta un *elemento*, non dove stavi *tu*. Sono due cose diverse appena la pagina
è più alta dello schermo, e qui dentro quasi tutto si fa con una navigazione vera — le frecce sono
collegamenti, «salta» ed «elimina» rispondono con un redirect.

### Come funziona

Una riga sola in `sessionStorage`: il percorso che si sta lasciando e a che altezza era. Al
caricamento dopo si rimette **solo se il percorso è lo stesso**, con la query fuori dal confronto —
perché è proprio la query che cambia quando si sfoglia. Quindi `?mese=11` → `?mese=12` è la stessa
schermata e riprende dov'era; arrivare dalla barra è una schermata nuova e comincia dall'inizio.

Si segna mentre si scorre e non solo all'uscita, perché su iOS `pagehide` non è garantito. Si rimette
più di una volta — a caratteri pronti, a pagina caricata — perché finché la pagina non ha la sua
altezza definitiva una posizione più in basso viene troncata dal browser senza dire niente. E dal
**primo gesto** dell'atleta in poi si smette: da lì la posizione è sua, e una pagina che continua a
correggersi sotto il dito è peggio del difetto che cura.

**Avanti e indietro non li tocchiamo**, e `history.scrollRestoration` resta com'è. Il browser ha la
posizione di *ogni* voce della cronologia, questo modulo una sola: metterlo a `'manual'` sarebbe
spegnere il ripristino buono per sostituirlo con uno peggiore. Il caso si riconosce dal tipo di
navigazione, e lì il modulo si toglie di mezzo.

### La riga che l'avrebbe reso inutile

`html { scroll-behavior: smooth }` è nel foglio di stile. Quindi un `window.scrollTo(0, y)` normale
**anima**: la pagina parte dall'alto e ci scivola sopra in mezzo secondo — cioè esattamente lo
scorrimento che si sta togliendo, solo con una curva più elegante. Trovato misurando, non
ragionandoci: `scrollTo(0, 900)`, e a duecento millisecondi la pagina era a **299**, a metà strada.
Un'animazione in corso si legge come una posizione sbagliata. Si ripristina con
`behavior: 'instant'`.

### Come l'ho verificato

In un browser, che è l'unico posto in cui una posizione di scorrimento è un fatto — iPhone emulato,
quattro casi:

```
1. l'atleta guarda le sedute:        scrollY = 900
2. tocca la freccia del mese:        scrollY = 900   (stesso percorso, ?mese=1#mese)
3. arriva da un'altra schermata:     scrollY = 0     (schermata nuova, si riparte dall'alto)
4. tasto indietro del browser:       scrollY = 700   (lo fa il browser, non noi)
```

E la posizione era già giusta a `DOMContentLoaded`, cioè **prima del primo disegno**: non si vede
nessuno scatto, che era metà della richiesta.

### La trappola in cui sono cascato scrivendo il test

La prima stesura di `ThePageComesBackWhereItWasTest` cercava `behavior: 'instant'` nel testo del
modulo **così com'è** — e restava verde anche togliendo la riga dal codice, perché quella frase
compare anche nel commento che spiega perché serve. **Un controllo che passa sulla spiegazione invece
che sul comportamento è un controllo che non c'è.** È scritto in `CLAUDE.md` da dieci occorrenze e ci
sono cascato lo stesso; l'ho scoperto solo perché tolgo sempre la correzione per guardare il test
diventare rosso, e quella volta non lo è diventato. Il test adesso spoglia i commenti prima di
leggere, e le tre asserzioni che contano sono state viste fallire.

### Cosa resta deliberatamente non fatto

Le ancore `#mese` e `#settimana` restano nei collegamenti delle frecce. Senza JavaScript sono l'unica
cosa che tiene l'atleta vicino alla carta che sta sfogliando, e con JavaScript non fanno più danno:
il ripristino arriva prima del disegno e vince. Toglierle sarebbe guadagnare niente e perdere il caso
senza script.

---

## 2026-09-21 — Via le ancore, la sagoma al centro della casella, e due icone che si scambiano posto

Tre cose in un giro, tutte e tre viste su uno schermo e non dedotte.

### 1. Le ancore erano la rivale del ripristino

*«Ora la pagina si sposta in alto e in basso e poi torna al punto iniziale. Risolvi, elimina l'ancora
se quella è il problema.»*

Era l'ancora, e due volte. Il collegamento della freccia portava `#mese`: il browser saltava al bordo
della carta, il modulo del giro prima correggeva, e il movimento si vedeva. E c'era un secondo
movimento tutto nostro — il ripristino si ripeteva a caratteri pronti e a pagina caricata, perché
finché il documento è più corto di quello che sarà una posizione oltre il suo fondo viene troncata in
silenzio. Il motivo era vero e la cura si vedeva lo stesso.

**Le ancore che atterrano sulla pagina da cui sei partito sono state tolte** — le quattro frecce
dell'agenda, le due della striscia della home, e il ritorno dopo «salta / elimina / sposta». **Quelle
che arrivano da un'altra schermata restano**, ed è la distinzione che conta: lì il ripristino non
entra in gioco, è una schermata nuova, e l'ancora è l'unica cosa che posiziona chi arriva. La home
che manda a `/planned#settimana` ne è l'esempio.

**E invece di correggere dopo, si fa spazio prima:** il documento si dichiara alto almeno quanto
serve per contenere la posizione voluta, ci si va in un colpo, e lo spazio in più si restituisce
appena il contenuto vero lo copre. Il fondo della pagina può restare vuoto per un istante — meglio un
pezzo di sfondo in fondo, che nessuno sta guardando, di un salto in mezzo allo schermo.

Misurato campionando la posizione ogni 25 millisecondi dal primo istante del caricamento:
`posizioni attraversate: [900]`. **Una sola**, quindi non c'è niente da vedere muoversi.

### 2. La sagoma al centro della casella, e il difetto che ci stava sotto

*«L'icona della disciplina deve essere centrata e il giorno del mese decentrato, così le icone sono
compresse male.»*

Erano in colonna, numero sopra e sagoma sotto: due righe in un quadrato da trentaquattro pixel vuol
dire che nessuna delle due ne ha più di sedici. Adesso il numero esce dal flusso e va nell'angolo in
alto a sinistra, e la sagoma resta sola al centro della casella intera — da sedici pixel di altezza
disponibile a trentaquattro.

**Ma la compressione aveva una causa precisa**, e vale più della ridisposizione. La regola della
stella delle date segnate era scritta `.agenda-month-cell .ico`, cioè su *qualunque* icona dentro
alla casella, sagome delle discipline comprese. La regola delle sagome più in giù ha la stessa
specificità e vince — ma **rifaceva solo la misura**: il `position: absolute; left: 3px; top: 3px`
restava addosso a ogni disciplina, che finiva inchiodata all'angolo invece di stare al centro. Non si
vedeva come un errore di CSS: si vedeva come icone piccole e storte. Adesso la stella è
`.agenda-month-cell > * > .ico` — figlio diretto, che è lei sola — e la sagoma dichiara
`position: static` per conto suo.

Le misure le ha decise la resa: reso in Chromium dentro a un riquadro largo quanto la carta sul
telefono più stretto, con una, due e tre discipline sulla stessa griglia. A undici pixel le tre in
fila ne facevano trentasette contro i trentaquattro della casella e **uscivano dai bordi** — dove il
riquadro è già finito, quindi a occhio la casella sembrava solo un po' piena. A nove fanno trentuno e
restano dentro. Verdetto finale: **zero sagome fuori dalla propria casella**, a 360 e a 390.

*Quello che resta e che dico perché si veda:* con la sagoma al centro e il numero nell'angolo i due
riquadri si sfiorano sulla diagonale, e su una scarpa — che è l'unica disciplina il cui inchiostro
arriva all'angolo in alto a sinistra del suo riquadro — il numero appoggia sulla punta. È il prezzo
di «centrata» dentro a trentaquattro pixel, e l'alternativa sarebbe decentrare la sagoma, cioè la
richiesta al contrario.

### 3. Il calendario a sinistra del microfono, il fumetto a destra

*«Inverti queste icone»*, cerchiate tutte e due sulla barra in basso.

Erano nell'ordine in cui sono state aggiunte, che non è un ordine. Le due destinazioni non pesano
uguale — il calendario si apre più volte al giorno, la chat quando c'è una domanda — e su un telefono
tenuto in una mano si arriva prima a sinistra del microfono che a destra. Etichette lette ad alta
voce e indirizzi hanno viaggiato con le icone: si scambiano due destinazioni, non due disegni.

Nessun test ne fissa l'ordine, di proposito: è una disposizione, non un invariante, e un test che
inchioda una disposizione va rosso il giorno che qualcuno la cambia apposta.

---

## 2026-09-21 — Le date segnate hanno una casa sola: «Gare, eventi e obiettivi»

*«Quando clicco modifica o aggiungi una gara o un evento (rinomina in "aggiungi una gara, evento o
obiettivo") deve aprirmi la schermata "gare e obiettivi" (idem nel menu laterale rinominalo in
"gare, eventi e obiettivi").»* E subito dopo, vedendo il primo tentativo: *«ora apre il form in
homepage e non va bene, deve rimandare alla sezione dedicata»*.

**La stessa gara si correggeva in due schermate diverse** a seconda di dove la si incontrava: sulla
home dentro a un riquadro che si apriva in posto, e sulla pagina delle gare non si correggeva
affatto. Una schermata dentro una schermata, e sulla home — dove quello che serve è *cosa faccio
oggi* — un modulo da cinque campi che nessuno aveva chiesto di vedere.

### Dove sta adesso

- **Sulla home resta un collegamento**, con lo stesso disegno di prima — il cerchio col più e la
  scritta — perché cambia dove porta, non cos'è. Porta `?aggiungi`, così di là il riquadro è già
  aperto sul modulo: mandare qualcuno su una pagina dove deve ritrovare e ripremere il comando che
  ha appena premuto è un tocco di cerimonia al posto di un'azione.
- **«Modifica» porta il modulo con sé.** Il riquadro della gara è un collegamento a
  `/events?edit=<id>`, che adesso atterra sulla pagina delle gare invece che sulla home; lì il
  modulo non sta più dentro a un elenco, ce lo porta la riga stessa, attaccato alla gara di cui
  parla. È anche il modo in cui non c'è da chiedersi quale dei tre *«COME LA CHIAMI?»* appartenga a
  quale.
- **Un frammento e non due copie:** il modulo di correzione è `eventEdit(event)`, e lo usa sia il
  riquadro della home sia la riga della pagina delle gare. *«Il box deve essere identico»*, ed è
  identico perché è lo stesso.
- **La carta delle gare non ha più il `th:if`**: con zero gare segnate spariva, e con lei sparirebbe
  adesso l'unico modo di aggiungerne una — cioè si toglierebbe di mezzo esattamente a chi ne ha
  bisogno. La condizione è scesa sull'elenco.
- **Tutti i ritorni** — salvataggio, correzione, eliminazione — atterrano sulla carta delle gare. Il
  verso si è invertito: quella pagina è la regola e la home l'eccezione da nominare, perché la X
  della riga è l'unico comando rimasto lì.

### I nomi

`event.open` diventa *«Aggiungi una gara, evento o obiettivo»* e la voce del cassetto *«Gare, eventi
e obiettivi»*. **Ho rinominato anche il titolo della pagina**, che non era chiesto: una voce di menu
e la pagina che apre devono dire la stessa cosa, o si leggono come due posti diversi.

### La trappola in cui sono cascato, di nuovo

La prova nuova rende la riga e controlla che il modulo ci sia quando si corregge e non ci sia
altrimenti. La prima stesura cercava `event-edit`, e **`week-next-event-edit` — la voce «Modifica»
della riga — contiene quella stessa stringa**: il controllo sulla presenza era verde senza modulo, e
quello sull'assenza non poteva essere verde mai. Due asserzioni, tutte e due bugiarde, e la seconda
è andata rossa sul codice giusto — che è l'unico motivo per cui me ne sono accorto. Adesso cercano
`class="event-edit"` e `data-event-form`.

È **la stessa trappola** del `nav.plan` dentro a `landing.nav.plans`, scritta in `CLAUDE.md` da
prima di stasera. Un identificatore cercato dentro a del testo vuole un confine da tutte e due le
parti, sempre.

### Come l'ho verificato

Rendendo, non leggendo: il pezzo nuovo è una chiamata a un frammento **con parametri** dentro a un
`th:block` condizionale, e lì ci sono due modi di sbagliare che un `contains` non vede — un'
espressione non valida tronca la pagina con stato 200, e un `th:if` messo sullo stesso tag del
`th:replace` non decide niente, perché l'inserimento vale 100 e la condizione 300. La prova rende la
riga nei due casi e guarda cosa esce.

---

## 2026-09-22 — L'audit, e la regressione che aveva trovato

Chiesto un audit su logiche in conflitto, scadute o ripetute, codice morto e ottimizzabile. Ha
trovato cinque cose; quattro sono corrette qui, la quinta è in `docs/BACKLOG.md` §5 con il perché.

### La regressione: una data passata non si vedeva più da nessuna parte

E l'avevo introdotta io un'ora prima, spostando il riquadro delle date dalla home a «Gare, eventi e
obiettivi». La catena, che nessuno dei due passaggi da solo mostrava:

- l'elenco **dentro** al riquadro dipende da `${athleteEvents}`, che lo mette solo
  `DashboardController` — e la home quel frammento non lo rende più;
- l'elenco su `/programma` è l'altro, e filtrava `daysAway() >= 0`.

Risultato: **una gara di ieri non compariva e non si correggeva in nessuna schermata**, e «Modifica»
da una casella del calendario del mese atterrava su una pagina che quella riga non ce l'aveva. Cioè
proprio il caso per cui la correzione esiste — *«vale anche per i giorni passati: una gara di ieri si
corregge eccome, è il caso in cui il nome o la data erano sbagliati»*, scritto nei commenti del
calendario da prima.

**Il filtro è caduto.** La ragione per cui c'era era buona finché quella carta era solo un riepilogo
di preparazione: *«una gara passata sarebbe una riga su cui non si può fare niente»*. Da quando è
anche il posto in cui le date si scrivono e si correggono, è esattamente una riga su cui c'è da
fare. La finestra resta quella di `forTheDashboard` — indietro non all'infinito, perché una lista che
cresce per sempre è una lista che nessuno guarda più.

**E la riga ha imparato il passato.** `eventRow` aveva due rami — oggi, e fra N giorni — e non era
una svista: su quella striscia le date arrivavano già filtrate alle future (`nextOf`, `upcomingOf`),
quindi il verso del tempo era sempre lo stesso. Adesso ne ha tre, come l'elenco che c'era prima.
Senza il ramo di mezzo una gara passata avrebbe detto **«fra -23 giorni»**: la sottrazione il segno
ce l'ha, la frase no. La riga passata resta, spenta — bordo senza accento e opacità — perché è una
cosa da ricordare e non una verso cui puntare, ed è la stessa scelta che faceva l'elenco tolto.

### Sei attributi calcolati a ogni caricamento e letti da nessuno

`weekWrapUp` e `weightReminderDue` erano **due letture al database per ogni apertura della home** —
la pagina più aperta dell'applicazione — per un valore che non arrivava sullo schermo. Gli altri
quattro (`athleteEvents`, `weekGlance`, `nothingChosenYet`, `currentWeightKg`) costavano niente ed
erano solo rumore nel modello. Tolti tutti e sei.

Il setaccio che li ha trovati è una riga sola: tutti gli `addAttribute("...")` dei controller contro
il nome cercato **con i confini di parola** nei template. Senza i confini la prima passata ne aveva
dichiarati morti quindici, dieci dei quali erano vivi in mezzo a un'espressione più lunga — la
trappola di casa, e qui in un setaccio invece che in un test.

### Una frase di `CLAUDE.md` diventata falsa

*«There are 43 repository queries written that way (`findByIdAndUserId`)»*, in due punti. **Sono
66.** È lo stesso difetto che il file descrive per i test — *un test che inchioda una costante che si
muove si rompe da sé* — solo che in prosa non si rompe niente: la frase diventa falsa in silenzio e
la legge chi arriva dopo. Riscritta come proprietà: *decine, e il numero sale*.

### Una chiave senza traduzione

`plan.scan.error.couldNotCreate` esisteva solo in inglese, e la usa `TrainingPlanController`: un
atleta italiano che sbaglia la scansione di una scheda leggeva un messaggio in inglese. Aggiunta.
Adesso i due pacchetti hanno lo stesso numero di chiavi.

### Cosa resta fuori, e perché

Il codice morto — metodi Java, 35 regole di foglio, 38 righe di markup irraggiungibile — sta in
`docs/BACKLOG.md` §5. Non è prudenza: è che questo commit corregge un difetto che l'atleta vede, e
deve restare piccolo abbastanza da poterlo leggere e da poterlo tornare indietro da solo. Una pulizia
che tocca una dozzina di file mescolata a una correzione vuol dire che, se qualcosa va storto, non si
sa quale delle due metà è stata.

### Le prove

Due, e tutte e due viste fallire prima di essere lasciate verdi: che il recap porti anche le gare
passate (rimettendo il filtro va rossa), e che la riga passata si **renda** con la frase giusta e con
il modulo che si apre anche su di lei (togliendo il ramo del passato va rossa). La seconda rende il
frammento invece di leggerlo, perché *«fra -23 giorni»* è una cosa che si vede solo rendendo.

E guardata: resa in Chromium dentro a un riquadro largo quanto la carta sul telefono più stretto, la
riga futura accesa in accento e quella passata spenta, con «Modifica» e la X leggibili in tutte e
due — sono la ragione per cui la riga passata è ancora lì.

---

## 2026-09-22 — La pulizia del codice morto, e le quattro prove che sono andate rosse

Il punto dell'audit tenuto fuori dal commit della correzione — *«se il 2 puoi farlo subito fallo,
altrimenti tienilo per un commit a parte, valuta te»* — fatto subito, ma **in un commit suo**: quello
prima correggeva un difetto che l'atleta vede, e deve restare piccolo abbastanza da leggerlo e da
tornarci indietro sopra. Una pulizia da una dozzina di file mescolata a una correzione vuol dire che,
se qualcosa va storto, non si sa quale delle due metà è stata.

### Cosa è uscito

Dodici metodi Java (fra cui `DietPlanStore.keep`, un **percorso di scrittura** che nessuno invocava
più da quando `replace` ha preso il suo posto, con la costante e le due query del repository che
teneva in piedi), 29 regole di foglio di stile su 2171, e 38 righe di markup che non si rendevano
mai. Il contatore delle regole lo dà il parser del browser, non un `grep`: 2171 → 2146, con zero
regole superstiti fra quelle dichiarate morte.

### Le quattro prove rosse, che sono la parte che conta

Nessuna delle quattro si poteva prevedere leggendo, e ognuna dice qualcosa che vale più della riga
che ha tolto.

**1. Un test teneva in vita una regola.** `AFieldLooksLikeAFieldTest` sorvegliava che *tre* campi si
vedessero come campi; il primo era `input.plan-title-input`, e nessun elemento lo portava più. La
regola esisteva perché il test la chiedeva. È l'anello che chiude: codice morto con una prova addosso
sopravvive a qualunque giro di pulizia, perché il giro di pulizia guarda il rosso e il rosso non
arriva.

**2. Una garanzia vera stava su markup morto.** `TheDatesTheyMarkedTest` sorvegliava che una gara di
ieri si leggesse *«1 giorno fa»* e non *«1 giorni fa»* — la regola delle chiavi contate, scritta in
`CLAUDE.md`, sulla riga che si legge **il giorno dopo la gara**. La sorvegliava sull'elenco dentro al
riquadro, cioè su markup che non si rendeva più. **La garanzia è stata spostata, non cancellata**:
adesso rende la riga della gara, e controlla anche il singolare in avanti (*«fra 1 giorno»*), che
prima non guardava nessuno.

**3. Ho preso in pieno la trappola dell'elenco condiviso.** Togliere `.magic-write > summary` da

```
.discipline-card > summary,
.plan-import > summary,
.magic-write > summary { … }
```

per riga lascia le prime due **penzolanti**, e la regola successiva finisce a loro. Le graffe restano
in pari, niente va in errore, la pagina si rende — è scritto in `CLAUDE.md` da prima, e ci sono
andato dentro lo stesso perché il mio setaccio guardava solo i selettori sulla riga della graffa.
A trovarlo è stato `PlanCardFoldTest`. La versione buona risale le righe finché la precedente finisce
con una virgola, e per gli elenchi misti toglie **solo** le righe morte.

**4. Il migliore: un secondo salva che si muoveva a memoria.** `BottomBarAndSavedTest` sorvegliava
che il salva galleggiasse sopra la barra e si alzasse con lei, e lo faceva su `.plan-save-bar`, che
**ripeteva** il numero della barra sommandoci il proprio stacco: i due si muovevano insieme finché
qualcuno si ricordava di cambiarli tutti e due. Quello vivo, `.save-float`, non ripete niente — legge
`--bar-h`. Togliendo il morto la prova è finita sul vivo, e adesso sorveglia una cosa che è vera **per
costruzione** invece che per memoria.

### E il setaccio che aveva sbagliato

Quattro metodi dell'elenco erano **vivi**: usati come riferimento a metodo
(`AthleteGoal::impliesRunningAndGym`), che non ha parentesi — e il setaccio cercava le parentesi. Se
n'è accorto il compilatore. Per dire che un metodo Java è morto servono tre ricerche e non una: la
chiamata `nome(`, l'accesso per proprietà di Thymeleaf `${x.nome}`, e il riferimento `::nome`.

### E un parser che diceva verde mentre tagliavo i commenti

La prima stesura della potatura lavorava per indici di carattere e risaliva a cercare l'inizio del
selettore: risaliva **dentro ai commenti**, e ne ha spezzati tre a metà. Il contatore delle regole
diceva 2142 e zero superstiti, cioè verde — perché **un parser CSS i commenti non li vede**. Il
controllo giusto era un'altra cosa, e costa una riga: *il diff aggiunge righe?* Una potatura è
sottrattiva; se aggiunge, sta riscrivendo qualcosa. Zero righe aggiunte, salvo le otto degli elenchi
misti riscritti a mano.

### Come ho verificato che non si sia rotto niente

Suite verde su build **pulito** — 2319, e il pulito non è pedanteria: con la compilazione incrementale
`test-compile` era passato mentre due test chiamavano un metodo che avevo appena tolto. Poi, a
runtime: il dito vero via CDP sposta ancora un allenamento (`ATTERRATO=2026-10-07`), la pagina torna
dov'era attraversando **una sola posizione**, il foglio ha 2146 regole e nessuna superstite, e la
carta delle gare resa a larghezza di telefono mostra la futura accesa, la passata spenta con *«9
giorni fa»*, e il riquadro che ne aggiunge una in fondo.

---

## 2026-09-22 — La salute ha la riga di Strava, e il monitor la freccina di tutti

Due richieste, una regola sola: **la stessa cosa si disegna nello stesso modo.**

### La riga della salute

*«Metti lo stesso widget anche per health, stessa grafica sotto strava.»*

Stesse classi e non una copia somigliante — `.sync-line`, `.sync-dot`, `.sync-go` — perché le classi
*sono* il disegno: copiarlo a mano vuol dire due pastiglie che fra un mese non si somigliano più.
Stessa destinazione, `/connections`, dove la carta della salute ha preso un `id="salute"` su cui
atterrare (un'ancora che arriva da un'altra schermata è l'unica cosa che posiziona chi arriva — vedi
la voce del 21/09).

**Non compare con il pilota spento.** `HEALTH_SYNC_ENABLED` a false vuol dire che la lettura dal
telefono non esiste per quel deploy, e una riga che invita a collegarla sarebbe una funzione
presentata come disponibile quando non lo è — la stessa regola scritta per gli abbonamenti. Il flag
è quello che legge già la pagina Connessioni, non un secondo.

E «collegata» vuol dire `complete()`, cioè tutti e tre i permessi: passi, sonno e allenamenti. Un
puntino acceso con due permessi su tre direbbe una cosa che non è vera per la lettura che manca.

### Il segno che apre il monitor nutrizionale

*«L'icona che espande il monitor nutrizionale deve essere come tutte le altre, ovvero a destra e con
lo stesso simbolo.»*

Era l'unica piega dell'applicazione con un segno suo: un **triangolo pieno** che il foglio di stile
disegnava con un `::after` attaccato all'`<h3>`. Da cui le due cose che si vedevano — stava a
sinistra (appeso alla scritta, non in fondo alla riga) ed era un'altra forma. Adesso porta
`.session-detail-mark` nel markup, come ogni altra, e gira all'apertura.

Una riga di foglio che vale la pena di spiegare: il segno prende `margin-left: auto`, **tranne**
quando è preceduto dalla cifra di oggi, che quel margine ce l'ha già. Due margini automatici sulla
stessa riga si dividono lo spazio, e la cifra finirebbe a metà strada invece che a destra — cioè un
difetto nuovo al posto di quello tolto. Guardato in rendering nei tre casi: chiuso con la cifra,
aperto con la cifra, e chiuso senza (chi non ha ancora mangiato niente).

---

## 2026-09-22 — Gli indici che mancavano, e la specie di difetto che nascondevano

*«Fai uno scan delle query più pesanti, poi dimmi quali indici sono necessari.»* — e poi
*«applicali su railway»*.

Sono 37 repository, 324 query derivate e una trentina scritte a mano. La risposta corta è che quasi
tutte stanno bene: l'appartenenza sta dentro alla query in tutta l'applicazione — `findByIdAndUserId`
— e quasi ogni tabella ha già un indice che parte da `user_id`, scelto bene e spesso parziale. Le
eccezioni sono sette, e sono di due specie sole.

### La prima specie: una pagina che legge i dati di tutti per mostrarne uno

`chat_conversations` era l'**unica** tabella con una colonna `user_id` e nessun indice che partisse
da lì: la chiave primaria è l'id della conversazione, e non c'era altro. Le due letture che la chat
fa a ogni apertura — *l'ultima conversazione di questo atleta* e *le sue ultime N* — leggevano
quindi la tabella intera e poi ordinavano.

È il difetto che fa più paura dei sette, e non per quanto costa oggi: per **come cresce**. Non con la
storia di chi sta leggendo — quella è la crescita che ci si aspetta e che si misura — ma con il
numero di iscritti. Un atleta che apre la chat paga le conversazioni di tutti gli altri, e finché gli
altri sono pochi non si vede niente di niente.

### La seconda specie: sei chiavi esterne senza indice

PostgreSQL indicizza da solo il lato **referenziato**, mai quello che referenzia. Quindi quando la
riga puntata viene cancellata, il controllo di integrità deve cercare chi la puntava, e senza indice
quella ricerca legge la tabella intera — di tutti gli atleti — **una volta per ogni riga cancellata**.

Non si incontra mai provando, perché in prova si cancella una riga per volta da tabelle che ne hanno
tre. I due casi veri qui sono:

- **disconnettere Strava**, che cancella in un colpo solo l'intero storico importato di un atleta:
  centinaia di righe, cioè centinaia di scansioni di `planned_sessions` e altrettante di
  `import_jobs`;
- **cancellare una scheda**, che è un bottone normale e non un'amministrazione. Cancella in cascata i
  suoi quaranta esercizi, e ognuno di quei quaranta faceva partire una scansione di
  `workout_exercise_notes` — una delle tabelle che crescono senza limite, una riga per esercizio di
  ogni seduta di palestra di ogni atleta. Quaranta scansioni di una tabella grande, per un bottone.

Tutti e sei gli indici sono parziali (`WHERE ... IS NOT NULL`): la colonna è nullable in tutti e sei
e quasi sempre nulla, e le righe nulle al controllo di integrità non servono mai. 240 kB contro 3,5
MB, a parità di piano.

### Misurati, non dedotti

Su un PostgreSQL 16 vero, prima di scrivere la migrazione, perché *«questo indice servirà»* è una
credenza finché non la si è vista:

| | senza indice | con indice |
| --- | --- | --- |
| l'ultima conversazione di un atleta, su 200.000 conversazioni | 19,8 ms (200.000 righe lette per restituirne una) | 0,040 ms |
| venti cancellazioni, tabella referenziante da 500.000 righe | 566 ms | 1,5 ms |

E con `EXPLAIN`, la cosa che non si vede sbagliata: che l'indice **parziale** venga davvero usato dal
controllo di integrità. `fk = $1` implica `fk IS NOT NULL` e PostgreSQL lo dimostra — ma se non lo
facesse, l'indice ci sarebbe, la query funzionerebbe, e la migrazione non avrebbe fatto niente senza
che niente diventasse rosso.

### La prova, che è la metà che vale

`EveryForeignKeyIsIndexedTest` rilegge le migrazioni nell'ordine in cui Flyway le applica — tenendo
conto di ciò che viene tolto per strada, perché una tabella cancellata nella V11 non deve essere
ancora lì a chiedere un indice — e chiede due cose: che ogni chiave esterna apra un indice, e che
ogni tabella con `user_id` ne abbia uno che parte da `user_id`. È una scansione del testo, cioè lo
strumento giusto per un fatto sul sorgente e per niente altro.

Ha già fatto il suo lavoro una volta prima di essere finita: scrivendo la migrazione avevo lasciato
fuori `macro_cycles.event_id`, e l'ha nominata. Ed è stata vista fallire in tutti e due i sensi,
togliendo gli indici e rimettendoli.

### Cosa è deliberatamente **non** fatto

Il lavoro notturno chiede *«chi si è allenato da...»* su quattro tabelle filtrando **solo per data**,
senza `user_id`: quegli indici `(user_id, data)` non lo possono servire, e sono quattro scansioni
complete. Restano. Sono quattro scansioni una volta per notte alle tre del mattino, contro quattro
indici in più da mantenere a ogni singola scrittura di attività, peso, check-up e pasto — e quella
query legge comunque una frazione grossa delle righe recenti, che è il caso in cui una scansione è la
scelta giusta e non il ripiego. Si rivede quando quelle tabelle passano il milione di righe, non
prima. Scritto qui perché la prossima persona che fa questo giro le trovi già guardate.

E la migrazione **non** usa `CREATE INDEX CONCURRENTLY`: Flyway esegue ogni migrazione dentro a una
transazione, e `CONCURRENTLY` non ci può stare. Il prezzo è il lock in scrittura durante la
costruzione, che su queste tabelle a oggi è millisecondi — e in `DEPLOYMENT.md` c'è scritto quando
smetterà di esserlo.

---

## 2026-09-22 — Da ogni schermata si torna indietro, e si torna indietro nello stesso modo

*«Le varie pagine devono avere torna indietro come (stile torna alle schede), il messaggio può
essere anche generico Indietro.»*

La procedura guidata della scheda nuova era l'**unica** schermata dell'applicazione con un modo di
tornare da dove si era arrivati. Da tutte le altre si usciva aprendo il cassetto o la barra in
basso, cioè **scegliendo una destinazione invece di tornare indietro** — che sono due gesti diversi,
e il secondo non c'era.

Adesso ce l'hanno tutte e diciotto, con lo stesso disegno: un `<a class="back-link">` con la chevron
disegnata da un `::before` nel foglio di stile, non nel markup.

### Un collegamento, non `history.back()`

Una schermata si raggiunge anche da un segnalibro, da una notifica, o dopo l'invio di un modulo — e
in tutti e tre i casi la storia del browser porta altrove, a volte sulla stessa pagina prima del
POST, cioè da nessuna parte. Quindi la destinazione è il **padre della schermata**, che è sempre lo
stesso da qualunque parte si sia arrivati: `/sessions` per un allenamento e per il dettaglio di
un'attività, `/plans` per una scheda, `/planned` per il programma e la settimana, la home per tutto
il resto. E costa zero script, che su questa CSP è anche l'unica via.

### Una parola sola

Ogni schermata potrebbe nominare la propria destinazione — *«Torna alle schede»* lo faceva, ed era
più informativo. Ma allora ogni schermata nuova deve inventarsi la propria frase, e la seconda che
se ne dimentica lascia due forme della stessa cosa sulla stessa applicazione. `nav.back=Indietro`,
uguale ovunque; `plan.createWizard.back` è stato ritirato con la sua frase.

### Chi non ce l'ha, e perché

Le tre destinazioni della barra in basso — home, agenda, chat — perché sono *loro* il posto in cui
si torna. L'ingresso, che sta fuori dal guscio. Le pagine di errore, che hanno già la loro via
d'uscita con le parole del caso. E i passi dell'iscrizione, che hanno un indietro loro: quello torna
al **passo** precedente, non al padre, ed è una cosa diversa che si chiama uguale.

L'elenco delle eccezioni è scritto a mano dentro alla prova, una riga per decisione: una pagina
nuova non ci finisce per sbaglio, ci finisce perché qualcuno ha scritto perché.

### La prova, e la parte che solo il rendering dice

`EveryPageHasAWayBackTest` fa il pavimento — ogni pagina che consegna il proprio `<main>` al guscio
e non è nell'elenco porta il collegamento — ma il controllo che conta è l'altro: il frammento
**prende un parametro**, e un'espressione di collegamento passata come argomento è esattamente la
cosa che o funziona o tronca la pagina con stato 200. Leggerla nel sorgente non lo dice; renderla
sì. E la regola del foglio di stile è sorvegliata sul carattere della chevron, non sulla frase che
la descrive.

Viste fallire tutte e tre, una mutazione per assertione. E guardata in rendering a 390 px nelle due
posizioni in cui compare: dentro a una carta (la scheda nuova, dov'era prima) e sopra alla prima
carta (tutte le altre).

---

## 2026-09-22 — «Non va il bottone»: andava, e per venti secondi non lo diceva

*«Onboarding schede palestra non va bottone per creazione.»*

Il bottone c'era, il gestore funzionava, la scheda veniva scritta. Il difetto è quello che c'è **in
mezzo**: `/welcome/gym/ai` è un `<form>` normale che atterra su un redirect, e fra la pressione e il
redirect ci sono **venti secondi di chiamata al modello** in cui non cambia assolutamente niente —
nessuna animazione, il bottone non cambia parola, la pagina resta identica. Da fuori è
indistinguibile da un bottone rotto, ed è stato riferito come tale.

**E la seconda pressione non è innocua.** L'endpoint non è idempotente: il secondo invio scrive un
**altro** gruppo di schede e spende una **seconda** interazione della giornata. Chi crede che non
abbia funzionato — cioè chiunque, dopo venti secondi di niente — paga due volte e si ritrova le
schede doppie. Il difetto non era il silenzio, era il silenzio *più* quello che il silenzio induce a
fare.

Il rimedio esisteva già e stava due schermate più in là: `data-waiting` sul modulo, che `app.js`
scopre all'invio **e che disabilita i submit** — cioè cura tutte e due le metà con un attributo. Era
applicato alle due letture di foto lunghe (la scheda fotografata, il piano alimentare) e il commento
che lo accompagna descrive esattamente questo guasto: *«la pagina resta ferma per venti secondi e il
bottone si preme una seconda volta»*. Le due attese della procedura guidata non ce l'avevano.

Adesso ce l'hanno tutte e due — la scheda di palestra con il bilanciere, la settimana proposta con
le scarpe — perché sono le **stesse** due chiamate al modello dell'intera iscrizione.

### La prova, e cosa non dimostra

`ASlowPressSaysSoTest` tiene un elenco scritto a mano di indirizzi che fanno aspettare l'atleta e
chiede che il modulo che li invia porti `data-waiting`. Scritto a mano perché *«questo endpoint
chiama il modello»* non si legge dal markup, e una riga in più lì è il prezzo di una funzione nuova
che fa aspettare qualcuno. Il secondo controllo è quello che di solito manca: che l'`id` nominato
**esista** — un `data-waiting` che punta al nulla non scopre niente, non solleva niente, e lascia la
pressione muta esattamente come prima.

### E una schermata che nessuno rivede mai

`EveryOnboardingStepRendersTest` rende **tutte e undici** le schermate dell'iscrizione attraverso
`ThymeleafViewResolver`, come le risolve il DispatcherServlet, e ne scrive le pagine in
`target/onboarding`. Due ragioni, tutte e due già costate qui:

- con il motore nudo `th:field` non ha un `BindStatus` e ogni campo di questi moduli muore, quindi
  una prova che non passa dal resolver non prova niente su queste schermate;
- **rendere un frammento non dimostra che una vista si risolva** — e queste undici sono le pagine
  che nessuno rivede mai: si attraversano una volta, il giorno dell'iscrizione, e chi lavora al
  progetto le ha già attraversate. Un difetto lì lo incontra solo chi si sta iscrivendo, cioè
  esattamente la persona che non ha ancora un motivo per scrivere a qualcuno invece di chiudere la
  scheda.

**E guardarle ha ripagato subito, su un difetto mio.** La chiave del messaggio di attesa era finita
*dentro* al valore precedente, che è scritto su due righe con la barra di continuazione: la prova
era verde — controlla il markup, non il pacchetto — e sulla schermata c'era scritto
`??onboarding.gym.writing_it??`, con la coda della chiave rovesciata dentro alla frase sotto. Un
file `.properties` con le continuazioni non si modifica con una regex che guarda una riga sola.

---

## 2026-09-22 — S1: l'iscrizione chiede da dove parti, e smette di offrire vie d'uscita

Quattro voci, e una richiesta arrivata in mezzo.

### Il livello è della disciplina, non dell'atleta

*«Chiedere livello atleta (passo km, km tot in media, numero di sedute a settimana, da quanto ti
alleni)(da quanto ti alleni, numero di giorni in palestra, massimale squat e panca piana
facoltativo).»*

`V96` mette quattro colonne nullable su `user_disciplines`: anni, passo in secondi al chilometro, i
due massimali. **Sulla disciplina e non sul profilo**, perché si può correre da dieci anni e aver
messo mano a un bilanciere sei mesi fa, e un numero solo per tutte e due direbbe una cosa falsa di
entrambe.

E servono davvero, non sono una curiosità: **i km a settimana dicono quanto ti alleni, non quanto
vai forte.** Cinquanta chilometri non dicono se li corri a 4:30 o a 6:30, quindi senza almeno una
prestazione dichiarata un livello non si stima affatto — ed è il motivo per cui questa migrazione
viene prima dei due anelli in cima alla home.

**Tutto facoltativo e niente vincoli del browser.** Il passo è un campo di testo (`5:30`), i
massimali pure: *illeggibile* vuol dire «non l'ha detto» e lo decide il server. La convalida del
browser vale per **modulo**, e con dieci campi su una schermata un campo rifiutato mentre la sua
disciplina è chiusa non si può nemmeno mettere a fuoco per segnalarlo — scrive in console e il
bottone non fa niente. È la trappola che ha già reso muto il salvataggio di una scheda intera.

I campi compaiono solo per la disciplina spuntata, e lo decide `:has()` nel foglio di stile invece
di uno script: cinque discipline per quattro campi sono venti scatole in colonna, e una schermata
che chiede venti numeri è una schermata che si chiude.

**E il livello non si perde quando lo salva un'altra pagina.** Delle tre schermate che scrivono le
discipline solo il primo accesso chiede il livello, quindi `replaceAll` lo riporta da quello che
c'era — esattamente come fa già con gli abbinamenti, e per la stessa ragione: sarebbe una perdita di
dati che nessuna schermata dice.

### La divisione è un elenco, e una divisione ha un minimo di giorni

*«La creazione schede in base a split, giorni ecc va anche in onboarding.»*

`GymSplit` è un vocabolario — decide il coach, full body, sopra/sotto, spinta/trazione/gambe, un
gruppo al giorno — e non una frase libera: è la decisione che cambia di più il risultato (quattro
giorni full body e quattro giorni di spinta/trazione/gambe sono due schede diverse a parità di tutto
il resto) ed è anche quella che un atleta sa nominare.

**Ogni divisione dichiara il suo minimo di giorni, e questo è il pezzo che conta.**
Spinta/trazione/gambe in due giorni non è spinta/trazione/gambe: è full body con un nome sbagliato.
Il controllo sta in Java prima della chiamata, perché un modello a cui si chiede una cosa che non
esiste **inventa qualcosa** invece di rifiutare. E ripiega su «decide il coach», non sulla divisione
più vicina che entra: scegliere al posto dell'atleta una cosa che non ha chiesto è peggio che
lasciar decidere chi ha davanti anche gli obiettivi e gli infortuni.

### «Tue considerazioni», un campo solo

*«Tutti devono indicare anche le considerazioni dell'utente, "tue considerazioni", chiuso di default
ed espandibile.»* Il *tutti* sono le voci dello storico che verranno; il frammento nasce ora perché
un posto che ne aveva già uno c'era — il check-up — e lo aveva scritto a mano.

Chiuso di default, con il segno di piega di tutte le altre. E **niente vincoli lì dentro**: è una
piega chiusa, e un controllo rifiutato dentro a una piega chiusa non si può mettere a fuoco per
dirlo. `maxlength` è l'unico ammesso perché non rifiuta, taglia.

Spostando il campo tre chiavi sono rimaste senza schermata e una prova è diventata rossa. **È il
momento "sposta o cancella"**: le chiavi si cancellano, l'asserzione si sposta. Il tetto di 500
caratteri resta una decisione *del check-up* — è lui che lo passa — quindi la prova ora guarda lì,
invece di sparire insieme al markup.

### La barra in basso non c'è durante l'iscrizione

*«La bar centrale deve apparire solo dopo onboarding, non ha senso ci sia anche durante
onboarding.»* Non è estetica: le undici schermate sono **una strada sola** — avanti, indietro, «lo
inserisco dopo» — e cinque destinazioni in mezzo allo schermo sono un invito ad abbandonarla proprio
mentre si raccolgono le risposte senza le quali il resto dell'applicazione non può dire niente.

`duringSetup`, un attributo esplicito messo da `render()`, e non «esiste la variabile `step`»: un
nome generico letto dal guscio è una condizione che si accende il giorno che una pagina qualunque
mette nel modello una variabile chiamata allo stesso modo.

### Il banco di prova rendeva schermate vuote

Due volte, e vale la pena scriverlo perché è la stessa forma: `EveryOnboardingStepRendersTest`
passava un `GoalsForm` vuoto, quindi **l'elenco delle discipline non si disegnava affatto** — la
prova era verde su una schermata senza niente dentro. Idem per le divisioni di palestra, dove il
`<select>` usciva senza una sola opzione. Un banco che non può vedere il guasto non è una conferma:
adesso semina discipline vere con un livello dentro, e controlla che i campi e le opzioni escano.

---

## 2026-09-22 — Le tre domande che c'erano e non si vedevano, e una INSERT che non tornava

*«Non vedo dove chiedere passo su km secco, passo di 5km (facoltativo), dove chiedere che tipo di
scheda vuole ottenere, e una sezione dove chiede da quanto si allena alle due discipline e i
massimali.»*

Aveva ragione su tutte e tre, e su una in un modo che vale la pena scrivere.

### Il passo sono due numeri, non uno

`V96` aveva una colonna sola, chiamata *«il passo che tieni di solito»* — e **quella domanda non ha
una risposta**: il passo che tieni dipende da quanto corri. Un 3:40 sul chilometro secco e un 3:40
sui cinque chilometri sono due atleti diversi, e la distanza fra i due numeri è esattamente ciò che
dice se uno è veloce o se è resistente. Con un numero solo si può collocare l'atleta su una
tabella; con due si può capire su **quale** tabella collocarlo.

`V97` rinomina la colonna in `pace_1k_s_km` e ne aggiunge una per i cinque. La `V96` è applicata in
produzione e non si tocca — le migrazioni applicate sono immutabili — quindi il nome che dice la
verità arriva da una migrazione nuova.

Il km secco è la domanda principale perché chiunque corra sa più o meno a che passo fa un
chilometro tirato; i cinque li sa chi li ha misurati, e la schermata lo dice — *«passo sui 5 km (se
lo sai)»* — invece di lasciarlo capire dal fatto che si può saltare.

### «Che tipo di scheda» è una domanda diversa da «come dividerla»

`GymSplit` dice **come** spartire i giorni, `GymFocus` dice **a cosa serve** la scheda, e si
leggevano come una sola cosa perché ce n'era una sola. Quattro giorni sopra/sotto per mettere massa
e quattro giorni sopra/sotto per rientrare dopo una pausa hanno la stessa *forma* e non gli stessi
esercizi, non le stesse ripetizioni e non gli stessi recuperi.

È la domanda che sposta di più **ripetizioni e recuperi**, cioè i due numeri che l'atleta non si
corregge da solo dopo: il nome di un esercizio si cambia in due secondi, uno schema di serie
sbagliato si tiene per dodici settimane.

### Una domanda che non si vede è una domanda che non è stata fatta

Gli anni, il passo e i massimali **c'erano già**, appesi in coda ai bersagli settimanali — e si
leggevano come «altri due numeri», cioè non si leggevano. Adesso sono una sezione con un titolo
suo, *«Il tuo livello — corsa»*, staccata dalla riga della disciplina da un filo.

Vale come regola: un campo aggiunto alla fine di una fila di campi esistenti eredita il loro peso
visivo, che è «un dettaglio di quello sopra». Se è una domanda nuova, deve sembrare una domanda
nuova.

### E una INSERT con dieci colonne e nove segnaposto

Aggiungendo le due colonne del passo: dieci nomi, nove `?`, dieci argomenti. **Il compilatore non
lo vede** — è una stringa. **La suite non lo vede** — tutto ciò che apre un database è
`@RequiresDocker` e si salta dove Docker non c'è. Lo vede l'atleta, la prima volta che salva, sotto
forma di una schermata che non salva niente. Il diff sembrava a posto, e lo sembra sempre: le tre
liste stanno su righe diverse e nessuno le conta a mano.

`EveryInsertCountsItsPlaceholdersTest` le conta. Due cose imparate scrivendolo, e sono entrambe
sulla prova e non sul codice:

- **La prima versione contava i `?` e si fermava alla prima parentesi annidata**, quindi dichiarava
  rotte due `INSERT` sane: una che usa parametri con il nome (`:userId`) e una che fra i valori ha
  `now()` e due costanti. Quello che deve tornare non sono i segnaposto: sono i **valori**, comunque
  siano scritti, contati alle virgole di primo livello.
- **La seconda versione era verde su tutto perché saltava ogni `INSERT`**: un indice sbagliato di
  uno faceva cominciare la ricerca del `VALUES` *sulla* parentesi chiusa invece che dopo. È
  esattamente il modo in cui un controllo che sorveglia un'assenza fallisce aperto — nessun rosso,
  nessun sospetto. Adesso il numero di confronti fatti è a sua volta un'asserzione.

### E una regola scritta due volte

`.discipline-level` è finita definita in due punti, e la seconda vinceva **solo per le dichiarazioni
che ripeteva**: avrebbe tolto il `display: flex` senza dirlo. `StylesheetClashTest` l'ha presa prima
del rendering — è il caso per cui esiste.

---

## 2026-09-22 — «Cancellare l'account cancella tutto?» — sì, e adesso senza asterisco

Domanda diretta: *«Quando un utente elimina il suo account vengono eliminati tutti i suoi dati? Su
tutte le tabelle?»* Verificata ricostruendo il grafo delle chiavi esterne dalle migrazioni, tabella
per tabella, invece di rispondere a memoria.

**Trentatré tabelle su trentasette cadono da sole**, per una catena di `ON DELETE CASCADE` che
arriva a `users`. Alcune direttamente (`activities`, `weight_entries`, `user_disciplines`), altre
per due o tre salti — `workout_set_logs` → note → seduta → atleta, `training_plan_sets` → esercizio
→ giorno → scheda → atleta, `telemetry_samples` con la sua attività. **È il database a farlo, non il
codice**, ed è il punto: nessun percorso può dimenticarsene.

**Quattro non hanno una cascata, e tre avevano già il loro motivo.**

- `persistent_logins` porta lo *username* e non l'id — è la tabella di Spring Security — e
  `UserService.deleteAccount` la svuota per email.
- `provider_events` porta l'id dell'atleta **su Strava**, non il nostro: nessuna cascata può
  raggiungerla, e la toglie `StravaSyncService.disconnect`, chiamato prima che le righe vadano.
- `strava_subscription` è una riga sola per l'intero deployment: non c'è niente di personale dentro.

**La quarta era una lacuna, e l'ho chiusa.** `health_request_limits` ha un `user_id` e **nessuna
chiave esterna** — ed è voluto: un vincolo lì si pagherebbe su una scrittura che sta nel percorso di
ogni richiesta dal telefono. Il prezzo di quella scelta è che nessuna cascata la raggiunge, e
nessuno la cancellava.

Quanto era grave, detto onestamente: la riga è un id, un ambito («passi», «sonno») e un minuto, e il
lavoro notturno la toglie comunque alle 3:45 per qualunque finestra più vecchia di due ore. Il
residuo era pseudonimo e durava meno di un giorno. Ma **«sono stati cancellati tutti i tuoi dati»
non può avere un asterisco**, e la chiusura è un `DELETE` su una tabella minuscola con `user_id` in
testa alla chiave primaria — costa come niente anche con molti iscritti.

**E i file.** I `.FIT` non hanno chiavi esterne, quindi li toglie `FitFileStorage.deleteAllFor`,
**prima** delle righe e dentro alla stessa transazione: se fallisce, l'account esiste ancora ed è
recuperabile; il contrario — righe sparite, file orfani — lascerebbe dati di salute su disco che non
appartengono più a nessuno.

### La prova, perché la risposta resti vera alla tabella numero trentotto

`EveryTableGoesWithTheAccountTest` ricostruisce il grafo dalle migrazioni e chiede, per ogni tabella
viva: esiste una catena di cascate fino a `users`? Se no, deve stare in un elenco scritto a mano
**con scritto chi la cancella e perché la cascata non c'è**. Nessuna terza possibilità — e una
tabella nuova senza via d'uscita diventa rossa qui invece che in una domanda fra sei mesi.

E una lezione sul parser, la seconda in due giorni: la prima versione leggeva le chiavi esterne
**riga per riga** e ha dichiarato orfana `activity_sources`, che la cascata ce l'ha eccome — solo
che la dichiara su tre righe (`CONSTRAINT` / `FOREIGN KEY (user_id, activity_id)` / `REFERENCES
… ON DELETE CASCADE`). **Lo SQL si spezza alle virgole di primo livello, non alle righe.** Un falso
positivo qui è rumore; il guaio è che lo stesso errore, nel verso opposto, sarebbe stato un falso
*negativo* silenzioso.

---

## 2026-09-22 — S2: la gara ha un'ora, il risultato ha una casa, i record si calcolano

Tre voci in un lotto solo, e il lotto esiste per una ragione meccanica: **due migrazioni scritte in
due rami diversi si prendono lo stesso numero e il deploy viene su morto.** Nello stesso ramo quel
difetto non può accadere.

### L'ora e la durata (V98)

*«Inserimento gara deve chiedere orario previsto e durata.»* Servono per sapere quando la gara è
**finita**, non quando comincia: chiedere *«com'è andata»* alle nove del mattino a chi ha davanti
quattro ore di maratona è la cosa più fuori luogo che l'applicazione possa fare, e sarebbe successo
di sicuro — una data senza ora «è oggi» dalla mezzanotte.

**Una durata e non un'ora di arrivo.** Un'ora di arrivo scritta il giorno dell'iscrizione è una
previsione travestita da fatto, e andrebbe corretta ogni volta che la partenza slitta. «Tre ore e
mezza» no.

Tutte e due facoltative, e **senza l'ora si parte da mezzanotte**: l'avviso arriva in ritardo invece
che sbagliato, che è il verso in cui conviene sbagliare.

### Il risultato (V99), e soprattutto cosa non c'è dentro

La tentazione era *una tabella delle prestazioni* che raccogliesse tutto, allenamenti compresi, da
cui far derivare record e storici. Sarebbe stata una **seconda copia** di `activities` e
`workout_sessions`, e il giorno che divergono nessuno sa quale ha ragione.

Qui dentro va solo ciò che oggi non ha casa: il tempo che l'atleta **dichiara**, che non coincide
quasi mai con quello dell'orologio — il chip parte quando si taglia il tappeto, l'orologio quando si
preme il tasto.

`UNIQUE` sull'evento, perché una gara ha un risultato e non due. `ON DELETE SET NULL`, perché
cancellare una gara dal calendario non può cancellare il tempo che l'atleta ci ha fatto.

### Un tempo si scrive come lo scrive una persona

`1:42:07`, `1h42`, `42:07`, `95` — e **illeggibile vuol dire «non l'ha detto»**, mai un errore che
rifiuta l'intero modulo. Questo modulo si compila la sera di una gara: chi viene respinto non
riprova, e il risultato sparisce insieme all'avviso dopo tre giorni senza che nessuno sappia perché.

A distinguere `42:07` da `1:42:07` è **quanti** sono i separatori, non quali: la prima stesura
indovinava con un gruppo opzionale in testa e leggeva `42:07` come quarantadue ore. Con una sola
eccezione, la `h`, che dice *quale* pezzo è — `1h42` è un'ora e quarantadue minuti. L'eccezione è
scritta nel commento **perché smentisce la regola sopra**, e una regola con un'eccezione taciuta è
peggio di nessuna regola.

### L'avviso scade, il modulo no

La finestra dell'avviso in home è di tre giorni: un promemoria che non scade diventa arredamento, e
dopo il terzo invito nessuno lo legge più. Il **modulo** invece resta sulla riga della gara per
sempre: chi si ricorda dopo un mese di voler scrivere il proprio tempo deve trovarlo dov'è la gara,
non scoprire che la porta si è chiusa.

### I record: calcolati, mai copiati

Nessuna tabella dei record. Una query legge `activities` e `athlete_results` insieme, le imbuca
nelle quattro distanze canoniche e lascia contare le finestre a PostgreSQL: due indici che esistono
già, al massimo quattro righe in uscita. Uno stream su mille allenamenti per trovarne quattro è la
prima forma che `CLAUDE.md` dice di non scrivere.

**La riga dice da dove viene il tempo.** Quando su una distanza c'è sia un allenamento sia un
risultato dichiarato vince il più basso, ma la schermata lo etichetta: un record che non dice se è
un tempo di gara o uno del GPS è un record che qualcuno contesterà guardando l'orologio.

**E stanno in cima allo storico, non in una schermata loro.** Lo storico è già quella pagina, e un
secondo elenco delle stesse sedute sotto un nome diverso è il difetto già riferito una volta come
*«questa schermata è un casino, ripete le stesse cose»*.

> **Superato lo stesso giorno** — vedi «Storico e record» qui sotto. I record hanno una schermata
> loro, e la ragione qui sopra resta valida in un altro modo: lo storico allenamenti **si è
> spostato**, non è stato duplicato. Quello che era sbagliato era mettere i record *in cima* a un
> elenco di sedute, non avere due pagine.

### Cosa è deliberatamente **non** fatto

**I record Hyrox.** Erano nella richiesta — *«Record per corsa e Hyrox»* — e non si possono
calcolare: Hyrox non è una disciplina nel vocabolario dell'applicazione, è un **obiettivo**, proprio
perché nessun orologio lo registra. Un risultato dichiarato può contenerne il tempo, ma niente dice
che *quella* gara fosse un Hyrox: manca il tipo sulla gara. È una domanda di schema e appartiene al
lavoro sullo storico gare, non a una finta qui.

### Quattro guard che hanno fatto il loro lavoro

Nessuno di questi è stato scritto oggi, e tutti e quattro hanno fermato qualcosa:

- **`AccountResetTest`** si è rifiutato di far nascere `athlete_results` senza una risposta a
  *«ricomincia da capo la cancella o la tiene?»*. La cancella, **prima** delle date a cui
  appartiene: non per il vincolo — è `SET NULL` e non si lamenterebbe — ma per non lasciare tempi di
  gare che non esistono più.
- **`MessageFormatQuotingTest`** ha preso l'apostrofo: in una chiave con un `{0}`, `com'è` fa
  sparire il segnaposto.
- **`LayeredArchitectureTest`** ha rifiutato un controller che parlava a un repository. Non è
  formalismo: un controller che parla al database è logica che nessun'altra schermata può riusare, e
  il giorno che serve al coach si copia.
- **`TemplateTimeZoneTest`** ha rifiutato `#temporals` nel template, che stampa nel fuso del
  server.

---

## 2026-09-22 — «Storico e record»: quattro voci, e la riga che era già scritta

*«Storico allenamento deve uscire, crea una voce a parte nel menu laterale "storico e record"»*,
sotto «Il tuo coach», con dentro gare e test conclusi, lo storico allenamenti, i record personali e
lo storico infortuni. E poi, guardando le schermate: *«attieniti sempre allo stile grafico e alle
logiche usate nelle altre sezioni, stesse icone loghi e comandi, box espandibili e comprimibili»*.

### Lo storico allenamenti si sposta, non si affianca

Stava sotto «Allenamenti», accanto alle **attività programmate** — cioè insieme a quello che deve
ancora succedere. Qui sta con le altre tre cose che raccontano quello che è già successo. È la
stessa pagina, `/sessions`: cambia dove la si trova, e una riga in meno in un gruppo e una in più
in un altro non è un rischio che valga una duplicazione.

### La riga della gara è quella del calendario, non una seconda

Lo storico delle gare non disegna niente di suo: usa `week-strip :: eventRow`, la riga che si vede
già in home e sul programma, e si porta dietro i due moduli che le sono attaccati — la correzione
della data e *«com'è andata»*. Il motivo per cui questo è importante non è il risparmio di markup:
**il modulo del risultato è dove l'atleta scrive il proprio tempo**, e una seconda copia diverge al
primo campo aggiunto da una parte sola.

Due cose sono cambiate nella riga condivisa, e tutte e due valgono per tutte le pagine che la
usano:

- **L'occhiello dice cos'è** quando la pagina è lo storico. Diceva «IN CALENDARIO», che lì non
  distingue niente — sono tutte passate e sono tutte in calendario — mentre «GARA» e «TEST» sono
  le due cose che l'elenco mescola. Chiesto così: *«tag sopra "gara" o "test" in piccolo»*. Stesso
  posto, stesso corpo, stesso colore: non è una scritta in più sopra la riga, è la parola che
  c'era già, cambiata.
- **Si torna dove si è premuto.** `from` viaggiava solo sulla X; adesso anche su «Modifica», sul
  salvataggio della correzione e su quello del risultato, e la traduzione da valore a indirizzo
  sta in un metodo solo (`AthleteEventController.backTo`). Quattro elenchi di pagine conosciute
  divergono al primo che se ne tocca uno — e **un valore noto, mai un indirizzo preso dalla
  richiesta**, che sarebbe un redirect aperto.

### I record: tre sorgenti, nessuna copia

Corsa e palestra si **calcolano** — le attività e i tempi di gara dichiarati da una parte, le serie
spuntate dall'altra — e a mano ci va solo quello che non è mai passato di qui: il 10 km corso prima
di installare l'applicazione, il tempo di un Hyrox, il massimale fatto in una palestra dove non si
è aperto il telefono. `athlete_records` (V101) è quella terza sorgente e nient'altro.

**L'area decide la misura, non chi compila.** *«Hyrox va solo in base al tempo perché le stazioni
sono statiche»*: la distanza è la stessa per tutti, quindi un record Hyrox che non fosse un tempo
non sarebbe un record. La palestra è un carico, il nuoto una distanza. La regola sta in
`RecordArea.measure()`, non nel modulo: lasciarla scegliere vorrebbe dire permettere un Hyrox
misurato in chilogrammi, che poi finisce in un elenco accanto ai tempi veri.

Questo **chiude a metà** la voce lasciata aperta poche ore prima: un tempo di Hyrox adesso si
registra e si vede. Non è ancora un record *calcolato*, perché sulla gara manca ancora il tipo —
niente dice che *quella* gara fosse un Hyrox.

### Gli infortuni: risolto è una data, e si può disfare

*«Spuntare risolto con check e spunta con data di risoluzione.»* La spunta da sola direbbe «adesso
sta bene» e perderebbe **quando**, che è il numero da cui si ricava quanto è durato e quanto tempo
è passato. Senza data l'applicazione mette oggi — **il giorno dell'atleta**, da
`CurrentAthlete.now()`, non `LocalDate.now()`: il server sta in un fuso che non è il suo.

E si può togliere: una spunta messa per sbaglio con il pollice è un errore normale, e
un'applicazione che non lo lascia disfare costringe a cancellare e riscrivere tutto.

### La spunta era un gestore in linea, cioè un comando che non faceva niente

Prima stesura: `<input type="checkbox" onchange="this.form.requestSubmit()">`. La CSP di questa
applicazione è severa **e fallisce in silenzio** — la spunta si sarebbe messa, il modulo non
sarebbe partito, e non sarebbe comparso un errore da nessuna parte. È diventata quello che è ogni
altro comando qui dentro: due bottoni che inviano un modulo, «segna risolto» e «no, è ancora
aperto», dove il secondo manda la data senza il parametro che dice risolto.

`TheHistoryAndRecordsPagesRenderTest` lo sorveglia **rendendo** le tre schermate: nessun
`onchange`, `onclick` o `onsubmit`, nessuna chiave di messaggio mancante, e `</main>` in fondo —
perché il modo in cui questa applicazione si rompe più spesso è una pagina troncata **con stato
200**. Le tre viste si risolvono anche attraverso `ThymeleafViewResolver`, che è l'unica cosa che
dimostri che un nome di vista esista.

### Lo stile: niente di nuovo, e una piega che era rimasta fuori

Le tre schermate non introducono una superficie loro. Le carte sono `card`, le testate sono
`card-title-row` con l'icona della disciplina — e **quale icona lo dice `RecordArea.iconName()`**,
in Java, perché è una regola sui dati come la misura. Le X sono `orb-x` con `data-confirm`, i
riquadri che si aprono sono `manual-entry` (quello che aggiunge) e `card-fold` (tutti gli altri).

Guardandole si è visto l'unico pezzo che era rimasto fuori: *«com'è andata?»* era un `<details>`
**senza nessuna regola**, quindi il browser gli disegnava il proprio triangolino accanto alla
freccina dell'applicazione — due segni per lo stesso comando. Adesso è `card-fold` come le altre.
Non si vedeva nel diff: si è visto rendendolo.

### E una riga sola per record

*«Font più piccoli, info tutte su una riga per ogni record (dove possibile sennò massimo due),
ottimizzare spazio verticale, il nome del record in grassetto.»* Il giorno stava su
`flex: 1 0 100%`, cioè andava a capo **d'ufficio** anche quando avanzava mezza carta; adesso va a
capo solo quando non ci sta, che è quello che il flex sa già fare da sé. E il nome è passato da
grigio leggero a grassetto nell'inchiostro della pagina: in cima allo storico la riga la apriva il
tempo, ma in una schermata che fa **solo** record quello che si scorre con l'occhio è «panca
piana», «10 km», «Hyrox Milano».

### Quattro prove che hanno fatto il loro lavoro

- **`AnEmptyStateSaysWhatToDoTest`** ha rifiutato `races.empty`, che si fermava sull'assenza. Ora
  nomina l'azione e la porta a portata di dito, con `?aggiungi` così il modulo si apre invece di
  essere da cercare.
- **`AccountResetTest`** si è rifiutato di far nascere `athlete_injuries` e `athlete_records` senza
  una risposta a *«ricomincia da capo le cancella o le tiene?»*. Le cancella.
- **`EveryOnboardingStepRendersTest`** ha preso `#strings.startsWith(currentPath, '/storico')` nel
  cassetto: durante l'iscrizione `currentPath` è nullo, e quella non è una condizione falsa, è un
  errore che tronca la pagina.
- **`ARaceComesOffTheCalendarTest`** è diventata rossa sul metodo unico: la garanzia era vera, la
  frase che la controllava no. **Spostata, non cancellata.**

E una che è andata rossa per conto suo, sulla stessa corsa: `TheDatesTheyMarkedTest` cercava
`-23` sulla riga **intera** per dire che non c'era «fra -23 giorni», e lo trovava dentro all'id
casuale della gara (`85a80c66-23a4-…`). Verde o rossa a seconda del numero uscito quel giro. È la
trappola scritta in `CLAUDE.md` sui controlli di assenza: si restringe il testo alla cosa di cui si
sta parlando.

---

### E poi, guardandola sul telefono: leggerli e correggerli

Sette segnalazioni in mezz'ora, tutte sulla stessa schermata. Stanno qui sotto perché sono un tema
solo — **un elenco di record si legge a colpo d'occhio e si corregge con due dita** — e non sette
righe di changelog.

**Il campo che non si poteva scrivere, ed era il velo.** *«Se clicco qua non mi fa scrivere, non
succede nulla»*, con la nota della gara cerchiata in rosso. Non era il modulo:
`.week-next-event-open::after` è `inset: 0` su una riga `position: relative`, quindi il velo che
rende toccabile tutto il riquadro copriva **tutta** la riga — e con la correzione aperta la riga è
alta ottocento pixel invece di sessanta. Il dito arrivava sul collegamento, che riapre la stessa
pagina: da fuori, «non succede niente». La X lo sapeva già (`z-index: 2`, con il commento che
spiega perché) e nessuno si era chiesto cos'altro finisse sotto quel velo il giorno in cui il
riquadro si sarebbe aperto in posto.

Riprodotto prima di toccare qualsiasi cosa, con `elementFromPoint` sotto al centro della casella:
rispondeva `A.week-next-event-open`. Dopo la correzione risponde `TEXTAREA`, e un dito vero ci
scrive dentro. **Un banco che non vede il guasto non è una conferma**, ed è la regola di questo
repository che costa di più quando la si salta.

**Il rilevato sostituisce lo scritto a mano.** *«Se faccio un nuovo record devo poterlo scrivere; se
rilevato da app deve sostituirsi automaticamente.»* Un massimale battuto a mano e poi sollevato
davvero in una seduta è **lo stesso record**, e due righe per lo stesso esercizio — 110 in una carta
e 140 in un'altra — sono una pagina che si contraddice da sola. Adesso è una riga: vince il numero
migliore e la riga dice da dove viene.

**Ma quello scritto a mano non sparisce.** La riga se lo porta dietro, quindi la matita lo corregge e
la X lo toglie anche quando a vincere è l'altro, e sotto c'è scritto *«il tuo, scritto a mano:
110»*. Nasconderlo sarebbe stata una pagina da cui non si può più cancellare quello che ci si è
messo dentro.

**L'accoppiamento è esatto o non è.** In palestra la chiave è il nome dell'esercizio senza maiuscole
e senza spazi — la stessa che usa la query dei massimali, quindi combaciano per costruzione. Per la
corsa **non c'è**, ed è deliberato: lì il nome è testo dell'atleta, e indovinare che «10k Manesseno»
sia la distanza di dieci chilometri vuol dire, il giorno che si sbaglia, nascondere un record dietro
un altro. I tempi di corsa si sostituiscono già fra loro dentro alla query.

**I numeri in colonna.** Riferito con una riga rossa tirata verticalmente lungo l'elenco: erano un
flex, quindi ogni numero cominciava dove finiva il suo nome. Adesso il nome cede e le altre due
colonne hanno una larghezza loro. Misurato dopo: 275, 275, **220** — la riga col cartellino «a mano»
accanto alla data restringeva il nome e portava il numero cinquanta pixel più a sinistra. Il
cartellino è andato **dentro** alla colonna della data, sotto. 275, 275, 275.

**I nomi vanno a capo, non si tagliano.** Prima stesura: puntini e stesura al tocco, con dieci righe
di JavaScript. Poi, guardandola: *«non troncare i nomi ma mandali a capo su due righe, e lascia
numero e data allineati alla prima riga»*. È gratis — `align-items: baseline` su un elemento flex a
più righe usa **la prima** — e le dieci righe di script sono tornate indietro. Vale la pena
scriverlo nel foglio di stile, perché `center` o `flex-start` lo romperebbero senza che nulla vada
rosso.

**Le carte sono chiuse.** Con diciotto esercizi in elenco la pagina era un muro di numeri, e quello
che si cerca aprendola è una cosa sola: quale area guardare. Ogni carta dice quanti ne ha dentro,
che è l'unica cosa che una carta chiusa può dire di sé oltre al nome — ed è anche quella che dice se
vale la pena aprirla.

**Due icone, e le stesse in tutta l'applicazione.** Chiesto con due immagini: la matita sul foglio e
la X spessa, *«sempre del colore dell'accento scelto»*. La X era il **carattere** `×`: cambiava forma
col font e a diciotto pixel veniva una crocetta. Adesso sono due disegni in `fragments/icons`, e il
colore lo prendono da `currentColor` — quindi l'accento non è scritto in quattordici posti, è scritto
in uno. Calcolate e non ricalcate: la X sono due segmenti fra quattro punti, la matita un
parallelogramma lungo la diagonale con la punta sul prolungamento; sono numeri che si verificano a
mente, che è la condizione scritta in `CLAUDE.md` per non doverle ricalcare da una fotografia. Rese e
guardate a 96 e a 18 pixel.

**Il «+» dove si sta guardando.** Ogni carta ne porta uno, e porta al modulo con **l'area già
scelta**: chi ha appena toccato «Palestra» non deve rispondere una seconda volta alla stessa domanda.
Un collegamento e non un comando che apre lì: dentro a un `<summary>` un secondo comando che apre
qualcos'altro sono due gesti nello stesso punto, ed è la trappola già pagata sull'agenda.

**E le stesse tre cose sulle altre due schermate**, perché *«stesse logiche»* vuol dire lo stesso
componente e non uno uguale: lo storico allenamenti ha adesso il riquadro «aggiungi a mano» che era
solo in home, e la penna su ogni riga; lo storico gare ha lo stesso riquadro della pagina del
programma, aperto da sé quando non c'è ancora niente — che è anche la risposta alla schermata vuota,
al posto di un collegamento che portava altrove.

**La gara mostra il risultato.** *«Storico gare deve mostrare risultato — o permettermi di
inserirlo.»* Il tempo c'era, ma soltanto **dentro** alla piega «com'è andata?», cioè dentro al modulo
che serve a scriverlo: per rileggere il proprio tempo bisognava aprire il modulo con cui lo si era
scritto. Adesso è sulla riga, e la piega cambia parola quando il risultato c'è già — da «com'è
andata?» a «correggi il risultato».

**E una piega che era rimasta senza regole**: `com'è andata?` portava il triangolino del browser
*accanto* alla freccina dell'applicazione. Due segni per lo stesso comando. Non si vede nel diff: si
vede rendendolo.

**Il conto finale, misurato invece che discusso.** «Penna e X non a capo» e «numeri in colonna» si
escludono a vicenda se la colonna dei comandi è della riga: in coda alla prima riga restringono
*quel* nome, e allora *quel* numero cade cinquanta pixel più a sinistra di tutti gli altri — 275,
275, **207**. La colonna dei comandi è quindi riservata a **tutta la lista** quando almeno una riga
ne ha bisogno, e non alla riga: 275 nella carta senza comandi, 213 nelle due che li hanno, e dentro
a ogni carta i numeri cadono nello stesso punto. Riservarla in ogni carta costerebbe sessanta pixel
di nome anche dove non serve, che è il contrario di «ottimizzare gli spazi».

E un dettaglio che vale una riga perché sbaglia **in silenzio**: la selezione che decide quella
classe chiama il metodo, `?[hasMine()]`, non la proprietà. `?[mine != null]` su questi record non
filtrava niente e non sollevava niente — tutte e tre le liste si prendevano la classe, compresa
quella senza comandi. Dentro a un `th:classappend` un'espressione così non ha nessun modo di farsi
notare se non guardando il reso. *(Poi la colonna è diventata di ogni lista, perché la penna è
finita su ogni riga: la selezione non serve più, la trappola sì.)*

### E l'ultimo giro, sempre sulla stessa schermata

**«Quel risolto scritto lì non ha senso.»** Vero: sulla riga di un infortunio ancora aperto la
parola «RISOLTO» si legge come un'affermazione, cioè dice il contrario di quello che è. Era il
riassunto di una piega, e un riassunto si chiama come la cosa che c'è dentro, non come il gesto. La
riga dell'infortunio è adesso quella dei record — nome, data, i due comandi — e la parola sta dentro
al modulo, dove è un bottone.

**Le date non vanno a capo, e non è il font.** Misurato: la data più lunga («27 AGO 2026») occupa
**68 px** a 11 px, in una colonna da 78. Andava a capo perché la colonna era 72 a 12 px. La misura
vale quanto il numero: la prima volta l'ho presa clonando lo `span` dentro al `body`, dove il clone
ha perso il font della colonna e rispondeva **100 px** — un numero plausibile, e sbagliato del
cinquanta per cento. Un clone si misura dove vive. `white-space: nowrap` è la metà che lo
garantisce: senza, la larghezza giusta oggi non è la larghezza giusta in un'altra lingua.

**La penna su ogni riga.** C'era solo dove l'atleta aveva scritto qualcosa, e su venti massimali
calcolati voleva dire venti righe senza comandi. Adesso fa la stessa cosa nei due casi — apre il
numero dell'atleta per quella cosa: dove c'è lo corregge, dove non c'è apre il modulo con l'area e
il nome già scritti. **La X no**, e deliberatamente: un massimale calcolato dalle serie non si
cancella da lì, è il risultato di un allenamento registrato. Una X che sembra togliere e non toglie
è peggio di una X che non c'è.

**«Il numero» non vuol dire niente.** Il campo si chiamava così per tutte e cinque le aree. Adesso
lo decide la misura: un tempo chiede *«il tuo tempo»* in **tre caselle h : m : s**, la palestra *«il
carico (kg)»*, il nuoto *«la distanza (m)»*. Tre caselle non hanno un formato da indovinare — in una
sola, `42:07` e `1:42` sono due cose diverse a seconda di come le si legge, e chi le scrive non sa
quale delle due il server capirà.

**Quale campo lo dice l'opzione, non lo script.** Ogni `<option>` porta `data-measure`, scritto dal
server da `RecordArea.measure()`: la regola — Hyrox è un tempo perché le stazioni sono statiche —
sta in un posto solo, e un elenco dentro `app.js` sarebbe il secondo, cioè quello che diverge. I tre
gruppi restano tutti nel markup e senza script si vedono tutti e tre: il modulo funziona lo stesso,
perché il server prende solo quello che l'area prevede. Verificato in un browser vero, cambiando
l'area e guardando quale gruppo resta: corsa → tempo, palestra → carico, nuoto → distanza.

**E la stessa cosa sull'attività scritta a mano**, dove il campo chiedeva «durata (minuti)»: per
un'uscita di due ore e un quarto bisognava fare una moltiplicazione a mente, e «2,15» battuto lì
dentro è una durata sbagliata che nessuno rifiuta. Adesso sono **ore e minuti**, due caselle come i
chilometri e i metri della distanza due righe sopra. I secondi no: l'attività si registra in minuti
interi, e aggiungerli vorrebbe dire toccare il modello di ciò che una seduta è — è una cosa da fare
di proposito, non di passaggio.

---

## 2026-09-22 — I record si ordinano, le distanze si scelgono, e una gara passata è passata

Ancora la stessa schermata, ancora guardandola sul telefono. Quello che è cambiato qui non è il
disegno: è **che cosa l'applicazione sa** di quello che l'atleta scrive.

### «1 Km» e il chilometro misurato erano due righe

Il nome di un record di corsa era testo battuto a mano, quindi «1 Km» e il chilometro che la query
ritaglia dalle attività non potevano combaciare: a schermo erano due righe per la stessa cosa.
Chiesto così: *«mettere menu a tendina con 1km, 5km, 10km, mezza maratona e maratona selezionabili
da lì»*.

Adesso le cinque distanze sono un elenco chiuso (`RunDistance`) e il modulo le offre in un menu:
quello che viene salvato è l'**id** di una di esse, e l'accoppiamento con il tempo misurato è esatto
come in palestra. Il tempo più basso vince, e la riga dice da dove viene.

**Due elenchi della stessa cosa divergono al primo che ne tocca uno**, e qui divergere vuol dire una
distanza che si può scegliere e che poi non si somma mai a quella misurata — cioè il difetto di
prima, per un'altra strada. `EveryRunDistanceIsInTheQueryTest` li tiene in riga nei due versi: ogni
voce del menu è una casella della query, e ogni casella della query è una voce del menu. Il secondo
verso è quello che fallirebbe aperto.

### L'ordine è il valore, dal più piccolo al più grande

*«Valori ordinati dal più piccolo al più grande, sempre.»* In palestra erano alfabetici — trentuno
massimali in ordine di nome non rispondono a nessuna domanda — e nella corsa i tempi calcolati
arrivavano in fila dalla query ma uno scritto a mano si appendeva in coda e spezzava la fila.

Per ordinare serve il numero **com'è**, non come è scritto: `«140 kg»` e `«12,5 kg»` confrontate
come stringhe mettono il secondo dopo il primo. La riga se lo porta dietro (`numberForOrder`), e la
conversione si fa una volta sola dove il numero è ancora un numero. Nella corsa l'ordine sono i
**metri** e non il tempo: la maratona ha il numero più grande ma non è il record «più grande» di
nessuno.

### La data esce dalla riga e si apre sotto

*«Togli la data da tutti i record, mantienila memorizzata però, e se uno clicca il record aprila
nella riga sotto con scritto "registrato il …".»* Era una colonna da settantotto pixel su una carta
che ne ha duecentonovanta: un quarto della riga per il dato che si guarda di meno. Tolta,
«Distensioni - panca inclinata» sta su una riga sola.

**Un `<details>` e non uno script**: il browser sa già aprire e chiudere, si tocca da tastiera, e
senza JavaScript funziona lo stesso. I due comandi stanno **fuori** dal riassunto, perché un
collegamento e un bottone dentro a un `<summary>` sono due comandi nello stesso punto.

E il giorno resta scritto come dappertutto qui dentro — «27 AGO 2026», non 27/08/2026: tre numeri
separati da barre si leggono solo dopo aver deciso quale dei due primi è il mese, e non è una
decisione da chiedere a chi guarda.

### La colonna dei comandi ha una larghezza, non «quanto serve»

Terza volta che lo stesso difetto torna da una porta diversa, e vale la pena scriverlo per quello
che è: **ogni cosa che sta a destra del nome deve essere larga uguale su tutte le righe**, o il
numero di quella riga esce dalla colonna di tutte le altre. Su una riga la X c'è e su un'altra no:
misurato, 317, 287, 287. Sessanta pixel fissi; dove il comando è uno solo, l'altro è spazio
riservato.

### Un tempo si batte in tre caselle, ovunque

*«In tutte le sezioni in cui va inserito un tempo deve essere h:m:s.»* Il risultato di una gara era
una casella di testo: `42:07` e `1:42` sono due cose diverse a seconda di come le si legge, e chi
le scrive non sa quale delle due il server capirà — su un modulo che si compila la sera di una gara,
dove chi viene respinto non riprova.

**Un lettore solo.** Le tre caselle non hanno un parser loro: compongono la stringa che
`Durations.secondsFrom` sa già leggere. Due letture dello stesso dato divergono al primo formato
aggiunto da una parte sola.

**I secondi solo dove hanno dove stare.** «Quanto pensi che duri» è ore e minuti, non tre caselle: è
una stima fatta mesi prima e la colonna che la tiene sono minuti interi. Una casella che accetta i
secondi e poi li butta è una bugia, e costa meno scriverlo qui che scoprirlo.

### Una gara passata è passata

*«Se inserisco una gara passata non deve trattarla come una gara futura: serve solo per metterla a
storico.»* L'offerta di costruirle un programma arrivava comunque, perché a decidere era solo il
tipo. Adesso guarda anche il giorno — quello **dell'atleta**, non quello del server.

Non è un'offerta inutile: è un'offerta che dice che l'applicazione non ha capito cosa è appena stato
scritto, e chi la legge smette di fidarsi anche delle volte in cui ha ragione.

### E il modulo che sembrava spento

*«Il box appare annebbiato, quasi non fosse interagibile.»* Una data passata si spegne — è la
differenza fra «ti aspetta» e «ce l'hai alle spalle» detta senza una parola — e lo faceva con
`opacity` sul riquadro. **L'opacità si eredita e non si disfa**, e dentro a quel riquadro ci sono i
due moduli da compilare: il campo in cui si scrive il proprio tempo era al 62%, cioè si leggeva come
disabilitato. Adesso si spegne il collegamento, che è quello che *racconta* la data; quello che
serve a scriverci sopra resta acceso.

### Tre difetti visti salvando una gara

**`1E+1`.** *«Scrivo 10, quando salvo esce 1E+1, che cazzo è?»* È `BigDecimal`:
`stripTrailingZeros()` su `10.00` dà una scala **negativa** — mantissa 1, esponente 1 — e
`toString()` di una scala negativa è la notazione scientifica. Non è un caso limite: succede per
ogni distanza tonda, cioè per 5, 10 e 20 km, che sono le gare che si corrono. `toPlainString()` è la
risposta, e va messa **nel DTO e non nel template**: una conversione in una vista è una conversione
che vive nella vista, e il prossimo posto che stampa quel numero ricasca nello stesso buco. Gli altri
numeri di questo progetto lo fanno già così.

**Il modulo che si riapriva su sé stesso.** Dopo il salvataggio si tornava con `?risultato=<id>`,
che è il parametro con cui l'avviso in home **apre** il modulo: usato anche dopo, riapriva sui numeri
appena scritti quello che era appena stato chiuso, e la conferma sembrava una domanda ripetuta. Ora
si chiude, e la riga verde «Registrato.» è sparita con lui — non per dimenticanza: sarebbe dentro a
un riquadro chiuso, cioè invisibile. La conferma è il risultato scritto sulla riga della gara, che è
la forma più breve di «è andata bene»: si vede il proprio tempo. Il modulo si riapre solo quando il
salvataggio **non** è passato, perché lì l'errore sta dentro.

**Il titolo che si accendeva al tocco.** *«Toccando la disciplina cambia colore e prende accento,
NO: nome disciplina sempre nero o bianco, icona va bene colorata.»* Il riassunto di una piega è
accentato per regola, e la testata di queste carte se lo riprendeva indietro — ma solo la riga
normale: restava `.card-fold > summary:hover`. **Su un telefono `:hover` non è un passaggio del
mouse**, è uno stato che resta addosso dopo il tocco, quindi il titolo restava acceso finché non si
toccava qualcos'altro. Misurato con il dito sopra: titolo `rgb(242,243,247)`, icona
`rgb(255,0,159)` — che è la regola di questa applicazione, il colore sta sulla sagoma e non sulle
parole.

### `flex: 1 1 auto` contro `flex: 1 1 0`, e la riga che si spezzava

*«Quando il nome dell'esercizio è molto lungo si sputtana tutto: manda a capo la penna e disallinea
i numeri. Scrivilo piuttosto su due righe e lascia l'icona e il numero allineati bene a destra.»*

La riga è un flex che va a capo, con dentro due cose: il riassunto (nome + numero) e i due comandi.
Il riassunto aveva base `auto`, cioè **la sua misura di partenza era la larghezza del proprio
contenuto**: con un nome lungo diventava più larga di quello che restava, e a quel punto la riga non
lo stringe — manda a capo l'altro elemento. Quindi la penna finiva sotto, da sola, e il riassunto si
prendeva la carta intera, portando il numero di *quella* riga più a destra di tutti gli altri.

Con base `0` la misura di partenza è zero: il riassunto prende quello che resta dopo i comandi —
sempre gli stessi sessanta pixel — e il nome va a capo dentro. Tre caratteri di differenza, e la
riga regge.

**E il banco adesso contiene il caso peggiore vero.** Il nome su cui si spezzava —
«Flessioni delle braccia con bilanciere kambered» — è nel modello che la prova rende: un banco che
non contiene il caso peggiore non può vedere il guasto, ed è la regola che in questo progetto è già
costata sei giri. Misurato dopo: numeri tutti a 287, comandi tutti a 355, nessuno a capo.

---

## 2026-09-22 — Ogni riga si apre e si corregge, e i segni non hanno più un bollo dietro

### La penna che non faceva niente

*«Se tocco la penna per modificare un record già registrato dall'app non succede nulla.»* Succedeva,
ma altrove: la penna era un collegamento al modulo in fondo alla pagina, la pagina si ricaricava, e
al ricaricamento **tutte le carte si richiudevano**. A schermo non cambiava niente. E anche quando
lo si trovava, quel modulo si apriva sempre sulla prima distanza — <i>«deve aprire il form coi dati
attualmente presenti su quel record»</i>.

Adesso ogni riga è un `<details>` e si porta dentro il modulo con i **suoi** dati, più la riga che
dice quando è stata registrata. Niente ricaricamento, niente carte che si richiudono, niente modulo
da cercare. La penna è dentro al riassunto come **segno**, non come comando: un collegamento o un
bottone dentro a un `<summary>` sono due comandi nello stesso punto, e il bersaglio è la riga
intera — che su un telefono è anche molto più comodo di un'icona da quindici pixel.

> **Corretto lo stesso giorno, guardandolo:** «elimina record» era un bottone dentro al modulo,
> sotto «salva le modifiche». È tornato a essere una **X accanto alla penna**, sulla riga — *«penna
> falla più grande e affiancala a una X»* — e tutte e due sono cresciute da quindici a venti pixel,
> che è la differenza fra due segni che si indovinano e due segni che si vedono. Quello che non
> cambia è cosa fa la X, ed è la parte che conta: un indirizzo solo per i due casi, perché il gesto
> è uno solo.

### «Elimina record» su ogni riga, anche su quelle che non esistono

Un record calcolato **non è una riga**: è il risultato di una query sulle attività e sulle serie
spuntate. Non c'è niente da cancellare, e cancellare la seduta vorrebbe dire buttare l'allenamento
per togliere un numero sbagliato. Quello che si può registrare è la decisione — *«questo non
contarlo»* — ed è `athlete_hidden_records` (V102), chiave area più nome, la stessa con cui la query
raggruppa i massimali.

Un indirizzo solo per tutti e due i casi, perché il gesto è uno solo: chi preme vuole che quella
riga non ci sia più. L'id c'è dove c'è una riga da cancellare; l'area e il nome ci sono sempre.

**E il nascondiglio vale solo su ciò che è calcolato.** Una riga scritta a mano si toglie
togliendola, e se l'atleta la riscrive deve ricomparire — altrimenti «elimina» diventerebbe un
divieto a scriverla di nuovo.

### I segni non hanno più niente dietro

*«Sostituisci tutte le icone + e × di questo tipo con le icone pulite e color accento», «icone + ×
e penna sempre senza sfondo di nessun tipo».* Erano bolli: un cerchio pieno di accento con dentro il
glifo scuro. Accanto a una parola un bollo pesa quanto la parola. Il disegno non è cambiato — le due
barre del `+` erano già quelle, con i capi tondi — è sparito quello che c'era dietro.

**Uno è rimasto, e va detto:** il `+` che aggiunge una foto alla cartolina. Sta **sopra una
fotografia**, e il suo fondo scuro con il bordo bianco è quello che lo rende visibile su
un'immagine chiara. Toglierlo lì vorrebbe dire un comando invisibile su metà delle foto.

### La disciplina prende l'accento, tranne nel mese

*«Le icone delle discipline devono avere il colore dell'accento ovunque, tranne nel calendario
mensile dove mantengono i loro colori distintivi per migliorare la lettura.»* È la regola di questa
applicazione vista da vicino: il colore marca ciò su cui si può agire, e sei colori diversi in un
elenco di allenamenti sono sei categorie che nessuno ha chiesto di distinguere — lì la disciplina è
già scritta accanto.

Nel mese no: la sagoma è sola dentro a una casella da quaranta pixel, senza una parola accanto, e
sei caselle di seguito dello stesso colore non si leggono. `TheDisciplineWearsItsColourTest` non è
stata cancellata: la garanzia è la stessa — ogni disciplina con una sagoma ha il suo colore, in
tutti e due i temi — e **cambia dove la si cerca**.

### La barra sotto la tastiera: non basta non alzarla

Riferito due volte. La prima correzione azzerava il sollevamento quando un campo ha il fuoco, e la
ragione scritta allora era che «senza il sollevamento la barra resta attaccata al fondo del viewport
di impaginazione, che la tastiera copre». **Non è vero su iOS**, che sposta da solo gli elementi
fissi insieme al viewport visivo: con lo scarto a zero la barra saliva lo stesso, e la fotografia è
arrivata di nuovo.

Per rimetterla dov'era bisogna **scendere di quanto il browser l'ha alzata**: lo stesso scarto, col
segno meno. Il segno è tutta la correzione, ed è una riga — senza, la seconda versione è
indistinguibile dalla prima, e la prova che la sorveglia asserisce esattamente quel carattere.

