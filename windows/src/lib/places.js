// Place suggestions for an event's location, through the Planner server (worker/src/places.js), so
// the app never holds the Maps key. One typing session shares one session token, which a pick ends;
// Google then bills the session as one place lookup. The same rules as the Android app's
// PlacesClient and PlaceSearch.

/** Fewer characters give mostly noise: no suggestions below this. */
export const MIN_CHARS = 3;
/** Wait this long after the last key before asking. */
export const DEBOUNCE_MS = 250;

/**
 * Google's language and region: the app's language, and the region of the system's own locale
 * ("nl", "en-BE" -> nl, be), which puts nearby places first without asking where the device is.
 */
export function placesLocale(language, systemTag = '') {
  const lang = /^[a-z]{2,3}$/.test(String(language || '')) ? language : null;
  const m = /^[a-z]{2,3}[-_]([A-Za-z]{2})\b/.exec(String(systemTag || ''));
  return { ...(lang ? { language: lang } : {}), ...(m ? { region: m[1].toLowerCase() } : {}) };
}

/** Whether the typed text is worth asking about (and isn't the place that was just picked). */
export function shouldSearch(text, picked = '') {
  const v = String(text || '').trim();
  return v.length >= MIN_CHARS && v.length <= 200 && v !== String(picked || '').trim();
}

/**
 * createPlacesClient(request, {where}) -> {suggest(text), pick(suggestion), reset()}
 * `suggest` answers [] when the server can't help (not set up, offline, signed out): the field then
 * stays a plain text field. After "not set up" it stops asking until the app starts again.
 */
export function createPlacesClient(request, { where = () => ({}), newId = () => globalThis.crypto.randomUUID() } = {}) {
  let session = null;
  let off = false;
  return {
    get available() {
      return !off;
    },
    async suggest(text) {
      if (off || !shouldSearch(text)) return [];
      if (!session) session = newId();
      const r = await request('places', { method: 'POST', path: 'autocomplete', body: { input: String(text).trim(), session, ...where() } }).catch(() => null);
      if (r && r.status === 503) off = true;
      if (!r || r.status !== 200 || !r.data || !Array.isArray(r.data.suggestions)) return [];
      return r.data.suggestions;
    },
    /** The location text for a chosen suggestion: "Name, address" as Google Calendar shows it. */
    async pick(s) {
      const fallback = s.text || s.main || '';
      const token = session || newId();
      session = null;
      const r = await request('places', { method: 'POST', path: 'pick', body: { id: s.id, session: token, main: s.main || '', text: fallback, ...where() } }).catch(() => null);
      return (r && r.status === 200 && r.data && typeof r.data.location === 'string' && r.data.location) || fallback;
    },
    /** Typing stopped without a pick: the next text starts a new session. */
    reset() {
      session = null;
    },
  };
}
