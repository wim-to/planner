// What the fifth audit round of 2026-12-23 found in the plain modules (docs/audit/2026-12-23-round-5/report.md).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createOutbox, eventKey } from './outbox.js';
import { taskFacets } from './facets.js';
import { mergeLoaded } from './loadedSpan.js';
import { leaveField } from './layers.js';
import { createNotifier, SLEPT_MS } from './notify.js';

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

test('a reminder that fires after the PC slept is left to the load; a long-running timer is not', () => {
  let now = 0;
  const timers = [];
  const shown = [];
  const n = createNotifier({ show: (x) => shown.push(x.id), setTimer: (f) => timers.push(f), clearTimer() {}, now: () => now });
  const plan = n.schedule || n.update || n;
  plan([{ id: 'meeting', at: 60000, when: 120000, title: 'a' }, { id: 'timer', at: 60000, title: 'b' }, { id: 'soon', at: SLEPT_MS + 60000, when: 1, title: 'c' }]);
  now = 60000 + SLEPT_MS + 1;
  timers.forEach((f) => f());
  assert.deepEqual(shown, ['timer', 'soon']);
});
