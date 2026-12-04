import { test } from 'node:test';
import assert from 'node:assert/strict';
import { cleanToken, connectHints, createGtaskTimesClient, errorKey, testCounts, testRows } from './gtasktimes.js';

test('cleanToken accepts the cookie as copied from the browser', () => {
  assert.equal(cleanToken('  oauth2_4/abc  '), 'oauth2_4/abc');
  assert.equal(cleanToken('oauth_token=oauth2_4/abc'), 'oauth2_4/abc');
  assert.equal(cleanToken('"oauth2_4/a\nbc"'), 'oauth2_4/abc');
  assert.equal(cleanToken(null), '');
});

test('the client calls the three server routes and keeps the error code', async () => {
  const seen = [];
  const answers = [{ status: 200, data: { lists: 1 } }, { status: 422, data: { error: 'refused', google: 'BadAuthentication' } }, { status: 200, data: { connected: false } }, { status: 200, data: {} }];
  const client = createGtaskTimesClient(async (service, req) => (seen.push([service, req]), answers.shift()));
  assert.deepEqual(await client.connect(' a@b.c ', 'oauth_token=x'), { lists: 1 });
  await assert.rejects(client.connect('a@b.c', 'y'), (e) => e.code === 'refused' && e.google === 'BadAuthentication' && e.status === 422);
  assert.deepEqual(await client.tasks(), { connected: false });
  await client.disconnect();
  assert.deepEqual(seen.map(([s, r]) => [s, r.method, r.path]), [
    ['gtasktimes', 'POST', 'connect'],
    ['gtasktimes', 'POST', 'connect'],
    ['gtasktimes', 'GET', 'tasks'],
    ['gtasktimes', 'DELETE', 'connect'],
  ]);
  assert.deepEqual(seen[0][1].body, { email: 'a@b.c', token: 'x', lists: [] });
});

test('errorKey names every server answer', () => {
  assert.equal(errorKey({ code: 'refused' }), 'gtt.errRefused');
  assert.equal(errorKey({ code: 'other_account' }), 'gtt.errOtherAccount');
  assert.equal(errorKey({ status: 410 }), 'gtt.errExpired');
  assert.equal(errorKey({ code: 'unreachable' }), 'gtt.errUnreachable');
  assert.equal(errorKey({ code: 'invalid_request' }), 'gtt.errInvalid');
  assert.equal(errorKey(new Error('x')), 'gtt.errOther');
});

test('testRows: open tasks with a time or a repeat, with Planner\'s title, by day and time', () => {
  const times = {
    a: { date: '2026-12-05', time: '14:30', recurring: false },
    b: { date: '2026-12-05', time: '09:00', recurring: false },
    c: { date: '2026-12-04', time: null, recurring: true, series: 's1' },
    d: { date: '2026-12-04', time: null, recurring: false },
    e: { date: '2026-12-01', time: '08:00', done: true },
  };
  const known = [{ src: 'gtasks', id: 'a', title: 'Bellen' }, { src: 'clickup', id: 'b', title: 'Not this one' }];
  const rows = testRows(times, known);
  assert.deepEqual(rows.map((r) => r.id), ['c', 'b', 'a']);
  assert.equal(rows[2].title, 'Bellen');
  assert.equal(rows[1].title, null);
  assert.equal(rows[1].known, false);
  assert.equal(rows[2].known, true);
  assert.equal(testRows({ x: { title: 'Sporten', time: '20:00' } }, [])[0].title, 'Sporten');
  assert.equal(rows[0].series, 's1');
  assert.deepEqual(testCounts(times), { tasks: 4, timed: 2, recurring: 1 });
});

test('testRows: a repeat series shows once, matched to Planner by title and day', () => {
  const times = {
    x1: { title: 'Afval', date: '2026-12-06', time: '20:00', recurring: true, series: 'S' },
    x2: { title: 'Afval', date: '2026-12-13', time: '20:00', recurring: true, series: 'S' },
    x3: { title: 'Afval', date: '2026-12-20', time: '20:00', recurring: true, series: 'S' },
    y1: { title: 'Box', date: '2026-12-07', time: '20:00', recurring: true, series: 'T' },
  };
  const rows = testRows(times, [{ src: 'gtasks', id: 'pub-1', title: 'Afval', deadline: '2026-12-06' }]);
  assert.deepEqual(rows.map((r) => [r.id, r.known, r.via, r.more]), [['x1', true, 'title', 2], ['y1', false, null, 0]]);
});

test('testRows also matches the private id the Tasks API may use', () => {
  const rows = testRows({ cHJpdg: { raw: 'priv', date: '2026-12-06', time: '20:00' } }, [{ src: 'gtasks', id: 'priv', title: 'Sporten' }]);
  assert.equal(rows[0].title, 'Sporten');
});

test('connectHints: the lists of Planner\'s Google Tasks sources and the account they use most', () => {
  const accounts = [{ acct: 'main', name: 'work@x.be', main: true }, { acct: 'aextra00001', name: 'me@gmail.com' }];
  const sources = [{ type: 'gtasks', id: 'L1', acct: 'aextra00001' }, { type: 'gtasks', id: 'L2', acct: 'aextra00001' }, { type: 'gtasks', id: 'L3' }, { type: 'notion', id: 'n' }];
  assert.deepEqual(connectHints(sources, accounts), { lists: ['L1', 'L2', 'L3'], email: 'me@gmail.com' });
  assert.deepEqual(connectHints([], accounts), { lists: [], email: 'work@x.be' });
  assert.deepEqual(connectHints(null, null), { lists: [], email: '' });
});
