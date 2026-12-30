import { test } from 'node:test';
import assert from 'node:assert/strict';
import { addDays, clock, hhmm, offsetISO, parseAny, loadWindow, periodTitle, rangeInside, shiftAnchor, shiftEnd, todayInView, viewRange, weekday, ymd } from './dates.js';

process.env.TZ = 'Europe/Brussels';

test('offsetISO writes local time with the UTC offset', () => {
  assert.equal(offsetISO(new Date(2026, 10, 28, 9, 30)), '2026-11-28T09:30:00+01:00');
  assert.equal(offsetISO(new Date(2026, 6, 1, 14, 5)), '2026-07-01T14:05:00+02:00');
});

test('a date-only value is a local day, a longer value is a moment', () => {
  assert.equal(ymd(parseAny('2026-11-28')), '2026-11-28');
  assert.equal(parseAny('2026-11-28T08:00:00Z').getUTCHours(), 8);
  assert.equal(parseAny(null), null);
});

test('week view starts on the chosen week start', () => {
  const sat = new Date(2026, 10, 28);
  assert.equal(weekday(sat, 1), 5);
  assert.equal(ymd(viewRange('week', sat, 1).start), '2026-11-23');
  assert.equal(ymd(viewRange('week', sat, 0).start), '2026-11-22');
  assert.equal(viewRange('3day', sat).days.length, 3);
});

test('month view covers whole weeks around the month', () => {
  const r = viewRange('month', new Date(2026, 10, 15), 1);
  assert.equal(ymd(r.start), '2026-10-26');
  assert.equal(r.days.length % 7, 0);
  assert.equal(ymd(r.days[r.days.length - 1]), '2026-12-06');
});

test('prev/next moves by the view length', () => {
  const d = new Date(2026, 10, 28);
  assert.equal(ymd(shiftAnchor('day', d, 1)), '2026-11-29');
  assert.equal(ymd(shiftAnchor('3day', d, -1)), '2026-11-25');
  assert.equal(ymd(shiftAnchor('month', d, 1)), '2026-12-01');
});

test('a week can start on any day (0 = Sunday … 6 = Saturday)', () => {
  const wed = new Date(2026, 11, 2);
  const starts = ['2026-11-29', '2026-11-30', '2026-12-01', '2026-12-02', '2026-11-26', '2026-11-27', '2026-11-28'];
  for (let ws = 0; ws <= 6; ws += 1) {
    const r = viewRange('week', wed, ws);
    assert.equal(ymd(r.start), starts[ws], `week start ${ws}`);
    assert.equal(r.start.getDay(), ws);
    assert.equal(r.days.length, 7);
    assert.equal(weekday(r.start, ws), 0);
    const month = viewRange('month', wed, ws);
    assert.equal(month.start.getDay(), ws);
    assert.equal(month.days.length % 7, 0);
    assert.ok(month.start <= new Date(2026, 11, 1) && month.end > new Date(2026, 11, 31));
    assert.equal(loadWindow(r, ws).start.getDay(), ws);
  }
});

test('helpers: clock, addDays over DST', () => {
  assert.equal(clock(3723000), '01:02:03');
  assert.equal(addDays(new Date(2026, 9, 24, 10), 1).getHours(), 10);
});

test('periodTitle names the shown period', () => {
  const anchor = new Date(2026, 10, 25);
  assert.match(periodTitle('month', anchor, viewRange('month', anchor).days, 'nl-BE'), /^November 2026$/);
  const week = viewRange('week', anchor, 1).days;
  assert.match(periodTitle('week', anchor, week, 'en-GB'), /^23 – 29 Nov 2026$/);
  const across = viewRange('week', new Date(2026, 11, 31), 1).days;
  assert.match(periodTitle('week', new Date(2026, 11, 31), across, 'en-GB'), /^28 Dec – 3 Jan 2027$/);
  assert.match(periodTitle('day', anchor, [anchor], 'en-GB'), /Wednesday/);
  // Planning: the month of the day on top, also when its four weeks run into the next one.
  assert.equal(periodTitle('schedule', anchor, viewRange('schedule', anchor).days, 'nl-BE'), 'November 2026');
});

test('the short period title (a phone) leaves out this year and shortens names', () => {
  const anchor = new Date(2026, 10, 25);
  const now = new Date(2026, 11, 3);
  assert.equal(periodTitle('week', anchor, viewRange('week', anchor, 1).days, 'en-GB', true, now), '23 – 29 Nov');
  assert.equal(periodTitle('week', anchor, viewRange('week', anchor, 1).days, 'en-GB', true, new Date(2027, 0, 5)), '23 – 29 Nov 2026');
  assert.match(periodTitle('day', anchor, [anchor], 'en-GB', true, now), /^Wed/);
  assert.doesNotMatch(periodTitle('month', anchor, viewRange('month', anchor).days, 'en-GB', true, now), /2026/);
  assert.equal(periodTitle('schedule', anchor, viewRange('schedule', anchor).days, 'nl-BE', true, now), 'November');
  // A month title is always written out.
  assert.equal(periodTitle('month', anchor, viewRange('month', anchor).days, 'nl-BE', true, now), 'November');
});

