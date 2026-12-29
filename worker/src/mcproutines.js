// The routines tools of Planner's MCP server (mcptools.js): the same Notion routines and log
// databases as the apps (every project's `routineSources`, else the shared `routines` pair:
// routinesources.js), read and written with the apps' own rules (windows/src/lib/routines.js) and
// the column names of each database's language (lib/routineNames.js). See docs/mcp.md, "Routines".

import {
  LOG_DAYS,
  countProgress,
  countedMoment,
  canDeleteLog,
  dayEntry,
  daysLeft,
  LOG_PAGES,
  logFromPage,
  logProps,
  logQuery,
  momentStates,
  nextMoment,
  plannedNow,
  rate,
  restocked,
  routineFromPage,
  routineRank,
  stockDelta,
  streak,
  supplyLow,
} from '../../windows/src/lib/routines.js';
import { detectVocab } from '../../windows/src/lib/routineNames.js';
import { isEventLog, routineCalendars, routinePlace, withEventLogs } from '../../windows/src/lib/routineEvents.js';
import { nearestEventColor } from '../../windows/src/lib/planning.js';
import { isDay } from './days.js';
import { projectOf, routinePairs, routineSources, sourceKey } from './routinesources.js';

const CALENDAR_API = 'https://www.googleapis.com/calendar/v3/';
/** How far ahead planned routines (Google events) are read. */
const AHEAD_DAYS = 62;

const NOTION_API = 'https://api.notion.com/v1/';
const enc = encodeURIComponent;
const p2 = (n) => String(n).padStart(2, '0');
const ymdOf = (d) => `${d.getFullYear()}-${p2(d.getMonth() + 1)}-${p2(d.getDate())}`;
const round2 = (n) => Math.round(n * 100) / 100;
const MAX_PAGES = 5;

