// The three places of the redesign (docs/redesign/step4-6.md sections 2–5 and 8): the navigation
// (a rail on the left, a bar at the bottom under 600 px), Vandaag, Te plannen beside the calendar,
// Overzicht with its three full pages, a project's page and the mini Vandaag window. What each
// shows comes from lib/placeViews.js; the rows are the same components as everywhere else.
import { useEffect, useMemo, useState } from 'react';
import {
  ArrowRepeatAll20Regular,
  CalendarAdd20Regular,
  CalendarMonth20Filled,
  CalendarMonth20Regular,
  CalendarToday20Filled,
  CalendarToday20Regular,
  Checkmark16Regular,
  ChevronDown16Regular,
  ChevronRight16Regular,
  ChevronUp16Regular,
  Clock20Regular,
  DataTrending20Filled,
  DataTrending20Regular,
  DocumentText20Regular,
  Edit20Regular,
  ErrorCircle16Regular,
  Filter20Filled,
  Filter20Regular,
  NextFrame20Regular,
  PanelRightContract20Regular,
  PanelRightExpand20Regular,
  Play16Filled,
  ReOrderDotsVertical16Regular,
  Stop16Filled,
  TaskListLtr20Regular,
} from '@fluentui/react-icons';
import { useStore } from '../store/useStore.js';
import { overview, projectPage, today as todayView, toPlan } from '../lib/placeViews.js';
import { addDays, clock, dayStart, parseYMD, viewRange, ymd } from '../lib/dates.js';
import { deadlineBuckets } from '../lib/planning.js';
import { compactOn, typeOn } from '../lib/dayLabels.js';
import { defaultView } from '../lib/settings.js';
import { overview as routinesOverview, projectRoutines } from '../lib/routines.js';
import { dragSlotMinutes, weekGoals } from '../lib/weekGoal.js';
import { canTrackTime } from '../lib/newKinds.js';
import { noteUrl } from '../lib/meetingNotes.js';
import { isKeyboardClick, joinParts } from '../lib/uiHelpers.js';
import { dragFromSheet, startDrag, useDropTarget } from '../dnd.js';
import { IconButton, Segmented, SidePanel, DateInput, useLayer, fmtDate, fmtTime, useBusy, useDuration, useFolded, useLocale, useMedia, useT } from './ui.jsx';
import { TaskCard, TasksBoard } from './Tasks.jsx';
import { TodayGrid } from './Calendar.jsx';
import { CountRow, PausedRow, RoutineIcon, RoutinesBoard, Switch, TodayRow, useRepeatText, useRoutineOrder } from './Routines.jsx';
import { RoutinePlanRow, routineColor } from './RoutineCalendar.jsx';
import { GoalBar, MiniTimer, RunningTimers, TimeBoard, TimeCard, goalText, useTimeData } from './Time.jsx';

const NAV = [
  ['today', CalendarToday20Regular, CalendarToday20Filled],
  ['plan', CalendarMonth20Regular, CalendarMonth20Filled],
  ['overview', DataTrending20Regular, DataTrending20Filled],
];

/**
 * The three places (step4-6.md section 2): a rail on the left (labels from 1200 px, icons only below;
 * the labels stay for screen readers) or, under 600 px, a bar at the bottom. The place already open
 * goes back to its top.
 */
export function PlaceNav({ bar = false }) {
  const t = useT();
  const place = useStore((s) => s.device.place);
  const setPlace = useStore((s) => s.setPlace);
  return (
    <nav className={bar ? 'place-bar' : 'place-rail'} aria-label={t('nav.label')}>
      {NAV.map(([id, Icon, On]) => {
        const on = id === place;
        return (
          <button key={id} type="button" className={`place-item${on ? ' on' : ''}`} aria-current={on ? 'page' : undefined} title={t(`nav.${id}`)} onClick={() => setPlace(id)}>
            <span className="place-icon" aria-hidden="true">
              {on ? <On /> : <Icon />}
            </span>
            <span className="place-label">{t(`nav.${id}`)}</span>
          </button>
        );
      })}
    </nav>
  );
}

// Data shared by the places.

/** Every loaded task once (a task in two projects' sources shows once). */
function useTaskList() {
  const tasksMap = useStore((s) => s.tasks);
  return useMemo(() => {
    const seen = new Set();
    return Object.values(tasksMap)
      .flatMap((v) => v.list)
      .filter((x) => !seen.has(x.key) && seen.add(x.key));
  }, [tasksMap]);
}

/** The time entries this device knows: the calendar's, Toggl's and Recent's, the live copy first. */
function useKnownEntries(extra = null) {
  const live = useStore((s) => s.entries);
  const toggl = useStore((s) => s.togglEntries);
  const recent = useStore((s) => s.recent.list);
  return useMemo(() => {
    const byId = new Map();
    for (const e of [...live, ...toggl, ...recent, ...(extra || [])]) if (e && e.id && !byId.has(e.id)) byId.set(e.id, e);
    return [...byId.values()];
  }, [live, toggl, recent, extra]);
}

/** Today's view (lib/placeViews.js today), recomputed once a minute. */
export function useToday() {
  const events = useStore((s) => s.events);
  const tasks = useTaskList();
  const routines = useStore((s) => s.routines.list);
  const logs = useStore((s) => s.routineLogs());
  const entries = useKnownEntries();
  const settings = useStore((s) => s.settings);
  const meetings = useStore((s) => s.planning.meetings);
  const hidden = useStore((s) => s.device.calHidden);
  const loadedRange = useStore((s) => s.loadedRange);
  const google = useStore((s) => s.accounts.google.connected);
  const minute = useStore((s) => Math.floor(s.now / 60000));
  return useMemo(
    () =>
      todayView({
        now: new Date(minute * 60000),
        events,
        tasks,
        routines,
        logs,
        entries,
        settings,
        meetings,
        hiddenCalendars: hidden,
        loadedRange: google ? loadedRange : undefined,
        compact: (id, type) => (type ? typeOn(settings, id, type) : compactOn(settings, id)),
      }),
    [events, tasks, routines, logs, entries, settings, meetings, hidden, loadedRange, google, minute],
  );
}

