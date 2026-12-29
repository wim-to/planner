// The calendar's filter and the side panel's filter (Wim, 2026-12-16), kept in one list of keys
// left out on this device (`device.calFilter`; null = follow the defaults), until each one's Clear.
// The calendar's filter: the calendars of every account (all of them load); its default is
// `cal.<id>.on`, which the rest of the app follows (forms, reminders). The side panel's filter: the
// projects ("p:<id>"), the task sources ("s:<key>") and the routine categories ("rc:<category>"),
// only in the side panel's list, never in the grid; its default is `listDefaults.drawer.hidden`.
// The same keys and texts as the phone (android viewmodel/PanelFilter.kt), so each reads the other's.

export const PROJECT = 'p:';
export const SOURCE = 's:';
export const ROUTINE_CATEGORY = 'rc:';
export const DRAWER_DEFAULT = 'drawer';

export const projectKey = (id) => PROJECT + id;
export const sourceKey = (key) => SOURCE + key;
export const routineCategoryKey = (category) => ROUTINE_CATEGORY + String(category || '').trim();

/** A task source's key, as the phone writes it: "notion:<db>", "clickup:<level>:<id>", "gtasks:<id>". */
export function taskSourceKey(src) {
  if (!src) return '';
  if (src.type === 'clickup') return `clickup:${src.level}:${src.id}`;
  if (src.type === 'gtasks') return `gtasks:${src.id}`;
  return `notion:${src.db}`;
}

/** Whether `key` belongs to the side panel's filter (a project, task source or routine category), not a calendar. */
export const drawerKey = (key) => key.startsWith(PROJECT) || key.startsWith(SOURCE) || key.startsWith(ROUTINE_CATEGORY);

const uniq = (list) => [...new Set(list)].sort();
export const calendarPart = (hidden) => uniq((hidden || []).filter((k) => !drawerKey(k)));
export const drawerPart = (hidden) => uniq((hidden || []).filter(drawerKey));
const same = (a, b) => a.length === b.length && a.every((x, i) => x === b[i]);

/** The phone's way of keeping a set as text: sorted, one per line; null when empty. */
export const encode = (ids) => (ids.length ? uniq(ids).join('\n') : null);
export const decode = (text) => (typeof text === 'string' ? text.split('\n').filter((x) => x.trim()) : []);

/** Both defaults together: the calendars switched off and the side panel's saved keys. */
export function filterDefault(settings, calendarIds) {
  const off = calendarIds.filter((id) => settings.cal?.[id]?.on === false);
  const saved = decode(settings.listDefaults?.[DRAWER_DEFAULT]?.hidden).filter(drawerKey);
  return uniq([...off, ...saved]);
}

/** What the filters leave out now: this device's own choice (`choice`), else the defaults. */
export function filterHidden(choice, settings, calendarIds) {
  return Array.isArray(choice) ? uniq(choice) : filterDefault(settings, calendarIds);
}

/** Whether the calendar's filter differs from its default (the dot on its button, Clear and Save as default). */
export function calendarChanged(settings, calendarIds, hidden) {
  return !same(calendarPart(hidden), calendarPart(filterDefault(settings, calendarIds)));
}

/** Whether the side panel's filter differs from its default. */
export function drawerChanged(settings, calendarIds, hidden) {
  return !same(drawerPart(hidden), drawerPart(filterDefault(settings, calendarIds)));
}

/** `key` shown (`on`) or left out. */
export function toggle(hidden, key, on) {
  const rest = (hidden || []).filter((k) => k !== key);
  return uniq(on ? rest : [...rest, key]);
}

/** Clear on one filter: its part back to the default, the other's kept; null when both are the default again. */
export function clearFilter(settings, calendarIds, hidden, drawer) {
  const def = filterDefault(settings, calendarIds);
  const next = drawer ? uniq([...calendarPart(hidden), ...drawerPart(def)]) : uniq([...calendarPart(def), ...drawerPart(hidden)]);
  return same(next, def) ? null : next;
}

/** The calendar's "Save as default": its calendars become every device's (`cal.<id>.on`). */
export function saveCalendarDefault(settings, calendarIds, hidden) {
  const out = new Set(hidden);
  const cal = { ...settings.cal };
  for (const id of calendarIds) {
    const on = !out.has(id);
    if ((settings.cal?.[id]?.on !== false) !== on) cal[id] = { ...(cal[id] || {}), on };
  }
  return { ...settings, cal };
}

/** The side panel's "Save as default": its keys become every device's (`listDefaults.drawer.hidden`). */
export function saveDrawerDefault(settings, hidden) {
  const rest = encode(drawerPart(hidden));
  const defaults = { ...(settings.listDefaults || {}) };
  if (rest == null) delete defaults[DRAWER_DEFAULT];
  else defaults[DRAWER_DEFAULT] = { hidden: rest };
  return { ...settings, listDefaults: defaults };
}

/** Whether the side panel lists something of project `projectId` or task source `source` (its key). */
export function itemShown(hidden, projectId, source = null) {
  const out = hidden || [];
  return (projectId == null || !out.includes(projectKey(projectId))) && (source == null || !out.includes(sourceKey(source)));
}

/** Whether the side panel lists the routines in `category`. */
export const routineShown = (hidden, category) => !(hidden || []).includes(routineCategoryKey(category));

/** Whether the calendar shows calendar `id`: only the calendar's own key counts. */
export const calendarShown = (hidden, id) => !(hidden || []).includes(id);

/**
 * The tests the side panel's list applies (`tasksMap`: the store's tasks per source, keyed by
 * sourceId(project, i)): `task(t)` and `routine(r)`. The routine's project is the one holding its
 * category, as the phone's routine.projectId.
 */
export function drawerTests(hidden, projects, tasksMap, sourceIdOf, routineProject = () => null) {
  const off = new Set();
  for (const p of projects || [])
    (p.sources || []).forEach((src, i) => {
      if (!(hidden || []).includes(sourceKey(taskSourceKey(src)))) return;
      for (const x of (tasksMap || {})[sourceIdOf(p, i)]?.list || []) off.add(x.key);
    });
  return {
    task: (t) => !off.has(t.key) && itemShown(hidden, t.projectId),
    routine: (r) => routineShown(hidden, r.category) && itemShown(hidden, routineProject(r)),
  };
}

/** The side panel's tests narrowed to the project `only`, chosen with its card; none chosen: unchanged. */
export function onlyProject(tests, only, routineProject = () => null) {
  if (!only) return tests;
  return {
    task: (t) => t.projectId === only && tests.task(t),
    routine: (r) => routineProject(r) === only && tests.routine(r),
  };
}
