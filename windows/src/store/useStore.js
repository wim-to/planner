// The app state and every action (zustand). Data comes from the external services; the store keeps
// a local cache so the app opens offline, and writes go straight to the service of record
// (Notion, Google Calendar, ClickUp) or to the synced Planner documents.
import { create } from 'zustand';
import { createGoogle, toGoogleTimes } from '../lib/google.js';
import { createNotion, dateValue } from '../lib/notion.js';
import { createClickUp, dueToClickUp, taskFromClickUp } from '../lib/clickup.js';
import { createSyncDoc, emptyPlanning } from '../lib/syncDoc.js';
import { defaultSettings, newProject, normalizeSettings } from '../lib/settings.js';
import { addDays, addMinutes, dayStart, offsetISO, parseYMD, viewRange, ymd } from '../lib/dates.js';
import { checkMeetingLink, linkToMeeting, parseSlot, planRange, slotDescription, taskTimes, unlinkFromMeeting } from '../lib/planning.js';
import { entryFromPage, pickOpdracht, startProperties, stopBlocker, stopProperties } from '../lib/timeTracking.js';
import { createCalsyncClient, normalizeCalsync, tokenAction } from '../lib/calsync.js';
import { translate } from '../i18n.js';

const POLL_MS = 60000;
let docs = { settings: null, planning: null };
let api = null;
let pollTimer = null;

const normalizePlanning = (x) => ({ ...(x && typeof x === 'object' ? x : {}), plans: { ...(x && x.plans) }, meetings: { ...(x && x.meetings) } });
export const sourceId = (project, i) => `${project.id}#${i}`;
const errText = (e) => (e && e.message) || String(e);
const DEVICE_KEY = 'planner.device';
const CACHE_KEY = 'planner.cache';

function readDevice(storage) {
  const d = storage.get(DEVICE_KEY) || {};
  return { view: d.view || null, anchor: d.anchor || ymd(new Date()), tab: d.tab === 'time' ? 'time' : 'tasks', board: false, dockOpen: d.dockOpen !== false };
}

