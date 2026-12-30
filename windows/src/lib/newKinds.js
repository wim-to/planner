// The "+" panel: the one place to make something new (Afspraak, Projecttijd, Taak, Routine, Timer).

import { accountConnected, acctOf, sourceConnected } from './settings.js';
import { offsetISO } from './dates.js';
import { sourceDateModel } from './taskDates.js';
import { sortTasks } from './taskOrder.js';

/** Every kind, in the order the "+" panel shows them: Afspraak, Projecttijd, Taak, Routine, Timer (Wim, 2026-12-15). */
export const NEW_KINDS = ['event', 'slot', 'task', 'routine', 'timer'];

/**
 * The kinds "+" offers: Timer only when time tracking is set up (Notion connected, a project with time).
 * For a whole day (a click on the all-day row) only Afspraak, Taak and Routine: a time slot and a timer
 * need times. Routine also at a time picked in the calendar: the new routine is planned there (Wim, 2026-12-14).
 */
export function offeredKinds({ canTrack, allDay = false }) {
  return NEW_KINDS.filter((k) => (k !== 'timer' || canTrack) && (!allDay || k === 'event' || k === 'task' || k === 'routine'));
}

/** Google's busy/free for a new event: a whole day starts free ("transparent"), as in Google Calendar (Wim, 2026-12-09). */
export function newEventTransparency(allDay) {
  return allDay ? 'transparent' : 'opaque';
}

/**
 * Busy or free a new item starts with until it is chosen: a time slot as its project says (Tijdsloten
 * in the project's settings), anything else as newEventTransparency (Wim, 2026-12-09).
 */
export function newItemTransparency(kind, allDay, slotProject) {
  if (kind === 'slot') return slotProject && slotProject.slotFree ? 'transparent' : 'opaque';
  return newEventTransparency(allDay);
}

/**
 * The day (YYYY-MM-DD) "+" in Kalender makes something on: today when it is shown, else the day
 * the view was opened on, else its first day (Wim, 2026-12-09). `days`: the shown days as YYYY-MM-DD.
 */
export function plusDay(days, anchor, today) {
  if (days.includes(today)) return today;
  if (days.includes(anchor)) return anchor;
  return days[0] || today;
}

/** The same in Planning, which goes on past what is on screen: today while it is in view, else the day on top (`top`; null: the list still stands at `anchor`). */
export const plusDayInPlanning = (top, anchor, today, todayShown) => (todayShown ? today : top || anchor);

/**
 * The tab the panel opens on: the asked one when it is offered, else Afspraak. The PC and the
 * website show the kinds as tabs at the top of "Nieuw" (Wim, 2026-12-11), so they never ask first.
 */
export function initialKind(requested, kinds) {
  return requested && kinds.includes(requested) ? requested : 'event';
}

/**
 * What the top bar's "+" makes on each tab, as the phone's "+" (Wim, issue #245): on Taken a task,
 * on Tijd a timer (when time tracking is set up), on Routines a routine. Null: the panel opens on Afspraak.
 */
export function plusKind(main, canTrack) {
  if (main === 'tasks') return 'task';
  if (main === 'routines') return 'routine';
  if (main === 'time' && canTrack) return 'timer';
  return null;
}

/** A timer starts now, unless a time range was chosen in the calendar: then it records that range. */
export function timerMode(start) {
  return start == null ? 'now' : 'range';
}

/**
 * Whether time tracking can be used: a project with a Notion time database or Toggl Track whose
 * account is connected.
 */
export function canTrackTime(projects, accounts) {
  if (!accounts) return false;
  return projects.some((p) => (p.time && accounts.notion?.connected && accountConnected(accounts, 'notion', acctOf(p.time))) || (p.toggl && accounts.toggl?.connected && accountConnected(accounts, 'toggl', acctOf(p.toggl))));
}

/**
 * Where a new task can go: each Notion database, ClickUp list and Google Tasks list of a project
 * whose service is connected (a ClickUp workspace, space or folder can't hold a task).
 * Value "<projectId>#<index>".
 */
export function taskTargets(projects, accounts) {
  return projects.flatMap((p) =>
    p.sources
      .map((src, i) => ({ project: p, src, index: i, value: `${p.id}#${i}` }))
      .filter((o) => sourceConnected(accounts, o.src) && (o.src.type !== 'clickup' || o.src.level === 'list')),
  );
}

/** Property types the new-task form offers besides title and deadline: simple ones Notion can write without a lookup. */
export const TASK_FIELD_TYPES = ['status', 'select', 'multi_select', 'checkbox', 'number', 'rich_text', 'url', 'email', 'phone_number', 'date', 'relation'];

