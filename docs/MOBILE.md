# Capacitor mobile-health pilot

Status: step and workout-summary implementations are behind `HEALTH_SYNC_ENABLED=false`; workout
controls and API are additionally behind `HEALTH_WORKOUTS_ENABLED=false`. Automated Java, Android
and iOS builds are required, while signed-device validation and store review remain release gates.
Strava OAuth uses the system browser and a bounded deep-link return to the existing WebView session.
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

For staging only, set `HEALTH_SYNC_ENABLED=true`; set `HEALTH_WORKOUTS_ENABLED=true` only for the
workout device matrix, then restart. V85 creates `health_daily_steps` and V86 creates the normalized
`activity_sources`, independently of either flag. Sign iOS with an App ID provisioned for HealthKit;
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

1. With the second flag on, the same context also returns an absolute 30-day workout window. The
   native boundary revalidates that range and reads at most 100 newest sessions in the foreground.
2. HealthKit requests workout, energy, distance, heart-rate, step/stroke and supported running or
   cycling metric types. Health Connect requests exercise plus summary metric types. Neither platform
   requests routes, location, write or background permissions. Optional denials result in missing
   fields rather than fabricated zeros.
3. Each result contains the provider record ID, source application, start/end, normalized sport and
   the available summary metrics: active duration, distance, average/max heart rate, average/max
   power, cadence, elevation and calories. On iOS 15 the deprecated workout totals still provide
   distance/calories; associated statistics require iOS 16+, and cycling power/cadence iOS 17+.
4. JavaScript validates provider/version, uniqueness, the ticket window, duration and every type/range,
   then copies only known fields. `POST /api/health/workouts` repeats strict validation under a 64 KiB
   cap. The server derives tenant, pace and TRIMP, normalizes sport/cadence and enters the same
   provider-neutral activity path used by FIT/Strava.
5. Re-reading the bounded window is intentionally idempotent by `(user_id, provider, external_id)`;
   no background cursor or native cache exists. `DELETE /api/health/workouts/{provider}` removes only
   that provider's observations and rebuilds shared canonical activities from remaining sources.

### Strava OAuth return

The ordinary HTTPS callback remains unchanged for browsers. Inside Capacitor, a marked Strava link
first POSTs to `/api/mobile/strava/authorize` with the existing CSRF token. The server stores a
32-byte random `state` in that WebView session and returns a no-store URL for Strava's mobile
authorization endpoint. The official Browser plugin opens it outside the WebView, so external login
providers are not asked to authenticate inside an embedded web view.

Strava returns to `hybrx://<configured-host>/connections/strava/callback`. Android restricts its
intent filter to the compiled `HYBRX_APP_URL` host and path; iOS registers only the `hybrx` scheme.
JavaScript then checks scheme, exact host/path, parameter names, multiplicity and length, rebuilds an
HTTPS callback under the pinned origin and navigates the WebView. The server still performs the
authoritative constant-time `state` comparison before exchanging a code. An invalid callback does
not consume a legitimate pending state; a matching state is single-use on success, refusal or any
other terminal response. Authorization codes, state and tokens are not logged or persisted by the
mobile layer.

A custom scheme can be claimed by another installed app. Session-bound `state` prevents that from
linking the wrong account, but interception can still cancel a connection attempt. Signed-device
testing is required; migrating to verified Android App Links and iOS Universal Links also requires
the final signing identities and hosted association files.

The native plugin keeps pending results in memory only and JS has no persistent health cache.
Withdrawing OS permissions prevents future reads but does not erase imports. Account reset/deletion
also erases them. Each consent checkbox is a foreground UI prerequisite, not device attestation or
proof of provenance; these values must not support rewards or medical decisions.

## Security and bounded work

This is a control mapping to OWASP Top 10:2025, not certification or a substitute for review of the
whole application and native app (including MASVS). Existing authentication and CSP remain in use.

