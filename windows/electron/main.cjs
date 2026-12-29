// Planner for Windows: the Electron main process. It shows the one Planner window, holds the
// sign-ins (tokens.cjs, auth.cjs) and makes every network call for the window (apiRequest.cjs),
// so the page itself never sees a token and can only reach the four fixed hosts.
const { app, BrowserWindow, Menu, Notification, Tray, ipcMain, nativeImage, nativeTheme, net, protocol, safeStorage, screen, shell, systemPreferences } = require('electron');
const fs = require('fs');
const os = require('os');
const path = require('path');
const { pathToFileURL } = require('url');
const Store = require('electron-store');
const { createTokenStore } = require('./tokens.cjs');
const { createAuth } = require('./auth.cjs');
const { ACCT_RE, createApi } = require('./apiRequest.cjs');
const { withTimeout } = require('./timeoutFetch.cjs');
const { MIN, miniBounds, restoreBounds } = require('./windowState.cjs');
const { LANGUAGES, OPEN_ARG, WINDOW_ACTIONS, cleanNotification, cleanTimerState, jumpTasks, menuItems, openAction, tooltip } = require('./tray.cjs');
const { DEFAULT_COLOR, encodePNG, tint } = require('./trayIcon.cjs');
const { APP_ORIGIN, APP_SCHEME, resolveBundlePath } = require('./bundlePath.cjs');
const { createUpdater, updatesEnabled } = require('./updater.cjs');
const { openRequests, readRequest } = require('./openArgs.cjs');

// encryptionKey only obfuscates the file; the sign-ins inside are encrypted with DPAPI (tokens.cjs).
const store = new Store({ encryptionKey: 'planner-local-config-v1', defaults: { window: null, locale: 'nl', mini: false, miniPosition: null, alwaysOnTop: true } });

let mainWindow = null;
let tray = null;
let quitting = false;
let timerState = { running: false };
// The mini timer: the window shows only the timer, small and (when chosen) always on top.
let mini = store.get('mini') === true;
// Started by Windows at sign-in ("Starten bij aanmelden"): stay in the tray until opened.
const startHidden = process.argv.includes('--hidden');
// The window was last maximized and hasn't been shown yet (createWindow).
let maximizeLater = false;
// Started from the jump list (--open=…): the window takes it once it is ready ('tray:launchAction').
let launchAction = openAction(process.argv);

const tokens = createTokenStore(store, safeStorage);
const auth = createAuth({
  tokens,
  flags: { get: (key) => store.get(`flags.${key}`), set: (key, value) => store.set(`flags.${key}`, value) },
  // Only ever the sign-in server's own https address (auth.cjs).
  openBrowser: (url) => shell.openExternal(url),
  locale: () => store.get('locale') || app.getLocale(),
  onChange: (change) => mainWindow?.webContents.send('auth:changed', { ...change, accounts: auth.accounts() }),
  // Every request gives up after 30 seconds instead of waiting forever (timeoutFetch.cjs).
  fetchImpl: withTimeout((...args) => fetch(...args)),
});
const api = createApi({ auth, fetchImpl: withTimeout((...args) => net.fetch(...args)) });

// The UI is served from app://bundle/ instead of file:// (Electron security checklist).
protocol.registerSchemesAsPrivileged([
  { scheme: APP_SCHEME, privileges: { standard: true, secure: true, supportFetchAPI: true } },
]);

/** The window only ever shows the bundled UI or, during development, the Vite dev server. */
function isAppUrl(url) {
  if (typeof url !== 'string') return false;
  if (url.startsWith(`${APP_ORIGIN}/`)) return true;
  const devServer = process.env.VITE_DEV_SERVER_URL;
  return !app.isPackaged && !!devServer && url.startsWith(devServer);
}

// Every IPC message must come from the app's own page (Electron security checklist).
function isTrustedSender(event) {
  return !!event.senderFrame && isAppUrl(event.senderFrame.url);
}
function handle(channel, listener) {
  ipcMain.handle(channel, (event, ...args) => {
    if (!isTrustedSender(event)) throw new Error(`Blocked IPC from an untrusted page: ${channel}`);
    return listener(event, ...args);
  });
}
function on(channel, listener) {
  ipcMain.on(channel, (event, ...args) => {
    if (isTrustedSender(event)) listener(event, ...args);
  });
}

