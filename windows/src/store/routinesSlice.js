// Routines in the store (docs/planner-spec.md, "Routines"; redesign docs/redesign/step3.md): loaded
// from and written to the two Notion databases chosen under Koppelingen › Notion › Routines. A routine
// belongs to a project (the Notion column Project); its planned moments are log pages with status
// Ingepland (step3.md section 1), never Google Calendar events, and ticking off uses up the period's
// plan. The rules (what is due, done, missed, which plan a tick uses up) are in lib/routines.js; here
// are only the reads and writes, each shown at once and undone on failure, and the one-time move of
// the redesign (lib/routineMove.js).
import { accountConnected } from '../lib/settings.js';
import { resolveLang } from '../lib/language.js';
import { detectVocab, legacyCategoryColumn, vocabFor } from '../lib/routineNames.js';
import { addDays, ymd } from '../lib/dates.js';
import { categoriesToProjects, finishSettings, moveDone, planRoutineMove, routineCalendarsToSearch } from '../lib/routineMove.js';
import { isTempId } from '../lib/outbox.js';
import { LOG_DAYS, SUPPLY_KEYS, momentMinutes, planToUseUp, keepWaitingLogs, packRoutinesCache, unpackRoutinesCache, hasHcColumn, restocked, stockDelta, supplyDbProps, routineLogQuery, countProgress, dayEntry, logDbProps, logFromPage, logProps, logQuery, momentStates, nextMoment, normalizeRoutine, routineFromPage, routineProject, routineProps, routinesDbProps, zoneOffset } from '../lib/routines.js';

const EMPTY = { list: [], logs: [], loading: false, error: null, loaded: false };
const tempId = () => `tmp-${Math.random().toString(36).slice(2)}`;
const lower = (s) => String(s || '').trim().toLowerCase();

