// "Timer starten" on an event or time slot that belongs to a project (Wim, 2026-12-10).
// Android: data/model/EventTimer.kt (the same rules).

import { statusKind } from './statusEvents.js';

/** Whether a project can hold a timer: a Notion time database or Toggl Track (as the new-timer form). */
const tracksTime = (p) => !!(p && (p.time || p.toggl));

/**
 * What a timer started from an event fills in, or null when the event has no project that tracks
 * time. The project: a slot's own project, else the event's project (Project row), else the
 * project of its first open linked task that tracks time. The linked task: the first open Notion
 * task of that project among the event's tasks (a slot's in its order, a meeting's linked tasks;
 * a time entry links only to a Notion page). The description: the event's title; for a slot, whose
 * title is its project's name, the linked task's title (empty without one).
 * Out of office and a working location never start a timer.
 *
 * `slotProject`: the slot's project name (null for an ordinary event); `tasks`: the event's tasks.
 */
export function eventTimer(ev, { projects = [], slotProject = null, tasks = [] } = {}) {
  if (!ev) return null;
  const kind = statusKind(ev);
  if (kind === 'away' || kind === 'location') return null;
  const isSlot = slotProject != null;
  const open = tasks.filter((x) => x && !x.done);
  let project;
  if (isSlot) {
    const want = String(slotProject).trim().toLowerCase();
    project = projects.find((p) => String(p.name || '').trim().toLowerCase() === want);
  } else if (ev.projectId) {
    project = projects.find((p) => p.id === ev.projectId);
  } else {
    project = open.map((x) => projects.find((p) => p.id === x.projectId)).find(tracksTime);
  }
  if (!tracksTime(project)) return null;
  const task = (project.time && open.find((x) => x.projectId === project.id && x.src === 'notion')) || null;
  return { projectId: project.id, description: isSlot ? (task ? task.title : '') : ev.title || '', task };
}
