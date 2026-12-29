// ClickUp v2 client. A task's planning and deadline are ClickUp's start date, its due date or kept in
// Planner's synced `planning` document, as the source says (lib/taskDates.js).

import { call } from './google.js';
import { taskKey } from './planning.js';
import { p2 } from './dates.js';

/**
 * What [read] gives for every team, together: a space or folder is in one of them, so a team that
 * refuses it is skipped. Any other failure (no connection, too many requests, ClickUp itself in
 * trouble) or a refusal by every team is thrown: a shorter list would look like the tasks are gone.
 */
export async function acrossTeams(teams, read) {
  const out = [];
  let refused = null;
  let answered = 0;
  for (const team of teams) {
    try {
      out.push(...(await read(team)));
      answered += 1;
    } catch (e) {
      if (![400, 401, 403, 404].includes(e.status)) throw e;
      refused = e;
    }
  }
  if (refused && !answered) throw refused;
  return out;
}

const DONE_TYPES = ['done', 'closed'];
/** Whether a status of this type means the task is finished. */
export const isDoneStatus = (type) => DONE_TYPES.includes(type);

/** {y, m, d, h, mi} of a moment in a time zone. */
export function zonedParts(ms, tz) {
  const f = new Intl.DateTimeFormat('en-GB', { timeZone: tz || undefined, year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hourCycle: 'h23' });
  const o = Object.fromEntries(f.formatToParts(new Date(ms)).map((x) => [x.type, x.value]));
  return { y: +o.year, m: +o.month, d: +o.day, h: +o.hour % 24, mi: +o.minute };
}

/** The epoch ms of a wall-clock time in a time zone. */
export function zonedEpoch(y, m, d, h, mi, tz) {
  const guess = Date.UTC(y, m - 1, d, h, mi);
  let t = guess;
  for (let i = 0; i < 2; i += 1) {
    const z = zonedParts(t, tz);
    t += guess - Date.UTC(z.y, z.m - 1, z.d, z.h, z.mi);
  }
  return t;
}

/** A ClickUp start or due date (ms string) as YYYY-MM-DD (00:00 or 04:00 in the zone = date only) or ISO. */
export function dueFromClickUp(due, tz) {
  if (due == null || due === '') return null;
  const ms = Number(due);
  if (!Number.isFinite(ms)) return null;
  const z = zonedParts(ms, tz);
  if (z.mi === 0 && (z.h === 0 || z.h === 4)) return `${z.y}-${p2(z.m)}-${p2(z.d)}`;
  return new Date(ms).toISOString();
}

/** The PUT body for a date `field` (start_date or due_date): date-only at 04:00 in the account zone, else the moment. */
export function dateToClickUp(field, value, tz) {
  const body = (ms, time) => ({ [field]: ms, [`${field}_time`]: time });
  if (!value) return body(null, false);
  if (value.length === 10) {
    const [y, m, d] = value.split('-').map(Number);
    return body(zonedEpoch(y, m, d, 4, 0, tz), false);
  }
  return body(new Date(value).getTime(), true);
}

export function taskFromClickUp(t, { projectId, plans, tz }) {
  const plan = (plans || {})[t.id] || {};
  const type = t.status?.type || 'open';
  return {
    key: taskKey('clickup', t.id),
    src: 'clickup',
    id: t.id,
    title: t.name || '',
    url: t.url || `https://app.clickup.com/t/${t.id}`,
    projectId,
    ps: plan.ps || null,
    pe: plan.pe || null,
    deadline: dueFromClickUp(t.due_date, tz),
    // Used when the source plans with it, or has it as the deadline (withDateModel).
    startDate: dueFromClickUp(t.start_date, tz),
    status: t.status ? { name: t.status.status, color: t.status.color || '#87909e', type } : null,
    done: DONE_TYPES.includes(type),
    // When it was done (ms as text), for the summary strip (lib/stats.js).
    doneAt: t.date_done || t.date_closed || null,
    listId: t.list?.id || null,
    listName: t.list?.name || '',
    assignees: (t.assignees || []).map((a) => a.username || a.email || '').filter(Boolean),
    priority: t.priority?.priority || null,
    tags: (t.tags || []).map((x) => x.name).filter(Boolean),
    // As ClickUp said it, for a change that has to wait (lib/outboxFields.js); the dates to the minute.
    seen: { name: t.name || '', status: t.status?.status || '', due_date: t.due_date ?? null, due_date_time: true, start_date: t.start_date ?? null, start_date_time: true },
  };
}

