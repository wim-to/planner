// The one-time move of the redesign (2026-12-15, docs/redesign/step3.md section 2): routine
// categories become projects, the Notion column Categorie becomes Project, the routine events in
// Google Calendar become Ingepland log pages, and the settings lose what is gone. Pure: given the
// settings, the routines, the log and the events found, it says what to write; the store does it.
// Every part first checks whether there is anything left to do, so running it twice, or on two
// devices at once, does nothing the second time. Android: data/model/RoutineMove.kt, the same cases.

import { CALENDAR_COLORS, nextProjectColor } from './settings.js';
import { GOOGLE_EVENT_COLORS, nearestColor } from './planning.js';
import { normalizeRoutineMinutes } from './routines.js';
import { legacyCategoryColumn } from './routineNames.js';
import { dayStart, ymd } from './dates.js';

/** The settings version once the move is done; 1 or missing: not done yet (step3.md section 1). */
export const MOVED_VERSION = 2;
export const moveDone = (settings) => !!settings && Number(settings.v) >= MOVED_VERSION;

const lower = (s) => String(s || '').trim().toLowerCase();
const hex = (id) => String(id || '').replace(/-/g, '').toLowerCase();

/** A project id from a category name, the same on every device: lowercase a–z, 0–9 and "-". */
export function slug(name) {
  const s = String(name || '')
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '');
  return s || 'x';
}

/** A colour snapped to the nearest of Google's 11 event colours (a project's colour). */
export function snapProjectColor(color) {
  const id = nearestColor(color, GOOGLE_EVENT_COLORS);
  return id ? GOOGLE_EVENT_COLORS[id] : null;
}

const CAL_PALETTE = Object.fromEntries(CALENDAR_COLORS.map(([name, c]) => [name, c]));
/** A colour snapped to the nearest of Google's 24 calendar colours (a calendar's colour). */
export function snapCalendarColor(color) {
  const name = nearestColor(color, CAL_PALETTE);
  return name ? CAL_PALETTE[name] : null;
}

const catsOf = (settings) => (settings && settings.routines && settings.routines.cats && typeof settings.routines.cats === 'object' ? settings.routines.cats : {});

/**
 * Point 1: the category names, in `routineCatOrder` order and then by name: the keys of
 * `routines.cats` except "", and every category value on a routine (each name once, any case).
 */
export function categoryNames(settings, routines) {
  const seen = new Map();
  for (const name of [...Object.keys(catsOf(settings)), ...(routines || []).map((r) => r.project)]) {
    const n = String(name || '').trim();
    if (n && !seen.has(lower(n))) seen.set(lower(n), n);
  }
  const order = (Array.isArray(settings && settings.routineCatOrder) ? settings.routineCatOrder : []).map(lower);
  const at = (n) => {
    const i = order.indexOf(lower(n));
    return i < 0 ? Infinity : i;
  };
  return [...seen.values()].sort((a, b) => at(a) - at(b) || lower(a).localeCompare(lower(b)) || a.localeCompare(b));
}

/** A category's settings by name, in any case. */
const catOf = (settings, name) => {
  const cats = catsOf(settings);
  const key = Object.keys(cats).find((k) => lower(k) === lower(name));
  return (key !== undefined && cats[key]) || {};
};

/**
 * Point 1: every category becomes a project. A project with that name (any case) keeps everything
 * and only gets `routineMinutes` from the category when it has none; otherwise a new project is
 * appended with id "r-" + slug, the category's colour snapped (else the next free colour), calendar,
 * busy/free and length, no task sources or time tracking, and `notify: false` when muted.
 */
export function categoriesToProjects(settings, routines) {
  const projects = [...((settings && settings.projects) || [])];
  const muted = new Set(((settings && settings.notify && settings.notify.routinesMuted) || []).map(lower));
  for (const name of categoryNames(settings, routines)) {
    const cat = catOf(settings, name);
    const minutes = normalizeRoutineMinutes(cat.minutes);
    const i = projects.findIndex((p) => lower(p.name) === lower(name));
    if (i >= 0) {
      if (minutes != null && normalizeRoutineMinutes(projects[i].routineMinutes) == null) projects[i] = { ...projects[i], routineMinutes: minutes };
      continue;
    }
    // "r-<slug>", or "-2", "-3"… after it when a project with another name has that id.
    const base = `r-${slug(name)}`;
    let id = base;
    for (let n = 2; projects.some((p) => p.id === id); n++) id = `${base}-${n}`;
    projects.push({
      id,
      name,
      color: snapProjectColor(cat.color) || nextProjectColor(projects),
      sources: [],
      time: null,
      toggl: null,
      slotCal: typeof cat.cal === 'string' && cat.cal ? cat.cal : null,
      slotFree: cat.free === true,
      ...(minutes != null ? { routineMinutes: minutes } : {}),
      ...(muted.has(lower(name)) ? { notify: false } : {}),
    });
  }
  return { ...settings, projects };
}

/** Point 2: the routines that have no project yet (no category, or a name no project has). */
export const routinesWithoutProject = (routines, projects) => (routines || []).filter((r) => !(projects || []).some((p) => lower(p.name) === lower(r.project) && lower(r.project)));

