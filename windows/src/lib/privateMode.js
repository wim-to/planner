// Private mode (Wim, 2026-12-15): a toggle on this device for presenting. While it is on, the
// calendar shows items of private projects and private calendars as "Privé" without their details
// (and they don't open), and the lists, search and Tijd leave them out. Widgets, the watch and
// notifications don't change. Android: data/model/PrivateMode.kt.
import { eventProjectId } from './planning.js';
import { routineProject } from './routineEvents.js';

/** Whether anything is private, so the toggle shows. */
export const anyPrivate = (settings) =>
  (settings?.projects || []).some((p) => p.private === true) ||
  Object.values(settings?.cal || {}).some((c) => c && c.private === true);

/** The ids of the private projects. */
export const privateProjects = (settings) => new Set((settings?.projects || []).filter((p) => p.private === true).map((p) => p.id));

/** Whether event `ev` is private: its calendar is, or its project is (a time slot's by its project). */
export function eventPrivate(ev, settings, priv = privateProjects(settings)) {
  if (!ev) return false;
  if (settings?.cal?.[ev.calId]?.private === true) return true;
  if (!priv.size) return false;
  const id = eventProjectId(ev, settings.projects);
  return !!id && priv.has(id);
}

export const taskPrivate = (t, priv) => !!t && priv.has(t.projectId);
export const entryPrivate = (e, priv) => !!e && priv.has(e.projectId);

/** Whether routine `r` is private: the project that holds its category is. */
export const routinePrivate = (r, settings) => routineProject(r, settings?.projects)?.private === true;

/** Event `ev` as the calendar shows it while private: `label` as title, no details, `private` set. */
export const maskEvent = (ev, label) => ({
  ...ev,
  title: label,
  description: '',
  location: '',
  attendees: [],
  guests: [],
  hasGuests: false,
  joinUrl: null,
  noteId: null,
  noteTitle: null,
  htmlLink: null,
  private: true,
});

/** Task `t` as the calendar shows it while private. */
export const maskTask = (t, label) => ({ ...t, title: label, private: true });

/**
 * Whether `panel` (the store's open panel) shows a private item and so stays shut while private
 * mode is on. `find` looks the item up: {event(calId, id), task(key), routine(id)}.
 */
export function panelPrivate(panel, settings, find) {
  if (!panel) return false;
  if (panel.type === 'event') return eventPrivate(find.event(panel.calId, panel.id), settings);
  if (panel.type === 'task') return taskPrivate(find.task(panel.key), privateProjects(settings));
  if (panel.type === 'routine') return routinePrivate(panel.moment?.routine || find.routine(panel.id), settings);
  return false;
}
