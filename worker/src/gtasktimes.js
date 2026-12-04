// Google Tasks times, a test that is off until the user connects it (Wim, 2026-12-04). The Google
// Tasks API keeps only a task's day; the Google Tasks app keeps the time too, in Google's internal
// sync service. This module reads that service the way the Android app does, so Planner can show the
// real time. It is undocumented and against Google's terms, and Wim chose to try it knowing that
// (docs/decisions.md). Reading only: nothing is written to Google Tasks here.
//
//   POST   /gtasktimes/connect  {email, token, lists?}  token: the temporary `oauth_token` cookie from
//                               accounts.google.com/EmbeddedSetup. Exchanged once for an Android
//                               master token, checked against `lists` (the Tasks API ids of the
//                               app's Google Tasks sources, any of its Google accounts; without
//                               them the main account's own lists) and stored
//                               sealed. -> 200 {lists, tasks, timed}
//                               | 400 invalid_request | 403 other_account
//                               | 422 {error: 'refused', google, via} | 502 unreachable
//   GET    /gtasktimes/tasks    -> 200 {connected: false} | {connected: true, tasks: {<task id as the
//                               Tasks API names it>: {list, date, time, tz, at, done, recurring,
//                               rule, raw: the private id, which the Tasks API may use instead,
//                               title}}, samples: the layout of a few repeating tasks, strings
//                               replaced by fingerprints}
//                               | 410 when Google no longer accepts the sign-in (it is removed)
//   DELETE /gtasktimes/connect  -> 200 {}: forget it
//
// Auth is the caller's main Google access token, as /sync. Stored in KV (binding SYNC) under
// `gtt:<googleSub>`, sealed like the other sign-ins (tokens.js). The master token never leaves the
// server. The protocol follows github.com/CU-Jon/HA-GTasks (Apache-2.0): the master token gives an
// access token as the app com.google.android.apps.tasks, which reads TasksApiService/Sync.

import { googleUser } from './sync.js';
import { seal, unseal } from './tokens.js';

export const AUTH_HOST = 'android.clients.google.com';
export const SYNC_URL = 'https://tasks-pa.clients6.google.com/$rpc/google.internal.tasks.v1.TasksApiService/Sync';
const LISTS_URL = 'https://www.googleapis.com/tasks/v1/users/@me/lists?maxResults=100';
const TASKS_APP = 'com.google.android.apps.tasks';
const TASKS_CERT = '5af12649728293f2d9f5e8c61e455a8fea16e7d8';
const TASKS_SCOPE = 'oauth2:https://www.googleapis.com/auth/tasks';
const PLAY_SIG = '38918a453d07199354f8b19af05ec6562ced5788';
const MAX_TEXT = 4096;
const TIMEOUT_MS = 20000;

export const storeKey = (sub) => `gtt:${sub}`;

const json = (status, body) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' },
  });

/** The form an Android device posts to exchange the browser's temporary token for a master token. */
export function exchangeForm(email, token, deviceId) {
  return {
    accountType: 'HOSTED_OR_GOOGLE',
    Email: email,
    has_permission: 1,
    add_account: 1,
    ACCESS_TOKEN: 1,
    Token: token,
    service: 'ac2dm',
    source: 'android',
    androidId: deviceId,
    device_country: 'us',
    operatorCountry: 'us',
    lang: 'en',
    sdk_version: 17,
    google_play_services_version: 240913000,
    client_sig: PLAY_SIG,
    callerSig: PLAY_SIG,
    droidguard_results: 'dummy123',
  };
}

/** The form for an access token as the Google Tasks app. */
export function accessForm(email, master, deviceId) {
  return {
    accountType: 'HOSTED_OR_GOOGLE',
    Email: email,
    has_permission: 1,
    EncryptedPasswd: master,
    service: TASKS_SCOPE,
    source: 'android',
    androidId: deviceId,
    app: TASKS_APP,
    client_sig: TASKS_CERT,
    device_country: 'us',
    operatorCountry: 'us',
    lang: 'en',
    sdk_version: 24,
    google_play_services_version: 240913000,
  };
}

/** Google's `key=value` lines. */
export function parseAuthText(text) {
  const out = {};
  for (const line of String(text || '').split('\n')) {
    const at = line.indexOf('=');
    if (at > 0) out[line.slice(0, at)] = line.slice(at + 1).trim();
  }
  return out;
}

const formBody = (form) => new URLSearchParams(Object.entries(form).map(([k, v]) => [k, String(v)])).toString();

/** Joins a chunked HTTP/1.1 body. */
export function dechunk(text) {
  let out = '';
  let rest = text;
  for (;;) {
    const lineEnd = rest.indexOf('\r\n');
    if (lineEnd < 0) return out;
    const size = parseInt(rest.slice(0, lineEnd), 16);
    if (!Number.isFinite(size) || size <= 0) return out;
    out += rest.slice(lineEnd + 2, lineEnd + 2 + size);
    rest = rest.slice(lineEnd + 2 + size + 2);
  }
}

