// What a form can't show of a Notion property stays when that form saves it (audit 2026-12-23,
// round 3): the forms hold plain text, one person, one related page, one file and a start date,
// while the property may hold links, mentions, bold text, more people, pages or files, and an end.
// Android: data/model/KeepRest.kt with the same rules.

import { keepDateEnd } from './notion.js';

const textOf = (run) => run.plain_text ?? run.text?.content ?? '';

/** `run` (as Notion gave it) with only what Notion takes back; a kind it doesn't take becomes text with its link. */
function runToWrite(run) {
  const look = run.annotations ? { annotations: run.annotations } : {};
  const type = run.type || 'text';
  if (type === 'equation' && run.equation) return { type, equation: { expression: run.equation.expression }, plain_text: textOf(run), ...look };
  const m = type === 'mention' ? run.mention : null;
  if (m && (m.type === 'page' || m.type === 'database') && m[m.type]?.id) return { type, mention: { type: m.type, [m.type]: { id: m[m.type].id } }, plain_text: textOf(run), ...look };
  if (m && m.type === 'user' && m.user?.id) return { type, mention: { type: 'user', user: { id: m.user.id } }, plain_text: textOf(run), ...look };
  if (m && m.type === 'date' && m.date) return { type, mention: { type: 'date', date: m.date }, plain_text: textOf(run), ...look };
  const url = run.text?.link?.url || run.href;
  // Notion refuses a link that is no web address (a link to a place in the workspace reads as "/id").
  return { type: 'text', text: { content: textOf(run), ...(url && /^(https?|mailto):/i.test(url) ? { link: { url } } : {}) }, plain_text: textOf(run), ...look };
}

/** The part [from, to) of `run`; a mention or formula that is cut becomes plain text. */
function piece(run, from, to) {
  const s = textOf(run);
  if (from <= 0 && to >= s.length) return run;
  const content = s.slice(Math.max(0, from), to);
  return { type: 'text', text: { ...(run.type === 'text' ? run.text : {}), content }, plain_text: content, ...(run.annotations ? { annotations: run.annotations } : {}) };
}

/** `was` (Notion's rich text) with its text changed to `next`: only the part that differs is new, the rest keeps its links and looks. */
export function changedText(was, next) {
  const runs = (was || []).map(runToWrite);
  const old = runs.map(textOf).join('');
  if (!next) return [];
  let a = 0;
  while (a < old.length && a < next.length && old[a] === next[a]) a += 1;
  let z = 0;
  while (z < old.length - a && z < next.length - a && old[old.length - 1 - z] === next[next.length - 1 - z]) z += 1;
  // Never between the two halves of an emoji.
  if (a > 0 && /[\uD800-\uDBFF]/.test(old[a - 1])) a -= 1;
  if (z > 0 && /[\uDC00-\uDFFF]/.test(old[old.length - z])) z -= 1;
  const cut = (from, to) => {
    let at = 0;
    const out = [];
    for (const r of runs) {
      const len = textOf(r).length;
      if (at + len > from && at < to) out.push(piece(r, from - at, to - at));
      at += len;
    }
    return out;
  };
  const added = next.slice(a, next.length - z);
  if (runs.every(isBare)) return [{ type: 'text', text: { content: next }, plain_text: next }];
  const head = cut(0, a);
  const tail = cut(old.length - z, old.length);
  // Typed inside one piece (a bold word, a link's text): it looks as that piece does.
  const inside = runs.find((r, i) => {
    const from = runs.slice(0, i).reduce((n, x) => n + textOf(x).length, 0);
    return r.type === 'text' && from < a && old.length - z < from + textOf(r).length;
  });
  const text = { ...(inside ? inside.text : {}), content: added };
  return [...head, ...(added ? [{ type: 'text', text, plain_text: added, ...(inside?.annotations ? { annotations: inside.annotations } : {}) }] : []), ...tail];
}

/** Plain text without a link or a look of its own. */
const isBare = (run) => run.type === 'text' && !run.text.link && Object.entries(run.annotations || {}).every(([k, v]) => (k === 'color' ? v === 'default' : !v));

const sameId = (a, b) => String(a ?? '').replace(/-/g, '').toLowerCase() === String(b ?? '').replace(/-/g, '').toLowerCase();
const fileToWrite = (f) => (f.type === 'external' || f.external ? { name: f.name, type: 'external', external: { url: f.external.url } } : f);

/**
 * `props` (Notion values as a form writes them) with what `was` (the page's properties as Notion gave
 * them) holds beside what the form shows. A list with more than one item is written as it is: that is
 * an undo, which has all of it.
 */
export function keepRest(props, was) {
  const out = {};
  for (const [name, v] of Object.entries(props || {})) {
    const old = was && was[name];
    out[name] = old ? rest(v, old) : v;
  }
  return out;
}

function rest(v, old) {
  for (const type of ['title', 'rich_text']) {
    if (v[type] && v[type].length === 1 && old[type]?.length && v[type][0].text) return { ...v, [type]: changedText(old[type], textOf(v[type][0])) };
  }
  for (const type of ['people', 'relation']) {
    if (v[type] && v[type].length <= 1 && old[type]?.length > 1) return { ...v, [type]: [...v[type], ...old[type].slice(1).map((x) => ({ id: x.id })).filter((x) => !v[type].some((y) => sameId(x.id, y.id)))] };
  }
  if (v.files && v.files.length <= 1 && old.files?.length > 1) return { ...v, files: [...v.files, ...old.files.slice(1).map(fileToWrite)] };
  if (v.date) return { ...v, date: keepDateEnd(old.date, v.date) };
  return v;
}

/** What puts the properties `names` back as `was` has them: all of it, also what no form shows. */
export function restoredProps(names, was) {
  const out = {};
  for (const name of names) {
    const old = was && was[name];
    if (!old) continue;
    if (old.title?.length) out[name] = { title: old.title.map(runToWrite) };
    else if (old.rich_text?.length) out[name] = { rich_text: old.rich_text.map(runToWrite) };
    else if (old.people?.length > 1) out[name] = { people: old.people.map((x) => ({ id: x.id })) };
    else if (old.relation?.length > 1) out[name] = { relation: old.relation.map((x) => ({ id: x.id })) };
    else if (old.files?.length) out[name] = { files: old.files.map(fileToWrite) };
    else if (old.date) out[name] = { date: { ...old.date, end: old.date.end || null } };
  }
  return out;
}