const projectOf = (projects, id) => projects.find((p) => p.id === id) || null;

/**
 * A section of a place with a heading (and a count). With [openKey] it folds and starts folded: the
 * key is kept (this device, with Taken's folds) while it is open, as Te laat (step4-6.md section 4).
 */
function PlaceSection({ title, count = null, openKey = null, children, className = '' }) {
  const t = useT();
  const opened = useFolded('tasks', openKey || '');
  const folded = !!openKey && !opened;
  return (
    <section className={`place-section ${className}${folded ? ' collapsed' : ''}`} aria-label={title}>
      {openKey ? (
        <h3>
          <button type="button" className="fold" aria-expanded={!folded} title={t(folded ? 'common.expand' : 'common.collapse')} onClick={() => useStore.getState().setFolded('tasks', openKey, folded)}>
            <span className="grow ellipsis">{title}</span>
            {count != null && <span className="count">{count}</span>}
            {folded ? <ChevronDown16Regular aria-hidden="true" /> : <ChevronUp16Regular aria-hidden="true" />}
          </button>
        </h3>
      ) : (
        <h2 className="place-heading">
          <span className="grow ellipsis">{title}</span>
          {count != null && count > 0 && <span className="count">{count}</span>}
        </h2>
      )}
      {!folded && children}
    </section>
  );
}

// Vandaag.

/** The time an item runs: "09:00–10:30", a routine moment its time only. */
function timeRange(start, end) {
  return end && end > start ? `${fmtTime(start)}–${fmtTime(end)}` : fmtTime(start);
}

/** One routine moment of today (Straks, in a block, Nog te doen): its icon in a round tint, name, time, Gedaan and Overslaan. */
function MomentRow({ m }) {
  const t = useT();
  const [busy, run] = useBusy();
  const color = useStore((s) => routineColor(m.routine, s.settings.projects));
  const done = m.state === 'done' || m.state === 'skipped';
  return (
    <div className={`routine-row today-moment${done ? ' is-done' : ''}`} style={{ '--c': color }}>
      <button type="button" className="routine-open" onClick={() => useStore.getState().openPanel({ type: 'routine', id: m.routine.id, moment: m })}>
        <span className="rt-icon tint-icon" aria-hidden="true">
          <RoutineIcon name={m.routine.icon} size={20} routine={m.routine} />
        </span>
        <span className="routine-text">
          <span className="routine-name">{m.routine.name}</span>
          <span className="routine-moments">
            <span className={`routine-moment is-${m.state}`}>
              {m.time || t('routines.today')}
              <span className="sr-only"> {t(`routines.state.${m.state}`)}</span>
            </span>
          </span>
        </span>
      </button>
      {!done && (
        <span className="routine-acts">
          <IconButton label={t('routines.skip')} disabled={busy} onClick={() => run(() => useStore.getState().tickMoment(m, 'skipped'))}>
            <NextFrame20Regular />
          </IconButton>
          <button type="button" className="btn small" disabled={busy} aria-busy={busy || undefined} onClick={() => run(() => useStore.getState().tickMoment(m, 'done'))}>
            <Checkmark16Regular />
            {t('routines.done')}
          </button>
        </span>
      )}
    </div>
  );
}

/** The running timer inside the Nu card: what, how long, stop. */
function NowTimer({ timer }) {
  const t = useT();
  const [, tick] = useState(0);
  useEffect(() => {
    const id = setInterval(() => tick((n) => n + 1), 1000);
    return () => clearInterval(id);
  }, []);
  const { openPanel, stopTimer, stopTogglTimer } = useStore.getState();
  return (
    <div className="now-timer" role="timer" aria-label={t('timer.running')}>
      <span className="pulse" aria-hidden="true" />
      <button type="button" className="result grow" onClick={() => openPanel({ type: 'time', id: timer.id })}>
        <span className="ellipsis grow">{timer.description || t('event.untitled')}</span>
        <span className="now-clock">{clock(Date.now() - timer.start.getTime())}</span>
      </button>
      <IconButton label={t('timer.stop')} onClick={() => (timer.source === 'toggl' ? stopTogglTimer(timer) : stopTimer(timer))}>
        <Stop16Filled />
      </IconButton>
    </div>
  );
}

/** "2 timers lopen": opens Alle registraties, where Lopende timers is on top. */
function TimersRunning({ n }) {
  const t = useT();
  if (n < 2) return null;
  return (
    <button type="button" className="btn small" onClick={() => useStore.getState().openLink('overview:time')}>
      {t('today.timers', { n })}
    </button>
  );
}

/**
 * The Nu card (step4-6.md section 4): the block or appointment going on, tinted in its project's
 * colour, with its tasks, its routine moments and the timer inside it; a running timer alone; or,
 * with nothing going on, Hierna (the next item) and two Recent chips that restart a timer.
 */
