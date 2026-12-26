// Instellingen, as on the phone (Wim, 2026-12-16): the projects first (each with its parts), then
// Calendars (with calendar sync), Accounts (with this PC's own settings and the backup), AI
// assistants, Notifications and Appearance. Everything except accounts and the Windows settings is
// in the synced settings document. Orders are set with the arrows on the rows (MoveArrows.jsx).
import { translate } from '../i18n.js';
import { notionChoices } from '../lib/taskCompletion.js';
import { createContext, Fragment, useContext, useEffect, useRef, useState } from 'react';
import {
  Alert20Regular,
  Bot20Regular,
  ArrowSwap16Regular,
  ArrowSync20Regular,
  ArrowRepeatAll20Regular,
  CalendarClock16Regular,
  CalendarLtr24Regular,
  Folder24Regular,
  ChevronRight16Regular,
  Add16Regular,
  Airplane16Regular,
  Home16Regular,
  Delete16Regular,
  DocumentText20Regular,
  TaskListLtr20Regular,
  CalendarClock20Regular,
  Timer20Regular,
  LockClosed16Regular,
  Open16Regular,
  PaintBrush20Regular,
  Person20Regular,
  Add20Regular,
  Desktop20Regular,
  Save20Regular,
} from '@fluentui/react-icons';
import { busyOnly, calendarsByAccount, orderCalendars, withCalOrder } from '../lib/calendars.js';
import { calIcon, compactEntries, compactPreview, compactOn, entryRank, hasTypes, typeCalendars, typeOn, withCompact, withIcon, withOrder, withType } from '../lib/dayLabels.js';
import { CompactIcon } from './compactIcons.jsx';
import { IconPicker, useUsedIcons } from './IconPicker.jsx';
import { useStore } from '../store/useStore.js';
import { useRoutineOrder } from './Routines.jsx';
import { PagePicker, ProjectRoutines, RoutinesSetupPage } from './RoutineSettings.jsx';
import { MoveArrows } from './MoveArrows.jsx';
import { BlockMenu } from './BlockMenu.jsx';
import { move } from '../lib/listReorder.js';
import { anyRoutines, routineSourcesOf, sourceReady } from '../lib/routineSources.js';
import { taskDbProps, templateSource } from '../lib/taskTemplate.js';
import { weekGoalFromField } from '../lib/weekGoal.js';
import { sourceColor, withSourceColor } from '../lib/sourceColor.js';
import { slotCalOf } from '../lib/slotCal.js';
import { accountRowAction } from '../lib/accountRow.js';
import { ROUNDING, VIEWS, acctOf, exportSettings, googleAcctOf, importSettings, sourceFields, missingDateProp } from '../lib/settings.js';
import { DATE_FORMATS } from '../lib/format.js';
import { popPage, pushPage } from '../lib/settingsNav.js';
import { plannerCalendars } from '../lib/planning.js';
import { LANGUAGE_CHOICES, LANGUAGE_NAMES } from '../lib/language.js';
import { BIRTHDAY_DAYS, BIRTHDAY_MAX, LEADS, LONG_RUNNING, nextBirthdayAlert, normalizeNotify } from '../lib/notify.js';
import { taskSourceKey } from '../lib/drawerFilter.js';
import { countOn, deviceNotifyOf, effectiveNotify, listOn, withListOn } from '../lib/deviceNotify.js';
import { calendarsShown, connectedServices, notifyParts, routineCategories } from '../lib/settingsOverview.js';
import { EVENT_COLORS, FREQUENCIES, needsReauth, newJob, newSource, normalizeCalsync, tagForDestination } from '../lib/calsync.js';
import { detectTimeConfig, losesTimer, timeFieldOptions, invoicingChoices, withInvoicing, withStatus, withTaskLink } from '../lib/timeTracking.js';
import { detectNotesConfig, notesFieldOptions } from '../lib/meetingNotes.js';
import { MAX_EXTRA_PROPS, coerceInputValue, defaultString, extraPropChoices } from '../lib/extraFields.js';
import { ExtraInput } from './ExtraFields.jsx';
import { dateProps } from '../lib/notion.js';
import { TOGGL_SCOPES } from '../lib/toggl.js';
import { isScopeError } from '../lib/google.js';
import { MCP_URL, copyText } from '../lib/claude.js';
import { EMBEDDED_SETUP, accountTimes, errorKey } from '../lib/gtasktimes.js';
import { Select } from './Select.jsx';
import { LocationInput } from './LocationInput.jsx';
import { ColorPicker, TimeInput, Field, IconButton, Nested, PanelActions, PanelForm, PlaceIcon, Segmented, SidePanel, fmtDate, fmtTime, useLocale, useMedia, useT } from './ui.jsx';

/** One fallback array for store reads: a new `[]` per read loops React until the screen goes blank. */
const NO_ACCOUNTS = [];

const GOOGLE_REMINDERS = 'https://calendar.google.com/calendar/r/settings';

/** Inside a settings page the page's name is in the panel's header, so its section has no heading or card of its own. */
const InPage = createContext(false);
// Opens a page inside a settings page (a Google account's own page): `{acct, title}`.
const OpenSub = createContext(null);

/**
 * Instellingen in the same side panel as everything else (panel type "settings"): the projects,
 * then a list of pages, each with what is set there now, and one page at a time. The arrow in the
 * header and Escape go back; the focus returns to the row that opened the page. [start] opens a
 * page at once ("routines": the routine databases of every project, from the Routines tab).
 */
export function Settings({ onClose, start = null }) {
  const t = useT();
  const platform = useStore((s) => s.platform);
  const accounts = useStore((s) => s.accounts);
  const calendars = useStore((s) => s.calendars);
  const s = useStore((x) => x.settings);
  const deviceNotify = useStore((x) => x.device.notify);
  const [page, setPage] = useState(start);
  // The pages opened inside a page or from the projects (a calendar, a Google account, a project and
  // its parts), deepest last, each with where the page under it was scrolled to (lib/settingsNav.js).
  const [subs, setSubs] = useState([]);
  const sub = subs.length ? subs[subs.length - 1] : null;
  const last = useRef(null);
  // Where the list of pages was scrolled to when a page opened.
  const listScroll = useRef(0);
  // After going back: the spot to return to, applied once the page under it is drawn.
  const restore = useRef(null);
  const body = () => document.querySelector('.panel.settings-panel .panel-body');
  const openPage = (id) => {
    last.current = id;
    listScroll.current = body()?.scrollTop || 0;
    setSubs([]);
    setPage(id);
  };
  const openSub = (next, from) => {
    setSubs((list) => pushPage(list, next, from, body()?.scrollTop || 0));
    restore.current = { scroll: 0, from: null };
  };
  const back = () => {
    if (subs.length) {
      const { stack, spot } = popPage(subs);
      restore.current = spot;
      setSubs(stack);
    } else {
      restore.current = { scroll: listScroll.current, from: `set-${last.current}` };
      setPage(null);
    }
  };
  // After the SidePanel's own reset (it runs first): the spot, then the focus on the row without scrolling.
  useEffect(() => {
    const spot = restore.current;
    if (!spot) return;
    restore.current = null;
    const b = body();
    if (b) b.scrollTop = spot.scroll;
    if (spot.from) document.getElementById(spot.from)?.focus({ preventScroll: true });
  }, [page, subs]);
  const google = !!accounts.google?.connected;
  const connected = connectedServices(accounts);
  const cals = calendarsShown(calendars, s.cal);
  const notify = notifyParts(effectiveNotify(s, deviceNotifyOf(deviceNotify, s)), anyRoutines(s)).map((k) => t({ events: 'notifySet.events', planning: 'task.planning', deadline: 'task.deadline', routines: 'main.routines' }[k]));
  const theme = t(`theme.${['light', 'dark'].includes(s.theme) ? s.theme : 'system'}`);
  // In the phone's order (Wim, 2026-12-16). Agenda's and Projecten are the two big tiles on top (Wim,
  // 2026-12-17). Pages without a card open from elsewhere: Routines from the Routines tab.
  const pages = [
    google && { id: 'calendars', tile: true, title: t('settings.calendars'), icon: <CalendarLtr24Regular />, summary: cals.all ? t('settings.calendarsShown', { n: cals.shown, m: cals.all }) : '', body: <Calendars /> },
    { id: 'projects', tile: true, title: t('settings.projects'), icon: <Folder24Regular />, summary: s.projects.length === 1 ? t('settings.projectCountOne') : t('settings.projectCount', { n: s.projects.length }), body: <ProjectsList /> },
    { id: 'accounts', title: t('settings.accounts'), icon: <Person20Regular />, summary: connected.length ? connected.map((x) => t(`service.${x}`)).join(', ') : t('account.notConnected'), body: <Accounts /> },
    { id: 'claude', title: t('claude.title'), icon: <Bot20Regular />, summary: '', body: <ClaudeConnector /> },
    { id: 'notify', title: t('notifySet.title'), icon: <Alert20Regular />, summary: notify.length ? notify.join(', ') : t('notifySet.off'), body: <Notifications /> },
    { id: 'display', title: t('settings.display'), icon: <PaintBrush20Regular />, summary: s.lang && s.lang !== 'system' && LANGUAGE_NAMES[s.lang] ? `${theme} · ${LANGUAGE_NAMES[s.lang]}` : theme, body: <Display /> },
    platform.kind === 'windows' && { id: 'windows', title: t('settings.windows'), icon: <Desktop20Regular />, summary: '', body: <WindowsStart /> },
    { id: 'backup', title: t('backup.title'), icon: <Save20Regular />, summary: '', body: <Backup /> },
    { id: 'routines', hidden: true, title: t('main.routines'), body: <RoutinesSetupPage onOpenProject={(p, from) => openSub({ kind: 'part', id: p.id, part: 'routines', title: t(PART_TITLES.routines) }, from)} /> },
  ].filter(Boolean);
  const current = pages.find((x) => x.id === page);
  const titleOf = (x) => (x ? x.title : t('settings.title'));
  // A project's page is titled with its name as it is now: a new project's as soon as it is typed.
  const subTitle = (x) => (x.kind === 'project' && s.projects.find((p) => p.id === x.id)?.name) || x.title;
  return (
    <SidePanel
      className="settings-panel"
      savesTyped
      title={sub ? subTitle(sub) : titleOf(current)}
      onClose={onClose}
      onBack={current || sub ? back : null}
      backLabel={sub ? (subs.length > 1 ? subTitle(subs[subs.length - 2]) : titleOf(current)) : t('settings.title')}
    >
      <OpenSub.Provider value={openSub}>
        {sub ? (
          <InPage.Provider value={true}>
            {sub.kind === 'calendar' ? (
              <CalendarPage calId={sub.calId} />
            ) : sub.kind === 'project' ? (
              <ProjectPage id={sub.id} onDeleted={back} focusName={sub.isNew} />
            ) : sub.kind === 'part' ? (
              <PartPage id={sub.id} part={sub.part} />
            ) : sub.kind === 'notify' ? (
              <NotifyPage part={sub.part} />
            ) : sub.kind === 'calsync' ? (
              <CalendarSync />
            ) : (
              <GoogleAccountPage acct={sub.acct} />
            )}
          </InPage.Provider>
        ) : current ? (
          <InPage.Provider value={true}>{current.body}</InPage.Provider>
        ) : (
          <nav className="setting-cards" aria-label={t('settings.title')}>
            <div className="setting-tiles">
              {pages
                .filter((x) => x.tile)
                .map((x) => (
                  <button key={x.id} id={`set-${x.id}`} type="button" className="setting-tile" onClick={() => openPage(x.id)}>
                    <span className="setting-tile-icon" aria-hidden="true">
                      {x.icon}
                    </span>
                    <span className="setting-card-title">{x.title}</span>
                    <span className="setting-card-sub ellipsis">{x.summary}</span>
                  </button>
                ))}
            </div>
            <div className="setting-cards">
              {pages
                .filter((x) => !x.hidden && !x.tile)
                .map((x) => (
                  <button key={x.id} id={`set-${x.id}`} type="button" className="setting-card" onClick={() => openPage(x.id)}>
                    <span className="setting-card-icon" aria-hidden="true">
                      {x.icon}
                    </span>
                    <span className="setting-card-text">
                      <span className="setting-card-title">{x.title}</span>
                      {x.summary && <span className="setting-card-sub ellipsis">{x.summary}</span>}
                    </span>
                    <ChevronRight16Regular aria-hidden="true" />
                  </button>
                ))}
            </div>
            {platform.kind === 'windows' && <span className="setting-group-gap" aria-hidden="true" />}
          </nav>
        )}
      </OpenSub.Provider>
    </SidePanel>
  );
}

/**
 * Projecten, from its tile on Instellingen (Wim, 2026-12-17, as on the phone): each project opens its
 * own page, the arrows set their order, "Add project" makes one and opens it with its name selected.
 */
function ProjectsList() {
  const t = useT();
  const projects = useStore((s) => s.settings.projects);
  const openSub = useContext(OpenSub);
  const { addProject, updateSettings, loadTasks } = useStore.getState();
  const add = () => {
    const name = t('settings.newProject');
    const id = addProject(name);
    loadTasks();
    openSub({ kind: 'project', id, title: name, isNew: true }, 'set-project-add');
  };
  return (
    <section id="s-projects" className="stack" style={{ gap: 6 }} aria-label={t('settings.projects')}>
      <div className="list">
        {projects.map((p, i) => (
          <div key={p.id} className="list-row">
            <button type="button" id={`pe-${p.id}`} className="list-row-open" onClick={(e) => openSub({ kind: 'project', id: p.id, title: p.name }, e.currentTarget.id)}>
              <span className="sq" style={{ '--c': p.color }} aria-hidden="true" />
              <span className="grow ellipsis">{p.name}</span>
            </button>
            <MoveArrows index={i} count={projects.length} name={p.name} onMove={(from, to) => updateSettings((x) => ({ ...x, projects: move(x.projects, from, to) }))} />
          </div>
        ))}
        <button type="button" id="set-project-add" className="list-row list-link" onClick={add}>
          <Add20Regular aria-hidden="true" />
          <span className="grow">{t('settings.addProject')}</span>
        </button>
      </div>
    </section>
  );
}

const PART_ICONS = { slots: <CalendarClock20Regular aria-hidden="true" />, sources: <TaskListLtr20Regular aria-hidden="true" />, routines: <ArrowRepeatAll20Regular aria-hidden="true" />, time: <Timer20Regular aria-hidden="true" />, notes: <DocumentText20Regular aria-hidden="true" /> };

/** A project's parts, each its own page from the project's page (Wim, 2026-12-14; the overview pages went 2026-12-16). */
const PARTS = ['slots', 'sources', 'routines', 'time', 'notes'];
const PART_TITLES = { slots: 'settings.slots', sources: 'settings.sources', routines: 'main.routines', time: 'settings.timeTracking', notes: 'notes.title' };

/** What a project has set in one part: the line under its row. */
function partSummary(t, p, part, calendars, routines) {
  if (part === 'slots') {
    const id = slotCalOf(p, calendars);
    const cal = calendars.find((c) => c.id === id);
    return id ? `${cal ? cal.name : id} · ${t(p.slotFree ? 'event.free' : 'event.busy')}` : t('settings.slotCalNone');
  }
  if (part === 'routines') return (routines || []).filter((x) => x.project.id === p.id && sourceReady(x.source)).map((x) => x.source.dbTitle || t('service.notion')).join(', ') || t('settings.slotCalNone');
  if (part === 'notes') return (p.notes && p.notes.db && (p.notes.dbTitle || p.notes.db)) || t('settings.slotCalNone');
  if (part === 'time') {
    const where = p.time ? [t('service.notion'), p.time.dbTitle] : p.toggl ? [t('service.toggl')] : [];
    const goal = p.weekGoal && (p.time || p.toggl) ? t('goal.value', { h: String(p.weekGoal).replace('.', ',') }) : '';
    return [...where, goal].filter(Boolean).join(' · ') || t('settings.slotCalNone');
  }
  return p.sources.map((x) => x.title).join(', ') || t('settings.slotCalNone');
}

/** One row that opens a project's part ([part]); `lead` is the project's colour or the part's icon. */
function PartRow({ id, title, sub, lead, onOpen }) {
  return (
    <button type="button" id={id} className="list-row list-link" onClick={(e) => onOpen(e.currentTarget.id)}>
      {lead}
      <span className="grow project-name">
        <span className="ellipsis">{title}</span>
        <span className="muted small ellipsis">{sub}</span>
      </span>
      <ChevronRight16Regular aria-hidden="true" />
    </button>
  );
}

