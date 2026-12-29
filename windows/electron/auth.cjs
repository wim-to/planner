// Sign-in with Google, Notion, ClickUp and Toggl Track on Windows, and keeping the sign-ins fresh.
//
// The app never holds a client secret: the sign-in server (worker/ in this repository, at
// https://planner.wim.to) swaps the one-time code for tokens. Flow, see docs/sign-in-setup.md:
//  1. Make a random verifier and listen on a free port on 127.0.0.1 (this PC only).
//  2. Open <server>/auth/<service>/start?platform=windows&port=…&challenge=sha256(verifier).
//  3. The browser comes back to http://127.0.0.1:<port>/callback?service=…&code=…&state=….
//  4. Post {code, state, verifier} to <server>/auth/<service>/token.
//  5. The main Google account (the identity, spec section 3) is kept on this PC (tokens.cjs) and
//     renewed ~5 minutes before it expires and on a 401 (POST {refresh_token} to
//     /auth/google/refresh). If the server refuses the refresh token, it is marked "sign in again".
//  6. Every other account follows the main Google account (spec section 3, "Connections" and
//     "Several accounts per connection"): extra Google accounts, Notion, ClickUp and Toggl Track,
//     several per service. After a sign-in the token answer is handed to the server (POST
//     /tokens/<service>); on start, on focus and when a token is close to expiry the app takes them
//     from there (GET /tokens). A Notion or extra-Google 401 asks the server to renew
//     (POST /tokens/<service>/<acct>/refresh); ClickUp and Toggl tokens don't expire, so a refused
//     one only looks for a newer one with GET /tokens. This PC keeps only their access tokens.
//     A Notion or ClickUp sign-in from before the server kept them is uploaded once (PUT) as
//     account 0. Toggl Track is connected with the API token the user types (connectKey): checked
//     with Toggl's /me, then kept by the server the same way.
//
// Electron-free (browser, storage and fetch are passed in), so it is unit tested in auth.test.cjs.

const crypto = require('crypto');
const http = require('http');

const AUTH_SERVER_URL = 'https://planner.wim.to';
const SIGN_IN_TIMEOUT_MS = 10 * 60 * 1000;
const RENEW_EARLY_MS = 5 * 60 * 1000;
const SIGN_IN_CANCELLED = 'SIGN_IN_CANCELLED';
const SERVICES = ['google', 'notion', 'clickup', 'toggl'];
/** The services whose accounts the Planner server keeps per main Google account (`google`: the extra ones). */
const LINKED = ['google', 'notion', 'clickup', 'toggl'];
/** The services with a sign-in from before the server kept several accounts (migrated once). */
const LEGACY = ['notion', 'clickup', 'toggl'];
/** Server accounts whose tokens expire; the server renews them. */
const SERVER_RENEWS = ['google', 'notion'];
/** Services connected with a key the user types instead of a sign-in page (Toggl's API token). */
const KEYED = ['toggl'];
const TOGGL_ME = 'https://api.track.toggl.com/api/v9/me';
const CLICKUP_USER = 'https://api.clickup.com/api/v2/user';
/** An account id the server gives out: "0" or "a" + 10 lowercase letters and digits. */
const isAcct = (value) => value === '0' || (typeof value === 'string' && /^a[a-z0-9]{10}$/.test(value));
/** The main Google account's id in the account lists and requests. */
const MAIN = 'main';

/** Toggl's Basic authorization for an API token. */
const togglAuthorization = (key) => `Basic ${Buffer.from(`${key}:api_token`).toString('base64')}`;

function createPkce(randomBytes = crypto.randomBytes) {
  const verifier = randomBytes(32).toString('base64url');
  const challenge = crypto.createHash('sha256').update(verifier).digest('base64url');
  return { verifier, challenge };
}

