import { test } from 'node:test';
import assert from 'node:assert/strict';
import { closeTopLayer, openLayers, pushLayer } from './layers.js';

test('Escape closes the topmost layer only', () => {
  const closed = [];
  const offPanel = pushLayer(() => closed.push('panel'));
  const offMenu = pushLayer(() => closed.push('menu'));
  assert.equal(closeTopLayer(), true);
  assert.deepEqual(closed, ['menu']);
  offMenu();
  assert.equal(closeTopLayer(), true);
  assert.deepEqual(closed, ['menu', 'panel']);
  offPanel();
  assert.equal(openLayers(), 0);
  assert.equal(closeTopLayer(), false);
});

test('a layer that goes away out of order leaves the others in place', () => {
  const closed = [];
  const offA = pushLayer(() => closed.push('a'));
  const offB = pushLayer(() => closed.push('b'));
  offA();
  offA();
  assert.equal(openLayers(), 1);
  closeTopLayer();
  assert.deepEqual(closed, ['b']);
  offB();
});
