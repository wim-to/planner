// The planning model (spec section 4): time-slot descriptions, meeting links, deadline buckets,
// the day layout and drag snapping. Pure functions on plain objects:
//   task  = {key, src: 'notion'|'clickup'|'gtasks', id, title, url, projectId, deadline, ps, pe, done}
//   event = {id, calId, title, start: Date, end: Date, allDay, hasGuests, description, status, selfDeclined}

import { isStatus, statusKind } from './statusEvents.js';
import { routineCalendars } from './routineEvents.js';
import { labelKind } from './dayLabels.js';
import { byDeadline } from './taskOrder.js';
import { addDays, addMinutes, dayStart, offsetISO, parseAny, isDateOnly, ymd, minutesOfDay, sameDay } from './dates.js';

export const SLOT_HEADER = 'Tijdslot van de Planner';
export const DEFAULT_TASK_MINUTES = 60;
/**
 * The room a task with a start and no end takes in the day grid (Wim, 2026-12-04): its block is one
 * row high, like a task in a time slot (a true quarter hour is too low for a line of text), and the
 * next item from half an hour on stands under it instead of beside it.
 */
export const NO_END_MINUTES = 30;


export const notionKeyId = (id) => String(id || '').replace(/-/g, '').toLowerCase();
export const taskKey = (src, id) => `${src}:${src === 'notion' ? notionKeyId(id) : String(id)}`;

const NOTION_RE = /([0-9a-f]{32})(?![0-9a-f])/i;
const NOTION_HOST_RE = /notion\.(so|site|com)\//i;
const CLICKUP_RE = /app\.clickup\.com\/t\/(?:\d+\/)?([A-Za-z0-9_-]+)/i;
const GTASKS_RE = /tasks\.google\.com\/task\/([A-Za-z0-9_-]+)/i;

/**
 * The API id of a Google task from the id in its link. Google's webViewLink holds a shorter web id
 * (tasks.google.com/task/Xk7_qR2mVb9cT4Lw) whose base64 is the API id (WGs3X3FSMm1WYjljVDRMdw); a
 * link Planner made itself (lib/gtasks.js taskUrl) already holds the API id: that one decodes to
 * such a web id and is kept. Without this a Google task in a time slot counted as completed
 * (2026-12-20). Android: GoogleTasks.apiId; worker: mcptools.js gtasksApiId.
 */
export function gtasksApiId(linkId) {
  const id = String(linkId || '');
  // Made offline: the temporary id, until the task has its real one (lib/outbox.js).
  if (id.startsWith('local-')) return id;
  try {
    const b64 = id.replace(/-/g, '+').replace(/_/g, '/');
    if (/^[A-Za-z0-9_-]{8,}$/.test(atob(b64 + '='.repeat((4 - (b64.length % 4)) % 4)))) return id;
  } catch {
    // Not base64: a web id.
  }
  return btoa(id).replace(/=+$/, '');
}

/** A task key from one description line, or null. */
export function keyFromUrl(line) {
  const s = String(line || '');
  const cu = CLICKUP_RE.exec(s);
  if (cu) return taskKey('clickup', cu[1]);
  const gt = GTASKS_RE.exec(s);
  if (gt) return taskKey('gtasks', gtasksApiId(gt[1]));
  if (NOTION_HOST_RE.test(s)) {
    // Notion writes the id with or without dashes.
    const n = NOTION_RE.exec(s.replace(/-/g, ''));
    if (n) return taskKey('notion', n[1]);
    const temp = /\/(local-[a-z0-9]+)/.exec(s);
    if (temp) return taskKey('notion', temp[1]);
  }
  return null;
}

// Only markup Google writes, and never across a line: "<3" in one title and "Menu > Instellingen" in
// a later one are text, not a tag with every task between them (audit 2026-12-23, round 3).
export const LINE_TAG = /<\/?(?:p|div|li|ol|ul|h[1-6]|blockquote|pre|html-blob)\b[^<>\n]*>/gi;
const LINK_TAG = /<a [^<>\n]*href="([^"<>\n]*)"[^<>\n]*>[^<\n]*(?:<(?!\/?a\b)[^<\n]*){0,20}<\/a>/gi;
export const TEXT_TAG = /<\/?(?:a|b|i|u|s|em|strong|strike|del|ins|span|font|code|sub|sup|small)(?:\s[^<>\n]*)?>/gi;

/** A slot's description as plain lines; edited in Google Calendar it is HTML. Android: Slots.plainText. */
const slotText = (description) =>
  String(description || '')
    .replace(/<br\s*\/?>/gi, '\n')
    .replace(LINE_TAG, '\n')
    .replace(LINK_TAG, '$1')
    .replace(TEXT_TAG, '')
    .replace(/&nbsp;/g, ' ')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&amp;/g, '&');

/** Whether a line of a slot holds a task's link. */
const hasTaskLink = (line) => line !== undefined && line.trim().split(/\s+/).some((part) => keyFromUrl(part));
const NUMBERED = /^\s*(\d+)\.\s/;

/** Reads a slot event description: {project, keys} (project from the "Project:" line, else the title). */
export function parseSlot(description, title = '') {
  const text = slotText(description);
  let project = null;
  const items = [];
  let pending = null;
  const lines = text.split(/\r?\n/);
  for (const [i, raw] of lines.entries()) {
    const line = raw.trim();
    const m = /^project:\s*(.+)$/i.exec(line);
    if (m && project === null) project = m[1].trim();
    const numbered = /^\d+\.\s+(.*)$/.exec(line);
    if (numbered) {
      // "1. Title (45 min)": the task's own length (older slots have none).
      const len = /^(.*?)\s*\((\d{1,4})\s*min\)$/.exec(numbered[1]);
      pending = len ? { title: len[1], minutes: Number(len[2]) || null } : { title: numbered[1], minutes: null };
    }
    // A link in a task's title is part of the title: the task's own link has the next line.
    if (numbered && !NUMBERED.test(lines[i + 1] || '') && hasTaskLink(lines[i + 1])) continue;
    for (const part of line.split(/\s+/)) {
      const k = keyFromUrl(part);
      if (k && !items.some((it) => it.key === k)) {
        items.push({ key: k, title: pending ? pending.title : '', url: part, minutes: pending ? pending.minutes : null });
        pending = null;
      }
    }
  }
  return { project: project || String(title || '').trim() || null, keys: items.map((it) => it.key), items };
}

/**
 * Whether a task of a time slot is open: loaded among the tasks and not done. A completed task (or
 * one Planner no longer has among the open tasks, which is how a done task looks after a reload)
 * leaves the slot in every calendar view but stays in its description and its panel, marked as
 * completed (Wim, 2026-12-11). `task`: the loaded task, or null/undefined. Android: Membership.
 */
export const slotTaskOpen = (task) => !!task && !task.done;

/**
 * A slot's items with the open ones first and the completed ones after them, each in its own order
 * (`open(item)` tells which). Every write keeps this order, so the rows drawn in the calendar (the
 * open ones) are the first items and a drop index counts the same in both (Android: Slots.openFirst).
 */
