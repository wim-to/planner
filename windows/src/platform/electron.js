// Windows: everything goes through window.plannerAPI (electron/preload.cjs). Tokens stay in the
// main process.
export function createElectronPlatform(api, storage) {
  return {
    kind: 'windows',
    storage,
    accounts: () => api.accounts(),
    syncAccounts: () => api.syncAccounts(),
    signIn: (service, options) => api.signIn(service, options),
    pickDriveFiles: () => api.pickDriveFiles(),
    connectKey: (service, key) => api.connectKey(service, key),
    cancelSignIn: () => api.cancelSignIn(),
    signOut: (service, acct) => api.signOut(service, acct),
    async request(service, req) {
      try {
        return await api.request(service, req);
      } catch (e) {
        return { status: 0, data: { error: String((e && e.message) || e) } };
      }
    },
    openExternal: (url) => api.openExternal(url),
    setTheme: (theme) => api.setTheme(theme),
    setLocale: (lang) => api.setLocale(lang),
    onAuthChanged: (cb) => api.onAuthChanged(cb),
    onFocus: (cb) => api.onFocus(cb),
    onAway: (cb) => api.onAway(cb),
    completeSignIn: async () => null,
    setTimerState: (state) => api.setTimerState(state),
    notify: (n) => api.notify(n),
    notifyPermission: async () => 'granted',
    requestNotifyPermission: async () => 'granted',
    onNotificationClick: (cb) => api.onNotificationClick(cb),
    onTrayAction: (cb) => api.onTrayAction(cb),
    launchAction: () => api.launchAction(),
    getAutostart: () => api.getAutostart(),
    setAutostart: (value) => api.setAutostart(value),
    updateReady: () => api.updateReady(),
    onUpdateReady: (cb) => api.onUpdateReady(cb),
    installUpdate: () => api.installUpdate(),
    // The mini timer window and its "always on top" setting (device-only, kept by the main process).
    getMini: () => api.getMini(),
    setMini: (value) => api.setMini(value),
    onMiniChanged: (cb) => api.onMiniChanged(cb),
    // Calendar files and links opened with Planner: [{kind: 'ics', text} | {kind: 'link', url}].
    takeCalendarOpen: () => api.takeCalendarOpen(),
    onCalendarPending: (cb) => api.onCalendarPending(cb),
    getAlwaysOnTop: () => api.getAlwaysOnTop(),
    setAlwaysOnTop: (value) => api.setAlwaysOnTop(value),
  };
}