const PAGE_STRINGS = {
  en: { picked: 'You can close this tab and go back to Planner.', done: 'Signed in. You can close this tab and go back to Planner.', failed: 'Sign-in did not finish. Go back to Planner and try again.' },
  nl: { picked: 'Je kunt dit tabblad sluiten en teruggaan naar de Planner.', done: 'Aangemeld. Je kunt dit tabblad sluiten en teruggaan naar de Planner.', failed: 'Aanmelden is niet gelukt. Ga terug naar de Planner en probeer het opnieuw.' },
  fr: { picked: 'Vous pouvez fermer cet onglet et revenir à Planner.', done: 'Connecté. Vous pouvez fermer cet onglet et revenir à Planner.', failed: 'La connexion n’a pas abouti. Revenez à Planner et réessayez.' },
  de: { picked: 'Du kannst diesen Tab schließen und zu Planner zurückkehren.', done: 'Angemeldet. Du kannst diesen Tab schließen und zu Planner zurückkehren.', failed: 'Die Anmeldung wurde nicht abgeschlossen. Geh zurück zu Planner und versuche es erneut.' },
  es: { picked: 'Puedes cerrar esta pestaña y volver a Planner.', done: 'Sesión iniciada. Puedes cerrar esta pestaña y volver a Planner.', failed: 'No se completó el inicio de sesión. Vuelve a Planner e inténtalo de nuevo.' },
  it: { picked: 'Puoi chiudere questa scheda e tornare a Planner.', done: 'Accesso eseguito. Puoi chiudere questa scheda e tornare a Planner.', failed: 'L’accesso non è stato completato. Torna a Planner e riprova.' },
};

function callbackPage(locale, outcome) {
  const lang = String(locale || '').toLowerCase().split(/[-_]/)[0];
  const text = (PAGE_STRINGS[lang] || PAGE_STRINGS.en)[outcome];
  return `<!DOCTYPE html><html lang="${PAGE_STRINGS[lang] ? lang : 'en'}"><head><meta charset="utf-8"><title>Planner</title>
<style>body{font-family:'Segoe UI Variable Text','Segoe UI',system-ui,sans-serif;margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#f3f3f3;color:#1b1b1b}p{max-width:24rem;text-align:center;font-size:15px;line-height:1.5}@media (prefers-color-scheme:dark){body{background:#202020;color:#f3f3f3}}</style>
</head><body><p>${text}</p></body></html>`;
}

/**
 * The challenge of the sign-in that the `state` of an answer belongs to (`base64url(json).signature`,
 * worker/src/oauth.js; as Android's AuthServer.challengeOf), or null when it can't be read that way.
 */
function challengeOf(state) {
  try {
    const { c } = JSON.parse(Buffer.from(String(state).split('.')[0], 'base64url').toString('utf8'));
    return typeof c === 'string' ? c : null;
  } catch {
    return null;
  }
}

/**
 * Listens on a free 127.0.0.1 port for one GET /callback. `result` resolves with
 * { service, code, state } or { error }, and rejects on timeout or cancel(). An answer of another
 * sign-in than the one with `challenge` (any program or page can call this address) changes nothing.
 */
