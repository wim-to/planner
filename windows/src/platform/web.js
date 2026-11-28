// The website: sign-in by redirect (PKCE verifier kept in sessionStorage), tokens in localStorage,
// requests through lib/webSession.js. The DOM objects are passed in so this file stays testable.
import { createPkce, readCallback, startUrl } from '../lib/pkce.js';
import { createWebSessions, LINKED } from '../lib/webSession.js';

const VERIFIER = 'planner.pkce';

export function createWebPlatform({ storage, session, location, history, fetchImpl, cryptoImpl = globalThis.crypto }) {
  const listeners = new Set();
  const focusListeners = new Set();
  const clickListeners = new Set();
  const N = typeof window !== 'undefined' ? window.Notification : undefined;
  const origin = location.origin;
  const sessions = createWebSessions({ storage, fetchImpl, origin, onChange: (c) => listeners.forEach((cb) => cb(c)) });
  if (typeof window !== 'undefined') {
    window.addEventListener('focus', () => focusListeners.forEach((cb) => cb()));
    document.addEventListener('visibilitychange', () => {
      if (document.visibilityState === 'visible') focusListeners.forEach((cb) => cb());
    });
  }
  return {
    kind: 'web',
    storage,
    accounts: async () => sessions.accounts(),
    /** Takes the Notion and ClickUp sign-ins this Google account has on the server. */
    async syncAccounts() {
      try {
        await sessions.sync();
      } catch {
        // Offline: keep what this browser has.
      }
      return sessions.accounts();
    },
    async signIn(service) {
      // Notion and ClickUp are kept per Google account, so Google comes first.
      if (LINKED.includes(service) && !sessions.accounts().google.connected) throw new Error('Sign-in failed (google_required)');
      const { verifier, challenge } = await createPkce(cryptoImpl);
      session.setItem(VERIFIER, JSON.stringify({ service, verifier }));
      location.assign(startUrl(origin, service, challenge));
      return new Promise(() => {});
    },
    cancelSignIn: async () => {},
    signOut: async (service) => sessions.signOut(service),
    async request(service, req) {
      try {
        return await sessions.request(service, req);
      } catch (e) {
        return { status: 0, data: { error: String((e && e.message) || e) } };
      }
    },
    openExternal: async (url) => {
      if (/^https:\/\//.test(url)) window.open(url, '_blank', 'noopener,noreferrer');
    },
    setTheme: () => {},
    setLocale: () => {},
    onAuthChanged: (cb) => (listeners.add(cb), () => listeners.delete(cb)),
    onFocus: (cb) => (focusListeners.add(cb), () => focusListeners.delete(cb)),
    // Notifications only while the page is open (spec section 6).
    setTimerState: () => {},
    notify(n) {
      if (!N || N.permission !== 'granted') return;
      const note = new N(n.title, { body: n.body, tag: n.id, icon: '/icon-192.png' });
      note.onclick = () => {
        window.focus();
        clickListeners.forEach((cb) => cb(n.id));
        note.close();
      };
    },
    notifyPermission: async () => (N ? N.permission : 'unsupported'),
    requestNotifyPermission: async () => (N ? N.requestPermission() : 'unsupported'),
    onNotificationClick: (cb) => (clickListeners.add(cb), () => clickListeners.delete(cb)),
    onTrayAction: () => () => {},
    getAutostart: async () => null,
    setAutostart: () => {},
    // The website is always the newest version; only the Windows app updates itself.
    updateReady: async () => null,
    onUpdateReady: () => () => {},
    installUpdate: async () => false,
    /** Redeems ?service=&code=&state= after the sign-in; returns {service} or {service, error}, or null. */
    async completeSignIn() {
      const answer = readCallback(location.search);
      if (!answer) return null;
      history.replaceState(null, '', '/');
      let saved;
      try {
        saved = JSON.parse(session.getItem(VERIFIER) || 'null');
      } catch {
        saved = null;
      }
      session.removeItem(VERIFIER);
      if (answer.error) return { service: answer.service, error: answer.error };
      if (!saved || saved.service !== answer.service) return { service: answer.service, error: 'verifier_missing' };
      try {
        await sessions.redeem(answer.service, answer, saved.verifier);
        return { service: answer.service };
      } catch (e) {
        return { service: answer.service, error: String(e.message || e) };
      }
    },
  };
}