const assetPath = (name) => path.join(__dirname, '..', 'assets', name);
const THEME_SOURCES = { system: 'system', light: 'light', dark: 'dark' };
const background = () => (nativeTheme.shouldUseDarkColors ? '#1c1c1c' : '#f7f7f7');
// Mica (as Time Tracker) needs Windows 11 22H2 (build 22621) or later; elsewhere the window stays opaque.
const useMica = (() => {
  if (process.platform !== 'win32') return false;
  const build = Number(os.release().split('.')[2]);
  return Number.isFinite(build) && build >= 22621;
})();

function accentColor() {
  try {
    const rgba = systemPreferences.getAccentColor();
    return /^[0-9a-f]{6}/i.test(rgba) ? `#${rgba.slice(0, 6)}` : null;
  } catch {
    return null;
  }
}

function saveBounds() {
  if (!mainWindow) return;
  if (mini) {
    const { x, y } = mainWindow.getBounds();
    store.set('miniPosition', { x, y });
    return;
  }
  const maximized = maximizeLater || mainWindow.isMaximized();
  const bounds = mainWindow.isMaximized() ? mainWindow.getNormalBounds() : mainWindow.getBounds();
  store.set('window', { ...bounds, maximized });
}

function createWindow() {
  const areas = screen.getAllDisplays().map((d) => d.workArea);
  const primary = screen.getPrimaryDisplay().workArea;
  const bounds = restoreBounds(store.get('window'), [primary, ...areas.filter((a) => a !== primary)]);
  mainWindow = new BrowserWindow({
    ...bounds,
    minWidth: MIN.width,
    minHeight: MIN.height,
    ...(useMica ? { backgroundMaterial: 'mica', backgroundColor: '#00000000' } : { backgroundColor: background() }),
    autoHideMenuBar: true,
    show: false,
    icon: assetPath(process.platform === 'win32' ? 'icon.ico' : 'icon-256.png'),
    webPreferences: {
      preload: path.join(__dirname, 'preload.cjs'),
      contextIsolation: true,
      nodeIntegration: false,
      // The default since Electron 20, set explicitly so it can't be switched off by accident.
      sandbox: true,
    },
  });
  if (mini) layoutMini();
  // Maximizing also shows the window, so one started in the tray waits for the first time it is shown.
  else if (bounds.maximized) {
    maximizeLater = true;
    mainWindow.once(startHidden ? 'show' : 'ready-to-show', () => {
      maximizeLater = false;
      if (!mini) mainWindow.maximize();
    });
  }
  mainWindow.once('ready-to-show', () => {
    if (!startHidden) mainWindow.show();
  });

  // The window only ever shows the bundled UI. Links go through shell:openExternal.
  mainWindow.webContents.setWindowOpenHandler(() => ({ action: 'deny' }));
  mainWindow.webContents.on('will-navigate', (event) => event.preventDefault());
  mainWindow.webContents.on('will-attach-webview', (event) => event.preventDefault());
  // The app needs no camera, microphone, location, notifications etc. from the page.
  mainWindow.webContents.session.setPermissionRequestHandler((_wc, _permission, callback) => callback(false));
  mainWindow.webContents.session.setPermissionCheckHandler(() => false);

  const query = new URLSearchParams();
  const accent = accentColor();
  if (accent) query.set('accent', accent);
  if (useMica) query.set('mica', '1');
  if (!app.isPackaged && process.env.VITE_DEV_SERVER_URL) {
    const url = new URL(process.env.VITE_DEV_SERVER_URL);
    for (const [key, value] of query) url.searchParams.set(key, value);
    mainWindow.loadURL(url.toString());
  } else {
    mainWindow.loadURL(`${APP_ORIGIN}/index.html?${query}`);
  }

  let saveTimer = null;
  const later = () => {
    clearTimeout(saveTimer);
    saveTimer = setTimeout(saveBounds, 500);
  };
  mainWindow.on('resize', later);
  mainWindow.on('move', later);
  mainWindow.on('close', (event) => {
    saveBounds();
    // Closing keeps Planner in the tray (timer, notifications); Afsluiten in the tray menu quits.
    if (!quitting && tray) {
      event.preventDefault();
      mainWindow.hide();
    }
  });
  mainWindow.on('focus', () => mainWindow.webContents.send('window:focus'));
  // Out of sight (closed to the tray, minimized): after a while the page comes back on Kalender, today.
  mainWindow.on('hide', () => mainWindow.webContents.send('window:away'));
  mainWindow.on('minimize', () => mainWindow.webContents.send('window:away'));
  mainWindow.on('closed', () => {
    mainWindow = null;
  });
}

