// Settings sync for Planner: one small JSON document per Google account and per kind, so every
// device signed in with the same Google account sees the same settings and planning
// (ClickUp task planning and which tasks belong to which meeting).
//
//   GET /sync/<doc>   -> 200 {updatedAt, data} | 404 when nothing is stored yet
//   PUT /sync/<doc>   {data, baseUpdatedAt} -> 200 {updatedAt} | 409 {updatedAt, data} when another
//                     device saved in between (the app merges and tries again)
//
// <doc> is `settings` or `planning`. The caller sends its Google access token as
// `Authorization: Bearer …`. The worker asks Google whose token it is and that it was issued to
// Planner's own client, and stores the document under that Google account id in Workers KV
// (binding SYNC). Tasks, events, time entries and tokens are never stored here.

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

export async function handleSync(request, env, fetchImpl = fetch, now = Date.now()) {
  const url = new URL(request.url);
  const match = /^\/sync\/([a-z-]+)$/.exec(url.pathname);
  if (!match || !DOCS.includes(match[1])) return json(404, { error: 'not_found' });
  if (!['GET', 'PUT'].includes(request.method)) return json(405, { error: 'method_not_allowed' });
  if (!env.SYNC) return json(503, { error: 'not_configured' });
  const sub = await googleUser(request, env, fetchImpl, now);
  if (!sub) return json(401, { error: 'unauthorized' });
  const key = storageKey(sub, match[1]);
  const stored = await env.SYNC.get(key, 'json');

  if (request.method === 'GET') return stored ? json(200, stored) : json(404, { error: 'not_found' });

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
  if (stored && stored.updatedAt > base) return json(409, stored);
  const updatedAt = Math.max(now, (stored && stored.updatedAt + 1) || 0);
  await env.SYNC.put(key, JSON.stringify({ updatedAt, data: body.data }));
  return json(200, { updatedAt });
}
