// Sign-in with Google, Notion and ClickUp on Windows, and keeping the sign-ins fresh.
//
// The app never holds a client secret: the sign-in server (worker/ in this repository, at
// https://planner.wim.to) swaps the one-time code for tokens. Flow, see docs/sign-in-setup.md:
//  1. Make a random verifier and listen on a free port on 127.0.0.1 (this PC only).
//  2. Open <server>/auth/<service>/start?platform=windows&port=…&challenge=sha256(verifier).
//  3. The browser comes back to http://127.0.0.1:<port>/callback?service=…&code=…&state=….
//  4. Post {code, state, verifier} to <server>/auth/<service>/token and keep the tokens (tokens.cjs).
//  5. Google tokens are renewed ~5 minutes before they expire and on a 401 (POST {refresh_token}
//     to /auth/google/refresh). If the server refuses the refresh token, the account is marked
//     "sign in again".
//  6. Notion and ClickUp follow the Google account (spec section 3, "Connections"): after a
//     sign-in the token answer is handed to the server (PUT /tokens/<service>), and on start, on
//     focus and after a 401 the app takes them from there (GET /tokens, POST
//     /tokens/<service>/refresh). This PC keeps only the access token; the server renews Notion
//     (it rotates refresh tokens). A sign-in from before that is uploaded once. ClickUp tokens
//     don't expire. Toggl Track (read only) is connected with the API token the user types
//     (connectKey): checked with Toggl's /me, then kept by the server the same way.
//
// Electron-free (browser, storage and fetch are passed in), so it is unit tested in auth.test.cjs.

const crypto = require('crypto');
const http = require('http');

const AUTH_SERVER_URL = 'https://planner.wim.to';
const SIGN_IN_TIMEOUT_MS = 10 * 60 * 1000;
const RENEW_EARLY_MS = 5 * 60 * 1000;
const SIGN_IN_CANCELLED = 'SIGN_IN_CANCELLED';
const REFRESHES = { google: true, notion: true, clickup: false, toggl: false };
/** The sign-ins the Planner server keeps per Google account. */
const LINKED = ['notion', 'clickup', 'toggl'];
/** Services connected with a key the user types instead of a sign-in page (Toggl's API token). */
const KEYED = ['toggl'];
const TOGGL_ME = 'https://api.track.toggl.com/api/v9/me';

/** Toggl's Basic authorization for an API token. */
const togglAuthorization = (key) => `Basic ${Buffer.from(`${key}:api_token`).toString('base64')}`;

function createPkce(randomBytes = crypto.randomBytes) {
  const verifier = randomBytes(32).toString('base64url');
  const challenge = crypto.createHash('sha256').update(verifier).digest('base64url');
  return { verifier, challenge };
}

const PAGE_STRINGS = {
  en: { done: 'Signed in. You can close this tab and go back to Planner.', failed: 'Sign-in did not finish. Go back to Planner and try again.' },
  nl: { done: 'Aangemeld. Je kunt dit tabblad sluiten en teruggaan naar de Planner.', failed: 'Aanmelden is niet gelukt. Ga terug naar de Planner en probeer het opnieuw.' },
  fr: { done: 'Connecté. Vous pouvez fermer cet onglet et revenir à Planner.', failed: 'La connexion n’a pas abouti. Revenez à Planner et réessayez.' },
  de: { done: 'Angemeldet. Du kannst diesen Tab schließen und zu Planner zurückkehren.', failed: 'Die Anmeldung wurde nicht abgeschlossen. Geh zurück zu Planner und versuche es erneut.' },
  es: { done: 'Sesión iniciada. Puedes cerrar esta pestaña y volver a Planner.', failed: 'No se completó el inicio de sesión. Vuelve a Planner e inténtalo de nuevo.' },
  it: { done: 'Accesso eseguito. Puoi chiudere questa scheda e tornare a Planner.', failed: 'L’accesso non è stato completato. Torna a Planner e riprova.' },
};

