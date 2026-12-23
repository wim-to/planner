// Filters on what Notion, ClickUp and Toggl tell about a task or a time entry (Wim, 2026-12-03),
// on top of the project filter of the Taken and Tijd tabs. Each item gives facets, pairs of
// [facet id, value]; a filter is {facetId: [values]} and lets an item through when, for every
// facet in it, the item has one of the chosen values. Kept on this device only (like the project
// filter). Facet ids: 'src' (the service), 'status', 'entryStatus' (a time entry's own status,
// Wim 2026-12-06), 'priority', 'tags', 'assignee', 'billable', 'client' and 'prop:<Notion property>'. Relation properties are no filter (Wim, 2026-12-05).

import { PERSON_PREFIX } from './people.js';
import { completeGroups } from './notion.js';
import { byDeadline } from './taskOrder.js';

const UUID_RE = /^[0-9a-f]{8}-?[0-9a-f]{4}-?[0-9a-f]{4}-?[0-9a-f]{4}-?[0-9a-f]{12}$/i;
const NOTION_TYPES = ['select', 'multi_select', 'status', 'people', 'checkbox'];

/** The facets of a Notion page's properties (select, multi-select, status, people, checkbox). */
export function notionFacets(properties = {}, skip = []) {
  const out = [];
  for (const [name, p] of Object.entries(properties)) {
    if (!p || !NOTION_TYPES.includes(p.type) || skip.includes(name)) continue;
    const id = p.type === 'status' ? 'status' : `prop:${name}`;
    if (p.type === 'select' && p.select?.name) out.push([id, p.select.name]);
    if (p.type === 'status' && p.status?.name) out.push([id, p.status.name]);
    if (p.type === 'multi_select') for (const o of p.multi_select || []) out.push([id, o.name]);
    // A person without a name on the page: by id, the filter names them (lib/people.js), never shows the id.
    if (p.type === 'people') for (const u of p.people || []) if (u && (u.name || u.id)) out.push([id, u.name || `${PERSON_PREFIX}${u.id}`]);
    if (p.type === 'checkbox') out.push([id, p.checkbox ? 'yes' : 'no']);
  }
  return out;
}

/** A time entry's own status (Lopende, Voltooide, Gefactureerde tijdsregistratie); on Tijd 'status' is its task's status. */
export const ENTRY_STATUS = 'entryStatus';

/** The status value of a complete task that has no status of its own (Google Tasks); shown as "Voltooid". */
export const DONE_VALUE = '__done';

/** The facets of a task (Notion, ClickUp or Google Tasks). */
export function taskFacets(task) {
  const out = [['src', task.src]];
  if (task.src === 'notion') {
    // The status as Planner shows it: just ticked off or changed here, the page's properties still have
    // the old one until the next load. A database can have more than one status property: only the
    // task's own one follows.
    const props = task.properties || {};
    const status = task.status && task.status.name;
    const name = task.statusProp || Object.keys(props).find((k) => props[k]?.type === 'status');
    const own = status && props[name]?.type === 'status' ? { ...props, [name]: { ...props[name], status: { name: status } } } : props;
    return [...out, ...notionFacets(own)];
  }
  if (task.status && task.status.name) out.push(['status', task.status.name]);
  else if (task.done) out.push(['status', DONE_VALUE]);
  if (task.priority) out.push(['priority', task.priority]);
  for (const tag of task.tags || []) out.push(['tags', tag]);
  for (const a of task.assignees || []) out.push(['assignee', a]);
  return out;
}

/** A Notion page id as relations and tasks compare it: without dashes, lowercase. */
export const pageKey = (id) => String(id || '').replace(/-/g, '').toLowerCase();

/**
 * The filter values of the Notion tasks a time entry is logged on (Wim, 2026-12-04: Tijd filters on
 * the task's status and properties, as Taken does). `linked` maps a page key to that task's facets.
 */
