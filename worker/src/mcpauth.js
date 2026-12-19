// Sign-in for Planner's MCP server (mcp.js), so Claude (claude.ai, the Claude apps and Claude Code)
// can use Planner as a connector. The worker is the OAuth 2.1 authorization server Claude talks to;
// the person signs in with their main Google account, exactly as in the apps (oauth.js). Like the
// apps' sign-in it stores nothing: every code and token below is sealed (AES-GCM, key from
// STATE_SECRET with the label `planner-mcp:`) and carries what it needs. See docs/mcp.md.
//
//   GET  /.well-known/oauth-protected-resource[/mcp]   which server signs in for /mcp (RFC 9728)
//   GET  /.well-known/oauth-authorization-server       this server's endpoints (RFC 8414)
//   POST /mcp/register    Dynamic Client Registration (RFC 7591): the client id is the signed list
//                         of its redirect addresses: https addresses and a local loopback address
//   GET  /mcp/authorize   checks the request (PKCE S256 only) and shows which app asks and where the
//                         sign-in returns, with Allow and Deny (Wim, 2026-12-19: every assistant,
//                         not only Claude; audit 2026-12-19 F13)
//   POST /mcp/authorize   Allow: opens Google's sign-in, with the app's request in the signed
//                         `state`; Google comes back to
//                         /auth/google/callback (the address Google already knows), which calls
//                         `mcpCallback` below
//   POST /mcp/token       authorization_code (with the PKCE verifier) or refresh_token
//
// Tokens Claude gets: the access token holds the Google access token and the Google account id
// (it lasts as long as the Google token, about an hour); the refresh token holds Google's refresh
// token. Both are sealed, so Claude only holds opaque text that only this worker can open. A new
// refresh token is handed out with every renewal. Disconnecting: remove the connector in Claude, or
// remove Planner's access at https://myaccount.google.com/permissions (that ends every sign-in).

import { exchangeToken, GOOGLE_SCOPES, SERVICES, signState, verifyState, challengeFor } from './oauth.js';
import { consentPage, messagePage } from './page.js';

/** The MCP endpoint's path. */
export const MCP_PATH = '/mcp';
/** How long Claude has to redeem a code. */
export const CODE_TTL_MS = 2 * 60 * 1000;
/** How long a sign-in may take from Claude opening it to Google coming back. */
export const AUTHORIZE_TTL_MS = 15 * 60 * 1000;
/** A registered client id stays valid this long (Claude registers again when one is refused). */
export const CLIENT_TTL_MS = 365 * 24 * 60 * 60 * 1000;
/** The access token ends this much before the Google token in it, so Claude renews in time. */
const ACCESS_MARGIN_S = 60;

/**
 * Where a sign-in may return: any https address (claude.ai, ChatGPT, Meta's Muse and other web
 * assistants; Wim, 2026-12-19) and a local client's loopback address on any port (RFC 8252, Claude
 * Code). Because any website can register, Planner shows the app and its address before Google's
 * sign-in and the person allows it (consentPage); nothing goes back without that.
 */
/** Whether `uri` is an https address another app may use: no user name, no fragment, not this computer. */
function webAddress(uri) {
  try {
    const url = new URL(uri);
    return url.protocol === 'https:' && !!url.hostname && !url.username && !url.password && !url.hash && !['localhost', '127.0.0.1', '[::1]'].includes(url.hostname);
  } catch {
    return false;
  }
}

const encoder = new TextEncoder();
const MAX_FIELD = 2048;

const json = (status, body, headers = {}) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store', 'Access-Control-Allow-Origin': '*', ...headers },
  });

function base64url(bytes) {
  let binary = '';
  for (const b of new Uint8Array(bytes)) binary += String.fromCharCode(b);
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function fromBase64url(text) {
  const binary = atob(text.replace(/-/g, '+').replace(/_/g, '/'));
  return Uint8Array.from(binary, (c) => c.charCodeAt(0));
}

async function aesKey(secret) {
  const raw = await crypto.subtle.digest('SHA-256', encoder.encode(`planner-mcp:${secret}`));
  return crypto.subtle.importKey('raw', raw, 'AES-GCM', false, ['encrypt', 'decrypt']);
}

/** `data` (with its kind `t`) sealed into URL-safe text. */
export async function sealMcp(data, secret) {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const sealed = await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, await aesKey(secret), encoder.encode(JSON.stringify(data)));
  return `${base64url(iv)}.${base64url(sealed)}`;
}

