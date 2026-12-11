import { parseAny } from './dates.js';

/** A task date (deadline or planning) as a moment to sort by; none (or unreadable) sorts last. */
const at = (s) => {
  const d = s ? parseAny(s) : null;
  return d && !Number.isNaN(d.getTime()) ? d.getTime() : Infinity;
};

/**
 * The default order of tasks in every list and picker (Wim, 2026-12-11): deadline first, then
 * planning (a whole day at its start), tasks without either after those with one, then by title.
 * [tie] breaks a tie before the title (Taken's deadline groups: the project's place in the settings).
 * Android: TaskOrder.
 */
export function byDeadline(tie = () => 0) {
  return (a, b) => {
    const [da, db] = [at(a.deadline), at(b.deadline)];
    if (da !== db) return da < db ? -1 : 1;
    const [pa, pb] = [at(a.ps), at(b.ps)];
    if (pa !== pb) return pa < pb ? -1 : 1;
    return tie(a, b) || String(a.title).toLowerCase().localeCompare(String(b.title).toLowerCase());
  };
}

/** [tasks] in the default order ([byDeadline]), as a new array. */
export const sortTasks = (tasks, tie) => [...tasks].sort(byDeadline(tie));
