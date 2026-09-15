# Capacitor and daily steps pilot

Status: steps implementation behind `HEALTH_SYNC_ENABLED=false`; the workout server contract is
additionally behind `HEALTH_WORKOUTS_ENABLED=false`. Native workout reads, device validation and
store release remain separate gates. The web application stays Spring/Thymeleaf/HTMX. Capacitor
loads its HTTPS origin; no templates are bundled or rewritten and no frontend build is introduced.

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

For staging only, set `HEALTH_SYNC_ENABLED=true` on the server and restart. Migration V85 creates
`health_daily_steps` independently of the flag. Sign iOS with an App ID provisioned for HealthKit;
select your team in Xcode. Configure release signing externally on Android. No signing credentials,
keystores, provisioning profiles or generated configuration belong in the repository.

The new mobile workflow installs the locked npm tree, audits it, generates each platform, runs JS
tests, compiles Android with lint and compiles iOS for the simulator without signing. The existing
Java workflow must also pass. Generation alone does not validate Swift/Kotlin compilation or
HealthKit/Health Connect behaviour. The `xcode` tooling dependency uses an explicit `uuid` 11.1.1
override to remove the vulnerable legacy version; its UUID generation is covered by a test. Third-
party workflow actions use full commit SHAs (annotated with their release tag) rather than mutable
tags.

## User flow and data contract

Connections shows the card only when enabled. The native app exposes a read-only bridge version 1:
`status()` checks availability without prompting; `readSteps({windows})` asks only for steps read
permission after the user checks consent and taps Synchronise. Browser users can inspect and erase
already imported rows, but cannot read a phone's health store.

1. `POST /api/health/context` uses the existing session and CSRF protection. The server creates a
   five-minute ticket bound to the account/session and seven calendar-day windows in the profile
   time zone (today and the previous six days; an empty day at midnight is omitted).
2. Native code reads at most seven platform aggregates, clipped to the context time. No workouts,
   raw samples, GPS, sleep, heart rate, background delivery or write permissions are requested.
3. `POST /api/health/steps` receives the ticket, provider and date/count pairs. The server supplies
   ownership, zone, periods and observation time. It validates unique dates from the ticket and
   integers from 0 to 200,000, rejecting string/float coercion. An absent aggregate stays absent: HealthKit intentionally does not
   disclose read denial, so an empty result must not be reported as a successful zero-step day.
4. Batch upsert is idempotent by `(user_id, provider, day)` and rejects older observations. Separate
   provider rows are displayed separately; they are never summed across Apple and Google.
5. `GET /api/health/steps` returns at most fourteen recent rows. `DELETE` erases all of that account's
   imports and invalidates its current ticket. Account reset and account deletion also erase them.

These values are displayed only in Connections; they do not feed the coach, readiness or training
load. The native plugin keeps pending results in memory only; JS uses no persistent health cache.
The backend retains imported rows until erasure/reset/account deletion, so repeated seven-day
imports can build a longer history. Withdrawing OS permissions prevents future reads and does not
erase previously imported rows. The consent checkbox is a foreground UI prerequisite, not a claim
that the server can attest an OS permission or the provenance of client-supplied counts.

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
| A06 Insecure design | Read-only steps, explicit foreground action, limited dates/counts, no background worker, no AI use. A compromised trusted web origin can still invoke native APIs after OS permission: CSP does not remove that risk. |
| A07 Authentication | Existing Spring session and CSRF, account-bound ticket and navigation cancellation. Actual login/logout/expiry on both WebViews is a release gate. |
| A08 Integrity | Versioned native contract, server-owned windows, uniqueness and newer-observation upsert. This is not device attestation; these counts must not support rewards or medical decisions. |
| A09 Logging | No health payloads, tickets or tokens are logged; malformed JSON has a bounded generic error. Existing infrastructure must exclude request bodies; alert on aggregate error/rate-limit counts without payloads. |
| A10 Exceptional conditions | 4 KiB upload limit even without Content-Length, generic failures, one pending native read, native/HTTP timeouts and cancellation on navigation/destruction. |

Each account has a shared budget of 12 health API requests/minute using the existing bounded
in-memory rate limiter. Uploads contain at most seven rows and use one JDBC batch. History uses a
tenant/date index and LIMIT 14. No polling, automatic retry or background sync is added. The limiter
is per application instance: a multi-instance deployment needs a shared limit or an edge control.
These are complexity/resource bounds, not measured latency claims. Run staging load measurements
before increasing the window or using imports elsewhere.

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
- Workouts are not read by the native plugins yet. The server-side v2 contract accepts at most 100
  summary-only records from a ticketed 30-day foreground window, with a separate 64 KiB body cap,
  strict numeric validation, canonical sport/cadence mapping and server-derived pace/TRIMP. It is
  closed independently by `HEALTH_WORKOUTS_ENABLED=false`. Native permissions, readers,
  incremental cursors, UI consent and signed-device validation are still gates before enabling it.

References: [Capacitor configuration](https://capacitorjs.com/docs/config),
[Android Health Connect](https://developer.android.com/health-and-fitness/guides/health-connect),
[Apple HealthKit](https://developer.apple.com/documentation/healthkit),
[OWASP Top 10:2025](https://top10.owasp.org/2025/).
