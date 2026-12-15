// Tijd: the timer in the top bar, the Tijd tab (a column per project for a chosen period), the
// mini timer's list (running timers and recent entries), the new-timer form (shown by "+" and the
// Tijd tab) and the stop panel when Notion needs an opdracht or a description first.
import { TimeStats } from './StatsStrip.jsx';
import { TabBar } from './TabTop.jsx';
import { useEffect, useMemo, useRef, useState } from 'react';
import { CalendarAdd20Regular, ReOrderDotsVertical16Regular, ArrowClockwise20Regular, Delete16Regular, Delete20Regular, ErrorCircle16Regular, Filter20Filled, Filter20Regular, Filter24Regular, FullScreenMaximize20Regular, Open16Regular, Play16Filled, Stop16Filled, Timer24Regular } from '@fluentui/react-icons';
import { LAST_TIME_PROJECT_KEY, useStore } from '../store/useStore.js';
import { clock, sameDay, ymd } from '../lib/dates.js';
import { Field, FoldHeading, IconButton, PanelActions, PanelForm, PlaceIcon, SidePanel, TitleInput, fmtDate, fmtTime, useBusy, useDuration, useFolded, useLocale, useT } from './ui.jsx';
import { projectFoldKey } from '../lib/fold.js';
import { currentRunning, recentList, runningTimers, taskMissing } from '../lib/timeTracking.js';
import { timeScopeSplit } from '../lib/stats.js';
import { Select } from './Select.jsx';
import { groupByProject } from '../lib/timeGroups.js';
import { canTrackTime, timerLinkable } from '../lib/newKinds.js';
import { filterActive } from '../lib/projectFilter.js';
import { entryFacets, filterOn, passes } from '../lib/facets.js';
import { columnKey, periodChanged, periodRange, timeColumns, timeDateColumns } from '../lib/timePeriod.js';
import { invoiceScopeOn } from '../lib/filterReset.js';
import { dragSlotMinutes, weekGoals } from '../lib/weekGoal.js';
import { startDrag } from '../dnd.js';
import { periodLabel } from './TabTop.jsx';
import { TOGGL_EDIT_URL, scopeProjects, startProjectId } from '../lib/toggl.js';
import { initialExtraValues, missingRequired } from '../lib/extraFields.js';
import { ExtraFields, useExtraDefs } from './ExtraFields.jsx';
import { mergeLoadErrors, timeBoardState } from '../lib/emptyStates.js';
import { useLinkedTasks } from './Tasks.jsx';
import { FIELD_ICON } from './fieldIcons.jsx';
import { TimeFields } from './TimeFields.jsx';
import { rangeProblem } from '../lib/formState.js';
import { createdToastKey, isKeyboardClick, joinParts } from '../lib/uiHelpers.js';

/** The running timer in the top bar (description, clock, stop). Nothing when no timer runs: "+" starts one. */
export function TimerChip() {
  const t = useT();
  // Planner's own running timer, else a running Toggl timer.
  const running = useStore((s) => currentRunning(s.entries, s.activeTimerId) || s.togglEntries.find((e) => e.running) || null);
  const color = useStore((s) => (running ? (s.settings.projects.find((p) => p.id === running.projectId) || {}).color : undefined));
  const stopTimer = useStore((s) => s.stopTimer);
  const stopTogglTimer = useStore((s) => s.stopTogglTimer);
  const openPanel = useStore((s) => s.openPanel);
  const [, tick] = useState(0);
  useEffect(() => {
    if (!running) return undefined;
    const id = setInterval(() => tick((n) => n + 1), 1000);
    return () => clearInterval(id);
  }, [running]);
  if (!running) return null;
  return (
    <div className="timer-chip" role="timer" aria-label={t('timer.running')} style={{ '--c': color }}>
      <span className="pulse" aria-hidden="true" />
      <button type="button" className="btn subtle small ellipsis" style={{ padding: 0, minHeight: 24 }} onClick={() => openPanel({ type: 'time', id: running.id })}>
        <span className="ellipsis hide-phone chip-desc" style={{ maxWidth: 140 }}>{running.description || t('event.untitled')}</span>
        <span>{clock(Date.now() - running.start.getTime())}</span>
      </button>
      <IconButton label={t('timer.stop')} onClick={() => (running.source === 'toggl' ? stopTogglTimer(running) : stopTimer(running))}>
        <Stop16Filled />
      </IconButton>
    </div>
  );
}

/**
 * The entries as one list, or (the "Per project" switch) one block per project with its name, colour
 * and total; a block's heading folds it, shared with Tijd's project blocks (this device).
 */
function EntryGroups({ entries, grouped, render }) {
  const projects = useStore((s) => s.settings.projects);
  if (!grouped) return <div className="list">{entries.map(render)}</div>;
  return (
    <div className="stack" style={{ gap: 10 }}>
      {groupByProject(entries, projects).map((g) => (
        <EntryGroup key={g.projectId || 'none'} g={g} render={render} />
      ))}
    </div>
  );
}

