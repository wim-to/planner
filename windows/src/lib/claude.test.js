import { test } from 'node:test';
import assert from 'node:assert/strict';
import { MCP_URL, copyText } from './claude.js';

test('the MCP address is the Planner server', () => {
  assert.equal(MCP_URL, 'https://planner.wim.to/mcp');
});

function fakeDoc(copies) {
  const added = [];
  return {
    added,
    copied: null,
    body: { appendChild: (el) => added.push(el) },
    createElement() {
      const el = { value: '', style: {}, setAttribute() {}, select() {}, remove: () => added.splice(added.indexOf(el), 1) };
      return el;
    },
    execCommand(cmd) {
      if (copies === 'throw') throw new Error('no');
      this.copied = added[0]?.value;
      return cmd === 'copy' && copies;
    },
  };
}

test('copyText copies through a hidden field and removes it again', () => {
  const doc = fakeDoc(true);
  assert.equal(copyText(MCP_URL, doc), true);
  assert.equal(doc.copied, MCP_URL);
  assert.equal(doc.added.length, 0);
});

test('copyText reports a failed copy', () => {
  assert.equal(copyText('x', fakeDoc(false)), false);
  assert.equal(copyText('x', fakeDoc('throw')), false);
  assert.equal(copyText('x', null), false);
});
