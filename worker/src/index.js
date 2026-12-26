// Cloudflare Worker entry point for Planner at https://planner.wim.to.
//  - /auth/<google|notion|clickup>/...  sign-in (oauth.js)
//  - /auth/google/files                the files chosen in Google's picker (drive.js; nothing stored)
//  - /api/<notion|clickup|toggl>/...    pass-through for the web version (proxy.js)
//  - /sync/<settings|planning>          settings and planning per Google account (sync.js; kept in the
//                                       account's Durable Object, AccountWriter in writer.js)
//  - DELETE /sync/all                   deletes everything kept for a Google account (forget.js)
//  - /tokens/...                        Notion, ClickUp and Toggl sign-ins per Google account, encrypted
//                                       (tokens.js, writer.js), so they follow the Google account
//  - /calsync/...                       calendar sync: copies events between calendars (calsync.js,
//                                       also run every 15 minutes by the cron trigger)
//  - /gtasktimes/...                    Google Tasks times, a test that is off until connected
//                                       (gtasktimes.js; the sign-in is sealed)
//  - /push/...                          timer notifications and change messages on the phones through
//                                       Firebase Cloud Messaging (push.js, fcm.js; phone tokens per Google
//                                       account and the Notion workspace list in KV)
//  - /places/...                        place suggestions for an event's location (Google Places API,
//                                       places.js) and an opened item's weather (weather.js); nothing stored
//  - /mcp, /mcp/..., /.well-known/oauth-...  Planner's MCP server, so Claude can use Planner as a
//                                       connector (mcp.js, mcptools.js; sign-in with the main Google
//                                       account in mcpauth.js; nothing stored), see docs/mcp.md
//  - everything else                    the web version itself (../web/dist, built from windows/)
// Client IDs are in wrangler.toml (public). Secrets, set in the Cloudflare dashboard and never in this
// repository: GOOGLE_CLIENT_SECRET, NOTION_CLIENT_SECRET, CLICKUP_CLIENT_SECRET, STATE_SECRET and (optional)
// FCM_SERVICE_ACCOUNT, NOTION_WEBHOOK_SECRET and PLACES_API_KEY.
// See docs/sign-in-setup.md.

import { appRedirect, authorizeUrl, challengeFor, exchangeToken, GOOGLE_SCOPES, parseStart, SERVICES, signState, verifyState } from './oauth.js';
import { pickedFiles, pickedIds } from './drive.js';
import { messagePage, pickedPage } from './page.js';
import { handleProxy } from './proxy.js';
import { GoogleUnavailable, handleSync } from './sync.js';
import { AccountWriter } from './writer.js';
import { handleCalsync, scheduledCalsync } from './calsync.js';
import { handleForget } from './forget.js';
import { handleTokens } from './tokens.js';
import { handlePush } from './push.js';
import { handleGtaskTimes } from './gtasktimes.js';
import { handlePlaces } from './places.js';
import { handleMcpAuth, mcpCallback, sealMcp, unsealMcp } from './mcpauth.js';
import { handleMcp } from './mcp.js';
import { isTimeout, withTimeout } from './timeout.js';

const json = (status, body) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' },
  });

async function readJson(request) {
  try {
    const body = await request.json();
    return body && typeof body === 'object' ? body : {};
  } catch {
    return {};
  }
}

/** The kind of a sign-in code sealed for the app that began the sign-in. */
const APP_CODE = 'app-code';