function EntryGroup({ g, render }) {
  const t = useT();
  const dur = useDuration();
  const name = g.project ? g.project.name : t('slot.noProject');
  const key = projectFoldKey(g.projectId);
  const shut = useFolded('time', key);
  return (
    <section className={`bucket${shut ? ' collapsed' : ''}`} aria-label={name}>
      <FoldHeading list="time" foldKey={key} shut={shut}>
        <span className="sq" style={{ '--c': g.project ? g.project.color : undefined }} aria-hidden="true" />
        <span className="grow ellipsis">{name}</span>
        <span className="muted">{dur(g.minutes)}</span>
      </FoldHeading>
      {!shut && <div className="list">{g.entries.map(render)}</div>}
    </section>
  );
}

/** Time tracking is not set up: say how, with the way to Instellingen. */
function TimeSetupHint() {
  const t = useT();
  return (
    <div className="empty">
      <span className="empty-icon" aria-hidden="true">
        <Timer24Regular />
      </span>
      <p>{t('time.notSetUp')}</p>
      <button type="button" className="btn" onClick={() => useStore.getState().openPanel({ type: 'settings' })}>
        {t('settings.go')}
      </button>
    </div>
  );
}

/** The projects whose time could not be loaded; when every one failed, one message. Always one "Opnieuw proberen". */
function TimeErrors({ errors, total, onRetry }) {
  const t = useT();
  const projects = useStore((s) => s.settings.projects);
  const [busy, run] = useBusy();
  const list = Object.entries(errors).map(([pid, err]) => ({ text: t('time.loadError', { project: (projects.find((p) => p.id === pid) || {}).name || '', error: err }) }));
  if (!list.length) return null;
  const merged = mergeLoadErrors(list, total);
  return (
    <div className="error-line load-errors" role="alert">
      <ErrorCircle16Regular aria-hidden="true" style={{ flex: 'none', marginTop: 2 }} />
      <span className="grow stack" style={{ gap: 2 }}>{merged.all ? t('time.allFailed') : merged.errors.map((e) => <span key={e.text}>{e.text}</span>)}</span>
      <button type="button" className="btn small" disabled={busy} aria-busy={busy || undefined} onClick={() => run(onRetry)}>
        {t('common.retry')}
      </button>
    </div>
  );
}