/** Status and body of a raw HTTP/1.1 answer. */
export function parseHttp(raw) {
  const split = raw.indexOf('\r\n\r\n');
  const head = split < 0 ? raw : raw.slice(0, split);
  const body = split < 0 ? '' : raw.slice(split + 4);
  const status = Number((/^HTTP\/1\.[01] (\d{3})/.exec(head) || [])[1]) || 0;
  return { status, text: /\r\ntransfer-encoding:\s*chunked/i.test(head) ? dechunk(body) : body };
}

/**
 * POST to Google's Android sign-in over a plain TLS socket. Google refuses this endpoint when the
 * client offers ALPN, which fetch() always does, so the request is written by hand (HTTP/1.1).
 */
async function socketPost(form) {
  const { connect } = await import('cloudflare:sockets');
  const socket = connect({ hostname: AUTH_HOST, port: 443 }, { secureTransport: 'on' });
  const body = new TextEncoder().encode(formBody(form));
  const head =
    `POST /auth HTTP/1.1\r\nHost: ${AUTH_HOST}\r\nUser-Agent: GoogleAuth/1.4\r\n` +
    'Content-Type: application/x-www-form-urlencoded\r\nAccept-Encoding: identity\r\nAccept: */*\r\n' +
    `Content-Length: ${body.length}\r\nConnection: close\r\n\r\n`;
  const writer = socket.writable.getWriter();
  await writer.write(new TextEncoder().encode(head));
  await writer.write(body);
  writer.releaseLock();
  const reader = socket.readable.getReader();
  const decoder = new TextDecoder();
  let raw = '';
  const deadline = Date.now() + TIMEOUT_MS;
  try {
    for (;;) {
      const left = deadline - Date.now();
      if (left <= 0) throw new Error('timeout');
      const { value, done } = await Promise.race([reader.read(), new Promise((_, no) => setTimeout(() => no(new Error('timeout')), left))]);
      if (done) break;
      raw += decoder.decode(value, { stream: true });
      if (raw.length > 256 * 1024) break;
    }
  } finally {
    Promise.resolve(socket.close()).catch(() => {});
  }
  return parseHttp(raw + decoder.decode());
}

/** The same POST through fetch(), tried when the socket can't be opened. */
async function fetchPost(form, fetchImpl) {
  const response = await fetchImpl(`https://${AUTH_HOST}/auth`, {
    method: 'POST',
    headers: { 'User-Agent': 'GoogleAuth/1.4', 'Content-Type': 'application/x-www-form-urlencoded', 'Accept-Encoding': 'identity' },
    body: formBody(form),
  });
  return { status: response.status, text: await response.text() };
}

/** One call to Google's Android sign-in: {status, fields, via}; throws when it can't be reached. */
export async function androidAuth(form, { fetchImpl, socketImpl = socketPost }) {
  let via = 'socket';
  let answer;
  try {
    answer = await socketImpl(form);
    if (!answer.status) throw new Error('no answer');
  } catch {
    via = 'fetch';
    answer = await fetchPost(form, fetchImpl);
  }
  return { status: answer.status, fields: parseAuthText(answer.text), via };
}

// The read request of the Google Tasks app: every list and task.
export const SYNC_READ_BODY = [
  [
    [
      [null, []],
      [[]],
      [null, null, []],
      [null, null, null, []],
      [null, null, null, null, null, []],
      [null, null, null, null, [null, null, [null, 1, null, 1, 1, 1]]],
      [null, null, null, null, [null, null, [1, null, null, 1, 1, 1]]],
    ],
    [],
  ],
];

const slot = (value, index) => (Array.isArray(value) && value.length > index ? value[index] : undefined);
const pad = (n) => String(n).padStart(2, '0');

/** A short fingerprint of a string: equal strings give equal fingerprints, the text stays out. */
function fingerprint(value) {
  let h = 0x811c9dc5;
  for (let i = 0; i < value.length; i += 1) h = Math.imul(h ^ value.charCodeAt(i), 0x01000193) >>> 0;
  return `#${h.toString(16).padStart(8, '0').slice(0, 6)}`;
}

/** A record's layout for the test, with every string replaced by its fingerprint. */
export function skeleton(value, depth = 0) {
  if (typeof value === 'string') return fingerprint(value);
  if (!Array.isArray(value)) return value === undefined ? null : value;
  if (depth > 6) return '…';
  return value.slice(0, 30).map((v) => skeleton(v, depth + 1));
}
const MAX_SAMPLES = 4;

