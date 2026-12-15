/**
 * Folded groups (docs/planner-spec.md, "Groepen inklappen"): every group of Taken, Routines and Tijd
 * (a project, a deadline, a period or a date) folds shut with a tap on its heading. Kept on this device per list, by key.
 * Android: data/model/Fold.kt.
 */

/** The lists whose groups fold, with the device setting that keeps their folded keys. */
export const FOLD_LISTS = { tasks: 'tasksCollapsed', routines: 'routinesCollapsed', time: 'timeCollapsed' };

/** A project's group: "p:" and its id ("" for no project), as Tijd's columns (timePeriod.columnKey). */
export const projectFoldKey = (projectId) => `p:${projectId && projectId !== 'none' ? projectId : ''}`;

/** A project's group of Routines: as Taken's (projectFoldKey, "" for no known project); the paused routines: "paused". */
export const routineFoldKey = (projectId) => (projectId === null ? 'paused' : projectFoldKey(projectId || ''));

/** A group by deadline (Taken) or by period (Routines): "s:" and its kind ("s:today"). Tijd's date groups: "d:" (timePeriod.js). */
export const sectionFoldKey = (kind) => `s:${kind}`;

/** The folded keys with [key] shut ([shut] true) or open again; no duplicates, the others kept in order. */
export function setFolded(keys, key, shut) {
  const rest = (Array.isArray(keys) ? keys : []).filter((k) => k !== key);
  return shut ? [...rest, key] : rest;
}