function NowCard({ view }) {
  const t = useT();
  const dur = useDuration();
  const projects = useStore((s) => s.settings.projects);
  const calColor = useStore((s) => s.calColor);
  const { now, idle, runningCount } = view;
  if (now && now.kind !== 'timer') {
    const ev = now.item.block.event;
    const p = projectOf(projects, now.projectId);
    const left = Math.max(0, Math.round((now.item.end - Date.now()) / 60000));
    return (
      <article className="now-card tinted" style={{ '--c': (p && p.color) || calColor(ev.calId) }} aria-label={t('today.now')}>
        <div className="now-head">
          <span className="now-kicker">{t('today.now')}</span>
          <span className="muted small">{t('today.left', { d: dur(left) })}</span>
        </div>
        <button type="button" className="now-title result" onClick={() => useStore.getState().openPanel({ type: 'event', calId: ev.calId, id: ev.id })}>
          <span className="ellipsis">{ev.title || t('event.untitled')}</span>
          <span className="muted small">{joinParts([timeRange(now.item.start, now.item.end), p ? p.name : ''])}</span>
        </button>
        {now.timer && <NowTimer timer={now.timer} />}
        <TimersRunning n={runningCount} />
        {now.tasks.length > 0 && (
          <div className="now-list">
            {now.tasks.map((task) => (
              <TaskCard key={task.key} task={task} />
            ))}
          </div>
        )}
        {now.routines.length > 0 && (
          <div className="now-list">
            {now.routines.map((m) => (
              <MomentRow key={m.id} m={m} />
            ))}
          </div>
        )}
      </article>
    );
  }
  if (now && now.kind === 'timer') {
    const p = projectOf(projects, now.timer.projectId);
    return (
      <article className="now-card tinted" style={{ '--c': p ? p.color : undefined }} aria-label={t('today.now')}>
        <div className="now-head">
          <span className="now-kicker">{t('today.now')}</span>
          {p && <span className="muted small">{p.name}</span>}
        </div>
        <NowTimer timer={now.timer} />
        <TimersRunning n={runningCount} />
      </article>
    );
  }
  return (
    <article className="now-card idle" aria-label={t('today.next')}>
      <div className="now-head">
        <span className="now-kicker">{t('today.next')}</span>
      </div>
      {idle && idle.next ? <LaterItem item={idle.next} /> : <p className="muted small">{t('today.nothingNext')}</p>}
      {idle && idle.recent.length > 0 && (
        <div className="recent-chips" aria-label={t('time.recent')}>
          {idle.recent.map((e) => (
            <RecentChip key={e.id} e={e} />
          ))}
        </div>
      )}
    </article>
  );
}

/** A Recent chip: ▶ starts the same timer again. */
function RecentChip({ e }) {
  const t = useT();
  const p = useStore((s) => projectOf(s.settings.projects, e.projectId));
  const [busy, run] = useBusy();
  const title = e.description || (p ? p.name : t('event.untitled'));
  return (
    <button type="button" className="chip recent-chip" style={{ '--c': p ? p.color : undefined }} disabled={busy} aria-label={t('timer.restartFor', { title })} onClick={() => run(() => useStore.getState().restartEntry(e))}>
      <Play16Filled aria-hidden="true" />
      <span className="ellipsis">{title}</span>
    </button>
  );
}

/** A row of Straks: an appointment or block (with its tasks and routine moments), a planned task or a routine moment. */
function LaterItem({ item }) {
  const t = useT();
  const projects = useStore((s) => s.settings.projects);
  const calColor = useStore((s) => s.calColor);
  const b = item.block;
  if (b.type === 'routine') return <MomentRow m={b.moment} />;
  if (b.type === 'task')
    return (
      <div className="later-task">
        <span className="later-time">{timeRange(item.start, b.noEnd ? null : item.end)}</span>
        <TaskCard task={b.task} />
      </div>
    );
  const ev = b.event;
  const p = b.projectId ? projectOf(projects, b.projectId) : projectOf(projects, ev.projectId);
  const color = (p && p.color) || calColor(ev.calId);
  return (
    <div className={`later-event${item.kind === 'block' ? ' tinted' : ''}`} style={{ '--c': color }}>
      <button type="button" className="later-head result" onClick={() => useStore.getState().openPanel({ type: 'event', calId: ev.calId, id: ev.id })}>
        <span className="later-time">{timeRange(item.start, item.end)}</span>
        <span className="grow ellipsis">{ev.title || t('event.untitled')}</span>
        {p && <span className="muted small ellipsis">{p.name}</span>}
      </button>
      {(b.tasks || []).map((task) => (
        <TaskCard key={task.key} task={task} />
      ))}
      {(b.routines || []).filter((m) => m.state !== 'done' && m.state !== 'skipped').map((m) => (
        <MomentRow key={m.id} m={m} />
      ))}
    </div>
  );
}

/** The day line on top of Straks: today's all-day events, one line. */
function AllDayLine({ events }) {
  const t = useT();
  if (!events.length) return null;
  return (
    <div className="allday-line" aria-label={t('today.allDay')}>
      {events.map((ev) => (
        <button key={`${ev.calId}:${ev.id}`} type="button" className="chip" onClick={() => useStore.getState().openPanel({ type: 'event', calId: ev.calId, id: ev.id })}>
          <span className="ellipsis">{ev.title || t('event.untitled')}</span>
        </button>
      ))}
    </div>
  );
}

/** A late task with its day in red. */
function LateRow({ x }) {
  const locale = useLocale();
  return (
    <div className="late-row">
      <span className="late-day">{x.day ? fmtDate(parseYMD(x.day), locale) : ''}</span>
      <TaskCard task={x.task} />
    </div>
  );
}

/**
 * Vandaag (step4-6.md section 4): two columns from 900 px. Left the Nu card and Straks; right Nog te
 * doen and Te laat (folded, with its count).
 */
export function TodayPlace() {
  const t = useT();
  const view = useToday();
  const google = useStore((s) => s.accounts.google.connected);
  const loading = useStore((s) => s.loadingEvents && !s.events.length);
  // From 1400 px a small day grid of today: drag a task or routine onto a time without leaving Vandaag.
  const grid = useMedia('(min-width: 1400px)') && google;
  return (
    <div className={`place-body today-place${grid ? ' with-grid' : ''}`}>
      <div className="today-col">
        <NowCard view={view} />
        <PlaceSection title={t('today.later')} count={view.later.items.length}>
          <AllDayLine events={view.later.allDay} />
          {view.later.items.length ? (
            <div className="later-list">
              {view.later.items.map((it) => (
                <LaterItem key={it.id} item={it} />
              ))}
            </div>
          ) : (
            <p className="muted small place-empty">{loading ? t('common.loading') : google ? t('today.nothingLater') : t('signin.body')}</p>
          )}
        </PlaceSection>
      </div>
      <div className="today-col">
        <PlaceSection title={t('today.todo')} count={view.todo.length}>
          {view.todo.length ? (
            <div className="todo-list">
              {view.todo.map((x) =>
                x.kind === 'task' ? <TaskCard key={x.task.key} task={x.task} /> : x.kind === 'count' ? <CountRow key={x.routine.id} item={x} /> : <MomentRow key={x.moment.id} m={x.moment} />,
              )}
            </div>
          ) : (
            <p className="muted small place-empty">{t('today.nothingTodo')}</p>
          )}
        </PlaceSection>
        {view.late.length > 0 && (
          <PlaceSection title={t('today.late')} count={view.late.length} openKey="today:lateOpen" className="late">
            <div className="todo-list">
              {view.late.map((x) => (
                <LateRow key={x.task.key} x={x} />
              ))}
            </div>
          </PlaceSection>
        )}
      </div>
      {grid && (
        <section className="cal-wrap today-grid" aria-label={t('today.grid')}>
          <TodayGrid />
        </section>
      )}
    </div>
  );
}

