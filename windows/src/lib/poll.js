// The minute timer of the Windows app and the website (store/useStore.js). In sight, every tick
// loads the calendars, time entries and tasks, so a change made elsewhere shows within a minute.
// Out of sight (minimized, closed to the tray, a background tab) it only loads the calendars and
// time entries every few minutes, for the reminders and the tray; coming back loads everything.

export const POLL_MS = 60 * 1000;
export const AWAY_POLL_MS = 5 * 60 * 1000;

/** What a tick of the minute timer loads: `run` at all, and the `tasks` too. */
export function pollTick({ away, lastAt, now }) {
  if (!away) return { run: true, tasks: true };
  return { run: !lastAt || now - lastAt >= AWAY_POLL_MS - 1000, tasks: false };
}

/**
 * Coming back to the window loads everything again, unless that happened less than a minute
 * ago: on Windows every Alt+Tab is a focus, and a full reload each time was the PC's main
 * needless load (audit 2026-12-16).
 */
export function focusRefresh({ lastAt, now }) {
  return !lastAt || now - lastAt >= POLL_MS;
}
