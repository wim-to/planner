// Calendar sync for Planner ("Agendasynchronisatie"): copies events from source calendars into a
// destination calendar, on a schedule, without any app being open. A port of the owner's Apps
// Script "Calendar Sync" with the same settings (settings key `calsync`) and the same label in the
// copies' description (`<SYNC_TAG> <iCalUID>`), so copies made by the Apps Script are taken over.
//
//   PUT    /calsync/token  {refresh_token}  turn automatic sync on: keeps the Google refresh token,
//                                          encrypted, so the scheduled run can sign in by itself
//   DELETE /calsync/token                   turn it off: the token is wiped
//   GET    /calsync/status                  {enabled, lastRun, result}
//   POST   /calsync/run                     run now with the caller's own access token
//   POST   /calsync/clear {calendarId}      delete the copies made by the sync in a saved destination
//
// All of them take `Authorization: Bearer <Google access token>` like /sync. The cron (every 15
// minutes) runs every account whose frequency is due, within a budget of Google API calls (the
// Workers Free plan allows 50 per run). A run that stops at the budget continues on the next tick.

import { patchTimes } from '../../windows/src/lib/google.js';
import { exchangeToken } from './oauth.js';
import { googleUser, readDoc } from './sync.js';

export const API = 'https://www.googleapis.com/calendar/v3';
export const DEFAULT_BUDGET = 45;
export const FREQUENCIES = [0, 15, 30, 60, 1440];
const DAY_MS = 24 * 60 * 60 * 1000;
export const stateKey = (sub) => `cs:u:${sub}`;
/** The outcome of the last run, apart from the token: a run never writes the token's own key. */
export const runKey = (sub) => `cs:run:${sub}`;
const lockKey = (sub) => `cs:lock:${sub}`;

const json = (status, body) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' },
  });

async function aesKey(secret) {
  const raw = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(`planner-calsync:${secret}`));
  return crypto.subtle.importKey('raw', raw, 'AES-GCM', false, ['encrypt', 'decrypt']);
}
const b64 = (bytes) => btoa(String.fromCharCode(...new Uint8Array(bytes)));
const unb64 = (text) => Uint8Array.from(atob(text), (c) => c.charCodeAt(0));

export async function seal(plain, secret) {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const data = await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, await aesKey(secret), new TextEncoder().encode(plain));
  return `${b64(iv)}.${b64(data)}`;
}

export async function unseal(sealed, secret) {
  try {
    const [iv, data] = String(sealed).split('.');
    const plain = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: unb64(iv) }, await aesKey(secret), unb64(data));
    return new TextDecoder().decode(plain);
  } catch {
    return null;
  }
}

const toInt = (value) => Math.max(0, parseInt(value, 10) || 0);
export const bufferMs = (hours, minutes) => (toInt(hours) * 60 + toInt(minutes)) * 60 * 1000;
const escapeRegExp = (text) => String(text).replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
const isAllDay = (event) => Boolean(event.start && event.start.date);
/** Start of an event in ms; all-day dates count from midnight UTC (only used for matching). */
export const startMs = (event) => (isAllDay(event) ? Date.parse(`${event.start.date}T00:00:00Z`) : Date.parse(event.start.dateTime));

/**
 * Finds the label and iCalUID of a copy made with one of `tags`. Only at the start of the
 * description, where copyOf puts it (Google may have wrapped it in HTML), as in the Apps Script: an
 * event that merely mentions the label, such as a meeting with a copy's text pasted into its notes,
 * is no copy and is never changed or deleted.
 */
const copyPattern = (tags) => new RegExp(`^\\s*(?:<[^>]*>\\s*)*(?:${tags.map(escapeRegExp).join('|')})\\s*(<[^<>\\s]*@[^<>\\s]*>|[^\\s<]+)`);

/** An event's iCalUID as it is written in a copy: one with a space or "<" (other software makes those) in a form copyPattern reads back whole. */
export const uidIn = (event) => (/[\s<]/.test(event.iCalUID || '') ? encodeURIComponent(event.iCalUID) : event.iCalUID);

