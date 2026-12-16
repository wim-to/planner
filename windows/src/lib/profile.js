// The main Google account's name and profile photo for the account button at the end of the top
// bar (Wim, 2026-12-16). Read through the platform door's `contacts` service (People API,
// `people/me`, the sign-in's `profile` scope); only the main account, never an extra one. The
// photo itself loads from Google's image server (*.googleusercontent.com, see docs/decisions.md).
// Kept on this device only (`planner.me`), so the button shows it at the next start and offline.
// Android: data/model/Profile.kt.

/** The People API read: the main account's own names and photos. */
export const ME_PATH = 'people/me';
export const ME_QUERY = { personFields: 'names,photos' };
/** This device's copy (never synced). */
export const ME_KEY = 'planner.me';

/** True for an https address on Google's image server; any other photo address is not shown. */
export function isGooglePhoto(url) {
  if (typeof url !== 'string' || url.length > 2000) return false;
  try {
    const u = new URL(url);
    return u.protocol === 'https:' && (u.hostname === 'googleusercontent.com' || u.hostname.endsWith('.googleusercontent.com'));
  } catch {
    return false;
  }
}

/** The primary entry of a People API list, else the first. */
const primary = (list) => (Array.isArray(list) ? list.find((x) => x && x.metadata && x.metadata.primary) || list[0] : null);

/**
 * `people/me` as {name, photo}: the display name, and the photo unless it is Google's own
 * placeholder (`default`), which the button replaces with the initial.
 */
export function meOf(person) {
  const name = String((primary(person && person.names) || {}).displayName || '').trim();
  const p = primary(((person && person.photos) || []).filter((x) => x && !x.default));
  const photo = p && isGooglePhoto(p.url) ? p.url : null;
  return { name: name || null, photo };
}

/** A photo address at `px` pixels: Google's "=s100" size at the end, swapped; any other address as it is. */
export function sizedPhoto(url, px) {
  if (!isGooglePhoto(url)) return null;
  return /=s\d+(-c)?$/.test(url) ? url.replace(/=s\d+(-c)?$/, `=s${px}-c`) : url;
}

/** The first letter of the name (or e-mail address), as a capital; '' without either. */
export function initialOf(name, email) {
  const s = String(name || email || '').trim();
  const first = [...s][0] || '';
  return first.toLocaleUpperCase();
}

/** This device's copy, checked: {name, photo} or null. */
export function readMe(stored) {
  if (!stored || typeof stored !== 'object') return null;
  const name = typeof stored.name === 'string' && stored.name.trim() ? stored.name.trim() : null;
  const photo = isGooglePhoto(stored.photo) ? stored.photo : null;
  return name || photo ? { name, photo } : null;
}

/** Reads the main account's name and photo through `request` (the platform door); throws when the call fails. */
export async function loadMe(request) {
  const r = await request('contacts', { method: 'GET', path: ME_PATH, query: ME_QUERY, acct: 'main' });
  if (!r || r.status !== 200) throw new Error(`people/me ${r ? r.status : 0}`);
  return meOf(r.data);
}
