// The weather of one opened event, project time or routine (docs/planner-spec.md, "Weather"):
//
//   POST /places/weather {location?, home?, start, end | date, language?, region?}
//        -> 200 {weather: {kind, temp, rain, day, place, lat, lon} | null}
//
// The location (else the home location) becomes coordinates through Google (Places API (New): Text
// Search for the id only, then Place Details with Essentials fields), and only those coordinates,
// rounded to about a kilometre, go to Open-Meteo. Every app shows what this answers, so the rules are here.
// The phone opens a weather app at those same coordinates. Nothing is stored. `null`: nothing sure to show, and the apps then show nothing.

const PLACES = 'https://places.googleapis.com/v1/';
const FORECAST = 'https://api.open-meteo.com/v1/forecast';
const HOUR = 3600 * 1000;
const DAY = 24 * HOUR;
/** Today and the 7 days after it. */
export const FORECAST_DAYS = 8;

/** A text to compare names with: no accents, capitals or punctuation, one space between words. */
const fold = (v) =>
  String(v || '')
    .normalize('NFD')
    .replace(/\p{M}/gu, '')
    .toLowerCase()
    .replace(/[^\p{L}\p{N}]+/gu, ' ')
    .trim();

const ONLINE_RE = /^(online|virtual|(microsoft |ms )?teams|zoom|google meet|webex|skype|en ligne|en l[ií]nea)(?![\p{L}\p{N}])/iu;

/** The part of an event's location that names a place: '' for a video call's address or name. */
export function placeText(location) {
  const text = String(location || '')
    .replace(/https?:\/\/\S+/gi, ' ')
    .replace(/\s+/g, ' ')
    .replace(/^[\s;,|-]+|[\s;,|-]+$/g, '');
  return ONLINE_RE.test(text) ? '' : text;
}

/** Address parts that name a town or its district, the most telling first. */
const TOWN_TYPES = ['locality', 'postal_town', 'sublocality', 'administrative_area_level_3', 'administrative_area_level_2'];
/** A place that is itself such an area: its name alone is enough. */
const AREA_TYPES = [...TOWN_TYPES, 'neighborhood', 'postal_code'];

const typed = (component, type) => Array.isArray(component.types) && component.types.includes(type);

/** The town of a place (Place Details), or ''. */
export function townOf(place) {
  const parts = Array.isArray(place.addressComponents) ? place.addressComponents : [];
  for (const type of TOWN_TYPES) {
    const found = parts.find((c) => typed(c, type) && c.longText);
    if (found) return found.longText;
  }
  return '';
}

/** Google or Open-Meteo can't answer now, so nothing is known about the weather. */
export class WeatherUnavailable extends Error {}

/**
 * Whether Google's best guess is really the place the text names: it is a town, or its town or
 * postal code is in the text. "Room 3" or a chain's name alone finds something, somewhere.
 */
export function isNamedIn(text, place) {
  if ((Array.isArray(place.types) ? place.types : []).some((x) => AREA_TYPES.includes(x))) return true;
  const inText = ` ${fold(text)} `;
  return (Array.isArray(place.addressComponents) ? place.addressComponents : []).some((c) => {
    if (typed(c, 'postal_code')) return !!c.longText && inText.includes(` ${fold(c.longText)} `);
    if (!TOWN_TYPES.some((x) => typed(c, x))) return false;
    // "Brussels" also names Brussel; a very short name has to be the whole word.
    return [c.longText, c.shortText].some((n) => {
      const name = fold(n);
      return !!name && inText.includes(name.length < 4 ? ` ${name} ` : ` ${name}`);
    });
  });
}

/** WMO weather codes (Open-Meteo's `weather_code`) as the few kinds the apps have an icon for. */
export function kindOf(code) {
  if (!Number.isFinite(code)) return null;
  if (code <= 1) return 'clear';
  if (code === 2) return 'partly';
  if (code === 3) return 'cloudy';
  if (code <= 48) return 'fog';
  if ((code >= 71 && code <= 77) || code === 85 || code === 86) return 'snow';
  if (code >= 95) return 'storm';
  return 'rain';
}

const max = (list) => {
  const known = list.filter(Number.isFinite);
  return known.length ? Math.max(...known) : null;
};

/**
 * One item's weather from Open-Meteo's answer. Timed: the temperature at the start, and the highest
 * chance of rain and the heaviest weather between start and end. `date`: that day's high.
 */
