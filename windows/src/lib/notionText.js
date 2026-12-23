// Text as Notion takes it in a request. Android: data/model/NotionText.kt.

/** Notion takes at most this many characters in one piece of text. */
export const TEXT_MAX = 2000;

/** Text pieces as Notion takes them: at most TEXT_MAX characters each, without the fields it only gives. */
function sentRuns(runs) {
  return runs.flatMap(({ plain_text: _p, href: _h, ...run }) => {
    const s = run.text?.content;
    if (typeof s !== 'string' || s.length <= TEXT_MAX) return [run];
    const parts = [];
    for (let i = 0; i < s.length; ) {
      let end = Math.min(s.length, i + TEXT_MAX);
      // Never between the two halves of an emoji.
      if (end < s.length && /[\uD800-\uDBFF]/.test(s[end - 1])) end -= 1;
      parts.push({ ...run, text: { ...run.text, content: s.slice(i, end) } });
      i = end;
    }
    return parts;
  });
}

/** Every property as it is sent to Notion. */
export function sentProps(props) {
  return Object.fromEntries(Object.entries(props || {}).map(([k, v]) => {
    const type = v && ['title', 'rich_text'].find((x) => Array.isArray(v[x]));
    return [k, type ? { ...v, [type]: sentRuns(v[type]) } : v];
  }));
}
