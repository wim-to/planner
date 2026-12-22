// Settings sync for Planner: one small JSON document per Google account and per kind, so every
// device signed in with the same Google account sees the same settings and planning
// (ClickUp task planning and which tasks belong to which meeting).
//
//   GET /sync/<doc>   -> 200 {updatedAt, data} | 404 when nothing is stored yet
//   PUT /sync/<doc>   {data, baseUpdatedAt} -> 200 {updatedAt} | 409 {updatedAt, data} when another
//                     device saved in between (the app merges and tries again)
//   DELETE /sync/all  -> 200: everything this server keeps for the account goes (forget.js)
//
// <doc> is `settings` or `planning`. The caller sends its Google access token as
// `Authorization: Bearer …`. The worker asks Google whose token it is and that it was issued to
// Planner's own client, and stores the document under that Google account id in Workers KV
// (binding SYNC). Tasks, events, time entries and tokens are never stored here.
//
// Saves of one account go one at a time through that account's writer (the Durable Object
// AccountWriter, binding WRITER). Workers KV has no "save only if unchanged", so without it two
// devices saving at the same moment could both pass the check below and one change would be lost.
// The writer stores nothing itself: the documents stay in KV, where they always were.

import { PROFILE_SCOPE } from './oauth.js';

export const DOCS = ['settings', 'planning'];
export const MAX_BYTES = 256 * 1024;
const TOKENINFO = 'https://oauth2.googleapis.com/tokeninfo?access_token=';
const CACHE_MS = 5 * 60 * 1000;

const json = (status, body) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' },
  });

/**
 * Whether a token may act as a Planner account. The main sign-in asks for `profile`; an extra
 * Google account's sign-in doesn't (oauth.js, GOOGLE_EXTRA_SCOPES), so its token is refused here.
 * A token answer without a scope list is treated as before.
 */
export function isMainToken(info) {
  if (typeof info.scope !== 'string' || !info.scope) return true;
  const scopes = info.scope.split(/\s+/);
  return scopes.includes(PROFILE_SCOPE) || scopes.includes('profile');
}

/** The tokens of an account whose data was deleted are not trusted from memory any more. */
function forgetChecked(sub) {
  for (const [token, hit] of checked) if (hit.sub === sub) checked.delete(token);
}

/** Remembers checked tokens for a few minutes so every save doesn't ask Google again. */
const checked = new Map();

/** The Google account id behind a bearer token, or null when the token isn't a valid Planner token. */
export async function googleUser(request, env, fetchImpl, now = Date.now()) {
  const match = /^Bearer\s+(\S+)$/.exec(request.headers.get('Authorization') || '');
  if (!match) return null;
  const token = match[1];
  const hit = checked.get(token);
  if (hit && hit.until > now) return hit.sub;
  const response = await fetchImpl(TOKENINFO + encodeURIComponent(token));
  if (!response.ok) return null;
  const info = await response.json().catch(() => ({}));
  const clientId = env.GOOGLE_CLIENT_ID;
  if (!clientId || (info.azp !== clientId && info.aud !== clientId) || !info.sub) return null;
  if (!isMainToken(info)) return null;
  if (checked.size > 1000) checked.clear();
  checked.set(token, { sub: info.sub, until: now + CACHE_MS });
  return info.sub;
}

export const storageKey = (sub, doc) => `u:${sub}:${doc}`;

/**
 * One save: refused with the stored document when that is newer than what the device started from,
 * stored otherwise. `recent` (the writer's memory) holds what was just saved, for the moment KV
 * still answers with the version before it.
 */
export async function saveDoc(env, key, data, base, now, recent = null) {
  let stored = await env.SYNC.get(key, 'json');
  const last = recent && recent.get(key);
  if (last && (!stored || last.updatedAt > stored.updatedAt)) stored = last;
  // A copy from before the account's data was deleted (forget.js) must not bring it back; a read of
  // KV that lags behind the first save is answered the same way, and the app tries again.
  if (!stored && base > 0) return { status: 503, body: { error: 'no_document' } };
  if (stored && stored.updatedAt > base) return { status: 409, body: stored };
  const next = { updatedAt: Math.max(now, (stored && stored.updatedAt + 1) || 0), data };
  await env.SYNC.put(key, JSON.stringify(next));
  if (recent) recent.set(key, next);
  return { status: 200, body: { updatedAt: next.updatedAt } };
}