export const useStore = create((set, get) => {
  const t = (key, vars) => translate(get().settings.lang, key, vars);
  const toast = (text, kind = 'info') => {
    const id = Math.random().toString(36).slice(2);
    set((s) => ({ toasts: [...s.toasts, { id, text, kind }] }));
    setTimeout(() => set((s) => ({ toasts: s.toasts.filter((x) => x.id !== id) })), kind === 'error' ? 8000 : 4500);
  };
  const saveDevice = () => {
    const s = get();
    s.platform?.storage.set(DEVICE_KEY, { view: s.device.view, anchor: s.device.anchor, tab: s.device.tab, dockOpen: s.device.dockOpen });
  };
  const saveCache = () => {
    const s = get();
    s.platform?.storage.set(CACHE_KEY, { calendars: s.calendars, tasks: Object.fromEntries(Object.entries(s.tasks).map(([k, v]) => [k, { list: v.list }])), cu: s.cu });
  };
  const patchTask = (key, changes) =>
    set((s) => {
      const tasks = {};
      for (const [sid, v] of Object.entries(s.tasks)) tasks[sid] = { ...v, list: v.list.map((x) => (x.key === key ? { ...x, ...changes } : x)) };
      return { tasks };
    });
  const allTasks = () => Object.values(get().tasks).flatMap((v) => v.list);
  const findTask = (key) => allTasks().find((x) => x.key === key) || null;
  const range = () => {
    const s = get();
    return viewRange(s.device.view || s.settings.view, parseYMD(s.device.anchor), s.settings.weekStart);
  };

  return {
    platform: null,
    ready: false,
    settings: defaultSettings(),
    planning: emptyPlanning(),
    syncStatus: 'saved',
    device: { view: null, anchor: ymd(new Date()), tab: 'tasks', board: false, dockOpen: true },
    accounts: { google: { connected: false }, notion: { connected: false }, clickup: { connected: false } },
    signingIn: null,
    calendars: [],
    calError: null,
    events: [],
    eventErrors: {},
    loadingEvents: false,
    tasks: {},
    schemas: {},
    cu: { user: null, teams: [] },
    entries: [],
    timeErrors: {},
    timeStatusType: {},
    panel: null,
    confirm: null,
    settingsOpen: false,
    toasts: [],
    now: Date.now(),
    toast,

    // ---------- start ----------
    async init(platform) {
      api = { google: createGoogle(platform.request), notion: createNotion(platform.request), clickup: createClickUp(platform.request), calsync: createCalsyncClient(platform.request) };
      const device = readDevice(platform.storage);
      const cache = platform.storage.get(CACHE_KEY) || {};
      set({ platform, device, calendars: cache.calendars || [], tasks: Object.fromEntries(Object.entries(cache.tasks || {}).map(([k, v]) => [k, { list: v.list || [], error: null, loading: false }])), cu: cache.cu || { user: null, teams: [] } });
      const docOpts = (name, kind, initial, normalize, key) => ({
        name,
        kind,
        initial,
        normalize,
        storage: platform.storage,
        request: (method, body) => platform.request('sync', { method, path: name, ...(body ? { body } : {}) }),
        onData: (data) => {
          set({ [key]: data });
          if (key === 'settings') platform.setTheme(data.theme);
        },
        onStatus: (syncStatus) => set({ syncStatus }),
      });
      docs.settings = createSyncDoc(docOpts('settings', 'settings', defaultSettings(), normalizeSettings, 'settings'));
      docs.planning = createSyncDoc(docOpts('planning', 'planning', emptyPlanning(), normalizePlanning, 'planning'));
      set({ settings: docs.settings.get(), planning: docs.planning.get() });
      platform.setTheme(get().settings.theme);

      const signIn = await platform.completeSignIn();
      if (signIn && signIn.error) toast(t('toast.signInFailed', { service: t(`service.${signIn.service}`) }), 'error');
      set({ accounts: await platform.accounts() });
      platform.onAuthChanged(async () => {
        const accounts = await platform.accounts();
        set({ accounts });
        for (const svc of ['google', 'notion', 'clickup']) if (accounts[svc].expired) toast(t('toast.expired', { service: t(`service.${svc}`) }), 'error');
      });
      platform.onFocus(() => get().refreshAll({ quiet: true }));
      set({ ready: true });
      if (get().accounts.google.connected) await get().afterGoogle();
      clearInterval(pollTimer);
      pollTimer = setInterval(() => get().poll(), POLL_MS);
      setInterval(() => set({ now: Date.now() }), 15000);
    },

    async afterGoogle() {
      await Promise.all([docs.settings.pull(), docs.planning.pull()]);
      await get().loadCalendars();
      await get().refreshAll();
    },

    async poll() {
      if (!get().accounts.google.connected) return;
      await Promise.all([docs.settings.pull(), docs.planning.pull()]);
      await Promise.all([get().loadTime(), get().loadEvents({ quiet: true })]);
    },

    async refreshAll({ quiet = false } = {}) {
      if (!get().accounts.google.connected) return;
      if (quiet) await Promise.all([docs.settings.pull(), docs.planning.pull()]);
      await Promise.all([get().loadEvents({ quiet }), get().loadTasks(), get().loadTime()]);
      await get().reconcileMeetings();
    },

    // ---------- accounts ----------
    async signIn(service) {
      const { platform } = get();
      set({ signingIn: service });
      try {
        await platform.signIn(service);
        set({ accounts: await platform.accounts() });
        if (service === 'google') await get().afterGoogle();
        else await get().loadTasks();
      } catch (e) {
        if (!/CANCELLED/.test(errText(e))) toast(t('toast.signInFailed', { service: t(`service.${service}`) }), 'error');
      } finally {
        set({ signingIn: null });
      }
    },
    cancelSignIn: () => get().platform.cancelSignIn(),
    async signOut(service) {
      await get().platform.signOut(service);
      set({ accounts: await get().platform.accounts() });
      if (service !== 'google') set((s) => ({ tasks: Object.fromEntries(Object.entries(s.tasks).filter(([sid]) => !get().sourceOf(sid) || get().sourceOf(sid).type !== service)) }));
      saveCache();
    },
    sourceOf(sid) {
      const [pid, i] = sid.split('#');
      const p = get().settings.projects.find((x) => x.id === pid);
      return p ? p.sources[Number(i)] : null;
    },

    // ---------- settings ----------
    updateSettings(fn) {
      const before = get().settings;
      const next = normalizeSettings(fn(structuredClone(before)));
      set({ settings: next });
      docs.settings.change(next);
      if (next.theme !== before.theme) get().platform.setTheme(next.theme);
      if (next.lang !== before.lang) get().platform.setLocale(next.lang);
      return next;
    },
    flushSettings: () => docs.settings.flush(),
    addProject(name) {
      let id;
      get().updateSettings((s) => {
        const p = newProject(s, name);
        id = p.id;
        s.projects.push(p);
        return s;
      });
      return id;
    },

    // ---------- view ----------
    setView(view) {
      set((s) => ({ device: { ...s.device, view } }));
      saveDevice();
      get().loadEvents();
      get().loadTime();
    },
    setAnchor(date) {
      set((s) => ({ device: { ...s.device, anchor: ymd(date) } }));
      saveDevice();
      get().loadEvents();
      get().loadTime();
    },
    setDevice(patch) {
      set((s) => ({ device: { ...s.device, ...patch } }));
      saveDevice();
    },
    range,
    openPanel: (panel) => set({ panel }),
    closePanel: () => set({ panel: null }),
    ask: (confirm) => new Promise((resolve) => set({ confirm: { ...confirm, resolve } })),
    answer(value) {
      const c = get().confirm;
      set({ confirm: null });
      if (c) c.resolve(value);
    },

    // ---------- calendars and events ----------
    async loadCalendars() {
      try {
        const calendars = await api.google.calendars();
        set({ calendars, calError: null });
        saveCache();
      } catch (e) {
        set({ calError: errText(e) });
      }
    },
    calOn(id) {
      const c = get().settings.cal[id];
      return c ? c.on !== false : true;
    },
    calColor(id) {
      const c = get().settings.cal[id];
      return (c && c.color) || (get().calendars.find((x) => x.id === id) || {}).color || '#2D7FF9';
    },
    async loadEvents({ quiet = false } = {}) {
      const { calendars, settings } = get();
      if (!calendars.length) return;
      const r = range();
      const from = addDays(r.start, -1);
      const to = addDays(r.end, 1);
      if (!quiet) set({ loadingEvents: true });
      const wanted = calendars.filter((c) => get().calOn(c.id) || c.id === settings.slotCal);
      const results = await Promise.all(wanted.map((c) => api.google.events(c.id, from, to).then((list) => ({ id: c.id, list }), (e) => ({ id: c.id, error: errText(e) }))));
      const events = [];
      const eventErrors = {};
      for (const res of results) {
        if (res.error) {
          eventErrors[res.id] = res.error;
          events.push(...get().events.filter((ev) => ev.calId === res.id));
        } else events.push(...res.list);
      }
      set({ events, eventErrors, loadingEvents: false, loadedRange: { from, to } });
    },

    eventWrite: async (fn) => {
      try {
        return await fn();
      } catch (e) {
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        await get().loadEvents({ quiet: true });
        return null;
      }
    },

    async createEvent({ calId, title, start, end, allDay = false, transparency, description }) {
      return get().eventWrite(async () => {
        const ev = await api.google.insert(calId, { summary: title, ...toGoogleTimes(start, end, allDay), ...(transparency ? { transparency } : {}), ...(description ? { description } : {}) });
        set((s) => ({ events: [...s.events, ev] }));
        return ev;
      });
    },

    /** Saves an event change; for an event with guests, asks whether to notify them first. */
    async saveEvent(ev, changes) {
      let sendUpdates = 'none';
      if (ev.hasGuests) {
        const choice = await get().ask({ title: t('notify.title'), body: t('notify.body'), options: [{ value: 'none', label: t('notify.no'), primary: true }, { value: 'all', label: t('notify.yes') }], cancel: true });
        if (!choice) return null;
        sendUpdates = choice;
      }
      return get().eventWrite(async () => {
        const body = {};
        if (changes.title !== undefined) body.summary = changes.title;
        if (changes.description !== undefined) body.description = changes.description;
        if (changes.transparency !== undefined) body.transparency = changes.transparency;
        if (changes.start) Object.assign(body, toGoogleTimes(changes.start, changes.end, changes.allDay ?? ev.allDay));
        let saved = Object.keys(body).length ? await api.google.patch(ev.calId, ev.id, body, sendUpdates) : ev;
        if (changes.calId && changes.calId !== ev.calId) saved = await api.google.move(ev.calId, ev.id, changes.calId);
        set((s) => ({ events: s.events.map((x) => (x.calId === ev.calId && x.id === ev.id ? saved : x)) }));
        if (get().panel && get().panel.type === 'event' && get().panel.id === ev.id) set({ panel: { type: 'event', calId: saved.calId, id: saved.id } });
        if (changes.start && parseSlot(ev.description).keys.length && saved.calId === get().settings.slotCal) await get().planSlotTasks(saved);
        await get().reconcileMeetings();
        return saved;
      });
    },

    async deleteEvent(ev) {
      const ok = await get().ask({ title: t('event.deleteTitle'), body: ev.hasGuests ? t('event.deleteGuests') : t('event.deleteBody', { title: ev.title || t('event.untitled') }), options: [{ value: true, label: t('common.delete'), danger: true }], cancel: true });
      if (!ok) return;
      await get().eventWrite(async () => {
        await api.google.remove(ev.calId, ev.id, 'none');
        set((s) => ({ events: s.events.filter((x) => !(x.calId === ev.calId && x.id === ev.id)), panel: null }));
      });
    },

    // ---------- tasks ----------
    async ensureClickUp() {
      const cu = get().cu;
      if (cu.user && cu.teams.length) return cu;
      const [user, teams] = await Promise.all([api.clickup.user(), api.clickup.teams()]);
      set({ cu: { user, teams } });
      return { user, teams };
    },
    async schemaFor(dbId, force = false) {
      const cached = get().schemas[dbId];
      if (cached && !force) return cached;
      const schema = await api.notion.schema(dbId);
      set((s) => ({ schemas: { ...s.schemas, [dbId]: schema } }));
      return schema;
    },
    async loadTasks() {
      const { settings, accounts } = get();
      const jobs = [];
      for (const p of settings.projects) {
        p.sources.forEach((src, i) => {
          const sid = sourceId(p, i);
          if (!accounts[src.type]?.connected) return;
          jobs.push(
            (async () => {
              set((s) => ({ tasks: { ...s.tasks, [sid]: { list: s.tasks[sid]?.list || [], error: null, loading: true } } }));
              try {
                let list;
                if (src.type === 'notion') {
                  const schema = await get().schemaFor(src.db, true);
                  list = await api.notion.tasks(src, schema, p.id);
                } else {
                  const { user, teams } = await get().ensureClickUp();
                  const raw = await api.clickup.tasks(src, { userId: user.id, teams });
                  const plans = get().planning.plans;
                  list = raw.map((x) => taskFromClickUp(x, { projectId: p.id, plans, tz: user.timezone })).filter((x) => !x.done);
                }
                set((s) => ({ tasks: { ...s.tasks, [sid]: { list, error: null, loading: false } } }));
              } catch (e) {
                set((s) => ({ tasks: { ...s.tasks, [sid]: { list: s.tasks[sid]?.list || [], error: errText(e), loading: false } } }));
              }
            })(),
          );
        });
      }
      await Promise.all(jobs);
      const valid = new Set(settings.projects.flatMap((p) => p.sources.map((_, i) => sourceId(p, i))));
      set((s) => ({ tasks: Object.fromEntries(Object.entries(s.tasks).filter(([k]) => valid.has(k))) }));
      saveCache();
    },
    allTasks,
    findTask,
    /** ClickUp plans come from the synced document: keep the task list in step with it. */
    applyPlans() {
      const plans = get().planning.plans;
      set((s) => ({ tasks: Object.fromEntries(Object.entries(s.tasks).map(([k, v]) => [k, { ...v, list: v.list.map((x) => (x.src === 'clickup' ? { ...x, ps: plans[x.id]?.ps || null, pe: plans[x.id]?.pe || null } : x)) }])) }));
    },

    /** Writes a task's planning where it lives: Notion's planning property or Planner's plan. */
    async setPlanning(task, ps, pe) {
      const prev = { ps: task.ps, pe: task.pe };
      patchTask(task.key, { ps, pe });
      try {
        if (task.src === 'notion') {
          if (!task.planningProp) throw new Error(t('task.noPlanningProp'));
          await api.notion.update(task.id, { [task.planningProp]: dateValue(ps, pe) });
        } else {
          const planning = structuredClone(get().planning);
          if (ps) planning.plans[task.id] = { ps, pe: pe || null };
          else delete planning.plans[task.id];
          set({ planning });
          docs.planning.change(planning);
        }
        return true;
      } catch (e) {
        patchTask(task.key, prev);
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      }
    },
    planAt(task, start, minutes, allDay = false) {
      const r = allDay ? planRange(start, null, true) : planRange(start, addMinutes(start, minutes));
      return get().setPlanning(task, r.ps, r.pe);
    },
    /** Off the calendar: no planning, out of its slot and meeting. */
    async unplan(task) {
      await get().removeFromAllSlots(task);
      if (get().planning.meetings[task.key]) get().unlinkMeeting(task.key);
      await get().setPlanning(task, null, null);
    },
    async updateTask(task, changes) {
      try {
        if (task.src === 'notion') {
          const props = {};
          if (changes.title !== undefined) {
            const schema = await get().schemaFor(task.db);
            props[schema.titleProp] = { title: [{ type: 'text', text: { content: changes.title } }] };
          }
          if (changes.status !== undefined) {
            const schema = await get().schemaFor(task.db);
            const st = schema.props.find((p) => p.type === 'status');
            if (st) props[st.name] = { status: { name: changes.status } };
          }
          if (changes.deadline !== undefined && task.deadlineProp) props[task.deadlineProp] = dateValue(changes.deadline || null, null);
          await api.notion.update(task.id, props);
        } else {
          const body = {};
          if (changes.title !== undefined) body.name = changes.title;
          if (changes.status !== undefined) body.status = changes.status;
          if (changes.deadline !== undefined) Object.assign(body, dueToClickUp(changes.deadline || null, get().cu.user?.timezone));
          await api.clickup.update(task.id, body);
        }
        const patch = { ...changes };
        if (changes.status !== undefined) patch.status = { ...(task.status || {}), name: changes.status };
        patchTask(task.key, patch);
        return true;
      } catch (e) {
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      }
    },
    clickupStatuses: (listId) => api.clickup.statuses(listId),
    notionSearch: (q) => api.notion.searchDatabases(q),
    notionSchema: (db) => get().schemaFor(db, true),
    notionOptions: (db) => api.notion.activeOptions(db),
    clickupApi: () => api.clickup,
    googleSearch: (calId, q) => api.google.search(calId, q),

    // ---------- slots ----------
    slotItems(ev) {
      const parsed = parseSlot(ev.description, ev.title);
      return parsed.items.map((it) => {
        const task = findTask(it.key);
        return task ? { key: it.key, title: task.title, url: task.url, task } : it;
      });
    },
    async writeSlot(ev, items, projectName) {
      const name = projectName ?? parseSlot(ev.description, ev.title).project;
      const description = slotDescription(name, items);
      return get().eventWrite(async () => {
        const saved = await api.google.patch(ev.calId, ev.id, { description, ...(projectName !== undefined ? { summary: projectName } : {}) }, 'none');
        set((s) => ({ events: s.events.map((x) => (x.calId === ev.calId && x.id === ev.id ? saved : x)) }));
        return saved;
      });
    },
    async addToSlot(task, ev, index) {
      const items = get().slotItems(ev).filter((x) => x.key !== task.key);
      for (const other of get().events.filter((x) => x.calId === get().settings.slotCal && x.id !== ev.id)) {
        if (parseSlot(other.description).keys.includes(task.key)) await get().writeSlot(other, get().slotItems(other).filter((x) => x.key !== task.key));
      }
      items.splice(index == null ? items.length : Math.min(index, items.length), 0, { key: task.key, title: task.title, url: task.url });
      const saved = await get().writeSlot(ev, items);
      if (saved) await get().setPlanning(task, offsetISO(ev.start), offsetISO(ev.end));
    },
    async reorderSlot(ev, items) {
      await get().writeSlot(ev, items);
    },
    async removeFromSlot(task, ev) {
      await get().writeSlot(ev, get().slotItems(ev).filter((x) => x.key !== task.key));
    },
    async removeFromAllSlots(task) {
      for (const ev of get().events.filter((x) => x.calId === get().settings.slotCal)) {
        if (parseSlot(ev.description).keys.includes(task.key)) await get().removeFromSlot(task, ev);
      }
    },
    /** A slot moved: its tasks follow. */
    async planSlotTasks(ev) {
      for (const key of parseSlot(ev.description).keys) {
        const task = findTask(key);
        if (task) await get().setPlanning(task, offsetISO(ev.start), offsetISO(ev.end));
      }
    },
    async createSlot({ start, end, projectName }) {
      const calId = get().settings.slotCal;
      if (!calId) {
        toast(t('slot.noCalendar'), 'error');
        return null;
      }
      return get().createEvent({ calId, title: projectName || t('slot.title'), start, end, description: slotDescription(projectName || '', []) });
    },

    // ---------- meetings (explicit links in the planning document) ----------
    async linkMeeting(task, ev) {
      const { meetings, plan } = linkToMeeting(get().planning.meetings, task, ev);
      const planning = { ...get().planning, meetings };
      set({ planning });
      docs.planning.change(planning);
      await get().removeFromAllSlots(task);
      await get().setPlanning(task, plan.ps, plan.pe);
    },
    unlinkMeeting(key) {
      const planning = { ...get().planning, meetings: unlinkFromMeeting(get().planning.meetings, key) };
      set({ planning });
      docs.planning.change(planning);
    },
    /** After loading: planning follows moved meetings; links to gone meetings are dropped. */
    async reconcileMeetings() {
      const links = Object.entries(get().planning.meetings || {});
      if (!links.length) return;
      const { eventErrors } = get();
      for (const [key, link] of links) {
        const task = findTask(key);
        let ev = get().events.find((x) => x.calId === link.cal && x.id === link.ev);
        if (!ev) {
          // Not in the loaded weeks: ask Google for that one event (moved far away, or gone).
          if (eventErrors[link.cal]) continue;
          try {
            ev = await api.google.event(link.cal, link.ev);
          } catch {
            continue;
          }
        }
        const check = checkMeetingLink(ev, task);
        if (check.action === 'drop') get().unlinkMeeting(key);
        else if (check.action === 'move' && task) await get().setPlanning(task, check.ps, check.pe);
      }
    },

    // ---------- time tracking ----------
    timeProjects: () => get().settings.projects.filter((p) => p.time && get().accounts.notion.connected),
    async loadTime() {
      const projects = get().timeProjects();
      if (!projects.length) {
        set({ entries: [], timeErrors: {} });
        return;
      }
      const r = range();
      const entries = [];
      const timeErrors = {};
      await Promise.all(
        projects.map(async (p) => {
          const cfg = p.time;
          try {
            const schema = await get().schemaFor(cfg.db);
            const statusProp = schema.props.find((x) => x.name === cfg.status);
            const statusType = statusProp ? statusProp.type : 'status';
            set((s) => ({ timeStatusType: { ...s.timeStatusType, [p.id]: statusType } }));
            const filter = {
              or: [
                { and: [{ property: cfg.date, date: { on_or_after: ymd(addDays(r.start, -1)) } }, { property: cfg.date, date: { before: ymd(addDays(r.end, 1)) } }] },
                { property: cfg.status, [statusType]: { equals: cfg.running } },
              ],
            };
            const pages = await api.notion.queryAll(cfg.db, { filter }, 5);
            entries.push(...pages.filter((pg) => !pg.archived).map((pg) => entryFromPage(pg, cfg, p.id)).filter((e) => e.start));
          } catch (e) {
            timeErrors[p.id] = errText(e);
            entries.push(...get().entries.filter((x) => x.projectId === p.id));
          }
        }),
      );
      set({ entries, timeErrors });
    },
    running: () => get().entries.find((e) => e.running) || null,
    projectOfTask: (task) => get().settings.projects.find((p) => p.id === task.projectId) || null,

    /** Starts a timer; another running timer is stopped first after "Timer wisselen?". */
    async startTimer({ projectId, description, task = null, opdrachtId = null }) {
      const project = get().settings.projects.find((p) => p.id === projectId);
      if (!project || !project.time) {
        toast(t('timer.noConfig'), 'error');
        return false;
      }
      const current = get().running();
      if (current) {
        const ok = await get().ask({ title: t('timer.switchTitle'), body: t('timer.switchBody', { title: current.description || t('timer.noDescription') }), options: [{ value: true, label: t('timer.switch'), primary: true }], cancel: true });
        if (!ok) return false;
        const stopped = await get().stopTimer(current, {});
        if (!stopped) return false;
      }
      const cfg = project.time;
      const statusType = get().timeStatusType[project.id] || 'status';
      const taskPageId = task && task.src === 'notion' ? task.id : null;
      try {
        const page = await api.notion.create(cfg.db, startProperties(cfg, statusType, { description: description ?? (task ? task.title : ''), start: new Date(), taskPageId, opdrachtId }));
        const entry = { ...entryFromPage(page, cfg, project.id), taskKey: task ? task.key : null };
        set((s) => ({ entries: [...s.entries.filter((e) => e.id !== entry.id), entry] }));
        return true;
      } catch (e) {
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      }
    },
    /** Stops a timer. Returns false when the stop needs input (the stop dialog opens). */
    async stopTimer(entry, { description, opdrachtId } = {}) {
      const project = get().settings.projects.find((p) => p.id === entry.projectId);
      if (!project || !project.time) return false;
      const cfg = project.time;
      let opdracht = opdrachtId ?? entry.opdrachtIds[0] ?? null;
      const desc = description ?? entry.description;
      if (cfg.opdracht && !opdracht) {
        try {
          const schema = await get().schemaFor(cfg.db);
          const rel = schema.props.find((x) => x.name === cfg.opdracht);
          if (rel && rel.relationDb) {
            const options = await api.notion.activeOptions(rel.relationDb);
            const remembered = (get().platform.storage.get('planner.opdracht') || {})[entry.taskIds[0] || 'none'];
            opdracht = pickOpdracht(options, remembered);
          }
        } catch {
          opdracht = null;
        }
      }
      if (stopBlocker(cfg, { description: desc, opdrachtId: opdracht })) {
        set({ panel: { type: 'stop', entryId: entry.id } });
        return false;
      }
      try {
        await api.notion.update(entry.id, stopProperties(cfg, get().timeStatusType[project.id] || 'status', { start: entry.start, end: new Date(), description: desc, opdrachtId: opdracht }));
        if (opdracht) {
          const mem = get().platform.storage.get('planner.opdracht') || {};
          mem[entry.taskIds[0] || 'none'] = opdracht;
          get().platform.storage.set('planner.opdracht', mem);
        }
        await get().loadTime();
        return true;
      } catch (e) {
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      }
    },
    async saveEntry(entry, { description, start, end }) {
      const project = get().settings.projects.find((p) => p.id === entry.projectId);
      if (!project || !project.time) return false;
      const cfg = project.time;
      try {
        await api.notion.update(entry.id, {
          [cfg.title]: { title: [{ type: 'text', text: { content: description || '' } }] },
          [cfg.date]: { date: end ? { start: offsetISO(start), end: offsetISO(end) } : { start: offsetISO(start) } },
        });
        await get().loadTime();
        return true;
      } catch (e) {
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      }
    },
    async createEntry({ projectId, description, start, end, opdrachtId = null }) {
      const project = get().settings.projects.find((p) => p.id === projectId);
      if (!project || !project.time) return false;
      const cfg = project.time;
      const statusType = get().timeStatusType[project.id] || 'status';
      try {
        const props = { ...startProperties(cfg, statusType, { description, start, opdrachtId }), ...stopProperties({ ...cfg, roundingMinutes: 0 }, statusType, { start, end, opdrachtId }) };
        await api.notion.create(cfg.db, props);
        await get().loadTime();
        return true;
      } catch (e) {
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
        return false;
      }
    },
    async deleteEntry(entry) {
      const ok = await get().ask({ title: t('time.deleteTitle'), body: t('time.deleteBody'), options: [{ value: true, label: t('common.delete'), danger: true }], cancel: true });
      if (!ok) return;
      try {
        await api.notion.archive(entry.id);
        set((s) => ({ entries: s.entries.filter((e) => e.id !== entry.id), panel: null }));
      } catch (e) {
        toast(t('toast.saveFailed', { error: errText(e) }), 'error');
      }
    },

    // ---------- calendar sync (runs on the server) ----------
    calsync: () => normalizeCalsync(get().settings.calsync),
    async setCalsync(fn) {
      const before = get().calsync();
      const next = normalizeCalsync(fn(structuredClone(before)));
      get().updateSettings((s) => ({ ...s, calsync: next }));
      const action = tokenAction(before.frequency, next.frequency);
      try {
        if (action === 'enable') await api.calsync.enable();
        if (action === 'disable') await api.calsync.disable();
      } catch (e) {
        toast(t('calsync.tokenFailed', { error: errText(e) }), 'error');
      }
      return next;
    },
    calsyncApi: () => api.calsync,
    async runCalsync() {
      const saved = await docs.settings.flush();
      if (!saved) {
        toast(t('calsync.notSaved'), 'error');
        return;
      }
      try {
        const r = await api.calsync.run();
        toast(t('calsync.result', { created: r.created || 0, updated: r.updated || 0, deleted: r.deleted || 0 }) + (r.incomplete ? ` ${t('calsync.incomplete')}` : ''));
      } catch (e) {
        toast(e.code === 'busy' ? t('calsync.busy') : t('calsync.runFailed', { error: errText(e) }), 'error');
      }
    },

    // ---------- helpers for views ----------
    dayRange: (d) => ({ start: dayStart(d), end: addDays(dayStart(d), 1) }),
  };
});

// Re-apply ClickUp plans whenever the planning document changes (another device saved).
useStore.subscribe((s, prev) => {
  if (s.planning !== prev.planning && s.planning.plans !== prev.planning.plans) s.applyPlans();
});
