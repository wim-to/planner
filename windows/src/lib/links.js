// Web addresses in a long text (an event's description, a task's notes), so they can be opened.
// The Android app does the same in data/model/Links.kt.

const IN_TEXT = /(?:https:\/\/|www\.)[^\s<>"]+/gi;
const TRAILING = '.,;:!?\'")]}';

const count = (s, c) => s.split(c).length - 1;

/**
 * Splits text into plain parts ({ text }) and web addresses ({ text, url }). Only https:// and
 * www. addresses count; punctuation right after an address ends it, as a closing bracket does
 * unless the address opened one.
 */
export function splitLinks(text) {
  const parts = [];
  const s = text || '';
  let at = 0;
  for (const m of s.matchAll(IN_TEXT)) {
    let link = m[0];
    while (link && TRAILING.includes(link[link.length - 1])) {
      if (link.endsWith(')') && count(link, '(') >= count(link, ')')) break;
      link = link.slice(0, -1);
    }
    if (link.length <= 4 || link.toLowerCase() === 'https://') continue;
    if (m.index > at) parts.push({ text: s.slice(at, m.index) });
    parts.push({ text: link, url: /^www\./i.test(link) ? `https://${link}` : link });
    at = m.index + link.length;
  }
  if (at < s.length) parts.push({ text: s.slice(at) });
  return parts;
}

/** Whether text holds a web address splitLinks finds. */
export const hasLinks = (text) => splitLinks(text).some((p) => p.url);

/**
 * Whether a long text shows as text with its addresses as links, instead of as the field it is
 * typed in. Never while it is being typed in (`typing`: the field has the focus): an address that
 * appears halfway a sentence must not take the field away from under the cursor.
 */
export const showsAsLinks = (text, { readOnly = false, typing = false } = {}) => readOnly || (!typing && hasLinks(text));
