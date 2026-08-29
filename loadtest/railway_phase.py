import concurrent.futures
import base64
import http.client
import http.cookiejar
import html.parser
import json
import os
import ssl
import statistics
import threading
import time
import urllib.parse
import urllib.error
import urllib.request


BASE_URL = os.environ.get("BASE_URL", "https://www.hybrx.it").rstrip("/")
TARGET_PATH = os.environ.get("TARGET_PATH", "/dashboard")
TEST_EMAIL = os.environ["TEST_EMAIL"]
TEST_PASSWORD = os.environ["TEST_PASSWORD"]
VUS = int(os.environ.get("VUS", "5"))
DURATION_SECONDS = int(os.environ.get("DURATION_SECONDS", "20"))
TIMEOUT_SECONDS = float(os.environ.get("TIMEOUT_SECONDS", "10"))
RUN_ID = os.environ.get("RUN_ID", f"hybrx-{int(time.time())}")
METRICS_URL = os.environ.get("METRICS_URL", "").strip()
HTTP_METHOD = os.environ.get("HTTP_METHOD", "GET").strip().upper()
EXPECTED_STATUSES = {
    int(item.strip())
    for item in os.environ.get("EXPECTED_STATUSES", "200").split(",")
    if item.strip()
}
REQUESTS_PER_VU = int(os.environ.get("REQUESTS_PER_VU", "0"))
UPLOAD_FIELD = os.environ.get("UPLOAD_FIELD", "photo")
UPLOAD_FILENAME = os.environ.get("UPLOAD_FILENAME", "hybrx-load-test.txt")
UPLOAD_CONTENT_TYPE = os.environ.get("UPLOAD_CONTENT_TYPE", "text/plain")
UPLOAD_PAYLOAD_KIND = os.environ.get("UPLOAD_PAYLOAD_KIND", "invalid_text")
UPLOAD_SIZE_BYTES = int(os.environ.get("UPLOAD_SIZE_BYTES", "1024"))
UPLOAD_FILE_COUNT = int(os.environ.get("UPLOAD_FILE_COUNT", "1"))
EXTRA_FORM_FIELDS = json.loads(os.environ.get("EXTRA_FORM_FIELDS_JSON", "{}"))
EXTRA_HEADERS = json.loads(os.environ.get("EXTRA_HEADERS_JSON", "{}"))
SCENARIOS = json.loads(os.environ.get("SCENARIOS_JSON", "[]"))
AUTH_CSRF_PATH = os.environ.get("AUTH_CSRF_PATH", "/privacy")


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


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
    opener = urllib.request.build_opener(
        urllib.request.HTTPCookieProcessor(jar), NoRedirect())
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
    try:
        response = opener.open(request, timeout=TIMEOUT_SECONDS)
    except urllib.error.HTTPError as exc:
        if exc.code not in {301, 302, 303, 307, 308}:
            raise
        response = exc
    with response:
        status = response.status
        location = response.headers.get("Location", "")
        final_url = response.geturl()
        final_body = response.read().decode("utf-8", errors="replace")
    destination = urllib.parse.urlparse(location or final_url).path
    if status not in {301, 302, 303, 307, 308} or "/login" in destination:
        raise RuntimeError("Login failed")
    authenticated_parser = CsrfParser()
    authenticated_parser.feed(final_body)
    if not authenticated_parser.value:
        request = urllib.request.Request(
            BASE_URL + AUTH_CSRF_PATH,
            headers={"User-Agent": "hybrx-loadtest/1.0", "X-Load-Test": RUN_ID},
        )
        with opener.open(request, timeout=TIMEOUT_SECONDS) as response:
            authenticated_parser.feed(response.read().decode("utf-8", errors="replace"))
    if not authenticated_parser.value:
        raise RuntimeError("Authenticated CSRF token not found")
    cookie = "; ".join(f"{item.name}={item.value}" for item in jar)
    if not cookie:
        raise RuntimeError("No authenticated session cookie returned")
    return cookie, authenticated_parser.value


