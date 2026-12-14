// Routines in the calendar (docs/planner-spec.md, "Routines"): only planned moments show there, as a
// one-row block (with a time) or a chip (the whole day). A click or right-click opens the menu
// (Gedaan, Overslaan, Inplannen…, Uit de kalender, Routine openen); a block drags to another time or
// day. The side panel's Routines tab lists the routines to drag on (or Inplannen… without dragging).
import { useMemo, useRef, useState } from 'react';
import { Checkmark16Regular, Dismiss16Regular, ErrorCircle16Regular } from '@fluentui/react-icons';
import { useStore } from '../store/useStore.js';
import { startDrag, useDropTarget } from '../dnd.js';
import { isKeyboardClick } from '../lib/uiHelpers.js';
import { parseYMD, ymd } from '../lib/dates.js';
import { BlockMenu } from './BlockMenu.jsx';
import { RoutineIcon, Switch, useRepeatText } from './Routines.jsx';
import { DateInput, Field, PanelActions, PanelForm, SidePanel, TimeInput, useBusy, useT } from './ui.jsx';

/** The neutral colour of a routine in the calendar: it belongs to no project or calendar. */
export const ROUTINE_COLOR = 'var(--text-2)';

const DONE = new Set(['done', 'skipped']);

/** A moment's state as a small symbol, so it never rests on colour alone. */
function StateMark({ state }) {
  const t = useT();
  const icon =
    state === 'done' ? <Checkmark16Regular aria-hidden="true" /> : state === 'skipped' ? <Dismiss16Regular aria-hidden="true" /> : state === 'missed' ? <ErrorCircle16Regular aria-hidden="true" /> : null;
  return (
    <>
      {icon && <span className={`rt-mark is-${state}`}>{icon}</span>}
      <span className="sr-only">, {t(`routines.state.${state}`)}</span>
    </>
  );
}

/** The menu of a calendar moment `m` (lib/routines.js calendarMoments). */
function useMomentMenu(m) {
  const t = useT();
  const s = useStore.getState;
  const done = DONE.has(m.state);
  const items = [];
  if (!done) {
    items.push({ id: 'done', label: t('routines.done'), run: () => s().tickMoment(m, 'done') });
    if (!(m.routine.repeat === 'count' && m.routine.period === 'day'))
      items.push({ id: 'skip', label: t('routines.skip'), run: () => s().tickMoment(m, 'skipped') });
  }
  items.push({ id: 'plan', label: t('routines.plan'), run: () => s().openPanel({ type: 'routinePlan', id: m.routine.id, moment: m }) });
  if (m.log && m.log.state === 'planned') items.push({ id: 'unplan', label: t('routines.unplan'), run: () => s().unplanRoutine(m) });
  items.push({ id: 'open', label: t('routines.openRoutine'), run: () => s().openPanel({ type: 'routine', id: m.routine.id }) });
  return items;
}

/** What a routine block says to a screen reader and on hover. */
function momentLabel(m, t) {
  return `${m.routine.name}, ${m.time || t('routines.planAllDay')}, ${t(`routines.state.${m.state}`)}`;
}

