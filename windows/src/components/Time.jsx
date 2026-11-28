// Tijd: the running timer, a new timer, the day's entries, and the stop dialog when Notion needs
// an opdracht or a description first.
import { useEffect, useState } from 'react';
import { Delete16Regular, ErrorCircle16Regular, Play16Filled, Stop16Filled, Timer20Regular } from '@fluentui/react-icons';
import { useStore } from '../store/useStore.js';
import { clock, sameDay } from '../lib/dates.js';
import { Dialog, Field, IconButton, capitalize, fmtTime, useDuration, useLocale, useT } from './ui.jsx';
import { startAt } from '../lib/timeTracking.js';

export function TimerChip() {
  const t = useT();
  const running = useStore((s) => s.entries.find((e) => e.running));
  const stopTimer = useStore((s) => s.stopTimer);
  const openPanel = useStore((s) => s.openPanel);
  const canTrack = useStore((s) => s.accounts.notion.connected && s.settings.projects.some((p) => p.time));
  const [, tick] = useState(0);
  useEffect(() => {
    if (!running) return undefined;
    const id = setInterval(() => tick((n) => n + 1), 1000);
    return () => clearInterval(id);
  }, [running]);
  if (!running) {
    // No timer running: a new one is always one click away in the top bar.
    return canTrack ? (
      <IconButton label={t('timer.new')} onClick={() => openPanel({ type: 'newTimer' })}>
        <Timer20Regular />
      </IconButton>
    ) : null;
  }
  return (
    <div className="timer-chip" role="timer" aria-label={t('timer.running')}>
      <span className="pulse" aria-hidden="true" />
      <button type="button" className="btn subtle small ellipsis" style={{ padding: 0, minHeight: 24 }} onClick={() => openPanel({ type: 'time', id: running.id })}>
        <span className="ellipsis hide-phone" style={{ maxWidth: 140 }}>{running.description || t('timer.noDescription')}</span>
        <span>{clock(Date.now() - running.start.getTime())}</span>
      </button>
      <IconButton label={t('timer.stop')} onClick={() => stopTimer(running)}>
        <Stop16Filled />
      </IconButton>
    </div>
  );
}

export function TimePane() {
  const t = useT();
  const locale = useLocale();
  const dur = useDuration();
  const entries = useStore((s) => s.entries);
  const timeErrors = useStore((s) => s.timeErrors);
  const projects = useStore((s) => s.settings.projects);
  const notion = useStore((s) => s.accounts.notion.connected);
  const openPanel = useStore((s) => s.openPanel);
  const anchor = useStore((s) => s.device.anchor);
  const day = new Date(`${anchor}T00:00:00`);
  const timeProjects = projects.filter((p) => p.time);
  const list = entries.filter((e) => e.start && sameDay(e.start, day)).sort((a, b) => a.start - b.start);
  const total = list.reduce((m, e) => m + ((e.end || (e.running ? new Date() : e.start)) - e.start) / 60000, 0);
  if (!notion || !timeProjects.length) return <p className="empty">{t('time.notSetUp')}</p>;
  return (
    <div className="stack">
      <button type="button" className="btn primary" onClick={() => openPanel({ type: 'newTimer' })}>
        <Play16Filled /> {t('timer.new')}
      </button>
      {Object.entries(timeErrors).map(([pid, err]) => (
        <div key={pid} className="error-line">
          <ErrorCircle16Regular aria-hidden="true" style={{ flex: 'none', marginTop: 2 }} />
          {t('time.loadError', { project: (projects.find((p) => p.id === pid) || {}).name || '', error: err })}
        </div>
      ))}
      <div className="row">
        <h3 className="grow" style={{ fontSize: 14 }}>{capitalize(day.toLocaleDateString(locale, { weekday: 'long', day: 'numeric', month: 'long' }))}</h3>
        <span className="muted">{dur(total)}</span>
      </div>
      {list.length ? (
        <div className="list">
          {list.map((e) => {
            const p = projects.find((x) => x.id === e.projectId);
            return (
              <button key={e.id} type="button" className="list-row result" onClick={() => openPanel({ type: 'time', id: e.id })}>
                <span className="sq" style={{ '--c': p ? p.color : undefined }} aria-hidden="true" />
                <span className="grow ellipsis">{e.description || t('timer.noDescription')}</span>
                <span className="muted small">
                  {fmtTime(e.start, locale)}–{e.end ? fmtTime(e.end, locale) : t('timer.now')}
                </span>
              </button>
            );
          })}
        </div>
      ) : (
        <p className="empty">{t('time.none')}</p>
      )}
    </div>
  );
}

/** Opdracht options for a project's time database (active pages of the related database). */
export function useOpdrachtOptions(project) {
  const schemaFor = useStore((s) => s.schemaFor);
  const notionOptions = useStore((s) => s.notionOptions);
  const [options, setOptions] = useState(null);
  useEffect(() => {
    let live = true;
    setOptions(null);
    (async () => {
      if (!project || !project.time || !project.time.opdracht) return setOptions([]);
      try {
        const schema = await schemaFor(project.time.db);
        const rel = schema.props.find((x) => x.name === project.time.opdracht);
        const list = rel && rel.relationDb ? await notionOptions(rel.relationDb) : [];
        if (live) setOptions(list);
      } catch {
        if (live) setOptions([]);
      }
    })();
    return () => {
      live = false;
    };
  }, [project, schemaFor, notionOptions]);
  return options;
}