// Plannen: Te plannen.

/** The days the calendar shows: Te plannen's routines are those still to plan in them. */
function useShownRange() {
  const view = useStore((s) => s.device.view || defaultView(s.settings.view, window.innerWidth));
  const anchor = useStore((s) => s.device.anchor);
  const weekStart = useStore((s) => s.settings.weekStart);
  return useMemo(() => {
    const r = viewRange(view, parseYMD(anchor), weekStart);
    return { from: r.start, to: r.end };
  }, [view, anchor, weekStart]);
}

/** Te plannen's groups (lib/placeViews.js toPlan) with this week's tracked time for the goals. */
function usePlanGroups() {
  const tasks = useTaskList();
  const routines = useStore((s) => s.routines.list);
  const logs = useStore((s) => s.routineLogs());
  const events = useStore((s) => s.events);
  const settings = useStore((s) => s.settings);
  const filter = useStore((s) => s.device.planFilter);
  const showPlanned = useStore((s) => s.device.planShowPlanned);
  const loaded = useStore((s) => s.loadedRange);
  const entries = useKnownEntries();
  const range = useShownRange();
  const hour = useStore((s) => Math.floor(s.now / 3600000));
  return useMemo(() => {
    const now = new Date(hour * 3600000);
    return toPlan({ tasks, routines, logs, events, settings, range, showPlanned, filter, minutes: weekMinutes(entries, now, settings.weekStart), loaded, now });
  }, [tasks, routines, logs, events, settings, range, showPlanned, filter, loaded, entries, hour]);
}

/** Tracked minutes per project in the week that holds [now]. */
function weekMinutes(entries, now, weekStart) {
  const back = (now.getDay() - (weekStart % 7) + 7) % 7;
  const from = addDays(dayStart(now), -back);
  const to = addDays(from, 7);
  const out = {};
  for (const e of entries) {
    if (!e.start || !e.projectId || e.start < from || e.start >= to) continue;
    out[e.projectId] = (out[e.projectId] || 0) + Math.max(0, ((e.end || new Date()) - e.start) / 60000);
  }
  return out;
}

/** A project's header in Te plannen: name and goal bar; dragged onto the calendar it makes a block, a click opens the project's page. */
function PlanGroupHead({ project: p, goal, count }) {
  const t = useT();
  const dur = useDuration();
  const open = () => useStore.getState().openProject(p.id);
  // As long as is still to plan this week (at most the usual two hours).
  const drag = (e) => startDrag(e, { type: 'project', projectId: p.id, color: p.color, minutes: dragSlotMinutes(goal), offset: 0 }, { label: p.name, onClick: open, source: e.currentTarget.closest('.plan-group-head') });
  return (
    <div className="plan-group-head tinted" style={{ '--c': p.color }}>
      <span className="grip" aria-hidden="true" onPointerDown={drag}>
        <ReOrderDotsVertical16Regular />
      </span>
      <button type="button" className="body" onPointerDown={drag} onClick={(e) => isKeyboardClick(e) && open()}>
        <span className="row" style={{ gap: 6, minWidth: 0 }}>
          <span className="grow ellipsis plan-group-name">{p.name}</span>
          {count > 0 && <span className="count">{count}</span>}
        </span>
        {goal && <GoalBar row={goal} color={p.color} />}
        {goal && <span className="muted small">{goalText(t, dur, goal)}</span>}
      </button>
      <IconButton label={t('plan.for', { title: p.name })} onClick={() => useStore.getState().openPanel({ type: 'new', kind: 'event', project: p.name })}>
        <CalendarAdd20Regular />
      </IconButton>
    </div>
  );
}

/** Te plannen's filter: projects (one list) and "Ook ingeplande tonen" (this device). */
export function PlanFilterPanel({ onClose }) {
  const t = useT();
  const projects = useStore((s) => s.settings.projects);
  const filter = useStore((s) => s.device.planFilter);
  const showPlanned = useStore((s) => s.device.planShowPlanned);
  const setDevice = useStore((s) => s.setDevice);
  const hidden = new Set(filter.hiddenProjects);
  const toggle = (id) => setDevice({ planFilter: { hiddenProjects: hidden.has(id) ? [...hidden].filter((x) => x !== id) : [...hidden, id] } });
  const rows = [...projects.map((p) => [p.id, p.name, p.color]), ['', t('slot.noProject'), undefined]];
  return (
    <SidePanel title={t('plan.filter')} onClose={onClose}>
      <Switch label={t('plan.showPlanned')} checked={showPlanned} onChange={(v) => setDevice({ planShowPlanned: v })} />
      <fieldset className="stack" style={{ gap: 4, border: 0, padding: 0, margin: 0 }}>
        <legend className="muted small">{t('settings.projects')}</legend>
        {rows.map(([id, name, color]) => (
          <label key={id || 'none'} className="check-row">
            <input type="checkbox" checked={!hidden.has(id)} onChange={() => toggle(id)} />
            <span className="sq" style={{ '--c': color }} aria-hidden="true" />
            <span className="ellipsis">{name}</span>
          </label>
        ))}
      </fieldset>
      <div className="acts">
        <button type="button" className="btn" disabled={!hidden.size && !showPlanned} onClick={() => setDevice({ planFilter: { hiddenProjects: [] }, planShowPlanned: false })}>
          {t('filter.clear')}
        </button>
      </div>
    </SidePanel>
  );
}

