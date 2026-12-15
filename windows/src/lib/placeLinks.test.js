import test from 'node:test';
import assert from 'node:assert/strict';
import { PLACES, normalizePlace, pageTitleKey, parseLink, placeOfKey, planPanelFolded, plusKindOf } from './placeLinks.js';

test('2 links: place:, overview:, project: and day: open a place or a page in it', () => {
  assert.deepEqual(PLACES, ['today', 'plan', 'overview']);
  assert.deepEqual(parseLink('place:plan'), { place: 'plan', page: null });
  assert.deepEqual(parseLink('overview:routines'), { place: 'overview', page: { type: 'all', which: 'routines' } });
  assert.deepEqual(parseLink('project:p1'), { place: 'overview', page: { type: 'project', id: 'p1' } });
  assert.deepEqual(parseLink('day:2026-12-16'), { place: 'plan', page: null, day: '2026-12-16' });
  assert.equal(parseLink('place:kitchen'), null);
  assert.equal(parseLink(''), null);
});

test('2 links: old targets map as mobile-proposal.md 3.6 item 10', () => {
  assert.deepEqual(parseLink('main:tasks'), { place: 'overview', page: { type: 'all', which: 'tasks' } });
  assert.deepEqual(parseLink('time'), { place: 'overview', page: null });
  assert.deepEqual(parseLink('main:routines'), { place: 'today', page: null });
  assert.deepEqual(parseLink('calendar'), { place: 'plan', page: null });
  // The jump list's old "Taken" became Vandaag.
  assert.deepEqual(parseLink('today'), { place: 'today', page: null });
});

test('2 keyboard 1, 2, 3 and the "+" kind per place', () => {
  assert.deepEqual(['1', '2', '3', '4'].map(placeOfKey), ['today', 'plan', 'overview', null]);
  assert.equal(plusKindOf('today', false), 'task');
  assert.equal(plusKindOf('plan', true), null);
  assert.equal(plusKindOf('overview', true), 'timer');
  assert.equal(plusKindOf('overview', false), null);
  assert.equal(normalizePlace('tasks'), 'today');
  assert.equal(pageTitleKey('overview', { type: 'all', which: 'time' }), 'all.time');
  assert.equal(pageTitleKey('plan', null), 'nav.plan');
});

test('3 Te plannen beside the calendar: folded from 900 to 1199 px unless chosen', () => {
  assert.equal(planPanelFolded(null, 1000), true);
  assert.equal(planPanelFolded(null, 1300), false);
  assert.equal(planPanelFolded(false, 1000), false);
  assert.equal(planPanelFolded(true, 1600), true);
});
