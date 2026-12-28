import { test } from 'node:test';
import assert from 'node:assert/strict';
import { WIDE, blockPlace, chosenWeight, currentStage, dayParts, keepsList, nextStage, plannedMinutes, releaseStage, smallMonthTop, spanOf, stageOf, stagesFor, stepStage, tintLevel } from './calendarStage.js';

const PHONE = 390;

test('a phone-width window has three stages, a wide one two: there the list stands beside the week', () => {
  assert.deepEqual(stagesFor(PHONE), ['month', 'schedule', 'week']);
  assert.deepEqual(stagesFor(WIDE), ['month', 'week']);
});

test('views kept by an older version still open: Dag and 3 dagen are the week', () => {
  for (const width of [PHONE, WIDE]) {
    for (const old of ['day', '3day', 'week', null]) assert.equal(stageOf(old, width), 'week');
    assert.equal(stageOf('month', width), 'month');
  }
  assert.equal(stageOf('schedule', PHONE), 'schedule');
  assert.equal(stageOf('schedule', WIDE), 'week');
});

test('the stage chosen on this device wins from the default view', () => {
  assert.equal(currentStage(null, 'month', PHONE), 'month');
  assert.equal(currentStage('schedule', 'month', PHONE), 'schedule');
});

test('a click on the grip goes one stage on and from the week back to the month', () => {
  assert.equal(nextStage('month', PHONE), 'schedule');
  assert.equal(nextStage('schedule', PHONE), 'week');
  assert.equal(nextStage('week', PHONE), 'month');
  assert.equal(nextStage('month', WIDE), 'week');
  assert.equal(nextStage('week', WIDE), 'month');
});

test('the arrow keys on the grip stop at the first and the last stage', () => {
  assert.equal(stepStage('month', -1, PHONE), 'month');
  assert.equal(stepStage('month', 1, PHONE), 'schedule');
  assert.equal(stepStage('week', 1, PHONE), 'week');
  assert.equal(stepStage('week', -1, WIDE), 'month');
});

test('a pulled grip lets go in the nearest stage in that direction, a small pull changes nothing', () => {
  const stops = { month: 600, schedule: 260, week: 40 };
  assert.equal(releaseStage(stops, 'month', 580), 'month');
  assert.equal(releaseStage(stops, 'month', 540), 'schedule');
  assert.equal(releaseStage(stops, 'month', 90), 'week');
  assert.equal(releaseStage(stops, 'schedule', 320), 'month');
  assert.equal(releaseStage(stops, 'schedule', 200), 'week');
  assert.equal(releaseStage(stops, 'week', 100), 'schedule');
  // Nothing lies further that way.
  assert.equal(releaseStage(stops, 'month', 900), 'month');
  assert.equal(releaseStage({ month: 1000, week: 280 }, 'week', 340), 'month');
});

test('the chosen day is wide and the columns fill the week', () => {
  const parts = dayParts(7, 2, chosenWeight(PHONE));
  assert.equal(parts[0].left, 0);
  assert.equal(parts[2].width / parts[1].width, 4);
  assert.ok(Math.abs(parts[3].left - parts[2].left - parts[2].width) < 1e-9);
  assert.ok(Math.abs(parts.reduce((sum, p) => sum + p.width, 0) - 1) < 1e-9);
  assert.equal(chosenWeight(700), 2);
});

test('planned time counts overlapping items once and leaves out what is shown as free', () => {
  const at = (from, to, extra) => ({ start: from * 60, end: to * 60, ...extra });
  assert.equal(plannedMinutes([]), 0);
  assert.equal(plannedMinutes([at(13, 14), at(9, 11), at(10, 12), at(10, 10.5)]), 240);
  assert.equal(plannedMinutes([at(9, 11), at(12, 14, { free: true })], (b) => b.free), 120);
  // A ten-minute item is drawn a quarter high, but counts ten minutes.
  assert.equal(plannedMinutes([{ start: 540, end: 555, shownEnd: 550 }]), 10);
});

test('a day gets darker with its planned hours', () => {
  assert.deepEqual([0, 30, 179, 180, 330, 480, 600, 900].map(tintLevel), [0, 1, 1, 2, 3, 4, 5, 5]);
});

test('the small month starts on its first week and moves on for a day under its edge', () => {
  assert.equal(smallMonthTop(100, 102, 5), 100);
  assert.equal(smallMonthTop(100, 105, 5), 101);
  assert.equal(smallMonthTop(100, 105, 6), 100);
});

test('overlapping blocks lie side by side in the wide day and over each other in a narrow one', () => {
  assert.deepEqual(blockPlace({ col: 1, cols: 2 }), { left: 'calc(50% + 2px)', width: 'calc(50% - 10px)' });
  assert.deepEqual(blockPlace({ col: 0, cols: 1 }, { narrow: true, room: 5 }), { left: 'calc(0% + 2px)', width: 'calc(100% - 5px)' });
  assert.deepEqual(blockPlace({ col: 1, cols: 3 }, { narrow: true, shift: 7, room: 5 }), {
    left: 'calc(1 * min(7px, 25%) + 2px)',
    width: 'calc(100% - 2 * min(7px, 25%) - 5px)',
  });
});

test('in a very low window a pull over more than half the way reaches the next stage', () => {
  const stops = { month: 90, schedule: 64, week: 40 };
  assert.equal(releaseStage(stops, 'month', 80), 'month');
  assert.equal(releaseStage(stops, 'month', 70), 'schedule');
  assert.equal(releaseStage(stops, 'week', 60), 'schedule');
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