/**
 * Te plannen (step4-6.md section 3): grouped by project, each with its goal bar (drag it to make a
 * block), its unplanned tasks and its routines still to plan in the shown days; then Zonder project.
 * A planned task or routine moment dropped here leaves the calendar. `sheet`: under 900 px a sheet
 * at the bottom (peek or half; the handle switches); else a panel on the right that folds to a strip.
 */
export function PlanPanel({ sheet = false }) {
  const t = useT();
  const groups = usePlanGroups();
  const wide = useMedia('(min-width: 1200px)');
  const open = useStore((s) => (sheet ? s.device.dockOpen && !s.monthOpen : !(typeof s.device.planFolded === 'boolean' ? s.device.planFolded : !wide)));
  const filterOn = useStore((s) => s.device.planFilter.hiddenProjects.length > 0 || s.device.planShowPlanned);
  const routinesLoaded = useStore((s) => s.routines.loaded || !s.routinesReady());
  const { setDevice, openPanel, unplan, unplanRoutine, planAccess } = useStore.getState();
  const repeatText = useRepeatText();
  const count = groups.reduce((n, g) => n + g.tasks.length + g.routines.length, 0);
  // A drag out of the sheet folds it (CSS, body.drag-from-sheet); dropped back on it, nothing happens: it cancels.
  const drop = useDropTarget({
    accepts: (p) => (sheet && dragFromSheet()) || (p.type === 'task' && !!p.task.ps && planAccess(p.task) !== 'none') || (p.type === 'routine' && !!p.moment && p.moment.log && p.moment.log.state === 'planned'),
    onDrop: (_pt, p) => {
      if (sheet && dragFromSheet()) return;
      if (p.type === 'task') unplan(p.task);
      else unplanRoutine(p.moment);
    },
  });
  const toggle = () => (sheet ? setDevice({ dockOpen: !open }) : setDevice({ planFolded: open }));
  // Back and Esc fold the open sheet, as on the phone (the topmost layer goes first).
  useLayer(() => setDevice({ dockOpen: false }), sheet && open);
  const filterButton = (
    <IconButton label={filterOn ? t('filter.activeLabel', { title: t('plan.filter') }) : t('plan.filter')} className={`icon-btn${filterOn ? ' has-dot' : ''}`} onClick={() => openPanel({ type: 'planFilter' })}>
      {filterOn ? <Filter20Filled /> : <Filter20Regular />}
    </IconButton>
  );
  if (!open && !sheet)
    return (
      <aside className="sidebar rail plan-strip" aria-label={t('plan.title')} ref={drop}>
        <IconButton label={`${t('plan.title')} (${count})`} onClick={toggle}>
          <PanelRightExpand20Regular />
        </IconButton>
        <span className="count" aria-hidden="true">{count}</span>
        {filterButton}
      </aside>
    );
  const Up = sheet ? ChevronUp16Regular : PanelRightContract20Regular;
  const body = (
    <div className="pane plan-pane">
      {groups.map((g) => (
        <section key={g.project ? g.project.id : 'none'} className="plan-group" aria-label={g.project ? g.project.name : t('slot.noProject')}>
          {g.project ? <PlanGroupHead project={g.project} goal={g.goal} count={g.tasks.length + g.routines.length} /> : <h3 className="plan-group-none">{t('slot.noProject')}</h3>}
          {g.tasks.map((task) => (
            <TaskCard key={task.key} task={task} plan />
          ))}
          {g.routines.length > 0 && (
            <ul className="plan-routines">
              {g.routines.map(({ routine, plan }) => (
                <RoutinePlanRow key={routine.id} routine={routine} sub={plan.left ? joinParts([repeatText(routine), t('plan.left', { n: plan.left })]) : joinParts([repeatText(routine), t('plan.days', { n: plan.days.length })])} />
              ))}
            </ul>
          )}
        </section>
      ))}
      {!groups.length && <p className="empty">{routinesLoaded ? t('plan.empty') : t('common.loading')}</p>}
    </div>
  );
  return (
    <aside className={sheet ? `dock plan-dock${open ? '' : ' closed'}` : 'sidebar plan-panel'} aria-label={t('plan.title')} ref={drop} data-sheet={sheet ? '' : undefined}>
      <div className="tabs side-head plan-head">
        {sheet ? (
          <button type="button" className="plan-handle grow" aria-expanded={open} onClick={toggle}>
            <span className="handle-bar" aria-hidden="true" />
            <span className="plan-title">{t('plan.title')}</span>
            <span className="count">{count}</span>
            <span className="plan-cancel">{t('plan.dropCancel')}</span>
          </button>
        ) : (
          <h2 className="grow plan-title">
            {t('plan.title')} <span className="count">{count}</span>
          </h2>
        )}
        {filterButton}
        {!sheet && (
          <IconButton label={t('plan.fold')} onClick={toggle}>
            <Up />
          </IconButton>
        )}
        {sheet && open && (
          <IconButton label={t('plan.fold')} onClick={toggle}>
            <ChevronDown16Regular />
          </IconButton>
        )}
      </div>
      {open && body}
    </aside>
  );
}

// Overzicht.

const OVERVIEW_PERIODS = ['week', 'month', 'custom'];

/** Overzicht's period in the top bar: Week, Maand, Aangepast (with its two days below). */
export function OverviewPeriod() {
  const t = useT();
  const period = useStore((s) => s.device.overviewPeriod);
  const set = useStore((s) => s.setOverviewPeriod);
  const pick = (kind) => {
    if (kind !== 'custom') return set({ kind });
    const from = ymd(addDays(dayStart(new Date()), -6));
    return set({ kind: 'custom', from, to: ymd(new Date()) });
  };
  return <Segmented label={t('overview.period')} value={period.kind} options={OVERVIEW_PERIODS.map((k) => [k, t(`overview.${k}`)])} onChange={pick} />;
}

