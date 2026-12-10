// Load bench for the phone sync (10/12): N athletes sign in once, then all sync at the same instant.
// Usage: BANCO_PASSWORD=... node banco.mjs <athletes> <label> [rounds]; OFFSET=n changes the steps, SAME=1 repeats round 1.
// The local app runs with app.health.enabled=true, the sign-in limits raised and app.request-budget.refuse=false: every
// fake athlete comes from this machine. See README.md next to this file.
import { writeFileSync, readFileSync, existsSync } from 'node:fs';
import http from 'node:http';
const BASE = 'http://127.0.0.1:8099';
const N = Number(process.argv[2] || 100);
const LABEL = process.argv[3] || 'run';
const ROUNDS = Number(process.argv[4] || 1);
const DIR = process.env.BANCO_DIR || '.';
const PASSWORD = process.env.BANCO_PASSWORD;
if (!PASSWORD) throw new Error('BANCO_PASSWORD: the password of the fake athletes created by atleti.sql');

class Jar {
  constructor(saved) { this.c = new Map(Object.entries(saved || {})); }
  take(res) { for (const line of res.headers.getSetCookie()) { const [kv] = line.split(';'); const i = kv.indexOf('='); const k = kv.slice(0, i).trim(); const v = kv.slice(i + 1); if (/max-age=0/i.test(line) || v === '') this.c.delete(k); else this.c.set(k, v); } }
  header() { return [...this.c].map(([k, v]) => k + '=' + v).join('; '); }
}

// One local address per athlete for the sign-in only: the sign-in has a fixed limit per network, as for phones on many networks.
function raw(method, path, { headers = {}, body = null, from }) {
  return new Promise((resolve, reject) => {
    const req = http.request({ host: '127.0.0.1', port: 8099, method, path, headers, localAddress: from }, res => {
      let data = ''; res.setEncoding('utf8'); res.on('data', c => data += c);
      res.on('end', () => resolve({ status: res.statusCode, headers: res.headers, text: data }));
    });
    req.on('error', reject); if (body) req.write(body); req.end();
  });
}
function takeRaw(jar, res) {
  for (const line of res.headers['set-cookie'] || []) { const [kv] = line.split(';'); const i = kv.indexOf('='); const k = kv.slice(0, i).trim(); const v = kv.slice(i + 1); if (/max-age=0/i.test(line) || v === '') jar.c.delete(k); else jar.c.set(k, v); }
}
async function signIn(email, index) {
  const from = '127.0.' + (1 + Math.floor(index / 250)) + '.' + (2 + (index % 250));
  const jar = new Jar();
  let r = await raw('GET', '/login', { from }); takeRaw(jar, r);
  const token = (r.text.match(/name="_csrf"\s+value="([^"]+)"/) || r.text.match(/value="([^"]+)"\s+name="_csrf"/) || [])[1];
  const body = new URLSearchParams({ username: email, password: PASSWORD, _csrf: token || '' }).toString();
  r = await raw('POST', '/login', { from, body, headers: { cookie: jar.header(), 'content-type': 'application/x-www-form-urlencoded', 'content-length': Buffer.byteLength(body), origin: BASE, 'sec-fetch-site': 'same-origin' } });
  takeRaw(jar, r);
  if (r.status !== 302 || /error|refused|expired/.test(r.headers.location || '')) throw new Error('login ' + email + ' ' + r.status + ' ' + r.headers.location);
  r = await raw('GET', '/connections', { from, headers: { cookie: jar.header() } }); takeRaw(jar, r);
  const csrf = (r.text.match(/<meta name="_csrf" content="([^"]+)"/) || [])[1];
  const header = (r.text.match(/<meta name="_csrf_header" content="([^"]+)"/) || [])[1];
  if (!csrf || !header) throw new Error('no csrf for ' + email + ' status ' + r.status + ' ' + r.headers.location);
  return { email, cookies: Object.fromEntries(jar.c), csrf, header };
}

