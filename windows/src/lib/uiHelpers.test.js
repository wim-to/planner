import { test } from 'node:test';
import assert from 'node:assert/strict';
import { arrowsMoveCalendar, createdHasUndo, createdToastKey, isKeyboardClick, joinParts, radioStep, readableOn, tabWrap, keepEnter } from './uiHelpers.js';

test('a keyboard or assistive click has no detail, a pointer click does', () => {
  assert.equal(isKeyboardClick({ detail: 0 }), true);
  assert.equal(isKeyboardClick({}), true);
  assert.equal(isKeyboardClick({ detail: 1 }), false);
  assert.equal(isKeyboardClick({ detail: 2 }), false);
});

test('arrow keys walk a radio group and wrap around', () => {
  assert.equal(radioStep('ArrowRight', 0, 3), 1);
  assert.equal(radioStep('ArrowRight', 2, 3), 0);
  assert.equal(radioStep('ArrowLeft', 0, 3), 2);
  assert.equal(radioStep('ArrowDown', 1, 3), 2);
  assert.equal(radioStep('ArrowUp', 1, 3), 0);
  assert.equal(radioStep('Home', 2, 3), 0);
  assert.equal(radioStep('End', 0, 3), 2);
  assert.equal(radioStep('Enter', 0, 3), -1);
  assert.equal(radioStep('ArrowRight', 0, 0), -1);
});

test('arrows turn the calendar page only from the page or the calendar', () => {
  assert.equal(arrowsMoveCalendar({ isBody: true, tagName: 'BODY' }), true);
  assert.equal(arrowsMoveCalendar({ tagName: 'BUTTON', role: 'tab', inCalendar: false }), false);
  assert.equal(arrowsMoveCalendar({ tagName: 'BUTTON', role: '', inCalendar: false }), false);
  assert.equal(arrowsMoveCalendar({ tagName: 'BUTTON', role: '', inCalendar: true }), true);
  assert.equal(arrowsMoveCalendar({ tagName: 'BUTTON', role: 'radio', inCalendar: true }), false);
  assert.equal(arrowsMoveCalendar({ tagName: 'SELECT', inCalendar: true }), false);
  assert.equal(arrowsMoveCalendar({ tagName: 'DIV', role: 'separator', inCalendar: true }), false);
});

test('joinParts leaves out empty parts, so no stray separators', () => {
  assert.equal(joinParts(['Project', 'Notion']), 'Project · Notion');
  assert.equal(joinParts(['', 'Notion']), 'Notion');
  assert.equal(joinParts([null, undefined, '  ']), '');
  assert.equal(joinParts(['a', 'b'], ', '), 'a, b');
});

test('Tab wraps inside a modal layer', () => {
  const a = {};
  const b = {};
  const c = {};
  assert.equal(tabWrap([a, b, c], c, false), a);
  assert.equal(tabWrap([a, b, c], a, true), c);
  assert.equal(tabWrap([a, b, c], b, false), null);
  assert.equal(tabWrap([a, b, c], {}, false), a);
  assert.equal(tabWrap([], a, false), null);
});

test('the check mark on a swatch is black on light colours and white on dark ones', () => {
  assert.equal(readableOn('#F6BF26'), '#000000');
  assert.equal(readableOn('#ffffff'), '#000000');
  assert.equal(readableOn('#3F51B5'), '#ffffff');
  assert.equal(readableOn('#000000'), '#ffffff');
  assert.equal(readableOn('nonsense'), '#ffffff');
});

test('a new event, slot or timer entry is confirmed with its own toast; a task has its own', () => {
  assert.equal(createdToastKey('event'), 'new.createdEvent');
  assert.equal(createdToastKey('slot'), 'new.createdSlot');
  assert.equal(createdHasUndo('event'), true);
  assert.equal(createdHasUndo('slot'), true);
  assert.equal(createdToastKey('timer'), 'new.createdTimer');
  assert.equal(createdToastKey('task'), null);
});

test('keepEnter: Enter in a search field never sends the form around it', () => {
  let stopped = 0;
  let done = 0;
  const press = (key, more) => keepEnter({ key, preventDefault: () => (stopped += 1), ...more }, () => (done += 1));
  press('a');
  // Enter that picks a word in an input method is not the field's Enter.
  press('Enter', { nativeEvent: { isComposing: true } });
  assert.deepEqual([stopped, done], [0, 0]);
  press('Enter');
  assert.deepEqual([stopped, done], [1, 1]);
});
