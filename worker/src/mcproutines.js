// The routines tools of Planner's MCP server (mcptools.js): the same Notion routines and log
// databases as the apps (settings key `routines`: {acct, db, log}), read and written with the
// apps' own rules (windows/src/lib/routines.js) and the column names of each database's language
// (lib/routineNames.js). See docs/mcp.md, "Routines".

import {
  LOG_DAYS,
  countProgress,
  dayEntry,
  daysLeft,
  logFromPage,
  logProps,
  logQuery,
  momentMinutes,
  momentStates,
  nextMoment,
  planToUseUp,
  plannedNow,
  rate,
  restocked,
  routineFromPage,
  routineProject,
  routineRank,
  stockDelta,
  streak,
  supplyLow,
} from '../../windows/src/lib/routines.js';
import { detectVocab } from '../../windows/src/lib/routineNames.js';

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

/** "+01:00": the offset of [tz] at noon on [day] ("YYYY-MM-DD"). */
export function offsetOn(day, tz) {
  const [y, m, d] = day.split('-').map(Number);
  const at = Date.UTC(y, m - 1, d, 12);
  const w = wallNow(at, tz);
  const off = Math.round((Date.UTC(w.getFullYear(), w.getMonth(), w.getDate(), w.getHours(), w.getMinutes()) - at) / 60000);
  const a = Math.abs(off);
  return `${off < 0 ? '-' : '+'}${p2(Math.floor(a / 60))}:${p2(a % 60)}`;
}

/** Everything a routines tool needs: the setup, the names, the routines and the recent log. */
async function load(ctx, ToolError, { logs = true } = {}) {
  const settings = await ctx.settings();
  const c = settings.routines;
  if (!c || !c.db || !c.log) throw new ToolError("Routines aren't set up in Planner yet (Settings › Connections › Notion, Routines).");
  const token = await ctx.serviceToken('notion', c.acct || '0');
  const notion = (path, init = {}) => ctx.call('notion', NOTION_API + path, { token, ...init });
  const [db, log] = await Promise.all([notion(`databases/${enc(c.db)}`), notion(`databases/${enc(c.log)}`)]);
  const dbV = detectVocab('routines', Object.keys(db.properties || {}));
  const logV = detectVocab('log', Object.keys(log.properties || {}), dbV);
  const queryAll = async (id, body) => {
    const out = [];
    let cursor;
    for (let i = 0; i < MAX_PAGES; i += 1) {
      const data = await notion(`databases/${enc(id)}/query`, { method: 'POST', body: { page_size: 100, ...body, ...(cursor ? { start_cursor: cursor } : {}) } });
      out.push(...(data.results || []));
      if (!data.has_more) break;
      cursor = data.next_cursor;
    }
    return out.filter((p) => !p.archived && !p.in_trash);
  };
  const tz = await ctx.timeZone();
  const now = wallNow(ctx.now, tz);
  const from = new Date(now.getFullYear(), now.getMonth(), now.getDate() - LOG_DAYS);
  const [pages, logPages] = await Promise.all([queryAll(c.db, {}), logs ? queryAll(c.log, logQuery(ymdOf(from), logV)) : []]);
  const projects = Array.isArray(settings.projects) ? settings.projects.filter((p) => p && typeof p.id === 'string') : [];
  return {
    c,
    notion,
    tz,
    now,
    projects,
    weekStart: settings.weekStart ?? 1,
    // The user's order of the routines: project order, then each project's Volgorde.
    order: { routineOrder: settings.routineOrder, projects },
    v: { db: dbV, log: logV },
    list: pages.map((p) => routineFromPage(p, dbV)).filter((r) => r.name),
    // Planned moments are log pages Ingepland (docs/redesign/step3.md section 1): the log is all there is.
    logs: logPages.map((p) => logFromPage(p, logV)).filter(Boolean),
  };
}

const lower = (s) => String(s || '').trim().toLowerCase();
const hm = (d) => `${p2(d.getHours())}:${p2(d.getMinutes())}`;

/** The moment [day] ("YYYY-MM-DD") at [time] ("HH:MM") in [tz], also on a night summer time changes. */
export function zonedMoment(day, time, tz) {
  const guess = Date.parse(`${day}T${time}:00${offsetOn(day, tz)}`);
  const w = wallNow(guess, tz);
  return guess - (Date.UTC(w.getFullYear(), w.getMonth(), w.getDate(), w.getHours(), w.getMinutes()) - Date.parse(`${day}T${time}:00Z`));
}

/** A moment as ISO text with the zone's offset, seconds kept (lib/dates.js offsetISO). */
export function isoIn(ms, tz) {
  const w = wallNow(ms, tz);
  const off = Math.round((Date.UTC(w.getFullYear(), w.getMonth(), w.getDate(), w.getHours(), w.getMinutes()) - Math.floor(ms / 60000) * 60000) / 60000);
  const a = Math.abs(off);
  return `${ymdOf(w)}T${p2(w.getHours())}:${p2(w.getMinutes())}:00${off < 0 ? '-' : '+'}${p2(Math.floor(a / 60))}:${p2(a % 60)}`;
}

