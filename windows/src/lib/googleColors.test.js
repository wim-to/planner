import { test } from 'node:test';
import assert from 'node:assert/strict';
import { colorDistance, hexRgb, nearestIndex } from './googleColors.js';
import { CALENDAR_COLORS, GOOGLE_COLORS, snapToGoogleColor } from './settings.js';

test('hexRgb reads #RRGGBB with or without #, else null', () => {
  assert.deepEqual(hexRgb('#2D7FF9'), [45, 127, 249]);
  assert.deepEqual(hexRgb('ff0000'), [255, 0, 0]);
  assert.equal(hexRgb('#fff'), null);
  assert.equal(hexRgb(null), null);
});

test('colorDistance is zero for the same colour and symmetric', () => {
  assert.equal(colorDistance([1, 2, 3], [1, 2, 3]), 0);
  assert.equal(colorDistance([10, 200, 30], [90, 20, 250]), colorDistance([90, 20, 250], [10, 200, 30]));
});

test('nearestIndex: -1 for no colour', () => {
  assert.equal(nearestIndex('nope', ['#000000']), -1);
  assert.equal(nearestIndex('#123456', ['#000000', '#123457']), 1);
});

test('a project colour snaps to one of Google\'s 11 event colours', () => {
  assert.equal(snapToGoogleColor('#2D7FF9'), '#039BE5');
  assert.equal(snapToGoogleColor('#d50001'), '#D50000');
  assert.equal(snapToGoogleColor('#4285F4'), '#039BE5');
  for (const [name, c] of GOOGLE_COLORS) assert.equal(snapToGoogleColor(c.toLowerCase()), c, name);
});

test('a calendar colour snaps to one of Google\'s 24 calendar colours', () => {
  assert.equal(snapToGoogleColor('#2D7FF9', true), '#4285F4');
  assert.equal(snapToGoogleColor('#EF6C01', true), '#EF6C00');
  for (const [name, c] of CALENDAR_COLORS) assert.equal(snapToGoogleColor(c, true), c, name);
});

test('anything that is not a colour snaps to null', () => {
  assert.equal(snapToGoogleColor(''), null);
  assert.equal(snapToGoogleColor(undefined, true), null);
  assert.equal(snapToGoogleColor('var(--accent)'), null);
});
