// Time tracking rules (spec section 5), the same as Time Tracker for Notion so both apps adopt
// each other's timers. A timer is a page in the project's time-entries database.

import { hm, offsetISO, ymd } from './dates.js';
import { extraValuesFromPage } from './extraFields.js';
import { notionFacets, pageKey } from './facets.js';
import { taskKey } from './planning.js';
import { pagePeople } from './people.js';
import { DATE_FORMATS, formatDate } from './format.js';
import { withoutHidden } from './projectFilter.js';
import { acctOf } from './settings.js';

/** The date title Time Tracker gave an entry without description; Planner reads it as empty. */
export const fallbackTitle = (start, dateFormat = DATE_FORMATS[0]) => formatDate(start, dateFormat);

/** True when `title` is such a date title of the entry (any of Time Tracker's date formats): it reads as empty. */
export function isFallbackTitle(title, start) {
  const t = String(title || '').trim();
  return !!t && !!start && DATE_FORMATS.some((f) => formatDate(start, f) === t);
}

// An empty description is an empty title (Wim, 2026-12-06), no longer Time Tracker's date title.
const titleValue = (description) => ({ title: [{ type: 'text', text: { content: String(description || '').trim() } }] });

/**
 * The title of a new entry (a timer started or time saved): its description, else the title of
 * the task it is linked to, else empty (Wim, 2026-12-06). Android `TimeTracking.newEntryTitle`.
 */
export function newEntryTitle(description, taskTitle) {
  return String(description || '').trim() || String(taskTitle || '').trim();
}

const MIN = 60000;
const roundTo = (ms, step) => Math.round(ms / (step * MIN)) * step * MIN;

/**
 * Rounds a stopped entry like Time Tracker: start and end to the nearest step, at least one
 * step long. Step 0 keeps the times (whole minutes).
 */
export function roundEntry(start, end, step) {
  const s = start.getTime();
  const e = Math.max(end.getTime(), s);
  if (!step) return { start: new Date(Math.floor(s / MIN) * MIN), end: new Date(Math.max(Math.floor(e / MIN) * MIN, Math.floor(s / MIN) * MIN)) };
  const rs = roundTo(s, step);
  let re = roundTo(e, step);
  if (re - rs < step * MIN) re = rs + step * MIN;
  return { start: new Date(rs), end: new Date(re) };
}

// Words in the six app languages (nl, en, de, fr, es, it) that name each field or status value.
const RUNNING_RE = /lopend|loopt|running|bezig|actief|active|in progress|gestart|started|läuft|laufend|aktiv|gestartet|en cours|actif|commencé|en curso|activo|iniciado|in corso|attivo|avviato/i;
const DONE_RE = /klaar|done|gestopt|afgerond|stopped|complete|voltooid|finished|beëindigd|fertig|erledigt|gestoppt|beendet|abgeschlossen|terminé|arrêté|fini|achevé|terminado|detenido|completado|finalizado|terminato|fermato|completato|concluso/i;
const DATE_RE = /^(datum|date|tijd|time|wanneer|when|periode|period|zeit|zeitraum|période|temps|fecha|tiempo|periodo|data|tempo)$/i;
const STATUS_RE = /status|staat|state|zustand|état|etat|estado|stato/i;
const TASK_RE = /taak|taken|task|aufgabe|tâche|tache|tarea|attività|compito/i;
const OPDRACHT_RE = /opdracht|assignment|job|klant|client|auftrag|kunde|mission|encargo|incarico|commessa/i;
// "Gefactureerd" (Wim, 2026-12-08): invoiced, never "factureerbaar" (billable) or "niet gefactureerd".
const INVOICED_RE = /gefactureerd|invoiced|billed|abgerechnet|fakturiert|in rechnung gestellt|facturé|facture envoyée|facturado|fatturato/i;
const NOT_INVOICED_RE = /\b(niet|not|un|nicht|non|no|sin|senza|pas)\b|unbilled|uninvoiced|nog te/i;

/** Whether a status value names an invoiced entry ("Gefactureerde tijdsregistratie"), in the six app languages. */
export const isInvoicedName = (name) => INVOICED_RE.test(name || '') && !NOT_INVOICED_RE.test(name || '');

/** The running, done and invoiced values guessed from a status property's options. */
function guessValues(options) {
  const running = options.find((n) => RUNNING_RE.test(n)) || options[0] || '';
  const invoiced = options.find((n) => n !== running && isInvoicedName(n)) || '';
  const rest = options.filter((n) => n !== running && n !== invoiced);
  const done = rest.find((n) => DONE_RE.test(n)) || rest[rest.length - 1] || '';
  return { running, done, invoiced };
}

