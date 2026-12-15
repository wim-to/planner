// Routines (docs/planner-spec.md, "Routines"): things to do again and again (medication, vitamins,
// plants, a backup). Stored in the person's own Notion, in two databases: the routines and their
// log (one page per moment done, planned or skipped; a "X keer per dag/week/maand" routine keeps one
// log page per day with its count). Missed moments are never stored: they follow from the rules.
// The same rules are in android/app/.../data/model/Routines.kt; every case here has a twin test in RoutinesTest.kt.

import { isIcon } from './icons.js';
import { ymd } from './dates.js';
import { formatIds, formatLink, normalizeLink, parseIds, parseLink } from './health.js';
import { VOCABS, dayNumber, detectVocab, legacyCategoryColumn, optionKey } from './routineNames.js';

/** The names in Dutch (the language of the first databases); every function takes the names a database uses ([v], lib/routineNames.js). */
const NL = VOCABS.nl;
export const PROPS = NL.props;
export const LOG_PROPS = NL.log;
/** The columns a database may lack: added when first needed, never asked for when picking one. */
const OPTIONAL = ['hc', 'project', 'stock', 'unit', 'per', 'pack', 'warnLeft', 'warnDays', 'minutes'];

/** The supply columns (Voorraad), added together the first time a routine gets a supply. */
export const SUPPLY_KEYS = ['stock', 'unit', 'per', 'pack', 'warnLeft', 'warnDays'];

export const REPEATS = ['daily', 'days', 'every', 'count'];
export const PERIODS = ['day', 'week', 'month'];
export const STATES = ['done', 'planned', 'skipped'];
export const REPEAT_NAMES = NL.repeat;
export const PERIOD_NAMES = NL.period;
export const STATE_NAMES = NL.state;
/** Monday first, ISO numbers 1-7. */
export const DAY_NAMES = NL.days;

/** A moment counts as missed this long after its time (when no later moment came first). */
export const MISSED_AFTER_MIN = 60;
/** How far back the log is read: enough for the 4-week grid, the 30-day rate and a streak of months. */
export const LOG_DAYS = 120;

const plain = (rich) => (rich || []).map((r) => r.plain_text ?? r.text?.content ?? '').join('');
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
    // Its project's name (the Notion column Project, redesign 2026-12-15; routineProject below).
    project: String(r.project || '').replace(/,/g, ' ').trim().slice(0, 100),
    // How long a planned moment lasts in the calendar (minutes); null: its project's (momentMinutes below).
    minutes: r.minutes ? clampInt(r.minutes, 1, 1440, null) : null,
    supply: normalizeSupply(r.supply),
  };
}

const num = (x) => (x === '' || x == null || !Number.isFinite(Number(x)) ? null : Math.round(Number(x) * 100) / 100);

/**
 * A routine's supply (Voorraad), or null when it keeps none: how much is left ([stock], may go
 * below 0), its [unit] ("pil(len)"), how much one tick-off uses ([per], decimals allowed, default
 * 1), a pack ([pack], what Aangevuld adds) and when to warn: at [warnLeft] left, or [warnDays]
 * days before it runs out (one of the two, or neither).
 */
export function normalizeSupply(x) {
  if (!x || num(x.stock) == null) return null;
  const per = num(x.per);
  const pack = num(x.pack);
  const warnLeft = num(x.warnLeft);
  const warnDays = num(x.warnDays);
  return {
    stock: num(x.stock),
    unit: String(x.unit || '').trim().slice(0, 40),
    per: per != null && per > 0 ? per : 1,
    pack: pack != null && pack > 0 ? pack : null,
    warnLeft: warnLeft != null && warnLeft >= 0 ? warnLeft : null,
    warnDays: warnLeft == null && warnDays != null && warnDays >= 0 ? Math.round(warnDays) : null,
  };
}

/** What a log entry used of the supply, in tick-offs: its count when done, else nothing. */
const used = (entry) => (entry && entry.state === 'done' ? Math.max(1, Number(entry.count) || 1) : 0);

/**
 * How a log change ([before] -> [after], null for none) changes [routine]'s stock: a tick-off uses
 * [per] for each count, undoing or skipping it gives that back. 0 without a supply, and 0 for an
 * entry of a day before [today] ("yyyy-MM-dd"): past log entries never change the stock.
 */