/** Overzicht's data (lib/placeViews.js overview), with its own time entries for the period and the stretch before. */
function useOverview() {
  const tasks = useTaskList();
  const routines = useStore((s) => s.routines.list);
  const logs = useStore((s) => s.routineLogs());
  const ovTime = useStore((s) => s.overviewTime.entries);
  const entries = useKnownEntries(ovTime);
  const events = useStore((s) => s.events);
  const settings = useStore((s) => s.settings);
  const period = useStore((s) => s.device.overviewPeriod);
  const loaded = useStore((s) => s.loadedRange);
  const minute = useStore((s) => Math.floor(s.now / 60000));
  return useMemo(() => overview({ period, tasks, routines, logs, entries, events, settings, loaded, now: new Date(minute * 60000) }), [period, tasks, routines, logs, entries, events, settings, loaded, minute]);
}

/** A total on top of Overzicht: a big figure and a line under it. */
function Total({ icon, label, value, sub, red = false }) {
  return (
    <div className="ov-total">
      <span className="ov-total-icon" aria-hidden="true">{icon}</span>
      <span className="stack" style={{ gap: 0, minWidth: 0 }}>
        <span className="muted small">{label}</span>
        <span className="ov-figure">{value}</span>
        {sub && <span className={`small${red ? ' late-text' : ' muted'}`}>{sub}</span>}
      </span>
    </div>
  );
}

/** A worked-time difference: "+1 u 30 tegenover vorige week". */
function diffText(t, dur, minutes) {
  if (minutes == null) return '';
  const sign = minutes > 0 ? '+' : minutes < 0 ? '−' : '±';
  return t('overview.diff', { d: `${sign}${dur(Math.abs(minutes))}` });
}

/** A project's card on Overzicht: only the parts it has; a click opens its page. */
function ProjectCard({ card }) {
  const t = useT();
  const dur = useDuration();
  const { project: p, tasks, routines, time } = card;
  return (
    <button type="button" className="ov-card" style={{ '--c': p.color }} onClick={() => useStore.getState().openProject(p.id)}>
      <span className="ov-card-head">
        <span className="sq" aria-hidden="true" />
        <span className="grow ellipsis ov-card-name">{p.name}</span>
        <ChevronRight16Regular aria-hidden="true" />
      </span>
      {time && time.goal && <GoalBar row={time.goal} color={p.color} />}
      {tasks && (
        <span className="ov-line">
          <TaskListLtr20Regular aria-hidden="true" />
          <span className="grow">{t('overview.tasksLine', { n: tasks.open })}</span>
          {tasks.late > 0 && <span className="late-text">{t('overview.lateLine', { n: tasks.late })}</span>}
        </span>
      )}
      {routines && (
        <span className="ov-line">
          <ArrowRepeatAll20Regular aria-hidden="true" />
          <span className="grow">{t('overview.routinesLine', { done: routines.done, total: routines.total })}</span>
          {routines.missed > 0 && <span className="late-text">{t('overview.missedLine', { n: routines.missed })}</span>}
          {routines.low > 0 && <span className="late-text">{t('overview.lowLine', { n: routines.low })}</span>}
        </span>
      )}
      {time && (
        <span className="ov-line">
          <Clock20Regular aria-hidden="true" />
          <span className="grow">{time.goal ? t('goal.of', { a: dur(time.tracked), b: dur(time.goal.goal) }) : dur(time.tracked)}</span>
          {time.goal && <span className="muted small">{goalText(t, dur, time.goal)}</span>}
        </span>
      )}
    </button>
  );
}

/** A row under the cards that opens one of Overzicht's full pages. */
function AllRow({ which, icon, text }) {
  const t = useT();
  return (
    <button type="button" className="ov-row" onClick={() => useStore.getState().openPage({ type: 'all', which })}>
      <span className="ov-row-icon" aria-hidden="true">{icon}</span>
      <span className="stack grow" style={{ gap: 0, minWidth: 0 }}>
        <span>{t(`all.${which}`)}</span>
        <span className="muted small ellipsis">{text}</span>
      </span>
      <ChevronRight16Regular aria-hidden="true" />
    </button>
  );
}

/**
 * Overzicht (step4-6.md section 5): the totals in the app's order, a card per project (a grid on a
 * wide window), then Alle taken, Alle routines and Alle registraties.
 */
export function OverviewPlace() {
  const t = useT();
  const dur = useDuration();
  const ov = useOverview();
  const period = useStore((s) => s.device.overviewPeriod);
  const setPeriod = useStore((s) => s.setOverviewPeriod);
  const loadOverviewTime = useStore((s) => s.loadOverviewTime);
  const timeErrors = useStore((s) => s.overviewTime.errors);
  useEffect(() => {
    loadOverviewTime();
  }, [loadOverviewTime, period]);
  const { totals, rows } = ov;
  return (
    <div className="place-body overview-place">
      {period.kind === 'custom' && (
        <div className="row ov-custom">
          <DateInput value={period.from} onChange={(v) => v && setPeriod({ ...period, from: v })} aria-label={t('overview.from')} />
          <span aria-hidden="true">–</span>
          <DateInput value={period.to} onChange={(v) => v && setPeriod({ ...period, to: v })} aria-label={t('overview.to')} />
        </div>
      )}
      <div className="ov-totals">
        <Total icon={<TaskListLtr20Regular />} label={t('main.tasks')} value={totals.tasks.open} sub={totals.tasks.late ? t('overview.lateLine', { n: totals.tasks.late }) : t('overview.noneLate')} red={totals.tasks.late > 0} />
        {totals.routines && (
          <Total icon={<ArrowRepeatAll20Regular />} label={t('main.routines')} value={totals.routines.pct == null ? '–' : `${totals.routines.pct}%`} sub={totals.routines.missed ? t('overview.missedLine', { n: totals.routines.missed }) : t('overview.routinesLine', { done: totals.routines.done, total: totals.routines.total })} red={totals.routines.missed > 0} />
        )}
        {totals.time && <Total icon={<Clock20Regular />} label={t('overview.worked')} value={dur(totals.time.minutes)} sub={diffText(t, dur, totals.time.diff)} />}
      </div>
      {Object.keys(timeErrors).length > 0 && (
        <p className="error-line" role="alert">
          <ErrorCircle16Regular aria-hidden="true" /> {t('time.allFailed')}
        </p>
      )}
      {ov.cards.length > 0 && (
        <div className="ov-grid">
          {ov.cards.map((c) => (
            <ProjectCard key={c.project.id} card={c} />
          ))}
        </div>
      )}
      <div className="ov-rows">
        <AllRow which="tasks" icon={<TaskListLtr20Regular />} text={joinParts([t('overview.tasksLine', { n: rows.tasks.open }), rows.tasks.late ? t('overview.lateLine', { n: rows.tasks.late }) : ''])} />
        <AllRow which="routines" icon={<ArrowRepeatAll20Regular />} text={joinParts([t('overview.routinesCount', { n: rows.routines.count }), rows.routines.paused ? t('overview.pausedLine', { n: rows.routines.paused }) : ''])} />
        {rows.time && <AllRow which="time" icon={<Clock20Regular />} text={dur(rows.time.minutes)} />}
      </div>
    </div>
  );
}

