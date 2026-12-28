// Maand's endless weeks and the rest of the app: what asks the month to go somewhere, and what doesn't.
import { test } from 'node:test';
import assert from 'node:assert/strict';

const local = new Map();
globalThis.localStorage = { getItem: (k) => local.get(k) ?? null, setItem: (k, v) => local.set(k, String(v)), removeItem: (k) => local.delete(k) };
globalThis.window = { innerWidth: 1280, addEventListener() {} };
import { addDays, parseYMD, ymd } from '../lib/dates.js';
const { useStore } = await import('./useStore.js');
const get = () => useStore.getState();
const asked = () => get().monthJump;

test('Vandaag, the arrows and a search result ask the month to go there, its own scrolling does not', () => {
  get().setView('month');
  const n = asked().n;
  get().setAnchor(new Date(2026, 11, 28));
  assert.deepEqual(asked(), { n: n + 1, show: false });
  get().setAnchor(new Date(2026, 11, 3), { show: true });
  assert.deepEqual(asked(), { n: n + 2, show: true });
  get().monthScrolled(new Date(2027, 0, 1));
  // The title follows, the chosen day stays.
  assert.equal(get().monthShown, '2027-01-01');
  assert.equal(get().device.anchor, '2026-12-03');
  assert.equal(asked().n, n + 2);
});

test('Back from a clicked day and closing the week keep the weeks the month was on', () => {
  get().setView('month');
  const n = asked().n;
  get().openDay(new Date(2027, 0, 14));
  get().back();
  assert.equal(get().device.view, 'month');
  assert.equal(asked().n, n);
  get().setView('month');
  assert.equal(asked().n, n);
  // Closed again the month stays on the weeks it was left on.
  get().setView('week');
  get().setView('month');
  assert.equal(asked().n, n);
});

test('a day clicked in the month goes to its week, and Back to the month it was in', () => {
  get().setAnchor(new Date(2026, 11, 28));
  get().setView('month');
  get().monthScrolled(new Date(2027, 1, 1));
  get().openDay(new Date(2027, 1, 10));
  assert.equal(get().device.view, 'week');
  assert.equal(get().device.anchor, '2027-02-10');
  assert.equal(get().monthShown, null);
  get().back();
  assert.deepEqual([get().device.view, get().device.anchor, get().monthShown], ['month', '2026-12-28', '2027-02-01']);
  assert.equal(get().backTo, null);
});

test('from a month scrolled to, the week goes on in that month and not back to the chosen day', () => {
  get().setAnchor(new Date(2026, 11, 28));
  get().setView('month');
  get().monthScrolled(new Date(2027, 1, 1));
  get().setView('week');
  assert.equal(get().device.anchor, '2027-02-01');
});

test('the arrows go a week on in the week and a month on in the month', () => {
  get().setView('week');
  get().setAnchor(new Date(2026, 11, 28));
  get().step(1);
  assert.deepEqual([get().device.anchor, get().device.view], ['2027-01-04', 'week']);
  get().step(-1);
  assert.equal(get().device.anchor, '2026-12-28');
  // The full month only scrolls there, the chosen day stays.
  get().setView('month');
  get().step(1);
  get().step(1);
  assert.deepEqual([get().monthShown, get().device.anchor], ['2027-02-01', '2026-12-28']);
  // On a phone the list goes along.
  window.innerWidth = 390;
  get().setAnchor(new Date(2026, 11, 28));
  get().setDock(false);
  get().step(1);
  get().step(1);
  assert.deepEqual([get().monthShown, get().device.anchor, get().listJump.day], [null, '2027-02-01', '2027-02-01']);
  window.innerWidth = 1280;
});

test('a day chosen in the small month: the list goes to it, the month stays where it is', () => {
  get().setView('month');
  get().setAnchor(new Date(2026, 11, 28));
  const [month, listed] = [asked().n, get().listJump.n];
  get().pickDay(new Date(2026, 11, 30));
  assert.deepEqual([get().device.view, get().device.anchor, asked().n], ['month', '2026-12-30', month]);
  assert.deepEqual(get().listJump, { n: listed + 1, day: '2026-12-30' });
  // Another month: that one comes in sight.
  get().pickDay(new Date(2027, 1, 3));
  assert.equal(asked().n, month + 1);
});

test('the tasks opened under the calendar bring the hours, shut again the month is back', () => {
  window.innerWidth = 700;
  get().setView('month');
  get().setDock(true);
  assert.equal(get().dockWeek, true);
  assert.equal(get().device.view, 'month');
  get().setDock(false);
  assert.equal(get().dockWeek, false);
  // Opened again by hand (the grip, an item held on it) the month stays until the tasks open anew.
  get().setDock(true);
  get().setView('month');
  assert.equal(get().dockWeek, false);
  get().setDock(false);
  // On a phone a date in the list opens the hours of that day.
  window.innerWidth = 390;
  get().openDay(new Date(2027, 1, 10));
  assert.deepEqual([get().device.view, get().device.anchor, get().backTo.view], ['week', '2027-02-10', 'month']);
  get().back();
  assert.equal(get().device.view, 'month');
  window.innerWidth = 1280;
});

test('the list keeps its days for a day in it, starts again for another, and its scrolling chooses the day', () => {
  get().setAnchor(new Date(2026, 11, 28));
  const from = get().listFrom;
  const n = get().listJump.n;
  get().listScrolled(parseYMD(ymd(addDays(parseYMD(from), 3))));
  assert.equal(get().device.anchor, ymd(addDays(parseYMD(from), 3)));
  assert.equal(get().listJump.n, n);
  get().setAnchor(new Date(2027, 5, 1));
  // From the start of that week, so its block is whole.
  assert.equal(get().listFrom, '2027-05-31');
  assert.deepEqual(get().listJump, { n: n + 1, day: '2027-06-01' });
});
