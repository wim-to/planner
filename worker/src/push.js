// Timer notifications on the phone: when a timer is started, changed or stopped in the Windows app
// or on the website, the phones signed in with the same Google account show, update or remove
// their running-timer notification (Android: notify/TimerPushService.kt).
//
//   PUT    /push/devices  {token}  -> {registered: true}   a phone's FCM registration token
//   DELETE /push/devices  {token}  -> {removed: true}
//   POST   /push/timer    {event: 'active', entry: {...}, previousEntryId?} | {event: 'stopped', entryId}
//                                 -> {sent: <number of phones>}
//   GET    /push/watch            -> {token, address}  what a phone puts in a Google Calendar watch
//                                 channel (events.watch), so Google tells this server about changes
//   POST   /push/calendar         Google's change notification for such a channel (no body; the
//                                 X-Goog-* headers). The account's phones get {type: 'calendar'}
//                                 and load the calendars again (Android: notify/Background.kt).
//   POST   /push/hook?s=<clickup|toggl>&t=<token>
//                                 a ClickUp webhook or Toggl webhook subscription the phone made
//                                 with the same token in its address. The phones get
//                                 {type: 'tasks'} (ClickUp) or {type: 'time'} (Toggl).
//                                 Toggl's validation ping is answered with its validation_code.
//   POST   /push/notion           an event from the webhook in Planner's Notion connection settings,
//                                 signed with NOTION_WEBHOOK_SECRET (X-Notion-Signature). The phones
//                                 of every Google account whose Notion sign-in reaches that workspace
//                                 (KV `nw:<workspaceId>`, tokens.js) get {type: 'tasks'}. Notion's
//                                 one-time verification_token is kept for NOTION_CODE_TTL_S so that
//                                 GET /push/notion can show it for pasting back into Notion.
//
// The calendar notifications carry no event details: Google only says that a watched calendar
// changed. The channel token is the Google account id with a signature (STATE_SECRET), so nothing
// is stored for it and a notification for an unknown or forged token is ignored.
//
// Like /sync, every request carries the app's Google access token (sync.js, googleUser), and the
// phones are filed under that Google account in KV (binding SYNC, key `dev:<googleSub>`). Stored:
// only each phone's FCM token and when it last registered, at most MAX_DEVICES. Timer details are
// passed on to Firebase and not kept. Without the FCM_SERVICE_ACCOUNT secret nothing is sent and
// /push/timer answers {sent: 0}. Subrequests per account (Workers Free: 50 per request): one
// tokeninfo (cached), one Google token exchange (cached, tried twice), one send per phone and at most
// MAX_RETRIES sends again: at most 14, and a Notion change reaches at most 4 accounts.

import { accessToken, readServiceAccount, sendToDevice } from './fcm.js';
import { googleUser } from './sync.js';
import { notionAccounts } from './tokens.js';

const encoder = new TextEncoder();
const WATCH_PURPOSE = 'calendar-watch:';

/** A Google account with more phones than this keeps the ones that registered most recently. */
export const MAX_DEVICES = 10;

/** Sends tried once more per account after a hiccup: while Firebase is down, more would only use up the request's subrequests. */
export const MAX_RETRIES = 1;
const MAX_FIELD = 500;
const MAX_IDS = 20;
const MAX_ID = 64;

export const devicesKey = (sub) => `dev:${sub}`;

const json = (status, body) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' },
  });

const isToken = (value) => typeof value === 'string' && value.length > 0 && value.length <= 4096 && !/\s/.test(value);
const text = (value) => (typeof value === 'string' ? value.slice(0, MAX_FIELD) : '');
const id = (value) => (typeof value === 'string' && value.length <= MAX_ID && /^[A-Za-z0-9-]+$/.test(value) ? value : '');
const ids = (value) => (Array.isArray(value) ? value.map(id).filter(Boolean).slice(0, MAX_IDS).join(',') : '');
const isIso = (value) => typeof value === 'string' && value.length <= 40 && !Number.isNaN(Date.parse(value));

/**
 * The FCM data message for a timer event (string values only), or null when the event isn't one
 * the apps send. Android reads it in RemoteTimer.kt. An edit of the running timer is an `active`
 * event for the same entry; a discarded timer is `stopped`.
 */
