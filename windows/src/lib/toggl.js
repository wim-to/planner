// Toggl Track as a read-only time source for a project (docs/planner-spec.md, section 5, "Toggl
// Track"). Only GET calls; the entries are shown beside Planner's own time entries but never
// written. Toggl allows few calls an hour on its free plan, so loads are throttled (shouldLoad).

import { call } from './google.js';

export const TOGGL_SCOPES = ['workspace', 'client', 'project'];
/** Where an entry is edited: Toggl has no link to a single entry. */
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
  return {
    ...x,
    workspaceId,
    workspaceName: typeof x.workspaceName === 'string' ? x.workspaceName : '',
    scope: x.scope,
    id,
    name: typeof x.name === 'string' && x.name ? x.name : null,
  };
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
    timeEntries: async (start, end) => (await get('me/time_entries', { start_date: start.toISOString(), end_date: end.toISOString() })) || [],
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

/** A Toggl entry as a Planner time entry (read only). */
export function entryFromToggl(raw, projectId, projectName = null) {
  const start = raw.start ? new Date(raw.start) : null;
  const running = typeof raw.duration === 'number' && raw.duration < 0;
  return {
    id: `toggl:${raw.id}`,
    togglId: raw.id,
    source: 'toggl',
    readOnly: true,
    projectId,
    togglProject: projectName,
    url: TOGGL_EDIT_URL,
    description: typeof raw.description === 'string' ? raw.description : '',
    start: start && !Number.isNaN(start.getTime()) ? start : null,
    end: !running && raw.stop ? new Date(raw.stop) : null,
    running,
    taskIds: [],
    opdrachtIds: [],
    extraValues: {},
  };
}

/**
 * Toggl's entries for the Planner projects that use Toggl. `projectsByWs`: {<wid>: [{id, name,
 * client_id}]}, needed for names and the client scope.
 */
export function mapTogglEntries(raws, projects, projectsByWs = {}) {
  const info = (wid, pid) => (projectsByWs[wid] || []).find((x) => x.id === pid) || null;
  const clientOf = (wid, pid) => info(wid, pid)?.client_id ?? null;
  const out = [];
  for (const raw of raws || []) {
    if (!raw || raw.server_deleted_at) continue;
    const p = projectFor(raw, projects, clientOf);
    if (!p) continue;
    const e = entryFromToggl(raw, p.id, info(raw.workspace_id, raw.project_id)?.name || null);
    if (e.start) out.push(e);
  }
  return out;
}
