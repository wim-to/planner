import { test } from 'node:test';
import assert from 'node:assert/strict';
import { calendarsShown, connectedServices, notifyParts, notesNames, projectNames, routineCategories, slotCalendarNames } from './settingsOverview.js';

test('connectedServices: the services with an account that works, in the order of the page', () => {
  assert.deepEqual(connectedServices({ notion: { connected: true }, google: { connected: true }, clickup: { connected: false } }), ['google', 'notion']);
  assert.deepEqual(connectedServices({ google: { connected: false }, list: { toggl: [{ acct: '1' }], clickup: [{ acct: '2', expired: true }] } }), ['toggl']);
  assert.deepEqual(connectedServices(null), []);
});

test('calendarsShown: a calendar without a choice yet is shown', () => {
  const calendars = [{ id: 'a' }, { id: 'b' }, { id: 'c' }];
  assert.deepEqual(calendarsShown(calendars, { a: { on: false }, b: { on: true } }), { shown: 2, all: 3 });
  assert.deepEqual(calendarsShown([], {}), { shown: 0, all: 0 });
  assert.deepEqual(calendarsShown(calendars, null), { shown: 3, all: 3 });
});

test('projectNames: the first three names and how many more', () => {
  const projects = ['Alfa', ' Beta ', '', 'Gamma', 'Delta', 'Epsilon'].map((name) => ({ name }));
  assert.deepEqual(projectNames(projects), { names: ['Alfa', 'Beta', 'Gamma'], more: 2 });
  assert.deepEqual(projectNames(projects.slice(0, 2)), { names: ['Alfa', 'Beta'], more: 0 });
  assert.deepEqual(projectNames(undefined), { names: [], more: 0 });
});

test('notifyParts: what is on, and everything is on until it is turned off', () => {
  assert.deepEqual(notifyParts(undefined), ['events', 'planning', 'deadline']);
  assert.deepEqual(notifyParts({ events: false, taskDeadline: false }), ['planning']);
  assert.deepEqual(notifyParts({ events: false, taskPlanning: false, taskDeadline: false }), []);
});

test('notifyParts: routines once they are set up; routineCategories: by name, none last', () => {
  assert.deepEqual(notifyParts({ events: false, taskPlanning: false, taskDeadline: false }, true), ['routines']);
  assert.deepEqual(notifyParts({ events: false, taskPlanning: false, taskDeadline: false, routines: false }, true), []);
  assert.deepEqual(notifyParts({ events: false, taskPlanning: false, taskDeadline: false }), []);
  assert.deepEqual(routineCategories([{ category: 'planten' }, {}, { category: 'Medicatie' }, { category: 'planten' }]), ['Medicatie', 'planten', '']);
  assert.deepEqual(routineCategories([{ category: 'planten' }, {}, { category: 'Medicatie' }], { routineCatOrder: ['planten'] }), ['planten', 'Medicatie', '']);
});

test('slotCalendarNames: each slot calendar once, by name, in project order', () => {
  const calendars = [{ id: 'a', name: 'Werk' }, { id: 'b', name: 'Thuis' }];
  const projects = [{ slotCal: 'b' }, { slotCal: null }, { slotCal: 'a' }, { slotCal: 'b' }, { slotCal: 'gone' }];
  assert.deepEqual(slotCalendarNames(projects, calendars), ['Thuis', 'Werk', 'gone']);
  assert.deepEqual(slotCalendarNames([], calendars), []);
});

test('notesNames: each meeting notes database once, by name, in project order', () => {
  const projects = [{ notes: { db: 'a', dbTitle: 'Verslagen' } }, {}, { notes: { db: 'b' } }, { notes: { db: 'a', dbTitle: 'Verslagen' } }];
  assert.deepEqual(notesNames(projects), ['Verslagen', 'b']);
});