/** A routine by id or (case-insensitive) name. */
function findRoutine(list, key, ToolError) {
  const text = String(key ?? '').trim();
  const plain = text.replace(/-/g, '');
  const found = list.find((r) => r.id.replace(/-/g, '') === plain) || list.find((r) => r.name.toLowerCase() === text.toLowerCase());
  if (!found) throw new ToolError(`There is no routine "${text}". list_routines shows them.`);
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
    project: routineProject(r, d.projects)?.name || r.project || null,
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

/**
 * A log page's properties (lib/routines.js logProps) with its times in the person's zone [tz]: the
 * shared rule writes a planned moment's end in the process's own zone (UTC on the server).
 */
export function logPropsIn(r, entry, tz, v) {
  const props = logProps(r, entry, offsetOn(entry.day, tz), v);
  if (!entry.time) return props;
  const start = zonedMoment(entry.day, entry.time, tz);
  const date = props[v.log.moment].date;
  props[v.log.moment] = { date: { start: isoIn(start, tz), ...(date.end ? { end: isoIn(start + entry.minutes * 60000, tz) } : {}) } };
  return props;
}

/** Writes one log change as the apps do ([before] null: a new page, [after] null: archived), then the stock. */
async function writeLog(d, r, before, after) {
  if (!before && !after) return { id: null, left: r.supply ? r.supply.stock : null };
  let id = before ? before.id : null;
  if (before && after) await d.notion(`pages/${enc(id)}`, { method: 'PATCH', body: { properties: logPropsIn(r, after, d.tz, d.v.log) } });
  else if (after) id = (await d.notion('pages', { method: 'POST', body: { parent: { database_id: d.c.log }, properties: logPropsIn(r, after, d.tz, d.v.log) } })).id;
  else await d.notion(`pages/${enc(id)}`, { method: 'PATCH', body: { archived: true } });
  const delta = stockDelta(r, before, after, ymdOf(d.now));
  if (delta) {
    const left = round2(r.supply.stock + delta);
    await writeStock(d, r, left);
    return { id, left };
  }
  return { id, left: r.supply ? r.supply.stock : null };
}

const writeStock = (d, r, stock) => d.notion(`pages/${enc(r.id)}`, { method: 'PATCH', body: { properties: { [d.v.db.props.stock]: { number: stock } } } });

export function routineTools({ ToolError }) {
  async function listRoutines(args, ctx) {
    const d = await load(ctx, ToolError);
    let only = null;
    if (args.project != null && String(args.project).trim()) {
      const key = String(args.project).trim();
      only = d.projects.find((p) => p.id === key) || d.projects.find((p) => lower(p.name) === lower(key));
      if (!only) throw new ToolError(`There is no project "${key}". list_projects shows them.`);
    }
    const list = d.list
      .filter((r) => args.include_paused || !r.paused)
      .filter((r) => !only || routineProject(r, d.projects) === only)
      .sort(routineRank(d.order));
    return { today: ymdOf(d.now), routines: list.map((r) => routineOut(r, d)) };
  }

  async function markRoutine(args, ctx) {
    const d = await load(ctx, ToolError);
    const r = findRoutine(d.list, args.routine, ToolError);
    const state = args.state || 'done';
    const id0 = r.id.replace(/-/g, '');
    const today = ymdOf(d.now);
    let before = null;
    let after = null;
    // Gedaan uses up the period's plan (lib/routines.js planToUseUp): its Ingepland page becomes Gedaan, dated now.
    const plan = state === 'done' && !args.time ? planToUseUp(r, d.logs, d.now, d.weekStart) : null;
    if (plan) {
      before = plan;
      after = { ...plan, state: 'done', day: today, time: hm(d.now), count: 1, minutes: null };
    } else if (r.repeat === 'count') {
      if (state === 'skipped') throw new ToolError(`"${r.name}" counts how often per ${r.period}: it can only go up (done) or down (open).`);
      before = dayEntry(r, d.now, d.logs);
      if (state === 'done') after = before ? { ...before, count: before.count + 1 } : { routine: id0, day: today, time: null, state: 'done', count: 1 };
      else {
        if (!before || before.count < 1) throw new ToolError(`Nothing of "${r.name}" is counted today.`);
        after = before.count > 1 ? { ...before, count: before.count - 1 } : null;
      }
    } else {
      const states = momentStates(r, d.now, d.logs, d.now);
      if (!states.length) throw new ToolError(`"${r.name}" isn't due today.`);
      const m = args.time ? states.find((s) => s.time === args.time) : state === 'open' ? [...states].reverse().find((s) => s.state === 'done' || s.state === 'skipped') : nextMoment(states);
      if (!m) throw new ToolError(args.time ? `"${r.name}" has no moment at ${args.time} today.` : `Every moment of "${r.name}" today is already ${state === 'open' ? 'open' : 'done or skipped'}.`);
      before = m.log || null;
      if (state === 'open') {
        if (!before || (before.state !== 'done' && before.state !== 'skipped')) throw new ToolError(`That moment of "${r.name}" is already open.`);
        // The page goes; one at a time of its own (it was planned there) goes back to Ingepland.
        after = before.time && !r.times.includes(before.time) ? { ...before, state: 'planned' } : null;
      } else {
        if (before && before.state === state) throw new ToolError(`That moment of "${r.name}" is already ${state}.`);
        after = { ...(before || { routine: id0, day: today, time: m.time, count: 1 }), state };
      }
    }
    const { id, left } = await writeLog(d, r, before, after);
    const logs = [...(after ? [{ ...after, id }] : []), ...d.logs.filter((l) => !before || l.id !== before.id)];
    const out = routineOut(r.supply ? { ...r, supply: { ...r.supply, stock: left } } : r, { ...d, logs });
    return { changed: true, state, routine: out };
  }

  async function planRoutine(args, ctx) {
    const d = await load(ctx, ToolError);
    const r = findRoutine(d.list, args.routine, ToolError);
    const day = String(args.date || '').trim();
    if (!/^\d{4}-\d{2}-\d{2}$/.test(day)) throw new ToolError(`date must be a day (YYYY-MM-DD), not "${day}".`);
    const time = args.time ? String(args.time).trim() : null;
    if (time && !/^([01]\d|2[0-3]):[0-5]\d$/.test(time)) throw new ToolError(`time must be HH:MM, not "${time}".`);
    const id0 = r.id.replace(/-/g, '');
    if (args.remove) {
      const entry = d.logs.find((l) => l.routine === id0 && l.state === 'planned' && l.day === day && (!time || l.time === time));
      if (!entry) throw new ToolError(`"${r.name}" isn't planned on ${day}${time ? ` at ${time}` : ''}.`);
      await writeLog(d, r, entry, null);
      return { removed: true, routine_id: r.id, entry_id: entry.id, date: day, time: entry.time };
    }
    // A new Ingepland log page, as Inplannen in the apps: the routine's own length, else its project's.
    const minutes = time ? momentMinutes(r, routineProject(r, d.projects)) : null;
    const page = { routine: id0, day, time, state: 'planned', count: 1, minutes };
    const { id } = await writeLog(d, r, null, page);
    const date = logPropsIn(r, page, d.tz, d.v.log)[d.v.log.log.moment].date;
    return { planned: true, routine_id: r.id, entry_id: id, date: day, time, minutes, start: date.start, end: date.end || null };
  }

  async function restockRoutine(args, ctx) {
    const d = await load(ctx, ToolError, { logs: false });
    const r = findRoutine(d.list, args.routine, ToolError);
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
    const r = findRoutine(d.list, args.routine, ToolError);
    const days = Math.min(Math.max(Number(args.days) || 30, 1), LOG_DAYS);
    const from = ymdOf(new Date(d.now.getFullYear(), d.now.getMonth(), d.now.getDate() - days + 1));
    const id0 = r.id.replace(/-/g, '');
    const entries = d.logs
      .filter((l) => l.routine === id0 && l.day >= from)
      .sort((a, b) => b.day.localeCompare(a.day) || (b.time || '').localeCompare(a.time || ''))
      .map((l) => ({ entry_id: l.id, date: l.day, time: l.time, state: l.state, count: l.count, ...(l.hc ? { by: 'Health Connect' } : {}) }));
    return { routine: routineOut(r, d), from, entries };
  }

  const ROUTINE = { type: 'string', description: 'A routine_id or routine name from list_routines.' };
  return [
    {
      name: 'list_routines',
      title: 'List routines',
      description: "Planner's routines (medication, habits, chores), in project order, each with its project, today's moments and their state (open, done, skipped, planned, missed), progress of the \"X times per day/week/month\" ones, whether each is planned in its current period, streak, 30-day rate and supply (stock left, days left, low).",
      inputSchema: {
        type: 'object',
        properties: {
          project: { type: 'string', description: 'Only routines of this project (a project_id or project name from list_projects).' },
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
      description: "Ticks off a routine as Planner does: done (uses up a planned moment of the current period first, which becomes done at the time of ticking off; else the next open moment of today, or one more for a counted routine), skipped (a planned moment becomes skipped), or open again (undoes the last done/skipped moment, or one less for a counted routine). Uses up or gives back supply like the apps.",
      inputSchema: {
        type: 'object',
        properties: {
          routine: ROUTINE,
          state: { type: 'string', enum: ['done', 'skipped', 'open'], description: 'Default: done.' },
          time: { type: 'string', description: "Today's moment (HH:MM) to change; default: the next one." },
        },
        required: ['routine'],
        additionalProperties: false,
      },
      annotations: { readOnlyHint: false, destructiveHint: false, idempotentHint: false },
      run: markRoutine,
    },
    {
      name: 'plan_routine',
      title: 'Plan routine',
      description: "Plans a routine on a day (and time) in Planner, as dragging it into Planner's calendar does: a log page with status Ingepland (planned) in the routine's Notion log, not a Google Calendar event, lasting the routine's own duration, else its project's. With remove, archives that planned moment.",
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
      annotations: { readOnlyHint: false, destructiveHint: false, idempotentHint: false },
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