def percentile(sorted_values, quantile):
    if not sorted_values:
        return None
    index = min(len(sorted_values) - 1, max(0, int(round((len(sorted_values) - 1) * quantile))))
    return round(sorted_values[index], 2)


def upload_payload():
    if UPLOAD_PAYLOAD_KIND == "tiny_png":
        return base64.b64decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAusB9Y9Zb9sAAAAASUVORK5CYII="
        )
    if UPLOAD_PAYLOAD_KIND == "invalid_fit":
        seed = b"HYBRX LOAD TEST - deliberately invalid FIT payload\n"
        return (seed * ((UPLOAD_SIZE_BYTES // len(seed)) + 1))[:UPLOAD_SIZE_BYTES]
    return b"x" * UPLOAD_SIZE_BYTES


def multipart_body(csrf):
    boundary = "----hybrx-load-test-boundary"
    chunks = []

    def field(name, value):
        chunks.extend([
            f"--{boundary}\r\n".encode(),
            f'Content-Disposition: form-data; name="{name}"\r\n\r\n'.encode(),
            str(value).encode(),
            b"\r\n",
        ])

    field("_csrf", csrf)
    for name, value in EXTRA_FORM_FIELDS.items():
        field(name, value)

    payload = upload_payload()
    for index in range(UPLOAD_FILE_COUNT):
        filename = UPLOAD_FILENAME if UPLOAD_FILE_COUNT == 1 else f"{index + 1}-{UPLOAD_FILENAME}"
        chunks.extend([
            f"--{boundary}\r\n".encode(),
            (f'Content-Disposition: form-data; name="{UPLOAD_FIELD}"; '
             f'filename="{filename}"\r\n').encode(),
            f"Content-Type: {UPLOAD_CONTENT_TYPE}\r\n\r\n".encode(),
            payload,
            b"\r\n",
        ])
    chunks.append(f"--{boundary}--\r\n".encode())
    body = b"".join(chunks)
    return body, f"multipart/form-data; boundary={boundary}"


def worker(cookie, csrf, deadline):
    parsed = urllib.parse.urlparse(BASE_URL)
    port = parsed.port or (443 if parsed.scheme == "https" else 80)
    context = ssl.create_default_context()
    rows = []
    connection = None
    completed = 0
    post_body, post_content_type = multipart_body(csrf) if HTTP_METHOD == "POST" else (b"", "")
    while (time.monotonic() < deadline
           and (REQUESTS_PER_VU <= 0 or completed < REQUESTS_PER_VU)):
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
            headers = {
                "Cookie": cookie,
                "User-Agent": "hybrx-loadtest/1.0",
                "Accept": "text/html",
                "Accept-Encoding": "gzip",
                "Cache-Control": "no-cache",
                "X-Load-Test": RUN_ID,
            }
            headers.update({str(name): str(value) for name, value in EXTRA_HEADERS.items()})
            if HTTP_METHOD == "POST":
                headers["Content-Type"] = post_content_type
                headers["Content-Length"] = str(len(post_body))
            connection.request(
                HTTP_METHOD,
                TARGET_PATH,
                body=post_body if HTTP_METHOD == "POST" else None,
                headers=headers,
            )
            response = connection.getresponse()
            status = response.status
            body = response.read()
            transferred_bytes = len(body)
            content_encoding = response.getheader("Content-Encoding") or "identity"
        except Exception as exc:
            error = type(exc).__name__
            transferred_bytes = 0
            content_encoding = "error"
            if connection is not None:
                connection.close()
            connection = None
        rows.append(
            {
                "ms": (time.perf_counter() - started) * 1000.0,
                "status": status,
                "error": error,
                "bytes": transferred_bytes,
                "encoding": content_encoding,
                "request_bytes": len(post_body) if HTTP_METHOD == "POST" else 0,
            }
        )
        completed += 1
    if connection is not None:
        connection.close()
    return rows


def scrape_metrics():
    if not METRICS_URL:
        return {}, None
    try:
        request = urllib.request.Request(
            METRICS_URL,
            headers={"User-Agent": "hybrx-loadtest-metrics/1.0"},
        )
        with urllib.request.urlopen(request, timeout=2.0) as response:
            body = response.read().decode("utf-8", errors="replace")
        selected = {}
        for line in body.splitlines():
            if not line or line.startswith("#") or " " not in line:
                continue
            series, raw_value = line.rsplit(" ", 1)
            name = series.split("{", 1)[0]
            labels = series[len(name):]
            wanted = (
                name.startswith("hikaricp_connections")
                or (name.startswith("cache_") and 'cache="dashboardSummary"' in labels)
                or name.startswith("jvm_gc_pause_seconds")
                or (
                    name.startswith("http_server_requests_seconds")
                    and 'uri="/dashboard"' in labels
                )
            )
            if not wanted:
                continue
            try:
                selected[series] = float(raw_value)
            except ValueError:
                continue
        return selected, None
    except Exception as exc:
        return {}, type(exc).__name__ + ": " + str(exc)


def sample_metrics(stop, samples, errors):
    while not stop.is_set():
        values, error = scrape_metrics()
        if values:
            samples.append(values)
        if error:
            errors.append(error)
        stop.wait(0.5)


def metrics_summary(samples, errors):
    if not samples:
        return {
            "samples": 0,
            "error": errors[-1] if errors else ("METRICS_URL not set" if not METRICS_URL else None),
        }
    keys = sorted({key for sample in samples for key in sample})
    maxima = {}
    deltas = {}
    for key in keys:
        values = [sample[key] for sample in samples if key in sample]
        if values:
            maxima[key] = max(values)
            metric_name = key.split("{", 1)[0]
            if (metric_name.endswith("_total") or metric_name.endswith("_count")
                    or metric_name.endswith("_sum")):
                deltas[key] = values[-1] - values[0]
    return {
        "samples": len(samples),
        "error": errors[-1] if errors else None,
        "max": maxima,
        "delta": deltas,
    }


def run_phase(cookie, csrf):
    metric_samples = []
    metric_errors = []
    metric_stop = threading.Event()
    metric_thread = None
    if METRICS_URL:
        metric_thread = threading.Thread(
            target=sample_metrics,
            args=(metric_stop, metric_samples, metric_errors),
            daemon=True,
        )
        metric_thread.start()
    deadline = time.monotonic() + DURATION_SECONDS
    phase_started = time.perf_counter()
    with concurrent.futures.ThreadPoolExecutor(max_workers=VUS) as pool:
        batches = list(pool.map(lambda _: worker(cookie, csrf, deadline), range(VUS)))
    wall_seconds = time.perf_counter() - phase_started
    if metric_thread is not None:
        metric_stop.set()
        metric_thread.join(timeout=3.0)
        final_values, final_error = scrape_metrics()
        if final_values:
            metric_samples.append(final_values)
        if final_error:
            metric_errors.append(final_error)
    rows = [row for batch in batches for row in batch]
    latencies = sorted(row["ms"] for row in rows)
    ok = sum(1 for row in rows if row["status"] in EXPECTED_STATUSES and row["error"] is None)
    errors = len(rows) - ok
    summary = {
        "event": "hybrx_loadtest_summary",
        "run_id": RUN_ID,
        "path": TARGET_PATH,
        "method": HTTP_METHOD,
        "expected_statuses": sorted(EXPECTED_STATUSES),
        "vus": VUS,
        "requests_per_vu": REQUESTS_PER_VU,
        "duration_s": DURATION_SECONDS,
        "wall_s": round(wall_seconds, 3),
        "requests": len(rows),
        "rps": round(len(rows) / DURATION_SECONDS, 2),
        "achieved_rps": round(len(rows) / wall_seconds, 2) if wall_seconds else None,
        "ok": ok,
        "errors": errors,
        "error_rate": round(errors / len(rows), 4) if rows else 1.0,
        "mean_ms": round(statistics.fmean(latencies), 2) if latencies else None,
        "p50_ms": percentile(latencies, 0.50),
        "p95_ms": percentile(latencies, 0.95),
        "p99_ms": percentile(latencies, 0.99),
        "max_ms": round(max(latencies), 2) if latencies else None,
        "mean_bytes": round(statistics.fmean(row["bytes"] for row in rows), 2) if rows else None,
        "max_bytes": max((row["bytes"] for row in rows), default=None),
        "request_body_bytes": max((row["request_bytes"] for row in rows), default=0),
        "content_encodings": {
            name: sum(1 for row in rows if row["encoding"] == name)
            for name in sorted({row["encoding"] for row in rows})
        },
        "status_counts": {
            str(code): sum(1 for row in rows if row["status"] == code)
            for code in sorted({row["status"] for row in rows})
        },
        "error_types": {
            name: sum(1 for row in rows if row["error"] == name)
            for name in sorted({row["error"] for row in rows if row["error"]})
        },
    }
    print(json.dumps({
        "event": "hybrx_loadtest_metrics",
        "run_id": RUN_ID,
        **metrics_summary(metric_samples, metric_errors),
    }, sort_keys=True), flush=True)
    print(json.dumps(summary, sort_keys=True), flush=True)


def configure_scenario(scenario):
    global TARGET_PATH, VUS, DURATION_SECONDS, TIMEOUT_SECONDS, RUN_ID
    global HTTP_METHOD, EXPECTED_STATUSES, REQUESTS_PER_VU
    global UPLOAD_FIELD, UPLOAD_FILENAME, UPLOAD_CONTENT_TYPE
    global UPLOAD_PAYLOAD_KIND, UPLOAD_SIZE_BYTES, UPLOAD_FILE_COUNT
    global EXTRA_FORM_FIELDS, EXTRA_HEADERS

    TARGET_PATH = str(scenario.get("path", TARGET_PATH))
    VUS = int(scenario.get("vus", VUS))
    DURATION_SECONDS = int(scenario.get("duration_s", DURATION_SECONDS))
    TIMEOUT_SECONDS = float(scenario.get("timeout_s", TIMEOUT_SECONDS))
    RUN_ID = str(scenario.get("run_id", RUN_ID))
    HTTP_METHOD = str(scenario.get("method", HTTP_METHOD)).upper()
    EXPECTED_STATUSES = {int(item) for item in scenario.get(
        "expected_statuses", sorted(EXPECTED_STATUSES))}
    REQUESTS_PER_VU = int(scenario.get("requests_per_vu", REQUESTS_PER_VU))
    UPLOAD_FIELD = str(scenario.get("upload_field", UPLOAD_FIELD))
    UPLOAD_FILENAME = str(scenario.get("upload_filename", UPLOAD_FILENAME))
    UPLOAD_CONTENT_TYPE = str(scenario.get("upload_content_type", UPLOAD_CONTENT_TYPE))
    UPLOAD_PAYLOAD_KIND = str(scenario.get("upload_payload_kind", UPLOAD_PAYLOAD_KIND))
    UPLOAD_SIZE_BYTES = int(scenario.get("upload_size_bytes", UPLOAD_SIZE_BYTES))
    UPLOAD_FILE_COUNT = int(scenario.get("upload_file_count", UPLOAD_FILE_COUNT))
    EXTRA_FORM_FIELDS = dict(scenario.get("extra_form_fields", {}))
    EXTRA_HEADERS = dict(scenario.get("headers", {}))


def main():
    cookie, csrf = login_cookie()
    if not SCENARIOS:
        run_phase(cookie, csrf)
        return
    for index, scenario in enumerate(SCENARIOS):
        configure_scenario(scenario)
        print(json.dumps({
            "event": "hybrx_loadtest_phase_start",
            "index": index,
            "run_id": RUN_ID,
            "path": TARGET_PATH,
            "method": HTTP_METHOD,
        }, sort_keys=True), flush=True)
        run_phase(cookie, csrf)
        time.sleep(float(scenario.get("pause_after_s", 1)))


if __name__ == "__main__":
    main()
