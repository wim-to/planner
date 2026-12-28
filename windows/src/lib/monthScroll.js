// The endless weeks of Maand (Wim, 2026-12-28, as the phone since 2026-12-24): which week is where,
// and which month that is for the rest of the app. Android: MonthGrid and MonthFollow.
import { addDays, dayStart, parseYMD, viewRange, weekday, ymd } from './dates.js';

/** How many weeks fill the calendar: most months have five. */
export const WEEKS = 5;
/** How many weeks the list holds, from the first week of 1970: nearly two hundred years. */
export const COUNT = 10000;
/** Weeks drawn above and below the ones on screen, so a quick scroll doesn't run into empty ones. */
export const OVERSCAN = 3;
/** A scroll place within this many pixels of a week's top is that top: the browser rounds it to the screen's own pixels. */
const ROUNDING = 2;

const clampWeek = (i) => Math.min(COUNT - 1, Math.max(0, i));
const firstWeek = (weekStart) => {
  const d = new Date(1970, 0, 1);
  return addDays(d, -weekday(d, weekStart));
};
// Counted in UTC: a local day is an hour shorter or longer when the clock changes.
const dayNumber = (d) => Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()) / 864e5;
const monthKey = (d) => ymd(d).slice(0, 7);

/** The place in the list of the week that holds `day`. */
export const weekIndex = (day, weekStart = 1) => clampWeek(Math.floor((dayNumber(day) - dayNumber(firstWeek(weekStart))) / 7));

/** The seven days of week `index`. */
export function weekDays(index, weekStart = 1) {
  const first = addDays(firstWeek(weekStart), index * 7);
  return Array.from({ length: 7 }, (_, i) => addDays(first, i));
}

/** The month ("2026-12") week `index` counts for: the one of its last day, so the week with the 1st starts a month. */
export const monthOfWeek = (index, weekStart = 1) => monthKey(weekDays(index, weekStart)[6]);

/** A week's height in a calendar `area` pixels high: five fill it, unless that is less than `min`. */
export const weekHeight = (area, min) => (area > 0 ? Math.max(min, Math.ceil(area / WEEKS)) : 0);

/** The week at the top with the list scrolled to `scrollTop`, and how much of it (0 to 1) is scrolled away. */
export function placeAt(scrollTop, weekH) {
  if (!(weekH > 0)) return { top: 0, part: 0 };
  const near = Math.round(scrollTop / weekH);
  if (Math.abs(scrollTop - near * weekH) < ROUNDING) return { top: clampWeek(near), part: 0 };
  const top = clampWeek(Math.floor(scrollTop / weekH));
  return { top, part: scrollTop / weekH - top };
}

/** The week in the middle of a calendar `area` pixels high. */
export const middleWeek = ({ top, part }, area, weekH) => clampWeek(Math.floor(top + part + area / 2 / weekH));

/** Whether at least half of week `week` is on screen. */
export function weekInSight(week, { top, part }, area, weekH) {
  const middle = (week - top - part + 0.5) * weekH;
  return middle >= 0 && middle <= area;
}

/**
 * The week at the top when Maand goes to `anchor`: the one with the 1st of its month. In today's month
 * it is the week before today's, so today is on the second row. `show`: that very day was asked for (a
 * search result), so its own week is on the second row. With fewer than three whole weeks on screen
 * the week itself is at the top.
 */
export function topWeek(anchor, today, weekStart, visible, show = false) {
  const row = visible > 2 ? 1 : 0;
  if (show) return clampWeek(weekIndex(anchor, weekStart) - row);
  if (monthKey(anchor) === monthKey(today)) return clampWeek(weekIndex(today, weekStart) - row);
  return weekIndex(new Date(anchor.getFullYear(), anchor.getMonth(), 1), weekStart);
}

/**
 * The days Maand can have on screen while `anchor`'s month is its title: the month's own weeks and
 * three more either way (the month in the middle, or today late in its month on the second row).
 */
export function monthSpan(anchor, weekStart = 1) {
  const r = viewRange('month', anchor, weekStart);
  return { ...r, start: addDays(r.start, -21), end: addDays(r.end, 21) };
}

/**
 * Keeps the month the app shows and the scrolled weeks together, either way: another month from
 * outside scrolls there, and scrolling into another month tells the app. It outlives the view, so
 * Back from a clicked day finds the same weeks.
 */
export function createMonthFollow() {
  let asked = null;
  let month = null;
  // The week a jump put at the top: until it is scrolled, the title stays the month that was asked for.
  let jumpedTo = -1;
  let place = { top: 0, part: 0 };
  return {
    place: () => place,
    /** Whether the weeks must go to `anchor` ("2026-12-28"): it was asked for again (`jump` counts), or it is in another month. */
    jumps(anchor, jump) {
      const again = jump !== asked;
      asked = jump;
      return again || anchor.slice(0, 7) !== month;
    },
    jumped(anchor, top) {
      month = anchor.slice(0, 7);
      jumpedTo = top;
      place = { top, part: 0 };
    },
    /**
     * The list was scrolled to `next`, with `middle` ("2027-01") the month in the middle: the day to
     * tell the app (today in its own month, else the 1st), or null when the month stays.
     */
    scrolled(next, middle, today) {
      place = next;
      if (next.top === jumpedTo && next.part === 0) return null;
      jumpedTo = -1;
      if (middle === month) return null;
      month = middle;
      return middle === monthKey(today) ? dayStart(today) : parseYMD(`${middle}-01`);
    },
  };
}
