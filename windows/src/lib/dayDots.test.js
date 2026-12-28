import { test } from 'node:test';
import assert from 'node:assert/strict';
import { dotColors, dotColorsByDay } from './dayDots.js';

process.env.TZ = 'Europe/Brussels';

const ev = (id, calId, h, extra = {}) => ({ id, calId, title: id, start: new Date(2026, 11, 2, h), end: new Date(2026, 11, 2, h + 1), allDay: false, hasGuests: false, status: 'confirmed', ...extra });
const cal = { work: '#111111', home: '#222222', sport: '#333333', other: '#444444' };
const colorOf = (b) => (b.type === 'task' ? '#999999' : cal[b.event.calId]);

test('dotColors: distinct colours in order, at most three', () => {
  const blocks = ['a', 'a', 'b', 'c', 'd'].map((c) => ({ c }));
  assert.deepEqual(dotColors(blocks, (b) => b.c), ['a', 'b', 'c']);
  assert.deepEqual(dotColors([{ c: null }, { c: 'x' }], (b) => b.c), ['x']);
});

test('dotColorsByDay: all-day first, then by start; planned tasks count; empty days left out', () => {
  const day = new Date(2026, 11, 2);
  const next = new Date(2026, 11, 3);
  const events = [ev('late', 'home', 15), ev('early', 'work', 9), ev('again', 'work', 11), ev('allday', 'sport', 0, { allDay: true, start: day, end: next })];
  const task = { key: 'notion:t', title: 'T', ps: '2026-12-02T13:00:00+01:00', pe: '2026-12-02T14:00:00+01:00' };
  const data = { events, tasks: [task], meetings: {}, projects: [{ id: 'p', name: 'Werk', slotCal: 'planner' }], loadedRange: { from: day, to: new Date(2026, 11, 4) } };
  const out = dotColorsByDay([day, next], data, colorOf);
  assert.deepEqual(out, { '2026-12-02': ['#333333', '#111111', '#999999'] });
});
