import test from 'node:test';
import assert from 'node:assert/strict';
import { offsetOn, routineTools, wallNow } from './mcproutines.js';

class ToolError extends Error {}
const tools = Object.fromEntries(routineTools({ ToolError }).map((t) => [t.name, t]));

test('wall time and offsets in the person\'s time zone', () => {
  const w = wallNow(Date.UTC(2026, 11, 14, 23, 30), 'Europe/Brussels');
  assert.equal(`${w.getDate()} ${w.getHours()}:${w.getMinutes()}`, '15 0:30');
  assert.equal(offsetOn('2026-12-14', 'Europe/Brussels'), '+01:00');
  assert.equal(offsetOn('2026-07-14', 'Europe/Brussels'), '+02:00');
});

/** A context with a fake Notion: the routines db (Dutch names), its log and what was written. */
function fakeCtx({ routines, logs = [] }) {
  const writes = [];
  const prop = (names) => Object.fromEntries(names.map((n) => [n, {}]));
  const ctx = {
    now: Date.UTC(2026, 11, 14, 7, 20), // 08:20 in Brussels, a Monday
    settings: async () => ({ routines: { acct: '0', db: 'DB', log: 'LOG' }, weekStart: 1 }),
    serviceToken: async () => 'tok',
    timeZone: async () => 'Europe/Brussels',
    async call(service, url, init = {}) {
      if (url.endsWith('databases/DB')) return { properties: prop(['Naam', 'Icoon', 'Tijden', 'Herhalen', 'Dagen', 'Om de', 'Vanaf', 'Aantal', 'Periode', 'Voorraad', 'Eenheid', 'Per keer', 'Verpakking', 'Waarschuwen bij', 'Waarschuwen dagen']) };
      if (url.endsWith('databases/LOG')) return { properties: prop(['Naam', 'Routine', 'Moment', 'Status', 'Aantal']) };
      if (url.endsWith('databases/DB/query')) return { results: routines, has_more: false };
      if (url.endsWith('databases/LOG/query')) return { results: logs, has_more: false };
      writes.push({ url, method: init.method, body: init.body });
      return { id: 'new-page' };
    },
  };
  return { ctx, writes };
}
const title = (t) => ({ title: [{ plain_text: t }] });
const text = (t) => ({ rich_text: [{ plain_text: t }] });
const pills = {
  id: 'aaaa-1111',
  properties: { Naam: title('Sertraline'), Tijden: text('08:00, 20:00'), Herhalen: { select: { name: 'Elke dag' } }, Voorraad: { number: 10 }, Eenheid: text('pil(len)'), 'Per keer': { number: 1.5 }, Verpakking: { number: 100 } },
};

test('list_routines: today\'s moments, supply and planned state', async () => {
  const { ctx } = fakeCtx({ routines: [pills] });
  const out = await tools.list_routines.run({}, ctx);
  assert.equal(out.today, '2026-12-14');
  const r = out.routines[0];
  assert.equal(r.name, 'Sertraline');
  assert.deepEqual(r.today.map((m) => m.time), ['08:00', '20:00']);
  assert.equal(r.supply.left, 10);
  assert.equal(r.supply.pack, 100);
  assert.equal(r.planned_now, false);
});

test('mark_routine: done writes a log page and uses up the supply', async () => {
  const { ctx, writes } = fakeCtx({ routines: [pills] });
  const out = await tools.mark_routine.run({ routine: 'sertraline' }, ctx);
  assert.equal(writes[0].url.endsWith('/pages'), true);
  assert.equal(writes[0].body.properties.Status.select.name, 'Gedaan');
  assert.equal(writes[0].body.properties.Moment.date.start, '2026-12-14T08:00:00+01:00');
  assert.deepEqual(writes[1].body.properties.Voorraad, { number: 8.5 });
  assert.equal(out.routine.supply.left, 8.5);
});

test('restock_routine: one pack or a specific amount', async () => {
  const a = fakeCtx({ routines: [pills] });
  assert.equal((await tools.restock_routine.run({ routine: 'Sertraline' }, a.ctx)).left, 110);
  const b = fakeCtx({ routines: [pills] });
  assert.equal((await tools.restock_routine.run({ routine: 'Sertraline', amount: 28 }, b.ctx)).left, 38);
  await assert.rejects(tools.restock_routine.run({ routine: 'Sertraline', amount: 0 }, b.ctx), ToolError);
});

test('plan_routine: a log page Ingepland on the day and time', async () => {
  const { ctx, writes } = fakeCtx({ routines: [pills] });
  await tools.plan_routine.run({ routine: 'Sertraline', date: '2026-12-16', time: '21:00' }, ctx);
  assert.equal(writes[0].body.properties.Status.select.name, 'Ingepland');
  assert.equal(writes[0].body.properties.Moment.date.start, '2026-12-16T21:00:00+01:00');
  await assert.rejects(tools.plan_routine.run({ routine: 'Nope', date: '2026-12-16' }, ctx), ToolError);
});
