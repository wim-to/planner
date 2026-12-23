// Agendasynchronisatie (spec section 6): the settings (key `calsync` in the synced settings, field
// names as in the owner's Apps Script) and the calls to the server, which does the copying
// (worker/src/calsync.js). Desktop and web only.

export const FREQUENCIES = [0, 15, 30, 60, 1440];
export const EVENT_COLORS = ['1', '2', '3', '4', '5', '6', '7', '8', '9', '10', '11'];
export const TAG_RE = /Sync-\d+:/;

export const newSource = (id) => ({
  id,
  skipFreeEvents: true,
  syncMode: 'full',
  titleMode: 'keep',
  titleContent: '',
  stripDescription: false,
  stripLocation: false,
  stripAttachments: false,
  color: '',
  transparencyOverride: '',
  visibilityOverride: '',
  bufferBeforeH: 0,
  bufferBeforeM: 0,
  bufferAfterH: 0,
  bufferAfterM: 0,
});

/** A fresh label: `Sync-` and five random digits, then a colon. */
export const randomTag = (rand = Math.random) => `Sync-${String(Math.floor(rand() * 100000)).padStart(5, '0')}:`;

/** The sync label already used in a calendar's events (copies made earlier), or null. */
export function findTag(events) {
  for (const e of events || []) {
    const m = TAG_RE.exec(`${e.description || ''}\n${e.title || ''}`);
    if (m) return m[0];
  }
  return null;
}

const num = (v, min, max, fallback) => {
  const n = parseInt(v, 10);
  return Number.isFinite(n) ? Math.min(max, Math.max(min, n)) : fallback;
};
const pick = (v, allowed, fallback) => (allowed.includes(v) ? v : fallback);

function normalizeSource(s) {
  if (!s || typeof s !== 'object' || typeof s.id !== 'string' || !s.id) return null;
  const d = newSource(s.id);
  return {
    ...s,
    syncMode: pick(s.syncMode, ['full', 'private', 'custom'], d.syncMode),
    skipFreeEvents: s.skipFreeEvents !== false,
    titleMode: pick(s.titleMode, ['keep', 'prefix', 'replace'], d.titleMode),
    titleContent: typeof s.titleContent === 'string' ? s.titleContent : '',
    stripDescription: s.stripDescription === true,
    stripLocation: s.stripLocation === true,
    stripAttachments: s.stripAttachments === true,
    color: EVENT_COLORS.includes(String(s.color)) ? String(s.color) : '',
    transparencyOverride: pick(s.transparencyOverride, ['', 'busy', 'free'], ''),
    visibilityOverride: pick(s.visibilityOverride, ['', 'source', 'private', 'public'], ''),
    bufferBeforeH: num(s.bufferBeforeH, 0, 24, 0),
    bufferBeforeM: num(s.bufferBeforeM, 0, 59, 0),
    bufferAfterH: num(s.bufferAfterH, 0, 24, 0),
    bufferAfterM: num(s.bufferAfterM, 0, 59, 0),
  };
}

/** The `calsync` settings, cleaned; unknown fields stay. */
export function normalizeCalsync(c) {
  const x = c && typeof c === 'object' ? c : {};
  return {
    ...x,
    frequency: FREQUENCIES.includes(Number(x.frequency)) ? Number(x.frequency) : 0,
    jobs: (Array.isArray(x.jobs) ? x.jobs : [])
      .filter((j) => j && typeof j === 'object')
      .map((j) => ({
        ...j,
        DESTINATION_CALENDAR_ID: typeof j.DESTINATION_CALENDAR_ID === 'string' ? j.DESTINATION_CALENDAR_ID : '',
        SYNC_DAYS: num(j.SYNC_DAYS, 1, 365, 90),
        SYNC_TAG: typeof j.SYNC_TAG === 'string' && TAG_RE.test(j.SYNC_TAG) ? j.SYNC_TAG : randomTag(),
        SOURCES: (Array.isArray(j.SOURCES) ? j.SOURCES : []).map(normalizeSource).filter(Boolean),
      })),
  };
}

export const newJob = (rand) => ({ DESTINATION_CALENDAR_ID: '', SYNC_DAYS: 90, SYNC_TAG: randomTag(rand), SOURCES: [] });

/**
 * The label for a job whose destination was just chosen: the one already in that calendar
 * (copies by the Apps Script are taken over), else the job's own. `search(calId)` lists a few
 * events matching "Sync-". In a shared calendar another person's copies keep their own label (each
 * sync removes what has its label and isn't its own): `own` are the addresses of this person's accounts.
 */
export async function tagForDestination(job, calId, search, own = []) {
  if (!calId) return job.SYNC_TAG;
  try {
    const mine = new Set(own.map((x) => String(x).toLowerCase()));
    const events = await search(calId);
    return findTag((events || []).filter((e) => !e.creator || !mine.size || mine.has(e.creator.toLowerCase()))) || job.SYNC_TAG;
  } catch {
    return job.SYNC_TAG;
  }
}

/** What the server must hear when the frequency changes: 'enable', 'disable' or null. */
export function tokenAction(before, after) {
  if (after > 0 && !(before > 0)) return 'enable';
  if (!(after > 0) && before > 0) return 'disable';
  return null;
}

/** The server calls, through the platform door (`request('calsync', …)`). */
export function createCalsyncClient(request) {
  const ok = (r) => r.status >= 200 && r.status < 300;
  const fail = (r) => {
    const e = new Error((r.data && r.data.error) || `HTTP ${r.status}`);
    e.status = r.status;
    e.code = r.data && r.data.error;
    return e;
  };
  const call = async (method, path, body) => {
    const r = await request('calsync', { method, path, ...(body ? { body } : {}) });
    if (!ok(r)) throw fail(r);
    return r.data || {};
  };
  return {
    enable: () => call('PUT', 'token'),
    disable: () => call('DELETE', 'token'),
    status: () => call('GET', 'status'),
    run: () => call('POST', 'run'),
    /** Deletes the sync's own copies in a destination, repeating while the server says `more`. */
    async clear(calendarId, maxRounds = 50) {
      let deleted = 0;
      for (let i = 0; i < maxRounds; i += 1) {
        let r;
        try {
          r = await call('POST', 'clear', { calendarId });
        } catch (error) {
          // What went in the rounds before is gone, whatever Google says of the rest.
          if (deleted) return { deleted, more: true };
          throw error;
        }
        deleted += r.deleted || 0;
        if (!r.more) return { deleted, more: false };
      }
      return { deleted, more: true };
    },
  };
}

/** True when the last scheduled run could not sign in and the user must turn it on again. */
export const needsReauth = (status) => !!(status && status.result && status.result.error === 'reauth');
