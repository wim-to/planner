// Toggl Track as a time source for a project (docs/planner-spec.md, section 3, "Toggl Track"). The
// entries are shown beside Planner's own time entries and can be edited or deleted, and Planner
// starts and stops Toggl timers. Toggl allows few calls an hour on its free plan, so loads are throttled per Toggl account (shouldLoad) and an edit replaces the entry from the
// answer instead of loading again.

import { call } from './google.js';

export const TOGGL_SCOPES = ['workspace', 'client', 'project'];
/** "Openen in Toggl": Toggl has no link to a single entry. */
export const TOGGL_EDIT_URL = 'https://track.toggl.com/timer';
/** The same range is loaded again at most every 5 minutes; Vernieuwen or a new range at once, never twice in 60 s. */
export const TOGGL_MIN_MS = 60 * 1000;
export const TOGGL_SAME_RANGE_MS = 5 * 60 * 1000;
/** The projects of a workspace (for the client scope) are kept 6 hours. */
export const TOGGL_PROJECTS_MS = 6 * 60 * 60 * 1000;
const PAGE = 200;
const MAX_PAGES = 10;

const posInt = (v) => (Number.isInteger(v) && v > 0 ? v : null);

/** A project's `toggl` settings, or null when they are not usable. Unknown keys are kept. */
export function normalizeToggl(x) {
  if (!x || typeof x !== 'object' || Array.isArray(x)) return null;
  const workspaceId = posInt(x.workspaceId);
  if (!workspaceId || !TOGGL_SCOPES.includes(x.scope)) return null;
  const id = x.scope === 'workspace' ? null : posInt(x.id);
  if (x.scope !== 'workspace' && !id) return null;
  const out = {
    ...x,
    workspaceId,
    workspaceName: typeof x.workspaceName === 'string' ? x.workspaceName : '',
    scope: x.scope,
    id,
    name: typeof x.name === 'string' && x.name ? x.name : null,
  };
  // The Toggl account (spec section 3, `acct`): "0" or an id the Planner server gave out.
  if ('acct' in out && !(out.acct === '0' || (typeof out.acct === 'string' && /^a[a-z0-9]{10}$/.test(out.acct)))) delete out.acct;
  return out;
}

export function createToggl(request) {
  const get = (path, query) => call(request, 'toggl', { method: 'GET', path, ...(query ? { query } : {}) });
  return {
    me: () => get('me'),
    workspaces: async () => (await get('me/workspaces')) || [],
    clients: async (wid) => ((await get(`workspaces/${wid}/clients`)) || []).filter((c) => !c.archived),
    async projects(wid) {
      const out = [];
      for (let page = 1; page <= MAX_PAGES; page += 1) {
        const list = (await get(`workspaces/${wid}/projects`, { per_page: PAGE, page })) || [];
        out.push(...list);
        if (list.length < PAGE) break;
      }
      return out;
    },
    /** The active tasks of a Toggl project (Toggl's tasks are a paid feature: none otherwise). */
    tasks: async (wid, pid) => ((await get(`workspaces/${wid}/projects/${pid}/tasks`)) || []).filter((x) => x && x.active !== false),
    timeEntries: async (start, end) => (await get('me/time_entries', { start_date: start.toISOString(), end_date: end.toISOString() })) || [],
    /** Changes an entry (body from togglEntryBody); answers the entry as Toggl now has it. */
    updateEntry: (wid, id, body) => call(request, 'toggl', { method: 'PUT', path: `workspaces/${wid}/time_entries/${id}`, body }),
    deleteEntry: (wid, id) => call(request, 'toggl', { method: 'DELETE', path: `workspaces/${wid}/time_entries/${id}` }),
    startEntry: (wid, body) => call(request, 'toggl', { method: 'POST', path: `workspaces/${wid}/time_entries`, body }),
    stopEntry: (wid, id) => call(request, 'toggl', { method: 'PATCH', path: `workspaces/${wid}/time_entries/${id}/stop` }),
  };
}

/**
 * The PUT body for an edited entry (spec: `{description, project_id, start, stop, duration}`, ISO
 * times in UTC, duration in seconds = stop - start). A running entry's stop and duration are left
 * out: it may have been stopped elsewhere since it was loaded, and naming them would open it again.
 */
export function togglEntryBody({ description, projectId = null, taskId = null, billable, start, end = null, running = false }) {
  const body = {
    description: String(description || '').trim(),
    project_id: Number.isInteger(projectId) && projectId > 0 ? projectId : null,
    task_id: Number.isInteger(taskId) && taskId > 0 && Number.isInteger(projectId) && projectId > 0 ? taskId : null,
    ...(typeof billable === 'boolean' ? { billable } : {}),
    start: start.toISOString().replace(/\.\d{3}Z$/, 'Z'),
  };
  if (running) return body;
  return { ...body, stop: end.toISOString().replace(/\.\d{3}Z$/, 'Z'), duration: Math.max(0, Math.round((end - start) / 1000)) };
}