function listenForCallback({ locale = () => 'en', timeoutMs = SIGN_IN_TIMEOUT_MS, challenge = null } = {}) {
  let settle;
  const result = new Promise((resolve, reject) => {
    settle = { resolve, reject };
  });
  result.catch(() => {});
  let done = false;
  let timer;
  const server = http.createServer((req, res) => {
    let url;
    try {
      url = new URL(req.url, 'http://127.0.0.1');
    } catch {
      // Not an address (such as "//"): not Planner's own page that comes back.
      res.writeHead(400).end();
      return;
    }
    if (req.method !== 'GET' || url.pathname !== '/callback' || done) {
      res.writeHead(404).end();
      return;
    }
    const code = url.searchParams.get('code');
    const state = url.searchParams.get('state');
    if (challenge && challengeOf(state) !== challenge) {
      res.writeHead(400).end();
      return;
    }
    const ok = !!code && !!state;
    res.writeHead(200, {
      'Content-Type': 'text/html; charset=utf-8',
      'Cache-Control': 'no-store',
      'Content-Security-Policy': "default-src 'none'; style-src 'unsafe-inline'",
    });
    // Google's file picker (`drive`) comes back the same way as a sign-in, also when nothing was chosen.
    const service = url.searchParams.get('service');
    res.end(callbackPage(locale(), service === 'drive' ? 'picked' : ok ? 'done' : 'failed'));
    finish(() =>
      settle.resolve(
        ok ? { service, code, state, ...(service === 'drive' ? { picked: url.searchParams.get('picked_file_ids') || '' } : {}) } : { error: url.searchParams.get('error') || 'invalid_callback' },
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

/** The e-mail address in a Google id_token (a JWT; only read, the server checked it), or ''. */
function emailFromIdToken(idToken) {
  if (typeof idToken !== 'string') return '';
  try {
    const payload = JSON.parse(Buffer.from(idToken.split('.')[1] || '', 'base64url').toString('utf8'));
    return typeof payload.email === 'string' ? payload.email.slice(0, 300) : '';
  } catch {
    return '';
  }
}

const plainEmail = (value) => (typeof value === 'string' && value.includes('@') ? value.trim().slice(0, 300) : '');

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
  if (service === 'google') {
    // The Planner server sends the address as `email`; an id_token is read for older answers.
    const email = plainEmail(data.email) || emailFromIdToken(data.id_token) || previous.email || '';
    if (email) session.email = email;
  }
  return session;
}

/**
 * The main Google account's e-mail when a new main sign-in is another account (`signed`: the
 * address signed in now or before the sign-in expired, `incoming`: the new one), else null. Every
 * other account hangs off the main one, so another account would leave them all behind.
 */
function otherMain(signed, incoming) {
  if (!signed || !incoming || !signed.includes('@') || !incoming.includes('@')) return null;
  return signed.trim().toLowerCase() === incoming.trim().toLowerCase() ? null : signed;
}

/**
 * What a main Google sign-in is to the data this PC still holds: 'new' when no main account was
 * here (signed out before), 'same' when the sign-in that expired was this e-mail address, and
 * 'unknown' when a sign-in had expired and one of the two addresses is not known. Only 'same'
 * may keep what the PC holds; another account is refused before this (otherMain).
 */
function mainOwner(hadMain, signed, incoming) {
  if (!hadMain) return 'new';
  const known = (x) => typeof x === 'string' && x.includes('@');
  return known(signed) && known(incoming) && signed.trim().toLowerCase() === incoming.trim().toLowerCase() ? 'same' : 'unknown';
}

/** A local account entry for a server answer ({acct, access_token, expires_at, workspace_*}). */
function accountFrom(entry, acct = entry.acct) {
  return {
    acct,
    accessToken: entry.access_token,
    expiresAt: typeof entry.expires_at === 'number' ? entry.expires_at : null,
    name: typeof entry.workspace_name === 'string' ? entry.workspace_name : '',
    workspaceId: entry.workspace_id || null,
  };
}

/** The accounts with the one a hand-over (PUT) answered: the server says which id it has. */
function takeIn(list, data) {
  const item = accountFrom(data, isAcct(data.acct) ? data.acct : '0');
  return [item, ...list.filter((a) => a.acct !== item.acct)];
}

/** What PUT /tokens/<service> gets for a sign-in from before the server kept them (a token answer). */
function uploadBody(session, now = Date.now()) {
  return {
    access_token: session.accessToken,
    refresh_token: session.refreshToken || null,
    expires_in: session.expiresAt ? Math.max(1, Math.round((session.expiresAt - now) / 1000)) : null,
    workspace_id: session.workspaceId || null,
    workspace_name: session.workspaceName || null,
  };
}

/** The account lists of a GET /tokens answer; an answer from a server before accounts gives account 0. */
function remoteAccounts(data, service) {
  const raw = data && data.accounts && Array.isArray(data.accounts[service]) ? data.accounts[service] : data && data[service] && service !== 'google' ? [{ ...data[service], acct: '0' }] : [];
  return raw.filter((e) => e && isAcct(e.acct) && typeof e.access_token === 'string' && e.access_token).map((e) => accountFrom(e));
}

/**
 * A list after a sign-in or sync: `fresh` accounts, plus the local ones that expired (kept with
 * "Aanmelding verlopen" until disconnected or connected again under the same name).
 */
function mergeExpired(fresh, local, expiredAccts = []) {
  const names = new Set(fresh.map((a) => a.name).filter(Boolean));
  const out = [...fresh];
  for (const item of local) {
    if (out.some((a) => a.acct === item.acct)) continue;
    if (!item.expired && !expiredAccts.includes(item.acct)) continue;
    // Another one with the same name only counts as this one when the server doesn't name this one as ended.
    if (item.name && names.has(item.name) && !expiredAccts.includes(item.acct)) continue;
    out.push({ acct: item.acct, accessToken: null, expiresAt: null, name: item.name || '', workspaceId: item.workspaceId || null, expired: true });
  }
  return out;
}

/** Error codes of the server that the UI translates (shown, e.g., as "Dit is al je hoofdaccount"). */
function addError(status, data) {
  const code = (data && data.error) || `HTTP ${status}`;
  if (code === 'main_account') return new Error('MAIN_ACCOUNT');
  if (code === 'too_many_accounts') return new Error('TOO_MANY_ACCOUNTS');
  return new Error(`Sign-in failed (${code})`);
}

/**
 * The sign-ins for every service.
 *  - tokens: tokens.cjs store; flags: {get(key), set(key, value)} for the "sign in again" marks
 *    and the disconnects that still have to reach the server
 *  - openBrowser(url), onChange({service, acct?, reason})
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
  /** The file picker waiting in the browser; another choice, or a sign-in, doesn't touch it. */
  let picking = null;
  const refreshing = {};
  let syncing = null;
  // Counts the accounts connected and disconnected here, see doSync.
  let changed = 0;
  // Goes up with every main sign-in and sign-out: an answer for the account before it is not kept.
  let session = 0;
  const alive = () => {
    const at = session;
    return () => at === session;
  };
  function switchSession() {
    session += 1;
    for (const k of Object.keys(refreshing)) delete refreshing[k];
    syncing = null;
  }
  const isMain = (service, acct) => service === 'google' && (acct == null || acct === MAIN);

  // The local copies.

  /** A sign-in from before the server kept several accounts, shown as account 0 until migrated. */
  function legacyItem(service) {
    if (!LEGACY.includes(service)) return null;
    const s = tokens.get(service);
    if (!s) return null;
    return { acct: '0', accessToken: s.accessToken, expiresAt: s.expiresAt ?? null, name: s.workspaceName || '', workspaceId: s.workspaceId || null, legacy: true };
  }

  /** The accounts of a service on this PC, account 0 first. */
  function listOf(service) {
    const stored = tokens.getList(service);
    const list = stored ? [...stored] : [];
    const legacy = legacyItem(service);
    if (legacy && !list.some((a) => a.acct === '0')) list.unshift(legacy);
    return list;
  }

  const findAccount = (service, acct) => listOf(service).find((a) => a.acct === acct && !a.expired && a.accessToken) || null;

  function saveList(service, list) {
    tokens.setList(service, list.filter((a) => !a.legacy).map(({ legacy: _legacy, ...rest }) => rest));
  }

  function upsert(service, item) {
    const list = listOf(service).filter((a) => !a.legacy || a.acct !== item.acct);
    const at = list.findIndex((a) => a.acct === item.acct);
    const next = at === -1 ? [...list, item] : list.map((a, i) => (i === at ? item : a));
    saveList(service, mergeExpired(next.filter((a) => !a.expired), next.filter((a) => a.expired)));
    if (item.acct === '0' && LEGACY.includes(service)) tokens.set(service, null);
  }

  function pendingUnlinks(service) {
    const value = flags.get(`unlink.${service}`);
    if (value === true) return ['0'];
    return Array.isArray(value) ? value.filter(isAcct) : [];
  }

  function accounts() {
    const main = tokens.get('google');
    const out = {
      google: main ? { connected: true } : { connected: false, expired: !!flags.get('expired.google') },
      list: {},
    };
    for (const service of LINKED) {
      const list = main ? listOf(service) : [];
      const items = list.map((a) => ({ acct: a.acct, name: a.name || '', ...(a.expired ? { expired: true } : {}) }));
      // The main Google account comes first in Google's list.
      out.list[service] = service === 'google' && main ? [{ acct: MAIN, name: main.email || '', main: true }, ...items] : items;
      if (service === 'google') continue;
      const live = list.filter((a) => !a.expired);
      out[service] = live.length ? { connected: true, workspaceName: live[0].name || '' } : { connected: false, expired: list.some((a) => a.expired) };
    }
    return out;
  }

  // The Planner server (/tokens).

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

  /** A /tokens call with the main Google token, renewed and retried once on 401. */
  async function serverCall(method, sub, body) {
    const tok = await token('google');
    if (!tok) return { status: 401, data: { error: 'not_signed_in' } };
    const result = await tokensCall(method, sub, body, tok);
    if (result.status !== 401) return result;
    const renewed = await refresh('google', tok);
    return renewed ? tokensCall(method, sub, body, renewed) : result;
  }

  async function doSync() {
    if (!tokens.get('google')) return false;
    const same = alive();
    for (const service of LINKED) {
      const accts = pendingUnlinks(service);
      for (const acct of accts) {
        // Connected again while the ones before it were sent.
        if (!pendingUnlinks(service).includes(acct)) continue;
        const { status } = await serverCall('DELETE', `${service}/${acct}`);
        if (status !== 200 || !same()) return false;
        flags.set(`unlink.${service}`, pendingUnlinks(service).filter((x) => x !== acct));
      }
    }
    const at = changed;
    const { status, data } = await serverCall('GET', '');
    if (status !== 200 || !data || typeof data !== 'object' || !same()) return false;
    // Connected or disconnected here while the server answered: that answer may not know it yet.
    if (at !== changed) return doSync();
    const expired = Array.isArray(data.expiredAccounts) ? data.expiredAccounts : [];
    for (const service of LINKED) {
      let remote = remoteAccounts(data, service);
      const legacy = tokens.get(service) && LEGACY.includes(service) ? tokens.get(service) : null;
      if (legacy && !legacy.server && !remote.some((a) => a.acct === '0')) {
        // Signed in on this PC before the server kept sign-ins: hand it over once (with its refresh token).
        const up = await serverCall('PUT', service, uploadBody(legacy, now()));
        if (!same()) return false;
        if (up.status === 200 && up.data && up.data.access_token) remote = takeIn(remote, up.data);
        else continue;
      }
      if (legacy) tokens.set(service, null);
      const local = listOf(service).filter((a) => !a.legacy);
      const gone = expired.filter((x) => x && x.service === service).map((x) => x.acct);
      if (legacy && legacy.server && !remote.some((a) => a.acct === '0') && Array.isArray(data.expired) && data.expired.includes(service)) gone.push('0');
      const legacyAsLocal = legacy && legacy.server ? [{ acct: '0', name: legacy.workspaceName || '' }] : [];
      const next = mergeExpired(remote, [...local, ...legacyAsLocal], gone);
      const before = JSON.stringify(tokens.getList(service) || []);
      saveList(service, next);
      if (JSON.stringify(next) !== before) {
        for (const a of next) if (!local.some((l) => l.acct === a.acct && !l.expired) && !a.expired) onChange({ service, acct: a.acct, reason: 'signedIn' });
        for (const l of local) if (!l.expired && !next.some((a) => a.acct === l.acct && !a.expired)) onChange({ service, acct: l.acct, reason: gone.includes(l.acct) ? 'expired' : 'signedOut' });
      }
    }
    return true;
  }

  /** Takes every account of this Google account from the server (start, focus, after a sign-in). */
  function sync() {
    if (!syncing) {
      const run = doSync().finally(() => {
        if (syncing === run) syncing = null;
      });
      syncing = run;
    }
    return syncing;
  }

  /** Hands a new account to the server and keeps its access token. Returns {acct, name}. */
  async function addAccount(service, body, same) {
    // Signed out (or into another main account) meanwhile: the new account must not end up there.
    if (!same()) throw new Error('Sign-in failed (google_required)');
    const { status, data } = await serverCall('POST', service, body);
    if (!same()) throw new Error('Sign-in failed (google_required)');
    if (status !== 200 || !data || !data.access_token || !isAcct(data.acct)) throw addError(status, data);
    const item = accountFrom(data);
    changed += 1;
    // A disconnect of this id that still waits for the server would take it away again, everywhere.
    if (pendingUnlinks(service).includes(item.acct)) flags.set(`unlink.${service}`, pendingUnlinks(service).filter((x) => x !== item.acct));
    upsert(service, item);
    onChange({ service, acct: item.acct, reason: 'signedIn' });
    return { acct: item.acct, name: item.name };
  }

  /** ClickUp's user for a new ClickUp token: who it is (account_key) and its label (workspace_name). */
  async function clickUpWho(accessToken) {
    let response;
    try {
      response = await fetchImpl(CLICKUP_USER, { headers: { Accept: 'application/json', Authorization: accessToken } });
    } catch (err) {
      throw new Error(`Network error reaching ClickUp: ${err.message}`, { cause: err });
    }
    const data = await response.json().catch(() => ({}));
    const user = (data && data.user) || {};
    if (response.status !== 200 || user.id == null) throw new Error(`Sign-in failed (clickup_user)`);
    return { account_key: String(user.id), workspace_name: String(user.email || user.username || '').slice(0, 300) };
  }

  /**
   * Signs in. `google` without `add` is the main account; with `{add: true}` an extra Google
   * account. Notion and ClickUp always add an account (an account that is already connected is
   * replaced). Resolves with the main account's state, or {acct, name} of the added account.
   */
  async function signIn(service, { add = false } = {}) {
    if (!SERVICES.includes(service)) throw new Error('Unknown service');
    if (KEYED.includes(service)) throw new Error('Use connectKey');
    const main = isMain(service) && !add;
    // Every other account is kept per main Google account, so that one comes first.
    if (!main && !tokens.get('google')) throw new Error('Sign-in failed (google_required)');
    const same = alive();
    pending?.cancel();
    const { verifier, challenge } = createPkce();
    const listener = listenForCallback({ locale, timeoutMs, challenge });
    pending = listener;
    try {
      const port = await listener.ready;
      const start = new URL(`/auth/${service}/start`, authUrl);
      start.searchParams.set('platform', 'windows');
      start.searchParams.set('port', String(port));
      start.searchParams.set('challenge', challenge);
      // An extra Google account: the server asks for fewer scopes, so it can't act as a Planner account.
      if (service === 'google' && add) start.searchParams.set('extra', '1');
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
      if (main) {
        const signedIn = sessionFrom('google', data, {}, now());
        const signed = tokens.get('google')?.email || flags.get('main.email');
        const other = otherMain(signed, signedIn.email);
        if (other) throw new Error(`Sign-in failed (OTHER_MAIN_ACCOUNT ${other})`);
        // Whether what this PC still holds is this account's (the store clears it otherwise).
        const owner = mainOwner(!!tokens.get('google') || flags.get('expired.google') === true, signed, signedIn.email);
        switchSession();
        tokens.set('google', signedIn);
        flags.set('expired.google', false);
        flags.set('main.email', signedIn.email || null);
        onChange({ service, acct: MAIN, reason: 'signedIn' });
        return { ...accounts().google, owner };
      }
      const body = { ...data };
      if (service === 'clickup') Object.assign(body, await clickUpWho(data.access_token));
      return await addAccount(service, body, same);
    } finally {
      listener.cancel();
      if (pending === listener) pending = null;
    }
  }

  /**
   * Google's own file picker in the browser, for an event's attachments. Resolves with the chosen
   * files [{fileUrl, title, mimeType}], or null when nothing was chosen. The server reads the names
   * (worker/src/drive.js); this PC never holds a token for Drive.
   */
  async function pickDriveFiles() {
    if (!tokens.get('google')) throw new Error('Sign-in failed (google_required)');
    picking?.cancel();
    const { verifier, challenge } = createPkce();
    const listener = listenForCallback({ locale, timeoutMs, challenge });
    picking = listener;
    try {
      const start = new URL('/auth/google/start', authUrl);
      start.searchParams.set('platform', 'windows');
      start.searchParams.set('port', String(await listener.ready));
      start.searchParams.set('challenge', challenge);
      start.searchParams.set('pick', '1');
      await openBrowser(start.toString());
      const answer = await listener.result.catch(() => ({ error: 'access_denied' }));
      if (answer.error === 'access_denied') return null;
      if (answer.error || answer.service !== 'drive') throw new Error(`Drive: ${answer.error || 'invalid_callback'}`);
      if (!answer.picked) return null;
      const { status, data } = await postJson(fetchImpl, new URL('/auth/google/files', authUrl), { code: answer.code, state: answer.state, verifier, picked: answer.picked });
      if (status !== 200 || !Array.isArray(data.files)) throw new Error(`Drive: ${data.error || `HTTP ${status}`}`);
      return data.files;
    } finally {
      listener.cancel();
      if (picking === listener) picking = null;
    }
  }

  /**
   * Adds a Toggl account with the API token the user typed: Toggl checks it, the server keeps it.
   * Throws `Error('KEY_REFUSED')` when Toggl refuses it. Resolves with {acct, name}.
   */
  async function connectKey(service, key) {
    if (!KEYED.includes(service)) throw new Error('Unknown service');
    if (typeof key !== 'string' || !/^[A-Za-z0-9_-]{8,200}$/.test(key.trim())) throw new Error('KEY_REFUSED');
    if (!tokens.get('google')) throw new Error('Sign-in failed (google_required)');
    const same = alive();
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
    const body = {
      access_token: clean,
      account_key: me.id != null ? String(me.id) : null,
      workspace_name: String(me.email || me.fullname || '').slice(0, 300),
    };
    return addAccount(service, body, same);
  }

  function cancelSignIn() {
    pending?.cancel();
  }

  /**
   * Signs out of the main Google account (`signOut('google')`): only this PC's copies of every
   * account go, they come back with the next sign-in. Any other account (`signOut(service, acct)`)
   * is disconnected on every device; if the server can't be reached now, the next sync does it.
   */
  async function signOut(service, acct) {
    if (!SERVICES.includes(service)) throw new Error('Unknown service');
    if (isMain(service, acct)) {
      switchSession();
      // Every other sign-in goes, also one the server never got, and a disconnect that still
      // waited: the next main account must not get the one or lose an account to the other.
      for (const linked of LINKED) {
        tokens.setList(linked, null);
        flags.set(`unlink.${linked}`, null);
      }
      for (const legacy of LEGACY) tokens.set(legacy, null);
      tokens.set('google', null);
      flags.set('expired.google', false);
      flags.set('main.email', null);
      onChange({ service, acct: MAIN, reason: 'signedOut' });
      return;
    }
    const id = acct ?? '0';
    if (!isAcct(id)) throw new Error('Invalid account');
    const same = alive();
    const done = await serverCall('DELETE', `${service}/${id}`).then(
      (result) => result.status === 200,
      () => false,
    );
    if (!same()) return;
    changed += 1;
    if (!done) flags.set(`unlink.${service}`, [...new Set([...pendingUnlinks(service), id])]);
    if (id === '0' && LEGACY.includes(service)) tokens.set(service, null);
    saveList(
      service,
      listOf(service).filter((a) => a.acct !== id),
    );
    onChange({ service, acct: id, reason: 'signedOut' });
  }

  function expire(service, acct) {
    if (isMain(service, acct)) {
      // Signing in again must be the same account; the address stays for that check.
      const email = tokens.get('google')?.email;
      if (email) flags.set('main.email', email);
      tokens.set('google', null);
      flags.set('expired.google', true);
    } else {
      if (acct === '0' && LEGACY.includes(service)) tokens.set(service, null);
      saveList(
        service,
        listOf(service).map((a) => (a.acct === acct ? { ...a, accessToken: null, expiresAt: null, expired: true } : a)),
      );
    }
    onChange({ service, acct: isMain(service, acct) ? MAIN : acct, reason: 'expired' });
  }

  async function doRefreshLinked(service, failedToken, acct) {
    const same = alive();
    let current = findAccount(service, acct);
    if (!current) return null;
    if (current.legacy) {
      // A sign-in from before the server kept them: the sync uploads it first.
      await sync();
      if (!same()) return null;
      current = findAccount(service, acct);
      if (!current || current.legacy) throw new Error(`Could not renew the ${service} sign-in`);
      if (current.accessToken !== failedToken) return current.accessToken;
    }
    if (!SERVER_RENEWS.includes(service)) {
      // ClickUp tokens and Toggl keys don't expire; another device may have connected again with a new one.
      await sync();
      if (!same()) return null;
      const latest = findAccount(service, acct);
      return latest && latest.accessToken !== failedToken ? latest.accessToken : null;
    }
    const { status, data } = await serverCall('POST', `${service}/${acct}/refresh`, failedToken ? { access_token: failedToken } : {});
    if (!same()) return null;
    if (status === 200 && data && data.access_token) {
      const item = { ...current, ...accountFrom(data, acct) };
      upsert(service, item);
      return item.accessToken;
    }
    if (status === 410) {
      expire(service, acct);
      return null;
    }
    throw new Error(`Could not renew the ${service} sign-in (${(data && data.error) || `HTTP ${status}`})`);
  }

  async function doRefreshMain() {
    const same = alive();
    const current = tokens.get('google');
    if (!current) return null;
    if (!current.refreshToken) {
      expire('google');
      return null;
    }
    const { status, data } = await postJson(fetchImpl, new URL('/auth/google/refresh', authUrl), {
      refresh_token: current.refreshToken,
    });
    // Signed out meanwhile: the renewed token must not sign this device in again.
    if (!same()) return null;
    if (status === 200 && data.access_token) {
      tokens.set('google', sessionFrom('google', data, current, now()));
      return data.access_token;
    }
    if (status === 400) {
      expire('google');
      return null;
    }
    throw new Error(`Could not renew the google sign-in (${data.error || `HTTP ${status}`})`);
  }

  /**
   * A fresh access token after `failedToken` was refused (or null: sign in again). `acct` is the
   * account (missing: the main Google account, or account 0). Shared per account.
   */
  function refresh(service, failedToken, acct) {
    const main = isMain(service, acct);
    const id = main ? MAIN : (acct ?? '0');
    const current = main ? tokens.get('google') : findAccount(service, id);
    if (current && failedToken && current.accessToken !== failedToken) return Promise.resolve(current.accessToken);
    const key = `${service}:${id}`;
    if (!refreshing[key]) {
      const run = (main ? doRefreshMain() : doRefreshLinked(service, failedToken, id)).finally(() => {
        if (refreshing[key] === run) delete refreshing[key];
      });
      refreshing[key] = run;
    }
    return refreshing[key];
  }

  /** The access token to use now for an account, renewed first when it expires within 5 minutes. */
  async function token(service, acct) {
    if (isMain(service, acct)) {
      const current = tokens.get('google');
      if (!current) return null;
      if (current.expiresAt && current.expiresAt - now() < RENEW_EARLY_MS) {
        try {
          return (await refresh('google', current.accessToken)) || null;
        } catch {
          return current.accessToken;
        }
      }
      return current.accessToken;
    }
    const id = acct ?? '0';
    if (!isAcct(id)) return null;
    const current = findAccount(service, id);
    if (!current) return null;
    if (current.expiresAt && current.expiresAt - now() < RENEW_EARLY_MS && !current.legacy) {
      // The server renews Notion and the extra Google accounts when it hands them out.
      try {
        await sync();
      } catch {
        return current.accessToken;
      }
      return findAccount(service, id)?.accessToken || null;
    }
    return current.accessToken;
  }

  /** The main Google refresh token (for the server's calendar sync only; never sent to the window). */
  const refreshToken = (service) => (service === 'google' ? (tokens.get('google') || {}).refreshToken || null : null);

  return { accounts, signIn, pickDriveFiles, connectKey, cancelSignIn, signOut, token, refresh, refreshToken, sync, alive };
}

module.exports = { AUTH_SERVER_URL, KEYED, LINKED, MAIN, SIGN_IN_CANCELLED, accountFrom, createAuth, createPkce, emailFromIdToken, isAcct, listenForCallback, mainOwner, mergeExpired, otherMain, sessionFrom, togglAuthorization, uploadBody };
