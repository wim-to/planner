import { LINE_TAG, TEXT_TAG } from './planning.js';

const LINK = /<a\s[^<>]*href=(?:"([^"<>]*)"|'([^'<>]*)')[^<>]*>([^<]*(?:<(?!\/?a\b)[^<]*){0,20})<\/a>/gi;
const ITEM = /<li\b[^<>\n]*>/gi;
const BREAK = /<br\s*\/?>/gi;
const isTag = new RegExp([BREAK, LINE_TAG, TEXT_TAG].map((r) => r.source).join('|'), 'i');

const entities = (s) =>
  s
    .replace(/&nbsp;/g, ' ')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'")
    .replace(/&amp;/g, '&');

const bare = (url) => url.trim().replace(/^(https?:\/\/|mailto:)/i, '').replace(/\/$/, '');

/**
 * An event's description as text to read and edit: Google Calendar keeps what is typed there as
 * HTML. A link becomes "text (address)", or the address when the text says the same. Text without
 * markup stays as it is. Only shown: an event keeps its own description until someone changes this
 * text. Android: ReadableText.of.
 */
export function readableText(description) {
  const s = String(description || '');
  if (!isTag.test(s)) return entities(s);
  const text = s
    .replace(LINK, (_, double, single, inner) => {
      const url = double ?? single;
      const words = inner.replace(TEXT_TAG, '').replace(/\s+/g, ' ').trim();
      return !words || bare(entities(words)) === bare(entities(url)) ? url : `${words} (${url})`;
    })
    .replace(BREAK, '\n')
    .replace(ITEM, '\n• ')
    .replace(/<\/li>/gi, '')
    .replace(LINE_TAG, '\n')
    .replace(TEXT_TAG, '')
    .replace(/[ \t]+\n/g, '\n')
    .replace(/\n{3,}/g, '\n\n');
  return entities(text).trim();
}

/**
 * Text changed in the form, as the event keeps it. A description that had markup stays markup:
 * "<name@x.com>" written as it is would be taken for a tag and disappear. Android: ReadableText.stored.
 */
export function storedText(text, before) {
  const old = String(before || '');
  if (readableText(old) === old) return text;
  return text.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/\n/g, '<br>');
}
