// The tools of Planner's MCP server (mcp.js): what Claude can read and do in Planner. They work
// with the same data as the apps, with the person's own sign-ins: the main Google account (from
// the MCP sign-in, mcpauth.js), the Notion, ClickUp and extra Google sign-ins the server keeps
// (tokens.js) and the synced settings and planning documents (sync.js). Nothing new is stored.
// The rules follow docs/planner-spec.md (task sources, the time database, rounding) and the
// Windows app's lib/ (notion.js, clickup.js, gtasks.js, timeTracking.js). See docs/mcp.md.

import { storageKey } from './sync.js';
import { serviceAccounts, serviceToken } from './tokens.js';
import { notifyTimer } from './push.js';
import { routineTools } from './mcproutines.js';
import { eventKind, eventProjectId, slotDescription, slotTransparency } from '../../windows/src/lib/planning.js';
import { newStyleFields, ownColor, styleFields, styleOf } from '../../windows/src/lib/eventStyle.js';

export const CALENDAR_API = 'https://www.googleapis.com/calendar/v3/';
export const TASKS_API = 'https://www.googleapis.com/tasks/v1/';
export const NOTION_API = 'https://api.notion.com/v1/';
export const CLICKUP_API = 'https://api.clickup.com/api/v2/';
export const NOTION_VERSION = '2022-06-28';
/** Calls to other services per tool call (Workers Free allows 50 per request). */
export const CALL_BUDGET = 45;
const MAX_CALENDARS = 15;
const MAX_TASKS = 300;
const MIN = 60000;
const DAY = 86400000;

/** A problem the person (or Claude) can act on: shown as the tool's answer. */
export class ToolError extends Error {}
/** The Google sign-in in the MCP token no longer works: Claude has to renew it (a 401). */
export class AuthError extends Error {}

const enc = encodeURIComponent;
const p2 = (n) => String(n).padStart(2, '0');
const plain = (rich) => (rich || []).map((r) => r.plain_text ?? r.text?.content ?? '').join('');
const isDay = (v) => typeof v === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(v);

// ---------------------------------------------------------------------------------------------
// Dates and time zones