export function stockDelta(routine, before, after, today) {
  const s = routine && routine.supply;
  if (!s) return 0;
  const day = (after || before || {}).day;
  if (today && day && day < today) return 0;
  return Math.round((used(before) - used(after)) * s.per * 100) / 100;
}

/** How many tick-offs [r] expects a day on average (for "days left"). */
export function usesPerDay(r) {
  const perDay = Math.max(1, r.times.length);
  if (r.repeat === 'count') return r.count / (r.period === 'week' ? 7 : r.period === 'month' ? 30 : 1);
  if (r.repeat === 'days') return (perDay * r.days.length) / 7;
  if (r.repeat === 'every') return perDay / r.every;
  return perDay;
}

/** Whole days the supply of [r] lasts at its schedule; null without a supply. */
export function daysLeft(r) {
  if (!r.supply) return null;
  const daily = usesPerDay(r) * r.supply.per;
  return daily > 0 ? Math.max(0, Math.floor(r.supply.stock / daily)) : null;
}

/** Whether [r]'s supply is low: at or under its warning (count left or days left), or gone. */
export function supplyLow(r) {
  const s = r.supply;
  if (!s) return false;
  if (s.stock <= 0) return true;
  if (s.warnLeft != null) return s.stock <= s.warnLeft;
  if (s.warnDays != null) return daysLeft(r) <= s.warnDays;
  return false;
}

/** The stock after Aangevuld: one pack more (nothing changes without a pack size). */
/** The stock after adding [amount] (default one pack, Aangevuld); null without a supply or a positive amount. */
export const restocked = (r, amount = r.supply && r.supply.pack) => (r.supply && amount > 0 ? Math.round((r.supply.stock + amount) * 100) / 100 : null);

/** A stock as people write it: "6", "1.5" (no trailing zeros), in [locale]. */
export const formatStock = (n, locale) => Number(n).toLocaleString(locale || undefined, { maximumFractionDigits: 2 });

/** When a low supply reminds without a time of its own. */
export const SUPPLY_REMIND_AT = '10:00';

/** The names a routine or log page uses ([kind] "routines" or "log"), by its columns. */
export const vocabOfPage = (kind, page) => detectVocab(kind, Object.keys(page?.properties || {}));

/** A routine from its Notion page; [v] the names its database uses (found from the page when left out). */
export function routineFromPage(page, v = vocabOfPage('routines', page)) {
  const p = page.properties || {};
  const P = v.props;
  const text = (name) => plain(p[name]?.rich_text);
  const days = (p[P.days]?.multi_select || []).map((o) => dayNumber(o.name)).filter((d) => d > 0);
  return normalizeRoutine({
    id: page.id,
    url: page.url,
    name: plain(p[P.name]?.title),
    icon: text(P.icon),
    times: text(P.times),
    repeat: optionKey('repeat', p[P.repeat]?.select?.name, 'daily'),
    days,
    every: p[P.every]?.number,
    from: p[P.from]?.date?.start?.slice(0, 10) || null,
    count: p[P.count]?.number,
    period: optionKey('period', p[P.period]?.select?.name, 'day'),
    always: !!p[P.always]?.checkbox,
    remind: p[P.remind] ? !!p[P.remind].checkbox : true,
    keep: !!p[P.keep]?.checkbox,
    paused: !!p[P.paused]?.checkbox,
    hc: parseLink(text(P.hc)),
    // The column Project; before the one-time move the old Categorie column in any language (routineNames.js).
    project: p[P.project]?.select?.name || p[legacyCategoryColumn(Object.keys(p))]?.select?.name || '',
    minutes: p[P.minutes]?.number ?? null,
    supply: P.stock in p
      ? { stock: p[P.stock]?.number, unit: text(P.unit), per: p[P.per]?.number, pack: p[P.pack]?.number, warnLeft: p[P.warnLeft]?.number, warnDays: p[P.warnDays]?.number }
      : null,
  });
}

/** Whether a Notion page's database has the column "Health Connect" (every page lists all columns). */
export const hasHcColumn = (page, v = NL) => !!page?.properties && v.props.hc in page.properties;

/** Whether a routine page's database has the supply columns (Voorraad). */
export const hasSupplyColumns = (page, v = NL) => !!page?.properties && SUPPLY_KEYS.every((k) => v.props[k] in page.properties);

/** Whether a routine page's database has the column Duur. */
export const hasMinutesColumn = (page, v = NL) => !!page?.properties && v.props.minutes in page.properties;

/** Whether a routine page's database has the column Project. */
export const hasProjectColumn = (page, v = NL) => !!page?.properties && v.props.project in page.properties;