| Risk | Implemented control and remaining boundary |
| --- | --- |
| A01 Access control | Current account inside every SQL query; account-bound read/OAuth state; CSRF on all writes including mobile OAuth start; no user ID accepted from a client. |
| A02 Misconfiguration | Feature off by default; exact HTTPS origin; no wildcard navigation, cleartext, mixed content, WebView debugging or Android backup. Signing and production headers must be checked on the real deployment. |
| A03 Supply chain | Exact Capacitor versions, npm lockfile/audit and scoped UUID override; native build/lint workflow. CI and dependency updates remain required. |
| A04 Cryptography | HTTPS with normal OS certificate verification, existing server session cookie; no embedded credentials or native token store. Database/backups encryption is an operator responsibility. |
| A05 Injection | Parameterised SQL, bean/domain validation and text-only DOM updates; external scripts/styles respect the existing CSP. |
| A06 Insecure design | Read-only, separate explicit actions, bounded windows/counts, no routes/background worker. Steps have no AI use; workouts deliberately feed the existing activity domain. A compromised trusted origin can still invoke native APIs after OS permission: CSP does not remove that risk. |
| A07 Authentication | Existing Spring session and CSRF, constant-time single-use OAuth state, strict deep-link allowlist, account-bound health ticket and navigation cancellation. Actual login/logout/expiry and OAuth on both platforms are release gates. |
| A08 Integrity | Versioned native contract, server-owned windows, uniqueness and newer-observation upsert. This is not device attestation; these counts must not support rewards or medical decisions. |
| A09 Logging | No health payloads, tickets or tokens are logged; malformed JSON has a bounded generic error. Existing infrastructure must exclude request bodies; alert on aggregate error/rate-limit counts without payloads. |
| A10 Exceptional conditions | 4 KiB steps and 64 KiB workouts limits even without Content-Length; deep links/authorization URLs capped at 4 KiB; generic failures, one pending native read, native/HTTP timeouts and cancellation on navigation/destruction. |

Each account has a shared budget of 12 health API requests/minute using the existing bounded
in-memory rate limiter. Steps contain at most seven rows and use one JDBC batch; history uses a
tenant/date index and LIMIT 14. Workouts contain at most 100 summaries. HealthKit performs one
bounded workout query and reads associated statistics; Health Connect performs one bounded session
query plus one multi-metric aggregate per accepted session, under a 90-second native timeout. The
canonical activity remains the fast read projection. No polling, automatic retry or background sync
is added. The limiter is per application instance: multi-instance deployment needs a shared limit
or edge control. These are resource bounds, not measured latency claims; measure staging before
raising them.

## Release gates and known limits

- Keep the flag off until Java tests, native compilation/lint and the device checks below pass.
- On signed iPhone and Android devices verify login, logout, session expiry, account switching,
  explicit permission grant/denial/revocation, missing provider, no records vs explicit zero,
  DST/time zones, repeated sync, erasure and offline/reconnect behaviour.
- Try untrusted HTTPS links, redirects and non-HTTPS navigation. They must not obtain bridge
  access. External HTTPS pages open in the system browser; native health calls require the exact
  configured web origin and pending results are cancelled when navigating.
- Verify OAuth separately on cold and warm app starts, with and without the Strava app installed:
  success, denial, partial scope, expired WebView session, duplicate callback, forged host/path/state
  and cancellation. Strava must open outside the WebView and return to the same authenticated account.
  Register the public `HYBRX_APP_URL` hostname as Strava's callback domain; do not broaden navigation.
- Capacitor documents `server.url` as intended for live reload, not production. This pilot accepts
  the remote-code/trusted-origin and network-availability tradeoff to reuse server templates.
  The local offline page offers a retry only; there is no offline web application or health upload
  queue. Never broaden the origin allowlist to make an external login work.
- Check store privacy disclosures, Apple HealthKit entitlement and App Review, Android Health
  Connect permissions declaration and privacy-policy activity on the actual signed release.
  Shipping a remote web container does not guarantee acceptance by either store.
- Workout readers, permissions and consent UI are implemented, but `HEALTH_WORKOUTS_ENABLED` stays
  false until signed devices verify every available/missing metric, partial permission grants,
  sessions from multiple recording apps, more than 100 sessions, replay/update/delete, 90-second
  timeout and account switching. The initial design deliberately re-reads the bounded 30-day window;
  an incremental cursor is an optional later optimisation, not a correctness prerequisite.

References: [Capacitor configuration](https://capacitorjs.com/docs/config),
[Android Health Connect](https://developer.android.com/health-and-fitness/guides/health-connect),
[Apple HealthKit](https://developer.apple.com/documentation/healthkit),
[Strava mobile OAuth](https://developers.strava.com/docs/authentication/),
[Capacitor App/deep links](https://capacitorjs.com/docs/apis/app),
[Capacitor Browser](https://capacitorjs.com/docs/apis/browser),
[OWASP Top 10:2025](https://top10.owasp.org/2025/).
