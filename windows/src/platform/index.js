// The platform adapter: the only place the UI touches the system. Same interface on both:
//   kind                      'windows' | 'web'
//   accounts()                {google, notion, clickup: {connected, expired?, workspaceName?}}
//   syncAccounts()            takes the Notion and ClickUp sign-ins of this Google account from the
//                             Planner server (/tokens), then answers like accounts()
//   signIn(service)           Windows: resolves when signed in; web: leaves the page for the sign-in
//   cancelSignIn(), signOut(service)
//   request(service, req)     {status, data}; service google | gtasks | notion | clickup | toggl | sync | calsync | push
//   openExternal(url), setTheme(theme), setLocale(lang)
//   onAuthChanged(cb), onFocus(cb)       return an unsubscribe function
//   completeSignIn()          web: redeems a sign-in answer in the address; Windows: null
//   storage                   {get(key), set(key, value)} for the local cache (JSON)
//   getMini(), setMini(on), onMiniChanged(cb)   Windows mini timer window (web: always false)
//   getAlwaysOnTop(), setAlwaysOnTop(on)        the mini timer stays on top (web: null)
import { createElectronPlatform } from './electron.js';
import { createWebPlatform } from './web.js';
import { localJson } from './storage.js';

export function createPlatform() {
  const storage = localJson(window.localStorage);
  if (window.plannerAPI) return createElectronPlatform(window.plannerAPI, storage);
  return createWebPlatform({ storage, pending: window.localStorage, location: window.location, history: window.history, fetchImpl: window.fetch.bind(window) });
}
