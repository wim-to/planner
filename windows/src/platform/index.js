// The platform adapter: the only place the UI touches the system. Same interface on both:
//   kind                      'windows' | 'web'
//   accounts()                {google, notion, clickup, toggl: {connected, expired?, workspaceName?},
//                             list: {google, notion, clickup, toggl: [{acct, name, main?, expired?}]}}
//                             (google's list starts with the main account, acct "main"; spec
//                             section 3, "Several accounts per connection")
//   syncAccounts()            takes every account of this main Google account from the Planner
//                             server (/tokens), then answers like accounts()
//   signIn(service, {add}?)   google without add: the main account; with add: an extra Google
//                             account; notion, clickup: adds an account (one already connected is
//                             replaced). Windows: resolves when signed in ({acct, name} for an added
//                             account); web: leaves the page for the sign-in. Errors MAIN_ACCOUNT
//                             ("Dit is al je hoofdaccount"), TOO_MANY_ACCOUNTS, …google_required…
//   pickDriveFiles()          Google's file picker in the browser (web: a small window): the chosen
//                             files [{fileUrl, title, mimeType}], null when nothing was chosen
//   connectKey('toggl', key)  adds a Toggl account with its API token; KEY_REFUSED when Toggl refuses it
//   cancelSignIn()
//   signOut(service, acct?)   signOut('google'): out of the main account (this device only);
//                             otherwise disconnects that account (missing = "0") on every device
//   request(service, req)     {status, data}; service google | gtasks | notion | clickup | toggl | sync | calsync | push | gtasktimes | places;
//                             req.acct: the account (missing: the main Google account for google and
//                             gtasks, account "0" for notion, clickup and toggl; "main" = main Google)
//   openExternal(url), setTheme(theme), setLocale(lang)
//   onAuthChanged(cb), onFocus(cb), onAway(cb)   return an unsubscribe function; onAway: the
//                             window went out of sight (minimized, closed to the tray, tab hidden)
//   completeSignIn()          web: redeems a sign-in answer in the address; Windows: null
//   storage                   {get(key), set(key, value)} for the local cache (JSON)
//   getMini(), setMini(on), onMiniChanged(cb)   Windows mini timer window (web: always false)
//   getAlwaysOnTop(), setAlwaysOnTop(on)        the mini timer stays on top (web: null)
import { createElectronPlatform } from './electron.js';
import { createWebPlatform } from './web.js';
import { localJson } from './storage.js';
import { withTimeout } from '../lib/timeoutFetch.js';

export function createPlatform() {
  const storage = localJson(window.localStorage);
  if (window.plannerAPI) return createElectronPlatform(window.plannerAPI, storage);
  return createWebPlatform({ storage, pending: window.localStorage, location: window.location, history: window.history, fetchImpl: withTimeout(window.fetch.bind(window)) });
}
