// Tijd: the running timer, the day's entries, the new-timer form (shown by "+") and the stop panel
// when Notion needs an opdracht or a description first.
import { useEffect, useState } from 'react';
import { ArrowClockwise20Regular, Delete16Regular, ErrorCircle16Regular, FullScreenMaximize20Regular, Open16Regular, Play16Filled, Stop16Filled } from '@fluentui/react-icons';
import { LAST_TIME_PROJECT_KEY, useStore } from '../store/useStore.js';
import { clock, sameDay } from '../lib/dates.js';
import { Field, IconButton, PanelActions, PanelForm, PlaceIcon, SidePanel, capitalize, fmtShortDate, fmtTime, useDuration, useLocale, useT } from './ui.jsx';
import { currentRunning, runningTimers, startAt } from '../lib/timeTracking.js';
import { groupByProject } from '../lib/timeGroups.js';
import { canTrackTime } from '../lib/newKinds.js';
import { initialExtraValues, missingRequired } from '../lib/extraFields.js';
import { ExtraFields, useExtraDefs } from './ExtraFields.jsx';

/** The running timer in the top bar (description, clock, stop). Nothing when no timer runs: "+" starts one. */
export function TimerChip() {
  const t = useT();
  const running = useStore((s) => currentRunning(s.entries, s.activeTimerId));
  const stopTimer = useStore((s) => s.stopTimer);
  const openPanel = useStore((s) => s.openPanel);
  const [, tick] = useState(0);
  useEffect(() => {
    if (!running) return undefined;
    const id = setInterval(() => tick((n) => n + 1), 1000);
    return () => clearInterval(id);
  }, [running]);
  if (!running) return null;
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

/** The entries as one list, or (the "Per project" switch) one block per project with its name, colour and total. */
function EntryGroups({ entries, grouped, render }) {
  const t = useT();
  const dur = useDuration();
  const projects = useStore((s) => s.settings.projects);
  if (!grouped) return <div className="list">{entries.map(render)}</div>;
  return (
    <div className="stack" style={{ gap: 10 }}>
      {groupByProject(entries, projects).map((g) => {
        const name = g.project ? g.project.name : t('slot.noProject');
        return (
          <section key={g.projectId || 'none'} className="bucket" aria-label={name}>
            <h3>
              <span className="sq" style={{ '--c': g.project ? g.project.color : undefined }} aria-hidden="true" />
              <span className="grow ellipsis">{name}</span>
              <span className="muted">{dur(g.minutes)}</span>
            </h3>
            <div className="list">{g.entries.map(render)}</div>
          </section>
        );
      })}
    </div>
  );
}

/** The "Per project" switch (synced setting groupByProject) above the lists of entries. */
function GroupSwitch() {
  const t = useT();
  const on = useStore((s) => s.settings.groupByProject);
  const updateSettings = useStore((s) => s.updateSettings);
  return (
    <label className="check" style={{ alignSelf: 'flex-start' }}>
      <input type="checkbox" checked={on} onChange={(e) => updateSettings((x) => ({ ...x, groupByProject: e.target.checked }))} />
      {t('time.groupByProject')}
    </label>
  );
}

export function TimePane({ mini = false }) {
  const t = useT();
  const locale = useLocale();
  const dur = useDuration();
  const notionEntries = useStore((s) => s.entries);
  const togglEntries = useStore((s) => s.togglEntries);
  const notionErrors = useStore((s) => s.timeErrors);
  const togglErrors = useStore((s) => s.togglErrors);
  const projects = useStore((s) => s.settings.projects);
  const notion = useStore((s) => s.accounts.notion.connected);
  const toggl = useStore((s) => !!s.accounts.toggl?.connected);
  const openPanel = useStore((s) => s.openPanel);
  const grouped = useStore((s) => s.settings.groupByProject);
  const anchor = useStore((s) => s.device.anchor);
  const day = new Date(`${anchor}T00:00:00`);
  // Timers need a Notion time database; Toggl Track projects are only shown.
  const timers = notion && projects.some((p) => p.time);
  const togglOn = toggl && projects.some((p) => p.toggl);
  const timeErrors = { ...notionErrors, ...togglErrors };
  const list = [...notionEntries, ...togglEntries].filter((e) => e.start && sameDay(e.start, day)).sort((a, b) => a.start - b.start);
  const total = list.reduce((m, e) => m + ((e.end || (e.running ? new Date() : e.start)) - e.start) / 60000, 0);
  if (!timers && !togglOn) return <p className="empty">{t('time.notSetUp')}</p>;
  return (
    <div className="stack">
      {Object.entries(timeErrors).map(([pid, err]) => (
        <div key={pid} className="error-line">
          <ErrorCircle16Regular aria-hidden="true" style={{ flex: 'none', marginTop: 2 }} />
          {t('time.loadError', { project: (projects.find((p) => p.id === pid) || {}).name || '', error: err })}
        </div>
      ))}
      <RunningTimers />
      <GroupSwitch />
      {!mini && (
        <>
          <div className="row">
            <h3 className="grow" style={{ fontSize: 14 }}>{capitalize(day.toLocaleDateString(locale, { weekday: 'long', day: 'numeric', month: 'long' }))}</h3>
            <span className="muted">{dur(total)}</span>
          </div>
          {list.length ? (
            <EntryGroups
              entries={list}
              grouped={grouped}
              render={(e) => {
                const p = projects.find((x) => x.id === e.projectId);
                return (
                  <button key={e.id} type="button" className="list-row result" onClick={() => openPanel({ type: 'time', id: e.id })}>
                    <span className="sq" style={{ '--c': p ? p.color : undefined }} aria-hidden="true" />
                    <span className="grow ellipsis">{e.description || t('timer.noDescription')}</span>
                    {e.source === 'toggl' && <PlaceIcon place="toggl" />}
                    <span className="muted small">
                      {fmtTime(e.start)}–{e.end ? fmtTime(e.end) : t('timer.now')}
                    </span>
                  </button>
                );
              }}
            />
          ) : (
            <p className="empty">{t('time.none')}</p>
          )}
        </>
      )}
      <RecentEntries />
    </div>
  );
}

/** "Lopende timers": every running entry (any day, any project) when more than one runs, as Time Tracker. */
function RunningTimers() {
  const t = useT();
  const locale = useLocale();
  const entries = useStore((s) => s.entries);
  const activeTimerId = useStore((s) => s.activeTimerId);
  const projects = useStore((s) => s.settings.projects);
  const showNotionLink = useStore((s) => s.settings.showNotionLink);
  const showArchiveAction = useStore((s) => s.settings.showArchiveAction);
  const { stopTimer, deleteEntry, continueHere, platform } = useStore.getState();
  const list = runningTimers(entries);
  const current = currentRunning(entries, activeTimerId);
  if (list.length < 2) return null;
  return (
    <section className="stack" style={{ gap: 8 }} aria-labelledby="running-title">
      <h3 id="running-title" style={{ fontSize: 14 }}>{t('time.runningList')}</h3>
      <div className="list">
        {list.map((e) => {
          const p = projects.find((x) => x.id === e.projectId);
          const title = e.description || t('timer.noDescription');
          const here = current && current.id === e.id;
          return (
            <div key={e.id} className="list-row">
              <span className="sq" style={{ '--c': p ? p.color : undefined }} aria-hidden="true" />
              <button type="button" className="result grow" style={{ padding: '4px 0', minWidth: 0 }} onClick={() => continueHere(e)} title={here ? t('timer.thisDevice') : t('timer.continueHere')}>
                <span className="stack grow" style={{ gap: 0, minWidth: 0 }}>
                  <span className="ellipsis">{title}</span>
                  <span className="muted small ellipsis">
                    {p ? p.name : ''} · {sameDay(e.start, new Date()) ? '' : `${fmtShortDate(e.start, locale)} `}
                    {fmtTime(e.start)}
                    {here ? ` · ${t('timer.thisDevice')}` : ''}
                  </span>
                </span>
              </button>
              {showNotionLink && e.url && (
                <IconButton label={t('task.openNotion')} onClick={() => platform.openExternal(e.url)}>
                  <Open16Regular />
                </IconButton>
              )}
              {showArchiveAction && (
                <IconButton label={t('timer.discard')} className="icon-btn danger" onClick={() => deleteEntry(e)}>
                  <Delete16Regular />
                </IconButton>
              )}
              <IconButton label={t('timer.stopThis', { title })} onClick={() => stopTimer(e)}>
                <Stop16Filled />
              </IconButton>
            </div>
          );
        })}
      </div>
    </section>
  );
}

/** "Recent": the last 15 stopped entries over all time projects, each with ▶ (start again with the same details). */
function RecentEntries() {
  const t = useT();
  const locale = useLocale();
  const recent = useStore((s) => s.recent);
  const grouped = useStore((s) => s.settings.groupByProject);
  const projects = useStore((s) => s.settings.projects);
  const showNotionLink = useStore((s) => s.settings.showNotionLink);
  const showArchiveAction = useStore((s) => s.settings.showArchiveAction);
  const { restartEntry, deleteEntry, loadRecent, openPanel, platform } = useStore.getState();
  return (
    <section className="stack" style={{ gap: 8 }} aria-labelledby="recent-title">
      <h3 id="recent-title" style={{ fontSize: 14 }}>{t('time.recent')}</h3>
      {recent.error && (
        <div className="error-line" role="alert">
          <ErrorCircle16Regular aria-hidden="true" style={{ flex: 'none', marginTop: 2 }} />
          <span className="grow">{t('time.recentError')}</span>
          <button type="button" className="btn small" onClick={() => loadRecent()}>
            {t('common.retry')}
          </button>
        </div>
      )}
      {recent.list.length ? (
        <EntryGroups
          entries={recent.list}
          grouped={grouped}
          render={(e) => {
            const p = projects.find((x) => x.id === e.projectId);
            return (
              <div key={e.id} className="list-row">
                <span className="sq" style={{ '--c': p ? p.color : undefined }} aria-hidden="true" />
                <button type="button" className="result grow" style={{ padding: '4px 0', minWidth: 0 }} onClick={() => openPanel({ type: 'time', id: e.id })}>
                  <span className="stack grow" style={{ gap: 0, minWidth: 0 }}>
                    <span className="ellipsis">{e.description || t('timer.noDescription')}</span>
                    <span className="muted small ellipsis">
                      {/* Grouped, the project is the group's heading: the row keeps the room for the date and times. */}
                      {p && !grouped ? `${p.name} · ` : ''}
                      {fmtShortDate(e.start, locale)} {fmtTime(e.start)}–{e.end ? fmtTime(e.end) : ''}
                    </span>
                  </span>
                </button>
                {showNotionLink && e.url && (
                  <IconButton label={t('task.openNotion')} onClick={() => platform.openExternal(e.url)}>
                    <Open16Regular />
                  </IconButton>
                )}
                {showArchiveAction && (
                  <IconButton label={t('common.delete')} className="icon-btn danger" onClick={() => deleteEntry(e)}>
                    <Delete16Regular />
                  </IconButton>
                )}
                <IconButton label={t('timer.restart')} onClick={() => restartEntry(e)}>
                  <Play16Filled />
                </IconButton>
              </div>
            );
          }}
        />
      ) : (
        !recent.loading && !recent.error && <p className="muted small" style={{ margin: 0 }}>{t('time.recentNone')}</p>
      )}
    </section>
  );
}

/** The Windows mini timer: a small window (always on top when chosen) with only the timer, as Time Tracker. */
export function MiniTimer() {
  const t = useT();
  const running = useStore((s) => currentRunning(s.entries, s.activeTimerId));
  const project = useStore((s) => (running ? s.settings.projects.find((p) => p.id === running.projectId) : null));
  const google = useStore((s) => s.accounts.google.connected);
  const canTrack = useStore((s) => canTrackTime(s.settings.projects, s.accounts));
  const { stopTimer, openPanel, refreshNow, platform } = useStore.getState();
  const [, tick] = useState(0);
  useEffect(() => {
    if (!running) return undefined;
    const id = setInterval(() => tick((n) => n + 1), 1000);
    return () => clearInterval(id);
  }, [running]);
  return (
    <div className="mini">
      <header className="row mini-bar">
        <h1 className="grow" style={{ fontSize: 14 }}>{t('mini.open')}</h1>
        {google && (
          <IconButton label={t('common.refresh')} onClick={() => refreshNow()}>
            <ArrowClockwise20Regular />
          </IconButton>
        )}
        <IconButton label={t('mini.close')} onClick={() => platform.setMini(false)}>
          <FullScreenMaximize20Regular />
        </IconButton>
      </header>
      <div className="mini-body stack">
        {running && (
          <div className="card-s mini-clock" role="timer" aria-label={t('timer.running')}>
            <button type="button" className="result" style={{ padding: 0 }} onClick={() => openPanel({ type: 'time', id: running.id })}>
              <span className="stack grow" style={{ gap: 2, minWidth: 0 }}>
                <span className="row muted small">
                  <span className="sq" style={{ '--c': project ? project.color : undefined }} aria-hidden="true" />
                  <span className="ellipsis">{project ? project.name : ''}</span>
                </span>
                <span className="ellipsis">{running.description || t('timer.noDescription')}</span>
                <span className="mini-time">{clock(Date.now() - running.start.getTime())}</span>
              </span>
            </button>
            <button type="button" className="btn primary" onClick={() => stopTimer(running)}>
              <Stop16Filled /> {t('timer.stop')}
            </button>
          </div>
        )}
        {/* The mini window has no top bar with "+": starting a timer is here. */}
        {!running && canTrack && (
          <button type="button" className="btn primary" onClick={() => openPanel({ type: 'new', kind: 'timer' })}>
            <Play16Filled /> {t('timer.new')}
          </button>
        )}
        {google ? <TimePane mini /> : <p className="empty">{t('signin.body')}</p>}
      </div>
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
        const list = rel && rel.relationDb ? await notionOptions(rel.relationDb, project.time.acct) : [];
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

/**
 * "Nu starten": description, project, optional "Begonnen om", opdracht and extra fields. Used by
 * "+" (Timer, no time chosen) and by a task's "Timer starten" (the task filled in).
 */
export function TimerForm({ onDone, task = null }) {
  const t = useT();
  const allProjects = useStore((s) => s.settings.projects);
  const projects = allProjects.filter((p) => p.time);
  const startTimer = useStore((s) => s.startTimer);
  const storage = useStore((s) => s.platform && s.platform.storage);
  // The task's project, else the project of the last timer started on this device, else the first.
  const [projectId, setProjectId] = useState(() => {
    const last = storage && storage.get(LAST_TIME_PROJECT_KEY);
    return (task && projects.some((p) => p.id === task.projectId) && task.projectId) || (projects.some((p) => p.id === last) && last) || (projects[0] || {}).id || '';
  });
  const [description, setDescription] = useState(task ? task.title : '');
  const [opdracht, setOpdracht] = useState('');
  const [since, setSince] = useState('');
  const project = projects.find((p) => p.id === projectId);
  const options = useOpdrachtOptions(project);
  const info = useExtraDefs(projectId);
  const [extra, setExtra] = useState({});
  useEffect(() => {
    if (info) setExtra(initialExtraValues(info.defs));
  }, [info]);
  const submit = async (e) => {
    e.preventDefault();
    if (!info) return;
    if (await startTimer({ projectId, description, task, start: since ? startAt(since) : null, opdrachtId: opdracht || (options && options.length === 1 ? options[0].id : null), extraValues: extra })) onDone();
  };
  return (
    <PanelForm id="timer-form" onSubmit={submit}>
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
        <ExtraFields info={info} values={extra} onChange={(name, v) => setExtra((x) => ({ ...x, [name]: v }))} />
        <PanelActions>
          <button type="submit" form="timer-form" className="btn primary" disabled={!projectId || !info}>
            <Play16Filled /> {t('timer.start')}
          </button>
        </PanelActions>
    </PanelForm>
  );
}

/** Stop a timer that still needs a description, opdracht or required fields: a side panel, as every form. */
export function StopPanel({ entry, end = null, onClose }) {
  const t = useT();
  const project = useStore((s) => s.settings.projects.find((p) => p.id === entry.projectId));
  const stopTimer = useStore((s) => s.stopTimer);
  const deleteEntry = useStore((s) => s.deleteEntry);
  const [description, setDescription] = useState(entry.description);
  const [opdracht, setOpdracht] = useState(entry.opdrachtIds[0] || '');
  const options = useOpdrachtOptions(project);
  const info = useExtraDefs(entry.projectId);
  const [extra, setExtra] = useState(() => ({ ...(entry.extraValues || {}) }));
  // The required extra fields that were empty when the stop was asked: they stay shown while filled in.
  const [asked, setAsked] = useState(null);
  useEffect(() => {
    if (info && asked === null) {
      setExtra((x) => initialExtraValues(info.defs, x));
      setAsked(missingRequired(info.defs, entry.extraValues || {}));
    }
  }, [info, asked, entry.extraValues]);
  const missing = info ? missingRequired(info.defs, extra) : [];
  const needDesc = project && project.time.descriptionRequired;
  const submit = async (e) => {
    e.preventDefault();
    if (!info || missing.length) return;
    if (await stopTimer(entry, { description, opdrachtId: opdracht || null, end, extraValues: extra })) onClose();
  };
  return (
    <SidePanel title={t('timer.stopTitle')} onClose={onClose} autoFocus>
      <PanelForm id="stop-form" onSubmit={submit}>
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
        {asked && asked.length > 0 && <ExtraFields info={info} values={extra} only={asked} invalid={missing} onChange={(name, v) => setExtra((x) => ({ ...x, [name]: v }))} />}
        {missing.length > 0 && <p className="muted small" style={{ margin: 0 }}>{t('extra.requiredBeforeStop')}</p>}
        <PanelActions
          danger={
            <button type="button" className="btn subtle danger" onClick={async () => (await deleteEntry(entry)) && onClose()}>
              <Delete16Regular /> {t('timer.discard')}
            </button>
          }
        >
          <button type="submit" form="stop-form" className="btn primary" disabled={!info || missing.length > 0}>
            <Stop16Filled /> {t('timer.stop')}
          </button>
        </PanelActions>
      </PanelForm>
    </SidePanel>
  );
}