/** {y, m, d, h, mi, s} of a moment in a time zone. */
export function zonedParts(ms, tz) {
  const f = new Intl.DateTimeFormat('en-GB', { timeZone: tz || 'UTC', year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23' });
  const o = Object.fromEntries(f.formatToParts(new Date(ms)).map((x) => [x.type, x.value]));
  return { y: +o.year, m: +o.month, d: +o.day, h: +o.hour % 24, mi: +o.minute, s: +o.second };
}

/** The moment of a wall-clock time in a time zone. */
export function zonedEpoch(y, m, d, h, mi, tz, s = 0) {
  const guess = Date.UTC(y, m - 1, d, h, mi, s);
  let t = guess;
  for (let i = 0; i < 2; i += 1) {
    const z = zonedParts(t, tz);
    t += guess - Date.UTC(z.y, z.m - 1, z.d, z.h, z.mi, z.s);
  }
  return t;
}

/** A moment as ISO text with the time zone's offset (2026-12-08T09:30:00+01:00). */
export function offsetIso(ms, tz) {
  const z = zonedParts(ms, tz);
  const off = Math.round((Date.UTC(z.y, z.m - 1, z.d, z.h, z.mi, z.s) - Math.floor(ms / 1000) * 1000) / MIN);
  const sign = off < 0 ? '-' : '+';
  const a = Math.abs(off);
  return `${z.y}-${p2(z.m)}-${p2(z.d)}T${p2(z.h)}:${p2(z.mi)}:${p2(z.s)}${sign}${p2(Math.floor(a / 60))}:${p2(a % 60)}`;
}

/**
 * A date or time from Claude as a moment: "2026-12-08" (that day's start), "2026-12-08T14:30"
 * (wall time in `tz`) or ISO with an offset or Z. Throws a ToolError for anything else.
 */
export function toMoment(value, tz, name = 'date') {
  const text = String(value ?? '').trim();
  const local = /^(\d{4})-(\d{2})-(\d{2})(?:[T ](\d{2}):(\d{2})(?::(\d{2}))?(?:\.\d+)?)?$/.exec(text);
  if (local) {
    const [, y, m, d, h = '0', mi = '0', s = '0'] = local;
    return zonedEpoch(+y, +m, +d, +h, +mi, tz, +s);
  }
  if (/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(:\d{2}(\.\d+)?)?(Z|[+-]\d{2}:?\d{2})$/i.test(text)) {
    const ms = Date.parse(text);
    if (Number.isFinite(ms)) return ms;
  }
  throw new ToolError(`${name} must be a date (YYYY-MM-DD) or a date and time (YYYY-MM-DDTHH:MM, optionally with an offset), not "${text}".`);
}

/** The day after a YYYY-MM-DD day. */
export const nextDay = (day) => new Date(Date.parse(`${day}T00:00:00Z`) + DAY).toISOString().slice(0, 10);

/** A stopped entry rounded like Time Tracker: start and end to the nearest step, at least one step long (timeTracking.js roundEntry). */
export function roundEntry(startMs, endMs, step) {
  const e = Math.max(endMs, startMs);
  if (!step) return { start: Math.floor(startMs / MIN) * MIN, end: Math.max(Math.floor(e / MIN) * MIN, Math.floor(startMs / MIN) * MIN) };
  const unit = step * MIN;
  const rs = Math.round(startMs / unit) * unit;
  let re = Math.round(e / unit) * unit;
  if (re - rs < unit) re = rs + unit;
  return { start: rs, end: re };
}

// ---------------------------------------------------------------------------------------------
// Calls to the services

/** The context of one tool call: who it is for, the budgeted `call` and a few cached lookups. */
export function makeContext({ env, sub, googleToken, fetchImpl = fetch, now = Date.now(), wait }) {
  let calls = 0;
  const cache = new Map();
  const once = (key, fn) => {
    if (!cache.has(key)) cache.set(key, fn());
    return cache.get(key);
  };
  const ctx = {
    env,
    sub,
    googleToken,
    now,
    fetchImpl,
    /** One call to a service; throws a ToolError with the service's own message when it fails. */
    async call(service, url, { method = 'GET', token, body, headers = {} } = {}) {
      calls += 1;
      if (calls > CALL_BUDGET) throw new ToolError('This asks too much at once. Ask for fewer calendars, a shorter period or one project.');
      const h = { Accept: 'application/json', ...headers };
      if (service === 'notion') Object.assign(h, { Authorization: `Bearer ${token}`, 'Notion-Version': NOTION_VERSION });
      else if (service === 'clickup') h.Authorization = token;
      else h.Authorization = `Bearer ${token}`;
      if (body !== undefined) h['Content-Type'] = 'application/json';
      const response = await fetchImpl(url, { method, headers: h, ...(body !== undefined ? { body: JSON.stringify(body) } : {}) });
      if (response.status === 204) return {};
      const data = await response.json().catch(() => ({}));
      if (response.ok) return data;
      if (response.status === 401 && service === 'google' && token === googleToken) throw new AuthError('google');
      const message = data?.error?.message || data?.message || data?.err || (typeof data?.error === 'string' ? data.error : '') || response.statusText || 'error';
      const names = { google: 'Google', notion: 'Notion', clickup: 'ClickUp' };
      throw new ToolError(`${names[service] || service} answered ${response.status}: ${String(message).slice(0, 300)}`);
    },
    google: (path, init = {}) => ctx.call('google', path.startsWith('https://') ? path : CALENDAR_API + path, { token: googleToken, ...init }),
    settings: () => once('settings', async () => ((env.SYNC && (await env.SYNC.get(storageKey(sub, 'settings'), 'json'))) || {}).data || {}),
    planning: () => once('planning', async () => ((env.SYNC && (await env.SYNC.get(storageKey(sub, 'planning'), 'json'))) || {}).data || {}),
    /** The token of a kept sign-in; a ToolError when that account isn't connected (any more). */
    serviceToken: (service, acct = '0') =>
      once(`tk:${service}:${acct}`, async () => {
        const token = await serviceToken(env, sub, service, acct || '0', fetchImpl, now, wait);
        if (!token) throw new ToolError(`${{ notion: 'Notion', clickup: 'ClickUp', google: 'This Google account' }[service] || service} isn't connected to Planner (any more). Connect it in Planner's settings.`);
        return token;
      }),
    /** The Google accounts: the main one first, then the extra ones: [{acct, label, token()}]. */
    googleAccounts: () =>
      once('gaccounts', async () => {
        const extra = env.SYNC && env.STATE_SECRET ? await serviceAccounts(env, sub, 'google') : [];
        return [{ acct: 'main', label: null, token: async () => googleToken }, ...extra.map((a) => ({ acct: a.acct, label: a.workspace_name, token: () => ctx.serviceToken('google', a.acct) }))];
      }),
    /** The person's time zone: their main calendar's. */
    timeZone: () =>
      once('tz', async () => {
        const primary = await ctx.google('users/me/calendarList/primary');
        return primary.timeZone || 'UTC';
      }),
    /** Every calendar of every Google account: Map id -> {entry, account}. A calendar belongs to the account that owns it, else to the first that lists it. */
    calendars: () =>
      once('calendars', async () => {
        const out = new Map();
        for (const account of await ctx.googleAccounts()) {
          let items = [];
          try {
            const token = await account.token();
            items = (await ctx.call('google', `${CALENDAR_API}users/me/calendarList?maxResults=250`, { token })).items || [];
          } catch (error) {
            if (account.acct === 'main') throw error;
            continue;
          }
          for (const entry of items) {
            const have = out.get(entry.id);
            const owns = entry.primary || entry.accessRole === 'owner';
            if (!have || (owns && !(have.entry.primary || have.entry.accessRole === 'owner'))) out.set(entry.id, { entry, account });
          }
        }
        return out;
      }),
  };
  return ctx;
}

// ---------------------------------------------------------------------------------------------
// Calendar

const PLAIN_ID = /^[A-Za-z0-9_.@#:+-]{1,300}$/;
function checkId(value, name) {
  if (typeof value !== 'string' || !PLAIN_ID.test(value)) throw new ToolError(`${name} is missing or not valid.`);
  return value;
}

async function calendarOf(ctx, calendarId) {
  const id = calendarId || 'primary';
  const calendars = await ctx.calendars();
  if (id === 'primary') {
    const main = [...calendars.values()].find((c) => c.account.acct === 'main' && c.entry.primary);
    if (main) return main;
  }
  const found = calendars.get(checkId(id, 'calendar_id'));
  if (!found) throw new ToolError(`There is no calendar "${id}". list_calendars shows the ones Planner can use.`);
  return found;
}

/** Whether Planner shows a calendar: its setting in Planner, else Google's own "selected". */
export function calendarShown(entry, settings) {
  const own = settings && settings.cal && settings.cal[entry.id];
  if (own && typeof own.on === 'boolean') return own.on;
  return entry.selected !== false && (entry.selected === true || !!entry.primary);
}

/**
 * The Planner project of a Google event and whether that makes it a block (an event with a project:
 * time for that project, counted toward its weekly goal), recognised with the apps' own rules
 * (lib/planning.js eventProjectId: the `plannerProject` property, else an older time slot's
 * "Project:" line, title or calendar). A routine moment and Google's status events are no blocks.
 * Null without a project.
 */
export function eventProject(e, calendarId, settings) {
  const projects = projectsOf(settings || {}).map((p) => ({ ...p, slotCal: slotCalOf(settings, p) }));
  if (!projects.length) return null;
  const priv = (e.extendedProperties && e.extendedProperties.private) || {};
  const ev = {
    id: e.id,
    calId: calendarId,
    title: e.summary || '',
    description: e.description || '',
    allDay: !!(e.start && e.start.date),
    hasGuests: (e.attendees || []).some((a) => !a.self && !a.resource),
    eventType: e.eventType || 'default',
    routineId: priv.plannerRoutine || null,
    ...styleOf(e),
  };
  const id = eventProjectId(ev, projects);
  const project = id ? projects.find((p) => p.id === id) : null;
  if (!project) return null;
  const kind = eventKind(ev, projects);
  return { project, block: kind === 'slot' || kind === 'meeting' || kind === 'event' };
}

/** An event as Claude sees it; with `settings` also its project and whether it is a block. */
export function eventOut(e, calendarId, settings) {
  const allDay = !!(e.start && e.start.date);
  const owner = settings ? eventProject(e, calendarId, settings) : null;
  return {
    calendar_id: calendarId,
    event_id: e.id,
    title: e.summary || '',
    start: allDay ? e.start.date : e.start?.dateTime || null,
    // An all-day event's last day (Google's end is the day after).
    end: allDay ? (e.end?.date ? new Date(Date.parse(`${e.end.date}T00:00:00Z`) - DAY).toISOString().slice(0, 10) : e.start.date) : e.end?.dateTime || null,
    all_day: allDay,
    ...(e.location ? { location: e.location } : {}),
    ...(e.description ? { description: String(e.description).slice(0, 1000) } : {}),
    ...(e.recurringEventId ? { recurring: true } : {}),
    ...(e.attendees && e.attendees.length ? { guests: e.attendees.length } : {}),
    ...(e.status && e.status !== 'confirmed' ? { status: e.status } : {}),
    ...(e.eventType && e.eventType !== 'default' ? { kind: e.eventType } : {}),
    ...(owner ? { project: owner.project.name || '', project_id: owner.project.id, ...(owner.block ? { block: true } : {}) } : {}),
    link: e.htmlLink || null,
  };
}

/**
 * The start and end of a new or changed event in Google's shape. A day (YYYY-MM-DD) makes an
 * all-day event, whose `end` is its last day; a time without an offset is in `tz`. Without an end a
 * timed event takes an hour and an all-day event one day.
 */
export function eventTimes({ start, end, all_day: allDay }, tz) {
  const day = allDay === true || (allDay !== false && isDay(start));
  if (day) {
    const first = String(start).slice(0, 10);
    const last = end ? String(end).slice(0, 10) : first;
    if (!isDay(first) || !isDay(last)) throw new ToolError('An all-day event needs days as YYYY-MM-DD.');
    if (last < first) throw new ToolError('end is before start.');
    return { start: { date: first }, end: { date: nextDay(last) } };
  }
  const s = toMoment(start, tz, 'start');
  const e = end ? toMoment(end, tz, 'end') : s + 60 * MIN;
  if (e <= s) throw new ToolError('end must be after start.');
  return { start: { dateTime: offsetIso(s, tz), timeZone: tz }, end: { dateTime: offsetIso(e, tz), timeZone: tz } };
}

async function listCalendars(args, ctx) {
  const settings = await ctx.settings();
  const calendars = [...(await ctx.calendars()).values()];
  return {
    calendars: calendars.map(({ entry, account }) => ({
      calendar_id: entry.id,
      name: entry.summaryOverride || entry.summary || entry.id,
      ...(account.label ? { account: account.label } : {}),
      primary: !!entry.primary && account.acct === 'main',
      can_edit: ['owner', 'writer'].includes(entry.accessRole),
      shown_in_planner: calendarShown(entry, settings),
      ...(slotUsers(settings, entry.id).length ? { time_slots_of: slotUsers(settings, entry.id) } : {}),
    })),
  };
}

async function listEvents(args, ctx) {
  const tz = await ctx.timeZone();
  const from = toMoment(args.start, tz, 'start');
  const to = args.end ? toMoment(isDay(args.end) ? nextDay(args.end) : args.end, tz, 'end') : from + DAY;
  if (to <= from) throw new ToolError('end must be after start.');
  if (to - from > 62 * DAY) throw new ToolError('Ask for at most two months at once.');
  const calendars = await ctx.calendars();
  const settings = await ctx.settings();
  let chosen;
  if (Array.isArray(args.calendar_ids) && args.calendar_ids.length) {
    chosen = args.calendar_ids.map((id) => calendarOf(ctx, id));
    chosen = await Promise.all(chosen);
  } else {
    chosen = [...calendars.values()].filter((c) => calendarShown(c.entry, settings));
  }
  if (chosen.length > MAX_CALENDARS) throw new ToolError(`That is ${chosen.length} calendars; ask for at most ${MAX_CALENDARS} with calendar_ids.`);
  const query = new URLSearchParams({ singleEvents: 'true', orderBy: 'startTime', timeMin: new Date(from).toISOString(), timeMax: new Date(to).toISOString(), maxResults: '250' });
  if (typeof args.query === 'string' && args.query.trim()) query.set('q', args.query.trim().slice(0, 200));
  const lists = await Promise.all(
    chosen.map(async ({ entry, account }) => {
      const token = await account.token();
      const data = await ctx.call('google', `${CALENDAR_API}calendars/${enc(entry.id)}/events?${query}`, { token });
      return (data.items || []).filter((e) => e.status !== 'cancelled').map((e) => ({ ...eventOut(e, entry.id, settings), calendar: entry.summaryOverride || entry.summary || entry.id }));
    }),
  );
  const startKey = (e) => (e.all_day ? toMoment(e.start, tz) : Date.parse(e.start));
  const events = lists.flat().sort((a, b) => startKey(a) - startKey(b));
  return { time_zone: tz, events };
}

/** The project named by `project` (id or name), null for none ('' or missing). */
function projectArg(settings, project) {
  if (project == null || !String(project).trim()) return null;
  return findProject(settings, project);
}

/** A project's colour as Planner's settings give it (lib/eventStyle.js projectColorOf). */
const projectColorOf = (settings) => (id) => projectsOf(settings).find((p) => p.id === id)?.color || null;

/**
 * The Google fields of a new block of `project`, as the apps write a new time slot (useStore.js,
 * lib/planning.js and lib/eventStyle.js): the `plannerProject` property, the Google colour nearest
 * to the project's (noted as the project's colour), the project's busy/free and, without a
 * description of its own, the slot description the apps list a block's tasks in.
 */
export function blockFields(project, settings, { description, title } = {}) {
  return {
    transparency: slotTransparency(project),
    ...(typeof description === 'string' ? {} : { description: slotDescription(project.name || title || '', []) }),
    ...newStyleFields({ projectId: project.id, color: null }, projectColorOf(settings)),
  };
}

async function createEvent(args, ctx) {
  const settings = await ctx.settings();
  const project = projectArg(settings, args.project);
  // A new block goes into its project's calendar (mobile-proposal.md, section 6).
  const calendarId = args.calendar_id || (project && slotCalOf(settings, project)) || undefined;
  const { entry, account } = await calendarOf(ctx, calendarId);
  if (!['owner', 'writer'].includes(entry.accessRole)) throw new ToolError(`Planner can't add events to "${entry.summary}".`);
  const title = typeof args.title === 'string' && args.title.trim() ? args.title.trim() : project ? project.name || '' : '';
  if (!title) throw new ToolError('title is missing.');
  const tz = entry.timeZone || (await ctx.timeZone());
  const body = { summary: title, ...eventTimes(args, tz) };
  if (typeof args.description === 'string') body.description = args.description;
  if (typeof args.location === 'string') body.location = args.location;
  if (project) Object.assign(body, blockFields(project, settings, { description: args.description, title }));
  const created = await ctx.call('google', `${CALENDAR_API}calendars/${enc(entry.id)}/events`, { method: 'POST', token: await account.token(), body });
  return { created: eventOut(created, entry.id, settings) };
}

async function updateEvent(args, ctx) {
  const { entry, account } = await calendarOf(ctx, args.calendar_id);
  const eventId = checkId(args.event_id, 'event_id');
  const token = await account.token();
  const url = `${CALENDAR_API}calendars/${enc(entry.id)}/events/${enc(eventId)}`;
  const body = {};
  if (typeof args.title === 'string' && args.title.trim()) body.summary = args.title.trim();
  if (typeof args.description === 'string') body.description = args.description;
  if (typeof args.location === 'string') body.location = args.location;
  let current = null;
  const settings = await ctx.settings();
  if (args.project !== undefined && args.project !== null) {
    // As the apps' Project field: the project and its colour; an own colour stays, the calendar and busy/free stay.
    const project = projectArg(settings, args.project);
    current = await ctx.call('google', url, { token });
    const was = { colorId: current.colorId || null, ...styleOf(current) };
    Object.assign(body, styleFields(was, { projectId: project ? project.id : null, color: ownColor(was) }, projectColorOf(settings)));
  }
  if (args.start || args.end || typeof args.all_day === 'boolean') {
    const tz = entry.timeZone || (await ctx.timeZone());
    current = current || (await ctx.call('google', url, { token }));
    const wasDay = !!current.start?.date;
    const allDay = typeof args.all_day === 'boolean' ? args.all_day : args.start ? undefined : wasDay;
    let { start, end } = args;
    if (!start) start = wasDay ? current.start.date : current.start.dateTime;
    if (!end && args.start && allDay !== true && !isDay(start) && !wasDay) {
      // A moved event keeps its length.
      const length = Date.parse(current.end.dateTime) - Date.parse(current.start.dateTime);
      end = offsetIso(toMoment(start, tz, 'start') + length, tz);
    }
    if (!end && !args.start) end = wasDay ? eventOut(current, entry.id).end : current.end.dateTime;
    Object.assign(body, eventTimes({ start, end, all_day: allDay }, tz));
  }
  if (!Object.keys(body).length) {
    if (current) return { updated: eventOut(current, entry.id, settings) };
    throw new ToolError('Nothing to change.');
  }
  const updated = await ctx.call('google', url, { method: 'PATCH', token, body });
  return { updated: eventOut(updated, entry.id, settings) };
}

async function deleteEvent(args, ctx) {
  const { entry, account } = await calendarOf(ctx, args.calendar_id);
  const eventId = checkId(args.event_id, 'event_id');
  await ctx.call('google', `${CALENDAR_API}calendars/${enc(entry.id)}/events/${enc(eventId)}`, { method: 'DELETE', token: await account.token() });
  return { deleted: { calendar_id: entry.id, event_id: eventId } };
}

// ---------------------------------------------------------------------------------------------
// Projects and tasks

/** The projects in Planner's settings. */
export function projectsOf(settings) {
  return Array.isArray(settings.projects) ? settings.projects.filter((p) => p && typeof p.id === 'string') : [];
}

/**
 * The calendar a project keeps its time slots in (each project picks one since 2026-12-08); a
 * project from before without its own `slotCal` key uses the one top-level calendar of then.
 */
export function slotCalOf(settings, p) {
  const v = p && Object.prototype.hasOwnProperty.call(p, 'slotCal') ? p.slotCal : settings.slotCal;
  return typeof v === 'string' && v ? v : null;
}

/** The names of the projects whose time slots are in calendar `id`. */
const slotUsers = (settings, id) => projectsOf(settings).filter((p) => slotCalOf(settings, p) === id).map((p) => p.name || '');

/** A project by id or (case-insensitive) name; a ToolError when there is none. */
export function findProject(settings, key) {
  const projects = projectsOf(settings);
  const text = String(key ?? '').trim();
  const found = projects.find((p) => p.id === text) || projects.find((p) => String(p.name || '').toLowerCase() === text.toLowerCase());
  if (!found) throw new ToolError(`There is no project "${text}". list_projects shows them.`);
  return found;
}

/** How long a routine moment of a project lasts in minutes (`routineMinutes`, default 15). */
export const routineMinutesOf = (p) => (Number.isInteger(p && p.routineMinutes) && p.routineMinutes > 0 ? p.routineMinutes : 15);

async function listProjects(args, ctx) {
  const settings = await ctx.settings();
  return {
    projects: projectsOf(settings).map((p) => ({
      project_id: p.id,
      name: p.name || '',
      time_slot_calendar_id: slotCalOf(settings, p),
      time_slots: p.slotFree === true ? 'free' : 'busy',
      sources: (Array.isArray(p.sources) ? p.sources : []).map((s) => ({ type: s.type, name: s.title || '' })),
      time_tracking: p.time && p.time.db ? 'notion' : p.toggl ? 'toggl' : null,
      routine_minutes: routineMinutesOf(p),
    })),
  };
}

const COMPLETE_RE = /^(complete|completed|done|voltooid|klaar|afgerond)$/i;
const PLAN_RE = /plan|gepland|inplan|schedul|werkdatum|do date/i;
const DEADLINE_RE = /deadline|due|vervaldatum|einddatum|uiterlijk/i;

/** The status property and its "Complete" group's option names (notion.js statusInfo). */
export function notionStatus(db) {
  const entry = Object.entries(db.properties || {}).find(([, p]) => p.type === 'status');
  if (!entry) return null;
  const [name, prop] = entry;
  const groups = prop.status?.groups || [];
  const options = prop.status?.options || [];
  const doneIds = new Set(groups.filter((g) => COMPLETE_RE.test(g.name)).flatMap((g) => g.option_ids || []));
  return { name, done: options.filter((o) => doneIds.has(o.id)).map((o) => o.name) };
}

/** A Notion source's planning and deadline properties (settings.js sourceFields). */
export function notionFields(source, db) {
  const dates = Object.entries(db.properties || {}).filter(([, p]) => p.type === 'date').map(([n]) => n);
  const pick = (name) => (name && dates.includes(name) ? name : null);
  if (source.manual) {
    const planning = pick(source.planning);
    const deadline = pick(source.deadline) !== planning ? pick(source.deadline) : null;
    return { planning, deadline };
  }
  const planning = pick(source.planning) || dates.find((n) => PLAN_RE.test(n)) || null;
  let deadline = pick(source.deadline) || dates.find((n) => DEADLINE_RE.test(n)) || null;
  if (deadline === planning) deadline = null;
  return { planning, deadline };
}

const titleOf = (properties) => {
  const prop = Object.values(properties || {}).find((p) => p && p.type === 'title');
  return prop ? plain(prop.title) : '';
};

async function notionTasks(source, project, ctx, plans) {
  const token = await ctx.serviceToken('notion', source.acct || '0');
  const db = await ctx.call('notion', `${NOTION_API}databases/${enc(source.db)}`, { token });
  const status = notionStatus(db);
  const fields = notionFields(source, db);
  const and = [];
  if (source.openOnly !== false && status) for (const name of status.done) and.push({ property: status.name, status: { does_not_equal: name } });
  if (source.mine) {
    const people = Object.entries(db.properties || {}).filter(([, p]) => p.type === 'people').map(([n]) => n);
    const who = source.assignee && people.includes(source.assignee) ? source.assignee : people[0];
    const me = who ? (await ctx.call('notion', `${NOTION_API}users/me`, { token }))?.bot?.owner?.user?.id : null;
    if (who && me) and.push({ property: who, people: { contains: me } });
  }
  const out = [];
  let cursor;
  for (let page = 0; page < 3; page += 1) {
    const body = { page_size: 100, ...(and.length ? { filter: { and } } : {}), ...(cursor ? { start_cursor: cursor } : {}) };
    const data = await ctx.call('notion', `${NOTION_API}databases/${enc(source.db)}/query`, { method: 'POST', token, body });
    for (const pg of data.results || []) {
      if (pg.archived || pg.in_trash) continue;
      const p = pg.properties || {};
      const plan = fields.planning ? p[fields.planning]?.date : (plans[pg.id] ? { start: plans[pg.id].ps, end: plans[pg.id].pe } : null);
      const statusName = status ? p[status.name]?.status?.name || null : null;
      out.push({
        task_id: `notion:${pg.id}`,
        source: 'notion',
        project: project.name || '',
        title: titleOf(p),
        status: statusName,
        done: !!(statusName && status.done.includes(statusName)),
        planning: plan && plan.start ? { start: plan.start, end: plan.end || null } : null,
        deadline: fields.deadline ? p[fields.deadline]?.date?.start || null : null,
        link: pg.url || null,
      });
    }
    cursor = data.has_more ? data.next_cursor : null;
    if (!cursor) break;
  }
  return out;
}

/** A ClickUp due date (ms) as a day (00:00 or 04:00 in the zone: no time) or ISO (clickup.js dueFromClickUp). */
export function clickUpDue(due, tz) {
  if (due == null || due === '') return null;
  const ms = Number(due);
  if (!Number.isFinite(ms)) return null;
  const z = zonedParts(ms, tz);
  if (z.mi === 0 && (z.h === 0 || z.h === 4)) return `${z.y}-${p2(z.m)}-${p2(z.d)}`;
  return new Date(ms).toISOString();
}

async function clickUpTasks(source, project, ctx, plans) {
  const token = await ctx.serviceToken('clickup', source.acct || '0');
  const user = (await ctx.call('clickup', `${CLICKUP_API}user`, { token })).user || {};
  const tz = user.timezone || (await ctx.timeZone());
  const base = new URLSearchParams({ include_closed: String(source.openOnly === false), subtasks: 'true' });
  if (source.mine && user.id) base.append('assignees[]', String(user.id));
  const paths = [];
  if (source.level === 'list') paths.push(`list/${enc(source.id)}/task`);
  else if (source.level === 'workspace') paths.push(`team/${enc(source.id)}/task`);
  else {
    const teams = (await ctx.call('clickup', `${CLICKUP_API}team`, { token })).teams || [];
    for (const team of teams) paths.push(`team/${enc(team.id)}/task?${source.level === 'space' ? 'space_ids[]' : 'project_ids[]'}=${enc(source.id)}`);
  }
  const raw = [];
  for (const path of paths) {
    try {
      const sep = path.includes('?') ? '&' : '?';
      raw.push(...((await ctx.call('clickup', `${CLICKUP_API}${path}${sep}${base}&page=0`, { token })).tasks || []));
    } catch (error) {
      if (paths.length === 1) throw error;
    }
  }
  return raw.map((t) => {
    const due = clickUpDue(t.due_date, tz);
    const plan = plans[t.id];
    const isPlanning = source.dateIs === 'planning';
    const type = t.status?.type || 'open';
    return {
      task_id: `clickup:${t.id}`,
      source: 'clickup',
      project: project.name || '',
      title: t.name || '',
      status: t.status?.status || null,
      done: type === 'done' || type === 'closed',
      planning: isPlanning ? (due ? { start: due, end: null } : null) : plan && plan.ps ? { start: plan.ps, end: plan.pe || null } : null,
      deadline: isPlanning ? null : due,
      link: t.url || `https://app.clickup.com/t/${t.id}`,
    };
  });
}

/** Google's own deadline on a task (`deadline: {date: {year, month, day}}`), as a day. */
export function googleDeadline(deadline) {
  const d = deadline && deadline.date;
  if (!d || !Number.isInteger(d.year) || !Number.isInteger(d.month) || !Number.isInteger(d.day)) return null;
  return `${d.year}-${p2(d.month)}-${p2(d.day)}`;
}

async function googleTasks(source, project, ctx) {
  const token = !source.acct || source.acct === 'main' ? ctx.googleToken : await ctx.serviceToken('google', source.acct);
  const open = source.openOnly !== false;
  const query = new URLSearchParams({ maxResults: '100', showCompleted: String(!open), showHidden: String(!open) });
  const data = await ctx.call('google', `${TASKS_API}lists/${enc(source.id)}/tasks?${query}`, { token });
  return (data.items || []).filter((t) => !t.deleted).map((t) => ({
    task_id: `gtasks:${t.id}`,
    source: 'google_tasks',
    project: project.name || '',
    title: t.title || '',
    status: null,
    done: t.status === 'completed',
    planning: typeof t.due === 'string' ? { start: t.due.slice(0, 10), end: null } : null,
    deadline: googleDeadline(t.deadline),
    ...(t.notes ? { notes: String(t.notes).slice(0, 500) } : {}),
    link: t.webViewLink || `https://tasks.google.com/task/${t.id}`,
  }));
}

/** Open tasks first, then by deadline, then planning (the apps' order, Wim 2026-12-11), undated last. */
export function sortTasks(tasks) {
  const deadline = (t) => t.deadline || '9999';
  const planning = (t) => t.planning?.start || '9999';
  return [...tasks].sort((a, b) => Number(a.done) - Number(b.done) || deadline(a).localeCompare(deadline(b)) || planning(a).localeCompare(planning(b)) || a.title.localeCompare(b.title));
}

async function listTasks(args, ctx) {
  const settings = await ctx.settings();
  const plans = (await ctx.planning()).plans || {};
  const projects = args.project ? [findProject(settings, args.project)] : projectsOf(settings);
  const tasks = [];
  const problems = [];
  for (const project of projects) {
    for (const source of Array.isArray(project.sources) ? project.sources : []) {
      const s = args.include_done ? { ...source, openOnly: false } : source;
      try {
        if (s.type === 'notion' && s.db) tasks.push(...(await notionTasks(s, project, ctx, plans)));
        else if (s.type === 'clickup' && s.id) tasks.push(...(await clickUpTasks(s, project, ctx, plans)));
        else if (s.type === 'gtasks' && s.id) tasks.push(...(await googleTasks(s, project, ctx)));
      } catch (error) {
        if (!(error instanceof ToolError)) throw error;
        problems.push(`${project.name} (${s.title || s.type}): ${error.message}`);
      }
    }
  }
  const needle = typeof args.query === 'string' ? args.query.trim().toLowerCase() : '';
  const matching = needle ? tasks.filter((t) => t.title.toLowerCase().includes(needle)) : tasks;
  const sorted = sortTasks(matching);
  return {
    tasks: sorted.slice(0, MAX_TASKS),
    ...(sorted.length > MAX_TASKS ? { more: sorted.length - MAX_TASKS } : {}),
    ...(problems.length ? { problems } : {}),
  };
}

// ---------------------------------------------------------------------------------------------
// Time tracking (the project's Notion time database, spec "Time database")

const statusValue = (type, name) => (type === 'select' ? { select: { name } } : { status: { name } });
const titleValue = (text) => ({ title: [{ type: 'text', text: { content: String(text || '').trim() } }] });

/** A Notion property value for a default value (text, as the apps store it), or null (extraFields.js buildPropertyValue). */
export function defaultProperty(type, value) {
  const text = String(value ?? '').trim();
  if (!text) return null;
  const list = text.split(',').map((v) => v.trim()).filter(Boolean);
  switch (type) {
    case 'rich_text':
      return { rich_text: [{ type: 'text', text: { content: text } }] };
    case 'number':
      return Number.isFinite(parseFloat(text)) ? { number: parseFloat(text) } : null;
    case 'select':
      return { select: { name: text } };
    case 'status':
      return { status: { name: text } };
    case 'multi_select':
      return { multi_select: list.map((name) => ({ name })) };
    case 'checkbox':
      return { checkbox: text.toLowerCase() === 'true' };
    case 'url':
      return { url: text };
    case 'email':
      return { email: text };
    case 'phone_number':
      return { phone_number: text };
    case 'people':
      return { people: [{ id: list[0] }] };
    case 'relation':
      return { relation: [{ id: list[0] }] };
    case 'date':
      return isDay(text) ? { date: { start: text } } : null;
    default:
      return null;
  }
}

/** Whether a page's property is empty (a required extra field blocks a stop). A checkbox never is. */
export function emptyProperty(prop) {
  if (!prop) return true;
  const v = prop[prop.type];
  switch (prop.type) {
    case 'checkbox':
      return false;
    case 'rich_text':
    case 'title':
      return !plain(v).trim();
    case 'multi_select':
    case 'people':
    case 'relation':
    case 'files':
      return !Array.isArray(v) || v.length === 0;
    case 'number':
      return v == null;
    default:
      return v == null || v === '';
  }
}

const extraName = (ep) => (typeof ep === 'string' ? ep : ep && ep.propName);

async function timeSetup(project, ctx) {
  const cfg = project.time;
  if (!cfg || !cfg.db) {
    throw new ToolError(project.toggl ? `"${project.name}" tracks time in Toggl Track, which these tools can't start or stop yet.` : `"${project.name}" has no time tracking in Planner.`);
  }
  const token = await ctx.serviceToken('notion', cfg.acct || '0');
  const db = await ctx.call('notion', `${NOTION_API}databases/${enc(cfg.db)}`, { token });
  const props = db.properties || {};
  const statusType = props[cfg.status]?.type === 'select' ? 'select' : 'status';
  return { cfg, token, props, statusType };
}

function entryOut(page, cfg, project) {
  const p = page.properties || {};
  const date = p[cfg.date]?.date;
  const status = p[cfg.status]?.status?.name ?? p[cfg.status]?.select?.name ?? '';
  return {
    entry_id: page.id,
    project_id: project.id,
    project: project.name || '',
    description: plain(p[cfg.title]?.title),
    start: date?.start || null,
    end: date?.end || null,
    running: status === cfg.running && !!date?.start,
    ...(cfg.taskRelation && p[cfg.taskRelation]?.relation?.length ? { task_ids: p[cfg.taskRelation].relation.map((r) => `notion:${r.id}`) } : {}),
    link: page.url || null,
  };
}

/** The running entries of one project: [{page, setup}]. */
async function runningOf(project, ctx) {
  const setup = await timeSetup(project, ctx);
  const { cfg, token, statusType } = setup;
  const data = await ctx.call('notion', `${NOTION_API}databases/${enc(cfg.db)}/query`, {
    method: 'POST',
    token,
    body: { page_size: 20, filter: { property: cfg.status, [statusType]: { equals: cfg.running } }, sorts: [{ property: cfg.date, direction: 'descending' }] },
  });
  return (data.results || []).filter((pg) => !pg.archived && !pg.in_trash && pg.properties?.[cfg.date]?.date?.start).map((page) => ({ page, setup, project }));
}

const timeProjects = (settings) => projectsOf(settings).filter((p) => p.time && p.time.db);

async function allRunning(ctx, settings, projectKey) {
  const projects = projectKey ? [findProject(settings, projectKey)] : timeProjects(settings);
  const out = [];
  for (const project of projects) {
    try {
      out.push(...(await runningOf(project, ctx)));
    } catch (error) {
      if (projectKey || !(error instanceof ToolError)) throw error;
    }
  }
  return out;
}

async function getRunningTimers(args, ctx) {
  const settings = await ctx.settings();
  const running = await allRunning(ctx, settings, args.project);
  return { running: running.map(({ page, setup, project }) => entryOut(page, setup.cfg, project)) };
}

/** What blocks stopping an entry, as a sentence, or null (timeTracking.js stopBlocker). */
export function stopProblem(cfg, page, description) {
  const p = page.properties || {};
  const text = description !== undefined ? String(description || '') : plain(p[cfg.title]?.title);
  if (cfg.descriptionRequired && !text.trim()) return 'This project needs a description before a timer stops. Give one with description.';
  const missing = (Array.isArray(cfg.extraProps) ? cfg.extraProps : [])
    .filter((ep) => ep && typeof ep === 'object' && ep.required)
    .map(extraName)
    .filter((name) => name && emptyProperty(p[name]));
  if (missing.length) return `Fill in ${missing.join(', ')} in Planner or Notion first: ${missing.length === 1 ? 'it is' : 'they are'} required before this timer stops.`;
  return null;
}

/** The status a stopped entry gets: invoiced at once when the project says so (Wim, 2026-12-08), else done (timeTracking.js stoppedStatus). */
export const stoppedStatus = (cfg) => (cfg.invoiceOnStop === true && cfg.invoiced ? cfg.invoiced : cfg.done);

async function stopOne({ page, setup, project }, ctx, { description, endMs }) {
  const { cfg, token, statusType } = setup;
  const problem = stopProblem(cfg, page, description);
  if (problem) throw new ToolError(`${project.name}: ${problem}`);
  const tz = await ctx.timeZone();
  const start = Date.parse(page.properties[cfg.date].date.start);
  const r = roundEntry(start, endMs, cfg.roundingMinutes || 0);
  const props = {
    [cfg.date]: { date: { start: offsetIso(r.start, tz), end: offsetIso(r.end, tz) } },
    [cfg.status]: statusValue(statusType, stoppedStatus(cfg)),
  };
  if (description !== undefined) props[cfg.title] = titleValue(description);
  const updated = await ctx.call('notion', `${NOTION_API}pages/${enc(page.id)}`, { method: 'PATCH', token, body: { properties: props } });
  await notifyTimer(ctx.env, ctx.sub, { event: 'stopped', entryId: page.id }, ctx.fetchImpl, ctx.now).catch(() => null);
  return entryOut(updated, cfg, project);
}

/** A Notion page id from a task id ("notion:<id>"), a Notion link or a bare id; null otherwise. */
export function notionPageId(value) {
  const text = String(value ?? '').trim();
  if (!text) return null;
  const bare = text.replace(/^notion:/, '');
  const match = /([0-9a-f]{32})(?![0-9a-f])/i.exec(bare.replace(/-/g, ''));
  if (!match || /^(clickup|gtasks):/.test(text)) return null;
  const h = match[1].toLowerCase();
  return `${h.slice(0, 8)}-${h.slice(8, 12)}-${h.slice(12, 16)}-${h.slice(16, 20)}-${h.slice(20)}`;
}

async function startTimer(args, ctx) {
  const settings = await ctx.settings();
  const project = findProject(settings, args.project);
  const setup = await timeSetup(project, ctx);
  const { cfg, token, props, statusType } = setup;
  const taskId = args.task_id ? notionPageId(args.task_id) : null;
  if (args.task_id && !taskId) throw new ToolError('A timer can only be linked to a Notion task (task_id from list_tasks, starting with "notion:").');
  if (taskId && !cfg.taskRelation) throw new ToolError(`"${project.name}" has no task relation in its time database, so a timer can't be linked to a task.`);
  if (cfg.taskRequired && cfg.taskRelation && !taskId) throw new ToolError(`A timer of "${project.name}" needs a task: give task_id (list_tasks shows them).`);

  // As "Timer wisselen?" in Planner: the running timers stop first, unless they should keep running.
  const stopped = [];
  if (!args.keep_running) {
    const running = await allRunning(ctx, settings);
    for (const item of running) if (stopProblem(item.setup.cfg, item.page, undefined)) throw new ToolError(`The running timer of ${item.project.name} can't stop yet: ${stopProblem(item.setup.cfg, item.page, undefined)} Or start with keep_running.`);
    for (const item of running) stopped.push(await stopOne(item, ctx, { endMs: ctx.now }));
  }

  let description = String(args.description || '').trim();
  if (!description && taskId) {
    const task = await ctx.call('notion', `${NOTION_API}pages/${enc(taskId)}`, { token: await ctx.serviceToken('notion', cfg.acct || '0') }).catch(() => null);
    description = task ? titleOf(task.properties) : '';
  }
  const tz = await ctx.timeZone();
  const properties = {};
  for (const ep of Array.isArray(cfg.extraProps) ? cfg.extraProps : []) {
    const name = extraName(ep);
    const type = props[name]?.type || ep?.type;
    const value = name && ep && typeof ep === 'object' ? defaultProperty(type, ep.defaultValue) : null;
    if (value) properties[name] = value;
  }
  Object.assign(properties, {
    [cfg.title]: titleValue(description),
    [cfg.date]: { date: { start: offsetIso(Math.floor(ctx.now / 1000) * 1000, tz) } },
    [cfg.status]: statusValue(statusType, cfg.running),
  });
  if (taskId) properties[cfg.taskRelation] = { relation: [{ id: taskId }] };
  const page = await ctx.call('notion', `${NOTION_API}pages`, { method: 'POST', token, body: { parent: { database_id: cfg.db }, properties } });
  const entry = entryOut(page, cfg, project);
  await notifyTimer(
    ctx.env,
    ctx.sub,
    { event: 'active', entry: { id: page.id, projectId: project.id, start: new Date(Math.floor(ctx.now / 1000) * 1000).toISOString(), description, taskIds: taskId ? [taskId] : [] }, previousEntryId: stopped[0]?.entry_id },
    ctx.fetchImpl,
    ctx.now,
  ).catch(() => null);
  return { started: entry, ...(stopped.length ? { stopped } : {}) };
}

async function stopTimer(args, ctx) {
  const settings = await ctx.settings();
  const running = await allRunning(ctx, settings, args.project);
  let chosen = running;
  if (args.entry_id) {
    const id = notionPageId(args.entry_id);
    chosen = running.filter((r) => notionPageId(r.page.id) === id);
    if (!chosen.length) throw new ToolError('That timer isn\'t running. get_running_timers shows the running ones.');
  }
  if (!chosen.length) throw new ToolError('No timer is running.');
  if (chosen.length > 1) throw new ToolError(`${chosen.length} timers are running: say which one with entry_id (get_running_timers shows them).`);
  const tz = await ctx.timeZone();
  const endMs = args.end ? toMoment(args.end, tz, 'end') : ctx.now;
  const description = typeof args.description === 'string' ? args.description : undefined;
  return { stopped: await stopOne(chosen[0], ctx, { description, endMs }) };
}

// ---------------------------------------------------------------------------------------------
// The tool list

const DATE_TEXT = 'A day (YYYY-MM-DD) or a date and time (YYYY-MM-DDTHH:MM). Without an offset it is in the person\'s time zone.';

export const TOOLS = [
  {
    name: 'list_calendars',
    title: 'List calendars',
    description: 'The Google calendars Planner can use, of the main Google account and any extra Google accounts connected in Planner, with whether Planner shows them and whether they can be changed.',
    inputSchema: { type: 'object', properties: {}, additionalProperties: false },
    annotations: { readOnlyHint: true },
    run: listCalendars,
  },
  {
    name: 'list_events',
    title: 'List events',
    description: "Events between start and end, from the calendars Planner shows (or the ones named), sorted by start. Recurring events come as their single occurrences. All-day events give their first and last day. An event with a Planner project gives its project; such an event is a block (block: true): time for that project that counts toward the project's weekly goal (a planned routine or Google status event is not).",
    inputSchema: {
      type: 'object',
      properties: {
        start: { type: 'string', description: `Start of the period. ${DATE_TEXT}` },
        end: { type: 'string', description: `End of the period; a day counts in full. Default: one day after start. At most two months. ${DATE_TEXT}` },
        calendar_ids: { type: 'array', items: { type: 'string' }, description: 'Only these calendars (calendar_id from list_calendars).' },
        query: { type: 'string', description: 'Only events with this text.' },
      },
      required: ['start'],
      additionalProperties: false,
    },
    annotations: { readOnlyHint: true },
    run: listEvents,
  },
  {
    name: 'create_event',
    title: 'Create event',
    description: "Adds an event to a Google calendar. A start without a time makes an all-day event. With a project the event is a block: time for that project that counts toward the project's weekly goal, in the project's color and busy or free as the project says, saved in the project's calendar unless calendar_id is given. This is how to plan time for a project.",
    inputSchema: {
      type: 'object',
      properties: {
        title: { type: 'string', description: 'Default with a project: the project name.' },
        start: { type: 'string', description: DATE_TEXT },
        end: { type: 'string', description: `Default: an hour after start (timed) or the same day (all-day). For an all-day event, its last day. ${DATE_TEXT}` },
        all_day: { type: 'boolean' },
        calendar_id: { type: 'string', description: "calendar_id from list_calendars. Default: the project's calendar for a block, else the main calendar." },
        project: { type: 'string', description: 'A project_id or project name from list_projects: makes the event a block of that project.' },
        description: { type: 'string', description: 'Without one a block gets the description Planner lists its tasks in.' },
        location: { type: 'string' },
      },
      required: ['start'],
      additionalProperties: false,
    },
    annotations: { readOnlyHint: false, destructiveHint: false, idempotentHint: false },
    run: createEvent,
  },
  {
    name: 'update_event',
    title: 'Update event',
    description: "Changes an event. Only the fields given change; a moved event keeps its length unless end is given. For a recurring event this changes one occurrence. Setting project makes the event a block of that project (time that counts toward the project's weekly goal, in the project's color unless the event has a color of its own); it stays in its calendar. An empty project takes the project off.",
    inputSchema: {
      type: 'object',
      properties: {
        calendar_id: { type: 'string' },
        event_id: { type: 'string' },
        title: { type: 'string' },
        project: { type: 'string', description: 'A project_id or project name from list_projects, or "" for none.' },
        start: { type: 'string', description: DATE_TEXT },
        end: { type: 'string', description: DATE_TEXT },
        all_day: { type: 'boolean' },
        description: { type: 'string' },
        location: { type: 'string' },
      },
      required: ['calendar_id', 'event_id'],
      additionalProperties: false,
    },
    annotations: { readOnlyHint: false, destructiveHint: false, idempotentHint: true },
    run: updateEvent,
  },
  {
    name: 'delete_event',
    title: 'Delete event',
    description: 'Deletes an event from its Google calendar (for a recurring event: this occurrence). Guests are not notified.',
    inputSchema: {
      type: 'object',
      properties: { calendar_id: { type: 'string' }, event_id: { type: 'string' } },
      required: ['calendar_id', 'event_id'],
      additionalProperties: false,
    },
    annotations: { readOnlyHint: false, destructiveHint: true, idempotentHint: true },
    run: deleteEvent,
  },
  {
    name: 'list_projects',
    title: 'List projects',
    description: "Planner's projects: where their tasks come from (Notion, ClickUp, Google Tasks), the calendar their new blocks (events with the project) are saved in and whether those show as busy or free, how they track time and how long their routine moments last. Every project is listed, also one without task sources or time tracking.",
    inputSchema: { type: 'object', properties: {}, additionalProperties: false },
    annotations: { readOnlyHint: true },
    run: listProjects,
  },
  {
    name: 'list_tasks',
    title: 'List tasks',
    description: "Tasks of Planner's projects (all projects, or one), from Notion, ClickUp and Google Tasks, with their status, planning and deadline. Open tasks only unless include_done.",
    inputSchema: {
      type: 'object',
      properties: {
        project: { type: 'string', description: 'A project_id or project name from list_projects.' },
        query: { type: 'string', description: 'Only tasks whose title has this text.' },
        include_done: { type: 'boolean', description: 'Also completed tasks (recent ones).' },
      },
      additionalProperties: false,
    },
    annotations: { readOnlyHint: true },
    run: listTasks,
  },
  {
    name: 'get_running_timers',
    title: 'Get running timers',
    description: "The timers that run now in the projects' Notion time databases.",
    inputSchema: { type: 'object', properties: { project: { type: 'string', description: 'Only this project (id or name).' } }, additionalProperties: false },
    annotations: { readOnlyHint: true },
    run: getRunningTimers,
  },
  {
    name: 'start_timer',
    title: 'Start timer',
    description: "Starts a timer in a project's Notion time database, optionally linked to a Notion task. As in Planner, running timers stop first unless keep_running.",
    inputSchema: {
      type: 'object',
      properties: {
        project: { type: 'string', description: 'A project_id or project name from list_projects.' },
        description: { type: 'string', description: "Default: the linked task's title." },
        task_id: { type: 'string', description: 'A Notion task_id from list_tasks.' },
        keep_running: { type: 'boolean', description: 'Keep the timers that run now.' },
      },
      required: ['project'],
      additionalProperties: false,
    },
    annotations: { readOnlyHint: false, destructiveHint: false, idempotentHint: false },
    run: startTimer,
  },
  {
    name: 'stop_timer',
    title: 'Stop timer',
    description: "Stops the running timer (or the one named), rounded like Planner does for the project, and marks it done.",
    inputSchema: {
      type: 'object',
      properties: {
        entry_id: { type: 'string', description: 'entry_id from get_running_timers; needed when more than one runs.' },
        project: { type: 'string', description: 'Only look in this project (id or name).' },
        description: { type: 'string', description: 'Set the description as it stops.' },
        end: { type: 'string', description: `When it stopped. Default: now. ${DATE_TEXT}` },
      },
      additionalProperties: false,
    },
    annotations: { readOnlyHint: false, destructiveHint: false, idempotentHint: false },
    run: stopTimer,
  },
  ...routineTools({ ToolError }),
];

/** The tool list as MCP's tools/list gives it (without the code). */
export const toolList = () => TOOLS.map(({ run, ...tool }) => tool);
