// Google Contacts as guest suggestions (spec section 4, "Gasten"): your contacts, the people you
// e-mailed ("other contacts") and, for a Google Workspace account, your organisation's directory.
// Read through the platform door's `contacts` service (https://people.googleapis.com/v1/, read
// only). Nothing is stored: the list lives in memory while the app runs. Android:
// data/model/Contacts.kt and data/api/GoogleContactsClient.kt.

import { call, isScopeError } from './google.js';

const lower = (s) => String(s || '').trim().toLowerCase();

/** At most this many pages of 1000 per kind, so a huge address book stays a quick load. */
export const MAX_PAGES = 5;
/** Load the contacts again after this long. */
export const CONTACTS_TTL_MS = 30 * 60 * 1000;

const READ = 'names,emailAddresses';

/** The three kinds: where they are read and which field of the answer holds the people. */
export const KINDS = [
  { kind: 'contacts', path: 'people/me/connections', field: 'connections', query: { personFields: READ } },
  { kind: 'directory', path: 'people:listDirectoryPeople', field: 'people', query: { readMask: READ, sources: ['DIRECTORY_SOURCE_TYPE_DOMAIN_PROFILE', 'DIRECTORY_SOURCE_TYPE_DOMAIN_CONTACT'] } },
  { kind: 'other', path: 'otherContacts', field: 'otherContacts', query: { readMask: READ } },
];

/** The primary entry of a People API list (names, emailAddresses), else the first. */
const primary = (list) => (list || []).find((x) => x && x.metadata && x.metadata.primary) || (list || [])[0];

/** One person of the People API as guests: one {email, name} per address. */
export function guestsOfPerson(person) {
  const name = ((primary(person && person.names) || {}).displayName || '').trim();
  const out = [];
  for (const e of (person && person.emailAddresses) || []) {
    const email = String((e && e.value) || '').trim();
    if (email.includes('@')) out.push({ email, name });
  }
  return out;
}

/** The lists joined, every address once; the first list with a name for an address gives it. */
export function mergeGuestLists(...lists) {
  const seen = new Map();
  for (const list of lists) {
    for (const g of list || []) {
      if (!g || !g.email) continue;
      const k = lower(g.email);
      const prev = seen.get(k);
      if (!prev) seen.set(k, { email: g.email, name: g.name || '' });
      else if (!prev.name && g.name) prev.name = g.name;
    }
  }
  return [...seen.values()];
}

/**
 * createContacts(request).load() -> {list, reauth}: the people of one Google account. `reauth`
 * is true when the sign-in is from before the contacts scopes (sign in to Google again). A kind
 * Google refuses otherwise (the directory of a personal Gmail account) is left out.
 */
export function createContacts(request) {
  async function loadKind({ path, field, query }) {
    const out = [];
    let pageToken;
    for (let page = 0; page < MAX_PAGES; page++) {
      const data = await call(request, 'contacts', { path, query: { ...query, pageSize: 1000, pageToken } });
      for (const p of (data && data[field]) || []) out.push(...guestsOfPerson(p));
      pageToken = data && data.nextPageToken;
      if (!pageToken) break;
    }
    return out;
  }
  return {
    async load() {
      const results = await Promise.all(KINDS.map((k) => loadKind(k).then((list) => ({ list }), (error) => ({ list: [], error }))));
      const reauth = results.some((r) => r.error && isScopeError(r.error));
      return { list: mergeGuestLists(...results.map((r) => r.list)), reauth };
    },
  };
}