/** A routine moment in the time grid of the Week and Dag views. */
export function RoutineBlock({ block, hourH, rowH }) {
  const t = useT();
  const m = block.moment;
  const items = useMomentMenu(m);
  const [menu, setMenu] = useState(null);
  const ref = useRef(null);
  const openRef = useRef(null);
  const width = 100 / block.cols;
  const label = momentLabel(m, t);
  const openMenu = (x, y) => setMenu({ x, y });
  const onPointerDown = (e) => {
    if (e.button !== 0 && e.pointerType === 'mouse') return;
    const rect = e.currentTarget.getBoundingClientRect();
    const x = e.clientX;
    const y = e.clientY;
    startDrag(
      e,
      { type: 'routine', routine: m.routine, moment: m, offset: ((e.clientY - rect.top) / hourH) * 60 },
      { label: m.routine.name, onClick: () => openMenu(x, y), source: e.currentTarget },
    );
  };
  const onKey = (e) => {
    if (e.key === 'ContextMenu' || (e.shiftKey && e.key === 'F10')) {
      e.preventDefault();
      const r = ref.current.getBoundingClientRect();
      openMenu(r.left + 8, r.top + 8);
    }
  };
  return (
    <div
      ref={ref}
      className={`block routine-block ${DONE.has(m.state) ? 'past' : ''} ${m.state === 'missed' ? 'missed' : ''}`}
      style={{
        top: (block.start / 60) * hourH,
        height: rowH,
        left: `calc(${block.col * width}% + 2px)`,
        width: `calc(${width}% - 10px)`,
        '--c': ROUTINE_COLOR,
      }}
      onPointerDown={onPointerDown}
      onContextMenu={(e) => {
        e.preventDefault();
        e.stopPropagation();
        openMenu(e.clientX, e.clientY);
      }}
    >
      {menu && (
        <BlockMenu
          at={menu}
          items={items}
          label={m.routine.name}
          onClose={(back) => {
            setMenu(null);
            if (back) openRef.current?.focus();
          }}
        />
      )}
      <button
        type="button"
        ref={openRef}
        className="block-open"
        aria-label={label}
        aria-haspopup="menu"
        aria-keyshortcuts="Shift+F10"
        onClick={(e) => {
          if (!isKeyboardClick(e)) return;
          const r = ref.current.getBoundingClientRect();
          openMenu(r.left + 8, r.top + 8);
        }}
        onKeyDown={onKey}
      >
        <span className="bt">
          <span className="rt-icon" aria-hidden="true">
            <RoutineIcon name={m.routine.icon} size={14} />
          </span>
          <span className="ellipsis">{m.routine.name}</span>
          <StateMark state={m.state} />
        </span>
      </button>
    </div>
  );
}

/**
 * A routine moment as a chip: the all-day row, the month and the Planning list. `when` is shown after
 * the name in the Planning list.
 */
export function RoutineChip({ block, className = 'chip-ev', when = null, drag = true }) {
  const t = useT();
  const m = block.moment;
  const items = useMomentMenu(m);
  const [menu, setMenu] = useState(null);
  const ref = useRef(null);
  const openMenu = (x, y) => setMenu({ x, y });
  const openHere = () => {
    const r = ref.current.getBoundingClientRect();
    openMenu(r.left + 8, r.bottom);
  };
  return (
    <>
      <button
        type="button"
        ref={ref}
        className={`${className} routine-chip${DONE.has(m.state) ? ' past' : ''}`}
        style={{ '--c': ROUTINE_COLOR }}
        aria-label={momentLabel(m, t)}
        aria-haspopup="menu"
        onPointerDown={(e) => {
          if (!drag) return;
          const x = e.clientX;
          const y = e.clientY;
          startDrag(e, { type: 'routine', routine: m.routine, moment: m, offset: 0 }, { label: m.routine.name, onClick: () => openMenu(x, y), source: e.currentTarget });
        }}
        onClick={(e) => (!drag || isKeyboardClick(e)) && openHere()}
        onContextMenu={(e) => {
          e.preventDefault();
          e.stopPropagation();
          openMenu(e.clientX, e.clientY);
        }}
        onKeyDown={(e) => {
          if (e.key === 'ContextMenu' || (e.shiftKey && e.key === 'F10')) {
            e.preventDefault();
            openHere();
          }
        }}
      >
        <span className="rt-icon" aria-hidden="true">
          <RoutineIcon name={m.routine.icon} size={14} />
        </span>
        <span className="ellipsis">{m.routine.name}</span>
        <StateMark state={m.state} />
        {when && <span className="sched-when">{when}</span>}
      </button>
      {menu && (
        <BlockMenu
          at={menu}
          items={items}
          label={m.routine.name}
          onClose={(back) => {
            setMenu(null);
            if (back) ref.current?.focus();
          }}
        />
      )}
    </>
  );
}

/**
 * The side panel's Routines tab: every routine that isn't paused, to drag onto the calendar, with
 * Inplannen… for the keyboard and a right-click. A planned moment dropped here leaves the calendar.
 */
export function RoutinePlanList() {
  const t = useT();
  const list = useStore((s) => s.routines.list);
  const loaded = useStore((s) => s.routines.loaded);
  const repeatText = useRepeatText();
  const active = useMemo(() => list.filter((r) => !r.paused).sort((a, b) => a.name.localeCompare(b.name)), [list]);
  const drop = useDropTarget({
    accepts: (p) => p.type === 'routine' && !!p.moment && p.moment.log && p.moment.log.state === 'planned',
    onDrop: (_pt, p) => useStore.getState().unplanRoutine(p.moment),
  });
  if (loaded && !active.length)
    return (
      <div className="routine-plan-empty">
        <p className="muted">{t('routines.sideNone')}</p>
        <button type="button" className="btn" onClick={() => useStore.getState().openPanel({ type: 'new', kind: 'routine' })}>
          {t('routines.new')}
        </button>
      </div>
    );
  return (
    <ul className="routine-plan-list" ref={drop} aria-label={t('main.routines')}>
      {active.map((r) => (
        <RoutinePlanRow key={r.id} routine={r} sub={repeatText(r)} />
      ))}
    </ul>
  );
}