export function NewTimerDialog({ onClose, task = null }) {
  const t = useT();
  const allProjects = useStore((s) => s.settings.projects);
  const projects = allProjects.filter((p) => p.time);
  const startTimer = useStore((s) => s.startTimer);
  const [projectId, setProjectId] = useState((task && projects.some((p) => p.id === task.projectId) && task.projectId) || (projects[0] || {}).id || '');
  const [description, setDescription] = useState(task ? task.title : '');
  const [opdracht, setOpdracht] = useState('');
  const [since, setSince] = useState('');
  const project = projects.find((p) => p.id === projectId);
  const options = useOpdrachtOptions(project);
  const submit = async (e) => {
    e.preventDefault();
    if (await startTimer({ projectId, description, task, start: since ? startAt(since) : null, opdrachtId: opdracht || (options && options.length === 1 ? options[0].id : null) })) onClose();
  };
  return (
    <Dialog title={t('timer.new')} onClose={onClose} labelledBy="nt-title">
      <form className="stack" onSubmit={submit}>
        <h2 id="nt-title">{t('timer.new')}</h2>
        <Field label={t('time.description')}>
          <input className="input" value={description} onChange={(e) => setDescription(e.target.value)} />
        </Field>
        <Field label={t('task.project')}>
          <select className="input" value={projectId} onChange={(e) => setProjectId(e.target.value)}>
            {projects.map((p) => (
              <option key={p.id} value={p.id}>
                {p.name}
              </option>
            ))}
          </select>
        </Field>
        <Field label={t('timer.startedAt')} hint={t('timer.startedAtHint')}>
          <input className="input" style={{ width: 'auto', alignSelf: 'flex-start' }} type="time" step="300" value={since} onChange={(e) => setSince(e.target.value)} />
        </Field>
        {project && project.time.opdracht && (
          <Field label={t('time.opdracht')}>
            <select className="input" value={opdracht} onChange={(e) => setOpdracht(e.target.value)} disabled={!options}>
              <option value="">{options ? t('time.opdrachtLater') : t('common.loading')}</option>
              {(options || []).map((o) => (
                <option key={o.id} value={o.id}>
                  {o.title}
                </option>
              ))}
            </select>
          </Field>
        )}
        <div className="acts">
          <button type="button" className="btn subtle" onClick={onClose}>
            {t('common.cancel')}
          </button>
          <button type="submit" className="btn primary" disabled={!projectId}>
            <Play16Filled /> {t('timer.start')}
          </button>
        </div>
      </form>
    </Dialog>
  );
}

export function StopDialog({ entry, end = null, onClose }) {
  const t = useT();
  const project = useStore((s) => s.settings.projects.find((p) => p.id === entry.projectId));
  const stopTimer = useStore((s) => s.stopTimer);
  const deleteEntry = useStore((s) => s.deleteEntry);
  const [description, setDescription] = useState(entry.description);
  const [opdracht, setOpdracht] = useState(entry.opdrachtIds[0] || '');
  const options = useOpdrachtOptions(project);
  const needDesc = project && project.time.descriptionRequired;
  const submit = async (e) => {
    e.preventDefault();
    if (await stopTimer(entry, { description, opdrachtId: opdracht || null, end })) onClose();
  };
  return (
    <Dialog title={t('timer.stopTitle')} onClose={onClose} labelledBy="st-title">
      <form className="stack" onSubmit={submit}>
        <h2 id="st-title">{t('timer.stopTitle')}</h2>
        <p className="muted" style={{ margin: 0 }}>{t('timer.stopNeeds')}</p>
        <Field label={t('time.description')}>
          <input className="input" value={description} onChange={(e) => setDescription(e.target.value)} required={needDesc} />
        </Field>
        {project && project.time.opdracht && (
          <Field label={t('time.opdracht')}>
            <select className="input" value={opdracht} onChange={(e) => setOpdracht(e.target.value)} required>
              <option value="">{options ? t('time.chooseOpdracht') : t('common.loading')}</option>
              {(options || []).map((o) => (
                <option key={o.id} value={o.id}>
                  {o.title}
                </option>
              ))}
            </select>
          </Field>
        )}
        <div className="acts">
          <button type="button" className="btn subtle danger" onClick={async () => (await deleteEntry(entry)) && onClose()}>
            <Delete16Regular /> {t('timer.discard')}
          </button>
          <span className="grow" />
          <button type="button" className="btn subtle" onClick={onClose}>
            {t('common.cancel')}
          </button>
          <button type="submit" className="btn primary">
            <Stop16Filled /> {t('timer.stop')}
          </button>
        </div>
      </form>
    </Dialog>
  );
}