/** A new task's assignee: the signed-in person, always (Wim, 2026-12-12); nothing without a known user. */
export const assignedToMe = (user) => (user && user.id ? { assignees: [user.id] } : {});

export function createClickUp(request) {
  const c = (req) => call(request, 'clickup', req);
  async function pagedTasks(path, query) {
    const out = [];
    for (let page = 0; page < 20; page += 1) {
      const data = await c({ path, query: { ...query, page } });
      const tasks = data.tasks || [];
      out.push(...tasks);
      // ClickUp gives 100 tasks a page; without last_page a full page may have more.
      if (data.last_page === true || tasks.length < 100) break;
    }
    return out;
  }
  return {
    async user() {
      const data = await c({ path: 'user' });
      return { id: data.user?.id, name: data.user?.username || data.user?.email || '', timezone: data.user?.timezone || undefined, email: data.user?.email || '' };
    },
    teams: async () => ((await c({ path: 'team' })).teams || []).map((t) => ({ id: String(t.id), name: t.name })),
    spaces: async (teamId) => ((await c({ path: `team/${teamId}/space`, query: { archived: false } })).spaces || []).map((s) => ({ id: String(s.id), name: s.name })),
    folders: async (spaceId) => ((await c({ path: `space/${spaceId}/folder`, query: { archived: false } })).folders || []).map((f) => ({ id: String(f.id), name: f.name })),
    lists: async (folderId) => ((await c({ path: `folder/${folderId}/list`, query: { archived: false } })).lists || []).map((l) => ({ id: String(l.id), name: l.name })),
    folderlessLists: async (spaceId) => ((await c({ path: `space/${spaceId}/list`, query: { archived: false } })).lists || []).map((l) => ({ id: String(l.id), name: l.name })),
    statuses: async (listId) => ((await c({ path: `list/${listId}` })).statuses || []).map((s) => ({ name: s.status, color: s.color, type: s.type })),
    /** Open tasks of a source; workspace/space/folder levels go through every team. */
    async tasks(source, { userId, teams }) {
      const base = { include_closed: source.openOnly === false, subtasks: true, ...(source.mine && userId ? { 'assignees[]': [userId] } : {}) };
      if (source.level === 'list') return pagedTasks(`list/${source.id}/task`, base);
      if (source.level === 'workspace') return pagedTasks(`team/${source.id}/task`, base);
      const key = source.level === 'space' ? 'space_ids[]' : 'project_ids[]';
      return acrossTeams(teams, (team) => pagedTasks(`team/${team.id}/task`, { ...base, [key]: [source.id] }));
    },
    /**
     * The source's tasks changed since [since] (Date), closed ones too, for the summary strip: a task
     * done since then was changed since then; the caller keeps the done ones.
     */
    async doneTasks(source, { userId, teams }, since) {
      const base = { include_closed: true, subtasks: true, date_updated_gt: since.getTime(), ...(source.mine && userId ? { 'assignees[]': [userId] } : {}) };
      if (source.level === 'list') return pagedTasks(`list/${source.id}/task`, base);
      if (source.level === 'workspace') return pagedTasks(`team/${source.id}/task`, base);
      const key = source.level === 'space' ? 'space_ids[]' : 'project_ids[]';
      return acrossTeams(teams, (team) => pagedTasks(`team/${team.id}/task`, { ...base, [key]: [source.id] }));
    },
    /** One task with its description (markdown), checklists, subtasks and attachments, for the task form. */
    details: (id) => c({ path: `task/${id}`, query: { include_markdown_description: true, include_subtasks: true } }),
    update: (id, body) => c({ method: 'PUT', path: `task/${id}`, body }),
    remove: (id) => c({ method: 'DELETE', path: `task/${id}` }),
    create: (listId, body) => c({ method: 'POST', path: `list/${listId}/task`, body }),
  };
}

/** Where a task belongs, on its card and in its panel: its project's name, and for ClickUp its list (Wim, 2026-12-29), once when they are the same. Android: Task.placeName. */
export const taskPlaceName = (task, project) => [...new Set([project && project.name, task.src === 'clickup' && task.listName].filter(Boolean))].join(' · ');