/**
 * Point 3: the column to rename, {from, to}: the old Categorie column (any language) to the
 * database language's Project column ([projectName]); null when there is no old column or the new
 * one is there already.
 */
export function columnRename(columns, projectName) {
  const from = legacyCategoryColumn(columns);
  if (!from || (columns || []).includes(projectName)) return null;
  return { from, to: projectName };
}

/**
 * The calendars that held routine moments (point 4): the `cal` of every category and of "".
 */
export const routineCalendarsToSearch = (settings) => [...new Set(Object.values(catsOf(settings)).map((c) => c && c.cal).filter((c) => typeof c === 'string' && c))];

/**
 * Point 4: the routine events found ({calId, id, routineId, start, end, allDay, series}) as new
 * Ingepland log pages (step3.md section 1): each single moment that ends today or later becomes
 * {routine, day, time, minutes} (time null for a whole day), unless an Ingepland page of that
 * routine already holds that moment ([logs]: the Notion log, {routine, day, time, state}) or another
 * event gave it already; a series (Altijd inplannen, `series` set or a repeat rule) needs nothing.
 * Every event is deleted, past ones and the series too. Existing Ingepland pages stay as they are.
 * Returns {pages, deletes}.
 */
export function eventsToPages(events, logs, today) {
  const pages = [];
  const deletes = [];
  const seen = new Set();
  const held = new Set((logs || []).filter((l) => l && l.state === 'planned').map((l) => `${hex(l.routine)}|${l.day}|${l.time || ''}`));
  const from = dayStart(today);
  const pad = (n) => String(n).padStart(2, '0');
  for (const ev of events || []) {
    if (!ev || !ev.routineId) continue;
    const key = `${ev.calId}|${ev.id}`;
    if (!seen.has(key)) {
      seen.add(key);
      deletes.push({ calId: ev.calId, id: ev.id });
    }
    if (ev.series) continue;
    const start = new Date(ev.start);
    const end = new Date(ev.end);
    if (end <= from && !(ev.allDay && ymd(start) >= ymd(from))) continue;
    const page = {
      routine: hex(ev.routineId),
      day: ymd(start),
      time: ev.allDay ? null : `${pad(start.getHours())}:${pad(start.getMinutes())}`,
      minutes: ev.allDay ? null : Math.max(1, Math.round((end - start) / 60000)),
    };
    const at = `${page.routine}|${page.day}|${page.time || ''}`;
    if (held.has(at)) continue;
    held.add(at);
    pages.push(page);
  }
  return { pages, deletes };
}

/**
 * Point 5: the settings once the move is done: project and calendar colours snapped to Google's,
 * `routines.cats`, `routineCatOrder` and `notify.routinesMuted` gone, `v` 2.
 */
export function finishSettings(settings) {
  const s = { ...settings, v: MOVED_VERSION };
  s.projects = (s.projects || []).map((p) => ({ ...p, color: snapProjectColor(p.color) || p.color }));
  if (s.cal && typeof s.cal === 'object') {
    s.cal = Object.fromEntries(Object.entries(s.cal).map(([id, c]) => [id, c && c.color ? { ...c, color: snapCalendarColor(c.color) || c.color } : c]));
  }
  if (s.routines && typeof s.routines === 'object') {
    const { cats: _cats, ...rest } = s.routines;
    s.routines = rest;
  }
  delete s.routineCatOrder;
  if (s.notify && typeof s.notify === 'object') {
    const { routinesMuted: _muted, ...rest } = s.notify;
    s.notify = rest;
  }
  return s;
}

/**
 * The whole move in one step (step3.md section 2): [settings] (not moved yet), [routines] (loaded
 * from Notion; `project` holds their category), [columns] (the routines database's column names),
 * [projectColumn] (its language's Project name), [logs] (the Notion log), [events] (the routine
 * events found in routineCalendarsToSearch) and [assignTo] (the project name chosen for routines
 * without a category, null while not asked yet). Returns {settings, ask, writes, rename, pages, deletes}:
 * - `ask`: the routines without a category while [assignTo] is missing; the move stops after point 1
 *   (`settings` has the new projects, `v` stays 1) and asks again next start;
 * - `writes`: [{id, project}] the Project value to write on a routine;
 * - `rename`: the column to rename ({from, to}) or null;
 * - `pages`: the new Ingepland log pages ({routine, day, time, minutes}); `deletes`: the events to
 *   delete ({calId, id}).
 */
export function planRoutineMove({ settings, routines, columns, projectColumn, events = [], logs = [], assignTo = null, today = new Date() }) {
  const step1 = categoriesToProjects(settings, routines);
  const without = routinesWithoutProject(routines, step1.projects);
  const target = assignTo && step1.projects.find((p) => lower(p.name) === lower(assignTo));
  if (without.length && !target) return { settings: step1, ask: without, writes: [], rename: null, pages: [], deletes: [] };
  const writes = without.map((r) => ({ id: r.id, project: target.name }));
  const rename = columnRename(columns, projectColumn);
  const { pages, deletes } = eventsToPages(events, logs, today);
  return { settings: finishSettings(step1), ask: [], writes, rename, pages, deletes };
}
