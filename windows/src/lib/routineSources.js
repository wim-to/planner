// Routines per project (Wim, 2026-12-16): a project reads its routines from one or more pairs of
// Notion databases (the routines and their log), as it reads tasks from task sources. Synced as
// `projects[].routineSources`: [{acct, db, log, dbTitle, logTitle, cats?}], where `cats` lists the
// categories that source takes ("" = no category) and no `cats` means all of them. A project that
// never had sources of its own uses the one shared pair `routines` as before (2026-12-15). The
// shared pair keeps pointing at the first source, for the server and older apps.
// Android: data/model/RoutineSources.kt (the same rules).

import { move as moveItem } from './listReorder.js';

/** Stands in for the project of routines while there are no projects (id ""). */
export const NO_PROJECT = Object.freeze({ id: '', name: '', color: '' });

const str = (v) => (typeof v === 'string' && v.trim() ? v : null);

/** A synced routine source as every app reads it; other keys are kept. Null for something else. */
export function normalizeRoutineSource(o) {
  if (!o || typeof o !== 'object' || Array.isArray(o)) return null;
  const out = { ...o, acct: str(o.acct) || '0', db: str(o.db), log: str(o.log), dbTitle: typeof o.dbTitle === 'string' ? o.dbTitle : '', logTitle: typeof o.logTitle === 'string' ? o.logTitle : '' };
  if (Array.isArray(o.cats)) out.cats = [...new Set(o.cats.filter((c) => typeof c === 'string').map((c) => c.trim()))];
  else delete out.cats;
  return out;
}

/** A project's `routineSources` as synced: a list (an unreadable value is an empty list, as on the phone). */
export const normalizeRoutineSources = (x) => (Array.isArray(x) ? x : []).map(normalizeRoutineSource).filter(Boolean);

/** Whether a source has both databases. */
export const sourceReady = (s) => !!(s && s.db && s.log);

/** The two databases as one key ("<db>|<log>"): sources with the same key are loaded once. */
export const sourceKey = (s) => `${s.db}|${s.log}`;

const own = (settings) => ((settings && settings.projects) || []).some((p) => Array.isArray(p.routineSources));

/**
 * Every routine source in project order: [{project, source}]. Projects that never had their own use
 * the one shared pair of `routines`: a project holding categories (`routineCats`) gets that pair for
 * those categories, and the first project (or NO_PROJECT without projects) the rest.
 */
export function routineSourcesOf(settings) {
  const projects = (settings && settings.projects) || [];
  if (own(settings)) return projects.flatMap((p) => (p.routineSources || []).map((source) => ({ project: p, source })));
  const c = settings && settings.routines;
  if (!sourceReady(c)) return [];
  const shared = { acct: c.acct || '0', db: c.db, log: c.log, dbTitle: c.dbTitle || '', logTitle: c.logTitle || '' };
  const first = projects[0] || NO_PROJECT;
  // The first project takes the rest, its own categories included: one pair, not the same databases twice.
  const byCats = projects.filter((p) => Array.isArray(p.routineCats) && p.routineCats.length && p.id !== first.id).map((p) => ({ project: p, source: { ...shared, cats: [...p.routineCats] } }));
  return [...byCats, { project: first, source: shared }];
}

/** Whether any project has a routine source with both databases. */
export const anyRoutines = (settings) => routineSourcesOf(settings).some((x) => sourceReady(x.source));

/** The distinct pairs of databases to load ({acct, db, log, dbTitle, logTitle, key}), first first. */
export function routinePairs(settings) {
  const seen = new Set();
  const out = [];
  for (const { source } of routineSourcesOf(settings)) {
    if (!sourceReady(source)) continue;
    const key = sourceKey(source);
    if (seen.has(key)) continue;
    seen.add(key);
    out.push({ acct: source.acct || '0', db: source.db, log: source.log, dbTitle: source.dbTitle || '', logTitle: source.logTitle || '', key });
  }
  return out;
}

/**
 * The project of a routine in [category] from databases [key]: the first source of those databases
 * that names the category, else the first that takes all, else the first of them (categories kept
 * from before 3.6 can't be edited any more, so a routine never vanishes for them); null: no source.
 */
export function projectOf(sources, key, category) {
  const same = (sources || []).filter((x) => sourceKey(x.source) === key);
  const cat = category || '';
  const hit = same.find((x) => Array.isArray(x.source.cats) && x.source.cats.includes(cat)) || same.find((x) => !Array.isArray(x.source.cats)) || same[0];
  return hit ? hit.project : null;
}

/** The settings with every project's sources written out (routineSourcesOf), before one of them changes. */
export function materialize(settings) {
  if (own(settings)) return settings;
  const all = routineSourcesOf(settings);
  return { ...settings, projects: settings.projects.map((p) => ({ ...p, routineSources: all.filter((x) => x.project.id === p.id).map((x) => x.source) })) };
}

const withProject = (settings, projectId, fn) => {
  const s = materialize(settings);
  return { ...s, projects: s.projects.map((p) => (p.id === projectId ? { ...p, routineSources: fn(p.routineSources || []) } : p)) };
};

/** The shared `routines` pair kept on one of the sources (its category settings stay). */
function withShared(s) {
  const ready = s.projects.flatMap((p) => p.routineSources || []).filter(sourceReady);
  const cur = s.routines || null;
  if (cur && ready.some((x) => sourceKey(x) === `${cur.db}|${cur.log}`)) return s;
  const first = ready[0];
  const cats = (cur && cur.cats) || {};
  if (first) return { ...s, routines: { acct: first.acct || '0', db: first.db, log: first.log, dbTitle: first.dbTitle || '', logTitle: first.logTitle || '', cats } };
  return { ...s, routines: Object.keys(cats).length ? { ...cur, db: null, log: null, dbTitle: '', logTitle: '' } : null };
}

/** Project [projectId] with one routine source more; the shared pair follows the first source while it has none. */
export const addRoutineSource = (settings, projectId, source) => withShared(withProject(settings, projectId, (l) => [...l, normalizeRoutineSource(source)]));

/** Project [projectId]'s source [index] changed by [fn]. */
export const updateRoutineSource = (settings, projectId, index, fn) => withProject(settings, projectId, (l) => l.map((x, i) => (i === index ? normalizeRoutineSource(fn(x)) : x)));

/** Project [projectId]'s source [index] takes only categories [cats] (empty or null: all of them). */
export const setSourceCats = (settings, projectId, index, cats) =>
  updateRoutineSource(settings, projectId, index, (x) => {
    const { cats: _old, ...rest } = x;
    return cats && cats.length ? { ...rest, cats: [...cats] } : rest;
  });

/** Project [projectId]'s source [from] moved to place [to] (the arrows). */
export const moveRoutineSource = (settings, projectId, from, to) => withProject(settings, projectId, (l) => moveItem(l, from, to));

/** Project [projectId] without its source [index]; the shared pair moves to a source still there, else goes. */
export const removeRoutineSource = (settings, projectId, index) => withShared(withProject(settings, projectId, (l) => l.filter((_, i) => i !== index)));
