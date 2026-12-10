import { test } from 'node:test';
import assert from 'node:assert/strict';
import { describeScreen, keyEvent, parseKey } from './desktop-lib.mjs';

test('describeScreen lists elements with where to click and their state', () => {
  const text = describeScreen({
    width: 1280,
    height: 800,
    scrollWidth: 1280,
    focused: '',
    errors: [],
    items: [
      { tag: 'button', role: '', type: '', label: 'Vandaag', text: 'Vandaag', title: '', value: '', options: [], checked: '', disabled: false, covered: false, x: 50, y: 70, w: 80, h: 32 },
      { tag: 'select', role: '', type: '', label: '', text: 'Week', title: '', value: 'Week', options: ['Dag', 'Week'], checked: '', disabled: false, covered: true, x: 840, y: 77, w: 90, h: 30 },
      { tag: 'button', role: '', type: '', label: 'Sluiten', text: '', title: '', value: '', options: [], checked: '', disabled: true, covered: false, x: 5, y: 5, w: 16, h: 16 },
    ],
  });
  assert.match(text, /button "Vandaag" @ 50,70$/m);
  assert.match(text, /select "Week" @ 840,77 \(options=\[Dag \| Week\], COVERED by something else\)/);
  assert.match(text, /button "Sluiten" @ 5,5 \(disabled, small 16x16\)/);
  assert.doesNotMatch(text, /LAYOUT/);
});

test('describeScreen warns about a page wider than the window and page errors', () => {
  const text = describeScreen({ width: 420, height: 760, scrollWidth: 600, focused: 'input', errors: ['error: boom'], items: [] });
  assert.match(text, /LAYOUT: the page is 600px wide/);
  assert.match(text, /focus on: input/);
  assert.match(text, /ERRORS in the page[\s\S]*error: boom/);
});

test('describeScreen leaves out what is behind an open dialog', () => {
  const base = { tag: 'button', role: '', type: '', text: '', title: '', value: '', options: [], checked: '', disabled: false, x: 1, y: 1, w: 40, h: 40 };
  const text = describeScreen({
    width: 800, height: 600, scrollWidth: 800, focused: '', errors: [],
    items: [
      { ...base, label: 'Vandaag', covered: true },
      { ...base, tag: 'div', role: 'dialog', label: 'Nieuw', covered: false },
      { ...base, label: 'Opslaan', covered: false },
    ],
  });
  assert.doesNotMatch(text, /Vandaag/);
  assert.match(text, /dialog "Nieuw"/);
  assert.match(text, /button "Opslaan"/);
  assert.match(text, /\(1 more elements are behind the open dialog\)/);
});

test('parseKey reads named keys, letters and modifiers', () => {
  assert.deepEqual(parseKey('Enter'), { key: 'Enter', code: 'Enter', keyCode: 13, text: '\r', modifiers: 0 });
  assert.equal(parseKey('Escape').keyCode, 27);
  const ctrlK = parseKey('ctrl+k');
  assert.equal(ctrlK.code, 'KeyK');
  assert.equal(ctrlK.modifiers, 2);
  assert.equal(ctrlK.text, '');
  assert.equal(parseKey('shift+Tab').modifiers, 8);
  assert.equal(parseKey('?').text, '?');
  assert.equal(parseKey('F2').keyCode, 113);
});

test('keyEvent sends text only when the key types something', () => {
  assert.equal(keyEvent(parseKey('a'), 'keyDown').type, 'keyDown');
  assert.equal(keyEvent(parseKey('a'), 'keyDown').text, 'a');
  assert.equal(keyEvent(parseKey('ArrowLeft'), 'keyDown').type, 'rawKeyDown');
  assert.equal(keyEvent(parseKey('ctrl+k'), 'keyUp').type, 'keyUp');
  assert.equal(keyEvent(parseKey('ctrl+k'), 'keyUp').text, undefined);
});
