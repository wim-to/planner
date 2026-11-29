// Time entries grouped per project (the "Per project" switch in the Tijd tab; synced setting
// groupByProject). Groups follow the project order of the settings; entries without a project (or
// of a project that no longer exists) go in a last group with projectId null. The order of the
// entries inside a group is the order they came in.

/** Minutes an entry took: a running one up to `now`, an entry without an end counts as 0. */
export function entryMinutes(e, now = new Date()) {
  const end = e.end || (e.running ? now : e.start);
  return (end - e.start) / 60000;
}

/** [{ projectId, project, entries, minutes }] for the entries, empty groups left out. */
export function groupByProject(entries, projects, now = new Date()) {
  const byId = new Map();
  for (const e of entries) {
    const known = projects.some((p) => p.id === e.projectId);
    const key = known ? e.projectId : null;
    if (!byId.has(key)) byId.set(key, []);
    byId.get(key).push(e);
  }
  const groups = [];
  for (const p of projects) {
    if (byId.has(p.id)) groups.push(build(p.id, p, byId.get(p.id), now));
  }
  if (byId.has(null)) groups.push(build(null, null, byId.get(null), now));
  return groups;
}

function build(projectId, project, entries, now) {
  return { projectId, project, entries, minutes: entries.reduce((m, e) => m + entryMinutes(e, now), 0) };
}
