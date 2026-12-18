import { test } from 'node:test';
import assert from 'node:assert/strict';
import { countOn, deviceMutedTaskKeys, deviceNotifyOf, effectiveNotify, listOn, normalizeDeviceNotify, seedDeviceNotify, withListOn } from './deviceNotify.js';

const projects = [
  { id: 'p1', name: 'Werk', sources: [{ type: 'notion', db: 'a', title: 'Taken' }, { type: 'clickup', level: 'list', id: 'b', title: 'Sprint', notify: false }] },
  { id: 'p2', name: 'Thuis', notify: false, sources: [] },
];

test('a device without its own choice starts from the synced switches', () => {
  const settings = { projects, cal: { c1: { on: true }, c2: { on: true, notify: false } }, notify: { events: false, taskDeadline: false, routinesMuted: ['Medicatie'], longRunningHours: 0 } };
  const d = seedDeviceNotify(settings);
  assert.equal(d.events, false);
  assert.equal(d.birthdays, true);
  assert.equal(d.tasks, true);
  assert.equal(d.taskPlanning, true);
  assert.equal(d.taskDeadline, false);
  assert.equal(d.longRunning, false);
  assert.deepEqual(d.offCals, ['c2']);
  assert.deepEqual(d.offProjects, ['p2']);
  assert.deepEqual(d.offSources, ['clickup:list:b']);
  assert.deepEqual(d.offCats, ['Medicatie']);
  // Null on the device = the seed; once set, the device's own choice, whatever the synced document says.
  assert.deepEqual(deviceNotifyOf(null, settings), d);
  assert.equal(deviceNotifyOf({ events: true }, settings).events, true);
  assert.deepEqual(deviceNotifyOf({ events: true }, settings).offCals, []);
});

test('normalize: everything on until switched off, lists without doubles or junk', () => {
  const d = normalizeDeviceNotify({ routines: false, offCals: ['a', 'a', 3, null, 'b'] });
  assert.equal(d.routines, false);
  assert.equal(d.events, true);
  assert.equal(d.longRunning, true);
  assert.deepEqual(d.offCals, ['a', 'b']);
  assert.deepEqual(normalizeDeviceNotify(null).offSources, []);
});

test('effective: the synced times with this device’s switches; main switches cover their kinds', () => {
  const settings = { notify: { lead: 30, longRunningHours: 4 } };
  const on = effectiveNotify(settings, normalizeDeviceNotify({}));
  assert.equal(on.lead, 30);
  assert.equal(on.longRunningHours, 4);
  assert.equal(on.birthdays, true);
  const off = effectiveNotify(settings, normalizeDeviceNotify({ events: false, tasks: false, longRunning: false, offCats: ['Medicatie'] }));
  assert.equal(off.events, false);
  assert.equal(off.birthdays, false);
  assert.equal(off.taskPlanning, false);
  assert.equal(off.taskDeadline, false);
  assert.equal(off.longRunningHours, 0);
  assert.deepEqual(off.routinesMuted, ['Medicatie']);
  // The old "Uit" (0 hours) in the synced document: switched on here, the default 8 hours.
  assert.equal(effectiveNotify({ notify: { longRunningHours: 0 } }, normalizeDeviceNotify({})).longRunningHours, 8);
});

test('list switches: per calendar, project, task source and routine category', () => {
  let d = normalizeDeviceNotify({});
  assert.equal(listOn(d, 'cal', 'c1'), true);
  d = withListOn(d, 'cal', 'c1', false);
  d = withListOn(d, 'cal', 'c1', false);
  assert.deepEqual(d.offCals, ['c1']);
  assert.equal(listOn(d, 'cal', 'c1'), false);
  assert.equal(countOn(d, 'cal', ['c1', 'c2', 'c3']), 2);
  d = withListOn(d, 'cal', 'c1', true);
  assert.deepEqual(d.offCals, []);
  d = withListOn(d, 'cat', '', false);
  assert.equal(listOn(d, 'cat', ''), false);
});

test('a task source off on this device mutes its tasks', () => {
  const d = normalizeDeviceNotify({ offSources: ['clickup:list:b'] });
  const tasks = { 'p1#0': { list: [{ key: 'k1' }] }, 'p1#1': { list: [{ key: 'k2' }, { key: 'k3' }] } };
  assert.deepEqual([...deviceMutedTaskKeys(projects, tasks, d)], ['k2', 'k3']);
  assert.equal(deviceMutedTaskKeys(projects, {}, d).size, 0);
  assert.equal(deviceMutedTaskKeys(projects, tasks, normalizeDeviceNotify({})).size, 0);
});