const rt = (s) => ({ rich_text: s ? [{ type: 'text', text: { content: s } }] : [] });

/**
 * A routine's Notion properties (for a new page or an update). [columns]: which optional columns the
 * database has, {hc, project, supply, minutes} (true: only "Health Connect"); one it lacks is left
 * out, so a database without them still works.
 */
export function routineProps(routine, columns = false, v = NL) {
  const r = normalizeRoutine(routine);
  const P = v.props;
  const has = typeof columns === 'object' && columns ? columns : { hc: !!columns };
  return {
    ...(has.hc ? { [P.hc]: rt(formatLink(r.hc)) } : {}),
    ...(has.project ? { [P.project]: { select: r.project ? { name: r.project } : null } } : {}),
    ...(has.supply ? supplyProps(r.supply, v) : {}),
    ...(has.minutes ? { [P.minutes]: { number: r.minutes } } : {}),
    [P.name]: { title: [{ type: 'text', text: { content: r.name } }] },
    [P.icon]: rt(r.icon),
    [P.times]: rt(r.repeat === 'count' ? r.times.slice(0, 1).join('') : r.times.join(', ')),
    [P.repeat]: { select: { name: v.repeat[r.repeat] } },
    [P.days]: { multi_select: r.repeat === 'days' ? r.days.map((d) => ({ name: v.days[d - 1] })) : [] },
    [P.every]: { number: r.repeat === 'every' ? r.every : null },
    [P.from]: { date: r.repeat === 'every' && r.from ? { start: r.from } : null },
    [P.count]: { number: r.repeat === 'count' ? r.count : null },
    [P.period]: { select: r.repeat === 'count' ? { name: v.period[r.period] } : null },
    [P.always]: { checkbox: r.always },
    [P.remind]: { checkbox: r.remind },
    [P.keep]: { checkbox: r.keep },
    [P.paused]: { checkbox: r.paused },
  };
}

const options = (names) => ({ options: Object.values(names).map((name) => ({ name })) });

/** The supply columns of a routine (all empty without a supply); also Aangevuld and a tick-off's new stock. */
export function supplyProps(supply, v = NL) {
  const P = v.props;
  const s = normalizeSupply(supply);
  return {
    [P.stock]: { number: s ? s.stock : null },
    [P.unit]: rt(s ? s.unit : ''),
    [P.per]: { number: s ? s.per : null },
    [P.pack]: { number: s ? s.pack : null },
    [P.warnLeft]: { number: s ? s.warnLeft : null },
    [P.warnDays]: { number: s ? s.warnDays : null },
  };
}

/** The supply columns of a routines database, to add when a routine first gets a supply. */
export function supplyDbProps(v = NL) {
  const P = v.props;
  return { [P.stock]: { number: {} }, [P.unit]: { rich_text: {} }, [P.per]: { number: {} }, [P.pack]: { number: {} }, [P.warnLeft]: { number: {} }, [P.warnDays]: { number: {} } };
}

/** The properties of a new routines database ("Databases aanmaken in Notion"), named by [v]. */
export function routinesDbProps(v = NL) {
  const P = v.props;
  return {
    [P.name]: { title: {} },
    [P.icon]: { rich_text: {} },
    [P.times]: { rich_text: {} },
    [P.repeat]: { select: options(v.repeat) },
    [P.days]: { multi_select: { options: v.days.map((name) => ({ name })) } },
    [P.every]: { number: {} },
    [P.from]: { date: {} },
    [P.count]: { number: {} },
    [P.period]: { select: options(v.period) },
    [P.always]: { checkbox: {} },
    [P.remind]: { checkbox: {} },
    [P.keep]: { checkbox: {} },
    [P.paused]: { checkbox: {} },
    [P.hc]: { rich_text: {} },
    [P.project]: { select: { options: [] } },
    [P.minutes]: { number: {} },
    ...supplyDbProps(v),
  };
}

/** The properties of a new log database, related to the routines database. */
export function logDbProps(routinesDbId, v = NL) {
  const L = v.log;
  return {
    [L.name]: { title: {} },
    [L.routine]: { relation: { database_id: routinesDbId, single_property: {} } },
    [L.moment]: { date: {} },
    [L.status]: { select: options(v.state) },
    [L.count]: { number: {} },
    [L.hc]: { rich_text: {} },
  };
}