export function openFirst(items, open) {
  return [...items.filter((x) => open(x)), ...items.filter((x) => !open(x))];
}

/**
 * The description Planner writes into a slot event (fixed Dutch: every app parses it). A task with
 * its own length (`minutes`) gets it after its title: "1. Offerte (45 min)". The "Project:" line is
 * left out without a project and "Taken:" without tasks (Android: Slots.format).
 */
export function slotDescription(projectName, tasks) {
  const name = String(projectName || '').trim();
  const lines = [SLOT_HEADER, ...(name ? [`Project: ${name}`] : []), ''];
  if (tasks.length) lines.push('Taken:');
  tasks.forEach((t, i) => {
    // One line: a title with a line break would leave its second line behind as a note of somebody's own.
    lines.push(`${i + 1}. ${String(t.title || '').replace(/\s+/g, ' ')}${t.minutes ? ` (${t.minutes} min)` : ''}`);
    if (t.url) lines.push(t.url);
  });
  return lines.join('\n');
}

/** The lines of a slot's description that Planner doesn't write itself, around its own block: { before, after }. */
function slotNotes(description) {
  const lines = slotText(description).split(/\r?\n/);
  const header = lines.findIndex((x) => x.includes(SLOT_HEADER));
  // A task of Planner's is a numbered line with its link on the next one (Google can put a blank line
  // between them); any other numbered line is somebody's own (audit 2026-12-23, round 8).
  const next = [];
  for (let i = lines.length - 1, n; i >= 0; i -= 1) {
    next[i] = n;
    if (lines[i].trim()) n = lines[i];
  }
  const own = (x, i) =>
    i === header || hasTaskLink(x) || (NUMBERED.test(x) && hasTaskLink(next[i])) || (header !== -1 && i > header && (/^\s*Project:/i.test(x) || x.trim() === 'Taken:'));
  const part = (from, to) =>
    lines
      .slice(from, to)
      .filter((x, i) => !own(x, from + i))
      .join('\n')
      .replace(/\n{3,}/g, '\n\n')
      .trim();
  return header === -1 ? { before: part(0, lines.length), after: '' } : { before: part(0, header), after: part(header, lines.length) };
}

/**
 * Planner's own lines of a slot (`block`, from slotDescription) in the description the event has now:
 * what somebody else wrote there stays, above or under them. Android: Slots.withNotes.
 */
export function withSlotNotes(description, block) {
  const { before, after } = slotNotes(description);
  return [before, block, after].filter(Boolean).join('\n\n');
}

/**
 * A slot's items as they have to become, on the slot as Google has it now: `wanted` was made from a
 * copy that held the tasks `known` (keys). What another device added since joins at the end, what it
 * took out stays out. Android: Slots.rebase.
 */
export function rebaseSlotItems(known, wanted, now) {
  const had = new Set(known);
  const has = new Set(now.map((x) => x.key));
  const want = new Set(wanted.map((x) => x.key));
  return [...wanted.filter((x) => has.has(x.key) || !had.has(x.key)), ...now.filter((x) => !had.has(x.key) && !want.has(x.key))];
}

/** The calendars the projects keep their time slots in (each project picks one; several may share it). */
export const slotCalendars = (projects) => new Set((projects || []).map((p) => p && p.slotCal).filter(Boolean));

/** The calendars Planner writes in on its own: every time slot calendar and every routine category's calendar (always loaded and a filter row). */
export const plannerCalendars = (settings) => new Set([...slotCalendars(settings && settings.projects), ...routineCalendars(settings && settings.routines, settings && settings.projects)]);

/** Google's busy/free for a new time slot of `project`: busy unless the project says free. */
/** An event or time slot shown as free (Beschikbaar) gets a dashed border in the calendar (Wim, 2026-12-09). */
export const showsFree = (ev) => !!ev && ev.transparency === 'transparent';

export const slotTransparency = (project) => (project && project.slotFree ? 'transparent' : 'opaque');

/** The time slot calendar of a project (by id), or null when it has none. */
export const projectSlotCal = (projects, projectId) => (projects || []).find((p) => p.id === projectId)?.slotCal || null;

/**
 * A slot is a timed event without guests (never a status event: lib/statusEvents.js) that Planner
 * wrote as a slot for a project that exists (the slot header and the project id on the event), in any
 * calendar; or one in a calendar that is some project's time slot calendar, which Planner wrote as a slot (its description has
 * the slot header) or that is named after a project using that calendar. Ordinary events in a
 * shared calendar stay events.
 */
export function isSlot(ev, projects) {
  if (!ev || ev.hasGuests || ev.allDay || isStatus(ev)) return false;
  // Saved in a calendar of its own choice (Wim, 2026-12-17): Planner's slot header and the project id
  // it wrote on the event make it a slot in any calendar.
  if (ev.projectId && String(ev.description || '').includes(SLOT_HEADER) && (projects || []).some((p) => p && p.id === ev.projectId)) return true;
  const users = (projects || []).filter((p) => p && p.slotCal && p.slotCal === ev.calId);
  if (!users.length) return false;
  if (String(ev.description || '').includes(SLOT_HEADER)) return true;
  const title = String(ev.title || '').trim().toLowerCase();
  return !!title && users.some((p) => String(p.name || '').trim().toLowerCase() === title);
}

const lower = (x) => String(x || '').trim().toLowerCase();

/**
 * The project of a time slot (Android: Slots.parse). In this order: the project id Planner writes on
 * the event itself (`extendedProperties.private.plannerProject`, as on every other event, since
 * 2026-12-15), the "Project:" line of its description (a name no project has: none), its title, and the
 * one project that keeps its slots in the event's calendar. Matched by id first, so a renamed project keeps its slots. Null when
 * none fits. Only meaningful for an event that is a slot (isSlot).
 */
export function slotProject(ev, projects) {
  const list = (projects || []).filter(Boolean);
  if (!ev) return null;
  if (ev.projectId) {
    const byId = list.find((p) => p.id === ev.projectId);
    if (byId) return byId;
  }
  const named = (name) => (lower(name) && list.find((p) => lower(p.name) === lower(name))) || null;
  // A "Project:" line names the project, also one that no longer exists (then none).
  const line = parseSlot(ev.description, '').project;
  if (line) return named(line);
  const byTitle = named(ev.title);
  if (byTitle) return byTitle;
  const users = list.filter((p) => p.slotCal && p.slotCal === ev.calId);
  return users.length === 1 ? users[0] : null;
}

/**
 * The hidden property that ties a time slot to its project (lib/eventStyle.js PROJECT_PROP): written
 * with every slot Planner makes or changes, so the slot keeps its project when the project is renamed.
 */
export const slotProjectProp = (project) => (project && project.id ? { extendedProperties: { private: { plannerProject: project.id } } } : {});

/**
 * What an event is for Planner (docs/planner-spec.md, section 4, "Recognising events"): the one place
 * that decides it on Windows and the web (Android: EventKinds.of). In this order:
 * 'routine' (a planned routine moment, `plannerRoutine`), 'away' / 'focus' / 'location' (Google's
 * status events), 'slot' (isSlot), 'meeting' (has guests) or 'event'.
 */
