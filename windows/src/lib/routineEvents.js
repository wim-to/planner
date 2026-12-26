// Routines in Google Calendar (docs/planner-spec.md, "Routines", Wim 2026-12-14): a planned routine
// is a Google Calendar event, in the calendar of its category (settings `routines.cats`, a category
// works like a light project: calendar, busy or free, colour, length). "Altijd inplannen" is a
// repeating event per time of the routine. Done and skipped stay log pages in Notion; the event
// stays in the calendar. The same rules are in android/app/.../data/model/RoutineEvents.kt.

import { ymd } from './dates.js';
import { endSeriesBefore } from './recurring.js';
import { isDue } from './routines.js';
import { dateLine } from './zones.js';

/** How long a planned routine lasts when neither it nor its category says (minutes). */
export const DEFAULT_ROUTINE_MIN = 15;
/** The event's private property that names its routine (the Notion page id without dashes). */
export const ROUTINE_PROP = 'plannerRoutine';
/** Set on the repeating events of "Altijd inplannen": the routine's time ("HH:MM"). */
export const SERIES_PROP = 'plannerRoutineAt';

const str = (v) => (typeof v === 'string' && v ? v : null);
const hex = (id) => String(id || '').replace(/-/g, '').toLowerCase();

/**
 * Settings' `routines.cats`: per category name ("" = Zonder categorie) {cal, free, color, minutes, weather?}:
 * the calendar its planned routines go in, whether they start as free, its colour and the length
 * of a planned moment. Anything else is dropped.
 */
export function normalizeRoutineCats(x) {
  const out = {};
  if (!x || typeof x !== 'object' || Array.isArray(x)) return out;
  for (const [name, c] of Object.entries(x)) {
    if (!c || typeof c !== 'object') continue;
    const minutes = Math.round(Number(c.minutes));
    out[String(name).trim()] = {
      cal: str(c.cal),
      free: c.free === true,
      color: typeof c.color === 'string' && /^#[0-9a-f]{6}$/i.test(c.color) ? c.color.toLowerCase() : null,
      minutes: Number.isFinite(minutes) && minutes >= 1 && minutes <= 1440 ? minutes : null,
      // "Show weather" (lib/weather.js), only written once on.
      ...(c.weather === true ? { weather: true } : {}),
    };
  }
  return out;
}

/** A category's own settings (none set: all empty). */
export const catSettings = (conf, category) => normalizeRoutineCats(conf && conf.cats)[category || ''] || { cal: null, free: false, color: null, minutes: null };

/**
 * The project a routine belongs to: the project of the routine databases it comes from (`projectId`,
 * routineSources, 2026-12-16); else (older settings) the first project, in the projects' order,
 * whose `routineCats` holds the routine's category ("" = Geen categorie); null: none.
 */
export function routineProject(r, projects) {
  if (r && r.projectId) {
    const own = (projects || []).find((p) => p.id === r.projectId);
    if (own) return own;
  }
  const cat = (r && r.category) || '';
  return (projects || []).find((p) => Array.isArray(p.routineCats) && p.routineCats.includes(cat)) || null;
}

/** The project each category belongs to: {category: project}, first project wins. */
export function categoryProjects(projects) {
  const out = {};
  for (const p of projects || []) for (const c of Array.isArray(p.routineCats) ? p.routineCats : []) if (!(c in out)) out[c] = p;
  return out;
}

/**
 * Where and how [r] is planned. A routine of a project ([projects], routineProject) goes in the
 * project's Projecttijd calendar, busy or free as that says, in its category's own colour when one
 * is set (Wim, 2026-12-16), else the project's (2026-12-15). Otherwise: its category's calendar, else the one of Zonder categorie (the default),
 * busy or free as the category that gave the calendar says, the category's colour. The length: the
 * routine's own, else its category's, else the default's, else DEFAULT_ROUTINE_MIN.
 */
export function routinePlace(r, conf, projects = (conf && conf.projects) || null) {
  const cat = catSettings(conf, r && r.category);
  const def = catSettings(conf, '');
  const minutes = (r && r.minutes) || cat.minutes || def.minutes || DEFAULT_ROUTINE_MIN;
  const p = routineProject(r, projects);
  if (p) return { cal: p.slotCal || cat.cal || def.cal || null, free: p.slotCal ? p.slotFree === true : cat.cal ? cat.free : def.free, color: cat.color || p.color || null, minutes };
  const own = !!cat.cal;
  return {
    cal: cat.cal || def.cal || null,
    free: own ? cat.free : def.free,
    color: cat.color || null,
    minutes,
  };
}

