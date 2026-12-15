import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { LEGACY_CATEGORY, VOCABS, VOCAB_LANGS, dayNumber, detectVocab, legacyCategoryColumn, optionKey, vocabFor } from './routineNames.js';
import { LANGUAGES } from './language.js';
import { logDbProps, logFromPage, logProps, logQuery, missingProps, routineFromPage, routineProps, routinesDbProps } from './routines.js';

test('every app language has the names, each column name once per database', () => {
  assert.deepEqual([...VOCAB_LANGS].sort(), [...LANGUAGES].sort());
  for (const lang of VOCAB_LANGS) {
    const v = VOCABS[lang];
    assert.deepEqual(Object.keys(v.props), Object.keys(VOCABS.nl.props), lang);
    assert.deepEqual(Object.keys(v.log), Object.keys(VOCABS.nl.log), lang);
    assert.equal(new Set(Object.values(v.props)).size, Object.values(v.props).length, `${lang} routines columns`);
    assert.equal(new Set(Object.values(v.log)).size, Object.values(v.log).length, `${lang} log columns`);
    assert.equal(v.days.length, 7);
    for (const field of ['repeat', 'period', 'state']) assert.deepEqual(Object.keys(v[field]), Object.keys(VOCABS.nl[field]));
  }
});

test('an option or day name means the same in every language', () => {
  for (const field of ['repeat', 'period', 'state']) {
    for (const lang of VOCAB_LANGS) for (const [key, name] of Object.entries(VOCABS[lang][field])) assert.equal(optionKey(field, name, null), key, `${lang} ${name}`);
  }
  for (const lang of VOCAB_LANGS) VOCABS[lang].days.forEach((d, i) => assert.equal(dayNumber(d), i + 1, `${lang} ${d}`));
  assert.equal(optionKey('repeat', 'Nope', 'daily'), 'daily');
  assert.equal(dayNumber('Nope'), 0);
});

test('a database is read in the language of its columns; a new one follows the app', () => {
  for (const lang of VOCAB_LANGS) {
    assert.equal(detectVocab('routines', Object.keys(routinesDbProps(VOCABS[lang]))), VOCABS[lang], lang);
    assert.equal(detectVocab('log', Object.keys(logDbProps('x', VOCABS[lang]))), VOCABS[lang], lang);
  }
  assert.equal(detectVocab('routines', []), VOCABS.nl);
  assert.equal(detectVocab('routines', ['Something'], VOCABS.en), VOCABS.en);
  assert.equal(vocabFor('de'), VOCABS.de);
  assert.equal(vocabFor('xx'), VOCABS.nl);
});

test('an English database round-trips a routine and a log entry', () => {
  const en = VOCABS.en;
  const r = { id: 'r1', name: 'Vitamins', repeat: 'days', days: [1, 3], times: ['08:00'] };
  const props = routineProps(r, false, en);
  assert.deepEqual(props.Repeat, { select: { name: 'Certain days' } });
  assert.deepEqual(props.Days.multi_select.map((o) => o.name), ['Mon', 'Wed']);
  const back = routineFromPage({ id: 'r1', properties: props });
  assert.equal(back.name, 'Vitamins');
  assert.equal(back.repeat, 'days');
  assert.deepEqual(back.days, [1, 3]);
  const log = logProps({ id: 'r1', name: 'Vitamins' }, { day: '2026-12-14', time: '08:00', state: 'skipped', count: 1 }, '+01:00', en);
  assert.deepEqual(log.Status, { select: { name: 'Skipped' } });
  assert.equal(logFromPage({ id: 'l1', properties: log }).state, 'skipped');
  assert.equal(logQuery('2026-12-01', en).filter.property, 'Moment');
  assert.equal(logQuery('2026-12-01', VOCABS.de).filter.property, 'Zeitpunkt');
});

test('a Dutch database stays Dutch, also when picked with another app language', () => {
  const schema = (props) => ({ props: Object.entries(props).map(([name, conf]) => ({ name, type: Object.keys(conf)[0] })) });
  assert.deepEqual(missingProps('routines', schema(routinesDbProps(VOCABS.nl)), VOCABS.en), []);
  const less = routinesDbProps(VOCABS.fr);
  delete less['En pause'];
  assert.deepEqual(missingProps('routines', schema(less), VOCABS.en), ['En pause']);
  assert.deepEqual(missingProps('log', schema({}), VOCABS.it), Object.keys(logDbProps('x', VOCABS.it)).filter((n) => n !== 'Health Connect'));
});

test('the routine column is Project in each language; the old Categorie column is found in any language (step3.md 1)', () => {
  assert.deepEqual(VOCAB_LANGS.map((l) => VOCABS[l].props.project), ['Project', 'Project', 'Projet', 'Projekt', 'Proyecto', 'Progetto']);
  assert.deepEqual(VOCAB_LANGS.map((l) => LEGACY_CATEGORY[l]), ['Categorie', 'Category', 'Catégorie', 'Kategorie', 'Categoría', 'Categoria']);
  assert.equal(legacyCategoryColumn(['Naam', 'Categorie']), 'Categorie');
  assert.equal(legacyCategoryColumn(['Nombre', 'Categoría']), 'Categoría');
  assert.equal(legacyCategoryColumn(['Naam', 'Project']), null);
  assert.equal(legacyCategoryColumn(undefined), null);
});

test('the Android app has the same names', () => {
  const kt = readFileSync(new URL('../../../android/app/src/main/kotlin/to/wim/planner/data/model/RoutineNames.kt', import.meta.url), 'utf8');
  for (const lang of VOCAB_LANGS) {
    const v = VOCABS[lang];
    const start = kt.indexOf(`"${lang}" to RoutineVocab(`);
    assert.ok(start >= 0, `${lang} missing in RoutineNames.kt`);
    const next = kt.indexOf(' to RoutineVocab(', start + 10);
    const own = kt.slice(start, next > 0 ? next : undefined);
    for (const name of [...Object.values(v.props), ...Object.values(v.log), ...Object.values(v.repeat), ...Object.values(v.period), ...Object.values(v.state), ...v.days]) {
      assert.ok(own.includes(`"${name}"`), `${lang}: ${name} missing in RoutineNames.kt`);
    }
  }
});
