// Routines (docs/planner-spec.md, "Routines"): things to do again and again (medication, vitamins,
// plants, a backup). Stored in the person's own Notion, in two databases: the routines and their
// log (one page per moment done, planned or skipped; a "X keer per dag/week/maand" routine keeps one
// log page per day with its count). Missed moments are never stored: they follow from the rules.
// The same rules are in android/app/.../data/model/Routines.kt; every case here has a twin test in RoutinesTest.kt.

import { isIcon } from './icons.js';
import { ymd } from './dates.js';
import { formatIds, formatLink, normalizeLink, parseIds, parseLink } from './health.js';

/** The property names of the routines database (fixed, whatever the app's language). */
export const PROPS = {
  name: 'Naam',
  icon: 'Icoon',
  times: 'Tijden',
  repeat: 'Herhalen',
  days: 'Dagen',
  every: 'Om de',
  from: 'Vanaf',
  count: 'Aantal',
  period: 'Periode',
  always: 'Altijd inplannen',
  remind: 'Herinneren',
  keep: 'Blijven herinneren',
  paused: 'Gepauzeerd',
  /** Optional: the Health Connect link (lib/health.js). Added to the database when a routine first gets one. */
  hc: 'Health Connect',
};
/** The property names of the log database. */
export const LOG_PROPS = { name: 'Naam', routine: 'Routine', moment: 'Moment', status: 'Status', count: 'Aantal', hc: 'Health Connect' };
/** The properties a database may lack: added when first needed, never asked for when picking one. */
const OPTIONAL = [PROPS.hc];

export const REPEATS = ['daily', 'days', 'every', 'count'];
export const PERIODS = ['day', 'week', 'month'];
export const STATES = ['done', 'planned', 'skipped'];
/** The option names in Notion for each kind (fixed, like the property names). */
export const REPEAT_NAMES = { daily: 'Elke dag', days: 'Bepaalde dagen', every: 'Om de X dagen', count: 'X keer per periode' };
export const PERIOD_NAMES = { day: 'Dag', week: 'Week', month: 'Maand' };
export const STATE_NAMES = { done: 'Gedaan', planned: 'Ingepland', skipped: 'Overgeslagen' };
/** Monday first, ISO numbers 1-7. */
export const DAY_NAMES = ['Ma', 'Di', 'Wo', 'Do', 'Vr', 'Za', 'Zo'];

/** A moment counts as missed this long after its time (when no later moment came first). */
export const MISSED_AFTER_MIN = 60;
/** How far back the log is read: enough for the 4-week grid, the 30-day rate and a streak of months. */
export const LOG_DAYS = 120;

const plain = (rich) => (rich || []).map((r) => r.plain_text ?? r.text?.content ?? '').join('');
const keyOf = (names, name, fallback) => Object.keys(names).find((k) => names[k] === name) || fallback;
const isoDay = (d) => ((d.getDay() + 6) % 7) + 1;
const dayStart = (d) => new Date(d.getFullYear(), d.getMonth(), d.getDate());
const addDays = (d, n) => new Date(d.getFullYear(), d.getMonth(), d.getDate() + n);
const parseYmd = (s) => {
  const [y, m, d] = String(s).split('-').map(Number);
  return new Date(y, m - 1, d);
};
const clampInt = (v, lo, hi, dflt) => {
  const n = Math.round(Number(v));
  return Number.isFinite(n) ? Math.min(hi, Math.max(lo, n)) : dflt;
};

/** "8:00, 20:00 07:30" → ["07:30", "08:00", "20:00"]: valid times only, sorted, no doubles. */
export function parseTimes(text) {
  const out = new Set();
  for (const m of String(text || '').matchAll(/(\d{1,2})[:.h](\d{2})/g)) {
    const h = Number(m[1]);
    const min = Number(m[2]);
    if (h < 24 && min < 60) out.add(`${String(h).padStart(2, '0')}:${String(min).padStart(2, '0')}`);
  }
  return [...out].sort();
}