/** The id the Tasks API uses for an id of the sync service (base64url, no padding). */
export function publicId(value) {
  const bytes = new TextEncoder().encode(value);
  return btoa(String.fromCharCode(...bytes)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

/** A schedule slot: {date, time, tz, at} or null for none; time is null for a whole day. */
export function decodeSchedule(value) {
  const s = slot(value, 0);
  if (!Array.isArray(s)) return null;
  const day = slot(s, 1);
  if (!Array.isArray(day) || day.length < 3) return null;
  const clock = slot(s, 2);
  let time = null;
  if (Array.isArray(clock)) time = `${pad(clock[0] || 0)}:${pad(clock[1] || 0)}`;
  const at = Number(slot(slot(s, 5), 0));
  return {
    date: `${day[0]}-${pad(day[1])}-${pad(day[2])}`,
    time,
    tz: typeof slot(s, 3) === 'string' ? s[3] : null,
    at: Number.isFinite(at) ? at : null,
  };
}

/** The tasks and lists in a Sync answer, by the ids the Tasks API uses. */
export function decodeSync(raw) {
  let data = raw;
  if (typeof data === 'string') {
    let text = data.trim();
    if (text.startsWith(")]}'")) text = text.slice(text.indexOf('\n') + 1);
    data = JSON.parse(text);
  }
  if (!Array.isArray(data) || !Array.isArray(data[0])) throw new Error('format');
  const tasks = {};
  // For the test: the layout of a few repeating tasks, to find what ties occurrences to a series.
  const samples = [];
  // Both forms of each list id, for the account check; `raws` counts the lists.
  const lists = new Set();
  const raws = new Set();
  for (const wrapper of data[0]) {
    if (!Array.isArray(wrapper)) continue;
    for (const record of wrapper) {
      const id = slot(record, 0);
      const details = slot(record, 1);
      if (typeof id !== 'string' || !id || !Array.isArray(details)) continue;
      if (typeof slot(details, 0) === 'string') {
        lists.add(publicId(id)).add(id);
        raws.add(id);
        continue;
      }
      if (![undefined, null, 0, 1].includes(slot(details, 0))) continue;
      const list = slot(record, 3);
      if (typeof list === 'string') {
        lists.add(publicId(list)).add(list);
        raws.add(list);
      }
      const schedule = decodeSchedule(slot(record, 8));
      const dayParts = slot(details, 3);
      const rule = slot(details, 9);
      // The Tasks API names a task either by this private id or by its base64url form (both are
      // seen; HA-GTasks tries both), so the answer keeps both: the key and `raw`.
      if (rule && samples.length < MAX_SAMPLES) samples.push(skeleton(record));
      const title = slot(details, 1);
      tasks[publicId(id)] = {
        raw: id,
        title: typeof title === 'string' ? title.slice(0, 200) : null,
        list: typeof list === 'string' ? publicId(list) : null,
        date: schedule ? schedule.date : Array.isArray(dayParts) && dayParts.length >= 3 ? `${dayParts[0]}-${pad(dayParts[1])}-${pad(dayParts[2])}` : null,
        time: schedule ? schedule.time : null,
        tz: schedule ? schedule.tz : null,
        at: schedule ? schedule.at : null,
        done: slot(details, 0) === 1,
        recurring: !!rule,
        // The raw repeat field, for the test: does it hold the rule itself?
        rule: rule && typeof rule === 'object' ? JSON.stringify(rule).slice(0, 500) : null,
      };
    }
  }
  return { tasks, lists, listCount: raws.size, samples };
}

const randomHex = (bytes) => Array.from(crypto.getRandomValues(new Uint8Array(bytes)), (b) => b.toString(16).padStart(2, '0')).join('');

/** In this worker instance: access tokens per Google account, so not every read signs in again. */
const accessCache = new Map();

async function accessToken(sub, saved, deps, now) {
  const hit = accessCache.get(sub);
  if (hit && hit.until > now) return { token: hit.token };
  const r = await androidAuth(accessForm(saved.email, saved.master, saved.device), deps);
  if (r.status !== 200 || !r.fields.Auth) return { error: r.fields.Error || `HTTP ${r.status}`, status: r.status, via: r.via };
  const expiry = Number(r.fields.Expiry) * 1000;
  const until = Math.min(now + 30 * 60 * 1000, Number.isFinite(expiry) ? expiry - 60 * 1000 : now + 30 * 60 * 1000);
  if (accessCache.size > 100) accessCache.clear();
  accessCache.set(sub, { token: r.fields.Auth, until });
  return { token: r.fields.Auth };
}

async function readSync(token, fetchImpl) {
  const response = await fetchImpl(SYNC_URL, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json+protobuf' },
    body: JSON.stringify(SYNC_READ_BODY),
  });
  if (!response.ok) return { status: response.status };
  return { status: 200, data: decodeSync(await response.text()) };
}

/** The ids of the caller's own task lists, read with the Tasks API and their main Google token. */
async function ownLists(request, fetchImpl) {
  const response = await fetchImpl(LISTS_URL, { headers: { Authorization: request.headers.get('Authorization') } });
  if (!response.ok) return null;
  const body = await response.json().catch(() => ({}));
  return (body.items || []).map((l) => l.id).filter((id) => typeof id === 'string');
}

async function readJson(request) {
  try {
    const body = await request.json();
    return body && typeof body === 'object' ? body : {};
  } catch {
    return {};
  }
}

const text = (v) => (typeof v === 'string' && v.trim() && v.length <= MAX_TEXT ? v.trim() : null);

export async function handleGtaskTimes(request, env, fetchImpl = fetch, { socketImpl, now = Date.now() } = {}) {
  const url = new URL(request.url);
  const path = url.pathname.replace(/^\/gtasktimes\//, '');
  const route = `${request.method} ${path}`;
  if (!['POST connect', 'DELETE connect', 'GET tasks'].includes(route)) return json(404, { error: 'not_found' });
  if (!env.SYNC || !env.STATE_SECRET) return json(503, { error: 'not_configured' });
  const sub = await googleUser(request, env, fetchImpl);
  if (!sub) return json(401, { error: 'unauthorized' });
  const deps = { fetchImpl, ...(socketImpl ? { socketImpl } : {}) };
  const key = storeKey(sub);

  if (route === 'DELETE connect') {
    await env.SYNC.delete(key);
    accessCache.delete(sub);
    return json(200, {});
  }

  if (route === 'POST connect') {
    const body = await readJson(request);
    const email = text(body.email);
    const token = text(body.token);
    if (!email || !/^[^\s@]+@[^\s@]+$/.test(email) || !token) return json(400, { error: 'invalid_request' });
    const device = randomHex(8);
    let r;
    try {
      r = await androidAuth(exchangeForm(email, token, device), deps);
    } catch {
      return json(502, { error: 'unreachable' });
    }
    const master = r.fields.Token;
    if (r.status !== 200 || !master) return json(422, { error: 'refused', google: r.fields.Error || `HTTP ${r.status}`, via: r.via });
    const saved = { email, master, device };
    accessCache.delete(sub);
    let access;
    try {
      access = await accessToken(sub, saved, deps, now);
    } catch {
      return json(502, { error: 'unreachable' });
    }
    if (!access.token) return json(422, { error: 'refused', google: access.error, via: access.via, step: 'access' });
    const read = await readSync(access.token, fetchImpl).catch(() => ({ status: 0 }));
    if (read.status !== 200) return json(422, { error: 'refused', google: `Sync HTTP ${read.status}`, step: 'sync' });
    // The pasted sign-in must be a Google account whose task lists Planner uses: the lists the app
    // sends (its Google Tasks sources, of any Google account), else the main account's own lists.
    const sent = Array.isArray(body.lists) ? body.lists.filter((id) => typeof id === 'string' && id && id.length <= 200).slice(0, 200) : [];
    const mine = sent.length ? sent : await ownLists(request, fetchImpl);
    if (mine && mine.length && !mine.some((id) => read.data.lists.has(id))) {
      accessCache.delete(sub);
      return json(403, { error: 'other_account' });
    }
    await env.SYNC.put(key, await seal(JSON.stringify(saved), env.STATE_SECRET));
    const all = Object.values(read.data.tasks);
    return json(200, { lists: read.data.listCount, tasks: all.length, timed: all.filter((x) => x.time).length });
  }

  // GET tasks
  const sealed = await env.SYNC.get(key);
  const plain = sealed ? await unseal(sealed, env.STATE_SECRET) : null;
  if (!plain) return json(200, { connected: false });
  const saved = JSON.parse(plain);
  let access;
  try {
    access = await accessToken(sub, saved, deps, now);
  } catch {
    return json(502, { error: 'unreachable' });
  }
  if (!access.token) {
    // A master token Google no longer accepts stays useless: forget it so the app asks again.
    if (access.error === 'BadAuthentication') {
      await env.SYNC.delete(key);
      return json(410, { error: 'expired' });
    }
    return json(502, { error: 'refused', google: access.error, via: access.via });
  }
  let read = await readSync(access.token, fetchImpl).catch(() => ({ status: 0 }));
  if (read.status === 401) {
    accessCache.delete(sub);
    const again = await accessToken(sub, saved, deps, now).catch(() => ({}));
    if (again.token) read = await readSync(again.token, fetchImpl).catch(() => ({ status: 0 }));
  }
  if (read.status !== 200) return json(502, { error: 'refused', google: `Sync HTTP ${read.status}` });
  return json(200, { connected: true, email: saved.email, tasks: read.data.tasks, samples: read.data.samples });
}