function busyWaitMs(retryAfter) {
  let s = parseInt(retryAfter, 10); if (!Number.isFinite(s) || s < 1) s = 5;
  return Math.min(s * 1000, 30000) + Math.floor(Math.random() * 3000);
}

const stats = { requests: 0, byStatus: {}, latencies: [], busy: 0, syncsOk: 0, syncsFailed: 0, failures: {} };
async function call(session, path, payload) {
  const jar = new Jar(session.cookies);
  for (let tried = 0; ; tried++) {
    const t0 = performance.now();
    let status;
    let json = null;
    try {
      const r = await fetch(BASE + '/api/health/' + path, { method: 'POST', redirect: 'manual',
        headers: { cookie: jar.header(), 'content-type': 'application/json', accept: 'application/json', [session.header]: session.csrf, origin: BASE },
        body: JSON.stringify(payload ?? {}), signal: AbortSignal.timeout(60000) });
      status = r.status;
      if (r.ok) json = await r.json(); else await r.text();
      if (status === 503 && tried < 2) {
        stats.busy++; stats.requests++; stats.byStatus[status] = (stats.byStatus[status] || 0) + 1;
        await new Promise(res => setTimeout(res, busyWaitMs(r.headers.get('retry-after'))));
        continue;
      }
    } catch (e) { status = 'net:' + e.name; }
    const ms = performance.now() - t0;
    stats.requests++; stats.byStatus[status] = (stats.byStatus[status] || 0) + 1; stats.latencies.push(ms);
    if (status !== 200) throw new Error(path + ':' + status);
    return json;
  }
}

async function sync(session, round) {
  try {
    const ctx = await call(session, 'context', {});
    const base = 6000 + Number(process.env.OFFSET || 0) + round * 37;
    await call(session, 'steps', { ticket: ctx.ticket, consent: true, provider: 'HEALTH_CONNECT',
      days: ctx.windows.map((w, i) => ({ date: w.date, steps: base + i * 100, activeKcal: 400 + i, basalKcal: 1700 })) });
    await call(session, 'sleep', { ticket: ctx.ticket, consent: true, provider: 'HEALTH_CONNECT',
      nights: ctx.sleepWindows.map((w, i) => ({ date: w.date, minutes: 400 + i })) });
    await call(session, 'heart', { ticket: ctx.ticket, consent: true, provider: 'HEALTH_CONNECT',
      days: ctx.windows.map((w, i) => ({ date: w.date, restingBpm: 52 + (i % 3), hrvMs: 60 + i })) });
    stats.syncsOk++;
  } catch (e) { stats.syncsFailed++; stats.failures[e.message] = (stats.failures[e.message] || 0) + 1; }
}

const file = DIR + '/sessions.json';
let sessions = existsSync(file) ? JSON.parse(readFileSync(file, 'utf8')) : [];
if (sessions.length < N) {
  const t = performance.now();
  for (let i = sessions.length + 1; i <= N; i++) sessions.push(await signIn('carico-' + String(i).padStart(3, '0') + '@example.com', i));
  writeFileSync(file, JSON.stringify(sessions));
  console.log('signed in', N, 'in', Math.round(performance.now() - t), 'ms');
}
sessions = sessions.slice(0, N);
for (let round = 1; round <= ROUNDS; round++) {
  Object.assign(stats, { requests: 0, byStatus: {}, latencies: [], busy: 0, syncsOk: 0, syncsFailed: 0, failures: {} });
  const t = performance.now();
  await Promise.all(sessions.map(s => sync(s, round > 1 && process.env.SAME ? 1 : round)));
  const wall = performance.now() - t;
  const l = stats.latencies.sort((a, b) => a - b);
  const q = p => Math.round(l[Math.min(l.length - 1, Math.floor(p * l.length))] || 0);
  console.log(JSON.stringify({ label: LABEL, round, athletes: N, wallMs: Math.round(wall), syncsOk: stats.syncsOk, syncsFailed: stats.syncsFailed,
    requests: stats.requests, byStatus: stats.byStatus, busyRetries: stats.busy, p50: q(0.5), p95: q(0.95), max: q(1), failures: stats.failures }));
}