async function handleAuth(request, env, service, action, fetchImpl) {
  const url = new URL(request.url);
  const language = request.headers.get('Accept-Language');
  const redirectUri = `${url.origin}/auth/${service}/callback`;

  if (request.method === 'GET' && action === 'start') {
    const data = parseStart(service, url.searchParams);
    if (!data || !env.STATE_SECRET || !SERVICES[service].clientId(env)) return messagePage(400, 'badRequest', language);
    const state = await signState(data, env.STATE_SECRET);
    return Response.redirect(authorizeUrl(service, env, { redirectUri, state, extra: data.x === 1, pick: data.f === 1 }), 302);
  }

  if (request.method === 'GET' && action === 'callback') {
    const data = await verifyState(url.searchParams.get('state'), env.STATE_SECRET);
    if (!data || data.s !== service) return messagePage(400, 'expired', language);
    // A sign-in for Claude (mcpauth.js): the worker itself redeems Google's code.
    if (data.p === 'mcp') return service === 'google' ? mcpCallback(request, env, data, fetchImpl) : messagePage(400, 'badRequest', language);
    // The app gets the code sealed for the verifier this sign-in began with. Another app that catches the
    // address can't redeem it with a sign-in of its own (a phone lets any app register `planner://`).
    const code = url.searchParams.get('code');
    if (code) url.searchParams.set('code', await sealMcp({ t: APP_CODE, code, s: service, c: data.c, exp: data.exp }, env.STATE_SECRET));
    // The website opened the picker in a small window: that page hands the answer to the website and closes.
    if (data.f && data.p === 'web') return pickedPage(data.c, url.searchParams, language);
    const target = appRedirect(data, url.searchParams, url.origin);
    // The web page and Windows (a local address) take a plain redirect. A browser may block an
    // automatic jump to an app link, so Android gets a page with a button as well.
    if (data.p === 'web' || data.p === 'windows') return Response.redirect(target, 302);
    return messagePage(200, data.f ? 'openPicked' : 'openApp', language, target);
  }

  // `files`: the same as a sign-in's `token`, for an answer of the file picker. Neither takes the other's.
  if (request.method === 'POST' && (action === 'token' || (action === 'files' && service === 'google'))) {
    const { code: sealed, state, verifier, picked } = await readJson(request);
    const data = await verifyState(state, env.STATE_SECRET);
    if (!data || data.s !== service || data.p === 'mcp' || (data.f === 1) !== (action === 'files') || typeof sealed !== 'string' || typeof verifier !== 'string') {
      return json(400, { error: 'invalid_request' });
    }
    if ((await challengeFor(verifier)) !== data.c) return json(400, { error: 'invalid_grant' });
    const kept = await unsealMcp(sealed, APP_CODE, env.STATE_SECRET);
    if (!kept || kept.s !== service || kept.c !== data.c) return json(400, { error: 'invalid_grant' });
    const { code } = kept;
    if (action === 'files') {
      const files = await pickedFiles(env, { code, ids: pickedIds(picked), redirectUri }, fetchImpl);
      return json(files.status, files.body);
    }
    const result = await exchangeToken(
      service,
      env,
      { grant_type: 'authorization_code', code, redirect_uri: redirectUri },
      fetchImpl,
    );
    return json(result.status, result.body);
  }

  // Android's own Google sign-in (Google Play services, no browser): the app asks for the web
  // client id and the scopes, Google hands it a one-time code for this worker, and the worker
  // swaps that code like the browser's (docs/sign-in-setup.md, "Android: sign-in in one tap").
  if (service === 'google' && action === 'native') {
    if (!SERVICES.google.clientId(env) || !SERVICES.google.clientSecret(env)) return json(503, { error: 'not_configured' });
    if (request.method === 'GET') return json(200, { client_id: SERVICES.google.clientId(env), scopes: GOOGLE_SCOPES });
    if (request.method === 'POST') {
      const { code } = await readJson(request);
      if (typeof code !== 'string' || !code || code.length > 2048) return json(400, { error: 'invalid_request' });
      // A code from Google Play services has no redirect address: Google expects an empty one.
      const result = await exchangeToken('google', env, { grant_type: 'authorization_code', code, redirect_uri: '' }, fetchImpl);
      return json(result.status, result.body);
    }
  }

  if (request.method === 'POST' && action === 'refresh' && SERVICES[service].refreshes) {
    const { refresh_token: refreshToken } = await readJson(request);
    if (typeof refreshToken !== 'string' || !refreshToken) return json(400, { error: 'invalid_request' });
    const result = await exchangeToken(service, env, { grant_type: 'refresh_token', refresh_token: refreshToken }, fetchImpl);
    return json(result.status, result.body);
  }

  return json(404, { error: 'not_found' });
}

/** `wait` and `now` are only passed by the tests, so a refused token renewal doesn't really pause them. */
async function route(request, env, fetchImpl, { wait, now } = {}) {
  const url = new URL(request.url);

  const auth = /^\/auth\/([a-z]+)\/([a-z]+)$/.exec(url.pathname);
  if (auth) {
    if (!Object.hasOwn(SERVICES, auth[1])) return json(404, { error: 'not_found' });
    return handleAuth(request, env, auth[1], auth[2], fetchImpl);
  }
  if (url.pathname.startsWith('/api/')) return handleProxy(request, fetchImpl);
  if (url.pathname === '/sync/all') return handleForget(request, env, fetchImpl, now);
  if (url.pathname.startsWith('/sync/')) return handleSync(request, env, fetchImpl);
  if (url.pathname === '/tokens' || url.pathname.startsWith('/tokens/')) return handleTokens(request, env, fetchImpl, now, wait);
  if (url.pathname.startsWith('/calsync/')) return handleCalsync(request, env, fetchImpl);
  if (url.pathname.startsWith('/push/')) return handlePush(request, env, fetchImpl);
  if (url.pathname.startsWith('/gtasktimes/')) return handleGtaskTimes(request, env, fetchImpl);
  if (url.pathname.startsWith('/places/')) return handlePlaces(request, env, fetchImpl, now);
  if (url.pathname === '/mcp') return handleMcp(request, env, fetchImpl, { now, wait });
  if (url.pathname.startsWith('/mcp/') || url.pathname.startsWith('/.well-known/oauth-')) {
    const response = await handleMcpAuth(request, env, fetchImpl, now);
    if (response) return response;
  }
  if (env.ASSETS) return env.ASSETS.fetch(request);
  return json(404, { error: 'not_found' });
}

/**
 * Every request. A service (Google, Notion, ClickUp, Toggl) that took too long to answer gives 504,
 * which the apps treat as "try again later"; any other error is thrown on as before.
 */
export async function handleRequest(request, env, fetchImpl = fetch, options = {}) {
  try {
    return await route(request, env, fetchImpl, options);
  } catch (error) {
    if (isTimeout(error)) return json(504, { error: 'timeout' });
    // Not a 503: the apps read that as "not set up here" and stop asking (lib/places.js, Places.kt).
    if (error instanceof GoogleUnavailable) return json(502, { error: 'service_error' });
    throw error;
  }
}

// The Durable Object class must be exported from the entry point (wrangler.toml, WRITER).
export { AccountWriter };

export default {
  fetch: (request, env) => handleRequest(request, env, withTimeout(fetch)),
  scheduled: (controller, env, ctx) => ctx.waitUntil(scheduledCalsync(env, withTimeout(fetch))),
};