export function eventKind(ev, projects) {
  if (!ev) return null;
  if (ev.routineId) return 'routine';
  const status = statusKind(ev);
  if (status) return status;
  if (isSlot(ev, projects)) return 'slot';
  return ev.hasGuests ? 'meeting' : 'event';
}

/** The Planner project of an event: a slot's (slotProject), else the one kept on the event (eventStyle.js). */
export function eventProjectId(ev, projects) {
  if (!ev) return null;
  if (isSlot(ev, projects)) return slotProject(ev, projects)?.id || null;
  return ev.projectId || null;
}

export const isMeeting = (ev) => !!ev.hasGuests;
/**
 * Whether tasks can be linked to an event (links in planning.meetings): every timed event that is
 * not a slot, with or without guests, as on the phone (CalendarModel.takesTasks). An all-day event
 * takes none: it has no time to give. A plain event hosts tasks like a meeting; only the look ("meeting" icon and label) stays for events with guests. Focus time takes tasks;
 * out of office and a working location don't.
 */
export const hostsTasks = (ev, projects) => !!ev && !isSlot(ev, projects) && statusKind(ev) !== 'away' && statusKind(ev) !== 'location' && !ev.allDay;

/**
 * Whether a task's own planning lies inside a time slot's window (Wim, 2026-12-19): timed (not for
 * whole days), starting at or after the slot's start and ending by its end. A task that keeps only a
 * start (noEnd) counts by its start, which has to fall before the slot's end. Android: Slots.inWindow.
 */
export function inSlotWindow(task, ev) {
  const tt = task && taskTimes(task);
  if (!tt || tt.allDay || !ev) return false;
  const start = new Date(ev.start).getTime();
  const end = new Date(ev.end).getTime();
  const s = tt.start.getTime();
  if (s < start || s >= end) return false;
  return noEnd(task) || tt.end.getTime() <= end;
}

/**
 * The time a task in a slot has of its own, to show on its row, or null when it simply has the slot's
 * times (start and end, or the start for a task without an end). Android: Slots.ownTime.
 */
export function slotOwnTime(task, ev) {
  const tt = task && taskTimes(task);
  if (!tt || tt.allDay || !ev) return null;
  const same = tt.start.getTime() === new Date(ev.start).getTime() && (noEnd(task) || tt.end.getTime() === new Date(ev.end).getTime());
  return same ? null : { start: tt.start, end: noEnd(task) ? null : tt.end };
}

/**
 * Where a slot's task goes when its slot moves or changes length from `from` to `to` ({start, end}):
 * it moves along by as much as the start moved and stays inside the new window, pushed in at the
 * edge; a task as long as the slot or longer (or one that had the slot's times) gets the slot's
 * times. A task without an end keeps having none. Returns {ps, pe}, or null for a task without a
 * timed planning. Android: Slots.follow.
 */
export function followSlot(task, from, to) {
  const tt = task && taskTimes(task);
  if (!tt || tt.allDay) return null;
  const f0 = new Date(from.start).getTime();
  const f1 = new Date(from.end).getTime();
  const t0 = new Date(to.start).getTime();
  const t1 = new Date(to.end).getTime();
  const open = noEnd(task);
  const len = open ? 0 : tt.end - tt.start;
  const whole = tt.start.getTime() === f0 && (open || tt.end.getTime() === f1);
  if (whole || len >= t1 - t0) return { ps: offsetISO(new Date(t0)), pe: open ? null : offsetISO(new Date(t1)) };
  // A task without an end keeps at least a quarter of an hour of its slot after its start.
  const last = open ? Math.max(t0, t1 - 15 * 60000) : t1 - len;
  const s = Math.min(Math.max(tt.start.getTime() + (t0 - f0), t0), last);
  return { ps: offsetISO(new Date(s)), pe: open ? null : offsetISO(new Date(s + len)) };
}

const samePlan = (a, b) => {
  const at = (v) => (v ? new Date(v).getTime() : null);
  return at(a.ps) === at(b.ps) && at(a.pe) === at(b.pe);
};

/**
 * [followSlot], or for "Ongedaan maken" the time the task had: `went` is {key: {was, now}} of the
 * change that is taken back. A shorter slot squeezes its tasks together, which moving back alone
 * can't undo. A task planned otherwise since follows as always. Android: Slots.followBack.
 */
export function followBack(task, from, to, went) {
  const h = went && went[task.key];
  return h && (samePlan(task, h.now) || samePlan(task, h.was)) ? h.was : followSlot(task, from, to);
}

/**
 * Which time slot holds which task (Android: MembershipRules.compute, the slot part). A slot's
 * description lists its tasks, but the task's own planning decides: a task is in the slot only while
 * it is open and its planning lies inside the slot's window (inSlotWindow; Wim, 2026-12-19: a task
 * keeps its own time in its slot, e.g. 15:00 in a slot of 10:00-17:00). Planned outside the window,
 * on another day, for whole days or not at all, it is not drawn in the slot (it shows at its own
 * planning instead) and nothing plans it back. A task listed in two slots is in the first.
 * `events`: the loaded events; only slots count.
 * Returns {members: {blockId: [task]}, hostOf: {taskKey: blockId}}, blockId = "ev:<calId>:<eventId>" as in dayBlocks.
 */
export function slotMembership({ events, tasks, projects }) {
  const byKey = Object.fromEntries((tasks || []).map((t) => [t.key, t]));
  const members = {};
  const hostOf = {};
  for (const ev of events || []) {
    if (!isSlot(ev, projects)) continue;
    const id = `ev:${ev.calId}:${ev.id}`;
    const list = [];
    for (const key of parseSlot(ev.description, ev.title).keys) {
      const task = byKey[key];
      if (!slotTaskOpen(task) || hostOf[key] || !inSlotWindow(task, ev)) continue;
      hostOf[key] = id;
      list.push(task);
    }
    members[id] = list;
  }
  return { members, hostOf };
}

/** How long a planning Planner keeps for a task that is no longer loaded stays (days after it ended). */
export const PLAN_KEEP_DAYS = 90;

/**
 * The `plans` of the synced planning document (task id -> {ps, pe}) without the plannings of tasks
 * that are no longer loaded (completed or deleted in their service) and that ended more than
 * `days` before `today`, so the document does not keep growing (Wim, 2026-12-15, structure
 * analysis 3). Only call it after every source loaded. `loadedIds`: the ids of the loaded tasks.
 * Returns the same object when nothing goes (Android: Planning.prunePlans).
 */
const planKey = (id) => String(id || '').replace(/-/g, '').toLowerCase();

