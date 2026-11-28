// Translations: Dutch (Belgium) first, English (UK) second. Keys are flat; {name} is replaced.
import nl from './locales/nl-BE.js';
import en from './locales/en-GB.js';

export const LOCALES = { nl, en };
export const intlLocale = (lang) => (lang === 'en' ? 'en-GB' : 'nl-BE');

export function translate(lang, key, vars) {
  const table = LOCALES[lang] || nl;
  const s = table[key] ?? nl[key] ?? key;
  return vars ? s.replace(/\{(\w+)\}/g, (_, k) => (vars[k] ?? '').toString()) : s;
}