/**
 * Guesses the time-tracking fields from a database schema
 * ({title, props: [{name, type, options: [{name}]}]}). Returns the settings `time` object
 * without db/rounding, or null when the database has no date or no status.
 */
export function detectTimeConfig(schema) {
  const props = schema.props || [];
  const of = (type) => props.filter((p) => p.type === type);
  const dates = of('date');
  const statuses = [...of('status'), ...of('select')];
  const date = dates.find((p) => DATE_RE.test(p.name)) || dates[0];
  const status = statuses.find((p) => STATUS_RE.test(p.name)) || statuses[0];
  if (!date || !status) return null;
  const { running, done, invoiced } = guessValues((status.options || []).map((o) => o.name));
  const relations = of('relation');
  const taskRelation = relations.find((p) => TASK_RE.test(p.name)) || null;
  const opdracht = relations.find((p) => p !== taskRelation && OPDRACHT_RE.test(p.name)) || null;
  const titleProp = schema.titleProp || (props.find((p) => p.type === 'title') || {}).name || '';
  return { title: titleProp, date: date.name, status: status.name, running, done, invoiced, taskRelation: taskRelation ? taskRelation.name : null, opdracht: opdracht ? opdracht.name : null };
}

/** What each time-tracking field can be set to, from a database schema (the settings drop-downs). */
export function timeFieldOptions(schema) {
  const props = (schema && schema.props) || [];
  const names = (...types) => props.filter((p) => types.includes(p.type)).map((p) => p.name);
  const statusOptions = Object.fromEntries(props.filter((p) => p.type === 'status' || p.type === 'select').map((p) => [p.name, (p.options || []).map((o) => o.name)]));
  return { title: names('title'), date: names('date'), status: Object.keys(statusOptions), statusOptions, relation: names('relation') };
}

/** The config after choosing another status property: its running, done and invoiced values are guessed again. */
export function withStatus(cfg, schema, status) {
  const guess = detectTimeConfig({ ...schema, props: (schema.props || []).filter((p) => !(p.type === 'status' || p.type === 'select') || p.name === status) });
  const invoiced = guess ? guess.invoiced : '';
  return { ...cfg, status, running: guess ? guess.running : '', done: guess ? guess.done : '', invoiced, invoiceOnStop: !!(invoiced && cfg.invoiceOnStop) };
}

/**
 * The status values that can mean "invoiced": every one but the running and the done value. Without
 * any, "Facturatie bijhouden" isn't offered. Android `TimeFields.invoicingChoices`.
 */
export function invoicingChoices(cfg, values) {
  return (values || []).filter((n) => n !== cfg.running && n !== cfg.done);
}

/**
 * "Facturatie bijhouden" (Wim, 2026-12-18): on picks the value that names an invoiced entry, else
 * the first of `invoicingChoices`; off clears it and "Meteen gefactureerd bij stoppen". `values`
 * are the status property's options. Android `TimeFields.withInvoicing`.
 */
export function withInvoicing(cfg, values, on) {
  if (!on) return { ...cfg, invoiced: '', invoiceOnStop: false };
  const list = invoicingChoices(cfg, values);
  return { ...cfg, invoiced: list.find(isInvoicedName) || list[0] || '' };
}

/**
 * "Timer aan taak koppelen" (Wim, 2026-12-18): on picks the relation that names a task, else the
 * first; off clears it and "Verplicht". `relations` are the database's relation properties.
 * Android `TimeFields.withTaskLink`.
 */
export function withTaskLink(cfg, relations, on) {
  if (!on) return { ...cfg, taskRelation: null, taskRequired: false };
  const list = relations || [];
  return { ...cfg, taskRelation: list.find((n) => TASK_RE.test(n)) || list[0] || null };
}

/**
 * The status a stopped entry gets: "Gefactureerd" when the project marks completed entries as
 * invoiced at once (Wim, 2026-12-08), else the done value. Android `TimeTracking.stoppedStatus`.
 */
export function stoppedStatus(cfg) {
  return cfg.invoiceOnStop && cfg.invoiced ? cfg.invoiced : cfg.done;
}

/** Whether any project has an invoiced status: only then does Tijd's filter offer "Gefactureerd". */
export function invoicingUsed(projects) {
  return (projects || []).some((p) => p && p.time && p.time.invoiced);
}

/**
 * Tijd without the invoiced entries when "Gefactureerd" is switched off in its filter (`show`
 * false, this device only; Wim, 2026-12-08).
 */
export function withoutInvoiced(entries, show = true) {
  return show === false ? entries.filter((e) => !e.invoiced) : entries;
}