/** One part of one project, its own page: the project's colour and name, then that part's settings. */
function PartPage({ id, part }) {
  const t = useT();
  const p = useStore((s) => s.settings.projects.find((x) => x.id === id));
  const loadTime = useStore((s) => s.loadTime);
  if (!p) return null;
  const head = (
    <h3 className="project-head grow">
      <span className="sq" style={{ '--c': p.color }} aria-hidden="true" />
      <span className="ellipsis">{p.name}</span>
    </h3>
  );
  return (
    <Section id={`s-part-${part}`} title={t(PART_TITLES[part])}>
      {part !== 'sources' && part !== 'routines' && head}
      {part === 'slots' ? <SlotFields project={p} /> : part === 'sources' ? <ProjectSources project={p} head={head} /> : part === 'notes' ? <MeetingNotes project={p} /> : part === 'routines' ? <ProjectRoutines project={p} head={head} NotionPicker={NotionPicker} /> : <TimeTracking project={p} onChanged={loadTime} />}
      {/* The weekly goal belongs to the hours a project records: only with time tracking set up. */}
      {part === 'time' && (p.time || p.toggl) && <WeekGoalField project={p} />}
    </Section>
  );
}

/**
 * The project's weekly goal in hours (lib/weekGoal.js): Tijd shows what is left to do and to plan
 * that week. Empty: no goal.
 */
function WeekGoalField({ project: p }) {
  const t = useT();
  const save = (e) => {
    // Text that is no number keeps the goal it had (the phone shows an error and doesn't save).
    const weekGoal = weekGoalFromField(e.target.value, p.weekGoal);
    e.target.value = weekGoal == null ? '' : String(weekGoal).replace('.', ',');
    if (weekGoal !== (p.weekGoal ?? null)) updateProject(p.id, (x) => ({ ...x, weekGoal }));
  };
  return (
    <SourceCard>
      <div className="grid2">
        <Field label={t('goal.label')}>
          <span className="row" style={{ gap: 8 }}>
            <input key={p.weekGoal ?? ''} className="input" style={{ width: 88 }} inputMode="decimal" aria-label={`${t('goal.label')}, ${t('goal.hours')}`} defaultValue={p.weekGoal == null ? '' : String(p.weekGoal).replace('.', ',')} onBlur={save} onKeyDown={(e) => e.key === 'Enter' && e.target.blur()} />
            <span className="muted">{t('goal.hours')}</span>
          </span>
        </Field>
      </div>
    </SourceCard>
  );
}

/** One project's own page (from Projecten). */
function ProjectPage({ id, onDeleted, focusName }) {
  const p = useStore((s) => s.settings.projects.find((x) => x.id === id));
  if (!p) return null;
  return <ProjectEditor project={p} onDeleted={onDeleted} focusName={focusName} />;
}

// Monday first, then the other days; 0 is Sunday (the synced value, spec section 3).
const WEEK_STARTS = [1, 2, 3, 4, 5, 6, 0];
function weekdayName(day, locale) {
  const name = new Date(2024, 0, 7 + day).toLocaleDateString(locale, { weekday: 'long' });
  return name.charAt(0).toUpperCase() + name.slice(1);
}

function Section({ id, title, place, children }) {
  const inPage = useContext(InPage);
  if (inPage) {
    return (
      <section className="settings-page" id={id} aria-label={title}>
        {children}
      </section>
    );
  }
  return (
    <section className="card-s" id={id} aria-labelledby={`${id}-t`}>
      <h2 id={`${id}-t`}>
        {title}
        {place && <PlaceIcon place={place} />}
      </h2>
      {children}
    </section>
  );
}

function Check({ label, checked, onChange, disabled }) {
  return (
    <label className="check">
      <input type="checkbox" checked={checked} disabled={disabled} onChange={(e) => onChange(e.target.checked)} />
      {label}
    </label>
  );
}

/**
 * A setting that is on or off: its name, what it does under it when the name does not say, and a
 * switch at the end of the row (a checkbox stays for picking items in a list).
 */
export function Toggle({ label, hint, checked, onChange, disabled }) {
  return (
    <label className="setting-row">
      <span className="setting-row-text">
        <span>{label}</span>
        {hint && <span className="setting-row-hint">{hint}</span>}
      </span>
      <input type="checkbox" role="switch" className="switch" checked={checked} disabled={disabled} onChange={(e) => onChange(e.target.checked)} />
    </label>
  );
}

const ACCOUNT_SERVICES = ['google', 'notion', 'clickup', 'toggl'];

/** The connected accounts of a service that can be used now (not expired), from accounts().list. */
export const liveAccounts = (accounts, service) => ((accounts.list && accounts.list[service]) || []).filter((a) => !a.expired);

/** An account's label: its e-mail or workspace name, else the service's name. */
const accountLabel = (t, service, a) => (a && a.name) || t(`service.${service}`);

/**
 * Instellingen › Accounts (spec section 3): the main Google account first ("Hoofdaccount", only
 * Uitloggen), then per service every connected account with Loskoppelen (after a yes/no question)
 * and one "+ Account toevoegen". Toggl's API token is typed in the side panel.
 */
function Accounts() {
  const t = useT();
  const accounts = useStore((s) => s.accounts);
  const signingIn = useStore((s) => s.signingIn);
  const platform = useStore((s) => s.platform);
  // The main account's address when the sign-in didn't give one: its primary calendar.
  const primary = useStore((s) => (s.calendars.find((c) => c.primary && (c.acct || 'main') === 'main') || {}).id);
  const { signIn, signOut, cancelSignIn, ask } = useStore.getState();
  const [togglKey, setTogglKey] = useState(false);
  const google = !!accounts.google?.connected;
  const gtt = useStore((s) => s.gtaskTimes);
  const openSub = useContext(OpenSub);
  const { loadGtaskTimes } = useStore.getState();
  useEffect(() => {
    if (google) loadGtaskTimes();
  }, [google, loadGtaskTimes]);
  // Every Google account opens a page of its own (Google Tasks, advanced); the row says when its
  // Google Tasks times are on.
  const googleEmails = (accounts.list?.google || []).map((a) => a.name).filter(Boolean);
  const gttOn = (a, email) => accountTimes(gtt, email, a.main ? googleEmails : null).connected;
  const openRow = (a, title, children) => (
    <button type="button" id={`gacct-${a.acct}`} className="list-row-open" onClick={() => openSub && openSub({ acct: a.acct, title }, `gacct-${a.acct}`)}>
      <span className="grow ellipsis">{children}</span>
      <ChevronRight16Regular aria-hidden="true" />
    </button>
  );
  const signOutMain = async () => {
    const lost = await useStore.getState().unsentChanges();
    const body = lost === 1 ? t('account.unsent1') : lost ? t('account.unsent', { n: lost }) : t('account.disconnectBody');
    const ok = await ask({ title: t('account.signOutTitle'), body, options: [{ value: true, label: t('account.signOut'), danger: true }], cancel: true });
    if (ok) signOut('google');
  };
  const disconnect = async (svc, a) => {
    const service = t(`service.${svc}`);
    const ok = await ask({ title: t('account.disconnectTitle', { service: accountLabel(t, svc, a) }), body: t('account.disconnectBodyLinked', { service }), options: [{ value: true, label: t('account.disconnect'), danger: true }], cancel: true });
    if (ok) signOut(svc, a.acct);
  };
  const add = (svc) => (svc === 'toggl' ? setTogglKey(true) : signIn(svc, { add: true }));
  return (
    <Section id="s-accounts" title={t('settings.accounts')}>
      {ACCOUNT_SERVICES.map((svc) => {
        const list = ((accounts.list && accounts.list[svc]) || []).filter((a) => !a.main);
        const main = svc === 'google' ? (accounts.list?.google || []).find((a) => a.main) : null;
        return (
          <div key={svc} className="stack" style={{ gap: 6 }}>
            <h3 className="section-title row" style={{ gap: 6 }}>
              <PlaceIcon place={svc} />
              {t(`service.${svc}`)}
            </h3>
            <div className="list">
              {svc === 'google' && (
                <div className="list-row">
                  {google && main ? (
                    openRow(main, main.name || primary || t('account.connected'), (
                      <>
                        <strong className="ellipsis" style={{ display: 'block' }}>{main.name || primary || t('account.connected')}</strong>
                        <span className="small muted">{gttOn(main, main.name || primary) ? `${t('account.main')} · ${t('gtt.rowOn')}` : t('account.main')}</span>
                      </>
                    ))
                  ) : (
                    <span className="grow">
                      <strong className="ellipsis" style={{ display: 'block' }}>{google ? primary || t('account.connected') : t(accounts.google?.expired ? 'account.expired' : 'account.notConnected')}</strong>
                      {(google || signingIn === 'google') && (
                        <span className="small muted">{google ? t('account.main') : t('settings.signingIn')}</span>
                      )}
                    </span>
                  )}
                  {google ? (
                    <button type="button" className="btn small" onClick={signOutMain}>
                      {t('account.signOut')}
                    </button>
                  ) : (
                    signingIn !== 'google' && (
                      <>
                      <button type="button" className="btn small primary" disabled={!!signingIn} onClick={() => signIn('google')}>
                        {accounts.google?.expired ? t('account.reconnect') : t('account.connect')}
                      </button>
                      {accounts.google?.expired && (
                        <button type="button" className="btn small" onClick={signOutMain}>
                          {t('account.signOut')}
                        </button>
                      )}
                      </>
                    )
                  )}
                </div>
              )}
              {list.map((a) => {
                const label = (
                  <>
                    <strong>{accountLabel(t, svc, a)}</strong>
                    {a.expired ? (
                      <>
                        <br />
                        <span className="small text-danger">{t('account.expired')}</span>
                      </>
                    ) : (
                      svc === 'google' &&
                      gttOn(a, a.name) && (
                        <>
                          <br />
                          <span className="small muted">{t('gtt.rowOn')}</span>
                        </>
                      )
                    )}
                  </>
                );
                return (
                  <div key={a.acct} className="list-row">
                    {svc === 'google' ? openRow(a, accountLabel(t, svc, a), label) : <span className="grow ellipsis">{label}</span>}
                    {/* As on the phone: an expired account (an extra Google account too) signs in again from its
                        row; a Notion workspace opens Notion's page picker again to share more or fewer pages. */}
                    {accountRowAction(svc, a) && (
                      <button type="button" className="btn small" disabled={!google || !!signingIn} onClick={() => add(svc)}>
                        {t(accountRowAction(svc, a) === 'signInAgain' ? 'account.signInAgain' : 'account.choosePages')}
                      </button>
                    )}
                    <button type="button" className="btn small" onClick={() => disconnect(svc, a)}>
                      {t('account.disconnect')}
                    </button>
                  </div>
                );
              })}
            </div>
            <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
              {signingIn === svc && platform.kind === 'windows' ? (
                <>
                  <span className="muted small">{t('settings.signingIn')}</span>
                  <button type="button" className="btn small" onClick={cancelSignIn}>
                    {t('common.cancel')}
                  </button>
                </>
              ) : (
                (svc !== 'google' || google) && (
                  <button type="button" className="btn small" disabled={!google || !!signingIn} onClick={() => add(svc)}>
                    {t('account.add')}
                  </button>
                )
              )}
              {svc !== 'google' && !google && <span className="muted small">{t('account.needsGoogle')}</span>}
            </div>
          </div>
        );
      })}
      {togglKey && <TogglKeyPanel onClose={() => setTogglKey(false)} />}
    </Section>
  );
}

/** Toggl Track's API token, typed in the side panel (never a popup). */
export function TogglKeyPanel({ onClose }) {
  const t = useT();
  const signingIn = useStore((s) => s.signingIn);
  const connectToggl = useStore((s) => s.connectToggl);
  const [key, setKey] = useState('');
  const submit = async (e) => {
    e.preventDefault();
    if (await connectToggl(key)) onClose();
  };
  return (
    <SidePanel title={t('toggl.addAccount')} onClose={onClose} className="over" autoFocus>
      <PanelForm id="toggl-key-form" onSubmit={submit}>
        <Field label={t('toggl.key')} hint={t('toggl.keyHint')}>
          <input className="input" type="password" autoComplete="off" spellCheck={false} value={key} onChange={(e) => setKey(e.target.value)} />
        </Field>
      </PanelForm>
      <PanelActions>
        <button type="submit" form="toggl-key-form" className="btn primary" disabled={!key.trim() || signingIn === 'toggl'} aria-busy={signingIn === 'toggl'}>
          {signingIn === 'toggl' ? t('settings.signingIn') : t('account.connect')}
        </button>
      </PanelActions>
    </SidePanel>
  );
}

/** Items of several accounts: under each account's label when there is more than one account. */
function ByAccount({ service, groups, render }) {
  const t = useT();
  if (groups.length < 2) return groups.map((g) => <div key={g.acct}>{render(g.items, g.acct)}</div>);
  return groups.map((g) => (
    <div key={g.acct} className="stack" style={{ gap: 4 }}>
      <h3 className="section-title">{accountLabel(t, service, g)}</h3>
      {g.error ? <p className="error-line">{g.error}</p> : render(g.items, g.acct)}
    </div>
  ));
}

export function CalendarList() {
  const t = useT();
  const all = useStore((s) => s.calendars);
  const settings = useStore((s) => s.settings);
  const calError = useStore((s) => s.calError);
  const accountErrors = useStore((s) => s.calAccountErrors);
  const googleAccounts = useStore((s) => s.accounts.list?.google || NO_ACCOUNTS);
  if (calError) return <p className="error-line">{t('settings.calError', { error: calError })}</p>;
  if (!all.length) return <p className="muted">{t('common.loading')}</p>;
  const failed = Object.values(accountErrors).map((error) => <p key={error} className="error-line">{t('settings.calError', { error })}</p>);
  // Every calendar under its own account (Wim, 2026-12-12), the compact ones too, in the user's
  // order (Volgorde): the ordinary calendars first, then the compact ones in the Compact order.
  const groups = calendarsByAccount(all, googleAccounts, settings.calOrder || []);
  const rank = entryRank(settings);
  const rows = (list) => [...list.filter((c) => !compactOn(settings, c.id)), ...list.filter((c) => compactOn(settings, c.id)).sort((a, b) => rank(a.id) - rank(b.id))];
  if (groups.length > 1) {
    return (
      <>
        {failed}
        {groups.map((g) => (
          <div key={g.acct} className="stack" style={{ gap: 6 }}>
            <h3 className="section-title">{g.name || t('service.google')}</h3>
            <CalendarRows calendars={rows(g.calendars)} />
          </div>
        ))}
      </>
    );
  }
  return (
    <>
      {failed}
      <CalendarRows calendars={rows(groups[0]?.calendars || [])} />
    </>
  );
}

/** Shows or hides calendar `id` in the whole app (Settings › Agenda's), and reloads the events. */
function setCalOn(id, on) {
  useStore.getState().updateSettings((s) => ({ ...s, cal: { ...s.cal, [id]: { ...(s.cal[id] || {}), on } } }));
  useStore.getState().loadEvents({ quiet: true, fresh: true });
}

/** The id of a calendar's row, for the focus to come back to when its page closes. */
const calRowId = (key) => `cal-row-${key}`;

/**
 * One calendar's row: the switch that shows it, then its colour (or, for a compact calendar, its
 * icon) and name, opening the calendar's own page (Wim, 2026-12-10).
 */
function CalendarRow({ cal: c, entry, sub, lead, types, children }) {
  const t = useT();
  const openSub = useContext(OpenSub);
  const calOn = useStore((s) => s.calOn);
  const Row = openSub ? 'button' : 'div';
  const key = entry || c.id;
  return (
    <div className="list-row">
      {entry && entry !== c.id ? (
        <span className="list-row-check" aria-hidden="true" />
      ) : (
        <input type="checkbox" className="list-row-check" aria-label={t('settings.calShow', { name: c.name })} checked={calOn(c.id)} onChange={(e) => setCalOn(c.id, e.target.checked)} />
      )}
      {/* The setup screen has no pages to open: there the row only shows its calendar. */}
      <Row {...(openSub ? { type: 'button', id: calRowId(key), onClick: () => openSub({ kind: 'calendar', calId: c.id, title: c.name }, calRowId(key)) } : {})} className="list-row-open">
        {lead}
        <span className="grow setting-row-text">
          <span className="ellipsis">{sub ? sub.title : c.name}</span>
          {sub && <span className="setting-row-hint ellipsis">{sub.hint}</span>}
        </span>
        {types && types.length > 0 && <span className="cal-types">{types}</span>}
        <CalendarRole cal={c} />
        {openSub && <ChevronRight16Regular aria-hidden="true" />}
      </Row>
      {children}
    </div>
  );
}

