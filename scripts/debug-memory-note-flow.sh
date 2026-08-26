#!/usr/bin/env bash
set -euo pipefail

# Smoke test for UI -> HTTP controller -> MemoryService -> PostgreSQL.
# Usage:
#   BASE_URL=http://localhost:8080 COOKIE_JAR=/tmp/koraei.cookies \
#   CSRF_TOKEN='...' USER_ID='...' DB_URL='postgresql://...' ./scripts/debug-memory-note-flow.sh
#
# The script intentionally never prints the note body or any health-related content.
: "${BASE_URL:?Set BASE_URL}"
: "${COOKIE_JAR:?Set COOKIE_JAR to an authenticated cookie jar}"
: "${CSRF_TOKEN:?Set CSRF_TOKEN from the authenticated session}"
: "${USER_ID:?Set USER_ID for the authenticated test account}"
: "${DB_URL:?Set DB_URL for psql}"

TEST_MARKER="koraei-smoke-$(date +%s)"

status=$(curl --silent --show-error --output /tmp/koraei-memory-response \
  --write-out '%{http_code}' \
  --cookie "$COOKIE_JAR" \
  -H "X-CSRF-TOKEN: $CSRF_TOKEN" \
  --data-urlencode "content=$TEST_MARKER" \
  "$BASE_URL/memory")

if [[ "$status" != 2* && "$status" != 3* ]]; then
  echo "FAIL: POST /memory returned HTTP $status" >&2
  exit 1
fi

count=$(psql "$DB_URL" -Atqc \
  "SELECT count(*) FROM ai_memory WHERE user_id = '$USER_ID' AND content = '$TEST_MARKER';")

if [[ "$count" != "1" ]]; then
  echo "FAIL: expected one persisted note, found $count" >&2
  exit 1
fi

timestamps=$(psql "$DB_URL" -Atqc \
  "SELECT (created_at IS NOT NULL)::int || ':' || (updated_at IS NOT NULL)::int FROM ai_memory WHERE user_id = '$USER_ID' AND content = '$TEST_MARKER' LIMIT 1;")
if [[ "$timestamps" != "1:1" ]]; then
  echo "FAIL: created_at/updated_at are not both populated" >&2
  exit 1
fi

psql "$DB_URL" -Atqc \
  "DELETE FROM ai_memory WHERE user_id = '$USER_ID' AND content = '$TEST_MARKER';" >/dev/null
rm -f /tmp/koraei-memory-response

echo "PASS: /memory -> persistence -> timestamps"
