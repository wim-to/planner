// Routines in the calendar (docs/planner-spec.md, "Routines"): only planned moments show there, as a
// one-row block (with a time) or a chip (the whole day). As a task: a click opens the routine (with
// the moment in its Planning card) and a drag moves it. The side panel's Routines tab lists the
// routines as cards, to drag on or to plan with the calendar button.
import { useMemo, useRef, useState } from 'react';
import {
  Add20Regular,
  ArrowRepeatAll24Regular,
  CalendarAdd20Regular,
  Checkmark16Regular,
  Dismiss16Regular,
  ErrorCircle24Regular,
  ReOrderDotsVertical16Regular,
} from '@fluentui/react-icons';
import { useStore } from '../store/useStore.js';
import { startDrag, useDropTarget } from '../dnd.js';
import { afterTouch } from '../lib/dragHold.js';
import { pointerGesture, pullEdge } from '../lib/pointerGesture.js';
import { isKeyboardClick } from '../lib/uiHelpers.js';
import { calendarPast, filterRoutines, normalizeRoutinesFilter, planSections, routinesFilterOn, unplannedOnly } from '../lib/routines.js';
import { RoutineIcon, useRepeatText, useRoutineOrder } from './Routines.jsx';
import { FoldHeading, IconButton, fmtTime, timeText, useBusy, useFolded, useT } from './ui.jsx';
import { categoryFoldKey } from '../lib/fold.js';
import { routinePlace } from '../lib/routineEvents.js';
import { parseYMD } from '../lib/dates.js';
import { resizeEnd, titleLines } from '../lib/planning.js';
import { countsPerDay, momentMenu } from '../lib/contextMenus.js';
import { useContextMenu } from './BlockMenu.jsx';

/** The neutral colour of a routine in the calendar: it belongs to no project or calendar. */
export const ROUTINE_COLOR = 'var(--text-2)';

/** A routine's colour in the calendar: its category's (as a task takes its project's), else ROUTINE_COLOR. */
export const routineColor = (r, conf, projects = null) => routinePlace(r, conf, projects).color || ROUTINE_COLOR;

/**
 * Done and skipped as a small symbol. Missed has none and is no overdue item: it fades as a past one,
 * never in red (Wim, 2026-12-20); the screen reader still hears the state.
 */
function StateMark({ state }) {
  const t = useT();
  const icon =
    state === 'done' ? <Checkmark16Regular aria-hidden="true" /> : state === 'skipped' ? <Dismiss16Regular aria-hidden="true" /> : null;
  return (
    <>
      {icon && <span className={`rt-mark is-${state}`}>{icon}</span>}
      <span className="sr-only">, {t(`routines.state.${state}`)}</span>
    </>
  );
}

/** Opens the routine of moment `m` with that moment in its Planning card (as a task opens its panel). */
function openMoment(m) {
  useStore.getState().openPanel({ type: 'routine', id: m.routine.id, moment: m });
}

/** The right-click menu (and Shift+F10) of a planned routine, in every calendar view (lib/contextMenus.js momentMenu). */
function useMomentMenu(m) {
  const t = useT();
  return useContextMenu(() => {
    const s = useStore.getState();
    const label = {
      open: t('menu.open'),
      done: countsPerDay(m.routine) ? '+1' : t('routines.done'),
      skip: t('routines.skip'),
      plan: t('menu.plan'),
      unplan: t('task.unplan'),
    };
    const run = {
      open: () => openMoment(m),
      done: () => s.tickMoment(m),
      skip: () => s.tickMoment(m, 'skipped'),
      plan: () => s.openPanel({ type: 'routine', id: m.routine.id, moment: m, plan: true }),
      unplan: () => s.unplanRoutine(m),
    };
    return momentMenu(m).map((id) => ({ id, label: label[id], run: run[id] }));
  }, m.routine.name);
}

/** What a routine block says to a screen reader and on hover. */
function momentLabel(m, t) {
  return `${m.routine.name}, ${m.time || t('routines.planAllDay')}, ${t(`routines.state.${m.state}`)}`;
}