export function prunePlans(plans, loadedIds, today, days = PLAN_KEEP_DAYS) {
  const loaded = new Set((loadedIds || []).map(planKey));
  const limit = addDays(dayStart(today), -days);
  let out = null;
  for (const [id, plan] of Object.entries(plans || {})) {
    if (loaded.has(planKey(id))) continue;
    const last = parseAny((plan && (plan.pe || plan.ps)) || '');
    // Never readable: it holds nothing.
    const gone = !last || Number.isNaN(last.getTime()) || last < limit;
    if (!gone) continue;
    if (!out) out = { ...plans };
    delete out[id];
  }
  return out || plans;
}

/** The same for the document's `deadlines` (task id -> value): gone once that long past. */
export function pruneDeadlines(deadlines, loadedIds, today, days = PLAN_KEEP_DAYS) {
  const asPlans = Object.fromEntries(Object.entries(deadlines || {}).map(([id, v]) => [id, { ps: v }]));
  const kept = prunePlans(asPlans, loadedIds, today, days);
  return kept === asPlans ? deadlines : Object.fromEntries(Object.keys(kept).map((id) => [id, deadlines[id]]));
}

/**
 * The planning value for a timed range or for whole days. Whole days: `ps` is the first day and
 * `pe` the last one when `end` (the day after the last) makes it more than one day, as on Android.
 */
export function planRange(start, end, allDay = false) {
  if (allDay) {
    const last = end ? addDays(dayStart(end), -1) : null;
    return { ps: ymd(start), pe: last && last > dayStart(start) ? ymd(last) : null };
  }
  return { ps: offsetISO(start), pe: end ? offsetISO(end) : null };
}

/**
 * A task planned at a moment with no end: its service keeps only a start (ClickUp's or Google's due
 * date as the planning, `planWhere` 'service'), or its planning has no end (a Notion date with a
 * start time only).
 */
export const noEnd = (task) => !!(task && task.ps && !isDateOnly(task.ps) && (task.planWhere === 'service' || !task.pe));

/** {start, end, allDay} of a task's planning, or null. A whole-day plan runs to its last day `pe` (a day too). */
export function taskTimes(task) {
  if (!task.ps) return null;
  const start = parseAny(task.ps);
  if (!start || Number.isNaN(start.getTime())) return null;
  if (isDateOnly(task.ps)) {
    const last = isDateOnly(task.pe) ? parseAny(task.pe) : null;
    return { start, end: addDays(last && !Number.isNaN(last.getTime()) && last > start ? last : start, 1), allDay: true };
  }
  let end = task.pe ? parseAny(task.pe) : null;
  if (!end || Number.isNaN(end.getTime()) || end <= start) end = new Date(start.getTime() + DEFAULT_TASK_MINUTES * 60000);
  return { start, end, allDay: false };
}

/** How many whole days a task is planned for: 1 for one day, a time or no planning. */
export function planDays(task) {
  const tt = taskTimes(task);
  return tt && tt.allDay ? Math.max(1, Math.round((tt.end - tt.start) / 86400000)) : 1;
}

/**
 * Where a task dropped on a whole day in Planning lands (Wim, 2026-12-14): Planning has no hours, so
 * a task planned at a time keeps that time of day on the new day, with `minutes` as its length
 * (null: it keeps having no end). One without a time (or planned for whole days) gets the whole
 * day: null.
 */
export function keepTimeOnDay(task, day, minutes) {
  const tt = taskTimes(task);
  if (!tt || tt.allDay) return null;
  const days = Math.round((dayStart(day) - dayStart(tt.start)) / 86400000);
  return { start: addDays(tt.start, days), minutes: noEnd(task) ? null : minutes };
}

/**
 * The planning as Taken's cards show it: the day, then its start and end ("za 5 dec 10:00–11:00"),
 * only the start when the task keeps no end, only the day for a whole-day plan (same as Android's
 * Format.planned). `date` and `time` format a Date.
 */
export function plannedLabel(task, date, time) {
  const tt = taskTimes(task);
  if (!tt) return '';
  const day = date(tt.start);
  if (tt.allDay) return day;
  return noEnd(task) ? `${day} ${time(tt.start)}` : `${day} ${time(tt.start)}–${time(tt.end)}`;
}

// Meeting links (explicit, in the synced planning document).

/** An event the calendar shows: not cancelled and not declined by you (as Agenda.visible on Android). */
export const eventShown = (ev) => ev.status !== 'cancelled' && ev.selfDeclined !== true;

export const meetingIsGone = (ev) => !ev || ev.status === 'cancelled' || ev.selfDeclined === true;

/**
 * What to do with one link after loading: 'keep', 'move' (planning follows the meeting) or
 * 'drop' (meeting deleted, declined or now all day; the task stays loose at its planning).
 */
export function checkMeetingLink(event, task) {
  if (meetingIsGone(event) || event.allDay) return { action: 'drop' };
  // A task without a planning is no longer in the meeting: never planned back at its time (#244).
  if (!task || !taskTimes(task)) return { action: 'keep' };
  const want = planRange(event.start, event.end, false);
  // A task with a time of its own inside a timed event stays at it (Wim, 2026-12-20, as in a time slot).
  return inSlotWindow(task, event) ? { action: 'keep' } : { action: 'move', ...want };
}

/** Links a task to a meeting: the new meetings map and the planning to write. */
export function linkToMeeting(meetings, task, event) {
  return {
    meetings: { ...meetings, [task.key]: { cal: event.calId, ev: event.id } },
    plan: planRange(event.start, event.end, event.allDay),
  };
}

/**
 * What to do with a link after loading: 'check' it against its loaded `event`, 'fetch' the event
 * (not in the loaded weeks: moved far away, or gone) or 'skip' it. A link is skipped, never fetched
 * or dropped, while its calendar is not in the loaded calendar list (an extra Google account that
 * is not loaded would answer "not found" through the main account) or that calendar failed to load.
 */
export function meetingLinkStep(link, { events = [], calendars = [], eventErrors = {} } = {}) {
  if (!link || !link.cal || !link.ev) return { action: 'skip' };
  const event = events.find((x) => x.calId === link.cal && x.id === link.ev);
  if (event) return { action: 'check', event };
  if (!calendars.some((c) => c.id === link.cal) || eventErrors[link.cal]) return { action: 'skip' };
  return { action: 'fetch' };
}

/** The links of the events for which `match(link)` holds, now to the calendar and event `to(link)` answers. */
export function moveMeetingLinks(meetings, match, to) {
  return Object.fromEntries(Object.entries(meetings || {}).map(([key, link]) => [key, link && match(link) ? { ...link, ...to(link) } : link]));
}

/** Puts back the links in `links` ([key, link]) of tasks that have no other link by now. */
export function restoreLinks(meetings, links) {
  return { ...Object.fromEntries(links), ...meetings };
}

/** Drops a task's link; the planning stays. */
export function unlinkFromMeeting(meetings, key) {
  const out = { ...meetings };
  delete out[key];
  return out;
}

/** A link's order number `o`, or Infinity when it has none (older links and apps). */
const linkOrder = (link) => (link && typeof link.o === 'number' && Number.isFinite(link.o) ? link.o : Infinity);

/**
 * Tasks linked to an event: by their order number `o` first (set by reordering), then the ones
 * without one by planning start, then title (the order before order numbers existed).
 */