const workAreas = () => {
  const primary = screen.getPrimaryDisplay().workArea;
  return [primary, ...screen.getAllDisplays().map((d) => d.workArea).filter((a) => a !== primary)];
};

function layoutMini() {
  if (mainWindow.isMaximized()) mainWindow.unmaximize();
  mainWindow.setMinimumSize(300, 400);
  mainWindow.setResizable(false);
  mainWindow.setMaximizable(false);
  mainWindow.setFullScreenable(false);
  mainWindow.setBounds(miniBounds(store.get('miniPosition'), workAreas()));
  mainWindow.setAlwaysOnTop(store.get('alwaysOnTop') !== false);
}

function layoutFull() {
  mainWindow.setAlwaysOnTop(false);
  mainWindow.setResizable(true);
  mainWindow.setMaximizable(true);
  mainWindow.setFullScreenable(true);
  mainWindow.setMinimumSize(MIN.width, MIN.height);
  const b = restoreBounds(store.get('window'), workAreas());
  if (b.x != null) mainWindow.setBounds({ x: b.x, y: b.y, width: b.width, height: b.height });
  else {
    mainWindow.setSize(b.width, b.height);
    mainWindow.center();
  }
  if (b.maximized) mainWindow.maximize();
}

/** Switches between the full planner and the mini timer; the page follows through 'window:mini'. */
function setMini(value) {
  if (!mainWindow) createWindow();
  if (value === mini) return;
  saveBounds();
  mini = value;
  store.set('mini', value);
  if (value) layoutMini();
  else layoutFull();
  mainWindow.webContents.send('window:mini', value);
}

function showWindow() {
  if (!mainWindow) createWindow();
  if (mainWindow.isMinimized()) mainWindow.restore();
  mainWindow.show();
  mainWindow.focus();
}

// IPC: accounts and the network door.

const SERVICES = ['google', 'notion', 'clickup', 'toggl'];
const checkService = (service) => {
  if (!SERVICES.includes(service)) throw new Error('Unknown service');
  return service;
};
// An account of a service: missing (the main Google account, or account 0), "main" or a server id.
const checkAcct = (acct) => {
  if (acct === undefined || acct === null || acct === 'main') return acct ?? undefined;
  if (typeof acct !== 'string' || !ACCT_RE.test(acct)) throw new Error('Invalid account');
  return acct;
};
// Sign-in options: only {add: true|false} (add an account instead of the main Google sign-in).
const checkSignInOptions = (options) => {
  if (options === undefined || options === null) return {};
  if (typeof options !== 'object' || Array.isArray(options) || Object.keys(options).some((k) => k !== 'add') || (options.add !== undefined && typeof options.add !== 'boolean')) throw new Error('Invalid options');
  return { add: options.add === true };
};

handle('auth:accounts', () => auth.accounts());
// Takes every account of the main Google account from the Planner server; no input, answers like auth:accounts.
handle('auth:sync', async () => {
  try {
    await auth.sync();
  } catch {
    // Offline: keep what this PC has.
  }
  return auth.accounts();
});
handle('auth:signIn', async (_event, service, options) => {
  try {
    return await auth.signIn(checkService(service), checkSignInOptions(options));
  } finally {
    // The browser had the focus; bring the app back.
    showWindow();
  }
});
// Google's file picker in the browser, for an event's attachments; no input. The files, or null.
handle('auth:pickDriveFiles', async () => {
  try {
    return await auth.pickDriveFiles();
  } finally {
    showWindow();
  }
});
// Toggl Track: the API token the user typed (auth.cjs checks its form and asks Toggl).
handle('auth:connectKey', (_event, service, key) => {
  if (service !== 'toggl' || typeof key !== 'string' || key.length > 200) throw new Error('Invalid key');
  return auth.connectKey(service, key);
});
handle('auth:cancelSignIn', () => auth.cancelSignIn());
handle('auth:signOut', (_event, service, acct) => auth.signOut(checkService(service), checkAcct(acct)));
// apiRequest.cjs validates service, method, path, query, body and account.
handle('api:request', (_event, service, req) => api.request(service, req));

