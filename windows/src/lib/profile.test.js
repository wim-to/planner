import { test } from 'node:test';
import assert from 'node:assert/strict';
import { ME_KEY, initialOf, isGooglePhoto, loadMe, meOf, readMe, sizedPhoto } from './profile.js';

const PHOTO = 'https://lh3.googleusercontent.com/a/ACg8ocK123=s100';

test('meOf takes the primary name and the primary photo that is not Google’s placeholder', () => {
  const person = {
    names: [{ displayName: 'Other' }, { displayName: ' Ann Lee ', metadata: { primary: true } }],
    photos: [{ url: 'https://lh3.googleusercontent.com/a/default=s100', default: true, metadata: { primary: true } }, { url: PHOTO }],
  };
  assert.deepEqual(meOf(person), { name: 'Ann Lee', photo: PHOTO });
});

test('meOf leaves out the placeholder, photos elsewhere and missing fields', () => {
  assert.deepEqual(meOf({ photos: [{ url: PHOTO, default: true }] }), { name: null, photo: null });
  assert.deepEqual(meOf({ photos: [{ url: 'https://evil.example/me.png' }] }), { name: null, photo: null });
  assert.deepEqual(meOf({ photos: [{ url: 'http://lh3.googleusercontent.com/a/x' }] }), { name: null, photo: null });
  assert.deepEqual(meOf(null), { name: null, photo: null });
});

test('isGooglePhoto only accepts https on googleusercontent.com', () => {
  assert.equal(isGooglePhoto(PHOTO), true);
  assert.equal(isGooglePhoto('https://googleusercontent.com.evil.example/a'), false);
  assert.equal(isGooglePhoto('https://evilgoogleusercontent.com/a'), false);
  assert.equal(isGooglePhoto('javascript:alert(1)'), false);
  assert.equal(isGooglePhoto(42), false);
});

test('sizedPhoto swaps Google’s size suffix and leaves other addresses as they are', () => {
  assert.equal(sizedPhoto(PHOTO, 64), 'https://lh3.googleusercontent.com/a/ACg8ocK123=s64-c');
  assert.equal(sizedPhoto('https://lh3.googleusercontent.com/a/x=s96-c', 64), 'https://lh3.googleusercontent.com/a/x=s64-c');
  assert.equal(sizedPhoto('https://lh3.googleusercontent.com/a/x', 64), 'https://lh3.googleusercontent.com/a/x');
  assert.equal(sizedPhoto(null, 64), null);
  assert.equal(sizedPhoto('https://evil.example/x=s100', 64), null);
});

test('initialOf takes the first letter of the name, else of the e-mail address', () => {
  assert.equal(initialOf('ann lee', 'x@y.com'), 'A');
  assert.equal(initialOf('', 'émile@y.com'), 'É');
  assert.equal(initialOf(null, null), '');
  assert.equal(initialOf('😀 Joy'), '😀');
});

test('readMe checks this device’s copy', () => {
  assert.deepEqual(readMe({ name: 'Ann', photo: PHOTO }), { name: 'Ann', photo: PHOTO });
  assert.deepEqual(readMe({ name: 'Ann', photo: 'https://evil.example/x' }), { name: 'Ann', photo: null });
  assert.equal(readMe({ name: ' ' }), null);
  assert.equal(readMe('x'), null);
  assert.equal(ME_KEY, 'planner.me');
});

test('loadMe reads people/me of the main account through the door', async () => {
  const seen = [];
  const me = await loadMe(async (service, req) => {
    seen.push([service, req]);
    return { status: 200, data: { names: [{ displayName: 'Ann' }], photos: [{ url: PHOTO }] } };
  });
  assert.deepEqual(me, { name: 'Ann', photo: PHOTO });
  assert.deepEqual(seen, [['contacts', { method: 'GET', path: 'people/me', query: { personFields: 'names,photos' }, acct: 'main' }]]);
  await assert.rejects(loadMe(async () => ({ status: 0, data: null })));
});
