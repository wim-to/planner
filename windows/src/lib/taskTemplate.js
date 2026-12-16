// Planner's own Notion task database (Wim, 2026-12-16): "New Notion database" next to linking an
// existing one. The columns a task needs: its name, a Status (Notion's Not started / In progress /
// Done, so ticking off works), and the Planning and Deadline dates, named in the app's language.
// Android: data/model/TaskTemplate.kt.

/** The new database's columns ([names]: {name, status, planning, deadline}). */
export const taskDbProps = (n) => ({
  [n.name]: { title: {} },
  [n.status]: { status: {} },
  [n.planning]: { date: {} },
  [n.deadline]: { date: {} },
});

/** The task source for a database made from the template: its dates already chosen. */
export function templateSource(db, title, n, acct) {
  return { type: 'notion', db, title, planning: n.planning, deadline: n.deadline, manual: true, ...(acct && acct !== '0' ? { acct } : {}) };
}
