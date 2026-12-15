// The names of the routines and log databases in Notion (docs/planner-spec.md, "Routines"): the
// columns, the select options and the day names, in each of the app's languages. A new database is
// made in the app's language; a chosen one is read and written in the language its columns are in,
// so a database made in Dutch keeps working when the app speaks English. Options are read in any
// language. The same table is in android/app/.../data/model/RoutineNames.kt (a test compares them).

/** Each language's names. `props`: the routines database; `log`: the log database. */
export const VOCABS = {
  nl: {
    props: { name: 'Naam', icon: 'Icoon', times: 'Tijden', repeat: 'Herhalen', days: 'Dagen', every: 'Om de', from: 'Vanaf', count: 'Aantal', period: 'Periode', always: 'Altijd inplannen', remind: 'Herinneren', keep: 'Blijven herinneren', paused: 'Gepauzeerd', hc: 'Health Connect', project: 'Project', stock: 'Voorraad', unit: 'Eenheid', per: 'Per keer', pack: 'Verpakking', warnLeft: 'Waarschuwen bij', warnDays: 'Waarschuwen dagen', minutes: 'Duur' },
    log: { name: 'Naam', routine: 'Routine', moment: 'Moment', status: 'Status', count: 'Aantal', hc: 'Health Connect' },
    repeat: { daily: 'Elke dag', days: 'Bepaalde dagen', every: 'Om de X dagen', count: 'X keer per periode' },
    period: { day: 'Dag', week: 'Week', month: 'Maand' },
    state: { done: 'Gedaan', planned: 'Ingepland', skipped: 'Overgeslagen' },
    days: ['Ma', 'Di', 'Wo', 'Do', 'Vr', 'Za', 'Zo'],
  },
  en: {
    props: { name: 'Name', icon: 'Icon', times: 'Times', repeat: 'Repeat', days: 'Days', every: 'Every', from: 'From', count: 'Count', period: 'Period', always: 'Always plan', remind: 'Remind', keep: 'Keep reminding', paused: 'Paused', hc: 'Health Connect', project: 'Project', stock: 'Stock', unit: 'Unit', per: 'Per time', pack: 'Pack size', warnLeft: 'Warn at', warnDays: 'Warn days', minutes: 'Duration' },
    log: { name: 'Name', routine: 'Routine', moment: 'Moment', status: 'Status', count: 'Count', hc: 'Health Connect' },
    repeat: { daily: 'Every day', days: 'Certain days', every: 'Every X days', count: 'X times per period' },
    period: { day: 'Day', week: 'Week', month: 'Month' },
    state: { done: 'Done', planned: 'Planned', skipped: 'Skipped' },
    days: ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'],
  },
  fr: {
    props: { name: 'Nom', icon: 'Icône', times: 'Heures', repeat: 'Répétition', days: 'Jours', every: 'Tous les', from: 'À partir du', count: 'Nombre de fois', period: 'Période', always: 'Toujours planifier', remind: 'Rappel', keep: 'Rappeler encore', paused: 'En pause', hc: 'Health Connect', project: 'Projet', stock: 'Stock', unit: 'Unité', per: 'Par prise', pack: 'Conditionnement', warnLeft: 'Alerte à', warnDays: 'Alerte jours', minutes: 'Durée' },
    log: { name: 'Nom', routine: 'Routine', moment: 'Moment', status: 'Statut', count: 'Nombre', hc: 'Health Connect' },
    repeat: { daily: 'Tous les jours', days: 'Certains jours', every: 'Tous les X jours', count: 'X fois par période' },
    period: { day: 'Jour', week: 'Semaine', month: 'Mois' },
    state: { done: 'Fait', planned: 'Planifié', skipped: 'Ignoré' },
    days: ['Lun', 'Mar', 'Mer', 'Jeu', 'Ven', 'Sam', 'Dim'],
  },
  de: {
    props: { name: 'Name', icon: 'Symbol', times: 'Uhrzeiten', repeat: 'Wiederholen', days: 'Tage', every: 'Alle', from: 'Ab', count: 'Anzahl', period: 'Zeitraum', always: 'Immer einplanen', remind: 'Erinnern', keep: 'Weiter erinnern', paused: 'Pausiert', hc: 'Health Connect', project: 'Projekt', stock: 'Vorrat', unit: 'Einheit', per: 'Pro Mal', pack: 'Packungsgröße', warnLeft: 'Warnen bei', warnDays: 'Warnen Tage', minutes: 'Dauer' },
    log: { name: 'Name', routine: 'Routine', moment: 'Zeitpunkt', status: 'Status', count: 'Anzahl', hc: 'Health Connect' },
    repeat: { daily: 'Jeden Tag', days: 'Bestimmte Tage', every: 'Alle X Tage', count: 'X-mal pro Zeitraum' },
    period: { day: 'Tag', week: 'Woche', month: 'Monat' },
    state: { done: 'Erledigt', planned: 'Eingeplant', skipped: 'Übersprungen' },
    days: ['Mo', 'Di', 'Mi', 'Do', 'Fr', 'Sa', 'So'],
  },
  es: {
    props: { name: 'Nombre', icon: 'Icono', times: 'Horas', repeat: 'Repetir', days: 'Días', every: 'Cada', from: 'Desde', count: 'Veces', period: 'Periodo', always: 'Planificar siempre', remind: 'Recordar', keep: 'Seguir recordando', paused: 'En pausa', hc: 'Health Connect', project: 'Proyecto', stock: 'Existencias', unit: 'Unidad', per: 'Por vez', pack: 'Envase', warnLeft: 'Avisar con', warnDays: 'Avisar días', minutes: 'Duración' },
    log: { name: 'Nombre', routine: 'Rutina', moment: 'Momento', status: 'Estado', count: 'Cantidad', hc: 'Health Connect' },
    repeat: { daily: 'Cada día', days: 'Ciertos días', every: 'Cada X días', count: 'X veces por periodo' },
    period: { day: 'Día', week: 'Semana', month: 'Mes' },
    state: { done: 'Hecho', planned: 'Planificado', skipped: 'Omitido' },
    days: ['Lun', 'Mar', 'Mié', 'Jue', 'Vie', 'Sáb', 'Dom'],
  },
  it: {
    props: { name: 'Nome', icon: 'Icona', times: 'Orari', repeat: 'Ripeti', days: 'Giorni', every: 'Ogni', from: 'Dal', count: 'Volte', period: 'Periodo', always: 'Pianifica sempre', remind: 'Ricorda', keep: 'Continua a ricordare', paused: 'In pausa', hc: 'Health Connect', project: 'Progetto', stock: 'Scorta', unit: 'Unità', per: 'Per volta', pack: 'Confezione', warnLeft: 'Avvisa a', warnDays: 'Avvisa giorni', minutes: 'Durata' },
    log: { name: 'Nome', routine: 'Routine', moment: 'Momento', status: 'Stato', count: 'Quantità', hc: 'Health Connect' },
    repeat: { daily: 'Ogni giorno', days: 'Alcuni giorni', every: 'Ogni X giorni', count: 'X volte per periodo' },
    period: { day: 'Giorno', week: 'Settimana', month: 'Mese' },
    state: { done: 'Fatto', planned: 'Pianificato', skipped: 'Saltato' },
    days: ['Lun', 'Mar', 'Mer', 'Gio', 'Ven', 'Sab', 'Dom'],
  },
};

