import test from 'node:test';
import assert from 'node:assert/strict';
import { canStyle, eventColor, hasChanges, newStyleFields, onlyStyle, ownColor, styleFields, styleOf } from './eventStyle.js';
import { nearestEventColor } from './planning.js';

const colors = { p1: '#039BE5', p2: '#D50000' };
const colorOf = (id) => colors[id] || null;

test('styleOf reads the project and the colour Planner wrote', () => {
  assert.deepEqual(styleOf({ extendedProperties: { private: { plannerProject: 'p1', plannerAutoColor: '7' } } }), { projectId: 'p1', autoColor: '7' });
  assert.deepEqual(styleOf({}), { projectId: null, autoColor: null });
  assert.deepEqual(styleOf({ extendedProperties: { private: { plannerProject: '' } } }), { projectId: null, autoColor: null });
});

test('own colour beats the project colour, which beats the calendar colour', () => {
  assert.equal(eventColor({ colorId: '11' }, '#039BE5', '#000000'), '#D50000');
  assert.equal(eventColor({ colorId: '7', autoColor: '7' }, '#0288D1', '#000000'), '#0288D1');
  assert.equal(eventColor({ colorId: null }, '#0288D1', '#000000'), '#0288D1');
  assert.equal(eventColor({ colorId: null }, null, '#123456'), '#123456');
  assert.equal(eventColor({ colorId: '5' }, null, '#123456'), '#F6BF26');
});

test('a colour picked in Google Calendar counts as the event\'s own', () => {
  assert.equal(ownColor({ colorId: '3', autoColor: '7' }), '3');
  assert.equal(ownColor({ colorId: '7', autoColor: '7' }), null);
  assert.equal(ownColor({ colorId: null }), null);
});

test('linking a project writes it and the nearest Google colour', () => {
  const body = styleFields({ colorId: null, projectId: null, autoColor: null }, { projectId: 'p1', color: null }, colorOf);
  const near = nearestEventColor('#039BE5');
  assert.deepEqual(body, { colorId: near, extendedProperties: { private: { plannerProject: 'p1', plannerAutoColor: near } } });
});

test('an own colour on a project event clears the automatic one', () => {
  const near = nearestEventColor('#039BE5');
  const body = styleFields({ colorId: near, projectId: 'p1', autoColor: near }, { projectId: 'p1', color: '4' }, colorOf);
  assert.deepEqual(body, { colorId: '4', extendedProperties: { private: { plannerAutoColor: '' } } });
});

test('unlinking clears the project and its colour, but keeps an own colour', () => {
  const near = nearestEventColor('#039BE5');
  assert.deepEqual(styleFields({ colorId: near, projectId: 'p1', autoColor: near }, { projectId: null, color: null }, colorOf), {
    colorId: null,
    extendedProperties: { private: { plannerProject: '', plannerAutoColor: '' } },
  });
  assert.deepEqual(styleFields({ colorId: '4', projectId: 'p1', autoColor: null }, { projectId: null, color: '4' }, colorOf), {
    extendedProperties: { private: { plannerProject: '' } },
  });
});

test('nothing changed writes nothing', () => {
  const near = nearestEventColor('#039BE5');
  assert.deepEqual(styleFields({ colorId: near, projectId: 'p1', autoColor: near }, { projectId: 'p1', color: null }, colorOf), {});
  assert.deepEqual(styleFields({ colorId: '9' }, { projectId: null, color: '9' }, colorOf), {});
});

test('a project whose colour changed gets the new nearest colour on save', () => {
  const body = styleFields({ colorId: '7', projectId: 'p2', autoColor: '7' }, { projectId: 'p2', color: null }, colorOf);
  assert.deepEqual(body, { colorId: '11', extendedProperties: { private: { plannerAutoColor: '11' } } });
});

test('a new event only gets the fields it has', () => {
  assert.deepEqual(newStyleFields({ projectId: null, color: null }, colorOf), {});
  assert.deepEqual(newStyleFields({ projectId: null, color: '2' }, colorOf), { colorId: '2' });
  const near = nearestEventColor('#D50000');
  assert.deepEqual(newStyleFields({ projectId: 'p2', color: null }, colorOf), { colorId: near, extendedProperties: { private: { plannerProject: 'p2', plannerAutoColor: near } } });
});

test('the project and colour can be set on any event in a writable calendar, invitations too, never on a slot', () => {
  assert.equal(canStyle({ writable: true, isSlot: false }), true);
  assert.equal(canStyle({ writable: false, isSlot: false }), false);
  assert.equal(canStyle({ writable: true, isSlot: true }), false);
});

test('onlyStyle: a change of the project or colour alone, the unchanged calendar not counting', () => {
  const ev = { calId: 'c' };
  const style = { projectId: 'p1', color: null };
  assert.equal(onlyStyle(ev, { calId: 'c', style }), true);
  assert.equal(onlyStyle(ev, { style, noUndo: true }), true);
  assert.equal(onlyStyle(ev, { calId: 'other', style }), false);
  assert.equal(onlyStyle(ev, { calId: 'c', style, title: 'New' }), false);
  assert.equal(onlyStyle(ev, { calId: 'c', start: new Date(), end: new Date(), allDay: false }), false);
  assert.equal(onlyStyle(ev, { calId: 'c' }), false);
});

test('hasChanges: nothing to save when only the same calendar and guests are passed', () => {
  const ev = { calId: 'c', rawAttendees: [{ email: 'a@x.be' }, { email: 'me@x.be', self: true }] };
  assert.equal(hasChanges(ev, { calId: 'c' }), false);
  assert.equal(hasChanges(ev, { calId: 'c', guests: [{ email: 'A@x.be' }] }), false);
  assert.equal(hasChanges(ev, { calId: 'c', noUndo: true }), false);
  assert.equal(hasChanges(ev, { calId: 'other' }), true);
  assert.equal(hasChanges(ev, { calId: 'c', guests: [{ email: 'a@x.be' }, { email: 'b@x.be' }] }), true);
  assert.equal(hasChanges(ev, { calId: 'c', title: 'New' }), true);
  assert.equal(hasChanges(ev, { calId: 'c', style: { projectId: null, color: '5' } }), true);
});

test('onlyStyle: reminders are your own too, so the guests are not told', () => {
  const ev = { calId: 'c' };
  assert.equal(onlyStyle(ev, { calId: 'c', reminders: [10] }), true);
  assert.equal(onlyStyle(ev, { calId: 'c', reminders: null, style: { projectId: null, color: null } }), true);
  assert.equal(onlyStyle(ev, { calId: 'c', reminders: [10], title: 'New' }), false);
});