/**
 * A routine moment in the time grid of the Week and Dag views: a click opens the routine, a drag moves
 * it. Planned in Google Calendar it is as long as its event (dayBlocks), with a bottom edge to drag to
 * change where it ends, as a task or an event; without a length it is one row, as a task without an end.
 */
export function RoutineBlock({ block, hourH, rowH }) {
  const t = useT();
  const m = block.moment;
  const color = useStore((s) => routineColor(m.routine, s.settings.routines, s.settings.projects));
  const moveRoutineMoment = useStore((s) => s.moveRoutineMoment);
  const ctx = useMomentMenu(m);
  const ref = useRef(null);
  // The end while its bottom edge is dragged (minutes of the day), shown before it is saved.
  const [resizeTo, setResizeTo] = useState(null);
  const width = 100 / block.cols;
  const long = !block.noEnd;
  const end = resizeTo ?? block.end;
  const height = long ? Math.max(rowH, ((end - block.start) / 60) * hourH - 2) : rowH;
  const short = !long || end - block.start <= 35;
  // As Block in Calendar.jsx: no time but while its end is dragged; the name takes the block's lines.
  const sizing = resizeTo !== null;
  const wraps = !short && !sizing;
  const onPointerDown = (e) => {
    e.stopPropagation();
    if (e.button !== 0 && e.pointerType === 'mouse') return;
    const rect = e.currentTarget.getBoundingClientRect();
    startDrag(
      e,
      { type: 'routine', routine: m.routine, moment: m, offset: ((e.clientY - rect.top) / hourH) * 60, duration: long ? block.end - block.start : null },
      { label: m.routine.name, onClick: () => openMoment(m), source: e.currentTarget },
    );
  };
  const onResizeDown = (e) => {
    if (e.button !== 0) return;
    e.stopPropagation();
    if (e.pointerType !== 'touch') e.preventDefault();
    pullEdge(e, { pull: () => pull(e), tap: () => openMoment(m) });
  };
  const pull = (e) => {
    let to = block.end;
    setResizeTo(to);
    // Escape, or a cancelled pointer, changes nothing.
    pointerGesture({
      onMove: (p) => {
        // Read at every move: the hours may have scrolled under the pointer.
        if (!ref.current) return;
        to = resizeEnd(block.start, block.start + ((p.clientY - ref.current.getBoundingClientRect().top) / hourH) * 60);
        setResizeTo(to);
      },
      onDone: () => {
        setResizeTo(null);
        if (to !== block.end) moveRoutineMoment(m, parseYMD(m.day), m.time, { minutes: to - block.start });
        // A click on the edge is a click on the block.
        else if (e.pointerType === 'touch') afterTouch(window, () => openMoment(m));
        else openMoment(m);
      },
      onCancel: () => setResizeTo(null),
    });
  };
  const endText = long ? fmtTime(new Date(2000, 0, 1, 0, end)) : null;
  return (
    <div
      ref={ref}
      // Drawn as a planned task (Wim, 2026-12-14): dashed.
      className={`block task routine-block ${short ? 'short' : ''} ${wraps ? 'wraps' : ''} ${calendarPast(m.state) ? 'past' : ''}`}
      style={{
        top: (block.start / 60) * hourH,
        height,
        left: `calc(${block.col * width}% + 2px)`,
        width: `calc(${width}% - 10px)`,
        '--c': color,
        '--title-lines': wraps ? titleLines(height) : undefined,
      }}
      onPointerDown={onPointerDown}
      onContextMenu={ctx.props.onContextMenu}
    >
      {ctx.menu}
      <button
        type="button"
        className="block-open"
        aria-label={`${momentLabel(m, t)}${endText ? ` – ${endText}` : ''}`}
        onClick={(e) => isKeyboardClick(e) && openMoment(m)}
        onKeyDown={ctx.props.onKeyDown}
        aria-haspopup="menu"
        aria-keyshortcuts="Shift+F10"
      >
        <span className="bt">
          <span className="rt-icon" aria-hidden="true">
            <RoutineIcon name={m.routine.icon} size={14} routine={m.routine} />
          </span>
          <span className="ellipsis">{m.routine.name}</span>
          <StateMark state={m.state} />
        </span>
        {sizing && (
          <span className="bm">
            {timeText(m.time)} <span className="bm-end">– {endText}</span>
          </span>
        )}
      </button>
      {long && (
        <div
          className={`resize-edge${resizeTo !== null ? ' active' : ''}`}
          title={t('menu.resize')}
          aria-hidden="true"
          onPointerDown={onResizeDown}
          onClick={(e) => e.stopPropagation()}
        />
      )}
    </div>
  );
}

