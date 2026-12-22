// PKCE helpers for the web version's sign-in (the Windows app does this in electron/auth.cjs).
// Web Crypto only, so it runs in the browser and in Node.js tests.

export const SERVICES = ['google', 'notion', 'clickup'];

function base64url(bytes) {
  let binary = '';
  for (const b of new Uint8Array(bytes)) binary += String.fromCharCode(b);
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

/** A random 43-character verifier and its S256 challenge. */
export async function createPkce(cryptoImpl = globalThis.crypto) {
  const verifier = base64url(cryptoImpl.getRandomValues(new Uint8Array(32)));
  const challenge = base64url(await cryptoImpl.subtle.digest('SHA-256', new TextEncoder().encode(verifier)));
  return { verifier, challenge };
}

/** The sign-in start page for the web version (same origin as the page). */
export function startUrl(origin, service, challenge, { extra = false, pick = false } = {}) {
  if (!SERVICES.includes(service)) throw new Error('Unknown service');
  const url = new URL(`/auth/${service}/start`, origin);
  url.searchParams.set('platform', 'web');
  url.searchParams.set('challenge', challenge);
  // An extra Google account: the server asks for fewer scopes, so it can't act as a Planner account.
  if (extra && service === 'google') url.searchParams.set('extra', '1');
  // Google's file picker instead of a sign-in (worker/src/drive.js).
  if (pick && service === 'google') url.searchParams.set('pick', '1');
  return url.toString();
}

/** The sign-in answer in the page address after the server sent the browser back, or null. */
export function readCallback(search) {
  const params = new URLSearchParams(search);
  const service = params.get('service');
  if (!SERVICES.includes(service)) return null;
  const error = params.get('error');
  if (error) return { service, error };
  const code = params.get('code');
  const state = params.get('state');
  return code && state ? { service, code, state } : null;
}

const plainEmail = (value) => (typeof value === 'string' && value.includes('@') ? value.trim().slice(0, 300) : '');

/** The stored session for a token answer (same shape as electron/auth.cjs). */
export function sessionFrom(service, data, previous = {}, now = Date.now()) {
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

/** The e-mail address in a Google id_token (a JWT; only read, the server checked it), or ''. */
export function emailFromIdToken(idToken) {
  if (typeof idToken !== 'string') return '';
  try {
    const part = (idToken.split('.')[1] || '').replace(/-/g, '+').replace(/_/g, '/');
    const bytes = Uint8Array.from(atob(part + '='.repeat((4 - (part.length % 4)) % 4)), (c) => c.charCodeAt(0));
    const payload = JSON.parse(new TextDecoder().decode(bytes));
    return typeof payload.email === 'string' ? payload.email.slice(0, 300) : '';
  } catch {
    return '';
  }
}

/**
 * A short, safe reason for a failed sign-in, shown with the error so a problem can be traced:
 * the OAuth error code ("invalid_client", "access_denied", "verifier_missing", "HTTP 502"), or null.
 */
export function signInReason(error) {
  const text = String((error && error.message) || error || '');
  const inParens = /\(([^()]{1,40})\)\s*$/.exec(text);
  const code = (inParens ? inParens[1] : text).trim();
  return /^[A-Za-z0-9_ .-]{1,40}$/.test(code) ? code : null;
}

/**
 * The main Google account's e-mail when a new main sign-in is another account (`signed`: the
 * address signed in now or before the sign-in expired, `incoming`: the new one), else null. Every
 * other account hangs off the main one, so another account would leave them all behind.
 */
export function otherMain(signed, incoming) {
  if (!signed || !incoming || !signed.includes('@') || !incoming.includes('@')) return null;
  return signed.trim().toLowerCase() === incoming.trim().toLowerCase() ? null : signed;
}

/**
 * What a main Google sign-in is to the data this device still holds: 'new' when no main account
 * was here (signed out before), 'same' when the sign-in that expired was this e-mail address, and
 * 'unknown' when a sign-in had expired and one of the two addresses is not known. Only 'same'
 * may keep what the device holds; another account is refused before this (otherMain).
 */
export function mainOwner(hadMain, signed, incoming) {
  if (!hadMain) return 'new';
  const known = (x) => typeof x === 'string' && x.includes('@');
  return known(signed) && known(incoming) && signed.trim().toLowerCase() === incoming.trim().toLowerCase() ? 'same' : 'unknown';
}
