// Routines in the store (docs/planner-spec.md, "Routines"): loaded from and written to the pairs of
// Notion databases chosen under each project's Routines (lib/routineSources.js). The rules (what is due, done, missed) are
// in lib/routines.js; here are only the reads and writes, each shown at once and undone on failure.
import { createJustSent } from '../lib/justSent.js';
import { isSessionEnded } from '../lib/sessionGate.js';
import { accountConnected, accountExpired } from '../lib/settings.js';
import { addRoutineSource, moveRoutineSource, projectOf, removeRoutineSource, routinePairs, routineSourcesOf, sourceKey, sourceReady } from '../lib/routineSources.js';
import { resolveLang } from '../lib/language.js';
import { detectVocab, vocabFor } from '../lib/routineNames.js';
import { addDays, parseYMD, ymd } from '../lib/dates.js';
import { isEventLog, legacyPlanned, momentEvent, pastCopies, routinePlace, routineProject, seriesChanges, seriesEvents, seriesRoutines, seriesSeen, seriesStale, withEventLogs } from '../lib/routineEvents.js';
import { isNetworkError } from '../lib/google.js';
import { nearestEventColor } from '../lib/planning.js';
import { isTempId } from '../lib/outbox.js';
import { canDeleteLog, formatHistory, hasSeriesColumns, historyAfter, LOG_DAYS, LOG_PAGES, SUPPLY_KEYS, heldPages, keepWaitingLogs, keepWritten, packRoutinesCache, unpackRoutinesCache, hasHcColumn, restocked, stockDelta, supplyDbProps, routineLogQuery, countProgress, countedMoment, dayEntry, logDbProps, logFromPage, logProps, logQuery, mergeRoutine, momentStates, nextMoment, normalizeRoutine, plannedAhead, routineFromPage, routineProps, routinesDbProps, zoneOffset } from '../lib/routines.js';
import { formatTime } from '../lib/format.js';
import { oneAtATimePer } from '../lib/oneAtATime.js';

/** Google took a left-behind series only when nobody wrote it lately: another device may be moving it now. */
const SERIES_REST_MS = 10 * 60000;

const EMPTY = { list: [], logs: [], loading: false, error: null, loaded: false };
const tempId = () => `tmp-${Math.random().toString(36).slice(2)}`;

