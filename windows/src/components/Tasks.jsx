// Taken: deadline buckets in time order (planned tasks inline, with a calendar icon), the Tonen
// filter (calendar only), Taken's own project filter, the task form of "+" and the full-screen
// board. The list is also the drop target to unplan a task.
import { useEffect, useMemo, useRef, useState } from 'react';
import { Add20Regular, ArrowMaximize20Regular, ArrowMinimize20Regular, CalendarCheckmark16Regular, ErrorCircle16Regular, Filter20Filled, Filter20Regular, Play16Filled, Play20Regular, ReOrderDotsVertical16Regular } from '@fluentui/react-icons';
import { useStore } from '../store/useStore.js';
import { deadlineBuckets } from '../lib/planning.js';
import { calendarsByAccount } from '../lib/calendars.js';
import { canTrackTime, taskFieldDefs, taskTargets } from '../lib/newKinds.js';
import { filterActive, setShown, withoutHidden } from '../lib/projectFilter.js';
import { extraProperties, initialExtraValues } from '../lib/extraFields.js';
import { sourceAccount, sourceFields } from '../lib/settings.js';
import { dateProps } from '../lib/notion.js';
import { parseAny, isDateOnly } from '../lib/dates.js';
import { startDrag, useDropTarget } from '../dnd.js';
import { Field, IconButton, PanelActions, PanelForm, PlaceIcon, SidePanel, fmtDate, fmtTime, useLocale, useT } from './ui.jsx';
import { useColors } from './Calendar.jsx';
import { ExtraFields } from './ExtraFields.jsx';

function useBuckets() {
  const tasksMap = useStore((s) => s.tasks);
  // Taken's own filter (this device), not "Tonen": that one only filters the calendar.
  const hidden = useStore((s) => s.device.tasksHidden);
  const weekStart = useStore((s) => s.settings.weekStart);
  // Re-bucket once an hour (today moves on), not on every clock tick.
  const hour = useStore((s) => Math.floor(s.now / 3600000));
  return useMemo(() => {
    const seen = new Set();
    const tasks = withoutHidden(Object.values(tasksMap).flatMap((v) => v.list), hidden).filter((x) => !seen.has(x.key) && seen.add(x.key));
    return deadlineBuckets(tasks, new Date(hour * 3600000), weekStart);
  }, [tasksMap, hidden, weekStart, hour]);
}

const bucketTitle = (b, t) => t(`bucket.${b.kind}`);

export function TaskCard({ task }) {
  const t = useT();
  const locale = useLocale();
  const colors = useColors();
  const openPanel = useStore((s) => s.openPanel);
  const startTimer = useStore((s) => s.startTimer);
  const project = colors.project(task.projectId);
  const deadline = task.deadline ? parseAny(task.deadline) : null;
  const late = deadline && deadline < new Date(new Date().toDateString());
  const open = () => openPanel({ type: 'task', key: task.key });
  const drag = (e) => startDrag(e, { type: 'task', task }, { label: task.title, onClick: open, source: e.currentTarget.parentElement });
  return (
    <div className="card" style={{ '--c': colors.taskColor(task) }}>
      <span className="bar" aria-hidden="true" />
      {/* The handle shows the card can be dragged (onto the calendar or onto any event); the whole card drags. */}
      <span className="grip" aria-hidden="true" onPointerDown={drag}>
        <ReOrderDotsVertical16Regular />
      </span>
      <button
        type="button"
        className="body"
        onPointerDown={drag}
        onKeyDown={(e) => (e.key === 'Enter' || e.key === ' ') && (e.preventDefault(), open())}
        aria-label={`${task.title}${deadline ? `, ${t('task.deadline')} ${fmtDate(deadline, locale)}` : ''}${task.ps ? `, ${t('task.planned')}` : ''}`}
      >
        <div className="ttl">{task.title || t('task.untitled')}</div>
        <div className="meta">
          {project && <span>{project.name}</span>}
          {deadline && <span className={late ? 'late' : ''}>{fmtDate(deadline, locale)}{!isDateOnly(task.deadline) ? ` ${fmtTime(deadline)}` : ''}</span>}
          {task.ps && (
            <span className="planned-at">
              <CalendarCheckmark16Regular aria-hidden="true" />
              {t('task.plannedAt', { when: fmtDate(parseAny(task.ps), locale) })}
            </span>
          )}
        </div>
      </button>
      {project && project.time && (
        <div className="acts">
          <IconButton label={t('timer.startFor', { title: task.title })} onClick={() => startTimer({ projectId: project.id, task })}>
            <Play16Filled />
          </IconButton>
        </div>
      )}
    </div>
  );
}

