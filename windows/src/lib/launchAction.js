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
