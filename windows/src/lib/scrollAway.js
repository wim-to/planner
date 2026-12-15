/**
 * The top bar and the tab's header rows on a narrow window (under 600 px): they scroll away while
 * the list or calendar scrolls down and come back as soon as it scrolls up (Material 3's top app
 * bar "enter always"; owner, 2026-12-14). One state for the whole window; App.jsx feeds it every
 * scroll of the main scroller.
 */

/** Pixels the scroll must move in one direction before the bars hide or come back. */
export const SCROLL_STEP = 12;
/** Near the top the bars always show. */
export const TOP_ZONE = 8;
/** After the bars hide or show, the scroller's own resize moves it: ignored for this long (ms). */
export const SETTLE_MS = 320;

export const SCROLL_START = { hidden: false, last: 0, acc: 0, lock: 0 };

/**
 * The next state after a scroll to [top] (scrollTop). [room]: how far the scroller can scroll now
 * (scrollHeight - clientHeight); [spare]: the height the bars free when they hide. They hide only
 * when the list still scrolls after that, so it can always be scrolled back up to bring them back.
 */
export function scrollStep(state, { top, room, spare = 0, now = 0 }) {
  const s = { ...SCROLL_START, ...state };
  const delta = top - s.last;
  if (now < s.lock) return { ...s, last: top, acc: 0 };
  if (top <= TOP_ZONE) return { hidden: false, last: top, acc: 0, lock: s.hidden ? now + SETTLE_MS : s.lock };
  // Keep adding while the direction stays the same; a turn starts again from this move.
  const acc = delta === 0 ? s.acc : Math.sign(delta) === Math.sign(s.acc) ? s.acc + delta : delta;
  if (!s.hidden && acc >= SCROLL_STEP && room > spare + SCROLL_STEP * 4) return { hidden: true, last: top, acc: 0, lock: now + SETTLE_MS };
  if (s.hidden && acc <= -SCROLL_STEP) return { hidden: false, last: top, acc: 0, lock: now + SETTLE_MS };
  return { ...s, last: top, acc };
}
