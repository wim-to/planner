// Taken: deadline buckets in time order, planned tasks behind "N ingepland", the Tonen filter,
// "+ Taak" and the full-screen board. The list is also the drop target to unplan a task.
import { useMemo, useState } from 'react';
import { Add16Regular, Board20Regular, Dismiss20Regular, ErrorCircle16Regular, Filter20Regular, Play16Filled } from '@fluentui/react-icons';
import { useStore } from '../store/useStore.js';
import { deadlineBuckets } from '../lib/planning.js';
import { parseAny, parseYMD, viewRange, isDateOnly } from '../lib/dates.js';
import { startDrag, useDropTarget } from '../dnd.js';
import { Dialog, Field, IconButton, PlaceIcon, capitalize, fmtDate, fmtTime, useLocale, useT } from './ui.jsx';
import { useColors, useVisibleData } from './Calendar.jsx';

function useBuckets() {
  const data = useVisibleData();
  const view = useStore((s) => s.device.view || s.settings.view);
  const anchor = useStore((s) => s.device.anchor);
  const weekStart = useStore((s) => s.settings.weekStart);
  // Re-bucket once an hour (today moves on), not on every clock tick.
  const hour = useStore((s) => Math.floor(s.now / 3600000));
  return useMemo(() => {
    const r = viewRange(view === 'month' ? 'week' : view, parseYMD(anchor), weekStart);
    return deadlineBuckets(data.tasks, new Date(hour * 3600000), r.days, weekStart);
  }, [data.tasks, view, anchor, weekStart, hour]);
}