/** One deadline bucket: open and planned tasks in one list (a planned card shows a calendar icon). */
function Bucket({ b }) {
  const t = useT();
  return (
    <section className="bucket" aria-label={bucketTitle(b, t)}>
      <h3 className={b.kind === 'overdue' ? 'late' : ''}>
        {bucketTitle(b, t)}
      </h3>
      {b.tasks.map((task) => (
        <TaskCard key={task.key} task={task} />
      ))}
    </section>
  );
}

function SourceErrors() {
  const t = useT();
  const tasks = useStore((s) => s.tasks);
  const settings = useStore((s) => s.settings);
  const accounts = useStore((s) => s.accounts);
  const errors = [];
  const off = [];
  for (const p of settings.projects) {
    p.sources.forEach((src, i) => {
      const v = tasks[`${p.id}#${i}`];
      const account = sourceAccount(src);
      if (!accounts[account]?.connected) {
        if (!off.includes(account)) off.push(account);
      } else if (v && v.error) errors.push({ text: v.reauth ? v.error : t('tasks.sourceError', { source: src.title || t(`service.${src.type}`), error: v.error }), detail: v.error, reauth: !!v.reauth });
    });
  }
  if (!errors.length && !off.length) return null;
  return (
    <div className="stack" style={{ gap: 6, marginBottom: 10 }}>
      {off.map((svc) => (
        <div key={svc} className="source-off">
          <PlaceIcon place={svc} />
          <span className="grow">{t('tasks.serviceOff', { service: t(`service.${svc}`) })}</span>
          <button type="button" className="btn small" onClick={() => useStore.getState().openPanel({ type: 'settings' })}>
            {t('account.connect')}
          </button>
        </div>
      ))}
      {errors.map((e) => (
        <div key={e.text} className="error-line" title={e.detail}>
          <ErrorCircle16Regular aria-hidden="true" style={{ flex: 'none', marginTop: 2 }} />
          <span className="grow">{e.text}</span>
          {e.reauth && (
            <button type="button" className="btn small" onClick={() => useStore.getState().signIn('google')}>
              {t('gtasks.signInAgain')}
            </button>
          )}
        </div>
      ))}
    </div>
  );
}

export function TaskList({ board = false }) {
  const t = useT();
  const buckets = useBuckets();
  const unplan = useStore((s) => s.unplan);
  const projects = useStore((s) => s.settings.projects);
  const loading = useStore((s) => Object.values(s.tasks).some((v) => v.loading));
  // A source that failed to load: its error is shown (SourceErrors), not "no open tasks".
  const failed = useStore((s) => Object.values(s.tasks).some((v) => v.error));
  const ref = useDropTarget({ accepts: (p) => p.type === 'task' && !!p.task.ps, onDrop: (_pt, p) => unplan(p.task) });
  const hasSources = projects.some((p) => p.sources.length);
  return (
    <div ref={ref} className={board ? 'cols tasks-drop' : 'tasks-drop'} style={board ? undefined : { minHeight: '100%' }}>
      {!board && <SourceErrors />}
      {buckets.map((b) => (
        <Bucket key={b.id} b={b} />
      ))}
      {!buckets.length && !(failed && !loading && !board) && <p className="empty">{loading ? t('common.loading') : hasSources ? t('tasks.empty') : t('tasks.noSources')}</p>}
    </div>
  );
}

/**
 * The buttons on the Taken / Tijd tab row for the active tab: Taken has "add task" (the same form
 * as "+" → Taak), its filter and the board; Tijd has "start timer" (the same form as "+" → Timer,
 * only when time tracking is possible) and its filter.
 */
export function TabActions({ tab }) {
  const t = useT();
  const openPanel = useStore((s) => s.openPanel);
  const projects = useStore((s) => s.settings.projects);
  const canTrack = useStore((s) => canTrackTime(s.settings.projects, s.accounts));
  const hidden = useStore((s) => (tab === 'time' ? s.device.timeHidden : s.device.tasksHidden));
  const active = filterActive(hidden, projects);
  const title = t(tab === 'time' ? 'filter.time' : 'filter.tasks');
  return (
    <>
      {tab === 'tasks' ? (
        <IconButton label={t('task.new')} onClick={() => openPanel({ type: 'new', kind: 'task' })}>
          <Add20Regular />
        </IconButton>
      ) : (
        canTrack && (
          <IconButton label={t('timer.new')} onClick={() => openPanel({ type: 'new', kind: 'timer' })}>
            <Play20Regular />
          </IconButton>
        )
      )}
      <IconButton label={active ? t('filter.activeLabel', { title }) : title} className={`icon-btn${active ? ' has-dot' : ''}`} onClick={() => openPanel({ type: tab === 'time' ? 'timeFilter' : 'tasksFilter' })}>
        {active ? <Filter20Filled /> : <Filter20Regular />}
      </IconButton>
      {tab === 'tasks' && <BoardButton />}
    </>
  );
}