/**
 * One account's calendars: a compact one with its icon and "Compact" under its name, a person's
 * calendar with the icons of out of office and working location when those are compact.
 */
function CalendarRows({ calendars }) {
  const t = useT();
  const calColor = useStore((s) => s.calColor);
  const settings = useStore((s) => s.settings);
  const events = useStore((s) => s.events);
  if (!calendars.length) return null;
  const seen = typeCalendars(events);
  return (
    <div className="list">
      {calendars.map((c) => {
        const compact = compactOn(settings, c.id);
        const types = hasTypes(c, seen.has(c.id)) ? ['away', 'location'].filter((k) => typeOn(settings, c.id, k)) : [];
        return (
          <CalendarRow
            key={c.id}
            cal={c}
            sub={compact ? { title: c.name, hint: t('settings.compactSection') } : null}
            lead={compact ? <EntryIcon entry={{ kind: 'calendar', calId: c.id }} settings={settings} color={calColor(c.id)} /> : <span className="color-dot" style={{ '--c': calColor(c.id) }} aria-hidden="true" />}
            types={types.map((k) => <EntryIcon key={k} entry={{ kind: k, calId: c.id }} settings={settings} color={calColor(c.id)} label={t(`kind.${k}`)} />)}
          />
        );
      })}
    </div>
  );
}

/** The icon of an entry of the Compact list, in its calendar's colour. */
function EntryIcon({ entry, settings, color, label }) {
  const a11y = label ? { role: 'img', 'aria-label': label, title: label } : { 'aria-hidden': true };
  if (entry.kind === 'away') return <Airplane16Regular style={{ fontSize: 16, color, flex: 'none' }} {...a11y} />;
  if (entry.kind === 'location') return <Home16Regular style={{ fontSize: 16, color, flex: 'none' }} {...a11y} />;
  return <CompactIcon name={calIcon(settings, entry.calId)} size={16} color={color} />;
}

/**
 * A calendar's own page (Wim, 2026-12-10): its colour, "Compact tonen" and, when on, its icon; for
 * a person's calendar also whether out of office and working location show compactly.
 */
function CalendarPage({ calId }) {
  const t = useT();
  const settings = useStore((s) => s.settings);
  const calendars = useStore((s) => s.calendars);
  const calColor = useStore((s) => s.calColor);
  const events = useStore((s) => s.events);
  const used = useUsedIcons();
  const cal = calendars.find((c) => c.id === calId);
  if (!cal) return null;
  const { updateSettings } = useStore.getState();
  const setPref = (fn) => updateSettings((s) => ({ ...s, cal: { ...s.cal, [calId]: fn(s.cal?.[calId]) } }));
  const compact = compactOn(settings, calId);
  const icon = calIcon(settings, calId);
  const color = calColor(calId);
  const types = hasTypes(cal, typeCalendars(events).has(calId));
  return (
    <div className="cal-page">
    <CompactPreview settings={settings} calId={calId} color={color} types={types} />
    <div className="stack">
      <h3 className="section-title">{t('settings.projectColor')}</h3>
      <ColorPicker inline calendar value={color} label={t('settings.calColor', { name: cal.name })} onChange={(c) => useStore.getState().setCalendarColor(calId, c)} />
      <div className="stack">
        <Toggle label={t('settings.compact')} hint={t('settings.compactHint')} checked={compact} onChange={(v) => setPref((p) => withCompact(p, calId, v))} />
      </div>
      {compact && (
        <>
          <h3 className="section-title">{t('settings.icon')}</h3>
          <IconPicker value={icon} onChange={(k) => setPref((p) => withIcon(p, calId, k))} used={used} label={t('settings.icon')} color={color} />
        </>
      )}
      {types && (
        <>
          <h3 className="section-title">{t('settings.compactTypes')}</h3>
          <div className="stack">
            <Toggle label={t('kind.away')} checked={typeOn(settings, calId, 'away')} onChange={(v) => setPref((p) => withType(p, 'away', v))} />
            <Toggle label={t('kind.location')} checked={typeOn(settings, calId, 'location')} onChange={(v) => setPref((p) => withType(p, 'location', v))} />
          </div>
        </>
      )}
    </div>
    </div>
  );
}

/**
 * A sample day that follows the switches of a calendar's page (Wim, 2026-12-12, instead of help
 * text): what goes to an icon at the date, what stays in the all-day row and that events with a
 * time stay in the grid. Beside the switches on a wide page, above them on a narrow one. Android:
 * CompactPreview in SettingsScreen.kt.
 */
function CompactPreview({ settings, calId, color, types }) {
  const t = useT();
  const locale = useLocale();
  const p = compactPreview({
    compact: compactOn(settings, calId),
    away: types ? typeOn(settings, calId, 'away') : null,
    location: types ? typeOn(settings, calId, 'location') : null,
  });
  const today = new Date();
  const at = (h) => fmtTime(new Date(today.getFullYear(), today.getMonth(), today.getDate(), h));
  const name = { calendar: t('settings.previewAllDay'), location: t('settings.previewLocation'), away: t('kind.away'), meeting: t('settings.previewMeeting') };
  const icon = (k) =>
    k === 'away' ? <Airplane16Regular key={k} style={{ fontSize: 16, color, flex: 'none' }} aria-hidden="true" />
      : k === 'location' ? <Home16Regular key={k} style={{ fontSize: 16, color, flex: 'none' }} aria-hidden="true" />
        : <CompactIcon key={k} name={calIcon(settings, calId)} size={16} color={color} />;
  const HOURS = [9, 10, 11, 12];
  return (
    <section className="cal-preview" aria-label={t('settings.preview')}>
      <h3 className="section-title">{t('settings.preview')}</h3>
      <div className="cal-preview-day" style={{ '--c': color }} aria-hidden="true">
        <div className="cal-preview-head">
          <span className="muted small">{today.toLocaleDateString(locale, { weekday: 'short' })}</span>
          <span className="cal-preview-num">{today.getDate()}</span>
          {p.icons.map(icon)}
        </div>
        {p.allDay.length > 0 && (
          <div className="cal-preview-allday">
            {p.allDay.map((k) => <span key={k} className="chip-ev">{name[k]}</span>)}
          </div>
        )}
        <div className="cal-preview-grid">
          {HOURS.map((h, i) => <span key={h} className="cal-preview-hour" style={{ top: i * 32 }}>{at(h)}</span>)}
          {p.timed.map((b) => (
            <span key={b.kind} className={b.kind === 'away' ? 'block away' : 'block'} style={{ top: (b.hour - HOURS[0]) * 32 + 2, height: 28 }}>
              {name[b.kind]} · {at(b.hour)}
            </span>
          ))}
        </div>
      </div>
    </section>
  );
}

/** A small icon for a calendar you can't change: read only, or only free/busy. */
export function CalendarRole({ cal }) {
  const t = useT();
  if (cal.writable !== false) return null;
  const label = t(busyOnly(cal) ? 'settings.calBusyOnly' : 'settings.calReadOnly');
  const Icon = busyOnly(cal) ? CalendarClock16Regular : LockClosed16Regular;
  return (
    <span className="muted cal-role" title={label} role="img" aria-label={label}>
      <Icon />
    </span>
  );
}

/**
 * Where a project's time slots are saved and whether they show as busy or free (Wim, 2026-12-08:
 * one choice per project, several projects may share a calendar, no default).
 */
function SlotFields({ project: p }) {
  const t = useT();
  const calendars = useStore((s) => s.calendars);
  const googleAccounts = useStore((s) => s.accounts.list?.google);
  const calOrder = useStore((s) => s.settings.calOrder);
  const writable = calendars.filter((c) => c.writable && !c.birthdays);
  const groups = calendarsByAccount(writable, googleAccounts || [], calOrder || []);
  const options = (list) => list.map((c) => [c.id, c.name]);
  const choices = groups.length < 2 ? options(groups[0]?.calendars || []) : groups.map((g) => ({ group: g.name || g.acct, options: options(g.calendars) }));
  // In a card, like the task sources and time tracking below it (Wim, 2026-12-08).
  return (
    <SourceCard>
      <div className="grid2">
        <Field label={t('settings.slotCal')}>
          <Select
            value={slotCalOf(p, calendars) || ''}
            onChange={(v) => {
              if (!v) return;
              useStore.getState().setProjectSlot(p.id, { slotCal: v });
              useStore.getState().loadEvents({ quiet: true, fresh: true });
            }}
            options={choices}
          />
        </Field>
        <Field label={t('settings.slotShowAs')}>
          <Segmented
            label={t('settings.slotShowAs')}
            value={p.slotFree ? 'free' : 'busy'}
            onChange={(v) => useStore.getState().setProjectSlot(p.id, { slotFree: v === 'free' })}
            options={[
              ['busy', t('event.busy')],
              ['free', t('event.free')],
            ]}
          />
        </Field>
      </div>
    </SourceCard>
  );
}

/**
 * Agenda's (Wim, 2026-12-16, as on the phone): every calendar of every account in one list, in the
 * order lists, the filter and calendar choices show them (`calOrder`), then Compact: the compact
 * calendars and the compact out of office and working location of each calendar, the order of the
 * day line's icons (`compactOrder`). The arrows set both orders; a row opens the calendar's page.
 * Calendar sync (PC and website only) opens from the end of the page.
 */
function Calendars() {
  const t = useT();
  const google = useStore((s) => s.accounts.google.connected);
  const settings = useStore((s) => s.settings);
  const calendars = useStore((s) => s.calendars);
  const calColor = useStore((s) => s.calColor);
  const calError = useStore((s) => s.calError);
  const accountErrors = useStore((s) => s.calAccountErrors);
  const events = useStore((s) => s.events);
  const googleAccounts = useStore((s) => s.accounts.list?.google || NO_ACCOUNTS);
  const loadCalendars = useStore((s) => s.loadCalendars);
  const phone = useMedia('(max-width: 599px)');
  const openSub = useContext(OpenSub);
  if (!google) return null;
  const several = googleAccounts.length > 1;
  const acctName = (c) => (several ? (googleAccounts.find((a) => a.acct === (c.acct || 'main')) || googleAccounts[0])?.name || '' : '');
  const plain = orderCalendars(calendars, settings.calOrder || []).filter((c) => !compactOn(settings, c.id));
  const entries = compactEntries(settings, calendars, () => true, typeCalendars(events));
  const { updateSettings } = useStore.getState();
  const open = (c, from) => openSub({ kind: 'calendar', calId: c.id, title: c.name }, from);
  const row = (key, c, name, hint, lead, i, count, onMove) => (
    <div key={key} className="list-row">
      <button type="button" id={calRowId(key)} className="list-row-open" onClick={(e) => open(c, e.currentTarget.id)}>
        {lead}
        <span className="grow setting-row-text">
          <span className="ellipsis">{name}</span>
          {hint && <span className="setting-row-hint ellipsis">{hint}</span>}
        </span>
        <CalendarRole cal={c} />
      </button>
      <MoveArrows index={i} count={count} name={name} onMove={onMove} />
    </div>
  );
  return (
    <Section id="s-cals" title={t('settings.calendars')}>
      {calError && <p className="error-line">{t('settings.calError', { error: calError })}</p>}
      {!calError && Object.values(accountErrors).map((error) => <p key={error} className="error-line">{t('settings.calError', { error })}</p>)}
      {!calError && !calendars.length && <p className="muted">{t('common.loading')}</p>}
      {plain.length > 0 && (
        <div className="list">
          {plain.map((c, i) => row(c.id, c, c.name, acctName(c), <span className="color-dot" style={{ '--c': calColor(c.id) }} aria-hidden="true" />, i, plain.length, (from, to) => updateSettings((x) => withCalOrder(x, move(plain.map((y) => y.id), from, to)))))}
        </div>
      )}
      {entries.length > 0 && (
        <>
          <h3 className="section-title">{t('settings.compactSection')}</h3>
          <div className="list">
            {entries.map((e, i) => {
              const name = e.kind === 'calendar' ? e.cal.name : t(`kind.${e.kind}`);
              // A type's row names its calendar; with several accounts every row names its account.
              const hint = [e.kind === 'calendar' ? '' : e.cal.name, acctName(e.cal)].filter(Boolean).join(' · ');
              return row(e.key, e.cal, name, hint, <EntryIcon entry={e} settings={settings} color={calColor(e.calId)} />, i, entries.length, (from, to) => updateSettings((x) => withOrder(x, move(entries.map((y) => y.key), from, to))));
            })}
          </div>
        </>
      )}
      <div>
        <button type="button" className="btn small" onClick={loadCalendars}>
          {t('settings.reloadCalendars')}
        </button>
      </div>
      {!phone && (
        <div className="list">
          <button type="button" id="set-calsync" className="list-row list-link" onClick={(e) => openSub({ kind: 'calsync', title: t('calsync.title') }, e.currentTarget.id)}>
            <ArrowSync20Regular aria-hidden="true" />
            <span className="grow">{t('calsync.title')}</span>
            <ChevronRight16Regular aria-hidden="true" />
          </button>
        </div>
      )}
    </Section>
  );
}

/** Whether the projects as `fn` makes them leave a running timer behind ("Stop it first"): then nothing changes. */
function strandsTimer(fn) {
  const { settings, entries, togglEntries, timeProjects, togglProjects, toast } = useStore.getState();
  // Without its account Planner can't stop it anyway.
  const connected = new Set([...timeProjects(), ...togglProjects()].map((p) => p.id));
  if (!losesTimer(settings.projects, fn(settings.projects), [...entries, ...togglEntries].filter((e) => connected.has(e.projectId)))) return false;
  toast(translate(settings.lang, 'timer.projectRuns'), 'error');
  return true;
}

const updateProject = (id, fn) => {
  const change = (projects) => projects.map((p) => (p.id === id ? fn(structuredClone(p)) : p));
  if (!strandsTimer(change)) useStore.getState().updateSettings((s) => ({ ...s, projects: change(s.projects) }));
};

export function ProjectEditor({ project: p, onDeleted, compact = false, focusName = false }) {
  const t = useT();
  const calendars = useStore((s) => s.calendars);
  const settings = useStore((s) => s.settings);
  const routines = routineSourcesOf(settings);
  const nameRef = useRef(null);
  // The name as the field held it when it was entered: only a name typed here is saved, never an old
  // one over a name changed on another device meanwhile.
  const nameSeen = useRef(p.name);
  const saveName = (e) => {
    const name = e.target.value.trim();
    if (!name || e.target.value === nameSeen.current) return;
    nameSeen.current = e.target.value;
    updateProject(p.id, (x) => ({ ...x, name }));
  };
  // A new project opens with its name selected, to type over (Wim, 2026-12-16, as on the phone).
  useEffect(() => {
    if (!focusName) return undefined;
    // After the side panel has put its own focus on the new page (its back arrow).
    const id = setTimeout(() => {
      nameRef.current?.focus();
      nameRef.current?.select();
    }, 50);
    return () => clearTimeout(id);
  }, [focusName]);
  const openSub = useContext(OpenSub);
  const { ask, updateSettings, loadTasks } = useStore.getState();
  const remove = async () => {
    if (strandsTimer((projects) => projects.filter((x) => x.id !== p.id))) return;
    const ok = await ask({ title: t('settings.deleteProjectTitle', { name: p.name }), body: t('settings.deleteProjectBody'), options: [{ value: true, label: t('common.delete'), danger: true }], cancel: true });
    if (!ok) return;
    updateSettings((s) => ({ ...s, projects: s.projects.filter((x) => x.id !== p.id) }));
    loadTasks();
    if (onDeleted) onDeleted();
  };
  return (
    <div className="sub">
      <div className="grid2">
        <Field label={t('settings.projectName')}>
          <input ref={nameRef} className="input" defaultValue={p.name} onFocus={() => (nameSeen.current = nameRef.current.value)} onBlur={saveName} onKeyDown={(e) => e.key === 'Enter' && e.target.blur()} />
        </Field>
        <div className="field">
          <span>{t('settings.projectColor')}</span>
          <ColorPicker value={p.color} label={t('settings.projectColorOf', { name: p.name })} onChange={(color) => updateProject(p.id, (x) => ({ ...x, color }))} />
        </div>
      </div>

      {compact ? (
        <>
          <h3>{t('settings.slots')}</h3>
          <SlotFields project={p} />
          <h3>{t('settings.sources')}</h3>
          <ProjectSources project={p} />
        </>
      ) : (
        <>
          <div className="list">
            {PARTS.map((part) => (
              <PartRow
                key={part}
                id={`pp-${part}`}
                title={t(PART_TITLES[part])}
                sub={partSummary(t, p, part, calendars, routines)}
                lead={PART_ICONS[part]}
                onOpen={(from) => openSub({ kind: 'part', id: p.id, part, title: t(PART_TITLES[part]) }, from)}
              />
            ))}
          </div>
          <div>
            <button type="button" className="btn small danger" onClick={remove}>
              <Delete16Regular /> {t('settings.deleteProject')}
            </button>
          </div>
        </>
      )}
    </div>
  );
}