export function meetingTasks(meetings, event, tasksByKey) {
  return Object.entries(meetings || {})
    .filter(([, l]) => l && l.cal === event.calId && l.ev === event.id)
    .map(([k, l]) => ({ task: tasksByKey[k], o: linkOrder(l) }))
    .filter((x) => x.task && taskTimes(x.task))
    .sort((a, b) => (a.o === b.o ? 0 : a.o < b.o ? -1 : 1) || (taskTimes(a.task)?.start || 0) - (taskTimes(b.task)?.start || 0) || String(a.task.title).localeCompare(String(b.task.title)))
    .map((x) => x.task);
}

/** The meetings map with order numbers 0, 1, 2, … for these task keys of `event`, in this order. */
export function orderMeeting(meetings, event, keys) {
  const out = { ...meetings };
  keys.forEach((k, i) => {
    out[k] = { ...(out[k] || {}), cal: event.calId, ev: event.id, o: i };
  });
  return out;
}

/**
 * Links a task to a meeting at insertion index `index` among its tasks as drawn (the task itself
 * counting when it already is in this meeting). Every task of the meeting then gets its order
 * number. Returns the new meetings map and the planning to write.
 */
export function placeInMeeting(meetings, task, event, index, tasksByKey) {
  const current = meetingTasks(meetings, event, tasksByKey).map((x) => ({ key: x.key }));
  const keys = dropIntoList(current, { key: task.key }, index).map((x) => x.key);
  const linked = linkToMeeting(meetings, task, event);
  return { meetings: orderMeeting(linked.meetings, event, keys), plan: linked.plan };
}

// Deadline buckets (Taken).

const deadlineDay = (t) => (t.deadline ? dayStart(parseAny(t.deadline)) : null);

/** The deadline buckets, in time order. Every bucket is a period relative to today. */
export const BUCKETS = ['overdue', 'today', 'tomorrow', 'restOfWeek', 'nextWeek', 'weekAfter', 'restOfMonth', 'nextMonth', 'later', 'none'];
/** Complete tasks (shown only when Taken's filter asks for them) go in a last bucket of their own. */
const DONE = 'done';

/** The exclusive end of each period of BUCKETS that has one (Te laat … Volgende maand), seen from [today]. */
function bucketEnds(today, weekStart) {
  const t0 = dayStart(today);
  const offset = (t0.getDay() - weekStart + 7) % 7;
  const weekEnd = addDays(t0, 7 - offset);
  const monthEnd = new Date(t0.getFullYear(), t0.getMonth() + 1, 1);
  const nextMonthEnd = new Date(t0.getFullYear(), t0.getMonth() + 2, 1);
  // Exclusive end of each period, never before the end of the one before.
  const ends = [t0, addDays(t0, 1), addDays(t0, 2), weekEnd, addDays(weekEnd, 7), addDays(weekEnd, 14), monthEnd, nextMonthEnd];
  for (let i = 1; i < ends.length; i++) if (ends[i] < ends[i - 1]) ends[i] = ends[i - 1];
  return ends;
}

/** The bucket a day (a Date) falls in, as a deadline on that day would. Android: TaskGrouping.groupOf. */
export function dayBucket(day, today, weekStart = 1) {
  const i = bucketEnds(today, weekStart).findIndex((end) => day < end);
  return i === -1 ? 'later' : BUCKETS[i];
}

/**
 * Groups the open tasks by deadline into relative periods (spec section 6): Te laat, Vandaag,
 * Morgen, Rest van deze week, Volgende week, Over twee weken, Rest van deze maand, Volgende maand,
 * Later, Zonder deadline. Each period starts where the one before ends, so a deadline lands in
 * exactly one; empty buckets are left out.
 * Each: {id, kind, tasks: [], open: [], planned: []} with kind one of BUCKETS; `tasks` is open and
 * planned together in one list (Taken shows planned tasks inline, marked with a calendar icon).
 * `projectOrder`: the project ids in the order of the settings.
 */
export function deadlineBuckets(tasks, today, weekStart = 1, projectOrder = []) {
  const ends = bucketEnds(today, weekStart);
  const buckets = [...BUCKETS, DONE].map((kind) => ({ id: kind, kind, tasks: [], open: [], planned: [] }));
  for (const task of tasks) {
    if (task.done) {
      buckets[buckets.length - 1].tasks.push(task);
      buckets[buckets.length - 1].open.push(task);
      continue;
    }
    const d = deadlineDay(task);
    let i;
    if (!d || Number.isNaN(d.getTime())) i = BUCKETS.length - 1;
    else {
      i = ends.findIndex((end) => d < end);
      if (i === -1) i = ends.length;
    }
    (task.ps ? buckets[i].planned : buckets[i].open).push(task);
    buckets[i].tasks.push(task);
  }
  // Within a bucket: deadline, then planning (Wim, 2026-12-11; Zonder deadline thus goes by planning,
  // 2026-12-06), then the project's place in the settings, then title (Android: TaskGrouping.group).
  const place = (t) => {
    const i = projectOrder.indexOf(t.projectId);
    return i === -1 ? projectOrder.length : i;
  };
  const sort = byDeadline((a, b) => place(a) - place(b));
  for (const b of buckets) {
    b.tasks.sort(sort);
    b.open.sort(sort);
    b.planned.sort(sort);
  }
  return buckets.filter((b) => b.tasks.length);
}

// Day layout.

/** Side-by-side columns for overlapping blocks: adds {col, cols} to each {start, end} item. */
export function layoutColumns(items) {
  const sorted = [...items].sort((a, b) => a.start - b.start || b.end - a.end);
  const out = [];
  let group = [];
  let groupEnd = -Infinity;
  const flush = () => {
    const cols = [];
    for (const it of group) {
      let c = cols.findIndex((end) => end <= it.start);
      if (c === -1) {
        c = cols.length;
        cols.push(it.end);
      } else cols[c] = it.end;
      it.col = c;
    }
    for (const it of group) it.cols = cols.length;
    out.push(...group);
    group = [];
  };
  for (const it of sorted) {
    const item = { ...it };
    if (group.length && item.start >= groupEnd) flush();
    groupEnd = group.length ? Math.max(groupEnd, item.end) : item.end;
    group.push(item);
  }
  if (group.length) flush();
  return out;
}

/**
 * True when the events of `day` are loaded (`loaded` is the {from, to} range of the last event
 * load, null before the first one). Until then a day shows no planned tasks: a task in a time slot
 * or linked to a meeting would otherwise show as a loose block first. `undefined`: no events to
 * wait for (Google not connected).
 */
export function eventsLoadedOn(day, loaded) {
  if (loaded === undefined) return true;
  if (!loaded) return false;
  const d0 = dayStart(day);
  return loaded.from <= d0 && addDays(d0, 1) <= loaded.to;
}

/**
 * A planned task that is not done and whose planning ended before `today` (Wim, 2026-12-08): it
 * stays in sight on today until it is ticked off or planned again. The same rule as Taken's
 * "Niet ingepland" (lib/taskRange.js stillToPlan); Android: Planning.plannedPast.
 */
