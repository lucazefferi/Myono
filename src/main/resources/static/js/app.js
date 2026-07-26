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

  /*
   * Clear the chat box once the message has been sent.
   *
   * This used to be hx-on::after-request="this.reset()" on the form. HTMX
   * implements hx-on by compiling the attribute with `new Function`, which our
   * Content-Security-Policy blocks - so the attribute threw an EvalError on every
   * send and the box was never cleared. Same behaviour, in a file the policy
   * already trusts.
   */
  document.body.addEventListener("htmx:afterRequest", function (event) {
    var form = event.target;
    if (form && form.tagName === "FORM" && form.classList.contains("chat-form")
        && event.detail.successful) {
      form.reset();
    }
  });
})();

/* ---------------------------------------------------------------------------
 * Close the side drawer after picking a destination.
 *
 * The menu entries are in-page anchors, so the browser scrolls without loading
 * anything - and the checkbox that holds the drawer open stays checked, leaving
 * the drawer covering the section the athlete just asked to see.
 *
 * Enhancement only: with scripts blocked the drawer still opens, still scrolls,
 * and still closes from the × or the scrim.
 * ------------------------------------------------------------------------ */
(function () {
  var toggle = document.getElementById("menu-toggle");
  var panel = document.querySelector(".menu-panel");
  if (!toggle || !panel) {
    return;
  }
  panel.addEventListener("click", function (event) {
    if (event.target.closest("a")) {
      toggle.checked = false;
    }
  });

  // Escape closes it, which is what every drawer on every site does.
  document.addEventListener("keydown", function (event) {
    if (event.key === "Escape" && toggle.checked) {
      toggle.checked = false;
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
    { canvas: 'chart-hr', metric: 'hr', color: '#ff1e8e' },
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

/* ---------------------------------------------------------------------------
 * Voice dictation for the chat (RF-10).
 *
 * Progressive enhancement: the button stays hidden unless the browser has the
 * Web Speech API, so the chat is fully usable without it (Firefox, for one).
 *
 * The recognition runs entirely in the browser. Only the transcribed text is
 * submitted, and only when the athlete presses send - no audio ever reaches our
 * servers, which means no audio endpoint to secure and no speech-to-text bill.
 * ------------------------------------------------------------------------ */
(function () {
  const button = document.getElementById('mic-button');
  const input = document.getElementById('chat-input');
  if (!button || !input) {
    return;
  }

  const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!SpeechRecognition) {
    return; // button stays hidden
  }

  const recognition = new SpeechRecognition();
  recognition.lang = document.documentElement.lang === 'it' ? 'it-IT' : 'en-GB';
  recognition.interimResults = false;
  recognition.maxAlternatives = 1;

  const status = document.getElementById('mic-status');
  let listening = false;
  button.hidden = false;

  button.addEventListener('click', () => {
    if (listening) {
      recognition.stop();
      return;
    }
    try {
      recognition.start();
    } catch (e) {
      // Starting twice in quick succession throws; nothing useful to do about it.
    }
  });

  recognition.addEventListener('start', () => {
    listening = true;
    button.classList.add('listening');
    if (status) {
      status.hidden = false;
    }
  });

  recognition.addEventListener('end', () => {
    listening = false;
    button.classList.remove('listening');
    if (status) {
      status.hidden = true;
    }
  });

  recognition.addEventListener('result', (event) => {
    // The athlete reviews and edits the text before sending: speech recognition
    // gets numbers wrong often enough that auto-sending would be a bad idea.
    const transcript = event.results[0][0].transcript;
    input.value = input.value ? `${input.value} ${transcript}` : transcript;
    input.focus();
  });
})();

/* ---------------------------------------------------------------------------
 * Suggested questions: tapping a chip fills the input rather than sending it,
 * so the athlete can adjust the wording before asking.
 * ------------------------------------------------------------------------ */
(function () {
  const input = document.getElementById('chat-input');
  if (!input) {
    return;
  }
  document.querySelectorAll('.chip').forEach((chip) => {
    chip.addEventListener('click', () => {
      input.value = chip.textContent.trim();
      input.focus();
    });
  });
})();

/* ---------------------------------------------------------------------------
 * Confirmation before anything destructive.
 *
 * These forms carried onsubmit="return confirm(this.dataset.confirm)". Inline
 * event handlers are blocked by script-src 'self' just as firmly as inline
 * <script> is, so the confirmation never appeared: the first click on "Delete
 * activity" or "Delete my account" went straight through. The prompt is the only
 * thing standing between a mis-tap and an irreversible deletion, which makes this
 * the least acceptable place for a silently disabled feature.
 *
 * Bound here, from a file the policy already trusts, so it works again - and
 * bound by delegation, so forms arriving later via HTMX are covered too.
 * ------------------------------------------------------------------------ */
(function () {
  document.addEventListener('submit', function (event) {
    var form = event.target;
    if (!(form instanceof HTMLFormElement)) {
      return;
    }
    var question = form.dataset ? form.dataset.confirm : null;
    if (question && !window.confirm(question)) {
      event.preventDefault();
    }
  });
})();

/* ---------------------------------------------------------------------------
 * Keep the newest message in view.
 *
 * The thread has a bounded height and scrolls internally, so a reply arriving at
 * the bottom would otherwise land out of sight - the athlete would send a
 * question and appear to get nothing back. Runs on load and after every HTMX
 * swap, since the swap replaces the element the scroll position belonged to.
 * ------------------------------------------------------------------------ */
(function () {
  function toBottom() {
    var thread = document.getElementById('thread');
    if (thread) {
      thread.scrollTop = thread.scrollHeight;
    }
  }
  toBottom();
  document.body.addEventListener('htmx:afterSwap', toBottom);
})();