/**
 * What a picked database lacks to work as the routines or log database: the names of the missing
 * properties (empty when it fits), in the language its columns are in ([fallback] when none match).
 * [kind] is "routines" or "log"; [schema] from notion.parseSchema.
 */
export function missingProps(kind, schema, fallback = NL) {
  const props = schema?.props || [];
  const v = detectVocab(kind, props.map((p) => p.name), fallback);
  const want = kind === 'log' ? logDbProps('x', v) : routinesDbProps(v);
  const optional = OPTIONAL.map((k) => (kind === 'log' ? v.log[k] : v.props[k]));
  const have = new Map(props.map((p) => [p.name, p.type]));
  return Object.entries(want)
    .filter(([name]) => !optional.includes(name))
    .filter(([name, conf]) => {
      const type = Object.keys(conf)[0];
      return type === 'title' ? !props.some((p) => p.type === 'title') : have.get(name) !== type;
    })
    .map(([name]) => name);
}

/** Whole minutes from a timed date [start] to [end] (Notion date strings); null when either has no time. */
function minutesBetween(start, end) {
  if (!end || !/T\d{2}:\d{2}/.test(start) || !/T\d{2}:\d{2}/.test(end)) return null;
  const n = Math.round((new Date(end) - new Date(start)) / 60000);
  return Number.isFinite(n) && n > 0 ? n : null;
}

/** A log entry from its Notion page: {id, routine, day, time, state, count, minutes}; null when it names no routine or day. */
export function logFromPage(page, v = vocabOfPage('log', page)) {
  const p = page.properties || {};
  const L = v.log;
  const routine = (p[L.routine]?.relation || [])[0]?.id || null;
  const start = p[L.moment]?.date?.start || '';
  if (!routine || !/^\d{4}-\d{2}-\d{2}/.test(start)) return null;
  const time = /T(\d{2}:\d{2})/.exec(start);
  const log = {
    id: page.id,
    routine: routine.replace(/-/g, ''),
    day: start.slice(0, 10),
    time: time ? time[1] : null,
    state: optionKey('state', p[L.status]?.select?.name, 'done'),
    count: clampInt(p[L.count]?.number ?? 1, 0, 999, 1),
    // A planned moment's length: its date's end (step3.md section 1), null without one.
    minutes: minutesBetween(start, p[L.moment]?.date?.end),
  };
  // A tick from Health Connect: its ids and what counted (the page's name).
  const hc = parseIds(plain(p[L.hc]?.rich_text));
  return hc.length ? { ...log, hc, label: plain(p[L.name]?.title) } : log;
}

/**
 * A log page's properties: [entry] {day, time, state, count, minutes}; [offset] the time zone offset
 * of the moment ("+01:00"), so Notion shows it at the person's own time; [v] the names of the log
 * database. A planned moment with a time and a length gets its end in the date too (step3.md 1).
 */
export function logProps(routine, entry, offset = '+00:00', v = NL) {
  const L = v.log;
  const start = entry.time ? `${entry.day}T${entry.time}:00${offset}` : entry.day;
  let end = null;
  if (entry.time && entry.minutes && entry.state === 'planned') {
    const e = new Date(new Date(start).getTime() + entry.minutes * 60000);
    end = `${ymd(e)}T${String(e.getHours()).padStart(2, '0')}:${String(e.getMinutes()).padStart(2, '0')}:00${zoneOffset(e)}`;
  }
  const hc = entry.hc || [];
  return {
    // A tick from Health Connect is named after what counted ("Hardlopen, 32 min").
    [L.name]: { title: [{ type: 'text', text: { content: (hc.length && entry.label) || routine.name || '' } }] },
    ...(hc.length ? { [L.hc]: rt(formatIds(hc)) } : {}),
    [L.routine]: { relation: [{ id: routine.id }] },
    [L.moment]: { date: end ? { start, end } : { start } },
    [L.status]: { select: { name: v.state[entry.state] || v.state.done } },
    [L.count]: { number: entry.count ?? 1 },
  };
}

/** The log query from [day] on ("YYYY-MM-DD"), newest first. */
export const logQuery = (fromDay, v = NL) => ({
  filter: { property: v.log.moment, date: { on_or_after: fromDay } },
  sorts: [{ property: v.log.moment, direction: 'descending' }],
});

/** The query for every log page of one routine (to delete its history). */
export const routineLogQuery = (routineId, v = NL) => ({ filter: { property: v.log.routine, relation: { contains: routineId } } });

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