/** A routine with every field valid (what the form and the rules work with). */
export function normalizeRoutine(r = {}) {
  const repeat = REPEATS.includes(r.repeat) ? r.repeat : 'daily';
  const days = [...new Set((Array.isArray(r.days) ? r.days : []).map(Number).filter((d) => d >= 1 && d <= 7))].sort();
  return {
    id: r.id || null,
    url: r.url || '',
    name: String(r.name || '').trim(),
    icon: isIcon(r.icon) ? r.icon : '',
    times: Array.isArray(r.times) ? parseTimes(r.times.join(' ')) : parseTimes(r.times),
    repeat,
    days: repeat === 'days' && !days.length ? [1, 2, 3, 4, 5, 6, 7] : days,
    every: clampInt(r.every, 2, 365, 2),
    from: /^\d{4}-\d{2}-\d{2}$/.test(r.from || '') ? r.from : null,
    count: clampInt(r.count, 1, 99, 1),
    period: PERIODS.includes(r.period) ? r.period : 'day',
    always: !!r.always && repeat !== 'count',
    remind: r.remind !== false,
    keep: !!r.keep,
    paused: !!r.paused,
    hc: normalizeLink(r.hc),
  };
}

/** A routine from its Notion page. */
export function routineFromPage(page) {
  const p = page.properties || {};
  const text = (name) => plain(p[name]?.rich_text);
  const days = (p[PROPS.days]?.multi_select || []).map((o) => DAY_NAMES.indexOf(o.name) + 1).filter((d) => d > 0);
  return normalizeRoutine({
    id: page.id,
    url: page.url,
    name: plain(p[PROPS.name]?.title),
    icon: text(PROPS.icon),
    times: text(PROPS.times),
    repeat: keyOf(REPEAT_NAMES, p[PROPS.repeat]?.select?.name, 'daily'),
    days,
    every: p[PROPS.every]?.number,
    from: p[PROPS.from]?.date?.start?.slice(0, 10) || null,
    count: p[PROPS.count]?.number,
    period: keyOf(PERIOD_NAMES, p[PROPS.period]?.select?.name, 'day'),
    always: !!p[PROPS.always]?.checkbox,
    remind: p[PROPS.remind] ? !!p[PROPS.remind].checkbox : true,
    keep: !!p[PROPS.keep]?.checkbox,
    paused: !!p[PROPS.paused]?.checkbox,
    hc: parseLink(text(PROPS.hc)),
  });
}

/** Whether a Notion page's database has the column "Health Connect" (every page lists all columns). */
export const hasHcColumn = (page) => !!page?.properties && PROPS.hc in page.properties;

const rt = (s) => ({ rich_text: s ? [{ type: 'text', text: { content: s } }] : [] });

/**
 * A routine's Notion properties (for a new page or an update). [hcColumn]: the database has the
 * column "Health Connect" (without it the link is left out, so a database without one still works).
 */
export function routineProps(routine, hcColumn = false) {
  const r = normalizeRoutine(routine);
  return {
    ...(hcColumn ? { [PROPS.hc]: rt(formatLink(r.hc)) } : {}),
    [PROPS.name]: { title: [{ type: 'text', text: { content: r.name } }] },
    [PROPS.icon]: rt(r.icon),
    [PROPS.times]: rt(r.repeat === 'count' ? r.times.slice(0, 1).join('') : r.times.join(', ')),
    [PROPS.repeat]: { select: { name: REPEAT_NAMES[r.repeat] } },
    [PROPS.days]: { multi_select: r.repeat === 'days' ? r.days.map((d) => ({ name: DAY_NAMES[d - 1] })) : [] },
    [PROPS.every]: { number: r.repeat === 'every' ? r.every : null },
    [PROPS.from]: { date: r.repeat === 'every' && r.from ? { start: r.from } : null },
    [PROPS.count]: { number: r.repeat === 'count' ? r.count : null },
    [PROPS.period]: { select: r.repeat === 'count' ? { name: PERIOD_NAMES[r.period] } : null },
    [PROPS.always]: { checkbox: r.always },
    [PROPS.remind]: { checkbox: r.remind },
    [PROPS.keep]: { checkbox: r.keep },
    [PROPS.paused]: { checkbox: r.paused },
  };
}