/** What `sealMcp` sealed, when it is of kind `kind` and not expired; else null. */
export async function unsealMcp(text, kind, secret, now = Date.now()) {
  if (typeof text !== 'string' || !secret || text.length > 8192) return null;
  const [iv, data, extra] = text.split('.');
  if (!iv || !data || extra !== undefined) return null;
  try {
    const plain = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: fromBase64url(iv) }, await aesKey(secret), fromBase64url(data));
    const value = JSON.parse(new TextDecoder().decode(plain));
    if (!value || value.t !== kind) return null;
    if (typeof value.exp === 'number' && value.exp < now) return null;
    return value;
  } catch {
    return null;
  }
}

/** Client ids are signed with their own label, so a sign-in `state` can never pass as one. */
const clientSecret = (secret) => `mcp-client:${secret}`;

/** Whether `uri` is a loopback address (Claude Code): http, localhost or 127.0.0.1, any port. */
function loopback(uri) {
  try {
    const url = new URL(uri);
    return url.protocol === 'http:' && (url.hostname === 'localhost' || url.hostname === '127.0.0.1') && !url.username && !url.password && !url.hash;
  } catch {
    return false;
  }
}

/** Whether Planner lets a sign-in return to `uri` at all. */
export const allowedRedirect = (uri) => typeof uri === 'string' && uri.length <= MAX_FIELD && (webAddress(uri) || loopback(uri));

/**
 * Whether `uri` matches one of the registered `uris`: exactly, or for a loopback address the same
 * host and path on any port (RFC 8252 section 7.3; Claude Code picks a free port each time).
 */
export function redirectMatches(uri, uris) {
  if (!allowedRedirect(uri) || !Array.isArray(uris)) return false;
  if (uris.includes(uri)) return true;
  if (!loopback(uri)) return false;
  const want = new URL(uri);
  return uris.some((r) => {
    if (!loopback(r)) return false;
    const have = new URL(r);
    return have.hostname === want.hostname && have.pathname === want.pathname && have.search === want.search;
  });
}

export function protectedResource(origin) {
  return {
    resource: `${origin}${MCP_PATH}`,
    authorization_servers: [origin],
    bearer_methods_supported: ['header'],
    resource_name: 'Planner',
  };
}

export function authorizationServer(origin) {
  return {
    issuer: origin,
    authorization_endpoint: `${origin}${MCP_PATH}/authorize`,
    token_endpoint: `${origin}${MCP_PATH}/token`,
    registration_endpoint: `${origin}${MCP_PATH}/register`,
    response_types_supported: ['code'],
    grant_types_supported: ['authorization_code', 'refresh_token'],
    code_challenge_methods_supported: ['S256'],
    token_endpoint_auth_methods_supported: ['none'],
    scopes_supported: ['planner'],
  };
}

/** The 401 that tells Claude where to sign in (the WWW-Authenticate header, RFC 9728). */
export function unauthorized(origin, error = null) {
  const parts = [`resource_metadata="${origin}/.well-known/oauth-protected-resource"`];
  if (error) parts.push(`error="${error}"`);
  return json(401, { error: error || 'unauthorized' }, { 'WWW-Authenticate': `Bearer ${parts.join(', ')}` });
}

/** The registered client behind a client id: {r: redirect uris, n: name}, or null. */
export async function readClient(clientId, secret, now = Date.now()) {
  const data = await verifyState(clientId, clientSecret(secret), now);
  return data && data.k === 'mcpc' && Array.isArray(data.r) ? data : null;
}

async function register(request, env, now) {
  let body;
  try {
    const raw = await request.text();
    if (raw.length > 16 * 1024) return json(400, { error: 'invalid_client_metadata' });
    body = JSON.parse(raw);
  } catch {
    return json(400, { error: 'invalid_client_metadata' });
  }
  const uris = body && body.redirect_uris;
  if (!Array.isArray(uris) || !uris.length || uris.length > 10) return json(400, { error: 'invalid_redirect_uri' });
  if (!uris.every(allowedRedirect)) return json(400, { error: 'invalid_redirect_uri', error_description: 'Only https addresses or a local loopback address.' });
  const method = body.token_endpoint_auth_method ?? 'none';
  if (method !== 'none') return json(400, { error: 'invalid_client_metadata', error_description: 'Only public clients (token_endpoint_auth_method none).' });
  const name = typeof body.client_name === 'string' ? body.client_name.slice(0, 100) : null;
  const clientId = await signState({ k: 'mcpc', r: uris, ...(name ? { n: name } : {}), exp: now + CLIENT_TTL_MS }, clientSecret(env.STATE_SECRET));
  return json(201, {
    client_id: clientId,
    client_id_issued_at: Math.floor(now / 1000),
    redirect_uris: uris,
    token_endpoint_auth_method: 'none',
    grant_types: ['authorization_code', 'refresh_token'],
    response_types: ['code'],
    ...(name ? { client_name: name } : {}),
  });
}