/** Opens Taken as a board (on the Taken / Tijd tab row). */
export function BoardButton() {
  const t = useT();
  const setDevice = useStore((s) => s.setDevice);
  return (
    <IconButton label={t('board.open')} onClick={() => setDevice({ board: true })}>
      <ArrowMaximize20Regular />
    </IconButton>
  );
}

export function Board() {
  const t = useT();
  const setDevice = useStore((s) => s.setDevice);
  return (
    <div className="board" role="region" aria-label={t('board.title')}>
      <div className="row" style={{ padding: '10px 12px', borderBottom: '1px solid var(--border)', background: 'var(--surface)' }}>
        <h2 style={{ fontSize: 16 }} className="grow">
          {t('board.title')}
        </h2>
        <IconButton label={t('board.close')} onClick={() => setDevice({ board: false })}>
          <ArrowMinimize20Regular />
        </IconButton>
      </div>
      <TaskList board />
    </div>
  );
}

/**
 * Taken's or Tijd's own filter (`tab`), in the side panel: which projects the tab lists, kept on
 * this device only (device.tasksHidden / device.timeHidden). Tijd also has "Per project groeperen".
 */
export function TabFilterPanel({ tab, onClose }) {
  const t = useT();
  const projects = useStore((s) => s.settings.projects);
  const field = tab === 'time' ? 'timeHidden' : 'tasksHidden';
  const hidden = useStore((s) => s.device[field]);
  const setDevice = useStore((s) => s.setDevice);
  const grouped = useStore((s) => s.settings.groupByProject);
  const updateSettings = useStore((s) => s.updateSettings);
  // Tijd lists the projects that record time (a Notion time database or Toggl Track).
  const list = tab === 'time' ? projects.filter((p) => p.time || p.toggl) : projects;
  return (
    <SidePanel title={t(tab === 'time' ? 'filter.time' : 'filter.tasks')} onClose={onClose}>
      {list.length > 0 && (
        <fieldset className="stack" style={{ border: 0, padding: 0, margin: 0, gap: 0 }}>
          <legend className="section-title">{t('filter.projects')}</legend>
          {list.map((p) => (
            <label key={p.id} className="check">
              <input type="checkbox" checked={!hidden.includes(p.id)} onChange={(e) => setDevice({ [field]: setShown(hidden, p.id, e.target.checked) })} />
              <span className="sq" style={{ '--c': p.color }} aria-hidden="true" />
              {p.name}
            </label>
          ))}
        </fieldset>
      )}
      {tab === 'time' && (
        <label className="check">
          <input type="checkbox" checked={grouped} onChange={(e) => updateSettings((x) => ({ ...x, groupByProject: e.target.checked }))} />
          {t('time.groupByProject')}
        </label>
      )}
    </SidePanel>
  );
}

/** "Tonen": which calendars and projects the calendar shows (synced settings), in the side panel. */
export function FilterPanel({ onClose }) {
  const t = useT();
  const calendars = useStore((s) => s.calendars);
  const settings = useStore((s) => s.settings);
  const calOn = useStore((s) => s.calOn);
  const calColor = useStore((s) => s.calColor);
  const updateSettings = useStore((s) => s.updateSettings);
  const loadEvents = useStore((s) => s.loadEvents);
  const googleAccounts = useStore((s) => s.accounts.list?.google);
  const groups = calendarsByAccount(calendars, googleAccounts || []);
  return (
    <SidePanel title={t('filter.title')} onClose={onClose}>
      <p className="muted small" style={{ margin: 0 }}>{t('filter.calendarOnly')}</p>
      {groups.map((g, i) => (
        <fieldset key={g.acct} className="stack" style={{ border: 0, padding: 0, margin: 0, gap: 0 }}>
          {/* More than one Google account: the calendars per account, headed by its e-mail. */}
          <legend className="section-title">{groups.length > 1 ? g.name || t('service.google') : i === 0 ? t('filter.calendars') : ''}</legend>
          {g.calendars.map((c) => (
            <label key={c.id} className="check">
              <input
                type="checkbox"
                checked={calOn(c.id)}
                onChange={(e) => {
                  updateSettings((s) => ({ ...s, cal: { ...s.cal, [c.id]: { ...(s.cal[c.id] || {}), on: e.target.checked } } }));
                  loadEvents({ quiet: true });
                }}
              />
              <span className="sq" style={{ '--c': calColor(c.id) }} aria-hidden="true" />
              {c.name}
            </label>
          ))}
        </fieldset>
      ))}
      {settings.projects.length > 0 && (
        <fieldset className="stack" style={{ border: 0, padding: 0, margin: 0, gap: 0 }}>
          <legend className="section-title">{t('filter.projects')}</legend>
          {settings.projects.map((p) => (
            <label key={p.id} className="check">
              <input type="checkbox" checked={!p.hidden} onChange={(e) => updateSettings((s) => ({ ...s, projects: s.projects.map((x) => (x.id === p.id ? { ...x, hidden: !e.target.checked } : x)) }))} />
              <span className="sq" style={{ '--c': p.color }} aria-hidden="true" />
              {p.name}
            </label>
          ))}
        </fieldset>
      )}
    </SidePanel>
  );
}

