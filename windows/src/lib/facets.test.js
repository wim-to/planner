import test from 'node:test';
import assert from 'node:assert/strict';
import { DONE_VALUE, doneChosen, entryFacets, facetChoices, filterOn, linkedMap, missingLinked, normalizeFilter, notionFacets, pageKey, passes, relationKeys, taskFacets, tasksByProject, toggleValue } from './facets.js';

const notionTask = {
  src: 'notion',
  properties: {
    Naam: { type: 'title', title: [] },
    Status: { type: 'status', status: { name: 'Bezig' } },
    Type: { type: 'select', select: { name: 'Bug' } },
    Labels: { type: 'multi_select', multi_select: [{ name: 'A' }, { name: 'B' }] },
    Wie: { type: 'people', people: [{ name: 'Wim' }] },
    Dringend: { type: 'checkbox', checkbox: true },
  },
};

test('facets of Notion, ClickUp and Google Tasks tasks', () => {
  assert.deepEqual(taskFacets(notionTask), [['src', 'notion'], ['status', 'Bezig'], ['prop:Type', 'Bug'], ['prop:Labels', 'A'], ['prop:Labels', 'B'], ['prop:Wie', 'Wim'], ['prop:Dringend', 'yes']]);
  assert.deepEqual(taskFacets({ src: 'clickup', status: { name: 'open' }, priority: 'high', tags: ['x'], assignees: ['an'] }), [['src', 'clickup'], ['status', 'open'], ['priority', 'high'], ['tags', 'x'], ['assignee', 'an']]);
  assert.deepEqual(taskFacets({ src: 'gtasks', status: null }), [['src', 'gtasks']]);
});

test('a person without a name on the page is a filter value by id, not left out', () => {
  assert.deepEqual(notionFacets({ Wie: { type: 'people', people: [{ id: 'u1', name: 'Wim' }, { id: 'u2' }] } }), [['prop:Wie', 'Wim'], ['prop:Wie', 'person:u2']]);
});

test('facets of time entries: Toggl tags, billable and project; Notion extra fields without ids', () => {
  assert.deepEqual(entryFacets({ source: 'toggl', tags: ['klant'], billable: true, togglProject: 'Site' }), [['src', 'toggl'], ['tags', 'klant'], ['billable', 'yes'], ['prop:Toggl', 'Site']]);
  const e = entryFacets({ source: 'notion', extraValues: { Soort: 'Overleg', Opdracht: '0d5b0a6e-8a3c-4e0f-9b1c-2a3b4c5d6e7f', Fact: true, Tags: ['a'] } });
  assert.deepEqual(e, [['src', 'notion'], ['prop:Soort', 'Overleg'], ['prop:Fact', 'yes'], ['prop:Tags', 'a']]);
});

test('choices list facets with two or more values, and a filter keeps matching items', () => {
  const items = [
    { src: 'clickup', status: { name: 'open' }, priority: 'high' },
    { src: 'clickup', status: { name: 'done' }, priority: 'high' },
    { src: 'gtasks' },
  ];
  const choices = facetChoices(items, taskFacets);
  assert.deepEqual(choices.map((c) => c.id), ['src', 'status']);
  assert.deepEqual(choices[0].values, [{ value: 'clickup', count: 2 }, { value: 'gtasks', count: 1 }]);
  // A chosen facet stays even when only one value is left.
  assert.deepEqual(facetChoices(items, taskFacets, { priority: ['high'] }).map((c) => c.id), ['src', 'status', 'priority']);
  assert.equal(passes(items[0], { status: ['open'] }, taskFacets), true);
  assert.equal(passes(items[1], { status: ['open'] }, taskFacets), false);
  assert.equal(passes(items[2], { status: ['open'], src: ['gtasks'] }, taskFacets), false);
  assert.equal(passes(items[2], {}, taskFacets), true);
});

test('the stored filter is cleaned, and values switch on and off', () => {
  assert.deepEqual(normalizeFilter({ a: ['x', 1], b: [], c: 'y' }), { a: ['x'] });
  assert.deepEqual(normalizeFilter(null), {});
  const f = toggleValue({}, 'status', 'open', true);
  assert.deepEqual(f, { status: ['open'] });
  assert.equal(filterOn(f), true);
  assert.deepEqual(toggleValue(f, 'status', 'open', false), {});
});