/**
 * A project's task sources: each in its own card with the arrows, and one Add menu (Wim, 2026-12-16,
 * as on the phone): an existing Notion database, a new one made from Planner's template, a ClickUp
 * list or a Google Tasks list. A service that is not connected is left out of the menu.
 */
function ProjectSources({ project: p, head = null }) {
  const t = useT();
  const accounts = useStore((s) => s.accounts);
  const { loadTasks } = useStore.getState();
  const [picker, setPicker] = useState(null);
  const [menu, setMenu] = useState(null);
  const [busy, setBusy] = useState(false);
  const addBtn = useRef(null);
  const missing = ['notion', 'clickup', 'google'].filter((svc) => !accounts[svc].connected);
  const addSource = (src) => {
    updateProject(p.id, (x) => ({ ...x, sources: [...x.sources, src] }));
    setPicker(null);
    loadTasks();
  };
  // A new database from the template: its columns in the app's language, under a page the user picks.
  const createDb = async (page) => {
    setPicker(null);
    const { ask, createTaskDb, toast } = useStore.getState();
    const title = t('settings.taskDbTitle');
    const ok = await ask({ title: t('settings.taskDbCreateQ', { name: title, page: page.title }), options: [{ value: true, label: t('routines.createOk'), primary: true }], cancel: true });
    if (!ok) return;
    const names = { name: t('settings.taskColName'), status: t('settings.taskColStatus'), planning: t('settings.taskColPlanning'), deadline: t('settings.taskColDeadline') };
    setBusy(true);
    try {
      const db = await createTaskDb(page.acct, page.id, title, taskDbProps(names));
      addSource(templateSource(db.id, db.title || title, names, page.acct));
    } catch (e) {
      toast(t('toast.saveFailed', { error: e.message || String(e) }), 'error');
    } finally {
      setBusy(false);
    }
  };
  const items = [
    accounts.notion.connected && { id: 'notion', label: t('settings.addNotion'), run: () => setPicker('notion') },
    accounts.notion.connected && { id: 'notionNew', label: t('settings.newNotionDb'), run: () => setPicker('page') },
    accounts.clickup.connected && { id: 'clickup', label: t('settings.addClickUp'), run: () => setPicker('clickup') },
    accounts.google.connected && { id: 'gtasks', label: t('settings.addGoogleTasks'), run: () => setPicker('gtasks') },
  ].filter(Boolean);
  const openMenu = () => {
    const r = addBtn.current.getBoundingClientRect();
    setMenu({ x: r.left, y: r.bottom + 4 });
  };
  const moveSource = (from, to) => {
    updateProject(p.id, (x) => ({ ...x, sources: move(x.sources, from, to) }));
    loadTasks();
  };
  return (
    <>
      <div className="row source-head">
        {head || <span className="grow" />}
        <button type="button" ref={addBtn} className="btn small" disabled={!items.length || busy} aria-busy={busy || undefined} aria-haspopup="menu" aria-expanded={!!menu} onClick={openMenu}>
          <Add16Regular /> {t('settings.addSource')}
        </button>
      </div>
      {p.sources.map((src, i) => (
        <SourceRow key={`${src.type}:${src.db || src.id}`} project={p} index={i} src={src} count={p.sources.length} onMove={moveSource} />
      ))}
      {!p.sources.length && <p className="muted small" style={{ margin: 0 }}>{t('settings.noSources')}</p>}
      {missing.length > 0 && <p className="muted small" style={{ margin: 0 }}>{t('settings.addSourceHint', { services: missing.map((svc) => t(`service.${svc}`)).join(', ') })}</p>}
      {menu && (
        <BlockMenu
          at={menu}
          items={items}
          label={t('settings.addSource')}
          onClose={(focus) => {
            setMenu(null);
            if (focus) addBtn.current?.focus();
          }}
        />
      )}
      {picker === 'notion' && <NotionPicker title={t('settings.addNotion')} onClose={() => setPicker(null)} onPick={(db) => addSource({ type: 'notion', db: db.id, title: db.title, planning: null, deadline: null, acct: db.acct })} />}
      {picker === 'page' && <PagePicker onClose={() => setPicker(null)} onPick={createDb} />}
      {picker === 'gtasks' && <GoogleTasksPicker onClose={() => setPicker(null)} onPick={(list) => addSource({ type: 'gtasks', id: list.id, title: list.name, ...(list.acct && list.acct !== 'main' ? { acct: list.acct } : {}) })} />}
      {picker === 'clickup' && <ClickUpPicker onClose={() => setPicker(null)} onPick={(level, item) => addSource({ type: 'clickup', level, id: item.id, title: item.name, mine: true, acct: item.acct })} />}
    </>
  );
}

function SourceRow({ project, index, src, count, onMove }) {
  const t = useT();
  // The account it is read with, when the service has more than one.
  const account = useStore((s) => {
    const service = src.type === 'gtasks' ? 'google' : src.type;
    const list = (s.accounts.list && s.accounts.list[service]) || [];
    if (list.length < 2) return null;
    const acct = src.type === 'gtasks' ? googleAcctOf(src) : acctOf(src);
    return (list.find((a) => a.acct === acct) || {}).name || t('account.unknown');
  });
  const removeSource = async () => {
    const { ask } = useStore.getState();
    const name = src.title || t(`service.${src.type}`);
    const ok = await ask({ title: t('settings.removeSourceTitle', { name }), body: t('settings.removeSourceBody'), options: [{ value: true, label: t('common.delete'), danger: true }], cancel: true });
    if (!ok) return;
    updateProject(project.id, (x) => ({ ...x, sources: x.sources.filter((_, i) => i !== index) }));
    useStore.getState().loadTasks();
  };
  return (
    <SourceCard
      place={src.type}
      title={src.title || t(`service.${src.type}`)}
      details={
        <>
          {account && <span className="muted small ellipsis">{account}</span>}
          {src.type === 'clickup' && <span className="muted small">{t(`clickup.${src.level}`)}</span>}
        </>
      }
      actions={
        <>
          <MoveArrows index={index} count={count} name={src.title || t(`service.${src.type}`)} onMove={onMove} />
          <IconButton label={t('settings.removeSource', { name: src.title || t(`service.${src.type}`) })} onClick={removeSource}>
            <Delete16Regular />
          </IconButton>
        </>
      }
    >
      {/* Its own colour over the project's, as a routine category's (Wim, 2026-12-16): only the settings change, no reload. */}
      <Field label={t('settings.projectColor')}>
        <ColorPicker
          value={sourceColor(src) || ''}
          fallback={{ color: project.color, label: t('color.project') }}
          label={t('settings.sourceColorOf', { name: src.title || t(`service.${src.type}`) })}
          onChange={(v) => updateProject(project.id, (x) => ({ ...x, sources: x.sources.map((s, i) => (i === index ? withSourceColor(s, v || null) : s)) }))}
        />
      </Field>
      {src.type === 'notion' ? <NotionFields project={project} index={index} src={src} /> : src.type === 'gtasks' ? <GoogleTasksFields project={project} index={index} src={src} /> : <ClickUpFields project={project} index={index} src={src} />}
    </SourceCard>
  );
}

/** Changes one source of a project and reloads the tasks. */
const updateSource = (projectId, index, patch) => {
  updateProject(projectId, (x) => ({ ...x, sources: x.sources.map((s, i) => (i === index ? { ...s, ...patch } : s)) }));
  useStore.getState().loadTasks();
};

/**
 * A Notion source: the planning and the deadline property, chosen by the user (no guess), and
 * "only tasks assigned to me". An older source with guessed properties is made explicit once.
 */
function NotionFields({ project, index, src }) {
  const t = useT();
  const schemaFor = useStore((s) => s.schemaFor);
  const [schema, setSchema] = useState(null);
  useEffect(() => {
    let live = true;
    schemaFor(src.db, 'again').then(
      (x) => live && setSchema(x),
      () => live && setSchema({ props: [], failed: true }),
    );
    return () => {
      live = false;
    };
  }, [src.db, schemaFor]);
  const manual = src.manual;
  const fields = schema ? sourceFields(src, dateProps(schema)) : null;
  const guessP = fields ? fields.planning : null;
  const guessD = fields ? fields.deadline : null;
  useEffect(() => {
    // Not when the database couldn't be read: that would be kept as "no date fields".
    if (schema && !schema.failed && !manual) updateSource(project.id, index, { manual: true, planning: guessP, deadline: guessD });
  }, [schema, manual, guessP, guessD, project.id, index]);
  if (!schema) return <p className="muted small" style={{ margin: 0 }}>{t('common.loading')}</p>;
  const props = dateProps(schema);
  const people = schema.props.filter((p) => p.type === 'people').map((p) => p.name);
  // Which Complete status a ticked-off task gets; with one there is nothing to choose (Wim, 2026-12-11).
  const doneChoices = notionChoices(schema);
  // A chosen property the database lost stays the choice until another one is picked.
  const missing = schema.failed ? null : missingDateProp(src, props);
  const chosen = manual ? { planning: src.planning || null, deadline: src.deadline || null } : fields;
  const opts = (own, other) => [['', t('settings.none')], ...(own && !props.includes(own) ? [[own, own]] : []), ...props.filter((n) => n !== other).map((n) => [n, n])];
  const set = (key, v) => updateSource(project.id, index, { manual: true, ...chosen, [key]: v || null });
  const hint = !fields.planning && !fields.deadline ? 'settings.datesNone' : !fields.planning ? 'settings.datesDeadlineOnly' : !fields.deadline ? 'settings.datesPlanningOnly' : null;
  return (
    <>
      <div className="grid2">
        <Field label={t('settings.planningProp')}>
          <Select value={chosen.planning || ''} onChange={(v) => set('planning', v)} options={opts(chosen.planning, chosen.deadline)} />
        </Field>
        <Field label={t('settings.deadlineProp')}>
          <Select value={chosen.deadline || ''} onChange={(v) => set('deadline', v)} options={opts(chosen.deadline, chosen.planning)} />
        </Field>
      </div>
      {missing && <p className="small text-danger" style={{ margin: 0 }}>{t('tasks.propMissing', { name: missing, source: src.title || t('service.notion') })}</p>}
      {hint && !missing && <p className="muted small" style={{ margin: 0 }}>{t(hint)}</p>}
      {people.length > 0 && <Toggle label={t('settings.mine')} checked={src.mine} onChange={(v) => updateSource(project.id, index, { mine: v })} />}
      {src.mine && people.length > 1 && (
        <Nested>
          <Field label={t('settings.assigneeProp')}>
            <Select value={people.includes(src.assignee) ? src.assignee : people[0]} onChange={(v) => updateSource(project.id, index, { assignee: v })} options={people.map((n) => [n, n])} />
          </Field>
        </Nested>
      )}
      <OpenOnlyCheck project={project} index={index} src={src} />
      {doneChoices.length > 1 && (
        <Field label={t('settings.doneStatus')}>
          <Select
            value={doneChoices.includes(src.doneStatus) ? src.doneStatus : ''}
            onChange={(v) => updateSource(project.id, index, { doneStatus: v || null })}
            options={[...(doneChoices.includes(src.doneStatus) ? [] : [['', t('settings.doneStatusPick')]]), ...doneChoices.map((n) => [n, n])]}
          />
        </Field>
      )}
    </>
  );
}

/** "Alleen onvoltooide taken": off, complete tasks load too; Taken shows them only when its filter asks. */
function OpenOnlyCheck({ project, index, src }) {
  const t = useT();
  return <Toggle label={t('settings.openOnly')} checked={src.openOnly !== false} onChange={(v) => updateSource(project.id, index, { openOnly: v })} />;
}

/** ClickUp and Google Tasks have one date: the user says whether it is the deadline or the planning. */
function DateIsField({ project, index, src }) {
  const t = useT();
  return (
    <>
      <Field label={t('settings.dateIs')}>
        <Segmented label={t('settings.dateIs')} value={src.dateIs} onChange={(v) => updateSource(project.id, index, { dateIs: v })} options={[['deadline', t('settings.dateIsDeadline')], ['planning', t('settings.dateIsPlanning')]]} />
      </Field>
      <p className="muted small" style={{ margin: 0 }}>{t(src.dateIs === 'planning' ? 'settings.datesPlanningOnly' : 'settings.datesDeadlineOnly')}</p>
    </>
  );
}

function ClickUpFields({ project, index, src }) {
  const t = useT();
  return (
    <>
      <DateIsField project={project} index={index} src={src} />
      <Toggle label={t('settings.mine')} checked={src.mine} onChange={(v) => updateSource(project.id, index, { mine: v })} />
      <OpenOnlyCheck project={project} index={index} src={src} />
    </>
  );
}

// Google Tasks keeps a date (with a time in Google's own app) and a separate deadline: the date is
// always the planning (Wim, 2026-12-05), so there is nothing to choose.
function GoogleTasksFields({ project, index, src }) {
  return <OpenOnlyCheck project={project} index={index} src={src} />;
}

/** Notion databases of every connected Notion account; the chosen one carries its `acct`. */
export function NotionPicker({ title, onClose, onPick }) {
  const t = useT();
  const notionSearch = useStore((s) => s.notionSearch);
  const accounts = useStore((s) => s.accounts);
  const accts = liveAccounts(accounts, 'notion');
  const key = accts.map((a) => a.acct).join(',');
  const [q, setQ] = useState('');
  const [groups, setGroups] = useState(null);
  useEffect(() => {
    let live = true;
    const list = key ? key.split(',') : [];
    const id = setTimeout(() => {
      Promise.all(list.map((acct) => notionSearch(q, acct).then((items) => ({ acct, items: items.map((db) => ({ ...db, acct })) }), (e) => ({ acct, items: [], error: e.message || String(e) })))).then((r) => live && setGroups(r));
    }, 250);
    return () => {
      live = false;
      clearTimeout(id);
    };
  }, [q, key, notionSearch]);
  const named = (groups || []).map((g) => ({ ...g, name: (accts.find((a) => a.acct === g.acct) || {}).name }));
  const empty = groups && groups.every((g) => !g.items.length && !g.error);
  return (
    <SidePanel title={title} onClose={onClose} className="over" autoFocus>
      <Field label={t('settings.searchNotion')}>
        <input className="input" type="search" value={q} onChange={(e) => setQ(e.target.value)} />
      </Field>
      {named.length === 1 && named[0].error && <p className="error-line">{named[0].error}</p>}
      <ByAccount
        service="notion"
        groups={named}
        render={(items) => (
          <div className="list">
            {items.map((db) => (
              <button key={db.id} type="button" className="result" onClick={() => onPick(db)}>
                <PlaceIcon place="notion" />
                <span className="grow ellipsis">{db.title}</span>
              </button>
            ))}
          </div>
        )}
      />
      {empty && <p className="empty">{t('settings.notionNone')}</p>}
      {!groups && <p className="empty">{t('common.loading')}</p>}
      <p className="muted small" style={{ margin: 0 }}>{t('settings.notionShare')}</p>
    </SidePanel>
  );
}

/**
 * The Google Tasks lists of every Google account (the main one first); a main sign-in from before
 * the Tasks scope asks to sign in again. The chosen list carries its `acct`.
 */
