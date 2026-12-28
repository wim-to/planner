// The one network door for the Planner window: the renderer asks for "service + path + query +
// body", this module checks the request, builds the URL on a fixed host per service, adds the
// sign-in token (which the renderer never sees) and retries once with a renewed token on 401.
//
// Hosts (and nothing else): Google Calendar and Google Tasks (both www.googleapis.com, with a
// Google sign-in), Google Contacts (people.googleapis.com, read only, the same sign-in), the Notion API, the ClickUp API, the Toggl Track API (read, edit and delete
// time entries) and the Planner server's /sync/ documents, /calsync/ (calendar sync on the server),
// /push/timer (timer notifications on the phones), /gtasktimes/ (the Google Tasks times test) and
// /places/ (place suggestions for an event's location), these five always with the main Google
// account. `req.acct` picks the account (spec section 3, "Several accounts per connection"):
// missing or "main" is the main Google account for google/gtasks/contacts, missing is account "0" for
// Notion, ClickUp and Toggl. Electron-free, unit tested in apiRequest.test.cjs.

const { retryWait } = require('./retry.cjs');

const BASES = {
  google: 'https://www.googleapis.com/calendar/v3/',
  gtasks: 'https://www.googleapis.com/tasks/v1/',
  contacts: 'https://people.googleapis.com/v1/',
  notion: 'https://api.notion.com/v1/',
  clickup: 'https://api.clickup.com/api/v2/',
  toggl: 'https://api.track.toggl.com/api/v9/',
  sync: 'https://planner.wim.to/sync/',
  calsync: 'https://planner.wim.to/calsync/',
  push: 'https://planner.wim.to/push/',
  gtasktimes: 'https://planner.wim.to/gtasktimes/',
  places: 'https://planner.wim.to/places/',
};
const NOTION_VERSION = '2022-06-28';
// Database views (the order of a database's columns) came to Notion's API in 2026, under a newer version.
const NOTION_VIEWS_VERSION = '2026-03-11';
/** The Notion-Version for a Notion path: the newer one for views, the usual one for everything else. */
const notionVersion = (path, newer = false) => (newer || path === 'views' || path.startsWith('views/') ? NOTION_VIEWS_VERSION : NOTION_VERSION);
const METHODS = {
  google: ['GET', 'POST', 'PATCH', 'DELETE'],
  gtasks: ['GET', 'POST', 'PATCH', 'DELETE'],
  // Google Contacts: guest suggestions only, never a change.
  contacts: ['GET'],
  notion: ['GET', 'POST', 'PATCH'],
  // ClickUp: DELETE only for one task (CLICKUP_DELETE), the task panel's Verwijderen.
  clickup: ['GET', 'PUT', 'POST', 'DELETE'],
  // Toggl Track: reading, starting and stopping a timer, and editing or deleting a time entry.
  toggl: ['GET', 'POST', 'PATCH', 'PUT', 'DELETE'],
  // DELETE only for `all`: "Delete your data from Planner's server".
  sync: ['GET', 'PUT', 'DELETE'],
  calsync: ['GET', 'PUT', 'POST', 'DELETE'],
  push: ['POST'],
  gtasktimes: ['GET', 'POST', 'PUT', 'DELETE'],
  places: ['POST'],
};
const SYNC_DOCS = ['settings', 'planning'];
const TOGGL_WRITES = {
  POST: /^workspaces\/\d+\/time_entries$/,
  PATCH: /^workspaces\/\d+\/time_entries\/\d+\/stop$/,
  PUT: /^workspaces\/\d+\/time_entries\/\d+$/,
  DELETE: /^workspaces\/\d+\/time_entries\/\d+$/,
};
// The one ClickUp delete: a task (DELETE task/<id>).
const CLICKUP_DELETE = /^task\/[A-Za-z0-9_-]+$/;
// The Planner server's own calls, signed with the Google sign-in.
const SERVER_SERVICES = ['sync', 'calsync', 'push', 'gtasktimes', 'places'];
// Services that use the Google sign-in.
const GOOGLE_ACCOUNT = ['gtasks', 'contacts', ...SERVER_SERVICES];
// The Google Contacts reads: your contacts, your organisation's directory, "other contacts" and
// the birthdays of the contacts behind Google's birthday events (their year, for the age), and your
// own name and photo for the account button (people/me, lib/profile.js).
const CONTACTS_PATHS = ['people/me', 'people/me/connections', 'people:listDirectoryPeople', 'otherContacts', 'people:batchGet'];
// The calendar sync calls: [method, path].
const CALSYNC = ['PUT token', 'DELETE token', 'GET status', 'POST run', 'POST clear'];
// Google Tasks times: connect (the pasted sign-in), read the times, write one task's time, forget.
const GTASKTIMES = ['POST connect', 'DELETE connect', 'GET tasks', 'PUT time', 'PUT deadline', 'PUT done'];
// Place suggestions: the suggestions while typing, then the chosen place's address.
const PLACES = ['autocomplete', 'pick', 'weather'];
const MAX_BODY = 512 * 1024;
const TOO_LARGE = 'Body too large';
/** An account id: "0" or one the Planner server gave out ("a" + 10 lowercase letters and digits). */
const ACCT_RE = /^(0|a[a-z0-9]{10})$/;
// Percent-encoded path characters; no "?", "#", backslash or spaces.
const PATH_RE = /^[A-Za-z0-9\-._~%@:+!$&'()*,;=/]+$/;
// An encoded dot, slash or backslash: a server may decode it into "../" and leave the service's base.
const ENCODED_STEP_RE = /%(2e|2f|5c)/i;

/** Throws unless `path` stays under the service's base once it is made into a URL. */
function checkPath(service, path) {
  if (typeof path !== 'string' || !path || path.length > 600 || !PATH_RE.test(path)) throw new Error('Invalid path');
  if (path.startsWith('/') || path.includes('\\') || ENCODED_STEP_RE.test(path)) throw new Error('Invalid path');
  const parts = path.split('/');
  if (parts.some((part) => part === '..' || part === '.' || part === '')) throw new Error('Invalid path');
  // "http:evil.com/x" would be read as an address of its own; Google Contacts' fixed paths are the one exception.
  if (parts[0].includes(':') && !(service === 'contacts' && CONTACTS_PATHS.includes(path))) throw new Error('Invalid path');
}

function isScalar(v) {
  return typeof v === 'string' || typeof v === 'boolean' || (typeof v === 'number' && Number.isFinite(v));
}

/** Throws when `req` is not something the app is allowed to send. Returns a clean copy. */
function validate(service, req) {
  if (!Object.hasOwn(BASES, service)) throw new Error('Unknown service');
  if (!req || typeof req !== 'object') throw new Error('Invalid request');
  const method = String(req.method || 'GET').toUpperCase();
  if (!METHODS[service].includes(method)) throw new Error('Method not allowed');
  const path = req.path;
  checkPath(service, path);
  if (service === 'sync' && !(method === 'DELETE' ? path === 'all' : SYNC_DOCS.includes(path))) throw new Error('Invalid path');
  if (service === 'contacts' && !CONTACTS_PATHS.includes(path)) throw new Error('Invalid path');
  if (service === 'calsync' && !CALSYNC.includes(`${method} ${path}`)) throw new Error('Invalid path');
  if (service === 'gtasktimes' && !GTASKTIMES.includes(`${method} ${path}`)) throw new Error('Invalid path');
  if (service === 'places' && !PLACES.includes(path)) throw new Error('Invalid path');
  // Windows only sends timer events; registering phones is the Android app's.
  if (service === 'push' && path !== 'timer') throw new Error('Invalid path');
  if (service === 'calsync' && path === 'token' && req.body !== undefined) throw new Error('Body not allowed');
  // Toggl: only time entries are written: start (POST workspaces/<wid>/time_entries), stop
  // (PATCH .../time_entries/<id>/stop), edit or delete (PUT/DELETE .../time_entries/<id>).
  if (service === 'toggl' && method !== 'GET' && !TOGGL_WRITES[method].test(path)) throw new Error('Invalid path');
  if (service === 'clickup' && method === 'DELETE' && !CLICKUP_DELETE.test(path)) throw new Error('Invalid path');
  // A new database with a Status column needs Notion's newer version (2022-06-28 can't make one):
  // only for making a database, and only that version.
  let newer = false;
  if (req.notionVersion !== undefined && req.notionVersion !== null) {
    if (service !== 'notion' || method !== 'POST' || path !== 'databases' || req.notionVersion !== NOTION_VIEWS_VERSION) throw new Error('Invalid version');
    newer = true;
  }
  let acct;
  if (req.acct !== undefined && req.acct !== null) {
    const googleAccount = service === 'google' || service === 'gtasks' || service === 'contacts';
    if (SERVER_SERVICES.includes(service)) {
      if (req.acct !== 'main') throw new Error('Invalid account');
    } else if (typeof req.acct !== 'string' || !(ACCT_RE.test(req.acct) || (googleAccount && req.acct === 'main'))) {
      throw new Error('Invalid account');
    }
    acct = SERVER_SERVICES.includes(service) ? undefined : req.acct;
  }
  const query = {};
  if (req.query != null) {
    if (typeof req.query !== 'object' || Array.isArray(req.query)) throw new Error('Invalid query');
    for (const [key, value] of Object.entries(req.query)) {
      if (!/^[A-Za-z0-9_[\]]+$/.test(key)) throw new Error('Invalid query');
      if (value == null) continue;
      if (Array.isArray(value) ? !value.every(isScalar) : !isScalar(value)) throw new Error('Invalid query');
      query[key] = value;
    }
  }
  let body;
  if (req.body !== undefined) {
    if (method === 'GET' || method === 'DELETE') throw new Error('Body not allowed');
    if (!req.body || typeof req.body !== 'object') throw new Error('Invalid body');
    body = JSON.stringify(req.body);
    if (body.length > MAX_BODY) throw new Error(TOO_LARGE);
  }
  return { method, path, query, body, acct, ...(newer ? { newer } : {}) };
}

/** The address of a request; throws when it would leave the service's base (the token never goes elsewhere). */
function buildUrl(service, path, query) {
  if (!Object.hasOwn(BASES, service)) throw new Error('Unknown service');
  checkPath(service, path);
  const base = BASES[service];
  const url = new URL(base + path);
  if (url.origin !== new URL(base).origin || !url.href.startsWith(base)) throw new Error('Invalid path');
  for (const [key, value] of Object.entries(query || {})) {
    for (const v of Array.isArray(value) ? value : [value]) url.searchParams.append(key, String(v));
  }
  return url.toString();
}

/** A Toggl answer without any `api_token` in it. */
function withoutToken(data) {
  if (Array.isArray(data)) return data.map(withoutToken);
  if (!data || typeof data !== 'object') return data;
  return Object.fromEntries(Object.entries(data).filter(([key]) => key !== 'api_token').map(([key, value]) => [key, withoutToken(value)]));
}

const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

/** createApi({auth, fetchImpl}).request(service, req) -> {status, data} */
function createApi({ auth, fetchImpl = (...args) => fetch(...args), sleep = pause }) {
  async function sendOnce(service, clean, token) {
    const headers = { Accept: 'application/json' };
    if (clean.body !== undefined) headers['Content-Type'] = 'application/json';
    if (service === 'clickup') headers.Authorization = token;
    else if (service === 'toggl') headers.Authorization = `Basic ${Buffer.from(`${token}:api_token`).toString('base64')}`;
    else headers.Authorization = `Bearer ${token}`;
    if (service === 'notion') headers['Notion-Version'] = notionVersion(clean.path, clean.newer === true);
    const response = await fetchImpl(buildUrl(service, clean.path, clean.query), { method: clean.method, headers, body: clean.body });
    const text = await response.text();
    let data;
    try {
      data = text ? JSON.parse(text) : null;
    } catch {
      data = { message: text.slice(0, 300) };
    }
    // Toggl answers "who am I" with the account's own API token: the page never gets a token.
    if (service === 'toggl') data = withoutToken(data);
    return { status: response.status, data, retryAfter: response.headers?.get?.('retry-after') ?? null };
  }

  /** One call, again when the service says it is too busy (retry.cjs), but not once the account changed. */
  async function send(service, clean, token, same) {
    for (let attempt = 0; ; attempt += 1) {
      const result = await sendOnce(service, clean, token);
      const wait = retryWait(service, result, attempt);
      if (wait != null) await sleep(wait);
      if (wait == null || !same()) return { status: result.status, data: result.data };
    }
  }

  async function request(service, req) {
    let clean;
    try {
      clean = validate(service, req);
    } catch (err) {
      // Too big can never be sent: said as the service would, so it doesn't keep the offline queue waiting.
      if (err.message === TOO_LARGE) return { status: 413, data: { error: TOO_LARGE } };
      throw err;
    }
    const account = GOOGLE_ACCOUNT.includes(service) ? 'google' : service;
    // Turning on the server's calendar sync hands it the Google refresh token, which only this
    // process holds: the renderer asks without a body and the token is added here.
    if (service === 'calsync' && clean.method === 'PUT') {
      const refreshToken = auth.refreshToken ? auth.refreshToken('google') : null;
      if (!refreshToken) return { status: 401, data: { error: 'not_signed_in' } };
      clean.body = JSON.stringify({ refresh_token: refreshToken });
    }
    const acct = clean.acct;
    // Never with the token of an account that signed in while this request waited.
    const same = auth.alive ? auth.alive() : () => true;
    const token = await auth.token(account, acct);
    if (!token || !same()) return { status: 401, data: { error: 'not_signed_in' } };
    let result = await send(service, clean, token, same);
    const refused = result.status === 401 || (account === 'toggl' && result.status === 403);
    if (refused && (account === 'clickup' || account === 'toggl')) {
      // Only retried when the server has a newer ClickUp token (or Toggl key) than the one that was refused.
      const renewed = await auth.refresh(account, token, acct).catch(() => null);
      if (renewed && renewed !== token && same()) result = await send(service, clean, renewed, same);
    } else if (refused) {
      const renewed = await auth.refresh(account, token, acct);
      if (!renewed || !same()) return { status: 401, data: { error: 'not_signed_in' } };
      result = await send(service, clean, renewed, same);
    }
    return result;
  }

  return { request };
}

module.exports = { ACCT_RE, BASES, NOTION_VERSION, NOTION_VIEWS_VERSION, buildUrl, createApi, validate };
