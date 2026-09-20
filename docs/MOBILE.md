# Capacitor mobile-health pilot

Status: step and workout-summary implementations are together behind `HEALTH_SYNC_ENABLED=false`.
Automated Java, Android and iOS builds are required, while signed-device validation and store review
remain release gates.
The web application stays Spring/Thymeleaf/HTMX. Capacitor loads its HTTPS origin; no templates are
bundled or rewritten and no frontend build is introduced.

## Prepare native projects

Use Node 22+, Java 21 and the Android SDK for Android; macOS and the Xcode version required by
Capacitor 8 for iOS. Native project directories are generated, not committed. Customisations
belong in `mobile/scripts/prepare.mjs` and `mobile/health-plugin`, never only in a generated file.

```sh
cd mobile
npm ci --ignore-scripts
export HYBRX_APP_URL=https://your-owned-staging.example.com
export HYBRX_APP_ID=com.yourcompany.hybrx
npm run native:prepare
npm test
# Open just the platform being tested:
npx cap open android
npx cap open ios
```

The origin and application ID above are examples: choose owned values before signing. Configuration
rejects HTTP, credentials, IP addresses, localhost, paths, query strings and custom ports. The exact
origin is compiled into the bridge configuration. Changing it requires rebuilding. Android requires
API 28+ and an available Health Connect provider; iOS requires HealthKit availability. Follow
Capacitor's platform minimums when choosing Xcode and deployment targets.

For staging only, set `HEALTH_SYNC_ENABLED=true`, then restart. This exposes both step and workout
controls so the complete device matrix must be run before production activation. V85 creates
`health_daily_steps`, V86 creates the normalized `activity_sources`, V87 closes the
activity/provider uniqueness invariant and V88 creates the shared health API budget, independently
of the flag.
Sign iOS with an App ID provisioned for HealthKit;
select your team in Xcode. Configure release signing externally on Android. No signing credentials,
keystores, provisioning profiles or generated configuration belong in the repository.

The new mobile workflow installs the locked npm tree, audits it, generates each platform, runs JS
tests, compiles Android with lint and compiles iOS for the simulator without signing. The existing
Java workflow must also pass. Generation alone does not validate Swift/Kotlin compilation or
HealthKit/Health Connect behaviour. The `xcode` tooling dependency uses an explicit `uuid` 11.1.1
override to remove the vulnerable legacy version; its UUID generation is covered by a test. Third-
party workflow actions use full commit SHAs (annotated with their release tag) rather than mutable
tags.

## User flow and data contracts

Connections shows the card only when the main flag is enabled. The native app exposes a read-only
bridge version 1. `status()` checks availability without prompting. `readSteps({windows})` and
`readWorkouts({window})` have separate consent boxes and buttons; neither is invoked at page load.
Every read also presents an Android/iOS system dialog after the web action. The plugin does not touch
the health store until that native, per-read confirmation is accepted; an already granted OS
permission therefore cannot be exercised silently by later JavaScript from the trusted origin.
Browser users can inspect or erase existing imports, but cannot read a phone's health store.

### Steps

1. `POST /api/health/context` uses the existing session and CSRF protection. It creates a five-minute
   ticket bound to the account/session and seven calendar-day windows in the profile time zone.
2. Native code requests only step-read access and reads at most seven platform aggregates. No raw
   sample crosses the bridge. HealthKit does not disclose read denial, so an absent aggregate stays
   absent and is never converted to a successful zero.
3. `POST /api/health/steps` accepts at most seven unique ticket dates and strict integers from 0 to
   200,000. The server owns tenant, zone, periods and observation time. Batch upsert is idempotent by
   `(user_id, provider, day)` and rejects older observations; Apple and Google rows are never summed.
4. `GET /api/health/steps` returns at most fourteen recent rows. `DELETE /api/health/steps` erases
   step imports and the current ticket.

Steps stay on Connections and do not feed coach, readiness or training load.

### Workouts

1. The same context also returns an absolute 30-day workout window. The native boundary revalidates
   that range and reads at most 500 sessions in the foreground. Android consumes Health Connect
   page tokens; iOS asks for one sentinel row beyond the cap. A further page fails closed as
   `truncated` instead of silently presenting an incomplete import as success.
2. HealthKit requests workout, energy, distance, heart-rate, step/stroke and supported running or
   cycling metric types. Health Connect requests exercise plus summary metric types. Neither platform
   requests routes, location, write or background permissions. Optional denials result in missing
   fields rather than fabricated zeros.
3. Each result contains the provider record ID, source application, start/end, normalized sport and
   the available summary metrics: active duration, distance, average/max heart rate, average/max
   power, cadence, elevation and calories. On iOS 15 the deprecated workout totals still provide
   distance/calories; associated statistics require iOS 16+, and cycling power/cadence iOS 17+.
4. JavaScript validates provider/version, uniqueness, the ticket window, duration, modification time
   and every type/range, then copies only known fields. It sends groups of at most 100;
   `POST /api/health/workouts` repeats strict validation under a 64 KiB per-request cap. The server
   derives tenant, pace and TRIMP, normalizes sport/cadence and enters the same provider-neutral
   activity path used by FIT/Strava.
