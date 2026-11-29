// The app's language: a synced setting (`lang`, docs/planner-spec.md section 3). "system" follows
// the language of Windows or the browser; any other value is one of the bundled translations.
// Windows and Android resolve it the same way.

/** The bundled translations, Dutch (the default) first. */
export const LANGUAGES = ['nl', 'en', 'fr', 'de', 'es', 'it'];
/** Every value the setting can have, in the order Settings offers them. */
export const LANGUAGE_CHOICES = ['system', ...LANGUAGES];
/** Each language's name in that language (the picker shows them so, whatever the app's language). */
export const LANGUAGE_NAMES = { nl: 'Nederlands', en: 'English', fr: 'Français', de: 'Deutsch', es: 'Español', it: 'Italiano' };
/** The locale dates and numbers use per language: with a region, so they follow European conventions. */
const INTL = { nl: 'nl-BE', en: 'en-GB', fr: 'fr-FR', de: 'de-DE', es: 'es-ES', it: 'it-IT' };

/** A bundled language from any locale tag ("fr-BE", "de_CH", "it"), or null. */
export function languageOf(tag) {
  const lang = String(tag || '').toLowerCase().split(/[-_]/)[0];
  return LANGUAGES.includes(lang) ? lang : null;
}

/** Any stored or synced value -> a valid setting ("system" or a bundled language; default Dutch). */
export function normalizeLang(value) {
  if (value === 'system') return 'system';
  return languageOf(value) ?? 'nl';
}

function systemTags() {
  if (typeof navigator === 'undefined') return [];
  return [...(navigator.languages || []), navigator.language].filter(Boolean);
}

/**
 * The language the screens use. "system" takes the first of the system's languages that Planner
 * has, or English when it has none of them; an unknown value reads as Dutch.
 */
export function resolveLang(lang, system = systemTags()) {
  if (lang === 'system') {
    for (const tag of system) {
      const l = languageOf(tag);
      if (l) return l;
    }
    return 'en';
  }
  return LANGUAGES.includes(lang) ? lang : 'nl';
}

/** The Intl locale (dates, weekdays, months) for a setting. */
export const intlLocale = (lang, system) => INTL[resolveLang(lang, system)];
