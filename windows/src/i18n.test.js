import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, readdirSync, statSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import nl from './locales/nl-BE.js';
import { LOCALES, translate } from './i18n.js';
import { LANGUAGES } from './lib/language.js';
import { SHORTCUTS } from './lib/commands.js';
import { EVENT_COLORS, FREQUENCIES } from './lib/calsync.js';

const here = fileURLToPath(new URL('.', import.meta.url));
const vars = (s) => [...s.matchAll(/\{(\w+)\}/g)].map((m) => m[1]).sort();

test('every language has a translation file', () => {
  assert.deepEqual(Object.keys(LOCALES).sort(), [...LANGUAGES].sort());
});

test('every language has exactly the same keys and the same placeholders', () => {
  for (const [lang, table] of Object.entries(LOCALES)) {
    assert.deepEqual(Object.keys(table).sort(), Object.keys(nl).sort(), lang);
    for (const k of Object.keys(nl)) assert.deepEqual(vars(table[k]), vars(nl[k]), `${lang} ${k}`);
  }
});

test('no em dashes and no empty strings in the UI text', () => {
  for (const table of Object.values(LOCALES)) {
    for (const [k, v] of Object.entries(table)) {
      assert.ok(v.trim(), k);
      assert.ok(!v.includes('—'), k);
    }
  }
});

function sources(dir) {
  return readdirSync(dir).flatMap((name) => {
    const p = join(dir, name);
    if (statSync(p).isDirectory()) return name === 'locales' ? [] : sources(p);
    return /\.(js|jsx)$/.test(name) && !/\.test\./.test(name) ? [p] : [];
  });
}

test('every key the code uses exists', () => {
  const prefixes = new Set(Object.keys(nl).map((k) => k.split('.')[0]));
  const used = new Set();
  for (const file of sources(here)) {
    for (const m of readFileSync(file, 'utf8').matchAll(/'([a-z][A-Za-z]*)\.([A-Za-z0-9:]+)'/g)) if (prefixes.has(m[1])) used.add(`${m[1]}.${m[2]}`);
  }
  // Keys built at run time.
  const dynamic = [
    ...['google', 'notion', 'clickup'].map((s) => `service.${s}`),
    ...['google', 'notion', 'clickup', 'planner'].map((s) => `place.${s}`),
    ...['day', '3day', 'week', 'month'].map((v) => `view.${v}`),
    ...['workspace', 'space', 'folder', 'list'].map((x) => `clickup.${x}`),
    ...FREQUENCIES.map((f) => `calsync.freq${f}`),
    ...EVENT_COLORS.map((c) => `calsync.color${c}`),
    ...SHORTCUTS.map(([, a]) => `shortcuts.${a}`),
    ...['overdue', 'nextWeek', 'later', 'none', 'done'].map((b) => `bucket.${b}`),
    ...['Any', 'Overdue', 'Today', 'ThisWeek', 'NextWeek', 'ThisMonth', 'None', 'Custom'].map((r) => `filter.range${r}`),
    ...['event', 'planning', 'deadline', 'longRunning'].map((k) => `notifyMsg.${k}`),
    ...['src', 'status', 'priority', 'tags', 'assignee', 'billable'].map((f) => `facet.${f}`),
    ...['gtasks', 'toggl'].map((s) => `service.${s}`),
    ...['atStart', 'minutes', 'hours', 'days', 'weeks', 'onDay', 'daysAt', 'weeksAt'].flatMap((k) => [`reminder.${k}`, `reminder.${k}1`]).filter((k) => k !== 'reminder.atStart1' && k !== 'reminder.onDay1'),
    'recurring.editTitle',
    'recurring.deleteTitle',
  ];
  for (const k of [...used, ...dynamic]) assert.ok(k in nl, `missing key ${k}`);
  assert.ok(used.size > 250);
});

test('translate fills placeholders and falls back to Dutch', () => {
  assert.equal(translate('en', 'cal.more', { n: 3 }), '+3 more');
  assert.equal(translate('xx', 'view.today'), 'Vandaag');
  assert.equal(translate('de', 'view.today'), 'Heute');
  assert.equal(translate('it', 'cal.more', { n: 2 }), '+2 altri');
  assert.equal(translate('nl', 'no.such.key'), 'no.such.key');
});