test('tasks by project, in time order, undated last', () => {
  const projects = [{ id: 'a' }, { id: 'b' }];
  const tasks = [
    { key: 1, projectId: 'a', title: 'Z', deadline: null, ps: null },
    { key: 2, projectId: 'a', title: 'Y', deadline: '2026-12-10', ps: null },
    { key: 3, projectId: 'a', title: 'X', deadline: null, ps: '2026-12-05T09:00:00.000Z' },
    { key: 4, projectId: 'gone', title: 'W' },
  ];
  const g = tasksByProject(tasks, projects);
  assert.deepEqual(g.map((x) => x.projectId), ['a', null]);
  assert.deepEqual(g[0].tasks.map((x) => x.key), [3, 2, 1]);
});

test('a Notion time entry filters on its page properties too', () => {
  const e = { source: 'notion', facets: [['prop:Soort', 'Overleg'], ['prop:Factureerbaar', 'yes']], extraValues: {} };
  assert.deepEqual(entryFacets(e), [['src', 'notion'], ['prop:Soort', 'Overleg'], ['prop:Factureerbaar', 'yes']]);
  assert.equal(passes(e, { 'prop:Soort': ['Overleg'] }, entryFacets), true);
});

test('a complete task shows only when the status filter picks its status', () => {
  const notion = { src: 'notion', done: true, properties: { Status: { type: 'status', status: { name: 'Klaar' } } } };
  const gtask = { src: 'gtasks', done: true, status: null };
  assert.equal(doneChosen(notion, {}), false);
  assert.equal(doneChosen(notion, { status: ['Bezig'] }), false);
  assert.equal(doneChosen(notion, { status: ['Klaar'] }), true);
  assert.deepEqual(taskFacets(gtask), [['src', 'gtasks'], ['status', DONE_VALUE]]);
  assert.equal(doneChosen(gtask, { status: [DONE_VALUE] }), true);
});

test('a time entry filters on the status and properties of the Notion task it is logged on', () => {
  const task = { src: 'notion', id: 'aaaa-bbbb', properties: { Status: { type: 'status', status: { name: 'Klaar' } }, Prioriteit: { type: 'select', select: { name: 'Hoog' } } } };
  const fetched = { [pageKey('cccc-dddd')]: [['status', 'Bezig']] };
  const linked = linkedMap([task], fetched);
  const e1 = { source: 'notion', taskIds: ['AAAAbbbb'], facets: [['prop:Soort', 'Overleg']] };
  const e2 = { source: 'notion', taskIds: ['ccccdddd'] };
  const e3 = { source: 'notion', taskIds: ['eeee'] };
  assert.deepEqual(entryFacets(e1, linked), [['src', 'notion'], ['prop:Soort', 'Overleg'], ['status', 'Klaar'], ['prop:Prioriteit', 'Hoog']]);
  assert.equal(passes(e1, { status: ['Klaar'] }, (x) => entryFacets(x, linked)), true);
  assert.equal(passes(e2, { status: ['Klaar'] }, (x) => entryFacets(x, linked)), false);
  assert.equal(passes(e2, { status: ['Bezig'] }, (x) => entryFacets(x, linked)), true);
  assert.deepEqual(entryFacets(e3, linked), [['src', 'notion']]);
  assert.deepEqual(missingLinked([e1, e2, e3, { source: 'toggl', taskIds: ['x'] }], linked), ['eeee']);
});

test('a Notion relation is a filter on the related pages, by key', () => {
  const props = { Klant: { type: 'relation', relation: [{ id: 'AAAA-bbbb' }, { id: 'cccc' }] }, Leeg: { type: 'relation', relation: [] } };
  assert.deepEqual(notionFacets(props), [['rel:Klant', 'aaaabbbb'], ['rel:Klant', 'cccc']]);
  const task = { src: 'notion', id: 't1', acct: '2', properties: props };
  const keys = relationKeys([task], taskFacets, (x) => x.acct);
  assert.deepEqual([...keys], [['aaaabbbb', '2'], ['cccc', '2']]);
  assert.equal(passes(task, { 'rel:Klant': ['cccc'] }, taskFacets), true);
});
