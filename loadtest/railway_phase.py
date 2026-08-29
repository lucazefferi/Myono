import concurrent.futures
import http.client
import http.cookiejar
import html.parser
import json
import os
import ssl
import statistics
import time
import urllib.parse
import urllib.request


BASE_URL = os.environ.get("BASE_URL", "https://www.hybrx.it").rstrip("/")
TARGET_PATH = os.environ.get("TARGET_PATH", "/dashboard")
TEST_EMAIL = os.environ["TEST_EMAIL"]
TEST_PASSWORD = os.environ["TEST_PASSWORD"]
VUS = int(os.environ.get("VUS", "5"))
DURATION_SECONDS = int(os.environ.get("DURATION_SECONDS", "20"))
TIMEOUT_SECONDS = float(os.environ.get("TIMEOUT_SECONDS", "10"))
RUN_ID = os.environ.get("RUN_ID", f"hybrx-{int(time.time())}")


class CsrfParser(html.parser.HTMLParser):
    def __init__(self):
        super().__init__()
        self.value = None

    def handle_starttag(self, tag, attrs):
        if tag != "input":
            return
        data = dict(attrs)
        if data.get("name") == "_csrf":
            self.value = data.get("value")


def login_cookie():
    jar = http.cookiejar.CookieJar()
    opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(jar))
    request = urllib.request.Request(
        BASE_URL + "/login",
        headers={"User-Agent": "hybrx-loadtest/1.0", "X-Load-Test": RUN_ID},
    )
    with opener.open(request, timeout=TIMEOUT_SECONDS) as response:
        parser = CsrfParser()
        parser.feed(response.read().decode("utf-8", errors="replace"))
    if not parser.value:
        raise RuntimeError("CSRF token not found on login page")

    payload = urllib.parse.urlencode(
        {"username": TEST_EMAIL, "password": TEST_PASSWORD, "_csrf": parser.value}
    ).encode()
    request = urllib.request.Request(
        BASE_URL + "/login",
        data=payload,
        headers={
            "Content-Type": "application/x-www-form-urlencoded",
            "User-Agent": "hybrx-loadtest/1.0",
            "X-Load-Test": RUN_ID,
        },
    )
    with opener.open(request, timeout=TIMEOUT_SECONDS) as response:
        final_url = response.geturl()
        response.read()
    if "/login" in urllib.parse.urlparse(final_url).path:
        raise RuntimeError("Login failed")
    cookie = "; ".join(f"{item.name}={item.value}" for item in jar)
    if not cookie:
        raise RuntimeError("No authenticated session cookie returned")
    return cookie


def percentile(sorted_values, quantile):
    if not sorted_values:
        return None
    index = min(len(sorted_values) - 1, max(0, int(round((len(sorted_values) - 1) * quantile))))
    return round(sorted_values[index], 2)


def worker(cookie, deadline):
    parsed = urllib.parse.urlparse(BASE_URL)
    port = parsed.port or (443 if parsed.scheme == "https" else 80)
    context = ssl.create_default_context()
    rows = []
    connection = None
    while time.monotonic() < deadline:
        started = time.perf_counter()
        status = 0
        error = None
        try:
            if connection is None:
                if parsed.scheme == "https":
                    connection = http.client.HTTPSConnection(
                        parsed.hostname, port, timeout=TIMEOUT_SECONDS, context=context
                    )
                else:
                    connection = http.client.HTTPConnection(
                        parsed.hostname, port, timeout=TIMEOUT_SECONDS
                    )
            connection.request(
                "GET",
                TARGET_PATH,
                headers={
                    "Cookie": cookie,
                    "User-Agent": "hybrx-loadtest/1.0",
                    "Accept": "text/html",
                    "Cache-Control": "no-cache",
                    "X-Load-Test": RUN_ID,
                },
            )
            response = connection.getresponse()
            status = response.status
            response.read()
        except Exception as exc:
            error = type(exc).__name__
            if connection is not None:
                connection.close()
            connection = None
        rows.append(
            {"ms": (time.perf_counter() - started) * 1000.0, "status": status, "error": error}
        )
    if connection is not None:
        connection.close()
    return rows


def main():
    cookie = login_cookie()
    deadline = time.monotonic() + DURATION_SECONDS
    with concurrent.futures.ThreadPoolExecutor(max_workers=VUS) as pool:
        batches = list(pool.map(lambda _: worker(cookie, deadline), range(VUS)))
    rows = [row for batch in batches for row in batch]
    latencies = sorted(row["ms"] for row in rows)
    ok = sum(1 for row in rows if row["status"] == 200 and row["error"] is None)
    errors = len(rows) - ok
    summary = {
        "event": "hybrx_loadtest_summary",
        "run_id": RUN_ID,
        "path": TARGET_PATH,
        "vus": VUS,
        "duration_s": DURATION_SECONDS,
        "requests": len(rows),
        "rps": round(len(rows) / DURATION_SECONDS, 2),
        "ok": ok,
        "errors": errors,
        "error_rate": round(errors / len(rows), 4) if rows else 1.0,
        "mean_ms": round(statistics.fmean(latencies), 2) if latencies else None,
        "p50_ms": percentile(latencies, 0.50),
        "p95_ms": percentile(latencies, 0.95),
        "p99_ms": percentile(latencies, 0.99),
        "max_ms": round(max(latencies), 2) if latencies else None,
        "status_counts": {
            str(code): sum(1 for row in rows if row["status"] == code)
            for code in sorted({row["status"] for row in rows})
        },
        "error_types": {
            name: sum(1 for row in rows if row["error"] == name)
            for name in sorted({row["error"] for row in rows if row["error"]})
        },
    }
    print(json.dumps(summary, sort_keys=True), flush=True)


if __name__ == "__main__":
    main()
