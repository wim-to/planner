// Sign-in with Google, Notion and ClickUp on Windows, and keeping the sign-ins fresh.
//
// The app never holds a client secret: the sign-in server (worker/ in this repository, at
// https://planner.wim.to) swaps the one-time code for tokens. Flow, see docs/sign-in-setup.md:
//  1. Make a random verifier and listen on a free port on 127.0.0.1 (this PC only).
//  2. Open <server>/auth/<service>/start?platform=windows&port=…&challenge=sha256(verifier).
//  3. The browser comes back to http://127.0.0.1:<port>/callback?service=…&code=…&state=….
//  4. Post {code, state, verifier} to <server>/auth/<service>/token and keep the tokens (tokens.cjs).
//  5. Google tokens are renewed ~5 minutes before they expire, and Google and Notion tokens on a
//     401 (POST {refresh_token} to /auth/<service>/refresh). If the server refuses the refresh
//     token, the account is marked "sign in again". ClickUp tokens don't expire.
//
// Electron-free (browser, storage and fetch are passed in), so it is unit tested in auth.test.cjs.

const crypto = require('crypto');
const http = require('http');

const AUTH_SERVER_URL = 'https://planner.wim.to';
const SIGN_IN_TIMEOUT_MS = 10 * 60 * 1000;
const RENEW_EARLY_MS = 5 * 60 * 1000;
const SIGN_IN_CANCELLED = 'SIGN_IN_CANCELLED';
const REFRESHES = { google: true, notion: true, clickup: false };

function createPkce(randomBytes = crypto.randomBytes) {
  const verifier = randomBytes(32).toString('base64url');
  const challenge = crypto.createHash('sha256').update(verifier).digest('base64url');
  return { verifier, challenge };
}

const PAGE_STRINGS = {
  en: { done: 'Signed in. You can close this tab and go back to Planner.', failed: 'Sign-in did not finish. Go back to Planner and try again.' },
  nl: { done: 'Aangemeld. Je kunt dit tabblad sluiten en teruggaan naar de Planner.', failed: 'Aanmelden is niet gelukt. Ga terug naar de Planner en probeer het opnieuw.' },
};

function callbackPage(locale, ok) {
  const lang = String(locale || '').toLowerCase().split(/[-_]/)[0];
  const text = (PAGE_STRINGS[lang] || PAGE_STRINGS.en)[ok ? 'done' : 'failed'];
  return `<!DOCTYPE html><html lang="${lang === 'nl' ? 'nl' : 'en'}"><head><meta charset="utf-8"><title>Planner</title>
<style>body{font-family:'Segoe UI Variable Text','Segoe UI',system-ui,sans-serif;margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#f3f3f3;color:#1b1b1b}p{max-width:24rem;text-align:center;font-size:15px;line-height:1.5}@media (prefers-color-scheme:dark){body{background:#202020;color:#f3f3f3}}</style>
</head><body><p>${text}</p></body></html>`;
}

/**
 * Listens on a free 127.0.0.1 port for one GET /callback. `result` resolves with
 * { service, code, state } or { error }, and rejects on timeout or cancel().
 */
function listenForCallback({ locale = () => 'en', timeoutMs = SIGN_IN_TIMEOUT_MS } = {}) {
  let settle;
  const result = new Promise((resolve, reject) => {
    settle = { resolve, reject };
  });
  result.catch(() => {});
  let done = false;
  let timer;
  const server = http.createServer((req, res) => {
    const url = new URL(req.url, 'http://127.0.0.1');
    if (req.method !== 'GET' || url.pathname !== '/callback' || done) {
      res.writeHead(404).end();
      return;
    }
    const code = url.searchParams.get('code');
    const state = url.searchParams.get('state');
    const ok = !!code && !!state;
    res.writeHead(200, {
      'Content-Type': 'text/html; charset=utf-8',
      'Cache-Control': 'no-store',
      'Content-Security-Policy': "default-src 'none'; style-src 'unsafe-inline'",
    });
    res.end(callbackPage(locale(), ok));
    finish(() =>
      settle.resolve(
        ok ? { service: url.searchParams.get('service'), code, state } : { error: url.searchParams.get('error') || 'invalid_callback' },
      ),
    );
  });
  function finish(action) {
    if (done) return;
    done = true;
    clearTimeout(timer);
    server.close();
    server.closeIdleConnections?.();
    action();
  }
  const ready = new Promise((resolve, reject) => {
    server.once('error', reject);
    server.listen(0, '127.0.0.1', () => resolve(server.address().port));
  });
  timer = setTimeout(() => finish(() => settle.reject(new Error(SIGN_IN_CANCELLED))), timeoutMs);
  timer.unref?.();
  return { ready, result, cancel: () => finish(() => settle.reject(new Error(SIGN_IN_CANCELLED))) };
}

async function postJson(fetchImpl, url, body) {
  let response;
  try {
    response = await fetchImpl(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(body),
    });
  } catch (err) {
    throw new Error(`Network error reaching the sign-in server: ${err.message}`, { cause: err });
  }
  const data = await response.json().catch(() => ({}));
  return { status: response.status, data };
}

