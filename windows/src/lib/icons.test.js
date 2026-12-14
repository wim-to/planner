import assert from 'node:assert/strict';
import { test } from 'node:test';
import { ICON_GROUPS, ICON_KEYS, fold, groupIcons, iconName, isIcon, searchIcons, termLang, usedIcons } from './icons.js';

// The keys settings and Notion already hold: they must stay in the set (Android: IconSearchTest).
const KEPT = [
  'cake', 'flag', 'celebration', 'gift', 'school', 'beach', 'recycle', 'trash', 'sport', 'fitness', 'music', 'ticket',
  'star', 'heart', 'pets', 'people', 'health', 'money', 'food', 'leaf', 'tree', 'car', 'luggage', 'event',
  'pill', 'drop', 'run', 'bed', 'moon', 'plant', 'broom', 'book', 'save', 'repeat',
];

test('icons - the set is large, has 7 groups and keeps every older key', () => {
  assert.ok(ICON_KEYS.length >= 250);
  assert.equal(ICON_GROUPS.length, 7);
  for (const k of KEPT) assert.ok(isIcon(k), k);
  for (const g of ICON_GROUPS) assert.ok(groupIcons(g).length > 0, g);
  assert.equal(isIcon('nope'), false);
  assert.equal(isIcon(undefined), false);
});

test('icons - names in the app language, English when unknown', () => {
  assert.equal(iconName('pill', 'nl-BE'), 'Pil');
  assert.equal(iconName('pill', 'en-GB'), 'Pill');
  assert.equal(iconName('pill', 'xx'), 'Pill');
  assert.equal(termLang('fr'), 'fr');
  assert.equal(iconName('nope', 'nl'), '');
});

test('icons - search in the app language and English, accents and case ignored', () => {
  assert.equal(searchIcons('  ', 'nl'), null);
  assert.equal(searchIcons('pil', 'nl')[0], 'pill');
  assert.ok(searchIcons('medicine', 'nl').includes('pill'));
  assert.ok(searchIcons('hond', 'nl').includes('dog'));
  assert.ok(searchIcons('CAFE', 'fr').includes('coffee'));
  assert.ok(searchIcons('café', 'en').includes('coffee'));
  assert.ok(searchIcons('was', 'nl').includes('laundry'));
  assert.ok(searchIcons('hond uit', 'nl').includes('dog'));
  assert.deepEqual(searchIcons('zzzqqq', 'nl'), []);
});

test('icons - an icon whose name starts with the query comes first', () => {
  const hits = searchIcons('vuil', 'nl');
  assert.equal(hits[0], 'trash');
  assert.equal(fold('Ère'), 'ere');
});

test('icons - in use: once each, unknown keys left out', () => {
  assert.deepEqual(usedIcons(['pill', 'nope', 'dog'], ['pill', 'cake', undefined]), ['pill', 'dog', 'cake']);
});
