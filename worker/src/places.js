// Place suggestions for an event's location (Google Places API (New), Autocomplete and Place Details),
// so the apps never hold the Maps key:
//
//   POST /places/autocomplete {input, session, language?, region?}
//        -> 200 {suggestions: [{id, main, secondary, text}]}
//   POST /places/pick {id, session, main?, text?, language?}
//        -> 200 {location}: the text Google Calendar shows for a place ("Name, address")
//   POST /places/weather: the weather for an opened item (weather.js)
//
// Only a signed-in Planner user (the main Google sign-in, as for /sync/) may ask. One typing session
// shares one `session` token: Google bills the suggestions of a session that ends with a pick as one
// Place Details call, and asks only for the address (an Essentials field). Without the secret
// PLACES_API_KEY the answer is 503 not_configured, and the apps simply show no suggestions. Every
// question costs the owner of that key money, so an account may ask PLACES_PER_MINUTE (writer.js).
// Nothing is stored.

import { googleUser } from './sync.js';
import { askWriter } from './writerclient.js';
import { LookupError, weatherFor } from './weather.js';

const BASE = 'https://places.googleapis.com/v1/';
const MAX_INPUT = 200;
const MAX_SUGGESTIONS = 5;
const SESSION_RE = /^[A-Za-z0-9-]{8,64}$/;
const PLACE_ID_RE = /^[A-Za-z0-9_-]{1,300}$/;
const LANGUAGE_RE = /^[a-z]{2,3}(-[A-Za-z]{2})?$/;
const REGION_RE = /^[a-z]{2}$/;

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

const str = (v) => (typeof v === 'string' ? v : '');

/** The location Google Calendar shows for a place: its name, then the address (once). */
export function placeLabel(name, address) {
  const n = str(name).trim();
  const a = str(address).trim();
  if (!a) return n;
  if (!n || a.toLowerCase().startsWith(n.toLowerCase())) return a;
  return `${n}, ${a}`;
}

/** Google's place predictions as the apps' suggestions. */
export function toSuggestions(body) {
  const list = Array.isArray(body && body.suggestions) ? body.suggestions : [];
  const out = [];
  for (const s of list) {
    const p = s && s.placePrediction;
    if (!p || !PLACE_ID_RE.test(str(p.placeId))) continue;
    const text = str(p.text && p.text.text);
    const main = str(p.structuredFormat && p.structuredFormat.mainText && p.structuredFormat.mainText.text) || text;
    const secondary = str(p.structuredFormat && p.structuredFormat.secondaryText && p.structuredFormat.secondaryText.text);
    if (!main) continue;
    out.push({ id: p.placeId, main, secondary, text: text || placeLabel(main, secondary) });
    if (out.length >= MAX_SUGGESTIONS) break;
  }
  return out;
}

function options(body) {
  const language = str(body.language);
  const region = str(body.region).toLowerCase();
  return {
    ...(LANGUAGE_RE.test(language) ? { languageCode: language } : {}),
    ...(REGION_RE.test(region) ? { regionCode: region } : {}),
  };
}

export async function handlePlaces(request, env, fetchImpl = fetch, now = Date.now) {
  const url = new URL(request.url);
  const path = url.pathname.replace(/^\/places\//, '');
  if (request.method !== 'POST' || !['autocomplete', 'pick', 'weather'].includes(path)) return json(404, { error: 'not_found' });
  if (!env.PLACES_API_KEY) return json(503, { error: 'not_configured' });
  const sub = await googleUser(request, env, fetchImpl);
  if (!sub) return json(401, { error: 'unauthorized' });
  const body = await readJson(request);
  const session = str(body.session);
  if (path !== 'weather' && !SESSION_RE.test(session)) return json(400, { error: 'invalid_request' });
  if (env.WRITER) {
    const answer = await askWriter(env, sub, { op: 'places', sub });
    if (answer && answer.status === 429) return json(429, { error: 'busy' });
  }
  if (path === 'weather') {
    try {
      return json(200, { weather: await weatherFor(body, options(body), env.PLACES_API_KEY, fetchImpl, now()) });
    } catch (e) {
      // The apps keep a 200 for half an hour, so a hiccup must not look like "no weather".
      if (e instanceof LookupError) return json(502, { weather: null });
      throw e;
    }
  }
  const headers = { 'Content-Type': 'application/json', 'X-Goog-Api-Key': env.PLACES_API_KEY };

  if (path === 'autocomplete') {
    const input = str(body.input).trim();
    if (!input || input.length > MAX_INPUT) return json(400, { error: 'invalid_request' });
    const r = await fetchImpl(`${BASE}places:autocomplete`, {
      method: 'POST',
      headers: {
        ...headers,
        'X-Goog-FieldMask':
          'suggestions.placePrediction.placeId,suggestions.placePrediction.text.text,suggestions.placePrediction.structuredFormat',
      },
      body: JSON.stringify({ input, sessionToken: session, ...options(body) }),
    });
    if (r.status === 429) return json(429, { error: 'busy' });
    if (!r.ok) return json(502, { error: 'places_failed' });
    return json(200, { suggestions: toSuggestions(await r.json().catch(() => ({}))) });
  }

  // pick: the chosen place's address ends the session.
  const id = str(body.id);
  if (!PLACE_ID_RE.test(id)) return json(400, { error: 'invalid_request' });
  const main = str(body.main).slice(0, MAX_INPUT);
  const fallback = str(body.text).slice(0, 2 * MAX_INPUT) || main;
  const query = new URLSearchParams({ sessionToken: session });
  const opts = options(body);
  if (opts.languageCode) query.set('languageCode', opts.languageCode);
  if (opts.regionCode) query.set('regionCode', opts.regionCode);
  const r = await fetchImpl(`${BASE}places/${id}?${query}`, {
    headers: { ...headers, 'X-Goog-FieldMask': 'formattedAddress' },
  });
  // The suggestion's own text still names the place when the address can't be read.
  if (!r.ok) return json(200, { location: fallback });
  const place = await r.json().catch(() => ({}));
  return json(200, { location: placeLabel(main, place.formattedAddress) || fallback });
}