/** Dutch first: the names before 2026-12-14 were Dutch only, so a tie reads as Dutch. */
export const VOCAB_LANGS = ['nl', 'en', 'fr', 'de', 'es', 'it'];

/**
 * The routine column's name before the redesign (2026-12-15, docs/redesign/step3.md section 1): the
 * select `Categorie` in each language. The one-time move renames it to the `project` column of the
 * database's language; until then a routine's project is read from it.
 */
export const LEGACY_CATEGORY = { nl: 'Categorie', en: 'Category', fr: 'Catégorie', de: 'Kategorie', es: 'Categoría', it: 'Categoria' };

/** The old category column among [names] (a database's column names), or null when it has none. */
export const legacyCategoryColumn = (names) => VOCAB_LANGS.map((l) => LEGACY_CATEGORY[l]).find((n) => (names || []).includes(n)) || null;

/** The names in [lang] (a bundled language such as "en"); Dutch for any other value. */
export const vocabFor = (lang) => VOCABS[lang] || VOCABS.nl;

/**
 * The names a database uses: the language whose columns of [kind] ("routines" or "log") it has the
 * most of, by [names] (its column names); [fallback] when none match (an empty or new database).
 */
export function detectVocab(kind, names, fallback = VOCABS.nl) {
  const have = new Set(names || []);
  let best = null;
  let score = 0;
  for (const lang of VOCAB_LANGS) {
    const v = VOCABS[lang];
    const cols = Object.values(kind === 'log' ? v.log : v.props);
    const n = cols.filter((c) => have.has(c)).length;
    if (n > score) {
      best = v;
      score = n;
    }
  }
  return best || fallback;
}

/** The key of an option [name] read in any language ([field] "repeat", "period" or "state"); [fallback] when unknown. */
export function optionKey(field, name, fallback) {
  for (const lang of VOCAB_LANGS) {
    const names = VOCABS[lang][field];
    const key = Object.keys(names).find((k) => names[k] === name);
    if (key) return key;
  }
  return fallback;
}

/** ISO day 1-7 of a day [name] in any language; 0 when unknown. */
export function dayNumber(name) {
  for (const lang of VOCAB_LANGS) {
    const i = VOCABS[lang].days.indexOf(name);
    if (i >= 0) return i + 1;
  }
  return 0;
}
