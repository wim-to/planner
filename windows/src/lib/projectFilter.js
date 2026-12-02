// The project filters of Taken and Tijd (device-only, `device.tasksHidden` / `device.timeHidden`):
// lists of the project ids a tab leaves out. "Tonen" (settings: project `hidden`, calendars) only
// filters the calendar; these filter the tabs. Same rule as Android.

/** The items whose projectId is not hidden (items without a project always stay). */
export function withoutHidden(items, hidden) {
  if (!hidden || !hidden.length) return items;
  const set = new Set(hidden);
  return items.filter((x) => !x.projectId || !set.has(x.projectId));
}

/** The hidden list after a project's checkbox is set to `shown`. */
export function setShown(hidden, id, shown) {
  const rest = (hidden || []).filter((x) => x !== id);
  return shown ? rest : [...rest, id];
}

/** Whether the filter hides any project that still exists (a deleted project's id does not count). */
export function filterActive(hidden, projects) {
  return !!hidden && hidden.some((id) => projects.some((p) => p.id === id));
}
