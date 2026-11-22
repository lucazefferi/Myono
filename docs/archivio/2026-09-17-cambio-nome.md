# Cutover checklist for the rename of September 2026

> **Archivio — checklist del 17/09/2026, non aggiornata.** È il cambio di nome di settembre, verso il nome che l'app ha
> avuto fino al 09/11/2026 (da allora si chiama Myono: `docs/lavoro/REBRANDING.md`). Letto il 24/09: su Railway il
> progetto e il servizio avevano il nome nuovo di allora, e il dominio era `www.‹nome-di-prima›.it`; il repository GitHub si chiama ancora
> `Koraei`. Gli altri passi non sono verificati da qui. Lo stato vero della configurazione è in
> `OPERAZIONI.md`.

This repository contains the complete application-level rename. Complete these external steps immediately
after the merge so production identifiers, integrations, and public URLs match the new name.

## GitHub

- Rename the repository to the new name in **Settings → General → Repository name**.
- Update local remotes, deploy keys, branch rules, badges, webhooks, and any external CI references.
- Keep GitHub's automatic redirect enabled while downstream clones are updated.

## Railway and runtime

- Rename the Railway project and web service to the new name.
- Assign the new production domain and update `APP_PUBLIC_BASE_URL`. (`APP_DOMAIN` was read only by
  the Caddy reverse proxy, and went with `compose.yml` on 2026-09-17; Railway owns the domain now.)
- Review explicit database environment variables. The application defaults now use the new name, but an existing
  database must be renamed or kept behind explicit credentials during a controlled migration.
- Update container, backup, alerting, dashboard, and log-drain labels that are managed outside this repository.

## Integrations

- Update Strava authorization and webhook callback URLs to the new production domain, then restart the
  application so webhook reconciliation runs.
- Update OAuth redirect URIs, email sender/display names, DNS, TLS, analytics, monitoring, and status pages.
- Verify every secret remains secret while changing only its associated identifier or callback URL.

## Validation

- Open the landing, sign-in, onboarding, dashboard, Check-up, privacy, and error pages.
- Confirm the new ring-and-wordmark, title, favicon, email copy, cookies, and browser storage keys.
- Exercise sign-in, Strava authorization/webhooks, uploads, scheduled jobs, backups, and health checks.
- Expect existing sessions and browser-local preferences to be reset where their namespaced keys changed.
