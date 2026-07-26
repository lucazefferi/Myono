/*
 * Application JavaScript, served from this origin so the strict CSP
 * ("script-src 'self'", spec §7.5) needs no exception for inline code.
 *
 * Right now this only wires the CSRF token into fetch/HTMX requests. Those
 * calls are authenticated by the session cookie, which makes them forgeable
 * across sites exactly like a form - so CSRF protection stays enabled for
 * /api/** and the token has to travel in a header (spec §7.4).
 */
(function () {
  "use strict";

  function csrf() {
    var token = document.querySelector('meta[name="_csrf"]');
    var header = document.querySelector('meta[name="_csrf_header"]');
    if (!token || !header || !token.content || !header.content) {
      return null;
    }
    return { header: header.content, token: token.content };
  }

  // Registered once, globally: every htmx request on any page carries the token.
  document.body.addEventListener("htmx:configRequest", function (event) {
    var c = csrf();
    if (c) {
      event.detail.headers[c.header] = c.token;
    }
  });
})();

/* ---------------------------------------------------------------------------
 * Activity charts.
 *
 * Runs only on the detail page, which is the one carrying #charts with a
 * data-activity-id. The series arrive already thinned to ~1,200 points by the
 * server, so there is nothing to downsample here - just draw.
 *
 * Everything lives in this file rather than inline in the template so the
 * Content-Security-Policy can stay at script-src 'self' with no exceptions.
 * ------------------------------------------------------------------------ */
(function () {
  const container = document.getElementById('charts');
  if (!container || typeof Chart === 'undefined') {
    return;
  }

  const activityId = container.dataset.activityId;
  const charts = [
    { canvas: 'chart-hr', metric: 'hr', color: '#ff2e7e' },
    { canvas: 'chart-pace', metric: 'pace_s_km', color: '#2ee6ff' },
    { canvas: 'chart-altitude', metric: 'altitude_m', color: '#ffc233' },
  ];

  const metrics = charts.map((c) => c.metric).join(',');

  fetch(`/api/activities/${activityId}/telemetry?metrics=${metrics}`, {
    headers: { Accept: 'application/json' },
    credentials: 'same-origin',
  })
    .then((response) => (response.ok ? response.json() : Promise.reject(response.status)))
    .then((series) => {
      charts.forEach((config) => {
        const data = series.find((s) => s.metric === config.metric);
        const canvas = document.getElementById(config.canvas);
        if (!data || !canvas) {
          return;
        }
        // A series with no readings at all (no power meter, treadmill without GPS)
        // gets no chart rather than an empty grid.
        if (!data.values.some((v) => v !== null)) {
          canvas.closest('.chart-box').remove();
          return;
        }
        drawChart(canvas, data, config.color);
      });
    })
    .catch(() => {
      // Charts are an enhancement: the numbers above them are already on the page.
      container.querySelectorAll('.chart-box').forEach((box) => box.remove());
    });

  function drawChart(canvas, series, color) {
    new Chart(canvas, {
      type: 'line',
      data: {
        labels: series.offsets.map(formatOffset),
        datasets: [
          {
            label: `${series.metric} (${series.unit})`,
            data: series.values,
            borderColor: color,
            borderWidth: 1.5,
            pointRadius: 0,
            tension: 0.2,
            // Null values become gaps instead of a line diving to zero.
            spanGaps: false,
          },
        ],
      },
      options: {
        responsive: true,
        maintainAspectRatio: false,
        interaction: { mode: 'index', intersect: false },
        scales: {
          x: { ticks: { maxTicksLimit: 6, color: '#8b8f9c' }, grid: { display: false } },
          y: { ticks: { color: '#8b8f9c' }, grid: { color: 'rgba(255,255,255,.06)' } },
        },
        plugins: { legend: { labels: { color: '#c7cad3' } } },
      },
    });
  }

  /** Seconds since the start, shown as mm:ss - what a runner reads off a watch. */
  function formatOffset(seconds) {
    const minutes = Math.floor(seconds / 60);
    const rest = seconds % 60;
    return `${minutes}:${String(rest).padStart(2, '0')}`;
  }
})();
