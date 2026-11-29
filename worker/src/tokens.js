// Notion and ClickUp sign-ins per Google account, so they follow the Google account to every
// browser and device (Wim, 2026-11-28: "alle koppelingen moeten behouden blijven"). Google stays
// the identity and is signed in on each device; Notion and ClickUp are connected once.
//
//   PUT    /tokens/<service>          the token answer the app got from /auth/<service>/token
//                                    (access_token, refresh_token, expires_in, workspace_*) -> 200;
//                                    for Toggl {access_token: <API token>, workspace_name: <e-mail>}
//   GET    /tokens                    {notion, clickup, toggl, expired}: per service {access_token,
//                                    expires_at, workspace_name, workspace_id} or null
//   POST   /tokens/<service>/refresh  {access_token?: the token that got a 401} -> 200 the fresh
//                                    token | 410 when it can't be renewed (the entry is deleted)
//   DELETE /tokens/<service>          disconnect on every device
//
// <service> is `notion`, `clickup` or `toggl` (Toggl Track's API token, entered by the user, with
// the Toggl e-mail as workspace_name; it never expires and is never renewed). Auth is the caller's Google access token, checked like
// /sync (sync.js). Stored in KV (binding SYNC) under `tk:<googleSub>:<service>`, sealed with
// AES-GCM (key derived from STATE_SECRET with its own label), never in plain text. Refresh tokens
// never leave the server: Notion rotates them on every renewal, so only the server renews. A call
// makes at most one tokeninfo request and one renewal (Workers Free plan subrequest limit).

import { exchangeToken } from './oauth.js';
import { googleUser } from './sync.js';

export const TOKEN_SERVICES = ['notion', 'clickup', 'toggl'];
export const RENEW_EARLY_MS = 5 * 60 * 1000;
const MAX_TOKEN = 4096;
const MAX_TEXT = 300;

export const tokenKey = (sub, service) => `tk:${sub}:${service}`;

const json = (status, body) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' },
  });

// ---------- encryption (AES-GCM, as calsync.js, with its own key label) ----------

async function aesKey(secret) {
  const raw = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(`planner-tokens:${secret}`));
  return crypto.subtle.importKey('raw', raw, 'AES-GCM', false, ['encrypt', 'decrypt']);
}
const b64 = (bytes) => btoa(String.fromCharCode(...new Uint8Array(bytes)));
const unb64 = (text) => Uint8Array.from(atob(text), (c) => c.charCodeAt(0));

export async function seal(plain, secret) {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const data = await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, await aesKey(secret), new TextEncoder().encode(plain));
  return `${b64(iv)}.${b64(data)}`;
}

export async function unseal(sealed, secret) {
  try {
    const [iv, data] = String(sealed).split('.');
    const plain = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: unb64(iv) }, await aesKey(secret), unb64(data));
    return new TextDecoder().decode(plain);
  } catch {
    return null;
  }
}

// ---------- the stored entry ----------

const text = (value) => (typeof value === 'string' && value.length <= MAX_TEXT ? value : null);

/** The entry to store for a token answer, or null when the answer is not usable. */
export function entryFrom(service, body, now, previous = null) {
  if (!body || typeof body !== 'object') return null;
  const access = body.access_token;
  if (typeof access !== 'string' || !access || access.length > MAX_TOKEN) return null;
  const refresh = body.refresh_token;
  if (refresh != null && (typeof refresh !== 'string' || refresh.length > MAX_TOKEN)) return null;
  const expiresIn = typeof body.expires_in === 'number' && Number.isFinite(body.expires_in) && body.expires_in > 0 ? body.expires_in : null;
  const entry = {
    access_token: access,
    refresh_token: refresh || (previous && previous.refresh_token) || null,
    expires_at: expiresIn ? now + expiresIn * 1000 : null,
    updated_at: now,
  };
  if (service === 'toggl') entry.workspace_name = text(body.workspace_name) || null;
  if (service === 'notion') {
    entry.workspace_id = text(body.workspace_id) || (previous && previous.workspace_id) || null;
    entry.workspace_name = text(body.workspace_name) || (previous && previous.workspace_name) || null;
    entry.bot_id = text(body.bot_id) || (previous && previous.bot_id) || null;
  }
  return entry;
}

/** What an app may see of an entry: never the refresh token. */
export function publicEntry(entry) {
  if (!entry) return null;
  return {
    access_token: entry.access_token,
    expires_at: entry.expires_at ?? null,
    workspace_name: entry.workspace_name ?? null,
    workspace_id: entry.workspace_id ?? null,
  };
}

