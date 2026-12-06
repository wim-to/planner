/**
 * The task changes made in Planner, laid over what a load brings (Wim, 2026-12-06: a task he had
 * just deleted came back with the next sync, until the sync after). A load that started before a
 * change doesn't know it, and a load that starts just after can still get the old answer: Notion's
 * database query catches up a little later. So a change counts for every load that started before
 * it and, for `LAG_MS` after it, for every load. The same rules as the Android app's `TaskEdits`.
 */

/** Longer than Notion's query takes to catch up. */
export const LAG_MS = 2 * 60 * 1000;
/** Longer than any load takes. */
export const KEEP_MS = 10 * 60 * 1000;
const MAX = 200;

/**
 * `list` with the latest of `edits` ({key, put}) per task: a task with `put` null is gone (deleted, or
 * ticked off and out of the lists), else shown as `put` changes it. A changed task the load
 * doesn't give isn't added (its service decides what exists).
 */
export function applyTaskEdits(list, edits) {
  if (!edits.length) return list;
  // The latest change of a task counts (an undo after a delete puts it back).
  const last = new Map(edits.map((e) => [e.key, e]));
  return list.flatMap((x) => {
    const e = last.get(x.key);
    if (!e) return [x];
    return e.put ? [{ ...x, ...e.put }] : [];
  });
}

/** Keeps the changes: `record(key, put, now)`, then `apply(list, startedAt, now)` on every load's answer. */
export function createTaskEdits() {
  let edits = [];
  return {
    record(key, put = null, now = Date.now()) {
      edits = [...edits.filter((e) => now - e.at <= KEEP_MS), { key, put, at: now }].slice(-MAX);
    },
    apply(list, startedAt, now = Date.now()) {
      return applyTaskEdits(
        list,
        edits.filter((e) => e.at >= startedAt || now - e.at < LAG_MS),
      );
    },
    clear() {
      edits = [];
    },
  };
}

/** Google's times (`times`, id to entry) with the task `id` (the Tasks API's id, or the sync service's) done: deleted or ticked off here. */
export function timesWithDone(times, id) {
  const hit = (k, t) => !!t && (k === id || t.id === id || t.raw === id);
  if (!times || !Object.entries(times).some(([k, t]) => hit(k, t) && !t.done)) return times;
  return Object.fromEntries(Object.entries(times).map(([k, t]) => [k, hit(k, t) ? { ...t, done: true } : t]));
}