export function pickWeather(body, { start, end, date }) {
  const at = (block, key) => (block && Array.isArray(block[key]) ? block[key] : []);
  let temp;
  let rain;
  let code;
  let day = true;
  if (date) {
    const offset = Number(body.utc_offset_seconds) || 0;
    const i = at(body.daily, 'time').findIndex((x) => new Date((x + offset) * 1000).toISOString().slice(0, 10) === date);
    if (i < 0) return null;
    temp = at(body.daily, 'temperature_2m_max')[i];
    rain = at(body.daily, 'precipitation_probability_max')[i];
    code = at(body.daily, 'weather_code')[i];
  } else {
    const times = at(body.hourly, 'time').map((x) => x * 1000);
    const first = times.findIndex((x) => x <= start && start < x + HOUR);
    if (first < 0) return null;
    // Open-Meteo's rain of an hour is about the hour before it.
    const until = Math.max(end, start + 1) + HOUR;
    const during = times.flatMap((x, i) => (x > start && x < until ? [i] : []));
    temp = at(body.hourly, 'temperature_2m')[first];
    rain = max(during.map((i) => at(body.hourly, 'precipitation_probability')[i]));
    code = max(during.map((i) => at(body.hourly, 'weather_code')[i])) ?? at(body.hourly, 'weather_code')[first];
    day = at(body.hourly, 'is_day')[first] !== 0;
  }
  const kind = kindOf(code);
  if (!kind || !Number.isFinite(temp)) return null;
  // `+ 0`: never "-0".
  return { kind, temp: Math.round(temp) + 0, rain: Number.isFinite(rain) ? Math.round(rain) : null, day };
}

/** The asked time, from now on for something that is going on; null when it is over, too far or no time. */
export function askedTime(body, now) {
  if (typeof body.date === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(body.date)) {
    const noon = Date.parse(`${body.date}T12:00:00Z`);
    return noon > now - 2 * DAY && noon < now + (FORECAST_DAYS + 1) * DAY ? { date: body.date } : null;
  }
  const { start, end } = body;
  if (!Number.isFinite(start) || !Number.isFinite(end) || end < start || end <= now || start > now + FORECAST_DAYS * DAY) return null;
  return { start: Math.max(start, now), end };
}

/** Busy or broken for now: said, so the apps ask again. A refusal that stays (400, 403, 404) is no weather: they keep that a while. */
function unanswered(r) {
  if (r.status === 429 || r.status >= 500) throw new WeatherUnavailable();
  return null;
}

/** {lat, lon, place} of a text, or null. `sure`: the text was chosen as a place (home). */
async function locate(text, options, key, fetchImpl, sure) {
  const headers = { 'Content-Type': 'application/json', 'X-Goog-Api-Key': key };
  const found = await fetchImpl(`${PLACES}places:searchText`, {
    method: 'POST',
    headers: { ...headers, 'X-Goog-FieldMask': 'places.id' },
    body: JSON.stringify({ textQuery: text, pageSize: 1, ...options }),
  });
  if (!found.ok) return unanswered(found);
  const { places } = await found.json().catch(() => ({}));
  const id = Array.isArray(places) && places[0] && places[0].id;
  if (typeof id !== 'string' || !/^[A-Za-z0-9_-]{1,300}$/.test(id)) return null;
  const r = await fetchImpl(`${PLACES}places/${id}?${new URLSearchParams(options)}`, {
    headers: { ...headers, 'X-Goog-FieldMask': 'location,types,addressComponents' },
  });
  if (!r.ok) return unanswered(r);
  const place = await r.json().catch(() => ({}));
  const { latitude, longitude } = place.location || {};
  if (!Number.isFinite(latitude) || !Number.isFinite(longitude) || !(sure || isNamedIn(text, place))) return null;
  return { lat: latitude.toFixed(2), lon: longitude.toFixed(2), place: townOf(place) || text.split(',')[0].trim() };
}

/**
 * `body.weather` for the apps, or null when there is none to show. `options`: Google's language and region.
 * Throws WeatherUnavailable when Google or Open-Meteo can't answer now: the apps keep a null for a while.
 */
export async function weatherFor(body, options, key, fetchImpl, now) {
  const time = askedTime(body, now);
  if (!time) return null;
  const own = placeText(body.location).slice(0, 200);
  // Home only when the event names no place: home's weather would be wrong for a place not found.
  const text = own || String(body.home || '').trim().slice(0, 200);
  if (!text) return null;
  const spot = await locate(text, options, key, fetchImpl, !own);
  if (!spot) return null;
  const query = new URLSearchParams({
    latitude: spot.lat,
    longitude: spot.lon,
    ...(time.date
      ? { daily: 'weather_code,temperature_2m_max,precipitation_probability_max' }
      : { hourly: 'weather_code,temperature_2m,precipitation_probability,is_day' }),
    timezone: 'auto',
    timeformat: 'unixtime',
    forecast_days: String(FORECAST_DAYS),
  });
  const r = await fetchImpl(`${FORECAST}?${query}`);
  if (!r.ok) throw new WeatherUnavailable();
  const weather = pickWeather(await r.json().catch(() => ({})), time);
  return weather && { ...weather, place: spot.place, lat: Number(spot.lat), lon: Number(spot.lon) };
}
