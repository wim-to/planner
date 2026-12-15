// Routines in the store (docs/planner-spec.md, "Routines"): loaded from and written to the two
// Notion databases chosen under Instellingen › Routines. The rules (what is due, done, missed) are
// in lib/routines.js; here are only the reads and writes, each shown at once and undone on failure.
import { accountConnected } from '../lib/settings.js';
import { resolveLang } from '../lib/language.js';
import { detectVocab, vocabFor } from '../lib/routineNames.js';
import { addDays, ymd } from '../lib/dates.js';
import { isEventLog, legacyPlanned, momentEvent, routinePlace, seriesChanges, seriesRoutines, withEventLogs } from '../lib/routineEvents.js';
import { nearestEventColor } from '../lib/planning.js';
import { isTempId } from '../lib/outbox.js';
import { LOG_DAYS, SUPPLY_KEYS, keepWaitingLogs, packRoutinesCache, unpackRoutinesCache, hasHcColumn, restocked, stockDelta, supplyDbProps, routineLogQuery, countProgress, dayEntry, logDbProps, logFromPage, logProps, logQuery, momentStates, nextMoment, normalizeRoutine, routineFromPage, routineProps, routinesDbProps, zoneOffset } from '../lib/routines.js';

const EMPTY = { list: [], logs: [], loading: false, error: null, loaded: false };
const tempId = () => `tmp-${Math.random().toString(36).slice(2)}`;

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
      minutesColumn = db.includes(dbV.props.minutes);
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
  // Whether it has the column Duur (a routine's own length in the calendar), added when first set.
  let minutesColumn = false;
  const ensureMinutesColumn = async (n, c) => {
    const v = await names(n, c);
    if (minutesColumn) return;
    await n.addProps(c.db, { [v.db.props.minutes]: { number: {} } });
    minutesColumn = true;
  };
  const columns = () => ({ hc: hcColumn.db, category: catColumn, supply: supplyColumns, minutes: minutesColumn });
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
  async function writeLog(routine, before0, after0) {
    // A planned moment in Google Calendar has no page: ticking it off makes one, going back to
    // planned removes the page (the event stays).
    const strip = (x) => {
      if (!x || isEventLog(x)) return null;
      const { event: _event, ...rest } = x;
      return rest;
    };
    const before = strip(before0);
    const after = strip(after0);
    if (!before && !after) return before0 ? before0.id : null;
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
    return writeLog(routine, now, before && !isEventLog(before) ? { ...before, id } : null);
  };

  // Google Calendar (lib/routineEvents.js): planned moments are events in the category's calendar.
  const tz = () => Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC';
  // The routines' setup with the projects, as routinePlace reads which project holds a category (2026-12-15).
  const confP = () => {
    const c = conf();
    return c && { ...c, projects: get().settings.projects };
  };
  const placeOf = (r) => routinePlace(r, confP());
  const evOf = (m) => {
    const e = m && m.log && m.log.event;
    return e ? get().events.find((x) => x.calId === e.calId && x.id === e.id) || null : null;
  };
  /** Writes [r]'s "Altijd inplannen" series after it changed from [before] (null: new); a failure only says so. */
  const syncSeries = async (before, after, confBefore = confP()) => {
    const g = google();
    if (!get().accounts.google.connected) return;
    const { write, remove } = seriesChanges(before, after, confP(), new Date(), tz(), confBefore);
    if (!write.length && !remove.length) return;
    try {
      for (const x of remove) await g.remove(x.cal, x.id, 'none').catch((e) => (e && (e.status === 404 || e.status === 410) ? null : Promise.reject(e)));
      for (const x of write) {
        const color = after && placeOf(after).color;
        const body = { ...x.body, ...(color ? { colorId: nearestEventColor(color) } : {}), status: 'confirmed' };
        await g.insert(x.cal, { id: x.id, ...body }, 'none').catch((e) => (e && e.status === 409 ? g.patch(x.cal, x.id, body, 'none') : Promise.reject(e)));
      }
      await get().loadEvents({ quiet: true });
    } catch (e) {
      toast(t('toast.saveFailed', { error: errText(e) }), 'error');
    }
  };
  // "Altijd inplannen" set before routines were in Google: written once per session when its series is not seen.
  const ensured = new Set();
  // Old pages Ingepland turned into events this session (migratePlannedRoutines).
  const migrated = new Set();
  // Whether the routines shown came from Notion just now: the offline copy, or a load that failed,
  // may still say "Altijd inplannen" after it was turned off on another device.
  let fresh = false;
  const ensureSeries = () => {
    const c = conf();
    if (!fresh || !c || !get().accounts.google.connected) return;
    const seen = new Set(get().events.filter((e) => e.routineAt).map((e) => e.routineId));
    for (const r of get().routines.list) {
      const id = r.id.replace(/-/g, '');
      if (!r.always || r.paused || ensured.has(id) || seen.has(id) || !placeOf(r).cal) continue;
      ensured.add(id);
      syncSeries(null, r);
    }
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
  // The log with the planned moments of the loaded events in it, kept while neither changes.
  let merged = { logs: null, events: null, out: [] };
  const allLogs = () => {
    const { routines, events } = get();
    if (merged.logs !== routines.logs || merged.events !== events) merged = { logs: routines.logs, events, out: withEventLogs(routines.logs, events) };
    return merged.out;
  };

  // The databases the routines shown come from ("<db>|<log>"); "" while none are chosen.
  const dbKey = () => {
    const c = conf();
    return c && c.db && c.log ? `${c.db}|${c.log}` : '';
  };
  let shownKey = '';

  return {
    routines: EMPTY,
    routinesReady: ready,

    /** The routines for the offline copy (lib/routines.js packRoutinesCache), or null. */
    routinesCache() {
      const key = dbKey();
      if (!key || key !== shownKey) return null;
      const columns = { hc: hcColumn.db, hcLog: hcColumn.log, category: catColumn, supply: supplyColumns, minutes: minutesColumn };
      return packRoutinesCache(key, get().routines, vocab.key === key ? { db: vocab.db, log: vocab.log } : null, columns);
    },

    /** Opens with the routines of the offline copy, when they are of the databases chosen now. */
    restoreRoutines(cache) {
      const key = dbKey();
      const c = unpackRoutinesCache(cache, key);
      if (!c) return;
      if (c.vocab) {
        vocab = { key, db: c.vocab.db, log: c.vocab.log };
        hcColumn = { db: !!c.columns.hc, log: !!c.columns.hcLog };
        catColumn = !!c.columns.category;
        supplyColumns = !!c.columns.supply;
        minutesColumn = !!c.columns.minutes;
      }
      shownKey = key;
      fresh = false;
      set({ routines: { list: c.list, logs: c.logs, loading: false, error: null, loaded: true } });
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
      try {
        const v = (await names(n, c)).db;
        if (r.hc) await ensureHcColumn(n, c);
        if (r.category) await ensureCatColumn(n, c);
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
          await syncSeries(before || null, r);
          return r;
        }
        const page = await n.create(c.db, routineProps(r, columns(), v));
        const saved = { ...r, id: page.id, url: page.url || '' };
        setList((list) => [...list, saved]);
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
        await syncSeries(routine, null);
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
      const logs = allLogs();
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

    /** The Notion log with the moments planned in Google Calendar in it (lib/routineEvents.js withEventLogs). */
    routineLogs: allLogs,

    /** Routines whose "Altijd inplannen" moments come from Google (calendarMoments' [series]). */
    routineSeries: () => seriesRoutines(get().routines.list, confP()),

    /** Writes missing "Altijd inplannen" series (after the events are loaded). */
    ensureRoutineSeries: ensureSeries,

    /**
     * Turns the old log pages Ingepland into Google Calendar events (lib/routineEvents.js
     * legacyPlanned), quietly, after routines and events are loaded from their services. A routine
     * whose category has no calendar keeps its page until it gets one.
     */
    async migratePlannedRoutines() {
      if (!fresh || !conf() || !get().accounts.google.connected) return;
      for (const { routine, log, covered } of legacyPlanned(get().routines.logs, get().routines.list, get().events, isTempId)) {
        if (migrated.has(log.id) || !placeOf(routine).cal) continue;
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
    async planRoutine(routine, day, time, { minutes, free } = {}) {
      const body = momentBody(routine, ymd(day), time || null, minutes, free);
      if (!body) return false;
      const ev = await get().createEvent(body);
      if (!ev) return false;
      get().pushUndo(t('routines.plannedToast', { name: routine.name }), () => get().removeCreated(ev));
      return true;
    },

    /**
     * Moves a calendar moment ([m] from calendarMoments) to [day] at [time], [minutes] long (default:
     * as long as it was): its event moves; a moment without one (an old page Ingepland, or "Altijd
     * inplannen" without a calendar) gets an event and its page goes.
     */
    async moveRoutineMoment(m, day, time, { minutes, free } = {}) {
      const r = m.routine;
      const ev = evOf(m);
      const dayKey = ymd(day);
      if (ev) {
        const len = minutes || (m.log.event.minutes) || placeOf(r).minutes;
        const b = momentEvent(r, placeOf(r), dayKey, time || null, len);
        const sameTime = m.day === dayKey && (m.time || null) === (time || null) && (!minutes || minutes === m.log.event.minutes);
        if (sameTime && (free === undefined || (free ? 'transparent' : 'opaque') === ev.transparency)) return false;
        const changes = { start: b.start, end: b.end, allDay: b.allDay };
        if (free !== undefined) changes.transparency = free ? 'transparent' : 'opaque';
        const old = { start: ev.start, end: ev.end, allDay: ev.allDay, transparency: ev.transparency };
        const saved = await get().saveEvent(ev, { ...changes, noUndo: true });
        if (!saved) return false;
        get().pushUndo(t('routines.plannedToast', { name: r.name }), () => get().saveEvent(saved, { ...old, noUndo: true }));
        return true;
      }
      const before = m.log && m.log.state === 'planned' ? m.log : null;
      if (!(await get().planRoutine(r, day, time, { minutes, free }))) return false;
      if (before) await writeLog(r, before, null);
      return true;
    },

    /** Uit de kalender: a planned moment's event goes (or an old page still in state Ingepland). */
    async unplanRoutine(m) {
      const ev = evOf(m);
      if (ev) {
        if (!(await get().removeEventQuietly(ev))) return false;
        // A single moment comes back as a new event; a moment of "Altijd inplannen" stays out.
        if (!ev.recurringEventId) get().pushUndo(t('routines.unplannedToast', { name: m.routine.name }), () => get().createEvent({ calId: ev.calId, title: ev.title, start: ev.start, end: ev.end, allDay: ev.allDay, transparency: ev.transparency, colorId: ev.colorId || undefined, extendedProperties: { private: { plannerRoutine: ev.routineId } } }));
        else toast(t('routines.unplannedToast', { name: m.routine.name }));
        return true;
      }
      if (!m.log || m.log.state !== 'planned') return false;
      const before = m.log;
      const id = await writeLog(m.routine, before, null);
      if (!id) return false;
      get().pushUndo(t('routines.unplannedToast', { name: m.routine.name }), () => writeLog(m.routine, null, before));
      return true;
    },

    /**
     * A category's settings ([name], "" = Zonder categorie): {cal, free, color, minutes}. The repeating
     * events of its routines move along when its calendar, busy/free, colour or length changes.
     */
    /**
     * Puts category [name] ("" = Geen categorie) in project [projectId], out of every other project;
     * null: in none (Wim, 2026-12-15). Its routines' repeating events move along.
     */
    async setCategoryProject(name, projectId) {
      const before = confP();
      get().updateSettings((s) => ({
        ...s,
        projects: s.projects.map((p) => {
          const had = Array.isArray(p.routineCats) ? p.routineCats : [];
          const rest = had.filter((c) => c !== name);
          const next = p.id === projectId ? [...rest, name] : rest;
          return next.length === had.length && next.every((c, i) => c === had[i]) && (p.id !== projectId || had.includes(name)) ? p : { ...p, routineCats: next };
        }),
      }));
      if (!before) return;
      const touched = get().routines.list.filter((r) => r.always && (r.category || '') === name);
      for (const r of touched) await syncSeries(r, r, before);
      get().loadEvents({ quiet: true, fresh: true });
    },

    async setRoutineCat(name, patch) {
      const before = confP();
      if (!before) return;
      const cats = { ...(before.cats || {}), [name]: { ...(before.cats && before.cats[name]), ...patch } };
      get().updateSettings((s) => ({ ...s, routines: { ...s.routines, cats } }));
      const touched = get().routines.list.filter((r) => r.always && (name === '' || (r.category || '') === name));
      for (const r of touched) await syncSeries(r, r, before);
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
        const log = m && m.log && !isEventLog(m.log) && m.log.state !== 'planned' ? m.log : null;
        if (!log) return false;
        const id = await writeLog(routine, log, null);
        if (!id) return false;
        get().pushUndo(t('routines.toastOpen', { name: routine.name }), () => writeLog(routine, null, log));
        return true;
      }
      if (m) return get().tickMoment({ ...m, routine }, state);
      const pad = (n) => String(n).padStart(2, '0');
      const after = { routine: routine.id.replace(/-/g, ''), day: ymd(now), time: `${pad(now.getHours())}:${pad(now.getMinutes())}`, state, count: 1 };
      const id = await writeLog(routine, null, after);
      if (!id) return false;
      get().pushUndo(t(state === 'skipped' ? 'routines.toastSkipped' : 'routines.toastDone', { name: routine.name }), () => revert(routine, null, after, id));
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
  };
}
