// Timer notifications on the phone: when a timer is started, changed or stopped in the Windows app
// or on the website, the phones signed in with the same Google account show, update or remove
// their running-timer notification (Android: notify/TimerPushService.kt).
//
//   PUT    /push/devices  {token}  -> {registered: true}   a phone's FCM registration token
//   DELETE /push/devices  {token}  -> {removed: true}
//   POST   /push/timer    {event: 'active', entry: {...}, previousEntryId?} | {event: 'stopped', entryId}
//                                 -> {sent: <number of phones>}
//
// Like /sync, every request carries the app's Google access token (sync.js, googleUser), and the
// phones are filed under that Google account in KV (binding SYNC, key `dev:<googleSub>`). Stored:
// only each phone's FCM token and when it last registered, at most MAX_DEVICES. Timer details are
// passed on to Firebase and not kept. Without the FCM_SERVICE_ACCOUNT secret nothing is sent and
// /push/timer answers {sent: 0}. Subrequests per call (Workers Free: 50): one tokeninfo (cached),
// one Google token exchange (cached) and one send per phone, so at most 12.

import { accessToken, readServiceAccount, sendToDevice } from './fcm.js';
import { googleUser } from './sync.js';

/** A Google account with more phones than this keeps the ones that registered most recently. */
export const MAX_DEVICES = 10;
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

/** /push/timer: tells the account's phones about the timer. Phones Firebase no longer knows are forgotten. */
async function handleTimer(request, env, fetchImpl, now) {
  if (request.method !== 'POST') return json(405, { error: 'method_not_allowed' });
  const message = timerMessage(await readJson(request));
  if (!message) return json(400, { error: 'invalid_event' });
  const sub = await googleUser(request, env, fetchImpl, now);
  if (!sub) return json(401, { error: 'unauthorized' });

  const account = readServiceAccount(env.FCM_SERVICE_ACCOUNT);
  // Not set up yet (no Firebase key in Cloudflare): nothing to send to, not an app error.
  if (!account) return json(200, { sent: 0 });
  const devices = await readDevices(env, sub);
  if (devices.length === 0) return json(200, { sent: 0 });

  let token;
  try {
    token = await accessToken(account, fetchImpl, now);
  } catch {
    return json(502, { error: 'push_unavailable' });
  }
  // High priority for every event: at normal priority a dozing phone holds a message back, so a
  // stop could arrive after the next timer's start.
  const results = await Promise.all(
    devices.map((d) =>
      sendToDevice({ account, accessToken: token, deviceToken: d.token, data: message, priority: 'HIGH' }, fetchImpl).catch(() => 'failed'),
    ),
  );
  if (results.includes('gone')) {
    const gone = new Set(devices.filter((_, i) => results[i] === 'gone').map((d) => d.token));
    // Read again: a phone may have registered meanwhile.
    await writeDevices(env, sub, (await readDevices(env, sub)).filter((d) => !gone.has(d.token)));
  }
  return json(200, { sent: results.filter((r) => r === 'sent').length });
}

export async function handlePush(request, env, fetchImpl = fetch, now = Date.now()) {
  const path = new URL(request.url).pathname;
  if (!env.SYNC) return json(503, { error: 'not_configured' });
  if (path === '/push/devices') return handleDevices(request, env, fetchImpl, now);
  if (path === '/push/timer') return handleTimer(request, env, fetchImpl, now);
  return json(404, { error: 'not_found' });
}
