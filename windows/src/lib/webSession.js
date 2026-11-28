// The web version's sign-ins and network door: the same contract as the Windows main process
// (electron/auth.cjs + electron/apiRequest.cjs), with tokens in localStorage. Google Calendar is
// called directly (it allows calls from web pages); Notion and ClickUp go through the Planner
// server's same-origin pass-through (/api/notion/…, /api/clickup/…), the sync documents through
// /sync/…. No DOM imports: storage, fetch and the page origin are passed in, so it is unit tested.

import { sessionFrom } from './pkce.js';

const NOTION_VERSION = '2022-06-28';
const RENEW_EARLY_MS = 5 * 60 * 1000;
const REFRESHES = { google: true, notion: true, clickup: false };

export function webBase(service, origin) {
  if (service === 'google') return 'https://www.googleapis.com/calendar/v3/';
  if (service === 'notion') return `${origin}/api/notion/`;
  if (service === 'clickup') return `${origin}/api/clickup/`;
  if (service === 'sync') return `${origin}/sync/`;
  if (service === 'calsync') return `${origin}/calsync/`;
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
        ? { connected: true, ...(service === 'notion' ? { workspaceName: s.workspaceName || '' } : {}) }
        : { connected: false, expired: !!storage.get(`planner.expired.${service}`) };
    }
    return out;
  }

  /** Redeems the code from the sign-in callback. */
  async function redeem(service, { code, state }, verifier) {
    const { status, data } = await postJson(`/auth/${service}/token`, { code, state, verifier });
    if (status !== 200 || !data.access_token) throw new Error(`Sign-in failed (${data.error || `HTTP ${status}`})`);
    set(service, sessionFrom(service, data, {}, now()));
    storage.set(`planner.expired.${service}`, false);
    onChange({ service, reason: 'signedIn' });
  }

  function signOut(service) {
    set(service, null);
    storage.set(`planner.expired.${service}`, false);
    onChange({ service, reason: 'signedOut' });
  }

  function expire(service) {
    set(service, null);
    storage.set(`planner.expired.${service}`, true);
    onChange({ service, reason: 'expired' });
  }

  async function doRefresh(service) {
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
    if (!refreshing[service]) refreshing[service] = doRefresh(service).finally(() => delete refreshing[service]);
    return refreshing[service];
  }

  async function token(service) {
    const current = get(service);
    if (!current) return null;
    if (current.expiresAt && current.expiresAt - now() < RENEW_EARLY_MS && REFRESHES[service]) {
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
    headers.Authorization = service === 'clickup' ? tok : `Bearer ${tok}`;
    if (service === 'notion') headers['Notion-Version'] = NOTION_VERSION;
    const response = await fetchImpl(buildWebUrl(service, origin, req.path, req.query), {
      method,
      headers,
      body: req.body !== undefined ? JSON.stringify(req.body) : undefined,
    });
    const text = await response.text();
    let data = null;
    try {
      data = text ? JSON.parse(text) : null;
    } catch {
      data = { message: text.slice(0, 300) };
    }
    return { status: response.status, data };
  }

  async function request(service, req) {
    const account = service === 'sync' || service === 'calsync' ? 'google' : service;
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
    if (result.status === 401 && account !== 'clickup') {
      const renewed = await refresh(account, tok);
      if (!renewed) return { status: 401, data: { error: 'not_signed_in' } };
      result = await send(service, req, renewed);
    }
    return result;
  }

  return { accounts, redeem, signOut, refresh, token, request };
}