function GoogleTasksPicker({ onClose, onPick }) {
  const t = useT();
  const accounts = useStore((s) => s.accounts);
  const accts = liveAccounts(accounts, 'google');
  const key = accts.map((a) => a.acct).join(',');
  const [groups, setGroups] = useState(null);
  useEffect(() => {
    let live = true;
    const list = key ? key.split(',') : [];
    Promise.all(list.map((acct) => useStore.getState().gtasksLists(acct).then((items) => ({ acct, items: items.map((x) => ({ ...x, acct })) }), (e) => ({ acct, items: [], error: isScopeError(e) && acct === 'main' ? 'reauth' : e.message || String(e) })))).then((r) => live && setGroups(r));
    return () => {
      live = false;
    };
  }, [key]);
  const named = (groups || []).map((g) => ({ ...g, name: (accts.find((a) => a.acct === g.acct) || {}).name, error: g.error === 'reauth' ? null : g.error }));
  const reauth = (groups || []).some((g) => g.error === 'reauth');
  const single = named.length === 1 ? named[0] : null;
  return (
    <SidePanel title={t('settings.addGoogleTasks')} onClose={onClose} className="over">
      {reauth && (
        <div className="stack" style={{ gap: 8 }}>
          <p className="error-line">{t('gtasks.reauth')}</p>
          <button type="button" className="btn primary" style={{ alignSelf: 'flex-start' }} onClick={() => useStore.getState().signIn('google')}>
            {t('gtasks.signInAgain')}
          </button>
        </div>
      )}
      {single && single.error && <p className="error-line">{single.error}</p>}
      <ByAccount
        service="google"
        groups={named}
        render={(items) => (
          <div className="list">
            {items.map((x) => (
              <button key={x.id} type="button" className="result" onClick={() => onPick(x)}>
                <PlaceIcon place="gtasks" />
                <span className="grow ellipsis">{x.name}</span>
              </button>
            ))}
          </div>
        )}
      />
      {groups && !reauth && groups.every((g) => !g.items.length && !g.error) && <p className="empty">{t('gtasks.empty')}</p>}
      {!groups && <p className="empty">{t('common.loading')}</p>}
    </SidePanel>
  );
}

/**
 * Workspace → space → folder → list; any level can be chosen. The workspaces of every ClickUp
 * account (grouped per account when there is more than one); everything below carries its `acct`.
 */
function ClickUpPicker({ onClose, onPick }) {
  const t = useT();
  const accounts = useStore((s) => s.accounts);
  const accts = liveAccounts(accounts, 'clickup');
  const key = accts.map((a) => a.acct).join(',');
  const [path, setPath] = useState([]);
  const [items, setItems] = useState(null);
  const [roots, setRoots] = useState(null);
  const [error, setError] = useState(null);
  const last = path[path.length - 1];
  useEffect(() => {
    let live = true;
    setItems(null);
    setError(null);
    (async () => {
      if (!last) {
        const list = key ? key.split(',') : [];
        const r = await Promise.all(list.map((acct) => useStore.getState().clickupApi(acct).teams().then((teams) => ({ acct, items: teams.map((x) => ({ ...x, level: 'workspace', acct })) }), (e) => ({ acct, items: [], error: e.message || String(e) }))));
        if (live) {
          setRoots(r);
          setItems(r.flatMap((g) => g.items));
          if (r.length === 1 && r[0].error) setError(r[0].error);
        }
        return;
      }
      const api = useStore.getState().clickupApi(last.acct);
      const tag = (list, level) => list.map((x) => ({ ...x, level, acct: last.acct }));
      try {
        let list;
        if (last.level === 'workspace') list = tag(await api.spaces(last.id), 'space');
        else if (last.level === 'space') {
          const [folders, lists] = await Promise.all([api.folders(last.id), api.folderlessLists(last.id)]);
          list = [...tag(folders, 'folder'), ...tag(lists, 'list')];
        } else list = tag(await api.lists(last.id), 'list');
        if (live) setItems(list);
      } catch (e) {
        if (live) setError(e.message || String(e));
      }
    })();
    return () => {
      live = false;
    };
  }, [last, key]);
  const row = (x) => (
    <button key={`${x.acct}:${x.level}:${x.id}`} type="button" className="result" onClick={() => (x.level === 'list' ? onPick('list', x) : setPath([...path, x]))}>
      <span className="chip">{t(`clickup.${x.level}`)}</span>
      <span className="grow ellipsis">{x.name}</span>
      {x.level !== 'list' && <ChevronRight16Regular aria-hidden="true" />}
    </button>
  );
  return (
    <SidePanel title={t('settings.addClickUp')} onClose={onClose} className="over">
      <nav className="row wrap small" aria-label={t('clickup.path')}>
        <button type="button" className="btn subtle small" onClick={() => setPath([])}>
          {t('clickup.workspaces')}
        </button>
        {path.map((x, i) => (
          <span key={x.id} className="row">
            <ChevronRight16Regular aria-hidden="true" />
            <button type="button" className="btn subtle small" onClick={() => setPath(path.slice(0, i + 1))}>
              {x.name}
            </button>
          </span>
        ))}
      </nav>
      {last && (
        <PanelActions>
          <button type="button" className="btn primary" onClick={() => onPick(last.level, last)}>
            {t('clickup.choose', { level: t(`clickup.${last.level}`), name: last.name })}
          </button>
        </PanelActions>
      )}
      {error && <p className="error-line">{error}</p>}
      {!last && roots && roots.length > 1 ? (
        <ByAccount service="clickup" groups={roots.map((g) => ({ ...g, name: (accts.find((a) => a.acct === g.acct) || {}).name }))} render={(list) => <div className="list">{list.map(row)}</div>} />
      ) : (
        <div className="list">{(items || []).map(row)}</div>
      )}
      {items && !items.length && !error && <p className="empty">{t('clickup.empty')}</p>}
      {!items && !error && <p className="empty">{t('common.loading')}</p>}
    </SidePanel>
  );
}

/**
 * One card of a project's settings: a task source or the time tracking. Where it is kept (its icon
 * and name), what it reads with, its actions, then its settings. Task sources and time tracking use
 * the same card (Wim, 2026-12-06: "De taken staan in een kader maar de tijdsregistraties niet").
 * Without a title it is just the card, as for the time slot settings (Wim, 2026-12-08).
 */
export function SourceCard({ place, title, details, actions, lead = null, children }) {
  return (
    <div className="card-s source-card">
      {title && (
        <div className="row">
          {lead || <PlaceIcon place={place} />}
          <strong className="grow ellipsis">{title}</strong>
          {details}
          {actions}
        </div>
      )}
      {children}
    </div>
  );
}

function TimeTracking({ project: p, onChanged }) {
  const t = useT();
  const notion = useStore((s) => s.accounts.notion.connected);
  const { notionSchema, toast } = useStore.getState();
  // The time database is read with the Notion account it was chosen with.
  const [picker, setPicker] = useState(false);
  const [togglSetup, setTogglSetup] = useState(false);
  const pick = async (db) => {
    setPicker(false);
    try {
      const schema = await notionSchema(db.id, db.acct);
      const cfg = detectTimeConfig(schema);
      if (!cfg) {
        toast(t('settings.notTimeDb', { name: db.title }), 'error');
        return;
      }
      updateProject(p.id, (x) => ({ ...x, toggl: null, time: { db: db.id, dbTitle: db.title, ...cfg, roundingMinutes: 15, descriptionRequired: false, ...(db.acct ? { acct: db.acct } : {}) } }));
      onChanged();
    } catch (e) {
      toast(t('toast.saveFailed', { error: e.message || String(e) }), 'error');
    }
  };
  const set = (patch) => {
    updateProject(p.id, (x) => ({ ...x, time: { ...x.time, ...patch } }));
    onChanged();
  };
  const confirmTimeOff = () =>
    useStore.getState().ask({ title: t('settings.timeOffTitle', { name: p.name }), body: t('settings.timeOffBody'), options: [{ value: true, label: t('settings.timeOffConfirm'), danger: true }], cancel: true });
  if (p.toggl || (togglSetup && !p.time)) {
    return (
      <TogglTime
        project={p}
        onChanged={onChanged}
        onOff={async () => {
          if (p.toggl && !(await confirmTimeOff())) return;
          setTogglSetup(false);
          updateProject(p.id, (x) => ({ ...x, toggl: null }));
          onChanged();
        }}
      />
    );
  }
  if (!p.time) {
    return (
      <>
        <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
          {/* A long label (Spanish) wraps inside the settings panel instead of running out of it. */}
          <button type="button" className="btn small" style={{ whiteSpace: 'normal', textAlign: 'start', maxWidth: '100%' }} disabled={!notion} onClick={() => setPicker(true)}>
            <PlaceIcon place="notion" />
            {t('settings.chooseTimeDb')}
          </button>
          <button type="button" className="btn small" onClick={() => setTogglSetup(true)}>
            <PlaceIcon place="toggl" />
            {t('service.toggl')}
          </button>
          {picker && <NotionPicker title={t('settings.chooseTimeDb')} onClose={() => setPicker(false)} onPick={pick} />}
        </div>
      </>
    );
  }
  const c = p.time;
  return (
    <SourceCard
      place="notion"
      title={c.dbTitle || t('service.notion')}
      actions={
        <>
          <IconButton label={t('settings.otherTimeDb')} disabled={!notion} onClick={() => setPicker(true)}>
            <ArrowSwap16Regular />
          </IconButton>
          <IconButton
            label={t('settings.timeOff')}
            onClick={async () => {
              if (!(await confirmTimeOff())) return;
              updateProject(p.id, (x) => ({ ...x, time: null }));
              onChanged();
            }}
          >
            <Delete16Regular />
          </IconButton>
        </>
      }
    >
      {/* "Titel verplicht" first (Wim, 2026-12-06). */}
      <Toggle label={t('settings.descriptionRequired')} checked={c.descriptionRequired} onChange={(v) => set({ descriptionRequired: v })} />
      <TimeFieldsEditor cfg={c} set={set} key={c.db} />
      <div className="grid2">
        <Field label={t('settings.rounding')}>
          <Select value={String(c.roundingMinutes)} onChange={(v) => set({ roundingMinutes: Number(v) })} options={ROUNDING.map((m) => [String(m), m ? t('settings.minutes', { n: m }) : t('settings.noRounding')])} />
        </Field>
      </div>
      {picker && <NotionPicker title={t('settings.chooseTimeDb')} onClose={() => setPicker(false)} onPick={pick} />}
    </SourceCard>
  );
}

/**
 * The project's meeting notes database (lib/meetingNotes.js, Wim 2026-12-10): an event of the
 * project links a note from it or makes a new one. The date and attendees fields are guessed and
 * can be changed.
 */
function MeetingNotes({ project: p }) {
  const t = useT();
  const notion = useStore((s) => s.accounts.notion.connected);
  const schemaFor = useStore((s) => s.schemaFor);
  const [picker, setPicker] = useState(false);
  const [schema, setSchema] = useState(null);
  const c = p.notes || null;
  const db = c ? c.db : null;
  const acct = c ? acctOf(c) : '0';
  useEffect(() => {
    if (!db) return undefined;
    let live = true;
    schemaFor(db, 'again', acct).then(
      (x) => live && setSchema(x),
      () => live && setSchema({ props: [] }),
    );
    return () => {
      live = false;
    };
  }, [db, acct, schemaFor]);
  const pick = async (picked) => {
    setPicker(false);
    try {
      const sc = await useStore.getState().notionSchema(picked.id, picked.acct);
      updateProject(p.id, (x) => ({ ...x, notes: { db: picked.id, dbTitle: picked.title, ...detectNotesConfig(sc), ...(picked.acct ? { acct: picked.acct } : {}) } }));
    } catch (e) {
      useStore.getState().toast(t('toast.saveFailed', { error: e.message || String(e) }), 'error');
    }
  };
  const set = (patch) => updateProject(p.id, (x) => ({ ...x, notes: { ...x.notes, ...patch } }));
  const dialog = picker && <NotionPicker title={t('notes.choose')} onClose={() => setPicker(false)} onPick={pick} />;
  if (!c) {
    return (
      <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
        <button type="button" className="btn small" disabled={!notion} onClick={() => setPicker(true)}>
          <PlaceIcon place="notion" />
          {t('notes.choose')}
        </button>
        {dialog}
      </div>
    );
  }
  const o = notesFieldOptions(schema);
  const opts = (list, value) => [['', t('settings.none')], ...[...new Set([...(value ? [value] : []), ...list])].map((n) => [n, n])];
  return (
    <SourceCard
      place="notion"
      title={c.dbTitle || t('service.notion')}
      actions={
        <>
          <IconButton label={t('notes.other')} disabled={!notion} onClick={() => setPicker(true)}>
            <ArrowSwap16Regular />
          </IconButton>
          <IconButton
            label={t('notes.off')}
            onClick={async () => {
              const ok = await useStore.getState().ask({ title: t('notes.offTitle', { name: p.name }), body: t('notes.offBody'), options: [{ value: true, label: t('settings.timeOffConfirm'), danger: true }], cancel: true });
              if (ok) updateProject(p.id, (x) => ({ ...x, notes: null }));
            }}
          >
            <Delete16Regular />
          </IconButton>
        </>
      }
    >
      {!schema ? (
        <p className="muted small" style={{ margin: 0 }}>{t('common.loading')}</p>
      ) : (
        <div className="grid2">
          <Field label={t('settings.timeDateProp')}>
            <Select value={c.date || ''} onChange={(v) => set({ date: v || null })} options={opts(o.date, c.date)} />
          </Field>
          <Field label={t('notes.people')}>
            <Select value={c.people || ''} onChange={(v) => set({ people: v || null })} options={opts(o.people, c.people)} />
          </Field>
        </div>
      )}
      {dialog}
    </SourceCard>
  );
}

/**
 * Toggl Track as the project's time source: the API token when no Toggl account is connected yet,
 * then the workspace (of one of the Toggl accounts) and the scope: workspace, or one client or
 * project in it (always the account's own entries). The entries can be changed in Planner.
 */
