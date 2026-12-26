// The weather of an opened event, project time or planned routine (docs/planner-spec.md, "Weather"):
// icon, temperature and chance of rain for its location, else for the home location of the settings
// (`home`). The Planner server looks it up and holds the rules about places (worker/src/weather.js);
// here only which items ask, and when. Android: data/model/Weather.kt.

import { addDays, dayStart, ymd } from './dates.js';
import { compactByDefault } from './dayLabels.js';
import { isStatus } from './statusEvents.js';

/** Weather shows for today and this many days after it. */
export const DAYS_AHEAD = 7;
/** An answer is used again for half an hour. */
export const KEEP_MS = 30 * 60 * 1000;

/**
 * Whether an event has weather: not birthdays, holidays, out of office, focus time or a working
 * location. A planned routine shows it on its own panel, as its category says.
 */
export const eventHasWeather = (ev) => !!ev && !isStatus(ev) && ev.eventType !== 'birthday' && !compactByDefault(ev.calId) && !ev.routineId;

/** Whether routines of `category` show the weather (Settings, `routines.cats.<name>.weather`). */
export const categoryHasWeather = (settings, category) => settings?.routines?.cats?.[category || '']?.weather === true;

/**
 * What to ask the server about an item ({start, end, allDay} as in the calendar, an all-day end is the day
 * after), or null: over, more than a week ahead, or no place at all. Several whole days: the first still to come.
 */
export function weatherQuery({ start, end, allDay = false, location = '' }, home, now) {
  const place = { ...(String(location || '').trim() ? { location: location.trim() } : {}), ...(String(home || '').trim() ? { home: home.trim() } : {}) };
  if (!Object.keys(place).length || !(start?.getTime() <= end?.getTime())) return null;
  const today = dayStart(now);
  if (end <= (allDay ? today : now) || dayStart(start) > addDays(today, DAYS_AHEAD)) return null;
  return allDay ? { ...place, date: ymd(start > today ? start : today) } : { ...place, start: start.getTime(), end: end.getTime() };
}

/** A routine's planned moment ({day, start, end} of its Planning row) as an item for weatherQuery, or null. */
export function momentItem({ day, start, end } = {}, minutes = 30) {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(day || '');
  if (!m) return null;
  const at = (time) => new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]), ...time.split(':').map(Number));
  const midnight = at('00:00');
  if (!start) return { start: midnight, end: addDays(midnight, 1), allDay: true };
  const from = at(start);
  if (!end) return { start: from, end: new Date(from.getTime() + minutes * 60000) };
  const to = at(end);
  return { start: from, end: to > from ? to : addDays(to, 1) };
}

/** createWeather(request, {where}) -> {get(query)}: {kind, temp, rain, day, place}, or null when there is none to show. */
export function createWeather(request, { where = () => ({}), now = Date.now } = {}) {
  const kept = new Map();
  return {
    async get(query) {
      const body = { ...query, ...where() };
      const key = JSON.stringify(body);
      const old = kept.get(key);
      if (old && now() - old.at < KEEP_MS) return old.weather;
      const r = await request('places', { method: 'POST', path: 'weather', body }).catch(() => null);
      if (!r || r.status !== 200 || !r.data) return null;
      const w = r.data.weather;
      const weather = w && typeof w.kind === 'string' && Number.isFinite(w.temp) ? w : null;
      kept.delete(key);
      kept.set(key, { at: now(), weather });
      if (kept.size > 50) kept.delete(kept.keys().next().value);
      return weather;
    },
  };
}