test('the load window covers the whole month from the week before to the week after', () => {
  const sun = new Date(2026, 10, 29);
  const w = loadWindow(viewRange('day', sun, 1), 1);
  assert.equal(ymd(w.start), '2026-10-19');
  assert.equal(ymd(w.end), '2026-12-14');
  const loaded = { from: w.start, to: w.end };
  for (const v of ['day', '3day', 'week', 'month']) assert.ok(rangeInside(viewRange(v, new Date(2026, 10, 10), 1), loaded), v);
  assert.ok(!rangeInside(viewRange('week', new Date(2026, 11, 20), 1), loaded));
  assert.ok(!rangeInside(viewRange('day', sun, 1), null));
});

test('a 3-day range across a month end loads both months', () => {
  const w = loadWindow(viewRange('3day', new Date(2026, 10, 30), 1), 1);
  assert.equal(ymd(w.start), '2026-10-19');
  assert.equal(ymd(w.end), '2027-01-11');
});

test('schedule view: four weeks from the chosen day, a step moves four weeks', () => {
  const sat = new Date(2026, 10, 28);
  const r = viewRange('schedule', sat, 1);
  assert.equal(ymd(r.start), '2026-11-28');
  assert.equal(r.days.length, 28);
  assert.equal(ymd(shiftAnchor('schedule', sat, 1)), '2026-12-26');
  assert.equal(ymd(shiftAnchor('schedule', sat, -1)), '2026-10-31');
});

test('hhmm gives the 24-hour time of a moment for a time field', () => {
  assert.equal(hhmm(new Date(2026, 11, 3, 9, 5)), '09:05');
  assert.equal(hhmm(new Date(2026, 11, 3, 21, 47)), '21:47');
});

test('moving an item keeps its length on the clock, also over a clock change', () => {
  // A one-day all-day event moved onto the day the clock goes back (31 Oct 2027) ends at midnight.
  const end = shiftEnd(new Date(2027, 9, 20), new Date(2027, 9, 21), new Date(2027, 9, 31));
  assert.equal(ymd(end), '2027-11-01');
  assert.equal(end.getHours(), 0);
  // And moved off the day the clock goes forward.
  assert.equal(ymd(shiftEnd(new Date(2027, 2, 28), new Date(2027, 2, 29), new Date(2027, 3, 2))), '2027-04-03');
  // A timed event keeps its duration and may run past midnight.
  const late = shiftEnd(new Date(2026, 11, 4, 22, 0), new Date(2026, 11, 5, 1, 30), new Date(2026, 11, 7, 23, 0));
  assert.equal(ymd(late), '2026-12-08');
  assert.equal(hhmm(late), '02:30');
});

test('todayInView: only when the shown days or month hold today', () => {
  const today = new Date(2026, 11, 14, 22, 10);
  const at = (y, m, d) => new Date(y, m, d);
  assert.equal(todayInView('day', at(2026, 11, 14), 1, today), true);
  assert.equal(todayInView('day', at(2026, 11, 18), 1, today), false);
  assert.equal(todayInView('3day', at(2026, 11, 12), 1, today), true);
  assert.equal(todayInView('3day', at(2026, 11, 17), 1, today), false);
  assert.equal(todayInView('week', at(2026, 11, 20), 1, today), true);
  assert.equal(todayInView('week', at(2026, 11, 21), 1, today), false);
  // Maand: today's month only, not the days of the months around it that fill its grid.
  assert.equal(todayInView('month', at(2026, 11, 1), 1, today), true);
  assert.equal(todayInView('month', at(2027, 0, 1), 1, today), false);
  assert.equal(todayInView('month', at(2025, 11, 1), 1, today), false);
});

test('an end typed before the start stays once the new start comes before it (audit 2026-12-23, round 8)', () => {
  const d = (h) => new Date(2026, 11, 4, h);
  assert.equal(shiftEnd(d(14), d(11), d(10)).getTime(), d(11).getTime());
  assert.equal(shiftEnd(d(14), d(15), d(10)).getTime(), d(11).getTime());
  // A time too early on the same day moves along to another day; an end on an earlier day stays.
  assert.equal(shiftEnd(d(10), d(9), new Date(2026, 11, 3, 10)).getTime(), new Date(2026, 11, 3, 9).getTime());
  assert.equal(shiftEnd(d(10), new Date(2026, 11, 2, 11), new Date(2026, 11, 2, 10)).getTime(), new Date(2026, 11, 2, 11).getTime());
});
