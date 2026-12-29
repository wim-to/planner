// Google Tasks times, an advanced option that is off until the user connects it (Wim, 2026-12-04). The Google
// Tasks API keeps only a task's day; the Google Tasks app keeps the time too, in Google's internal
// sync service. This module reads that service the way the Android app does, so Planner can show the
// real time. It is undocumented and against Google's terms, and Wim chose to try it knowing that
// (docs/decisions.md). It reads, and writes only a task's day and time (PUT time), its deadline (PUT
// deadline) and whether one occurrence of a repeating task is done (PUT done).
//
// One connection per Google account (Wim, 2026-12-06): each account's Settings page connects its own.
//
//   POST   /gtasktimes/connect  {email, token, lists?}  token: the temporary `oauth_token` cookie from
//                               accounts.google.com/EmbeddedSetup. Exchanged once for an Android
//                               master token, checked against `lists` (the Tasks API ids of that
//                               Google account's lists; without them the main account's own lists)
//                               and stored sealed, replacing an earlier sign-in of the same account.
//                               -> 200 {email, lists, tasks, timed}
//                               | 400 invalid_request | 403 other_account | 409 too_many
//                               | 422 {error: 'refused', google, via} | 502 unreachable
//   GET    /gtasktimes/tasks    -> 200 {connected: false} | {connected: true, email: the first account,
//                               accounts: [{email, expired?, error?, google?}], tasks: {<task id as
//                               the Tasks API names it>: {list, date, time, tz, at, done, recurring,
//                               raw: the private id, which the Tasks API may use instead,
//                               title, series: the repeat series, shared by its occurrences,
//                               email: the Google account}}}
//                               | 410 when Google accepts none of the sign-ins any more. A sign-in
//                               Google no longer accepts is removed (`expired` once in `accounts`).
//   PUT    /gtasktimes/time     {id, date, time, tz, email?}  sets a task's day and time in Google
//                               Tasks (time null: a whole day; date null: none), then reads it back.
//                               The task is looked up in every connected account, `email` first.
//                               -> 200 {id, date, time, tz} | 404 not_found | 409 recurring (a
//                               repeating task's schedule is left alone) | 409 not_connected
//                               | 502 unknown_outcome (Google's answer didn't show the change)
//   PUT    /gtasktimes/deadline {id, date, tz, email?}  the same for the deadline (a day).
//   PUT    /gtasktimes/done     {id, done, email?, version?}  ticks one occurrence of a repeating task off
//                               (the Tasks API leaves future ones out), or opens it again (done false,
//                               with the `version` the tick answered: Google may no longer list it).
//                               Then reads back: the occurrence, and that the later ones are untouched.
//                               -> 200 {id, done, version} | 404 not_found | 409 not_recurring
//                               | 409 no_version | 502 unknown_outcome | 502 series_changed (written,
//                               but another occurrence of the series is gone, done or moved)
//   DELETE /gtasktimes/connect?email=…  -> 200 {}: forget that account (without `email`: all of them)
//
// Auth is the caller's main Google access token, as /sync. Stored in the account's writer (writerclient.js) under
// `gtt:<googleSub>` as `{accounts: [{email, master, device}]}` (the first version: one account
// itself), sealed like the other sign-ins (tokens.js). The master tokens never leave the
// server. The protocol follows github.com/CU-Jon/HA-GTasks (Apache-2.0): the master token gives an
// access token as the app com.google.android.apps.tasks, which reads TasksApiService/Sync.

import { googleUser } from './sync.js';
import { seal, unseal } from './tokens.js';
import { accountKv } from './writerclient.js';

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

const isDay = (v) =>
  Array.isArray(v) && v.length === 3 && Number.isInteger(v[0]) && v[0] >= 2000 && v[0] <= 2200 && Number.isInteger(v[1]) && v[1] >= 1 && v[1] <= 12 && Number.isInteger(v[2]) && v[2] >= 1 && v[2] <= 31;

/**
 * A task's deadline (Google Tasks' own field next to the date, a day without a time; Wim,
 * 2026-12-05), or null. It is details[18], shaped like a schedule without a clock:
 * [null, [year, month, day], null, timeZone, null, [epochSecond]] (seen in Google's own answer,
 * 2026-12-06). A repeating task has none (Google refuses a deadline on it).
 */
