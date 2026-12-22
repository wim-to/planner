// The only bridge between the Planner page and the system (window.plannerAPI). The page asks for
// accounts and for API requests by service and path; the main process adds the tokens and checks
// every request (apiRequest.cjs). No token ever reaches the page.
const { contextBridge, ipcRenderer } = require('electron');

const subscribe = (channel) => (callback) => {
  const listener = (_event, data) => callback(data);
  ipcRenderer.on(channel, listener);
  return () => ipcRenderer.removeListener(channel, listener);
};

contextBridge.exposeInMainWorld('plannerAPI', {
  accounts: () => ipcRenderer.invoke('auth:accounts'),
  syncAccounts: () => ipcRenderer.invoke('auth:sync'),
  signIn: (service, options) => ipcRenderer.invoke('auth:signIn', service, options),
  pickDriveFiles: () => ipcRenderer.invoke('auth:pickDriveFiles'),
  connectKey: (service, key) => ipcRenderer.invoke('auth:connectKey', service, key),
  cancelSignIn: () => ipcRenderer.invoke('auth:cancelSignIn'),
  signOut: (service, acct) => ipcRenderer.invoke('auth:signOut', service, acct),
  request: (service, req) => ipcRenderer.invoke('api:request', service, req),
  openExternal: (url) => ipcRenderer.invoke('shell:openExternal', url),
  setTheme: (theme) => ipcRenderer.send('app:setTheme', theme),
  setLocale: (locale) => ipcRenderer.send('app:setLocale', locale),
  onAuthChanged: subscribe('auth:changed'),
  onFocus: subscribe('window:focus'),
  onAway: subscribe('window:away'),
  onAccentColorChanged: subscribe('appearance:accent'),
  setTimerState: (state) => ipcRenderer.send('timer:state', state),
  notify: (notification) => ipcRenderer.send('notify:show', notification),
  onNotificationClick: subscribe('notify:click'),
  onTrayAction: subscribe('tray:action'),
  launchAction: () => ipcRenderer.invoke('tray:launchAction'),
  getAutostart: () => ipcRenderer.invoke('app:getAutostart'),
  setAutostart: (value) => ipcRenderer.send('app:setAutostart', value),
  updateReady: () => ipcRenderer.invoke('update:ready'),
  onUpdateReady: subscribe('update:ready'),
  installUpdate: () => ipcRenderer.invoke('update:install'),
  getMini: () => ipcRenderer.invoke('window:getMini'),
  setMini: (value) => ipcRenderer.invoke('window:setMini', value),
  onMiniChanged: subscribe('window:mini'),
  takeCalendarOpen: () => ipcRenderer.invoke('calendar:take'),
  onCalendarPending: subscribe('calendar:pending'),
  getAlwaysOnTop: () => ipcRenderer.invoke('window:getAlwaysOnTop'),
  setAlwaysOnTop: (value) => ipcRenderer.invoke('window:setAlwaysOnTop', value),
});
