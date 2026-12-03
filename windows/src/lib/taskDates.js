// Where a task's dates live (Wim, 2026-12-03): every task source follows one model. A source has a
// planning date, a deadline or both, and the user says which is which (no guessing):
// - planning and deadline (Notion with both properties): both live in the service.
// - deadline only: the planning lives in Planner's synced `plans` document.
// - planning only: the date is the planning, written to the service; the task shows in the calendar
//   only, not in the Taken buckets or the sidebar.

import { addMinutes, isDateOnly, offsetISO, parseAny, parseYMD } from './dates.js';

/**
 * How a source's tasks keep their dates: `planWhere` is 'notion' (the planning property), 'planner'
 * (the plans document) or 'service' (ClickUp's or Google's due date holds the planning), and
 * `calendarOnly` when the task has no deadline to sort it into a bucket.
 */
export function sourceDateModel(src, fields = {}) {
  if (src && src.type === 'notion') {
    if (fields.planning) return { planWhere: 'notion', calendarOnly: !fields.deadline };
    return { planWhere: 'planner', calendarOnly: false };
  }
  if (src && src.dateIs === 'planning') return { planWhere: 'service', calendarOnly: true };
  return { planWhere: 'planner', calendarOnly: false };
}

/**
 * A task as read from its service, with the model applied: the plan from the `plans` document
 * ('planner'), or the service's date as the planning ('service': a moment gets an hour).
 */
export function withDateModel(task, model, plans = {}) {
  const out = { ...task, planWhere: model.planWhere, calendarOnly: model.calendarOnly };
  if (model.planWhere === 'planner') {
    const plan = plans[task.id] || {};
    out.ps = plan.ps || null;
    out.pe = plan.pe || null;
  } else if (model.planWhere === 'service') {
    const d = task.deadline || null;
    out.ps = d;
    out.pe = d && !isDateOnly(d) ? addMinutes(parseAny(d), 60).toISOString() : null;
    out.deadline = null;
    if (task.src === 'gtasks') {
      out.serviceDate = d;
      Object.assign(out, withPlannerTime(d, plans[task.id]));
    }
  }
  return out;
}

/**
 * Google Tasks keeps only a day (its API can't read or write a time, Wim 2026-12-03), so a time
 * planned in Planner is kept in the `plans` document next to Google's day. The time goes onto
 * Google's day, also when the day was moved in Google; without a plan, or a plan for a whole day,
 * the task stays a whole day.
 */
export function withPlannerTime(day, plan) {
  if (!day || !isDateOnly(day) || !plan || !plan.ps || isDateOnly(plan.ps)) return { ps: day || null, pe: null };
  const start = parseAny(plan.ps);
  const end = plan.pe ? parseAny(plan.pe) : null;
  if (!start || Number.isNaN(start.getTime())) return { ps: day, pe: null };
  const at = parseYMD(day);
  at.setHours(start.getHours(), start.getMinutes(), 0, 0);
  const minutes = end && !Number.isNaN(end.getTime()) && end > start ? Math.round((end - start) / 60000) : 60;
  return { ps: offsetISO(at), pe: offsetISO(addMinutes(at, minutes)) };
}

/** The tasks that belong in the Taken buckets and the sidebar (not the calendar-only ones). */
export const bucketTasks = (tasks) => tasks.filter((x) => !x.calendarOnly);
