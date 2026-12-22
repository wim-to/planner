// Guests of an event you organize: the chips in the Afspraak form, the suggestions while typing and
// the attendees list written to Google (spec section 4, "Gasten"). Android: data/model/Guests.kt.

import { fold } from './commands.js';

const EMAIL = /^[^\s@,;<>()"]+@[^\s@,;<>()"]+\.[^\s@,;<>()"]{2,}$/;

const lower = (s) => String(s || '').trim().toLowerCase();

/** A plausible e-mail address (something@domain.tld, no spaces). */
export const isEmail = (s) => EMAIL.test(String(s || '').trim());

/** The guests of an event as the form edits them: [{email, name}], without you and rooms. */
export const guestsOf = (attendees) => (attendees || []).filter((a) => !a.self && !a.resource && a.email).map((a) => ({ email: a.email, name: a.displayName || '', ...(a.optional ? { optional: true } : {}) }));

/** May the guest list be edited: a new event, one you organize, or one without guests. */
export const canEditGuests = ({ isNew, organizerSelf, hasGuests }) => !!isNew || !!organizerSelf || !hasGuests;

/**
 * Adds the addresses in `text` (split on commas, semicolons, spaces; "Name <a@b.be>" works too).
 * Invalid ones stay in `rest`; duplicates and your own addresses (`own`) are skipped.
 * `known` gives the names of guests seen before.
 */
export function addGuests(list, text, { own = [], known = [] } = {}) {
  const out = [...list];
  const have = new Set(out.map((g) => lower(g.email)));
  const mine = new Set(own.map(lower));
  const names = new Map(known.map((g) => [lower(g.email), g.name || '']));
  const rest = [];
  const parts = [];
  // "Name <address>" up to the previous comma or semicolon; the rest word by word.
  const loose = String(text || '').replace(/([^,;<>]*)<([^<>]*)>/g, (_, name, email) => {
    parts.push({ email: email.trim(), name: name.trim().replace(/^"(.*)"$/, '$1') });
    return ' ';
  });
  for (const word of loose.split(/[\s,;<>]+/).filter(Boolean)) parts.push({ email: word, name: '', raw: word });
  for (const part of parts) {
    if (!isEmail(part.email)) {
      rest.push(part.raw || part.email);
      continue;
    }
    const k = lower(part.email);
    if (have.has(k) || mine.has(k)) continue;
    have.add(k);
    out.push({ email: part.email, name: part.name || names.get(k) || '' });
  }
  return { list: out, rest: rest.join(' ') };
}

export const removeGuest = (list, email) => list.filter((g) => lower(g.email) !== lower(email));

/** `list` with the guest at `email` optional or not. */
export const setOptional = (list, email, optional) => list.map((g) => (lower(g.email) === lower(email) ? { email: g.email, name: g.name, ...(optional ? { optional: true } : {}) } : g));

/** Did the set of guest addresses (case ignored), or who is optional, change? */
export function guestsChanged(before, after) {
  const key = (g) => `${lower(g.email)}${g.optional ? ' optional' : ''}`;
  const a = new Set((before || []).map(key));
  const b = new Set((after || []).map(key));
  return a.size !== b.size || [...a].some((e) => !b.has(e));
}

/** Every guest seen in the loaded events, once, with the first name found. */
export function knownGuests(events) {
  const seen = new Map();
  for (const ev of events || []) {
    for (const a of ev.attendees || []) {
      if (a.self || a.resource || !a.email) continue;
      const k = lower(a.email);
      const prev = seen.get(k);
      if (!prev) seen.set(k, { email: a.email, name: a.displayName || '' });
      else if (!prev.name && a.displayName) prev.name = a.displayName;
    }
  }
  return [...seen.values()];
}

/** Known guests matching `query` (name or address), minus `exclude`; address or name starting with it first. */
export function suggestGuests(known, query, { exclude = [], own = [], limit = 5 } = {}) {
  const q = fold(query).trim();
  if (!q) return [];
  const skip = new Set([...exclude.map((g) => lower(g.email || g)), ...own.map(lower)]);
  const scored = [];
  for (const g of known) {
    if (skip.has(lower(g.email))) continue;
    const email = fold(g.email);
    const name = fold(g.name);
    if (!email.includes(q) && !name.includes(q)) continue;
    const first = email.startsWith(q) || name.startsWith(q) || name.split(/\s+/).some((w) => w.startsWith(q));
    scored.push({ g, s: first ? 0 : 1 });
  }
  return scored
    .sort((a, b) => a.s - b.s || (a.g.name || a.g.email).localeCompare(b.g.name || b.g.email))
    .slice(0, limit)
    .map((x) => x.g);
}

/**
 * The attendees to write: kept entries exactly as Google has them (response and all), you and
 * rooms always kept, new guests as {email, displayName?}. `before`: the attendees the form opened with.
 * Only what changed since is written: a guest added on another device, or on the series and not on
 * this occurrence, stays (audit 2026-12-22, round 16).
 */
export function mergeAttendees(raw, guests, before = null) {
  const want = new Map((guests || []).map((g) => [lower(g.email), g]));
  if (before) {
    const had = new Map(guestsOf(before).map((g) => [lower(g.email), g]));
    const there = new Map(guestsOf(raw).map((g) => [lower(g.email), g]));
    for (const [k, g] of there) {
      if (!had.has(k) && !want.has(k)) want.set(k, g);
      const w = want.get(k);
      if (w && had.has(k) && !!had.get(k).optional === !!w.optional) want.set(k, { ...w, optional: !!g.optional });
    }
    for (const k of had.keys()) if (!there.has(k)) want.delete(k);
  }
  const out = [];
  const kept = new Set();
  for (const a of raw || []) {
    const k = lower(a.email);
    if (a.self || a.resource || want.has(k)) {
      const g = a.self || a.resource ? null : want.get(k);
      out.push(g && !!g.optional !== !!a.optional ? { ...a, optional: !!g.optional } : a);
      kept.add(k);
    }
  }
  for (const [k, g] of want) {
    if (kept.has(k)) continue;
    out.push({ email: g.email, ...(g.name ? { displayName: g.name } : {}), ...(g.optional ? { optional: true } : {}) });
  }
  return out;
}
