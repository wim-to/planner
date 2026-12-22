// Where the routines come from (2026-12-16): every project's own pairs of Notion databases
// (synced `projects[].routineSources`, several per project), or, while no project has any, the one
// shared `routines` pair split over the projects by category. The same rules as the phone's
// data/model/RoutineSources.kt (RoutineSources.of, pairs, projectOf).

/** Stands in for the project of routines while there are no projects (id ""). */
export const NO_PROJECT = Object.freeze({ id: '', name: '', color: '' });

const str = (v) => (typeof v === 'string' && v.trim() ? v.trim() : null);

/** One routine source as stored ({acct, db, log, dbTitle, logTitle, cats}); cats null: all categories. */
export function normalizeSource(o) {
  const s = o && typeof o === 'object' ? o : {};
  return {
    acct: str(s.acct) || '0',
    db: str(s.db),
    log: str(s.log),
    dbTitle: typeof s.dbTitle === 'string' ? s.dbTitle : '',
    logTitle: typeof s.logTitle === 'string' ? s.logTitle : '',
    cats: Array.isArray(s.cats) ? [...new Set(s.cats.filter((c) => typeof c === 'string').map((c) => c.trim()))] : null,
  };
}

/** Both databases are set. */
export const sourceReady = (s) => !!(s && s.db && s.log);

/** The two databases as one key ("<db>|<log>"): sources with the same key are loaded once. */
export const sourceKey = (s) => `${s.db}|${s.log}`;

/**
 * Every routine source in project order, as [{project, source}]. Projects that never had their own
 * (`routineSources` missing on every project) use the shared `routines` pair: a project holding
 * categories (`routineCats`) gets that pair for those categories, the first project the rest.
 */
export function routineSources(settings) {
  const projects = Array.isArray(settings && settings.projects) ? settings.projects.filter((p) => p && typeof p === 'object') : [];
  if (projects.some((p) => Array.isArray(p.routineSources))) {
    return projects.flatMap((p) => (Array.isArray(p.routineSources) ? p.routineSources : []).map((s) => ({ project: p, source: normalizeSource(s) })));
  }
  const c = normalizeSource(settings && settings.routines);
  if (!sourceReady(c)) return [];
  const shared = { ...c, cats: null };
  const rest = { project: projects[0] || NO_PROJECT, source: shared };
  const byCats = projects
    .filter((p) => Array.isArray(p.routineCats) && p.routineCats.length && p.id !== rest.project.id)
    .map((p) => ({ project: p, source: { ...shared, cats: [...p.routineCats] } }));
  return [...byCats, rest];
}

/** The distinct pairs of databases to load ({acct, db, log, key}), in project order. */
export function routinePairs(sources) {
  const seen = new Set();
  const out = [];
  for (const { source } of sources) {
    if (!sourceReady(source)) continue;
    const key = sourceKey(source);
    if (seen.has(key)) continue;
    seen.add(key);
    out.push({ acct: source.acct, db: source.db, log: source.log, key });
  }
  return out;
}

/**
 * The project of a routine in [category] from the databases [key]: the first source of those
 * databases that names the category, else the first that takes all, else the
 * first (as in the apps: a routine is never left out); null: no source has them.
 */
export function projectOf(sources, key, category) {
  const same = sources.filter((s) => sourceReady(s.source) && sourceKey(s.source) === key);
  const cat = category || '';
  const hit = same.find((s) => Array.isArray(s.source.cats) && s.source.cats.includes(cat)) || same.find((s) => s.source.cats == null) || same[0];
  return hit ? hit.project : null;
}
