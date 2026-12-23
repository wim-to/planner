import assert from 'node:assert/strict';
import test from 'node:test';
import { acrossTeams } from './clickup.js';

const fail = (status) => Object.assign(new Error(`HTTP ${status}`), { status });
const teams = [{ id: '1' }, { id: '2' }];
const answers = (map) => (team) => (typeof map[team.id] === 'number' ? Promise.reject(fail(map[team.id])) : Promise.resolve(map[team.id]));

test('a space of one team is read past the team that refuses it', async () => {
  assert.deepEqual(await acrossTeams(teams, answers({ 1: 404, 2: ['a'] })), ['a']);
  assert.deepEqual(await acrossTeams(teams, answers({ 1: ['a'], 2: 401 })), ['a']);
});

test('no connection, a limit or a failure for every team is no empty list (audit 2026-12-22, round 21)', async () => {
  for (const status of [0, 408, 429, 500, 503]) await assert.rejects(acrossTeams(teams, answers({ 1: [], 2: status })), { status });
  await assert.rejects(acrossTeams(teams, answers({ 1: 403, 2: 401 })), { status: 401 });
});