/** The calendars routines are planned in: loaded and shown like a project's time slot calendar. */
export const routineCalendars = (conf, projects = null) =>
  new Set([
    ...Object.values(normalizeRoutineCats(conf && conf.cats)).map((c) => c.cal),
    // The Projecttijd calendars of the projects that hold routines (2026-12-15).
    ...(projects || []).filter((p) => (Array.isArray(p.routineCats) && p.routineCats.length) || (Array.isArray(p.routineSources) && p.routineSources.length)).map((p) => p.slotCal),
  ].filter(Boolean));

/** The routine an event (lib/google.js fromGoogle) is a planned moment of, or null. */
export const routineIdOf = (ev) => (ev && ev.routineId ? ev.routineId : null);

const pad = (n) => String(n).padStart(2, '0');
const hm = (d) => `${pad(d.getHours())}:${pad(d.getMinutes())}`;

/**
 * The planned moments that events hold, as log entries of state Ingepland (so the rules of
 * lib/routines.js treat them as planned): {id "ev:<calId>|<eventId>", routine, day, time, state,
 * count, event: {calId, id, minutes, transparency, recurring}}. A whole-day event has no time.
 */
export function eventLogs(events) {
  const out = [];
  for (const ev of events || []) {
    const rid = routineIdOf(ev);
    if (!rid || ev.status === 'cancelled') continue;
    const start = new Date(ev.start);
    const end = new Date(ev.end);
    out.push({
      id: `ev:${ev.calId}|${ev.id}`,
      routine: hex(rid),
      day: ymd(start),
      time: ev.allDay ? null : hm(start),
      state: 'planned',
      count: 1,
      event: { calId: ev.calId, id: ev.id, minutes: ev.allDay ? null : Math.max(1, Math.round((end - start) / 60000)), transparency: ev.transparency || 'opaque', recurring: !!ev.recurringEventId, series: ev.routineAt || null },
    });
  }
  return out;
}

/** Whether a log entry is a planned moment held by an event (not a Notion page). */
export const isEventLog = (l) => !!l && typeof l.id === 'string' && l.id.startsWith('ev:');

/**
 * The Notion log with the planned moments of [events] in it: an event at a moment that already has
 * a page done or skipped gives that page its event (the calendar shows it ticked off); any other
 * event is a planned entry of its own.
 */
export function withEventLogs(logs, events) {
  const evs = eventLogs(events);
  if (!evs.length) return logs;
  const out = [...logs];
  for (const e of evs) {
    const i = out.findIndex((l) => !isEventLog(l) && !l.event && l.routine === e.routine && l.day === e.day && l.time === e.time && l.state !== 'planned');
    if (i >= 0) out[i] = { ...out[i], event: e.event };
    else out.push(e);
  }
  return out;
}

/** Routines whose "Altijd inplannen" moments are repeating events (they have a calendar): the calendar takes them from Google. */
export const seriesRoutines = (routines, conf) => new Set((routines || []).filter((r) => r.always && !r.paused && routinePlace(r, conf).cal).map((r) => hex(r.id)));

/** The id of the repeating event of [r] at [time]: fixed, so every device writes the same one ("rt" + page id + HHMM, base32hex). */
export const seriesId = (r, time) => `rt${hex(r.id)}${time.replace(':', '')}`;

const BYDAY = ['MO', 'TU', 'WE', 'TH', 'FR', 'SA', 'SU'];

/** The repeat rule of [r]'s "Altijd inplannen" events (RFC 5545), or null for a routine without fixed moments. */
export function seriesRule(r) {
  if (r.repeat === 'daily') return 'RRULE:FREQ=DAILY';
  if (r.repeat === 'days') return `RRULE:FREQ=WEEKLY;BYDAY=${r.days.map((d) => BYDAY[d - 1]).join(',')}`;
  if (r.repeat === 'every') return `RRULE:FREQ=DAILY;INTERVAL=${r.every}`;
  return null;
}

/** The first day from [today] on that [r] is due ("YYYY-MM-DD"), within a year; null when none. */
export function seriesStartDay(r, today) {
  const d0 = new Date(today.getFullYear(), today.getMonth(), today.getDate());
  for (let i = 0; i < 366; i += 1) {
    const d = new Date(d0.getFullYear(), d0.getMonth(), d0.getDate() + i);
    if (isDue({ ...r, paused: false }, d)) return ymd(d);
  }
  return null;
}