function callbackPage(locale, ok) {
  const lang = String(locale || '').toLowerCase().split(/[-_]/)[0];
  const text = (PAGE_STRINGS[lang] || PAGE_STRINGS.en)[ok ? 'done' : 'failed'];
  return `<!DOCTYPE html><html lang="${PAGE_STRINGS[lang] ? lang : 'en'}"><head><meta charset="utf-8"><title>Planner</title>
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

/** The local session for a server answer ({access_token, expires_at, workspace_*}). */
function linkedSession(entry) {
  return {
    accessToken: entry.access_token,
    expiresAt: typeof entry.expires_at === 'number' ? entry.expires_at : null,
    workspaceName: entry.workspace_name || '',
    workspaceId: entry.workspace_id || null,
    server: true,
  };
}

/** What PUT /tokens/<service> gets for a local session (the shape of a token answer). */
function uploadBody(session, now = Date.now()) {
  return {
    access_token: session.accessToken,
    refresh_token: session.refreshToken || null,
    expires_in: session.expiresAt ? Math.max(1, Math.round((session.expiresAt - now) / 1000)) : null,
    workspace_id: session.workspaceId || null,
    workspace_name: session.workspaceName || null,
  };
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
  const isLinked = (service) => LINKED.includes(service);

  function accounts() {
    const out = {};
    for (const service of Object.keys(REFRESHES)) {
      const session = tokens.get(service);
      out[service] = session
        ? { connected: true, ...(service === 'notion' || service === 'toggl' ? { workspaceName: session.workspaceName || '' } : {}) }
        : { connected: false, expired: !!flags.get(`expired.${service}`) };
    }
    return out;
  }

  // ---------- the server's copy of the Notion and ClickUp sign-ins (/tokens) ----------

  async function tokensCall(method, sub, body, tok) {
    const headers = { Accept: 'application/json', Authorization: `Bearer ${tok}` };
    if (body) headers['Content-Type'] = 'application/json';
    let response;
    try {
      response = await fetchImpl(new URL(`/tokens${sub ? `/${sub}` : ''}`, authUrl), {
        method,
        headers,
        body: body ? JSON.stringify(body) : undefined,
      });
    } catch (err) {
      throw new Error(`Network error reaching the Planner server: ${err.message}`, { cause: err });
    }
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
    const before = tokens.get(service);
    const next = linkedSession(entry);
    tokens.set(service, next);
    flags.set(`expired.${service}`, false);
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
    if (!tokens.get('google')) return false;
    for (const service of LINKED) {
      if (!flags.get(`unlink.${service}`)) continue;
      const { status } = await serverCall('DELETE', service);
      if (status !== 200) return false;
      flags.set(`unlink.${service}`, false);
    }
    const { status, data } = await serverCall('GET', '');
    if (status !== 200 || !data || typeof data !== 'object') return false;
    for (const service of LINKED) {
      const entry = data[service];
      const local = tokens.get(service);
      if (entry && typeof entry.access_token === 'string' && entry.access_token) {
        const same = local && local.server && local.accessToken === entry.access_token && local.expiresAt === (entry.expires_at ?? null);
        if (!same) adopt(service, entry);
      } else if (Array.isArray(data.expired) && data.expired.includes(service)) {
        if (local) expire(service);
      } else if (local && !local.server) {
        // Signed in on this PC before the server kept sign-ins: hand it over once.
        await upload(service, local);
      } else if (local) {
        // Disconnected on another device.
        tokens.set(service, null);
        onChange({ service, reason: 'signedOut' });
      }
    }
    return true;
  }

  let syncing = null;
  /** Takes the Notion and ClickUp sign-ins from the server (start, focus, after a sign-in). */
  function sync() {
    if (!syncing) {
      syncing = doSync().finally(() => {
        syncing = null;
      });
    }
    return syncing;
  }

  async function signIn(service) {
    if (!Object.hasOwn(REFRESHES, service)) throw new Error('Unknown service');
    if (KEYED.includes(service)) throw new Error('Use connectKey');
    // Notion and ClickUp are kept per Google account, so Google comes first.
    if (isLinked(service) && !tokens.get('google')) throw new Error('Sign-in failed (google_required)');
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
      if (isLinked(service)) {
        flags.set(`unlink.${service}`, false);
        // Until the server has it, the session keeps its refresh token; sync() uploads it later.
        try {
          await upload(service, tokens.get(service));
        } catch {
          // Offline for now.
        }
      }
      onChange({ service, reason: 'signedIn' });
      return accounts()[service];
    } finally {
      listener.cancel();
      if (pending === listener) pending = null;
    }
  }

  /**
   * Connects a service with a key (Toggl's API token): Toggl checks it, the server keeps it.
   * Throws `Error('KEY_REFUSED')` when Toggl refuses it.
   */
  async function connectKey(service, key) {
    if (!KEYED.includes(service)) throw new Error('Unknown service');
    if (typeof key !== 'string' || !/^[A-Za-z0-9_-]{8,200}$/.test(key.trim())) throw new Error('KEY_REFUSED');
    if (!tokens.get('google')) throw new Error('Sign-in failed (google_required)');
    const clean = key.trim();
    let response;
    try {
      response = await fetchImpl(TOGGL_ME, { headers: { Accept: 'application/json', Authorization: togglAuthorization(clean) } });
    } catch (err) {
      throw new Error(`Network error reaching Toggl: ${err.message}`, { cause: err });
    }
    if (response.status === 401 || response.status === 403) throw new Error('KEY_REFUSED');
    if (response.status !== 200) throw new Error(`Toggl: HTTP ${response.status}`);
    const me = await response.json().catch(() => ({}));
    const session = { accessToken: clean, refreshToken: null, expiresAt: null, workspaceName: String(me.email || me.fullname || '').slice(0, 300) };
    tokens.set(service, session);
    flags.set(`expired.${service}`, false);
    flags.set(`unlink.${service}`, false);
    try {
      await upload(service, session);
    } catch {
      // Offline for now: sync() uploads it later.
    }
    onChange({ service, reason: 'signedIn' });
    return accounts()[service];
  }

  function cancelSignIn() {
    pending?.cancel();
  }

  async function signOut(service) {
    if (isLinked(service)) {
      // Disconnects every device. If the server can't be reached now, the next sync does it.
      const done = await serverCall('DELETE', service).then(
        (result) => result.status === 200,
        () => false,
      );
      flags.set(`unlink.${service}`, !done);
    } else {
      // The server's Notion and ClickUp sign-ins belong to this Google account: they leave with it
      // here and come back with the next Google sign-in.
      for (const linked of LINKED) if (tokens.get(linked)?.server) tokens.set(linked, null);
    }
    tokens.set(service, null);
    flags.set(`expired.${service}`, false);
    onChange({ service, reason: 'signedOut' });
  }

  function expire(service) {
    tokens.set(service, null);
    flags.set(`expired.${service}`, true);
    onChange({ service, reason: 'expired' });
  }

  async function doRefreshLinked(service, failedToken) {
    const current = tokens.get(service);
    if (!current) return null;
    if (!current.server && !(await upload(service, current))) throw new Error(`Could not renew the ${service} sign-in`);
    if (service === 'clickup' || service === 'toggl') {
      // ClickUp tokens and Toggl keys don't expire; another device may have connected again with a new one.
      await sync();
      const latest = tokens.get(service);
      return latest && latest.accessToken !== failedToken ? latest.accessToken : null;
    }
    const { status, data } = await serverCall('POST', `${service}/refresh`, failedToken ? { access_token: failedToken } : {});
    if (status === 200 && data && data.access_token) return adopt(service, data);
    if (status === 410) {
      expire(service);
      return null;
    }
    throw new Error(`Could not renew the ${service} sign-in (${(data && data.error) || `HTTP ${status}`})`);
  }

  async function doRefresh(service, failedToken) {
    if (isLinked(service)) return doRefreshLinked(service, failedToken);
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
      refreshing[service] = doRefresh(service, failedToken).finally(() => {
        delete refreshing[service];
      });
    }
    return refreshing[service];
  }

  /** The access token to use now, renewed first when it expires within 5 minutes. */
  async function token(service) {
    const current = tokens.get(service);
    if (!current) return null;
    const soon = current.expiresAt && current.expiresAt - now() < RENEW_EARLY_MS;
    if (soon && isLinked(service)) {
      // The server renews Notion when it hands it out.
      try {
        await sync();
      } catch {
        return current.accessToken;
      }
      return tokens.get(service)?.accessToken || null;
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

  /** The stored refresh token (for the server's calendar sync only; never sent to the window). */
  const refreshToken = (service) => (tokens.get(service) || {}).refreshToken || null;

  return { accounts, signIn, connectKey, cancelSignIn, signOut, token, refresh, refreshToken, sync };
}

module.exports = { AUTH_SERVER_URL, KEYED, LINKED, togglAuthorization, SIGN_IN_CANCELLED, createAuth, createPkce, linkedSession, listenForCallback, sessionFrom, uploadBody };