/** Whether the entry `raw` of Toggl's list is what a try to make `body` made: the same text, project, start and (when it has one) end. */
export function isMadeFrom(body, raw) {
  const at = (x) => (x ? Math.floor(new Date(x).getTime() / 1000) : null);
  return !!raw && !raw.server_deleted_at && raw.workspace_id === body.workspace_id && String(raw.description || '') === String(body.description || '') && (raw.project_id || null) === (body.project_id || null) && at(raw.start) === at(body.start) && at(raw.stop) === at(body.stop);
}

/** What is sent together: a task belongs to its project, and an end needs its start and duration. */
const TOGGL_GROUPS = [['description'], ['project_id', 'task_id'], ['billable'], ['start', 'stop', 'duration']];

/**
 * The body of an edit with only what differs from the entry the form was filled from: the rest may
 * have changed in Toggl since (Toggl is loaded every few minutes). Empty when nothing changed.
 */
export function togglChanges(entry, edit) {
  const body = togglEntryBody({ ...edit, running: entry.running });
  const was = togglEntryBody({ description: entry.description, projectId: entry.togglProjectId, taskId: entry.togglTaskId, billable: !!entry.billable, start: entry.start, end: entry.end, running: entry.running });
  const changed = TOGGL_GROUPS.filter((keys) => keys.some((k) => k in body && body[k] !== was[k])).flat();
  return Object.fromEntries(Object.entries(body).filter(([k]) => changed.includes(k)));
}

/** What the form of a Toggl entry shows; a running one has no end yet. */
export const togglForm = (entry, now = new Date()) => ({
  description: entry.description,
  togglProjectId: entry.togglProjectId == null ? '' : String(entry.togglProjectId),
  taskId: entry.togglTaskId == null ? '' : String(entry.togglTaskId),
  billable: !!entry.billable,
  start: entry.start,
  end: entry.end || now,
});

/**
 * An open form after its entry changed elsewhere: what is still as it was filled in ([seen]) follows
 * the entry ([fresh]), what was typed stays. A timer stopped on another device would else be saved
 * with the end of when its form opened (audit 2026-12-22, round 11). Android: TimeTracking.follow.
 */
export const followForm = (form, seen, fresh) => Object.fromEntries(Object.keys(form).map((k) => [k, k in fresh && JSON.stringify(form[k]) === JSON.stringify(seen[k]) ? fresh[k] : form[k]]));

/** The POST body that starts a Toggl timer now (a running entry: duration -1, no stop). */
export function togglStartBody({ workspaceId, description, projectId = null, taskId = null, billable, tags = [], start = new Date() }) {
  return {
    created_with: 'Planner',
    workspace_id: workspaceId,
    description: String(description || '').trim(),
    project_id: Number.isInteger(projectId) && projectId > 0 ? projectId : null,
    task_id: Number.isInteger(taskId) && taskId > 0 && Number.isInteger(projectId) && projectId > 0 ? taskId : null,
    ...(typeof billable === 'boolean' ? { billable } : {}),
    ...(tags.length ? { tags } : {}),
    start: start.toISOString().replace(/\.\d{3}Z$/, 'Z'),
    duration: -1,
  };
}

/**
 * The Toggl project a new timer of a Planner project gets: the chosen Toggl project (project
 * scope), the first active project of the client by name (client scope), or none (workspace).
 */
export function startProjectId(cfg, workspaceProjects = []) {
  if (!cfg) return null;
  if (cfg.scope === 'project') return cfg.id;
  if (cfg.scope === 'client') {
    const mine = workspaceProjects.filter((p) => p.client_id === cfg.id && p.active !== false).sort((a, b) => String(a.name).localeCompare(String(b.name)));
    return mine.length ? mine[0].id : null;
  }
  return null;
}

/**
 * Billable for a new timer: the choice when there is one, else the Toggl project's own "billable
 * by default" (Toggl's API itself defaults to false), else nothing (Toggl's default).
 */
export function startBillable(billable, projectId, workspaceProjects = []) {
  if (typeof billable === 'boolean') return billable;
  const proj = projectId ? (workspaceProjects || []).find((p) => p && p.id === projectId) : null;
  return proj && typeof proj.billable === 'boolean' ? proj.billable : undefined;
}

/**
 * The Toggl projects a timer of a Planner project can use, by name: the chosen project (project
 * scope), the client's active projects (client scope) or every active project of the workspace,
 * so the entry stays the Planner project's (projectFor).
 */
export function scopeProjects(cfg, workspaceProjects = []) {
  if (!cfg) return [];
  const active = (workspaceProjects || []).filter((p) => p && p.active !== false);
  const list = cfg.scope === 'project' ? active.filter((p) => p.id === cfg.id) : cfg.scope === 'client' ? active.filter((p) => p.client_id === cfg.id) : active;
  return [...list].sort((a, b) => String(a.name).localeCompare(String(b.name)));
}

/** Why an edit can't be saved: 'end' when a stopped entry ends before it starts, else null. */
export function togglEditProblem({ start, end, running }) {
  if (!(start instanceof Date) || Number.isNaN(start.getTime())) return 'start';
  if (!running && (!(end instanceof Date) || Number.isNaN(end.getTime()) || end <= start)) return 'end';
  return null;
}

