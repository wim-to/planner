import test from 'node:test';
import assert from 'node:assert/strict';
import { isoIn, logPropsIn, offsetOn, routineTools, wallNow, zonedMoment } from './mcproutines.js';
import { VOCABS } from '../../windows/src/lib/routineNames.js';
import { momentMinutes, routineProject } from '../../windows/src/lib/routines.js';

class ToolError extends Error {}
const tools = Object.fromEntries(routineTools({ ToolError }).map((t) => [t.name, t]));

test('wall time and offsets in the person\'s time zone', () => {
  const w = wallNow(Date.UTC(2026, 11, 14, 23, 30), 'Europe/Brussels');
  assert.equal(`${w.getDate()} ${w.getHours()}:${w.getMinutes()}`, '15 0:30');
  assert.equal(offsetOn('2026-12-14', 'Europe/Brussels'), '+01:00');
  assert.equal(offsetOn('2026-07-14', 'Europe/Brussels'), '+02:00');
});

/** The Dutch name of the routines' Project column (the shared names table). */
const PROJECT_COL = VOCABS.nl.props.project;
const PROJECTS = [
  { id: 'p1', name: 'Werk', routineMinutes: 25 },
  { id: 'r-gezondheid', name: 'Gezondheid', routineMinutes: 20 },
];

/** A context with a fake Notion: the routines db (Dutch names), its log and what was written. */
function fakeCtx({ routines, logs = [], projects = PROJECTS }) {
  const writes = [];
  const prop = (names) => Object.fromEntries(names.map((n) => [n, {}]));
  const ctx = {
    now: Date.UTC(2026, 11, 14, 7, 20), // 08:20 in Brussels, a Monday
    settings: async () => ({ routines: { acct: '0', db: 'DB', log: 'LOG' }, weekStart: 1, projects }),
    serviceToken: async () => 'tok',
    timeZone: async () => 'Europe/Brussels',
    async call(service, url, init = {}) {
      if (service !== 'notion') throw new Error(`no calls to ${service}`);
      if (url.endsWith('databases/DB')) return { properties: prop(['Naam', 'Icoon', 'Tijden', 'Herhalen', 'Dagen', 'Om de', 'Vanaf', 'Aantal', 'Periode', 'Voorraad', 'Eenheid', 'Per keer', 'Verpakking', 'Waarschuwen bij', 'Waarschuwen dagen', PROJECT_COL]) };
      if (url.endsWith('databases/LOG')) return { properties: prop(['Naam', 'Routine', 'Moment', 'Status', 'Aantal']) };
      if (url.endsWith('databases/DB/query')) return { results: routines, has_more: false };
      if (url.endsWith('databases/LOG/query')) return { results: logs, has_more: false };
      writes.push({ url, method: init.method, body: init.body });
      return { id: 'new-page' };
    },
  };
  return { ctx, writes };
}

/** A log page in the Dutch log database. */
const logPage = (id, start, { end = null, status = 'Ingepland', routine = 'aaaa-1111', count = 1 } = {}) => ({
  id,
  properties: { Routine: { relation: [{ id: routine }] }, Moment: { date: { start, end } }, Status: { select: { name: status } }, Aantal: { number: count } },
});
const title = (t) => ({ title: [{ plain_text: t }] });
const text = (t) => ({ rich_text: [{ plain_text: t }] });
const pills = {
  id: 'aaaa-1111',
  properties: { Naam: title('Sertraline'), Tijden: text('08:00, 20:00'), Herhalen: { select: { name: 'Elke dag' } }, Voorraad: { number: 10 }, Eenheid: text('pil(len)'), 'Per keer': { number: 1.5 }, Verpakking: { number: 100 } },
};

const inHealth = (page) => ({ ...page, properties: { ...page.properties, [PROJECT_COL]: { select: { name: 'Gezondheid' } } } });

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


