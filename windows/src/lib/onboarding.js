// First run (spec section 6, "Also in this release" 9): Google, calendars, the time-slot calendar,
// Notion or ClickUp, the first project. Skippable and shown once per device (device storage, so a
// web sign-in that leaves the page comes back to the same step).

export const STEPS = ['google', 'calendars', 'slot', 'tasks', 'project'];
export const ONBOARDING_KEY = 'planner.onboarding';

/** True when this account already used Planner: its synced settings hold a project. */
export const returningUser = (settings) => !!(settings && Array.isArray(settings.projects) && settings.projects.length);

/**
 * The step to show, or null when the setup is done or was skipped. Someone who signs in with
 * Google on the first step and already has synced settings (a project) is set up: no steps.
 */
export function currentStep(saved, accounts, settings = null) {
  if (saved && saved.done) return null;
  const i = saved && Number.isInteger(saved.step) && saved.step >= 0 && saved.step < STEPS.length ? saved.step : 0;
  const google = !!(accounts && accounts.google && accounts.google.connected);
  // Google comes first and everything after it needs it.
  if (i > 0 && !google) return 0;
  if (i === 0 && google && returningUser(settings)) return null;
  return i;
}

/** The stored state after "Volgende" (or after the last step: done). */
export const advance = (step) => (step + 1 >= STEPS.length ? { done: true } : { step: step + 1 });
export const skip = () => ({ done: true });
