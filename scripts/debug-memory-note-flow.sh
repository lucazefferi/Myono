#!/usr/bin/env bash
set -euo pipefail

# Authenticated smoke test for UI -> HTTP controller -> MemoryService -> PostgreSQL.
#
# Usage:
#   BASE_URL=http://localhost:8080 \
#   COOKIE_JAR=/tmp/koraei.cookies \
#   CSRF_TOKEN='...' \
#   USER_ID='00000000-0000-0000-0000-000000000000' \
#   DB_URL='postgresql://...' \
#   ./scripts/debug-memory-note-flow.sh
#
# It never prints the note body, embedding, cookie or CSRF token.
: "${BASE_URL:?Set BASE_URL}"
: "${COOKIE_JAR:?Set COOKIE_JAR to an authenticated cookie jar}"
: "${CSRF_TOKEN:?Set CSRF_TOKEN from the authenticated session}"
: "${USER_ID:?Set USER_ID for the same authenticated test account}"
: "${DB_URL:?Set DB_URL for psql}"

CSRF_HEADER="${CSRF_HEADER:-X-CSRF-TOKEN}"

if [[ ! "$USER_ID" =~ ^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-8][0-9a-fA-F]{3}-[89aAbB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$ ]]; then
  echo "FAIL: USER_ID is not a valid UUID" >&2
  exit 1
fi

if [[ ! "$CSRF_HEADER" =~ ^[A-Za-z0-9-]+$ ]]; then
  echo "FAIL: CSRF_HEADER contains invalid characters" >&2
  exit 1
fi

if [[ ! -r "$COOKIE_JAR" ]]; then
  echo "FAIL: COOKIE_JAR is not readable" >&2
  exit 1
fi

TEST_MARKER="koraei-smoke-$(date +%s)-${RANDOM}"
TEMP_ROOT="${TMPDIR:-${XDG_RUNTIME_DIR:-.}}"
if [[ ! -d "$TEMP_ROOT" || ! -w "$TEMP_ROOT" ]]; then
  echo "FAIL: no writable temporary directory" >&2
  exit 1
fi
RESPONSE_FILE="$(mktemp "$TEMP_ROOT/koraei-memory-response.XXXXXX")"

cleanup() {
  psql "$DB_URL" \
    -v ON_ERROR_STOP=1 \
    -v user_id="$USER_ID" \
    -v marker="$TEST_MARKER" \
    -Atqc "DELETE FROM ai_memory
           WHERE user_id = :'user_id'::uuid
             AND content = :'marker';" >/dev/null 2>&1 || true
  rm -f "$RESPONSE_FILE"
}
trap cleanup EXIT

status="$(curl --silent --show-error \
  --output "$RESPONSE_FILE" \
  --write-out '%{http_code}' \
  --cookie "$COOKIE_JAR" \
  --header "$CSRF_HEADER: $CSRF_TOKEN" \
  --data-urlencode "content=$TEST_MARKER" \
  "$BASE_URL/memory")"

if [[ "$status" != 2* && "$status" != 3* ]]; then
  echo "FAIL: POST /memory returned HTTP $status" >&2
  exit 1
fi

count="$(psql "$DB_URL" \
  -v ON_ERROR_STOP=1 \
  -v user_id="$USER_ID" \
  -v marker="$TEST_MARKER" \
  -Atqc "SELECT count(*)
         FROM ai_memory
         WHERE user_id = :'user_id'::uuid
           AND content = :'marker';")"

if [[ "$count" != "1" ]]; then
  echo "FAIL: expected one persisted note, found $count" >&2
  exit 1
fi

timestamps="$(psql "$DB_URL" \
  -v ON_ERROR_STOP=1 \
  -v user_id="$USER_ID" \
  -v marker="$TEST_MARKER" \
  -Atqc "SELECT (created_at IS NOT NULL)::int || ':' || (updated_at IS NOT NULL)::int
         FROM ai_memory
         WHERE user_id = :'user_id'::uuid
           AND content = :'marker'
         LIMIT 1;")"

if [[ "$timestamps" != "1:1" ]]; then
  echo "FAIL: created_at/updated_at are not both populated" >&2
  exit 1
fi

echo "PASS: /memory -> persistence -> timestamps"
