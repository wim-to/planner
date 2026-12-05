const { test } = require('node:test');
const assert = require('node:assert/strict');
const { openRequests, readRequest } = require('./openArgs.cjs');

test('an .ics file and a webcal link on the command line', () => {
  assert.deepEqual(openRequests(['C:\\Planner\\Planner.exe', '--hidden', 'C:\\Users\\wim\\Downloads\\invite.ics']), [{ kind: 'file', path: 'C:\\Users\\wim\\Downloads\\invite.ics' }]);
  assert.deepEqual(openRequests(['Planner.exe', '--allow-file-access-from-files', 'webcal://example.com/feed.ics']), [{ kind: 'link', url: 'webcal://example.com/feed.ics' }]);
});

test('everything else on the command line is ignored', () => {
  assert.deepEqual(openRequests(['Planner.exe', 'C:\\notes.txt', 'https://example.com', 'webcal://a b']), []);
  assert.deepEqual(openRequests(['invite.ics']), []);
  assert.deepEqual(openRequests(null), []);
});

test('a file is read only when it exists and is not too big', async () => {
  const files = { 'a.ics': 'BEGIN:VCALENDAR', 'big.ics': 'x'.repeat(10) };
  const fs = {
    stat: async (p) => {
      if (!(p in files)) throw new Error('ENOENT');
      return { isFile: () => true, size: p === 'big.ics' ? 2_000_000 : files[p].length };
    },
    readFile: async (p) => files[p],
  };
  assert.deepEqual(await readRequest({ kind: 'file', path: 'a.ics' }, fs), { kind: 'ics', text: 'BEGIN:VCALENDAR' });
  assert.equal(await readRequest({ kind: 'file', path: 'big.ics' }, fs), null);
  assert.equal(await readRequest({ kind: 'file', path: 'gone.ics' }, fs), null);
  assert.deepEqual(await readRequest({ kind: 'link', url: 'webcal://x' }, fs), { kind: 'link', url: 'webcal://x' });
});
