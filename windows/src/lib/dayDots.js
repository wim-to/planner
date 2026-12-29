// The coloured dots under each day of the mini month (as Google Calendar): one per distinct colour
// of that day's visible blocks (events, slots, planned tasks), in time order, at most three.

import { ymd } from './dates.js';
import { dayBlocks } from './planning.js';
import { compareBlocks, isLocation } from './wholeDay.js';

export const MAX_DOTS = 3;

/** Distinct colours of `blocks` in order, at most `max`. `colorOf(block)` gives a block's colour. */
export function dotColors(blocks, colorOf, max = MAX_DOTS) {
  const out = [];
  for (const b of blocks) {
    const c = colorOf(b);
    if (c && !out.includes(c)) out.push(c);
    if (out.length >= max) break;
  }
  return out;
}

/** {ymd: [colours]} for `days`, without working locations (on almost every workday); `data` is what dayBlocks takes (events, tasks, meetings, loadedRange, projects). */
export function dotColorsByDay(days, data, colorOf, max = MAX_DOTS) {
  const out = {};
  for (const day of days) {
    const { allDay, timed } = dayBlocks({ day, ...data });
    const colors = dotColors([...allDay, ...timed].filter((b) => !isLocation(b.event)).sort(compareBlocks), colorOf, max);
    if (colors.length) out[ymd(day)] = colors;
  }
  return out;
}