5. Re-reading the bounded window is intentionally idempotent by `(user_id, provider, external_id)`;
   replayed ids publish no business event, while a real merge publishes only `ActivityChangedEvent`.
   Import and erase take a PostgreSQL transaction advisory lock for the account/provider, and the
   database also enforces one provider observation per canonical activity. No background cursor or
   native cache exists. `DELETE /api/health/workouts/{provider}` removes only that provider's
   observations and rebuilds shared canonical activities from remaining sources.

The native plugin keeps pending results in memory only and JS has no persistent health cache.
Withdrawing OS permissions prevents future reads but does not erase imports. Account reset/deletion
also erases them. Each consent checkbox is a foreground UI prerequisite, not device attestation or
proof of provenance; these values must not support rewards or medical decisions.

## Security and bounded work

This is a control mapping to OWASP Top 10:2025, not certification or a substitute for review of the
whole application and native app (including MASVS). Existing authentication and CSP remain in use.

| Risk | Implemented control and remaining boundary |
| --- | --- |
| A01 Access control | Current account inside every SQL query; account-bound read ticket; CSRF on all writes; no user ID accepted from a client. |
| A02 Misconfiguration | Feature off by default; exact HTTPS origin; no wildcard navigation, cleartext, mixed content, WebView debugging or Android backup. Signing and production headers must be checked on the real deployment. |
| A03 Supply chain | Exact Capacitor versions, npm lockfile/audit and scoped UUID override; native build/lint workflow. CI and dependency updates remain required. |
| A04 Cryptography | HTTPS with normal OS certificate verification, existing server session cookie; no embedded credentials or native token store. Database/backups encryption is an operator responsibility. |
| A05 Injection | Parameterised SQL, bean/domain validation and text-only DOM updates; external scripts/styles respect the existing CSP. |
| A06 Insecure design | Read-only, separate explicit actions, native confirmation for every read, bounded windows/counts, no routes/background worker. A compromised trusted origin can provoke a native prompt but cannot silently reuse an existing OS grant; the origin remains trusted after the user confirms. |
| A07 Authentication | Existing Spring session and CSRF, account-bound ticket and navigation cancellation. Actual login/logout/expiry on both WebViews is a release gate. |
| A08 Integrity | Versioned native contract, server-owned windows, uniqueness and newer-observation upsert. This is not device attestation; these counts must not support rewards or medical decisions. |
| A09 Logging | No health payloads, tickets or tokens are logged; malformed JSON has a bounded generic error. Existing infrastructure must exclude request bodies; alert on aggregate error/rate-limit counts without payloads. |
| A10 Exceptional conditions | 4 KiB steps and 64 KiB workouts limits even without Content-Length, generic failures, one pending native read, native/HTTP timeouts and cancellation on navigation/destruction. |

Each account has a PostgreSQL-backed budget shared by all replicas: six workout requests and twelve
other health requests per minute. Old minute buckets are cleaned during budget checks. Steps contain at
most seven rows and use one JDBC batch; history uses a tenant/date index and LIMIT 14. Each workout
upload contains at most 100 summaries. HealthKit performs one bounded workout query and reads
associated statistics; Health Connect pages sessions and performs one multi-metric aggregate per
accepted session with at most six in flight, under a 150-second work timeout and 180-second bridge
deadline. Uploads remain batches of 100. The canonical activity remains the fast read projection.
No polling, automatic retry or background sync is added. These are resource bounds, not measured
latency claims; measure staging before raising them.

## Release gates and known limits

- Keep the flag off until Java tests, native compilation/lint and the device checks below pass.
- On signed iPhone and Android devices verify login, logout, session expiry, account switching,
  explicit permission grant/denial/revocation, missing provider, no records vs explicit zero,
  DST/time zones, repeated sync, erasure and offline/reconnect behaviour.
- Try untrusted HTTPS links, redirects and non-HTTPS navigation. They must not obtain bridge
  access. External HTTPS pages open in the system browser; native health calls require the exact
  configured web origin and pending results are cancelled when navigating.
- Verify OAuth separately: Strava opens in the external browser, whose cookie jar differs from the
  WebView. This change does not implement a deep-link return/session handoff. For the pilot connect
  Strava in the normal browser first; a seamless in-app OAuth round trip is an outstanding gate.
- Capacitor documents `server.url` as intended for live reload, not production. This pilot accepts
  the remote-code/trusted-origin and network-availability tradeoff to reuse server templates.
  The local offline page offers a retry only; there is no offline web application or health upload
  queue. Never broaden the origin allowlist to make an external login work.
- Check store privacy disclosures, Apple HealthKit entitlement and App Review, Android Health
  Connect permissions declaration and privacy-policy activity on the actual signed release.
  Shipping a remote web container does not guarantee acceptance by either store.
- Workout readers, permissions and consent UI are implemented. Keep `HEALTH_SYNC_ENABLED` false
  until signed devices verify every available/missing metric, partial permission grants,
  sessions from multiple recording apps, 101–500 sessions, the explicit truncation path,
  replay/update/delete, 150-second
  timeout and account switching. The initial design deliberately re-reads the bounded 30-day window;
  an incremental cursor is an optional later optimisation, not a correctness prerequisite.

References: [Capacitor configuration](https://capacitorjs.com/docs/config),
[Android Health Connect](https://developer.android.com/health-and-fitness/guides/health-connect),
[Apple HealthKit](https://developer.apple.com/documentation/healthkit),
[OWASP Top 10:2025](https://top10.owasp.org/2025/).
