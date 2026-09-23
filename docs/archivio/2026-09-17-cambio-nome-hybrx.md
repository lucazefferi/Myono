# Hybrx cutover checklist

> **Archivio — checklist del 17/09/2026, non aggiornata.** Letto il 24/09: su Railway il progetto e il
> servizio si chiamano Hybrx e il dominio è `www.hybrx.it`; il repository GitHub si chiama ancora
> `Koraei`. Gli altri passi non sono verificati da qui. Lo stato vero della configurazione è in
> `OPERAZIONI.md`.

This repository contains the complete application-level rename. Complete these external steps immediately
after the merge so production identifiers, integrations, and public URLs match the Hybrx name.

## GitHub

- Rename the repository to `Hybrx` in **Settings → General → Repository name**.
- Update local remotes, deploy keys, branch rules, badges, webhooks, and any external CI references.
- Keep GitHub's automatic redirect enabled while downstream clones are updated.

## Railway and runtime

- Rename the Railway project and web service to `Hybrx`.
- Assign the Hybrx production domain and update `APP_PUBLIC_BASE_URL`. (`APP_DOMAIN` was read only by
  the Caddy reverse proxy, and went with `compose.yml` on 2026-09-17; Railway owns the domain now.)
- Review explicit database environment variables. The application defaults now use `hybrx`, but an existing
  database must be renamed or kept behind explicit credentials during a controlled migration.
- Update container, backup, alerting, dashboard, and log-drain labels that are managed outside this repository.

## Integrations

- Update Strava authorization and webhook callback URLs to the Hybrx production domain, then restart the
  application so webhook reconciliation runs.
- Update OAuth redirect URIs, email sender/display names, DNS, TLS, analytics, monitoring, and status pages.
- Verify every secret remains secret while changing only its associated identifier or callback URL.

## Validation

- Open the landing, sign-in, onboarding, dashboard, Check-up, privacy, and error pages.
- Confirm the Hybrx ring-and-wordmark, title, favicon, email copy, cookies, and browser storage keys.
- Exercise sign-in, Strava authorization/webhooks, uploads, scheduled jobs, backups, and health checks.
- Expect existing sessions and browser-local preferences to be reset where their namespaced keys changed.
