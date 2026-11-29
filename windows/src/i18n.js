// Translations: Dutch (Belgium) first, then English, French, German, Spanish and Italian. Keys are
// flat; {name} is replaced. Which language a setting means is in lib/language.js.
import nl from './locales/nl-BE.js';
import en from './locales/en-GB.js';
import fr from './locales/fr.js';
import de from './locales/de.js';
import es from './locales/es.js';
import it from './locales/it.js';
import { resolveLang } from './lib/language.js';

export { intlLocale, resolveLang } from './lib/language.js';

export const LOCALES = { nl, en, fr, de, es, it };

export function translate(lang, key, vars) {
  const table = LOCALES[resolveLang(lang)] || nl;
  const s = table[key] ?? nl[key] ?? key;
  return vars ? s.replace(/\{(\w+)\}/g, (_, k) => (vars[k] ?? '').toString()) : s;
}
