// The icon set of routines and compact calendars: names, groups and search (Android: IconSearch.kt).
// The icons themselves come from lib/iconCatalog.js (generated, see scripts/gen-icons.mjs).
import { ICON_GROUPS, ICON_LANGS, ICON_ROWS } from './iconCatalog.js';

export { ICON_GROUPS };

/** Every icon key, in the catalog's order. */
export const ICON_KEYS = ICON_ROWS.map((r) => r[0]);
const BY_KEY = new Map(ICON_ROWS.map((r) => [r[0], r]));

/** Whether `key` is an icon of the set. */
export const isIcon = (key) => typeof key === 'string' && BY_KEY.has(key);

/** The two-letter language of the terms for an app language such as "nl-BE"; English when unknown. */
export function termLang(lang) {
  const l = String(lang || '').slice(0, 2).toLowerCase();
  return ICON_LANGS.includes(l) ? l : 'en';
}

const termsOf = (key, lang) => {
  const row = BY_KEY.get(key);
  return row ? row[2 + ICON_LANGS.indexOf(termLang(lang))].split(',') : [];
};

/** The name of icon `key` in `lang` ("Pil"), for tooltips and screen readers. */
export function iconName(key, lang) {
  const t = termsOf(key, lang)[0] || '';
  return t.charAt(0).toUpperCase() + t.slice(1);
}

/** The keys of `group`, in order. */
export const groupIcons = (group) => ICON_ROWS.filter((r) => r[1] === group).map((r) => r[0]);

/** Lower case without accents: "Café" → "cafe". */
export const fold = (s) => String(s || '').normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().trim();

/**
 * The icons matching `query` in `lang` and in English: every word of the query starts a word of
 * the icon's terms. Icons whose name starts with the query come first, then the catalog's order.
 * An empty query gives null (the picker then shows the groups).
 */
export function searchIcons(query, lang) {
  const words = fold(query).split(/\s+/).filter(Boolean);
  if (!words.length) return null;
  const langs = [...new Set([termLang(lang), 'en'])];
  const hits = [];
  for (const row of ICON_ROWS) {
    const terms = langs.flatMap((l) => row[2 + ICON_LANGS.indexOf(l)].split(',')).map(fold);
    const parts = terms.flatMap((t) => t.split(/[\s'-]+/));
    if (!words.every((w) => parts.some((p) => p.startsWith(w)) || terms.some((t) => t.startsWith(w)))) continue;
    const q = words.join(' ');
    hits.push({ key: row[0], rank: terms[0].startsWith(q) ? 0 : terms.some((t) => t.startsWith(q)) ? 1 : 2 });
  }
  return hits.sort((a, b) => a.rank - b.rank).map((h) => h.key);
}

/** The icons already in use (routines and compact calendars), once each, unknown keys left out. */
export function usedIcons(...lists) {
  return [...new Set(lists.flat().filter(isIcon))];
}