export function plannedPast(task, today) {
  if (!task || task.done || !today) return false;
  const tt = taskTimes(task);
  return !!tt && tt.end <= dayStart(today);
}

/**
 * Whether a `plannedPast` task also comes to today (Wim, 2026-12-12): only a task with a planning and
 * no deadline. One with a deadline stays on its own day only (it is in Taken). Android:
 * Planning.carriesOver.
 */
export function carriesOver(task, today) {
  return plannedPast(task, today) && !task.deadline;
}

/**
 * The tasks `carriesOver` brings to today, oldest planning first, loose: without the time slot they
 * were in (Wim, 2026-12-12: its name isn't needed).
 */
export function overdueTasks(tasks, today) {
  return tasks
    .filter((t) => carriesOver(t, today))
    .sort((a, b) => taskTimes(a).start - taskTimes(b).start || String(a.title).localeCompare(String(b.title)));
}

/**
 * The blocks of one day: events (slots with their tasks, other events with their linked tasks) and
 * loose planned tasks, these only once the day's events are loaded (`loadedRange`, see
 * eventsLoadedOn). With `projects` (the settings' projects) a slot block gets its `projectId`, by
 * the project name in its description. A status event's kind is 'away', 'focus' or 'location'. Returns {allDay: [...], timed: [...with col/cols]} in minutes of the day.
 * An open task stays on its own day, in its time slot or meeting too (Wim, 2026-12-12). With `today`,
 * one without a deadline whose planning ended before today (`carriesOver`) also shows on today first
 * in the all-day row, loose, as a block with `overdue: true` (Wim, 2026-12-08). That block has its own
 * id, so weekLayout never joins it with the one on its own day into one bar (Wim, 2026-12-22).
 * `labels`: what goes on the day line instead (a working location, a whole day away, an all-day
 * event of a compact calendar; `compact(calId, type)` from lib/dayLabels.js), each {type: 'label', id, kind, event}.
 * `routineMoments(day)`: the routines planned on the day (lib/routines.js calendarMoments), each a
 * block {type: 'routine', id, moment}: with a time as long as its Google event, or one row high (as a
 * task without an end), without one in the all-day row. Their events are left out of the events.
 */
export function dayBlocks({ day, events, tasks, meetings, loadedRange, projects, today, compact, routineMoments }) {
  const d0 = dayStart(day);
  const d1 = addDays(d0, 1);
  const byKey = Object.fromEntries(tasks.map((t) => [t.key, t]));
  const inSlot = new Set();
  const linked = new Set(Object.keys(meetings || {}));
  const allDay = [];
  const timed = [];
  // Holidays, birthdays, a whole day away and the working location: the day line (lib/dayLabels.js).
  const labels = [];
  // At least 15 minutes high, counted from where the block starts on this day; `shownEnd` is the
  // real end, for a text that names the time (the Agenda list: "15:00 – 15:10", not 15:15).
  const clip = (start, end) => {
    const from = start < d0 ? 0 : minutesOfDay(start);
    const to = end >= d1 ? 1440 : minutesOfDay(end);
    return { start: from, end: Math.max(to, from + 15), shownEnd: to };
  };
  // Which slot holds which task (Android: Membership): only the slots of this day can hold a task planned on it.
  const members = slotMembership({ events: events.filter((ev) => ev.start < d1 && ev.end > d0), tasks, projects });
  for (const k of Object.keys(members.hostOf)) inSlot.add(k);

  for (const ev of events) {
    if (!(ev.start < d1 && ev.end > d0)) continue;
    // A planned routine is drawn as the routine (routineMoments), not as an event.
    if (ev.routineId && routineMoments) continue;
    const label = labelKind(ev, d0, d1, compact);
    if (label) {
      labels.push({ type: 'label', id: `ev:${ev.calId}:${ev.id}`, kind: label, event: ev });
      continue;
    }
    const kind = eventKind(ev, projects);
    // A routine's event without routineMoments is drawn as an ordinary event.
    const block = { type: 'event', id: `ev:${ev.calId}:${ev.id}`, event: ev, kind: kind === 'routine' ? 'event' : kind, tasks: [] };
    if (block.kind === 'slot') {
      const project = slotProject(ev, projects);
      block.project = project ? project.name : parseSlot(ev.description, ev.title).project;
      block.projectId = project ? project.id : null;
      // Only the tasks the slot holds now (slotMembership): open, and planned inside its window.
      block.tasks = members.members[block.id] || [];
    } else if (hostsTasks(ev, projects)) {
      block.tasks = meetingTasks(meetings, ev, byKey);
    }
    if (ev.allDay) allDay.push(block);
    else timed.push({ ...block, ...clip(ev.start, ev.end) });
  }
  const loaded = eventsLoadedOn(day, loadedRange);
  const overdue = [];
  if (today && loaded && sameDay(d0, today)) {
    for (const task of overdueTasks(tasks, today)) {
      if (inSlot.has(task.key) || timed.some((b) => b.tasks.includes(task))) continue;
      overdue.push({ type: 'task', id: `task:${task.key}@today`, task, overdue: true });
    }
  }
  allDay.unshift(...overdue);
  for (const task of loaded ? tasks : []) {
    if (task.done || inSlot.has(task.key)) continue;
    const tt = taskTimes(task);
    if (!tt) continue;
    // With only a start it is drawn for half an hour: one at 23:15 is over before the next day.
    if (!tt.allDay && noEnd(task)) tt.end = addMinutes(tt.start, NO_END_MINUTES);
    if (!(tt.start < d1 && tt.end > d0)) continue;
    if (linked.has(task.key) && timed.some((b) => b.type === 'event' && b.kind !== 'slot' && b.tasks.includes(task))) continue;
    const block = { type: 'task', id: `task:${task.key}`, task };
    if (tt.allDay) allDay.push(block);
    else if (noEnd(task)) timed.push({ ...block, noEnd: true, ...clip(tt.start, tt.end) });
    else timed.push({ ...block, ...clip(tt.start, tt.end) });
  }
  for (const m of routineMoments ? routineMoments(d0) : []) {
    const block = { type: 'routine', id: m.id, moment: m };
    if (!m.time) {
      allDay.push(block);
      continue;
    }
    const [h, min] = m.time.split(':').map(Number);
    // The clock's time, also on the day the clock changes.
    const start = atMinutes(d0, h * 60 + min);
    // In Google Calendar it lasts as long as its event; else one row, as a task without an end.
    const ev = m.log && m.log.event;
    if (ev && ev.minutes) timed.push({ ...block, ...clip(start, addMinutes(start, ev.minutes)) });
    else timed.push({ ...block, noEnd: true, ...clip(start, addMinutes(start, NO_END_MINUTES)) });
  }
  return { allDay, timed: layoutColumns(timed), labels };
}

// Dragging.

/** Minutes of the day under a y position in the grid, snapped. */
export function minutesAt(y, hourHeight, fromHour, step = 15) {
  const m = fromHour * 60 + (y / hourHeight) * 60;
  return Math.max(0, Math.min(1440 - step, Math.round(m / step) * step));
}