test('plan_routine: a new Ingepland log page with start and end in the person\'s zone, no event', async () => {
  const f = fakeCtx({ routines: [inHealth(pills)] });
  const out = await tools.plan_routine.run({ routine: 'Sertraline', date: '2026-12-16', time: '21:00' }, f.ctx);
  assert.equal(f.writes.length, 1);
  assert.equal(f.writes[0].url, 'https://api.notion.com/v1/pages');
  const props = f.writes[0].body.properties;
  assert.equal(f.writes[0].body.parent.database_id, 'LOG');
  assert.equal(props.Status.select.name, 'Ingepland');
  assert.deepEqual(props.Routine, { relation: [{ id: 'aaaa-1111' }] });
  // Its project's routineMinutes (20).
  assert.deepEqual(props.Moment.date, { start: '2026-12-16T21:00:00+01:00', end: '2026-12-16T21:20:00+01:00' });
  assert.deepEqual([out.entry_id, out.minutes, out.start, out.end], ['new-page', 20, '2026-12-16T21:00:00+01:00', '2026-12-16T21:20:00+01:00']);
  const day = await tools.plan_routine.run({ routine: 'Sertraline', date: '2026-12-16' }, f.ctx);
  assert.deepEqual(f.writes[1].body.properties.Moment.date, { start: '2026-12-16' });
  assert.deepEqual([day.time, day.minutes, day.end], [null, null, null]);
  await assert.rejects(tools.plan_routine.run({ routine: 'Nope', date: '2026-12-16' }, f.ctx), ToolError);
});

test('plan_routine remove archives the Ingepland page', async () => {
  const f = fakeCtx({ routines: [walk], logs: [logPage('pl1', '2026-12-14T12:00:00+01:00', { end: '2026-12-14T12:20:00+01:00' })] });
  const out = await tools.plan_routine.run({ routine: 'Wandelen', date: '2026-12-14', time: '12:00', remove: true }, f.ctx);
  assert.deepEqual([out.removed, out.entry_id], [true, 'pl1']);
  assert.deepEqual(f.writes, [{ url: 'https://api.notion.com/v1/pages/pl1', method: 'PATCH', body: { archived: true } }]);
  await assert.rejects(tools.plan_routine.run({ routine: 'Wandelen', date: '2026-12-15', remove: true }, f.ctx), ToolError);
});

test('list_routines: each routine says its project, filter by project name or id', async () => {
  const other = { ...inHealth(pills), id: 'bbbb-2222', properties: { ...pills.properties, Naam: title('Mails'), [PROJECT_COL]: { select: { name: 'werk' } } } };
  const { ctx } = fakeCtx({ routines: [inHealth(pills), other] });
  const all = await tools.list_routines.run({}, ctx);
  assert.deepEqual(all.routines.map((r) => [r.name, r.project]), [['Mails', 'Werk'], ['Sertraline', 'Gezondheid']], 'in project order');
  assert.deepEqual((await tools.list_routines.run({ project: 'gezondheid' }, ctx)).routines.map((r) => r.name), ['Sertraline']);
  assert.deepEqual((await tools.list_routines.run({ project: 'p1' }, ctx)).routines.map((r) => r.name), ['Mails']);
  await assert.rejects(tools.list_routines.run({ project: 'Nergens' }, ctx), ToolError);
  // Before the one-time move the column is still Categorie (in any language).
  const legacy = { ...pills, properties: { ...pills.properties, Categorie: { select: { name: 'Gezondheid' } } } };
  const old = fakeCtx({ routines: [legacy] });
  assert.equal((await tools.list_routines.run({}, old.ctx)).routines[0].project, 'Gezondheid');
});

const walk = { id: 'aaaa-1111', properties: { Naam: title('Wandelen'), Herhalen: { select: { name: 'Elke dag' } } } };
const sport = { id: 'cccc-3333', properties: { Naam: title('Sporten'), Herhalen: { select: { name: 'X keer per periode' } }, Aantal: { number: 3 }, Periode: { select: { name: 'Week' } } } };

