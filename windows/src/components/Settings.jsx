// Instellingen: accounts, calendars, projects (task sources and time tracking), display,
// notifications, calendar sync (desktop and web), Windows start-up and the JSON backup.
// Everything except accounts and "Start bij aanmelden" is in the synced settings document.
import { useEffect, useRef, useState } from 'react';
import { ArrowDown16Regular, ArrowSwap16Regular, ArrowUp16Regular, CalendarClock16Regular, ChevronRight16Regular, Delete16Regular, LockClosed16Regular, Open16Regular } from '@fluentui/react-icons';
import { busyOnly, calendarAddress, groupCalendars } from '../lib/calendars.js';
import { useStore } from '../store/useStore.js';
import { ROUNDING, VIEWS, exportSettings, importSettings, sourceFields } from '../lib/settings.js';
import { DATE_FORMATS } from '../lib/format.js';
import { LANGUAGE_CHOICES, LANGUAGE_NAMES } from '../lib/language.js';
import { LEADS, LONG_RUNNING, normalizeNotify } from '../lib/notify.js';
import { EVENT_COLORS, FREQUENCIES, needsReauth, newJob, newSource, normalizeCalsync, tagForDestination } from '../lib/calsync.js';
import { detectTimeConfig, timeFieldOptions, withStatus } from '../lib/timeTracking.js';
import { MAX_EXTRA_PROPS, extraPropChoices } from '../lib/extraFields.js';
import { dateProps } from '../lib/notion.js';
import { TOGGL_SCOPES } from '../lib/toggl.js';
import { isScopeError } from '../lib/google.js';
import { ColorPicker, Field, IconButton, PanelActions, PlaceIcon, Segmented, SidePanel, fmtDate, fmtTime, useLocale, useMedia, useT } from './ui.jsx';

const GOOGLE_REMINDERS = 'https://calendar.google.com/calendar/r/settings';

/** Instellingen in the same side panel as everything else (panel type "settings"). */
export function Settings({ onClose }) {
  const t = useT();
  const phone = useMedia('(max-width: 599px)');
  const syncStatus = useStore((s) => s.syncStatus);
  return (
    <SidePanel title={t('settings.title')} onClose={onClose}>
      <div className="row muted small" aria-live="polite">
        <PlaceIcon place="planner" />
        {t(`syncStatus.${syncStatus}`)}
      </div>
      <Accounts />
      <Calendars />
      <Projects />
      <Display />
      <Notifications />
      {!phone && <CalendarSync />}
      <WindowsStart />
      <Backup />
    </SidePanel>
  );
}

