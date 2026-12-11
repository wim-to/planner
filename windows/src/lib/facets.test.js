import test from 'node:test';
import assert from 'node:assert/strict';
import { DONE_VALUE, doneChosen, entryFacets, facetChoices, filterOn, linkedMap, missingLinked, normalizeFilter, notionFacets, pageKey, passes, notionStatuses, taskFacets, timeStatuses, ENTRY_STATUS, tasksByProject, toggleValue } from './facets.js';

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

test('tasks by project, deadline first, then planning, undated last', () => {
  const projects = [{ id: 'a' }, { id: 'b' }];
  const tasks = [
    { key: 1, projectId: 'a', title: 'Z', deadline: null, ps: null },
    { key: 2, projectId: 'a', title: 'Y', deadline: '2026-12-10', ps: null },
    { key: 3, projectId: 'a', title: 'X', deadline: null, ps: '2026-12-05T09:00:00.000Z' },
    { key: 4, projectId: 'gone', title: 'W' },
  ];
  const g = tasksByProject(tasks, projects);
  assert.deepEqual(g.map((x) => x.projectId), ['a', null]);
  assert.deepEqual(g[0].tasks.map((x) => x.key), [2, 3, 1]);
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

test('a Notion relation is no filter, and an old relation filter is dropped', () => {
  const props = { Klant: { type: 'relation', relation: [{ id: 'AAAA-bbbb' }] }, Soort: { type: 'select', select: { name: 'Overleg' } } };
  assert.deepEqual(notionFacets(props), [['prop:Soort', 'Overleg']]);
  assert.deepEqual(normalizeFilter({ 'rel:Klant': ['aaaabbbb'], status: ['Bezig'] }), { status: ['Bezig'] });
});

test('the status filter offers every Notion status in Notion\'s order, complete ones only where they load', () => {
  const schema = { props: [{ type: 'status', name: 'Status', options: [{ id: 'a', name: 'Niet gestart' }, { id: 'b', name: 'In uitvoering' }, { id: 'c', name: 'On hold' }, { id: 'd', name: 'Gereed' }], groups: [{ name: 'To-do', optionIds: ['a'] }, { name: 'In progress', optionIds: ['b'] }, { name: 'Complete', optionIds: ['c', 'd'] }] }] };
  const open = [{ sources: [{ type: 'notion', db: 'db1' }] }];
  const all = [{ sources: [{ type: 'notion', db: 'db1', openOnly: false }] }];
  assert.deepEqual(notionStatuses(open, { db1: schema }), ['Niet gestart', 'In uitvoering']);
  assert.deepEqual(notionStatuses(all, { db1: schema }), ['Niet gestart', 'In uitvoering', 'On hold', 'Gereed']);
  assert.deepEqual(notionStatuses(open, {}), []);
  const items = [{ src: 'notion', properties: { Status: { type: 'status', status: { name: 'In uitvoering' } } } }];
  const status = facetChoices(items, taskFacets, {}, { status: ['Niet gestart', 'In uitvoering'] }).find((c) => c.id === 'status');
  assert.deepEqual(status.values, [{ value: 'Niet gestart', count: 0 }, { value: 'In uitvoering', count: 1 }]);
});

test('Tijd filters on the time entry\'s own status, every option of the time database (Wim, 2026-12-06)', () => {
  const schema = { props: [{ name: 'Status', type: 'status', options: [{ id: 'a', name: 'Lopende tijdsregistratie' }, { id: 'b', name: 'Voltooide tijdsregistratie' }, { id: 'c', name: 'Gefactureerde tijdsregistratie' }], groups: [] }] };
  const projects = [{ id: 'p', time: { db: 't1', status: 'Status' } }, { id: 'q', time: null }];
  const all = ['Lopende tijdsregistratie', 'Voltooide tijdsregistratie', 'Gefactureerde tijdsregistratie'];
  assert.deepEqual(timeStatuses(projects, { t1: schema }), all);
  assert.deepEqual(timeStatuses(projects, {}), []);
  // The entry's own status is its own facet; the linked task's status stays 'status'.
  const entry = { source: 'notion', status: 'Voltooide tijdsregistratie', taskIds: ['T1'] };
  const facets = entryFacets(entry, { t1: [['src', 'notion'], ['status', 'In uitvoering']] });
  assert.deepEqual(facets, [['src', 'notion'], [ENTRY_STATUS, 'Voltooide tijdsregistratie'], ['status', 'In uitvoering']]);
  const choices = facetChoices([entry], (e) => entryFacets(e), {}, { [ENTRY_STATUS]: all });
  assert.equal(choices[0].id, ENTRY_STATUS);
  assert.deepEqual(choices.find((c) => c.id === ENTRY_STATUS).values.map((v) => v.value), all);
  assert.ok(passes(entry, { [ENTRY_STATUS]: ['Voltooide tijdsregistratie'] }, (e) => entryFacets(e)));
  assert.ok(!passes(entry, { [ENTRY_STATUS]: ['Lopende tijdsregistratie'] }, (e) => entryFacets(e)));
});
