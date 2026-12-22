// Sign-in for Planner with Google (Calendar), Notion and ClickUp, for the web, Windows and Android.
// The worker holds the client secrets and only swaps a sign-in code (or refresh token) for a token.
// Sign-in stores nothing: everything it needs travels in a signed `state`. Flow: docs/sign-in-setup.md.
//  1. The app makes a random `verifier` and opens /auth/<service>/start?platform=…&challenge=sha256(verifier).
//  2. The service sends the browser back to /auth/<service>/callback, which passes code and state on to the app.
//  3. The app posts {code, state, verifier} to /auth/<service>/token; only the app that made the verifier can.
//  4. Google and Notion tokens expire: the app posts its refresh token to /auth/<service>/refresh.

/** How long a sign-in may take from opening the browser to the app redeeming the code. */
export const STATE_TTL_MS = 15 * 60 * 1000;

/**
 * Google scopes: who you are, your calendar list (read, and add a calendar someone shared with
 * you), the events in your calendars, your Google Tasks and, read only, your contacts, "other
 * contacts" and your organisation's directory (guest suggestions).
 */
export const GOOGLE_SCOPES = [
  'openid',
  'email',
  'profile',
  'https://www.googleapis.com/auth/calendar.calendarlist',
  'https://www.googleapis.com/auth/calendar.events',
  'https://www.googleapis.com/auth/tasks',
  'https://www.googleapis.com/auth/contacts.readonly',
  'https://www.googleapis.com/auth/contacts.other.readonly',
  'https://www.googleapis.com/auth/directory.readonly',
];
/**
 * An extra Google account is only read for its calendars, tasks and contacts: its sign-in leaves
 * out `profile`, the scope the server asks for before it treats a token as a Planner account
 * (sync.js, `googleUser`). So an extra account's token can't open that account's own Planner data.
 */
export const PROFILE_SCOPE = 'https://www.googleapis.com/auth/userinfo.profile';
export const GOOGLE_EXTRA_SCOPES = GOOGLE_SCOPES.filter((scope) => scope !== 'profile');
/** Choosing attachments (drive.js): only the files picked in Google's own picker, never the rest of Drive. */
export const DRIVE_SCOPE = 'https://www.googleapis.com/auth/drive.file';

/** Where each app wants the code delivered. `windows` uses a local port chosen by the app. */
export const APP_LINKS = {
  android: 'planner://auth',
  'android-debug': 'planner-debug://auth',
};
export const PLATFORMS = ['web', 'windows', ...Object.keys(APP_LINKS)];

export const SERVICES = {
  google: {
    authorizeUrl: 'https://accounts.google.com/o/oauth2/v2/auth',
    tokenUrl: 'https://oauth2.googleapis.com/token',
    clientId: (env) => env.GOOGLE_CLIENT_ID,
    clientSecret: (env) => env.GOOGLE_CLIENT_SECRET,
    refreshes: true,
  },
  notion: {
    authorizeUrl: 'https://api.notion.com/v1/oauth/authorize',
    tokenUrl: 'https://api.notion.com/v1/oauth/token',
    clientId: (env) => env.NOTION_CLIENT_ID,
    clientSecret: (env) => env.NOTION_CLIENT_SECRET,
    refreshes: true,
  },
  clickup: {
    authorizeUrl: 'https://app.clickup.com/api',
    tokenUrl: 'https://api.clickup.com/api/v2/oauth/token',
    clientId: (env) => env.CLICKUP_CLIENT_ID,
    clientSecret: (env) => env.CLICKUP_CLIENT_SECRET,
    refreshes: false,
  },
};

const encoder = new TextEncoder();