test('mark_routine done uses up the period\'s plan: its Ingepland page becomes Gedaan, dated now', async () => {
  const f = fakeCtx({ routines: [walk], logs: [logPage('pl1', '2026-12-14T12:00:00+01:00', { end: '2026-12-14T12:20:00+01:00' })] });
  const r = (await tools.list_routines.run({}, f.ctx)).routines[0];
  assert.deepEqual(r.today.map((m) => [m.time, m.state]), [[null, 'planned']]);
  assert.equal(r.planned_now, true);
  const out = await tools.mark_routine.run({ routine: 'Wandelen' }, f.ctx);
  assert.equal(f.writes.length, 1, 'no new page');
  assert.equal(f.writes[0].url, 'https://api.notion.com/v1/pages/pl1');
  assert.equal(f.writes[0].body.properties.Status.select.name, 'Gedaan');
  assert.deepEqual(f.writes[0].body.properties.Moment.date, { start: '2026-12-14T08:20:00+01:00' });
  assert.deepEqual(out.routine.today.map((m) => m.state), ['done']);

  // A counted routine: a plan later in the week is used up too; without one a page is made.
  const week = fakeCtx({ routines: [sport], logs: [logPage('pl2', '2026-12-16T18:00:00+01:00', { routine: 'cccc-3333' })] });
  const plus = await tools.mark_routine.run({ routine: 'Sporten' }, week.ctx);
  assert.equal(week.writes[0].url, 'https://api.notion.com/v1/pages/pl2');
  assert.equal(plus.routine.progress.done, 1);
  const none = fakeCtx({ routines: [sport] });
  await tools.mark_routine.run({ routine: 'Sporten' }, none.ctx);
  assert.equal(none.writes[0].url, 'https://api.notion.com/v1/pages');
  assert.equal(none.writes[0].body.properties.Status.select.name, 'Gedaan');
});

test('mark_routine skipped on a planned moment turns its page into Overgeslagen', async () => {
  const f = fakeCtx({ routines: [pills], logs: [logPage('pl3', '2026-12-14T20:00:00+01:00', { end: '2026-12-14T20:15:00+01:00' })] });
  await tools.mark_routine.run({ routine: 'Sertraline', state: 'skipped', time: '20:00' }, f.ctx);
  assert.equal(f.writes[0].url, 'https://api.notion.com/v1/pages/pl3');
  assert.equal(f.writes[0].body.properties.Status.select.name, 'Overgeslagen');
  assert.ok(!f.writes.some((w) => w.body.properties && w.body.properties.Voorraad), 'a skip uses no supply');
});

test('helpers: a routine\'s project, the length of a moment, times in the person\'s zone', () => {
  assert.equal(routineProject({ project: ' gezondheid ' }, PROJECTS).id, 'r-gezondheid');
  assert.equal(routineProject({ project: 'Weg' }, PROJECTS), null);
  assert.equal(momentMinutes({ minutes: 10 }, PROJECTS[0]), 10);
  assert.equal(momentMinutes({}, PROJECTS[0]), 25);
  assert.equal(momentMinutes({}, null), 15);
  assert.equal(isoIn(zonedMoment('2026-07-01', '09:00', 'Europe/Brussels'), 'Europe/Brussels'), '2026-07-01T09:00:00+02:00');
  const v = VOCABS.nl;
  const r = { id: 'aaaa-1111', name: 'X' };
  // Summer time starts at night: the end has the new offset.
  assert.deepEqual(logPropsIn(r, { day: '2026-03-29', time: '01:30', state: 'planned', count: 1, minutes: 60 }, 'Europe/Brussels', v).Moment.date, { start: '2026-03-29T01:30:00+01:00', end: '2026-03-29T03:30:00+02:00' });
  assert.deepEqual(logPropsIn(r, { day: '2026-12-16', time: '23:30', state: 'planned', count: 1, minutes: 45 }, 'America/New_York', v).Moment.date, { start: '2026-12-16T23:30:00-05:00', end: '2026-12-17T00:15:00-05:00' });
  assert.deepEqual(logPropsIn(r, { day: '2026-12-16', time: '23:30', state: 'done', count: 1, minutes: null }, 'America/New_York', v).Moment.date, { start: '2026-12-16T23:30:00-05:00' });
});