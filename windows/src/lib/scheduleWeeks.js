// The list of days per week, and the small month's blocks (Wim, 2026-12-28). An item of several days is a
// slim row on top of every day it covers, "dag 2/5", as in Google Calendar. Android: ScheduleWeeks.kt.
import { addDays, dayStart, weekday, ymd } from './dates.js';
import { planDays, taskTimes } from './planning.js';
import { weekLayout } from './monthCells.js';

const DAY = 86400000;
/** Counted in UTC: a local day is an hour shorter or longer when the clock changes. */
const between = (a, b) => Math.round((Date.UTC(b.getFullYear(), b.getMonth(), b.getDate()) - Date.UTC(a.getFullYear(), a.getMonth(), a.getDate())) / DAY);

/**
 * The first and last day of an item that lasts several days, or null: whole days, or times a day or more
 * apart (`from` and `until`). One that only runs past midnight stays an ordinary item. A working location stays an icon.
 */
export function daySpan(block) {
  if (block.overdue || block.kind === 'location') return null;
  let first;
  let last;
  if (block.type === 'task') {
    if (planDays(block.task) < 2) return null;
    const tt = taskTimes(block.task);
    [first, last] = [dayStart(tt.start), addDays(dayStart(tt.end), -1)];
  } else if (block.event && block.event.allDay) {
    [first, last] = [dayStart(block.event.start), addDays(dayStart(block.event.end), -1)];
  } else if (block.event && block.event.end - block.event.start >= DAY) {
    const { start, end } = block.event;
    return { first: dayStart(start), last: dayStart(new Date(end.getTime() - 1)), from: start, until: end };
  } else return null;
  return last > first ? { first, last } : null;
}

/** What an item of several days is on `day`: the `n`th of `of` days, with its start time on the first (`from`) and its end on the last (`until`). Null for other items. */
export function dayPart(block, day) {
  const span = daySpan(block);
  if (!span) return null;
  const n = between(span.first, day) + 1;
  const of = between(span.first, span.last) + 1;
  return { n, of, ...(span.from && n === 1 ? { from: span.from } : {}), ...(span.until && n === of ? { until: span.until } : {}) };
}

/**
 * The days of the list (scheduleDays) per week: [{ key, start, end, days }]. Each day keeps its items and
 * labels of one day; `long` are the items of several days on it, the longest running first, so they keep
 * their order from day to day.
 */
export function scheduleWeeks(days, weekStart = 1) {
  const weeks = [];
  for (const d of days) {
    if (!weeks.length || weekday(d.day, weekStart) === 0) weeks.push([]);
    const long = [...d.labels, ...d.items].filter(daySpan);
    long.sort((a, b) => daySpan(a).first - daySpan(b).first || daySpan(b).last - daySpan(a).last);
    weeks[weeks.length - 1].push({ ...d, long, items: d.items.filter((b) => !daySpan(b)), labels: d.labels.filter((b) => !daySpan(b)) });
  }
  return weeks.map((week) => {
    const start = addDays(week[0].day, -weekday(week[0].day, weekStart));
    return { key: ymd(start), start, end: addDays(start, 6), days: week };
  });
}

/** The most lines of items of several days in a week of the small month, and the most blocks of a day. */
export const SMALL_LINES = 2;
export const SMALL_BLOCKS = 8;

/**
 * What a week of the small month shows for its `days` (dayBlocks): `lines` for the items of several days
 * ([{ item, first, last, line }], days of the week) and per day a block for each other item. What gets no
 * line any more is a block too.
 */
export function smallWeek(days) {
  const long = days.map((d) => [...d.labels, ...d.allDay, ...d.timed].filter(daySpan));
  const { bars } = weekLayout(long, Infinity, (b) => b.id);
  const lines = bars.filter((b) => b.line < SMALL_LINES);
  const drawn = new Set(lines.map((b) => b.item.id));
  const blocks = days.map((d) =>
    [...d.allDay.filter((b) => b.kind !== 'location'), ...[...d.timed].sort((a, b) => a.start - b.start)].filter((b) => !drawn.has(b.id)).slice(0, SMALL_BLOCKS),
  );
  return { lines, blocks };
}
