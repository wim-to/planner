// The tray icon's menu and tooltip (spec section 6, "Also in this release" 7). The window sends
// the timer state; the menu sends actions back. Electron-free so it is unit tested; the strings
// live here because the main process has no access to the window's translations.

const STRINGS = {
  nl: { open: 'Planner openen', mini: 'Mini-timer', start: 'Timer starten', stop: 'Timer stoppen', autostart: 'Starten bij aanmelden', quit: 'Afsluiten', idle: 'Planner', running: 'Timer loopt' },
  en: { open: 'Open Planner', mini: 'Mini timer', start: 'Start timer', stop: 'Stop timer', autostart: 'Start at sign-in', quit: 'Quit', idle: 'Planner', running: 'Timer running' },
  fr: { open: 'Ouvrir Planner', mini: 'Mini-minuteur', start: 'Démarrer le minuteur', stop: 'Arrêter le minuteur', autostart: 'Lancer à l’ouverture de session', quit: 'Quitter', idle: 'Planner', running: 'Minuteur en cours' },
  de: { open: 'Planner öffnen', mini: 'Mini-Timer', start: 'Timer starten', stop: 'Timer stoppen', autostart: 'Bei der Anmeldung starten', quit: 'Beenden', idle: 'Planner', running: 'Timer läuft' },
  es: { open: 'Abrir Planner', mini: 'Minitemporizador', start: 'Iniciar temporizador', stop: 'Detener temporizador', autostart: 'Iniciar al iniciar sesión', quit: 'Salir', idle: 'Planner', running: 'Temporizador en marcha' },
  it: { open: 'Apri Planner', mini: 'Mini timer', start: 'Avvia timer', stop: 'Ferma timer', autostart: 'Avvia all’accesso', quit: 'Esci', idle: 'Planner', running: 'Timer in corso' },
};
/** The languages the window can send (`app:setLocale`); the same as the window's translations. */
const LANGUAGES = Object.keys(STRINGS);
const strings = (locale) => STRINGS[locale] || STRINGS.nl;

const pad = (n) => String(n).padStart(2, '0');
function elapsed(ms) {
  const s = Math.max(0, Math.floor(ms / 1000));
  return `${Math.floor(s / 3600)}:${pad(Math.floor(s / 60) % 60)}`;
}

/** Cleans what the window says about the timer: {running, description, startedAt, color}. */
function cleanTimerState(x) {
  if (!x || typeof x !== 'object' || x.running !== true) return { running: false };
  const startedAt = Number(x.startedAt);
  return {
    running: true,
    description: typeof x.description === 'string' ? x.description.slice(0, 120) : '',
    startedAt: Number.isFinite(startedAt) ? startedAt : Date.now(),
    color: typeof x.color === 'string' && /^#[0-9a-f]{6}$/i.test(x.color) ? x.color : null,
  };
}

function tooltip(timer, locale, now = Date.now()) {
  const s = strings(locale);
  if (!timer.running) return s.idle;
  return `${s.running} ${elapsed(now - timer.startedAt)}${timer.description ? `: ${timer.description}` : ''}`;
}

/** The menu as plain items: {id, label, type?, checked?}; ids are sent to the window. */
function menuItems(timer, { locale, autostart }) {
  const s = strings(locale);
  return [
    { id: 'open', label: s.open },
    { id: 'mini', label: s.mini },
    timer.running ? { id: 'stop', label: s.stop } : { id: 'start', label: s.start },
    { type: 'separator' },
    { id: 'autostart', label: s.autostart, type: 'checkbox', checked: !!autostart },
    { type: 'separator' },
    { id: 'quit', label: s.quit },
  ];
}

/** A notification the window asks for, cleaned: {id, title, body} or null. */
function cleanNotification(x) {
  if (!x || typeof x !== 'object' || typeof x.id !== 'string' || typeof x.title !== 'string') return null;
  return { id: x.id.slice(0, 200), title: x.title.slice(0, 200), body: typeof x.body === 'string' ? x.body.slice(0, 400) : '' };
}

module.exports = { LANGUAGES, cleanNotification, cleanTimerState, menuItems, tooltip };