export function linkedFacets(entry, linked) {
  const out = [];
  if (!linked) return out;
  for (const id of entry.taskIds || []) for (const f of linked[pageKey(id)] || []) if (f[0] !== 'src') out.push(f);
  return out;
}

/** The task ids of Notion entries whose task is not in `linked` yet: Tijd loads those pages. */
export function missingLinked(entries, linked) {
  const out = new Set();
  for (const e of entries) if (e.source !== 'toggl') for (const id of e.taskIds || []) if (!(linked && linked[pageKey(id)])) out.add(id);
  return [...out];
}

/** The page key -> facets map of the loaded Notion tasks plus the task pages Tijd loaded itself. */
export function linkedMap(tasks, fetched = {}) {
  const out = { ...fetched };
  for (const x of tasks) if (x.src === 'notion') out[pageKey(x.id)] = taskFacets(x);
  return out;
}

/** The facets of a time entry (Planner's own in Notion, or Toggl); `linked`: see linkedFacets. */
export function entryFacets(entry, linked = null) {
  if (entry.source === 'toggl') {
    const out = [['src', 'toggl']];
    for (const tag of entry.tags || []) out.push(['tags', tag]);
    if (typeof entry.billable === 'boolean') out.push(['billable', entry.billable ? 'yes' : 'no']);
    if (entry.togglProject) out.push(['prop:Toggl', entry.togglProject]);
    return out;
  }
  // The Notion page's own status (Wim, 2026-12-06), select, multi-select, people and checkbox properties (Wim, 2026-12-03).
  const out = [['src', 'notion']];
  if (entry.status) out.push([ENTRY_STATUS, entry.status]);
  out.push(...(entry.facets || []), ...linkedFacets(entry, linked));
  // Extra fields: their text values; ids (people, related pages) and long text are no filter.
  for (const [name, v] of Object.entries(entry.extraValues || {})) {
    const values = Array.isArray(v) ? v : typeof v === 'boolean' ? [v ? 'yes' : 'no'] : [v];
    for (const x of values) if (typeof x === 'string' && x && x.length <= 60 && !UUID_RE.test(x)) out.push([`prop:${name}`, x]);
  }
  return out;
}

/**
 * Every status of the Notion task databases, in Notion's order (Wim, 2026-12-05: the detailed
 * statuses, not only the ones the loaded tasks happen to have). A status in Notion's "Complete"
 * group only where the source loads complete tasks ("Alleen onvoltooide taken" off).
 * `schemas`: database id -> schema as lib/notion.js reads it.
 */
export function notionStatuses(projects, schemas) {
  const out = [];
  for (const p of projects || []) for (const src of p.sources || []) {
    if (src.type !== 'notion') continue;
    const schema = schemas && schemas[src.db];
    const status = schema && (schema.props || []).find((x) => x.type === 'status');
    if (!status) continue;
    const done = new Set(completeGroups(status.groups).flatMap((g) => g.optionIds || []));
    for (const o of status.options || []) if (o && o.name && !out.includes(o.name) && (src.openOnly === false || !done.has(o.id))) out.push(o.name);
  }
  return out;
}

/**
 * Every status of the time databases of `projects` (the ones that record time in Notion), in
 * Notion's order (Wim, 2026-12-06: "Lopende tijdsregistratie", not only the task statuses).
 * `schemas`: database id -> schema as lib/notion.js reads it.
 */
export function timeStatuses(projects, schemas) {
  const out = [];
  for (const p of projects || []) {
    const cfg = p.time;
    if (!cfg || !cfg.db || !cfg.status) continue;
    const schema = schemas && schemas[cfg.db];
    const prop = schema && (schema.props || []).find((x) => x.name === cfg.status);
    for (const o of (prop && prop.options) || []) if (o && o.name && !out.includes(o.name)) out.push(o.name);
  }
  return out;
}

/**
 * The choices of a list: [{id, values: [{value, count}]}], facets with at least two values (or one
 * chosen), values sorted. `known`: {facetId: [values]} offered also when no item has them, first
 * and in that order (the Notion statuses).
 */
