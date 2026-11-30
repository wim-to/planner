// The web version's sign-ins and network door: the same contract as the Windows main process
// (electron/auth.cjs + electron/apiRequest.cjs), with tokens in localStorage. Google Calendar is
// called directly (it allows calls from web pages); Notion and ClickUp go through the Planner
// server's same-origin pass-through (/api/notion/…, /api/clickup/…), the sync documents through
// /sync/…. No DOM imports: storage, fetch and the page origin are passed in, so it is unit tested.
//
// Notion and ClickUp follow the Google account (spec section 3, "Connections"): the Planner server
// keeps them (/tokens), this browser only keeps the access token it was last given. The server
// renews Notion; a sign-in made before that (with its own refresh token) is uploaded once.

import { sessionFrom } from './pkce.js';

const NOTION_VERSION = '2022-06-28';
const RENEW_EARLY_MS = 5 * 60 * 1000;
const REFRESHES = { google: true, notion: true, clickup: false, toggl: false };
/** The sign-ins the server keeps per Google account. */
export const LINKED = ['notion', 'clickup', 'toggl'];
/** Services connected with a key the user types (Toggl Track's API token). */
export const KEYED = ['toggl'];

/** Toggl's Basic authorization for an API token. */
export const togglAuthorization = (key) => `Basic ${btoa(`${key}:api_token`)}`;

/** The local session for a server answer ({access_token, expires_at, workspace_*}). */
export function linkedSession(entry) {
  return {
    accessToken: entry.access_token,
    expiresAt: typeof entry.expires_at === 'number' ? entry.expires_at : null,
    workspaceName: entry.workspace_name || '',
    workspaceId: entry.workspace_id || null,
    server: true,
  };
}

/** What PUT /tokens/<service> gets for a local session (the shape of a token answer). */
export function uploadBody(session, now = Date.now()) {
  return {
    access_token: session.accessToken,
    refresh_token: session.refreshToken || null,
    expires_in: session.expiresAt ? Math.max(1, Math.round((session.expiresAt - now) / 1000)) : null,
    workspace_id: session.workspaceId || null,
    workspace_name: session.workspaceName || null,
  };
}

export function webBase(service, origin) {
  if (service === 'google') return 'https://www.googleapis.com/calendar/v3/';
  if (service === 'gtasks') return 'https://www.googleapis.com/tasks/v1/';
  if (service === 'notion') return `${origin}/api/notion/`;
  if (service === 'clickup') return `${origin}/api/clickup/`;
  if (service === 'toggl') return `${origin}/api/toggl/`;
  if (service === 'sync') return `${origin}/sync/`;
  if (service === 'calsync') return `${origin}/calsync/`;
  if (service === 'push') return `${origin}/push/`;
  throw new Error('Unknown service');
}