export function timerMessage(body) {
  if (body?.event === 'stopped') {
    if (!id(body.entryId)) return null;
    return { type: 'timer', event: 'stopped', entryId: id(body.entryId) };
  }
  if (body?.event === 'active') {
    const e = body.entry;
    if (!e || !id(e.id) || !text(e.projectId) || !isIso(e.start)) return null;
    return {
      type: 'timer',
      event: 'active',
      entryId: id(e.id),
      // The entry the sender just stopped: push messages can arrive out of order, so a phone that
      // still shows that one follows the new timer.
      previousEntryId: id(body.previousEntryId),
      projectId: text(e.projectId),
      start: new Date(e.start).toISOString(),
      description: text(e.description),
      taskIds: ids(e.taskIds),
      opdrachtIds: ids(e.opdrachtIds),
    };
  }
  return null;
}

async function readJson(request) {
  try {
    const body = await request.json();
    return body && typeof body === 'object' ? body : {};
  } catch {
    return {};
  }
}

async function readDevices(env, sub) {
  const stored = await env.SYNC.get(devicesKey(sub), 'json');
  return Array.isArray(stored) ? stored.filter((d) => d && isToken(d.token)) : [];
}

async function writeDevices(env, sub, devices) {
  if (devices.length) await env.SYNC.put(devicesKey(sub), JSON.stringify(devices));
  else if (env.SYNC.delete) await env.SYNC.delete(devicesKey(sub));
  else await env.SYNC.put(devicesKey(sub), '[]');
}

/** /push/devices: a phone registers or unregisters. */
async function handleDevices(request, env, fetchImpl, now) {
  if (!['PUT', 'DELETE'].includes(request.method)) return json(405, { error: 'method_not_allowed' });
  const body = await readJson(request);
  const sub = await googleUser(request, env, fetchImpl, now);
  if (!sub) return json(401, { error: 'unauthorized' });
  if (!isToken(body.token)) return json(400, { error: 'invalid_token' });
  const kept = (await readDevices(env, sub)).filter((d) => d.token !== body.token);
  if (request.method === 'DELETE') {
    await writeDevices(env, sub, kept);
    return json(200, { removed: true });
  }
  kept.push({ token: body.token, registeredAt: now });
  await writeDevices(env, sub, kept.slice(-MAX_DEVICES));
  return json(200, { registered: true });
}

/**
 * Sends `message` to every phone of the Google account `sub`; phones Firebase no longer knows are
 * forgotten. Returns the number of phones reached, or null when Firebase could not be reached.
 */
async function sendToAccount(env, sub, message, { priority, collapseKey, ttl }, fetchImpl, now) {
  const account = readServiceAccount(env.FCM_SERVICE_ACCOUNT);
  // Not set up yet (no Firebase key in Cloudflare): nothing to send to, not an app error.
  if (!account) return 0;
  const devices = await readDevices(env, sub);
  if (devices.length === 0) return 0;

  // One more try after a hiccup (a 5xx or 429 from Google, a dropped connection): a lost change
  // message leaves a phone's reminders on the old times until its next refresh.
  let token;
  try {
    token = await accessToken(account, fetchImpl, now).catch(() => accessToken(account, fetchImpl, now));
  } catch (e) {
    console.warn('push: no Firebase access token', e?.message);
    return null;
  }
  const send = (d) => sendToDevice({ account, accessToken: token, deviceToken: d.token, data: message, priority, collapseKey, ttl }, fetchImpl).catch(() => 'failed');
  let retries = MAX_RETRIES;
  const results = await Promise.all(devices.map(async (d) => {
    const first = await send(d);
    if (first !== 'failed' || retries <= 0) return first;
    retries -= 1;
    return send(d);
  }));
  if (results.includes('failed')) console.warn('push: a message did not reach', results.filter((r) => r === 'failed').length, 'phone(s)');
  if (results.includes('gone')) {
    const gone = new Set(devices.filter((_, i) => results[i] === 'gone').map((d) => d.token));
    // Read again: a phone may have registered meanwhile.
    await writeDevices(env, sub, (await readDevices(env, sub)).filter((d) => !gone.has(d.token)));
  }
  return results.filter((r) => r === 'sent').length;
}

/**
 * For the worker's own timer changes (the MCP tools, mcptools.js): tells the account's phones, as
 * POST /push/timer does for the apps. Returns the number of phones reached (null: Firebase failed).
 */
export async function notifyTimer(env, sub, body, fetchImpl = fetch, now = Date.now()) {
  const message = timerMessage(body);
  if (!message || !env.SYNC) return 0;
  return sendToAccount(env, sub, message, { priority: 'HIGH' }, fetchImpl, now);
}

/** /push/timer: tells the account's phones about the timer. */
async function handleTimer(request, env, fetchImpl, now) {
  if (request.method !== 'POST') return json(405, { error: 'method_not_allowed' });
  const message = timerMessage(await readJson(request));
  if (!message) return json(400, { error: 'invalid_event' });
  const sub = await googleUser(request, env, fetchImpl, now);
  if (!sub) return json(401, { error: 'unauthorized' });
  // High priority for every event: at normal priority a dozing phone holds a message back, so a
  // stop could arrive after the next timer's start.
  const sent = await sendToAccount(env, sub, message, { priority: 'HIGH' }, fetchImpl, now);
  if (sent === null) return json(502, { error: 'push_unavailable' });
  return json(200, { sent });
}

