const { test } = require('node:test');
const assert = require('node:assert/strict');
const { LANGUAGES, cleanNotification, cleanTimerState, menuItems, tooltip } = require('./tray.cjs');

test('the tray shows the running timer and offers stop; idle offers start', () => {
  const timer = cleanTimerState({ running: true, description: 'Offerte', startedAt: 0 });
  assert.equal(tooltip(timer, 'nl', 65 * 60000), 'Timer loopt 1:05: Offerte');
  assert.deepEqual(menuItems(timer, { locale: 'en', autostart: true }).map((i) => i.id || i.type), ['open', 'mini', 'stop', 'separator', 'autostart', 'separator', 'quit']);
  assert.equal(menuItems({ running: false }, { locale: 'nl' })[2].id, 'start');
  assert.equal(menuItems({ running: false }, { locale: 'nl', autostart: true })[4].checked, true);
  assert.equal(tooltip(cleanTimerState(null), 'nl'), 'Planner');
});

test('what the window sends is cleaned', () => {
  assert.deepEqual(cleanTimerState({ running: 'yes' }), { running: false });
  assert.equal(cleanTimerState({ running: true, description: 'x'.repeat(500), startedAt: 5 }).description.length, 120);
  assert.equal(cleanTimerState({ running: true, color: '#039BE5' }).color, '#039BE5');
  assert.equal(cleanTimerState({ running: true, color: 'url(x)' }).color, null);
  assert.equal(cleanNotification({ id: 1, title: 'x' }), null);
  assert.deepEqual(cleanNotification({ id: 'a', title: 'T', body: 7 }), { id: 'a', title: 'T', body: '' });
});

test('the tray speaks every language of the window, and falls back to Dutch', () => {
  assert.deepEqual(LANGUAGES, ['nl', 'en', 'fr', 'de', 'es', 'it']);
  const ids = (locale) => menuItems({ running: true, startedAt: 0 }, { locale }).map((i) => i.label || i.type);
  for (const l of LANGUAGES) for (const label of ids(l)) assert.ok(label, l);
  assert.equal(menuItems({ running: false }, { locale: 'de' })[2].label, 'Timer starten');
  assert.equal(tooltip({ running: true, startedAt: 0 }, 'fr', 60000), 'Minuteur en cours 0:01');
  assert.deepEqual(ids('xx'), ids('nl'));
});