function bucketTitle(b, t, locale) {
  if (b.kind === 'overdue') return t('bucket.overdue');
  if (b.kind === 'today') return t('bucket.today');
  if (b.kind === 'tomorrow') return t('bucket.tomorrow');
  if (b.kind === 'day') return capitalize(fmtDate(b.day, locale, { weekday: 'long', day: 'numeric', month: 'long' }));
  return t(`bucket.${b.kind}`);
}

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
  return (
    <div className="card" style={{ '--c': colors.taskColor(task) }}>
      <span className="bar" aria-hidden="true" />
      <button
        type="button"
        className="body"
        onPointerDown={(e) => startDrag(e, { type: 'task', task }, { label: task.title, onClick: open, source: e.currentTarget.parentElement })}
        onKeyDown={(e) => (e.key === 'Enter' || e.key === ' ') && (e.preventDefault(), open())}
        aria-label={`${task.title}${deadline ? `, ${t('task.deadline')} ${fmtDate(deadline, locale)}` : ''}${task.ps ? `, ${t('task.planned')}` : ''}`}
      >
        <div className="ttl">{task.title || t('task.untitled')}</div>
        <div className="meta">
          {project && <span>{project.name}</span>}
          {deadline && <span className={late ? 'late' : ''}>{fmtDate(deadline, locale)}{!isDateOnly(task.deadline) ? ` ${fmtTime(deadline, locale)}` : ''}</span>}
          {task.ps && <span>{t('task.plannedAt', { when: fmtDate(parseAny(task.ps), locale) })}</span>}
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

function Bucket({ b }) {
  const t = useT();
  const locale = useLocale();
  const [showPlanned, setShowPlanned] = useState(false);
  return (
    <section className="bucket" aria-label={bucketTitle(b, t, locale)}>
      <h3 className={b.kind === 'overdue' ? 'late' : ''}>
        {bucketTitle(b, t, locale)}
      </h3>
      {b.open.map((task) => (
        <TaskCard key={task.key} task={task} />
      ))}
      {b.planned.length > 0 && (
        <>
          <button type="button" className="planned-toggle" aria-expanded={showPlanned} onClick={() => setShowPlanned(!showPlanned)}>
            {showPlanned ? t('bucket.hidePlanned') : t('bucket.planned', { n: b.planned.length })}
          </button>
          {showPlanned && b.planned.map((task) => <TaskCard key={task.key} task={task} />)}
        </>
      )}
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
      if (!accounts[src.type]?.connected) {
        if (!off.includes(src.type)) off.push(src.type);
      } else if (v && v.error) errors.push({ text: t('tasks.sourceError', { source: src.title || t(`service.${src.type}`), error: v.error }), detail: v.error });
    });
  }
  if (!errors.length && !off.length) return null;
  return (
    <div className="stack" style={{ gap: 6, marginBottom: 10 }}>
      {off.map((svc) => (
        <div key={svc} className="source-off">
          <PlaceIcon place={svc} />
          <span className="grow">{t('tasks.serviceOff', { service: t(`service.${svc}`) })}</span>
          <button type="button" className="btn small" onClick={() => useStore.setState({ settingsOpen: true })}>
            {t('account.connect')}
          </button>
        </div>
      ))}
      {errors.map((e) => (
        <div key={e.text} className="error-line" title={e.detail}>
          <ErrorCircle16Regular aria-hidden="true" style={{ flex: 'none', marginTop: 2 }} />
          <span>{e.text}</span>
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
  const ref = useDropTarget({ accepts: (p) => p.type === 'task' && !!p.task.ps, onDrop: (_pt, p) => unplan(p.task) });
  const hasSources = projects.some((p) => p.sources.length);
  return (
    <div ref={ref} className={board ? 'cols tasks-drop' : 'tasks-drop'} style={board ? undefined : { minHeight: '100%' }}>
      {!board && <SourceErrors />}
      {buckets.map((b) => (
        <Bucket key={b.id} b={b} />
      ))}
      {!buckets.length && <p className="empty">{loading ? t('common.loading') : hasSources ? t('tasks.empty') : t('tasks.noSources')}</p>}
    </div>
  );
}

export function TasksToolbar() {
  const t = useT();
  const setDevice = useStore((s) => s.setDevice);
  const [filter, setFilter] = useState(false);
  const [add, setAdd] = useState(false);
  return (
    <div className="row" style={{ padding: '8px 12px 0' }}>
      <button type="button" className="btn small" onClick={() => setAdd(true)}>
        <Add16Regular /> {t('quickAdd.button')}
      </button>
      <span className="grow" />
      <IconButton label={t('filter.title')} onClick={() => setFilter(true)}>
        <Filter20Regular />
      </IconButton>
      <IconButton label={t('board.open')} onClick={() => setDevice({ board: true })}>
        <Board20Regular />
      </IconButton>
      {filter && <FilterDialog onClose={() => setFilter(false)} />}
      {add && <QuickAdd onClose={() => setAdd(false)} />}
    </div>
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
        <TasksToolbarInline />
        <IconButton label={t('board.close')} onClick={() => setDevice({ board: false })}>
          <Dismiss20Regular />
        </IconButton>
      </div>
      <TaskList board />
    </div>
  );
}

function TasksToolbarInline() {
  const t = useT();
  const [filter, setFilter] = useState(false);
  const [add, setAdd] = useState(false);
  return (
    <>
      <button type="button" className="btn small" onClick={() => setAdd(true)}>
        <Add16Regular /> {t('quickAdd.button')}
      </button>
      <IconButton label={t('filter.title')} onClick={() => setFilter(true)}>
        <Filter20Regular />
      </IconButton>
      {filter && <FilterDialog onClose={() => setFilter(false)} />}
      {add && <QuickAdd onClose={() => setAdd(false)} />}
    </>
  );
}

/** "Tonen": which calendars and projects are shown (synced settings). */
export function FilterDialog({ onClose }) {
  const t = useT();
  const calendars = useStore((s) => s.calendars);
  const settings = useStore((s) => s.settings);
  const calOn = useStore((s) => s.calOn);
  const calColor = useStore((s) => s.calColor);
  const updateSettings = useStore((s) => s.updateSettings);
  const loadEvents = useStore((s) => s.loadEvents);
  return (
    <Dialog title={t('filter.title')} onClose={onClose} labelledBy="filter-title">
      <h2 id="filter-title">{t('filter.title')}</h2>
      <fieldset className="stack" style={{ border: 0, padding: 0, margin: 0, gap: 0 }}>
        <legend className="section-title">{t('filter.calendars')}</legend>
        {calendars.map((c) => (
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
      <div className="acts">
        <button type="button" className="btn primary" onClick={onClose}>
          {t('common.done')}
        </button>
      </div>
    </Dialog>
  );
}

/** "+ Taak": a new task in a Notion database or ClickUp list of a project. */
export function QuickAdd({ onClose, initialTitle = '' }) {
  const t = useT();
  const projects = useStore((s) => s.settings.projects);
  const accounts = useStore((s) => s.accounts);
  const createTask = useStore((s) => s.createTask);
  const options = projects.flatMap((p) => p.sources.map((src, i) => ({ p, src, i })).filter((o) => accounts[o.src.type]?.connected && (o.src.type === 'notion' || o.src.level === 'list')));
  const [choice, setChoice] = useState(options.length ? `${options[0].p.id}#${options[0].i}` : '');
  const [title, setTitle] = useState(initialTitle);
  const [deadline, setDeadline] = useState('');
  const [busy, setBusy] = useState(false);
  const submit = async (e) => {
    e.preventDefault();
    const [projectId, i] = choice.split('#');
    setBusy(true);
    const ok = await createTask({ projectId, sourceIndex: Number(i), title, deadline: deadline || null });
    setBusy(false);
    if (ok) onClose();
  };
  return (
    <Dialog title={t('quickAdd.title')} onClose={onClose} labelledBy="qa-title">
      <form className="stack" onSubmit={submit}>
        <h2 id="qa-title">{t('quickAdd.title')}</h2>
        {!options.length ? (
          <p className="muted">{t('quickAdd.noTarget')}</p>
        ) : (
          <>
            <Field label={t('quickAdd.where')}>
              <select className="input" value={choice} onChange={(e) => setChoice(e.target.value)}>
                {options.map((o) => (
                  <option key={`${o.p.id}#${o.i}`} value={`${o.p.id}#${o.i}`}>
                    {o.p.name}: {o.src.title || t(`service.${o.src.type}`)}
                  </option>
                ))}
              </select>
            </Field>
            <Field label={t('task.title')}>
              <input className="input" value={title} onChange={(e) => setTitle(e.target.value)} required />
            </Field>
            <Field label={t('task.deadline')}>
              <input className="input" type="date" value={deadline} onChange={(e) => setDeadline(e.target.value)} />
            </Field>
          </>
        )}
        <div className="acts">
          <button type="button" className="btn subtle" onClick={onClose}>
            {t('common.cancel')}
          </button>
          <button type="submit" className="btn primary" disabled={!options.length || !title.trim() || busy}>
            {t('quickAdd.add')}
          </button>
        </div>
      </form>
    </Dialog>
  );
}