const options = (names) => ({ options: Object.values(names).map((name) => ({ name })) });

/** The properties of a new routines database ("Databases aanmaken in Notion"). */
export function routinesDbProps() {
  return {
    [PROPS.name]: { title: {} },
    [PROPS.icon]: { rich_text: {} },
    [PROPS.times]: { rich_text: {} },
    [PROPS.repeat]: { select: options(REPEAT_NAMES) },
    [PROPS.days]: { multi_select: { options: DAY_NAMES.map((name) => ({ name })) } },
    [PROPS.every]: { number: {} },
    [PROPS.from]: { date: {} },
    [PROPS.count]: { number: {} },
    [PROPS.period]: { select: options(PERIOD_NAMES) },
    [PROPS.always]: { checkbox: {} },
    [PROPS.remind]: { checkbox: {} },
    [PROPS.keep]: { checkbox: {} },
    [PROPS.paused]: { checkbox: {} },
    [PROPS.hc]: { rich_text: {} },
  };
}

/** The properties of a new log database, related to the routines database. */
export function logDbProps(routinesDbId) {
  return {
    [LOG_PROPS.name]: { title: {} },
    [LOG_PROPS.routine]: { relation: { database_id: routinesDbId, single_property: {} } },
    [LOG_PROPS.moment]: { date: {} },
    [LOG_PROPS.status]: { select: options(STATE_NAMES) },
    [LOG_PROPS.count]: { number: {} },
    [LOG_PROPS.hc]: { rich_text: {} },
  };
}

/**
 * What a picked database lacks to work as the routines or log database: the names of the missing
 * properties (empty when it fits). [kind] is "routines" or "log"; [schema] from notion.parseSchema.
 */
export function missingProps(kind, schema) {
  const want = kind === 'log' ? logDbProps('x') : routinesDbProps();
  const have = new Map((schema?.props || []).map((p) => [p.name, p.type]));
  return Object.entries(want)
    .filter(([name]) => !OPTIONAL.includes(name))
    .filter(([name, conf]) => {
      const type = Object.keys(conf)[0];
      return type === 'title' ? !(schema?.props || []).some((p) => p.type === 'title') : have.get(name) !== type;
    })
    .map(([name]) => name);
}

/** A log entry from its Notion page: {id, routine, day, time, state, count}; null when it names no routine or day. */
export function logFromPage(page) {
  const p = page.properties || {};
  const routine = (p[LOG_PROPS.routine]?.relation || [])[0]?.id || null;
  const start = p[LOG_PROPS.moment]?.date?.start || '';
  if (!routine || !/^\d{4}-\d{2}-\d{2}/.test(start)) return null;
  const time = /T(\d{2}:\d{2})/.exec(start);
  const log = {
    id: page.id,
    routine: routine.replace(/-/g, ''),
    day: start.slice(0, 10),
    time: time ? time[1] : null,
    state: keyOf(STATE_NAMES, p[LOG_PROPS.status]?.select?.name, 'done'),
    count: clampInt(p[LOG_PROPS.count]?.number ?? 1, 0, 999, 1),
  };
  // A tick from Health Connect: its ids and what counted (the page's name).
  const hc = parseIds(plain(p[LOG_PROPS.hc]?.rich_text));
  return hc.length ? { ...log, hc, label: plain(p[LOG_PROPS.name]?.title) } : log;
}

/**
 * A log page's properties: [entry] {day, time, state, count}; [offset] the time zone offset of the
 * moment ("+01:00"), so Notion shows it at the person's own time.
 */
