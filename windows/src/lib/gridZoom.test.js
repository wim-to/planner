import { test } from 'node:test';
import assert from 'node:assert/strict';
import { anchorScroll, clampZoom, gridPlace, isZoomed, wheelFactor, zoomedHour, ZOOM_MAX, ZOOM_MIN } from './gridZoom.js';

test('the level stays within its limits; unreadable is the normal height', () => {
  assert.equal(clampZoom(10), ZOOM_MAX);
  assert.equal(clampZoom(0.1), ZOOM_MIN);
  assert.equal(clampZoom(1.5), 1.5);
  assert.equal(clampZoom(undefined), 1);
  assert.equal(clampZoom('x'), 1);
  assert.equal(clampZoom(-2), 1);
});

test('zoomed only when clearly away from the normal height', () => {
  assert.equal(isZoomed(1), false);
  assert.equal(isZoomed(1.005), false);
  assert.equal(isZoomed(1.2), true);
  assert.equal(isZoomed(null), false);
});

test('scrolling up zooms in, down zooms out, a big wheel jump is capped', () => {
  assert.ok(wheelFactor(-100) > 1);
  assert.ok(wheelFactor(100) < 1);
  assert.equal(wheelFactor(-100), wheelFactor(-40));
  assert.ok(Math.abs(wheelFactor(-100) * wheelFactor(100) - 1) < 1e-9);
  // A trackpad pinch's small steps zoom a little.
  assert.ok(Math.abs(wheelFactor(-2) - 1) < 0.05);
  // Lines (Firefox) count as 16 px.
  assert.equal(wheelFactor(-3, 1), wheelFactor(-40));
});

test('the time under the pointer stays in place', () => {
  // 10:00 at 100 px below the top of what is shown: hour 50 px, scrolled 400 (8:00 at the top).
  const scroll = anchorScroll(400, 100, 50, 100);
  assert.equal((scroll + 100) / 100, 10);
  // Zooming out at the top never scrolls above the start of the day.
  assert.equal(anchorScroll(0, 0, 100, 50), 0);
  assert.equal(anchorScroll(10, 0, 0, 50), 10);
});

test('the PC hour is the fitted height times the level, never under 16 px', () => {
  assert.equal(zoomedHour(60, 1), 60);
  assert.equal(zoomedHour(60, 2), 120);
  assert.equal(zoomedHour(30, 0.4), 16);
  assert.equal(zoomedHour(60, 'bad'), 60);
});

test('the hours keep the time on top when their height changes by itself', () => {
  const start = gridPlace(null, { from: 7, count: 7, hourH: 48 });
  assert.deepEqual(start, { top: 326, untouched: true });
  // Not scrolled yet: the start of the day again with the height that was measured.
  const placed = { from: 7, count: 7, hourH: 48, ...start };
  assert.equal(gridPlace(placed, { from: 7, count: 7, hourH: 60 }).top, 410);
  // Scrolled to 18:00: that stays on top.
  const evening = { from: 7, count: 7, hourH: 50, top: 900, untouched: false };
  assert.deepEqual(gridPlace(evening, { from: 7, count: 7, hourH: 40 }), { top: 720, untouched: false });
  // Another view or day range starts at its own beginning.
  assert.equal(gridPlace(evening, { from: 7, count: 1, hourH: 50 }).top, 340);
  assert.equal(gridPlace(evening, { from: 9, count: 7, hourH: 50 }).top, 440);
});