/** A routine's key in the user's order (`routineOrder`): its Notion page id without dashes. */
const orderKey = (r) => String(r.id).replace(/-/g, '');

const lower = (s) => String(s || '').trim().toLowerCase();

/**
 * The project a routine belongs to (redesign 2026-12-15, docs/redesign/step3.md section 1): the
 * project whose name matches its `project` value, trimmed and in any case; null when none does.
 */
export function routineProject(r, projects) {
  const want = lower(r && r.project);
  return (want && (projects || []).find((p) => p && lower(p.name) === want)) || null;
}

/** The id of [r]'s project, or '' when it has none that exists (the filter's and grouping's key). */
export const routineProjectId = (r, projects) => (routineProject(r, projects) || {}).id || '';

/** How long a routine moment lasts when neither the routine nor its project says (minutes). */
export const DEFAULT_ROUTINE_MIN = 15;
/** A project's Duur van een routinemoment (`routineMinutes`): 5 to 240 minutes. */
export const ROUTINE_MIN = 5;
export const ROUTINE_MAX = 240;

/** A project's `routineMinutes` as stored: whole minutes from 5 to 240, or null (empty: 15). */
export function normalizeRoutineMinutes(v) {
  const n = typeof v === 'string' ? Number(v.trim()) : v;
  if (typeof n !== 'number' || !Number.isFinite(n) || n <= 0) return null;
  return Math.min(ROUTINE_MAX, Math.max(ROUTINE_MIN, Math.round(n)));
}

/** How long a moment of [r] lasts (step3.md section 3): the routine's own Duur, else its project's `routineMinutes`, else 15. */
export const momentMinutes = (r, project) => (r && r.minutes) || (project && normalizeRoutineMinutes(project.routineMinutes)) || DEFAULT_ROUTINE_MIN;

/**
 * Ticking off uses up the period's plan (docs/redesign/step3.md section 1): the Ingepland page of
 * [routine] that a Gedaan or +1 at [now] turns into Gedaan, or null when there is none (then a new
 * Gedaan page is made). Today's earliest open one first, else the earliest open one of the current
 * period: the count routine's day, week or month ([weekStart]); a fixed-moment routine's period is
 * the day. Open: state Ingepland (a page still being written, `tmp-`, too). A whole-day page counts
 * as the start of its day. Android: Routines.planToUseUp.
 */
export function planToUseUp(routine, logs, now = new Date(), weekStart = 1) {
  const [from, to] = periodRange(routine.repeat === 'count' ? routine.period : 'day', now, weekStart);
  const today = ymd(now);
  const planned = (logs || [])
    .filter((l) => sameId(l.routine, routine.id) && l.state === 'planned' && l.day >= from && l.day < to)
    .sort((a, b) => a.day.localeCompare(b.day) || (a.time || '').localeCompare(b.time || ''));
  return planned.find((l) => l.day === today) || planned[0] || null;
}

/**
 * The user's order (step3.md section 3, "Colour and order"): routines sort by their project's place
 * in the project order, then by `routineOrder` (routine ids without dashes) within the project,
 * then by name; a routine whose project is unknown comes last. [order]: {routineOrder, projects}
 * (the synced settings). A comparator of routines. Android: Routines.rank.
 */
export function routineRank(order) {
  const at = new Map();
  (Array.isArray(order?.routineOrder) ? order.routineOrder : []).forEach((id, i) => {
    const k = String(id).replace(/-/g, '');
    if (!at.has(k)) at.set(k, i);
  });
  const projects = Array.isArray(order?.projects) ? order.projects : [];
  const place = new Map(projects.map((p, i) => [lower(p.name), i]));
  const projectAt = (r) => place.get(lower(r.project)) ?? Infinity;
  const rank = (r) => at.get(orderKey(r)) ?? Infinity;
  return (a, b) => {
    const pa = projectAt(a);
    const pb = projectAt(b);
    if (pa !== pb) return pa < pb ? -1 : 1;
    const x = rank(a);
    const y = rank(b);
    return x !== y ? (x < y ? -1 : 1) : a.name.localeCompare(b.name);
  };
}

/** [routines] in the user's order (routineRank). */
export const sortRoutines = (routines, order) => [...routines].sort(routineRank(order));

/** [settings] with `routineOrder` set to the ids of [routines] in the given order. */
export const withRoutineOrder = (settings, routines) => ({ ...settings, routineOrder: routines.map(orderKey) });