/** The destination event (Calendar API body) for one source event. */
export function copyOf(source, config, tag) {
  let summary = source.summary || '';
  let description = source.description || '';
  let location = source.location || '';
  let visibility = 'default';
  const transparency =
    config.transparencyOverride === 'busy' ? 'opaque' : config.transparencyOverride === 'free' ? 'transparent' : source.transparency || 'opaque';
  if (config.syncMode === 'private') {
    visibility = 'private';
  } else {
    if (config.syncMode === 'custom') {
      if (config.titleMode === 'prefix') summary = (config.titleContent || '') + summary;
      if (config.titleMode === 'replace') summary = config.titleContent || '';
      if (config.stripDescription) description = '';
      if (config.stripLocation) location = '';
    }
    if (config.visibilityOverride === 'private') visibility = 'private';
    else if (config.visibilityOverride === 'public') visibility = 'public';
    else if (config.visibilityOverride === 'source') visibility = source.visibility || 'default';
  }
  const body = {
    summary,
    description: `${tag} ${uidIn(source)}${description ? `\n\n${description}` : ''}`,
    location,
    visibility,
    transparency,
  };
  if (isAllDay(source)) {
    body.start = { date: source.start.date };
    body.end = { date: source.end.date };
  } else {
    const before = bufferMs(config.bufferBeforeH, config.bufferBeforeM);
    const after = bufferMs(config.bufferAfterH, config.bufferAfterM);
    body.start = { dateTime: new Date(Date.parse(source.start.dateTime) - before).toISOString() };
    body.end = { dateTime: new Date(Date.parse(source.end.dateTime) + after).toISOString() };
  }
  if (config.color && config.syncMode !== 'private') body.colorId = String(config.color);
  return body;
}