/**
 * Taak in "+": title, the Notion database or ClickUp list, a deadline and, for a Notion database,
 * its other simple properties (status first; lib/newKinds.js taskFieldDefs). Enter adds the task,
 * clears the fields and puts the cursor back in the title, for the next one (a toast confirms).
 */
export function TaskForm() {
  const t = useT();
  const projects = useStore((s) => s.settings.projects);
  const accounts = useStore((s) => s.accounts);
  const createTask = useStore((s) => s.createTask);
  const options = taskTargets(projects, accounts);
  const [choice, setChoice] = useState(options.length ? options[0].value : '');
  const [title, setTitle] = useState('');
  const [deadline, setDeadline] = useState('');
  const [busy, setBusy] = useState(false);
  const [fields, setFields] = useState({ defs: [], missing: 0 });
  const [values, setValues] = useState({});
  const titleRef = useRef(null);
  useEffect(() => {
    titleRef.current?.focus();
  }, []);
  const target = options.find((o) => o.value === choice);
  const db = target && target.src.type === 'notion' ? target.src.db : null;
  useEffect(() => {
    let live = true;
    setFields(db ? null : { defs: [], missing: 0 });
    if (!db) return undefined;
    const { schemaFor, settings } = useStore.getState();
    const [projectId, i] = choice.split('#');
    const src = (settings.projects.find((p) => p.id === projectId) || { sources: [] }).sources[Number(i)];
    schemaFor(db).then(
      (schema) => {
        if (!live) return;
        const defs = taskFieldDefs(schema, sourceFields(src || {}, dateProps(schema)));
        setFields({ defs, missing: 0 });
        setValues(initialExtraValues(defs));
      },
      () => live && setFields({ defs: [], missing: 0 }),
    );
    return () => {
      live = false;
    };
  }, [db, choice]);
  const submit = async (e) => {
    e.preventDefault();
    if (!title.trim() || busy) return;
    const [projectId, i] = choice.split('#');
    setBusy(true);
    const properties = fields ? extraProperties(fields.defs, values) : {};
    const ok = await createTask({ projectId, sourceIndex: Number(i), title, deadline: deadline || null, properties });
    setBusy(false);
    if (ok) {
      setTitle('');
      setDeadline('');
      if (fields) setValues(initialExtraValues(fields.defs));
    }
    titleRef.current?.focus();
  };
  if (!options.length) return <p className="muted">{t('quickAdd.noTarget')}</p>;
  return (
    <PanelForm id="task-form" onSubmit={submit}>
      <Field label={t('task.title')}>
        <input ref={titleRef} className="input" value={title} onChange={(e) => setTitle(e.target.value)} required />
      </Field>
      <Field label={t('quickAdd.where')}>
        <select className="input" value={choice} onChange={(e) => setChoice(e.target.value)}>
          {options.map((o) => (
            <option key={o.value} value={o.value}>
              {o.project.name}: {o.src.title || t(`service.${o.src.type}`)}
            </option>
          ))}
        </select>
      </Field>
      <Field label={t('task.deadline')}>
        <input className="input" type="date" value={deadline} onChange={(e) => setDeadline(e.target.value)} />
      </Field>
      {db && <ExtraFields info={fields} values={values} onChange={(name, v) => setValues((x) => ({ ...x, [name]: v }))} />}
      <PanelActions>
        <button type="submit" form="task-form" className="btn primary" disabled={!title.trim() || busy || !fields}>
          {t('new.create')}
        </button>
      </PanelActions>
    </PanelForm>
  );
}