function RoutinePlanRow({ routine: r, sub }) {
  const t = useT();
  const [menu, setMenu] = useState(null);
  const ref = useRef(null);
  const s = useStore.getState;
  const items = [
    { id: 'plan', label: t('routines.plan'), run: () => s().openPanel({ type: 'routinePlan', id: r.id }) },
    { id: 'open', label: t('routines.openRoutine'), run: () => s().openPanel({ type: 'routine', id: r.id }) },
  ];
  const openHere = () => {
    const b = ref.current.getBoundingClientRect();
    setMenu({ x: b.left + 8, y: b.bottom });
  };
  return (
    <li className="routine-plan-row">
      <button
        type="button"
        ref={ref}
        className="routine-open"
        aria-haspopup="menu"
        onPointerDown={(e) => {
          const x = e.clientX;
          const y = e.clientY;
          startDrag(e, { type: 'routine', routine: r, moment: null, offset: 0 }, { label: r.name, onClick: () => setMenu({ x, y }), source: e.currentTarget });
        }}
        onClick={(e) => isKeyboardClick(e) && openHere()}
        onContextMenu={(e) => {
          e.preventDefault();
          setMenu({ x: e.clientX, y: e.clientY });
        }}
        onKeyDown={(e) => {
          if (e.key === 'ContextMenu' || (e.shiftKey && e.key === 'F10')) {
            e.preventDefault();
            openHere();
          }
        }}
      >
        <span className="routine-icon">
          <RoutineIcon name={r.icon} />
        </span>
        <span className="routine-text">
          <span className="routine-name ellipsis">{r.name}</span>
          <span className="muted ellipsis">{sub}</span>
        </span>
      </button>
      {menu && (
        <BlockMenu
          at={menu}
          items={items}
          label={r.name}
          onClose={(back) => {
            setMenu(null);
            if (back) ref.current?.focus();
          }}
        />
      )}
    </li>
  );
}

/**
 * Inplannen…: a day and a time (or the whole day) for routine `id`, without dragging. With `moment`
 * (a moment already in the calendar) it moves that one.
 */
export function RoutinePlanPanel({ id, moment, onClose }) {
  const t = useT();
  const routine = useStore((s) => s.routines.list.find((x) => x.id === id));
  const [day, setDay] = useState(moment ? moment.day : ymd(new Date()));
  const [time, setTime] = useState(moment ? moment.time || '' : (routine && routine.times && routine.times[0]) || '09:00');
  const [allDay, setAllDay] = useState(moment ? !moment.time : false);
  const [busy, run] = useBusy();
  if (!routine)
    return (
      <SidePanel title={t('main.routines')} onClose={onClose}>
        <p className="muted">{t('routines.gone')}</p>
      </SidePanel>
    );
  const ok = !!day && (allDay || !!time);
  const submit = (e) => {
    e.preventDefault();
    if (!ok) return;
    run(async () => {
      const at = parseYMD(day);
      const p = { routine, moment: moment || null };
      if (await useStore.getState().dropRoutine(p, at, allDay ? null : time)) onClose();
    });
  };
  return (
    <SidePanel title={t('routines.planTitle', { name: routine.name })} onClose={onClose}>
      <PanelForm id="routine-plan" onSubmit={submit}>
        <Field label={t('routines.planDay')}>
          <DateInput value={day} onChange={(v) => setDay(v || '')} />
        </Field>
        <Switch label={t('routines.planAllDay')} checked={allDay} onChange={setAllDay} />
        {!allDay && (
          <Field label={t('routines.time')}>
            <TimeInput value={time} onChange={setTime} />
          </Field>
        )}
        <PanelActions>
          <button type="submit" form="routine-plan" className="btn primary" disabled={busy || !ok} aria-busy={busy || undefined}>
            {t('common.save')}
          </button>
        </PanelActions>
      </PanelForm>
    </SidePanel>
  );
}
