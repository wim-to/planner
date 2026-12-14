// Routines in the store (docs/planner-spec.md, "Routines"): loaded from and written to the two
// Notion databases chosen under Instellingen › Routines. The rules (what is due, done, missed) are
// in lib/routines.js; here are only the reads and writes, each shown at once and undone on failure.
import { accountConnected } from '../lib/settings.js';
import { addDays, ymd } from '../lib/dates.js';
import { LOG_DAYS, LOG_PROPS, countProgress, dayEntry, logDbProps, logFromPage, logProps, logQuery, momentStates, nextMoment, normalizeRoutine, routineFromPage, routineProps, routinesDbProps, zoneOffset } from '../lib/routines.js';

const EMPTY = { list: [], logs: [], loading: false, error: null, loaded: false };
const tempId = () => `tmp-${Math.random().toString(36).slice(2)}`;

/** The routines state and actions; [ctx] gives the store's own helpers. */
export function routinesSlice(set, get, { N, toast, t, errText }) {
  const conf = () => get().settings.routines || null;
  const ready = () => {
    const c = conf();
    return !!(c && c.db && c.log && accountConnected(get().accounts, 'notion', c.acct));
  };
  const setLogs = (fn) => set((s) => ({ routines: { ...s.routines, logs: fn(s.routines.logs) } }));
  const setList = (fn) => set((s) => ({ routines: { ...s.routines, list: fn(s.routines.list) } }));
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
      if (before && after) await n.update(id, logProps(routine, after, offset));
      else if (after) {
        const page = await n.create(c.log, logProps(routine, after, offset));
        swapLog(id, { ...after, id: page.id });
        return page.id;
      } else await n.archive(id);
      return id;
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
        const [pages, logPages] = await Promise.all([n.queryAll(c.db, {}), n.queryAll(c.log, logQuery(ymd(addDays(new Date(), -LOG_DAYS))))]);
        const list = pages.filter((p) => !p.archived).map(routineFromPage).filter((r) => r.name);
        const logs = logPages.filter((p) => !p.archived).map(logFromPage).filter(Boolean);
        set({ routines: { list, logs, loading: false, error: null, loaded: true } });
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
        if (r.id) {
          const before = get().routines.list.find((x) => x.id === r.id);
          setList((list) => list.map((x) => (x.id === r.id ? r : x)));
          try {
            await n.update(r.id, routineProps(r));
          } catch (e) {
            if (before) setList((list) => list.map((x) => (x.id === r.id ? before : x)));
            throw e;
          }
          return r;
        }
        const page = await n.create(c.db, routineProps(r));
        const saved = { ...r, id: page.id, url: page.url || '' };
        setList((list) => [...list, saved]);
        return saved;
      } catch (e) {
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return null;
      }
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
        const pages = await n.queryAll(c.log, { filter: { property: LOG_PROPS.routine, relation: { contains: routine.id } } });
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
        const db = await n.createDatabase(parentId, t('routines.createdTitle'), routinesDbProps());
        const log = await n.createDatabase(parentId, t('routines.createdLogTitle'), logDbProps(db.id));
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
