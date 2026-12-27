// One list of tasks and routines in the calendar's drawer (Wim, 2026-12-15: "both are for planning
// or ticking off"). A routine's plan section goes in the deadline bucket of the same span, or per
// project under the project that holds its category. One not due today goes under its next date, as a
// task with that deadline (Wim, 2026-12-27). Android: data/model/TodoList.kt.
import { BUCKETS, dayBucket } from './planning.js';
import { nextDue } from './routines.js';
import { routineProject } from './routineEvents.js';

/** The deadline bucket of a routine plan section (lib/routines.js planSections). */
export function routineBucket(kind) {
  if (kind === 'today' || kind === 'day') return 'today';
  if (kind === 'week') return 'restOfWeek';
  if (kind === 'month') return 'restOfMonth';
  return 'later';
}

/**
 * Deadline `buckets` with each routine of `sections` added (`routines`), once, in the buckets' order.
 * Those not due today (section 'other') go by their next date, the soonest first; without one: Later.
 */
export function withRoutinesByWhen(buckets, sections, now = new Date(), weekStart = 1) {
  const seen = new Set();
  const by = new Map();
  for (const s of sections || [])
    for (const { r, due } of byNextDue(s, now)) {
      if (seen.has(r.id)) continue;
      seen.add(r.id);
      const k = due ? dayBucket(new Date(`${due}T00:00`), now, weekStart) : routineBucket(s.kind);
      if (!by.has(k)) by.set(k, []);
      by.get(k).push(r);
    }
  const have = new Map(buckets.map((b) => [b.kind, b]));
  const order = [...BUCKETS, 'done'];
  return order
    .map((kind) => {
      const b = have.get(kind);
      const routines = by.get(kind) || [];
      if (b) return { ...b, routines };
      return routines.length ? { id: kind, kind, tasks: [], open: [], planned: [], routines } : null;
    })
    .filter(Boolean);
}

/** The routines of section `s` with, in 'other', the day each is due next: the soonest first, else in their own order. */
function byNextDue(s, now) {
  const list = s.routines.map((r) => ({ r, due: s.kind === 'other' ? nextDue(r, now) : null }));
  return s.kind === 'other' ? list.sort((a, b) => (a.due || '9999').localeCompare(b.due || '9999')) : list;
}

/** Project `buckets` (id = project id or "none") with each routine under its project's; "none" last. */
export function withRoutinesByProject(buckets, routines, projects) {
  const by = new Map();
  for (const r of routines || []) {
    const id = routineProject(r, projects)?.id || 'none';
    if (!by.has(id)) by.set(id, []);
    by.get(id).push(r);
  }
  const have = new Map(buckets.map((b) => [b.id, b]));
  const out = [];
  for (const p of projects || []) {
    const b = have.get(p.id);
    const rs = by.get(p.id) || [];
    if (b) out.push({ ...b, routines: rs });
    else if (rs.length) out.push({ id: p.id, kind: 'project', project: p, tasks: [], routines: rs });
  }
  const rest = have.get('none');
  const restR = by.get('none') || [];
  if (rest) out.push({ ...rest, routines: restR });
  else if (restR.length) out.push({ id: 'none', kind: 'project', project: null, tasks: [], routines: restR });
  return out;
}
