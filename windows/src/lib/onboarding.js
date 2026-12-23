// First run (spec section 6, "Also in this release" 9): Google, calendars, Notion or ClickUp, the
// first project (with its time slot calendar, chosen per project since 2026-12-08). Skippable and shown once per device (device storage, so a
// web sign-in that leaves the page comes back to the same step).

export const STEPS = ['google', 'calendars', 'tasks', 'project'];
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

/**
 * The setup screen ("Planner klaarzetten" / "Welkom terug", Wim 2026-12-18): what is restored and
 * loaded on the first load of this device, row by row. The same rule as the phone (FirstRun.rows).
 * `accounts` holds every account per service ({ expired }); `parts` the first load's parts, each
 * 'none' (no row), 'busy', 'done' or 'failed'.
 */
export const SETUP_ITEMS = ['settings', 'google', 'notion', 'clickup', 'toggl', 'calendar', 'tasks', 'routines', 'time'];

export function setupRows({ projects = 0, accounts = {}, parts = {} } = {}) {
  const rows = [{ item: 'settings', state: 'done', count: projects }];
  for (const svc of ['google', 'notion', 'clickup', 'toggl']) {
    const list = accounts[svc] || [];
    if (!list.length) continue;
    rows.push({ item: svc, state: list.some((a) => a && a.expired) ? 'expired' : 'done', count: list.length > 1 ? list.length : null });
  }
  for (const part of ['calendar', 'tasks', 'routines', 'time']) {
    const p = parts[part] || 'none';
    if (p !== 'none') rows.push({ item: part, state: p, count: null });
  }
  return rows;
}

/**
 * How "Sign in" on an expired row signs in: an extra Google account whose sign-in expired is added
 * again (`{add: true}`); signing in with it as the main account would switch the whole app to it.
 */
export const expiredSignIn = (item, accounts = {}) => (item === 'google' && (accounts.google || []).some((a) => a.main && !a.expired) ? { add: true } : undefined);

/** Nothing is loading any more: the setup screen can make way for the app. */
export const setupFinished = (rows) => rows.every((r) => r.state !== 'busy');

/** How far along the load is, 0..1. */
export const setupProgress = (rows) => (rows.length ? rows.filter((r) => r.state !== 'busy').length / rows.length : 1);

/** A part of the first load: not needed, still loading, loaded, or loaded with an error. */
export const loadPart = (needed, done, failed) => (!needed ? 'none' : !done ? 'busy' : failed ? 'failed' : 'done');