/**
 * A routine moment as a chip: the all-day row, the month and the Planning list. `when` is shown after
 * the name in the Planning list. A click opens the routine, a drag moves the moment.
 */
export function RoutineChip({ block, className = 'chip-ev', when = null, drag = true }) {
  const t = useT();
  const m = block.moment;
  const color = useStore((s) => routineColor(m.routine, s.settings.routines, s.settings.projects));
  const ctx = useMomentMenu(m);
  return (
    <>
      {ctx.menu}
      <button
        type="button"
        className={`${className} routine-chip${calendarPast(m.state) ? ' past' : ''}`}
        // Dashed as a planned task's chip (Wim, 2026-12-14).
        style={{ '--c': color, borderStyle: 'dashed' }}
        aria-label={momentLabel(m, t)}
        onContextMenu={ctx.props.onContextMenu}
        onKeyDown={ctx.props.onKeyDown}
        onPointerDown={(e) => {
          if (!drag) return;
          startDrag(e, { type: 'routine', routine: m.routine, moment: m, offset: 0 }, { label: m.routine.name, onClick: () => openMoment(m), source: e.currentTarget });
        }}
        onClick={(e) => (!drag || isKeyboardClick(e)) && openMoment(m)}
      >
        <span className="rt-icon" aria-hidden="true">
          <RoutineIcon name={m.routine.icon} size={14} routine={m.routine} />
        </span>
        <span className="ellipsis">{m.routine.name}</span>
        <StateMark state={m.state} />
        {when && <span className="sched-when">{when}</span>}
      </button>
    </>
  );
}

/**
 * The side panel's Routines tab: every routine that isn't paused, as cards like the tasks beside it.
 * A click opens the routine, the calendar button opens it at its Planning card, a drag plans it. A
 * planned moment dropped here leaves the calendar.
 */
const SECTION_TITLE = { today: 'routines.today', day: 'routines.perDay', week: 'routines.thisWeek', month: 'routines.thisMonth', other: 'routines.notToday' };