export function logProps(routine, entry, offset = '+00:00') {
  const start = entry.time ? `${entry.day}T${entry.time}:00${offset}` : entry.day;
  const hc = entry.hc || [];
  return {
    // A tick from Health Connect is named after what counted ("Hardlopen, 32 min").
    [LOG_PROPS.name]: { title: [{ type: 'text', text: { content: (hc.length && entry.label) || routine.name || '' } }] },
    ...(hc.length ? { [LOG_PROPS.hc]: rt(formatIds(hc)) } : {}),
    [LOG_PROPS.routine]: { relation: [{ id: routine.id }] },
    [LOG_PROPS.moment]: { date: { start } },
    [LOG_PROPS.status]: { select: { name: STATE_NAMES[entry.state] || STATE_NAMES.done } },
    [LOG_PROPS.count]: { number: entry.count ?? 1 },
  };
}

/** The log query from [day] on ("YYYY-MM-DD"), newest first. */
export const logQuery = (fromDay) => ({
  filter: { property: LOG_PROPS.moment, date: { on_or_after: fromDay } },
  sorts: [{ property: LOG_PROPS.moment, direction: 'descending' }],
});

const sameId = (a, b) => String(a || '').replace(/-/g, '') === String(b || '').replace(/-/g, '');

/** Whether a fixed-moment routine is due on [day] (a Date). Count routines and paused ones never are. */
export function isDue(routine, day) {
  const r = routine;
  if (r.paused || r.repeat === 'count') return false;
  if (r.repeat === 'days') return r.days.includes(isoDay(day));
  if (r.repeat === 'every') {
    const from = r.from ? parseYmd(r.from) : dayStart(day);
    const diff = Math.round((dayStart(day) - from) / 86400000);
    return diff >= 0 && diff % r.every === 0;
  }
  return true;
}

/** The moments of [day]: its times, or one moment without a time; none when not due. */
export const momentsOn = (routine, day) => (isDue(routine, day) ? (routine.times.length ? routine.times : [null]) : []);

/** The first and the day after the last day ("YYYY-MM-DD") of the [period] that holds [day]. */
export function periodRange(period, day, weekStart = 1) {
  const d = dayStart(day);
  if (period === 'week') {
    const back = (d.getDay() - (weekStart % 7) + 7) % 7;
    const first = addDays(d, -back);
    return [ymd(first), ymd(addDays(first, 7))];
  }
  if (period === 'month') return [ymd(new Date(d.getFullYear(), d.getMonth(), 1)), ymd(new Date(d.getFullYear(), d.getMonth() + 1, 1))];
  return [ymd(d), ymd(addDays(d, 1))];
}

const minutes = (hhmm) => Number(hhmm.slice(0, 2)) * 60 + Number(hhmm.slice(3, 5));

/**
 * Each moment of [routine] on [day] with its state: done, skipped, planned (in the calendar, not done
 * yet), missed (a past day, or more than MISSED_AFTER_MIN after its time, or the next moment has
 * come) or open. A log entry goes to the moment with its own time, else to the first moment left.
 * [logs] are the routine's entries (any day).
 */
export function momentStates(routine, day, logs, now = new Date()) {
  const key = ymd(day);
  const moments = momentsOn(routine, day);
  const entries = logs.filter((l) => sameId(l.routine, routine.id) && l.day === key);
  const left = [...entries];
  const take = (time) => {
    const i = left.findIndex((l) => l.time === time);
    return i >= 0 ? left.splice(i, 1)[0] : null;
  };
  const picked = moments.map((time) => take(time));
  moments.forEach((_, i) => {
    if (!picked[i] && left.length) picked[i] = left.shift();
  });
  const today = ymd(now);
  const nowMin = now.getHours() * 60 + now.getMinutes();
  return moments.map((time, i) => {
    const log = picked[i];
    if (log && (log.state === 'done' || log.state === 'skipped')) return { time, state: log.state, log };
    let late = key < today;
    if (key === today && time) {
      const next = moments[i + 1];
      late = nowMin >= minutes(time) + MISSED_AFTER_MIN || (!!next && nowMin >= minutes(next));
    }
    if (late) return { time, state: 'missed', log };
    return { time, state: log ? 'planned' : 'open', log };
  });
}

