import { test } from 'node:test';
import assert from 'node:assert/strict';
import { blockPlace, currentStage, dayOfWeek, dayParts, keepsList, listSpan, otherStage, plannedMinutes, releaseStage, smallMonthTop, spanOf, stageIn, stageOf } from './calendarStage.js';

test('views kept by an older version still open: the list is the month, Dag and 3 dagen are the week', () => {
  for (const old of ['day', '3day', 'week', null]) assert.equal(stageOf(old), 'week');
  assert.equal(stageOf('month'), 'month');
  assert.equal(stageOf('schedule'), 'month');
});

test('the stage chosen on this device wins from the default view', () => {
  assert.equal(currentStage(null, 'month'), 'month');
  assert.equal(currentStage('week', 'month'), 'week');
});

test('tasks opened under the calendar bring the hours for as long as they are open', () => {
  const state = (view, dockOpen, dockWeek) => ({ device: { view, dockOpen }, settings: { view: 'week' }, dockWeek });
  for (const width of [390, 700]) {
    assert.equal(stageIn(state('month', true, true), width), 'week');
    // The month was opened again by hand (the grip, or an item held on it).
    assert.equal(stageIn(state('month', true, false), width), 'month');
    assert.equal(stageIn(state('month', false, true), width), 'month');
    assert.equal(stageIn(state('week', false, false), width), 'week');
  }
  // Beside the calendar the tasks change nothing.
  assert.equal(stageIn(state('month', true, true), 1280), 'month');
});

test('a pulled grip lets go in the other stage, a small pull or one the other way changes nothing', () => {
  const stops = { month: 260, week: 40 };
  assert.equal(otherStage('month'), 'week');
  assert.equal(otherStage('week'), 'month');
  assert.equal(releaseStage(stops, 'month', 240), 'month');
  assert.equal(releaseStage(stops, 'month', 200), 'week');
  assert.equal(releaseStage(stops, 'week', 100), 'month');
  assert.equal(releaseStage(stops, 'month', 400), 'month');
});

test('the list starts on the first day of its week', () => {
  const { start, end } = listSpan('2026-12-30', 28, 1);
  assert.deepEqual([start, end], [new Date(2026, 11, 28), new Date(2027, 0, 27)]);
  assert.deepEqual(listSpan('2026-12-30', 28, 0).start, new Date(2026, 11, 27));
});

test('the days of a week are equally wide; on a phone one of them has all the room', () => {
  const parts = dayParts(7);
  assert.deepEqual([parts[0].left, parts[0].width], [0, 1 / 7]);
  assert.ok(Math.abs(parts[6].left + parts[6].width - 1) < 1e-9);
  assert.deepEqual(dayParts(3, 1), [{ left: 0, width: 0 }, { left: 0, width: 1 }, { left: 1, width: 0 }]);
});

test('a week opens on the chosen day, else on today, else on its first day', () => {
  const week = ['2026-12-28', '2026-12-29', '2026-12-30'];
  assert.equal(dayOfWeek(week, '2026-12-30', '2026-12-29'), '2026-12-30');
  assert.equal(dayOfWeek(week, '2027-01-08', '2026-12-29'), '2026-12-29');
  assert.equal(dayOfWeek(week, '2027-01-08', '2027-02-01'), '2026-12-28');
});

test('planned time counts overlapping items once and leaves out what is shown as free', () => {
  const at = (from, to, extra) => ({ start: from * 60, end: to * 60, ...extra });
  assert.equal(plannedMinutes([]), 0);
  assert.equal(plannedMinutes([at(13, 14), at(9, 11), at(10, 12), at(10, 10.5)]), 240);
  assert.equal(plannedMinutes([at(9, 11), at(12, 14, { free: true })], (b) => b.free), 120);
  // A ten-minute item is drawn a quarter high, but counts ten minutes.
  assert.equal(plannedMinutes([{ start: 540, end: 555, shownEnd: 550 }]), 10);
});

test('the small month starts on its first week and moves on for a day under its edge', () => {
  assert.equal(smallMonthTop(100, 102, 5), 100);
  assert.equal(smallMonthTop(100, 105, 5), 101);
  assert.equal(smallMonthTop(100, 105, 6), 100);
});

test('overlapping blocks lie side by side', () => {
  assert.deepEqual(blockPlace({ col: 1, cols: 2 }), { left: 'calc(50% + 2px)', width: 'calc(50% - 10px)' });
  assert.deepEqual(blockPlace({ col: 0, cols: 1 }, 5), { left: 'calc(0% + 2px)', width: 'calc(100% - 5px)' });
});

test('in a very low window a pull over more than half the way reaches the other stage', () => {
  const stops = { month: 64, week: 40 };
  assert.equal(releaseStage(stops, 'month', 56), 'month');
  assert.equal(releaseStage(stops, 'month', 50), 'week');
});

test('a small month scrolled far away does not load everything in between', () => {
  const span = (from, to) => ({ start: new Date(...from), end: new Date(...to) });
  const list = span([2026, 11, 28], [2027, 0, 25]);
  const week = span([2026, 11, 28], [2027, 0, 4]);
  assert.deepEqual(spanOf(span([2027, 1, 1], [2027, 2, 15]), [list, week]), span([2026, 11, 28], [2027, 2, 15]));
  assert.deepEqual(spanOf(span([2031, 1, 1], [2031, 2, 15]), [list, week]), span([2026, 11, 28], [2027, 0, 25]));
});

test('the list goes on with a day it holds, unless it grew long', () => {
  const from = new Date(2026, 11, 28);
  assert.equal(keepsList(from, 28, new Date(2027, 0, 10)), true);
  assert.equal(keepsList(from, 28, new Date(2027, 0, 25)), false);
  assert.equal(keepsList(from, 28, new Date(2026, 11, 27)), false);
  assert.equal(keepsList(from, 364, new Date(2027, 0, 10)), false);
});