export function RoutinePlanList() {
  const t = useT();
  const list = useStore((s) => s.routines.list);
  const loaded = useStore((s) => s.routines.loaded);
  const error = useStore((s) => s.routines.error);
  const [busy, run] = useBusy();
  const repeatText = useRepeatText();
  const filter = useStore((s) => s.device.routinesFilter);
  const group = useStore((s) => s.device.routinesGroup);
  const logs = useStore((s) => s.routineLogs());
  const weekStart = useStore((s) => s.settings.weekStart);
  // Re-sort once an hour (today moves on), not on every clock tick.
  const hour = useStore((s) => Math.floor(s.now / 3600000));
  // The Routines filter and grouping apply here too, as Taken's do to the tasks beside the calendar.
  const scope = useStore((s) => s.device.routinesScope);
  const order = useRoutineOrder();
  const active = useMemo(() => filterRoutines(list, filter).filter((r) => !r.paused), [list, filter]);
  // Niet ingepland: only the routines not planned yet in their current period (Wim, 2026-12-14).
  const sections = useMemo(() => {
    const now = new Date(hour * 3600000);
    return planSections(unplannedOnly(active, logs, scope, now, weekStart), logs, group, now, weekStart, order);
  }, [active, logs, group, hour, weekStart, scope, order]);
  const filteredOut = !active.length && list.some((r) => !r.paused) && routinesFilterOn(filter);
  const drop = useDropTarget({
    accepts: (p) => p.type === 'routine' && !!p.moment && p.moment.log && p.moment.log.state === 'planned',
    onDrop: (_pt, p) => useStore.getState().unplanRoutine(p.moment),
  });
  if (filteredOut)
    return (
      <div className="empty">
        <p>{t('routines.filtered')}</p>
        <button type="button" className="btn" onClick={() => useStore.getState().setDevice({ routinesFilter: normalizeRoutinesFilter(null) })}>
          {t('filter.clear')}
        </button>
      </div>
    );
  if (!active.length) {
    if (error)
      return (
        <div className="empty">
          <span className="empty-icon" aria-hidden="true">
            <ErrorCircle24Regular />
          </span>
          <p>{t('routines.loadFailed', { error })}</p>
          <button type="button" className="btn" disabled={busy} aria-busy={busy || undefined} onClick={() => run(() => useStore.getState().loadRoutines())}>
            {t('common.retry')}
          </button>
        </div>
      );
    if (!loaded)
      return (
        <p className="empty" role="status">
          {t('common.loading')}
        </p>
      );
    return (
      <div className="empty">
        <span className="empty-icon" aria-hidden="true">
          <ArrowRepeatAll24Regular />
        </span>
        <p>{t(list.length ? 'routines.sideAllPaused' : 'routines.none')}</p>
        {!list.length && (
          <button type="button" className="btn" onClick={() => useStore.getState().openPanel({ type: 'new', kind: 'routine' })}>
            <Add20Regular />
            {t('routines.new')}
          </button>
        )}
      </div>
    );
  }
  return (
    <div className="routine-plan-list" ref={drop}>
      {/* No Niet ingepland / Alle row here, as Taken has none (Wim, 2026-12-14): it is on the Routines tab. */}
      {!sections.length && <p className="empty">{t('routines.allPlanned')}</p>}
      {sections.map((sec) => {
        const title = sec.kind === 'category' ? sec.category || t('routines.noCategory') : t(SECTION_TITLE[sec.kind]);
        return (
          <PlanSection key={sec.kind === 'category' ? `c:${sec.category}` : sec.kind} sec={sec} title={title}>
            {sec.routines.map((r) => (
              <RoutinePlanRow key={r.id} routine={r} sub={r.category && group !== 'category' ? `${repeatText(r)} · ${r.category}` : repeatText(r)} />
            ))}
          </PlanSection>
        );
      })}
    </div>
  );
}

/** A group beside the calendar; a category's heading folds it shut or open, shared with the Routines tab (this device). */
function PlanSection({ sec, title, children }) {
  const key = categoryFoldKey(sec.category || '');
  const folded = useFolded('routines', key);
  const shut = sec.kind === 'category' && folded;
  return (
    <section className={`bucket${shut ? ' collapsed' : ''}`} aria-label={title}>
      {sec.kind === 'category' ? (
        <FoldHeading list="routines" foldKey={key} shut={shut}>
          <span className="grow ellipsis">{title}</span>
        </FoldHeading>
      ) : (
        <h3>{title}</h3>
      )}
      {!shut && <ul>{children}</ul>}
    </section>
  );
}

/** One routine in the side panel, as a task card: grip, name, how often, and Inplannen. */
export function RoutinePlanRow({ routine: r, sub }) {
  const t = useT();
  const repeatText = useRepeatText();
  sub = sub ?? (r.category ? `${repeatText(r)} · ${r.category}` : repeatText(r));
  const open = () => useStore.getState().openPanel({ type: 'routine', id: r.id });
  const drag = (e) => startDrag(e, { type: 'routine', routine: r, moment: null, offset: 0 }, { label: r.name, onClick: open, source: e.currentTarget.closest('.card') });
  return (
    <li className="card routine-card" style={{ '--c': ROUTINE_COLOR }}>
      <span className="bar" aria-hidden="true" />
      <span className="grip" aria-hidden="true" onPointerDown={drag}>
        <ReOrderDotsVertical16Regular />
      </span>
      <span className="rt-icon routine-card-icon" aria-hidden="true">
        <RoutineIcon name={r.icon} size={20} routine={r} />
      </span>
      <button type="button" className="body" onPointerDown={drag} onClick={(e) => isKeyboardClick(e) && open()}>
        <div className="ttl">{r.name}</div>
        <div className="meta">
          <span>{sub}</span>
        </div>
      </button>
      <div className="acts">
        <IconButton label={t('plan.for', { title: r.name })} onClick={() => useStore.getState().openPanel({ type: 'routine', id: r.id, plan: true })}>
          <CalendarAdd20Regular />
        </IconButton>
      </div>
    </li>
  );
}
