// What the tray menu and the taskbar's jump list open in the window: the same forms as "+" and
// the Taken tab (one way per action). Start and stop are handled by the store (it knows the timer).

/** The side panel an action opens, or null. */
export function launchPanel(action) {
  if (action === 'new-event') return { type: 'new', kind: 'event' };
  if (action === 'new-task') return { type: 'new', kind: 'task' };
  if (action === 'start') return { type: 'new', kind: 'timer' };
  return null;
}

/** Stop needs the running timer, so when Planner was started with it, it waits until the data is loaded. */
export const waitsForData = (action) => action === 'stop';

/** The actions the tray, the jump list, the Android launcher and the website's app shortcuts share. */
// 'today' opens Vandaag (step4-6.md section 2); 'tasks', from before the redesign (a pinned jump list, an old shortcut), does the same.
export const LAUNCH_ACTIONS = ['start', 'stop', 'new-event', 'new-task', 'today', 'tasks'];

/**
 * The action a website address asks for: the installed website's shortcuts (web/public/
 * manifest.webmanifest) open `/?open=<action>`. Null for anything else.
 */
export function urlLaunchAction(search) {
  const id = new URLSearchParams(search || '').get('open');
  return LAUNCH_ACTIONS.includes(id) ? id : null;
}