/** The routines of project [project] (a settings project) in the user's order, paused ones included: its Volgorde. */
export const projectRoutines = (routines, order, project) => sortRoutines(routines.filter((r) => lower(r.project) === lower(project && project.name)), order);

/**
 * Volgorde in a project's settings (step3.md section 3): every routine in the new order once the
 * routine at [from] of [project]'s routines moved to [to]; the other projects' routines keep theirs.
 */
export function moveInProject(routines, order, project, from, to) {
  const all = sortRoutines(routines, order);
  const own = projectRoutines(routines, order, project);
  if (from === to || from < 0 || to < 0 || from >= own.length || to >= own.length) return all;
  const moved = [...own];
  const [r] = moved.splice(from, 1);
  moved.splice(to, 0, r);
  const ids = new Set(own.map((x) => x.id));
  let i = 0;
  return all.map((x) => (ids.has(x.id) ? moved[i++] : x));
}

/**
 * The Routines tab: today's fixed-moment routines in time order (with their moment states), the
 * count routines by period (day, week, month) with their progress, and the paused ones. Routines
 * at the same time and the other lists follow the user's order ([order], routineRank).
 */
export function overview(routines, logs, now = new Date(), weekStart = 1, order = null) {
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
  const rank = routineRank(order);
  today.sort((a, b) => (a.first || '99').localeCompare(b.first || '99') || rank(a.routine, b.routine));
  const byRank = (a, b) => rank(a.routine, b.routine);
  return { today, day: counts.day.sort(byRank), week: counts.week.sort(byRank), month: counts.month.sort(byRank), paused: paused.sort(rank) };
}

/** The projects that have routines, in project order, as their ids; '' last when a routine has no known project. */
export function routineProjectIds(routines, projects) {
  const used = new Set(routines.map((r) => routineProjectId(r, projects)));
  return [...(projects || []).filter((p) => used.has(p.id)).map((p) => p.id), ...(used.has('') ? [''] : [])];
}

/**
 * The Routines filter (step3.md section 3, "Filters": the project filter), kept on the device:
 * {hiddenProjects: the project ids left out ("" = a routine without a known project), paused:
 * false hides paused routines}. The category filter of before is not read.
 */
export function normalizeRoutinesFilter(f) {
  const hiddenProjects = Array.isArray(f?.hiddenProjects) ? [...new Set(f.hiddenProjects.filter((x) => typeof x === 'string'))] : [];
  return { hiddenProjects, paused: f?.paused !== false };
}

/** Whether the filter leaves anything out (the filter button's mark; Wissen is enabled). */
export const routinesFilterOn = (f) => !!f && ((f.hiddenProjects || []).length > 0 || f.paused === false);

/** [routines] that the filter [f] shows ([projects]: the settings' projects). */
export function filterRoutines(routines, f, projects = []) {
  const hidden = new Set(f?.hiddenProjects || []);
  return routines.filter((r) => !hidden.has(routineProjectId(r, projects)) && (f?.paused !== false || !r.paused));
}

/**
 * The Routines tab grouped by project ([ov] from overview): one section per project in project order,
 * then routines without a known project (''), then Gepauzeerd. Each {project (an id, '' or null for
 * Gepauzeerd), items: [{kind: today, count or paused, item}]}; within a section today's routines by
 * time, then counted ones, each in the order of [ov].
 */
export function projectSections(ov, projects = []) {
  const by = new Map();
  const put = (id, entry) => {
    if (!by.has(id)) by.set(id, []);
    by.get(id).push(entry);
  };
  for (const x of ov.today) put(routineProjectId(x.routine, projects), { kind: 'today', item: x });
  for (const x of [...ov.day, ...ov.week, ...ov.month]) put(routineProjectId(x.routine, projects), { kind: 'count', item: x });
  const ids = [...projects.map((p) => p.id).filter((id) => by.has(id)), ...(by.has('') ? [''] : [])];
  const out = ids.map((project) => ({ project, items: by.get(project) }));
  if (ov.paused.length) out.push({ project: null, items: ov.paused.map((r) => ({ kind: 'paused', item: r })) });
  return out;
}

/**
 * Whether [r] is already planned in its current period (Niet ingepland / Alle beside the calendar,
 * Wim 2026-12-14): a fixed-moment routine when the calendar shows one of its moments today
 * (calendarMoments, so "Altijd inplannen" counts), a count routine when a log page Ingepland lies
 * in the period that holds today. Android: Routines.plannedNow.
 */