/** The calendar date (YYYY-MM-DD) of a moment in a time zone; UTC when the zone is unknown. */
function localDate(ms, timeZone) {
  const format = (zone) => new Intl.DateTimeFormat('en-CA', { timeZone: zone, year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date(ms));
  try {
    return format(timeZone || 'UTC');
  } catch {
    return format('UTC');
  }
}

/**
 * Whether the copy of a source event falls in [min, max), the part of the destination a run reads.
 * A timed copy is wider than its source by the buffers, so a source that just ended can still have
 * a running copy. All-day events get no buffer and count in the source calendar's time zone.
 */
export function copyInWindow(source, config, min, max, timeZone) {
  if (!source.start || !source.end) return true;
  if (isAllDay(source)) return localDate(min, timeZone) < source.end.date && source.start.date <= localDate(max, timeZone);
  const start = Date.parse(source.start.dateTime) - bufferMs(config.bufferBeforeH, config.bufferBeforeM);
  const end = Date.parse(source.end.dateTime) + bufferMs(config.bufferAfterH, config.bufferAfterM);
  return end > min && start < max;
}

const sameTime = (a, b) => (a.date || null) === (b.date || null) && (a.date ? true : Date.parse(a.dateTime) === Date.parse(b.dateTime));

/** The fields of `existing` that differ from `wanted`, or null when nothing changed. */
export function patchFor(existing, wanted) {
  const patch = {};
  for (const field of ['summary', 'description', 'location']) if ((existing[field] || '') !== wanted[field]) patch[field] = wanted[field];
  if ((existing.visibility || 'default') !== wanted.visibility) patch.visibility = wanted.visibility;
  if ((existing.transparency || 'opaque') !== wanted.transparency) patch.transparency = wanted.transparency;
  if (!sameTime(existing.start || {}, wanted.start) || !sameTime(existing.end || {}, wanted.end)) {
    patch.start = wanted.start;
    patch.end = wanted.end;
  }
  if (wanted.colorId && existing.colorId !== wanted.colorId) patch.colorId = wanted.colorId;
  return Object.keys(patch).length ? patch : null;
}

/** The source calendars of a job. */
const sourceIds = (job) => (Array.isArray(job.SOURCES) ? job.SOURCES : []).filter((s) => s && typeof s.id === 'string').map((s) => s.id);

/** Every calendar whose events can end up in `calendarId` through the jobs, over any number of steps. */
function upstreamOf(calendarId, jobs) {
  const found = new Set();
  const queue = [calendarId];
  while (queue.length) {
    const id = queue.pop();
    for (const job of jobs) {
      if (job.DESTINATION_CALENDAR_ID !== id) continue;
      for (const source of sourceIds(job)) {
        if (found.has(source)) continue;
        found.add(source);
        queue.push(source);
      }
    }
  }
  return found;
}

/**
 * Whether `source`, an event of calendar `calendarId`, is a copy that already comes from the
 * destination `dest`: with a sync in both directions copying it back would double the event there on
 * every run. A copy of another calendar's event still goes on to `dest`, except in a circle of three
 * or more calendars, where a copy doesn't tell where it started.
 */
export function comesBack(source, calendarId, dest, jobs, destUids) {
  const description = source.description || '';
  for (const job of jobs) {
    if (job.DESTINATION_CALENDAR_ID !== calendarId) continue;
    const match = description.match(copyPattern([job.SYNC_TAG]));
    if (!match) continue;
    if (destUids.has(match[1])) return true;
    const from = sourceIds(job).filter((id) => id !== calendarId);
    if (from.includes(dest) ? from.every((id) => id === dest) : from.some((id) => upstreamOf(id, jobs).has(dest))) return true;
  }
  return false;
}

/**
 * Whether [event] of source calendar [calendarId] is one its owner won't be at: declined, or no
 * event at all but a birthday or a working location (audit 2026-12-23, round 4: a declined meeting
 * still kept the other calendar busy).
 */
export function notAttended(event, calendarId) {
  if (event.eventType === 'birthday' || event.eventType === 'workingLocation') return true;
  const own = String(calendarId || '').toLowerCase();
  return (event.attendees || []).some((a) => (a.self || (a.email || '').toLowerCase() === own) && a.responseStatus === 'declined');
}

/**
 * Works out what one job has to do: which copies to create, patch and delete.
 * `destEvents` are the destination's events in the window, `sources` is
 * [{config, events, ok, fits}] per source calendar (ok=false when it could not be read; fits(event)
 * says whether a copy that isn't there may be made, always when left out), `jobs` all of the
 * account's jobs, whose copies are recognised in the sources, and `ended` the destination's events
 * that are just over: their longer copies elsewhere can still be running, and a copy among them moves
 * along when its event was made longer or moved to later. One that stays over is left alone.
 */
export function planJob(job, destEvents, sources, jobs = [job], ended = []) {
  const tag = job.SYNC_TAG;
  // The copy's description is `<tag> <iCalUID>`, then a blank line and the source's own description.
  const regex = copyPattern([tag]);
  const managed = new Map();
  const remove = [];
  for (const event of destEvents) {
    const match = (event.description || '').match(regex);
    if (!match) continue;
    const key = `${startMs(event)}-${match[1]}`;
    if (managed.has(key)) remove.push(event.id); // a second copy of the same source event
    else managed.set(key, event);
  }
  const listed = new Set(destEvents.map((event) => event.id));
  const over = new Map();
  for (const event of ended) {
    const match = !listed.has(event.id) && (event.description || '').match(regex);
    if (match) over.set(`${startMs(event)}-${match[1]}`, event);
  }
  let create = [];
  const patch = [];
  const uids = new Map(); // each new copy's iCalUID
  const before = new Map(); // where the copy of a moved occurrence was, by its new copy
  // The same meeting can be in two source calendars (both invited): one copy is enough.
  const handled = new Set();
  const destUids = new Set([...destEvents, ...ended].map(uidIn).filter(Boolean));
  let allOk = true;
  for (const { config, events, ok, fits = () => true } of sources) {
    if (!ok) {
      allOk = false;
      continue;
    }
    for (const source of events) {
      if (source.status === 'cancelled' || !source.start) continue;
      if ((source.description || '').includes(tag)) continue;
      if (comesBack(source, config.id, job.DESTINATION_CALENDAR_ID, jobs, destUids)) continue;
      if (notAttended(source, config.id)) continue;
      if (config.skipFreeEvents && source.transparency === 'transparent') continue;
      const wanted = copyOf(source, config, tag);
      const key = `${startMs(wanted)}-${uidIn(source)}`;
      if (handled.has(key)) continue;
      handled.add(key);
      const existing = managed.get(key) || over.get(key);
      if (existing) {
        managed.delete(key);
        over.delete(key);
        const changes = patchFor(existing, wanted);
        if (changes) patch.push({ id: existing.id, body: changes });
      } else if (fits(source)) {
        create.push(wanted);
        uids.set(wanted, uidIn(source));
        const first = source.recurringEventId ? source.originalStartTime : null;
        if (source.recurringEventId) before.set(wanted, first ? startMs(copyOf({ ...source, start: first, end: first }, config, tag)) : null);
      }
    }
  }
  // Leftovers are only removed when every source was read completely; otherwise a source that was
  // briefly unreachable would make its copies look orphaned.
  if (allOk) {
    // A moved event: its copy moves along and keeps its id, so a task linked to it and its own
    // reminders stay. Only one for one: the occurrences of a series share their iCalUID. An occurrence
    // also has to come from that copy's time: a cancelled one is no match for one new in the window.
    const uidOf = (event) => event.description.match(regex)[1];
    const only = (list, of) => {
      const seen = new Map();
      for (const one of list) seen.set(of(one), seen.has(of(one)) ? null : one);
      return seen;
    };
    const fresh = only(create, (body) => uids.get(body));
    const moved = new Set();
    for (const [uid, event] of [...only([...managed.values()], uidOf), ...only([...over.values()], uidOf)]) {
      const wanted = event && fresh.get(uid);
      if (!wanted || moved.has(wanted) || (before.has(wanted) && before.get(wanted) !== startMs(event))) continue;
      moved.add(wanted);
      managed.delete(`${startMs(event)}-${uid}`);
      patch.push({ id: event.id, body: patchFor(event, wanted) });
    }
    create = create.filter((body) => !moved.has(body));
  }
  if (allOk) for (const event of managed.values()) remove.push(event.id);
  return { create, patch, remove };
}

/** Jobs from the synced settings that can run (a destination and a label). */
export function runnableJobs(calsync) {
  const jobs = calsync && Array.isArray(calsync.jobs) ? calsync.jobs : [];
  return jobs.filter((job) => job && typeof job.DESTINATION_CALENDAR_ID === 'string' && job.DESTINATION_CALENDAR_ID && typeof job.SYNC_TAG === 'string' && job.SYNC_TAG.length >= 3);
}

/**
 * The jobs with the same destination and label together, in their order. They have to be planned as
 * one: apart, each would see the other's copies as leftovers and delete them on every run.
 */
export function jobGroups(jobs) {
  const groups = new Map();
  for (const job of jobs) {
    const key = JSON.stringify([job.DESTINATION_CALENDAR_ID, job.SYNC_TAG]);
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(job);
  }
  return [...groups.values()];
}

const daysOf = (job) => Math.max(1, parseInt(job.SYNC_DAYS, 10) || 90);

const RETRY_MINUTES = 30;

/** Whether a scheduled run is due for an account (one minute of slack for the cron's timing). */
export function isDue(calsync, state, now) {
  const frequency = Number(calsync && calsync.frequency) || 0;
  if (!FREQUENCIES.includes(frequency) || frequency === 0 || !state || !state.rt) return false;
  if (state.result && state.result.incomplete) return true;
  // A run Google didn't answer is tried again within half an hour, not only the next day.
  const wait = state.result && (state.result.error === 'service_error' || state.result.retry) ? Math.min(frequency, RETRY_MINUTES) : frequency;
  return !state.lastRun || now - state.lastRun >= wait * 60 * 1000 - 60 * 1000;
}

class BudgetSpent extends Error {}
/** After this many refused writes in a row a job writes nothing more in this run. */
const MAX_REFUSED = 3;

/** fetch with a counter: throws BudgetSpent instead of going over the budget. */
function budgeted(fetchImpl, accessToken, budget) {
  const counter = { left: budget, used: 0 };
  const call = async (path, init = {}) => {
    if (counter.left <= 0) throw new BudgetSpent();
    counter.left -= 1;
    counter.used += 1;
    const headers = { Authorization: `Bearer ${accessToken}`, Accept: 'application/json' };
    if (init.body) headers['Content-Type'] = 'application/json';
    const response = await fetchImpl(`${API}${path}`, { ...init, headers });
    // Too many calls (also a 403 with that reason) or trouble at Google: a next run soon can go well.
    if (response.status === 429 || response.status >= 500 || (response.status === 403 && /rateLimitExceeded/i.test(await response.clone().text().catch(() => '')))) counter.busy = true;
    return response;
  };
  return { call, counter };
}

const calPath = (id) => `/calendars/${encodeURIComponent(id)}/events`;

/**
 * All events of a calendar in [min, max) (single instances, or each series once), with the calendar's time zone as
 * `events.timeZone`; null when the calendar can't be read.
 */
async function listEvents(call, calendarId, min, max, { singleEvents = true } = {}) {
  const events = [];
  let pageToken = '';
  do {
    const query = new URLSearchParams({ timeMin: min.toISOString(), timeMax: max.toISOString(), singleEvents: String(singleEvents), maxResults: '2500' });
    if (pageToken) query.set('pageToken', pageToken);
    const response = await call(`${calPath(calendarId)}?${query}`);
    if (!response.ok) return null;
    const page = await response.json();
    events.push(...(page.items || []));
    if (typeof page.timeZone === 'string') events.timeZone = page.timeZone;
    pageToken = page.nextPageToken || '';
  } while (pageToken);
  return events;
}

/** Runs every job of one account. Returns {ok, incomplete, created, updated, deleted, failed}. */
export async function runAccount(calsync, accessToken, fetchImpl, { now = Date.now(), budget = DEFAULT_BUDGET } = {}) {
  const { call, counter } = budgeted(fetchImpl, accessToken, budget);
  const result = { ok: true, incomplete: false, created: 0, updated: 0, deleted: 0, failed: 0 };
  let refused = 0;
  const write = async (path, init, field) => {
    if (refused >= MAX_REFUSED) return;
    const response = await call(path, init);
    if (response.ok || (init.method === 'DELETE' && (response.status === 404 || response.status === 410))) result[field] += 1;
    else result.failed += 1;
    // A calendar this account may not write to (any more) would use up the calls of every job after it.
    refused = response.status === 403 || response.status === 404 ? refused + 1 : 0;
  };
  try {
    const jobs = runnableJobs(calsync);
    for (const group of jobGroups(jobs)) {
      const [job] = group;
      const min = new Date(now);
      const max = new Date(now + Math.max(...group.map(daysOf)) * DAY_MS);
      const dest = job.DESTINATION_CALENDAR_ID;
      const destEvents = await listEvents(call, dest, min, max);
      if (!destEvents) {
        result.ok = false;
        continue;
      }
      // With a buffer after it, a copy of an event here runs on in another calendar when the event is
      // over: without that event it would be taken for one from elsewhere and be copied back.
      const longest = (list) => Math.max(0, ...list.flatMap((one) => (Array.isArray(one.SOURCES) ? one.SOURCES : []).map((config) => (config ? bufferMs(config.bufferAfterH, config.bufferAfterM) : 0))));
      // A copy that is over is needed too: its event can still be made longer, or moved to a later day.
      const longer = Math.max(DAY_MS, longest(jobs) + longest(group));
      const ended = await listEvents(call, dest, new Date(now - longer), min);
      if (!ended) {
        result.ok = false;
        continue;
      }
      const sources = [];
      const configs = group.flatMap((one) => (Array.isArray(one.SOURCES) ? one.SOURCES : []).map((config) => ({ config, until: now + daysOf(one) * DAY_MS })));
      for (const { config, until: end } of configs) {
        if (!config || typeof config.id !== 'string' || config.id === dest) continue;
        // Read wider by this source's buffers, then keep the events whose copy is in the window.
        // A day wider still: an all-day event begins and ends at another moment in each time zone.
        const from = new Date(now - bufferMs(config.bufferAfterH, config.bufferAfterM) - DAY_MS);
        const until = new Date(end + bufferMs(config.bufferBeforeH, config.bufferBeforeM) + DAY_MS);
        const events = await listEvents(call, config.id, from, until);
        // A copy stays while its day runs in one of the two zones, and is made while it runs in both:
        // otherwise the destination no longer lists it and every run would make another one.
        const here = (event) => copyInWindow(event, config, now, end, events.timeZone);
        const there = (event) => copyInWindow(event, config, now, end, destEvents.timeZone);
        sources.push({ config, events: events ? events.filter((event) => here(event) || there(event)) : [], ok: Boolean(events), fits: (event) => here(event) && there(event) });
        if (!events) result.ok = false;
      }
      const plan = planJob(job, destEvents, sources, jobs, ended);
      const none = '?sendUpdates=none';
      refused = 0;
      for (const body of plan.create) await write(`${calPath(dest)}${none}`, { method: 'POST', body: JSON.stringify(body) }, 'created');
      for (const { id, body } of plan.patch) await write(`${calPath(dest)}/${encodeURIComponent(id)}${none}`, { method: 'PATCH', body: JSON.stringify(patchTimes(body)) }, 'updated');
      for (const id of plan.remove) await write(`${calPath(dest)}/${encodeURIComponent(id)}${none}`, { method: 'DELETE' }, 'deleted');
    }
  } catch (error) {
    if (!(error instanceof BudgetSpent)) throw error;
    result.incomplete = true;
  }
  if (result.failed) result.ok = false;
  if (counter.busy && !result.ok) result.retry = true;
  result.calls = counter.used;
  return result;
}

/** Deletes the sync's own copies (label in the description) from a saved destination. */
export async function clearCopies(calsync, calendarId, accessToken, fetchImpl, { budget = DEFAULT_BUDGET } = {}) {
  const tags = [...new Set(runnableJobs(calsync).filter((j) => j.DESTINATION_CALENDAR_ID === calendarId).map((j) => j.SYNC_TAG))];
  if (!tags.length) return { status: 404, body: { error: 'not_a_destination' } };
  const { call } = budgeted(fetchImpl, accessToken, budget);
  let deleted = 0;
  let refused = 0;
  let more = false;
  try {
    // The sync's copies are single events: a series somebody made there is listed once, not per day until 2100.
    const events = await listEvents(call, calendarId, new Date('2000-01-01T00:00:00Z'), new Date('2100-01-01T00:00:00Z'), { singleEvents: false });
    if (!events) return { status: 502, body: { error: 'calendar_unreachable' } };
    const regex = copyPattern(tags);
    for (const event of events) {
      if (!regex.test(event.description || '')) continue;
      const response = await call(`${calPath(calendarId)}/${encodeURIComponent(event.id)}?sendUpdates=none`, { method: 'DELETE' });
      if (response.ok || response.status === 404 || response.status === 410) deleted += 1;
      else refused += 1;
    }
  } catch (error) {
    if (!(error instanceof BudgetSpent)) throw error;
    more = true;
  }
  // Nothing went and Google refuses the rest: said as an error, not as finished.
  if (refused && !deleted) return { status: 502, body: { error: 'calendar_unreachable' } };
  return { status: 200, body: { deleted, more: more || refused > 0 } };
}

const budgetOf = (env) => Math.max(5, parseInt(env.CALSYNC_BUDGET, 10) || DEFAULT_BUDGET);

async function readSettings(env, sub) {
  const doc = await readDoc(env, sub, 'settings');
  return (doc && doc.data && doc.data.calsync) || null;
}

/** The token and the last run together; the run was kept with the token before 2026-12-22. */
async function readState(env, sub) {
  const [state, run] = [await env.SYNC.get(stateKey(sub), 'json'), await env.SYNC.get(runKey(sub), 'json')];
  return { ...state, ...run };
}

/**
 * Saves the outcome of a run under its own key: turning the sync off during a run must not bring
 * the token back, also when Workers KV still shows the old value here. `dropToken` is the sealed
 * token Google refused; it is only removed while it is still the stored one. Nothing is written for
 * an account whose data was deleted meanwhile (forget.js): `started` says the run began under a
 * lock, which goes with that data; without a lock the token has to be there still.
 */
async function saveRun(env, sub, lastRun, result, { dropToken = null, started = false } = {}) {
  const stored = await env.SYNC.get(stateKey(sub), 'json');
  if (started ? !(await env.SYNC.get(lockKey(sub))) : !stored) return;
  // Signed in again on another device meanwhile: the refusal was about the token before it.
  if (dropToken && (!stored || stored.rt !== dropToken)) return;
  if (dropToken) await env.SYNC.delete(stateKey(sub));
  await env.SYNC.put(runKey(sub), JSON.stringify({ lastRun, result }));
}

/** A short-lived lock so a manual run and a scheduled run of the same account don't overlap. */
async function withLock(env, sub, now, work) {
  const held = await env.SYNC.get(lockKey(sub), 'json');
  if (held && held.until > now) return null;
  await env.SYNC.put(lockKey(sub), JSON.stringify({ until: now + 5 * 60 * 1000 }), { expirationTtl: 300 });
  try {
    return await work();
  } finally {
    // Workers KV takes one write per second for a key, so a very short run can be refused here: its
    // outcome still counts, and the lock ends by itself.
    await Promise.resolve(env.SYNC.delete(lockKey(sub))).catch(() => {});
  }
}

/** Turns the server's calendar sync off and forgets its last run (forget.js). */
export async function forgetCalsync(env, sub) {
  // The lock too: a run still under way then writes nothing back (saveRun).
  await env.SYNC.delete(lockKey(sub));
  await env.SYNC.delete(stateKey(sub));
  await env.SYNC.delete(runKey(sub));
}

export async function handleCalsync(request, env, fetchImpl = fetch, now = Date.now()) {
  const path = new URL(request.url).pathname;
  const route = `${request.method} ${path}`;
  const known = ['PUT /calsync/token', 'DELETE /calsync/token', 'GET /calsync/status', 'POST /calsync/run', 'POST /calsync/clear'];
  if (!known.includes(route)) return json(/^\/calsync\/(token|status|run|clear)$/.test(path) ? 405 : 404, { error: 'not_found' });
  if (!env.SYNC || !env.STATE_SECRET) return json(503, { error: 'not_configured' });
  const sub = await googleUser(request, env, fetchImpl, now);
  if (!sub) return json(401, { error: 'unauthorized' });
  const accessToken = /^Bearer\s+(\S+)$/.exec(request.headers.get('Authorization'))[1];

  if (route === 'GET /calsync/status') {
    const state = await readState(env, sub);
    return json(200, { enabled: Boolean(state.rt), lastRun: state.lastRun || null, result: state.result || null });
  }

  if (route === 'DELETE /calsync/token') {
    await env.SYNC.delete(stateKey(sub));
    await env.SYNC.delete(runKey(sub));
    return json(200, { enabled: false });
  }

  if (route === 'PUT /calsync/token') {
    const body = await request.json().catch(() => ({}));
    const refreshToken = body && body.refresh_token;
    if (typeof refreshToken !== 'string' || !refreshToken || refreshToken.length > 2048) return json(400, { error: 'invalid_request' });
    // The refresh token must work and belong to the same Google account as the caller.
    const renewed = await exchangeToken('google', env, { grant_type: 'refresh_token', refresh_token: refreshToken }, fetchImpl);
    if (renewed.status !== 200) return json(renewed.status, { error: renewed.body.error });
    const owner = await googleUser(new Request(request.url, { headers: { Authorization: `Bearer ${renewed.body.access_token}` } }), env, fetchImpl, now);
    if (owner !== sub) return json(400, { error: 'wrong_account' });
    await env.SYNC.put(stateKey(sub), JSON.stringify({ rt: await seal(refreshToken, env.STATE_SECRET) }));
    // The last run was with the sign-in before this one: "sign in again" goes, and the next tick runs.
    await env.SYNC.delete(runKey(sub));
    return json(200, { enabled: true });
  }

  const calsync = await readSettings(env, sub);

  if (route === 'POST /calsync/run') {
    const result = await withLock(env, sub, now, async () => {
      const outcome = await runAccount(calsync, accessToken, fetchImpl, { now, budget: budgetOf(env) });
      await saveRun(env, sub, now, outcome, { started: true });
      return outcome;
    });
    if (!result) return json(409, { error: 'busy' });
    return json(200, result);
  }

  // POST /calsync/clear
  const body = await request.json().catch(() => ({}));
  if (!body || typeof body.calendarId !== 'string') return json(400, { error: 'invalid_request' });
  const cleared = await withLock(env, sub, now, () => clearCopies(calsync, body.calendarId, accessToken, fetchImpl, { budget: budgetOf(env) }));
  if (!cleared) return json(409, { error: 'busy' });
  return json(cleared.status, cleared.body);
}

/** Cron: runs every account whose schedule is due, as long as the budget lasts. */
export async function scheduledCalsync(env, fetchImpl = fetch, now = Date.now()) {
  if (!env.SYNC || !env.STATE_SECRET) return { ran: 0 };
  const accounts = [];
  let cursor;
  do {
    const page = await env.SYNC.list({ prefix: 'cs:u:', cursor });
    for (const { name } of page.keys) {
      const sub = name.slice('cs:u:'.length);
      accounts.push({ sub, lastRun: (await readState(env, sub)).lastRun || 0 });
    }
    cursor = page.list_complete ? undefined : page.cursor;
  } while (cursor);
  // The longest waiting first, so a budget that runs out never skips the same accounts every time.
  accounts.sort((a, b) => a.lastRun - b.lastRun);
  let ran = 0;
  let budget = budgetOf(env);
  for (const { sub } of accounts) {
    if (budget < 5) return { ran };
    let calsync;
    try {
      calsync = await readSettings(env, sub);
    } catch {
      // Its settings can't be read now: the next tick tries again, the accounts after it go on.
      continue;
    }
    // Read now, not with the list: the sync may have been turned off during the runs before this one.
    const state = await readState(env, sub);
    if (!isDue(calsync, state, now)) continue;
    const refreshToken = await unseal(state.rt, env.STATE_SECRET);
    let renewed;
    try {
      renewed = refreshToken
        ? await exchangeToken('google', env, { grant_type: 'refresh_token', refresh_token: refreshToken }, fetchImpl)
        : { status: 400, body: { error: 'invalid_grant' } };
    } catch {
      // Google can't be reached: noted for this account, and the ones after it still get their turn.
      renewed = { status: 502, body: { error: 'service_error' } };
    }
    budget -= 1;
    if (renewed.status !== 200) {
      // A revoked or expired sign-in: stop and let the app ask to turn the sync on again.
      const refused = renewed.body.error === 'invalid_grant';
      await saveRun(env, sub, now, { ok: false, error: refused ? 'reauth' : 'service_error' }, { dropToken: refused ? state.rt : null });
      continue;
    }
    // One account's trouble (a network error, an answer that can't be read) must not stop the
    // accounts after it.
    let result;
    try {
      result = await withLock(env, sub, now, async () => {
        const outcome = await runAccount(calsync, renewed.body.access_token, fetchImpl, { now, budget });
        await saveRun(env, sub, now, outcome, { started: true });
        return outcome;
      });
    } catch {
      budget -= 1;
      // The accounts after this one get their turn, also when this can't be written.
      await saveRun(env, sub, now, { ok: false, error: 'service_error' }).catch(() => {});
      continue;
    }
    if (!result) continue;
    budget -= result.calls;
    ran += 1;
  }
  return { ran };
}