/** A Date whose local fields are the person's wall time now (the shared rules use local dates). */
export function wallNow(ms, tz) {
  const f = new Intl.DateTimeFormat('en-GB', { timeZone: tz || 'UTC', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' });
  const o = Object.fromEntries(f.formatToParts(new Date(ms)).map((x) => [x.type, x.value]));
  return new Date(+o.year, +o.month - 1, +o.day, +o.hour % 24, +o.minute);
}

/** "+01:00": the offset of [tz] at [time] ("HH:MM", default noon) on [day] ("YYYY-MM-DD"). */
export function offsetOn(day, tz, time = '12:00') {
  const [y, m, d] = day.split('-').map(Number);
  const [h, mi] = time.split(':').map(Number);
  const wall = Date.UTC(y, m - 1, d, h, mi);
  const minutesAt = (ms) => {
    const w = wallNow(ms, tz);
    return Math.round((Date.UTC(w.getFullYear(), w.getMonth(), w.getDate(), w.getHours(), w.getMinutes()) - ms) / 60000);
  };
  // The first answer is for the wall time read as UTC; the second for (nearly) the moment itself.
  const off = minutesAt(wall - minutesAt(wall) * 60000);
  const a = Math.abs(off);
  return `${off < 0 ? '-' : '+'}${p2(Math.floor(a / 60))}:${p2(a % 60)}`;
}

/**
 * Everything a routines tool needs: the setup, the routines of every pair of databases (each with
 * its pair and its project) and the recent log. [c] is the shared `routines` setting: the
 * categories' calendars, colours and lengths.
 */
async function load(ctx, ToolError, { logs = true } = {}) {
  const settings = await ctx.settings();
  const sources = routineSources(settings);
  const pairs = routinePairs(sources);
  if (!pairs.length) throw new ToolError("Routines aren't set up in Planner yet (Settings › a project › Routines).");
  const c = settings.routines && typeof settings.routines === 'object' ? settings.routines : {};
  const tz = await ctx.timeZone();
  const now = wallNow(ctx.now, tz);
  const from = new Date(now.getFullYear(), now.getMonth(), now.getDate() - LOG_DAYS);
  const projects = Array.isArray(settings.projects) ? settings.projects : [];
  // A pair Notion doesn't give leaves the others usable; said in `problems`.
  const problems = [];
  const failures = [];
  const loaded = (
    await Promise.all(
      pairs.map((pair) =>
        loadPair(ctx, pair, from, logs).catch((error) => {
          if (!(error instanceof ToolError)) throw error;
          failures.push(error);
          const names = [...new Set(sources.filter((x) => sourceKey(x.source) === pair.key).map((x) => x.project && x.project.name).filter(Boolean))];
          problems.push(`The routines${names.length ? ` of ${names.join(', ')}` : ''} could not be read: ${error.message}`);
          return null;
        }),
      ),
    )
  ).filter(Boolean);
  if (!loaded.length) throw failures[0];
  const list = [];
  for (const { pair, dbV, pages } of loaded) {
    for (const page of pages) {
      const r = routineFromPage(page, dbV, (ms) => ymdOf(wallNow(ms, tz)));
      if (!r.name) continue;
      // A routine no source of its databases takes (another category) is left out, as in the apps.
      const project = projectOf(sources, pair.key, r.category);
      if (project) list.push({ ...r, pair: pair.key, project });
    }
  }
  // The routines' calendars: the categories' and the Projecttijd calendar of every project that holds routines.
  const owners = projects.filter((p) => sources.some((x) => x.project === p) || (Array.isArray(p.routineCats) && p.routineCats.length));
  const calendars = new Set([...routineCalendars(c, projects), ...owners.map((p) => p.slotCal).filter(Boolean)]);
  const events = logs ? await routineEvents(ctx, calendars, tz, from, new Date(now.getFullYear(), now.getMonth(), now.getDate() + AHEAD_DAYS), { ToolError, problems }) : [];
  return {
    c,
    projects,
    pairs: new Map(loaded.map((x) => [x.pair.key, x])),
    tz,
    now,
    weekStart: settings.weekStart ?? 1,
    // The user's order of the routines (Instellingen › Routines › Volgorde).
    order: { routineOrder: settings.routineOrder, routineCatOrder: settings.routineCatOrder },
    list,
    problems,
    // Planned moments are Google events in the routines' calendars (as in the apps).
    logs: withEventLogs(loaded.flatMap((x) => x.logPages.map((p) => logFromPage(p, x.logV))).filter(Boolean), events),
  };
}

/** One pair of databases: its Notion calls, its column names, its routine pages and its recent log. */
async function loadPair(ctx, pair, from, logs) {
  const token = await ctx.serviceToken('notion', pair.acct || '0');
  const notion = (path, init = {}) => ctx.call('notion', NOTION_API + path, { token, ...init });
  const [db, log] = await Promise.all([notion(`databases/${enc(pair.db)}`), notion(`databases/${enc(pair.log)}`)]);
  const dbV = detectVocab('routines', Object.keys(db.properties || {}));
  const logV = detectVocab('log', Object.keys(log.properties || {}), dbV);
  const queryAll = async (id, body, max = MAX_PAGES) => {
    const out = [];
    let cursor;
    for (let i = 0; i < max; i += 1) {
      const data = await notion(`databases/${enc(id)}/query`, { method: 'POST', body: { page_size: 100, ...body, ...(cursor ? { start_cursor: cursor } : {}) } });
      out.push(...(data.results || []));
      if (!data.has_more) break;
      cursor = data.next_cursor;
    }
    return out.filter((p) => !p.archived && !p.in_trash);
  };
  const [pages, logPages] = await Promise.all([queryAll(pair.db, {}), logs ? queryAll(pair.log, logQuery(ymdOf(from), logV), LOG_PAGES) : []]);
  return { pair, notion, dbV, logV, v: { db: dbV, log: logV }, pages, logPages };
}

/**
 * Where and how [r] is planned (lib/routineEvents.js routinePlace): in its own project's Projecttijd
 * calendar and colour (the project whose routine databases hold it), as the phone's
 * RoutineEvents.place; without one, by its category.
 */
export function placeOf(r, c, projects) {
  const own = r.project && r.project.id ? [{ ...r.project, routineCats: [r.category || ''] }] : projects;
  return routinePlace(r, c, own);
}

/** A Google event as the apps read it (lib/google.js), with dates in the person's wall time. */
export function eventIn(item, calId, tz) {
  const allDay = !!(item.start && item.start.date);
  const at = (x) => {
    if (x.date) {
      const [y, m, d] = x.date.split('-').map(Number);
      return new Date(y, m - 1, d);
    }
    return wallNow(Date.parse(x.dateTime), tz);
  };
  const priv = (item.extendedProperties && item.extendedProperties.private) || {};
  return {
    calId,
    id: item.id,
    status: item.status,
    allDay,
    start: at(item.start || {}),
    end: at(item.end || {}),
    transparency: item.transparency || 'opaque',
    recurringEventId: item.recurringEventId || null,
    routineId: priv.plannerRoutine || null,
    routineAt: priv.plannerRoutineAt || null,
  };
}

/** The routines' events between [from] and [to] (wall dates) in the calendars [calendars]. */
async function routineEvents(ctx, calendars, tz, from, to, { ToolError, problems }) {
  const ids = [...calendars];
  if (!ids.length || !ctx.calendars) return [];
  const known = await ctx.calendars();
  const iso = (d) => `${ymdOf(d)}T00:00:00${offsetOn(ymdOf(d), tz, '00:00')}`;
  const query = new URLSearchParams({ singleEvents: 'true', timeMin: iso(from), timeMax: iso(to), maxResults: '2500' });
  const lists = await Promise.all(
    ids.map(async (id) => {
      const cal = known.get(id);
      if (!cal) return [];
      const items = [];
      let page = '';
      try {
        do {
          const data = await ctx.call('google', `${CALENDAR_API}calendars/${enc(id)}/events?${query}${page && `&pageToken=${enc(page)}`}`, { token: await cal.account.token() });
          items.push(...(data.items || []));
          page = data.nextPageToken || '';
        } while (page);
      } catch (error) {
        if (!(error instanceof ToolError)) throw error;
        problems.push(`The routines planned in a calendar could not be read: ${error.message}`);
        return [];
      }
      return items.filter((e) => e.status !== 'cancelled').map((e) => eventIn(e, id, tz)).filter((e) => e.routineId);
    }),
  );
  return lists.flat();
}

/** A call to the calendar [calId] (of any of the person's Google accounts). */
async function googleCal(ctx, ToolError, calId, path, init = {}) {
  const cal = (await ctx.calendars()).get(calId);
  if (!cal) throw new ToolError(`The calendar ${calId} of this routine isn't in the connected Google accounts (any more). Choose another one in Planner (Settings).`);
  return ctx.call('google', `${CALENDAR_API}calendars/${enc(calId)}/${path}`, { token: await cal.account.token(), ...init });
}

const nextDay = (day) => {
  const [y, m, d] = day.split('-').map(Number);
  return ymdOf(new Date(y, m - 1, d + 1));
};

/** The Google body of a planned moment of [r] (lib/routineEvents.js momentEvent, with the person's zone). */
export function momentBody(r, place, day, time, tz) {
  const body = {
    summary: r.name,
    transparency: place.free ? 'transparent' : 'opaque',
    // The routine reminds itself (Herinneren): no calendar reminders on top.
    reminders: { useDefault: false, overrides: [] },
    extendedProperties: { private: { plannerRoutine: r.id.replace(/-/g, '').toLowerCase() } },
    ...(place.color ? { colorId: nearestEventColor(place.color) } : {}),
  };
  if (!time) return { ...body, start: { date: day }, end: { date: nextDay(day) } };
  const start = `${day}T${time}:00${offsetOn(day, tz, time)}`;
  return { ...body, start: { dateTime: start, timeZone: tz }, end: { dateTime: new Date(Date.parse(start) + place.minutes * 60000).toISOString(), timeZone: tz } };
}

/** A routine of [d] by id or (case-insensitive) name. */
function findRoutine({ list, problems }, key, ToolError) {
  const text = String(key ?? '').trim();
  const plain = text.replace(/-/g, '');
  const found = list.find((r) => r.id.replace(/-/g, '') === plain) || list.find((r) => r.name.toLowerCase() === text.toLowerCase());
  if (!found) throw new ToolError(`There is no routine "${text}". list_routines shows them.${problems.map((p) => ` ${p}`).join('')}`);
  return found;
}

function supplyOut(r) {
  if (!r.supply) return null;
  const s = r.supply;
  return { left: s.stock, unit: s.unit || '', per_use: s.per, pack: s.pack ?? null, days_left: daysLeft(r), low: supplyLow(r) };
}

function routineOut(r, d) {
  const out = {
    routine_id: r.id,
    name: r.name,
    // The project whose routine databases hold it (null: no project yet).
    project: r.project && r.project.id ? r.project.name || null : null,
    project_id: r.project && r.project.id ? r.project.id : null,
    category: r.category || null,
    paused: !!r.paused,
    repeat: r.repeat,
    ...(r.repeat === 'count' ? { count: r.count, period: r.period } : { times: r.times }),
    ...(r.repeat === 'days' ? { days: r.days } : {}),
    ...(r.repeat === 'every' ? { every_days: r.every } : {}),
    planned_now: plannedNow(r, d.logs, d.now, d.weekStart),
    streak: streak(r, d.logs, d.now, d.weekStart),
    rate_30_days: rate(r, d.logs, d.now, 30, d.weekStart),
  };
  if (r.repeat === 'count') {
    const p = countProgress(r, d.now, d.logs, d.weekStart);
    out.progress = { done: p.done, target: p.target, from: p.from, until: p.to };
  } else {
    out.today = momentStates(r, d.now, d.logs, d.now).map((m) => ({ time: m.time, state: m.state }));
  }
  const supply = supplyOut(r);
  if (supply) out.supply = supply;
  return out;
}

/** Writes one log change as the apps do ([before] null: a new page, [after] null: gone), then the stock. */
async function writeLog(d, r, before0, after0) {
  const pair = d.pairs.get(r.pair);
  // A planned moment held by a Google event is no Notion page: ticking it off makes a new page.
  const before = isEventLog(before0) ? null : before0;
  const after = after0 && isEventLog(after0) ? (({ id: _id, event: _ev, ...rest }) => rest)(after0) : after0;
  if (!before && !after) return { id: null, left: r.supply ? r.supply.stock : null };
  let id = before ? before.id : null;
  if (before && after) await pair.notion(`pages/${enc(id)}`, { method: 'PATCH', body: { properties: logProps(r, after, offsetOn(after.day, d.tz), pair.v.log) } });
  else if (after) id = (await pair.notion('pages', { method: 'POST', body: { parent: { database_id: pair.pair.log }, properties: logProps(r, after, offsetOn(after.day, d.tz), pair.v.log) } })).id;
  else await pair.notion(`pages/${enc(id)}`, { method: 'PATCH', body: { archived: true } });
  const delta = stockDelta(r, before, after, ymdOf(d.now));
  if (delta) {
    const left = round2(r.supply.stock + delta);
    // The log is written: an error here would read as "not ticked off", and trying again counts it twice.
    try {
      await writeStock(d, r, left);
      return { id, left };
    } catch {
      return { id, left: r.supply.stock, note: 'This was saved, but the supply could not be updated: correct it in Planner.' };
    }
  }
  return { id, left: r.supply ? r.supply.stock : null };
}

const writeStock = (d, r, stock) => {
  const pair = d.pairs.get(r.pair);
  return pair.notion(`pages/${enc(r.id)}`, { method: 'PATCH', body: { properties: { [pair.v.db.props.stock]: { number: stock } } } });
};

export function routineTools({ ToolError }) {
  async function listRoutines(args, ctx) {
    const d = await load(ctx, ToolError);
    const cat = args.category ? String(args.category).toLowerCase() : null;
    const project = args.project ? String(args.project).trim().toLowerCase() : null;
    const list = d.list
      .filter((r) => args.include_paused || !r.paused)
      .filter((r) => !cat || (r.category || '').toLowerCase() === cat)
      .filter((r) => !project || (r.project && (r.project.id === args.project || (r.project.name || '').toLowerCase() === project)))
      .sort(routineRank(d.order));
    return { today: ymdOf(d.now), routines: list.map((r) => routineOut(r, d)), ...(d.problems.length ? { problems: d.problems } : {}) };
  }

  async function markRoutine(args, ctx) {
    const d = await load(ctx, ToolError);
    const r = findRoutine(d, args.routine, ToolError);
    const state = args.state || 'done';
    const id0 = r.id.replace(/-/g, '');
    const today = ymdOf(d.now);
    const amount = args.amount ?? 1;
    if (!Number.isInteger(amount) || amount < 1 || amount > 100) throw new ToolError('amount must be a whole number from 1 to 100.');
    if (amount > 1 && r.repeat !== 'count') throw new ToolError(`amount is only for a counted routine; mark the moments of "${r.name}" one after another.`);
    let before = null;
    let after = null;
    // The planned moment this counts for, as in the apps: it is no longer planned.
    let planned = null;
    let more = null;
    if (r.repeat === 'count') {
      if (state === 'skipped') throw new ToolError(`"${r.name}" counts how often per ${r.period}: it can only go up (done) or down (open).`);
      before = dayEntry(r, d.now, d.logs);
      if (state === 'done') planned = countedMoment(r, null, d.logs, d.now)?.log || null;
      if (planned && r.period !== 'day') {
        before = isEventLog(planned) ? null : planned;
        after = { ...planned, state: 'done', count: amount };
      } else if (state === 'done') after = before ? { ...before, count: before.count + amount } : { routine: id0, day: today, time: null, state: 'done', count: amount };
      else {
        // A ticked planned moment is a page of its own. What Health Connect counted stays; more on its page can go.
        const pages = [before, ...d.logs.filter((l) => String(l.routine).replace(/-/g, '') === id0 && l.day === today && l.state === 'done')].filter(Boolean);
        before = pages.find((l) => canDeleteLog(l) || l.count - amount >= l.hc.length) || pages[0] || null;
        if (!before || before.count < 1) throw new ToolError(`Nothing of "${r.name}" is counted today.`);
        after = before.count > amount ? { ...before, count: before.count - amount } : null;
        // Another planned moment of today is a page of its own.
        if (before.count < amount && countProgress({ ...r, period: 'day' }, d.now, d.logs).done > before.count) more = `Only ${before.count} was taken back: today's others were counted separately. Ask again for the rest.`;
      }
    } else {
      const states = momentStates(r, d.now, d.logs, d.now);
      if (!states.length) throw new ToolError(`"${r.name}" isn't due today.${d.problems.map((p) => ` ${p}`).join('')}`);
      const m = args.time ? states.find((s) => s.time === args.time) : state === 'open' ? [...states].reverse().find((s) => s.state === 'done' || s.state === 'skipped') : nextMoment(states, d.now);
      if (!m) throw new ToolError(args.time ? `"${r.name}" has no moment at ${args.time} today.` : `Every moment of "${r.name}" today is already ${state === 'open' ? 'open' : 'done or skipped'}.`);
      before = m.log || null;
      if (state === 'open') {
        if (!before || (before.state !== 'done' && before.state !== 'skipped')) throw new ToolError(`That moment of "${r.name}" is already open.`);
        // The page goes, as in the apps; a planned moment's event stays.
        after = null;
      } else {
        if (before && before.state === state) throw new ToolError(`That moment of "${r.name}" is already ${state}.`);
        after = { ...(before || { routine: id0, day: today, time: m.time, count: 1 }), state };
      }
    }
    // The apps never take back what Health Connect ticked off either.
    if (state !== 'done' && before && !canDeleteLog(before) && !(after && after.state === 'done' && after.count >= before.hc.length)) throw new ToolError(`Health Connect ticked off "${r.name}": that can't be taken back here.`);
    const { id, left, note: stockNote } = await writeLog(d, r, before, after);
    let note = [stockNote, more].filter(Boolean).join(' ');
    if (planned && r.period === 'day') {
      try {
        if (planned.event) await googleCal(ctx, ToolError, planned.event.calId, `events/${enc(planned.event.id)}`, { method: 'DELETE' });
        else await writeLog(d, r, planned, null);
      } catch {
        note = [note, 'It is counted, but its planned moment is still in the calendar.'].filter(Boolean).join(' ');
        planned = null;
      }
    }
    const logs = [...(after ? [{ ...after, id }] : []), ...d.logs.filter((l) => (!before || l.id !== before.id) && (!planned || l.id !== planned.id))];
    const out = routineOut(r.supply ? { ...r, supply: { ...r.supply, stock: left } } : r, { ...d, logs });
    return { changed: true, state, routine: out, ...(note ? { note } : {}), ...(d.problems.length ? { problems: d.problems } : {}) };
  }

  async function planRoutine(args, ctx) {
    const d = await load(ctx, ToolError);
    const r = findRoutine(d, args.routine, ToolError);
    const day = String(args.date || '').trim();
    if (!isDay(day)) throw new ToolError(`date must be a day (YYYY-MM-DD), not "${day}".`);
    const time = args.time ? String(args.time).trim() : null;
    if (time && !/^([01]\d|2[0-3]):[0-5]\d$/.test(time)) throw new ToolError(`time must be HH:MM, not "${time}".`);
    const id0 = r.id.replace(/-/g, '');
    if (args.remove) {
      const entry = d.logs.find((l) => l.routine === id0 && l.state === 'planned' && l.day === day && (!time || l.time === time));
      if (!entry) throw new ToolError(`"${r.name}" isn't planned on ${day}${time ? ` at ${time}` : ''}.${d.problems.map((p) => ` ${p}`).join('')}`);
      if (entry.event) await googleCal(ctx, ToolError, entry.event.calId, `events/${enc(entry.event.id)}`, { method: 'DELETE' });
      else await writeLog(d, r, entry, null);
      return { removed: true, routine_id: r.id, date: day, time: entry.time };
    }
    const place = placeOf(r, d.c, d.projects);
    if (!place.cal) throw new ToolError(`There is no calendar for "${r.name}" yet. Choose one for its project or category in Planner (Settings).`);
    const created = await googleCal(ctx, ToolError, place.cal, 'events', { method: 'POST', body: momentBody(r, place, day, time, d.tz) });
    return { planned: true, calendar_id: place.cal, event_id: created.id, routine_id: r.id, date: day, time, minutes: time ? place.minutes : null };
  }

  async function restockRoutine(args, ctx) {
    const d = await load(ctx, ToolError, { logs: false });
    const r = findRoutine(d, args.routine, ToolError);
    if (!r.supply) throw new ToolError(`"${r.name}" doesn't track a supply. Set one in Planner (Bewerken › Voorraad).`);
    const amount = args.amount == null ? r.supply.pack : Number(args.amount);
    if (args.amount == null && !r.supply.pack) throw new ToolError(`"${r.name}" has no pack size: give amount.`);
    const next = restocked(r, amount);
    if (next == null) throw new ToolError('amount must be more than 0.');
    await writeStock(d, r, next);
    return { restocked: true, routine_id: r.id, added: amount, before: r.supply.stock, left: next, unit: r.supply.unit || '' };
  }

  async function routineHistory(args, ctx) {
    const d = await load(ctx, ToolError);
    const r = findRoutine(d, args.routine, ToolError);
    const days = Math.min(Math.max(Number(args.days) || 30, 1), LOG_DAYS);
    const from = ymdOf(new Date(d.now.getFullYear(), d.now.getMonth(), d.now.getDate() - days + 1));
    const id0 = r.id.replace(/-/g, '');
    const entries = d.logs
      .filter((l) => l.routine === id0 && l.day >= from)
      .sort((a, b) => b.day.localeCompare(a.day) || (b.time || '').localeCompare(a.time || ''))
      .map((l) => ({ entry_id: l.id, date: l.day, time: l.time, state: l.state, count: l.count, ...(l.created && !l.hc ? { checked_off_at: l.created } : {}), ...(l.hc ? { by: 'Health Connect' } : {}) }));
    return { routine: routineOut(r, d), from, entries, ...(d.problems.length ? { problems: d.problems } : {}) };
  }

  const ROUTINE = { type: 'string', description: 'A routine_id or routine name from list_routines.' };
  return [
    {
      name: 'list_routines',
      title: 'List routines',
      description: "Planner's routines (medication, habits, chores) of every project, each with its project, today's moments and their state (open, done, skipped, planned, missed), progress of the \"X times per day/week/month\" ones, whether each is planned in its current period, streak, 30-day rate and supply (stock left, days left, low).",
      inputSchema: {
        type: 'object',
        properties: {
          category: { type: 'string', description: 'Only routines in this category.' },
          project: { type: 'string', description: 'Only routines of this project (a project_id or name from list_projects).' },
          include_paused: { type: 'boolean', description: 'Also paused routines.' },
        },
        additionalProperties: false,
      },
      annotations: { readOnlyHint: true },
      run: listRoutines,
    },
    {
      name: 'mark_routine',
      title: 'Mark routine',
      description: "Ticks off a routine as Planner does: done (the next open moment of today, or one more for a counted routine), skipped, or open again (undoes the last done/skipped moment, or one less for a counted routine). Uses up or gives back supply like the apps.",
      inputSchema: {
        type: 'object',
        properties: {
          routine: ROUTINE,
          state: { type: 'string', enum: ['done', 'skipped', 'open'], description: 'Default: done.' },
          amount: { type: 'integer', minimum: 1, maximum: 100, description: 'A counted routine only: how many to add (done) or take off (open), default 1. For several, use this in one call: calls at the same moment count as one.' },
          time: { type: 'string', description: "Today's moment (HH:MM) to change; default: the next one." },
        },
        required: ['routine'],
        additionalProperties: false,
      },
      annotations: { readOnlyHint: false, destructiveHint: true, idempotentHint: false },
      run: markRoutine,
    },
    {
      name: 'plan_routine',
      title: 'Plan routine',
      description: 'Plans a routine on a day (and time) as an event in the Google Calendar of its category, as dragging it there in Planner does; or with remove, takes a planned moment out again.',
      inputSchema: {
        type: 'object',
        properties: {
          routine: ROUTINE,
          date: { type: 'string', description: 'The day (YYYY-MM-DD).' },
          time: { type: 'string', description: 'HH:MM in the person\'s time zone; none: the whole day.' },
          remove: { type: 'boolean', description: 'Take the planned moment on that day (and time) out instead.' },
        },
        required: ['routine', 'date'],
        additionalProperties: false,
      },
      annotations: { readOnlyHint: false, destructiveHint: true, idempotentHint: false },
      run: planRoutine,
    },
    {
      name: 'restock_routine',
      title: 'Restock routine',
      description: "Adds to a routine's supply: one pack (its pack size, as Aangevuld in Planner) or a specific amount.",
      inputSchema: {
        type: 'object',
        properties: {
          routine: ROUTINE,
          amount: { type: 'number', description: 'How much to add (decimals allowed); default: one pack.' },
        },
        required: ['routine'],
        additionalProperties: false,
      },
      annotations: { readOnlyHint: false, destructiveHint: false, idempotentHint: false },
      run: restockRoutine,
    },
    {
      name: 'routine_history',
      title: 'Routine history',
      description: "A routine's log (done, skipped, planned) of the last days, newest first, with its streak and rate.",
      inputSchema: {
        type: 'object',
        properties: {
          routine: ROUTINE,
          days: { type: 'number', description: `How many days back (1-${LOG_DAYS}); default 30.` },
        },
        required: ['routine'],
        additionalProperties: false,
      },
      annotations: { readOnlyHint: true },
      run: routineHistory,
    },
  ];
}