/**
 * The repeating events [r] should have (one per time), as {id, time, body}: none when it is paused,
 * not "Altijd inplannen", has no times or no calendar. [tz]: the IANA time zone the times are in.
 * Each starts at its first moment after [now]: what has begun is the past, which pastCopies keeps.
 */
export function seriesEvents(r, conf, now, tz) {
  const place = routinePlace(r, conf);
  const rule = seriesRule(r);
  if (!r.always || r.paused || !place.cal || !rule || !r.times.length) return [];
  const [y, mo, d] = [now.getFullYear(), now.getMonth(), now.getDate()];
  const today = seriesStartDay(r, now);
  const later = seriesStartDay(r, new Date(y, mo, d + 1));
  if (!today || !later) return [];
  return r.times.map((time) => {
    const [h, m] = time.split(':').map(Number);
    const day = new Date(y, mo, d, h, m) < now ? later : today;
    const end = h * 60 + m + place.minutes;
    const endDay = end >= 1440 ? ymd(new Date(Number(day.slice(0, 4)), Number(day.slice(5, 7)) - 1, Number(day.slice(8, 10)) + 1)) : day;
    const endAt = `${pad(Math.floor((end % 1440) / 60))}:${pad(end % 60)}`;
    return {
      id: seriesId(r, time),
      time,
      cal: place.cal,
      body: {
        summary: r.name,
        start: { dateTime: `${day}T${time}:00`, timeZone: tz },
        end: { dateTime: `${endDay}T${endAt}:00`, timeZone: tz },
        recurrence: [rule],
        transparency: place.free ? 'transparent' : 'opaque',
        // The routine reminds itself (Herinneren): no calendar reminders on top.
        reminders: { useDefault: false, overrides: [] },
        extendedProperties: { private: { [ROUTINE_PROP]: hex(r.id), [SERIES_PROP]: time } },
      },
    };
  });
}

/**
 * What changes in Google when [before] becomes [after] (either null: made or deleted): the series
 * to write ({id, cal, body}) and the ones to delete ({id, cal}): an old time, an old calendar, a
 * pause, "Altijd inplannen" off or the routine gone. [confBefore]: the settings before (a category's calendar changed).
 * `same`: the ones to write that were like that before (their `cal|id`): only the supply changed, say.
 * After a pause or "Altijd inplannen" off none is: Google doesn't have them any more.
 */
export function seriesChanges(before, after, conf, now, tz, confBefore = conf) {
  const want = after ? seriesEvents(after, conf, now, tz) : [];
  const had = before ? seriesEvents({ ...before, paused: false, always: true }, confBefore, now, tz) : [];
  const keep = new Set(want.map((w) => `${w.cal}|${w.id}`));
  const remove = had.filter((h) => !keep.has(`${h.cal}|${h.id}`)).map((h) => ({ id: h.id, cal: h.cal }));
  const looks = (x, r, c) => JSON.stringify([x.cal, x.id, x.body, routinePlace(r, c).color ?? null]);
  const were = new Set(before && before.always && !before.paused ? had.map((h) => looks(h, before, confBefore)) : []);
  return { write: want, remove, same: new Set(want.filter((w) => were.has(looks(w, after, conf))).map((w) => `${w.cal}|${w.id}`)) };
}

/**
 * Whether the "Altijd inplannen" series at [time] is one [r] no longer wants: another time, a pause,
 * "Altijd inplannen" off or a count. Never because of the calendar it is in: the user can have moved
 * the series there, or another Planner account of theirs keeps it there.
 */
export const seriesStale = (r, { time }) => !r.always || r.paused || r.repeat === 'count' || !r.times.includes(time);

/**
 * The "Altijd inplannen" series the loaded [events] belong to, each once: {cal, id, routine, time}. Only
 * those Planner made itself (their id is seriesId) under one of the [emails] signed in here: a shared
 * calendar can hold someone else's.
 */
export function seriesSeen(events, emails) {
  const mine = new Set((emails || []).filter(Boolean).map((x) => x.toLowerCase()));
  const out = new Map();
  for (const e of events || []) {
    if (!e.routineAt || !e.routineId || !e.creator || !mine.has(e.creator.toLowerCase())) continue;
    if (e.recurringEventId !== seriesId({ id: e.routineId }, e.routineAt)) continue;
    out.set(`${e.calId}|${e.recurringEventId}`, { cal: e.calId, id: e.recurringEventId, routine: hex(e.routineId), time: e.routineAt });
  }
  return [...out.values()];
}