const statusValue = (type, name) => (type === 'select' ? { select: { name } } : { status: { name } });
const relation = (ids) => ({ relation: ids.map((id) => ({ id })) });

/** Properties of a new running entry. */
export function startProperties(cfg, statusType, { description, start, taskPageId = null, opdrachtId = null, extra = {} }) {
  const props = {
    ...extra,
    [cfg.title]: titleValue(description),
    [cfg.date]: { date: { start: offsetISO(start) } },
    [cfg.status]: statusValue(statusType, cfg.running),
  };
  if (cfg.taskRelation && taskPageId) props[cfg.taskRelation] = relation([taskPageId]);
  if (cfg.opdracht && opdrachtId) props[cfg.opdracht] = relation([opdrachtId]);
  return props;
}

/**
 * Properties that undo a stop ("Ongedaan maken" after "Timer gestopt", Wim 2026-12-19): the exact
 * start again, no end and the running status, so the timer goes on as before (Android resumeProperties).
 */
export function resumeProperties(cfg, statusType, start) {
  return {
    [cfg.date]: { date: { start: offsetISO(start) } },
    [cfg.status]: statusValue(statusType, cfg.running),
  };
}

/** Properties that stop an entry: rounded range and the done status. */
export function stopProperties(cfg, statusType, { start, end, description, opdrachtId = null, extra = {} }) {
  const r = roundEntry(start, end, cfg.roundingMinutes);
  const props = {
    ...extra,
    [cfg.date]: { date: { start: offsetISO(r.start), end: offsetISO(r.end) } },
    [cfg.status]: statusValue(statusType, stoppedStatus(cfg)),
  };
  if (description !== undefined) props[cfg.title] = titleValue(description);
  if (cfg.opdracht && opdrachtId) props[cfg.opdracht] = relation([opdrachtId]);
  return props;
}

/**
 * Properties for editing an entry, running or not: description, start (and end when stopped), the
 * opdracht and the extra fields (`extra`, already Notion values). A running entry keeps its open
 * range and its running status. Edited times are kept as typed, without rounding. A field left
 * undefined is not written (the auto-save of a running timer writes only what changed).
 */
export function editProperties(cfg, { description, start, end = null, opdrachtId, extra = {} }) {
  const props = { ...extra };
  if (description !== undefined) props[cfg.title] = titleValue(description);
  if (start) props[cfg.date] = { date: end ? { start: offsetISO(start), end: offsetISO(end) } : { start: offsetISO(start) } };
  if (cfg.opdracht && opdrachtId !== undefined) props[cfg.opdracht] = relation(opdrachtId ? [opdrachtId] : []);
  return props;
}

/**
 * A timer of this project can't start without a linked task (Android `TimeTracking.taskMissing`):
 * "Verplicht" next to Relatie naar taak is on and `taskPageId` (a Notion task page) is empty.
 */
export function taskMissing(cfg, taskPageId) {
  return !!(cfg && cfg.taskRequired && cfg.taskRelation && !String(taskPageId || '').trim());
}

/**
 * ▶ on a task whose timer already runs (`running`, same project and task, starting now): a switch
 * would stop it only to start the same one again (Android `TimeTracking.sameTimer`).
 */
export function sameTimer(running, projectId, taskPageId, start = null) {
  return !!(running && !start && taskPageId && running.projectId === projectId && (running.taskIds || []).includes(taskPageId));
}

/**
 * Where a running timer ends when another one takes over that began earlier (`start`, "Starttijd"):
 * at that start, so the time in between counts once. Null: it ends now, also when the new one
 * began before it. Android: TimeTracking.handoverEnd.
 */
export function handoverEnd(running, start, now = new Date()) {
  const at = start && new Date(start).getTime();
  return at && running?.start && at >= new Date(running.start).getTime() + 1000 && at < now.getTime() ? new Date(at) : null;
}

/**
 * What blocks a stop: 'description' or 'opdracht' when required and missing, then 'extra' when a
 * required extra field is empty (`missingExtra`: their names), else null.
 */
export function stopBlocker(cfg, { description, opdrachtId, missingExtra = [] }) {
  if (cfg.descriptionRequired && !String(description || '').trim()) return 'description';
  if (cfg.opdracht && !opdrachtId) return 'opdracht';
  if (missingExtra.length) return 'extra';
  return null;
}

const plain = (rich) => (rich || []).map((r) => r.plain_text ?? r.text?.content ?? '').join('');

/**
 * A Notion date as a moment. A value without a time ('2026-12-04') is that day's start here, as the
 * Android app reads it (Dates.parse); `new Date('2026-12-04')` would be midnight in UTC, which is
 * 01:00 in Brussels and the evening before in New York.
 */
