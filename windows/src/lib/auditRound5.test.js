// What the fifth audit round of 2026-12-23 found in the plain modules (docs/audit/2026-12-23-round-5/report.md).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createOutbox, eventKey } from './outbox.js';
import { taskFacets } from './facets.js';
import { mergeLoaded } from './loadedSpan.js';
import { leaveField } from './layers.js';
import { buildSchedule, createNotifier, sleptThrough, SLEPT_MS } from './notify.js';

function queue(start = {}) {
  const m = {};
  const calls = [];
  const net = { up: false };
  const box = createOutbox({
    storage: { get: (k) => (k in m ? structuredClone(m[k]) : null), set: (k, v) => (v == null ? delete m[k] : (m[k] = structuredClone(v))) },
    send: async (service, req) => {
      if (!net.up) return { status: 0, data: { error: 'Failed to fetch' } };
      calls.push(`${req.method || 'GET'} ${req.path}`);
      return { status: 200, data: { id: 'e1', updated: '2026-12-01T00:00:00Z' } };
    },
    ...start,
  });
  return { box, calls, net };
}
const google = (method, cal, rest = '', body, query) => ['google', { method, path: `calendars/${cal}/events${rest}`, ...(body ? { body } : {}), ...(query ? { query } : {}) }];

test('one meeting in two calendars: a change of one copy is not merged into the other', async () => {
  const { box } = queue();
  await box.request(...google('PATCH', 'a', '/e1', { summary: 'In A' }));
  await box.request(...google('PATCH', 'b', '/e1', { location: 'In B' }));
  assert.deepEqual(box.list().map((o) => [o.req.path, o.req.body]), [['calendars/a/events/e1', { summary: 'In A' }], ['calendars/b/events/e1', { location: 'In B' }]]);
  await box.request(...google('PATCH', 'a', '/e1', { summary: 'Again' }));
  assert.equal(box.count(), 2);
  assert.equal(box.list()[0].req.body.summary, 'Again');
});

test('deleting one copy of a meeting leaves the change of the other copy', async () => {
  const { box } = queue();
  await box.request(...google('PATCH', 'a', '/e1', { summary: 'In A' }));
  await box.request(...google('DELETE', 'b', '/e1'));
  assert.deepEqual(box.list().map((o) => `${o.d.action} ${o.req.path}`), ['update calendars/a/events/e1', 'delete calendars/b/events/e1']);
  const m = box.eventTargets();
  assert.deepEqual([m.get(eventKey('a', 'e1')), m.get(eventKey('b', 'e1'))], ['update', 'delete']);
});

test('a moved event is still one item: a delete afterwards belongs to it', async () => {
  const { box } = queue();
  await box.request(...google('PATCH', 'a', '/e1', { summary: 'X' }));
  await box.request(...google('POST', 'a', '/e1/move', null, { destination: 'b' }));
  let m = box.eventTargets();
  assert.deepEqual([m.get(eventKey('a', 'e1')), m.get(eventKey('b', 'e1'))], ['delete', 'update']);
  await box.request(...google('PATCH', 'b', '/e1', { location: 'Y' }));
  await box.request(...google('DELETE', 'b', '/e1'));
  m = box.eventTargets();
  assert.equal(m.get(eventKey('b', 'e1')), 'delete');
});

test('a Notion task just ticked off filters on its new status', () => {
  const task = { src: 'notion', status: { name: 'Klaar' }, properties: { Status: { type: 'status', status: { name: 'Bezig' } }, Soort: { type: 'select', select: { name: 'Bug' } } } };
  const f = taskFacets(task);
  assert.deepEqual(f.filter(([k]) => k === 'status'), [['status', 'Klaar']]);
  assert.ok(f.some(([, v]) => v === 'Bug'));
});

test('a running timer stays however far away the load is, and goes when it was asked for and is gone', () => {
  const d = (s) => new Date(s);
  const timer = { id: 'r', start: d('2026-12-23T08:00:00Z'), end: null, running: true };
  const opts = { always: (e) => e.running };
  const span = { from: d('2026-06-01'), to: d('2026-08-01') };
  assert.deepEqual(mergeLoaded([timer], [], d('2026-06-01'), d('2026-08-01'), span, opts).map((e) => e.id), ['r']);
  const now = { from: d('2026-12-01'), to: d('2027-01-01') };
  assert.deepEqual(mergeLoaded([timer], [], now.from, now.to, now, opts), []);
  assert.deepEqual(mergeLoaded([timer], [{ ...timer, running: false }], span.from, span.to, span, opts).map((e) => e.running), [false]);
});

test('closing a panel leaves the field somebody is typing in, and no other', () => {
  let left = 0;
  const field = { blur: () => left++ };
  const panel = { contains: (x) => x === field || x === panel, blur: () => left++ };
  leaveField(panel, field);
  assert.equal(left, 1);
  leaveField(panel, panel);
  leaveField(panel, { blur: () => left++ });
  leaveField(null, field);
  leaveField(panel, null);
  assert.equal(left, 1);
});

