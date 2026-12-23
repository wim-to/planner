import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  MAX_EXTRA_PROPS,
  autoFillRelations,
  defaultString,
  buildPropertyValue,
  coerceInputValue,
  emptyPropertyValue,
  extraFieldDefs,
  extraPropChoices,
  extraProperties,
  extraValuesFromPage,
  initialExtraValues,
  isEmptyValue,
  missingRequired,
  normalizeExtraProps,
  parsePropertyValue,
  isNotionFile,
} from './extraFields.js';

process.env.TZ = 'Europe/Brussels';

const schema = {
  props: [
    { name: 'Naam', type: 'title' },
    { name: 'Datum', type: 'date' },
    { name: 'Status', type: 'status', options: [{ name: 'Lopend' }, { name: 'Gestopt' }] },
    { name: 'Taak', type: 'relation', relationDb: 'tasks' },
    { name: 'Notitie', type: 'rich_text' },
    { name: 'Soort', type: 'select', options: [{ name: 'Intern' }, { name: 'Klant' }] },
    { name: 'Labels', type: 'multi_select', options: [{ name: 'a' }, { name: 'b' }] },
    { name: 'Wie', type: 'people' },
    { name: 'Klant', type: 'relation', relationDb: 'clients' },
    { name: 'Facturabel', type: 'checkbox' },
    { name: 'Formule', type: 'formula' },
  ],
};
const cfg = { title: 'Naam', date: 'Datum', status: 'Status', taskRelation: 'Taak', opdracht: null };

test('stored extra fields: a bare name is a field, unknown keys are kept, each property once, at most five', () => {
  const list = normalizeExtraProps(['Notitie', { propName: 'Soort', required: true, defaultValue: 'Klant', extra: 1 }, { propName: 'Notitie' }, { propName: '' }, null, 'A', 'B', 'C', 'D']);
  assert.equal(list.length, MAX_EXTRA_PROPS);
  assert.deepEqual(list[0], { propName: 'Notitie', type: null, required: false, defaultValue: null });
  assert.deepEqual(list[1], { propName: 'Soort', type: null, required: true, defaultValue: 'Klant', extra: 1 });
  assert.deepEqual(normalizeExtraProps(undefined), []);
});

test('the settings offer writable properties the time tracking does not use itself', () => {
  assert.deepEqual(
    extraPropChoices(schema, cfg).map((c) => c.name),
    ['Notitie', 'Soort', 'Labels', 'Wie', 'Klant', 'Facturabel'],
  );
});

test('field definitions take the live type and count what cannot be shown', () => {
  const { defs, missing } = extraFieldDefs([{ propName: 'Soort', type: 'rich_text', required: true }, { propName: 'Weg' }, { propName: 'Formule' }, { propName: 'Klant' }], schema);
  assert.equal(missing, 2);
  assert.deepEqual(defs.map((d) => [d.name, d.type, d.required]), [['Soort', 'select', true], ['Klant', 'relation', false]]);
  assert.deepEqual(defs[0].options.map((o) => o.name), ['Intern', 'Klant']);
  assert.equal(defs[1].relationDb, 'clients');
});

test('values are written per Notion type, empty ones left out at start and cleared on edit', () => {
  assert.deepEqual(buildPropertyValue('rich_text', ' hoi '), { rich_text: [{ type: 'text', text: { content: 'hoi' } }] });
  assert.deepEqual(buildPropertyValue('number', '3,5'), { number: 3.5 });
  assert.equal(buildPropertyValue('number', 'x'), null);
  assert.deepEqual(buildPropertyValue('multi_select', ['a', 'b']), { multi_select: [{ name: 'a' }, { name: 'b' }] });
  assert.deepEqual(buildPropertyValue('people', 'u1'), { people: [{ id: 'u1' }] });
  assert.deepEqual(buildPropertyValue('relation', 'p1'), { relation: [{ id: 'p1' }] });
  assert.deepEqual(buildPropertyValue('checkbox', false), { checkbox: false });
  assert.deepEqual(buildPropertyValue('files', 'https://x.be/a.pdf'), { files: [{ name: 'https://x.be/a.pdf', type: 'external', external: { url: 'https://x.be/a.pdf' } }] });
  assert.deepEqual(buildPropertyValue('date', '2026-11-29T09:30'), { date: { start: '2026-11-29T09:30:00+01:00' } });
  assert.deepEqual(buildPropertyValue('date', '2026-11-29'), { date: { start: '2026-11-29' } });
  assert.deepEqual(emptyPropertyValue('select'), { select: null });
  assert.deepEqual(emptyPropertyValue('people'), { people: [] });
  const defs = [{ name: 'A', type: 'rich_text' }, { name: 'B', type: 'select' }, { name: 'C', type: 'checkbox' }];
  assert.deepEqual(extraProperties(defs, { A: '', B: 'Klant', C: true }), { B: { select: { name: 'Klant' } }, C: { checkbox: true } });
  assert.deepEqual(extraProperties(defs, { A: '' }, { clear: true }), { A: { rich_text: [] } });
});