function TogglTime({ project: p, onChanged, onOff }) {
  const t = useT();
  const accounts = useStore((s) => s.accounts);
  const google = useStore((s) => s.accounts.google.connected);
  const { togglWorkspaces, togglClients, togglWorkspaceProjects } = useStore.getState();
  const [keyPanel, setKeyPanel] = useState(false);
  const [workspaces, setWorkspaces] = useState(null);
  const [choices, setChoices] = useState(null);
  const [error, setError] = useState(null);
  const cfg = p.toggl;
  const live = liveAccounts(accounts, 'toggl');
  const acctKey = live.map((a) => a.acct).join(',');
  const [draft, setDraft] = useState(() => ({ acct: cfg?.acct || '0', workspaceId: cfg?.workspaceId || null, scope: cfg?.scope || 'workspace' }));
  const wid = draft.workspaceId;
  const acct = draft.acct;
  const scope = draft.scope;
  const connected = live.length > 0;
  useEffect(() => {
    if (!acctKey) return undefined;
    let on = true;
    // The workspaces of every Toggl account, each marked with its account.
    Promise.all(
      acctKey.split(',').map((a) =>
        togglWorkspaces(a).then(
          (list) => list.map((w) => ({ ...w, acct: a })),
          (e) => {
            if (on) setError(e.message || String(e));
            return [];
          },
        ),
      ),
    ).then((lists) => {
      if (!on) return;
      const list = lists.flat();
      setWorkspaces(list);
      // One workspace: take it.
      if (list.length === 1) setDraft((d) => (d.workspaceId ? d : { ...d, acct: list[0].acct, workspaceId: list[0].id }));
    });
    return () => {
      on = false;
    };
  }, [acctKey, togglWorkspaces]);
  useEffect(() => {
    setChoices(null);
    if (!connected || !wid || scope === 'workspace') return undefined;
    let on = true;
    const load = scope === 'client' ? togglClients(wid, acct) : togglWorkspaceProjects(wid, { fresh: true, acct }).then((list) => list.filter((x) => x.active !== false));
    load.then(
      (list) => on && setChoices([...list].sort((a, b) => String(a.name).localeCompare(String(b.name)))),
      (e) => on && setError(e.message || String(e)),
    );
    return () => {
      on = false;
    };
  }, [connected, wid, acct, scope, togglClients, togglWorkspaceProjects]);
  const save = (next) => {
    const ws = (workspaces || []).find((w) => w.id === next.workspaceId && w.acct === next.acct);
    const item = next.scope === 'workspace' ? null : (choices || []).find((c) => c.id === next.id);
    if (!next.workspaceId || (next.scope !== 'workspace' && !item)) return;
    updateProject(p.id, (x) => ({
      ...x,
      time: null,
      toggl: { workspaceId: next.workspaceId, workspaceName: ws ? ws.name : cfg?.workspaceName || '', scope: next.scope, id: item ? item.id : null, name: item ? item.name : null, acct: next.acct },
    }));
    onChanged();
  };
  // The one workspace there is, taken above, is saved too: its menu has nothing else to choose.
  const only = !cfg && workspaces?.length === 1 && scope === 'workspace' && wid === workspaces[0].id;
  const saveNow = useRef(save);
  saveNow.current = save;
  useEffect(() => {
    if (only) saveNow.current({ acct: workspaces[0].acct, workspaceId: workspaces[0].id, scope: 'workspace' });
  }, [only, workspaces]);
  const card = (children) => (
    <SourceCard
      place="toggl"
      title={t('service.toggl')}
      actions={
        <IconButton label={t('settings.timeOff')} onClick={onOff}>
          <Delete16Regular />
        </IconButton>
      }
    >
      {children}
    </SourceCard>
  );
  if (!connected) {
    return card(
      <>
        <p className="muted small" style={{ margin: 0 }}>{google ? t('toggl.connectFirst') : t('account.needsGoogle')}</p>
        <div>
          <button type="button" className="btn small" disabled={!google} onClick={() => setKeyPanel(true)}>
            {t('toggl.addAccount')}
          </button>
        </div>
        {keyPanel && <TogglKeyPanel onClose={() => setKeyPanel(false)} />}
      </>,
    );
  }
  const known = workspaces || (cfg ? [{ id: cfg.workspaceId, name: cfg.workspaceName, acct: cfg.acct || '0' }] : []);
  const wsValue = (w) => `${w.acct}|${w.id}`;
  const wsOption = (w) => [wsValue(w), w.name];
  // More than one Toggl account: the workspaces grouped per account.
  const wsList =
    live.length > 1
      ? live.map((a) => ({ group: accountLabel(t, 'toggl', a), options: known.filter((w) => w.acct === a.acct).map(wsOption) })).filter((g) => g.options.length)
      : known.map(wsOption);
  const wsOptions = [...(wid ? [] : [['', t('extra.choose')]]), ...wsList];
  const itemOptions = choices ? [['', t('extra.choose')], ...choices.map((c) => [String(c.id), c.name])] : cfg && cfg.scope === scope && cfg.id ? [[String(cfg.id), cfg.name || String(cfg.id)]] : [['', t('common.loading')]];
  const itemValue = cfg && cfg.workspaceId === wid && (cfg.acct || '0') === acct && cfg.scope === scope && cfg.id ? String(cfg.id) : '';
  return card(
    <>
      <p className="muted small" style={{ margin: 0 }}>
        {t('toggl.editable')}
      </p>
      {error && (
        <p className="small text-danger" role="alert" style={{ margin: 0 }}>
          {error}
        </p>
      )}
      <div className="grid2">
        <Field label={t('toggl.workspace')}>
          <Select
            value={wid ? wsValue({ acct, id: wid }) : ''}
            onChange={(v) => {
              const [a, w] = v.split('|');
              const next = { acct: a || '0', workspaceId: Number(w) || null, scope };
              setDraft(next);
              if (scope === 'workspace') save(next);
            }}
            options={wsOptions}
          />
        </Field>
        <Field label={t('toggl.scope')}>
          <Select
            value={scope}
            onChange={(v) => {
              const next = { acct, workspaceId: wid, scope: v };
              setDraft(next);
              if (v === 'workspace') save(next);
            }}
            options={TOGGL_SCOPES.map((x) => [x, t(`toggl.scope.${x}`)])}
          />
        </Field>
      </div>
      {scope !== 'workspace' && wid && (
        <Nested>
          <Field label={t(`toggl.scope.${scope}`)}>
            <Select value={itemValue} onChange={(v) => save({ acct, workspaceId: wid, scope, id: Number(v) })} options={itemOptions} disabled={!choices} />
          </Field>
        </Nested>
      )}
    </>
  );
}

/** The time database's fields, pre-filled from what was detected and changeable at any time. */
function TimeFieldsEditor({ cfg, set }) {
  const t = useT();
  const schemaFor = useStore((s) => s.schemaFor);
  const [schema, setSchema] = useState(null);
  useEffect(() => {
    let live = true;
    schemaFor(cfg.db, 'again').then(
      (x) => live && setSchema(x),
      () => live && setSchema({ props: [] }),
    );
    return () => {
      live = false;
    };
  }, [cfg.db, schemaFor]);
  const titleProp = schema ? schema.titleProp : null;
  const setRef = useRef(set);
  setRef.current = set;
  useEffect(() => {
    // The description is always the database's title property.
    if (titleProp && cfg.title !== titleProp) setRef.current({ title: titleProp });
  }, [titleProp, cfg.title]);
  if (!schema) return <p className="muted small" style={{ margin: 0 }}>{t('common.loading')}</p>;
  const o = timeFieldOptions(schema);
  // Keep the saved value in the list even when the schema no longer has it.
  const opts = (list, value, optional = false) => [...(optional ? [['', t('settings.none')]] : []), ...[...new Set([...(value ? [value] : []), ...list])].map((n) => [n, n])];
  const values = o.statusOptions[cfg.status] || [];
  return (
    <div className="stack" style={{ gap: 10 }}>
      <Field label={t('settings.timeDateProp')}>
        <Select value={cfg.date || ''} onChange={(v) => set({ date: v })} options={opts(o.date, cfg.date)} />
      </Field>
      <Field label={t('settings.timeStatusProp')}>
        <Select value={cfg.status || ''} onChange={(v) => set(withStatus(cfg, schema, v))} options={opts(o.status, cfg.status)} />
      </Field>
      <Nested>
        <Field label={t('settings.timeRunning')}>
          <Select value={cfg.running || ''} onChange={(v) => set({ running: v })} options={opts(values, cfg.running)} />
        </Field>
        <Field label={t('settings.timeDone')}>
          <Select value={cfg.done || ''} onChange={(v) => set({ done: v })} options={opts(values, cfg.done)} />
        </Field>
      </Nested>
      {/* "Gefactureerd" (Wim, 2026-12-08): Tijd's filter can leave these out. Behind its own switch (Wim, 2026-12-18). */}
      {(invoicingChoices(cfg, values).length > 0 || cfg.invoiced) && <Toggle label={t('settings.timeInvoicing')} checked={!!cfg.invoiced} onChange={(v) => set(withInvoicing(cfg, values, v))} />}
      {cfg.invoiced ? (
        <Nested>
          <Field label={t('settings.timeInvoiced')}>
            <Select value={cfg.invoiced} onChange={(v) => set({ invoiced: v })} options={opts(values, cfg.invoiced)} />
          </Field>
          <Toggle label={t('settings.timeInvoiceOnStop')} checked={cfg.invoiceOnStop === true} onChange={(v) => set({ invoiceOnStop: v })} />
        </Nested>
      ) : null}
      {/* "Verplicht" as on an extra field: a timer only starts with a linked task. Behind its own switch (Wim, 2026-12-18). */}
      {(o.relation.length > 0 || cfg.taskRelation) && <Toggle label={t('settings.timeTaskLink')} checked={!!cfg.taskRelation} onChange={(v) => set(withTaskLink(cfg, o.relation, v))} />}
      {cfg.taskRelation ? (
        <Nested>
          <div className="row wrap extra-row" style={{ alignItems: 'flex-end' }}>
            <Field label={t('settings.timeTaskProp')}>
              <Select value={cfg.taskRelation} onChange={(v) => set({ taskRelation: v })} options={opts(o.relation, cfg.taskRelation)} />
            </Field>
            <Check label={t('extra.required')} checked={cfg.taskRequired === true} onChange={(v) => set({ taskRequired: v })} />
          </div>
        </Nested>
      ) : null}
      <ExtraPropsEditor cfg={cfg} schema={schema} set={set} />
    </div>
  );
}

/**
 * "Extra velden": up to five more properties of the time database, shown on the timer forms; a
 * Required one blocks Stop while it is empty. Other keys of a field (an Android default value)
 * are kept.
 */
function ExtraPropsEditor({ cfg, schema, set }) {
  const t = useT();
  const list = cfg.extraProps || [];
  const choices = extraPropChoices(schema, cfg);
  const typeOf = (name) => (choices.find((c) => c.name === name) || {}).type || null;
  const update = (next) => set({ extraProps: next });
  const remove = async (i) => {
    const ok = await useStore.getState().ask({ title: t('extra.removeTitle', { name: list[i].propName }), body: t('extra.removeBody'), options: [{ value: true, label: t('common.delete'), danger: true }], cancel: true });
    if (ok) update(list.filter((_, j) => j !== i));
  };
  const free = choices.filter((c) => !list.some((ep) => ep.propName === c.name));
  // The fields with their options (people, related pages), for the default values. Only a change
  // of database or fields reloads them.
  const [defs, setDefs] = useState(null);
  const cfgRef = useRef(cfg);
  cfgRef.current = cfg;
  const key = `${cfg.db}|${list.map((ep) => ep.propName).join('|')}`;
  useEffect(() => {
    let live = true;
    useStore
      .getState()
      .extraDefs({ time: { ...cfgRef.current } })
      .then(
        (x) => live && setDefs(x.defs),
        () => live && setDefs([]),
      );
    return () => {
      live = false;
    };
  }, [key]);
  return (
    <div className="stack" style={{ gridColumn: '1 / -1', gap: 6 }}>
      <span className="field-label">{t('extra.title')}</span>
      {list.map((ep, i) => (
        <div key={ep.propName} className="row wrap extra-row">
          <Select
            label={t('extra.property')}
            value={ep.propName}
            onChange={(v) => update(list.map((x, j) => (j === i ? { ...x, propName: v, type: typeOf(v), defaultValue: null } : x)))}
            options={[...(choices.some((c) => c.name === ep.propName) ? [] : [[ep.propName, ep.propName]]), ...choices.filter((c) => c.name === ep.propName || !list.some((x) => x.propName === c.name)).map((c) => [c.name, c.name])]}
          />
          <Check label={t('extra.required')} checked={ep.required === true} onChange={(v) => update(list.map((x, j) => (j === i ? { ...x, required: v } : x)))} />
          <MoveArrows index={i} count={list.length} name={ep.propName} onMove={(from, to) => update(move(list, from, to))} />
          <IconButton label={t('extra.remove', { name: ep.propName })} onClick={() => remove(i)}>
            <Delete16Regular />
          </IconButton>
          <ExtraDefault def={(defs || []).find((d) => d.name === ep.propName)} value={ep.defaultValue} onChange={(v) => update(list.map((x, j) => (j === i ? { ...x, defaultValue: v } : x)))} />
        </div>
      ))}
      {list.length < MAX_EXTRA_PROPS && free.length > 0 && (
        <button type="button" className="btn small" style={{ alignSelf: 'flex-start' }} onClick={() => update([...list, { propName: free[0].name, type: free[0].type, required: false, defaultValue: null }])}>
          {t('extra.add')}
        </button>
      )}
      {!list.length && !free.length && <p className="muted small" style={{ margin: 0 }}>{t('extra.noneAvailable')}</p>}
    </div>
  );
}

/** The value a new time entry gets for an extra field (stored as text, as on Android). */
function ExtraDefault({ def, value, onChange }) {
  const t = useT();
  if (!def || def.type === 'date' || def.type === 'files') return null;
  const current = coerceInputValue(def.type, value);
  if (def.type === 'checkbox')
    return (
      <Nested>
        <Check label={t('extra.defaultOn')} checked={current === true} onChange={(v) => onChange(defaultString(def.type, v))} />
      </Nested>
    );
  const id = `xd-${def.name.replace(/\W/g, '')}`;
  const input = <ExtraInput def={def} id={id} labelId={`${id}-l`} value={current} onChange={(v) => onChange(defaultString(def.type, v))} onCommit={() => {}} />;
  // A multi-select is a dropdown with checkboxes inside, so its name is not a <label> around it.
  if (def.type === 'multi_select')
    return (
      <Nested>
        <div className="field">
          <span id={`${id}-l`}>{t('extra.default')}</span>
          {input}
        </div>
      </Nested>
    );
  return (
    <Nested>
      <label className="field">
        <span>{t('extra.default')}</span>
        {input}
      </label>
    </Nested>
  );
}

/**
 * Weergave, as on the phone (Wim, 2026-12-16): the theme, then language and time (language, first
 * day of the week, date and time format), then how the calendar opens (PC and website only: its
 * view and hours) and the summary on top of the lists.
 */
function Display() {
  const t = useT();
  const locale = useLocale();
  const s = useStore((x) => x.settings);
  const { updateSettings, setView } = useStore.getState();
  const set = (patch) => updateSettings((x) => ({ ...x, ...patch }));
  const hours = Array.from({ length: 25 }, (_, h) => [String(h), `${String(h).padStart(2, '0')}:00`]);
  return (
    <Section id="s-display" title={t('settings.display')}>
      <div className="field">
        <span id="theme-l">{t('settings.theme')}</span>
        <div>
          <Segmented label={t('settings.theme')} value={s.theme} onChange={(v) => set({ theme: v })} options={[['system', t('theme.system')], ['light', t('theme.light')], ['dark', t('theme.dark')]]} />
        </div>
      </div>
      <h3 className="section-title">{t('settings.languageTime')}</h3>
      <div className="grid2">
        <Field label={t('settings.language')}>
          <Select value={s.lang} onChange={(v) => set({ lang: v })} options={LANGUAGE_CHOICES.map((l) => [l, l === 'system' ? t('settings.langSystem') : LANGUAGE_NAMES[l]])} />
        </Field>
        <Field label={t('settings.weekStart')}>
          <Select value={String(s.weekStart)} onChange={(v) => set({ weekStart: Number(v) })} options={WEEK_STARTS.map((d) => [String(d), weekdayName(d, locale)])} />
        </Field>
        <Field label={t('settings.dateFormat')}>
          <Select value={s.dateFormat} onChange={(v) => set({ dateFormat: v })} options={DATE_FORMATS.map((f) => [f, f])} />
        </Field>
        <Field label={t('settings.timeFormat')}>
          <Segmented label={t('settings.timeFormat')} value={s.timeFormat} onChange={(v) => set({ timeFormat: v })} options={[['24h', t('settings.time24')], ['12h', t('settings.time12')]]} />
        </Field>
      </div>
      <h3 className="section-title">{t('main.calendar')}</h3>
      <div className="grid2">
        <Field label={t('settings.defaultView')}>
          <Select
            value={s.view}
            onChange={(v) => {
              set({ view: v });
              setView(v);
            }}
            options={VIEWS.map((v) => [v, t(`view.${v}`)])}
          />
        </Field>
        <Field label={t('settings.hoursFrom')}>
          <Select value={String(s.hours.from)} onChange={(v) => set({ hours: { ...s.hours, from: Number(v) } })} options={hours.slice(0, s.hours.to)} />
        </Field>
        <Field label={t('settings.hoursTo')}>
          <Select value={String(s.hours.to)} onChange={(v) => set({ hours: { ...s.hours, to: Number(v) } })} options={hours.slice(s.hours.from + 1)} />
        </Field>
      </div>
      <h3 className="section-title">{t('weather.title')}</h3>
      <HomeLocation />
    </Section>
  );
}

/** The home location: the weather's place for events without a location, and for routines. */
function HomeLocation() {
  const t = useT();
  const home = useStore((s) => s.settings.home || '');
  const [text, setText] = useState(home);
  useEffect(() => setText(home), [home]);
  const save = (v) => v.trim() !== home && useStore.getState().updateSettings((x) => ({ ...x, home: v.trim() }));
  return (
    <div className="stack" style={{ gap: 4 }}>
      <LocationInput label={t('settings.home')} value={text} onChange={setText} onDone={save} />
      <span className="setting-row-hint">{t('settings.homeHint')}</span>
    </div>
  );
}

/** What the Meldingen pages need: the synced times, this device's switches and the lists. */
function useNotifyData() {
  const settings = useStore((s) => s.settings);
  const device = useStore((s) => s.device.notify);
  const allCalendars = useStore((s) => s.calendars);
  const routineList = useStore((s) => s.routines.list);
  const routineOrder = useRoutineOrder();
  // Calendars on in Settings (and the projects' time slot calendars).
  const slotCals = plannerCalendars(settings);
  const shownCals = allCalendars.filter((c) => settings.cal?.[c.id]?.on !== false || slotCals.has(c.id));
  // Birthdays have their own switch (Verjaardagen), so the birthdays calendar is not in the list.
  const cals = shownCals.filter((c) => !c.birthdays);
  const cats = (settings.routines && settings.routines.cats) || {};
  const categories = routineCategories(routineList, routineOrder).map((name) => {
    const r = routineList.find((x) => (x.category || '') === name);
    const p = r && settings.projects.find((x) => x.id === r.projectId);
    return { name, color: (cats[name] && cats[name].color) || (p && p.color) || null };
  });
  return {
    settings,
    n: normalizeNotify(settings.notify),
    d: deviceNotifyOf(device, settings),
    cals,
    birthdaysShown: shownCals.some((c) => c.birthdays),
    routinesOn: anyRoutines(settings),
    categories,
  };
}

