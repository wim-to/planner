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
  // The clocks go forward at 02:00 on 29 March and back at 03:00 on 25 October 2026.
  assert.equal(offsetOn('2026-03-29', 'Europe/Brussels', '01:30'), '+01:00');
  assert.equal(offsetOn('2026-03-29', 'Europe/Brussels', '03:30'), '+02:00');
  assert.equal(offsetOn('2026-10-25', 'Europe/Brussels', '00:00'), '+02:00');
  assert.equal(offsetOn('2026-10-25', 'Europe/Brussels', '08:00'), '+01:00');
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

test('mark_routine: several of a counted routine in one call', async () => {
  const water = { id: 'aaaa-1111', properties: { Naam: title('Water'), Herhalen: { select: { name: 'X keer per periode' } }, Aantal: { number: 8 }, Periode: { select: { name: 'Dag' } } } };
  const { ctx, writes } = fakeCtx({ routines: [water] });
  await tools.mark_routine.run({ routine: 'Water', amount: 3 }, ctx);
  assert.equal(writes[0].body.properties.Aantal.number, 3);
  await assert.rejects(tools.mark_routine.run({ routine: 'Water', amount: 0 }, ctx), /whole number/);
  await assert.rejects(tools.mark_routine.run({ routine: 'Sertraline', amount: 2 }, fakeCtx({ routines: [pills] }).ctx), /counted routine/);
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
  // A day or a time that doesn't exist is refused before anything is asked or written.
  const before = writes.length;
  await assert.rejects(tools.plan_routine.run({ routine: 'Sertraline', date: '2026-02-30' }, ctx), /date must be a day/);
  await assert.rejects(tools.plan_routine.run({ routine: 'Sertraline', date: '2026-12-16', time: '25:99' }, ctx), /time must be HH:MM/);
  await assert.rejects(tools.plan_routine.run({ routine: 'Sertraline', date: '2026-02-30', remove: true }, ctx), /date must be a day/);
  assert.equal(writes.length, before);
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

/** Two projects, each with its own routine databases (projects[].routineSources). */
function twoProjectsCtx() {
  const writes = [];
  const prop = (names) => Object.fromEntries(names.map((n) => [n, {}]));
  const dbProps = prop(['Naam', 'Icoon', 'Tijden', 'Herhalen', 'Dagen', 'Om de', 'Vanaf', 'Aantal', 'Periode', 'Categorie', 'Voorraad', 'Eenheid', 'Per keer', 'Verpakking']);
  const logProps = prop(['Naam', 'Routine', 'Moment', 'Status', 'Aantal']);
  const walk = { id: 'bbbb-2222', properties: { Naam: title('Wandelen'), Tijden: text('18:00'), Herhalen: { select: { name: 'Elke dag' } }, Categorie: { select: { name: 'Sport' } } } };
  const tokens = [];
  const ctx = {
    now: Date.UTC(2026, 11, 14, 7, 20),
    settings: async () => ({
      // The shared pair stays for the categories' settings (and older apps).
      routines: { acct: '0', db: 'DB', log: 'LOG', cats: { '': { cal: 'cal@x' } } },
      projects: [
        { id: 'p1', name: 'Gezondheid', color: '#e67c73', slotCal: 'health@x', routineSources: [{ acct: '0', db: 'DB', log: 'LOG' }] },
        { id: 'p2', name: 'Thuis', color: '#33b679', slotCal: 'home@x', routineSources: [{ acct: '1', db: 'DB2', log: 'LOG2' }] },
      ],
      weekStart: 1,
    }),
    calendars: async () => new Map(['cal@x', 'health@x', 'home@x'].map((id) => [id, { entry: { id }, account: { acct: 'main', token: async () => 'gtok' } }])),
    serviceToken: async (service, acct) => {
      tokens.push(acct);
      return `tok${acct}`;
    },
    timeZone: async () => 'Europe/Brussels',
    async call(service, url, init = {}) {
      if (/databases\/DB2?$/.test(url)) return { properties: dbProps };
      if (/databases\/LOG2?$/.test(url)) return { properties: logProps };
      if (url.endsWith('databases/DB/query')) return { results: [pills], has_more: false };
      if (url.endsWith('databases/DB2/query')) return { results: [walk], has_more: false };
      if (url.includes('/query')) return { results: [], has_more: false };
      if (url.includes('/events?')) return { items: [] };
      writes.push({ url, token: init.token, body: init.body });
      return { id: url.endsWith('/events') ? 'ev1' : 'new-page' };
    },
  };
  return { ctx, writes, tokens };
}

test('routines of every project\'s databases, each with its project', async () => {
  const { ctx, tokens } = twoProjectsCtx();
  const out = await tools.list_routines.run({}, ctx);
  assert.deepEqual(out.routines.map((r) => [r.name, r.project, r.project_id]).sort(), [['Sertraline', 'Gezondheid', 'p1'], ['Wandelen', 'Thuis', 'p2']]);
  assert.deepEqual([...new Set(tokens)].sort(), ['0', '1']);
  const only = await tools.list_routines.run({ project: 'thuis' }, ctx);
  assert.deepEqual(only.routines.map((r) => r.name), ['Wandelen']);
});

test('a routine is written to its own databases and planned in its project\'s calendar', async () => {
  const a = twoProjectsCtx();
  await tools.mark_routine.run({ routine: 'Wandelen' }, a.ctx);
  assert.equal(a.writes[0].url.endsWith('/pages'), true);
  assert.equal(a.writes[0].body.parent.database_id, 'LOG2');
  assert.equal(a.writes[0].token, 'tok1');
  const b = twoProjectsCtx();
  const planned = await tools.plan_routine.run({ routine: 'Wandelen', date: '2026-12-16', time: '18:00' }, b.ctx);
  assert.equal(planned.calendar_id, 'home@x');
  const c = twoProjectsCtx();
  const restock = await tools.restock_routine.run({ routine: 'Sertraline', amount: 5 }, c.ctx);
  assert.equal(restock.left, 15);
  assert.equal(c.writes[0].token, 'tok0');
});

test('planned routines on a later page of the calendar count too', async () => {
  const { ctx } = fakeCtx({ routines: [walk] });
  const inner = ctx.call;
  ctx.call = async (service, url, init) => {
    if (!url.includes('/events?')) return inner(service, url, init);
    return url.includes('pageToken=p%2F2') ? { items: [event] } : { items: [], nextPageToken: 'p/2' };
  };
  const r = (await tools.list_routines.run({}, ctx)).routines[0];
  assert.equal(r.planned_now, true);
});

test('a pair of databases Notion does not give leaves the other routines readable (audit 2026-12-23, round 1)', async () => {
  const { ctx, writes } = fakeCtx({ routines: [pills] });
  const settings = async () => ({
    routines: { acct: '0', db: 'DB', log: 'LOG', cats: {} },
    projects: [
      { id: 'a', name: 'Thuis', routineSources: [{ acct: '0', db: 'DB', log: 'LOG' }] },
      { id: 'b', name: 'Werk', routineSources: [{ acct: '0', db: 'GONE', log: 'GONELOG' }] },
    ],
  });
  const read = ctx.call;
  const partial = {
    ...ctx,
    settings,
    call: async (service, url, init) => {
      if (url.includes('GONE')) throw new ToolError('Notion answered 404: gone');
      return read(service, url, init);
    },
  };
  const out = await tools.list_routines.run({}, partial);
  assert.deepEqual(out.routines.map((r) => r.name), ['Sertraline']);
  assert.match(out.problems[0], /of Werk could not be read: Notion answered 404/);
  // What could not be read is said with the history and a tick-off too.
  assert.match((await tools.routine_history.run({ routine: 'Sertraline' }, partial)).problems[0], /of Werk/);
  assert.match((await tools.mark_routine.run({ routine: 'Sertraline' }, partial)).problems[0], /of Werk/);
  assert.ok(writes.length > 0);
  await assert.rejects(tools.mark_routine.run({ routine: 'Fiets' }, partial), /of Werk could not be read/);
  // None of them: the problem itself.
  await assert.rejects(tools.list_routines.run({}, { ...partial, call: async () => { throw new ToolError('Notion answered 503: down'); } }), /503/);
});

test('mark_routine: a counted routine that is planned today counts for that moment (audit 2026-12-23, round 9)', async () => {
  const counted = (period) => ({ id: 'bbbb-2222', properties: { Naam: title('Wandelen'), Herhalen: { select: { name: 'X keer per periode' } }, Aantal: { number: 3 }, Periode: { select: { name: period } } } });
  const at = (h) => ({ ...event, extendedProperties: { private: { plannerRoutine: 'bbbb2222' } }, start: { dateTime: `2026-12-14T${h}:00:00+01:00` }, end: { dateTime: `2026-12-14T${h}:30:00+01:00` } });
  const week = fakeCtx({ routines: [counted('Week')], events: [at('12')] });
  const out = await tools.mark_routine.run({ routine: 'Wandelen' }, week.ctx);
  assert.deepEqual(week.writes.map((w) => w.method), ['POST']);
  assert.equal(week.writes[0].body.properties.Moment.date.start, '2026-12-14T12:00:00+01:00');
  assert.equal(out.routine.planned_now, false);
  assert.equal(out.routine.progress.done, 1);
  const twice = fakeCtx({ routines: [counted('Week')], events: [at('12')] });
  await tools.mark_routine.run({ routine: 'Wandelen', amount: 2 }, twice.ctx);
  assert.deepEqual(twice.writes.map((w) => [w.method, w.body.properties.Moment.date.start, w.body.properties.Aantal.number]), [['POST', '2026-12-14T12:00:00+01:00', 2]]);
  // Taking one back finds the page of the ticked moment.
  const page = { id: 'cccc-3333', properties: { Routine: { relation: [{ id: 'bbbb-2222' }] }, Moment: { date: { start: '2026-12-14T07:00:00+01:00' } }, Status: { select: { name: 'Gedaan' } }, Aantal: { number: 1 } } };
  const back = fakeCtx({ routines: [counted('Week')], logs: [page] });
  await tools.mark_routine.run({ routine: 'Wandelen', state: 'open' }, back.ctx);
  assert.deepEqual(back.writes.map((w) => w.body), [{ archived: true }]);
  const other = { ...page, id: 'dddd-4444', properties: { ...page.properties, Moment: { date: { start: '2026-12-14' } } } };
  const part = fakeCtx({ routines: [counted('Week')], logs: [page, other] });
  assert.match((await tools.mark_routine.run({ routine: 'Wandelen', state: 'open', amount: 2 }, part.ctx)).note, /Only 1 was taken back/);
  // Per day the count goes up and the planned moment goes; one later today stays.
  const day = fakeCtx({ routines: [counted('Dag')], events: [at('08')] });
  await tools.mark_routine.run({ routine: 'Wandelen', amount: 2 }, day.ctx);
  assert.deepEqual(day.writes.map((w) => w.method), ['POST', 'DELETE']);
  assert.equal(day.writes[0].body.properties.Aantal.number, 2);
  const later = fakeCtx({ routines: [counted('Dag')], events: [at('12')] });
  await tools.mark_routine.run({ routine: 'Wandelen' }, later.ctx);
  assert.deepEqual(later.writes.map((w) => w.method), ['POST']);
});

test('plan_routine is marked as able to delete: with `remove` it takes the event out of the calendar', () => {
  const tool = routineTools({ ToolError: Error }).find((t) => t.name === 'plan_routine');
  assert.equal(tool.annotations.destructiveHint, true);
});

test('mark_routine: what Health Connect ticked off is not taken back or skipped', async () => {
  const log = {
    id: 'log-1',
    created_time: '2026-12-14T06:00:00.000Z',
    properties: { Naam: title('Wandelen'), Routine: { relation: [{ id: 'aaaa-1111' }] }, Moment: { date: { start: '2026-12-14' } }, Status: { select: { name: 'Gedaan' } }, Aantal: { number: 1 }, 'Health Connect': text('session-1') },
  };
  const daily = fakeCtx({ routines: [walk], logs: [log] });
  await assert.rejects(tools.mark_routine.run({ routine: 'Wandelen', state: 'open' }, daily.ctx), /Health Connect/);
  const counted = { ...walk, properties: { ...walk.properties, Herhalen: { select: { name: 'X keer per periode' } }, Aantal: { number: 3 }, Periode: { select: { name: 'Dag' } } } };
  const count = fakeCtx({ routines: [counted], logs: [log] });
  await assert.rejects(tools.mark_routine.run({ routine: 'Wandelen', state: 'open' }, count.ctx), /Health Connect/);
  assert.equal(daily.writes.length + count.writes.length, 0);
  // One more on top of it is the person's own, as in the apps.
  await tools.mark_routine.run({ routine: 'Wandelen' }, count.ctx);
  assert.equal(count.writes[0].body.properties.Aantal.number, 2);
  // And only that one can go again; a page of the person's own goes before it.
  const two = fakeCtx({ routines: [counted], logs: [{ ...log, properties: { ...log.properties, Aantal: { number: 2 } } }] });
  await tools.mark_routine.run({ routine: 'Wandelen', state: 'open' }, two.ctx);
  assert.equal(two.writes[0].body.properties.Aantal.number, 1);
  const own = { ...log, id: 'log-2', properties: { ...log.properties, 'Health Connect': text(''), Moment: { date: { start: '2026-12-14T08:00:00+01:00' } } } };
  const both = fakeCtx({ routines: [counted], logs: [log, own] });
  await tools.mark_routine.run({ routine: 'Wandelen', state: 'open' }, both.ctx);
  assert.match(both.writes[0].url, /log-2$/);
});