export function facetChoices(items, facetsOf, filter = {}, known = {}) {
  const map = new Map();
  for (const [id, values] of Object.entries(known || {})) {
    if (!values.length) continue;
    const m = new Map();
    for (const v of values) m.set(v, 0);
    map.set(id, m);
  }
  for (const item of items) {
    const seen = new Set();
    for (const [id, value] of facetsOf(item)) {
      const k = `${id}\u0000${value}`;
      if (seen.has(k)) continue;
      seen.add(k);
      if (!map.has(id)) map.set(id, new Map());
      const m = map.get(id);
      m.set(value, (m.get(value) || 0) + 1);
    }
  }
  const out = [];
  for (const [id, m] of map) {
    if (m.size < 2 && !(filter[id] || []).length) continue;
    const first = (known && known[id]) || [];
    const rank = (v) => (first.includes(v) ? first.indexOf(v) : first.length);
    out.push({ id, values: [...m].map(([value, count]) => ({ value, count })).sort((a, b) => rank(a.value) - rank(b.value) || String(a.value).localeCompare(String(b.value))) });
  }
  return out.sort((a, b) => order(a.id) - order(b.id) || a.id.localeCompare(b.id));
}
const ORDER = ['src', ENTRY_STATUS, 'status', 'priority', 'assignee', 'tags', 'billable'];
const order = (id) => (ORDER.includes(id) ? ORDER.indexOf(id) : ORDER.length);

/** True when an item passes the filter. */
export function passes(item, filter, facetsOf) {
  const active = Object.entries(filter || {}).filter(([, v]) => Array.isArray(v) && v.length);
  if (!active.length) return true;
  const facets = facetsOf(item);
  return active.every(([id, values]) => facets.some(([f, v]) => f === id && values.includes(v)));
}

/**
 * A complete task shows only when the status filter picks its status (Wim, 2026-12-03: no separate
 * "show completed" switch, the status filter does it), so complete tasks stay hidden by default.
 */
export function doneChosen(task, filter) {
  const chosen = (filter && filter.status) || [];
  return chosen.length > 0 && taskFacets(task).some(([id, v]) => id === 'status' && chosen.includes(v));
}

/** A stored filter -> a valid one (string lists only). */
export function normalizeFilter(x) {
  if (!x || typeof x !== 'object' || Array.isArray(x)) return {};
  const out = {};
  // A relation filter from before relations stopped being filters (Wim, 2026-12-05) is dropped.
  for (const [k, v] of Object.entries(x)) if (Array.isArray(v) && !k.startsWith('rel:')) {
    const list = v.filter((s) => typeof s === 'string');
    if (list.length) out[k] = list;
  }
  return out;
}

/** The filter with one value switched on or off. */
export function toggleValue(filter, id, value, on) {
  const cur = (filter && filter[id]) || [];
  const next = on ? [...new Set([...cur, value])] : cur.filter((v) => v !== value);
  const out = { ...(filter || {}) };
  if (next.length) out[id] = next;
  else delete out[id];
  return out;
}

/** True when any value is chosen. */
export const filterOn = (filter) => Object.values(filter || {}).some((v) => Array.isArray(v) && v.length);

/**
 * Tasks grouped by project (settings order), each group in the default order (deadline, then
 * planning, then title: taskOrder.js). Tasks of an unknown project go last.
 */
export function tasksByProject(tasks, projects) {
  const sort = byDeadline();
  const known = new Set(projects.map((p) => p.id));
  const groups = projects.map((p) => ({ projectId: p.id, project: p, tasks: tasks.filter((x) => x.projectId === p.id).sort(sort) })).filter((g) => g.tasks.length);
  const rest = tasks.filter((x) => !known.has(x.projectId)).sort(sort);
  if (rest.length) groups.push({ projectId: null, project: null, tasks: rest });
  return groups;
}
