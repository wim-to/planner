const { test } = require('node:test');
const assert = require('node:assert/strict');
const { LANGUAGES, WINDOW_ACTIONS, cleanNotification, cleanTimerState, jumpTasks, menuItems, openAction, tooltip } = require('./tray.cjs');

test('the tray shows the running timer and offers stop; idle offers start', () => {
  const timer = cleanTimerState({ running: true, description: 'Offerte', startedAt: 0 });
  assert.equal(tooltip(timer, 'nl', 65 * 60000), 'Timer loopt 1:05: Offerte');
  const items = menuItems(timer, { locale: 'en', autostart: true, now: 65 * 60000 });
  assert.deepEqual(items.map((i) => i.id || i.type), ['open', 'today', 'separator', 'status', 'stop', 'mini', 'separator', 'new-event', 'new-task', 'separator', 'autostart', 'separator', 'quit']);
  assert.deepEqual(items[3], { id: 'status', label: 'Offerte · 1:05', enabled: false });
  const idle = menuItems({ running: false }, { locale: 'nl', autostart: true });
  assert.deepEqual(idle.map((i) => i.label || i.type), ['Planner openen', 'Vandaag', 'separator', 'Timer starten', 'Mini Vandaag', 'separator', 'Nieuwe afspraak', 'Nieuwe taak', 'separator', 'Start bij aanmelden', 'separator', 'Afsluiten']);
  assert.equal(idle.find((i) => i.id === 'autostart').type, 'checkbox');
  assert.equal(idle.find((i) => i.id === 'autostart').checked, true);
  assert.equal(menuItems({ running: false }, { locale: 'nl', autostart: false }).find((i) => i.id === 'autostart').checked, false);
  assert.equal(menuItems({ running: true, description: '', startedAt: 0 }, { locale: 'nl', now: 60000 })[3].label, 'Timer loopt · 0:01');
  assert.equal(tooltip(cleanTimerState(null), 'nl'), 'Planner');
});

test("the jump list has the tray's four actions in the tray's order, and the command line only opens those", () => {
  assert.deepEqual(jumpTasks({ running: false }, 'nl'), [
    { id: 'today', title: 'Vandaag' },
    { id: 'start', title: 'Timer starten' },
    { id: 'new-event', title: 'Nieuwe afspraak' },
    { id: 'new-task', title: 'Nieuwe taak' },
  ]);
  assert.equal(jumpTasks({ running: true, startedAt: 0 }, 'en')[1].title, 'Stop timer');
  for (const running of [false, true]) {
    const inTray = menuItems({ running, startedAt: 0 }, { locale: 'nl' }).map((i) => i.id).filter((id) => WINDOW_ACTIONS.includes(id));
    assert.deepEqual(jumpTasks({ running, startedAt: 0 }, 'nl').map((t) => t.id), inTray);
  }
  for (const task of jumpTasks({ running: false }, 'nl')) assert.ok(WINDOW_ACTIONS.includes(task.id));
  assert.equal(openAction(['Planner.exe', '--open=new-task']), 'new-task');
  assert.equal(openAction(['Planner.exe', '--hidden']), null);
  assert.equal(openAction(['Planner.exe', '--open=quit']), null);
  assert.equal(openAction(['Planner.exe', '--open=https://x']), null);
  assert.equal(openAction(null), null);
});

test('what the window sends is cleaned', () => {
  assert.deepEqual(cleanTimerState({ running: 'yes' }), { running: false });
  assert.equal(cleanTimerState({ running: true, description: 'x'.repeat(500), startedAt: 5 }).description.length, 120);
  assert.equal(cleanTimerState({ running: true, color: '#039BE5' }).color, '#039BE5');
  assert.equal(cleanTimerState({ running: true, color: 'url(x)' }).color, null);
  assert.equal(cleanNotification({ id: 1, title: 'x' }), null);
  assert.deepEqual(cleanNotification({ id: 'a', title: 'T', body: 7 }), { id: 'a', title: 'T', body: '', replaces: [] });
  assert.deepEqual(cleanNotification({ id: 'b', title: 'T', replaces: ['rt:1', 7, 'x'.repeat(300)] }).replaces, ['rt:1', 'x'.repeat(200)]);
  assert.deepEqual(cleanNotification({ id: 'b', title: 'T', replaces: 'rt:1' }).replaces, []);
});

test('the tray speaks every language of the window, and falls back to Dutch', () => {
  assert.deepEqual(LANGUAGES, ['nl', 'en', 'fr', 'de', 'es', 'it']);
  const ids = (locale) => menuItems({ running: true, startedAt: 0 }, { locale }).map((i) => i.label || i.type);
  for (const l of LANGUAGES) for (const label of ids(l)) assert.ok(label, l);
  assert.equal(menuItems({ running: false }, { locale: 'de' })[3].label, 'Timer starten');
  assert.equal(tooltip({ running: true, startedAt: 0 }, 'fr', 60000), 'Minuteur en cours 0:01');
  assert.deepEqual(ids('xx'), ids('nl'));
});