export function notionMoment(value) {
  const day = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value || '');
  return day ? new Date(+day[1], +day[2] - 1, +day[3]) : new Date(value);
}

const personId = (id) => String(id || '').replace(/-/g, '').toLowerCase();

/** Whether a page's entry runs. Where running and stopped share one status, an entry with an end has stopped. */
function pageRuns(p, cfg) {
  const date = p[cfg.date]?.date;
  const status = p[cfg.status]?.status?.name ?? p[cfg.status]?.select?.name ?? '';
  return !!date?.start && status === cfg.running && !(cfg.running === cfg.done && date.end);
}

/**
 * Whether a page of the time database may be shown as an entry here: all but another person's running
 * timer. In a database shared with others, a running entry whose person fields all hold only other
 * people than their defaults here is theirs: starting or stopping one here must not touch it. The
 * timer this device started or goes on with (`mine`, an id) always stays. Android
 * `TimeTracking.ownTimer`, the server's mcptools.js ownTimer.
 */
export function ownTimer(page, cfg, mine = null) {
  const p = page.properties || {};
  if (!pageRuns(p, cfg) || (mine && page.id === mine)) return true;
  const named = (cfg.extraProps || [])
    .map((ep) => ({ me: personId(String(ep.defaultValue || '').split(',')[0].trim()), people: p[ep.propName]?.people || [] }))
    .filter((f) => f.me && f.people.length > 0);
  return !named.length || named.some((f) => f.people.some((u) => personId(u && u.id) === f.me));
}

/**
 * Whether the projects `after` leave a timer of `entries` that runs now without the place it is
 * tracked in: its project deleted, or that project's time tracking off or somewhere else. Planner
 * could no longer show or stop it. Android `TimeTracking.losesTimer`.
 */
export function losesTimer(before, after, entries) {
  return entries.some((e) => {
    if (!e.running) return false;
    const [was, now] = [before, after].map((list) => list.find((p) => p.id === e.projectId));
    if (!was) return false;
    if (e.source === 'toggl') {
      const place = (x) => x && [acctOf(x), x.workspaceId, x.scope, x.id ?? null].join('|');
      return !!was.toggl && place(was.toggl) !== place(now?.toggl);
    }
    return !!was.time && was.time.db !== now?.time?.db;
  });
}

/** A time entry from a Notion page. */
export function entryFromPage(page, cfg, projectId) {
  const p = page.properties || {};
  const date = p[cfg.date]?.date;
  const statusName = p[cfg.status]?.status?.name ?? p[cfg.status]?.select?.name ?? '';
  const ids = (name) => (name && p[name]?.relation ? p[name].relation.map((r) => r.id) : []);
  const start = date?.start ? notionMoment(date.start) : null;
  const title = plain(p[cfg.title]?.title);
  const running = pageRuns(p, cfg);
  return {
    id: page.id,
    projectId,
    url: page.url,
    description: isFallbackTitle(title, start) ? '' : title,
    start,
    end: date?.end ? notionMoment(date.end) : null,
    running,
    // Its own status: a filter on Tijd (Wim, 2026-12-06).
    status: statusName,
    // "Gefactureerd" (Wim, 2026-12-08): Tijd's filter can leave these out.
    invoiced: !!cfg.invoiced && statusName === cfg.invoiced && !running,
    taskIds: ids(cfg.taskRelation),
    opdrachtIds: ids(cfg.opdracht),
    extraValues: extraValuesFromPage(page, cfg.extraProps),
    // The names the page carries for its people (an extra field of type people shows them).
    people: pagePeople(p),
    // Filter values of the page's other properties (Tijd's filter); its own status is `status` above.
    facets: notionFacets(p, [cfg.status, cfg.running, cfg.done].filter(Boolean)),
    // As Notion said the fields Planner writes, for a change that has to wait (lib/outboxFields.js).
    seen: { properties: Object.fromEntries([cfg.title, cfg.date, cfg.status, cfg.taskRelation, cfg.opdracht, ...(cfg.extraProps || []).map((x) => x.propName)].filter((k) => k && p[k]).map((k) => [k, p[k]])) },
  };
}

/**
 * A running timer at Stop: `known` is the entry in the list, `given` the one the stop was asked
 * for (its start may have been typed) and `fresh` the page as Notion has it now (null: unknown).
 * What was changed on another device since the last refresh is kept; only what was changed here
 * is written (audit 2026-12-22, round 4). Android `TimeTracking.atStop`.
 */
export function entryAtStop(known, given, fresh) {
  if (!fresh) return given;
  const typed = given.start && known.start && given.start.getTime() !== known.start.getTime();
  return { ...given, ...fresh, id: given.id, url: fresh.url || given.url, start: typed || !fresh.start ? given.start : fresh.start };
}

