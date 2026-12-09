// The age on Google's birthdays (spec section 2, "Verjaardagen"). A birthday event has no year of
// birth, only the contact it comes from (`birthdayProperties.contact`, "people/c123"); that
// contact's birthday in Google Contacts may have the year. Read through the platform door's
// `contacts` service (people:batchGet, read only, the same sign-in as the guest suggestions).
// Years are kept in memory while the app runs. Android: data/model/Birthdays.kt.

/** At most this many contacts per people:batchGet (Google's limit). */
export const BATCH = 200;
/** Ask Google again for a contact's year after this long (a year added in Contacts shows up). */
export const YEARS_TTL_MS = 12 * 60 * 60 * 1000;

const CONTACT_RE = /^people\/[A-Za-z0-9_-]+$/;

/** The contact of a birthday event that may have a year: only real birthdays, not anniversaries. */
export function birthdayContact(item) {
  const p = item && item.birthdayProperties;
  if (!p || (p.type && p.type !== 'birthday')) return null;
  return typeof p.contact === 'string' && CONTACT_RE.test(p.contact) ? p.contact : null;
}

/** The year of birth in a People API person (its `birthdays`), the primary one first; null without one. */
export function birthYearOf(person) {
  const list = (person && person.birthdays) || [];
  const sorted = [...list].sort((a, b) => Number(!!(b.metadata && b.metadata.primary)) - Number(!!(a.metadata && a.metadata.primary)));
  for (const b of sorted) {
    const y = b && b.date && b.date.year;
    if (Number.isInteger(y) && y > 0) return y;
  }
  return null;
}

/** The age on `date`'s year, or null when there is no year or it makes no sense. */
export function ageOn(birthYear, date) {
  if (!Number.isInteger(birthYear) || !(date instanceof Date) || Number.isNaN(date.getTime())) return null;
  const age = date.getFullYear() - birthYear;
  return age >= 1 && age < 150 ? age : null;
}

/** "Jan (42)"; the title as it is without an age. */
export const titleWithAge = (title, age) => (age == null ? title : `${title} (${age})`);

/**
 * createBirthYears(request).years(acct, contacts) -> Map contact -> year|null, for one Google
 * account. A contact Google could not answer for is left out (no age); a failed call gives none.
 */
export function createBirthYears(request, now = () => Date.now()) {
  const cache = new Map();
  const keyOf = (acct, contact) => `${acct || 'main'}|${contact}`;
  return {
    async years(acct, contacts) {
      const wanted = [...new Set(contacts.filter((c) => c && CONTACT_RE.test(c)))];
      const missing = wanted.filter((c) => {
        const hit = cache.get(keyOf(acct, c));
        return !hit || now() - hit.at > YEARS_TTL_MS;
      });
      for (let i = 0; i < missing.length; i += BATCH) {
        const resourceNames = missing.slice(i, i + BATCH);
        try {
          const res = await request('contacts', { path: 'people:batchGet', query: { resourceNames, personFields: 'birthdays' }, ...(acct ? { acct } : {}) });
          const data = res && res.status >= 200 && res.status < 300 ? res.data : null;
          for (const r of (data && data.responses) || []) {
            const name = r && r.requestedResourceName;
            if (!name || !r.person) continue;
            cache.set(keyOf(acct, name), { year: birthYearOf(r.person), at: now() });
          }
        } catch {
          // No age this time (no contacts permission, offline): the birthday is shown as Google has it.
        }
      }
      const out = new Map();
      for (const c of wanted) {
        const hit = cache.get(keyOf(acct, c));
        if (hit) out.set(c, hit.year);
      }
      return out;
    },
  };
}

/** The events with an age in their title where the contact's year is known. */
export function withAges(events, years) {
  return events.map((ev) => {
    const age = ev.birthdayContact ? ageOn(years.get(ev.birthdayContact), ev.start) : null;
    return age == null ? ev : { ...ev, title: titleWithAge(ev.title, age) };
  });
}