/** Overzicht's full pages: today's boards with their filters (Back in the top bar returns). */
export function AllPage({ which }) {
  if (which === 'routines') return <RoutinesBoard />;
  if (which === 'time') return <TimeBoard />;
  return <TasksBoard />;
}

// The project page.

/** The project's open tasks in deadline groups (Taken tab). */
function ProjectTasks({ project }) {
  const t = useT();
  const tasks = useTaskList();
  const weekStart = useStore((s) => s.settings.weekStart);
  const hour = useStore((s) => Math.floor(s.now / 3600000));
  const buckets = useMemo(() => deadlineBuckets(tasks.filter((x) => x.projectId === project.id && !x.done), new Date(hour * 3600000), weekStart, [project.id]), [tasks, project.id, hour, weekStart]);
  if (!buckets.length) return <p className="empty">{t('tasks.empty')}</p>;
  return (
    <div className="cols">
      {buckets.map((b) => (
        <section key={b.id} className="bucket" aria-label={t(`bucket.${b.kind}`)}>
          <h3 className={b.kind === 'overdue' ? 'late' : ''}>
            <span className="grow ellipsis">{t(`bucket.${b.kind}`)}</span>
            <span className="count">{b.tasks.length}</span>
          </h3>
          {b.tasks.map((task) => (
            <TaskCard key={task.key} task={task} plan />
          ))}
        </section>
      ))}
    </div>
  );
}

/** The project's routines (Routines tab): today's, the counted ones, the ones not due today, the paused ones last. */
function ProjectRoutineList({ project }) {
  const t = useT();
  const list = useStore((s) => s.routines.list);
  const logs = useStore((s) => s.routineLogs());
  const weekStart = useStore((s) => s.settings.weekStart);
  const now = useStore((s) => s.now);
  const order = useRoutineOrder();
  const repeatText = useRepeatText();
  const own = useMemo(() => projectRoutines(list, order, project), [list, order, project]);
  const ov = useMemo(() => routinesOverview(own, logs, new Date(now), weekStart, order), [own, logs, now, weekStart, order]);
  const shown = new Set([...ov.today, ...ov.day, ...ov.week, ...ov.month].map((x) => x.routine.id));
  const other = own.filter((r) => !r.paused && !shown.has(r.id));
  if (!own.length) return <p className="empty">{t('routines.none')}</p>;
  return (
    <div className="stack project-routines">
      {ov.today.map((x) => (
        <TodayRow key={x.routine.id} item={x} />
      ))}
      {[...ov.day, ...ov.week, ...ov.month].map((x) => (
        <CountRow key={x.routine.id} item={x} />
      ))}
      {other.length > 0 && <h3 className="muted small">{t('routines.notToday')}</h3>}
      {other.map((r) => (
        <button key={r.id} type="button" className="routine-row routine-open" onClick={() => useStore.getState().openPanel({ type: 'routine', id: r.id })}>
          <span className="rt-icon tint-icon" aria-hidden="true">
            <RoutineIcon name={r.icon} size={20} routine={r} />
          </span>
          <span className="routine-text">
            <span className="routine-name">{r.name}</span>
            <span className="muted small ellipsis">{repeatText(r)}</span>
          </span>
        </button>
      ))}
      {ov.paused.length > 0 && <h3 className="muted small">{t('routines.paused')}</h3>}
      {ov.paused.map((r) => (
        <PausedRow key={r.id} routine={r} />
      ))}
    </div>
  );
}

/** The project's time in Alle registraties' period (Tijd tab), newest first. */
function ProjectTime({ project }) {
  const t = useT();
  const dur = useDuration();
  const { list, board } = useTimeData();
  const own = list.filter((e) => e.projectId === project.id).sort((a, b) => b.start - a.start);
  const total = own.reduce((n, e) => n + Math.max(0, ((e.end || new Date()) - e.start) / 60000), 0);
  return (
    <div className="stack">
      <RunningTimers />
      <p className="muted small">{t('project.timeTotal', { d: dur(total) })}</p>
      {own.length ? own.map((e) => <TimeCard key={e.id} e={e} color={project.color} />) : <p className="empty">{board.loading ? t('common.loading') : t('period.none')}</p>}
    </div>
  );
}