export function buildWebUrl(service, origin, path, query) {
  if (typeof path !== 'string' || !path || path.startsWith('/') || /[?#\\]/.test(path) || path.split('/').includes('..')) {
    throw new Error('Invalid path');
  }
  const url = new URL(path, webBase(service, origin));
  for (const [key, value] of Object.entries(query || {})) {
    if (value == null) continue;
    for (const v of Array.isArray(value) ? value : [value]) url.searchParams.append(key, String(v));
  }
  return url.toString();
}

/**
 * storage: {get(key), set(key, value)} (JSON values). fetchImpl: fetch. origin: the page origin.
 * onChange({service, reason}) after sign-in, sign-out or an expired sign-in.
 */
export function createWebSessions({ storage, fetchImpl, origin, now = () => Date.now(), onChange = () => {} }) {
  const refreshing = {};
  const key = (service) => `planner.auth.${service}`;
  const get = (service) => {
    const s = storage.get(key(service));
    return s && typeof s.accessToken === 'string' && s.accessToken ? s : null;
  };
  const set = (service, session) => storage.set(key(service), session || null);
  const isLinked = (service) => LINKED.includes(service);

  async function postJson(path, body) {
    const response = await fetchImpl(`${origin}${path}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    });
    const data = await response.json().catch(() => ({}));
    return { status: response.status, data };
  }

  function accounts() {
    const out = {};
    for (const service of Object.keys(REFRESHES)) {
      const s = get(service);
      out[service] = s
        ? { connected: true, ...(service === 'notion' || service === 'toggl' ? { workspaceName: s.workspaceName || '' } : {}) }
        : { connected: false, expired: !!storage.get(`planner.expired.${service}`) };
    }
    return out;
  }

  // ---------- the server's copy of the Notion and ClickUp sign-ins (/tokens) ----------

  async function tokensCall(method, sub, body, tok) {
    const headers = { Accept: 'application/json', Authorization: `Bearer ${tok}` };
    if (body) headers['Content-Type'] = 'application/json';
    const response = await fetchImpl(`${origin}/tokens${sub ? `/${sub}` : ''}`, {
      method,
      headers,
      body: body ? JSON.stringify(body) : undefined,
    });
    const data = await response.json().catch(() => ({}));
    return { status: response.status, data };
  }

  /** A /tokens call with the Google token, renewed and retried once on 401. */
  async function serverCall(method, sub, body) {
    const tok = await token('google');
    if (!tok) return { status: 401, data: { error: 'not_signed_in' } };
    const result = await tokensCall(method, sub, body, tok);
    if (result.status !== 401) return result;
    const renewed = await refresh('google', tok);
    return renewed ? tokensCall(method, sub, body, renewed) : result;
  }

  function adopt(service, entry) {
    const before = get(service);
    const next = linkedSession(entry);
    set(service, next);
    storage.set(`planner.expired.${service}`, false);
    if (!before) onChange({ service, reason: 'signedIn' });
    return next.accessToken;
  }

  async function upload(service, session) {
    const { status, data } = await serverCall('PUT', service, uploadBody(session, now()));
    if (status === 200 && data && data.access_token) {
      adopt(service, data);
      return true;
    }
    return false;
  }

  async function doSync() {
    if (!get('google')) return false;
    for (const service of LINKED) {
      if (!storage.get(`planner.unlink.${service}`)) continue;
      const { status } = await serverCall('DELETE', service);
      if (status !== 200) return false;
      storage.set(`planner.unlink.${service}`, false);
    }
    const { status, data } = await serverCall('GET', '');
    if (status !== 200 || !data || typeof data !== 'object') return false;
    for (const service of LINKED) {
      const entry = data[service];
      const local = get(service);
      if (entry && typeof entry.access_token === 'string' && entry.access_token) {
        const same = local && local.server && local.accessToken === entry.access_token && local.expiresAt === (entry.expires_at ?? null);
        if (!same) adopt(service, entry);
      } else if (Array.isArray(data.expired) && data.expired.includes(service)) {
        if (local) expire(service);
      } else if (local && !local.server) {
        // Signed in on this device before the server kept sign-ins: hand it over once.
        await upload(service, local);
      } else if (local) {
        // Disconnected on another device.
        set(service, null);
        onChange({ service, reason: 'signedOut' });
      }
    }
    return true;
  }

  let syncing = null;
  /** Takes the Notion and ClickUp sign-ins from the server (start, focus, after a sign-in). */
  function sync() {
    if (!syncing) syncing = doSync().finally(() => (syncing = null));
    return syncing;
  }

  /** Redeems the code from the sign-in callback. */
  async function redeem(service, { code, state }, verifier) {
    if (isLinked(service) && !get('google')) throw new Error('Sign-in failed (google_required)');
    const { status, data } = await postJson(`/auth/${service}/token`, { code, state, verifier });
    if (status !== 200 || !data.access_token) throw new Error(`Sign-in failed (${data.error || `HTTP ${status}`})`);
    set(service, sessionFrom(service, data, {}, now()));
    storage.set(`planner.expired.${service}`, false);
    if (isLinked(service)) {
      storage.set(`planner.unlink.${service}`, false);
      // Until the server has it, the session keeps its refresh token; sync() uploads it later.
      try {
        await upload(service, get(service));
      } catch {
        // Offline for now.
      }
    }
    onChange({ service, reason: 'signedIn' });
  }

  /** Connects Toggl with the API token the user typed: Toggl checks it, the server keeps it. */
  async function connectKey(service, key) {
    if (!KEYED.includes(service)) throw new Error('Unknown service');
    const clean = typeof key === 'string' ? key.trim() : '';
    if (!/^[A-Za-z0-9_-]{8,200}$/.test(clean)) throw new Error('KEY_REFUSED');
    if (!get('google')) throw new Error('Sign-in failed (google_required)');
    const response = await fetchImpl(buildWebUrl(service, origin, 'me'), { headers: { Accept: 'application/json', Authorization: togglAuthorization(clean) } });
    if (response.status === 401 || response.status === 403) throw new Error('KEY_REFUSED');
    if (response.status !== 200) throw new Error(`Toggl: HTTP ${response.status}`);
    const me = await response.json().catch(() => ({}));
    set(service, { accessToken: clean, refreshToken: null, expiresAt: null, workspaceName: String(me.email || me.fullname || '').slice(0, 300) });
    storage.set(`planner.expired.${service}`, false);
    storage.set(`planner.unlink.${service}`, false);
    try {
      await upload(service, get(service));
    } catch {
      // Offline for now: sync() uploads it later.
    }
    onChange({ service, reason: 'signedIn' });
    return accounts()[service];
  }

  async function signOut(service) {
    if (isLinked(service)) {
      // Disconnects every device. If the server can't be reached now, the next sync does it.
      const done = await serverCall('DELETE', service).then(
        (result) => result.status === 200,
        () => false,
      );
      storage.set(`planner.unlink.${service}`, !done);
    } else {
      // The server's Notion and ClickUp sign-ins belong to this Google account: they leave with it
      // and come back with the next Google sign-in.
      for (const linked of LINKED) if (get(linked)?.server) set(linked, null);
    }
    set(service, null);
    storage.set(`planner.expired.${service}`, false);
    onChange({ service, reason: 'signedOut' });
  }

  function expire(service) {
    set(service, null);
    storage.set(`planner.expired.${service}`, true);
    onChange({ service, reason: 'expired' });
  }

  async function doRefreshLinked(service, failedToken) {
    const current = get(service);
    if (!current) return null;
    if (!current.server && !(await upload(service, current))) throw new Error(`Could not renew the ${service} sign-in`);
    if (service === 'clickup' || service === 'toggl') {
      // ClickUp tokens and Toggl keys don't expire; another device may have connected again with a new one.
      await sync();
      const latest = get(service);
      return latest && latest.accessToken !== failedToken ? latest.accessToken : null;
    }
    const { status, data } = await serverCall('POST', `${service}/refresh`, failedToken ? { access_token: failedToken } : {});
    if (status === 200 && data && data.access_token) return adopt(service, data);
    if (status === 410) {
      expire(service);
      return null;
    }
    throw new Error(`Could not renew the ${service} sign-in`);
  }

  async function doRefresh(service, failedToken) {
    if (isLinked(service)) return doRefreshLinked(service, failedToken);
    const current = get(service);
    if (!current) return null;
    if (!REFRESHES[service] || !current.refreshToken) {
      expire(service);
      return null;
    }
    const { status, data } = await postJson(`/auth/${service}/refresh`, { refresh_token: current.refreshToken });
    if (status === 200 && data.access_token) {
      set(service, sessionFrom(service, data, current, now()));
      return data.access_token;
    }
    if (status === 400) {
      expire(service);
      return null;
    }
    throw new Error(`Could not renew the ${service} sign-in`);
  }

  function refresh(service, failedToken) {
    const current = get(service);
    if (current && failedToken && current.accessToken !== failedToken) return Promise.resolve(current.accessToken);
    if (!refreshing[service]) refreshing[service] = doRefresh(service, failedToken).finally(() => delete refreshing[service]);
    return refreshing[service];
  }

  async function token(service) {
    const current = get(service);
    if (!current) return null;
    const soon = current.expiresAt && current.expiresAt - now() < RENEW_EARLY_MS;
    if (soon && isLinked(service)) {
      // The server renews Notion when it hands it out.
      try {
        await sync();
      } catch {
        return current.accessToken;
      }
      return get(service)?.accessToken || null;
    }
    if (soon && REFRESHES[service]) {
      try {
        return (await refresh(service, current.accessToken)) || null;
      } catch {
        return current.accessToken;
      }
    }
    return current.accessToken;
  }

  async function send(service, req, tok) {
    const method = String(req.method || 'GET').toUpperCase();
    const headers = { Accept: 'application/json' };
    if (req.body !== undefined) headers['Content-Type'] = 'application/json';
    headers.Authorization = service === 'clickup' ? tok : service === 'toggl' ? togglAuthorization(tok) : `Bearer ${tok}`;
    if (service === 'notion') headers['Notion-Version'] = NOTION_VERSION;
    const response = await fetchImpl(buildWebUrl(service, origin, req.path, req.query), {
      method,
      headers,
      body: req.body !== undefined ? JSON.stringify(req.body) : undefined,
    });
    const text = await response.text();
    let data;
    try {
      data = text ? JSON.parse(text) : null;
    } catch {
      data = { message: text.slice(0, 300) };
    }
    return { status: response.status, data };
  }

  async function request(service, req) {
    const account = ['gtasks', 'sync', 'calsync', 'push'].includes(service) ? 'google' : service;
    const tok = await token(account);
    if (!tok) return { status: 401, data: { error: 'not_signed_in' } };
    // Turning on the server's calendar sync hands it the Google refresh token (same contract as
    // the Windows main process: the UI asks without a body).
    if (service === 'calsync' && String(req.method || '').toUpperCase() === 'PUT') {
      const refreshToken = get('google')?.refreshToken;
      if (!refreshToken) return { status: 401, data: { error: 'not_signed_in' } };
      req = { ...req, body: { refresh_token: refreshToken } };
    }
    let result = await send(service, req, tok);
    const refused = result.status === 401 || (account === 'toggl' && result.status === 403);
    if (refused && (account === 'clickup' || account === 'toggl')) {
      // Only retried when the server has a newer ClickUp token (or Toggl key) than the one that was refused.
      const renewed = await refresh(account, tok).catch(() => null);
      if (renewed && renewed !== tok) result = await send(service, req, renewed);
    } else if (refused) {
      const renewed = await refresh(account, tok);
      if (!renewed) return { status: 401, data: { error: 'not_signed_in' } };
      result = await send(service, req, renewed);
    }
    return result;
  }

  return { accounts, connectKey, redeem, signOut, refresh, token, request, sync };
}
