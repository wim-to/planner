// Routines (docs/planner-spec.md, "Routines"): things to do again and again (medication, vitamins,
// plants, a backup). Stored in the person's own Notion, in two databases: the routines and their
// log (one page per moment done, planned or skipped; a "X keer per dag/week/maand" routine keeps one
// log page per day with its count). Missed moments are never stored: they follow from the rules.
// The same rules are in android/app/.../data/model/Routines.kt; every case here has a twin test in RoutinesTest.kt.

import { isIcon } from './icons.js';
import { ymd } from './dates.js';
import { formatIds, formatLink, normalizeLink, parseIds, parseLink } from './health.js';
import { VOCABS, dayNumber, detectVocab, optionKey } from './routineNames.js';

/** The names in Dutch (the language of the first databases); every function takes the names a database uses ([v], lib/routineNames.js). */
const NL = VOCABS.nl;
export const PROPS = NL.props;
export const LOG_PROPS = NL.log;
/** The columns a database may lack: added when first needed, never asked for when picking one. */
const OPTIONAL = ['hc', 'category', 'stock', 'unit', 'per', 'pack', 'warnLeft', 'warnDays', 'minutes', 'history'];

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
/** Pages (of 100) of the log read for it, as on the phone (RoutineStore.kt). */
export const LOG_PAGES = 20;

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
    // "Every X days" counts from a day: without one it would be due every day. The form shows today then.
    from: /^\d{4}-\d{2}-\d{2}$/.test(r.from || '') ? r.from : repeat === 'every' ? ymd(new Date()) : null,
    count: clampInt(r.count, 1, 99, 1),
    period: PERIODS.includes(r.period) ? r.period : 'day',
    always: !!r.always && repeat !== 'count',
    remind: r.remind !== false,
    keep: !!r.keep,
    paused: !!r.paused,
    hc: normalizeLink(r.hc),
    category: String(r.category || '').replace(/,/g, ' ').trim().slice(0, 100),
    // How long a planned moment lasts in the calendar (minutes); null: its category's (lib/routineEvents.js).
    minutes: r.minutes ? clampInt(r.minutes, 1, 1440, null) : null,
    supply: normalizeSupply(r.supply),
    // The databases it lives in ("<db>|<log>") and its project (lib/routineSources.js), once known.
    ...(typeof r.source === 'string' && r.source ? { source: r.source } : {}),
    ...(typeof r.projectId === 'string' ? { projectId: r.projectId } : {}),
    // When its page was last changed in Notion, as loaded.
    ...(r.edited ? { edited: r.edited } : {}),
    // The day its page was made: nothing was missed before it.
    ...(/^\d{4}-\d{2}-\d{2}$/.test(r.created || '') ? { created: r.created } : {}),
    // The schedules it had before (historyAfter): what its past days are judged by.
    ...(Array.isArray(r.history) && r.history.length ? { history: r.history } : {}),
  };
}

/**
 * The routine [now] with what [input] changed since [base], the routine the form started from: what
 * another device or a tick-off changed meanwhile (the stock, say) stays. Android: Routines.merge.
 */
export function mergeRoutine(base, input, now) {
  const [b, i, n] = [base, input, now].map((x) => normalizeRoutine(x));
  const same = (x, y) => JSON.stringify(x ?? null) === JSON.stringify(y ?? null);
  const out = Object.fromEntries(Object.keys({ ...n, ...i }).map((k) => [k, same(i[k], b[k]) ? n[k] : i[k]]));
  // The supply is several columns: each on its own.
  if (b.supply && i.supply && n.supply) out.supply = Object.fromEntries(Object.keys(i.supply).map((k) => [k, same(i.supply[k], b.supply[k]) ? n.supply[k] : i.supply[k]]));
  // The past is as Notion has it: a form opened earlier knows less of it.
  if (n.history) out.history = n.history;
  else delete out.history;
  return out;
}

/** What of a schedule decides which moments are due, as text: "daily 08:00 20:00", "days 1,3 08:00", "every 3 2026-12-01", "count 3 week", with " paused" behind it. */
function scheduleText(r) {
  const how =
    r.repeat === 'count' ? `count ${r.count} ${r.period}` : r.repeat === 'days' ? `days ${r.days.join(',')}` : r.repeat === 'every' ? `every ${r.every} ${r.from}` : 'daily';
  return [how, ...(r.repeat === 'count' ? [] : r.times), ...(r.paused ? ['paused'] : [])].join(' ');
}

const HISTORY_LINE = /^< (\d{4}-\d{2}-\d{2}): (?:daily|days ([1-7](?:,[1-7])*)|every (\d+) (\d{4}-\d{2}-\d{2})|count (\d+) (day|week|month))((?: \d{2}:\d{2})*)( paused)?$/;
/** Older schedules than this many days are forgotten: no figure looks back further (Alle: a year). */
const HISTORY_DAYS = 400;
/** The most one Notion text holds. */
const HISTORY_CHARS = 2000;

/** The column Eerdere schema's ([text], one line per schedule) as [{until, ...schedule}], oldest first; a line that isn't one is left out. Android: Routines.parseHistory. */
export function parseHistory(text) {
  const out = [];
  for (const line of String(text || '').split('\n')) {
    const m = HISTORY_LINE.exec(line.trim());
    if (!m) continue;
    const paused = !!m[8];
    if (m[5]) out.push({ until: m[1], repeat: 'count', count: clampInt(m[5], 1, 99, 1), period: m[6], paused });
    else {
      const times = parseTimes(m[7]);
      if (m[2]) out.push({ until: m[1], repeat: 'days', days: m[2].split(',').map(Number), times, paused });
      else if (m[3]) out.push({ until: m[1], repeat: 'every', every: clampInt(m[3], 2, 365, 2), from: m[4], times, paused });
      else out.push({ until: m[1], repeat: 'daily', times, paused });
    }
  }
  return out.sort((a, b) => (a.until < b.until ? -1 : a.until > b.until ? 1 : 0));
}

/** [history] as the text of its column: "< 2026-12-29: daily 08:00" is the schedule of every day before that one (back to the line above). */
export const formatHistory = (history) => (history || []).map((h) => `< ${h.until}: ${scheduleText(h)}`).join('\n');