export function findDeadline(record) {
  const day = slot(slot(slot(record, 1), 18), 1);
  return isDay(day) ? `${day[0]}-${pad(day[1])}-${pad(day[2])}` : null;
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
  // For writing (never answered): each task's record version, by the private id.
  const versions = {};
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
      const title = slot(details, 1);
      const version = slot(slot(record, 7), 1);
      if (version !== undefined && version !== null && Number.isFinite(Number(version))) versions[id] = Number(version);
      tasks[publicId(id)] = {
        raw: id,
        title: typeof title === 'string' ? title.slice(0, 200) : null,
        list: typeof list === 'string' ? publicId(list) : null,
        date: schedule ? schedule.date : Array.isArray(dayParts) && dayParts.length >= 3 ? `${dayParts[0]}-${pad(dayParts[1])}-${pad(dayParts[2])}` : null,
        time: schedule ? schedule.time : null,
        tz: schedule ? schedule.tz : null,
        at: schedule ? schedule.at : null,
        done: slot(details, 0) === 1,
        deadline: findDeadline(record),
        recurring: !!rule,
        // details[9] is the id of the repeat series (Wim's data, 2026-12-04): every future
        // occurrence is its own task carrying it. The rule itself isn't in the data.
        series: typeof rule === 'string' ? rule : null,
      };
    }
  }
  const cursor = slot(slot(data, 2), 0);
  return { tasks, lists, listCount: raws.size, versions, cursor: Array.isArray(cursor) && cursor.length ? cursor : null };
}

/** The task in a decoded Sync answer for an id in either form: [publicKey, task] or null. */
export function findTask(data, id) {
  if (!id) return null;
  if (data.tasks[id]) return [id, data.tasks[id]];
  const key = publicId(id);
  return data.tasks[key] ? [key, data.tasks[key]] : null;
}

/** Minutes east of UTC of `tz` at the instant `ms`. */
function zoneOffset(ms, tz) {
  const parts = Object.fromEntries(
    new Intl.DateTimeFormat('en-US', { timeZone: tz, hourCycle: 'h23', year: 'numeric', month: 'numeric', day: 'numeric', hour: 'numeric', minute: 'numeric', second: 'numeric' })
      .formatToParts(new Date(ms))
      .filter((x) => x.type !== 'literal')
      .map((x) => [x.type, Number(x.value)]),
  );
  return (Date.UTC(parts.year, parts.month - 1, parts.day, parts.hour, parts.minute, parts.second) - ms) / 60000;
}

/** The epoch second of a wall-clock day and time (midnight without one) in `tz`, or null. */
export function epochOf(date, time, tz) {
  const d = /^(\d{4})-(\d{2})-(\d{2})$/.exec(date || '');
  const t = time == null ? [0, 0] : /^(\d{2}):(\d{2})$/.exec(time)?.slice(1).map(Number);
  if (!d || !t) return null;
  const wall = Date.UTC(Number(d[1]), Number(d[2]) - 1, Number(d[3]), t[0], t[1]);
  // A day or time that doesn't exist (30 February, 25:99) would come out as another one.
  if (new Date(wall).toISOString().slice(0, 16) !== `${date}T${time == null ? '00:00' : time}`) return null;
  try {
    let at = wall - zoneOffset(wall, tz) * 60000;
    at = wall - zoneOffset(at, tz) * 60000;
    // A time that doesn't exist on that day (the clock jumps over it) is refused.
    if (at + zoneOffset(at, tz) * 60000 !== wall) return null;
    return Math.round(at / 1000);
  } catch {
    return null;
  }
}