/**
 * An edit of a timer that ran here: the stopped entry to edit instead when `fresh`, the page as
 * Notion has it now, was stopped on another device meanwhile (null: it runs on, or unknown).
 * Writing only a start would take that end away. A `start` changed here is used when it is before
 * the end. Returns { entry, start }. Android `TimeTracking.stoppedMeanwhile`.
 */
export function stoppedMeanwhile(entry, start, fresh) {
  if (!fresh || fresh.running || !fresh.end) return null;
  const typed = start && entry.start && start.getTime() !== entry.start.getTime() && start < fresh.end;
  return { entry: { ...entry, ...fresh, id: entry.id, url: fresh.url || entry.url }, start: typed ? start : fresh.start };
}

/**
 * `entry`, as a form opened it, with the text, times and extra values that were written here between
 * `before` and `now` (the entry as it was shown at the press and is shown now): typed back to how the
 * form opened, a field is then still a change. Android `TimeTracking.writtenMeanwhile`.
 */
export function writtenMeanwhile(entry, before, now) {
  if (!before || !now || before === now) return entry;
  const time = (d) => (d ? d.getTime() : null);
  const out = { ...entry };
  if ((before.description || '') !== (now.description || '')) out.description = now.description;
  if (time(before.start) !== time(now.start)) out.start = now.start;
  const extra = changedValues(before.extraValues, now.extraValues);
  if (extra && Object.keys(extra).length) out.extraValues = { ...entry.extraValues, ...extra };
  return out;
}

/** Of the extra values `values`, those that differ from `known`; undefined stays undefined. */
export function changedValues(known, values) {
  if (!values) return undefined;
  return Object.fromEntries(Object.entries(values).filter(([k, v]) => JSON.stringify(v ?? null) !== JSON.stringify((known || {})[k] ?? null)));
}

/**
 * The timer Planner shows as running: the one chosen with "Hier verdergaan" on this device
 * (`preferredId`) while it still runs, else the newest running entry (a timer any app started is adopted).
 */
export function currentRunning(entries, preferredId = null) {
  let best = null;
  for (const e of entries) {
    if (!e.running || !e.start) continue;
    if (preferredId && e.id === preferredId) return e;
    if (!best || e.start > best.start) best = e;
  }
  return best;
}

/** The timer to show and stop anywhere (top bar, mini timer, tray): Planner's own, else a running Toggl timer. */
export const shownRunning = ({ entries, activeTimerId, togglEntries }) => currentRunning(entries, activeTimerId) || togglEntries.find((e) => e.running) || null;

/** Every running entry, the newest first: "Lopende timers" shows them when there is more than one. */
export function runningTimers(entries) {
  return entries.filter((e) => e.running && e.start).sort((a, b) => b.start - a.start);
}

/** How many entries "Recent" shows, as Time Tracker. */
export const RECENT_LIMIT = 15;

/** The Notion query of a project's recent entries: done or invoiced, the newest first. */
export function recentQuery(cfg, statusType = 'status') {
  const is = (name) => ({ property: cfg.status, [statusType === 'select' ? 'select' : 'status']: { equals: name } });
  const filter = cfg.invoiced && cfg.invoiced !== cfg.done ? { or: [is(cfg.done), is(cfg.invoiced)] } : is(cfg.done);
  return { filter, sorts: [{ property: cfg.date, direction: 'descending' }], page_size: RECENT_LIMIT };
}

/** The recent entries over all time projects: stopped ones only, each once, the newest first, at most 15. */
export function mergeRecent(lists, limit = RECENT_LIMIT) {
  const seen = new Set();
  return lists
    .flat()
    .filter((e) => e && e.start && !e.running && !seen.has(e.id) && seen.add(e.id))
    .sort((a, b) => b.start - a.start)
    .slice(0, limit);
}

/**
 * "Recent" in Tijd: Notion's recent entries and the stopped Toggl Track entries in one list, without
 * the projects the Tijd filter hides (`hidden`), the newest first, at most 15.
 */
export function recentList(notionRecent, togglEntries, hidden = [], limit = RECENT_LIMIT) {
  return mergeRecent([withoutHidden(notionRecent || [], hidden), withoutHidden(togglEntries || [], hidden)], limit);
}

/** What ▶ on an entry starts again: the same project, description, task, opdracht and extra values. */
export function restartDetails(entry) {
  return {
    projectId: entry.projectId,
    description: entry.description || '',
    taskPageId: entry.taskIds[0] || null,
    opdrachtId: entry.opdrachtIds[0] || null,
    extraValues: { ...(entry.extraValues || {}) },
  };
}