/** A count routine's progress in the period that holds [day]: {done, target, from, to}. */
export function countProgress(routine, day, logs, weekStart = 1) {
  const [from, to] = periodRange(routine.period, day, weekStart);
  const done = logs
    .filter((l) => sameId(l.routine, routine.id) && l.state === 'done' && l.day >= from && l.day < to)
    .reduce((n, l) => n + l.count, 0);
  return { done, target: routine.count, from, to };
}

/** The log entry a +1 adds to (the day's own page of a count routine), or null when there is none yet. */
export const dayEntry = (routine, day, logs) =>
  logs.find((l) => sameId(l.routine, routine.id) && l.day === ymd(day) && l.state === 'done') || null;

/** How a day went for a fixed-moment routine: none (not due), future, done, partial, skipped or missed. */
export function dayState(routine, day, logs, now = new Date()) {
  if (ymd(day) > ymd(now)) return 'future';
  const states = momentStates(routine, day, logs, now);
  if (!states.length) return 'none';
  if (states.every((s) => s.state === 'done')) return 'done';
  if (states.every((s) => s.state === 'skipped')) return 'skipped';
  if (states.some((s) => s.state === 'done')) return states.some((s) => s.state === 'missed') ? 'partial' : 'open';
  if (states.some((s) => s.state === 'missed')) return 'missed';
  return 'open';
}

/**
 * The streak: due days (count routines: periods) in a row that were fully done, back from today.
 * Today (this period) counts once done and never breaks the streak while it is still going. A
 * skipped day neither breaks nor adds. Looks back LOG_DAYS days at most (what is loaded).
 */
export function streak(routine, logs, now = new Date(), weekStart = 1) {
  if (routine.repeat === 'count') {
    let n = 0;
    let day = dayStart(now);
    const first = countProgress(routine, day, logs, weekStart);
    if (first.done >= first.target) n += 1;
    for (let i = 0; i < 200; i++) {
      day = addDays(parseYmd(periodRange(routine.period, day, weekStart)[0]), -1);
      if (ymd(day) < ymd(addDays(now, -LOG_DAYS))) break;
      const p = countProgress(routine, day, logs, weekStart);
      if (p.done < p.target) break;
      n += 1;
    }
    return n;
  }
  let n = 0;
  for (let i = 0; i <= LOG_DAYS; i++) {
    const day = addDays(now, -i);
    const s = dayState(routine, day, logs, now);
    if (s === 'done') n += 1;
    else if (s === 'none' || s === 'skipped' || (i === 0 && s === 'open')) continue;
    else break;
  }
  return n;
}

/**
 * The share of moments done over the last [days] days before today (count routines: whole periods
 * that ended in that time): {done, total}. Today is left out because it is not over yet.
 */
export function rate(routine, logs, now = new Date(), days = 30, weekStart = 1) {
  if (routine.repeat === 'count') {
    let done = 0;
    let total = 0;
    let day = addDays(parseYmd(periodRange(routine.period, now, weekStart)[0]), -1);
    const stop = ymd(addDays(now, -days));
    while (ymd(day) >= stop && total < 400) {
      const p = countProgress(routine, day, logs, weekStart);
      if (p.from < stop) break;
      total += 1;
      if (p.done >= p.target) done += 1;
      day = addDays(parseYmd(p.from), -1);
    }
    return { done, total };
  }
  let done = 0;
  let total = 0;
  for (let i = 1; i <= days; i++) {
    for (const s of momentStates(routine, addDays(now, -i), logs, now)) {
      if (s.state === 'skipped') continue;
      total += 1;
      if (s.state === 'done') done += 1;
    }
  }
  return { done, total };
}

/** The last 28 days ending today, oldest first: [{day, state}] for the 4-week grid. */
export function grid(routine, logs, now = new Date()) {
  const out = [];
  for (let i = 27; i >= 0; i--) {
    const day = addDays(now, -i);
    if (routine.repeat === 'count') {
      const n = logs.filter((l) => sameId(l.routine, routine.id) && l.state === 'done' && l.day === ymd(day)).reduce((a, l) => a + l.count, 0);
      out.push({ day: ymd(day), state: n > 0 ? 'done' : 'none' });
    } else out.push({ day: ymd(day), state: dayState(routine, day, logs, now) });
  }
  return out;
}

