// First run (spec section 6, "Also in this release" 9): Google, calendars, the time-slot calendar,
// Notion or ClickUp, the first project. Skippable and shown once per device (device storage, so a
// web sign-in that leaves the page comes back to the same step).

export const STEPS = ['google', 'calendars', 'slot', 'tasks', 'project'];
export const ONBOARDING_KEY = 'planner.onboarding';

/** The step to show, or null when the setup is done or was skipped. */
export function currentStep(saved, accounts) {
  if (saved && saved.done) return null;
  const i = saved && Number.isInteger(saved.step) && saved.step >= 0 && saved.step < STEPS.length ? saved.step : 0;
  // Google comes first and everything after it needs it.
  if (i > 0 && !(accounts && accounts.google && accounts.google.connected)) return 0;
  return i;
}

/** The stored state after "Volgende" (or after the last step: done). */
export const advance = (step) => (step + 1 >= STEPS.length ? { done: true } : { step: step + 1 });
export const skip = () => ({ done: true });