/**
 * The past schedules of [after], a routine that was [before]: when its schedule changed or it was
 * paused or resumed on [now]'s day, the one from before is kept for the days up to today (the first
 * one of a day counts: what it was for an hour doesn't matter). [logs] tell until when it ran when it
 * was paused by an app that didn't keep this yet. Android: Routines.historyAfter.
 */
export function historyAfter(before, after, logs = [], now = new Date()) {
  const [was, is] = [normalizeRoutine(before), normalizeRoutine(after)];
  const today = ymd(now);
  let out = [...(was.history || [])];
  if (scheduleText(was) === scheduleText(is) || was.created === today) return out;
  const since = out.length ? out[out.length - 1].until : '';
  if (since < today) {
    const last = was.paused ? lastLogged(was, logs, now) : '';
    if (last && last > since && last < today) out.push({ until: ymd(addDays(parseYmd(last), 1)), ...scheduleOf({ ...was, paused: false }) });
    if (!out.length || out[out.length - 1].until < today) out.push({ until: today, ...scheduleOf(was) });
  }
  // Paused and resumed on one day: nothing changed.
  const end = out[out.length - 1];
  if (end.until === today && scheduleText(end) === scheduleText(is)) out.pop();
  const oldest = ymd(addDays(now, -HISTORY_DAYS));
  out = out.filter((h) => h.until > oldest);
  while (formatHistory(out).length > HISTORY_CHARS) out.shift();
  return out;
}