/** The routines state and actions; [ctx] gives the store's own helpers. */
export function routinesSlice(set, get, { N, toast, t, errText, google }) {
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
  // The routines database's column names, as last read.
  let dbColumns = [];
  const appVocab = () => vocabFor(resolveLang(get().settings.lang));
  const names = async (n, c) => {
    const key = `${c.db}|${c.log}`;
    if (vocab.key !== key) {
      const [db, log] = await Promise.all([n.columns(c.db), n.columns(c.log)]);
      const fallback = appVocab();
      const dbV = detectVocab('routines', db, fallback);
      vocab = { key, db: dbV, log: detectVocab('log', log, dbV) };
      dbColumns = db;
      projectColumn = db.includes(dbV.props.project);
      supplyColumns = SUPPLY_KEYS.every((k) => db.includes(dbV.props[k]));
      minutesColumn = db.includes(dbV.props.minutes);
    }
    return vocab;
  };
  // Whether the routines database has the column Project (step3.md section 1). Before the one-time
  // move it may still be the old Categorie column: that one is renamed rather than a second added.
  let projectColumn = false;
  const ensureProjectColumn = async (n, c) => {
    const v = await names(n, c);
    if (projectColumn) return;
    const old = legacyCategoryColumn(dbColumns);
    await n.addProps(c.db, old ? { [old]: { name: v.db.props.project } } : { [v.db.props.project]: { select: { options: [] } } });
    dbColumns = [...dbColumns.filter((x) => x !== old), v.db.props.project];
    projectColumn = true;
  };
  // Whether it has the supply columns (Voorraad), added together with the first supply.
  let supplyColumns = false;
  const ensureSupplyColumns = async (n, c) => {
    const v = await names(n, c);
    if (supplyColumns) return;
    await n.addProps(c.db, supplyDbProps(v.db));
    supplyColumns = true;
  };
  // Whether it has the column Duur (a routine's own length), added when first set.
  let minutesColumn = false;
  const ensureMinutesColumn = async (n, c) => {
    const v = await names(n, c);
    if (minutesColumn) return;
    await n.addProps(c.db, { [v.db.props.minutes]: { number: {} } });
    minutesColumn = true;
  };
  const columns = () => ({ hc: hcColumn.db, project: projectColumn, supply: supplyColumns, minutes: minutesColumn });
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
    if (!before && !after) return null;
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

  /** Puts [routine]'s log back to [before] after [after] was written under [id] (a used-up plan: Ingepland with its old date). */
  const revert = (routine, before, after, id) => {
    const now = get().routines.logs.find((l) => l.id === id) || { ...after, id };
    return writeLog(routine, now, before ? { ...before, id } : null);
  };

  const projectOf = (r) => routineProject(r, get().settings.projects);
  const rid = (r) => String(r.id).replace(/-/g, '');
  // Planned moments are log pages Ingepland (step3.md section 1): the log is all there is.
  const allLogs = () => get().routines.logs;
  const pad = (n) => String(n).padStart(2, '0');
  const hm = (d) => `${pad(d.getHours())}:${pad(d.getMinutes())}`;
  /**
   * A tick-off of [routine] at [now] that uses up the period's plan (lib/routines.js planToUseUp): the
   * Ingepland page becomes [state] dated at the tick, one count; null when there is none.
   */
  const spendPlan = (routine, now) => {
    const plan = planToUseUp(routine, allLogs(), now, get().settings.weekStart);
    return plan ? { before: plan, after: { ...plan, state: 'done', day: ymd(now), time: hm(now), count: 1, minutes: null } } : null;
  };

  // The databases the routines shown come from ("<db>|<log>"); "" while none are chosen.
  const dbKey = () => {
    const c = conf();
    return c && c.db && c.log ? `${c.db}|${c.log}` : '';
  };
  let shownKey = '';
  // Whether the routines shown came from Notion just now (not the offline copy): the one-time move
  // only runs on those.
  let fresh = false;
  // The one-time move: running now, and the project chosen for routines without a category.
  let moving = false;
  let asked = false;

  return {
    routines: EMPTY,
    routinesReady: ready,

    /** The routines for the offline copy (lib/routines.js packRoutinesCache), or null. */
    routinesCache() {
      const key = dbKey();
      if (!key || key !== shownKey) return null;
      const cols = { hc: hcColumn.db, hcLog: hcColumn.log, project: projectColumn, supply: supplyColumns, minutes: minutesColumn };
      return packRoutinesCache(key, get().routines, vocab.key === key ? { db: vocab.db, log: vocab.log } : null, cols);
    },

    /** Opens with the routines of the offline copy, when they are of the databases chosen now. */
    restoreRoutines(cache) {
      const key = dbKey();
      const c = unpackRoutinesCache(cache, key);
      if (!c) return;
      if (c.vocab) {
        vocab = { key, db: c.vocab.db, log: c.vocab.log };
        hcColumn = { db: !!c.columns.hc, log: !!c.columns.hcLog };
        projectColumn = !!c.columns.project;
        supplyColumns = !!c.columns.supply;
        minutesColumn = !!c.columns.minutes;
      }
      shownKey = key;
      fresh = false;
      // An older copy may still say `category`: it is the project's name.
      const list = c.list.map((r) => (r.project === undefined && r.category !== undefined ? { ...r, project: r.category } : r));
      set({ routines: { list, logs: c.logs, loading: false, error: null, loaded: true } });
    },

    async loadRoutines() {
      fresh = false;
      if (!ready()) {
        set({ routines: { ...EMPTY, loaded: true } });
        return;
      }
      const c = conf();
      const key = dbKey();
      // Other databases than the ones shown: what is shown goes.
      if (key !== shownKey) set({ routines: { ...EMPTY, loading: true } });
      else set((s) => ({ routines: { ...s.routines, loading: true, error: null } }));
      shownKey = key;
      try {
        const n = N(c.acct);
        const v = await names(n, c);
        const [pages, logPages] = await Promise.all([n.queryAll(c.db, {}), n.queryAll(c.log, logQuery(ymd(addDays(new Date(), -LOG_DAYS)), v.log))]);
        hcColumn = { db: pages.some((p) => hasHcColumn(p, v.db)), log: logPages.some((p) => hasHcColumn(p, v.log)) };
        const list = pages.filter((p) => !p.archived).map((p) => routineFromPage(p, v.db)).filter((r) => r.name);
        const loaded = logPages.filter((p) => !p.archived).map((p) => logFromPage(p, v.log)).filter(Boolean);
        if (dbKey() !== key) return;
        // A tick-off that waits in the offline queue stays until it is sent.
        const logs = keepWaitingLogs(loaded, get().routines.logs, isTempId);
        fresh = true;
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
      // Nieuw project in the form: the project is made now (name only; its colour the next free one).
      if (r.project && !projectOf(r)) get().addProject?.(r.project);
      try {
        const v = (await names(n, c)).db;
        if (r.hc) await ensureHcColumn(n, c);
        if (r.project) await ensureProjectColumn(n, c);
        if (r.supply) await ensureSupplyColumns(n, c);
        if (r.minutes) await ensureMinutesColumn(n, c);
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

    /**
     * Writes project name [to] on every routine of project [from] (renamed, or deleted and its routines
     * moved; step3.md section 3). Shown at once; a failure says so and leaves the routines as they were.
     */
    async moveRoutinesToProject(from, to) {
      const c = conf();
      if (!c || !ready() || from === to) return true;
      const list = get().routines.list.filter((r) => lower(r.project) === lower(from));
      if (!list.length) return true;
      const n = N(c.acct);
      setList((all) => all.map((r) => (lower(r.project) === lower(from) ? { ...r, project: to } : r)));
      try {
        const v = (await names(n, c)).db;
        await ensureProjectColumn(n, c);
        for (const r of list) await n.update(r.id, { [v.props.project]: { select: { name: to } } });
        return true;
      } catch (e) {
        setList((all) => all.map((r) => list.find((x) => x.id === r.id) || r));
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      }
    },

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

    /** Deletes a routine and its whole history, planned moments included (the form asks first). */
    async deleteRoutine(routine) {
      const c = conf();
      const n = N(c.acct);
      const list = get().routines.list;
      const logs = get().routines.logs;
      set((s) => ({ routines: { ...s.routines, list: s.routines.list.filter((x) => x.id !== routine.id), logs: s.routines.logs.filter((l) => l.routine !== rid(routine)) } }));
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
     * Gedaan: the next moment of today is done (a count routine: one more today). It uses up the
     * period's plan (step3.md section 1, lib/routines.js planToUseUp): an Ingepland page becomes Gedaan
     * dated now; only without one a page is made. Overslaan: the next moment of today is skipped
     * (a planned one's page becomes Overgeslagen). [time] picks a moment ("08:00"); null takes the
     * next one. Shows a toast with Ongedaan maken (a used-up plan goes back to Ingepland, its old date).
     */
    async tickRoutine(routine, { time, state = 'done' } = {}) {
      const now = new Date();
      const logs = allLogs();
      let before = null;
      let after = null;
      const used = state === 'done' && time === undefined ? spendPlan(routine, now) : null;
      if (used) ({ before, after } = used);
      else if (routine.repeat === 'count') {
        if (state !== 'done') return false;
        before = dayEntry(routine, now, logs);
        after = before ? { ...before, count: before.count + 1 } : { routine: rid(routine), day: ymd(now), time: null, state: 'done', count: 1 };
      } else {
        const states = momentStates(routine, now, logs, now);
        const m = time !== undefined ? states.find((s) => s.time === time) : nextMoment(states);
        if (!m || m.state === state) return false;
        before = m.log || null;
        after = { ...(before || { routine: rid(routine), day: ymd(now), time: m.time, count: 1 }), state };
      }
      const id = await writeLog(routine, before, after);
      if (!id) return false;
      const label = t(state === 'skipped' ? 'routines.toastSkipped' : 'routines.toastDone', { name: routine.name });
      get().pushUndo(label, () => revert(routine, before, after, id));
      return true;
    },

    /** The Notion log: what was done, skipped and planned (Ingepland pages; step3.md section 1). */
    routineLogs: allLogs,

    /** The project of routine [r] (lib/routines.js routineProject), or null. */
    routineProjectOf: projectOf,

    /** How long a moment of [r] lasts: its own Duur, else its project's, else 15 minutes. */
    routineMinutesOf: (r) => momentMinutes(r, projectOf(r)),

    /**
     * Inplannen: puts [routine] in the calendar on [day] (a Date) at [time] ("HH:MM", null: the whole
     * day), [minutes] long (default its length): a new Ingepland log page. Shows a toast with Ongedaan maken.
     */
    async planRoutine(routine, day, time, { minutes, quiet = false } = {}) {
      const page = { routine: rid(routine), day: ymd(day), time: time || null, state: 'planned', count: 1, minutes: time ? minutes || momentMinutes(routine, projectOf(routine)) : null };
      const id = await writeLog(routine, null, page);
      if (!id) return null;
      if (!quiet) get().pushUndo(t('routines.plannedToast', { name: routine.name }), () => writeLog(routine, get().routines.logs.find((l) => l.id === id) || { ...page, id }, null));
      return { ...page, id };
    },

    /**
     * Moves a calendar moment ([m] from calendarMoments) to [day] at [time], [minutes] long (default:
     * as long as it was): its Ingepland page gets the new date; a moment without one (an "Altijd
     * inplannen" moment) gets a page there.
     */
    async moveRoutineMoment(m, day, time, { minutes, quiet = false } = {}) {
      const r = m.routine;
      const page = m.log && m.log.state === 'planned' ? m.log : null;
      const len = time ? minutes || (page && page.minutes) || momentMinutes(r, projectOf(r)) : null;
      if (!page) return !!(await get().planRoutine(r, day, time, { minutes: len, quiet }));
      const next = { ...page, day: ymd(day), time: time || null, minutes: len };
      if (next.day === page.day && next.time === page.time && next.minutes === page.minutes) return false;
      const id = await writeLog(r, page, next);
      if (!id) return false;
      if (!quiet) get().pushUndo(t('routines.plannedToast', { name: r.name }), () => writeLog(r, get().routines.logs.find((l) => l.id === id) || next, page));
      return true;
    },

    /** Uit de kalender: a planned moment's Ingepland page is archived. */
    async unplanRoutine(m) {
      if (!m.log || m.log.state !== 'planned') return false;
      const before = m.log;
      const id = await writeLog(m.routine, before, null);
      if (!id) return false;
      get().pushUndo(t('routines.unplannedToast', { name: m.routine.name }), () => writeLog(m.routine, null, before));
      return true;
    },

    /**
     * The status in a routine's panel, as a task's (Wim, 2026-12-14): [state] done, skipped or open for
     * [moment] (from calendarMoments or momentStates), else for today's next moment, else for a moment
     * now (a routine with nothing due or planned is logged at the current time). Open takes a tick back.
     */
    async setRoutineState(routine, moment, state) {
      const now = new Date();
      const logs = allLogs();
      let m = moment;
      if (!m) {
        const next = nextMoment(momentStates(routine, now, logs, now));
        m = next ? { routine, day: ymd(now), time: next.time, state: next.state, log: next.log || null } : null;
      }
      if (state === 'open') {
        const log = m && m.log && m.log.state !== 'planned' ? m.log : null;
        if (!log) return false;
        const id = await writeLog(routine, log, null);
        if (!id) return false;
        get().pushUndo(t('routines.toastOpen', { name: routine.name }), () => writeLog(routine, null, log));
        return true;
      }
      if (m) return get().tickMoment({ ...m, routine }, state);
      // Nothing due or planned today: Gedaan still uses up the period's plan, else a page now.
      const used = state === 'done' ? spendPlan(routine, now) : null;
      const before = used ? used.before : null;
      const after = used ? used.after : { routine: rid(routine), day: ymd(now), time: hm(now), state, count: 1 };
      const id = await writeLog(routine, before, after);
      if (!id) return false;
      get().pushUndo(t(state === 'skipped' ? 'routines.toastSkipped' : 'routines.toastDone', { name: routine.name }), () => revert(routine, before, after, id));
      return true;
    },

    /**
     * Gedaan or Overslaan on a calendar moment [m]: a planned moment's Ingepland page becomes Gedaan
     * (dated now: it is used up, step3.md section 1) or Overgeslagen (its date stays); a moment
     * without a page (an "Altijd" one) gets a new page. A per-day count routine: Gedaan adds one to
     * the day (using up this moment's page), Overslaan takes the moment out of the calendar.
     */
    async tickMoment(m, state = 'done') {
      const r = m.routine;
      const now = new Date();
      const planned = m.log && m.log.state === 'planned' ? m.log : null;
      if (r.repeat === 'count' && r.period === 'day') {
        if (state !== 'done') return planned ? get().unplanRoutine(m) : false;
        if (!planned) return get().tickRoutine(r);
      }
      const before = m.log || null;
      if (before && before.state === state) return false;
      const after =
        planned && state === 'done'
          ? { ...planned, state: 'done', day: ymd(now), time: hm(now), count: 1, minutes: null }
          : { ...(before || { routine: rid(r), count: 1, time: m.time }), day: before ? before.day : m.day, state, minutes: null };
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
    routineProgress: (routine) => countProgress(routine, new Date(), allLogs(), get().settings.weekStart),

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

    /**
     * The one-time move of the redesign (step3.md section 2, lib/routineMove.js): once the settings,
     * the routines (just loaded from Notion, or not set up) and the calendar list are there. Routine
     * categories become projects, routines without one get the project chosen in a question (asked
     * once per start; cancelled: asked again next start), the column Categorie becomes Project, the
     * routine events in Google Calendar become Ingepland log pages and are deleted, and the settings get
     * `v` 2. Every part checks first, so running it twice or on two devices does nothing extra.
     */
    async runRoutineMove() {
      const s0 = get().settings;
      if (moving || !s0 || moveDone(s0)) return;
      const routinesOn = ready();
      if (routinesOn && !fresh) return;
      if (!routinesOn && !get().routines.loaded) return;
      if (get().accounts.google.connected && !get().calendars.length) return;
      moving = true;
      try {
        const c = conf();
        const list = routinesOn ? get().routines.list : [];
        const n = routinesOn ? N(c.acct) : null;
        const v = routinesOn ? await names(n, c) : null;
        const projectName = v ? v.db.props.project : 'Project';
        let assignTo = null;
        let step = planRoutineMove({ settings: s0, routines: list, columns: dbColumns, projectColumn: projectName });
        if (step.ask.length) {
          // The new projects first, so the question can offer them.
          get().updateSettings((s) => categoriesToProjects(s, list));
          if (asked) return;
          asked = true;
          const answer = await get().ask({
            title: t('routines.moveAsk'),
            body: step.ask.map((r) => r.name).join(', '),
            pick: { options: get().settings.projects.map((p) => ({ value: p.name, label: p.name })), confirm: t('common.save'), other: { label: t('settings.newProject') } },
            cancel: true,
          });
          if (!answer) return;
          if (answer.other) {
            const name = answer.other;
            if (!get().settings.projects.some((p) => lower(p.name) === lower(name))) get().addProject(name);
            assignTo = name;
          } else assignTo = answer;
        }
        // Point 4: the routine events in every calendar that held routine moments.
        const events = [];
        if (get().accounts.google.connected && list.length) {
          const known = new Set(get().calendars.map((x) => x.id));
          const cals = routineCalendarsToSearch(get().settings).filter((id) => known.has(id));
          for (const cal of cals) for (const r of list) events.push(...(await google().routineEvents(cal, rid(r))));
        }
        step = planRoutineMove({ settings: get().settings, routines: list, columns: dbColumns, projectColumn: projectName, events, logs: routinesOn ? get().routines.logs : [], assignTo });
        if (step.ask.length) return;
        // Point 2 and 3: the project's name on the routines without one; the column renamed.
        if (routinesOn) {
          if (step.rename) {
            await n.addProps(c.db, { [step.rename.from]: { name: step.rename.to } });
            dbColumns = [...dbColumns.filter((x) => x !== step.rename.from), step.rename.to];
            projectColumn = true;
          }
          if (step.writes.length) {
            await ensureProjectColumn(n, c);
            for (const w of step.writes) await n.update(w.id, { [projectName]: { select: { name: w.project } } });
            const byId = new Map(step.writes.map((w) => [w.id, w.project]));
            setList((all) => all.map((r) => (byId.has(r.id) ? { ...r, project: byId.get(r.id) } : r)));
          }
        }
        // Point 4: the moments become Ingepland log pages, then every routine event goes.
        if (routinesOn) {
          const byRid = new Map(get().routines.list.map((r) => [rid(r), r]));
          for (const p of step.pages) {
            const r = byRid.get(p.routine);
            // A page that can't be written stops the move here (writeLog says so); the next start tries again.
            if (r && !(await writeLog(r, null, { ...p, state: 'planned', count: 1 }))) return;
          }
        }

        for (const d of step.deletes) {
          await google().remove(d.calId, d.id, 'none').catch((e) => (e && (e.status === 404 || e.status === 410) ? null : Promise.reject(e)));
        }
        // Point 5: the settings, as they are now (another change since is kept).
        const hadSomething = list.length > 0 || Object.keys((s0.routines && s0.routines.cats) || {}).length > 0;
        get().updateSettings((s) => finishSettings(categoriesToProjects(s, get().routines.list)));
        if (step.deletes.length) await get().loadEvents?.({ quiet: true });
        if (hadSomething) toast(t('routines.moved'));
      } catch (e) {
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
      } finally {
        moving = false;
      }
    },
  };
}