export function plannedNow(r, logs, now = new Date(), weekStart = 1) {
  if (r.repeat === 'count') {
    const [from, to] = periodRange(r.period, now, weekStart);
    return logs.some((l) => sameId(l.routine, r.id) && l.state === 'planned' && l.day >= from && l.day < to);
  }
  return calendarMoments([r], logs, now, now).length > 0;
}

/**
 * [routines] as Niet ingepland / Alle shows them ([scope] 'unplanned' or 'all'). [logs] must hold
 * the moments planned in Google Calendar too (the store's routineLogs()), so the Routines tab,
 * the list beside the calendar and the phone agree.
 */
export const unplannedOnly = (routines, logs, scope, now = new Date(), weekStart = 1) =>
  scope === 'unplanned' ? routines.filter((r) => !plannedNow(r, logs, now, weekStart)) : routines;

/**
 * The routines beside the calendar (side panel / bottom sheet) as sections, following the Routines
 * grouping (device.routinesGroup): per project ({kind: 'project', project: id}, in project order,
 * '' last), or per period: Vandaag (due today, by first time), Per dag, Deze week, Deze maand, then
 * the rest (kind 'other', "Niet vandaag"). Paused routines are left out; empty sections too. Each
 * section's routines follow the user's order ([order], routineRank) unless said otherwise.
 * Android: Routines.planSections.
 */
export function planSections(routines, logs, group = 'period', now = new Date(), weekStart = 1, order = null) {
  const active = routines.filter((r) => !r.paused);
  const rank = routineRank(order);
  if (group === 'project') {
    const projects = (order && order.projects) || [];
    return routineProjectIds(active, projects).map((project) => ({ kind: 'project', project, routines: active.filter((r) => routineProjectId(r, projects) === project).sort(rank) }));
  }
  const ov = overview(active, logs, now, weekStart, order);
  const today = new Set(ov.today.map((x) => x.routine.id));
  return [
    { kind: 'today', routines: ov.today.map((x) => x.routine) },
    { kind: 'day', routines: ov.day.map((x) => x.routine) },
    { kind: 'week', routines: ov.week.map((x) => x.routine) },
    { kind: 'month', routines: ov.month.map((x) => x.routine) },
    { kind: 'other', routines: active.filter((r) => r.repeat !== 'count' && !today.has(r.id)).sort(rank) },
  ].filter((s) => s.routines.length);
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
 * moments. That is every moment of an "Altijd inplannen" routine (computed on every due day, never
 * stored: step3.md section 3), a log page Ingepland (a planned moment, step3.md section 1),
 * and one that was planned at its own time and then done or skipped (its time is none of the
 * routine's fixed times). Each {id, day ("YYYY-MM-DD"), routine, time ("HH:MM" or null for the
 * whole day), state, log}; the state is done, skipped, planned, missed or open as in momentStates.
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
        out.push({ id: m.log && m.log.state === 'planned' ? `rt:${m.log.id}` : `rt:${id}:${key}:${i}`, day: key, routine: r, time: (m.log && m.log.time) || m.time, state: m.state, log: m.log || null });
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
 * The moments of `routine` planned from today on (log pages Ingepland, step3.md section 1),
 * soonest first and at most `max`: the list in a routine's Planning card.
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

/**
 * What Opslaan does with a routine's Planning card, which holds every moment planned from today
 * (Wim, 2026-12-14: an "X keer per …" routine is planned more than once). `start`: the planned
 * moments the card showed; `entries`: its rows now, each `{ m, when: { day, start, end } }` with
 * `m` null for a row added with Moment toevoegen. A moment whose row is gone or has no day leaves
 * the calendar, a changed one moves, an added row with a day is planned (no busy/free per moment
 * since routines live in Planner: step3.md section 3). Android: Routines.planChanges.
 */
export function planChanges(start, entries) {
  const when = (e) => `${e.when.day || ''}|${e.when.start || ''}|${e.when.end || ''}`;
  const ops = [];
  for (const s of start) {
    if (!s.m) continue;
    const e = entries.find((x) => x.m && x.m.id === s.m.id);
    if (!e || !e.when.day) ops.push({ op: 'unplan', m: s.m });
    else if (when(s) !== when(e)) ops.push({ op: 'move', m: s.m, when: e.when });
  }
  for (const e of entries) if (!e.m && e.when.day) ops.push({ op: 'plan', when: e.when });
  return ops;
}