async function authorize(request, env, now) {
  const url = new URL(request.url);
  const params = url.searchParams;
  const language = request.headers.get('Accept-Language');
  const client = await readClient(params.get('client_id'), env.STATE_SECRET, now);
  const redirectUri = params.get('redirect_uri');
  // Without a known client and a matching address there is nowhere safe to send an error.
  if (!client || !redirectMatches(redirectUri, client.r)) return messagePage(400, 'badRequest', language);
  // Anyone can register an https address, so nothing goes there before the person chose Allow or
  // Deny: a bad request shows a page here instead of an error redirect (no open redirect).
  const state = params.get('state');
  const challenge = params.get('code_challenge');
  if ((state && state.length > MAX_FIELD) || params.get('response_type') !== 'code' || params.get('code_challenge_method') !== 'S256' || !/^[A-Za-z0-9_-]{43}$/.test(challenge || '')) return messagePage(400, 'badRequest', language);
  if (!SERVICES.google.clientId(env) || !SERVICES.google.clientSecret(env)) return messagePage(503, 'badRequest', language);

  // Which app asks and where it returns, before Google's sign-in. The form carries the checked
  // request sealed, bound to this browser by a cookie, so a link to the Allow step can't be passed on.
  const nonce = base64url(crypto.getRandomValues(new Uint8Array(24)));
  const consent = await sealMcp(
    { t: 'consent', r: redirectUri, cs: state || null, cc: challenge, ci: await challengeFor(params.get('client_id')), b: await challengeFor(nonce), exp: now + AUTHORIZE_TTL_MS },
    env.STATE_SECRET,
  );
  const deny = new URL(redirectUri);
  deny.searchParams.set('error', 'access_denied');
  if (state) deny.searchParams.set('state', state);
  return consentPage({ name: client.n || null, host: new URL(redirectUri).host, consent, denyUrl: deny.toString(), cookie: nonce, acceptLanguage: language });
}

/** The cookie `name` of a request, or null. */
function cookieOf(request, name) {
  for (const part of (request.headers.get('Cookie') || '').split(';')) {
    const [k, ...v] = part.trim().split('=');
    if (k === name) return v.join('=');
  }
  return null;
}

/** The cookie that ties Google's way back to the browser that pressed Allow ([allow], [mcpCallback]). */
const GOOGLE_COOKIE = 'mcp_google';

/** Allow on the page: Google's main sign-in, with the app's request in the signed state. */
async function allow(request, env, now) {
  const url = new URL(request.url);
  const language = request.headers.get('Accept-Language');
  const form = await readForm(request);
  const consent = form && (await unsealMcp(form.consent, 'consent', env.STATE_SECRET, now));
  const nonce = cookieOf(request, 'mcp_consent');
  if (!consent || !nonce || (await challengeFor(nonce)) !== consent.b) return messagePage(400, 'expired', language);
  // Google's way back is bound to this browser too: a passed-on Google sign-in link would otherwise
  // send someone else's sign-in to the app that made the link.
  const back = base64url(crypto.getRandomValues(new Uint8Array(24)));
  const googleState = await signState({ s: 'google', p: 'mcp', r: consent.r, cs: consent.cs, cc: consent.cc, ci: consent.ci, gb: await challengeFor(back), exp: now + AUTHORIZE_TTL_MS }, env.STATE_SECRET);
  const google = new URL(SERVICES.google.authorizeUrl);
  google.searchParams.set('client_id', SERVICES.google.clientId(env));
  google.searchParams.set('redirect_uri', `${url.origin}/auth/google/callback`);
  google.searchParams.set('state', googleState);
  google.searchParams.set('response_type', 'code');
  // The main sign-in's scopes, as in the apps: the token can then read the Planner account's own data.
  google.searchParams.set('scope', GOOGLE_SCOPES.join(' '));
  google.searchParams.set('access_type', 'offline');
  google.searchParams.set('prompt', 'select_account consent');
  google.searchParams.set('include_granted_scopes', 'true');
  const headers = new Headers({ Location: google.toString(), 'Cache-Control': 'no-store' });
  headers.append('Set-Cookie', 'mcp_consent=; Path=/mcp/authorize; Max-Age=0; HttpOnly; Secure; SameSite=Strict');
  // Lax: Google's redirect back is a top-level navigation from another site.
  headers.append('Set-Cookie', `${GOOGLE_COOKIE}=${back}; Path=/auth/google/callback; Max-Age=${AUTHORIZE_TTL_MS / 1000}; HttpOnly; Secure; SameSite=Lax`);
  return new Response(null, { status: 303, headers });
}

