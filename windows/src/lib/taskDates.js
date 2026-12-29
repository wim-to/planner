// Where a task's dates live (Wim, 2026-12-03 and 2026-12-28): every task source follows one model.
// The user says per source which date is the planning (it shows in the calendar) and which one the
// deadline (it shows in Taken), with no guessing. Each of the two is:
// - a date field of the service: a Notion date property, ClickUp's start or due date, Google
//   Tasks' date or its deadline;
// - Planner itself: kept in the synced `planning` document (`plans`, `deadlines`);
// - nothing: the source's tasks never show there.
// The same rules as Android's data/model/TaskDates.kt.

import { addMinutes, isDateOnly, parseAny } from './dates.js';

export const NONE = 'none';
export const PLANNER = 'planner';
const FIELD = 'field:';
/** A choice that is a date field of the service: apart from NONE and PLANNER, whatever a Notion property is called. */
export const fieldChoice = (name) => FIELD + name;
/** The date field a choice stands for, or null (none, or kept in Planner). */
export const choiceField = (choice) => (typeof choice === 'string' && choice.startsWith(FIELD) ? choice.slice(FIELD.length) : null);

/** The date fields of ClickUp and Google Tasks the planning and the deadline can use. */
const SERVICE_FIELDS = {
  clickup: { planning: ['start_date', 'due_date'], deadline: ['start_date', 'due_date'] },
  gtasks: { planning: ['date', 'deadline'], deadline: ['date', 'deadline'] },
};

/**
 * The pair made possible: one field is not both, and the tasks always show somewhere. Without a
 * deadline the planning has to be a field of the service: a task that Planner itself plans starts
 * without a planning, so it would show nowhere.
 */
function possible(planning, deadline) {
  let due = deadline;
  if (choiceField(due) && due === planning) due = NONE;
  if (due === NONE && !choiceField(planning)) due = PLANNER;
  return { planning, deadline: due };
}

const stored = (value, names) => (names.includes(value) ? fieldChoice(value) : value === NONE || value === PLANNER ? value : null);

/**
 * The planning and deadline of a source: {planning, deadline}, each NONE, PLANNER or a
 * `fieldChoice`. A Notion source needs its `fields` (settings.js sourceFields). Settings from before
 * 2026-12-28, or changed since in an older version of the app, keep what they meant there.
 */
export function sourceDates(src, fields = {}) {
  if (src.type === 'notion') {
    const planning = fields.planning ? fieldChoice(fields.planning) : src.planFrom === NONE ? NONE : PLANNER;
    const deadline = fields.deadline ? fieldChoice(fields.deadline) : src.dueFrom === PLANNER ? PLANNER : NONE;
    return possible(planning, deadline);
  }
  const names = SERVICE_FIELDS[src.type];
  const planning = stored(src.planFrom, names.planning);
  const deadline = stored(src.dueFrom, names.deadline);
  if (src.type === 'gtasks') return possible(planning || fieldChoice('date'), deadline || fieldChoice('deadline'));
  // ClickUp's `dateIs` (what the due date is) is all an older version of the app knows and changes.
  const isPlanning = src.dateIs === 'planning';
  if (planning && deadline && (choiceField(planning) === 'due_date') === isPlanning) return possible(planning, deadline);
  return isPlanning ? possible(fieldChoice('due_date'), NONE) : possible(PLANNER, fieldChoice('due_date'));
}

/** What a source stores about where its dates are, as text to compare. */
export const dateChoice = (src) => JSON.stringify([src.type, src.db || src.id, src.manual, src.planning, src.deadline, src.planFrom, src.dueFrom, src.dateIs].map((x) => x ?? null));

/**
 * The choices after `value` was picked for `which` ('planning' or 'deadline'). A field the other one
 * uses swaps the two (Wim, 2026-12-29: Google's deadline could not be picked as the planning).
 */
export function pickDate(dates, which, value) {
  const other = which === 'planning' ? 'deadline' : 'planning';
  const swap = choiceField(value) !== null && dates[other] === value;
  return { ...dates, [which]: value, ...(swap && { [other]: dates[which] }) };
}

