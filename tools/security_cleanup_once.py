from pathlib import Path


def replace_once(path: str, old: str, new: str) -> None:
    file = Path(path)
    text = file.read_text()
    occurrences = text.count(old)
    if occurrences != 1:
        raise SystemExit(f"{path}: expected exactly one occurrence, found {occurrences}")
    file.write_text(text.replace(old, new, 1))


# Dead profile column: remove the JPA mapping after V58 drops the DB column.
account = Path("src/main/java/app/koraei/model/UserAccount.java")
text = account.read_text()
start_marker = "    /**\n     * Waist and wrist, in centimetres, both optional."
end_marker = "    private BigDecimal wristCm;\n\n"
start = text.find(start_marker)
end = text.find(end_marker, start)
if start < 0 or end < 0:
    raise SystemExit("UserAccount.java: wrist block markers not found")
end += len(end_marker)
replacement = (
    "    /** Waist circumference in centimetres; optional input to the body-fat estimate. */\n"
    "    @Column(name = \"waist_cm\", precision = 5, scale = 1)\n"
    "    private BigDecimal waistCm;\n\n"
)
account.write_text(text[:start] + replacement + text[end:])

# The privacy notice must describe the schema that actually exists.
replace_once(
    "src/main/resources/templates/legal/privacy-policy-en.html",
    "measurements (waist, wrist, neck, hips)",
    "measurements (waist, neck, hips)",
)
replace_once(
    "src/main/resources/templates/legal/privacy-policy-en.html",
    "Last updated: 25 August 2026 · version 1.2",
    "Last updated: 25 August 2026 · version 1.3",
)
replace_once(
    "src/main/resources/templates/legal/privacy-policy-it.html",
    "circonferenze\n                (vita, polso, collo, fianchi)",
    "circonferenze\n                (vita, collo, fianchi)",
)
replace_once(
    "src/main/resources/templates/legal/privacy-policy-it.html",
    "Ultimo aggiornamento: 25 agosto 2026 · versione 1.2",
    "Ultimo aggiornamento: 25 agosto 2026 · versione 1.3",
)

# Keep the CSP rationale true now that profile photos are a persisted feature.
security = Path("src/main/java/app/koraei/config/SecurityConfig.java")
text = security.read_text()
old_start = "     * <p>The same scan also flagged {@code script-src 'self'} as \"problematic if you host JSONP,"
old_end = "     * it on every script tag, which buys nothing when there are no inline scripts to permit.\n"
start = text.find(old_start)
end = text.find(old_end, start)
if start < 0 or end < 0:
    raise SystemExit("SecurityConfig.java: CSP rationale block not found")
end += len(old_end)
new = (
    "     * <p>The same scan also flagged {@code script-src 'self'} as risky when an application\n"
    "     * serves user-controlled script-capable content from its own origin. Koræi does not: there is\n"
    "     * no JSONP endpoint or framework that evaluates page strings. Profile photos are decoded and\n"
    "     * re-encoded as JPEG before storage and are served only through the authenticated owner-scoped\n"
    "     * controller; meal and schedule images are not stored. None becomes a same-origin script asset.\n"
    "     * Nonces would therefore add response-wide complexity without permitting any inline script.\n"
)
security.write_text(text[:start] + new + text[end:])

# Dependency-Check: move the profile to the current release.
replace_once("pom.xml", "<version>10.0.4</version>", "<version>13.0.0</version>")

# DECISIONS is the current architectural log; remove stale statements and record this pass.
decisions = Path("docs/DECISIONS.md")
text = decisions.read_text()
bullet_start = text.find("- **The tool-calling loop is unbounded, and the daily cap cannot see it.**")
bullet_end = text.find("\n\nNot disagreements", bullet_start)
if bullet_start < 0 or bullet_end < 0:
    raise SystemExit("DECISIONS.md: old tool-loop note not found")
tool_note = (
    "- **Tool-call cost still needs a provider-level backstop.** `AiCoachToolCatalog` is now an\n"
    "  explicit allow-list and mutating note update/close operations are not exposed to the model, but one\n"
    "  user message can still require more than one provider round trip while tools are being resolved.\n"
    "  The application budgets requests, yet provider-side hard monthly spending limits remain the final\n"
    "  guardrail against a regression or library-level loop until per-round tool-call accounting has an\n"
    "  explicit iteration ceiling.\n"
)
text = text[:bullet_start] + tool_note + text[bullet_end:]
old_row = "| Export and account deletion | RF-12 | ✅ done in F5 |"
new_row = (
    "| Account deletion/reset | RF-12 | ✅ done; synchronous self-service export intentionally removed, "
    "access/portability handled on request |"
)
if text.count(old_row) != 1:
    raise SystemExit("DECISIONS.md: stale RF-12 table row not found")
text = text.replace(old_row, new_row, 1)
section_start = text.find("### 1.9 GDPR export is streamed, not generated as a background job")
section_end = text.find("\n---\n\n## 2b.", section_start)
if section_start < 0 or section_end < 0:
    raise SystemExit("DECISIONS.md: stale GDPR export section not found")
gdpr = (
    "### 1.9 Synchronous self-service GDPR export intentionally removed\n"
    "**Spec (RF-12):** an asynchronous downloadable export.\n"
    "**Implemented:** no self-service archive endpoint. Password-confirmed account deletion and recorded-data "
    "reset remain; access and portability requests are handled through the privacy-notice contact process.\n\n"
    "**Why:** generating a complete health-data archive inside a web request creates an unbounded database, "
    "memory and filesystem job as an account grows. A safe downloadable export would need bounded/asynchronous "
    "generation, protected temporary storage and expiry/retry handling. Until that architecture exists, the "
    "product must not promise an in-app ZIP.\n\n"
    "**Operational requirement:** this does not remove GDPR access or portability duties. The contact workflow "
    "and legal response deadlines remain mandatory.\n"
)
text = text[:section_start] + gdpr + text[section_end:]

marker = "## 2026-08-25 — Security review: data minimisation and dependency scanning"
if marker in text:
    raise SystemExit("DECISIONS.md: security cleanup decision already present")
text += (
    "\n\n---\n\n"
    "## 2026-08-25 — Security review: data minimisation and dependency scanning\n\n"
    "### Unused personal-data schema is removed rather than kept for hypothetical features\n\n"
    "**Decision:** `users.wrist_cm` is removed by V58 because no released application path can read or write it. "
    "The migration first refuses to continue if any non-NULL value exists, so unexpected production data is never "
    "silently discarded. The unused `daily_activity_stats` Timescale continuous aggregate is also dropped because "
    "no runtime query reads it; source telemetry and activity summaries remain unchanged.\n\n"
    "**Why:** unused health-data fields increase the privacy surface, and unused continuous aggregates consume "
    "refresh work and storage while creating schema developers can mistakenly treat as authoritative. Historical "
    "Flyway files are never edited; cleanup is forward-only so deployed checksum history remains valid.\n\n"
    "### Dependency vulnerability scanning is a blocking CI control\n\n"
    "**Decision:** pull requests and `main` builds run the `security-scan` Maven profile, using OWASP "
    "Dependency-Check 13.0.0 and failing on CVSS 7.0 or higher after the repository's narrow documented "
    "suppressions. The generated HTML report is uploaded with test artifacts.\n\n"
    "**Why:** the profile already existed, but the workflow did not activate it. A security control documented as "
    "CI-enforced but silently skipped is worse than an explicit manual check because it creates false confidence.\n"
)
decisions.write_text(text)
