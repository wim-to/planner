// Every side panel ends with the shared <PanelActions> (components/ui.jsx, docs/ui-rules.md): one
// filled main action ("btn primary": Opslaan, Maken, Starten, Stoppen, Klaar) first, plain "btn"
// secondary actions (Wissen) next to it, delete and discard as the red icon at the far end. No panel
// builds those buttons anywhere else.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = fileURLToPath(new URL('.', import.meta.url));
const files = readdirSync(here).filter((f) => f.endsWith('.jsx'));
const PANEL_LABELS = /t\(\s*["'](common\.save|new\.create|common\.done|filter\.reset|timer\.start|timer\.stop|common\.cancel)["']/;

/** The parts of a source from each `open` tag to its `close` tag, with where each starts and ends. */
function regions(src, open, close) {
  const out = [];
  let at = 0;
  for (;;) {
    const start = src.indexOf(open, at);
    if (start < 0) return out;
    const c = src.indexOf(close, start);
    const end = c < 0 ? start + open.length : c + close.length;
    out.push({ start, end, text: src.slice(start, end) });
    at = end;
  }
}

/** The <PanelActions …>…</PanelActions> blocks of a source. */
export const panelBlocks = (src) => regions(src, '<PanelActions', '</PanelActions>');

/**
 * The class names of the plain <button> elements in a piece of JSX, in order. A class chosen in code
 * (`running ? "btn" : "btn primary"`) counts as "btn" when it only picks between the two allowed ones.
 */
export function buttonClasses(text) {
  return [...text.matchAll(/<button\b[^]*?className=(?:"([^"]*)"|'([^']*)'|(\{[^}]*\}))/g)].map((m) => {
    if (m[3] === undefined) return m[1] ?? m[2];
    const names = [...m[3].matchAll(/["']([^"']*)["']/g)].map((x) => x[1]);
    return names.length && names.every((n) => n === 'btn' || n === 'btn primary') ? 'btn' : `{expr}`;
  });
}

/** What breaks the rule in one block: a class other than "btn primary" / "btn", two main actions, or the main one not first. */
export function blockProblems(text) {
  const problems = [];
  const classes = buttonClasses(text);
  for (const c of classes) if (c !== 'btn primary' && c !== 'btn') problems.push(`button class "${c}"`);
  const primaries = classes.filter((c) => c === 'btn primary').length;
  if (primaries > 1) problems.push('more than one main action');
  if (primaries === 1 && classes[0] !== 'btn primary') problems.push('the main action is not first');
  const danger = /danger=\{([^]*?)\n\s{0,20}\}/.exec(text);
  if (danger && /<IconButton/.test(danger[1]) && !/icon-btn danger/.test(danger[1])) problems.push('a danger action without "icon-btn danger"');
  return problems;
}

test('every PanelActions block keeps the button hierarchy', () => {
  const problems = [];
  for (const f of files) {
    const src = readFileSync(join(here, f), 'utf8');
    for (const b of panelBlocks(src)) {
      const line = src.slice(0, b.start).split('\n').length;
      for (const p of blockProblems(b.text)) problems.push(`${f}:${line}: ${p}`);
    }
  }
  assert.deepEqual(problems, []);
});

test('no panel builds its own Opslaan, Maken, Klaar or Wissen outside PanelActions', () => {
  const problems = [];
  for (const f of files.filter((x) => x !== 'ui.jsx')) {
    const src = readFileSync(join(here, f), 'utf8');
    const blocks = panelBlocks(src);
    const panels = regions(src, '<SidePanel', '</SidePanel>');
    for (const m of src.matchAll(/<button\b/g)) {
      if (!panels.some((b) => m.index >= b.start && m.index < b.end)) continue;
      if (blocks.some((b) => m.index >= b.start && m.index < b.end)) continue;
      const tag = src.slice(m.index, src.indexOf('</button>', m.index));
      if (/className=["']btn primary["']/.test(tag) && PANEL_LABELS.test(tag)) problems.push(`${f}:${src.slice(0, m.index).split('\n').length}`);
    }
  }
  assert.deepEqual(problems, []);
});

test('the rule catches a wrong block', () => {
  assert.deepEqual(blockProblems('<PanelActions><button className="btn">a</button><button className="btn primary">b</button></PanelActions>'), ['the main action is not first']);
  assert.deepEqual(blockProblems('<PanelActions><button className="btn subtle">a</button></PanelActions>'), ['button class "btn subtle"']);
  assert.deepEqual(blockProblems('<PanelActions><button type="submit" className="btn primary">a</button><button className="btn">b</button></PanelActions>'), []);
});
