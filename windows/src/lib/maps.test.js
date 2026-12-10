import { test } from 'node:test';
import assert from 'node:assert/strict';
import { placeUrl } from './maps.js';

test('a place opens a Google Maps search for its text', () => {
  assert.equal(placeUrl('Grote Markt 1, Brugge'), 'https://www.google.com/maps/search/?api=1&query=Grote%20Markt%201%2C%20Brugge');
});

test('an empty place opens nothing', () => {
  assert.equal(placeUrl(''), null);
  assert.equal(placeUrl('   '), null);
  assert.equal(placeUrl(undefined), null);
});

test('a web address opens itself', () => {
  assert.equal(placeUrl(' https://meet.google.com/abc-defg-hij '), 'https://meet.google.com/abc-defg-hij');
});

test('an http address or text with a link in it is searched', () => {
  assert.match(placeUrl('http://example.com'), /^https:\/\/www\.google\.com\/maps\/search\//);
  assert.match(placeUrl('Office, see https://x.be'), /^https:\/\/www\.google\.com\/maps\/search\//);
});