test('a reminder the PC slept through: only what is over is left out', () => {
  const MIN = 60000;
  const at = 0;
  const now = SLEPT_MS + 1;
  const left = (x) => sleptThrough({ at, ...x }, now);
  // A meeting that is over, one that lies ahead, one that has begun, one about to begin and one without a length.
  assert.equal(left({ when: 2 * MIN, over: 4 * MIN }), true);
  assert.equal(left({ when: 30 * MIN, over: 60 * MIN }), false);
  assert.equal(left({ when: 4 * MIN, over: 60 * MIN }), false);
  assert.equal(left({ when: 6 * MIN, over: 60 * MIN }), false);
  assert.equal(left({ when: 0, over: 0 }), false);
  assert.equal(left({ when: MIN, over: MIN }), false);
  // Nothing brings these back: a whole day, a deadline, a routine, a long-running timer.
  for (const x of [{ when: -9 * 60 * MIN, allDay: true, over: 0 }, { kind: 'deadline', when: MIN }, { kind: 'routineCount', when: 1 }, { kind: 'longRunning' }]) assert.equal(left(x), false);
  // Several at once: shown when one of them is still worth it.
  const past = { when: MIN, over: 2 * MIN };
  assert.equal(left({ when: MIN, parts: [past, past] }), true);
  assert.equal(left({ when: MIN, parts: [past, { when: MIN, allDay: true }] }), false);
  // In time: always.
  assert.equal(sleptThrough({ at, ...past }, SLEPT_MS), false);
});

test('the reminders carry when a meeting or planned hours are over; the timer uses it', () => {
  const d = (m) => new Date(2026, 11, 23, 9, m);
  const cal = [{ id: 'a', defaultReminders: [{ method: 'popup', minutes: 10 }] }];
  const ev = (id, x) => ({ id, calId: 'a', title: id, start: d(30), end: d(45), reminders: { useDefault: true }, ...x });
  const items = buildSchedule({ events: [ev('timed'), ev('day', { allDay: true, start: new Date(2026, 11, 24), end: new Date(2026, 11, 25) })], calendars: cal, notify: {}, now: d(0).getTime() });
  assert.deepEqual(items.map((x) => [x.title, x.over]), [['timed', d(45).getTime()], ['day', 0]]);
  let now = d(0).getTime();
  const timers = [];
  const shown = [];
  const n = createNotifier({ show: (x) => shown.push(x.title), setTimer: (f) => timers.push(f), clearTimer() {}, now: () => now });
  n.update(items);
  now = d(50).getTime();
  timers[0]();
  now = items[1].at + 2 * SLEPT_MS;
  timers[1]();
  assert.deepEqual(shown, ['day']);
});

test('a change made here to one copy of a meeting says nothing about the other copy', async () => {
  const at = Date.now();
  const stamp = (ms) => new Date(ms).toISOString();
  const run = async (first) => {
    const m = {};
    let up = true;
    const calls = [];
    const box = createOutbox({
      storage: { get: (k) => (k in m ? structuredClone(m[k]) : null), set: (k, v) => (v == null ? delete m[k] : (m[k] = structuredClone(v))) },
      send: async (service, req) => {
        if (!up) return { status: 0, data: { error: 'Failed to fetch' } };
        const method = req.method || 'GET';
        if (method !== 'GET') calls.push(`${method} ${req.path}`);
        // Somebody else changed copy b an hour after this device's delete was asked for; copy a was written here even later.
        const inB = req.path.startsWith('calendars/b/');
        return { status: 200, data: { id: 'e1', summary: 'x', created: stamp(at - 9e8), updated: stamp(at + (inB ? 36e5 : 72e5)) } };
      },
    });
    if (first) await box.request(...google('PATCH', 'a', '/e1', { summary: 'In A' }));
    up = false;
    await box.request(...google('DELETE', 'b', '/e1'));
    up = true;
    const report = await box.flush();
    return [calls.filter((c) => c.startsWith('DELETE')), report.conflicts.length];
  };
  assert.deepEqual(await run(false), [[], 1]);
  assert.deepEqual(await run(true), [[], 1]);
});

test('a database with two status properties: only the one the task uses follows a change made here', () => {
  const task = { src: 'notion', status: { name: 'Klaar' }, statusProp: 'Status', properties: { Fase: { type: 'status', status: { name: 'Test' } }, Status: { type: 'status', status: { name: 'Bezig' } } } };
  assert.deepEqual(taskFacets(task).map((f) => f[1]), ['notion', 'Test', 'Klaar']);
});

test('what somebody else changed before an offline move still holds after it', async () => {
  const m = {};
  let up = false;
  const calls = [];
  const at = Date.now();
  const stamp = (ms) => new Date(ms).toISOString();
  const box = createOutbox({
    storage: { get: (k) => (k in m ? structuredClone(m[k]) : null), set: (k, v) => (v == null ? delete m[k] : (m[k] = structuredClone(v))) },
    send: async (service, req) => {
      if (!up) return { status: 0, data: { error: 'Failed to fetch' } };
      const method = req.method || 'GET';
      calls.push(method);
      return { status: 200, data: { id: 'e1', summary: 'Theirs', created: stamp(at - 9e8), updated: stamp(at + (method === 'GET' && req.path.startsWith('calendars/a/') ? 36e5 : 72e5)) } };
    },
  });
  await box.request(...google('POST', 'a', '/e1/move', null, { destination: 'b' }));
  await box.request(...google('PATCH', 'b', '/e1', { summary: 'Mine' }));
  up = true;
  const report = await box.flush();
  assert.equal(report.conflicts.length, 1);
  assert.equal(calls.filter((c) => c === 'PATCH').length, 0);
});
