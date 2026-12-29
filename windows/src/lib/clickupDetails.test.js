import { test } from 'node:test';
import assert from 'node:assert/strict';
import { clickUpDetails, markdownBody } from './clickupDetails.js';
import { taskPlaceName } from './clickup.js';

test('markdown description becomes plain lines of every kind', () => {
  const md = '# Plan\n\nSome **bold** [link](https://x.y) text\n- item\n- [x] done\n- [ ] open\n1. first\n2. second\n> quote\n---\n```\ncode line\n```';
  const b = markdownBody(md);
  assert.deepEqual(
    b.lines.map((l) => l.kind),
    ['heading', 'text', 'item', 'todo', 'todo', 'number', 'number', 'quote', 'divider', 'code'],
  );
  assert.equal(b.lines[1].text, 'Some bold link text');
  assert.equal(b.lines[3].checked, true);
  assert.equal(b.lines[4].checked, false);
  assert.equal(b.lines[6].n, 2);
  assert.equal(b.more, false);
});

test('a long description stops at the limit and says there is more', () => {
  const md = Array.from({ length: 20 }, (_, i) => `line ${i}`).join('\n');
  const b = markdownBody(md, 5);
  assert.equal(b.lines.length, 5);
  assert.equal(b.more, true);
  assert.equal(markdownBody('a\nb\n\n', 2).more, false);
});

test('a trailing divider is dropped', () => {
  assert.deepEqual(markdownBody('---\ntext\n---').lines, [{ kind: 'text', text: 'text' }]);
});

test('details: checklists count, subtasks, attachments, start and estimate', () => {
  const d = clickUpDetails(
    {
      markdown_description: 'Hello',
      checklists: [
        { name: 'Steps', items: [{ name: 'a', resolved: true }, { name: 'b', resolved: false }, { name: 'c', resolved: true }, { name: 'd', resolved: false }] },
        { name: 'Empty', items: [] },
      ],
      subtasks: [
        { id: 's1', name: 'Sub one', status: { type: 'closed' } },
        { id: 's2', name: 'Sub two', status: { type: 'open' }, url: 'https://app.clickup.com/t/s2' },
      ],
      attachments: [{ title: 'plan.pdf', url: 'https://f/plan.pdf' }, { url: 'https://f/x.png', deleted: true }],
      start_date: String(Date.UTC(2026, 11, 14, 0, 0)),
      time_estimate: 5400000,
    },
    'UTC',
  );
  assert.equal(d.body.lines[0].text, 'Hello');
  assert.equal(d.checklists.length, 1);
  assert.equal(d.checklists[0].done, 2);
  assert.equal(d.checklists[0].total, 4);
  assert.deepEqual(d.subtasks.map((s) => s.done), [true, false]);
  assert.equal(d.subtasks[0].url, 'https://app.clickup.com/t/s1');
  assert.deepEqual(d.attachments, [{ title: 'plan.pdf', url: 'https://f/plan.pdf' }]);
  assert.equal(d.start, '2026-12-14');
  assert.equal(d.estimateMin, 90);
});

test('details of a bare task are empty', () => {
  const d = clickUpDetails({ id: 'x' }, 'UTC');
  assert.deepEqual(d, { body: null, checklists: [], subtasks: [], attachments: [], start: null, estimateMin: null });
});

test("a ClickUp task names its project and its list, once when they are the same (Wim, 2026-12-29)", () => {
  const project = { name: 'Website' };
  assert.equal(taskPlaceName({ src: 'clickup', listName: 'Sprint' }, project), 'Website · Sprint');
  assert.equal(taskPlaceName({ src: 'clickup', listName: 'Website' }, project), 'Website');
  assert.equal(taskPlaceName({ src: 'clickup', listName: 'Sprint' }, null), 'Sprint');
  assert.equal(taskPlaceName({ src: 'gtasks', listName: 'Work' }, project), 'Website');
});