/** The Google account id (`sub`) in a Google ID token straight from Google's token endpoint, or null. */
export function subFromIdToken(idToken) {
  if (typeof idToken !== 'string') return null;
  try {
    const payload = JSON.parse(new TextDecoder().decode(fromBase64url(idToken.split('.')[1])));
    return typeof payload.sub === 'string' && /^\d{1,64}$/.test(payload.sub) ? payload.sub : null;
  } catch {
    return null;
  }
}

/**
 * Google came back to /auth/google/callback for a sign-in /mcp/authorize started (`stateData.p`
 * is 'mcp'). Swaps Google's code for tokens and sends the browser back to Claude with a sealed code.
 */
export async function mcpCallback(request, env, stateData, fetchImpl = fetch, now = Date.now()) {
  const url = new URL(request.url);
  // Only in the browser that pressed Allow; anywhere else nothing goes to the app.
  const bound = cookieOf(request, GOOGLE_COOKIE);
  if (!bound || typeof stateData.gb !== 'string' || (await challengeFor(bound)) !== stateData.gb) return messagePage(400, 'expired', request.headers.get('Accept-Language'));
  const back = (params) => {
    const target = new URL(stateData.r);
    for (const [k, v] of Object.entries(params)) target.searchParams.set(k, v);
    if (stateData.cs) target.searchParams.set('state', stateData.cs);
    return new Response(null, { status: 302, headers: { Location: target.toString(), 'Set-Cookie': `${GOOGLE_COOKIE}=; Path=/auth/google/callback; Max-Age=0; HttpOnly; Secure; SameSite=Lax`, 'Cache-Control': 'no-store' } });
  };
  const code = url.searchParams.get('code');
  if (!code) return back({ error: url.searchParams.get('error') === 'access_denied' ? 'access_denied' : 'server_error' });
  const result = await exchangeToken('google', env, { grant_type: 'authorization_code', code, redirect_uri: `${url.origin}/auth/google/callback` }, fetchImpl, { raw: true });
  if (result.status !== 200) return back({ error: result.status === 400 ? 'access_denied' : 'server_error' });
  const token = result.body;
  const sub = subFromIdToken(token.id_token);
  if (!sub || !token.refresh_token) return back({ error: 'server_error' });
  const sealed = await sealMcp(
    {
      t: 'code',
      sub,
      g: token.access_token,
      ge: now + (Number(token.expires_in) || 3600) * 1000,
      gr: token.refresh_token,
      r: stateData.r,
      cc: stateData.cc,
      ci: stateData.ci,
      exp: now + CODE_TTL_MS,
    },
    env.STATE_SECRET,
  );
  return back({ code: sealed });
}

/** The token answer for Claude: a sealed access token and a (new) sealed refresh token. */
async function issue(env, { sub, g, ge, gr, ci }, now) {
  const expiresIn = Math.max(60, Math.floor((ge - now) / 1000) - ACCESS_MARGIN_S);
  const accessToken = await sealMcp({ t: 'access', sub, g, exp: now + expiresIn * 1000 }, env.STATE_SECRET);
  const refreshToken = await sealMcp({ t: 'refresh', sub, gr, ci }, env.STATE_SECRET);
  return json(200, { access_token: accessToken, token_type: 'Bearer', expires_in: expiresIn, refresh_token: refreshToken, scope: 'planner' });
}

