// The tray icon's menu and tooltip and the taskbar's jump list (spec section 6, "Also in this release" 7). The window sends
// the timer state; the menu sends actions back. Electron-free so it is unit tested; the strings
// live here because the main process has no access to the window's translations.

const STRINGS = {
  nl: { open: 'Planner openen', mini: 'Mini Vandaag', start: 'Timer starten', stop: 'Timer stoppen', newEvent: 'Nieuwe afspraak', newTask: 'Nieuwe taak', today: 'Vandaag', autostart: 'Start bij aanmelden', quit: 'Afsluiten', idle: 'Planner', running: 'Timer loopt' },
  en: { open: 'Open Planner', mini: 'Mini Today', start: 'Start timer', stop: 'Stop timer', newEvent: 'New event', newTask: 'New task', today: 'Today', autostart: 'Start when I sign in', quit: 'Quit', idle: 'Planner', running: 'Timer running' },
  fr: { open: 'Ouvrir Planner', mini: 'Mini Aujourd’hui', start: 'Démarrer le minuteur', stop: 'Arrêter le minuteur', newEvent: 'Nouvel événement', newTask: 'Nouvelle tâche', today: 'Aujourd’hui', autostart: 'Lancer à l’ouverture de session', quit: 'Quitter', idle: 'Planner', running: 'Minuteur en cours' },
  de: { open: 'Planner öffnen', mini: 'Mini-Heute', start: 'Timer starten', stop: 'Timer stoppen', newEvent: 'Neuer Termin', newTask: 'Neue Aufgabe', today: 'Heute', autostart: 'Bei der Anmeldung starten', quit: 'Beenden', idle: 'Planner', running: 'Timer läuft' },
  es: { open: 'Abrir Planner', mini: 'Mini Hoy', start: 'Iniciar temporizador', stop: 'Detener temporizador', newEvent: 'Nuevo evento', newTask: 'Nueva tarea', today: 'Hoy', autostart: 'Iniciar al iniciar sesión', quit: 'Salir', idle: 'Planner', running: 'Temporizador en marcha' },
  it: { open: 'Apri Planner', mini: 'Mini Oggi', start: 'Avvia timer', stop: 'Ferma timer', newEvent: 'Nuovo evento', newTask: 'Nuova attività', today: 'Oggi', autostart: 'Avvia all’accesso', quit: 'Esci', idle: 'Planner', running: 'Timer in corso' },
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

/** The actions the window carries out: the tray menu's and the jump list's (sent as 'tray:action'). */
// 'tasks' (Taken, before the redesign) still opens Vandaag from an older pinned jump list.
const WINDOW_ACTIONS = ['start', 'stop', 'new-event', 'new-task', 'today', 'tasks'];

/**
 * The menu as plain items: {id, label, type?, checked?, enabled?}, grouped as Windows tray menus are:
 * open Planner first, then the timer (the running one as a line that only shows, start or stop,
 * the mini timer), then making something new, then the setting as a check mark, and Afsluiten last.
 */
function menuItems(timer, { locale, autostart, now = Date.now() }) {
  const s = strings(locale);
  const timerItems = timer.running
    ? [{ id: 'status', label: `${timer.description || s.running} · ${elapsed(now - timer.startedAt)}`, enabled: false }, { id: 'stop', label: s.stop }]
    : [{ id: 'start', label: s.start }];
  return [
    { id: 'open', label: s.open },
    { id: 'today', label: s.today },
    { type: 'separator' },
    ...timerItems,
    { id: 'mini', label: s.mini },
    { type: 'separator' },
    { id: 'new-event', label: s.newEvent },
    { id: 'new-task', label: s.newTask },
    { type: 'separator' },
    { id: 'autostart', label: s.autostart, type: 'checkbox', checked: !!autostart },
    { type: 'separator' },
    { id: 'quit', label: s.quit },
  ];
}

/**
 * The taskbar's jump list (right click on Planner): the tray's four actions in the tray's order,
 * as {id, title}. The Android launcher shortcuts (AppShortcuts.kt) use the same order.
 */
function jumpTasks(timer, locale) {
  const s = strings(locale);
  return [
    { id: 'today', title: s.today },
    timer.running ? { id: 'stop', title: s.stop } : { id: 'start', title: s.start },
    { id: 'new-event', title: s.newEvent },
    { id: 'new-task', title: s.newTask },
  ];
}

/** A jump list task starts Planner with --open=<action>; anything else on the command line is ignored. */
const OPEN_ARG = '--open=';
function openAction(argv) {
  if (!Array.isArray(argv)) return null;
  const arg = argv.find((a) => typeof a === 'string' && a.startsWith(OPEN_ARG));
  const id = arg && arg.slice(OPEN_ARG.length);
  return WINDOW_ACTIONS.includes(id) ? id : null;
}

/** A notification the window asks for, cleaned: {id, title, body} or null. */
function cleanNotification(x) {
  if (!x || typeof x !== 'object' || typeof x.id !== 'string' || typeof x.title !== 'string') return null;
  // replaces: the ids of earlier notifications this one takes the place of ("Blijven herinneren").
  const replaces = Array.isArray(x.replaces) ? x.replaces.filter((id) => typeof id === 'string').slice(0, 50).map((id) => id.slice(0, 200)) : [];
  return { id: x.id.slice(0, 200), title: x.title.slice(0, 200), body: typeof x.body === 'string' ? x.body.slice(0, 400) : '', replaces };
}

module.exports = { LANGUAGES, OPEN_ARG, WINDOW_ACTIONS, cleanNotification, cleanTimerState, jumpTasks, menuItems, openAction, tooltip };