/**
 * Start minutes of a block dropped with the pointer `y` px below the top of the day column, held
 * `grab` minutes below the block's own start (0 for a task from the list). Rounded once, to the
 * nearest `step`, so the block lands where the preview shows it; kept inside the day. A block that
 * already runs over midnight (22:00 to 06:00) may stay so: some of it stays on the day, and a
 * negative minute is the day before.
 */
export function dropStart(y, hourHeight, grab, duration, { step = 15, overMidnight = false } = {}) {
  const minutes = (y / hourHeight) * 60 - (grab || 0);
  if (!overMidnight) return snapStart(minutes, duration, step);
  return Math.max(step - duration, Math.min(1440 - step, Math.round(minutes / step) * step));
}

/** Whether something from `start` to `end` (Date) runs over midnight (22:00 to 0:00 doesn't). */
export const overMidnight = (start, end) => end > start && new Date(end.getTime() - 1).toDateString() !== start.toDateString();

/**
 * What an event (`ev`) picked up from its row on `day` in the list drags with it. Beside the hours it can
 * be dropped at a time: it then starts at the pointer and keeps its length.
 */
export const listDrag = (ev, day) => ({
  type: 'event',
  ev,
  grabDay: day,
  offset: 0,
  duration: Math.round((ev.end - ev.start) / 60000),
  overMidnight: overMidnight(ev.start, ev.end),
});

/**
 * The end (minutes of the day) of a block whose bottom edge is dragged to `pointerMinutes`: on the
 * `step` grid, at least one step after its start and not past midnight (Android: Planning.resizeMinute).
 */
export function resizeEnd(startMinutes, pointerMinutes, step = 15) {
  return Math.min(1440, Math.max(startMinutes + step, Math.round(pointerMinutes / step) * step));
}

/**
 * The end (minutes of the day) of a stretch selected on the empty grid from `startMinutes` with the
 * pointer `y` px below the top of the day: as for a block's bottom edge, so it can end at midnight.
 */
export const selectionEnd = (startMinutes, y, hourHeight, step = 15) => resizeEnd(startMinutes, (y / hourHeight) * 60, step);

/** Start minutes for a dropped block of `duration` minutes, kept inside the day. */
export function snapStart(minutes, duration, step = 15) {
  const s = Math.round(minutes / step) * step;
  return Math.max(0, Math.min(1440 - duration, s));
}

export const atMinutes = (day, minutes) => new Date(day.getFullYear(), day.getMonth(), day.getDate(), 0, minutes);

/** Moves item `from` to position `to` (an insertion index in the original list). */
export function moveItem(list, from, to) {
  const out = [...list];
  const [item] = out.splice(from, 1);
  out.splice(to > from ? to - 1 : to, 0, item);
  return out;
}

/** The list with item `i` one place up (`step` -1) or down (+1): the Hoger / Lager buttons. */
export const stepItem = (list, i, step) => moveItem(list, i, step < 0 ? i - 1 : i + 2);

/**
 * A slot's task list after `item` is dropped at insertion index `index` (counted among the rows as
 * drawn, so the dragged row itself counts when it already is in this list; null = at the end).
 * Already in the list: it moves (reorder). Otherwise it is inserted there.
 */
export function dropIntoList(items, item, index) {
  const at = index == null ? items.length : Math.max(0, Math.min(index, items.length));
  const from = items.findIndex((x) => x.key === item.key);
  if (from !== -1) return moveItem(items, from, at);
  const out = [...items];
  out.splice(at, 0, item);
  return out;
}

/** The insertion index for a pointer at y among rows [{top, height}]. */
export function insertIndex(y, rows, x) {
  for (let i = 0; i < rows.length; i += 1) {
    const r = rows[i];
    // Chips side by side on one line (chipLayout): the side of the chip's middle counts.
    const side = x != null && r.left != null && rows.some((o, j) => j !== i && o.top === r.top);
    if (side ? y < r.top || (y < r.top + r.height && x < r.left + r.width / 2) : y < r.top + r.height / 2) return i;
  }
  return rows.length;
}

/**
 * How `count` tasks fit in an event block `height` high (Wim, 2026-12-08: a slot keeps its
 * length, so a short one must still show its tasks). The title takes `title`, every line under
 * it `line`. Room for all tasks: one task per line. More tasks than lines: they share the lines
 * side by side, equally wide, the first lines taking one more. No line under the title: the tasks
 * share the title's line. No time line: the hours beside the grid show it (Wim, 2026-12-24).
 * Returns {header (tasks on the title's line), rows (tasks per line under the title)}.
 * Same rule as ChipLayout on Android.
 */
export function chipLayout(height, count, title = CHIP_TITLE, line = CHIP_LINE) {
  const free = Math.max(0, Math.floor((height - title) / line));
  if (!count) return { header: 0, rows: [] };
  if (!free) return { header: count, rows: [] };
  if (count <= free) return { header: 0, rows: Array(count).fill(1) };
  const rows = Array.from({ length: free }, (_, i) => Math.floor(count / free) + (i < count % free ? 1 : 0));
  return { header: 0, rows };
}

/** How many lines of title fit in a block `height` high without tasks (borders and padding: 6 px, a line 15.6 px, index.css): at least one. */
export const titleLines = (height) => Math.max(1, Math.floor((height - 6) / 15.6));

/** Whether a block is high enough for a title that runs down it, where its day is too narrow for one across (px). */
export const isTall = (height) => height >= 56;

/** The title line of an event block and every line of tasks under it, in px (index.css). */
export const CHIP_TITLE = 20;
export const CHIP_LINE = 18;

/**
 * The height of an item in the Planning list: it grows with the item's length,
 * from 44 px for a short one up to 112 px from four hours on, so a long event never takes the
 * screen. An all-day item (`minutes` null) has no length to show: one line.
 */
export const SCHEDULE_ITEM = { min: 44, max: 112, perHour: 17 };
export function scheduleItemHeight(minutes, compact = false) {
  // Beside the week (a mouse, little room) an item takes no more than its line.
  const min = compact ? 34 : SCHEDULE_ITEM.min;
  if (minutes == null) return min;
  const h = min + (Math.max(0, minutes) / 60) * SCHEDULE_ITEM.perHour;
  return Math.round(Math.min(SCHEDULE_ITEM.max, h));
}

/**
 * The "Planning" list (as Google Calendar's schedule): for each of `days`, its items in order
 * (all-day first, then by start). A day without items is left out, except today and the day that was
 * asked for (`asked`, "2026-12-28"); a day whose events are not loaded yet is left out too, unless asked for. Returns [{day, items, labels}]; a day with only labels
 * (a holiday, a day away) shows too, as its line.
 */