/**
 * The Routines tab: today's fixed-moment routines in time order (with their moment states), the
 * count routines by period (day, week, month) with their progress, and the paused ones.
 */
export function overview(routines, logs, now = new Date(), weekStart = 1) {
  const today = [];
  const counts = { day: [], week: [], month: [] };
  const paused = [];
  for (const r of routines) {
    if (r.paused) paused.push(r);
    else if (r.repeat === 'count') counts[r.period].push({ routine: r, progress: countProgress(r, now, logs, weekStart) });
    else {
      const states = momentStates(r, now, logs, now);
      if (states.length) today.push({ routine: r, states, first: states[0].time || '' });
    }
  }
  today.sort((a, b) => (a.first || '99').localeCompare(b.first || '99') || a.routine.name.localeCompare(b.routine.name));
  const byName = (a, b) => a.routine.name.localeCompare(b.routine.name);
  return { today, day: counts.day.sort(byName), week: counts.week.sort(byName), month: counts.month.sort(byName), paused: paused.sort((a, b) => a.name.localeCompare(b.name)) };
}

/** The moment a tick-off now goes to: the first open, planned or missed moment of today, or null when all are done. */
export function nextMoment(states) {
  return states.find((s) => s.state === 'open' || s.state === 'planned') || states.find((s) => s.state === 'missed') || null;
}

/** "+01:00" for [date] in this device's time zone. */
export function zoneOffset(date = new Date()) {
  const off = -date.getTimezoneOffset();
  const abs = Math.abs(off);
  return `${off >= 0 ? '+' : '-'}${String(Math.floor(abs / 60)).padStart(2, '0')}:${String(abs % 60).padStart(2, '0')}`;
}

/**
 * What the calendar shows of routines on [day] (docs/planner-spec.md, "Routines"): only planned
 * moments. That is every moment of an "Altijd inplannen" routine, a log page in state Ingepland, and
 * one that was planned at its own time and then done or skipped (its time is none of the routine's
 * fixed times). Each {id, day ("YYYY-MM-DD"), routine, time ("HH:MM" or null for the whole day), state, log}; the state
 * is done, skipped, planned, missed or open as in momentStates.
 */
export function calendarMoments(routines, logs, day, now = new Date()) {
  const key = ymd(day);
  const out = [];
  const today = ymd(now);
  for (const r of routines) {
    if (r.paused) continue;
    const id = String(r.id).replace(/-/g, '');
    const used = new Set();
    if (r.repeat !== 'count') {
      momentStates(r, day, logs, now).forEach((m, i) => {
        if (m.log) used.add(m.log.id);
        const own = m.log && m.log.time && !r.times.includes(m.log.time);
        if (!(r.always || (m.log && m.log.state === 'planned') || own)) return;
        out.push({ id: `rt:${id}:${key}:${i}`, day: key, routine: r, time: (m.log && m.log.time) || m.time, state: m.state, log: m.log || null });
      });
    }
    // Planned on a day the routine is not due, or a counted routine planned at a time.
    for (const l of logs) {
      if (l.routine !== id || l.day !== key || used.has(l.id)) continue;
      if (l.state !== 'planned' && !l.time) continue;
      if (r.repeat === 'count' && r.period === 'day' && l.state !== 'planned') continue;
      const state = l.state === 'planned' && key < today ? 'missed' : l.state;
      out.push({ id: `rt:${l.id}`, day: key, routine: r, time: l.time, state, log: l });
    }
  }
  return out.sort((a, b) => (a.time || '').localeCompare(b.time || '') || a.routine.name.localeCompare(b.routine.name));
}

/**
 * The moments of `routine` planned from today on (log pages in state Ingepland), soonest first and at
 * most `max`: the list in a routine's Planning card, each with Uit de kalender.
 */
