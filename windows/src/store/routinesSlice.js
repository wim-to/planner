// Routines in the store (docs/planner-spec.md, "Routines"): loaded from and written to the two
// Notion databases chosen under Instellingen › Routines. The rules (what is due, done, missed) are
// in lib/routines.js; here are only the reads and writes, each shown at once and undone on failure.
import { accountConnected } from '../lib/settings.js';
import { resolveLang } from '../lib/language.js';
import { detectVocab, vocabFor } from '../lib/routineNames.js';
import { addDays, ymd } from '../lib/dates.js';
import { LOG_DAYS, SUPPLY_KEYS, hasHcColumn, restocked, stockDelta, supplyDbProps, routineLogQuery, countProgress, dayEntry, logDbProps, logFromPage, logProps, logQuery, momentStates, nextMoment, normalizeRoutine, routineFromPage, routineProps, routinesDbProps, zoneOffset } from '../lib/routines.js';

const EMPTY = { list: [], logs: [], loading: false, error: null, loaded: false };
const tempId = () => `tmp-${Math.random().toString(36).slice(2)}`;

/** The routines state and actions; [ctx] gives the store's own helpers. */
export function routinesSlice(set, get, { N, toast, t, errText }) {
  const conf = () => get().settings.routines || null;
  const ready = () => {
    const c = conf();
    return !!(c && c.db && c.log && accountConnected(get().accounts, 'notion', c.acct));
  };
  // Every change of the log reschedules the reminders (a ticked moment no longer reminds).
  const setLogs = (fn) => {
    set((s) => ({ routines: { ...s.routines, logs: fn(s.routines.logs) } }));
    get().scheduleNotifications?.();
  };
  const setList = (fn) => set((s) => ({ routines: { ...s.routines, list: fn(s.routines.list) } }));
  // Whether each database has the optional column "Health Connect" (seen on its pages, or added).
  let hcColumn = { db: false, log: false };
  // The names each database uses (lib/routineNames.js), read from its columns once per database.
  let vocab = { key: '', db: null, log: null };
  const appVocab = () => vocabFor(resolveLang(get().settings.lang));
  const names = async (n, c) => {
    const key = `${c.db}|${c.log}`;
    if (vocab.key !== key) {
      const [db, log] = await Promise.all([n.columns(c.db), n.columns(c.log)]);
      const fallback = appVocab();
      const dbV = detectVocab('routines', db, fallback);
      vocab = { key, db: dbV, log: detectVocab('log', log, dbV) };
      catColumn = db.includes(dbV.props.category);
      supplyColumns = SUPPLY_KEYS.every((k) => db.includes(dbV.props[k]));
    }
    return vocab;
  };
  // Whether the routines database has the optional column Categorie (added with the first category).
  let catColumn = false;
  const ensureCatColumn = async (n, c) => {
    const v = await names(n, c);
    if (catColumn) return;
    await n.addProps(c.db, { [v.db.props.category]: { select: { options: [] } } });
    catColumn = true;
  };
  // Whether it has the supply columns (Voorraad), added together with the first supply.
  let supplyColumns = false;
  const ensureSupplyColumns = async (n, c) => {
    const v = await names(n, c);
    if (supplyColumns) return;
    await n.addProps(c.db, supplyDbProps(v.db));
    supplyColumns = true;
  };
  const columns = () => ({ hc: hcColumn.db, category: catColumn, supply: supplyColumns });
  /** Sets [routine]'s stock to [stock] (shown at once, back on failure); true when it was written. */
  const writeStock = async (routine, stock) => {
    const c = conf();
    const n = N(c.acct);
    const now = get().routines.list.find((x) => x.id === routine.id);
    if (!now || !now.supply) return false;
    const old = now.supply.stock;
    const put = (value) => setList((list) => list.map((x) => (x.id === routine.id && x.supply ? { ...x, supply: { ...x.supply, stock: value } } : x)));
    put(stock);
    get().scheduleNotifications?.();
    try {
      const v = (await names(n, c)).db;
      await n.update(routine.id, { [v.props.stock]: { number: stock } });
      return true;
    } catch (e) {
      put(old);
      toast(t('toast.saveFailed', { error: errText(e) }), 'error');
      return false;
    }
  };
  /** A tick-off uses some of the supply, undoing or skipping it gives that back (lib/routines.js stockDelta). */
  const spendStock = async (routine, before, after) => {
    const now = get().routines.list.find((x) => x.id === routine.id) || routine;
    const delta = stockDelta(now, before, after, ymd(new Date()));
    if (delta) await writeStock(now, Math.round((now.supply.stock + delta) * 100) / 100);
  };
  const ensureHcColumn = async (n, c) => {
    if (hcColumn.db) return;
    const v = await names(n, c);
    await n.addProps(c.db, { [v.db.props.hc]: { rich_text: {} } });
    hcColumn = { ...hcColumn, db: true };
  };
  const swapLog = (id, next) => setLogs((logs) => (next ? logs.map((l) => (l.id === id ? next : l)) : logs.filter((l) => l.id !== id)));

  /** Writes one log change: [before] the entry as it was (null: a new one), [after] as it becomes (null: gone). */
  async function writeLog(routine, before, after) {
    const c = conf();
    const n = N(c.acct);
    const id = before ? before.id : tempId();
    if (before && after) swapLog(id, { ...after, id });
    else if (after) setLogs((logs) => [{ ...after, id }, ...logs]);
    else swapLog(id, null);
    try {
      const offset = zoneOffset(new Date(`${(after || before).day}T12:00:00`));
      const v = (await names(n, c)).log;
      let saved = id;
      if (before && after) await n.update(id, logProps(routine, after, offset, v));
      else if (after) {
        const page = await n.create(c.log, logProps(routine, after, offset, v));
        swapLog(id, { ...after, id: page.id });
        saved = page.id;
      } else await n.archive(id);
      await spendStock(routine, before, after);
      return saved;
    } catch (e) {
      if (before && after) swapLog(id, before);
      else if (after) swapLog(id, null);
      else setLogs((logs) => [before, ...logs]);
      toast(t('toast.saveFailed', { error: errText(e) }), 'error');
      return null;
    }
  }

  /** Puts [routine]'s log back to [before] after [after] was written under [id]. */
  const revert = (routine, before, after, id) => {
    const now = get().routines.logs.find((l) => l.id === id) || { ...after, id };
    return writeLog(routine, now, before ? { ...before, id } : null);
  };

  return {
    routines: EMPTY,
    routinesReady: ready,

    async loadRoutines() {
      if (!ready()) {
        set({ routines: { ...EMPTY, loaded: true } });
        return;
      }
      const c = conf();
      set((s) => ({ routines: { ...s.routines, loading: true, error: null } }));
      try {
        const n = N(c.acct);
        const v = await names(n, c);
        const [pages, logPages] = await Promise.all([n.queryAll(c.db, {}), n.queryAll(c.log, logQuery(ymd(addDays(new Date(), -LOG_DAYS)), v.log))]);
        hcColumn = { db: pages.some((p) => hasHcColumn(p, v.db)), log: logPages.some((p) => hasHcColumn(p, v.log)) };
        const list = pages.filter((p) => !p.archived).map((p) => routineFromPage(p, v.db)).filter((r) => r.name);
        const logs = logPages.filter((p) => !p.archived).map((p) => logFromPage(p, v.log)).filter(Boolean);
        set({ routines: { list, logs, loading: false, error: null, loaded: true } });
        get().scheduleNotifications?.();
      } catch (e) {
        set((s) => ({ routines: { ...s.routines, loading: false, loaded: true, error: errText(e) } }));
      }
    },

    /** Saves a new or changed routine; returns it as saved, or null. */
    async saveRoutine(input) {
      const c = conf();
      const r = normalizeRoutine(input);
      const n = N(c.acct);
      try {
        const v = (await names(n, c)).db;
        if (r.hc) await ensureHcColumn(n, c);
        if (r.category) await ensureCatColumn(n, c);
        if (r.supply) await ensureSupplyColumns(n, c);
        if (r.id) {
          const before = get().routines.list.find((x) => x.id === r.id);
          setList((list) => list.map((x) => (x.id === r.id ? r : x)));
          try {
            await n.update(r.id, routineProps(r, columns(), v));
          } catch (e) {
            if (before) setList((list) => list.map((x) => (x.id === r.id ? before : x)));
            throw e;
          }
          return r;
        }
        const page = await n.create(c.db, routineProps(r, columns(), v));
        const saved = { ...r, id: page.id, url: page.url || '' };
        setList((list) => [...list, saved]);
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
      const old = routine.supply.stock;
      if (!(await writeStock(routine, next))) return false;
      get().pushUndo(t('routines.restockedToast', { name: routine.name }), () => writeStock(routine, old));
      return true;
    },

    /** Pauses or resumes a routine (its history stays). */
    async setRoutinePaused(routine, paused) {
      const saved = await get().saveRoutine({ ...routine, paused });
      if (saved) toast(t(paused ? 'routines.pausedToast' : 'routines.resumedToast', { name: routine.name }));
      return saved;
    },

    /** Deletes a routine and its whole history (the form asks first). */
    async deleteRoutine(routine) {
      const c = conf();
      const n = N(c.acct);
      const list = get().routines.list;
      const logs = get().routines.logs;
      set((s) => ({ routines: { ...s.routines, list: s.routines.list.filter((x) => x.id !== routine.id), logs: s.routines.logs.filter((l) => l.routine !== routine.id.replace(/-/g, '')) } }));
      try {
        const pages = await n.queryAll(c.log, routineLogQuery(routine.id, (await names(n, c)).log));
        for (const p of pages) if (!p.archived) await n.archive(p.id);
        await n.archive(routine.id);
        toast(t('routines.deleted', { name: routine.name }));
        return true;
      } catch (e) {
        set((s) => ({ routines: { ...s.routines, list, logs } }));
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      }
    },

    /**
     * Gedaan: the next moment of today is done (a count routine: one more today). [time] picks a
     * moment ("08:00"); null takes the next one. Shows a toast with Ongedaan maken.
     */
    async tickRoutine(routine, { time, state = 'done' } = {}) {
      const now = new Date();
      const logs = get().routines.logs;
      let before = null;
      let after = null;
      if (routine.repeat === 'count') {
        if (state !== 'done') return false;
        before = dayEntry(routine, now, logs);
        after = before ? { ...before, count: before.count + 1 } : { routine: routine.id.replace(/-/g, ''), day: ymd(now), time: null, state: 'done', count: 1 };
      } else {
        const states = momentStates(routine, now, logs, now);
        const m = time !== undefined ? states.find((s) => s.time === time) : nextMoment(states);
        if (!m || m.state === state) return false;
        before = m.log || null;
        after = { ...(before || { routine: routine.id.replace(/-/g, ''), day: ymd(now), time: m.time, count: 1 }), state };
      }
      const id = await writeLog(routine, before, after);
      if (!id) return false;
      const label = t(state === 'skipped' ? 'routines.toastSkipped' : 'routines.toastDone', { name: routine.name });
      get().pushUndo(label, () => revert(routine, before, after, id));
      return true;
    },

    /**
     * Inplannen: puts [routine] in the calendar on [day] (a Date) at [time] ("HH:MM", null: the whole
     * day) as a log page in state Ingepland. Shows a toast with Ongedaan maken.
     */
    async planRoutine(routine, day, time) {
      const after = { routine: routine.id.replace(/-/g, ''), day: ymd(day), time: time || null, state: 'planned', count: 1 };
      const id = await writeLog(routine, null, after);
      if (!id) return false;
      get().pushUndo(t('routines.plannedToast', { name: routine.name }), () => revert(routine, null, after, id));
      return true;
    },

    /** Moves a calendar moment ([m] from calendarMoments) to [day] at [time]; an "Altijd" moment without a page gets one. */
    async moveRoutineMoment(m, day, time) {
      const r = m.routine;
      const before = m.log || null;
      const after = { ...(before || { routine: r.id.replace(/-/g, ''), count: 1, state: 'planned' }), day: ymd(day), time: time || null };
      if (before && before.day === after.day && before.time === after.time) return false;
      const id = await writeLog(r, before, after);
      if (!id) return false;
      get().pushUndo(t('routines.plannedToast', { name: r.name }), () => revert(r, before, after, id));
      return true;
    },

    /** Uit de kalender: a planned moment's page goes (only a page still in state Ingepland). */
    async unplanRoutine(m) {
      if (!m.log || m.log.state !== 'planned') return false;
      const before = m.log;
      const id = await writeLog(m.routine, before, null);
      if (!id) return false;
      get().pushUndo(t('routines.unplannedToast', { name: m.routine.name }), () => writeLog(m.routine, null, before));
      return true;
    },

    /**
     * Gedaan or Overslaan on a calendar moment [m]: its page gets that state (a new page for an
     * "Altijd" moment); a per-day count routine adds one to the day instead and its planned page goes.
     */
    async tickMoment(m, state = 'done') {
      const r = m.routine;
      if (r.repeat === 'count' && r.period === 'day') {
        if (state !== 'done') return m.log ? get().unplanRoutine(m) : false;
        const ok = await get().tickRoutine(r);
        if (ok && m.log && m.log.state === 'planned') await writeLog(r, m.log, null);
        return ok;
      }
      const before = m.log || null;
      const after = { ...(before || { routine: r.id.replace(/-/g, ''), count: 1, time: m.time }), day: before ? before.day : m.day, state };
      if (before && before.state === state) return false;
      const id = await writeLog(r, before, after);
      if (!id) return false;
      get().pushUndo(t(state === 'skipped' ? 'routines.toastSkipped' : 'routines.toastDone', { name: r.name }), () => revert(r, before, after, id));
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
    routineProgress: (routine) => countProgress(routine, new Date(), get().routines.logs, get().settings.weekStart),

    /**
     * Databases aanmaken in Notion: the routines database and its log under the page [parentId] of
     * Notion account [acct], then both are chosen in the settings.
     */
    async createRoutineDbs(acct, parentId) {
      const n = N(acct);
      try {
        // Made in the app's language (lib/routineNames.js).
        const v = appVocab();
        const db = await n.createDatabase(parentId, t('routines.createdTitle'), routinesDbProps(v));
        const log = await n.createDatabase(parentId, t('routines.createdLogTitle'), logDbProps(db.id, v));
        get().updateSettings((s) => ({ ...s, routines: { acct, db: db.id, log: log.id, dbTitle: db.title, logTitle: log.title } }));
        await get().loadRoutines();
        return true;
      } catch (e) {
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      }
    },

    /** Chooses (or with null clears) the routines or log database in the settings. */
    setRoutinesDb(kind, db) {
      get().updateSettings((s) => {
        const cur = s.routines || { acct: '0' };
        const acct = db ? db.acct || cur.acct || '0' : cur.acct || '0';
        // A database of another Notion account clears the other one: both must be in one workspace.
        const keepOther = acct === (cur.acct || '0');
        const next = { acct, db: keepOther ? cur.db : null, log: keepOther ? cur.log : null, dbTitle: keepOther ? cur.dbTitle : '', logTitle: keepOther ? cur.logTitle : '' };
        if (kind === 'log') Object.assign(next, { log: db ? db.id : null, logTitle: db ? db.title : '' });
        else Object.assign(next, { db: db ? db.id : null, dbTitle: db ? db.title : '' });
        return { ...s, routines: next };
      });
      get().loadRoutines();
    },
  };
}
