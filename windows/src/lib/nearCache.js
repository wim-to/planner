// The offline copy of a large account (store saveCache): only the events around today, so it fits.
import { addDays } from './dates.js';

const BACK = 14;
const AHEAD = 42;

/** The events of two weeks back to six weeks ahead of `now`, and the part of `loadedRange` ({from, to}) they stand for. */
export function nearCache(events, loadedRange, now = new Date()) {
  if (!loadedRange) return { events, loadedRange };
  const from = new Date(Math.max(loadedRange.from, addDays(now, -BACK)));
  const to = new Date(Math.min(loadedRange.to, addDays(now, AHEAD)));
  // Shown far from today: that range is what was looked at last.
  if (from >= to) return { events, loadedRange };
  return { events: events.filter((e) => e.start < to && e.end > from), loadedRange: { from, to } };
}