function Section({ id, title, place, children }) {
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

function Select({ value, onChange, options, label, ...rest }) {
  return (
    <select className="input" value={value} onChange={(e) => onChange(e.target.value)} aria-label={label} {...rest}>
      {options.map(([v, l]) => (
        <option key={String(v)} value={v}>
          {l}
        </option>
      ))}
    </select>
  );
}

// ---------------- accounts ----------------
function Accounts() {
  const t = useT();
  const accounts = useStore((s) => s.accounts);
  const signingIn = useStore((s) => s.signingIn);
  const platform = useStore((s) => s.platform);
  const { signIn, signOut, cancelSignIn, ask } = useStore.getState();
  const disconnect = async (svc) => {
    const service = t(`service.${svc}`);
    const body = svc === 'google' ? t('account.disconnectBody') : t('account.disconnectBodyLinked', { service });
    const ok = await ask({ title: t('account.disconnectTitle', { service }), body, options: [{ value: true, label: t('account.disconnect'), danger: true }], cancel: true });
    if (ok) signOut(svc);
  };
  return (
    <Section id="s-accounts" title={t('settings.accounts')}>
      <div className="list">
        {['google', 'notion', 'clickup', ...(accounts.toggl?.connected ? ['toggl'] : [])].map((svc) => {
          const a = accounts[svc] || {};
          // Notion and ClickUp are kept per Google account (spec section 3), so Google comes first.
          const needsGoogle = svc !== 'google' && !accounts.google?.connected && !a.connected;
          const status = signingIn === svc ? t('settings.signingIn') : needsGoogle ? t('account.needsGoogle') : a.expired ? t('account.expired') : a.connected ? a.workspaceName || t('account.connected') : t('account.notConnected');
          return (
            <div key={svc} className="list-row">
              <PlaceIcon place={svc} />
              <span className="grow">
                <strong>{t(`service.${svc}`)}</strong>
                <br />
                <span className={`small ${a.expired ? 'text-danger' : 'muted'}`}>{status}</span>
              </span>
              {signingIn === svc && platform.kind === 'windows' ? (
                <button type="button" className="btn small" onClick={cancelSignIn}>
                  {t('common.cancel')}
                </button>
              ) : a.connected && !a.expired ? (
                <span className="row" style={{ gap: 4 }}>
                  {/* As Time Tracker: Notion's consent page again, to share more (or fewer) pages with Planner. */}
                  {svc === 'notion' && (
                    <button type="button" className="btn small" disabled={!!signingIn} onClick={() => signIn('notion')}>
                      {t('settings.choosePages')}
                    </button>
                  )}
                  <button type="button" className="btn small" onClick={() => disconnect(svc)}>
                    {t('account.disconnect')}
                  </button>
                </span>
              ) : (
                <button type="button" className="btn small primary" disabled={!!signingIn || needsGoogle} onClick={() => signIn(svc)}>
                  {a.expired ? t('account.reconnect') : t('account.connect')}
                </button>
              )}
            </div>
          );
        })}
      </div>
    </Section>
  );
}

// ---------------- calendars ----------------
export function CalendarList() {
  const t = useT();
  const calendars = useStore((s) => s.calendars);
  const calError = useStore((s) => s.calError);
  const calOn = useStore((s) => s.calOn);
  const calColor = useStore((s) => s.calColor);
  useStore((s) => s.settings.cal);
  const { updateSettings, loadEvents } = useStore.getState();
  const setCal = (id, patch) => {
    updateSettings((s) => ({ ...s, cal: { ...s.cal, [id]: { ...(s.cal[id] || {}), ...patch } } }));
    loadEvents({ quiet: true });
  };
  if (calError) return <p className="error-line">{t('settings.calError', { error: calError })}</p>;
  if (!calendars.length) return <p className="muted">{t('common.loading')}</p>;
  const { mine, other } = groupCalendars(calendars);
  const rows = (list) => (
    <div className="list">
      {list.map((c) => (
        <div key={c.id} className="list-row">
          <label className="check grow">
            <input type="checkbox" checked={calOn(c.id)} onChange={(e) => setCal(c.id, { on: e.target.checked })} />
            <span className="ellipsis">{c.name}</span>
          </label>
          <CalendarRole cal={c} />
          <ColorPicker value={calColor(c.id)} label={t('settings.calColor', { name: c.name })} onChange={(color) => setCal(c.id, { color })} />
        </div>
      ))}
    </div>
  );
  if (!other.length) return rows(mine);
  return (
    <>
      <h3 className="section-title">{t('settings.calsMine')}</h3>
      {rows(mine)}
      <h3 className="section-title">{t('settings.calsOther')}</h3>
      {rows(other)}
    </>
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

/** A calendar someone shared with you: their e-mail address, the calendar ID or its Google Calendar link. */
function AddSharedCalendar() {
  const t = useT();
  const addCalendar = useStore((s) => s.addCalendar);
  const [text, setText] = useState('');
  const [busy, setBusy] = useState(false);
  const address = calendarAddress(text);
  return (
    <Field label={t('settings.calAdd')} place={<PlaceIcon place="google" />}>
      <form
        className="row"
        onSubmit={async (e) => {
          e.preventDefault();
          if (!address || busy) return;
          setBusy(true);
          if (await addCalendar(address)) setText('');
          setBusy(false);
        }}
      >
        <input className="input" value={text} onChange={(e) => setText(e.target.value)} placeholder={t('settings.calAddPlaceholder')} aria-label={t('settings.calAdd')} inputMode="email" autoComplete="off" spellCheck={false} />
        <button type="submit" className="btn" disabled={!address || busy}>
          {t('settings.calAddButton')}
        </button>
      </form>
    </Field>
  );
}

export function SlotCalendarField() {
  const t = useT();
  const calendars = useStore((s) => s.calendars);
  const slotCal = useStore((s) => s.settings.slotCal);
  const updateSettings = useStore((s) => s.updateSettings);
  const writable = calendars.filter((c) => c.writable);
  return (
    <Field label={t('settings.slotCal')} place={<PlaceIcon place="google" />}>
      <Select
        value={slotCal || ''}
        onChange={(v) => {
          updateSettings((s) => ({ ...s, slotCal: v || null }));
          useStore.getState().loadEvents({ quiet: true });
        }}
        options={[['', t('settings.slotCalNone')], ...writable.map((c) => [c.id, c.name])]}
      />
    </Field>
  );
}

function Calendars() {
  const t = useT();
  const google = useStore((s) => s.accounts.google.connected);
  const loadCalendars = useStore((s) => s.loadCalendars);
  if (!google) return null;
  return (
    <Section id="s-cals" title={t('settings.calendars')}>
      <CalendarList />
      <AddSharedCalendar />
      <SlotCalendarField />
      <p className="muted small" style={{ margin: 0 }}>{t('settings.slotCalHelp')}</p>
      <div>
        <button type="button" className="btn small" onClick={loadCalendars}>
          {t('settings.reloadCalendars')}
        </button>
      </div>
    </Section>
  );
}

// ---------------- projects ----------------
const updateProject = (id, fn) => useStore.getState().updateSettings((s) => ({ ...s, projects: s.projects.map((p) => (p.id === id ? fn(structuredClone(p)) : p)) }));

function Projects() {
  const t = useT();
  const projects = useStore((s) => s.settings.projects);
  const { addProject, updateSettings, loadTasks } = useStore.getState();
  const [open, setOpen] = useState(null);
  const [name, setName] = useState('');
  const move = (i, d) =>
    updateSettings((s) => {
      const list = [...s.projects];
      const [p] = list.splice(i, 1);
      list.splice(i + d, 0, p);
      return { ...s, projects: list };
    });
  return (
    <Section id="s-projects" title={t('settings.projects')}>
      {projects.length > 0 && (
        <div className="list">
          {projects.map((p, i) => (
            <div key={p.id}>
              <div className="list-row">
                <span className="sq" style={{ '--c': p.color }} aria-hidden="true" />
                <span className="grow ellipsis">
                  {p.name}
                  <span className="muted small"> {t(p.sources.length === 1 ? 'settings.sourceCount1' : 'settings.sourceCount', { n: p.sources.length })}{p.time ? `, ${t('settings.timeOn')}` : p.toggl ? `, ${t('service.toggl')}` : ''}</span>
                </span>
                <IconButton label={t('settings.moveUp', { name: p.name })} disabled={i === 0} onClick={() => move(i, -1)}>
                  <ArrowUp16Regular />
                </IconButton>
                <IconButton label={t('settings.moveDown', { name: p.name })} disabled={i === projects.length - 1} onClick={() => move(i, 1)}>
                  <ArrowDown16Regular />
                </IconButton>
                <button type="button" className="btn small" aria-expanded={open === p.id} onClick={() => setOpen(open === p.id ? null : p.id)}>
                  {open === p.id ? t('common.close') : t('settings.edit')}
                </button>
              </div>
              {open === p.id && (
                <div style={{ padding: '0 10px 10px' }}>
                  <ProjectEditor project={p} onDeleted={() => setOpen(null)} />
                </div>
              )}
            </div>
          ))}
        </div>
      )}
      <form
        className="row"
        onSubmit={(e) => {
          e.preventDefault();
          if (!name.trim()) return;
          setOpen(addProject(name.trim()));
          setName('');
          loadTasks();
        }}
      >
        <input className="input" value={name} onChange={(e) => setName(e.target.value)} placeholder={t('settings.newProject')} aria-label={t('settings.newProject')} />
        <button type="submit" className="btn" disabled={!name.trim()}>
          {t('settings.addProject')}
        </button>
      </form>
    </Section>
  );
}

export function ProjectEditor({ project: p, onDeleted, compact = false }) {
  const t = useT();
  const accounts = useStore((s) => s.accounts);
  const { ask, updateSettings, loadTasks, loadTime } = useStore.getState();
  const [picker, setPicker] = useState(null);
  const remove = async () => {
    const ok = await ask({ title: t('settings.deleteProjectTitle', { name: p.name }), body: t('settings.deleteProjectBody'), options: [{ value: true, label: t('common.delete'), danger: true }], cancel: true });
    if (!ok) return;
    updateSettings((s) => ({ ...s, projects: s.projects.filter((x) => x.id !== p.id) }));
    loadTasks();
    if (onDeleted) onDeleted();
  };
  const addSource = (src) => {
    updateProject(p.id, (x) => ({ ...x, sources: [...x.sources, src] }));
    setPicker(null);
    loadTasks();
  };
  return (
    <div className="sub">
      <div className="grid2">
        <Field label={t('settings.projectName')}>
          <input className="input" defaultValue={p.name} onBlur={(e) => e.target.value.trim() && updateProject(p.id, (x) => ({ ...x, name: e.target.value.trim() }))} />
        </Field>
        <div className="field">
          <span>{t('settings.projectColor')}</span>
          <ColorPicker value={p.color} label={t('settings.projectColorOf', { name: p.name })} onChange={(color) => updateProject(p.id, (x) => ({ ...x, color }))} />
        </div>
      </div>
      {!compact && <Check label={t('settings.projectHidden')} checked={p.hidden} onChange={(v) => updateProject(p.id, (x) => ({ ...x, hidden: v }))} />}

      <h3>{t('settings.sources')}</h3>
      {p.sources.map((src, i) => (
        <SourceRow key={`${src.type}:${src.db || src.id}`} project={p} index={i} src={src} />
      ))}
      {!p.sources.length && <p className="muted small" style={{ margin: 0 }}>{t('settings.noSources')}</p>}
      <div className="row wrap">
        <button type="button" className="btn small" disabled={!accounts.notion.connected} onClick={() => setPicker('notion')}>
          {t('settings.addNotion')}
        </button>
        <button type="button" className="btn small" disabled={!accounts.clickup.connected} onClick={() => setPicker('clickup')}>
          {t('settings.addClickUp')}
        </button>
        <button type="button" className="btn small" disabled={!accounts.google.connected} onClick={() => setPicker('gtasks')}>
          {t('settings.addGoogleTasks')}
        </button>
      </div>
      {picker === 'notion' && <NotionPicker title={t('settings.addNotion')} onClose={() => setPicker(null)} onPick={(db) => addSource({ type: 'notion', db: db.id, title: db.title, planning: null, deadline: null })} />}
      {picker === 'gtasks' && <GoogleTasksPicker onClose={() => setPicker(null)} onPick={(list) => addSource({ type: 'gtasks', id: list.id, title: list.name })} />}
      {picker === 'clickup' && <ClickUpPicker onClose={() => setPicker(null)} onPick={(level, item) => addSource({ type: 'clickup', level, id: item.id, title: item.name, mine: true })} />}

      {!compact && (
        <>
          <TimeTracking project={p} onChanged={loadTime} />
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

function SourceRow({ project, index, src }) {
  const t = useT();
  const removeSource = () => {
    updateProject(project.id, (x) => ({ ...x, sources: x.sources.filter((_, i) => i !== index) }));
    useStore.getState().loadTasks();
  };
  return (
    <div className="card-s" style={{ padding: 10, gap: 8 }}>
      <div className="row">
        <PlaceIcon place={src.type} />
        <strong className="grow ellipsis">{src.title || t(`service.${src.type}`)}</strong>
        {src.type === 'clickup' && <span className="muted small">{t(`clickup.${src.level}`)}</span>}
        <IconButton label={t('settings.removeSource', { name: src.title })} onClick={removeSource}>
          <Delete16Regular />
        </IconButton>
      </div>
      {src.type === 'notion' ? <NotionFields project={project} index={index} src={src} /> : src.type === 'gtasks' ? <GoogleTasksFields /> : <ClickUpFields project={project} index={index} src={src} />}
    </div>
  );
}

function NotionFields({ project, index, src }) {
  const t = useT();
  const schemaFor = useStore((s) => s.schemaFor);
  const [props, setProps] = useState(null);
  useEffect(() => {
    let live = true;
    schemaFor(src.db).then(
      (schema) => {
        if (live) setProps(dateProps(schema));
      },
      () => {
        if (live) setProps([]);
      },
    );
    return () => {
      live = false;
    };
  }, [src.db, schemaFor]);
  if (!props) return <p className="muted small" style={{ margin: 0 }}>{t('common.loading')}</p>;
  const guess = sourceFields({}, props);
  const set = (key, v) => {
    updateProject(project.id, (x) => ({ ...x, sources: x.sources.map((s, i) => (i === index ? { ...s, [key]: v || null } : s)) }));
    useStore.getState().loadTasks();
  };
  const opts = (auto) => [['', auto ? t('settings.auto', { name: auto }) : t('settings.none')], ...props.map((n) => [n, n])];
  return (
    <div className="grid2">
      <Field label={t('settings.planningProp')}>
        <Select value={src.planning || ''} onChange={(v) => set('planning', v)} options={opts(guess.planning)} />
      </Field>
      <Field label={t('settings.deadlineProp')}>
        <Select value={src.deadline || ''} onChange={(v) => set('deadline', v)} options={opts(guess.deadline)} />
      </Field>
    </div>
  );
}

function ClickUpFields({ project, index, src }) {
  const t = useT();
  return (
    <>
      <div className="row wrap small muted">
        <span className="row">
          {t('task.planning')} <PlaceIcon place="planner" />
        </span>
        <span className="row">
          {t('task.deadline')} <PlaceIcon place="clickup" />
        </span>
      </div>
      <Check
        label={t('settings.mine')}
        checked={src.mine}
        onChange={(v) => {
          updateProject(project.id, (x) => ({ ...x, sources: x.sources.map((s, i) => (i === index ? { ...s, mine: v } : s)) }));
          useStore.getState().loadTasks();
        }}
      />
    </>
  );
}

export function NotionPicker({ title, onClose, onPick }) {
  const t = useT();
  const notionSearch = useStore((s) => s.notionSearch);
  const [q, setQ] = useState('');
  const [list, setList] = useState(null);
  const [error, setError] = useState(null);
  useEffect(() => {
    let live = true;
    const id = setTimeout(() => {
      notionSearch(q).then(
        (r) => {
          if (!live) return;
          setList(r);
          setError(null);
        },
        (e) => {
          if (live) setError(e.message || String(e));
        },
      );
    }, 250);
    return () => {
      live = false;
      clearTimeout(id);
    };
  }, [q, notionSearch]);
  return (
    <SidePanel title={title} onClose={onClose} className="over" autoFocus>
      <input className="input" value={q} onChange={(e) => setQ(e.target.value)} placeholder={t('settings.searchNotion')} aria-label={t('settings.searchNotion')} />
      {error && <p className="error-line">{error}</p>}
      <div className="list">
        {(list || []).map((db) => (
          <button key={db.id} type="button" className="result" onClick={() => onPick(db)}>
            <PlaceIcon place="notion" />
            <span className="grow ellipsis">{db.title}</span>
          </button>
        ))}
        {list && !list.length && <p className="empty">{t('settings.notionNone')}</p>}
        {!list && !error && <p className="empty">{t('common.loading')}</p>}
      </div>
      <p className="muted small" style={{ margin: 0 }}>{t('settings.notionShare')}</p>
    </SidePanel>
  );
}

/** Where a Google Tasks source keeps its data: planning in Planner, deadline in Google Tasks. */
function GoogleTasksFields() {
  const t = useT();
  return (
    <div className="row wrap small muted">
      <span className="row">
        {t('task.planning')} <PlaceIcon place="planner" />
      </span>
      <span className="row">
        {t('task.deadline')} <PlaceIcon place="gtasks" />
      </span>
    </div>
  );
}

/** The user's Google Tasks lists; a sign-in from before the Tasks scope asks to sign in again. */
function GoogleTasksPicker({ onClose, onPick }) {
  const t = useT();
  const [items, setItems] = useState(null);
  const [error, setError] = useState(null);
  useEffect(() => {
    let live = true;
    useStore
      .getState()
      .gtasksLists()
      .then(
        (lists) => live && setItems(lists),
        (e) => live && setError(isScopeError(e) ? 'reauth' : e.message || String(e)),
      );
    return () => {
      live = false;
    };
  }, []);
  return (
    <SidePanel title={t('settings.addGoogleTasks')} onClose={onClose} className="over">
      {error === 'reauth' ? (
        <div className="stack" style={{ gap: 8 }}>
          <p className="error-line">{t('gtasks.reauth')}</p>
          <button type="button" className="btn primary" style={{ alignSelf: 'flex-start' }} onClick={() => useStore.getState().signIn('google')}>
            {t('gtasks.signInAgain')}
          </button>
        </div>
      ) : (
        error && <p className="error-line">{error}</p>
      )}
      <div className="list">
        {(items || []).map((x) => (
          <button key={x.id} type="button" className="result" onClick={() => onPick(x)}>
            <PlaceIcon place="gtasks" />
            <span className="grow ellipsis">{x.name}</span>
          </button>
        ))}
        {items && !items.length && <p className="empty">{t('gtasks.empty')}</p>}
        {!items && !error && <p className="empty">{t('common.loading')}</p>}
      </div>
    </SidePanel>
  );
}

/** Workspace → space → folder → list; any level can be chosen. */
function ClickUpPicker({ onClose, onPick }) {
  const t = useT();
  const [path, setPath] = useState([]);
  const [items, setItems] = useState(null);
  const [error, setError] = useState(null);
  const last = path[path.length - 1];
  useEffect(() => {
    let live = true;
    const api = useStore.getState().clickupApi();
    setItems(null);
    (async () => {
      try {
        let list;
        if (!last) list = (await api.teams()).map((x) => ({ ...x, level: 'workspace' }));
        else if (last.level === 'workspace') list = (await api.spaces(last.id)).map((x) => ({ ...x, level: 'space' }));
        else if (last.level === 'space') {
          const [folders, lists] = await Promise.all([api.folders(last.id), api.folderlessLists(last.id)]);
          list = [...folders.map((x) => ({ ...x, level: 'folder' })), ...lists.map((x) => ({ ...x, level: 'list' }))];
        } else list = (await api.lists(last.id)).map((x) => ({ ...x, level: 'list' }));
        if (live) setItems(list);
      } catch (e) {
        if (live) setError(e.message || String(e));
      }
    })();
    return () => {
      live = false;
    };
  }, [last]);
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
      <div className="list">
        {(items || []).map((x) => (
          <button key={`${x.level}:${x.id}`} type="button" className="result" onClick={() => (x.level === 'list' ? onPick('list', x) : setPath([...path, x]))}>
            <span className="chip">{t(`clickup.${x.level}`)}</span>
            <span className="grow ellipsis">{x.name}</span>
            {x.level !== 'list' && <ChevronRight16Regular aria-hidden="true" />}
          </button>
        ))}
        {items && !items.length && <p className="empty">{t('clickup.empty')}</p>}
        {!items && !error && <p className="empty">{t('common.loading')}</p>}
      </div>
    </SidePanel>
  );
}

/**
 * The heading of a project's time tracking: "Tijdregistratie", then where it is kept (the Notion
 * database or Toggl Track) and its actions on the same row, so the settings below need no card of their own.
 */
function TimeHeading({ place, name, children }) {
  const t = useT();
  return (
    <div className="row" style={{ gap: 6 }}>
      <h3 className="row" style={{ margin: 0, flex: 'none' }}>
        {t('settings.timeTracking')}
      </h3>
      {place && <PlaceIcon place={place} />}
      <span className="grow ellipsis muted">{name}</span>
      {children}
    </div>
  );
}

function TimeTracking({ project: p, onChanged }) {
  const t = useT();
  const notion = useStore((s) => s.accounts.notion.connected);
  const { notionSchema, toast } = useStore.getState();
  const [picker, setPicker] = useState(false);
  const [togglSetup, setTogglSetup] = useState(false);
  const pick = async (db) => {
    setPicker(false);
    try {
      const schema = await notionSchema(db.id);
      const cfg = detectTimeConfig(schema);
      if (!cfg) {
        toast(t('settings.notTimeDb', { name: db.title }), 'error');
        return;
      }
      updateProject(p.id, (x) => ({ ...x, toggl: null, time: { db: db.id, dbTitle: db.title, ...cfg, roundingMinutes: 15, descriptionRequired: false } }));
      onChanged();
    } catch (e) {
      toast(t('toast.saveFailed', { error: e.message || String(e) }), 'error');
    }
  };
  const set = (patch) => {
    updateProject(p.id, (x) => ({ ...x, time: { ...x.time, ...patch } }));
    onChanged();
  };
  if (p.toggl || (togglSetup && !p.time)) {
    return (
      <TogglTime
        project={p}
        onChanged={onChanged}
        onOff={() => {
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
        <TimeHeading />
        <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
          <button type="button" className="btn small" disabled={!notion} onClick={() => setPicker(true)}>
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
    <>
      <TimeHeading place="notion" name={c.dbTitle || ''}>
        <IconButton label={t('settings.otherTimeDb')} disabled={!notion} onClick={() => setPicker(true)}>
          <ArrowSwap16Regular />
        </IconButton>
        <IconButton
          label={t('settings.timeOff')}
          onClick={() => {
            updateProject(p.id, (x) => ({ ...x, time: null }));
            onChanged();
          }}
        >
          <Delete16Regular />
        </IconButton>
      </TimeHeading>
      <TimeFieldsEditor cfg={c} set={set} />
      <div className="grid2">
        <Field label={t('settings.rounding')}>
          <Select value={String(c.roundingMinutes)} onChange={(v) => set({ roundingMinutes: Number(v) })} options={ROUNDING.map((m) => [String(m), m ? t('settings.minutes', { n: m }) : t('settings.noRounding')])} />
        </Field>
      </div>
      <Check label={t('settings.descriptionRequired')} checked={c.descriptionRequired} onChange={(v) => set({ descriptionRequired: v })} />
      {picker && <NotionPicker title={t('settings.chooseTimeDb')} onClose={() => setPicker(false)} onPick={pick} />}
    </>
  );
}

/**
 * Toggl Track as the project's time source (read only): the API token when Toggl isn't connected
 * yet, then the scope: workspace, or one client or project in it (always the key's own entries).
 */
function TogglTime({ project: p, onChanged, onOff }) {
  const t = useT();
  const toggl = useStore((s) => s.accounts.toggl || { connected: false });
  const google = useStore((s) => s.accounts.google.connected);
  const signingIn = useStore((s) => s.signingIn);
  const { connectToggl, togglWorkspaces, togglClients, togglWorkspaceProjects } = useStore.getState();
  const [key, setKey] = useState('');
  const [workspaces, setWorkspaces] = useState(null);
  const [choices, setChoices] = useState(null);
  const [error, setError] = useState(null);
  const cfg = p.toggl;
  const [draft, setDraft] = useState(() => ({ workspaceId: cfg?.workspaceId || null, scope: cfg?.scope || 'workspace' }));
  const wid = draft.workspaceId;
  const scope = draft.scope;
  const connected = toggl.connected;
  useEffect(() => {
    if (!connected) return undefined;
    let live = true;
    togglWorkspaces().then(
      (list) => {
        if (!live) return;
        setWorkspaces(list);
        // One workspace: take it.
        if (list.length === 1) setDraft((d) => (d.workspaceId ? d : { ...d, workspaceId: list[0].id }));
      },
      (e) => live && setError(e.message || String(e)),
    );
    return () => {
      live = false;
    };
  }, [connected, togglWorkspaces]);
  useEffect(() => {
    setChoices(null);
    if (!connected || !wid || scope === 'workspace') return undefined;
    let live = true;
    const load = scope === 'client' ? togglClients(wid) : togglWorkspaceProjects(wid, { fresh: true }).then((list) => list.filter((x) => x.active !== false));
    load.then(
      (list) => live && setChoices([...list].sort((a, b) => String(a.name).localeCompare(String(b.name)))),
      (e) => live && setError(e.message || String(e)),
    );
    return () => {
      live = false;
    };
  }, [connected, wid, scope, togglClients, togglWorkspaceProjects]);
  const save = (next) => {
    const ws = (workspaces || []).find((w) => w.id === next.workspaceId);
    const item = next.scope === 'workspace' ? null : (choices || []).find((c) => c.id === next.id);
    if (!next.workspaceId || (next.scope !== 'workspace' && !item)) return;
    updateProject(p.id, (x) => ({
      ...x,
      time: null,
      toggl: { workspaceId: next.workspaceId, workspaceName: ws ? ws.name : cfg?.workspaceName || '', scope: next.scope, id: item ? item.id : null, name: item ? item.name : null },
    }));
    onChanged();
  };
  const header = (
    <TimeHeading place="toggl" name={t('service.toggl')}>
      <IconButton label={t('settings.timeOff')} onClick={onOff}>
        <Delete16Regular />
      </IconButton>
    </TimeHeading>
  );
  if (!connected) {
    const submit = async (e) => {
      e.preventDefault();
      if (await connectToggl(key)) setKey('');
    };
    return (
      <form className="stack" style={{ gap: 10 }} onSubmit={submit}>
        {header}
        <Field label={t('toggl.key')} hint={google ? t('toggl.keyHint') : t('account.needsGoogle')}>
          <input className="input" type="password" autoComplete="off" spellCheck={false} value={key} onChange={(e) => setKey(e.target.value)} disabled={!google} />
        </Field>
        <div className="row" style={{ justifyContent: 'flex-end' }}>
          <button type="submit" className="btn small primary" disabled={!google || !key.trim() || signingIn === 'toggl'}>
            {signingIn === 'toggl' ? t('settings.signingIn') : t('account.connect')}
          </button>
        </div>
      </form>
    );
  }
  const known = workspaces || (cfg ? [{ id: cfg.workspaceId, name: cfg.workspaceName }] : []);
  const wsOptions = [...(wid ? [] : [['', '…']]), ...known.map((w) => [String(w.id), w.name])];
  const itemOptions = choices ? [['', '…'], ...choices.map((c) => [String(c.id), c.name])] : cfg && cfg.scope === scope && cfg.id ? [[String(cfg.id), cfg.name || String(cfg.id)]] : [['', t('common.loading')]];
  const itemValue = cfg && cfg.workspaceId === wid && cfg.scope === scope && cfg.id ? String(cfg.id) : '';
  return (
    <>
      {header}
      <p className="muted small" style={{ margin: 0 }}>
        {t('toggl.readOnly')}
      </p>
      {error && (
        <p className="small text-danger" role="alert" style={{ margin: 0 }}>
          {error}
        </p>
      )}
      <div className="grid2">
        <Field label={t('toggl.workspace')}>
          <Select
            value={wid ? String(wid) : ''}
            onChange={(v) => {
              const next = { workspaceId: Number(v) || null, scope };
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
              const next = { workspaceId: wid, scope: v };
              setDraft(next);
              if (v === 'workspace') save(next);
            }}
            options={TOGGL_SCOPES.map((x) => [x, t(`toggl.scope.${x}`)])}
          />
        </Field>
      </div>
      {scope !== 'workspace' && wid && (
        <Field label={t(`toggl.scope.${scope}`)}>
          <Select value={itemValue} onChange={(v) => save({ workspaceId: wid, scope, id: Number(v) })} options={itemOptions} disabled={!choices} />
        </Field>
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
    schemaFor(cfg.db).then(
      (x) => live && setSchema(x),
      () => live && setSchema({ props: [] }),
    );
    return () => {
      live = false;
    };
  }, [cfg.db, schemaFor]);
  if (!schema) return <p className="muted small" style={{ margin: 0 }}>{t('common.loading')}</p>;
  const o = timeFieldOptions(schema);
  // Keep the saved value in the list even when the schema no longer has it.
  const opts = (list, value, optional = false) => [...(optional ? [['', t('settings.none')]] : []), ...[...new Set([...(value ? [value] : []), ...list])].map((n) => [n, n])];
  const values = o.statusOptions[cfg.status] || [];
  return (
    <div className="grid2">
      <Field label={t('settings.timeTitleProp')}>
        <Select value={cfg.title || ''} onChange={(v) => set({ title: v })} options={opts(o.title, cfg.title)} />
      </Field>
      <Field label={t('settings.timeDateProp')}>
        <Select value={cfg.date || ''} onChange={(v) => set({ date: v })} options={opts(o.date, cfg.date)} />
      </Field>
      <Field label={t('settings.timeStatusProp')}>
        <Select value={cfg.status || ''} onChange={(v) => set(withStatus(cfg, schema, v))} options={opts(o.status, cfg.status)} />
      </Field>
      <Field label={t('settings.timeRunning')}>
        <Select value={cfg.running || ''} onChange={(v) => set({ running: v })} options={opts(values, cfg.running)} />
      </Field>
      <Field label={t('settings.timeDone')}>
        <Select value={cfg.done || ''} onChange={(v) => set({ done: v })} options={opts(values, cfg.done)} />
      </Field>
      <Field label={t('settings.timeTaskProp')}>
        <Select value={cfg.taskRelation || ''} onChange={(v) => set({ taskRelation: v || null })} options={opts(o.relation, cfg.taskRelation, true)} />
      </Field>
      <Field label={t('time.opdracht')}>
        <Select value={cfg.opdracht || ''} onChange={(v) => set({ opdracht: v || null })} options={opts(o.relation, cfg.opdracht, true)} />
      </Field>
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
  const free = choices.filter((c) => !list.some((ep) => ep.propName === c.name));
  return (
    <div className="stack" style={{ gridColumn: '1 / -1', gap: 6 }}>
      <span>{t('extra.title')}</span>
      {list.map((ep, i) => (
        <div key={ep.propName} className="row" style={{ gap: 8 }}>
          <Select
            label={t('extra.property')}
            value={ep.propName}
            onChange={(v) => update(list.map((x, j) => (j === i ? { ...x, propName: v, type: typeOf(v) } : x)))}
            options={[...(choices.some((c) => c.name === ep.propName) ? [] : [[ep.propName, ep.propName]]), ...choices.filter((c) => c.name === ep.propName || !list.some((x) => x.propName === c.name)).map((c) => [c.name, c.name])]}
          />
          <Check label={t('extra.required')} checked={ep.required === true} onChange={(v) => update(list.map((x, j) => (j === i ? { ...x, required: v } : x)))} />
          <IconButton label={t('extra.remove', { name: ep.propName })} onClick={() => update(list.filter((_, j) => j !== i))}>
            <Delete16Regular />
          </IconButton>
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

// ---------------- display ----------------
function Display() {
  const t = useT();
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
      <div className="grid2">
        <Field label={t('settings.language')}>
          <Select value={s.lang} onChange={(v) => set({ lang: v })} options={LANGUAGE_CHOICES.map((l) => [l, l === 'system' ? t('settings.langSystem') : LANGUAGE_NAMES[l]])} />
        </Field>
        <Field label={t('settings.weekStart')}>
          <Select value={String(s.weekStart)} onChange={(v) => set({ weekStart: Number(v) })} options={[['1', t('settings.monday')], ['0', t('settings.sunday')]]} />
        </Field>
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
        <Field label={t('settings.dateFormat')}>
          <Select value={s.dateFormat} onChange={(v) => set({ dateFormat: v })} options={DATE_FORMATS.map((f) => [f, f])} />
        </Field>
        <Field label={t('settings.timeFormat')}>
          <Select value={s.timeFormat} onChange={(v) => set({ timeFormat: v })} options={[['24h', t('settings.time24')], ['12h', t('settings.time12')]]} />
        </Field>
      </div>
      <Check label={t('settings.showNotionLink')} checked={s.showNotionLink} onChange={(v) => set({ showNotionLink: v })} />
      <Check label={t('settings.showArchiveAction')} checked={s.showArchiveAction} onChange={(v) => set({ showArchiveAction: v })} />
    </Section>
  );
}

// ---------------- notifications ----------------
function Notifications() {
  const t = useT();
  const raw = useStore((s) => s.settings.notify);
  const platform = useStore((s) => s.platform);
  const { updateSettings, scheduleNotifications } = useStore.getState();
  const n = normalizeNotify(raw);
  const [perm, setPerm] = useState(null);
  useEffect(() => {
    platform.notifyPermission().then(setPerm);
  }, [platform]);
  const set = (patch) => {
    updateSettings((s) => ({ ...s, notify: { ...normalizeNotify(s.notify), ...patch } }));
    scheduleNotifications();
  };
  const leadLabel = (m) => (m === 0 ? t('notifySet.atTime') : m === 60 ? t('notifySet.hour') : m === 1440 ? t('notifySet.day') : t('settings.minutes', { n: m }));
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
      <h3>{t('notifySet.events')}</h3>
      <Check label={t('notifySet.eventsSwitch')} checked={n.events} onChange={(v) => set({ events: v })} />
      <div>
        <button type="button" className="btn small subtle" onClick={() => platform.openExternal(GOOGLE_REMINDERS)}>
          <Open16Regular /> {t('notifySet.googleLink')}
        </button>
      </div>
      <h3>{t('notifySet.tasks')}</h3>
      <Check label={t('notifySet.planning')} checked={n.taskPlanning} onChange={(v) => set({ taskPlanning: v })} />
      <Check label={t('notifySet.deadline')} checked={n.taskDeadline} onChange={(v) => set({ taskDeadline: v })} />
      <div className="grid2">
        <Field label={t('notifySet.lead')}>
          <Select value={String(n.lead)} onChange={(v) => set({ lead: Number(v) })} options={LEADS.map((m) => [String(m), leadLabel(m)])} />
        </Field>
        <Field label={t('notifySet.allDay')}>
          <input className="input" type="time" value={n.allDayTime} onChange={(e) => e.target.value && set({ allDayTime: e.target.value })} />
        </Field>
      </div>
      <h3>{t('notifySet.time')}</h3>
      <div className="grid2">
        <Field label={t('notifySet.longRunning')}>
          <Select value={String(n.longRunningHours)} onChange={(v) => set({ longRunningHours: Number(v) })} options={LONG_RUNNING.map((h) => [String(h), h ? t('notifySet.hours', { n: h }) : t('notifySet.off')])} />
        </Field>
      </div>
    </Section>
  );
}

// ---------------- calendar sync ----------------
function CalendarSync() {
  const t = useT();
  const locale = useLocale();
  const raw = useStore((s) => s.settings.calsync);
  const calendars = useStore((s) => s.calendars);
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
    const tag = await tagForDestination(job, calId, (id) => googleSearch(id, 'Sync-'));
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
          const others = calendars.filter((x) => x.id !== dest);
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
      <Check label={t('calsync.skipFree')} checked={s.skipFreeEvents} onChange={(v) => onChange({ skipFreeEvents: v })} />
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
          <Check label={t('calsync.stripDescription')} checked={s.stripDescription} onChange={(v) => onChange({ stripDescription: v })} />
          <Check label={t('calsync.stripLocation')} checked={s.stripLocation} onChange={(v) => onChange({ stripLocation: v })} />
          <Check label={t('calsync.stripAttachments')} checked={s.stripAttachments} onChange={(v) => onChange({ stripAttachments: v })} />
        </>
      )}
      <div className="grid2">
        {buffer(t('calsync.before'), 'bufferBeforeH', 'bufferBeforeM')}
        {buffer(t('calsync.after'), 'bufferAfterH', 'bufferAfterM')}
      </div>
    </div>
  );
}

// ---------------- Windows ----------------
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
    <Section id="s-windows" title={t('settings.windows')}>
      <Check
        label={t('settings.autostart')}
        checked={on}
        onChange={(v) => {
          platform.setAutostart(v);
          setOn(v);
        }}
      />
      <p className="muted small" style={{ margin: 0 }}>{t('settings.trayHelp')}</p>
      {onTop !== null && (
        <Check
          label={t('settings.alwaysOnTop')}
          checked={onTop}
          onChange={(v) => {
            platform.setAlwaysOnTop(v);
            setOnTop(v);
          }}
        />
      )}
      <p className="muted small" style={{ margin: 0 }}>{t('settings.miniHelp')}</p>
    </Section>
  );
}

// ---------------- backup ----------------
function Backup() {
  const t = useT();
  const { ask, updateSettings, toast, loadTasks, loadEvents } = useStore.getState();
  const file = useRef(null);
  const doExport = () => {
    const blob = new Blob([exportSettings(useStore.getState().settings)], { type: 'application/json' });
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob);
    a.download = `planner-instellingen-${new Date().toISOString().slice(0, 10)}.json`;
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
    const ok = await ask({ title: t('backup.confirmTitle'), body: t('backup.confirmBody'), options: [{ value: true, label: t('backup.import'), primary: true }], cancel: true });
    if (!ok) return;
    updateSettings(() => data);
    loadTasks();
    loadEvents({ quiet: true });
    toast(t('backup.done'));
  };
  return (
    <Section id="s-backup" title={t('backup.title')}>
      <p className="muted small" style={{ margin: 0 }}>{t('backup.body')}</p>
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