/** What to store of a source for these choices: also the keys older versions of the app read. */
export function datesPatch(src, { planning, deadline }) {
  const pair = possible(planning, deadline);
  const [plan, due] = [choiceField(pair.planning), choiceField(pair.deadline)];
  if (src.type === 'notion') return { manual: true, planning: plan, deadline: due, planFrom: plan ? null : pair.planning, dueFrom: due ? null : pair.deadline };
  const patch = { planFrom: plan || pair.planning, dueFrom: due || pair.deadline };
  return src.type === 'clickup' ? { ...patch, dateIs: plan === 'due_date' ? 'planning' : 'deadline' } : patch;
}

/**
 * The options of the two drop-downs: {planning, deadline}, each a list of {value, field, disabled}.
 * What would leave the tasks nowhere can't be picked. `dateProps`: the date properties of a Notion
 * source; `gone`: a chosen one its database lost stays in the list.
 */
export function dateOptions(src, dates, dateProps = []) {
  const names = SERVICE_FIELDS[src.type] || { planning: dateProps, deadline: dateProps };
  const list = (own, fields, ownBlocked, noneBlocked) => {
    const mine = choiceField(own);
    return [
      { value: NONE, field: null, disabled: noneBlocked },
      { value: PLANNER, field: null, disabled: ownBlocked },
      ...(mine && !fields.includes(mine) ? [mine, ...fields] : fields).map((f) => ({ value: fieldChoice(f), field: f, disabled: false })),
    ];
  };
  const noDeadline = dates.deadline === NONE;
  return {
    planning: list(dates.planning, names.planning, noDeadline, noDeadline),
    deadline: list(dates.deadline, names.deadline, false, !choiceField(dates.planning)),
  };
}

/**
 * How a source's tasks keep their dates: `planWhere` is 'notion' (the planning property), 'service'
 * (ClickUp's or Google's date field `planField`), 'planner' (the plans document) or 'none';
 * `dueWhere` and `dueField` say the same of the deadline. `calendarOnly`: no deadline, so the tasks
 * stay out of Taken.
 */
export function sourceDateModel(src, fields = {}) {
  const dates = sourceDates(src, fields);
  const service = src.type === 'notion' ? 'notion' : 'service';
  const [planField, dueField] = [choiceField(dates.planning), choiceField(dates.deadline)];
  return {
    planWhere: planField ? service : dates.planning,
    planField,
    dueWhere: dueField ? service : dates.deadline,
    dueField,
    calendarOnly: dates.deadline === NONE,
  };
}

/** A ClickUp or Google Tasks task's value of one of its service's date fields, as the service gave it. */
function serviceValue(task, field) {
  if (task.src === 'gtasks') return (field === 'deadline' ? task.gDeadline : task.deadline) || null;
  return (field === 'start_date' ? task.startDate : task.deadline) || null;
}

/**
 * A task as read from its service, with the model applied: each date from its service's field (a
 * planned moment gets an hour) or from the planning document (`plans`, `deadlines`).
 */
export function withDateModel(task, model, { plans = {}, deadlines = {} } = {}) {
  const out = { ...task, ...model };
  if (model.planWhere === 'planner') {
    const plan = plans[task.id] || {};
    out.ps = plan.ps || null;
    out.pe = plan.pe || null;
  } else if (model.planWhere === 'service') {
    const d = serviceValue(task, model.planField);
    out.ps = d;
    out.pe = d && !isDateOnly(d) ? addMinutes(parseAny(d), 60).toISOString() : null;
  } else if (model.planWhere === 'none') {
    out.ps = null;
    out.pe = null;
  }
  if (model.dueWhere === 'planner') out.deadline = deadlines[task.id] || null;
  else if (model.dueWhere === 'service') out.deadline = serviceValue(task, model.dueField);
  else if (model.dueWhere === 'none') out.deadline = null;
  // Google keeps a day here (a time only through Google Tasks times, withGoogleTime): never a
  // time of Planner's own (Wim, 2026-12-04: what can't be written to the service is read-only).
  if (task.src === 'gtasks') out.serviceDate = task.deadline || null;
  return out;
}

/** The tasks that belong in the Taken buckets and the sidebar (not the calendar-only ones). */
export const bucketTasks = (tasks) => tasks.filter((x) => !x.calendarOnly);