/** The Meldingen pages' parts, in the app's order (Kalender, Taken, Routines, Tijd; Wim, 2026-12-18). */
const NOTIFY_PARTS = ['events', 'tasks', 'routines', 'timer'];
const NOTIFY_TITLES = { events: 'notifySet.eventsSwitch', tasks: 'notifySet.tasks', routines: 'main.routines', timer: 'notifySet.longRunningTitle' };
/** The switch that turns a whole part on or off on this device. */
const NOTIFY_MAIN = { events: 'events', tasks: 'tasks', routines: 'routines', timer: 'longRunning' };

/** The line under a part's row on Meldingen: its state on this device, or Uit. */
function notifySummary(t, part, { n, d, cals, categories }) {
  if (!d[NOTIFY_MAIN[part]]) return t('notifySet.off');
  if (part === 'events') return cals.length ? t('notifySet.calsOn', { n: countOn(d, 'cal', cals.map((c) => c.id)), m: cals.length }) : t('notifySet.on');
  if (part === 'tasks') {
    if (d.taskPlanning && d.taskDeadline) return t('notifySet.planningDeadline');
    if (d.taskPlanning || d.taskDeadline) return t(d.taskPlanning ? 'notifySet.atPlanning' : 'notifySet.atDeadline');
    return t('notifySet.off');
  }
  if (part === 'routines') {
    const off = categories.filter((c) => !listOn(d, 'cat', c.name)).map((c) => c.name || t('routines.noCategory'));
    return off.length ? t('notifySet.catsOff', { names: off.join(', ') }) : t('notifySet.on');
  }
  return t('notifySet.afterHours', { n: n.longRunningHours || 8 });
}

/**
 * Settings › Meldingen (Wim, 2026-12-18): one row per part, each opening its own page. Which
 * notifications come is set per device (lib/deviceNotify.js); when they come is synced. Android:
 * NotifySection in SettingsScreen.kt.
 */
function Notifications() {
  const t = useT();
  const platform = useStore((s) => s.platform);
  const data = useNotifyData();
  const openSub = useContext(OpenSub);
  const [perm, setPerm] = useState(null);
  useEffect(() => {
    platform.notifyPermission().then(setPerm);
  }, [platform]);
  const parts = NOTIFY_PARTS.filter((x) => x !== 'routines' || data.routinesOn);
  return (
    <Section id="s-notify" title={t('notifySet.title')}>
      {platform.kind === 'web' && perm !== 'granted' && (
        <div className="sub">
          <p className="small" style={{ margin: 0 }}>{perm === 'denied' ? t('notifySet.denied') : perm === 'unsupported' ? t('notifySet.unsupported') : t('notifySet.webOnly')}</p>
          {perm === 'default' && (
            <div>
              <button type="button" className="btn small primary" onClick={() => platform.requestNotifyPermission().then(setPerm)}>
                {t('notifySet.allow')}
              </button>
            </div>
          )}
        </div>
      )}
      <div className="list">
        {parts.map((part) => (
          <PartRow key={part} id={`notify-${part}`} title={t(NOTIFY_TITLES[part])} sub={notifySummary(t, part, data)} onOpen={(from) => openSub({ kind: 'notify', part, title: t(NOTIFY_TITLES[part]) }, from)} />
        ))}
      </div>
    </Section>
  );
}

/** The mark beside a switch that holds for this device only: a computer on the PC and the website. */
function DeviceMark() {
  const t = useT();
  return (
    <span className="device-mark" title={t('timer.thisDevice')}>
      <Desktop20Regular aria-hidden="true" />
      <span className="sr-only">{t('timer.thisDevice')}</span>
    </span>
  );
}

/** A switch for this device: its name (with an optional lead), the device mark and the switch. */
function DeviceToggle({ label, lead, checked, onChange, disabled, main, indent }) {
  return (
    <label className={`setting-row device-row${main ? ' main-switch' : ''}${indent ? ' indent' : ''}`}>
      {lead}
      <span className="setting-row-text">
        <span className="ellipsis">{label}</span>
      </span>
      <DeviceMark />
      <input type="checkbox" role="switch" className="switch" checked={checked} disabled={disabled} onChange={(e) => onChange(e.target.checked)} />
    </label>
  );
}

/**
 * One part of Meldingen, its own page (Wim, 2026-12-18): 1 the part's switch for this device, 2
 * Herinneringen (synced: when they come), 3 the kinds and 4 the list, both for this device.
 */
function NotifyPage({ part }) {
  const t = useT();
  const platform = useStore((s) => s.platform);
  const { settings, n, d, cals, birthdaysShown, categories } = useNotifyData();
  const { updateSettings, scheduleNotifications, setDeviceNotify } = useStore.getState();
  const set = (patch) => {
    updateSettings((s) => ({ ...s, notify: { ...normalizeNotify(s.notify), ...patch } }));
    scheduleNotifications();
  };
  const setD = (patch) => setDeviceNotify((x) => ({ ...x, ...patch }));
  const setList = (kind, id, on) => setDeviceNotify((x) => withListOn(x, kind, id, on));
  const daysLabel = (x) => (x === 0 ? t('notifySet.onTheDay') : x === 7 ? t('notifySet.weekBefore') : t(x === 1 ? 'notifySet.dayBefore' : 'notifySet.daysBefore', { n: x }));
  const leadLabel = (m) => (m === 0 ? t('notifySet.atTime') : m === 60 ? t('notifySet.hour') : m === 1440 ? t('notifySet.day') : t('settings.minutes', { n: m }));
  const sq = (color) => <span className="sq" style={{ '--c': color || 'var(--text-2)' }} aria-hidden="true" />;
  const main = NOTIFY_MAIN[part];
  const on = d[main];
  return (
    <Section id={`s-notify-${part}`} title={t(NOTIFY_TITLES[part])}>
      <DeviceToggle main label={t(NOTIFY_TITLES[part])} checked={on} onChange={(v) => setD({ [main]: v })} />
      {on && part === 'events' && (
        <>
          <h3 className="section-title">{t('notifySet.reminders')}</h3>
          <div>
            <button type="button" className="btn small subtle" onClick={() => platform.openExternal(GOOGLE_REMINDERS)}>
              <Open16Regular /> {t('notifySet.googleLink')}
            </button>
          </div>
          {birthdaysShown && d.birthdays && (
            <div className="stack" style={{ gap: 6 }}>
              {n.birthdayAlerts.map((a, i) => {
                const edit = (patch) => set({ birthdayAlerts: n.birthdayAlerts.map((x, j) => (j === i ? { ...x, ...patch } : x)) });
                return (
                  <div key={i} className="row wrap extra-row">
                    <Select label={t('notifySet.birthdayWhen')} value={String(a.days)} onChange={(v) => edit({ days: Number(v) })} options={BIRTHDAY_DAYS.map((x) => [String(x), daysLabel(x)])} />
                    <span>{t('notifySet.at')}</span>
                    <TimeInput className="input time-beside" aria-label={t('notifySet.birthdayTime')} value={a.time} onChange={(v) => v && edit({ time: v })} />
                    {n.birthdayAlerts.length > 1 && (
                      <IconButton label={t('notifySet.birthdayRemove')} onClick={() => set({ birthdayAlerts: n.birthdayAlerts.filter((_, j) => j !== i) })}>
                        <Delete16Regular />
                      </IconButton>
                    )}
                  </div>
                );
              })}
              {n.birthdayAlerts.length < BIRTHDAY_MAX && (
                <button type="button" className="btn small" style={{ alignSelf: 'flex-start' }} onClick={() => set({ birthdayAlerts: [...n.birthdayAlerts, nextBirthdayAlert(n.birthdayAlerts)] })}>
                  <Add16Regular /> {t('notifySet.birthdayAdd')}
                </button>
              )}
            </div>
          )}
          {birthdaysShown && <DeviceToggle label={t('notifySet.birthdays')} checked={d.birthdays} onChange={(v) => setD({ birthdays: v })} />}
          {cals.length > 0 && (
            <>
              <h3 className="section-title">{t('settings.calendars')}</h3>
              {cals.map((c) => (
                <DeviceToggle key={c.id} lead={sq(settings.cal?.[c.id]?.color || c.color)} label={c.name} checked={listOn(d, 'cal', c.id)} onChange={(v) => setList('cal', c.id, v)} />
              ))}
            </>
          )}
        </>
      )}
      {on && part === 'tasks' && (
        <>
          <h3 className="section-title">{t('notifySet.reminders')}</h3>
          <div className="grid2">
            <Field label={t('notifySet.lead')}>
              <Select value={String(n.lead)} onChange={(v) => set({ lead: Number(v) })} options={LEADS.map((m) => [String(m), leadLabel(m)])} />
            </Field>
            <Field label={t('notifySet.allDay')}>
              <TimeInput value={n.allDayTime} onChange={(v) => v && set({ allDayTime: v })} />
            </Field>
          </div>
          <DeviceToggle label={t('notifySet.atPlanning')} checked={d.taskPlanning} onChange={(v) => setD({ taskPlanning: v })} />
          <DeviceToggle label={t('notifySet.atDeadline')} checked={d.taskDeadline} onChange={(v) => setD({ taskDeadline: v })} />
          {settings.projects.length > 0 && (
            <>
              <h3 className="section-title">{t('notifySet.projectsSources')}</h3>
              {settings.projects.map((p) => {
                const pOn = listOn(d, 'project', p.id);
                return (
                  <Fragment key={p.id}>
                    <DeviceToggle lead={sq(p.color)} label={p.name} checked={pOn} onChange={(v) => setList('project', p.id, v)} />
                    {(p.sources || []).map((src) => {
                      const key = taskSourceKey(src);
                      return <DeviceToggle key={key} indent lead={sq(sourceColor(src) || p.color)} label={src.title || t(`service.${src.type}`)} checked={pOn && listOn(d, 'source', key)} disabled={!pOn} onChange={(v) => setList('source', key, v)} />;
                    })}
                  </Fragment>
                );
              })}
            </>
          )}
        </>
      )}
      {on && part === 'routines' && (
        <>
          <DeviceToggle label={t('notifySet.lowSupply')} checked={d.routineSupply} onChange={(v) => setD({ routineSupply: v })} />
          {categories.length > 0 && (
            <>
              <h3 className="section-title">{t('routines.categories')}</h3>
              {categories.map((c) => (
                <DeviceToggle key={c.name} lead={sq(c.color)} label={c.name || t('routines.noCategory')} checked={listOn(d, 'cat', c.name)} onChange={(v) => setList('cat', c.name, v)} />
              ))}
            </>
          )}
        </>
      )}
      {on && part === 'timer' && (
        <>
          <h3 className="section-title">{t('notifySet.reminders')}</h3>
          <div className="grid2">
            <Field label={t('notifySet.after')}>
              <Select value={String(n.longRunningHours || 8)} onChange={(v) => set({ longRunningHours: Number(v) })} options={LONG_RUNNING.filter((h) => h > 0).map((h) => [String(h), t('notifySet.hours', { n: h })])} />
            </Field>
          </div>
        </>
      )}
    </Section>
  );
}

/**
 * A Google account's own page (Settings › Accounts › the account): Google Tasks (advanced), the
 * real times of its Google Tasks tasks (lib/gtasktimes.js), with an information block (Wim,
 * 2026-12-06: allowed here), then the connection, or the steps and the form to make it. Every
 * Google account connects its own.
 */
function GoogleAccountPage({ acct }) {
  const t = useT();
  const googleAccounts = useStore((s) => s.accounts.list.google) || [];
  const primary = useStore((s) => (s.calendars.find((c) => c.primary && (c.acct || 'main') === 'main') || {}).id);
  const state = useStore((s) => s.gtaskTimes);
  const platform = useStore((s) => s.platform);
  const { loadGtaskTimes, gtaskTimesChanged, gtaskTimesApi, gtasksLists, gtasksSources, ask, toast, deleteServerData } = useStore.getState();
  const account = googleAccounts.find((a) => a.acct === acct);
  const email = (account && (account.name || (account.main ? primary : ''))) || '';
  const mine = accountTimes(state, email, account && account.main ? googleAccounts.map((a) => a.name).filter(Boolean) : null);
  const [token, setToken] = useState('');
  const [typed, setTyped] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  useEffect(() => {
    loadGtaskTimes(true);
  }, [loadGtaskTimes]);
  if (!account) return null;
  const address = email || typed.trim();
  const disconnect = async () => {
    const ok = await ask({ title: t('gtt.disconnectTitle'), body: t('gtt.disconnectBody'), options: [{ value: true, label: t('account.disconnect'), danger: true }], cancel: true });
    if (!ok) return;
    setBusy(true);
    try {
      await gtaskTimesApi().disconnect(mine.email);
      await gtaskTimesChanged();
    } catch (e) {
      toast(t(errorKey(e)), 'error');
    } finally {
      setBusy(false);
    }
  };
  const submit = async (e) => {
    e.preventDefault();
    setBusy(true);
    setError(null);
    try {
      // The server checks the sign-in against this account's own task lists.
      const own = await gtasksLists(account.main ? 'main' : acct)
        .then((lists) => lists.map((l) => l.id))
        .catch(() => null);
      const lists = own || gtasksSources().filter((x) => googleAcctOf(x) === (account.main ? 'main' : acct)).map((x) => x.id);
      const r = await gtaskTimesApi().connect(address, token, lists);
      setToken('');
      toast(t('gtt.connected', { tasks: r.tasks, timed: r.timed }));
      await gtaskTimesChanged();
    } catch (err) {
      setError(err);
    } finally {
      setBusy(false);
    }
  };
  const forget = async () => {
    // What waits goes to its own service first; what can't be sent is lost with the sign-out.
    const lost = await useStore.getState().unsentChanges();
    const unsent = lost === 1 ? t('account.unsent1') : lost ? t('account.unsent', { n: lost }) : '';
    const ok = await ask({ title: t('forget.title'), body: unsent ? `${unsent} ${t('forget.body')}` : t('forget.body'), options: [{ value: true, label: t('common.delete'), danger: true }], cancel: true });
    if (!ok) return;
    setBusy(true);
    await deleteServerData();
    setBusy(false);
  };
  const problem = error || mine.error || (mine.expired ? { status: 410 } : null);
  return (
    <Section id="s-gacct" title={t('gtt.title')}>
      <h3 className="section-title">{t('gtt.title')}</h3>
      <div className="info-block small stack" style={{ gap: 6 }}>
        <p style={{ margin: 0 }}>{t('gtt.intro')}</p>
        <p style={{ margin: 0 }}>{t('gtt.warning')}</p>
      </div>
      {problem && (
        <p className="error-line" role="alert" style={{ margin: 0 }}>
          {t(errorKey(problem))}
          {problem.google ? ` (${problem.google})` : ''}
        </p>
      )}
      {mine.connected ? (
        <div className="list">
          <div className="list-row">
            <span className="grow ellipsis">
              <strong>{t('gtt.on')}</strong>
              <br />
              <span className="muted small">{t('gtt.summary', mine.counts)}</span>
            </span>
            <button type="button" className="btn small" disabled={busy} onClick={disconnect}>
              {t('account.disconnect')}
            </button>
          </div>
        </div>
      ) : (
        <>
          <ol className="small" style={{ margin: 0, paddingLeft: 20 }}>
            <li>
              {t('gtt.step1')}{' '}
              <button type="button" className="btn small subtle" onClick={() => platform.openExternal(EMBEDDED_SETUP)}>
                <Open16Regular /> accounts.google.com/EmbeddedSetup
              </button>
            </li>
            <li>{t('gtt.step2')}</li>
            <li>{t('gtt.step3')}</li>
          </ol>
          <PanelForm id="gtt-form" onSubmit={submit}>
            {!email && (
              <Field label={t('gtt.email')}>
                <input className="input" type="email" autoComplete="off" value={typed} onChange={(e) => setTyped(e.target.value)} />
              </Field>
            )}
            <Field label={t('gtt.token')} hint={t('gtt.tokenHint')}>
              <input className="input" type="password" autoComplete="off" spellCheck={false} value={token} onChange={(e) => setToken(e.target.value)} />
            </Field>
          </PanelForm>
          <div>
            <button type="submit" form="gtt-form" className="btn primary" disabled={!address || !token.trim() || busy} aria-busy={busy}>
              {busy ? t('settings.signingIn') : t('account.connect')}
            </button>
          </div>
        </>
      )}
      {account.main && (
        <div className="list">
          <div className="list-row">
            <span className="grow">{t('forget.row')}</span>
            <button type="button" className="btn small danger" disabled={busy} onClick={forget}>
              {t('common.delete')}
            </button>
          </div>
        </div>
      )}
    </Section>
  );
}