export function plannedAhead(routine, logs, now = new Date(), max = 5) {
  const id = String(routine.id).replace(/-/g, '');
  const today = ymd(now);
  return logs
    .filter((l) => l.routine === id && l.state === 'planned' && l.day >= today)
    .sort((a, b) => a.day.localeCompare(b.day) || (a.time || '').localeCompare(b.time || ''))
    .slice(0, max)
    .map((l) => ({ id: `rt:${l.id}`, day: l.day, routine, time: l.time || null, state: 'planned', log: l }));
}

/** "Blijven herinneren": again every KEEP_EVERY_MIN minutes, up to KEEP_FOR_MIN after the moment. */
export const KEEP_EVERY_MIN = 10;
export const KEEP_FOR_MIN = 60;

/** The time a count routine with a reminder reminds on [day] (the last day of its period) when it is still behind; else null. */
export function countBehind(r, day, logs, weekStart = 1) {
  if (r.repeat !== 'count' || !r.remind || r.paused) return null;
  const p = countProgress(r, day, logs, weekStart);
  if (ymd(addDays(parseYmd(p.to), -1)) !== ymd(day) || p.done >= p.target) return null;
  return r.times[0] || COUNT_REMIND_AT;
}

/** How many a count routine still needs in the period that holds [day]. */
export const countLeft = (r, day, logs, weekStart = 1) => {
  const p = countProgress(r, day, logs, weekStart);
  return Math.max(0, p.target - p.done);
};

/** When a count routine reminds without a time of its own. */
export const COUNT_REMIND_AT = '20:00';

/**
 * The routine reminders due in [now, now + horizonMs): [{id, at, routine, day, time}], sorted by
 * [at]. A reminder comes at each moment with a time that is still open or planned (its own times
 * on the days it is due, and a moment planned at another time or day); with [keep] again every
 * KEEP_EVERY_MIN minutes up to KEEP_FOR_MIN after it. Paused routines, routines without
 * "Herinneren" and moments without a time never remind; once a moment is done or skipped the
 * rebuilt list leaves it out. A count routine reminds once (id ending :c, with [left]) on the
 * last day of its period when it is behind (countBehind). Android: Routines.reminders.
 */
export function routineReminders(routines, logs, now = new Date(), horizonMs = 24 * 3600000, weekStart = 1) {
  const start = now.getTime();
  const end = start + horizonMs;
  const out = [];
  for (let day = dayStart(now); day.getTime() < end; day = addDays(day, 1)) {
    const key = ymd(day);
    for (const r of routines) {
      if (r.paused || !r.remind) continue;
      const times = new Map();
      if (r.repeat !== 'count') {
        for (const m of momentStates(r, day, logs, now)) {
          const time = (m.log && m.log.time) || m.time;
          if (time) times.set(time, m.state);
        }
      }
      for (const c of calendarMoments([r], logs, day, now)) if (c.time && !times.has(c.time)) times.set(c.time, c.state);
      const id = String(r.id).replace(/-/g, '');
      // A count routine: once, on the period's last day at its time, only when it is behind then.
      const behind = countBehind(r, day, logs, weekStart);
      if (behind) {
        const at = new Date(day.getFullYear(), day.getMonth(), day.getDate(), Number(behind.slice(0, 2)), Number(behind.slice(3, 5))).getTime();
        if (at >= start && at < end) out.push({ id: `rt:${id}:${key}:${behind}:c`, at, routine: r, day: key, time: behind, count: true, left: countLeft(r, day, logs, weekStart) });
      }
      for (const [time, state] of times) {
        if (state !== 'open' && state !== 'planned') continue;
        const base = new Date(day.getFullYear(), day.getMonth(), day.getDate(), Number(time.slice(0, 2)), Number(time.slice(3, 5))).getTime();
        const repeats = r.keep ? KEEP_FOR_MIN / KEEP_EVERY_MIN : 0;
        for (let k = 0; k <= repeats; k++) {
          const at = base + k * KEEP_EVERY_MIN * 60000;
          if (at >= start && at < end) out.push({ id: `rt:${id}:${key}:${time}:${k}`, at, routine: r, day: key, time });
        }
      }
    }
  }
  return out.sort((a, b) => a.at - b.at || a.routine.name.localeCompare(b.routine.name));
}
