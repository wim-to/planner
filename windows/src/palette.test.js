// The colour tokens of index.css (docs/redesign/visual.md): every text pair keeps 4.5:1 in light and
// dark, and text on a project's or calendar's tint reads on each of Google's 11 event colours.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { GOOGLE_COLORS } from './lib/settings.js';
import { hexRgb } from './lib/googleColors.js';

const css = readFileSync(new URL('./index.css', import.meta.url), 'utf8');

function tokens(selector) {
  const start = css.indexOf(`${selector} {`);
  const body = css.slice(start, css.indexOf('\n}', start));
  const out = {};
  for (const m of body.matchAll(/--([a-z0-9-]+):\s*([^;]+);/g)) out[m[1]] = m[2].trim();
  return out;
}

const light = tokens(':root');
const dark = { ...light, ...tokens(':root[data-theme="dark"]') };

const lum = (hex) => {
  const [r, g, b] = hexRgb(hex).map((v) => {
    const c = v / 255;
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
};
const contrast = (a, b) => {
  const [x, y] = [lum(a), lum(b)].sort((p, q) => q - p);
  return (x + 0.05) / (y + 0.05);
};
/** CSS color-mix(in srgb, c p%, base). */
const mix = (c, p, base) => {
  const a = hexRgb(c);
  const b = hexRgb(base);
  return `#${a.map((v, i) => Math.round(v * p + b[i] * (1 - p)).toString(16).padStart(2, '0')).join('')}`;
};

const PAIRS = [
  ['text', 'bg'], ['text', 'surface'], ['text', 'surface-3'],
  ['text-2', 'bg'], ['text-2', 'surface'], ['text-2', 'surface-3'],
  ['accent-text', 'surface'], ['accent-text', 'surface-2'],
  ['on-accent', 'accent-strong'],
  ['on-accent-container', 'accent-container'],
  ['danger', 'surface'], ['on-danger', 'danger'], ['danger', 'danger-bg'],
  ['late-text', 'late-bg'], ['soon-text', 'soon-bg'], ['plan-text', 'plan-bg'], ['done-text', 'done-bg'],
  ['late-text', 'surface'], ['soon-text', 'surface'],
];

for (const [mode, t] of [['light', light], ['dark', dark]]) {
  test(`${mode}: every text pair keeps 4.5:1`, () => {
    for (const [fg, bg] of PAIRS) {
      const ratio = contrast(t[fg], t[bg]);
      assert.ok(ratio >= 4.5, `${fg} on ${bg}: ${ratio.toFixed(2)}`);
    }
  });

  test(`${mode}: text on a tint of each Google colour keeps 4.5:1`, () => {
    const p = parseFloat(t.tint) / 100;
    assert.ok(mode === 'light' ? p >= 0.14 && p <= 0.2 : p >= 0.3 && p <= 0.38, `tint ${t.tint}`);
    for (const [name, c] of GOOGLE_COLORS) {
      const ratio = contrast(t.text, mix(c, p, t.surface));
      assert.ok(ratio >= 4.5, `${name}: ${ratio.toFixed(2)}`);
    }
  });
}
