import test from 'node:test';
import assert from 'node:assert/strict';
import { EXERCISE_TYPES, defaultLink, formatIds, formatLink, normalizeLink, parseIds, parseLink } from './health.js';
import { LOG_PROPS, PROPS, logFromPage, logProps, missingProps, normalizeRoutine, routineFromPage, routineProps, routinesDbProps } from './routines.js';

// Twin tests: android/app/src/test/.../HealthLinksTest.kt.

test('a link of each kind gets its usual values', () => {
  assert.deepEqual(defaultLink('exercise'), { kind: 'exercise', types: [], min: 20 });
  assert.deepEqual(defaultLink('steps'), { kind: 'steps', goal: 10000 });
  assert.deepEqual(defaultLink('water'), { kind: 'water', ml: 250 });
  assert.deepEqual(defaultLink('mindfulness'), { kind: 'mindfulness', min: 10 });
  assert.deepEqual(defaultLink('sleep'), { kind: 'sleep', min: 420 });
  assert.equal(normalizeLink({ kind: 'nap' }), null);
  assert.equal(normalizeLink(null), null);
});

test('a link keeps known training types once and rounds to the nearest choice', () => {
  assert.deepEqual(normalizeLink({ kind: 'exercise', types: ['running', 'running', 'flying'], min: 22 }), { kind: 'exercise', types: ['running'], min: 20 });
  assert.deepEqual(normalizeLink({ kind: 'water', ml: 260 }), { kind: 'water', ml: 250 });
  assert.deepEqual(normalizeLink({ kind: 'steps', goal: 9000 }), { kind: 'steps', goal: 8000 });
  assert.ok(EXERCISE_TYPES.includes('strength_training'));
  assert.equal(new Set(EXERCISE_TYPES).size, EXERCISE_TYPES.length);
});

test('a link survives the trip to its Notion text and back', () => {
  for (const l of [
    { kind: 'exercise', types: ['running', 'biking'], min: 30 },
    { kind: 'exercise', types: [], min: 0 },
    { kind: 'steps', goal: 12000 },
    { kind: 'water', ml: 330 },
    { kind: 'mindfulness', min: 5 },
    { kind: 'sleep', min: 450 },
  ]) {
    assert.deepEqual(parseLink(formatLink(l)), l);
  }
  assert.equal(formatLink({ kind: 'exercise', types: ['running', 'biking'], min: 20 }), 'exercise types=running,biking min=20');
  assert.equal(formatLink(null), '');
  assert.equal(parseLink(''), null);
  assert.equal(parseLink('hello world'), null);
  assert.deepEqual(parseLink('  steps   goal=6000 '), { kind: 'steps', goal: 6000 });
});

test('the ids of a log page: comma separated, the newest kept within Notion\'s limit', () => {
  assert.deepEqual(parseIds(' a, b ,,c '), ['a', 'b', 'c']);
  assert.equal(formatIds(['a', 'b']), 'a,b');
  const many = Array.from({ length: 100 }, (_, i) => `id-${String(i).padStart(30, '0')}`);
  const kept = parseIds(formatIds(many));
  assert.ok(formatIds(many).length <= 1900);
  assert.equal(kept[kept.length - 1], many[many.length - 1]);
});

const toPage = (props, id = 'p1') => {
  const page = { id, url: 'u', properties: {} };
  for (const [name, v] of Object.entries(props)) {
    const type = Object.keys(v)[0];
    const val = v[type];
    page.properties[name] = { type, [type]: type === 'title' || type === 'rich_text' ? val.map((x) => ({ plain_text: x.text.content })) : val };
  }
  return page;
};

test('a routine\'s link goes to the column "Health Connect" only when the database has it', () => {
  const r = normalizeRoutine({ id: 'p1', name: 'Sporten', repeat: 'count', count: 3, period: 'week', hc: { kind: 'exercise', types: ['running'], min: 20 } });
  assert.equal(PROPS.hc in routineProps(r), false);
  assert.deepEqual(routineFromPage(toPage(routineProps(r, true))), { ...r, url: 'u' });
  // Unlinking clears the column.
  assert.deepEqual(routineProps({ ...r, hc: null }, true)[PROPS.hc], { rich_text: [] });
  // The column is optional when picking a database.
  const props = routinesDbProps();
  delete props[PROPS.hc];
  const schema = { props: Object.entries(props).map(([name, conf]) => ({ name, type: Object.keys(conf)[0] })) };
  assert.deepEqual(missingProps('routines', schema), []);
});

test('a tick from Health Connect is named after what counted and keeps its ids', () => {
  const routine = { id: 'r1', name: 'Sporten' };
  const props = logProps(routine, { day: '2026-12-14', time: null, state: 'done', count: 2, hc: ['a', 'b'], label: 'Hardlopen, 32 min' });
  assert.equal(props[LOG_PROPS.name].title[0].text.content, 'Hardlopen, 32 min');
  assert.equal(props[LOG_PROPS.hc].rich_text[0].text.content, 'a,b');
  const page = toPage({ ...props, [LOG_PROPS.routine]: { relation: [{ id: 'r-1' }] } }, 'l1');
  const log = logFromPage(page);
  assert.deepEqual(log.hc, ['a', 'b']);
  assert.equal(log.label, 'Hardlopen, 32 min');
  // A tick by hand keeps the routine's name and writes no ids.
  const own = logProps(routine, { day: '2026-12-14', time: null, state: 'done', count: 1 });
  assert.equal(own[LOG_PROPS.name].title[0].text.content, 'Sporten');
  assert.equal(LOG_PROPS.hc in own, false);
});