/** How long Notion's query may lag behind a start or stop made on this device. */
export const RECENT_MS = 60000;

/**
 * Forgets what this device started or stopped more than [RECENT_MS] ago: past that, Notion's query
 * has caught up and the note is never read again. Without this every start and stop stayed in
 * memory for as long as Planner ran. Values are a time (`recentlyStarted`) or `{at}` (`recentlyStopped`).
 */
export function dropStale(recent, now = Date.now()) {
  for (const [id, v] of recent) {
    const at = typeof v === 'number' ? v : v && v.at;
    if (!(typeof at === 'number' && now - at < RECENT_MS)) recent.delete(id);
  }
  return recent;
}

const RUN_FIELDS = ['start', 'end', 'running', 'status', 'invoiced'];
const sameValue = (a, b) => JSON.stringify(a ?? null) === JSON.stringify(b ?? null);

/** `e` as a load gave it, with what `after` changed of `before` where `e` still has the old value. Android `TimeTracking.overOld`. */
export function overOld(e, before, after) {
  const out = {};
  // When it ran and its status go together: a timer resumed here and stopped elsewhere has the old status, but another end.
  for (const group of [RUN_FIELDS, ['description'], ['opdrachtIds']]) if (group.every((k) => sameValue(e[k], before[k]))) for (const k of group) if (!sameValue(before[k], after[k])) out[k] = after[k];
  const extra = Object.entries(after.extraValues || {}).filter(([k, v]) => !sameValue(v, before.extraValues?.[k]) && sameValue(e.extraValues?.[k], before.extraValues?.[k]));
  if (extra.length) out.extraValues = { ...e.extraValues, ...Object.fromEntries(extra) };
  return Object.keys(out).length ? { ...e, ...out, seen: after.seen || e.seen } : e;
}

/**
 * What was saved in a timer's form while a load was under way, laid over that load's answer: it was
 * asked before the save, and its old text would come back in the open form. `put` answers null for a
 * deleted entry; an `at` in the future also covers loads that start until then.
 */
export function createEntryEdits() {
  let edits = [];
  return {
    record(id, put, now = Date.now()) {
      edits = [...edits.filter((e) => now - e.at < 10 * RECENT_MS), { id, put, at: now }];
    },
    /**
     * A change of `before` into `after` that Notion took: its query can still answer the old entry
     * for a moment, so it also covers the loads right after it. Only a field that still reads as
     * `before` had it is behind; one that says something else was changed on another device since.
     */
    saved(before, after, now = Date.now()) {
      this.record(before.id, (e) => overOld(e, before, after), now + RECENT_MS);
    },
    apply(list, startedAt) {
      const during = edits.filter((e) => e.at >= startedAt);
      return during.length ? list.map((x) => during.reduce((e, { id, put }) => (e && id === x.id ? put(e) : e), x)).filter(Boolean) : list;
    },
    clear() {
      edits = [];
    },
  };
}

/**
 * Merges a fresh load of entries with what this device just did, because Notion's query can lag:
 * an entry stopped here less than a minute ago that still reads as running keeps its stopped
 * version (`recentlyStopped`: id -> {at, entry}); an entry started here less than a minute ago that
 * is missing from the load is kept (`recentlyStarted`: id -> at). Also tells whether the timer that
 * was running (`previous`) was stopped on another device: it is no longer running and this device
 * did not stop it. Projects whose load failed (`failed`) keep their old entries and never count.
 */
export function reconcileEntries({ loaded, previous = [], failed = [], recentlyStarted = new Map(), recentlyStopped = new Map(), now = Date.now(), preferredId = null }) {
  const fresh = (at) => at !== undefined && now - at < RECENT_MS;
  const out = loaded.map((e) => {
    const stopped = recentlyStopped.get(e.id);
    return e.running && stopped && fresh(stopped.at) ? stopped.entry : e;
  });
  const ids = new Set(out.map((e) => e.id));
  for (const e of previous) {
    if (ids.has(e.id)) continue;
    if (failed.includes(e.projectId) || (e.running && fresh(recentlyStarted.get(e.id)))) {
      out.push(e);
      ids.add(e.id);
    }
  }
  const before = currentRunning(previous, preferredId);
  let stoppedElsewhere = null;
  if (before && !failed.includes(before.projectId) && !fresh(recentlyStopped.get(before.id)?.at) && !fresh(recentlyStarted.get(before.id))) {
    const nowEntry = out.find((e) => e.id === before.id);
    if (!nowEntry || !nowEntry.running) stoppedElsewhere = before;
  }
  return { entries: out, stoppedElsewhere };
}

