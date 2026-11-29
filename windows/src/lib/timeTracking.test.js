import { test } from 'node:test';
import assert from 'node:assert/strict';
import { deleteConfirmKeys, startAt, stopAt, detectTimeConfig, editProperties, timeFieldOptions, withStatus, entryFromPage, pickOpdracht, roundEntry, startProperties, stopBlocker, stopProperties, totalsByDay } from './timeTracking.js';

process.env.TZ = 'Europe/Brussels';
const at = (h, m) => new Date(2026, 10, 28, h, m);
const hm = (d) => `${d.getHours()}:${String(d.getMinutes()).padStart(2, '0')}`;

test('rounding: start and end to the nearest step, at least one step', () => {
  let r = roundEntry(at(9, 7), at(10, 38), 15);
  assert.deepEqual([hm(r.start), hm(r.end)], ['9:00', '10:45']);
  r = roundEntry(at(9, 0), at(9, 3), 15);
  assert.deepEqual([hm(r.start), hm(r.end)], ['9:00', '9:15']);
  r = roundEntry(at(9, 7), at(9, 41), 0);
  assert.deepEqual([hm(r.start), hm(r.end)], ['9:07', '9:41']);
});

const schema = {
  title: 'Tijdregistratie',
  props: [
    { name: 'Naam', type: 'title' },
    { name: 'Aangemaakt', type: 'created_time' },
    { name: 'Datum', type: 'date' },
    { name: 'Status', type: 'status', options: [{ name: 'Lopend' }, { name: 'Gestopt' }] },
    { name: 'Taak', type: 'relation' },
    { name: 'Opdracht', type: 'relation' },
  ],
};

test('the time-tracking fields are detected from the schema', () => {
  assert.deepEqual(detectTimeConfig(schema), { title: 'Naam', date: 'Datum', status: 'Status', running: 'Lopend', done: 'Gestopt', taskRelation: 'Taak', opdracht: 'Opdracht' });
  assert.equal(detectTimeConfig({ title: 'x', props: [{ name: 'x', type: 'title' }] }), null);
});

const cfg = { ...detectTimeConfig(schema), roundingMinutes: 15, descriptionRequired: true };

test('start and stop write the same properties as Time Tracker', () => {
  const start = startProperties(cfg, 'status', { description: 'Offerte', start: at(9, 7), taskPageId: 't1' });
  assert.deepEqual(start.Datum, { date: { start: '2026-11-28T09:07:00+01:00' } });
  assert.deepEqual(start.Status, { status: { name: 'Lopend' } });
  assert.deepEqual(start.Taak, { relation: [{ id: 't1' }] });
  assert.equal(start.Opdracht, undefined);
  const stop = stopProperties(cfg, 'select', { start: at(9, 7), end: at(9, 50), opdrachtId: 'o1' });
  assert.deepEqual(stop.Datum, { date: { start: '2026-11-28T09:00:00+01:00', end: '2026-11-28T09:45:00+01:00' } });
  assert.deepEqual(stop.Status, { select: { name: 'Gestopt' } });
  assert.deepEqual(stop.Opdracht, { relation: [{ id: 'o1' }] });
});

test('stop needs a description and an opdracht when the project asks for them', () => {
  assert.equal(stopBlocker(cfg, { description: ' ', opdrachtId: 'o' }), 'description');
  assert.equal(stopBlocker(cfg, { description: 'x' }), 'opdracht');
  assert.equal(stopBlocker(cfg, { description: 'x', opdrachtId: 'o' }), null);
});

test('a running page made by any app is read as running', () => {
  const page = { id: 'p', url: 'u', properties: { Naam: { title: [{ plain_text: 'Mail' }] }, Datum: { date: { start: '2026-11-28T08:00:00+01:00' } }, Status: { status: { name: 'Lopend' } }, Taak: { relation: [{ id: 't' }] } } };
  const e = entryFromPage(page, cfg, 'proj');
  assert.equal(e.running, true);
  assert.equal(e.description, 'Mail');
  assert.deepEqual(e.taskIds, ['t']);
});

test('opdracht: the only option, else the remembered one, else ask', () => {
  assert.equal(pickOpdracht([{ id: 'a' }], null), 'a');
  assert.equal(pickOpdracht([{ id: 'a' }, { id: 'b' }], 'b'), 'b');
  assert.equal(pickOpdracht([{ id: 'a' }, { id: 'b' }], 'gone'), null);
});

test('day totals count running entries until now', () => {
  const totals = totalsByDay([{ start: at(9, 0), end: at(10, 0) }, { start: at(11, 0), running: true }], at(11, 30), (d) => d.getDate());
  assert.deepEqual(totals, { 28: 90 });
});

test('editing an entry: a running one keeps its open range, a stopped one gets both ends', () => {
  const running = editProperties(cfg, { description: 'Offerte', start: at(9, 7), opdrachtId: 'o1' });
  assert.deepEqual(running.Datum, { date: { start: '2026-11-28T09:07:00+01:00' } });
  assert.deepEqual(running.Opdracht, { relation: [{ id: 'o1' }] });
  assert.equal(running.Status, undefined);
  const stopped = editProperties(cfg, { description: 'Offerte', start: at(9, 7), end: at(10, 38) });
  assert.deepEqual(stopped.Datum, { date: { start: '2026-11-28T09:07:00+01:00', end: '2026-11-28T10:38:00+01:00' } });
  assert.equal(stopped.Opdracht, undefined);
  assert.deepEqual(editProperties(cfg, { description: '', start: at(9, 0), opdrachtId: null }).Opdracht, { relation: [] });
});

test('time-tracking fields can be changed in the settings: the options come from the schema', () => {
  const o = timeFieldOptions(schema);
  assert.deepEqual(o.date, ['Datum']);
  assert.deepEqual(o.status, ['Status']);
  assert.deepEqual(o.statusOptions.Status, ['Lopend', 'Gestopt']);
  assert.deepEqual(o.relation, ['Taak', 'Opdracht']);
  const two = { ...schema, props: [...schema.props, { name: 'Fase', type: 'select', options: [{ name: 'Bezig' }, { name: 'Klaar' }] }] };
  const next = withStatus(cfg, two, 'Fase');
  assert.deepEqual([next.status, next.running, next.done], ['Fase', 'Bezig', 'Klaar']);
  assert.equal(next.date, 'Datum');
});

test('deleting a running timer asks to discard it; a past entry to delete it', () => {
  assert.equal(deleteConfirmKeys({ running: true }).action, 'timer.discard');
  assert.equal(deleteConfirmKeys({ running: false }).title, 'time.deleteTitle');
});

test('a typed start time is the latest such moment not after now', () => {
  const now = new Date(2026, 10, 28, 10, 30);
  assert.equal(startAt('', now), now);
  assert.deepEqual(startAt('09:15', now), new Date(2026, 10, 28, 9, 15));
  assert.deepEqual(startAt('23:00', now), new Date(2026, 10, 27, 23, 0));
});

test('a chosen stop time is the first such moment after the start', () => {
  const start = new Date(2026, 10, 28, 22, 0);
  const now = new Date(2026, 10, 29, 9, 0);
  assert.equal(stopAt(start, '', now), now);
  assert.deepEqual(stopAt(start, '23:30', now), new Date(2026, 10, 28, 23, 30));
  assert.deepEqual(stopAt(start, '01:00', now), new Date(2026, 10, 29, 1, 0));
});
