// Every list of things linked to the item in a panel (a slot's or a meeting's tasks, a task's time
// entries) is the shared LinkedSection in Panels.jsx (docs/design.md, "Linked lists"): the heading,
// one list, and the + row as its last row. Empty, only the + row: no "No tasks yet" line, no place
// icon in the heading. Same rule as LinkedSectionRuleTest on Android.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = fileURLToPath(new URL('.', import.meta.url));
const files = readdirSync(here).filter((f) => f.endsWith('.jsx'));
const HEADINGS = /t\(\s*["'](slot\.tasks|meeting\.tasks|time\.section)["']\s*\)/;

/** A heading key used anywhere but as a LinkedSection's title. */
export function offends(line) {
  return HEADINGS.test(line) && !/title=\{t\(/.test(line);
}

test('linked lists use LinkedSection', () => {
  const problems = [];
  for (const f of files) {
    readFileSync(join(here, f), 'utf8')
      .split('\n')
      .forEach((l, i) => {
        if (offends(l)) problems.push(`${f}:${i + 1}: ${l.trim()}`);
      });
  }
  assert.deepEqual(problems, []);
});

test('no empty-list sentence under a linked list', () => {
  const locales = join(here, '..', 'locales');
  for (const f of readdirSync(locales)) {
    const src = readFileSync(join(locales, f), 'utf8');
    assert.doesNotMatch(src, /'(slot|meeting)\.empty'/, f);
  }
});

test('the rule finds a hand-built heading', () => {
  assert.ok(offends('<h3 className="section-title">{t("meeting.tasks")} <PlaceIcon place="planner" /></h3>'));
  assert.ok(!offends('<LinkedSection title={t("slot.tasks")}'));
});