/** The routines state and actions; [ctx] gives the store's own helpers (`waits`: whether the page with this id is still in the offline queue). */
export function routinesSlice(set, get, { N, toast, t, errText, google, waits = isTempId, unsent = isTempId, queued = () => new Map(), pullSettings = async () => false, justSent = createJustSent() }) {
  const signedIn = (p) => accountConnected(get().accounts, 'notion', p.acct);
  // The pairs of databases whose Notion account is connected ({acct, db, log, key, …}), first first. An
  // expired sign-in is still the user's: what was loaded with it stays, with the reason above it.
  const pairs = () => routinePairs(get().settings).filter((p) => signedIn(p) || accountExpired(get().accounts, 'notion', p.acct));
  const ready = () => pairs().length > 0;
  // The databases [r] lives in: its own pair, else its project's first, else the first one.
  const confOf = (r) => {
    const all = pairs();
    const own = r && r.source && all.find((p) => p.key === r.source);
    if (own) return own;
    if (r && r.projectId != null) {
      const mine = routineSourcesOf(get().settings).find((x) => x.project.id === r.projectId && sourceReady(x.source) && all.some((p) => p.key === sourceKey(x.source)));
      if (mine) return all.find((p) => p.key === sourceKey(mine.source));
    }
    return all[0] || null;
  };
  // Every change of the log reschedules the reminders (a ticked moment no longer reminds).
  const setLogs = (fn) => {
    set((s) => ({ routines: { ...s.routines, logs: fn(s.routines.logs) } }));
    get().scheduleNotifications?.();
  };
  const setList = (fn) => set((s) => ({ routines: { ...s.routines, list: fn(s.routines.list) } }));
  // The routine and log pages written while a load runs (an id: the number of writes going on, or
  // when the last one ended): that load may have read them from before (audit 2026-12-22, round 10).
  const writes = new Map();
  let clock = 0;
  /** Notes that page [id] is being written; the answer ends it, with the page's real id for a new one. */
  const writing = (id) => {
    const w = writes.get(id) || { going: 0, ended: 0 };
    w.going += 1;
    writes.set(id, w);
    return (real) => {
      clock += 1;
      w.going -= 1;
      w.ended = clock;
      if (real && real !== id) writes.set(real, { going: 0, ended: clock });
    };
  };
  const writtenSince = (from) => new Set([...writes].filter(([, w]) => w.going || w.ended > from).map(([id]) => id));
  /** One change of a routine's stock at a time: each reads what the one before it wrote. */
  const stockTurns = new Map();
  // Per pair of databases ("<db>|<log>"): the names they use (lib/routineNames.js), read from their
  // columns once, and which optional columns they have (Health Connect, Categorie, Voorraad, Duur, Eerdere schema's).
  const meta = new Map();
  const metaOf = (c) => {
    const key = `${c.db}|${c.log}`;
    if (!meta.has(key)) meta.set(key, { vocab: null, hc: { db: false, log: false }, category: false, supply: false, minutes: false, history: false });
    return meta.get(key);
  };
  const appVocab = () => vocabFor(resolveLang(get().settings.lang));
  const names = async (n, c) => {
    const m = metaOf(c);
    if (!m.vocab) {
      const [db, log] = await Promise.all([n.columns(c.db), n.columns(c.log)]);
      const dbV = detectVocab('routines', db, appVocab());
      m.vocab = { db: dbV, log: detectVocab('log', log, dbV) };
      m.category = db.includes(dbV.props.category);
      m.supply = SUPPLY_KEYS.every((k) => db.includes(dbV.props[k]));
      m.minutes = db.includes(dbV.props.minutes);
      m.history = db.includes(dbV.props.history);
    }
    return m.vocab;
  };
  /**
   * Looks again whether the routines database has the optional columns this device has not seen: a
   * "no" from its first read may be long ago (audit 2026-12-22, round 14). No answer: as known.
   */
  const recheckColumns = async (n, c) => {
    const { db: v } = await names(n, c);
    const m = metaOf(c);
    if (m.category && m.supply && m.minutes && m.history && m.hc.db) return;
    const cols = await soon(() => n.columns(c.db));
    if (!cols) return;
    m.category = m.category || cols.includes(v.props.category);
    m.supply = m.supply || SUPPLY_KEYS.every((k) => cols.includes(v.props[k]));
    m.minutes = m.minutes || cols.includes(v.props.minutes);
    m.history = m.history || cols.includes(v.props.history);
    if (cols.includes(v.props.hc)) m.hc = { ...m.hc, db: true };
  };
  // Adds an optional column to the routines database the first time it is needed.
  const ensureColumn = async (n, c, flag, props) => {
    const v = await names(n, c);
    const m = metaOf(c);
    if (m[flag]) return;
    await n.addProps(c.db, props(v.db));
    m[flag] = true;
  };
  // Without `options`: an empty list would tell Notion to remove every category a column that is
  // there already has, from all routines (audit 2026-12-22, round 14).
  const ensureCatColumn = (n, c) => ensureColumn(n, c, 'category', (v) => ({ [v.props.category]: { select: {} } }));
  const ensureSupplyColumns = (n, c) => ensureColumn(n, c, 'supply', (v) => supplyDbProps(v));
  const ensureMinutesColumn = (n, c) => ensureColumn(n, c, 'minutes', (v) => ({ [v.props.minutes]: { number: {} } }));
  const ensureHistoryColumn = (n, c) => ensureColumn(n, c, 'history', (v) => ({ [v.props.history]: { rich_text: {} } }));
  const columnsOf = (c) => {
    const m = metaOf(c);
    return { hc: m.hc.db, category: m.category, supply: m.supply, minutes: m.minutes, history: m.history };
  };
  /** What [read] gives within 4 s, else null: a check that doesn't hold up the write for long. */
  const soon = (read) => Promise.race([read().catch(() => null), new Promise((done) => { setTimeout(done, 4000, null); })]);
  const cents = (x) => Math.round(x * 100) / 100;
  /** Runs [run] after what else writes routine [id]'s page: its stock and its form, one at a time. */
  const pageTurn = (id, run) => {
    const turn = (stockTurns.get(id) || Promise.resolve()).then(run);
    stockTurns.set(id, turn.catch(() => {}));
    return turn;
  };
  /**
   * [routine] as Notion has it now, null when that can't be told within 4 s or a change of it waits
   * here, false when it is deleted. A copy of before a change on another device would undo that
   * change in the calendar (audit 2026-12-22, round 11).
   */
  const freshRoutine = async (routine, whole = false) => {
    if (unsent(routine.id)) return null;
    const c = confOf(routine);
    const n = N(c.acct);
    return soon(async () => {
      const page = await n.page(routine.id);
      if (page.archived || page.in_trash) return false;
      const v = (await names(n, c)).db;
      if (whole && !hasSeriesColumns(page, v)) return null;
      return { ...routineFromPage(page, v), source: routine.source, projectId: routine.projectId };
    });
  };
  /**
   * Changes [routine]'s stock by [delta] (shown at once, back on failure); true when it was written.
   * On the stock Notion has now: another device may have used or filled it up since the last load
   * (audit 2026-12-22, round 10). On the one known here when that can't be told or a change waits here.
   */
  const changeStock = (routine, delta) =>
    pageTurn(routine.id, async () => {
      const { id } = routine;
      const c = confOf(routine);
      const n = N(c.acct);
      const known = get().routines.list.find((x) => x.id === id)?.supply?.stock;
      if (known == null) return false;
      const put = (fn) => setList((list) => list.map((x) => (x.id === id && x.supply ? { ...x, supply: { ...x.supply, stock: cents(fn(x.supply.stock)) } } : x)));
      const done = writing(id);
      put((x) => x + delta);
      try {
        const v = (await names(n, c)).db;
        const there = unsent(id) ? null : await soon(async () => (await n.page(id)).properties[v.props.stock]?.number);
        // Counted here, not read back from the list: a load may have emptied that meanwhile.
        const stock = cents((Number.isFinite(there) ? there : known) + delta);
        put(() => stock);
        await n.update(id, { [v.props.stock]: { number: stock } });
        get().scheduleNotifications?.();
        return true;
      } catch (e) {
        put((x) => x - delta);
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      } finally {
        done();
      }
    });
  /** A tick-off uses some of the supply, undoing or skipping it gives that back (lib/routines.js stockDelta). */
  const spendStock = async (routine, before, after) => {
    const now = get().routines.list.find((x) => x.id === routine.id) || routine;
    const delta = stockDelta(now, before, after, ymd(new Date()));
    if (delta) await changeStock(now, delta);
  };
  const ensureHcColumn = async (n, c) => {
    const m = metaOf(c);
    if (m.hc.db) return;
    const v = await names(n, c);
    await n.addProps(c.db, { [v.db.props.hc]: { rich_text: {} } });
    m.hc = { ...m.hc, db: true };
  };
  const swapLog = (id, next) => setLogs((logs) => (next ? logs.map((l) => (l.id === id ? next : l)) : logs.filter((l) => l.id !== id)));

  /** The pages being made now: temporary id to a promise of the real one (null: refused). */
  const making = new Map();

  /** Writes one log change: [before] the entry as it was (null: a new one), [after] as it becomes (null: gone). */
  async function writeLog(routine, before0, after0, { back = false } = {}) {
    // A planned moment in Google Calendar has no page: ticking it off makes one, going back to
    // planned removes the page (the event stays).
    const strip = ({ event: _event, ...rest }) => rest;
    let before = before0 && !isEventLog(before0) ? strip(before0) : null;
    // Changed while its page was still being made: the change waits for that page (or for its refusal).
    if (before && making.has(before.id)) {
      const id = await making.get(before.id);
      before = id ? { ...before, id } : null;
    }
    // [back]: a deleted page comes back itself, so when it was ticked off stays known.
    let after = after0 ? strip(after0) : null;
    if (after && isEventLog(after)) after = after.state === 'planned' ? null : { ...after, id: undefined };
    if (!before && !after) return null;
    const c = confOf(routine);
    const n = N(c.acct);
    const id = before ? before.id : back ? after.id : tempId();
    const done = writing(id);
    let made = () => {};
    if (!before && !back) {
      making.set(id, new Promise((resolve) => (made = resolve)));
      making.get(id).then(() => making.delete(id));
    }
    let saved = id;
    if (before && after) swapLog(id, { ...after, id });
    else if (after) setLogs((logs) => [{ ...after, id }, ...logs]);
    else swapLog(id, null);
    try {
      const offset = zoneOffset(new Date(`${(after || before).day}T12:00:00`));
      const v = (await names(n, c)).log;
      if (before && after) await n.update(id, logProps(routine, after, offset, v));
      else if (back) await n.restore(id);
      else if (after) {
        const page = await n.create(c.log, logProps(routine, after, offset, v));
        // The page's created_time is when it was ticked off (lib/routines.js doneTime).
        saved = page.id;
        // Notion's list runs a little behind: until it has the page, a load keeps it (lib/justSent.js).
        if (!isTempId(saved)) justSent.note(saved);
        // A load that ran meanwhile may have brought the new page already.
        setLogs((logs) => logs.filter((l) => l.id !== page.id));
        swapLog(id, { ...after, id: page.id, created: page.created_time || new Date().toISOString() });
      } else await n.archive(id);
      done(saved);
      made(saved);
      await spendStock(routine, before, after);
      return saved;
    } catch (e) {
      done();
      made(null);
      if (before && after) swapLog(id, before);
      else if (after) swapLog(id, null);
      else setLogs((logs) => [before, ...logs]);
      toast(t('toast.saveFailed', { error: errText(e) }), 'error');
      return null;
    }
  }

  /**
   * Today's page of a count routine as Notion has it now: another device may have counted since the
   * last load, and one more on the old number would take that away (audit 2026-12-22, round 9). As it
   * is known here when that can't be told within 4 s or a change of it waits here.
   */
  async function freshLog(routine, log) {
    if (!log || isEventLog(log) || unsent(log.id)) return log;
    const c = confOf(routine);
    const n = N(c.acct);
    const page = await soon(() => n.page(log.id));
    // Taken back on another device: this page is gone, a tick makes a new one.
    if (page && (page.archived || page.in_trash)) {
      swapLog(log.id, null);
      return null;
    }
    const now = page && (await soon(async () => logFromPage(page, (await names(n, c)).log)));
    return now && now.day === log.day && now.state === log.state ? { ...log, ...now } : log;
  }

  /** Puts [routine]'s log back to [before] after [after] was written under [id]. */
  const revert = (routine, before, after, id) => {
    const now = get().routines.logs.find((l) => l.id === id) || { ...after, id };
    return writeLog(routine, now, before && !isEventLog(before) ? { ...before, id } : null);
  };

  // Google Calendar (lib/routineEvents.js): planned moments are events in the category's calendar.
  const tz = () => Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC';
  // The category settings with the projects, as routinePlace reads which project holds a routine (2026-12-15).
  const confP = () => ({ ...(get().settings.routines || { cats: {} }), projects: get().settings.projects });
  const placeOf = (r) => routinePlace(r, confP());
  const evOf = (m) => {
    const e = m && m.log && m.log.event;
    return e ? get().events.find((x) => x.calId === e.calId && x.id === e.id) || null : null;
  };
  /**
   * Writes [r]'s "Altijd inplannen" series after it changed from [before] (null: new); a failure only says so.
   * [keep]: nothing changed here, so a series Google still has is left alone, like one whose event
   * stays as it was (only the supply changed, say). Written again it would
   * start today: its past moments and the changes to single days would go.
   * Each time of the routine is a series of its own: one that can't be read or written (offline,
   * say) doesn't stop the others (audit 2026-12-22, round 9).
   */
  const syncSeries = async (before, after, confBefore = confP()) => {
    const g = google();
    if (!get().accounts.google.connected) return;
    const now = new Date();
    const { write, remove, same } = seriesChanges(before, after, confP(), now, tz(), confBefore);
    if (!write.length && !remove.length) return;
    let failed = null;
    for (const x of remove) {
      try {
        // Deleting the routine deletes its past too.
        if (after) await keepPast(x, now, write.length > 0);
        await g.remove(x.cal, x.id, 'none');
      } catch (e) {
        if (!e || (e.status !== 404 && e.status !== 410)) failed = failed || e || new Error();
      }
    }
    for (const x of write) {
      const kept = same.has(`${x.cal}|${x.id}`);
      try {
        if (!kept) await keepPast(x, now, true);
        if ((await writeSeries(after, x, kept)) === null) ensured.delete(x.id);
      } catch (e) {
        // Nothing changed about this one: whether Google still has it is asked again at the next load.
        if (kept) ensured.delete(x.id);
        else failed = failed || e;
      }
    }
    if (failed) toast(t('toast.saveFailed', { error: errText(failed) }), 'error');
    await get().loadEvents({ quiet: true });
  };
  /**
   * Puts the past of series [x] in events of its own (pastCopies), before it is written again from
   * [now] on or deleted: that takes its past blocks out of the calendar. When it fails the series stays
   * as it is. [goesOn]: the routine still plans. Without a connection the past can't be read: the change goes on without it.
   */
  const keepPast = async (x, now, goesOn, strict = false) => {
    const g = google();
    let old;
    try {
      old = await g.history(x.cal, x.id, now);
    } catch (e) {
      if (isNetworkError(e) && !strict) return;
      throw e;
    }
    if (old) for (const body of pastCopies(old.series, old.items, now, goesOn)) await put(x.cal, body);
  };
  /** Writes an event with an id of its own; one that is there already, also a deleted one, becomes this. */
  const put = (cal, body) =>
    google()
      .insert(cal, body, 'none')
      .catch((e) => {
        if (!e || e.status !== 409) throw e;
        const { id, ...rest } = body;
        return google().patch(cal, id, { ...rest, status: 'confirmed' }, 'none');
      });
  /**
   * Writes one series of [r]; with [keep] only when Google doesn't have it. True when it was written,
   * null when it was deleted and stays so. Deleted after the routine as it is known here was last
   * changed, another device took it out (another time, paused, off) and this one hasn't loaded that
   * yet, or it was deleted in Google itself (audit 2026-12-22, round 10).
   */
  const writeSeries = async (r, x, keep) => {
    // Asked before writing: a write that has to wait would come back as a change of the whole series.
    if (keep) {
      const there = await google().event(x.cal, x.id);
      if (there && there.status !== 'cancelled') return false;
      if (there && !(Date.parse(r.edited) > Date.parse(there.updated))) return null;
    }
    const { color } = placeOf(r);
    await put(x.cal, { id: x.id, ...x.body, ...(color ? { colorId: nearestEventColor(color) } : {}), status: 'confirmed' });
    return true;
  };
  // "Altijd inplannen" set before routines were in Google, or a time that never got there: written
  // once per session when its series is not seen.
  const ensured = new Set();
  // Old pages Ingepland turned into events this session (migratePlannedRoutines).
  const migrated = new Set();
  // Whether the routines shown came from Notion just now: the offline copy, or a load that failed,
  // may still say "Altijd inplannen" after it was turned off on another device.
  let fresh = false;
  // The pairs of databases the last load couldn't read: their routines are the ones of before.
  let unread = new Set();
  const ensureSeries = () => {
    if (!fresh || !ready() || !get().accounts.google.connected) return;
    const seen = new Set(get().events.filter((e) => e.routineAt).map((e) => `${e.routineId}|${e.routineAt}`));
    for (const r of get().routines.list) {
      if (unread.has(r.source)) continue;
      const todo = seriesEvents(r, confP(), new Date(), tz()).filter((x) => !ensured.has(x.id) && !seen.has(`${r.id.replace(/-/g, '')}|${x.time}`));
      if (!todo.length) continue;
      for (const x of todo) ensured.add(x.id);
      (async () => {
        let wrote = false;
        for (const x of todo) {
          // Nobody asked for this one: it is tried again at the next load.
          const did = await writeSeries(r, x, true).catch(() => null);
          if (did === null) ensured.delete(x.id);
          wrote = did || wrote;
        }
        if (wrote) await get().loadEvents({ quiet: true });
      })();
    }
  };
  // When each left-behind series was last looked at (cal|id): not again for ten minutes.
  const looked = new Map();
  let cleaning = false;
  /**
   * Takes "Altijd inplannen" series out of the calendar that their routine no longer wants: the delete
   * failed or Planner closed before it, and nothing tried again (audit 2026-12-23, round 4). Only on
   * the settings and the routine as the server and Notion have them now.
   */
  const cleanSeries = async () => {
    const unwanted = (r, x) => !writes.get(r.id)?.going && !unsent(r.id) && seriesStale(r, x);
    if (!fresh || cleaning || !ready() || !get().accounts.google.connected) return;
    const now = Date.now();
    const known = (hexId) => get().routines.list.find((r) => r.id.replace(/-/g, '') === hexId) || null;
    const emails = (get().accounts.list?.google || []).map((a) => a.name);
    const left = seriesSeen(get().events, emails).filter((x) => {
      if (now - (looked.get(`${x.cal}|${x.id}`) || 0) < SERIES_REST_MS) return false;
      const r = known(x.routine);
      return r ? !unread.has(r.source) && unwanted(r, x) : !unread.size;
    });
    if (!left.length) return;
    cleaning = true;
    try {
      for (const x of left) looked.set(`${x.cal}|${x.id}`, now);
      if (!(await pullSettings())) return;
      let gone = false;
      for (const x of left) {
        const still = () => {
          const r = known(x.routine);
          return !r || unwanted(r, x);
        };
        gone = (await cleanOne(x, known(x.routine), still).catch(() => false)) || gone;
      }
      if (gone) await get().loadEvents({ quiet: true });
    } finally {
      cleaning = false;
    }
  };
  const cleanOne = async (x, known, still) => {
    let r = known;
    if (r) {
      r = await freshRoutine(r, true);
      if (r === null || (r && !seriesStale(r, x))) return false;
    } else if (!(await pageDeleted(x.routine))) return false;
    const atRest = async () => {
      const there = await google().event(x.cal, x.id);
      return !!there && there.status !== 'cancelled' && Date.now() - Date.parse(there.updated) > SERIES_REST_MS;
    };
    if (!(await atRest())) return false;
    // Deleting the routine deletes its past too.
    if (r) await keepPast(x, new Date(), !!r.always && !r.paused, true);
    // Changed here or elsewhere in the meantime: a delete would be for good.
    if (!(await atRest()) || !still()) return false;
    await google().remove(x.cal, x.id, 'none');
    return true;
  };
  /** Whether routine page [id] is in Notion's trash, asked with every account a routine source uses. */
  const pageDeleted = async (id) => {
    for (const acct of new Set(pairs().map((p) => p.acct))) {
      const page = await soon(() => N(acct).page(id));
      if (page) return !!(page.archived || page.in_trash);
    }
    return false;
  };
  /** Writes the series of the routines [test] picks again after the settings changed from [before]. */
  const moveSeries = async (test, before) => {
    const touched = get().routines.list.filter((r) => r.always && test(r));
    const now = await Promise.all(touched.map((r) => freshRoutine(r, true)));
    for (const [i, r] of touched.entries()) if (now[i] !== false) await syncSeries(now[i] || r, now[i] || r, before);
  };
  /** A single planned moment of [r] as an event: {body for createEvent} or null (no calendar: says so). */
  const momentBody = (r, day, time, minutes, free) => {
    const place = placeOf(r);
    if (!place.cal) {
      toast(t('routines.noCalendar'), 'error');
      return null;
    }
    const b = momentEvent(r, place, day, time, minutes, free);
    return { calId: place.cal, title: b.summary, start: b.start, end: b.end, allDay: b.allDay, transparency: b.transparency, extendedProperties: b.extendedProperties, reminders: [], colorId: place.color ? nearestEventColor(place.color) : undefined };
  };
  /** A planned moment's event that was taken out, back: a single one as a new event, one of a series as it was there. */
  const putBack = (ev) =>
    ev.recurringEventId
      ? get().restoreOccurrence(ev)
      : get().createEvent({ calId: ev.calId, title: ev.title, start: ev.start, end: ev.end, allDay: ev.allDay, transparency: ev.transparency, reminders: [], colorId: ev.colorId || undefined, extendedProperties: { private: { plannerRoutine: ev.routineId } } });
  // The log with the planned moments of the loaded events in it, kept while neither changes.
  let merged = { logs: null, events: null, out: [] };
  /**
   * The page moment [m] is ticked on by now: a panel keeps the moment it opened with, while it may have
   * been ticked in the list or on another device since (audit 2026-12-22, round 17). Null: none known.
   */
  const pageOf = (m, r) => (get().routines.logs || []).find((l) => l.state !== 'planned' && l.routine === r.id.replace(/-/g, '') && l.day === m.day && (l.time || null) === (m.time || null)) || null;
  // A counted routine's page of a day is about all of that day's times, not about one moment.
  const tickedNow = (m, r) => (r.repeat === 'count' ? null : pageOf(m, r));
  const allLogs = () => {
    const { routines, events } = get();
    if (merged.logs !== routines.logs || merged.events !== events) merged = { logs: routines.logs, events, out: withEventLogs(routines.logs, events) };
    return merged.out;
  };

  // The databases the routines shown come from ("<db>|<log>", joined by ","); "" while none are chosen.
  const dbKey = () => pairs().map((p) => p.key).join(',');
  let shownKey = '';
  // After the sources changed: the routines and the calendars they are planned in are read again.
  const changedSources = async () => {
    await get().loadRoutines();
    get().loadEvents?.({ quiet: true });
  };

  /** A routine's name in a message, with the moment's time when it has several a day: which one was ticked. */
  const momentName = (r, time) => (r.repeat !== 'count' && r.times.length > 1 && time ? `${r.name} ${formatTime(new Date(2000, 0, 1, Number(time.slice(0, 2)), Number(time.slice(3, 5))), get().settings.timeFormat)}` : r.name);

  return {
    routines: EMPTY,
    routinesReady: ready,

    /** The routines for the offline copy (lib/routines.js packRoutinesCache), or null. */
    routinesCache() {
      const key = dbKey();
      if (!key || key !== shownKey) return null;
      const known = {};
      for (const p of pairs()) if (meta.has(p.key) && meta.get(p.key).vocab) known[p.key] = meta.get(p.key);
      return packRoutinesCache(key, get().routines, null, { pairs: known });
    },

    /** Opens with the routines of the offline copy, when they are of the databases chosen now. */
    restoreRoutines(cache) {
      const key = dbKey();
      const c = unpackRoutinesCache(cache, key);
      if (!c) return;
      const known = c.columns.pairs && typeof c.columns.pairs === 'object' ? c.columns.pairs : {};
      for (const [k, m] of Object.entries(known)) {
        if (m && m.vocab && m.vocab.db && m.vocab.log) meta.set(k, { vocab: m.vocab, hc: { db: !!(m.hc && m.hc.db), log: !!(m.hc && m.hc.log) }, category: !!m.category, supply: !!m.supply, minutes: !!m.minutes, history: !!m.history });
      }
      // An offline copy of one pair from before several pairs could be chosen.
      if (c.vocab && !key.includes(',')) meta.set(key, { vocab: c.vocab, hc: { db: !!c.columns.hc, log: !!c.columns.hcLog }, category: !!c.columns.category, supply: !!c.columns.supply, minutes: !!c.columns.minutes, history: !!c.columns.history });
      shownKey = key;
      fresh = false;
      set({ routines: { list: c.list, logs: c.logs, loading: false, error: null, loaded: true } });
    },

    /**
     * Loads the routines and log of every pair of databases; each routine knows its pair (`source`)
     * and the project that holds it (`projectId`, lib/routineSources.js projectOf). A routine that no
     * project's source takes (its category is chosen in none) is left out.
     */
    async loadRoutines() {
      fresh = false;
      if (!ready()) {
        set({ routines: { ...EMPTY, loaded: true } });
        return;
      }
      const key = dbKey();
      const others = key !== shownKey;
      // Other databases than the ones shown: what is shown goes.
      if (others) set({ routines: { ...EMPTY, loading: true } });
      else set((s) => ({ routines: { ...s.routines, loading: true, error: null } }));
      shownKey = key;
      const from = clock;
      const queuedBefore = queued();
      try {
        const sources = routineSourcesOf(get().settings);
        const since = ymd(addDays(new Date(), -LOG_DAYS));
        const failed = new Map();
        const readPair = async (c) => {
          if (!signedIn(c)) throw new Error(t('account.expired'));
          const n = N(c.acct);
          const v = await names(n, c);
          const [pages, logPages] = await Promise.all([n.queryAll(c.db, {}), n.queryAll(c.log, logQuery(since, v.log), LOG_PAGES)]);
          metaOf(c).hc = { db: pages.some((p) => hasHcColumn(p, v.db)), log: logPages.some((p) => hasHcColumn(p, v.log)) };
          const list = [];
          for (const page of pages) {
            if (page.archived) continue;
            const r = routineFromPage(page, v.db);
            if (!r.name) continue;
            const project = projectOf(sources, c.key, r.category);
            if (project) list.push({ ...r, source: c.key, projectId: project.id });
          }
          const logs = logPages.filter((p) => !p.archived).map((p) => logFromPage(p, v.log)).filter(Boolean);
          return { list, logs };
        };
        // One pair that can't be read (deleted, no longer shared) leaves the others up to date.
        const parts = await Promise.all(
          pairs().map((c) =>
            readPair(c).catch((e) => {
              if (isSessionEnded(e)) throw e;
              failed.set(c.key, e);
              return { list: [], logs: [] };
            }),
          ),
        );
        if (dbKey() !== key) return;
        const [error] = failed.values();
        if (error && failed.size === parts.length) throw error;
        const old = get().routines;
        const stays = old.list.filter((r) => failed.has(r.source));
        const theirs = new Set(stays.map((r) => r.id.replace(/-/g, '')));
        const shown = get().routines;
        const written = others ? new Set() : new Set([...writtenSince(from), ...heldPages([...queuedBefore, ...queued()], [...shown.list, ...shown.logs])]);
        const list = keepWritten([...parts.flatMap((x) => x.list), ...stays], get().routines.list, written);
        // A pair that wasn't read keeps all its logs below, the just sent ones too.
        const read = justSent.keep(parts.flatMap((x) => x.logs), others ? [] : old.logs.filter((l) => !theirs.has(l.routine)));
        const loaded = keepWritten([...read, ...old.logs.filter((l) => theirs.has(l.routine) && !waits(l.id))], get().routines.logs, written);
        // A tick-off that waits in the offline queue stays until it is sent.
        const logs = keepWaitingLogs(loaded, get().routines.logs, waits);
        fresh = true;
        unread = new Set(failed.keys());
        set({ routines: { list, logs, loading: false, error: error ? errText(error) : null, loaded: true } });
        get().scheduleNotifications?.();
      } catch (e) {
        if (isSessionEnded(e)) return;
        set((s) => ({ routines: { ...s.routines, loading: false, loaded: true, error: errText(e) } }));
      }
    },

    /**
     * Where a new routine can go: every ready source ([{project, source, key}]), in project order.
     * The new routine form asks for one when there is more than one; its `source` and `projectId` go
     * to saveRoutine.
     */
    routineSourceChoices() {
      const keys = new Set(pairs().map((p) => p.key));
      return routineSourcesOf(get().settings)
        .filter((x) => sourceReady(x.source) && keys.has(sourceKey(x.source)))
        .map((x) => ({ project: x.project, source: x.source, key: sourceKey(x.source) }));
    },

    /**
     * Saves a new or changed routine; returns it as saved, or null. [base] is the routine the form
     * started from: only what differs from it changes (lib/routines.js mergeRoutine), on the routine
     * as Notion has it now.
     */
    async saveRoutine(input, base = null) {
      const old = input && input.id ? get().routines.list.find((x) => x.id === input.id) : null;
      const c = confOf(old || input);
      if (!c) return null;
      const r = { ...(old && base ? mergeRoutine(base, input, old) : normalizeRoutine(input)), source: c.key, projectId: (input && input.projectId) ?? (old && old.projectId) ?? projectOf(routineSourcesOf(get().settings), c.key, input && input.category)?.id ?? '' };
      const n = N(c.acct);
      try {
        const v = (await names(n, c)).db;
        await recheckColumns(n, c);
        if (r.hc) await ensureHcColumn(n, c);
        if (r.category) await ensureCatColumn(n, c);
        if (r.supply) await ensureSupplyColumns(n, c);
        if (r.minutes) await ensureMinutesColumn(n, c);
        if (r.id) {
          const known = old || get().routines.list.find((x) => x.id === r.id) || null;
          const show = (next) => setList((list) => list.map((x) => (x.id === r.id ? next(x) : x)));
          show(() => r);
          const done = writing(r.id);
          const { before, saved } = await pageTurn(r.id, async () => {
            const now = known ? await freshRoutine(known) : null;
            const from = now || known;
            // A tick-off may have changed the stock shown while this one waited for its turn.
            const cur = get().routines.list.find((x) => x.id === r.id);
            const next = known ? { ...mergeRoutine(known, r, now || cur || known), source: r.source, projectId: r.projectId } : r;
            // Another schedule, paused or resumed: the one before is kept, so the past days stay as they were.
            // Its column not made (no right to, no answer): the change itself still goes through.
            if (from) {
              const history = historyAfter(from, next, allLogs(), new Date());
              if (formatHistory(history) !== formatHistory(from.history)) {
                await ensureHistoryColumn(n, c).catch(() => {});
                if (columnsOf(c).history) next.history = history;
              }
            }
            const was = from ? routineProps(from, columnsOf(c), v) : {};
            const props = Object.fromEntries(Object.entries(routineProps(next, columnsOf(c), v)).filter(([k, x]) => JSON.stringify(x) !== JSON.stringify(was[k])));
            show(() => next);
            try {
              if (Object.keys(props).length) await n.update(r.id, props);
            } catch (e) {
              if (from) show(() => from);
              throw e;
            }
            return { before: from, saved: next };
          }).finally(done);
          await syncSeries(before, saved);
          return saved;
        }
        const page = await n.create(c.db, routineProps(r, columnsOf(c), v));
        const saved = { ...r, id: page.id, url: page.url || '', created: ymd(new Date()) };
        writing(saved.id)();
        setList((list) => [...list.filter((x) => x.id !== saved.id), saved]);
        await syncSeries(null, saved);
        return saved;
      } catch (e) {
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return null;
      }
    },

    /** Aangevuld: one pack more in [routine]'s supply, with Ongedaan maken. */
    /** Adds [amount] (default one pack) to a routine's stock, with Ongedaan maken. */
    async restockRoutine(routine0, amount) {
      const routine = get().routines.list.find((x) => x.id === routine0.id) || routine0;
      const next = amount == null ? restocked(routine) : restocked(routine, amount);
      if (next == null) return false;
      const delta = cents(next - routine.supply.stock);
      if (!(await changeStock(routine, delta))) return false;
      get().pushUndo(t('routines.restockedToast', { name: routine.name }), () => changeStock(routine, -delta));
      return true;
    },

    /** Pauses or resumes a routine (its history stays). */
    async setRoutinePaused(routine, paused) {
      const saved = await get().saveRoutine({ ...routine, paused }, routine);
      if (saved) toast(t(paused ? 'routines.pausedToast' : 'routines.resumedToast', { name: routine.name }));
      return saved;
    },

    /** Deletes a routine and its whole history (the form asks first). */
    async deleteRoutine(routine) {
      const c = confOf(routine);
      const n = N(c.acct);
      const list = get().routines.list;
      const logs = get().routines.logs;
      const planned = plannedAhead(routine, allLogs(), new Date(), Infinity).filter((m) => m.log.event && !evOf(m)?.recurringEventId);
      const done = writing(routine.id);
      set((s) => ({ routines: { ...s.routines, list: s.routines.list.filter((x) => x.id !== routine.id), logs: s.routines.logs.filter((l) => l.routine !== routine.id.replace(/-/g, '')) } }));
      try {
        const pages = await n.queryAll(c.log, routineLogQuery(routine.id, (await names(n, c)).log));
        for (const p of pages) if (!p.archived) await n.archive(p.id);
        await n.archive(routine.id);
        // The moments planned from today on leave the calendar with it (audit 2026-12-23, round 2).
        for (const m of planned) {
          const { calId, id } = m.log.event;
          try {
            await google().remove(calId, id, 'none');
          } catch (e) {
            if (!e || (e.status !== 404 && e.status !== 410)) toast(t('toast.saveFailed', { error: errText(e) }), 'error');
          }
        }
        await syncSeries(routine, null);
        if (planned.length) await get().loadEvents({ quiet: true });
        toast(t('routines.deleted', { name: routine.name }));
        return true;
      } catch (e) {
        set((s) => ({ routines: { ...s.routines, list, logs } }));
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      } finally {
        done();
      }
    },

    /**
     * Gedaan: the next moment of today is done (a count routine: one more today). [time] picks a
     * moment ("08:00"); null takes the next one. A count routine's planned moment ([moment] its panel
     * was opened from, or today's, countedMoment) is the one that is done. Shows a toast with Ongedaan maken.
     */
    // One write per routine at a time: its circle and its right-click menu can't log it twice.
    tickRoutine: oneAtATimePer((routine, opts) => `${routine.id}|${opts?.time || ''}|${opts?.day || ''}`, (routine, opts) => get().tickRoutineNow(routine, opts), false),
    async tickRoutineNow(routine, { time, state = 'done', day = null, moment = null, tell = get().pushUndo } = {}) {
      const now = new Date();
      // A count of a planned moment is for that moment's day.
      const on = day ? parseYMD(day) : now;
      const logs = allLogs();
      let before = null;
      let after = null;
      let at = null;
      if (routine.repeat === 'count') {
        if (state !== 'done') return false;
        const planned = day ? null : countedMoment(routine, moment, logs, now);
        if (planned) return get().tickMoment(planned, 'done', tell);
        before = await freshLog(routine, dayEntry(routine, on, logs));
        after = before ? { ...before, count: before.count + 1 } : { routine: routine.id.replace(/-/g, ''), day: ymd(on), time: null, state: 'done', count: 1 };
      } else {
        const states = momentStates(routine, now, logs, now);
        const m = time !== undefined ? states.find((s) => s.time === time) : nextMoment(states, now);
        if (!m || m.state === state) return false;
        before = m.log || null;
        at = m.time;
        after = { ...(before || { routine: routine.id.replace(/-/g, ''), day: ymd(now), time: m.time, count: 1 }), state };
      }
      const id = await writeLog(routine, before, after);
      if (!id) return false;
      const label = t(state === 'skipped' ? 'routines.toastSkipped' : 'routines.toastDone', { name: momentName(routine, at) });
      tell(label, () => revert(routine, before, after, id));
      return true;
    },

    /** The Notion log with the moments planned in Google Calendar in it (lib/routineEvents.js withEventLogs). */
    routineLogs: allLogs,

    /** Routines whose "Altijd inplannen" moments come from Google (calendarMoments' [series]). */
    routineSeries: () => seriesRoutines(get().routines.list, confP()),

    /** Writes missing "Altijd inplannen" series (after the events are loaded). */
    ensureRoutineSeries() {
      ensureSeries();
      return cleanSeries();
    },

    /**
     * Turns the old log pages Ingepland into Google Calendar events (lib/routineEvents.js
     * legacyPlanned), quietly, after routines and events are loaded from their services. A routine
     * whose category has no calendar keeps its page until it gets one.
     */
    async migratePlannedRoutines() {
      if (!fresh || !ready() || !get().accounts.google.connected) return;
      for (const { routine, log, covered } of legacyPlanned(get().routines.logs, get().routines.list, get().events, isTempId)) {
        if (unread.has(routine.source) || migrated.has(log.id) || !placeOf(routine).cal) continue;
        migrated.add(log.id);
        if (!covered) {
          const ev = await get().createEvent(momentBody(routine, log.day, log.time || null));
          if (!ev) continue;
        }
        await writeLog(routine, log, null);
      }
    },

    /** Where [r] is planned: its category's calendar, busy or free, colour and length. */
    routinePlace: placeOf,

    /**
     * Inplannen: puts [routine] in the calendar on [day] (a Date) at [time] ("HH:MM", null: the whole
     * day) as a Google Calendar event in its category's calendar, [minutes] long (default its length),
     * busy or free as [free] (default its category's). Shows a toast with Ongedaan maken.
     */
    async planRoutine(routine, day, time, { minutes, free, tell = get().pushUndo } = {}) {
      const body = momentBody(routine, ymd(day), time || null, minutes, free);
      if (!body) return false;
      const ev = await get().createEvent(body);
      if (!ev) return false;
      tell(t('routines.plannedToast', { name: routine.name }), () => get().removeCreated(ev));
      return true;
    },

    /**
     * Moves a calendar moment ([m] from calendarMoments) to [day] at [time], [minutes] long (default:
     * as long as it was): its event moves; a moment without one (an old page Ingepland, or "Altijd
     * inplannen" without a calendar) gets an event and its page goes.
     */
    async moveRoutineMoment(opened, day, time, { minutes, free, tell = get().pushUndo } = {}) {
      const r = opened.routine;
      // Ticked off since the panel opened: its page moves along with the event.
      const page0 = r.repeat === 'count' && r.period === 'day' ? null : pageOf(opened, r);
      const event = opened.log?.event;
      const m = page0 && event && page0.id !== opened.log.id ? { ...opened, log: { ...page0, event } } : opened;
      const ev = evOf(m);
      const dayKey = ymd(day);
      if (ev) {
        const len = minutes || (m.log.event.minutes) || placeOf(r).minutes;
        const b = momentEvent(r, placeOf(r), dayKey, time || null, len);
        // As the event is now, not as [m] was: a move just before this one may have changed it.
        const sameTime = +b.start === +ev.start && +b.end === +ev.end && !!b.allDay === !!ev.allDay;
        if (sameTime && (free === undefined || (free ? 'transparent' : 'opaque') === ev.transparency)) return true;
        const changes = { start: b.start, end: b.end, allDay: b.allDay };
        if (free !== undefined) changes.transparency = free ? 'transparent' : 'opaque';
        const old = { start: ev.start, end: ev.end, allDay: ev.allDay, transparency: ev.transparency };
        const saved = await get().saveEvent(ev, { ...changes, noUndo: true });
        if (!saved) return false;
        const back = () => get().saveEvent(saved, { ...old, noUndo: true });
        // Done or skipped already: its page has the event's day and time, else it was open again
        // (audit 2026-12-23, round 4). A per-day count's page is about the whole day and stays.
        const page = !isEventLog(m.log) && !(r.repeat === 'count' && r.period === 'day') ? get().routines.logs.find((l) => l.id === m.log.id && l.state !== 'planned') : null;
        const moved = page && { ...page, day: dayKey, time: time || null };
        if (page && (page.day !== moved.day || page.time !== moved.time)) {
          if (!(await writeLog(r, page, moved))) {
            await back();
            return false;
          }
          tell(t('routines.plannedToast', { name: r.name }), async () => {
            await back();
            return writeLog(r, get().routines.logs.find((l) => l.id === page.id) || moved, page);
          });
          return true;
        }
        tell(t('routines.plannedToast', { name: r.name }), back);
        return true;
      }
      const before = m.log && m.log.state === 'planned' ? m.log : null;
      if (!(await get().planRoutine(r, day, time, { minutes, free, tell }))) return false;
      if (before) await writeLog(r, before, null);
      return true;
    },

    /** Uit de kalender: a planned moment's event goes (or an old page still in state Ingepland). */
    async unplanRoutine(m, tell = get().pushUndo) {
      const ev = evOf(m);
      if (ev) {
        if (!(await get().removeEventQuietly(ev))) return false;
        // A single moment comes back as a new event; a moment of "Altijd inplannen" as it was in its
        // series (Android: RoutineStore.unplan).
        tell(t('routines.unplannedToast', { name: m.routine.name }), () => putBack(ev));
        return true;
      }
      if (!m.log || m.log.state !== 'planned') return false;
      const before = m.log;
      const id = await writeLog(m.routine, before, null);
      if (!id) return false;
      tell(t('routines.unplannedToast', { name: m.routine.name }), () => writeLog(m.routine, null, before));
      return true;
    },

    async setRoutineCat(name, patch) {
      const before = confP();
      const cats = { ...(before.cats || {}), [name]: { ...(before.cats && before.cats[name]), ...patch } };
      get().updateSettings((s) => ({ ...s, routines: { ...s.routines, cats } }));
      await moveSeries((r) => name === '' || (r.category || '') === name, before);
    },

    /** Changes a project's Projecttijd calendar or busy/free: its routines that are always planned go along. */
    async setProjectSlot(projectId, patch) {
      const before = confP();
      get().updateSettings((s) => ({ ...s, projects: s.projects.map((p) => (p.id === projectId ? { ...p, ...patch } : p)) }));
      await moveSeries((r) => routineProject(r, before.projects)?.id === projectId, before);
    },

    /** Deletes one entry of a counted routine's history (Wim, 2026-12-27), never one Health Connect made. Undo brings the same page back. */
    async deleteRoutineEntry(routine, log) {
      if (!canDeleteLog(log)) return false;
      const id = await writeLog(routine, log, null);
      if (!id) return false;
      get().pushUndo(t('routines.entryDeleted'), () => writeLog(routine, null, { ...log, id }, { back: true }));
      return true;
    },

    /**
     * Another status for a past occurrence [m] in the history (Wim, 2026-12-29): done, skipped, or missed,
     * which is no entry at all. With Ongedaan maken. Android: changeRoutineEntry.
     */
    async changeRoutineEntry(m, state) {
      const r = m.routine;
      const tell = (_label, undo) => get().pushUndo(t('undo.status'), undo);
      if (state !== 'missed') return get().tickMoment(m, state, tell);
      const log = m.log;
      if (!log || isEventLog(log) || log.state === 'planned' || !canDeleteLog(log)) return false;
      const id = await writeLog(r, log, null);
      if (!id) return false;
      tell('', () => writeLog(r, null, { ...log, id }, { back: true }));
      return true;
    },

    /**
     * The status of an occurrence in a routine's panel: [state] done, skipped or open for
     * [moment] (from calendarMoments or momentStates), else for today's next moment, else for a moment
     * now (a routine with nothing due or planned is logged at the current time). Open takes a tick back.
     */
    async setRoutineState(routine, moment, state, tell = get().pushUndo) {
      const now = new Date();
      const logs = allLogs();
      let m = moment;
      if (!m) {
        const next = nextMoment(momentStates(routine, now, logs, now), now);
        m = next ? { routine, day: ymd(now), time: next.time, state: next.state, log: next.log || null } : null;
      }
      if (state === 'open') {
        if (m) m = { ...m, log: tickedNow(m, routine) || m.log };
        const log = m && m.log && !isEventLog(m.log) && m.log.state !== 'planned' ? m.log : null;
        if (!log) return false;
        const id = await writeLog(routine, log, null);
        if (!id) return false;
        tell(t('routines.toastOpen', { name: momentName(routine, m.time) }), () => writeLog(routine, null, { ...log, id }, { back: true }));
        return true;
      }
      if (m) return get().tickMoment({ ...m, routine }, state, tell);
      const pad = (n) => String(n).padStart(2, '0');
      const after = { routine: routine.id.replace(/-/g, ''), day: ymd(now), time: `${pad(now.getHours())}:${pad(now.getMinutes())}`, state, count: 1 };
      const id = await writeLog(routine, null, after);
      if (!id) return false;
      tell(t(state === 'skipped' ? 'routines.toastSkipped' : 'routines.toastDone', { name: routine.name }), () => revert(routine, null, after, id));
      return true;
    },

    /**
     * Gedaan or Overslaan on a calendar moment [m]: its page gets that state (a new page for an
     * "Altijd" moment); a per-day count routine adds one to the day instead and its planned page goes.
     */
    async tickMoment(m, state = 'done', tell = get().pushUndo) {
      const r = m.routine;
      if (r.repeat === 'count' && r.period === 'day') {
        if (state !== 'done') return m.log ? get().unplanRoutine(m, tell) : false;
        let told = null;
        const ok = await get().tickRoutine(r, { day: m.day, tell: (...x) => (told = x) });
        if (!ok) return ok;
        // Its planned moment goes, held by an event too: that stayed in the calendar and kept
        // reminding (audit 2026-12-23, round 4). One undo brings both back.
        let back = null;
        const ev = isEventLog(m.log) ? evOf(m) : null;
        if (ev) back = (await get().removeEventQuietly(ev)) ? () => putBack(ev) : null;
        else if (m.log && m.log.state === 'planned' && !isEventLog(m.log)) back = (await writeLog(r, m.log, null)) ? () => writeLog(r, null, m.log) : null;
        if (told) {
          const [label, undo] = told;
          tell(label, async () => {
            const undone = await undo();
            if (back) await back();
            return undone;
          });
        }
        return ok;
      }
      const ticked = tickedNow(m, r);
      if (ticked && ticked.state === state && ticked.id !== m.log?.id) return true;
      const before = ticked || m.log || null;
      const after = { ...(before || { routine: r.id.replace(/-/g, ''), count: 1, time: m.time }), day: before ? before.day : m.day, state };
      if (before && before.state === state) return false;
      const id = await writeLog(r, before, after);
      if (!id) return false;
      tell(t(state === 'skipped' ? 'routines.toastSkipped' : 'routines.toastDone', { name: momentName(r, m.time) }), () => revert(r, before, after, id));
      return true;
    },

    /**
     * A routine dragged onto the calendar ([p]: {routine, moment}) lands on [day] at [time] ("HH:MM",
     * null: the whole day): a moment already there moves, one from the side panel is planned.
     */
    dropRoutine(p, day, time) {
      return p.moment ? get().moveRoutineMoment(p.moment, day, time) : get().planRoutine(p.routine, day, time);
    },

    /** Overslaan: the next moment of today is skipped (not for count routines). */
    skipRoutine: (routine, opts = {}) => get().tickRoutine(routine, { ...opts, state: 'skipped' }),

    /** Pages of a Notion account that can hold the two new databases. */
    notionPages: (q, acct) => N(acct).searchPages(q),

    /** A count routine's progress now (for the tab and the widget). */
    routineProgress: (routine) => countProgress(routine, new Date(), allLogs(), get().settings.weekStart),

    /**
     * Databases aanmaken in Notion: the routines database and its log under the page [parentId] of
     * Notion account [acct], then both become a routine source of project [projectId].
     */
    async createRoutineDbs(acct, parentId, projectId) {
      const n = N(acct);
      try {
        // Made in the app's language (lib/routineNames.js).
        const v = appVocab();
        const db = await n.createDatabase(parentId, t('routines.createdTitle'), routinesDbProps(v));
        const log = await n.createDatabase(parentId, t('routines.createdLogTitle'), logDbProps(db.id, v));
        get().updateSettings((s) => addRoutineSource(s, projectId, { acct, db: db.id, log: log.id, dbTitle: db.title, logTitle: log.title }));
        await get().loadRoutines();
        get().loadEvents?.({ quiet: true });
        return true;
      } catch (e) {
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      }
    },

    /** Koppelt bestaande databases: [db] and [log] ({id, title}) of Notion account [acct] become a source of project [projectId]. */
    linkRoutineDbs(projectId, acct, db, log) {
      get().updateSettings((s) => addRoutineSource(s, projectId, { acct, db: db.id, log: log.id, dbTitle: db.title || '', logTitle: log.title || '' }));
      return changedSources();
    },

    /** Moves project [projectId]'s source [from] to place [to] (the arrows). */
    moveRoutineSourceAt(projectId, from, to) {
      get().updateSettings((s) => moveRoutineSource(s, projectId, from, to));
    },

    /** Loskoppelen: project [projectId] no longer takes routines from its source [index] (Notion keeps them). */
    removeRoutineSourceAt(projectId, index) {
      get().updateSettings((s) => removeRoutineSource(s, projectId, index));
      return changedSources();
    },
  };
}