test('values read back from a page in the input shape', () => {
  const page = {
    properties: {
      Notitie: { type: 'rich_text', rich_text: [{ plain_text: 'he' }, { plain_text: 'llo' }] },
      Labels: { type: 'multi_select', multi_select: [{ name: 'a' }] },
      Wie: { type: 'people', people: [{ id: 'u1' }] },
      Facturabel: { type: 'checkbox', checkbox: true },
      Wanneer: { type: 'date', date: { start: '2026-11-29T08:30:00.000Z' } },
      Formule: { type: 'formula', formula: {} },
    },
  };
  assert.deepEqual(extraValuesFromPage(page, [{ propName: 'Notitie' }, { propName: 'Labels' }, { propName: 'Wie' }, { propName: 'Facturabel' }, { propName: 'Wanneer' }, { propName: 'Formule' }, { propName: 'Weg' }]), {
    Notitie: 'hello',
    Labels: ['a'],
    Wie: 'u1',
    Facturabel: true,
    Wanneer: '2026-11-29T09:30',
  });
  assert.equal(parsePropertyValue('number', { number: 0 }), '0');
  assert.equal(parsePropertyValue('files', { files: [{ external: { url: 'https://x' } }] }), 'https://x');
});

test('a default value (as Android stores it) pre-fills a new timer', () => {
  assert.deepEqual(coerceInputValue('multi_select', 'a, b'), ['a', 'b']);
  assert.equal(coerceInputValue('checkbox', 'false'), false);
  assert.equal(coerceInputValue('people', 'u1,u2'), 'u1');
  const defs = [{ name: 'A', type: 'multi_select', defaultValue: 'a' }, { name: 'B', type: 'rich_text', defaultValue: null }, { name: 'C', type: 'checkbox', defaultValue: 'true' }];
  assert.deepEqual(initialExtraValues(defs), { A: ['a'], B: '', C: true });
  assert.deepEqual(initialExtraValues(defs, { B: 'x' }), { A: ['a'], B: 'x', C: true });
});

test('required fields that are empty block Stop; a checkbox is never empty', () => {
  const defs = [{ name: 'A', type: 'rich_text', required: true }, { name: 'B', type: 'multi_select', required: true }, { name: 'C', type: 'checkbox', required: true }, { name: 'D', type: 'number', required: false }];
  assert.deepEqual(missingRequired(defs, { A: ' ', B: [] }), ['A', 'B']);
  assert.deepEqual(missingRequired(defs, { A: 'x', B: ['a'] }), []);
  assert.equal(isEmptyValue('number', '0'), false);
});

test('a start without values (from a task) writes only the fields that have a default value', () => {
  const defs = [
    { name: 'Tags', type: 'multi_select', defaultValue: 'a,b' },
    { name: 'Note', type: 'rich_text', defaultValue: null },
    { name: 'Billable', type: 'checkbox', defaultValue: 'true' },
  ];
  assert.deepEqual(extraProperties(defs, initialExtraValues(defs)), {
    Tags: { multi_select: [{ name: 'a' }, { name: 'b' }] },
    Billable: { checkbox: true },
  });
});

test('a default value is stored as text, empty as null', () => {
  assert.equal(defaultString('checkbox', true), 'true');
  assert.equal(defaultString('checkbox', false), null);
  assert.equal(defaultString('multi_select', ['A', 'B']), 'A,B');
  assert.equal(defaultString('multi_select', []), null);
  assert.equal(defaultString('number', ' 3 '), '3');
  assert.equal(defaultString('select', ''), null);
  assert.deepEqual(coerceInputValue('multi_select', defaultString('multi_select', ['A', 'B'])), ['A', 'B']);
});

test('a required relation with one option is filled in at stop; more options or optional ones are not', () => {
  const defs = [
    { name: 'Opdracht', type: 'relation', required: true, options: [{ id: 'o1', name: 'Klant X' }] },
    { name: 'Ander', type: 'relation', required: true, options: [{ id: 'a', name: 'A' }, { id: 'b', name: 'B' }] },
    { name: 'Vrij', type: 'relation', required: false, options: [{ id: 'v', name: 'V' }] },
  ];
  assert.deepEqual(autoFillRelations(defs, {}), { Opdracht: 'o1' });
  assert.deepEqual(autoFillRelations(defs, { Opdracht: 'x' }), { Opdracht: 'x' });
});

test('changedProperties: only fields whose value changed, an emptied one clears', async () => {
  const { changedProperties, withProperties } = await import('./extraFields.js');
  const defs = [
    { name: 'Editie', type: 'select' },
    { name: 'Notitie', type: 'rich_text' },
    { name: 'Klaar', type: 'checkbox' },
  ];
  const saved = { Editie: '2026', Notitie: 'x', Klaar: false };
  assert.deepEqual(changedProperties(defs, saved, { ...saved }), {});
  assert.deepEqual(changedProperties(defs, saved, { ...saved, Editie: '', Klaar: true }), { Editie: { select: null }, Klaar: { checkbox: true } });
  assert.deepEqual(withProperties({ Editie: { type: 'select', id: 'a', select: { name: '2026' } } }, { Editie: { select: null } }), { Editie: { type: 'select', id: 'a', select: null } });
});

test('a file kept in Notion is not written back as a link that stops working (audit 2026-12-23, round 3)', () => {
  const temporary = 'https://prod-files-secure.s3.us-west-2.amazonaws.com/a/b.pdf?X-Amz-Expires=3600&X-Amz-Signature=ab';
  const defs = [{ name: 'Bijlage', type: 'files' }];
  assert.equal(isNotionFile('https://x.be/a.pdf?Expires=1'), false);
  assert.deepEqual(extraProperties(defs, { Bijlage: temporary }, { clear: true }), {});
  assert.deepEqual(Object.keys(extraProperties(defs, { Bijlage: 'https://x.be/a.pdf' }, { clear: true })), ['Bijlage']);
});