/**
 * One entry per Notion page, from the entries of each project in Settings' order: two projects can
 * use the same time database, and its hours counted twice (audit 2026-12-23, round 4).
 */
export function onePerPage(lists) {
  const seen = new Set();
  return lists.flat().filter((e) => !seen.has(e.id) && seen.add(e.id));
}

/** True when a Notion error means the page is gone (deleted, or no longer shared). */
export function isPageGone(err) {
  if (!err) return false;
  if (err.status === 404 || err.status === 410) return true;
  return /object_not_found|could not find page|page not found/i.test(String(err.message || err.code || ''));
}

/**
 * The opdracht to fill in at stop: the only active option, else the one remembered for this
 * task (when still active), else null (ask).
 */
export function pickOpdracht(options, remembered) {
  const ids = options.map((o) => o.id);
  if (ids.length === 1) return ids[0];
  if (remembered && ids.includes(remembered)) return remembered;
  return null;
}

/**
 * Minutes logged per day key (YYYY-MM-DD) for the day totals; running entries count until now. An
 * entry that crosses midnight counts on each day for the part that falls on it.
 */
export function totalsByDay(entries, now, dayKey) {
  const ms = {};
  for (const e of entries) {
    if (!e.start) continue;
    const end = e.end || (e.running ? now : null);
    if (!end || end <= e.start) continue;
    let from = e.start;
    while (from < end) {
      const midnight = new Date(from.getFullYear(), from.getMonth(), from.getDate() + 1);
      const to = midnight < end ? midnight : end;
      const k = dayKey(from);
      ms[k] = (ms[k] || 0) + (to - from);
      from = to;
    }
  }
  return Object.fromEntries(Object.entries(ms).map(([k, v]) => [k, Math.round(v / MIN)]));
}

/**
 * The bars of `day` in the calendar: each entry that touches it with its minutes on that day, so one
 * over midnight shows on both days (as totalsByDay counts it). A running one lasts until `now`.
 */
export function barsOfDay(entries, day, now) {
  const from = new Date(day.getFullYear(), day.getMonth(), day.getDate());
  const next = new Date(day.getFullYear(), day.getMonth(), day.getDate() + 1);
  const minutes = (d) => d.getHours() * 60 + d.getMinutes() + d.getSeconds() / 60;
  const out = [];
  for (const entry of entries) {
    if (!entry.start) continue;
    const end = new Date(Math.max(entry.end || (entry.running ? now : entry.start), entry.start));
    if (entry.start >= next || (entry.start < from && end <= from)) continue;
    const start = entry.start < from ? 0 : minutes(entry.start);
    // The hour a clock change repeats: never a bar that ends before it starts.
    out.push({ entry, from: start, to: Math.max(start, end >= next ? 1440 : minutes(end)) });
  }
  return out;
}

/** The confirmation for deleting an entry, as translation keys. Deleting a running timer cancels
 *  it, whatever its required fields say. */
export function deleteConfirmKeys(entry) {
  return entry.running
    ? { title: 'timer.discardTitle', body: 'timer.discardBody', action: 'timer.discard' }
    : { title: 'time.deleteTitle', body: 'time.deleteBody', action: 'common.delete' };
}

/** "HH:MM" as the latest such moment not after `now`: a start time typed for a new timer. Empty
 *  means now. A time later than now is yesterday (the timer started before midnight). */
export function startAt(hhmm, now = new Date(), day = '') {
  const m = /^(\d{1,2}):(\d{2})$/.exec(hhmm || '');
  // A day picked by hand (the "Datum" field): that day at the time, never later than now.
  const dm = /^(\d{4})-(\d{2})-(\d{2})$/.exec(day || '');
  if (dm) {
    const d = new Date(Number(dm[1]), Number(dm[2]) - 1, Number(dm[3]), m ? Number(m[1]) : now.getHours(), m ? Number(m[2]) : now.getMinutes());
    const today = new Date(now.getFullYear(), now.getMonth(), now.getDate());
    if (d.getFullYear() !== today.getFullYear() || d.getMonth() !== today.getMonth() || d.getDate() !== today.getDate()) return d > now ? now : d;
  }
  if (!m) return now;
  const d = new Date(now.getFullYear(), now.getMonth(), now.getDate(), Number(m[1]), Number(m[2]));
  if (d > now) d.setDate(d.getDate() - 1);
  return d;
}

/** True when an "Einde" `hhmm` falls on the day after the start (it is before the start time): "Bedoel je de volgende dag?". */
export function stopAtNextDay(start, hhmm) {
  if (!/^(\d{1,2}):(\d{2})$/.test(hhmm || '')) return false;
  const end = stopAt(start, hhmm);
  return end.getDate() !== start.getDate() || end.getMonth() !== start.getMonth() || end.getFullYear() !== start.getFullYear();
}