export function scheduleDays({ days, today, asked = [], ...data }) {
  const out = [];
  for (const day of days) {
    const kept = asked.includes(ymd(day));
    if (!kept && !eventsLoadedOn(day, data.loadedRange)) continue;
    const { allDay, timed, labels } = dayBlocks({ day, today, ...data });
    const items = [...allDay, ...timed.sort((a, b) => a.start - b.start)];
    if (kept || items.length || labels.length || sameDay(day, today)) out.push({ day, items, labels, timed });
  }
  return out;
}

// Snapping tasks of one project into a time slot.

/** Minutes a task takes on its own: its planned length when it is timed, else the default hour. */
export function taskMinutes(task) {
  const tt = taskTimes(task);
  if (!tt || tt.allDay) return DEFAULT_TASK_MINUTES;
  return Math.max(15, Math.round((tt.end - tt.start) / 60000));
}

/**
 * The block a dragged task of project `projectId` (named `projectName`) snaps into when dropped at
 * [start, end) (minutes of the day) among a day's timed `blocks` (dayBlocks): a loose task of the
 * same project, or a slot of that project, that overlaps the drop or touches it. A slot is matched
 * by its project id; by name only when the slot block carries no id. Tasks of other projects and
 * every other event never take it. The task's own block (`selfKey`) doesn't count.
 * The block with the most overlap wins, then the nearest. Null: no snap, an ordinary drop.
 */
export function snapTarget(blocks, { projectId, projectName, start, end, selfKey, newSlot = true }) {
  if (!projectId && !projectName) return null;
  const name = String(projectName || '').trim().toLowerCase();
  const same = (b) => {
    // Two tasks only make a new slot when the project has a time slot calendar (`newSlot`).
    if (b.type === 'task') return newSlot && !!projectId && b.task.projectId === projectId && b.task.key !== selfKey;
    if (b.kind !== 'slot') return false;
    if (b.projectId) return !!projectId && b.projectId === projectId;
    return !!name && String(b.project || '').trim().toLowerCase() === name;
  };
  let best = null;
  let bestScore = -Infinity;
  for (const b of blocks) {
    if (!same(b) || b.start > end || b.end < start) continue;
    const overlap = Math.min(b.end, end) - Math.max(b.start, start);
    const score = overlap * 10000 - Math.abs(b.start - start);
    if (score > bestScore) {
      best = b;
      bestScore = score;
    }
  }
  return best;
}

/**
 * A slot after the task `key` leaves it. `slot` = {start, end} (Dates), `items` its tasks as parsed
 * (with `minutes` when known). The slot keeps its length: only you change it (Wim, 2026-12-08). One
 * open task left: `dissolve` holds it with its own length (unknown: the slot's), as the slot turns back
 * into that planned task; one completed task (`done`) keeps its slot. Returns {items, end, dissolve}.
 */
export function slotAfterLeave(slot, items, key) {
  const rest = items.filter((x) => x.key !== key);
  if (rest.length === items.length) return { items, end: slot.end, dissolve: null };
  const total = Math.round((slot.end - slot.start) / 60000);
  if (rest.length === 1 && !rest[0].done) return { items: rest, end: slot.end, dissolve: { ...rest[0], minutes: rest[0].minutes || total } };
  return { items: rest, end: slot.end, dissolve: null };
}

/** Google Calendar's 11 event colours (colorId to hex). */
export const GOOGLE_EVENT_COLORS = { 1: '#7986CB', 2: '#33B679', 3: '#8E24AA', 4: '#E67C73', 5: '#F6BF26', 6: '#F4511E', 7: '#039BE5', 8: '#616161', 9: '#3F51B5', 10: '#0B8043', 11: '#D50000' };

/** The Google event colour (colorId) nearest to a project colour `#RRGGBB`, or null. */
export function nearestEventColor(hex) {
  const rgb = (h) => {
    const m = /^#?([0-9a-f]{6})$/i.exec(String(h || ''));
    return m ? [0, 2, 4].map((i) => parseInt(m[1].slice(i, i + 2), 16)) : null;
  };
  const want = rgb(hex);
  if (!want) return null;
  let best = null;
  let bestD = Infinity;
  for (const [id, c] of Object.entries(GOOGLE_EVENT_COLORS)) {
    const [r, g, b] = rgb(c);
    // Weighted distance: closer to how far apart two colours look than plain RGB.
    const rm = (want[0] + r) / 2;
    const d = (2 + rm / 256) * (want[0] - r) ** 2 + 4 * (want[1] - g) ** 2 + (2 + (255 - rm) / 256) * (want[2] - b) ** 2;
    if (d < bestD) {
      bestD = d;
      best = id;
    }
  }
  return best;
}

/**
 * The slot actions in a calendar block's menu (right-click on the PC, long-press on the phone): a
 * time slot split into its tasks or fitted to them. Omzetten naar projecttijd and Kopiëren als
 * projecttijd are gone on every platform (Wim, 2026-12-17).
 * `b`: {kind: 'event'|'meeting'|'slot', allDay, writable, tasks (count)}.
 */
export function blockMenu(b) {
  if (!b || b.allDay) return [];
  return b.kind === 'slot' && b.writable && b.tasks > 0 ? ['split', 'fit'] : [];
}

/**
 * The tasks of a slot one after another from `start`, each for its own length (`minutes` per item;
 * unknown: an equal share of `slotMinutes`, at least 15). Returns [{key, start, end}].
 */
export function slotSequence(start, items, slotMinutes) {
  const share = Math.max(15, Math.round(slotMinutes / Math.max(1, items.length)));
  let at = start.getTime();
  return items.map((it) => {
    const s = new Date(at);
    at += (it.minutes || share) * 60000;
    return { key: it.key, start: s, end: new Date(at) };
  });
}

/**
 * Whether an open task's deadline has passed: a day once that day is over, a deadline with a time
 * once that moment is (Android: Planning.isLate).
 */
export function isLate(task, now = new Date()) {
  if (!task || task.done || !task.deadline) return false;
  const d = parseAny(task.deadline);
  if (Number.isNaN(d.getTime())) return false;
  return isDateOnly(task.deadline) ? d < dayStart(now) : d < now;
}

/**
 * Whether a block of a day (dayBlocks) is over, so it fades: an event whose end has passed. An open
 * task, and a time slot or meeting that holds open tasks, stay active until the end of the day they
 * end on and fade after it (Wim, 2026-12-12). A task brought to today (`overdue`) doesn't fade. The
 * same in every view, the month too (issue #229). Android: Agenda.past.
 */
export function blockPast(block, now) {
  if (block.type === 'task') {
    if (block.overdue || !block.task) return false;
    const tt = taskTimes(block.task);
    return !!tt && +eventFadeAt({ end: tt.end }, true) <= +now;
  }
  if (!block.event) return false;
  return +eventFadeAt(block.event, (block.tasks || []).length > 0) <= +now;
}

/**
 * The moment an event fades: its end, or for an open task's planning or a time slot or meeting
 * holding open tasks (`holdsOpen`) the end of the day it ends on.
 */
export function eventFadeAt(event, holdsOpen) {
  const end = new Date(+event.end);
  if (!holdsOpen) return end;
  return addDays(dayStart(new Date(+end - 1)), 1);
}
