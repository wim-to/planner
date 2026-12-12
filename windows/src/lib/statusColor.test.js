import { test } from 'node:test';
import assert from 'node:assert/strict';
import { statusColor } from './statusColor.js';

test('Notion colour names become Notion text colours', () => {
    assert.equal(statusColor('green'), '#448361');
    assert.equal(statusColor('red_background'), '#d44c47');
    assert.equal(statusColor('default'), '#787774');
});

test('a ClickUp hex colour stays as it is; nothing or an unknown name gives null', () => {
    assert.equal(statusColor('#87909e'), '#87909e');
    assert.equal(statusColor(''), null);
    assert.equal(statusColor('sparkly'), null);
});
