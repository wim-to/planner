const { test } = require('node:test');
const assert = require('node:assert/strict');
const { createTokenStore } = require('./tokens.cjs');

function fakeStore() {
  const data = new Map();
  return { get: (k) => data.get(k), set: (k, v) => data.set(k, v), delete: (k) => data.delete(k), data };
}
const fakeSafe = (available = true) => ({
  isEncryptionAvailable: () => available,
  encryptString: (s) => Buffer.from(`enc:${Buffer.from(s).toString('hex')}`),
  decryptString: (b) => {
    const s = b.toString();
    if (!s.startsWith('enc:')) throw new Error('bad');
    return Buffer.from(s.slice(4), 'hex').toString();
  },
});

test('keeps a sign-in encrypted per service', () => {
  const store = fakeStore();
  const tokens = createTokenStore(store, fakeSafe());
  tokens.set('google', { accessToken: 'g', refreshToken: 'r', expiresAt: 5 });
  assert.deepEqual(tokens.get('google'), { accessToken: 'g', refreshToken: 'r', expiresAt: 5 });
  assert.equal(tokens.get('notion'), null);
  const raw = Buffer.from(store.data.get('auth.google'), 'base64').toString();
  assert.ok(!raw.includes('accessToken'), 'not stored as plain text');
});

test('falls back to plain storage without encryption, and removes on null', () => {
  const store = fakeStore();
  const tokens = createTokenStore(store, fakeSafe(false));
  tokens.set('clickup', { accessToken: 'c' });
  assert.equal(tokens.get('clickup').accessToken, 'c');
  tokens.set('clickup', null);
  assert.equal(tokens.get('clickup'), null);
});

test('the server accounts of a service are kept encrypted as one list', () => {
  const store = fakeStore();
  const tokens = createTokenStore(store, fakeSafe());
  assert.equal(tokens.getList('notion'), null, 'never stored');
  tokens.setList('notion', [{ acct: '0', accessToken: 'n', name: 'Werk' }, { bad: true }]);
  assert.deepEqual(tokens.getList('notion'), [{ acct: '0', accessToken: 'n', name: 'Werk' }]);
  const raw = Buffer.from(store.data.get('accounts.notion'), 'base64').toString();
  assert.ok(!raw.includes('accessToken'), 'not stored as plain text');
  tokens.setList('notion', null);
  assert.equal(tokens.getList('notion'), null);
  const plain = createTokenStore(store, fakeSafe(false));
  plain.setList('google', []);
  assert.deepEqual(plain.getList('google'), []);
});

test('an unreadable sign-in counts as signed out, unknown services are ignored', () => {
  const store = fakeStore();
  store.set('auth.notion', Buffer.from('garbage').toString('base64'));
  const tokens = createTokenStore(store, fakeSafe(), { warn: () => {} });
  assert.equal(tokens.get('notion'), null);
  tokens.set('evil', { accessToken: 'x' });
  assert.equal(store.data.size, 1);
});