/** The stored session for a token answer from the sign-in server. */
function sessionFrom(service, data, previous = {}, now = Date.now()) {
  const session = {
    accessToken: data.access_token,
    refreshToken: data.refresh_token || previous.refreshToken || null,
    expiresAt: typeof data.expires_in === 'number' ? now + data.expires_in * 1000 : null,
  };
  if (service === 'notion') {
    session.workspaceName = data.workspace_name || previous.workspaceName || '';
    session.workspaceId = data.workspace_id || previous.workspaceId || null;
  }
  return session;
}

/**
 * The sign-ins for all three services.
 *  - tokens: tokens.cjs store; flags: {get(key), set(key, value)} for the "sign in again" marks
 *  - openBrowser(url), onChange({service, reason})
 */
function createAuth({
  tokens,
  flags,
  openBrowser,
  onChange = () => {},
  locale = () => 'en',
  authUrl = AUTH_SERVER_URL,
  fetchImpl = (...args) => fetch(...args),
  timeoutMs = SIGN_IN_TIMEOUT_MS,
  now = () => Date.now(),
}) {
  let pending = null;
  const refreshing = {};

  function accounts() {
    const out = {};
    for (const service of Object.keys(REFRESHES)) {
      const session = tokens.get(service);
      out[service] = session
        ? { connected: true, ...(service === 'notion' ? { workspaceName: session.workspaceName || '' } : {}) }
        : { connected: false, expired: !!flags.get(`expired.${service}`) };
    }
    return out;
  }

  async function signIn(service) {
    if (!Object.hasOwn(REFRESHES, service)) throw new Error('Unknown service');
    pending?.cancel();
    const { verifier, challenge } = createPkce();
    const listener = listenForCallback({ locale, timeoutMs });
    pending = listener;
    try {
      const port = await listener.ready;
      const start = new URL(`/auth/${service}/start`, authUrl);
      start.searchParams.set('platform', 'windows');
      start.searchParams.set('port', String(port));
      start.searchParams.set('challenge', challenge);
      await openBrowser(start.toString());
      const callback = await listener.result;
      if (callback.error) throw new Error(callback.error === 'access_denied' ? SIGN_IN_CANCELLED : `${service}: ${callback.error}`);
      if (callback.service && callback.service !== service) throw new Error('Sign-in answer for another service');
      const { status, data } = await postJson(fetchImpl, new URL(`/auth/${service}/token`, authUrl), {
        code: callback.code,
        state: callback.state,
        verifier,
      });
      if (status !== 200 || !data.access_token) throw new Error(`Sign-in failed (${data.error || `HTTP ${status}`})`);
      tokens.set(service, sessionFrom(service, data, {}, now()));
      flags.set(`expired.${service}`, false);
      onChange({ service, reason: 'signedIn' });
      return accounts()[service];
    } finally {
      listener.cancel();
      if (pending === listener) pending = null;
    }
  }

  function cancelSignIn() {
    pending?.cancel();
  }

  function signOut(service) {
    tokens.set(service, null);
    flags.set(`expired.${service}`, false);
    onChange({ service, reason: 'signedOut' });
  }

  function expire(service) {
    tokens.set(service, null);
    flags.set(`expired.${service}`, true);
    onChange({ service, reason: 'expired' });
  }

  async function doRefresh(service) {
    const current = tokens.get(service);
    if (!current) return null;
    if (!REFRESHES[service] || !current.refreshToken) {
      expire(service);
      return null;
    }
    const { status, data } = await postJson(fetchImpl, new URL(`/auth/${service}/refresh`, authUrl), {
      refresh_token: current.refreshToken,
    });
    if (status === 200 && data.access_token) {
      tokens.set(service, sessionFrom(service, data, current, now()));
      return data.access_token;
    }
    if (status === 400) {
      expire(service);
      return null;
    }
    throw new Error(`Could not renew the ${service} sign-in (${data.error || `HTTP ${status}`})`);
  }

  /** A fresh access token after `failedToken` was refused (or null: sign in again). Shared per service. */
  function refresh(service, failedToken) {
    const current = tokens.get(service);
    if (current && failedToken && current.accessToken !== failedToken) return Promise.resolve(current.accessToken);
    if (!refreshing[service]) {
      refreshing[service] = doRefresh(service).finally(() => {
        delete refreshing[service];
      });
    }
    return refreshing[service];
  }

  /** The access token to use now, renewed first when it expires within 5 minutes. */
  async function token(service) {
    const current = tokens.get(service);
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

  /** The stored refresh token (for the server's calendar sync only; never sent to the window). */
  const refreshToken = (service) => (tokens.get(service) || {}).refreshToken || null;

  return { accounts, signIn, cancelSignIn, signOut, token, refresh, refreshToken };
}

module.exports = { AUTH_SERVER_URL, SIGN_IN_CANCELLED, createAuth, createPkce, listenForCallback, sessionFrom };
