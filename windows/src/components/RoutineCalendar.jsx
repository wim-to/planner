// Routines in the calendar (docs/planner-spec.md, "Routines"): only planned moments show there, as a
// one-row block (with a time) or a chip (the whole day). As a task: a click opens the routine (with
// the moment in its Planning card) and a drag moves it. The side panel's Routines tab lists the
// routines as cards, to drag on or to plan with the calendar button.
import { useMemo, useState } from 'react';
import { BlockMenu } from './BlockMenu.jsx';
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
import { isKeyboardClick } from '../lib/uiHelpers.js';
import { filterRoutines, normalizeRoutinesFilter, planSections, routineProject, routinesFilterOn, unplannedOnly } from '../lib/routines.js';
import { RoutineIcon, useRepeatText, useRoutineOrder } from './Routines.jsx';
import { FoldHeading, IconButton, fmtTime, useBusy, useFolded, useT } from './ui.jsx';
import { routineFoldKey } from '../lib/fold.js';

/** The neutral colour of a routine without a known project in the calendar. */
export const ROUTINE_COLOR = 'var(--text-2)';

/** A routine's colour in the calendar: its project's, as a task takes its project's (step3.md section 3); else ROUTINE_COLOR. */
export const routineColor = (r, projects) => (routineProject(r, projects) || {}).color || ROUTINE_COLOR;

/** "08:00" in the user's time format. */
const timeText = (hhmm) => fmtTime(new Date(2000, 0, 1, Number(hhmm.slice(0, 2)), Number(hhmm.slice(3, 5))));

const DONE = new Set(['done', 'skipped']);

/**
 * Done and skipped as a small symbol. Missed has none: its name is in the overdue colour, as an
 * overdue task's date (Wim, 2026-12-14: no "!"); the screen reader still hears the state.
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

/** What a routine block says to a screen reader and on hover. */
function momentLabel(m, t) {
  return `${m.routine.name}, ${m.time || t('routines.planAllDay')}, ${t(`routines.state.${m.state}`)}`;
}

/** A routine moment in the time grid of the Week and Dag views: a click opens the routine, a drag moves it. */
export function RoutineBlock({ block, hourH, rowH }) {
  const t = useT();
  const m = block.moment;
  const color = useStore((s) => routineColor(m.routine, s.settings.projects));
  const width = 100 / block.cols;
  // Its menu: Tijd blokkeren (docs/redesign/step3.md section 4), unless it has no project or is in a block.
  const [menu, setMenu] = useState(null);
  const blockable = useStore((s) => !!s.blockTimeOf({ moment: m }));
  const items = blockable ? [{ id: 'blockTime', label: t('menu.blockTime'), run: () => useStore.getState().blockTime({ moment: m }) }] : [];
  const onContextMenu = (e) => {
    if (!items.length) return;
    e.preventDefault();
    e.stopPropagation();
    setMenu({ x: e.clientX, y: e.clientY });
  };
  const onPointerDown = (e) => {
    e.stopPropagation();
    if (e.button !== 0 && e.pointerType === 'mouse') return;
    const rect = e.currentTarget.getBoundingClientRect();
    startDrag(
      e,
      { type: 'routine', routine: m.routine, moment: m, offset: ((e.clientY - rect.top) / hourH) * 60 },
      { label: m.routine.name, onClick: () => openMoment(m), source: e.currentTarget },
    );
  };
  return (
    <div
      // Drawn as a planned task without an end (Wim, 2026-12-14): dashed, one line with the time.
      className={`block task short routine-block ${DONE.has(m.state) ? 'past' : ''} ${m.state === 'missed' ? 'missed' : ''}`}
      style={{
        top: (block.start / 60) * hourH,
        height: rowH,
        left: `calc(${block.col * width}% + 2px)`,
        width: `calc(${width}% - 10px)`,
        '--c': color,
      }}
      onPointerDown={onPointerDown}
      onContextMenu={onContextMenu}
    >
      {menu && <BlockMenu at={menu} items={items} label={m.routine.name} onClose={() => setMenu(null)} />}
      <button
        type="button"
        className="block-open"
        aria-label={momentLabel(m, t)}
        aria-haspopup={items.length ? 'menu' : undefined}
        aria-keyshortcuts={items.length ? 'Shift+F10' : undefined}
        onKeyDown={(e) => {
          if (items.length && (e.key === 'ContextMenu' || (e.shiftKey && e.key === 'F10'))) {
            e.preventDefault();
            const r = e.currentTarget.getBoundingClientRect();
            setMenu({ x: r.left + 8, y: r.top + 8 });
          }
        }}
        onClick={(e) => isKeyboardClick(e) && openMoment(m)}
      >
        <span className="bt">
          <span className="rt-icon" aria-hidden="true">
            <RoutineIcon name={m.routine.icon} size={14} routine={m.routine} />
          </span>
          <span className="ellipsis">{m.routine.name}</span>
          <StateMark state={m.state} />
        </span>
        {m.time && <span className="bm">{timeText(m.time)}</span>}
      </button>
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
  const color = useStore((s) => routineColor(m.routine, s.settings.projects));
  return (
    <button
      type="button"
      className={`${className} routine-chip${DONE.has(m.state) ? ' past' : ''}${m.state === 'missed' ? ' missed' : ''}`}
      // Dashed as a planned task's chip (Wim, 2026-12-14).
      style={{ '--c': color, borderStyle: 'dashed' }}
      aria-label={momentLabel(m, t)}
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
  const projects = order.projects;
  const active = useMemo(() => filterRoutines(list, filter, projects).filter((r) => !r.paused), [list, filter, projects]);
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
        const p = sec.kind === 'project' ? projects.find((x) => x.id === sec.project) : null;
        const title = sec.kind === 'project' ? (p ? p.name : t('routines.noProject')) : t(SECTION_TITLE[sec.kind]);
        return (
          <PlanSection key={sec.kind === 'project' ? `p:${sec.project}` : sec.kind} sec={sec} title={title}>
            {sec.routines.map((r) => {
              const own = routineProject(r, projects);
              return <RoutinePlanRow key={r.id} routine={r} sub={own && group !== 'project' ? `${repeatText(r)} · ${own.name}` : repeatText(r)} />;
            })}
          </PlanSection>
        );
      })}
    </div>
  );
}

/** A group beside the calendar; a project's heading folds it shut or open, shared with the Routines tab (this device). */
function PlanSection({ sec, title, children }) {
  const key = routineFoldKey(sec.project || '');
  const folded = useFolded('routines', key);
  const shut = sec.kind === 'project' && folded;
  return (
    <section className={`bucket${shut ? ' collapsed' : ''}`} aria-label={title}>
      {sec.kind === 'project' ? (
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
function RoutinePlanRow({ routine: r, sub }) {
  const t = useT();
  const open = () => useStore.getState().openPanel({ type: 'routine', id: r.id });
  const drag = (e) => startDrag(e, { type: 'routine', routine: r, moment: null, offset: 0 }, { label: r.name, onClick: open, source: e.currentTarget.closest('.card') });
  const color = useStore((s) => routineColor(r, s.settings.projects));
  return (
    <li className="card routine-card" style={{ '--c': color }}>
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