async function readForm(request) {
  const raw = await request.text();
  if (raw.length > 32 * 1024) return null;
  const type = request.headers.get('Content-Type') || '';
  if (type.includes('application/json')) {
    try {
      const body = JSON.parse(raw);
      return body && typeof body === 'object' ? Object.fromEntries(Object.entries(body).map(([k, v]) => [k, String(v)])) : null;
    } catch {
      return null;
    }
  }
  return Object.fromEntries(new URLSearchParams(raw));
}

async function token(request, env, fetchImpl, now) {
  const form = await readForm(request);
  if (!form) return json(400, { error: 'invalid_request' });
  const clientHash = form.client_id ? await challengeFor(form.client_id) : null;

  if (form.grant_type === 'authorization_code') {
    const code = await unsealMcp(form.code, 'code', env.STATE_SECRET, now);
    if (!code) return json(400, { error: 'invalid_grant' });
    if (form.redirect_uri !== code.r || (clientHash && clientHash !== code.ci)) return json(400, { error: 'invalid_grant' });
    if (typeof form.code_verifier !== 'string' || (await challengeFor(form.code_verifier)) !== code.cc) return json(400, { error: 'invalid_grant' });
    return issue(env, code, now);
  }

  if (form.grant_type === 'refresh_token') {
    const refresh = await unsealMcp(form.refresh_token, 'refresh', env.STATE_SECRET, now);
    if (!refresh || (clientHash && clientHash !== refresh.ci)) return json(400, { error: 'invalid_grant' });
    const result = await exchangeToken('google', env, { grant_type: 'refresh_token', refresh_token: refresh.gr }, fetchImpl);
    if (result.status === 400) return json(400, { error: 'invalid_grant' });
    if (result.status !== 200) return json(503, { error: 'temporarily_unavailable' });
    const { access_token: g, expires_in: expires } = result.body;
    // Google rarely hands out a new refresh token on a renewal; when it does, that one is kept.
    return issue(env, { sub: refresh.sub, g, ge: now + (Number(expires) || 3600) * 1000, gr: result.body.refresh_token || refresh.gr, ci: refresh.ci }, now);
  }

  return json(400, { error: 'unsupported_grant_type' });
}

/** The person behind an MCP request: {sub, googleToken}, or null when the bearer token is missing, forged or expired. */
export async function mcpUser(request, env, now = Date.now()) {
  const match = /^Bearer\s+(\S+)$/i.exec(request.headers.get('Authorization') || '');
  if (!match) return null;
  const access = await unsealMcp(match[1], 'access', env.STATE_SECRET, now);
  return access && access.sub && access.g ? { sub: access.sub, googleToken: access.g } : null;
}

/** /.well-known/... and /mcp/<register|authorize|token>; null for any other address. */
export async function handleMcpAuth(request, env, fetchImpl = fetch, now = Date.now()) {
  const url = new URL(request.url);
  const path = url.pathname;
  if (request.method === 'OPTIONS' && (path.startsWith('/.well-known/oauth-') || path.startsWith(`${MCP_PATH}/`))) {
    return new Response(null, {
      status: 204,
      headers: { 'Access-Control-Allow-Origin': '*', 'Access-Control-Allow-Methods': 'GET, POST', 'Access-Control-Allow-Headers': 'Content-Type, Authorization, MCP-Protocol-Version' },
    });
  }
  if (path === '/.well-known/oauth-protected-resource' || path === `/.well-known/oauth-protected-resource${MCP_PATH}`) {
    return request.method === 'GET' ? json(200, protectedResource(url.origin)) : json(405, { error: 'method_not_allowed' });
  }
  if (path === '/.well-known/oauth-authorization-server' || path === `/.well-known/oauth-authorization-server${MCP_PATH}`) {
    return request.method === 'GET' ? json(200, authorizationServer(url.origin)) : json(405, { error: 'method_not_allowed' });
  }
  const route = { register: ['POST'], authorize: ['GET', 'POST'], token: ['POST'] };
  const match = new RegExp(`^${MCP_PATH}/([a-z]+)$`).exec(path);
  if (!match || !Object.hasOwn(route, match[1])) return null;
  if (!route[match[1]].includes(request.method)) return json(405, { error: 'method_not_allowed' });
  if (!env.STATE_SECRET) return json(503, { error: 'not_configured' });
  if (match[1] === 'register') return register(request, env, now);
  if (match[1] === 'authorize') return request.method === 'GET' ? authorize(request, env, now) : allow(request, env, now);
  return token(request, env, fetchImpl, now);
}