/** The schedule of [r] as [parseHistory] gives it. */
function scheduleOf(r) {
  const { repeat, times, days, every, from, count, period, paused } = r;
  if (repeat === 'count') return { repeat, count, period, paused };
  return { repeat, ...(repeat === 'days' ? { days } : repeat === 'every' ? { every, from } : {}), times, paused };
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

/** A routine from its Notion page; [v] the names its database uses (found from the page when left out); [dayOf]: the day of a moment (ms) where the user is. */
export function routineFromPage(page, v = vocabOfPage('routines', page), dayOf = (ms) => ymd(new Date(ms))) {
  const p = page.properties || {};
  const P = v.props;
  const text = (name) => plain(p[name]?.rich_text);
  const days = (p[P.days]?.multi_select || []).map((o) => dayNumber(o.name)).filter((d) => d > 0);
  const repeat = optionKey('repeat', p[P.repeat]?.select?.name, 'daily');
  const created = Date.parse(page.created_time) ? dayOf(Date.parse(page.created_time)) : null;
  return normalizeRoutine({
    created,
    id: page.id,
    url: page.url,
    edited: page.last_edited_time || null,
    name: plain(p[P.name]?.title),
    icon: text(P.icon),
    times: text(P.times),
    repeat,
    days,
    every: p[P.every]?.number,
    // An "every X days" page without a start day (made before Planner filled it in): from the day it was made.
    from: p[P.from]?.date?.start?.slice(0, 10) || (repeat === 'every' && created) || null,
    count: p[P.count]?.number,
    period: optionKey('period', p[P.period]?.select?.name, 'day'),
    always: !!p[P.always]?.checkbox,
    remind: p[P.remind] ? !!p[P.remind].checkbox : true,
    keep: !!p[P.keep]?.checkbox,
    paused: !!p[P.paused]?.checkbox,
    hc: parseLink(text(P.hc)),
    category: p[P.category]?.select?.name || '',
    minutes: p[P.minutes]?.number ?? null,
    history: parseHistory(text(P.history)),
    supply: P.stock in p
      ? { stock: p[P.stock]?.number, unit: text(P.unit), per: p[P.per]?.number, pack: p[P.pack]?.number, warnLeft: p[P.warnLeft]?.number, warnDays: p[P.warnDays]?.number }
      : null,
  });
}

/** Whether a Notion page's database has the column "Health Connect" (every page lists all columns). */
export const hasHcColumn = (page, v = NL) => !!page?.properties && v.props.hc in page.properties;

/**
 * Whether a routine page has the columns that say which "Altijd inplannen" series it wants. One that was
 * renamed, deleted or given another type in Notion reads as empty, which says nothing about the routine.
 */
export function hasSeriesColumns(page, v = NL) {
  const col = (key) => page?.properties?.[v.props[key]] || {};
  return Array.isArray(col('times').rich_text) && 'select' in col('repeat') && typeof col('always').checkbox === 'boolean';
}

/** Whether a routine page's database has the supply columns (Voorraad). */
export const hasSupplyColumns = (page, v = NL) => !!page?.properties && SUPPLY_KEYS.every((k) => v.props[k] in page.properties);

/** Whether a routine page's database has the column Duur. */
export const hasMinutesColumn = (page, v = NL) => !!page?.properties && v.props.minutes in page.properties;

/** Whether a routine page's database has the column Eerdere schema's. */
export const hasHistoryColumn = (page, v = NL) => !!page?.properties && v.props.history in page.properties;

/** Whether a routine page's database has the column Categorie. */
export const hasCategoryColumn = (page, v = NL) => !!page?.properties && v.props.category in page.properties;

const rt = (s) => ({ rich_text: s ? [{ type: 'text', text: { content: s } }] : [] });

/**
 * A routine's Notion properties (for a new page or an update). [columns]: which optional columns the
 * database has, {hc, category} (true: only "Health Connect"); one it lacks is left out, so a
 * database without them still works.
 */
export function routineProps(routine, columns = false, v = NL) {
  const r = normalizeRoutine(routine);
  const P = v.props;
  const has = typeof columns === 'object' && columns ? columns : { hc: !!columns };
  return {
    ...(has.hc ? { [P.hc]: rt(formatLink(r.hc)) } : {}),
    ...(has.category ? { [P.category]: { select: r.category ? { name: r.category } : null } } : {}),
    ...(has.supply ? supplyProps(r.supply, v) : {}),
    ...(has.minutes ? { [P.minutes]: { number: r.minutes } } : {}),
    ...(has.history ? { [P.history]: rt(formatHistory(r.history)) } : {}),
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
    [P.category]: { select: { options: [] } },
    [P.minutes]: { number: {} },
    [P.history]: { rich_text: {} },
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

/**
 * A log entry from its Notion page: {id, routine, day, time, state, count}, plus `created` (the
 * page's created_time, an ISO time: when the moment was ticked off); null when it names no routine or day.
 */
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
  };
  if (page.created_time) log.created = page.created_time;
  // A tick from Health Connect: its ids and what counted (the page's name).
  const hc = parseIds(plain(p[L.hc]?.rich_text));
  return hc.length ? { ...log, hc, label: plain(p[L.name]?.title) } : log;
}

/**
 * A log page's properties: [entry] {day, time, state, count}; [offset] the time zone offset of the
 * moment ("+01:00"), so Notion shows it at the person's own time; [v] the names of the log database.
 */
export function logProps(routine, entry, offset = '+00:00', v = NL) {
  const L = v.log;
  const start = entry.time ? `${entry.day}T${entry.time}:00${offset}` : entry.day;
  const hc = entry.hc || [];
  return {
    // A tick from Health Connect is named after what counted ("Hardlopen, 32 min").
    [L.name]: { title: [{ type: 'text', text: { content: (hc.length && entry.label) || routine.name || '' } }] },
    ...(hc.length ? { [L.hc]: rt(formatIds(hc)) } : {}),
    [L.routine]: { relation: [{ id: routine.id }] },
    [L.moment]: { date: { start } },
    [L.status]: { select: { name: v.state[entry.state] || v.state.done } },
    [L.count]: { number: entry.count ?? 1 },
  };
}

/**
 * When a done or skipped moment was ticked off ("HH:MM", local time): its log page's created_time,
 * when that was on the moment's own day (the history shows "Gedaan om 07:32"). Null for a count
 * routine's day page, a tick from Health Connect (made when the phone read it) or without one.
 */
export function doneTime(log) {
  if (!log || !log.created || (log.hc && log.hc.length) || (log.state !== 'done' && log.state !== 'skipped')) return null;
  const at = new Date(log.created);
  if (Number.isNaN(at.getTime()) || ymd(at) !== log.day) return null;
  return `${String(at.getHours()).padStart(2, '0')}:${String(at.getMinutes()).padStart(2, '0')}`;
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

/**
 * The first day after [now]'s ("YYYY-MM-DD") a fixed-moment routine is due again; null for a paused
 * or count routine and one without days. Android: Routines.nextDue.
 */
export function nextDue(routine, now = new Date()) {
  const r = routine;
  if (r.paused || r.repeat === 'count') return null;
  const tomorrow = addDays(dayStart(now), 1);
  if (r.repeat === 'every' && r.from) {
    const from = parseYmd(r.from);
    const past = Math.round((tomorrow - from) / 86400000);
    return ymd(past <= 0 ? from : addDays(from, Math.ceil(past / r.every) * r.every));
  }
  for (let i = 0; i < 7; i++) if (isDue(r, addDays(tomorrow, i))) return ymd(addDays(tomorrow, i));
  return null;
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
 * come) or open. A log entry goes to the moment with its own time, else to the nearest moment left
 * (the pill of 20:00 planned at 21:00 is not the one of 08:00), one without a time to the first.
 * [logs] are the routine's entries (any day).
 */
export function momentStates(routine, day, logs, now = new Date()) {
  const key = ymd(day);
  const entries = logs.filter((l) => sameId(l.routine, routine.id) && l.day === key);
  // A new routine doesn't start with weeks of missed moments (audit 2026-12-23, round 2).
  const today = ymd(now);
  const moments = routine.created && key < routine.created && key < today && !entries.length ? [] : momentsOn(routine, day);
  const left = [...entries];
  const take = (time) => {
    const i = left.findIndex((l) => l.time === time);
    return i >= 0 ? left.splice(i, 1)[0] : null;
  };
  const picked = moments.map((time) => take(time));
  // A second page of a moment ticked on two devices is not another moment's (audit 2026-12-22, round 14).
  const ticked = (l) => l.state === 'done' || l.state === 'skipped';
  const spare = left.filter((l) => !(ticked(l) && picked.some((p) => p && ticked(p) && p.time === l.time)));
  for (;;) {
    let best = null;
    moments.forEach((time, i) => {
      if (picked[i]) return;
      for (const l of spare) {
        const far = l.time && time ? Math.abs(minutes(l.time) - minutes(time)) : 1440;
        if (!best || far < best.far) best = { i, l, far };
      }
    });
    if (!best) break;
    picked[best.i] = best.l;
    spare.splice(spare.indexOf(best.l), 1);
  }
  const nowMin = now.getHours() * 60 + now.getMinutes();
  return moments.map((time, i) => {
    const log = picked[i];
    if (log && (log.state === 'done' || log.state === 'skipped')) return { time, state: log.state, log };
    let late = key < today;
    if (key === today && log?.state === 'planned') {
      // Planned at its own time (later than the moment, say): late an hour after that time; for the whole day: only after it.
      late = !!log.time && nowMin >= minutes(log.time) + MISSED_AFTER_MIN;
    } else if (key === today && time) {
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

/** Whether a count routine's period [p] (countProgress) began before the routine was made, its target not reached: nothing was missed. */
export const beforeCreated = (routine, p) => !!routine.created && p.from < routine.created && p.done < p.target;

/**
 * The day ("YYYY-MM-DD") a count routine's next time is due in the period that holds [now], spread
 * evenly over the period from its start (Wim, 2026-12-17: "2x per week fitness" is not both on
 * Sunday): time k of n (0-based) is due on day floor(k × days / n), so 2 per week falls on the first
 * and the fourth day, 3 per week on the first, third and fifth. Times done and times planned from
 * today on count as covered; null when the period's target is covered. Android: Routines.countDue.
 */
export function countDue(routine, logs, now = new Date(), weekStart = 1) {
  if (routine.repeat !== 'count' || !(routine.count > 0)) return null;
  const { done, from, to } = countProgress(routine, now, logs, weekStart);
  const today = ymd(now);
  const planned = logs.filter((l) => sameId(l.routine, routine.id) && l.state === 'planned' && l.day >= today && l.day >= from && l.day < to).length;
  const covered = done + planned;
  if (covered >= routine.count) return null;
  const start = parseYmd(from);
  const days = Math.round((parseYmd(to) - start) / 86400000);
  return ymd(addDays(start, Math.floor((covered * days) / routine.count)));
}

/** Whether a count routine's next time is due today or earlier (countDue): it then shows under Vandaag. */
export function countDueNow(routine, logs, now = new Date(), weekStart = 1) {
  const due = countDue(routine, logs, now, weekStart);
  return !!due && due <= ymd(now);
}

/**
 * The log entry a +1 adds to (the day's own page of a count routine), or null when there is none yet.
 * Per week or month the page of a planned moment (it has a time) stays one: dragging that moment
 * would take the day's other ones along (audit 2026-12-23, round 9). Android: Routines.dayEntry.
 */
export const dayEntry = (routine, day, logs) =>
  logs.find((l) => sameId(l.routine, routine.id) && l.day === ymd(day) && l.state === 'done' && (routine.period === 'day' || !l.time)) || null;

const closed = (s) => s.state === 'done' || s.state === 'skipped';

/** How a day went for a fixed-moment routine: none (not due), future, done, partial, skipped or missed. */
export function dayState(routine, day, logs, now = new Date()) {
  if (ymd(day) > ymd(now)) return 'future';
  return dayStateOf(momentStates(routine, day, logs, now));
}

function dayStateOf(states) {
  if (!states.length) return 'none';
  // What was skipped doesn't count: the rest of the day tells how it went.
  const counted = states.filter((s) => s.state !== 'skipped');
  if (!counted.length) return 'skipped';
  if (counted.every((s) => s.state === 'done')) return 'done';
  if (counted.some((s) => s.state === 'done')) return counted.some((s) => s.state === 'missed') ? 'partial' : 'open';
  if (states.some((s) => s.state === 'missed')) return 'missed';
  return 'open';
}

/** The last day ("YYYY-MM-DD") something was logged for [routine], up to [now]; '' without one. */
function lastLogged(routine, logs, now) {
  return logs.reduce((last, l) => (l.state !== 'planned' && l.day > last && l.day <= ymd(now) && sameId(l.routine, routine.id) ? l.day : last), '');
}

/** What a routine is counted in: moments of a day, or times per day, week or month. */
const kindOf = (r) => (r.repeat === 'count' ? r.period : 'moments');

/**
 * [routine] as it was on a day ("YYYY-MM-DD"), by its past schedules (`history`). One that was counted
 * another way then (moments, now times per week) is judged by today's schedule, else the streak would
 * mix days and weeks. Paused by an app that didn't keep when: up to its last logged day as if it ran,
 * else pausing would wipe what was done. Android: Routines.asItWas.
 */
export function asItWas(routine, logs, now) {
  const kind = kindOf(routine);
  const past = (routine.history || []).map((h) => ({ until: h.until, r: kindOf(h) === kind ? { ...routine, ...h } : { ...routine, paused: h.paused } }));
  const since = past.length ? past[past.length - 1].until : '';
  const last = routine.paused ? lastLogged(routine, logs, now) : '';
  const ran = { ...routine, paused: false };
  return (day) => past.find((h) => day < h.until)?.r || (day <= last && day > since ? ran : routine);
}

/**
 * The moments of a fixed-moment routine on a day (a Date) with their states, by the schedule of that
 * day. On a day it changed, the day counts by the old schedule when that was finished (a moment added
 * in the evening isn't missed); on the day it was paused or resumed, or that wasn't a due day yet,
 * nothing counts as missed.
 * Android: Routines.pastStates.
 */
export function pastStates(routine, logs, now = new Date()) {
  const on = asItWas(routine, logs, now);
  const changes = new Set((routine.history || []).map((h) => h.until));
  return (day) => {
    const key = ymd(day);
    const r = on(key);
    if (!changes.has(key)) return isDue(r, day) ? momentStates(r, day, logs, now) : [];
    const states = momentStates(r, day, logs, now);
    const before = on(ymd(addDays(day, -1)));
    const old = momentStates(before, day, logs, now);
    if (before.paused || !old.length) return states.filter((s) => s.state !== 'missed');
    if (old.every(closed)) return old;
    // Nothing that day any more: what was ticked off before the change stays.
    return r.paused || !states.length ? old.filter(closed) : states;
  };
}

/**
 * How the period of a count routine that holds a day (a Date) went, by its schedules then:
 * countProgress with the lowest target it had in a period that is over, and `state`: done, missed, or
 * none when it was paused in it (nothing was missed). A day on which the schedule changed has the one
 * from before too. Android: Routines.pastPeriod.
 */
export function pastPeriod(routine, logs, now = new Date(), weekStart = 1) {
  const on = asItWas(routine, logs, now);
  const today = ymd(now);
  return (day) => {
    const p = countProgress(routine, day, logs, weekStart);
    let paused = false;
    let target = null;
    const changed = routine.period === 'day' && (routine.history || []).some((h) => h.until === p.from);
    for (let d = addDays(parseYmd(p.from), changed ? -1 : 0); ymd(d) < p.to && ymd(d) <= today; d = addDays(d, 1)) {
      const r = on(ymd(d));
      if (r.paused) paused = true;
      else if (target == null || r.count < target) target = r.count;
    }
    if (p.to <= today && target != null) p.target = target;
    return { ...p, state: p.done >= p.target ? 'done' : paused ? 'none' : 'missed' };
  };
}

/**
 * The streak: due days (count routines: periods) in a row that were fully done, back from today, each
 * by the schedule it had then. Today (this period) counts once done and never breaks the streak, also
 * not with a moment that is late. A skipped or paused day neither breaks nor adds. Looks back LOG_DAYS
 * days at most (what is loaded).
 */
export function streak(routine, logs, now = new Date(), weekStart = 1) {
  let n = 0;
  if (routine.repeat === 'count') {
    const period = pastPeriod(routine, logs, now, weekStart);
    const stop = ymd(addDays(now, -LOG_DAYS));
    for (let day = dayStart(now), first = true; first || ymd(day) >= stop; first = false) {
      const p = period(day);
      if (p.state === 'done') n += 1;
      else if (p.state === 'missed' && !first) break;
      day = addDays(parseYmd(p.from), -1);
    }
    return n;
  }
  const states = pastStates(routine, logs, now);
  for (let i = 0; i <= LOG_DAYS; i++) {
    const s = dayStateOf(states(addDays(now, -i)));
    if (s === 'done') n += 1;
    else if (s === 'none' || s === 'skipped' || i === 0) continue;
    else break;
  }
  return n;
}

/**
 * The share of moments done over the last [days] days before today (count routines: whole periods
 * that ended in that time): {done, total}. Today is left out because it is not over yet.
 */
export function rate(routine, logs, now = new Date(), days = 30, weekStart = 1) {
  let done = 0;
  let total = 0;
  if (routine.repeat === 'count') {
    const period = pastPeriod(routine, logs, now, weekStart);
    let day = addDays(parseYmd(periodRange(routine.period, now, weekStart)[0]), -1);
    const stop = ymd(addDays(now, -days));
    while (ymd(day) >= stop) {
      const p = period(day);
      if (p.from < stop || beforeCreated(routine, p)) break;
      if (p.state !== 'none') total += 1;
      if (p.state === 'done') done += 1;
      day = addDays(parseYmd(p.from), -1);
    }
    return { done, total };
  }
  const states = pastStates(routine, logs, now);
  for (let i = 1; i <= days; i++) {
    for (const s of states(addDays(now, -i))) {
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
  const on = asItWas(routine, logs, now);
  const states = pastStates(routine, logs, now);
  for (let i = 27; i >= 0; i--) {
    const day = addDays(now, -i);
    if (routine.repeat === 'count') {
      const n = logs.filter((l) => sameId(l.routine, routine.id) && l.state === 'done' && l.day === ymd(day)).reduce((a, l) => a + l.count, 0);
      out.push({ day: ymd(day), state: n <= 0 ? 'none' : routine.period === 'day' && n < on(ymd(day)).count ? 'partial' : 'done' });
    } else out.push({ day: ymd(day), state: dayStateOf(states(day)) });
  }
  return out;
}

/** A routine's key in the user's order (`routineOrder`): its Notion page id without dashes. */
const orderKey = (r) => String(r.id).replace(/-/g, '');

/**
 * The user's own order (Instellingen › Routines › Volgorde, Wim 2026-12-14): [order] holds the
 * synced settings `routineOrder` (routine ids without dashes) and `routineCatOrder` (category
 * names). A comparator of routines: the ordered ones first in that order, then the rest by name.
 * Android: Routines.rank.
 */
export function routineRank(order) {
  const at = new Map();
  (Array.isArray(order?.routineOrder) ? order.routineOrder : []).forEach((id, i) => {
    const k = String(id).replace(/-/g, '');
    if (!at.has(k)) at.set(k, i);
  });
  const rank = (r) => at.get(orderKey(r)) ?? Infinity;
  return (a, b) => {
    const x = rank(a);
    const y = rank(b);
    return x !== y ? (x < y ? -1 : 1) : a.name.localeCompare(b.name);
  };
}

/** [routines] in the user's order (routineRank). */
export const sortRoutines = (routines, order) => [...routines].sort(routineRank(order));

/** A comparator of category names in the user's order (`routineCatOrder`): ordered ones first, then the rest by name, '' (Geen categorie) always last. */
export function categoryRank(order) {
  const at = new Map();
  (Array.isArray(order?.routineCatOrder) ? order.routineCatOrder : []).forEach((c, i) => {
    if (!at.has(c)) at.set(c, i);
  });
  return (a, b) => {
    if ((a === '') !== (b === '')) return a === '' ? 1 : -1;
    const x = at.get(a) ?? Infinity;
    const y = at.get(b) ?? Infinity;
    return x !== y ? (x < y ? -1 : 1) : a.toLowerCase().localeCompare(b.toLowerCase()) || a.localeCompare(b);
  };
}

/** [routines] with `routineOrder` set to their ids in the given order. */
export const withRoutineOrder = (settings, routines) => ({ ...settings, routineOrder: routines.map(orderKey) });

/** [settings] with `routineCatOrder` set to [cats] (Geen categorie left out). */
export const withCategoryOrder = (settings, cats) => ({ ...settings, routineCatOrder: cats.filter(Boolean) });

/**
 * The routines of the Volgorde page as groups, following the Routines grouping
 * ([group], device.routinesGroup): per category ({category, routines}, in category order, '' last)
 * or one group ({category: null}) with every routine. Paused ones are in it too. Android: Routines.orderGroups.
 */
export function orderGroups(routines, order, group = 'period') {
  const all = sortRoutines(routines, order);
  if (group !== 'category') return all.length ? [{ category: null, routines: all }] : [];
  const by = new Map();
  for (const r of all) {
    const c = r.category || '';
    if (!by.has(c)) by.set(c, []);
    by.get(c).push(r);
  }
  return [...by.keys()].sort(categoryRank(order)).map((category) => ({ category, routines: by.get(category) }));
}

/**
 * [groups] (orderGroups) with the routine at [from] of group [g] moved to [to] in that group:
 * every routine in the new order, group after group.
 */
export function moveInGroups(groups, g, from, to) {
  return groups.flatMap((x, i) => {
    if (i !== g || from === to || from < 0 || to < 0 || from >= x.routines.length || to >= x.routines.length) return x.routines;
    const list = [...x.routines];
    const [r] = list.splice(from, 1);
    list.splice(to, 0, r);
    return list;
  });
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

/** The categories of [routines] in the user's order ([order], categoryRank; routines without one are left out). */
export function routineCategories(routines, order = null) {
  return [...new Set(routines.map((r) => r.category).filter(Boolean))].sort(categoryRank(order));
}

/**
 * The Routines filter (docs/planner-spec.md, "Routines", "Filter"), kept on the device:
 * {hidden: the categories left out ("" = without one), paused: false hides paused routines}.
 */
export function normalizeRoutinesFilter(f) {
  const hidden = Array.isArray(f?.hidden) ? [...new Set(f.hidden.filter((x) => typeof x === 'string'))] : [];
  return { hidden, paused: f?.paused !== false };
}

/** Whether the filter leaves anything out (the filter button's mark; Wissen is enabled). */
export const routinesFilterOn = (f) => !!f && ((f.hidden || []).length > 0 || f.paused === false);

/** [routines] that the filter [f] shows. */
export function filterRoutines(routines, f) {
  const hidden = new Set(f?.hidden || []);
  return routines.filter((r) => !hidden.has(r.category || '') && (f?.paused !== false || !r.paused));
}

/**
 * The Routines tab grouped by category ([ov] from overview): one section per category in the user's
 * order ([order], categoryRank), then routines without one, then Gepauzeerd. Each {category (null
 * for Gepauzeerd), items: [{kind: today, count or paused, item}]}; within a section today's
 * routines by time, then counted ones, each in the order of [ov].
 */
export function categorySections(ov, order = null) {
  const by = new Map();
  const put = (cat, entry) => {
    if (!by.has(cat)) by.set(cat, []);
    by.get(cat).push(entry);
  };
  for (const x of ov.today) put(x.routine.category || '', { kind: 'today', item: x });
  for (const x of [...ov.day, ...ov.week, ...ov.month]) put(x.routine.category || '', { kind: 'count', item: x });
  const cats = [...by.keys()].sort(categoryRank(order));
  const out = cats.map((category) => ({ category, items: by.get(category) }));
  if (ov.paused.length) out.push({ category: null, items: ov.paused.map((r) => ({ kind: 'paused', item: r })) });
  return out;
}

/**
 * Whether nothing is left of [r] in its current period, so the list beside the calendar leaves it out
 * until the next one (Wim, 2026-12-26), as a finished task: a count routine that met its target, a
 * fixed-moment routine with every moment of today done or skipped. One not due today stays, to plan,
 * under its next date (nextDue).
 * Android: Routines.finishedNow.
 */
export function finishedNow(r, logs, now = new Date(), weekStart = 1) {
  if (r.repeat === 'count') {
    const p = countProgress(r, now, logs, weekStart);
    return p.done >= p.target;
  }
  const states = momentStates(r, now, logs, now);
  return states.length > 0 && states.every((s) => s.state === 'done' || s.state === 'skipped');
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
 * grouping (device.routinesGroup): per category ({kind: 'category', category}, in the user's order,
 * "" last), or per period: Vandaag (due today, by first time, then the weekly and monthly count
 * routines whose next time is due, countDue), Per dag, Deze week, Deze maand, then
 * the rest (kind 'other', "Niet vandaag"). Paused routines are left out; empty sections too. Each
 * section's routines follow the user's order ([order], routineRank) unless said otherwise.
 * Android: Routines.planSections.
 */
export function planSections(routines, logs, group = 'period', now = new Date(), weekStart = 1, order = null) {
  const active = routines.filter((r) => !r.paused);
  const rank = routineRank(order);
  if (group === 'category') {
    const by = new Map();
    for (const r of active) {
      const c = r.category || '';
      if (!by.has(c)) by.set(c, []);
      by.get(c).push(r);
    }
    return [...by.keys()]
      .sort(categoryRank(order))
      .map((category) => ({ kind: 'category', category, routines: by.get(category).sort(rank) }));
  }
  const ov = overview(active, logs, now, weekStart, order);
  const today = new Set(ov.today.map((x) => x.routine.id));
  // A weekly or monthly count routine joins Vandaag on the days its next time is due (countDue).
  const dueNow = (x) => countDueNow(x.routine, logs, now, weekStart);
  const later = (list) => list.filter((x) => !dueNow(x)).map((x) => x.routine);
  return [
    { kind: 'today', routines: [...ov.today, ...ov.week.filter(dueNow), ...ov.month.filter(dueNow)].map((x) => x.routine) },
    { kind: 'day', routines: ov.day.map((x) => x.routine) },
    { kind: 'week', routines: later(ov.week) },
    { kind: 'month', routines: later(ov.month) },
    { kind: 'other', routines: active.filter((r) => r.repeat !== 'count' && !today.has(r.id)).sort(rank) },
  ].filter((s) => s.routines.length);
}

/**
 * The moment of today a tick-off [now] is about, or null when all are done: the one whose time has
 * come (or without a time), else one that comes within MISSED_AFTER_MIN, else the last one missed (the
 * pill of 08:00 ticked at 09:10 is not the one of 20:00), else one planned for the whole day, else the
 * first still to come. A planned moment counts at its time in the calendar. Android: Routines.nextMoment.
 */
export function nextMoment(states, now = new Date()) {
  const nowMin = now.getHours() * 60 + now.getMinutes();
  const at = (s) => {
    const time = (s.state === 'planned' && s.log?.time) || s.time;
    return time ? minutes(time) : 0;
  };
  const isWhole = (s) => !!s.time && s.state === 'planned' && !s.log?.time;
  const left = states.filter((s) => (s.state === 'open' || s.state === 'planned') && !isWhole(s)).sort((a, b) => at(a) - at(b));
  if (left.length && at(left[0]) <= nowMin + MISSED_AFTER_MIN) return left[0];
  return states.findLast((s) => s.state === 'missed') || states.find(isWhole) || left[0] || null;
}

/** "+01:00" for [date] in this device's time zone. */
export function zoneOffset(date = new Date()) {
  const off = -date.getTimezoneOffset();
  const abs = Math.abs(off);
  return `${off >= 0 ? '+' : '-'}${String(Math.floor(abs / 60)).padStart(2, '0')}:${String(abs % 60).padStart(2, '0')}`;
}

/**
 * Whether a planned routine moment in the calendar is drawn lighter: done or skipped. A missed one looks
 * as one to come: it is no overdue item, never in red (Wim, 2026-12-20: "planned routines should not be
 * treated as overdue tasks"), and nothing fades for being past (Wim, 2026-12-29). Android: Routines.calendarSettled.
 */
export const calendarSettled = (state) => state === 'done' || state === 'skipped';

/**
 * What the calendar shows of routines on [day] (docs/planner-spec.md, "Routines"): only planned
 * moments. That is every moment of an "Altijd inplannen" routine, one with a Google event, a log page
 * in state Ingepland, and a counted routine's page with a time (only a planned one gets that). A page of
 * a fixed moment without an event was ticked off on the Routines page, whatever its time: with "another
 * time than the routine's" as the sign of a plan, a new time put every old tick here (audit 2026-12-23, round 9). Each {id, day ("YYYY-MM-DD"), routine, time ("HH:MM" or null for the whole day), state, log}; the state
 * is done, skipped, planned, missed or open as in momentStates.
 */
export function calendarMoments(routines, logs, day, now = new Date(), series = null) {
  const key = ymd(day);
  const out = [];
  const today = ymd(now);
  // What is planned stands where it was planned: without a time that is the whole day, not the routine's own time.
  const planned = (l) => !!l && (l.state === 'planned' || !!l.event);
  for (const r of routines) {
    if (r.paused) continue;
    const id = String(r.id).replace(/-/g, '');
    const used = new Set();
    // "Altijd inplannen" in Google (lib/routineEvents.js): its repeating events are the moments.
    const always = r.always && !(series && series.has(id));
    if (r.repeat !== 'count') {
      momentStates(r, day, logs, now).forEach((m, i) => {
        if (m.log) used.add(m.log.id);
        if (!(always || (m.log && (m.log.state === 'planned' || m.log.event)))) return;
        out.push({ id: m.log && m.log.event ? `rt:${m.log.id}` : `rt:${id}:${key}:${i}`, day: key, routine: r, time: planned(m.log) ? m.log.time || null : (m.log && m.log.time) || m.time, state: m.state, log: m.log || null });
      });
    }
    // Planned on a day the routine is not due, or a counted routine planned at a time.
    for (const l of logs) {
      if (l.routine !== id || l.day !== key || used.has(l.id)) continue;
      if (l.state !== 'planned' && !l.event && !(r.repeat === 'count' && l.time)) continue;
      if (r.repeat === 'count' && r.period === 'day' && l.state !== 'planned' && !l.event) continue;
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

/**
 * The planned moment +1 on a counted routine is about: the one its panel was opened from (`moment`,
 * not of a later day), else today's first; of a routine counted per day only one whose time has come,
 * as the others are still to do. Null: none, it is one more today. Android: Routines.countedMoment.
 */
export function countedMoment(routine, moment, logs, now = new Date()) {
  const today = ymd(now);
  const time = `${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}`;
  const planned = logs.filter((l) => sameId(l.routine, routine.id) && l.state === 'planned' && l.day <= today);
  const l =
    planned.find((x) => moment?.log && x.id === moment.log.id) ||
    planned.filter((x) => x.day === today && (routine.period !== 'day' || !x.time || x.time <= time)).sort((a, b) => (a.time || '').localeCompare(b.time || ''))[0];
  return l ? { id: `rt:${l.id}`, day: l.day, routine, time: l.time || null, state: 'planned', log: l } : null;
}

/**
 * What Opslaan does with a routine's Planning card, which holds every moment planned from today
 * (Wim, 2026-12-14: an "X keer per …" routine is planned more than once). `start`: the planned
 * moments the card showed; `entries`: its rows now, each `{ m, when: { day, start, end }, free }`
 * with `m` null for a row added with Moment toevoegen. A moment whose row is gone or has no day
 * leaves the calendar, a changed one moves, an added row with a day is planned; busy or free only
 * counts for a moment with a time. Android: Routines.planChanges.
 */
export function planChanges(start, entries) {
  const when = (e) => `${e.when.day || ''}|${e.when.start || ''}|${e.when.end || ''}`;
  const same = (a, b) => when(a) === when(b) && (!b.when.start || !!a.free === !!b.free);
  const ops = [];
  for (const s of start) {
    if (!s.m) continue;
    const e = entries.find((x) => x.m && x.m.id === s.m.id);
    if (!e || !e.when.day) ops.push({ op: 'unplan', m: s.m });
    else if (!same(s, e)) ops.push({ op: 'move', m: s.m, when: e.when, free: !!e.free });
  }
  for (const e of entries) if (!e.m && e.when.day) ops.push({ op: 'plan', when: e.when, free: !!e.free });
  return ops;
}

/**
 * Wissen on row `i` of a routine's Planning card (Wim, 2026-12-16: fields are cleared in their
 * picker, no cross or bin beside them): with several rows the row goes, the only row is
 * emptied (Niet ingepland). Either way Opslaan takes its moment out of the calendar. Android:
 * Routines.clearPlanRow.
 */
export function clearPlanRow(rows, i) {
  if (rows.length > 1) return rows.filter((_, j) => j !== i);
  return rows.map((r, j) => (j === i ? { ...r, when: { day: '', start: '', end: '' } } : r));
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

/** The time a new routine's form starts with. */
export const FIRST_TIME = '08:00';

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
      // With Blijven herinneren a moment keeps reminding for the rest of the day until it is done or
      // skipped (Wim, 2026-12-14), also once it counts as missed (an hour after its time): else the
      // repeats stopped after an hour, as soon as the reminders were planned again.
      const today = key === ymd(now);
      const open = [...times].filter(([, state]) => state === 'open' || state === 'planned' || (r.keep && today && state === 'missed')).map(([time]) => time).sort();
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
 * How a reminder's moment ([time] on [day], "YYYY-MM-DD") of [routine] stands now, by the time it
 * reminds at: a moment planned at another time or day reminds at that one. Null: no such moment (any
 * more). Android: Routines.reminderState.
 */
export function reminderState(routine, day, time, logs, now = new Date()) {
  const on = parseYmd(day);
  const own = momentStates(routine, on, logs, now).find((m) => ((m.log && m.log.time) || m.time) === time);
  return (own || calendarMoments([routine], logs, on, now).find((m) => m.time === time))?.state || null;
}

/** Routine [r] with another "Herhalen": the form's first time (08:00) is no reminder time of a counted routine. Android: Routines.withRepeat. */
export function withRepeat(r, repeat) {
  const days = repeat === 'days' && !r.days.length ? [1, 2, 3, 4, 5] : r.days;
  const first = r.times.length === 1 && r.times[0] === FIRST_TIME;
  let times = r.times;
  if (repeat === 'count' && r.repeat !== 'count' && first) times = [];
  if (repeat !== 'count' && r.repeat === 'count' && !times.length) times = [FIRST_TIME];
  return { ...r, repeat, days, times };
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

/** The routines and log with the [real] id of an item made offline; the log names its routine without dashes. */
export function remapRoutines({ list, logs }, temp, real) {
  const bare = (id) => id.replace(/-/g, '');
  const own = (x) => (x.id === temp ? { ...x, id: real } : x);
  return { list: list.map(own), logs: logs.map((l) => (l.routine === bare(temp) ? { ...own(l), routine: bare(real) } : own(l))) };
}

/**
 * Pages [loaded] from Notion with the ones this device wrote while they were read ([written], ids)
 * as they are [shown]: changed, new or gone. The answer may be from before that write.
 */
export function keepWritten(loaded, shown, written) {
  if (!written.size) return loaded;
  const mine = new Map(shown.filter((x) => written.has(x.id)).map((x) => [x.id, x]));
  const have = new Set(loaded.map((x) => x.id));
  return [...[...mine.values()].filter((x) => !have.has(x.id)), ...loaded.flatMap((x) => (written.has(x.id) ? mine.get(x.id) || [] : x))];
}

/**
 * The ids of the pages with a change in the offline queue ([queued]: [id, 'create' | 'update' |
 * 'delete']) that a load leaves as [shown]: changed here, or deleted here.
 */
export function heldPages(queued, shown) {
  const here = new Set(shown.map((x) => x.id));
  return queued.filter(([id, what]) => what === 'delete' || here.has(id)).map(([id]) => id);
}

/**
 * The log after a load: Notion's [loaded] pages, plus the entries of [shown] that wait in the
 * offline queue ([waiting] tells by its id), so a load never undoes a tick-off made offline.
 */
export function keepWaitingLogs(loaded, shown, waiting) {
  const have = new Set(loaded.map((l) => l.id));
  return [...shown.filter((l) => waiting(l.id) && !have.has(l.id)), ...loaded];
}

/** The last [max] entries of a counted routine's history, newest first (planned ones are not history yet); of any other pastOccurrences. Android: Routines.history. */
export function routineHistory(routine, logs, max = 8) {
  const at = (l) => `${l.day} ${l.time || ''}`;
  return logs
    .filter((l) => sameId(l.routine, routine.id) && l.state !== 'planned')
    .sort((a, b) => at(b).localeCompare(at(a)))
    .slice(0, max);
}

/** Whether a history entry can be deleted: not one Health Connect counted (Wim, 2026-12-27). Android: Routines.canDelete. */
export const canDeleteLog = (log) => !(log.hc && log.hc.length);

/** Whether `state` is one a person gave it: done or skipped. */
const ticked = (state) => state === 'done' || state === 'skipped';

/**
 * Every moment of `r` with its state on `day` (a Date), as calendarMoments gives them, also one planned
 * or ticked off outside its schedule. `states`: the schedule's own on that day.
 */
function momentsOf(r, day, states, logs, today) {
  const key = ymd(day);
  const used = new Set(states.map((s) => s.log?.id).filter(Boolean));
  const own = states.map((s) => {
    // Planned for the whole day: it has no time, also not the routine's own.
    const time = s.log?.state === 'planned' || s.log?.event ? s.log.time || null : (s.log && s.log.time) || s.time || null;
    return { id: `rt:${s.log?.id || `${r.id}|${key}|${s.time || ''}`}`, day: key, routine: r, time, state: s.state, log: s.log || null };
  });
  const extra = logs
    .filter((l) => l.day === key && !used.has(l.id))
    .map((l) => ({ id: `rt:${l.id}`, day: key, routine: r, time: l.time || null, state: l.state === 'planned' && key < today ? 'missed' : l.state, log: l }));
  return [...own, ...extra].sort((a, b) => (a.time || '').localeCompare(b.time || ''));
}

const logsOf = (r, logs) => logs.filter((l) => sameId(l.routine, r.id));

/**
 * The next occurrence of `r` (Wim, 2026-12-29: a routine has no status, each occurrence has): the first
 * moment still to do, today or later, planned at its own time or not. One of today that is missed is in
 * the history. Null for a counted or paused routine. Android: Routines.nextOccurrence.
 */
export function nextOccurrence(r, logs, now = new Date()) {
  if (r.repeat === 'count' || r.paused) return null;
  const mine = logsOf(r, logs);
  const today = ymd(now);
  for (let i = 0; i <= 400; i += 1) {
    const day = addDays(dayStart(now), i);
    const m = momentsOf(r, day, momentStates(r, day, mine, now), mine, today).find((x) => x.state === 'open' || x.state === 'planned');
    if (m) return m;
  }
  return null;
}

/**
 * The past occurrences of `r`, the last first, at most `max`: done, skipped and missed, each with its own
 * status (pastStates: by the schedule of that day). Not further back than `from` (a Date), the first day
 * whose log is loaded, or what isn't there yet would look missed. Android: Routines.pastOccurrences.
 */
export function pastOccurrences(r, logs, now = new Date(), from = addDays(dayStart(now), -LOG_DAYS), max = 8) {
  const mine = logsOf(r, logs);
  const today = ymd(now);
  const states = pastStates(r, mine, now);
  const out = [];
  for (let day = dayStart(now); day >= from && out.length < max; day = addDays(day, -1))
    out.push(...momentsOf(r, day, states(day), mine, today).filter((m) => ticked(m.state) || m.state === 'missed').reverse());
  return out.slice(0, max);
}

/** Moment `m` as it stands in `logs` now: ticked off, taken back or moved since it was opened. Android: Routines.momentNow. */
export function momentNow(m, logs, now = new Date()) {
  const r = m.routine;
  const mine = logsOf(r, logs);
  const here = mine.filter((l) => l.day === m.day && (l.time || null) === (m.time || null));
  const log = (m.log && mine.find((l) => l.id === m.log.id)) || here.find((l) => ticked(l.state)) || here[0] || null;
  const day = log ? log.day : m.day;
  const time = log ? log.time || null : m.time || null;
  const on = parseYmd(day);
  const today = ymd(now);
  const found = momentsOf(r, on, momentStates(r, on, mine, now), mine, today).find((x) => (log ? x.log?.id === log.id : x.time === time));
  const state = found ? found.state : log && ticked(log.state) ? log.state : day < today ? 'missed' : 'open';
  return { ...m, day, time, state, log };
}

/** What `m` is without its done or skipped: missed once its time is over, else still to do ('open'). Android: Routines.untickedState. */
export function untickedState(m, logs, now = new Date()) {
  const left = logs.filter((l) => l.id !== m.log?.id);
  return momentNow({ ...m, log: null }, left, now).state === 'missed' ? 'missed' : 'open';
}
