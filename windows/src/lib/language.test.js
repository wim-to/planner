import { test } from 'node:test';
import assert from 'node:assert/strict';
import { LANGUAGES, LANGUAGE_CHOICES, LANGUAGE_NAMES, intlLocale, languageOf, normalizeLang, resolveLang } from './language.js';

test('every language has a name, and System comes first', () => {
  assert.deepEqual(LANGUAGE_CHOICES, ['system', 'nl', 'en', 'fr', 'de', 'es', 'it']);
  for (const l of LANGUAGES) assert.ok(LANGUAGE_NAMES[l], l);
});

test('a locale tag maps by its language subtag', () => {
  assert.equal(languageOf('fr-BE'), 'fr');
  assert.equal(languageOf('de_CH'), 'de');
  assert.equal(languageOf('nl-BE'), 'nl');
  assert.equal(languageOf('pl-PL'), null);
  assert.equal(languageOf(undefined), null);
});

test('the stored value is normalised', () => {
  assert.equal(normalizeLang('system'), 'system');
  assert.equal(normalizeLang('it'), 'it');
  assert.equal(normalizeLang('en-GB'), 'en');
  assert.equal(normalizeLang('xx'), 'nl');
  assert.equal(normalizeLang(null), 'nl');
});

test('System follows the first supported system language, else English', () => {
  assert.equal(resolveLang('system', ['pl-PL', 'de-AT', 'fr-FR']), 'de');
  assert.equal(resolveLang('system', ['es-MX']), 'es');
  assert.equal(resolveLang('system', ['pl-PL']), 'en');
  assert.equal(resolveLang('system', []), 'en');
  assert.equal(resolveLang('fr', ['de-DE']), 'fr');
  assert.equal(resolveLang('xx'), 'nl');
});

test('dates use the chosen language with a European region', () => {
  assert.equal(intlLocale('nl'), 'nl-BE');
  assert.equal(intlLocale('en'), 'en-GB');
  assert.equal(intlLocale('fr'), 'fr-FR');
  assert.equal(intlLocale('de'), 'de-DE');
  assert.equal(intlLocale('es'), 'es-ES');
  assert.equal(intlLocale('it'), 'it-IT');
  assert.equal(intlLocale('system', ['it-CH']), 'it-IT');
});