const recordId = () => btoa(String.fromCharCode(...crypto.getRandomValues(new Uint8Array(12)))).replace(/\+/g, '-').replace(/\//g, '_');

/**
 * The Sync write that sets (or, with `schedule` null, clears) a task's day and time, as the Google
 * Tasks app sends it (HA-GTasks, build_schedule_mutation). `schedule`: {date, time|null, tz, at}.
 */
export function scheduleMutation({ cursor, rawId, version, schedule, nowMs, makeId = recordId }) {
  const modified = [Math.floor(nowMs / 1000), (nowMs % 1000) * 1000000];
  const records = [0, 1].map((index) => {
    const record = new Array(28).fill(null);
    record[0] = makeId();
    record[1] = 3;
    record[2] = rawId;
    record[3] = index === 0 ? [1] : [1, 1];
    record[9] = [...modified];
    record[25] = 1;
    record[26] = index === 0 ? null : 1;
    record[27] = index === 0 ? [null, version] : [1];
    return record;
  });
  let wire = null;
  if (schedule) {
    const [y, m, d] = schedule.date.split('-').map(Number);
    let clock = null;
    if (schedule.time) {
      clock = schedule.time.split(':').map(Number);
      // Google writes noon as [12]: trailing zeros are left out, midnight stays [0].
      while (clock.length > 1 && clock[clock.length - 1] === 0) clock.pop();
    }
    wire = [null, [y, m, d], clock, schedule.tz, null, [schedule.at]];
  }
  records[0][6] = [[null, [4]], schedule ? [null, null, null, schedule.date.split('-').map(Number)] : []];
  records[1][11] = [[null, [1]], wire ? [wire] : []];
  return [[null, [cursor || [...modified], null, [[records, []]]]], null, null, null, null, []];
}

/**
 * The Sync write that sets (or, with `date` null, clears) a task's deadline, as Google's own Tasks
 * web app does it (seen 2026-12-06): one record changing details[18] (field 19), a day at midnight
 * in `tz`, other fields untouched.
 */
export function deadlineMutation({ cursor, rawId, version, date, tz, at, nowMs, makeId = recordId }) {
  const modified = [Math.floor(nowMs / 1000), (nowMs % 1000) * 1000000];
  const record = new Array(28).fill(null);
  record[0] = makeId();
  record[1] = 3;
  record[2] = rawId;
  record[3] = [1];
  record[9] = [...modified];
  record[25] = 1;
  record[27] = [null, version];
  let details = [];
  if (date) {
    details = new Array(19).fill(null);
    details[18] = [null, date.split('-').map(Number), null, tz, null, [at]];
  }
  record[6] = [[null, [19]], details];
  return [[null, [cursor || [...modified], null, [[[record], []]]]], null, null, null, null, []];
}

/**
 * The Sync write that ticks a task off (or opens it again): one record changing details[0] (field 1,
 * 1 = done), shaped as `deadlineMutation`. Nothing else of the task, and nothing of its series, is named.
 */
export function doneMutation({ cursor, rawId, version, done, nowMs, makeId = recordId }) {
  const modified = [Math.floor(nowMs / 1000), (nowMs % 1000) * 1000000];
  const record = new Array(28).fill(null);
  record[0] = makeId();
  record[1] = 3;
  record[2] = rawId;
  record[3] = [1];
  record[6] = [[null, [1]], done ? [1] : []];
  record[9] = [...modified];
  record[25] = 1;
  record[27] = [null, version];
  return [[null, [cursor || [...modified], null, [[[record], []]]]], null, null, null, null, []];
}

/**
 * Whether the open occurrences of `task`'s series after its own day are in `after` as they were in
 * `before`: open, on the same day and time. (An earlier one can go by itself.)
 */
export function seriesIntact(before, after, publicKey) {
  const task = before[publicKey];
  return Object.entries(before)
    .filter(([id, t]) => id !== publicKey && t.series === task.series && t.list === task.list && !t.done && (t.date || '') > (task.date || ''))
    .every(([id, t]) => after[id] && !after[id].done && after[id].date === t.date && after[id].time === t.time);
}

const randomHex = (bytes) => Array.from(crypto.getRandomValues(new Uint8Array(bytes)), (b) => b.toString(16).padStart(2, '0')).join('');

/** In this worker instance: access tokens per Tasks account, so not every read signs in again. */
const accessCache = new Map();
const cacheKey = (sub, email) => `${sub}\u0000${String(email).toLowerCase()}`;

async function accessToken(sub, saved, deps, now) {
  const key = cacheKey(sub, saved.email);
  const hit = accessCache.get(key);
  if (hit && hit.until > now) return { token: hit.token };
  const r = await androidAuth(accessForm(saved.email, saved.master, saved.device), deps);
  if (r.status !== 200 || !r.fields.Auth) return { error: r.fields.Error || `HTTP ${r.status}`, status: r.status, via: r.via };
  const expiry = Number(r.fields.Expiry) * 1000;
  const until = Math.min(now + 30 * 60 * 1000, Number.isFinite(expiry) ? expiry - 60 * 1000 : now + 30 * 60 * 1000);
  if (accessCache.size > 100) accessCache.clear();
  accessCache.set(key, { token: r.fields.Auth, until });
  return { token: r.fields.Auth };
}

/** At most this many Google accounts connected per Planner user. */
export const MAX_ACCOUNTS = 10;

/**
 * One form of a Google address: case doesn't count, and for Gmail neither do dots, a `+tag` or
 * googlemail.com (Google treats them all as the same account).
 */
export function emailKey(email) {
  const v = String(email || '').trim().toLowerCase();
  const at = v.lastIndexOf('@');
  if (at <= 0) return v;
  let local = v.slice(0, at);
  let domain = v.slice(at + 1);
  if (domain === 'gmail.com' || domain === 'googlemail.com') {
    local = local.split('+')[0].replace(/\./g, '');
    domain = 'gmail.com';
  }
  return `${local}@${domain}`;
}

const sameEmail = (a, b) => !!a && !!b && emailKey(a) === emailKey(b);

/** The text a Tasks API id encodes (base64 or base64url), or null when it isn't one. */
function decodedId(id) {
  if (!/^[A-Za-z0-9_\-+/]+=*$/.test(id)) return null;
  try {
    const bytes = Uint8Array.from(atob(id.replace(/-/g, '+').replace(/_/g, '/').replace(/=+$/, '').padEnd(Math.ceil(id.replace(/=+$/, '').length / 4) * 4, '=')), (c) => c.charCodeAt(0));
    const out = new TextDecoder('utf-8', { fatal: true }).decode(bytes);
    return /^[\x20-\x7e]+$/.test(out) ? out : null;
  } catch {
    return null;
  }
}

/** Every form a list id can take: as sent, as the Tasks API writes it, and the private id it encodes. */
export function listIdForms(id) {
  const forms = new Set([id, publicId(id)]);
  const plain = decodedId(id);
  if (plain) forms.add(plain).add(publicId(plain));
  return forms;
}

/**
 * Whether the pasted sign-in is the expected Google account: Google names the account when it
 * hands out the master token (`Email`); else (or when that name differs, as with an address Google
 * writes otherwise) one of the account's task lists must be in what the sign-in reads.
 */
export function sameAccount({ email, googleEmail, expected, read }) {
  if (googleEmail && sameEmail(googleEmail, email)) return true;
  if (!expected || !expected.length) return true;
  return expected.some((id) => [...listIdForms(id)].some((form) => read.lists.has(form)));
}

/**
 * The connected Google accounts in what is stored: `{accounts: [{email, master, device}]}`. The
 * first version stored one account by itself (`{email, master, device}`); it reads as a list of one.
 */
export function storedAccounts(plain) {
  let v;
  try {
    v = JSON.parse(plain);
  } catch {
    return [];
  }
  const list = v && Array.isArray(v.accounts) ? v.accounts : v && v.master ? [v] : [];
  return list.filter((a) => a && typeof a.email === 'string' && typeof a.master === 'string');
}

async function loadAccounts(env, key) {
  const sealed = await accountKv(env, key).get(key);
  const plain = sealed ? await unseal(sealed, env.STATE_SECRET) : null;
  return plain ? storedAccounts(plain) : [];
}

async function saveAccounts(env, key, list) {
  if (!list.length) await accountKv(env, key).delete(key);
  else await accountKv(env, key).put(key, await seal(JSON.stringify({ accounts: list.map(({ email, master, device }) => ({ email, master, device })) }), env.STATE_SECRET));
}

/**
 * A fresh read of one account's tasks: `{token, data}`, or `{expired: true}` when Google no longer
 * accepts its sign-in, or `{error, google, via}`.
 */
async function readAccount(sub, saved, deps, now, fetchImpl) {
  let access;
  try {
    access = await accessToken(sub, saved, deps, now);
  } catch {
    return { error: 'unreachable' };
  }
  if (!access.token) {
    if (access.error === 'BadAuthentication') return { expired: true };
    return { error: 'refused', google: access.error, via: access.via };
  }
  let token = access.token;
  let read = await readSync(token, fetchImpl).catch(() => ({ status: 0 }));
  if (read.status === 401) {
    accessCache.delete(cacheKey(sub, saved.email));
    const again = await accessToken(sub, saved, deps, now).catch(() => ({}));
    if (again.token) {
      token = again.token;
      read = await readSync(token, fetchImpl).catch(() => ({ status: 0 }));
    }
  }
  if (read.status !== 200) return { error: 'refused', google: `Sync HTTP ${read.status}` };
  return { token, data: read.data };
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

/** Sends a Sync write: null when Google took it, else the answer for the app. */
async function syncWrite(token, fetchImpl, mutation) {
  let wrote;
  try {
    wrote = await fetchImpl(SYNC_URL, {
      method: 'POST',
      headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json+protobuf' },
      body: JSON.stringify(mutation),
    });
  } catch {
    return json(502, { error: 'unknown_outcome' });
  }
  if (wrote.status === 429) return json(429, { error: 'rate_limited' });
  if (!wrote.ok) return json(wrote.status >= 500 ? 502 : 422, { error: wrote.status >= 500 ? 'unknown_outcome' : 'refused', google: `Sync HTTP ${wrote.status}` });
  return null;
}

/** Forgets every Google Tasks times sign-in of the account (forget.js). */
export async function forgetGtaskTimes(env, sub) {
  const key = storeKey(sub);
  for (const a of await loadAccounts(env, key)) accessCache.delete(cacheKey(sub, a.email));
  await accountKv(env, key).delete(key);
}

/** Forgets the Google Tasks times sign-in of one Google account, when that account is disconnected (tokens.js). */
export async function forgetGtaskAccount(env, sub, email) {
  const key = storeKey(sub);
  const list = await loadAccounts(env, key);
  const keep = list.filter((a) => !sameEmail(a.email, email));
  if (keep.length === list.length) return;
  accessCache.delete(cacheKey(sub, email));
  await saveAccounts(env, key, keep);
}

export async function handleGtaskTimes(request, env, fetchImpl = fetch, { socketImpl, now = Date.now() } = {}) {
  const url = new URL(request.url);
  const path = url.pathname.replace(/^\/gtasktimes\//, '');
  const route = `${request.method} ${path}`;
  if (!['POST connect', 'DELETE connect', 'GET tasks', 'PUT time', 'PUT deadline', 'PUT done'].includes(route)) return json(404, { error: 'not_found' });
  if (!env.SYNC || !env.STATE_SECRET) return json(503, { error: 'not_configured' });
  const sub = await googleUser(request, env, fetchImpl);
  if (!sub) return json(401, { error: 'unauthorized' });
  const deps = { fetchImpl, ...(socketImpl ? { socketImpl } : {}) };
  const key = storeKey(sub);

  if (route === 'DELETE connect') {
    // ?email=…: that Google account only. Without it (apps before 2026-12-06): every one.
    const email = text(url.searchParams.get('email') || '');
    const list = await loadAccounts(env, key);
    const keep = email ? list.filter((a) => !sameEmail(a.email, email)) : [];
    for (const a of list) if (!keep.includes(a)) accessCache.delete(cacheKey(sub, a.email));
    await saveAccounts(env, key, keep);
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
    accessCache.delete(cacheKey(sub, email));
    let access;
    try {
      access = await accessToken(sub, saved, deps, now);
    } catch {
      return json(502, { error: 'unreachable' });
    }
    if (!access.token) return json(422, { error: 'refused', google: access.error, via: access.via, step: 'access' });
    const read = await readSync(access.token, fetchImpl).catch(() => ({ status: 0 }));
    if (read.status !== 200) return json(422, { error: 'refused', google: `Sync HTTP ${read.status}`, step: 'sync' });
    // The pasted sign-in must be the Google account of the page it was pasted on: the address
    // Google names for it, or else that account's task lists the app sends (its own lists, or
    // Planner's Google Tasks sources; without them the main account's own lists). Checking the
    // lists alone refused the right account (Wim, 2026-12-06): Google's sync service can name a
    // list otherwise than the Tasks API does.
    const sent = Array.isArray(body.lists) ? body.lists.filter((id) => typeof id === 'string' && id && id.length <= 200).slice(0, 200) : [];
    const mine = sent.length ? sent : await ownLists(request, fetchImpl);
    if (!sameAccount({ email, googleEmail: text(r.fields.Email), expected: mine, read: read.data })) {
      accessCache.delete(cacheKey(sub, email));
      return json(403, { error: 'other_account' });
    }
    // One connection per Google account: the same account again replaces its sign-in.
    const list = (await loadAccounts(env, key)).filter((a) => !sameEmail(a.email, email));
    if (list.length >= MAX_ACCOUNTS) return json(409, { error: 'too_many' });
    await saveAccounts(env, key, [...list, saved]);
    const all = Object.values(read.data.tasks);
    return json(200, { email, lists: read.data.listCount, tasks: all.length, timed: all.filter((x) => x.time).length });
  }

  const list = await loadAccounts(env, key);
  if (!list.length) return route === 'GET tasks' ? json(200, { connected: false }) : json(409, { error: 'not_connected' });

  if (route === 'GET tasks') {
    const reads = await Promise.all(list.map((a) => readAccount(sub, a, deps, now, fetchImpl)));
    // A master token Google no longer accepts stays useless: forget it so the app asks again.
    const expired = list.filter((a, i) => reads[i].expired);
    // Read again: an account may have been connected (or this one again) while Google answered.
    if (expired.length) await saveAccounts(env, key, (await loadAccounts(env, key)).filter((a) => !expired.some((x) => sameEmail(x.email, a.email) && x.master === a.master)));
    const ok = list.map((a, i) => [a, reads[i]]).filter(([, r]) => r.data);
    if (!ok.length) {
      if (expired.length === list.length) return json(410, { error: 'expired', expired: expired.map((a) => a.email) });
      const r = reads.find((x) => x.error);
      return json(502, { error: r.error, google: r.google, via: r.via });
    }
    const tasks = {};
    for (const [a, r] of ok) for (const [id, task] of Object.entries(r.data.tasks)) if (!tasks[id]) tasks[id] = { ...task, email: a.email };
    const accounts = list.map((a, i) => ({
      email: a.email,
      ...(reads[i].expired ? { expired: true } : {}),
      ...(reads[i].error ? { error: reads[i].error, ...(reads[i].google ? { google: reads[i].google } : {}) } : {}),
    }));
    return json(200, { connected: true, email: ok[0][0].email, accounts, tasks });
  }

  // PUT time, PUT deadline, PUT done: find the task in a fresh read of the account that has it (the one the
  // app names first, `email`).
  const body = await readJson(request);
  const id = text(body.id);
  if (route === 'PUT done' && (!id || typeof body.done !== 'boolean')) return json(400, { error: 'invalid_request' });
  const order = [...list].sort((a, b) => Number(sameEmail(b.email, body.email)) - Number(sameEmail(a.email, body.email)));
  let hit = null;
  let failed = null;
  for (const a of order) {
    const r = await readAccount(sub, a, deps, now, fetchImpl);
    if (!r.data) {
      failed = failed || r;
      continue;
    }
    const found = findTask(r.data, id);
    if (found) {
      hit = { ...r, found };
      break;
    }
  }
  if (!hit && !failed && route === 'PUT done' && !body.done && Number.isFinite(body.version)) return reopenUnlisted({ sub, order, id, body, deps, now, fetchImpl });
  if (!hit) {
    if (failed && failed.expired) return json(410, { error: 'expired' });
    if (failed) return json(502, { error: failed.error, google: failed.google, via: failed.via });
    return json(404, { error: 'not_found' });
  }
  const { token, data, found } = hit;
  const [publicKey, task] = found;
  if (route === 'PUT done') {
    // A single task goes through the Tasks API; only an occurrence of a series needs this.
    if (!task.series) return json(409, { error: 'not_recurring' });
    const version = data.versions[task.raw];
    if (version === undefined) return json(409, { error: 'no_version' });
    if (task.done === body.done) return json(200, { id: publicKey, done: task.done, version });
    const wrote = await syncWrite(token, fetchImpl, doneMutation({ cursor: data.cursor, rawId: task.raw, version, done: body.done, nowMs: now }));
    if (wrote) return wrote;
    const after = await readSync(token, fetchImpl).catch(() => ({ status: 0 }));
    if (after.status !== 200) return json(502, { error: 'unknown_outcome' });
    const back = after.data.tasks[publicKey];
    // Google can leave a completed task out of the answer: gone counts as done, never as open.
    if (back ? back.done !== body.done : !body.done) return json(502, { error: 'unknown_outcome' });
    if (!seriesIntact(data.tasks, after.data.tasks, publicKey)) return json(502, { error: 'series_changed' });
    return json(200, { id: publicKey, done: body.done, version: after.data.versions[task.raw] ?? version });
  }
  // Like HA-GTasks: a repeating task's schedule is left alone (the app keeps its own time).
  if (task.recurring) return json(409, { error: 'recurring' });
  const version = data.versions[task.raw];
  if (version === undefined) return json(409, { error: 'no_version' });
  if (route === 'PUT deadline') {
    // PUT deadline {id, date, tz}: a day (Google keeps no time for a deadline); no `date` clears it.
    // Google refuses a deadline on a repeating task (above).
    let date = null;
    const tz = text(body.tz) || task.tz || 'UTC';
    let at = null;
    if (body.date != null) {
      date = text(body.date);
      at = epochOf(date, null, tz);
      if (at === null) return json(400, { error: 'invalid_request' });
    }
    const wrote = await syncWrite(token, fetchImpl, deadlineMutation({ cursor: data.cursor, rawId: task.raw, version, date, tz, at, nowMs: now }));
    if (wrote) return wrote;
    const after = await readSync(token, fetchImpl).catch(() => ({ status: 0 }));
    const back = after.status === 200 ? after.data.tasks[publicKey] : null;
    if (!back || (back.deadline || null) !== date) return json(502, { error: 'unknown_outcome' });
    return json(200, { id: publicKey, deadline: back.deadline });
  }
  let schedule = null;
  if (body.date != null) {
    const date = text(body.date);
    const time = body.time == null ? null : text(body.time);
    const tz = text(body.tz) || task.tz || 'UTC';
    const at = epochOf(date, time, tz);
    if (at === null) return json(400, { error: 'invalid_request' });
    schedule = { date, time, tz, at };
  }
  const mutation = scheduleMutation({ cursor: data.cursor, rawId: task.raw, version, schedule, nowMs: now });
  const wrote = await syncWrite(token, fetchImpl, mutation);
  if (wrote) return wrote;
  // Read again: only what Google now holds counts.
  const after = await readSync(token, fetchImpl).catch(() => ({ status: 0 }));
  const now2 = after.status === 200 ? after.data.tasks[publicKey] : null;
  const want = schedule ? [schedule.date, schedule.time] : [null, null];
  if (!now2 || [now2.date, now2.time].join() !== want.join()) return json(502, { error: 'unknown_outcome' });
  return json(200, { id: publicKey, date: now2.date, time: now2.time, tz: now2.tz });
}

/**
 * Opens a ticked-off occurrence again that Google no longer lists, with the version its tick
 * answered; only a read that shows it open counts. Only in the account the app names.
 */
async function reopenUnlisted({ sub, order, id, body, deps, now, fetchImpl }) {
  const account = order.find((a) => sameEmail(a.email, body.email)) || (order.length === 1 ? order[0] : null);
  const rawId = decodedId(id);
  if (!account || !rawId) return json(404, { error: 'not_found' });
  const r = await readAccount(sub, account, deps, now, fetchImpl);
  if (!r.data) return json(502, { error: r.error || 'unreachable' });
  const wrote = await syncWrite(r.token, fetchImpl, doneMutation({ cursor: r.data.cursor, rawId, version: body.version, done: false, nowMs: now }));
  if (wrote) return wrote;
  const after = await readSync(r.token, fetchImpl).catch(() => ({ status: 0 }));
  const found = after.status === 200 ? findTask(after.data, id) : null;
  if (!found || found[1].done) return json(502, { error: 'unknown_outcome' });
  return json(200, { id: found[0], done: false, version: after.data.versions[found[1].raw] ?? body.version });
}