/** The project's meeting notes (Verslagen tab), newest first; a click opens the note in Notion. */
function ProjectNotes({ project }) {
  const t = useT();
  const locale = useLocale();
  const notes = useStore((s) => s.projectNotes[project.id]);
  const load = useStore((s) => s.loadProjectNotes);
  const platform = useStore((s) => s.platform);
  useEffect(() => {
    load(project.id);
  }, [load, project.id]);
  if (!notes || (notes.loading && !notes.list.length)) return <p className="empty">{t('common.loading')}</p>;
  if (notes.error && !notes.list.length)
    return (
      <div className="empty">
        <p>{t('notes.loadFailed', { error: notes.error })}</p>
        <button type="button" className="btn" onClick={() => load(project.id)}>
          {t('common.retry')}
        </button>
      </div>
    );
  if (!notes.list.length) return <p className="empty">{t('notes.none')}</p>;
  return (
    <div className="list">
      {notes.list.map((n) => (
        <button key={n.id} type="button" className="list-row result" onClick={() => platform.openExternal(noteUrl(n.id))}>
          <DocumentText20Regular aria-hidden="true" />
          <span className="grow ellipsis">{n.title || t('event.untitled')}</span>
          {n.date && <span className="muted small">{fmtDate(n.date, locale)}</span>}
        </button>
      ))}
    </div>
  );
}

const TAB_ICON = { tasks: <TaskListLtr20Regular />, routines: <ArrowRepeatAll20Regular />, time: <Clock20Regular />, notes: <DocumentText20Regular /> };

/**
 * A project's page (step4-6.md section 5): its colour, name and goal bar, Blok plannen and Timer
 * starten (when it tracks time), ✎ to its settings, and the tabs it has (Taken, Routines, Tijd,
 * Verslagen), the first one open first.
 */
export function ProjectPlace({ id, tab }) {
  const t = useT();
  const dur = useDuration();
  const project = useStore((s) => s.settings.projects.find((p) => p.id === id) || null);
  const projects = useStore((s) => s.settings.projects);
  const routines = useStore((s) => s.routines.list);
  const canTrack = useStore((s) => canTrackTime(s.settings.projects, s.accounts));
  const entries = useKnownEntries();
  const events = useStore((s) => s.events);
  const loaded = useStore((s) => s.loadedRange);
  const weekStart = useStore((s) => s.settings.weekStart);
  const hour = useStore((s) => Math.floor(s.now / 3600000));
  const page = useMemo(() => projectPage(project, routines, projects), [project, routines, projects]);
  const goal = useMemo(() => {
    if (!project) return null;
    const now = new Date(hour * 3600000);
    const back = (now.getDay() - (weekStart % 7) + 7) % 7;
    const from = addDays(dayStart(now), -back);
    return weekGoals({ projects: [project], minutes: weekMinutes(entries, now, weekStart), events, period: { kind: 'week' }, from, to: addDays(from, 7), now, loaded }).rows[project.id] || null;
  }, [project, entries, events, loaded, weekStart, hour]);
  const current = tab && page.tabs.includes(tab) ? tab : page.first;
  const { openPanel, openPage } = useStore.getState();
  if (!project) return <p className="empty">{t('project.gone')}</p>;
  const tracks = !!(project.time || project.toggl) && canTrack;
  return (
    <div className="place-body project-place">
      <header className="project-head tinted" style={{ '--c': project.color }}>
        <div className="row" style={{ gap: 8 }}>
          <span className="sq" aria-hidden="true" />
          <h2 className="grow ellipsis project-name">{project.name}</h2>
          <IconButton label={t('project.edit')} onClick={() => openPanel({ type: 'settings', page: 'projects', sub: { kind: 'project', id: project.id, title: project.name } })}>
            <Edit20Regular />
          </IconButton>
        </div>
        {goal && (
          <div className="goal-line">
            <GoalBar row={goal} color={project.color} />
            <span className="muted small">{joinParts([t('goal.of', { a: dur(goal.tracked), b: dur(goal.goal) }), goalText(t, dur, goal)])}</span>
          </div>
        )}
        <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
          <button type="button" className="btn" onClick={() => openPanel({ type: 'new', kind: 'event', project: project.name })}>
            <CalendarAdd20Regular />
            {t('project.planBlock')}
          </button>
          {tracks && project.time && (
            <button type="button" className="btn" onClick={() => openPanel({ type: 'new', kind: 'timer', timer: { projectId: project.id, description: '' } })}>
              <Play16Filled />
              {t('project.startTimer')}
            </button>
          )}
        </div>
      </header>
      {page.tabs.length > 0 && (
        <div className="project-tabs" role="tablist" aria-label={project.name}>
          {page.tabs.map((x) => (
            <button key={x} type="button" role="tab" aria-selected={x === current} className={`project-tab${x === current ? ' on' : ''}`} onClick={() => openPage({ type: 'project', id: project.id, tab: x })}>
              <span aria-hidden="true">{TAB_ICON[x]}</span>
              {t(`project.tab.${x}`)}
            </button>
          ))}
        </div>
      )}
      <div className="project-body" role="tabpanel">
        {current === 'tasks' && <ProjectTasks project={project} />}
        {current === 'routines' && <ProjectRoutineList project={project} />}
        {current === 'time' && <ProjectTime project={project} />}
        {current === 'notes' && <ProjectNotes project={project} />}
        {!current && <p className="empty">{t('project.nothing')}</p>}
      </div>
    </div>
  );
}

// Windows: mini Vandaag.

/**
 * Mini Vandaag (step4-6.md section 8): the timer card on top (as the mini timer), then the current
 * block's tasks with ✓ and ▶ and the next item. Same window and setting as the mini timer.
 */
export function MiniToday() {
  const t = useT();
  const view = useToday();
  const tasks = view.now && view.now.tasks ? view.now.tasks : [];
  const next = view.later.items.find((it) => it.start >= new Date()) || null;
  return (
    <div className="mini-today">
      <MiniTimer
        extra={
          <>
            {tasks.length > 0 && (
              <section className="stack" style={{ gap: 6 }} aria-label={t('today.now')}>
                <h3 style={{ fontSize: 14 }}>{t('today.now')}</h3>
                {tasks.map((task) => (
                  <TaskCard key={task.key} task={task} />
                ))}
              </section>
            )}
            {next && (
              <section className="stack" style={{ gap: 6 }} aria-label={t('today.next')}>
                <h3 style={{ fontSize: 14 }}>{t('today.next')}</h3>
                <LaterItem item={next} />
              </section>
            )}
          </>
        }
      />
    </div>
  );
}