function CalendarSync() {
  const t = useT();
  const locale = useLocale();
  const raw = useStore((s) => s.settings.calsync);
  // The Planner server copies with the main Google account only.
  const calendars = useStore((s) => s.calendars).filter((c) => (c.acct || 'main') === 'main');
  const google = useStore((s) => s.accounts.google.connected);
  const { setCalsync, calsyncApi, runCalsync, ask, toast, googleSearch } = useStore.getState();
  const c = normalizeCalsync(raw);
  const [status, setStatus] = useState(null);
  const [open, setOpen] = useState(null);
  const [busy, setBusy] = useState(false);
  const changed = useRef(false);

  const loadStatus = () =>
    calsyncApi()
      .status()
      .then(setStatus, () => setStatus({ error: true }));
  useEffect(() => {
    if (google)
      useStore
        .getState()
        .calsyncApi()
        .status()
        .then(setStatus, () => setStatus({ error: true }));
    return () => {
      // Leaving the section after a change: the server copies with the saved settings.
      if (changed.current && useStore.getState().calsync().frequency > 0) useStore.getState().runCalsync();
    };
  }, [google]);
  if (!google) return null;

  const edit = async (fn) => {
    changed.current = true;
    await setCalsync(fn);
  };
  const setJob = (j, patch) => edit((x) => ({ ...x, jobs: x.jobs.map((J, i) => (i === j ? { ...J, ...patch } : J)) }));
  const setSource = (j, id, patch) => edit((x) => ({ ...x, jobs: x.jobs.map((J, i) => (i === j ? { ...J, SOURCES: J.SOURCES.map((s) => (s.id === id ? { ...s, ...patch } : s)) } : J)) }));
  const calName = (id) => (calendars.find((x) => x.id === id) || {}).name || id;
  const writable = calendars.filter((x) => x.writable);

  const chooseDestination = async (j, calId) => {
    const job = c.jobs[j];
    const tag = await tagForDestination(job, calId, (id) => googleSearch(id, 'Sync-'), (useStore.getState().accounts.list?.google || []).map((a) => a.name).filter(Boolean));
    await setJob(j, { DESTINATION_CALENDAR_ID: calId, SYNC_TAG: tag, SOURCES: job.SOURCES.filter((s) => s.id !== calId) });
  };
  const removeJob = async (j) => {
    const job = c.jobs[j];
    const ok = await ask({ title: t('calsync.removeTitle'), body: t('calsync.removeBody', { name: job.DESTINATION_CALENDAR_ID ? calName(job.DESTINATION_CALENDAR_ID) : t('calsync.thisCalendar') }), options: [{ value: true, label: t('common.delete'), danger: true }], cancel: true });
    if (!ok) return;
    setOpen(null);
    await edit((x) => ({ ...x, jobs: x.jobs.filter((_, i) => i !== j) }));
  };
  const clearCopies = async (j) => {
    const job = c.jobs[j];
    const ok = await ask({ title: t('calsync.clearTitle'), body: t('calsync.clearBody', { name: calName(job.DESTINATION_CALENDAR_ID) }), options: [{ value: true, label: t('calsync.clear'), danger: true }], cancel: true });
    if (!ok) return;
    setBusy(true);
    try {
      const r = await calsyncApi().clear(job.DESTINATION_CALENDAR_ID);
      toast(t('calsync.cleared', { n: r.deleted }) + (r.more ? ` ${t('calsync.incomplete')}` : ''));
      useStore.getState().loadEvents({ quiet: true });
    } catch (e) {
      toast(t('calsync.runFailed', { error: e.message || String(e) }), 'error');
    } finally {
      setBusy(false);
    }
  };
  const runNow = async () => {
    setBusy(true);
    changed.current = false;
    await runCalsync();
    setBusy(false);
    loadStatus();
    useStore.getState().loadEvents({ quiet: true });
  };
  const reenable = async () => {
    try {
      await calsyncApi().enable();
      loadStatus();
    } catch (e) {
      toast(t('calsync.tokenFailed', { error: e.message || String(e) }), 'error');
    }
  };
  const freqLabel = (f) => t(`calsync.freq${f}`);
  const reauth = needsReauth(status) || (status && c.frequency > 0 && status.enabled === false);

  return (
    <Section id="s-calsync" title={t('calsync.title')}>
      <p className="muted small" style={{ margin: 0 }}>{t('calsync.intro')}</p>
      <div className="grid2">
        <Field label={t('calsync.frequency')}>
          <Select value={String(c.frequency)} onChange={(v) => edit((x) => ({ ...x, frequency: Number(v) }))} options={FREQUENCIES.map((f) => [String(f), freqLabel(f)])} />
        </Field>
      </div>
      {status && status.lastRun && <p className="muted small" style={{ margin: 0 }}>{t('calsync.last', { time: `${fmtDate(new Date(status.lastRun), locale)} ${fmtTime(new Date(status.lastRun))}` })}</p>}
      {reauth && (
        <div className="sub">
          <p className="small" style={{ margin: 0 }}>{t('calsync.reauthBody')}</p>
          <div>
            <button type="button" className="btn small primary" onClick={reenable}>
              {t('calsync.reauth')}
            </button>
          </div>
        </div>
      )}
      <div className="list">
        {c.jobs.map((J, j) => {
          const dest = J.DESTINATION_CALENDAR_ID;
          const others = calendars.filter((x) => x.id !== dest && !x.birthdays);
          return (
            <div key={J.SYNC_TAG + j}>
              <div className="list-row">
                <span className="grow">
                  {dest ? calName(dest) : t('calsync.noDestination')}
                  <br />
                  <span className="muted small">{t(J.SOURCES.length === 1 ? 'calsync.summary1' : 'calsync.summary', { n: J.SOURCES.length, days: J.SYNC_DAYS })}</span>
                </span>
                <button type="button" className="btn small" aria-expanded={open === j} onClick={() => setOpen(open === j ? null : j)}>
                  {open === j ? t('common.close') : t('settings.edit')}
                </button>
              </div>
              {open === j && (
                <div className="sub" style={{ margin: '0 10px 10px' }}>
                  <div className="grid2">
                    <Field label={t('calsync.destination')} place={<PlaceIcon place="google" />}>
                      <Select value={dest} onChange={(v) => chooseDestination(j, v)} options={[['', t('calsync.chooseCalendar')], ...writable.map((x) => [x.id, x.name])]} />
                    </Field>
                    <Field label={t('calsync.days')}>
                      <input className="input" type="number" min="1" max="365" inputMode="numeric" defaultValue={J.SYNC_DAYS} onBlur={(e) => setJob(j, { SYNC_DAYS: Number(e.target.value) || 90 })} />
                    </Field>
                  </div>
                  <fieldset className="stack" style={{ border: 0, padding: 0, margin: 0, gap: 6 }}>
                    <legend className="section-title">{t('calsync.sources')}</legend>
                    {others.map((x) => {
                      const s = J.SOURCES.find((y) => y.id === x.id);
                      return (
                        <div key={x.id}>
                          <Check label={x.name} checked={!!s} onChange={(on) => setJob(j, { SOURCES: on ? [...J.SOURCES, newSource(x.id)] : J.SOURCES.filter((y) => y.id !== x.id) })} />
                          {s && <SyncSource s={s} onChange={(patch) => setSource(j, s.id, patch)} />}
                        </div>
                      );
                    })}
                  </fieldset>
                  <div className="row wrap">
                    <button type="button" className="btn small danger" onClick={() => removeJob(j)}>
                      {t('calsync.remove')}
                    </button>
                    <span className="grow" />
                    <button type="button" className="btn small" disabled={!dest || busy} onClick={() => clearCopies(j)}>
                      {t('calsync.clear')}
                    </button>
                  </div>
                </div>
              )}
            </div>
          );
        })}
      </div>
      <div className="row wrap">
        <button
          type="button"
          className="btn small"
          onClick={async () => {
            await edit((x) => ({ ...x, jobs: [...x.jobs, newJob()] }));
            setOpen(c.jobs.length);
          }}
        >
          {t('calsync.add')}
        </button>
        <span className="grow" />
        <button type="button" className="btn small primary" disabled={busy || !c.jobs.some((J) => J.DESTINATION_CALENDAR_ID && J.SOURCES.length)} onClick={runNow}>
          {t('calsync.runNow')}
        </button>
      </div>
    </Section>
  );
}

function SyncSource({ s, onChange }) {
  const t = useT();
  const priv = s.syncMode === 'private';
  const custom = s.syncMode === 'custom';
  const num = (v, max) => Math.min(max, Math.max(0, parseInt(v, 10) || 0));
  const buffer = (label, h, m) => (
    <div className="field">
      <span>{label}</span>
      <div className="row">
        <input className="input" type="number" min="0" max="24" inputMode="numeric" style={{ width: 72 }} value={s[h]} aria-label={t('calsync.bufferHours', { label })} onChange={(e) => onChange({ [h]: num(e.target.value, 24) })} />
        <span>{t('calsync.h')}</span>
        <input className="input" type="number" min="0" max="59" inputMode="numeric" style={{ width: 72 }} value={s[m]} aria-label={t('calsync.bufferMinutes', { label })} onChange={(e) => onChange({ [m]: num(e.target.value, 59) })} />
        <span>{t('calsync.min')}</span>
      </div>
    </div>
  );
  return (
    <div className="sub" style={{ marginLeft: 24, background: 'var(--surface)' }}>
      <div className="field">
        <span>{t('calsync.mode')}</span>
        <div>
          <Segmented label={t('calsync.mode')} value={s.syncMode} onChange={(v) => onChange({ syncMode: v })} options={[['full', t('calsync.full')], ['private', t('calsync.private')], ['custom', t('calsync.custom')]]} />
        </div>
        {priv && <span className="muted small">{t('calsync.privateNote')}</span>}
      </div>
      <Toggle label={t('calsync.skipFree')} checked={s.skipFreeEvents} onChange={(v) => onChange({ skipFreeEvents: v })} />
      <div className="grid2">
        {!priv && (
          <Field label={t('calsync.color')}>
            <Select value={s.color} onChange={(v) => onChange({ color: v })} options={[['', t('calsync.colorCalendar')], ...EVENT_COLORS.map((c) => [c, t(`calsync.color${c}`)])]} />
          </Field>
        )}
        <Field label={t('calsync.transparency')}>
          <Select value={s.transparencyOverride} onChange={(v) => onChange({ transparencyOverride: v })} options={[['', t('calsync.asSource')], ['busy', t('calsync.alwaysBusy')], ['free', t('calsync.alwaysFree')]]} />
        </Field>
        {!priv && (
          <Field label={t('calsync.visibility')}>
            <Select value={s.visibilityOverride} onChange={(v) => onChange({ visibilityOverride: v })} options={[['', t('calsync.visDefault')], ['source', t('calsync.asSource')], ['private', t('calsync.alwaysPrivate')], ['public', t('calsync.alwaysPublic')]]} />
          </Field>
        )}
      </div>
      {custom && (
        <>
          <div className="grid2">
            <Field label={t('calsync.titleMode')}>
              <Select value={s.titleMode} onChange={(v) => onChange({ titleMode: v })} options={[['keep', t('calsync.keep')], ['prefix', t('calsync.prefix')], ['replace', t('calsync.replace')]]} />
            </Field>
            {s.titleMode !== 'keep' && (
              <Field label={s.titleMode === 'prefix' ? t('calsync.prefixText') : t('calsync.fixedTitle')}>
                <input className="input" defaultValue={s.titleContent} onBlur={(e) => onChange({ titleContent: e.target.value })} />
              </Field>
            )}
          </div>
          <Toggle label={t('calsync.stripDescription')} checked={s.stripDescription} onChange={(v) => onChange({ stripDescription: v })} />
          <Toggle label={t('calsync.stripLocation')} checked={s.stripLocation} onChange={(v) => onChange({ stripLocation: v })} />
          <Toggle label={t('calsync.stripAttachments')} checked={s.stripAttachments} onChange={(v) => onChange({ stripAttachments: v })} />
        </>
      )}
      <div className="grid2">
        {buffer(t('calsync.before'), 'bufferBeforeH', 'bufferBeforeM')}
        {buffer(t('calsync.after'), 'bufferAfterH', 'bufferAfterM')}
      </div>
    </div>
  );
}

function WindowsStart() {
  const t = useT();
  const platform = useStore((s) => s.platform);
  const [on, setOn] = useState(null);
  const [onTop, setOnTop] = useState(null);
  useEffect(() => {
    if (platform.kind === 'windows') {
      platform.getAutostart().then(setOn);
      platform.getAlwaysOnTop().then(setOnTop);
    }
  }, [platform]);
  if (platform.kind !== 'windows' || on === null) return null;
  return (
    // Its own page, as in 1.53.3: not under Accounts (Wim, 2026-12-16).
    <Section id="s-windows" title={t('settings.windows')}>
      <Toggle
        label={t('settings.autostart')}
        checked={on}
        onChange={(v) => {
          platform.setAutostart(v);
          setOn(v);
        }}
      />
      {onTop !== null && (
        <Toggle
          label={t('settings.alwaysOnTop')}
          checked={onTop}
          onChange={(v) => {
            platform.setAlwaysOnTop(v);
            setOnTop(v);
          }}
        />
      )}
    </Section>
  );
}

/** Planner in Claude: the MCP server's address and how to add it to Claude (docs/mcp.md). */
function ClaudeConnector() {
  const t = useT();
  const copy = async () => {
    let ok;
    try {
      await navigator.clipboard.writeText(MCP_URL);
      ok = true;
    } catch {
      ok = copyText(MCP_URL);
    }
    useStore.getState().toast(t(ok ? 'claude.copied' : 'claude.copyFailed'), ok ? undefined : 'error');
  };
  return (
    <Section id="s-claude" title={t('claude.title')}>
      <p className="muted small" style={{ margin: 0 }}>{t('claude.body')}</p>
      <Field label={t('claude.address')}>
        <div className="row">
          <input className="input grow" readOnly spellCheck={false} value={MCP_URL} onFocus={(e) => e.target.select()} />
          <button type="button" className="btn small" onClick={copy}>
            {t('claude.copy')}
          </button>
        </div>
      </Field>
      <ol className="small" style={{ margin: 0, paddingLeft: 20 }}>
        <li>{t('claude.step1')}</li>
        <li>{t('claude.step2')}</li>
        <li>{t('claude.step3')}</li>
      </ol>
    </Section>
  );
}

function Backup() {
  const t = useT();
  const { ask, updateSettings, toast, loadTasks, loadEvents, loadTime, loadRecent, loadRoutines } = useStore.getState();
  const file = useRef(null);
  const doExport = () => {
    const blob = new Blob([exportSettings(useStore.getState().settings)], { type: 'application/json' });
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob);
    a.download = `${t('backup.fileName')}-${new Date().toISOString().slice(0, 10)}.json`;
    a.click();
    setTimeout(() => URL.revokeObjectURL(a.href), 1000);
  };
  const doImport = async (e) => {
    const f = e.target.files && e.target.files[0];
    e.target.value = '';
    if (!f) return;
    let data;
    try {
      data = importSettings(await f.text());
    } catch {
      toast(t('backup.bad'), 'error');
      return;
    }
    if (strandsTimer(() => data.projects)) return;
    const ok = await ask({ title: t('backup.confirmTitle'), body: t('backup.confirmBody'), options: [{ value: true, label: t('backup.import'), primary: true }], cancel: true });
    if (!ok) return;
    updateSettings(() => data);
    loadTasks();
    loadEvents({ quiet: true, fresh: true });
    loadTime({ fresh: true });
    loadRecent();
    loadRoutines();
    toast(t('backup.done'));
  };
  return (
    // Its own page, as in 1.53.3: not under Accounts (Wim, 2026-12-16).
    <Section id="s-backup" title={t('backup.title')}>
      <div className="row wrap">
        <button type="button" className="btn small" onClick={doExport}>
          {t('backup.export')}
        </button>
        <button type="button" className="btn small" onClick={() => file.current.click()}>
          {t('backup.import')}
        </button>
        <input ref={file} type="file" accept="application/json,.json" className="sr-only" tabIndex={-1} aria-hidden="true" onChange={doImport} />
      </div>
    </Section>
  );
}