// Only web links (Notion, ClickUp, Google Calendar pages), never file:// or other protocols.
handle('shell:openExternal', (_event, url) => {
  if (typeof url !== 'string' || !/^https:\/\//i.test(url)) return;
  return shell.openExternal(url);
});

on('app:setTheme', (_event, theme) => {
  nativeTheme.themeSource = THEME_SOURCES[theme] || 'system';
  if (!useMica) mainWindow?.setBackgroundColor(background());
});

// The mini timer (device-only). Both take a boolean, nothing else.
handle('window:getMini', () => mini);
handle('window:setMini', (_event, value) => {
  if (typeof value !== 'boolean') throw new Error('Invalid value');
  setMini(value);
  return mini;
});
handle('window:getAlwaysOnTop', () => store.get('alwaysOnTop') !== false);
handle('window:setAlwaysOnTop', (_event, value) => {
  if (typeof value !== 'boolean') throw new Error('Invalid value');
  store.set('alwaysOnTop', value);
  if (mini && mainWindow) mainWindow.setAlwaysOnTop(value);
  return value;
});
on('app:setLocale', (_event, value) => {
  if (LANGUAGES.includes(value)) store.set('locale', value);
  updateTray();
});

// Tray, notifications, start at sign-in.

const autostart = () => app.getLoginItemSettings({ args: ['--hidden'] }).openAtLogin;
function setAutostart(value) {
  app.setLoginItemSettings({ openAtLogin: !!value, args: value ? ['--hidden'] : [] });
}
const locale = () => (LANGUAGES.includes(store.get('locale')) ? store.get('locale') : 'nl');

function trayAction(id) {
  if (id === 'quit') {
    quitting = true;
    app.quit();
    return;
  }
  if (id === 'autostart') {
    setAutostart(!autostart());
    updateTray();
    return;
  }
  showWindow();
  if (id === 'mini') setMini(true);
  // Planner openen, a new event, task or the Taken tab needs the full window, not the mini timer.
  if (id === 'open' || id === 'new-event' || id === 'new-task' || id === 'tasks') setMini(false);
  if (WINDOW_ACTIONS.includes(id)) mainWindow?.webContents.send('tray:action', id);
}

// The taskbar's jump list (right click on Planner): each task starts Planner with --open=<action>;
// a running Planner gets it as a second instance. Follows the language and the timer.
let jumpListShown = null;
function updateJumpList() {
  if (process.platform !== 'win32') return;
  const tasks = jumpTasks(timerState, locale());
  const key = JSON.stringify(tasks);
  if (key === jumpListShown) return;
  // During development Electron needs the app's folder first.
  const prefix = app.isPackaged ? '' : `"${app.getAppPath()}" `;
  try {
    if (app.setUserTasks(tasks.map((task) => ({ program: process.execPath, arguments: `${prefix}${OPEN_ARG}${task.id}`, title: task.title, description: task.title, iconPath: process.execPath, iconIndex: 0 })))) jumpListShown = key;
  } catch (err) {
    console.warn('Jump list not updated', err);
  }
}

// The tray icon: the app icon, or while a timer runs the calendar shape in the project's colour.
function trayImage() {
  if (!timerState.running) return nativeImage.createFromPath(assetPath('icon.ico'));
  const template = nativeImage.createFromPath(assetPath('tray-template.png'));
  if (template.isEmpty()) return nativeImage.createFromPath(assetPath('icon.ico'));
  const { width, height } = template.getSize();
  const png = encodePNG(width, height, tint(template.toBitmap(), width, height, timerState.color || DEFAULT_COLOR));
  // The template is drawn at twice the tray's 16 px, so it stays sharp at 200 % scaling.
  return nativeImage.createFromBuffer(png, { scaleFactor: 2 });
}

function updateTray() {
  updateJumpList();
  if (!tray) return;
  tray.setToolTip(tooltip(timerState, locale()));
  const template = menuItems(timerState, { locale: locale(), autostart: autostart() }).map((item) => (item.type === 'separator' ? { type: 'separator' } : { label: item.label, type: item.type || 'normal', checked: item.checked, enabled: item.enabled !== false, click: () => trayAction(item.id) }));
  tray.setContextMenu(Menu.buildFromTemplate(template));
}

function createTray() {
  tray = new Tray(trayImage());
  tray.on('click', () => showWindow());
  updateTray();
  // The tooltip and the menu's timer line show the running time.
  setInterval(() => timerState.running && updateTray(), 60000);
}

on('timer:state', (_event, state) => {
  timerState = cleanTimerState(state);
  tray?.setImage(trayImage());
  updateTray();
});
// The newest notifications by id, so a "Blijven herinneren" repeat can take one away (also from the Action Center).
const shownNotes = new Map();
on('notify:show', (_event, data) => {
  const n = cleanNotification(data);
  if (!n || !Notification.isSupported()) return;
  for (const id of n.replaces) {
    shownNotes.get(id)?.close();
    shownNotes.delete(id);
  }
  const note = new Notification({ title: n.title, body: n.body, icon: assetPath('icon-256.png') });
  shownNotes.delete(n.id);
  shownNotes.set(n.id, note);
  while (shownNotes.size > 50) shownNotes.delete(shownNotes.keys().next().value);
  note.on('click', () => {
    showWindow();
    mainWindow?.webContents.send('notify:click', n.id);
  });
  note.show();
});
handle('app:getAutostart', () => autostart());
// The jump list action Planner was started with, given once (no input).
handle('tray:launchAction', () => {
  const action = launchAction;
  launchAction = null;
  if (action === 'new-event' || action === 'new-task' || action === 'tasks') setMini(false);
  return action;
});
on('app:setAutostart', (_event, value) => {
  setAutostart(value === true);
  updateTray();
});

// Automatic updates (GitHub Releases, only the installed real app).

let updater = null;
function startUpdates() {
  if (!updatesEnabled({ isPackaged: app.isPackaged, name: app.getName(), platform: process.platform })) return;
  // Loaded only here, so the Dev build and `npm run dev` never touch it.
  const { autoUpdater } = require('electron-updater');
  updater = createUpdater({
    autoUpdater,
    send: (version) => mainWindow?.webContents.send('update:ready', version),
    log: (message) => console.warn(message),
  });
  updater.start();
}
handle('update:ready', () => (updater ? updater.ready() : null));
handle('update:install', () => {
  if (!updater || !updater.ready()) return false;
  quitting = true;
  return updater.install();
});

// Calendar files and links opened with Planner (an .ics file, a webcal:// link). The page takes
// them with calendar:take when it is ready, and again on calendar:pending.
let pendingOpen = [];
async function queueOpen(argv, cwd) {
  const reqs = openRequests(argv).map((r) => (r.kind === 'file' ? { ...r, path: path.resolve(cwd || process.cwd(), r.path) } : r));
  const read = (await Promise.all(reqs.map((r) => readRequest(r, fs.promises)))).filter(Boolean);
  if (!read.length) return;
  pendingOpen = [...pendingOpen, ...read].slice(-5);
  mainWindow?.webContents.send('calendar:pending');
}
handle('calendar:take', () => {
  const out = pendingOpen;
  pendingOpen = [];
  return out;
});

/**
 * Planner offers itself for webcal:// links only when no other app handles them, so it never takes
 * them from an app chosen before (.ics files are offered through the installer, see package.json).
 */
function offerWebcal() {
  if (process.platform !== 'win32' || !app.isPackaged) return;
  if (app.getApplicationNameForProtocol('webcal://')) return;
  app.setAsDefaultProtocolClient('webcal');
}

// App lifecycle.

if (!app.requestSingleInstanceLock()) {
  app.quit();
} else {
  app.on('second-instance', (_event, argv, workingDirectory) => {
    const action = openAction(argv);
    if (action) trayAction(action);
    else showWindow();
    queueOpen(argv, workingDirectory);
  });
  app.whenReady().then(() => {
    const distDir = path.join(__dirname, '..', 'dist');
    protocol.handle(APP_SCHEME, (request) => {
      const file = resolveBundlePath(distDir, request.url);
      if (!file) return new Response('Not found', { status: 404 });
      return net.fetch(pathToFileURL(file).toString());
    });
    createWindow();
    createTray();
    startUpdates();
    offerWebcal();
    queueOpen(process.argv, process.cwd());
    if (process.platform === 'win32') {
      systemPreferences.on('accent-color-changed', () => {
        const accent = accentColor();
        if (mainWindow && accent) mainWindow.webContents.send('appearance:accent', accent);
      });
    }
  });
}

app.on('before-quit', () => {
  quitting = true;
});
app.on('window-all-closed', () => app.quit());
