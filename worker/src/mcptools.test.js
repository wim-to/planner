import { test } from 'node:test';
import assert from 'node:assert/strict';
import { completeGroups, makeContext, parseSlot } from './mcptools.js';

test('a call is made again when the service is too busy, twice at most', async () => {
  const waits = [];
  let calls = 0;
  const answers = [429, 429, 200];
  const ctx = makeContext({
    env: {},
    sub: 'me',
    googleToken: 'g',
    sleep: async (ms) => void waits.push(ms),
    fetchImpl: async () => Response.json({ ok: true }, { status: answers[calls++] ?? 429, headers: { 'Retry-After': '1' } }),
  });
  assert.deepEqual(await ctx.call('notion', 'https://api.notion.com/v1/databases/x', { token: 't' }), { ok: true });
  assert.deepEqual([calls, waits], [3, [1000, 1000]]);
  await assert.rejects(ctx.call('notion', 'https://api.notion.com/v1/databases/x', { token: 't' }), /Notion answered 429/);
  assert.equal(calls, 6);
});

test('the done group: by name, else the last of three', () => {
  const names = (...list) => completeGroups(list.map((name) => ({ name }))).map((g) => g.name);
  assert.deepEqual(names('To-do', 'In progress', 'Complete'), ['Complete']);
  assert.deepEqual(names('Offen', 'In Arbeit', 'Fertig'), ['Fertig']);
  assert.deepEqual(names('A', 'B'), []);
});

test('a hostile description with many half links is read without hanging', () => {
  const text = '<a href="'.repeat(900) + '<a ' + 'href="'.repeat(1300);
  const started = performance.now();
  parseSlot(text);
  assert.ok(performance.now() - started < 500);
});

test('a < in one title and a > in a later one hide no tasks; a link in a title is no task', () => {
  const text = ['Tijdslot van de Planner', 'Project: Werk', '', 'Taken:', '1. Kaartje oma <3', 'https://app.clickup.com/t/86a', '2. Zie https://app.clickup.com/t/86x', 'https://app.clickup.com/t/86b', '3. Menu > Instellingen (30 min)', 'https://app.clickup.com/t/86c'].join('\n');
  assert.deepEqual(parseSlot(text), {
    project: 'Werk',
    tasks: [
      { task_id: 'clickup:86a', title: 'Kaartje oma <3' },
      { task_id: 'clickup:86b', title: 'Zie https://app.clickup.com/t/86x' },
      { task_id: 'clickup:86c', title: 'Menu > Instellingen' },
    ],
  });
});

test('a server on the way that gives up says the change may have been made; a read just failed (audit 2026-12-23, round 8)', async () => {
  const ctx = makeContext({ env: {}, sub: 'me', googleToken: 'g', sleep: async () => {}, fetchImpl: async () => new Response('<html>', { status: 502 }) });
  await assert.rejects(ctx.call('google', 'https://www.googleapis.com/calendar/v3/x', { method: 'POST', token: 'g', body: {} }), /may/);
  await assert.rejects(ctx.call('google', 'https://www.googleapis.com/calendar/v3/x', { token: 'g' }), /502/);
  await assert.rejects(ctx.call('notion', 'https://api.notion.com/v1/databases/x/query', { method: 'POST', token: 't', body: {} }), /502/);
});