async function load(env, sub, service) {
  const sealed = await env.SYNC.get(tokenKey(sub, service));
  if (!sealed) return null;
  const plain = await unseal(sealed, env.STATE_SECRET);
  if (!plain) return null;
  try {
    const entry = JSON.parse(plain);
    return entry && typeof entry.access_token === 'string' ? entry : null;
  } catch {
    return null;
  }
}

async function store(env, sub, service, entry) {
  await env.SYNC.put(tokenKey(sub, service), await seal(JSON.stringify(entry), env.STATE_SECRET));
}

const expiresSoon = (entry, now) => entry.expires_at != null && entry.expires_at - now < RENEW_EARLY_MS;

/**
 * Renews a stored entry with its refresh token. Returns {entry} (renewed or, after a race with
 * another device, the one that device stored), {gone: true} when the service refused (the entry is
 * deleted) or {error} when the service had trouble.
 */
async function renew(env, sub, service, entry, fetchImpl, now) {
  if (service !== 'notion' || !entry.refresh_token) {
    await env.SYNC.delete(tokenKey(sub, service));
    return { gone: true };
  }
  const result = await exchangeToken(service, env, { grant_type: 'refresh_token', refresh_token: entry.refresh_token }, fetchImpl);
  if (result.status === 200) {
    const next = entryFrom(service, result.body, now, entry);
    if (!next) return { error: 'service_error' };
    await store(env, sub, service, next);
    return { entry: next };
  }
  if (result.status === 400) {
    // Another device may have renewed (and so rotated the refresh token) just before us.
    const latest = await load(env, sub, service);
    if (latest && latest.refresh_token !== entry.refresh_token) return { entry: latest };
    await env.SYNC.delete(tokenKey(sub, service));
    return { gone: true };
  }
  return { error: result.body.error || 'service_error' };
}

// ---------- HTTP ----------

export async function handleTokens(request, env, fetchImpl = fetch, now = Date.now()) {
  const path = new URL(request.url).pathname;
  const match = /^\/tokens(?:\/([a-z]+)(\/refresh)?)?$/.exec(path);
  if (!match) return json(404, { error: 'not_found' });
  const [, service, refresh] = match;
  if (service && !TOKEN_SERVICES.includes(service)) return json(404, { error: 'not_found' });
  const route = !service ? 'list' : refresh ? 'refresh' : 'one';
  const allowed = { list: ['GET'], one: ['PUT', 'DELETE'], refresh: ['POST'] }[route];
  if (!allowed.includes(request.method)) return json(405, { error: 'method_not_allowed' });
  if (!env.SYNC || !env.STATE_SECRET) return json(503, { error: 'not_configured' });
  const sub = await googleUser(request, env, fetchImpl, now);
  if (!sub) return json(401, { error: 'unauthorized' });

  if (route === 'list') {
    const out = { expired: [] };
    let renewed = false;
    for (const name of TOKEN_SERVICES) {
      let entry = await load(env, sub, name);
      // Only one renewal per call (subrequest limit); only Notion expires.
      if (entry && name === 'notion' && expiresSoon(entry, now) && !renewed) {
        renewed = true;
        const result = await renew(env, sub, name, entry, fetchImpl, now);
        if (result.gone) {
          entry = null;
          out.expired.push(name);
        } else if (result.entry) {
          entry = result.entry;
        }
        // On a service error the current token is returned; it may still work for a while.
      }
      out[name] = publicEntry(entry);
    }
    return json(200, out);
  }

  if (route === 'one' && request.method === 'DELETE') {
    await env.SYNC.delete(tokenKey(sub, service));
    return json(200, { ok: true });
  }

  if (route === 'one') {
    const raw = await request.text();
    if (raw.length > 4 * MAX_TOKEN) return json(413, { error: 'too_large' });
    let body;
    try {
      body = JSON.parse(raw);
    } catch {
      return json(400, { error: 'invalid_request' });
    }
    const entry = entryFrom(service, body, now);
    if (!entry) return json(400, { error: 'invalid_request' });
    await store(env, sub, service, entry);
    return json(200, publicEntry(entry));
  }

  // POST /tokens/<service>/refresh
  const body = await request.json().catch(() => ({}));
  const failed = body && typeof body.access_token === 'string' ? body.access_token : null;
  const entry = await load(env, sub, service);
  if (!entry) return json(410, { error: 'not_connected' });
  // Another device already renewed it: hand out that token instead of renewing again.
  if (failed && entry.access_token !== failed && !expiresSoon(entry, now)) return json(200, publicEntry(entry));
  const result = await renew(env, sub, service, entry, fetchImpl, now);
  if (result.gone) return json(410, { error: 'expired' });
  if (result.entry) return json(200, publicEntry(result.entry));
  return json(502, { error: result.error });
}
