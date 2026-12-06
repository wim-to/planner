// Where a task's dates live (Wim, 2026-12-03): every task source follows one model. A source has a
// planning date, a deadline or both, and the user says which is which (no guessing):
// - planning and deadline (Notion with both properties): both live in the service.
// - deadline only: the planning lives in Planner's synced `plans` document.
// - planning only: the date is the planning, written to the service; the task shows in the calendar
//   only, not in the Taken buckets or the sidebar.

import { addMinutes, isDateOnly, parseAny } from './dates.js';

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
  // Google Tasks: the date is the planning and Google keeps a deadline of its own (read from the
  // Tasks API), so its tasks sort into the buckets like Notion's with both fields.
  if (src && src.type === 'gtasks') return { planWhere: 'service', calendarOnly: false };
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
    // Google Tasks keeps a deadline of its own next to its date (read from the Tasks API).
    out.deadline = task.src === 'gtasks' ? task.gDeadline || null : null;
    // Google keeps a day here (a time only through Google Tasks times, withGoogleTime): never a
    // time of Planner's own (Wim, 2026-12-04: what can't be written to the service is read-only).
    if (task.src === 'gtasks') out.serviceDate = d;
  }
  return out;
}

/** The tasks that belong in the Taken buckets and the sidebar (not the calendar-only ones). */
export const bucketTasks = (tasks) => tasks.filter((x) => !x.calendarOnly);
