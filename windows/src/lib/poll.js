// The minute timer of the Windows app and the website (store/useStore.js). In sight, every tick
// loads the calendars, time entries and tasks, so a change made elsewhere shows within a minute.
// Out of sight (minimized, closed to the tray, a background tab) it loads the calendars and time
// entries every few minutes, for the reminders and the tray, and the tasks every quarter of an hour:
// a task planned or ticked off on the phone also changes what the PC reminds of (audit 2026-12-23,
// round 4). Coming back loads everything.

export const POLL_MS = 60 * 1000;
export const AWAY_POLL_MS = 5 * 60 * 1000;
export const AWAY_TASKS_MS = 15 * 60 * 1000;

/** What a tick of the minute timer loads: `run` at all, and the `tasks` (loaded last at `tasksAt`) too. */
export function pollTick({ away, lastAt, tasksAt = null, now }) {
  if (!away) return { run: true, tasks: true };
  const run = !lastAt || now - lastAt >= AWAY_POLL_MS - 1000;
  return { run, tasks: run && (!tasksAt || now - tasksAt >= AWAY_TASKS_MS - 1000) };
}

/**
 * Coming back to the window loads everything again, unless that happened less than a minute
 * ago: on Windows every Alt+Tab is a focus, and a full reload each time was the PC's main
 * needless load (audit 2026-12-16).
 */
export function focusRefresh({ lastAt, now }) {
  return !lastAt || now - lastAt >= POLL_MS;
}