export function TimePane() {
  const notionErrors = useStore((s) => s.timeErrors);
  const togglErrors = useStore((s) => s.togglErrors);
  const projects = useStore((s) => s.settings.projects);
  const notion = useStore((s) => s.accounts.notion.connected);
  const toggl = useStore((s) => !!s.accounts.toggl?.connected);
  // Timers need a Notion time database; Toggl Track projects are only shown.
  const timers = notion && projects.some((p) => p.time);
  const togglOn = toggl && projects.some((p) => p.toggl);
  const timeErrors = { ...notionErrors, ...togglErrors };
  if (!timers && !togglOn) return <TimeSetupHint />;
  return (
    <div className="stack">
      <TimeErrors errors={timeErrors} total={projects.filter((p) => p.time || p.toggl).length} onRetry={() => useStore.getState().loadTime({ fresh: true })} />
      <RunningTimers />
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
          const title = e.description || t('event.untitled');
          const here = current && current.id === e.id;
          return (
            <div key={e.id} className="list-row">
              <span className="sq" style={{ '--c': p ? p.color : undefined }} aria-hidden="true" />
              <button type="button" className="result grow" style={{ padding: '4px 0', minWidth: 0 }} onClick={() => continueHere(e)} title={here ? t('timer.thisDevice') : t('timer.continueHere')}>
                <span className="stack grow" style={{ gap: 0, minWidth: 0 }}>
                  <span className="ellipsis">{title}</span>
                  <span className="muted small ellipsis">
                    {joinParts([p ? p.name : '', `${sameDay(e.start, new Date()) ? '' : `${fmtDate(e.start, locale)} `}${fmtTime(e.start)}`, here ? t('timer.thisDevice') : ''])}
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

/**
 * "Recent": the last 15 stopped entries over all time projects and Toggl Track, without the projects
 * the Tijd filter hides. A Notion entry has ▶ (start again with the same details); a Toggl Track
 * entry has ▶ only when its project also has a Notion time database (timers start in Notion).
 */
function RecentEntries() {
  const t = useT();
  const locale = useLocale();
  const recent = useStore((s) => s.recent);
  const togglEntries = useStore((s) => s.togglEntries);
  const hidden = useStore((s) => s.device.timeHidden);
  const list = useMemo(() => recentList(recent.list, togglEntries, hidden), [recent.list, togglEntries, hidden]);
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
      {list.length ? (
        <EntryGroups
          entries={list}
          grouped={grouped}
          render={(e) => {
            const p = projects.find((x) => x.id === e.projectId);
            const isToggl = e.source === 'toggl';
            return (
              <div key={e.id} className="list-row">
                <span className="sq" style={{ '--c': p ? p.color : undefined }} aria-hidden="true" />
                <button type="button" className="result grow" style={{ padding: '4px 0', minWidth: 0 }} onClick={() => openPanel({ type: 'time', id: e.id })}>
                  <span className="stack grow" style={{ gap: 0, minWidth: 0 }}>
                    <span className="row" style={{ gap: 4, minWidth: 0 }}>
                      <span className="ellipsis">{e.description || t('event.untitled')}</span>
                      {isToggl && <PlaceIcon place="toggl" />}
                    </span>
                    <span className="muted small ellipsis">
                      {/* Grouped, the project is the group's heading: the row keeps the room for the date and times. */}
                      {joinParts([p && !grouped ? p.name : '', `${fmtDate(e.start, locale)} ${fmtTime(e.start)}–${e.end ? fmtTime(e.end) : ''}`])}
                    </span>
                  </span>
                </button>
                {showNotionLink && e.url && !isToggl && (
                  <IconButton label={t('task.openNotion')} onClick={() => platform.openExternal(e.url)}>
                    <Open16Regular />
                  </IconButton>
                )}
                {showArchiveAction && !isToggl && (
                  <IconButton label={t('common.delete')} className="icon-btn danger" onClick={() => deleteEntry(e)}>
                    <Delete16Regular />
                  </IconButton>
                )}
                {(!isToggl || (p && p.time)) && (
                  <IconButton label={t('timer.restart')} onClick={() => restartEntry(e)}>
                    <Play16Filled />
                  </IconButton>
                )}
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

/** Tijd's filter button, at the end of the list's row (as Taken's and Routines'). */
export function TimeFilterButton() {
  const t = useT();
  const period = useStore((s) => s.device.timePeriod);
  const openPanel = useStore((s) => s.openPanel);
  const projects = useStore((s) => s.settings.projects);
  const hidden = useStore((s) => s.device.timeHidden);
  const facetFilter = useStore((s) => s.device.timeFilter);
  // Niet gefactureerd is a filter too (it left the list's top, Wim 2026-12-15).
  const uninvoiced = useStore((s) => invoiceScopeOn(s.device, s.settings.projects));
  const active = filterActive(hidden, projects) || filterOn(facetFilter) || periodChanged(period) || uninvoiced;
  const title = t('filter.time');
  return (
    <IconButton label={active ? t('filter.activeLabel', { title }) : title} className={`icon-btn${active ? ' has-dot' : ''}`} onClick={() => openPanel({ type: 'timeFilter' })}>
      {active ? <Filter20Filled /> : <Filter20Regular />}
    </IconButton>
  );
}

/** One entry of a Tijd column: description and where it is kept, date and times, duration, actions. */
function TimeCard({ e, color }) {
  const t = useT();
  const locale = useLocale();
  const dur = useDuration();
  const now = useStore((s) => s.now);
  const project = useStore((s) => s.settings.projects.find((p) => p.id === e.projectId));
  const showNotionLink = useStore((s) => s.settings.showNotionLink);
  const showArchiveAction = useStore((s) => s.settings.showArchiveAction);
  const { restartEntry, deleteEntry, deleteTogglEntry, stopTimer, stopTogglTimer, startTogglTimer, openPanel, platform } = useStore.getState();
  const isToggl = e.source === 'toggl';
  const title = e.description || t('event.untitled');
  const end = e.end || (e.running ? new Date(now) : null);
  const minutes = end ? (end - e.start) / 60000 : 0;
  return (
    <div className={`card time-card${e.running ? ' running' : ''}`} style={{ '--c': color }}>
      <span className="bar" aria-hidden="true" />
      <button type="button" className="body" onClick={() => openPanel({ type: 'time', id: e.id })}>
        <div className="ttl">
          <span className="ellipsis">{title}</span>
          <span className="dur">{dur(minutes)}</span>
        </div>
        <div className="meta">
          <PlaceIcon place={isToggl ? 'toggl' : 'notion'} />
          <span className="ellipsis">
            {fmtDate(e.start, locale)} {fmtTime(e.start)}–{e.running ? t('time.now') : e.end ? fmtTime(e.end) : ''}
          </span>
        </div>
      </button>
      <div className="acts">
        {showNotionLink && (isToggl ? (
          <IconButton label={t('toggl.open')} onClick={() => platform.openExternal(TOGGL_EDIT_URL)}>
            <Open16Regular />
          </IconButton>
        ) : (
          e.url && (
            <IconButton label={t('task.openNotion')} onClick={() => platform.openExternal(e.url)}>
              <Open16Regular />
            </IconButton>
          )
        ))}
        {showArchiveAction && (
          <IconButton label={t('common.delete')} className="icon-btn danger" onClick={() => (isToggl ? deleteTogglEntry(e) : deleteEntry(e))}>
            <Delete16Regular />
          </IconButton>
        )}
        {e.running ? (
          <IconButton label={t('timer.stopThis', { title })} onClick={() => (isToggl ? stopTogglTimer(e) : stopTimer(e))}>
            <Stop16Filled />
          </IconButton>
        ) : (
          (!isToggl || (project && project.toggl)) && (
            <IconButton label={t('timer.restart')} onClick={() => (isToggl ? startTogglTimer({ projectId: e.projectId, description: e.description, togglProjectId: e.togglProjectId, taskId: e.togglTaskId, billable: typeof e.billable === 'boolean' ? e.billable : undefined }) : restartEntry(e))}>
              <Play16Filled />
            </IconButton>
          )
        )}
      </div>
    </div>
  );
}

/**
 * Tijd's entries for the chosen period, for the board and for the list beside the calendar: `strip`
 * (the summary) and `list` (with Niet gefactureerd too), and `goals`: the weekly goals of the
 * projects (lib/weekGoal.js), counted over all their time whatever the filter shows.
 */
function useTimeData() {
  const board = useStore((s) => s.timeBoard);
  const live = useStore((s) => s.entries);
  const togglLive = useStore((s) => s.togglEntries);
  const recent = useStore((s) => s.recent.list);
  const projects = useStore((s) => s.settings.projects);
  const facetFilter = useStore((s) => s.device.timeFilter);
  const showInvoiced = useStore((s) => s.device.timeInvoiced !== false);
  const period = useStore((s) => s.device.timePeriod);
  const weekStart = useStore((s) => s.settings.weekStart);
  const now = useStore((s) => s.now);
  const events = useStore((s) => s.events);
  const loaded = useStore((s) => s.loadedRange);
  const loadTimeBoard = useStore((s) => s.loadTimeBoard);
  const linked = useLinkedTasks();
  // A start, stop, edit or delete reloads "Recent": the period follows.
  useEffect(() => {
    loadTimeBoard();
  }, [recent, loadTimeBoard]);
  const range = periodRange(period, new Date(now), weekStart);
  const from = range.from.getTime();
  const to = range.to.getTime();
  // What this device just changed (the calendar's entries, Toggl's list) wins over the period's copy.
  const all = useMemo(() => {
    const byId = new Map(board.entries.map((e) => [e.id, e]));
    for (const e of [...live, ...togglLive]) if (byId.has(e.id) || e.running || (e.start >= from && e.start < to)) byId.set(e.id, e);
    return [...byId.values()];
  }, [board.entries, live, togglLive, from, to]);
  // The summary leaves out only Niet gefactureerd / Alle; the list follows it too (owner, 2026-12-15).
  const { strip, list } = useMemo(() => timeScopeSplit(all.filter((e) => passes(e, facetFilter, (x) => entryFacets(x, linked))), showInvoiced), [all, facetFilter, linked, showInvoiced]);
  const goals = useMemo(() => {
    const at = new Date(now);
    const args = { from: new Date(from), to: new Date(to), now: at };
    const minutes = Object.fromEntries(timeColumns({ entries: all, projects, ...args }).columns.filter((c) => c.projectId).map((c) => [c.projectId, c.minutes]));
    return { minutes, ...weekGoals({ projects, minutes, events, period, loaded, ...args }) };
  }, [all, projects, events, period, loaded, from, to, now]);
  return { board, strip, list, goals, from: range.from, to: range.to, period, projects, weekStart, now, loadTimeBoard };
}

/** The goal's bar: tracked (solid), planned in time slots (striped), the rest still to plan. */
export function GoalBar({ row, color }) {
  return (
    <span className="goal-bar" aria-hidden="true" style={{ '--c': color }}>
      <span className="done" style={{ width: `${row.barDone * 100}%` }} />
      <span className="planned" style={{ width: `${row.barPlanned * 100}%` }} />
    </span>
  );
}

/** A goal in words: "13 u 30 te presteren · 4 u 30 in te plannen", "… · alles ingepland" or "Doel gehaald · 30 min extra". */
export function goalText(t, dur, row) {
  if (row.state === 'done') return joinParts([t('goal.done'), row.extra >= 1 ? t('goal.extra', { d: dur(row.extra) }) : '']);
  const left = t('goal.left', { d: dur(row.left) });
  if (row.past || row.toPlan == null) return left;
  return joinParts([left, row.state === 'planned' ? t('goal.allPlanned') : t('goal.toPlan', { d: dur(row.toPlan) })]);
}

/**
 * The Tijd board: a column per project with time tracking (as the Taken board's columns), each with
 * its total for the chosen period (and its weekly goal) and its entries, newest first; the grand
 * total in the summary on top.
 */
export function TimeBoard() {
  const t = useT();
  const dur = useDuration();
  const { board, strip, list: merged, goals, from, to, projects, weekStart, now, loadTimeBoard } = useTimeData();
  const hidden = useStore((s) => s.device.timeHidden);
  const facetFilter = useStore((s) => s.device.timeFilter);
  const showInvoiced = useStore((s) => s.device.timeInvoiced !== false);
  const notionErrors = useStore((s) => s.timeErrors);
  const group = useStore((s) => s.device.timeGroup);
  const collapsed = useStore((s) => s.device.timeCollapsed) || [];
  // Per project or by date (this device, Wim 2026-12-07, #170).
  const args = { entries: merged, projects, hidden, from, to, now: new Date(now), weekStart };
  const { columns } = group === 'date' ? timeDateColumns(args) : timeColumns(args);
  const errors = { ...notionErrors, ...board.errors };
  const tracked = projects.filter((p) => p.time || p.toggl);
  const filtersOn = filterActive(hidden, projects) || filterOn(facetFilter) || !showInvoiced;
  // Only when no column has an entry: why there is nothing to see.
  const state = columns.some((c) => c.entries.length) ? null : timeBoardState({ tracking: tracked.length > 0, loading: board.loading, filtersOn });
  const stats = state !== 'setup' ? <TimeStats entries={strip} /> : null;
  return (
    <div className="board-view">
      {/* No start button of its own: the top bar's "+" opens Nieuw on Timer here (Wim, 2026-12-11).
          The total is the summary's (Wim, 2026-12-14: it was shown twice). */}
      <TabBar tab="time">{state !== 'setup' && <TimeFilterButton />}</TabBar>
      <div className="board-body">
        <TimeErrors errors={errors} total={tracked.length} onRetry={() => Promise.all([useStore.getState().loadTime({ fresh: true }), loadTimeBoard({ force: true })])} />
        {/* More than one timer runs: "Lopende timers" on top, as on the phone and in the mini timer. */}
        <RunningTimers />
        {stats}
        {/* Only with several goals: one project's own line already says it. */}
        {state !== 'setup' && goals.total && Object.keys(goals.rows).length > 1 && goals.total.left > 0 && (
          <p className="goal-total">{goalText(t, dur, { ...goals.total, state: goals.total.left <= 0 ? 'done' : goals.total.toPlan === 0 ? 'planned' : 'open', extra: 0 })}</p>
        )}
        {state === 'setup' ? (
          <TimeSetupHint />
        ) : state === 'filtered' ? (
          <div className="empty">
            <span className="empty-icon" aria-hidden="true">
              <Filter24Regular />
            </span>
            <p>{t('time.filtered')}</p>
            <button type="button" className="btn" onClick={() => useStore.getState().setDevice({ timeHidden: [], timeFilter: {}, timeInvoiced: true })}>
              {t('filter.clear')}
            </button>
          </div>
        ) : (
          <div className="cols">
            {columns.map((c) => {
              const name = c.bucket ? t(`timeBucket.${c.bucket}`) : c.project ? c.project.name : t('slot.noProject');
              const key = columnKey(c);
              const shut = collapsed.includes(key);
              const goal = c.projectId && !c.bucket ? goals.rows[c.projectId] : null;
              // By date a block mixes projects: each entry keeps its own project's colour.
              const colorOf = (e) => (c.bucket ? projects.find((p) => p.id === e.projectId)?.color : c.project ? c.project.color : undefined);
              return (
                <section key={key} className={`bucket${shut ? ' collapsed' : ''}`} aria-label={`${name}, ${dur(c.minutes)}`}>
                  {/* A tap on the heading folds the block shut or open (this device, #170), as in Taken and Routines. */}
                  <FoldHeading list="time" foldKey={key} shut={shut}>
                    {!c.bucket && <span className="sq" style={{ '--c': c.project ? c.project.color : undefined }} aria-hidden="true" />}
                    <span className="grow ellipsis">{name}</span>
                    {c.entries.length > 0 && (
                      <span className="count" aria-hidden="true">
                        {c.entries.length}
                      </span>
                    )}
                    <span className="col-total">{goal ? t('goal.of', { a: dur(c.minutes), b: dur(goal.goal) }) : dur(c.minutes)}</span>
                  </FoldHeading>
                  {goal && (
                    <div className="goal-line">
                      <GoalBar row={goal} color={c.project.color} />
                      <span className="muted small">{goalText(t, dur, goal)}</span>
                    </div>
                  )}
                  {!shut && c.entries.map((e) => (
                    <TimeCard key={e.id} e={e} color={colorOf(e)} />
                  ))}
                  {!shut && !c.entries.length && <p className="muted small bucket-empty">{board.loading ? t('common.loading') : t('period.none')}</p>}
                </section>
              );
            })}
          </div>
        )}
      </div>
    </div>
  );
}

/**
 * Tijd beside the calendar (owner, 2026-12-15): a card per project, as a task's card: the grip, the
 * project with what is tracked (and its weekly goal), and Inplannen. Dragged onto an hour it makes a
 * time slot of that project; a click opens the board. The cards do not fold open: the board does.
 */
export function TimePlanList() {
  const t = useT();
  const dur = useDuration();
  const { board, goals, period, projects } = useTimeData();
  const hidden = useStore((s) => s.device.timeHidden);
  const { openPanel, setMain } = useStore.getState();
  const off = new Set(hidden);
  const rows = projects
    .filter((p) => !p.hidden && !off.has(p.id) && (p.time || p.toggl || p.slotCal || goals.rows[p.id]))
    .map((p) => ({ p, goal: goals.rows[p.id] || null, minutes: goals.minutes[p.id] || 0 }))
    // Most still to plan first, then the projects in their own order.
    .sort((a, b) => ((b.goal && b.goal.toPlan) || 0) - ((a.goal && a.goal.toPlan) || 0));
  if (!rows.length) return <p className="muted small bucket-empty">{board.loading ? t('common.loading') : t('time.planNone')}</p>;
  return (
    <section className="bucket time-plan-list">
      <h3>{periodLabel(t, period.kind)}</h3>
      <ul>
        {rows.map(({ p, goal, minutes }) => {
          const open = () => setMain('time');
          const plan = () => openPanel({ type: 'new', kind: 'slot', project: p.name });
          const drag = (e) => startDrag(e, { type: 'project', projectId: p.id, color: p.color, minutes: dragSlotMinutes(goal), offset: 0 }, { label: p.name, onClick: open, source: e.currentTarget.closest('.card') });
          const figures = goal ? t('goal.of', { a: dur(minutes), b: dur(goal.goal) }) : dur(minutes);
          return (
            <li key={p.id} className="card project-card" style={{ '--c': p.color }}>
              <span className="grip" aria-hidden="true" onPointerDown={drag}>
                <ReOrderDotsVertical16Regular />
              </span>
              <button type="button" className="body" onPointerDown={drag} onClick={(e) => isKeyboardClick(e) && open()}>
                <div className="ttl row">
                  <span className="grow ellipsis">{p.name}</span>
                  <span className="col-total">{figures}</span>
                </div>
                {goal && <GoalBar row={goal} color={p.color} />}
                {goal && (
                  <div className="meta">
                    <span>{goalText(t, dur, goal)}</span>
                  </div>
                )}
              </button>
              <div className="acts">
                <IconButton label={t('plan.for', { title: p.name })} onClick={plan}>
                  <CalendarAdd20Regular />
                </IconButton>
              </div>
            </li>
          );
        })}
      </ul>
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
                <span className="ellipsis">{running.description || t('event.untitled')}</span>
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
        {google ? <TimePane /> : <p className="empty">{t('signin.body')}</p>}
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
 * Toggl's own choices for an entry (Wim, 2026-12-03): the Toggl project (within the Planner
 * project's scope), its task (when the project has tasks) and billable. `value` is
 * { togglProjectId: '' | id string, taskId: '' | id string, billable: bool }; `own` keeps an
 * entry's current Toggl project choosable while the list loads or when it is out of scope.
 * `onProjects` gets the workspace's projects once loaded (to pick a default).
 */
export function TogglFields({ cfg, acct = '0', value, onChange, own = null, onProjects }) {
  const t = useT();
  const togglWorkspaceProjects = useStore((s) => s.togglWorkspaceProjects);
  const togglTasks = useStore((s) => s.togglTasks);
  const [choices, setChoices] = useState(null);
  const [tasks, setTasks] = useState([]);
  const wid = cfg ? cfg.workspaceId : null;
  const scope = cfg ? cfg.scope : null;
  const scopeId = cfg ? cfg.id : null;
  const loaded = useRef(onProjects);
  loaded.current = onProjects;
  useEffect(() => {
    if (!wid) return undefined;
    let live = true;
    togglWorkspaceProjects(wid, { acct }).then(
      (list) => {
        if (!live) return;
        setChoices(scopeProjects({ scope, id: scopeId }, list));
        if (loaded.current) loaded.current(list);
      },
      () => live && setChoices([]),
    );
    return () => {
      live = false;
    };
  }, [wid, acct, scope, scopeId, togglWorkspaceProjects]);
  const pid = value.togglProjectId ? Number(value.togglProjectId) : null;
  useEffect(() => {
    let live = true;
    setTasks([]);
    if (wid && pid) togglTasks(wid, pid, acct).then((list) => live && setTasks(list));
    return () => {
      live = false;
    };
  }, [wid, pid, acct, togglTasks]);
  const known = choices || [];
  const extra = own && own.id != null && !known.some((x) => x.id === own.id) ? [own] : [];
  const pick = (id) => {
    const proj = known.find((x) => String(x.id) === id);
    onChange({ ...value, togglProjectId: id, taskId: '', billable: proj && typeof proj.billable === 'boolean' ? proj.billable : value.billable });
  };
  return (
    <>
      <Field icon={FIELD_ICON.project} label={t('toggl.togglProject')}>
        <Select value={value.togglProjectId} onChange={pick} options={[...(scope !== 'project' ? [['', t('toggl.noProject')]] : []), ...[...extra, ...known].map((x) => [x.id, x.name])]} />
      </Field>
      {tasks.length > 0 && (
        <Field icon={FIELD_ICON.task} label={t('toggl.task')}>
          <Select value={value.taskId} onChange={(v) => onChange({ ...value, taskId: v })} options={[['', t('toggl.noTask')], ...tasks.map((x) => [x.id, x.name])]} />
        </Field>
      )}
      <label className="row small" style={{ gap: 8 }}>
        <input type="checkbox" checked={!!value.billable} onChange={(e) => onChange({ ...value, billable: e.target.checked })} />
        {t('toggl.billable')}
      </label>
    </>
  );
}

/**
 * "+" → Timer: description, project, linked task, the day and its times (TimeFields, as an
 * appointment's), opdracht and extra fields. Also opened by a task's or event's "Timer starten" (the task
 * filled in) and by a range picked in the calendar (`start`/`end`). Without an end it starts a
 * timer ("Timer starten"); with an end it saves that time ("Opslaan", Wim 2026-12-06).
 */
export function TimerForm({ onDone, task = null, projectId: askedProject = null, description, onDescription: setDescription, start: pickedStart = null, end: pickedEnd = null }) {
  const t = useT();
  const allProjects = useStore((s) => s.settings.projects);
  // Projects with a Notion time database or Toggl Track.
  const projects = allProjects.filter((p) => p.time || p.toggl);
  const { startTimer, startTogglTimer, createEntry, createTogglEntry, toast } = useStore.getState();
  const storage = useStore((s) => s.platform && s.platform.storage);
  // The task's project, else the event's (its "Timer starten"), else the project of the last timer
  // started on this device, else the first.
  const [projectId, setProjectId] = useState(() => {
    const last = storage && storage.get(LAST_TIME_PROJECT_KEY);
    return (task && projects.some((p) => p.id === task.projectId) && task.projectId) || (askedProject && projects.some((p) => p.id === askedProject) && askedProject) || (projects.some((p) => p.id === last) && last) || (projects[0] || {}).id || '';
  });
  const [opdracht, setOpdracht] = useState('');
  // The task the timer is linked to: from the task's panel, or picked here (Wim, 2026-12-05).
  const [taskKey, setTaskKey] = useState(task ? task.key : '');
  const tasksMap = useStore((s) => s.tasks);
  const linkable = useMemo(() => timerLinkable(Object.values(tasksMap).flatMap((v) => v.list), projectId), [tasksMap, projectId]);
  const linked = linkable.find((x) => x.key === taskKey) || (task && task.key === taskKey && task.projectId === projectId ? task : null);
  const pickTask = (key) => {
    const next = linkable.find((x) => x.key === key) || null;
    // An empty description, or the last task's title, becomes the picked task's title.
    if (!description.trim() || (linked && description === linked.title)) setDescription(next ? next.title : '');
    setTaskKey(key);
  };
  const [busy, run] = useBusy();
  // The start shows the current time until it is changed (null): untouched, the timer starts now.
  // The end stays empty for a timer; with an end the time is saved instead.
  const [range, setRange] = useState(() => ({ start: pickedStart ? new Date(pickedStart) : null, end: pickedEnd ? new Date(pickedEnd) : null }));
  const now = useStore((s) => s.now);
  const nowMinute = new Date(Math.floor(now / 60000) * 60000);
  const today = ymd(new Date(now));
  const shown = { start: range.start || nowMinute, end: range.end, allDay: false };
  const changeRange = (v) => setRange({ start: v.start.getTime() !== shown.start.getTime() ? v.start : range.start, end: v.end });
  const startOf = () => range.start;
  const saving = !!range.end;
  const problem = saving && rangeProblem({ start: range.start || new Date(), end: range.end });
  const project = projects.find((p) => p.id === projectId);
  const options = useOpdrachtOptions(project);
  const info = useExtraDefs(projectId);
  const [extra, setExtra] = useState({});
  useEffect(() => {
    if (info) setExtra(initialExtraValues(info.defs));
  }, [info]);
  const toggl = !!(project && !project.time && project.toggl);
  // Toggl: its project (by default the one the scope picks), task and billable; reset per Planner project.
  const blank = { togglProjectId: '', taskId: '', billable: false, touched: false, loaded: false };
  const [tg, setTg] = useState(blank);
  const [tgFor, setTgFor] = useState(projectId);
  if (tgFor !== projectId) {
    setTgFor(projectId);
    setTg(blank);
  }
  const defaultTg = (list) =>
    setTg((v) => {
      if (v.touched) return v;
      const pid = startProjectId(project && project.toggl, list);
      const proj = list.find((x) => x.id === pid);
      return { ...v, loaded: true, togglProjectId: pid ? String(pid) : '', billable: !!(proj && proj.billable) };
    });
  // "Verplicht" next to Relatie naar taak: Starten waits for a linked task of this project.
  const taskRequired = !toggl && !!(project && project.time && project.time.taskRequired && project.time.taskRelation);
  const needTask = !toggl && taskMissing(project && project.time, linked && linked.src === 'notion' ? linked.id : null);
  const needDesc = !toggl && !!(project && project.time && project.time.descriptionRequired);
  const tgArgs = () => ({ projectId, description, togglProjectId: tg.togglProjectId ? Number(tg.togglProjectId) : null, taskId: tg.taskId ? Number(tg.taskId) : null, billable: tg.touched || tg.loaded ? tg.billable : undefined });
  const opdrachtId = () => opdracht || (options && options.length === 1 ? options[0].id : null);
  const submit = (e) => {
    e.preventDefault();
    if (problem) return;
    run(async () => {
      if (saving) {
        const start = range.start || new Date();
        const made = toggl ? await createTogglEntry({ ...tgArgs(), start, end: range.end }) : info && (await createEntry({ projectId, description, task: linked, start, end: range.end, opdrachtId: opdrachtId(), extraValues: extra }));
        if (!made) return;
        onDone();
        toast(t(createdToastKey('timer')));
        return;
      }
      if (toggl) {
        // Started: the timer's own panel replaces this form (startedPanel), so it is not closed here.
        await startTogglTimer({ ...tgArgs(), start: startOf() || undefined });
        return;
      }
      if (!info) return;
      await startTimer({ projectId, description, task: linked, start: startOf(), opdrachtId: opdrachtId(), extraValues: extra });
    });
  };
  return (
    <PanelForm id="timer-form" onSubmit={submit}>
        <TitleInput label={t('event.name')} placeholder={t('event.titleHint')} value={description} required={needDesc} onChange={setDescription} />
        <Field icon={FIELD_ICON.project} label={t('task.project')}>
          <Select value={projectId} onChange={setProjectId} options={projects.map((p) => [p.id, p.name])} />
        </Field>
        {!toggl && (linkable.length > 0 || linked || needTask) && (
          <Field icon={FIELD_ICON.task} label={t('kind.task')} required={taskRequired}>
            <Select
              value={linked ? linked.key : ''}
              required={taskRequired}
              onChange={pickTask}
              options={[['', taskRequired ? '' : t('toggl.noTask')], ...(linked && !linkable.includes(linked) ? [[linked.key, linked.title]] : []), ...linkable.map((x) => [x.key, x.title])]}
            />
          </Field>
        )}
        {toggl && <TogglFields key={projectId} cfg={project.toggl} acct={project.toggl.acct || '0'} value={tg} onChange={(v) => setTg({ ...v, touched: true })} onProjects={defaultTg} />}
        {project && project.time && project.time.opdracht && (
          <Field icon={FIELD_ICON.opdracht} label={t('time.opdracht')}>
            <Select value={opdracht} onChange={setOpdracht} disabled={!options} options={[['', options ? t('time.opdrachtLater') : t('common.loading')], ...(options || []).map((o) => [o.id, o.title])]} />
          </Field>
        )}
        <TimeFields value={shown} onChange={changeRange} allowAllDay={false} optionalEnd maxDay={today} fromLabel={t('timer.startedAt')} toLabel={t('timer.stopAt')} />
        {!toggl && <ExtraFields info={info} values={extra} onChange={(name, v) => setExtra((x) => ({ ...x, [name]: v }))} />}
        <PanelActions>
          <button type="submit" form="timer-form" className="btn primary" disabled={busy || !projectId || !!problem || (!toggl && (!info || needTask))} aria-busy={busy || undefined}>
            {saving ? (
              t('common.save')
            ) : (
              <>
                <Play16Filled /> {t('timer.start')}
              </>
            )}
          </button>
        </PanelActions>
    </PanelForm>
  );
}

/** Stop a timer that still needs a description, opdracht or required fields: a side panel, as every form. */
export function StopPanel({ entry, end = null, then = null, onClose }) {
  const t = useT();
  const project = useStore((s) => s.settings.projects.find((p) => p.id === entry.projectId));
  const stopTimer = useStore((s) => s.stopTimer);
  const startTimer = useStore((s) => s.startTimer);
  const deleteEntry = useStore((s) => s.deleteEntry);
  const [description, setDescription] = useState(entry.description);
  const [opdracht, setOpdracht] = useState(entry.opdrachtIds[0] || '');
  const options = useOpdrachtOptions(project);
  const info = useExtraDefs(entry.projectId);
  const [extra, setExtra] = useState(() => ({ ...(entry.extraValues || {}) }));
  // The required extra fields that were empty when the stop was asked: they stay shown while filled in.
  const [asked, setAsked] = useState(null);
  const [busy, run] = useBusy();
  const [tried, setTried] = useState(false);
  useEffect(() => {
    if (info && asked === null) {
      setExtra((x) => initialExtraValues(info.defs, x));
      setAsked(missingRequired(info.defs, entry.extraValues || {}));
    }
  }, [info, asked, entry.extraValues]);
  const missing = info ? missingRequired(info.defs, extra) : [];
  const needDesc = project && project.time.descriptionRequired;
  const submit = (e) => {
    e.preventDefault();
    setTried(true);
    if (!info || missing.length) return;
    run(async () => {
      if (!(await stopTimer(entry, { description, opdrachtId: opdracht || null, end, extraValues: extra }))) return;
      onClose();
      // "Timer wisselen?": the timer that was asked for starts now that this one is stopped.
      if (then) await startTimer(then);
    });
  };
  return (
    <SidePanel title={t('timer.stopTitle')} onClose={onClose} autoFocus>
      <PanelForm id="stop-form" onSubmit={submit}>
        <TitleInput label={t('event.name')} placeholder={t('event.titleHint')} value={description} required={needDesc} onChange={setDescription} />
        <p className="muted" style={{ margin: 0 }}>{t('timer.stopNeeds')}</p>
        {project && project.time.opdracht && (
          <Field icon={FIELD_ICON.opdracht} label={t('time.opdracht')} required>
            <Select value={opdracht} onChange={setOpdracht} required options={[['', options ? t('time.chooseOpdracht') : t('common.loading')], ...(options || []).map((o) => [o.id, o.title])]} />
          </Field>
        )}
        {asked && asked.length > 0 && <ExtraFields info={info} values={extra} only={asked} invalid={missing} showAll={tried} onChange={(name, v) => setExtra((x) => ({ ...x, [name]: v }))} />}
        <PanelActions
          danger={
            <IconButton label={t('timer.discard')} className="icon-btn danger" disabled={busy} onClick={async () => (await deleteEntry(entry)) && onClose()}>
              <Delete20Regular />
            </IconButton>
          }
        >
          <button type="submit" form="stop-form" className="btn primary" disabled={busy || !info} aria-busy={busy || undefined}>
            <Stop16Filled /> {t('timer.stop')}
          </button>
        </PanelActions>
      </PanelForm>
    </SidePanel>
  );
}