function base64url(bytes) {
  let binary = '';
  for (const b of new Uint8Array(bytes)) binary += String.fromCharCode(b);
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

async function signature(sub, secret) {
  const key = await crypto.subtle.importKey('raw', encoder.encode(secret), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  return base64url(await crypto.subtle.sign('HMAC', key, encoder.encode(WATCH_PURPOSE + sub)));
}

/** The channel token for the Google account `sub`: `<sub>.<signature>` (at most 256 characters, as Google allows). */
export async function watchToken(sub, secret) {
  return `${sub}.${await signature(sub, secret)}`;
}

/** The Google account a channel token belongs to, or null when the token was not made here. */
export async function watchTokenOwner(token, secret) {
  if (typeof token !== 'string' || token.length > 256 || !secret) return null;
  const dot = token.lastIndexOf('.');
  if (dot <= 0) return null;
  const sub = token.slice(0, dot);
  if (!/^[0-9A-Za-z_-]{1,128}$/.test(sub)) return null;
  const expected = await signature(sub, secret);
  const given = token.slice(dot + 1);
  if (given.length !== expected.length) return null;
  let diff = 0;
  for (let i = 0; i < given.length; i += 1) diff |= given.charCodeAt(i) ^ expected.charCodeAt(i);
  return diff === 0 ? sub : null;
}

/**
 * Change messages go at high priority: at normal priority a dozing phone gets them only in its next
 * maintenance window, without network access to load anything, so the widget stayed behind for a
 * long time (Wim, 2026-12-05). One collapse key per kind keeps a burst of changes to one message.
 */
const CHANGE_PRIORITY = 'HIGH';

/**
 * A change message waits a day for a phone that is offline (FCM keeps one per collapse key), so
 * reminders follow a moved event as soon as the phone is back; with FCM's 10 minutes a phone
 * without a network for a while kept the old times until its next refresh.
 */
const CHANGE_TTL = '86400s';

/** /push/watch: the token and address a phone gives Google when it starts watching a calendar. */
async function handleWatch(request, env, fetchImpl, now) {
  if (request.method !== 'GET') return json(405, { error: 'method_not_allowed' });
  if (!env.STATE_SECRET) return json(503, { error: 'not_configured' });
  const sub = await googleUser(request, env, fetchImpl, now);
  if (!sub) return json(401, { error: 'unauthorized' });
  const origin = new URL(request.url).origin;
  return json(200, { token: await watchToken(sub, env.STATE_SECRET), address: `${origin}/push/calendar` });
}

/**
 * /push/calendar: Google says a watched calendar changed. The first message of a channel
 * (`sync`) only confirms it. The phones get one small message (CHANGE_PRIORITY), folded into one
 * while they doze (collapse key), and load the calendars when they next can.
 */
async function handleCalendar(request, env, fetchImpl, now) {
  if (request.method !== 'POST') return json(405, { error: 'method_not_allowed' });
  const sub = await watchTokenOwner(request.headers.get('X-Goog-Channel-Token'), env.STATE_SECRET);
  if (!sub) return json(401, { error: 'unknown_channel' });
  if (request.headers.get('X-Goog-Resource-State') === 'sync') return json(200, { sent: 0 });
  const sent = await sendToAccount(env, sub, { type: 'calendar' }, { priority: CHANGE_PRIORITY, collapseKey: 'calendar', ttl: CHANGE_TTL }, fetchImpl, now);
  // Firebase couldn't be reached at all: Google sends the notification again later on a 503.
  if (sent === null) return json(503, { error: 'push_unavailable' });
  return json(200, { sent });
}

const HOOK_TYPES = { clickup: 'tasks', toggl: 'time' };

/**
 * /push/hook: ClickUp or Toggl says something changed in a list or workspace a phone watches. The
 * body is not passed on or kept; only Toggl's validation code is read, to answer its first ping.
 */
async function handleHook(request, env, fetchImpl, now) {
  if (request.method !== 'POST') return json(405, { error: 'method_not_allowed' });
  const url = new URL(request.url);
  const service = url.searchParams.get('s');
  const type = Object.hasOwn(HOOK_TYPES, service) ? HOOK_TYPES[service] : null;
  if (!type) return json(404, { error: 'not_found' });
  const sub = await watchTokenOwner(url.searchParams.get('t'), env.STATE_SECRET);
  if (!sub) return json(401, { error: 'unknown_hook' });
  const body = await readJson(request);
  if (typeof body.validation_code === 'string' && body.validation_code.length <= 200) {
    return json(200, { validation_code: body.validation_code });
  }
  const sent = await sendToAccount(env, sub, { type }, { priority: CHANGE_PRIORITY, collapseKey: type, ttl: CHANGE_TTL }, fetchImpl, now);
  return json(200, { sent: sent ?? 0 });
}

export const NOTION_CODE_KEY = 'nwcode';
export const NOTION_CODE_TTL_S = 30 * 60;
const MAX_NOTION_BODY = 64 * 1024;
const MAX_NOTION_SENDS = 4;

async function hmacHex(secret, raw) {
  const key = await crypto.subtle.importKey('raw', encoder.encode(secret), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  return Array.from(new Uint8Array(await crypto.subtle.sign('HMAC', key, encoder.encode(raw))), (b) => b.toString(16).padStart(2, '0')).join('');
}

function sameText(a, b) {
  if (typeof a !== 'string' || typeof b !== 'string' || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i += 1) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

/**
 * /push/notion: GET shows the verification code Notion sent in the last half hour (only that,
 * plain text). POST: Notion's verification request (its code is kept for a while) or an event,
 * which must carry Notion's signature with NOTION_WEBHOOK_SECRET. The event's details are not
 * passed on or kept; only its workspace is read.
 */
async function handleNotion(request, env, fetchImpl, now) {
  if (request.method === 'GET') {
    // Only during setup: once the secret is in Cloudflare, the code is never shown again.
    const code = env.NOTION_WEBHOOK_SECRET ? null : await env.SYNC.get(NOTION_CODE_KEY);
    return new Response(code || '', {
      status: code ? 200 : 404,
      headers: { 'Content-Type': 'text/plain; charset=utf-8', 'Cache-Control': 'no-store' },
    });
  }
  if (request.method !== 'POST') return json(405, { error: 'method_not_allowed' });
  const raw = await request.text();
  if (raw.length > MAX_NOTION_BODY) return json(413, { error: 'too_large' });
  let body;
  try {
    body = JSON.parse(raw);
  } catch {
    return json(400, { error: 'invalid_request' });
  }
  if (!body || typeof body !== 'object') return json(400, { error: 'invalid_request' });
  const code = body.verification_token;
  if (typeof code === 'string' && !body.type) {
    if (code.length > 200) return json(400, { error: 'invalid_request' });
    // Set up already, or a code is waiting to be read: a new one is not taken (nobody can replace
    // the real one, and repeated requests write nothing).
    if (env.NOTION_WEBHOOK_SECRET || (await env.SYNC.get(NOTION_CODE_KEY))) return json(409, { error: 'already_set' });
    await env.SYNC.put(NOTION_CODE_KEY, code, { expirationTtl: NOTION_CODE_TTL_S });
    return json(200, { ok: true });
  }
  // Set up in Notion but not yet in Cloudflare: nothing can be trusted, nothing is sent.
  if (!env.NOTION_WEBHOOK_SECRET) return json(200, { sent: 0 });
  const expected = `sha256=${await hmacHex(env.NOTION_WEBHOOK_SECRET, raw)}`;
  if (!sameText(request.headers.get('X-Notion-Signature'), expected)) return json(401, { error: 'bad_signature' });
  const subs = (await notionAccounts(env, body.workspace_id)).slice(-MAX_NOTION_SENDS);
  let sent = 0;
  for (const sub of subs) {
    sent += (await sendToAccount(env, sub, { type: 'tasks' }, { priority: CHANGE_PRIORITY, collapseKey: 'tasks', ttl: CHANGE_TTL }, fetchImpl, now)) ?? 0;
  }
  // Answered with 200 either way: Notion would only send the same event again.
  return json(200, { sent });
}

export async function handlePush(request, env, fetchImpl = fetch, now = Date.now()) {
  const path = new URL(request.url).pathname;
  if (!env.SYNC) return json(503, { error: 'not_configured' });
  if (path === '/push/devices') return handleDevices(request, env, fetchImpl, now);
  if (path === '/push/timer') return handleTimer(request, env, fetchImpl, now);
  if (path === '/push/watch') return handleWatch(request, env, fetchImpl, now);
  if (path === '/push/calendar') return handleCalendar(request, env, fetchImpl, now);
  if (path === '/push/hook') return handleHook(request, env, fetchImpl, now);
  if (path === '/push/notion') return handleNotion(request, env, fetchImpl, now);
  return json(404, { error: 'not_found' });
}