function base64url(bytes) {
  let binary = '';
  for (const b of new Uint8Array(bytes)) binary += String.fromCharCode(b);
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function fromBase64url(text) {
  const binary = atob(text.replace(/-/g, '+').replace(/_/g, '/'));
  return Uint8Array.from(binary, (c) => c.charCodeAt(0));
}

/** sha256(verifier), base64url, as the app sends it in `challenge`. */
export async function challengeFor(verifier) {
  return base64url(await crypto.subtle.digest('SHA-256', encoder.encode(verifier)));
}

async function hmacKey(secret) {
  return crypto.subtle.importKey('raw', encoder.encode(secret), { name: 'HMAC', hash: 'SHA-256' }, false, [
    'sign',
    'verify',
  ]);
}

export async function signState(data, secret) {
  const body = base64url(encoder.encode(JSON.stringify(data)));
  const signature = await crypto.subtle.sign('HMAC', await hmacKey(secret), encoder.encode(body));
  return `${body}.${base64url(signature)}`;
}

/** The data in a state this worker signed, or null if it was changed, forged or has expired. */
export async function verifyState(state, secret, now = Date.now()) {
  if (typeof state !== 'string' || !secret) return null;
  const [body, signature, extra] = state.split('.');
  if (!body || !signature || extra !== undefined) return null;
  try {
    const valid = await crypto.subtle.verify(
      'HMAC',
      await hmacKey(secret),
      fromBase64url(signature),
      encoder.encode(body),
    );
    if (!valid) return null;
    const data = JSON.parse(new TextDecoder().decode(fromBase64url(body)));
    if (typeof data.exp !== 'number' || data.exp < now) return null;
    return data;
  } catch {
    return null;
  }
}

const isChallenge = (value) => typeof value === 'string' && /^[A-Za-z0-9_-]{43}$/.test(value);
const isPort = (value) => /^\d{4,5}$/.test(value ?? '') && Number(value) >= 1024 && Number(value) <= 65535;

/**
 * Checks the /start parameters for `service`. Returns the data to sign into `state`, or null.
 * Windows must name the local port it listens on; the others must not.
 */
export function parseStart(service, params, now = Date.now()) {
  const platform = params.get('platform');
  const challenge = params.get('challenge');
  const port = params.get('port');
  if (!SERVICES[service] || !PLATFORMS.includes(platform) || !isChallenge(challenge)) return null;
  if (platform === 'windows' ? !isPort(port) : port !== null) return null;
  // extra=1: an extra Google account (fewer scopes, see GOOGLE_EXTRA_SCOPES).
  const extra = params.get('extra');
  if (extra !== null && (service !== 'google' || extra !== '1')) return null;
  // pick=1: not a sign-in but Google's file picker, for an event's attachments (drive.js).
  const pick = params.get('pick');
  if (pick !== null && (service !== 'google' || pick !== '1' || extra !== null)) return null;
  return {
    s: service,
    p: platform,
    c: challenge,
    ...(extra ? { x: 1 } : {}),
    ...(pick ? { f: 1 } : {}),
    ...(platform === 'windows' ? { port: Number(port) } : {}),
    exp: now + STATE_TTL_MS,
  };
}

/** The service's consent page for this sign-in. */
export function authorizeUrl(service, env, { redirectUri, state, extra = false, pick = false }) {
  const url = new URL(SERVICES[service].authorizeUrl);
  url.searchParams.set('client_id', SERVICES[service].clientId(env));
  url.searchParams.set('redirect_uri', redirectUri);
  url.searchParams.set('state', state);
  if (service !== 'clickup') url.searchParams.set('response_type', 'code');
  if (service === 'notion') url.searchParams.set('owner', 'user');
  if (service === 'google' && pick) {
    // Google asks for this scope alone, and consent every time, to show its picker. No offline
    // access: the token is used once, for the names of the chosen files.
    url.searchParams.set('scope', DRIVE_SCOPE);
    url.searchParams.set('prompt', 'consent');
    url.searchParams.set('trigger_onepick', 'true');
    url.searchParams.set('allow_multiple', 'true');
  } else if (service === 'google') {
    url.searchParams.set('scope', (extra ? GOOGLE_EXTRA_SCOPES : GOOGLE_SCOPES).join(' '));
    // offline + consent: Google only hands out a refresh token when both are asked for.
    // select_account: an extra Google account is another account than the one already signed in.
    url.searchParams.set('access_type', 'offline');
    url.searchParams.set('prompt', 'select_account consent');
    // An extra account gets exactly its own scopes, not the ones it was given as a main account before.
    if (!extra) url.searchParams.set('include_granted_scopes', 'true');
  }
  return url.toString();
}

/** Where /callback sends the browser: the app (or web page) that started this sign-in. */
export function appRedirect(stateData, params, origin) {
  let url;
  if (stateData.p === 'web') url = new URL(`${origin}/`);
  else if (stateData.p === 'windows') url = new URL(`http://127.0.0.1:${stateData.port}/callback`);
  else url = new URL(APP_LINKS[stateData.p]);
  // 'drive': an answer of the file picker, which no app may take for a sign-in.
  url.searchParams.set('service', stateData.f ? 'drive' : stateData.s);
  for (const name of ['code', 'state', 'error', ...(stateData.f ? ['picked_file_ids'] : [])]) {
    const value = params.get(name);
    if (value) url.searchParams.set(name, value);
  }
  return url.toString();
}

/** The e-mail address in a Google ID token, or null. Not verified here: it came straight from Google's token endpoint. */
export function emailFromIdToken(idToken) {
  if (typeof idToken !== 'string') return null;
  try {
    const payload = JSON.parse(new TextDecoder().decode(fromBase64url(idToken.split('.')[1])));
    return typeof payload.email === 'string' && payload.email && payload.email.length <= 320 ? payload.email : null;
  } catch {
    return null;
  }
}

/** What the apps need from a token answer. The rest (the ID token itself, owner details) is left out. */
export function tokenResult(service, data) {
  const result = {
    service,
    access_token: data.access_token,
    refresh_token: data.refresh_token ?? null,
    expires_in: typeof data.expires_in === 'number' ? data.expires_in : null,
  };
  if (service === 'notion') {
    result.workspace_id = data.workspace_id ?? null;
    result.workspace_name = data.workspace_name ?? null;
    result.bot_id = data.bot_id ?? null;
  }
  if (service === 'google') {
    result.scope = data.scope ?? null;
    result.email = emailFromIdToken(data.id_token);
  }
  return result;
}

/** The request each service's token endpoint expects, with the client secret. */
export function tokenRequest(service, env, body) {
  const config = SERVICES[service];
  const id = config.clientId(env);
  const secret = config.clientSecret(env);
  if (service === 'google') {
    const form = new URLSearchParams({ ...body, client_id: id, client_secret: secret });
    return {
      url: config.tokenUrl,
      init: {
        method: 'POST',
        headers: { 'Content-Type': 'application/x-www-form-urlencoded', Accept: 'application/json' },
        body: form.toString(),
      },
    };
  }
  if (service === 'notion') {
    return {
      url: config.tokenUrl,
      init: {
        method: 'POST',
        headers: {
          Authorization: `Basic ${btoa(`${id}:${secret}`)}`,
          'Content-Type': 'application/json',
          Accept: 'application/json',
        },
        body: JSON.stringify(body),
      },
    };
  }
  // ClickUp takes everything as query parameters and has no refresh.
  const url = new URL(config.tokenUrl);
  url.searchParams.set('client_id', id);
  url.searchParams.set('client_secret', secret);
  url.searchParams.set('code', body.code);
  return { url: url.toString(), init: { method: 'POST', headers: { Accept: 'application/json' } } };
}

/**
 * Calls the service's token endpoint. Returns { status, body } for the app (with `raw`, body is the
 * service's own answer):
 * 200 the token, 400 `invalid_grant` only when the service refused the code or refresh token (the
 * app has to sign in again), 429 `rate_limited`, 502 for anything else (try again later).
 */
export async function exchangeToken(service, env, body, fetchImpl = fetch, { raw = false } = {}) {
  if (!SERVICES[service].clientSecret(env) || !SERVICES[service].clientId(env)) {
    return { status: 503, body: { error: 'not_configured' } };
  }
  const { url, init } = tokenRequest(service, env, body);
  const response = await fetchImpl(url, init);
  const data = await response.json().catch(() => ({}));
  // `raw`: the service's whole answer, for the worker's own use (mcpauth.js reads the ID token).
  if (response.ok && data.access_token) return { status: 200, body: raw ? data : tokenResult(service, data) };
  if (response.status === 429) return { status: 429, body: { error: 'rate_limited' } };
  // Google and Notion name the refusal; ClickUp answers 400 {err, ECODE} for a code it won't take.
  const refused = data.error === 'invalid_grant' || (service === 'clickup' && response.status === 400 && typeof data.err === 'string');
  if (refused) return { status: 400, body: { error: 'invalid_grant' } };
  return { status: 502, body: { error: 'service_error' } };
}
