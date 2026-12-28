// Two devices that change different things of the same item: for ClickUp and Google tasks and time
// entries too, only a field that both changed has to choose. Android: OutboxSeenTest.kt.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { dateToClickUp, taskFromClickUp } from './clickup.js';
import { taskFromGoogleTasks } from './gtasks.js';
import { createOutbox } from './outbox.js';
import { editProperties, entryFromPage } from './timeTracking.js';

const T0 = Date.parse('2026-12-21T10:00:00Z');
const memory = () => {
  let v = null;
  return { get: () => structuredClone(v), set: (_k, x) => void (v = structuredClone(x)) };
};

/** Queues `write` offline with what the app read before, lets `there` happen on the service, and sends it. */
async function apart(service, item, seen, write, there) {
  let online = false;
  let t = T0;
  const sent = [];
  const make = (storage) =>
    createOutbox({
      storage,
      now: () => t,
      seen: () => seen,
      send: async (_s, req) => {
        if (!online) return { status: 0, data: null };
        if (!req.method || req.method === 'GET') return { status: 200, data: structuredClone(item) };
        sent.push(req.body);
        return { status: 200, data: item };
      },
    });
  const storage = memory();
  await make(storage).request(service, write);
  t += 10 * 60000;
  Object.assign(item, there(t));
  online = true;
  t += 60000;
  const report = await make(storage).flush();
  return { sent, conflicts: report.conflicts.length };
}

const clickup = () => ({ id: 't1', name: 'Offerte', status: { status: 'open', type: 'open' }, due_date: '1766458800000', date_updated: String(T0 - 1000) });
const cu = (body) => ({ method: 'PUT', path: 'task/t1', body });

test('ClickUp: another field changed elsewhere stays, and so does this one', async () => {
  const item = clickup();
  const { seen } = taskFromClickUp(item, { projectId: 'p' });
  const r = await apart('clickup', item, seen, cu({ status: 'klaar' }), (t) => ({ name: 'Offerte 2', date_updated: String(t) }));
  assert.deepEqual(r, { sent: [{ status: 'klaar' }], conflicts: 0 });
});

test('ClickUp: a new deadline goes with whether it has a time; one moved elsewhere the same day stays', async () => {
  const body = dateToClickUp('due_date', '2026-12-24', 'Europe/Brussels');
  let item = clickup();
  let r = await apart('clickup', item, taskFromClickUp(item, {}).seen, cu(body), (t) => ({ name: 'x', date_updated: String(t) }));
  assert.deepEqual(r, { sent: [body], conflicts: 0 });
  item = clickup();
  r = await apart('clickup', item, taskFromClickUp(item, {}).seen, cu({ ...body, name: 'Nieuw' }), (t) => ({ due_date: String(1766458800000 + 2 * 3600000), date_updated: String(t) }));
  assert.deepEqual(r, { sent: [{ name: 'Nieuw' }], conflicts: 1 });
});

test('Google Tasks: another field changed elsewhere stays; the same field changed later elsewhere wins', async () => {
  const task = () => ({ id: 'g1', title: 'Bellen', status: 'needsAction', updated: new Date(T0 - 1000).toISOString() });
  const at = (t) => ({ updated: new Date(t).toISOString() });
  const write = { method: 'PATCH', path: 'lists/l/tasks/g1', body: { title: 'Bellen Jan', notes: 'nummer' } };
  let item = task();
  let r = await apart('gtasks', item, taskFromGoogleTasks(item, {}).seen, write, (t) => ({ due: '2026-12-24T00:00:00.000Z', ...at(t) }));
  assert.deepEqual(r, { sent: [write.body], conflicts: 0 });
  item = task();
  r = await apart('gtasks', item, taskFromGoogleTasks(item, {}).seen, write, (t) => ({ title: 'Mailen', ...at(t) }));
  assert.deepEqual(r, { sent: [{ notes: 'nummer' }], conflicts: 1 });
});

test('time entry: a description typed offline goes with an end time set elsewhere; a field that was not kept stays unknown', async () => {
  const cfg = { title: 'Naam', date: 'Datum', status: 'Status', running: 'Lopend', done: 'Gestopt', opdracht: 'Klant', extraProps: [{ propName: 'Uren', type: 'number' }] };
  const page = () => ({
    id: 'e1',
    last_edited_time: '2026-12-21T09:59:00.000Z',
    properties: {
      Naam: { type: 'title', title: [{ plain_text: 'Werk' }] },
      Datum: { type: 'date', date: { start: '2026-12-21T09:00:00+01:00', end: null } },
      Status: { type: 'status', status: { name: 'Lopend' } },
      Uren: { type: 'number', number: 1 },
      Los: { type: 'number', number: 5 },
    },
  });
  const item = page();
  const { seen } = entryFromPage(item, cfg, 'p');
  assert.deepEqual(Object.keys(seen.properties), ['Naam', 'Datum', 'Status', 'Uren']);
  const properties = editProperties(cfg, { description: 'Overleg', extra: { Uren: { number: 2 }, Los: { number: 6 } } });
  const r = await apart('notion', item, seen, { method: 'PATCH', path: 'pages/e1', body: { properties } }, (t) => ({
    last_edited_time: new Date(t).toISOString(),
    properties: { ...item.properties, Datum: { type: 'date', date: { start: '2026-12-21T09:00:00+01:00', end: '2026-12-21T11:00:00+01:00' } } },
  }));
  const { Los: _unknown, ...known } = properties;
  assert.deepEqual(r, { sent: [{ properties: known }], conflicts: 1 });
});