/**
 * The other properties of a Notion task database on the new-task form, in the shape of the extra
 * fields (lib/extraFields.js): the status first, then the database's own order; not the title, the
 * planning or the deadline (those have their own fields). Same rule as Android (data/model/NewKinds.kt).
 */
export function taskFieldDefs(schema, { planning = null, deadline = null } = {}) {
  const skip = new Set([schema && schema.titleProp, planning, deadline].filter(Boolean));
  const props = ((schema && schema.props) || []).filter((p) => TASK_FIELD_TYPES.includes(p.type) && p.type !== 'title' && !skip.has(p.name));
  const ordered = [...props.filter((p) => p.type === 'status'), ...props.filter((p) => p.type !== 'status')];
  // A relation's options (the related database's open pages) are loaded by the form (relationDb).
  return ordered.map((p) => ({ name: p.name, type: p.type, required: false, defaultValue: null, options: ['select', 'multi_select', 'status'].includes(p.type) ? (p.options || []).map((o) => ({ id: o.name, name: o.name })) : [], relationDb: p.type === 'relation' ? p.relationDb || null : null }));
}

/**
 * What a new task's form asks, as the source's settings and its service allow (lib/taskDates.js):
 * {planning, deadline}, each 'all' (day and time), 'day' or 'none' (no such field). `fields`: a
 * Notion source's properties (null: not known yet); `times`: Google Tasks times can write there.
 */
export function newTaskDates(src, fields, times = false) {
  if (!src) return { planning: 'all', deadline: 'none' };
  if (src.type === 'notion' && !fields) return { planning: 'all', deadline: 'all' };
  const model = sourceDateModel(src, fields || {});
  const google = src.type === 'gtasks';
  const access = (where, field) => {
    if (where === 'none') return 'none';
    if (!google || where === 'planner') return 'all';
    // Google keeps no time with its own deadline, and only Google Tasks times writes it.
    if (field === 'deadline') return times ? 'day' : 'none';
    return times ? 'all' : 'day';
  };
  return { planning: access(model.planWhere, model.planField), deadline: access(model.dueWhere, model.dueField) };
}

/**
 * Whether a new task in this source is planned in a date field of the service (Google Tasks' date,
 * ClickUp's start or due date): the service keeps no end, so the form offers only a start
 * (Wim, 2026-12-05: an end picked there was never saved).
 */
export const newTaskStartOnly = (src) => !!src && src.type !== 'notion' && sourceDateModel(src).planWhere === 'service';

/** A deadline from a day ('YYYY-MM-DD') and an optional time ('HH:MM'): the day alone, or that moment with this computer's offset. */
export function deadlineValue(day, time) {
  if (!day) return null;
  if (!time) return day;
  const [y, m, d] = day.split('-').map(Number);
  const [h, min] = time.split(':').map(Number);
  return offsetISO(new Date(y, m - 1, d, h, min));
}

/**
 * The tasks the + row of a slot's or event's tasks offers: open tasks only (Wim, 2026-12-06: completed
 * ones made the list too long), not the ones already linked (`exclude`, keys), and with a project
 * only that project's. A completed task that is already linked stays in the linked list itself.
 * Nor the tasks of a source without a planning: they never show in the calendar (Wim, 2026-12-28).
 * In the default order: deadline, then planning (Wim, 2026-12-11, taskOrder.js).
 */
export function linkPickable(tasks, { exclude = [], projectId = null } = {}) {
  return sortTasks(tasks.filter((x) => !x.done && x.planWhere !== 'none' && !exclude.includes(x.key) && (!projectId || x.projectId === projectId)));
}

/**
 * A slot's or event's task picker (Wim, 2026-12-20): `own` = the open tasks of its project (all open
 * tasks without one), listed; `more` = the other projects' open tasks, found only by typing. Any task
 * may join any slot or event, so the list stays short without shutting the others out.
 */
export function linkPickerLists(tasks, { exclude = [], projectId = null } = {}) {
  const open = linkPickable(tasks, { exclude });
  if (!projectId) return { own: open, more: [] };
  return { own: open.filter((x) => x.projectId === projectId), more: open.filter((x) => x.projectId !== projectId) };
}

/** The tasks a new timer of [projectId] can be linked to: the project's open Notion tasks (a time entry links only to a Notion page), deadline then planning. */
export function timerLinkable(tasks, projectId) {
  if (!projectId) return [];
  return sortTasks(tasks.filter((x) => x.projectId === projectId && x.src === 'notion' && !x.done));
}
