// A form inside another form is dropped by the browser, and its button sends the outer one: "Ander
// aantal" on a routine's page did nothing (audit 2026-12-23). The panels' form is PanelForm (ui.jsx).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';

const dir = fileURLToPath(new URL('.', import.meta.url));

test('only the panels and the first steps have a <form>', () => {
  const own = readdirSync(dir).filter((f) => f.endsWith('.jsx') && /<form[\s>]/.test(readFileSync(dir + f, 'utf8')));
  assert.deepEqual(own.sort(), ['Onboarding.jsx', 'ui.jsx'], 'use a <div>, type="button" and keepEnter (lib/uiHelpers.js)');
});