// What a moment holds besides its times: kept in the past, and what makes one day differ from its series.
const KEPT = ['summary', 'description', 'location', 'colorId', 'transparency', 'visibility'];
const instant = (at) => new Date(at.dateTime);
const compact = (d) => d.toISOString().replace(/\D/g, '').slice(0, 12);
const pastProps = (item) => Object.fromEntries(Object.entries(item.extendedProperties?.private || {}).filter(([k]) => k !== SERIES_PROP));
const pastBody = (item, id) => ({
  id,
  ...Object.fromEntries(KEPT.filter((k) => item[k] !== undefined).map((k) => [k, item[k]])),
  start: item.start,
  end: item.end,
  reminders: { useDefault: false, overrides: [] },
  extendedProperties: { private: pastProps(item) },
});

/**
 * The events that keep the past of an "Altijd inplannen" series before it is written again or
 * deleted: a copy of [series] that ends before [cut], without the days that were deleted, and an
 * event of its own for each day that was changed on its own. [items]: its occurrences, deleted
 * ones included; both as Google sends them. The copy isn't the routine's series (no SERIES_PROP),
 * and its id is fixed, so a second try writes the same one. Empty without a past. [moved]: also a
 * moment from before [cut] that was moved to after it (the routine goes on, so that one is still to come).
 */
export function pastCopies(series, items, cut, moved = false) {
  const long = instant(series.end) - instant(series.start);
  const days = items.filter((i) => i.originalStartTime?.dateTime).map((i) => ({ i, at: instant(i.originalStartTime) }));
  const shown = days.filter(({ i, at }) => i.status !== 'cancelled' && i.start?.dateTime && (instant(i.start) < cut || (moved && at < cut)));
  const look = (i) => JSON.stringify([KEPT.map((k) => i[k] ?? null), Object.entries(pastProps(i)).sort()]);
  const own = shown.filter(({ i, at }) => +instant(i.start) !== +at || instant(i.end) - instant(i.start) !== long || look(i) !== look(series));
  const plain = shown.filter((x) => !own.includes(x)).map((x) => +x.at);
  const id = `${series.id}p${compact(instant(series.start))}`;
  const out = [];
  if (plain.length) {
    // Until the last one there was: a series ended in Google itself doesn't go on.
    const last = Math.max(...plain);
    const left = days.filter(({ at }) => +at <= last && !plain.includes(+at)).map(({ at }) => at);
    const recurrence = endSeriesBefore(series.recurrence, new Date(last + 1000), false);
    out.push({ ...pastBody(series, id), recurrence: left.length ? [...recurrence, dateLine('EXDATE', left, false)] : recurrence });
  }
  return [...out, ...own.map(({ i, at }) => pastBody(i, `${id}d${compact(at)}`))];
}

/** The body of a single planned moment of [r] on [day] ("YYYY-MM-DD") at [time] ("HH:MM", null: the whole day) for [minutes]. */
export function momentEvent(r, place, day, time, minutes, free = place.free) {
  const base = { summary: r.name, transparency: free ? 'transparent' : 'opaque', extendedProperties: { private: { [ROUTINE_PROP]: hex(r.id) } } };
  if (!time) {
    const [y, m, d] = day.split('-').map(Number);
    return { ...base, allDay: true, start: new Date(y, m - 1, d), end: new Date(y, m - 1, d + 1) };
  }
  const start = new Date(`${day}T${time}:00`);
  return { ...base, allDay: false, start, end: new Date(start.getTime() + (minutes || place.minutes) * 60000) };
}

/**
 * The log pages of before 2026-12-14 that still say a routine is planned (state Ingepland): since
 * then a planned moment is a Google Calendar event, so each of these becomes one and the page goes
 * (Wim, 2026-12-15, structure analysis 7). Pages that wait to be sent (`isTemp(id)`) and pages of a
 * routine that is not loaded are left. `events`: the loaded events; a page whose moment already has
 * an event (made on another device) is `covered`: only the page goes.
 * Returns [{routine, log, covered}] (Android: RoutineEvents.legacyPlanned).
 */
export function legacyPlanned(logs, routines, events = [], isTemp = () => false) {
  const byId = new Map((routines || []).map((r) => [hex(r.id), r]));
  const held = new Set(eventLogs(events).map((e) => `${e.routine}|${e.day}|${e.time || ''}`));
  const out = [];
  for (const l of logs || []) {
    if (!l || l.state !== 'planned' || isEventLog(l) || l.event || isTemp(l.id)) continue;
    const routine = byId.get(hex(l.routine));
    if (routine) out.push({ routine, log: l, covered: held.has(`${hex(l.routine)}|${l.day}|${l.time || ''}`) });
  }
  return out;
}