/**
 * The single writer of one Google account's documents: a Durable Object that lets the saves of that
 * account in one after the other. It keeps nothing in its own storage; `recent` is memory only and
 * is gone when Cloudflare puts the object to sleep.
 */
export class AccountWriter {
  constructor(ctx, env) {
    this.env = env;
    this.recent = new Map();
    this.queue = Promise.resolve();
  }

  async delete(keys) {
    for (const key of keys) await this.env.SYNC.delete(key);
    this.recent.clear();
    return { status: 200, body: {} };
  }

  async fetch(request) {
    const body = await request.json().catch(() => null);
    const erase = Array.isArray(body?.erase);
    if (!erase && (!body || typeof body.key !== 'string' || !body.data || typeof body.data !== 'object')) return json(400, { error: 'invalid_request' });
    const run = this.queue.then(() => (erase ? this.delete(body.erase) : saveDoc(this.env, body.key, body.data, Number(body.base) || 0, Number(body.now) || Date.now(), this.recent)));
    this.queue = run.catch(() => {});
    try {
      const result = await run;
      return json(result.status, result.body);
    } catch {
      return json(500, { error: 'storage_error' });
    }
  }
}

/** A save through the account's writer, or null when it can't be reached. */
export async function saveThroughWriter(env, sub, key, data, base, now) {
  try {
    const stub = env.WRITER.get(env.WRITER.idFromName(sub));
    const response = await stub.fetch('https://writer/', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ key, data, base, now }),
    });
    const body = await response.json();
    // `no_document` is the writer's own answer too: after some minutes of it the app makes the document again.
    const answered = response.status === 200 || response.status === 409 || (response.status === 503 && body?.error === 'no_document');
    return answered ? { status: response.status, body } : null;
  } catch {
    return null;
  }
}

/**
 * Deletes both documents of an account, through its writer: that one remembers what it saved last
 * and would otherwise hand it to the next device. False when the writer can't be reached.
 */
export async function deleteDocs(env, sub) {
  const keys = DOCS.map((doc) => storageKey(sub, doc));
  forgetChecked(sub);
  if (!env.WRITER) {
    for (const key of keys) await env.SYNC.delete(key);
    return true;
  }
  try {
    const stub = env.WRITER.get(env.WRITER.idFromName(sub));
    const response = await stub.fetch('https://writer/', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ erase: keys }) });
    return response.status === 200;
  } catch {
    return false;
  }
}

export async function handleSync(request, env, fetchImpl = fetch, now = Date.now()) {
  const url = new URL(request.url);
  const match = /^\/sync\/([a-z-]+)$/.exec(url.pathname);
  if (!match || !DOCS.includes(match[1])) return json(404, { error: 'not_found' });
  if (!['GET', 'PUT'].includes(request.method)) return json(405, { error: 'method_not_allowed' });
  if (!env.SYNC) return json(503, { error: 'not_configured' });
  const sub = await googleUser(request, env, fetchImpl, now);
  if (!sub) return json(401, { error: 'unauthorized' });
  const key = storageKey(sub, match[1]);

  if (request.method === 'GET') {
    const stored = await env.SYNC.get(key, 'json');
    return stored ? json(200, stored) : json(404, { error: 'not_found' });
  }

  const text = await request.text();
  if (text.length > MAX_BYTES) return json(413, { error: 'too_large' });
  let body;
  try {
    body = JSON.parse(text);
  } catch {
    return json(400, { error: 'invalid_request' });
  }
  if (!body || typeof body !== 'object' || !body.data || typeof body.data !== 'object' || Array.isArray(body.data)) return json(400, { error: 'invalid_request' });
  const base = Number(body.baseUpdatedAt) || 0;
  // Without a writer (a setup without the binding) the save goes straight to KV. With one that can't
  // be reached the save is refused for now: going around it could let two saves pass the check at
  // once. The app keeps its change and sends it again (a 5xx reads as "offline").
  if (!env.WRITER) {
    const result = await saveDoc(env, key, body.data, base, now);
    return json(result.status, result.body);
  }
  const result = await saveThroughWriter(env, sub, key, body.data, base, now);
  return result ? json(result.status, result.body) : json(503, { error: 'writer_unavailable' });
}
