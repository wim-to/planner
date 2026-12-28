// The website: sign-in by redirect, tokens in localStorage, requests through lib/webSession.js.
// The PKCE verifier waits in `pending` (localStorage) for at most 15 minutes, so the answer still
// works when the service sends the browser back in another tab (Notion can do that through its app).
// The DOM objects are passed in so this file stays testable.
import { urlLaunchAction } from '../lib/launchAction.js';
import { createPkce, readCallback, startUrl } from '../lib/pkce.js';
import { SESSION_KEY, createWebSessions } from '../lib/webSession.js';

const VERIFIER = 'planner.pkce';
const VERIFIER_TTL = 15 * 60 * 1000;

export function createWebPlatform({ storage, pending, location, history, fetchImpl, cryptoImpl = globalThis.crypto, now = Date.now, locks = globalThis.navigator?.locks, openWindow = (...a) => window.open(...a), Channel = globalThis.BroadcastChannel }) {
  const listeners = new Set();
  const focusListeners = new Set();
  const awayListeners = new Set();
  const clickListeners = new Set();
  // The newest notifications by id, so a "Blijven herinneren" repeat can close an earlier one.
  const shownNotes = new Map();
  const N = typeof window !== 'undefined' ? window.Notification : undefined;
  const origin = location.origin;
  const sessions = createWebSessions({ storage, fetchImpl, origin, onChange: (c) => listeners.forEach((cb) => cb(c)) });
  // Another tab signed out, or in with another account: what this tab holds belongs to no one here
  // any more. It writes nothing (`ownStorage`), asks nothing (lib/webSession.js) and starts again.
  let restarting = false;
  const checkSession = () => {
    if (!sessions.stale()) return true;
    if (!restarting) {
      restarting = true;
      location.reload?.();
    }
    return false;
  };
  const ownStorage = { get: storage.get, set: (key, value) => (checkSession() ? storage.set(key, value) : undefined) };
  if (typeof window !== 'undefined') {
    const onFocus = () => checkSession() && focusListeners.forEach((cb) => cb());
    window.addEventListener('storage', (e) => (e.key === SESSION_KEY || e.key === null) && checkSession());
    window.addEventListener('focus', onFocus);
    document.addEventListener('visibilitychange', () => {
      if (document.visibilityState === 'visible') onFocus();
      else awayListeners.forEach((cb) => cb());
    });
  }
  let endPick = null;
  return {
    kind: 'web',
    storage: ownStorage,
    /** This tab starts again for another account: nothing in it can be saved any more. */
    restarting: () => restarting,
    /** Runs `fn` while no other tab does the same job; answers `busy` at once when one does. */
    alone: (name, fn, busy) => (locks ? locks.request(name, { ifAvailable: true }, (lock) => (lock ? fn() : busy)) : fn()),
    accounts: async () => sessions.accounts(),
    /** Takes every account this Google account has on the server (extra Google, Notion, ClickUp, Toggl). */
    async syncAccounts() {
      try {
        await sessions.sync();
      } catch {
        // Offline: keep what this browser has.
      }
      return sessions.accounts();
    },
    /** signIn(service, {add}): `google` without `add` is the main account; every other sign-in adds an account. */
    async signIn(service, { add = false } = {}) {
      // Every other account is kept per main Google account, so that one comes first.
      const main = service === 'google' && !add;
      if (!main && !sessions.accounts().google.connected) throw new Error('Sign-in failed (google_required)');
      const { verifier, challenge } = await createPkce(cryptoImpl);
      pending.setItem(VERIFIER, JSON.stringify({ service, verifier, at: now(), ...(main ? {} : { add: true }) }));
      location.assign(startUrl(origin, service, challenge, { extra: service === 'google' && add }));
      return new Promise(() => {});
    },
    /**
     * Google's file picker in a small window. The server's last page there sends the answer to this
     * one and closes it (worker/src/page.js, `pickedPage`). Google's pages cut the link between the
     * two windows, so a window closed by hand can't be seen: the wait ends with the next choice or
     * after 15 minutes, and the page stays usable meanwhile.
     */
    async pickDriveFiles() {
      endPick?.();
      // Opened at once, in the click itself: later the browser would block it.
      const popup = openWindow('about:blank', 'planner-drive', 'popup,width=960,height=720');
      if (!popup) throw new Error('Drive: popup_blocked');
      const { verifier, challenge } = await createPkce(cryptoImpl);
      const channel = new Channel('planner.drive');
      let timer;
      const waiting = new Promise((resolve) => {
        endPick = () => resolve(null);
        timer = setTimeout(endPick, VERIFIER_TTL);
        channel.onmessage = (e) => e.data && e.data.challenge === challenge && resolve(e.data);
      });
      const mine = endPick;
      popup.location.href = startUrl(origin, 'google', challenge, { pick: true });
      const answer = await waiting;
      clearTimeout(timer);
      channel.close();
      if (endPick === mine) endPick = null;
      if (!answer || answer.error === 'access_denied') return null;
      if (answer.error || !answer.code) throw new Error(`Drive: ${answer.error || 'invalid_callback'}`);
      if (!answer.picked_file_ids) return null;
      const response = await fetchImpl(`${origin}/auth/google/files`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ code: answer.code, state: answer.state, verifier, picked: answer.picked_file_ids }),
      });
      const data = await response.json().catch(() => ({}));
      if (response.status !== 200 || !Array.isArray(data.files)) throw new Error(`Drive: ${data.error || `HTTP ${response.status}`}`);
      return data.files;
    },
    connectKey: async (service, key) => sessions.connectKey(service, key),
    cancelSignIn: async () => {},
    signOut: async (service, acct) => sessions.signOut(service, acct),
    async request(service, req) {
      checkSession();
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
    onAway: (cb) => (awayListeners.add(cb), () => awayListeners.delete(cb)),
    // Notifications only while the page is open (spec section 6).
    setTimerState: () => {},
    notify(n) {
      if (!N || N.permission !== 'granted') return;
      // A "Blijven herinneren" repeat takes the place of the earlier notification of the same moment.
      for (const id of n.replaces || []) {
        shownNotes.get(id)?.close();
        shownNotes.delete(id);
      }
      const note = new N(n.title, { body: n.body, tag: n.id, icon: '/icon-192.png' });
      shownNotes.delete(n.id);
      shownNotes.set(n.id, note);
      while (shownNotes.size > 50) shownNotes.delete(shownNotes.keys().next().value);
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
    // The installed website's shortcuts (manifest.webmanifest) open /?open=<action>, once.
    launchAction: async () => {
      const action = urlLaunchAction(location.search);
      if (action) {
        const url = new URL(location.href);
        url.searchParams.delete('open');
        history.replaceState(null, '', url.pathname + url.search + url.hash);
      }
      return action;
    },
    getAutostart: async () => null,
    setAutostart: () => {},
    // The website is always the newest version; only the Windows app updates itself.
    updateReady: async () => null,
    onUpdateReady: () => () => {},
    installUpdate: async () => false,
    // The mini timer is a Windows window; the website has none.
    getMini: async () => false,
    setMini: () => {},
    onMiniChanged: () => () => {},
    // Only the Windows app is opened with calendar files; the website takes them by drop or paste.
    takeCalendarOpen: async () => [],
    onCalendarPending: () => () => {},
    getAlwaysOnTop: async () => null,
    setAlwaysOnTop: () => {},
    /** Redeems ?service=&code=&state= after the sign-in; returns {service, owner?} or {service, error}, or null. */
    async completeSignIn() {
      const answer = readCallback(location.search);
      if (!answer) return null;
      history.replaceState(null, '', '/');
      let saved;
      try {
        saved = JSON.parse(pending.getItem(VERIFIER) || 'null');
      } catch {
        saved = null;
      }
      pending.removeItem(VERIFIER);
      if (answer.error) return { service: answer.service, error: answer.error };
      const fresh = saved && typeof saved.at === 'number' && now() - saved.at >= 0 && now() - saved.at < VERIFIER_TTL;
      if (!fresh || saved.service !== answer.service) return { service: answer.service, error: 'verifier_missing' };
      try {
        const signed = await sessions.redeem(answer.service, answer, saved.verifier, { add: saved.add === true });
        // `owner`: whose data this browser still holds, for a main sign-in (see `mainOwner`).
        return { service: answer.service, ...(signed && signed.owner ? { owner: signed.owner } : {}) };
      } catch (e) {
        return { service: answer.service, error: String(e.message || e) };
      }
    },
  };
}
