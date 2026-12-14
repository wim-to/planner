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
function fakeCtx({ routines, logs = [], cats = { '': { cal: 'cal@x', minutes: 20 } }, events = [] }) {
  const writes = [];
  const account = { acct: 'main', token: async () => 'gtok' };
  const prop = (names) => Object.fromEntries(names.map((n) => [n, {}]));
  const ctx = {
    now: Date.UTC(2026, 11, 14, 7, 20), // 08:20 in Brussels, a Monday
    settings: async () => ({ routines: { acct: '0', db: 'DB', log: 'LOG', cats }, weekStart: 1 }),
    calendars: async () => new Map([['cal@x', { entry: { id: 'cal@x' }, account }]]),
    serviceToken: async () => 'tok',
    timeZone: async () => 'Europe/Brussels',
    async call(service, url, init = {}) {
      if (url.endsWith('databases/DB')) return { properties: prop(['Naam', 'Icoon', 'Tijden', 'Herhalen', 'Dagen', 'Om de', 'Vanaf', 'Aantal', 'Periode', 'Voorraad', 'Eenheid', 'Per keer', 'Verpakking', 'Waarschuwen bij', 'Waarschuwen dagen']) };
      if (url.endsWith('databases/LOG')) return { properties: prop(['Naam', 'Routine', 'Moment', 'Status', 'Aantal']) };
      if (url.endsWith('databases/DB/query')) return { results: routines, has_more: false };
      if (url.endsWith('databases/LOG/query')) return { results: logs, has_more: false };
      if (url.includes('/events?')) return { items: events };
      writes.push({ url, method: init.method, body: init.body });
      return { id: url.endsWith('/events') ? 'ev1' : 'new-page' };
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

test('plan_routine: an event in the category calendar, no Notion page', async () => {
  const { ctx, writes } = fakeCtx({ routines: [pills] });
  const out = await tools.plan_routine.run({ routine: 'Sertraline', date: '2026-12-16', time: '21:00' }, ctx);
  assert.equal(writes.length, 1);
  assert.equal(writes[0].url, 'https://www.googleapis.com/calendar/v3/calendars/cal%40x/events');
  assert.deepEqual(writes[0].body.start, { dateTime: '2026-12-16T21:00:00+01:00', timeZone: 'Europe/Brussels' });
  assert.equal(Date.parse(writes[0].body.end.dateTime) - Date.parse(writes[0].body.start.dateTime), 20 * 60000);
  assert.equal(writes[0].body.extendedProperties.private.plannerRoutine, 'aaaa1111');
  assert.deepEqual(writes[0].body.reminders, { useDefault: false, overrides: [] });
  assert.equal(out.event_id, 'ev1');
  const day = await tools.plan_routine.run({ routine: 'Sertraline', date: '2026-12-16' }, ctx);
  assert.equal(day.time, null);
  assert.deepEqual(writes[1].body.end, { date: '2026-12-17' });
  await assert.rejects(tools.plan_routine.run({ routine: 'Nope', date: '2026-12-16' }, ctx), ToolError);
  const none = fakeCtx({ routines: [pills], cats: {} });
  await assert.rejects(tools.plan_routine.run({ routine: 'Sertraline', date: '2026-12-16' }, none.ctx), ToolError);
});

const walk = { id: 'aaaa-1111', properties: { Naam: title('Wandelen'), Herhalen: { select: { name: 'Elke dag' } } } };
const event = { id: 'e9', status: 'confirmed', start: { dateTime: '2026-12-14T12:00:00+01:00' }, end: { dateTime: '2026-12-14T12:20:00+01:00' }, extendedProperties: { private: { plannerRoutine: 'aaaa1111' } } };

test('events are planned moments: listed, ticked off as a new page, removed in Google', async () => {
  const { ctx, writes } = fakeCtx({ routines: [walk], events: [event] });
  const r = (await tools.list_routines.run({}, ctx)).routines[0];
  assert.deepEqual(r.today.map((m) => [m.time, m.state]), [[null, 'planned']]);
  assert.equal(r.planned_now, true);
  await tools.mark_routine.run({ routine: 'Wandelen' }, ctx);
  assert.equal(writes[0].url.endsWith('/pages'), true);
  assert.equal(writes[0].body.properties.Moment.date.start, '2026-12-14T12:00:00+01:00');
  const b = fakeCtx({ routines: [walk], events: [event] });
  const out = await tools.plan_routine.run({ routine: 'Wandelen', date: '2026-12-14', time: '12:00', remove: true }, b.ctx);
  assert.equal(out.removed, true);
  assert.equal(b.writes[0].method, 'DELETE');
  assert.equal(b.writes[0].url.endsWith('/calendars/cal%40x/events/e9'), true);
});
