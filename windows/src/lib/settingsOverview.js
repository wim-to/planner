// What the list of settings pages says under each page's name (the same lines as the phone app).

import { categoryRank } from './routines.js';

const SERVICES = ['google', 'notion', 'clickup', 'toggl'];

/** The services with a connected account, in the order of the Accounts page. */
export function connectedServices(accounts) {
  const a = accounts || {};
  return SERVICES.filter((s) => (a[s] && a[s].connected) || ((a.list && a.list[s]) || []).some((x) => !x.expired));
}

/** How many of the calendars are shown, and how many there are. A calendar without a choice yet is shown. */
export function calendarsShown(calendars, prefs) {
  const list = calendars || [];
  const cal = prefs || {};
  return { shown: list.filter((c) => !cal[c.id] || cal[c.id].on !== false).length, all: list.length };
}

/** The first `max` project names, and how many more there are. */
export function projectNames(projects, max = 3) {
  const names = (projects || []).map((p) => String(p.name || '').trim()).filter(Boolean);
  return { names: names.slice(0, max), more: Math.max(0, names.length - max) };
}

/**
 * The notifications that are on, in the order of the Notifications page: 'events', 'planning',
 * 'deadline' and, once routines are set up ([routines]), 'routines'.
 */
export function notifyParts(notify, routines = false) {
  const n = notify && typeof notify === 'object' ? notify : {};
  return [n.events !== false && 'events', n.taskPlanning !== false && 'planning', n.taskDeadline !== false && 'deadline', routines && n.routines !== false && 'routines'].filter(Boolean);
}

/** The routines' categories for their notification switches: in the user's order ([order], categoryRank), '' (Geen categorie) last. Android: SettingsOverview.routineCategories. */
export function routineCategories(list, order = null) {
  return [...new Set((list || []).map((r) => r.category || ''))].sort(categoryRank(order));
}

/** The calendars the projects' time slots are saved in, by name, each once, in project order. Android: SettingsOverview.slotCalendarNames. */
export function slotCalendarNames(projects, calendars) {
  const names = (projects || []).filter((p) => p.slotCal).map((p) => ((calendars || []).find((c) => c.id === p.slotCal) || {}).name || p.slotCal);
  return [...new Set(names)];
}

/** The projects' meeting notes databases, by name, each once, in project order (Vergaderverslagen on the list). Android: SettingsOverview.notesNames. */
export function notesNames(projects) {
  return [...new Set((projects || []).filter((p) => p.notes && p.notes.db).map((p) => p.notes.dbTitle || p.notes.db))];
}
