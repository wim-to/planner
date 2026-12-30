// What a list shows when it has nothing to show: still loading, not set up yet, hidden by the
// filters, or really empty. And one message instead of the same error for every source.

/**
 * Whether "nothing is set up yet" can be said: not while the synced settings are pulled for the
 * first time on this device (`settingsPending`: a new browser or PC with a slow connection), when
 * the projects may still come. Once that pull has an answer, or none (offline), it can.
 */
export const setupState = (settingsPending) => (settingsPending ? 'loading' : 'setup');

/** Taken with no card to show: 'loading' | 'setup' | 'filtered' | 'allPlanned' | 'empty'. */
export function taskListState({ loading, hasSources, filtersOn, unplanned = false, settingsPending = false }) {
  if (!hasSources) return setupState(settingsPending);
  if (loading) return 'loading';
  // Niet ingepland is a view choice, not a filter: with nothing left to plan, say so (Wissen keeps it).
  return filtersOn ? 'filtered' : unplanned ? 'allPlanned' : 'empty';
}

/**
 * Whether a summary's numbers are unknown: nothing is there, and a load is still running or failed.
 * It then shows "–" instead of a zero nobody counted.
 */
export const numbersUnknown = ({ count, loading, failed }) => !count && !!(loading || failed);

/** What the search says without results: 'none' only when everything it searches was loaded. */
export function searchState({ query, found, loading, failed }) {
  if (!query.trim() || found) return null;
  if (loading) return 'loading';
  return failed ? 'failed' : 'none';
}

/** Tijd with no entry to show: 'setup' | 'loading' | 'filtered' | 'empty'. */
export function timeBoardState({ tracking, loading, filtersOn, settingsPending = false }) {
  if (!tracking) return setupState(settingsPending);
  if (loading) return 'loading';
  return filtersOn ? 'filtered' : 'empty';
}

/**
 * Whether the calendar has nothing to show where a load failed: no calendars at all, or every one of them
 * failed and the days on screen ({start, end}) were not all loaded before (`loaded`), or hold none of their events.
 */
export const calendarEmpty = ({ calendars, eventErrors, events, range, loaded }) =>
  !calendars.length ||
  (calendars.every((c) => eventErrors?.[c.id]) &&
    ((!!loaded && (range.start < loaded.from || range.end > loaded.to)) || !events.some((e) => e.start < range.end && e.end > range.start)));

/**
 * Whether a load error gets its own line. Offline the Offline button on top says it once (Wim,
 * 2026-12-29), so only a list with nothing to show still explains why, and a sign-in that expired
 * keeps its button.
 */
export const loadErrorShown = ({ online, empty = false, reauth = false }) => !!(online || empty || reauth);

/**
 * The load errors to show. When every one of several sources failed (offline, the service is down)
 * that is one message: {all: true}. Otherwise each error once: {all: false, errors}.
 */
export function mergeLoadErrors(errors, total) {
  const seen = new Set();
  const unique = errors.filter((e) => !seen.has(e.text) && seen.add(e.text));
  // A source that asks to sign in again keeps its own line: it has its own button.
  if (total > 1 && errors.length >= total && !errors.some((e) => e.reauth)) return { all: true, errors: [] };
  return { all: false, errors: unique };
}