/**
 * "Blijven herinneren": again every KEEP_EVERY_MIN minutes for the rest of the day, until the
 * routine's next open or planned moment that day takes over (Wim, 2026-12-14).
 */
export const KEEP_EVERY_MIN = 30;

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
 * KEEP_EVERY_MIN minutes for the rest of the day, until its next open or planned moment. Paused routines, routines without
 * "Herinneren" and moments without a time never remind; once a moment is done or skipped the
 * rebuilt list leaves it out. A count routine reminds once (id ending :c, with [left]) on the
 * last day of its period when it is behind (countBehind). A low supply (supplyLow) reminds once a
 * day (id ending :s, [supply]), also without "Herinneren". Android: Routines.reminders.
 */
export function routineReminders(routines, logs, now = new Date(), horizonMs = 24 * 3600000, weekStart = 1) {
  const start = now.getTime();
  const end = start + horizonMs;
  const out = [];
  for (let day = dayStart(now); day.getTime() < end; day = addDays(day, 1)) {
    const key = ymd(day);
    for (const r of routines) {
      if (r.paused) continue;
      const id0 = String(r.id).replace(/-/g, '');
      // A low supply: once a day, at the routine's first time (else SUPPLY_REMIND_AT), id ending :s.
      if (supplyLow(r)) {
        const time = (r.repeat !== 'count' && r.times[0]) || SUPPLY_REMIND_AT;
        const at = new Date(day.getFullYear(), day.getMonth(), day.getDate(), Number(time.slice(0, 2)), Number(time.slice(3, 5))).getTime();
        if (at >= start && at < end) out.push({ id: `rt:${id0}:${key}:${time}:s`, at, routine: r, day: key, time, supply: true });
      }
      if (!r.remind) continue;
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
      const open = [...times].filter(([, state]) => state === 'open' || state === 'planned').map(([time]) => time).sort();
      const midnight = addDays(day, 1).getTime();
      open.forEach((time, i) => {
        const base = new Date(day.getFullYear(), day.getMonth(), day.getDate(), Number(time.slice(0, 2)), Number(time.slice(3, 5))).getTime();
        const next = open[i + 1];
        const stop = next ? new Date(day.getFullYear(), day.getMonth(), day.getDate(), Number(next.slice(0, 2)), Number(next.slice(3, 5))).getTime() : midnight;
        for (let k = 0, at = base; k === 0 || (r.keep && at < stop); k++, at = base + k * KEEP_EVERY_MIN * 60000) {
          if (at >= start && at < end) out.push({ id: `rt:${id}:${key}:${time}:${k}`, at, routine: r, day: key, time });
        }
      });
    }
  }
  return out.sort((a, b) => a.at - b.at || a.routine.name.localeCompare(b.routine.name));
}

/**
 * The routines in the offline copy (spec section 6, "Offline"): the last loaded routines and log of
 * databases [key] ("<db>|<log>"), with the names their columns use ([vocab]) and which optional
 * columns they have ([columns]), so the app opens with them and a tick-off works without a read
 * first. Moments that are still being written (a `tmp-` id) are left out. Android: RoutineStore.snapshot.
 */
export function packRoutinesCache(key, routines, vocab, columns) {
  if (!key || !routines || !routines.loaded) return null;
  const real = (x) => !(typeof x.id === 'string' && x.id.startsWith('tmp-'));
  return { key, list: routines.list.filter(real), logs: routines.logs.filter(real), vocab: vocab || null, columns: columns || {} };
}

/** The cached routines of databases [key] ({list, logs, vocab, columns}), or null when there are none for them. */
export function unpackRoutinesCache(cache, key) {
  if (!cache || typeof cache !== 'object' || !key || cache.key !== key) return null;
  if (!Array.isArray(cache.list) || !Array.isArray(cache.logs)) return null;
  return { list: cache.list, logs: cache.logs, vocab: cache.vocab && cache.vocab.db && cache.vocab.log ? cache.vocab : null, columns: cache.columns && typeof cache.columns === 'object' ? cache.columns : {} };
}

/**
 * The log after a load: Notion's [loaded] pages, plus the entries of [shown] that wait in the
 * offline queue ([waiting]: a `local-` id), so a load never undoes a tick-off made offline.
 */
export function keepWaitingLogs(loaded, shown, waiting) {
  const have = new Set(loaded.map((l) => l.id));
  return [...shown.filter((l) => waiting(l.id) && !have.has(l.id)), ...loaded];
}