/** The shown list after an edit: the entry replaced by `updated` (or left out when it no longer belongs to a project), or removed. */
export function replaceTogglEntry(list, id, updated) {
  const i = list.findIndex((e) => e.id === id);
  if (!updated) return list.filter((e) => e.id !== id);
  if (i === -1) return [...list, updated];
  return list.map((e, j) => (j === i ? updated : e));
}

/**
 * What was changed in Toggl's entries here while a load of them was under way: it was asked before,
 * and would undo a stop or drop a timer that was just started (audit 2026-12-23, round 9). Android: ListEdits.
 */
export function createTogglEdits() {
  let edits = [];
  return {
    /** The entry `id` is now `entry`, or gone (null). */
    record(id, entry, now = Date.now()) {
      edits = [...edits.filter((e) => e.id !== id && now - e.at < 10 * 60000), { id, entry: entry || null, at: now }];
    },
    /** `list` as a load begun at `startedAt` gave it, for one account and [from, to), with those changes. */
    apply(list, startedAt, { acct, from, to }) {
      return edits
        .filter((e) => e.at >= startedAt)
        .reduce((out, { id, entry }) => {
          const here = out.some((x) => x.id === id);
          if (!entry) return here ? out.filter((x) => x.id !== id) : out;
          return here || ((entry.acct || '0') === acct && entry.start >= from && entry.start < to) ? replaceTogglEntry(out, id, entry) : out;
        }, list);
    },
    clear() {
      edits = [];
    },
  };
}

/** True when Toggl refused because of its hourly limit. */
export const isTogglLimit = (e) => !!e && (e.status === 402 || e.status === 429);

/**
 * Whether to call Toggl now. `last` is {key, at} of the last load (or null), `key` the range now.
 * `force` is Vernieuwen.
 */
export function shouldLoad(last, key, now, force = false) {
  if (!last) return true;
  const age = now - last.at;
  if (age < TOGGL_MIN_MS) return false;
  if (force || last.key !== key) return true;
  return age >= TOGGL_SAME_RANGE_MS;
}

/** The Planner project an entry belongs to: the first Toggl project whose scope matches. */
export function projectFor(entry, projects, clientOf) {
  for (const p of projects) {
    const c = p.toggl;
    if (!c || entry.workspace_id !== c.workspaceId) continue;
    if (c.scope === 'workspace') return p;
    if (c.scope === 'project' && entry.project_id === c.id) return p;
    if (c.scope === 'client' && entry.project_id != null && clientOf(c.workspaceId, entry.project_id) === c.id) return p;
  }
  return null;
}

/** A Toggl entry as a Planner time entry; `acct` is the Toggl account it was read with. */
export function entryFromToggl(raw, projectId, projectName = null, acct = '0') {
  const parsed = raw.start ? new Date(raw.start) : null;
  const start = parsed && !Number.isNaN(parsed.getTime()) ? parsed : null;
  const running = typeof raw.duration === 'number' && raw.duration < 0;
  // A stopped entry that comes without `stop` ends its duration (seconds) after its start.
  const fromDuration = start && typeof raw.duration === 'number' && raw.duration >= 0 ? new Date(start.getTime() + raw.duration * 1000) : null;
  const stop = raw.stop ? new Date(raw.stop) : null;
  return {
    id: `toggl:${raw.id}`,
    togglId: raw.id,
    source: 'toggl',
    acct,
    workspaceId: raw.workspace_id,
    togglProjectId: raw.project_id ?? null,
    togglTaskId: raw.task_id ?? null,
    projectId,
    togglProject: projectName,
    url: TOGGL_EDIT_URL,
    description: typeof raw.description === 'string' ? raw.description : '',
    start,
    end: running ? null : stop && !Number.isNaN(stop.getTime()) ? stop : fromDuration,
    running,
    taskIds: [],
    opdrachtIds: [],
    extraValues: {},
    tags: Array.isArray(raw.tags) ? raw.tags.filter((x) => typeof x === 'string') : [],
    billable: typeof raw.billable === 'boolean' ? raw.billable : null,
  };
}

/**
 * Toggl's entries for the Planner projects that use Toggl (with this Toggl account). `projectsByWs`:
 * {<wid>: [{id, name, client_id}]}, needed for names and the client scope.
 */
export function mapTogglEntries(raws, projects, projectsByWs = {}, acct = '0') {
  const info = (wid, pid) => (projectsByWs[wid] || []).find((x) => x.id === pid) || null;
  const clientOf = (wid, pid) => info(wid, pid)?.client_id ?? null;
  const out = [];
  for (const raw of raws || []) {
    if (!raw || raw.server_deleted_at) continue;
    const p = projectFor(raw, projects, clientOf);
    if (!p) continue;
    const e = entryFromToggl(raw, p.id, info(raw.workspace_id, raw.project_id)?.name || null, acct);
    if (e.start) out.push(e);
  }
  return out;
}