/** "HH:MM" as the first such moment after `start`: the chosen end of a running timer. Empty
 *  means now. A time before the start is the next day. */
export function stopAt(start, hhmm, now = new Date()) {
  const m = /^(\d{1,2}):(\d{2})$/.exec(hhmm || '');
  if (!m) return now;
  const d = new Date(start.getFullYear(), start.getMonth(), start.getDate(), Number(m[1]), Number(m[2]));
  if (d <= start) d.setDate(d.getDate() + 1);
  return d;
}

/** Pause after the last keystroke before a running timer's description is written (Time Tracker: 800 ms). */
export const DESCRIPTION_AUTOSAVE_DELAY_MS = 800;

/**
 * Saves only a real change while typing. An emptied description is not saved while typing (the
 * page would get the date as its title until the next word); Enter, leaving the field or Stop saves it.
 */
export function shouldAutoSaveDescription(draft, saved) {
  const d = String(draft ?? '').trim();
  return d !== '' && d !== String(saved ?? '').trim();
}

/**
 * The tasks a time entry is linked to (its Notion task relation), the other way round from a task's
 * time list: the loaded task where there is one, else the page's title as read (null: not known yet).
 */
export function linkedTasks(entry, findTask, titles = {}) {
  return [...new Set((entry.taskIds || []).map(pageKey))].filter(Boolean).map((id) => {
    const key = taskKey('notion', id);
    const task = findTask(key);
    return { id, key, task, title: task ? task.title : titles[id] ?? null };
  });
}

/** A task's own time entries (linked by its Notion relation or a timer started for it), newest first. */
export function entriesOfTask(entries, task) {
  const id = pageKey(task.id);
  return entries
    .filter((e) => (e.taskIds || []).some((x) => pageKey(x) === id) || e.taskKey === task.key)
    .sort((a, b) => b.start - a.start);
}

/**
 * The panel that opens once a timer has started, whatever started it (a task's ▶, ▶ on an entry,
 * the new-timer form): the running timer's own panel, so its description, task and fields can be
 * filled in while it runs (Wim, 2026-12-11). Null when nothing started.
 */
export function startedPanel(entry) {
  return entry && entry.id ? { type: 'time', id: entry.id } : null;
}

/**
 * The panel to show after a timer started while `current` is open. A form with unsaved changes
 * (`dirty`) stays, also a time entry or a new timer half filled in when the start came from
 * somewhere else (▶ on a task): the running timer shows in the top bar and nothing typed is lost.
 * `fromForm`: the new-timer form itself started it.
 */
export function panelAfterStart(entry, current, dirty, fromForm = false) {
  const next = startedPanel(entry);
  if (!next) return current || null;
  // From the new-timer form its fields were just filled in: the form closes and the timer bar shows
  // the timer, its details stay shut (Wim, 2026-12-16, as the phone's TimeTracking.openAfterStart).
  // `shown`: the kind the form shows now (Nieuw opened on another kind, then Timer chosen).
  const timerForm = current && current.type === 'new' && (current.shown || current.kind) === 'timer';
  if (timerForm && (fromForm || !dirty)) return null;
  return dirty && current ? current : next;
}

/**
 * What the time fields of an entry change: a running timer has no end. One that moved along with the
 * start would be written over the real end once the timer was stopped elsewhere (audit 2026-12-22, round 12).
 */
export function editedTimes({ start, end }, running, was = null, picked = { current: null }, now = new Date()) {
  if (!running) return { start, end };
  picked.current = pickedStart(start, was, picked.current, now);
  return { start: startedBy(picked.current, now) };
}

/**
 * The start picked in a form that shows it as `shown` (`startedBy`): `next` is what the field says now.
 * With only the time changed it is still on the day that was picked (`picked`, before it became yesterday),
 * so 23:00 typed by mistake and then corrected to 9:00 is this morning again.
 */
export function pickedStart(next, shown, picked, now = new Date()) {
  // Only a start of today becomes yesterday; one of a later day shows as now, and is left behind.
  if (!next || !shown || !picked || ymd(picked) !== ymd(now) || ymd(next) !== ymd(shown) || +startedBy(picked, now) !== +shown) return next;
  return new Date(picked.getFullYear(), picked.getMonth(), picked.getDate(), next.getHours(), next.getMinutes());
}

/** The start picked for a timer that runs now, never later than now: today later is yesterday (`startAt`). */
export const startedBy = (start, now = new Date()) => (start && start > now ? startAt(hm(start), now, ymd(start)) : start);
