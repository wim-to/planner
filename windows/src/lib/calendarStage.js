// The one calendar view (Wim, 2026-12-28): the same calendar in two stages. Wide: the full month, and one
// week with its hours. A phone: the small month over the list of days, and one day with its hours under a
// row of dates. Android: CalendarStage.kt.
//
// The stages keep the names of the views they grew out of, so the "Default view" of the synced settings
// and the view kept on a device stay readable for every version: `month` and `week` (the hours).

import { addDays, parseYMD, weekday } from './dates.js';

/** The stages, from the most days to the fewest. */
export const STAGES = ['month', 'week'];
/** How far the grip must be pulled before it lets go in the other stage (px). */
export const PULL = 30;

/** The stage for a kept or chosen `view`: the list of older versions is the month's, Dag and 3 dagen are the week. */
export const stageOf = (view) => (view === 'month' || view === 'schedule' ? 'month' : 'week');

/** The stage on screen: the one chosen on this device, else the default view of the settings. */
export const currentStage = (deviceView, settingView) => stageOf(deviceView || settingView);

/** Under this window width the tasks are a dock under the calendar instead of a panel beside it. */
export const DOCKED = 900;

/** Under this window width the calendar has the phone's form: a list with the month, hours of one day. */
export const PHONE = 600;

/** The stage on screen of state `s` in a window `width` px wide. An opened dock shows the hours for now (`dockWeek`), whatever stage was chosen. */
export function stageIn(s, width) {
  if (width < DOCKED && s.dockWeek && s.device.dockOpen) return 'week';
  return currentStage(s.device.view, s.settings.view);
}

/** The other stage: where a click on the grip (or Enter) goes. */
export const otherStage = (stage) => (stage === 'month' ? 'week' : 'month');

/**
 * The stage a pulled grip lets go in: `stops` says where its edge is in both stages ({month: 260, week: 60}),
 * `at` where it is now. Pulled a little it stays (`pull` px, or half the way where the stages are close
 * together); further towards the other stage it goes there.
 */
export function releaseStage(stops, from, at, pull = PULL) {
  const way = stops[otherStage(from)] - stops[from];
  const moved = at - stops[from];
  return moved * way > 0 && Math.abs(moved) > Math.min(pull, Math.abs(way) / 2) ? otherStage(from) : from;
}

/** The week's columns as parts of the width: [{left, width}] from 0 to 1, seven equal ones, or only day `alone` (a phone: the others have no width). */
export function dayParts(count, alone = -1) {
  return Array.from({ length: count }, (_, i) =>
    alone < 0 ? { left: i / count, width: 1 / count } : { left: i > alone ? 1 : 0, width: i === alone ? 1 : 0 },
  );
}

/**
 * Minutes planned on a day: its timed `blocks` (planning.js dayBlocks), overlapping ones counted once.
 * A task or routine without an end counts the half hour it is drawn as; what is shown as free
 * (`isFree(block)`) doesn't count.
 */
export function plannedMinutes(blocks, isFree = () => false) {
  let sum = 0;
  let until = -Infinity;
  for (const b of [...blocks].filter((x) => !isFree(x)).sort((x, y) => x.start - y.start)) {
    const end = b.shownEnd ?? b.end;
    if (end <= until) continue;
    sum += end - Math.max(b.start, until);
    until = end;
  }
  return sum;
}

/** The top week of the small month (`rows` weeks high) that shows `day`: its month's first week, or later when the day would be under the edge. */
export const smallMonthTop = (firstWeek, dayWeek, rows) => Math.max(firstWeek, dayWeek - rows + 1);

/** Where a block stands in its day column, as CSS {left, width}: overlapping ones side by side. `room`: what stays free at the right (px), for the logged time. */
export function blockPlace({ col, cols }, room = 10) {
  const width = 100 / cols;
  return { left: `calc(${col * width}% + 2px)`, width: `calc(${width}% - ${room}px)` };
}

/** The day of week `days` (Dates) that opens with it: `anchor`, else today, else its first. As day keys. */
export const dayOfWeek = (keys, anchor, today) => [anchor, today].find((k) => keys.includes(k)) || keys[0];

/** The longest stretch loaded at once for the month and the list together (days). */
export const FAR_DAYS = 366;

/**
 * What is on screen from the first to the last day, for loading: the month `month` over
 * the other `parts` ({start, end}, days). A month scrolled more than a year from them is left out, or
 * everything in between would load; it loads once a day in it is chosen.
 */
export function spanOf(month, parts) {
  const over = (all) => ({ start: new Date(Math.min(...all.map((x) => x.start))), end: new Date(Math.max(...all.map((x) => x.end))) });
  const all = over([month, ...parts]);
  return all.end - all.start <= FAR_DAYS * 86400000 ? all : over(parts);
}

/** The days of the list, `len` from `from` ("2026-12-28") on, from the first day of that week: it is drawn per week. */
export function listSpan(from, len, weekStart) {
  const day = parseYMD(from);
  return { start: addDays(day, -weekday(day, weekStart)), end: addDays(day, len) };
}

/** Whether the list (`len` days from `from`) goes on with day `date`: it holds it already and hasn't grown long; else it starts on it. */
export const keepsList = (from, len, date) => date >= from && date < new Date(from.getFullYear(), from.getMonth(), from.getDate() + len) && len <= 84;
