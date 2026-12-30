// Routines (docs/planner-spec.md, "Routines"): the Routines tab, the form of a routine (in "+" and
// in its own panel) and Instellingen › Routines. The rules are in lib/routines.js, the reads and
// writes in store/routinesSlice.js.
import { RoutinesOverview } from './StatsStrip.jsx';
import { GroupField, SaveDefaultButton, ScopeField, TabBar, useListDiffers } from './TabTop.jsx';
import { useEffect, useMemo, useState } from 'react';
import {
  Add16Regular,
  Add20Regular,
  CalendarAdd20Regular,
  ReOrderDotsVertical16Regular,
  ArrowRepeatAll20Regular,
  ArrowRepeatAll24Regular,
  Checkmark16Regular,
  Delete16Regular,
  Delete20Regular,
  Edit16Regular,
  Dismiss16Regular,
  ErrorCircle16Regular,
  Heart16Filled,
  NextFrame20Regular,
  Filter20Filled,
  Filter20Regular,
  Open16Regular,
} from '@fluentui/react-icons';
import { useStore } from '../store/useStore.js';
import { RoutinePlanChip } from './DateChips.jsx';
import { WeatherTag } from './WeatherLine.jsx';
import { categoryHasWeather, momentItem } from '../lib/weather.js';
import { loadErrorShown, setupState } from '../lib/emptyStates.js';
import { FIELD_ICON } from './fieldIcons.jsx';
import { Field, FoldHeading, IconButton, ProjectLine, Segmented, PanelActions, PanelForm, SidePanel, TimeInput, DateInput, TitleInput, fmtDate, timeText, useBusy, useFocusPlan, useFolded, useLeaveGuard, useLocale, useT } from './ui.jsx';
import { categoryFoldKey, sectionFoldKey } from '../lib/fold.js';
import { Select } from './Select.jsx';
import { FormCard, StateButton } from './FormParts.jsx';
import { PlanInputs } from './Tasks.jsx';
import { planOf, withDay } from '../lib/planFields.js';
import { HealthFields, LogSource } from './HealthFields.jsx';
import { IconPicker, SetIcon, useUsedIcons } from './IconPicker.jsx';
import { categorySections, canDeleteLog, doneTime, COUNT_REMIND_AT, DAY_NAMES, daysLeft, filterRoutines, FIRST_TIME, formatStock, grid, normalizeRoutine, normalizeRoutinesFilter, overview, momentNow, nextOccurrence, pastOccurrences, PERIODS, planChanges, plannedAhead, clearPlanRow, rate, REPEATS, restocked, routineCategories, routineHistory, streak, supplyLow, untickedState, withRepeat } from '../lib/routines.js';
import { routineScopeSplit } from '../lib/stats.js';
import { momentsTick, routineTick } from '../lib/tickState.js';
import { TickCircle } from './TickCircle.jsx';
import { startDrag } from '../dnd.js';
import { useContextMenu } from './BlockMenu.jsx';
import { routineMenu } from '../lib/contextMenus.js';
import { isKeyboardClick, keepEnter } from '../lib/uiHelpers.js';
import { addDays, parseYMD, ymd } from '../lib/dates.js';
import { catSettings, routinePlace } from '../lib/routineEvents.js';

/** The user's order of the routines and their categories (synced settings, Settings › Routines › Volgorde), for routineRank and categoryRank. */
export function useRoutineOrder() {
  const routineOrder = useStore((s) => s.settings.routineOrder);
  const routineCatOrder = useStore((s) => s.settings.routineCatOrder);
  return useMemo(() => ({ routineOrder, routineCatOrder }), [routineOrder, routineCatOrder]);
}

/** A routine's own Notion page. */
const notionUrl = (id) => `https://www.notion.so/${String(id).replace(/-/g, '')}`;

/** The colour of a routine's category (Instellingen › Routines), or null when it has none. */
export function useRoutineColor(r) {
  const conf = useStore((s) => s.settings.routines);
  const projects = useStore((s) => s.settings.projects);
  return r ? routinePlace(r, conf, projects).color : null;
}

/** A routine's icon (the repeat arrows when it has none), in its category's colour when given the routine. */
export function RoutineIcon({ name, size = 20, routine = null }) {
  const color = useRoutineColor(routine);
  return <SetIcon name={name} size={size} color={color || undefined} fallback={ArrowRepeatAll20Regular} />;
}

/** The days a routine repeats on, in the app's language ("ma, wo, vr"). */
export function useDayNames() {
  const locale = useLocale();
  return useMemo(() => {
    // 2024-01-01 was a Monday.
    const fmt = new Intl.DateTimeFormat(locale, { weekday: 'short' });
    return [1, 2, 3, 4, 5, 6, 7].map((d) => fmt.format(new Date(2024, 0, d)).replace(/\.$/, ''));
  }, [locale]);
}

/** How often a routine comes back, in words ("Elke dag · 08:00, 20:00"). */
export function useRepeatText() {
  const t = useT();
  const days = useDayNames();
  return (r) => {
    const how =
      r.repeat === 'count'
        ? t(`routines.countPer.${r.period}`, { n: r.count })
        : r.repeat === 'days'
          ? r.days.length === 7
            ? t('routines.repeat.daily')
            : r.days.map((d) => days[d - 1]).join(', ')
          : r.repeat === 'every'
            ? t('routines.everyDays', { n: r.every })
            : t('routines.repeat.daily');
    return r.repeat !== 'count' && r.times.length ? `${how} · ${r.times.map(timeText).join(', ')}` : how;
  };
}

function openRoutine(r) {
  useStore.getState().openPanel({ type: 'routine', id: r.id });
}

/** One moment of today as a small label: its time and how it went. */
function Moment({ m }) {
  const t = useT();
  return (
    <span className={`routine-moment is-${m.state}`}>
      {m.state === 'done' && (m.log?.hc?.length ? <Heart16Filled aria-hidden="true" /> : <Checkmark16Regular aria-hidden="true" />)}
      {m.state === 'skipped' && <Dismiss16Regular aria-hidden="true" />}
      {m.time ? timeText(m.time) : t('routines.today')}
      <span className="sr-only"> {t(`routines.state.${m.state}`)}</span>
    </span>
  );
}

/**
 * A routine's tick circle (as a task's, TickCircle.jsx) in its category's colour with its icon
 * inside: a click ticks the next moment off, or adds one to a count routine, at once; the toast
 * offers Ongedaan maken (Wim, 2026-12-16).
 */
export function RoutineTick({ routine: r, tick }) {
  const t = useT();
  const color = useRoutineColor(r) || 'var(--accent)';
  const [busy, run] = useBusy();
  return (
    <TickCircle
      color={color}
      progress={tick.progress}
      done={tick.done}
      skipped={tick.skipped}
      label={tick.count ? t('routines.plusOneLabel', { name: r.name }) : t('routines.doneFor', { name: r.name })}
      state={t(tick.skipped ? 'routines.state.skipped' : tick.done ? 'routines.state.done' : 'routines.state.open')}
      disabled={busy}
      // The second click of a double click would land on the row that moved up, and tick another routine. A counted one stays put.
      onClick={tick.canTick ? (e) => (tick.count || e.detail < 2) && run(() => useStore.getState().tickRoutine(r)) : null}
      inner={<RoutineIcon name={r.icon} size={16} routine={r} />}
    />
  );
}

/** A routine's right-click menu (lib/contextMenus.js): open, tick off ("+1" for a counted one), skip and plan. Its card and its rows on the Routines page. */
function useRoutineMenu(r, tick) {
  const t = useT();
  return useContextMenu(() => {
    const s = useStore.getState();
    const label = { open: t('menu.open'), done: tick.count ? '+1' : t('routines.done'), skip: t('routines.skip'), plan: t('menu.plan') };
    const run = {
      open: () => openRoutine(r),
      done: () => s.tickRoutine(r),
      skip: () => s.skipRoutine(r),
      plan: () => s.openPanel({ type: 'routine', id: r.id, plan: true }),
    };
    return routineMenu({ canTick: tick.canTick, canSkip: tick.canSkip }).map((id) => ({ id, label: label[id], run: run[id] }));
  }, r.name);
}

/** Overslaan for a routine's next moment, the same icon button everywhere. */
export function RoutineSkip({ routine: r }) {
  const t = useT();
  const [busy, run] = useBusy();
  return (
    <IconButton label={t('routines.skipFor', { name: r.name })} disabled={busy} onClick={() => run(() => useStore.getState().skipRoutine(r))}>
      <NextFrame20Regular />
    </IconButton>
  );
}

/** A routine with fixed moments in "Vandaag": the tick circle, its moments, and Overslaan for the next one. */
function TodayRow({ item }) {
  const { routine: r, states } = item;
  const tick = momentsTick(states);
  const ctx = useRoutineMenu(r, tick);
  return (
    <div className={`routine-row${tick.done ? ' is-done' : ''}`} {...ctx.props}>
      {ctx.menu}
      <RoutineTick routine={r} tick={tick} />
      <button type="button" className="routine-open" onClick={() => openRoutine(r)}>
        <span className="routine-text">
          <span className="routine-name">{r.name}</span>
          <span className="routine-moments">
            {states.map((m, i) => (
              <Moment key={i} m={m} />
            ))}
          </span>
          <LowSupply routine={r} />
        </span>
      </button>
      {tick.canSkip && (
        <span className="routine-acts">
          <RoutineSkip routine={r} />
        </span>
      )}
    </div>
  );
}

/** "Bijna op: nog 5 pil(len)" under a routine whose supply is low. */
function LowSupply({ routine: r }) {
  const t = useT();
  const locale = useLocale();
  if (!supplyLow(r)) return null;
  return (
    <span className="routine-low">
      <ErrorCircle16Regular aria-hidden="true" />
      <span>{t('routines.supplyLow', { n: `${formatStock(r.supply.stock, locale)} ${r.supply.unit}`.trim() })}</span>
    </span>
  );
}

/** A "X keer per dag/week/maand" routine: the ring fills towards the target, a click adds one; its progress in words ("1 van 3"). */
function CountRow({ item }) {
  const t = useT();
  const { routine: r, progress: p } = item;
  const full = p.done >= p.target;
  const logs = useStore((s) => s.routineLogs());
  const key = r.id.replace(/-/g, '');
  // What Health Connect counted last in this period ("♥ Hardlopen, 32 min").
  const auto = logs.find((l) => l.routine === key && l.hc?.length && l.label && l.day >= p.from && l.day <= p.to);
  const tick = { progress: Math.min(1, p.done / Math.max(1, p.target)), done: full, skipped: false, canTick: true, canSkip: false, count: true };
  const ctx = useRoutineMenu(r, tick);
  return (
    <div className={`routine-row${full ? ' is-done' : ''}`} {...ctx.props}>
      {ctx.menu}
      <RoutineTick routine={r} tick={tick} />
      <button type="button" className="routine-open" onClick={() => openRoutine(r)}>
        <span className="routine-text">
          <span className="routine-name">{r.name}</span>
          <span className="muted small">{t('routines.progress', { done: p.done, target: p.target })}</span>
          {auto && (
            <span className="log-source ellipsis">
              <Heart16Filled className="hc-heart" aria-label={t('routines.hc.fromHc')} />
              {auto.label}
            </span>
          )}
          <LowSupply routine={r} />
        </span>
      </button>
    </div>
  );
}

/**
 * A routine as a card in the list beside the calendar, with the tasks (Wim, 2026-12-16): the tick
 * circle (only its icon when nothing is due today: there is nothing to tick), its name, how often it comes
 * back and when it is planned next, Overslaan and Inplannen; dragged onto the calendar it is planned.
 */
export function RoutineCard({ routine: r, sub }) {
  const t = useT();
  const repeatText = useRepeatText();
  const logs = useStore((s) => s.routineLogs());
  const weekStart = useStore((s) => s.settings.weekStart);
  const minute = useStore((s) => Math.floor(s.now / 60000));
  const tick = useMemo(() => routineTick(r, logs, new Date(minute * 60000), weekStart), [r, logs, minute, weekStart]);
  const planned = useMemo(() => plannedAhead(r, logs, new Date(minute * 60000), 1)[0], [r, logs, minute]);
  const color = useRoutineColor(r) || 'var(--accent)';
  sub = sub ?? (r.category ? `${repeatText(r)} · ${r.category}` : repeatText(r));
  const drag = (e) => startDrag(e, { type: 'routine', routine: r, moment: null, offset: 0 }, { label: r.name, onClick: () => openRoutine(r), source: e.currentTarget.closest('.card') });
  const ctx = useRoutineMenu(r, tick);
  return (
    <li className={`card routine-card${tick.done && !tick.count ? ' is-done' : ''}`} style={{ '--c': color }} {...ctx.props}>
      {ctx.menu}
      <span className="bar" aria-hidden="true" />
      <span className="grip" aria-hidden="true" onPointerDown={drag}>
        <ReOrderDotsVertical16Regular />
      </span>
      {tick.canTick || tick.done ? (
        <RoutineTick routine={r} tick={tick} />
      ) : (
        <span className="tick-circle" aria-hidden="true">
          <RoutineIcon name={r.icon} routine={r} />
        </span>
      )}
      <button type="button" className="body" onPointerDown={drag} onClick={(e) => isKeyboardClick(e) && openRoutine(r)}>
        <div className="ttl">{r.name}</div>
        <div className="meta">
          <span>{sub}</span>
          <RoutinePlanChip moment={planned} />
        </div>
      </button>
      <div className="acts">
        {tick.canSkip && <RoutineSkip routine={r} />}
        <IconButton label={t('plan.for', { title: r.name })} onClick={() => useStore.getState().openPanel({ type: 'routine', id: r.id, plan: true })}>
          <CalendarAdd20Regular />
        </IconButton>
      </div>
    </li>
  );
}

function PausedRow({ routine: r }) {
  const t = useT();
  const text = useRepeatText();
  return (
    <div className="routine-row is-paused">
      <button type="button" className="routine-open" onClick={() => openRoutine(r)}>
        <span className="routine-icon">
          <RoutineIcon name={r.icon} routine={r} />
        </span>
        <span className="routine-text">
          <span className="routine-name">{r.name}</span>
          <span className="muted small ellipsis">{text(r)}</span>
        </span>
      </button>
      <span className="routine-acts">
        <button type="button" className="btn small" onClick={() => useStore.getState().setRoutinePaused(r, false)}>
          {t('routines.resume')}
        </button>
      </span>
    </div>
  );
}

/**
 * A column of the Routines tab, as Taken's columns (Wim, 2026-12-14): every column folds shut or
 * open (this device), and its heading shows how many routines it holds; a category's heading has
 * the category's colour (audit 2026-12-14: Taken, Routines and Tijd fold alike).
 */
function Section({ foldKey, title, count, color, children }) {
  const shut = useFolded('routines', foldKey);
  return (
    <section className={`bucket routine-section${shut ? ' collapsed' : ''}`} aria-label={title}>
      <FoldHeading list="routines" foldKey={foldKey} shut={shut}>
        {color !== undefined && <span className="sq" style={{ '--c': color || undefined }} aria-hidden="true" />}
        <span className="grow ellipsis">{title}</span>
        {count > 0 && (
          <span className="count" aria-hidden="true">
            {count}
          </span>
        )}
      </FoldHeading>
      {!shut && <div className="routine-list">{children}</div>}
    </section>
  );
}

/** Routines that need Notion first: where to set them up. */
function RoutinesSetup() {
  const t = useT();
  const notion = useStore((s) => s.accounts.notion.connected);
  // The settings may still come (first start on this device): not "nothing is set up" yet.
  const pending = useStore((s) => setupState(s.settingsPending) === 'loading');
  if (pending)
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
      <p>{t(notion ? 'routines.noDbs' : 'routines.noNotion')}</p>
      <button type="button" className="btn" onClick={() => useStore.getState().openPanel({ type: 'settings', page: 'routines' })}>
        {t('settings.go')}
      </button>
    </div>
  );
}

/** The Routines tab: today's routines, the counted ones by period, and the paused ones. */
export function RoutinesBoard() {
  const t = useT();
  const state = useStore((s) => s.routines);
  const ready = useStore((s) => s.routinesReady());
  const now = useStore((s) => s.now);
  const weekStart = useStore((s) => s.settings.weekStart);
  const load = useStore((s) => s.loadRoutines);
  const [busy, run] = useBusy();
  useEffect(() => {
    if (ready && !state.loaded && !state.loading) load();
  }, [ready, state.loaded, state.loading, load]);
  const filter = useStore((s) => s.device.routinesFilter);
  const group = useStore((s) => s.device.routinesGroup);
  const scope = useStore((s) => s.device.routinesScope);
  const conf = useStore((s) => s.settings.routines);
  // Niet ingepland (Wim, 2026-12-14): as beside the calendar, the routines with nothing planned now.
  // The log with the moments planned in Google Calendar, as beside the calendar and on the phone.
  const logs = useStore((s) => s.routineLogs());
  // The list follows its filter; the summary counts every routine with its own filter (Wim, 2026-12-17).
  const shown = useMemo(() => routineScopeSplit(filterRoutines(state.list, filter), logs, scope, new Date(now), weekStart).list, [state.list, logs, filter, scope, now, weekStart]);
  const order = useRoutineOrder();
  const ov = useMemo(() => overview(shown, logs, new Date(now), weekStart, order), [shown, logs, now, weekStart, order]);
  const none = !state.list.length;
  const online = useStore((s) => s.online);
  const filteredOut = !none && !shown.length;
  const summary = ready && !none ? <RoutinesOverview routines={state.list} /> : null;
  const row = ({ kind, item }) =>
    kind === 'today' ? <TodayRow key={item.routine.id} item={item} /> : kind === 'count' ? <CountRow key={item.routine.id} item={item} /> : <PausedRow key={item.id} routine={item} />;
  return (
    <div className="board-view">
      <TabBar tab="routines">{ready && !none && <RoutineActions />}</TabBar>
      <div className="board-body">
        {!ready ? (
          <RoutinesSetup />
        ) : (
          <>
            {state.error && loadErrorShown({ online, empty: none }) && (
              <div className="error-line load-errors" role="alert">
                <ErrorCircle16Regular aria-hidden="true" style={{ flex: 'none', marginTop: 2 }} />
                <span className="grow">{t('routines.loadFailed', { error: state.error })}</span>
                <button type="button" className="btn small" disabled={busy} aria-busy={busy || undefined} onClick={() => run(load)}>
                  {t('common.retry')}
                </button>
              </div>
            )}
            {none && !state.error && (
              <div className="empty">
                <span className="empty-icon" aria-hidden="true">
                  <ArrowRepeatAll24Regular />
                </span>
                <p>{state.loaded ? t('routines.none') : t('common.loading')}</p>
                {state.loaded && (
                  <button type="button" className="btn" onClick={() => useStore.getState().openPanel({ type: 'new', kind: 'routine' })}>
                    <Add20Regular />
                    {t('routines.new')}
                  </button>
                )}
              </div>
            )}
            {summary}
            {filteredOut && (
              <div className="empty">
                <p>{t('routines.filtered')}</p>
                <button type="button" className="btn" onClick={() => useStore.getState().setDevice({ routinesFilter: normalizeRoutinesFilter(null), routinesScope: 'all' })}>
                  {t('filter.clear')}
                </button>
              </div>
            )}
            {!none && !filteredOut && group === 'category' && (
              <div className="cols">
                {categorySections(ov, order).map((sec) => (
                  <Section
                    key={sec.category ?? '\u0000paused'}
                    foldKey={categoryFoldKey(sec.category)}
                    title={sec.category === null ? t('routines.paused') : sec.category || t('routines.noCategory')}
                    count={sec.items.length}
                    color={sec.category === null ? undefined : catSettings(conf, sec.category).color || null}
                  >
                    {sec.items.map(row)}
                  </Section>
                ))}
              </div>
            )}
            {!none && !filteredOut && group !== 'category' && (
              <div className="cols">
                <Section foldKey={sectionFoldKey('today')} title={t('routines.today')} count={ov.today.length}>
                  {ov.today.length ? ov.today.map((x) => <TodayRow key={x.routine.id} item={x} />) : <p className="muted small routine-empty">{t('routines.noneToday')}</p>}
                </Section>
                {ov.day.length > 0 && <Section foldKey={sectionFoldKey('day')} title={t('routines.perDay')} count={ov.day.length}>{ov.day.map((x) => <CountRow key={x.routine.id} item={x} />)}</Section>}
                {ov.week.length > 0 && <Section foldKey={sectionFoldKey('week')} title={t('routines.thisWeek')} count={ov.week.length}>{ov.week.map((x) => <CountRow key={x.routine.id} item={x} />)}</Section>}
                {ov.month.length > 0 && <Section foldKey={sectionFoldKey('month')} title={t('routines.thisMonth')} count={ov.month.length}>{ov.month.map((x) => <CountRow key={x.routine.id} item={x} />)}</Section>}
                {ov.paused.length > 0 && <Section foldKey={categoryFoldKey(null)} title={t('routines.paused')} count={ov.paused.length}>{ov.paused.map((r) => <PausedRow key={r.id} routine={r} />)}</Section>}
              </div>
            )}
          </>
        )}
      </div>
    </div>
  );
}

/** The Routines filter button, at the end of the list's row: a dot while the list differs from its default. */
export function RoutineActions() {
  const t = useT();
  const on = useListDiffers('routines');
  const title = t('filter.routines');
  return (
    <IconButton label={on ? t('filter.activeLabel', { title }) : title} className={`icon-btn${on ? ' has-dot' : ''}`} onClick={() => useStore.getState().openPanel({ type: 'routinesFilter' })}>
      {on ? <Filter20Filled /> : <Filter20Regular />}
    </IconButton>
  );
}

/**
 * The Routines filter (docs/planner-spec.md, "Routines", "Filter"), kept on this device, as the
 * phone's: Groeperen, Niet ingepland, the period, Gepauzeerd tonen and a checkbox per category.
 * Wissen returns to the list's default; Opslaan als standaard makes this the default.
 */
export function RoutinesFilterPanel({ onClose }) {
  const t = useT();
  const list = useStore((s) => s.routines.list);
  const filter = useStore((s) => s.device.routinesFilter);
  const setDevice = useStore((s) => s.setDevice);
  const order = useRoutineOrder();
  const cats = routineCategories(list, order);
  const withNone = list.some((r) => !r.category);
  const changed = useListDiffers('routines');
  const toggle = (cat, show) => setDevice({ routinesFilter: { ...filter, hidden: show ? filter.hidden.filter((x) => x !== cat) : [...filter.hidden, cat] } });
  return (
    <SidePanel title={t('filter.routines')} onClose={onClose}>
      <GroupField tab="routines" />
      <ScopeField tab="routines" />
      <label className="check">
        <input type="checkbox" checked={filter.paused} onChange={(e) => setDevice({ routinesFilter: { ...filter, paused: e.target.checked } })} />
        {t('routines.showPaused')}
      </label>
      {cats.length > 0 && (
        <fieldset className="stack" style={{ border: 0, padding: 0, margin: 0, gap: 0 }}>
          <legend className="section-title">{t('routines.categories')}</legend>
          {cats.map((c) => (
            <label key={c} className="check">
              <input type="checkbox" checked={!filter.hidden.includes(c)} onChange={(e) => toggle(c, e.target.checked)} />
              {c}
            </label>
          ))}
          {withNone && (
            <label className="check">
              <input type="checkbox" checked={!filter.hidden.includes('')} onChange={(e) => toggle('', e.target.checked)} />
              {t('routines.noCategory')}
            </label>
          )}
        </fieldset>
      )}
      <PanelActions more={<SaveDefaultButton tab="routines" onClose={onClose} />}>
        <button type="button" className="btn primary" onClick={onClose}>
          {t('common.done')}
        </button>
        <button type="button" className="btn" disabled={!changed} onClick={() => useStore.getState().resetList('routines')}>
          {t('filter.reset')}
        </button>
      </PanelActions>
    </SidePanel>
  );
}

/** Categorie in a routine's form: one of the categories in use, none, or a new one typed in. */
function CategoryField({ value, onChange }) {
  const t = useT();
  const list = useStore((s) => s.routines.list);
  const order = useRoutineOrder();
  const cats = routineCategories(list, order);
  const [typing, setTyping] = useState(false);
  const NEW = '\u0000new';
  const known = !value || cats.includes(value);
  if (typing || !known)
    return (
      <Field label={t('routines.category')} icon={FIELD_ICON.category}>
        <input className="input" value={value} autoFocus={typing} placeholder={t('routines.newCategory')} onChange={(e) => onChange(e.target.value)} onBlur={() => setTyping(false)} maxLength={100} />
      </Field>
    );
  return (
    <Field label={t('routines.category')} icon={FIELD_ICON.category}>
      <Select
        value={value || ''}
        onChange={(v) => (v === NEW ? (onChange(''), setTyping(true)) : onChange(v))}
        options={[['', t('routines.noCategory')], ...cats.map((c) => [c, c]), [NEW, t('routines.newCategory')]]}
      />
    </Field>
  );
}

/**
 * The fields of a routine. [value]/[onChange] hold the whole routine; the name can come from outside ("+").
 * Where it belongs first ([place]: a new routine's project), then how often and when, its reminders,
 * supply and last the (large) icon picker (Wim, 2026-12-17: a logical order). Android: RoutineFields.
 */
function RoutineFields({ value: r, onChange, name, onName, place = null }) {
  const used = useUsedIcons();
  const t = useT();
  const days = useDayNames();
  const set = (patch) => onChange({ ...r, ...patch });
  const times = r.times;
  const catColor = useRoutineColor(r) || undefined;
  return (
    <>
      <TitleInput value={name} onChange={onName} label={t('routines.name')} placeholder={t('routines.name')} required autoFocus />
      <FormCard>
        {place}
        <CategoryField value={r.category || ''} onChange={(category) => set({ category })} />
      </FormCard>
      <FormCard title={t('routines.repeatTitle')}>
        <Field label={t('routines.repeatLabel')} icon={FIELD_ICON.repeat}>
          <Select value={r.repeat} onChange={(v) => onChange(withRepeat(r, v))} options={REPEATS.map((k) => [k, t(`routines.repeat.${k}`)])} />
        </Field>
        {r.repeat === 'days' && (
          <div className="day-toggles" role="group" aria-label={t('routines.days')}>
            {DAY_NAMES.map((_, i) => {
              const d = i + 1;
              const on = r.days.includes(d);
              return (
                <button key={d} type="button" className="day-toggle" aria-pressed={on} onClick={() => set({ days: on ? r.days.filter((x) => x !== d) : [...r.days, d].sort() })}>
                  {days[i]}
                </button>
              );
            })}
          </div>
        )}
        {r.repeat === 'every' && (
          <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
            <Field label={t('routines.every')} icon={FIELD_ICON.repeat}>
              <input className="input" type="number" min={2} max={365} value={r.every} onChange={(e) => set({ every: e.target.value })} style={{ width: 90 }} />
            </Field>
            <Field label={t('routines.from')} icon={FIELD_ICON.date}>
              <DateInput value={r.from || ymd(new Date())} onChange={(v) => set({ from: v || null })} />
            </Field>
          </div>
        )}
        {r.repeat === 'count' && (
          <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
            <Field label={t('routines.count')} icon={FIELD_ICON.repeat}>
              <input className="input" type="number" min={1} max={99} value={r.count} onChange={(e) => set({ count: e.target.value })} style={{ width: 90 }} />
            </Field>
            <Field label={t('routines.per')} icon={FIELD_ICON.date}>
              <Segmented label={t('routines.per')} value={r.period} onChange={(v) => set({ period: v })} options={PERIODS.map((k) => [k, t(`routines.period.${k}`)])} />
            </Field>
          </div>
        )}
      </FormCard>
      {/* Its times and how long a planned moment lasts in one card (Wim, 2026-12-17); a "X keer per"
          routine has no times, so only the length, under Planning. Empty length: its category's (lib/routineEvents.js). */}
      <FormCard title={t(r.repeat !== 'count' ? 'routines.times' : 'task.planning')}>
        {r.repeat !== 'count' && (
          <>
            {times.map((tm, i) => (
              <div key={i} className="row" style={{ gap: 6 }}>
                <TimeInput value={tm} aria-label={t('routines.time')} onChange={(v) => set({ times: times.map((x, j) => (j === i ? v : x)) })} />
                <IconButton label={t('routines.removeTime')} onClick={() => set({ times: times.filter((_, j) => j !== i) })}>
                  <Delete16Regular />
                </IconButton>
              </div>
            ))}
            {!times.length && <p className="muted small" style={{ margin: 0 }}>{t('routines.noTimes')}</p>}
            <div className="row">
              <button type="button" className="btn small" onClick={() => set({ times: [...times, times.length ? times[times.length - 1] : FIRST_TIME] })}>
                <Add16Regular />
                {t('routines.addTime')}
              </button>
            </div>
          </>
        )}
        {r.repeat !== 'count' && times.length > 0 && <Switch label={t('routines.always')} hint={t('routines.alwaysHint')} checked={r.always} onChange={(v) => set({ always: v })} />}
        <Field label={t('routines.defaultDuration')} icon={FIELD_ICON.time}>
          <input className="input" type="number" min="1" max="1440" inputMode="numeric" placeholder={String(useStore.getState().routinePlace({ ...r, minutes: null }).minutes)} value={r.minutes || ''} onChange={(e) => set({ minutes: Number(e.target.value) > 0 ? Math.min(1440, Math.round(Number(e.target.value))) : null })} />
        </Field>
      </FormCard>
      <FormCard title={t('routines.remindTitle')}>
        <Switch label={t('routines.remind')} checked={r.remind} onChange={(v) => set({ remind: v })} />
        {r.repeat !== 'count' && r.remind && <Switch label={t('routines.keep')} hint={t('routines.keepHint')} checked={r.keep} onChange={(v) => set({ keep: v })} />}
        {r.repeat === 'count' && r.remind && (
          <Field label={t('routines.remindAt')} icon={FIELD_ICON.time} hint={t('routines.remindAtHint')}>
            <TimeInput value={times[0] || COUNT_REMIND_AT} onChange={(v) => set({ times: [v] })} />
          </Field>
        )}
      </FormCard>
      <SupplyFields value={r} onChange={onChange} />
      <HealthFields value={r} onChange={onChange} />
      <FormCard title={t('routines.icon')}>
        <IconPicker value={r.icon} onChange={(icon) => set({ icon })} used={used} label={t('routines.icon')} color={catColor} clearable />
      </FormCard>
    </>
  );
}

const NO_SUPPLY = { stock: '', unit: '', per: 1, pack: '', warnLeft: '', warnDays: '' };

/** Voorraad: how much is left, its unit, what one tick-off uses (decimals), a pack and when to warn. */
function SupplyFields({ value: r, onChange }) {
  const t = useT();
  const s = r.supply;
  const set = (patch) => onChange({ ...r, supply: { ...s, ...patch } });
  const warn = s ? (s.warnLeft !== '' && s.warnLeft != null ? 'left' : s.warnDays !== '' && s.warnDays != null ? 'days' : 'none') : 'none';
  const numInput = (key, label, props = {}) => (
    <Field label={label}>
      <input className="input" type="number" inputMode="decimal" min={0} step="any" value={s[key] ?? ''} onChange={(e) => set({ [key]: e.target.value })} style={{ width: 110 }} {...props} />
    </Field>
  );
  return (
    <FormCard title={t('routines.supply')}>
      <Switch label={t('routines.supplyOn')} checked={!!s} onChange={(on) => onChange({ ...r, supply: on ? { ...NO_SUPPLY } : null })} />
      {s && (
        <>
          <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
            {numInput('stock', t('routines.stock'), { required: true })}
            <Field label={t('routines.unit')}>
              <input className="input" value={s.unit || ''} placeholder={t('routines.unitHint')} maxLength={40} onChange={(e) => set({ unit: e.target.value })} style={{ width: 140 }} />
            </Field>
          </div>
          <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
            {numInput('per', t('routines.perUse'), { min: 0.01 })}
            {numInput('pack', t('routines.pack'))}
          </div>
          <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
            <Field label={t('routines.warn')}>
              <Segmented
                label={t('routines.warn')}
                value={warn}
                onChange={(v) => set({ warnLeft: v === 'left' ? s.warnLeft || 10 : '', warnDays: v === 'days' ? s.warnDays || 7 : '' })}
                options={[
                  ['none', t('routines.warnNone')],
                  ['left', t('routines.warnLeft')],
                  ['days', t('routines.warnDays')],
                ]}
              />
            </Field>
            {warn === 'left' && numInput('warnLeft', t('routines.warnLeftN'))}
            {warn === 'days' && numInput('warnDays', t('routines.warnDaysN'), { step: 1 })}
          </div>
        </>
      )}
    </FormCard>
  );
}

/** A routine's supply on its page: what is left, about how many days that lasts, and Aangevuld. */
function SupplyCard({ routine: r }) {
  const t = useT();
  const locale = useLocale();
  const [busy, run] = useBusy();
  // Ander aantal: a number of its own instead of one pack (Wim, 2026-12-14).
  const [other, setOther] = useState(null);
  if (!r.supply) return null;
  const left = `${formatStock(r.supply.stock, locale)} ${r.supply.unit}`.trim();
  const amount = other == null ? null : Number(String(other).replace(',', '.'));
  const addOther = () =>
    run(async () => {
      if (await useStore.getState().restockRoutine(r, amount)) setOther(null);
    });
  const days = daysLeft(r);
  const low = supplyLow(r);
  return (
    <FormCard title={t('routines.supply')}>
      {/* What is left on top, the actions in a row under it (Wim, 2026-12-18: the side-by-side layout wrapped "± 5 dagen"). */}
      <div className="routine-supply">
        <strong>{left}</strong>
        {days != null && <span className="muted small">{t(days === 1 ? 'routines.daysLeftOne' : 'routines.daysLeft', { n: days })}</span>}
        {low && (
          <span className="routine-low">
            <ErrorCircle16Regular aria-hidden="true" />
            {t('routines.supplyLowShort')}
          </span>
        )}
      </div>
      <div className="row" style={{ gap: 8, marginTop: 12, flexWrap: 'wrap' }}>
        {restocked(r) != null && (
          <button type="button" className="btn small" disabled={busy} aria-busy={busy || undefined} onClick={() => run(() => useStore.getState().restockRoutine(r))}>
            <Add16Regular />
            {t('routines.restock', { n: formatStock(r.supply.pack, locale) })}
          </button>
        )}
        {other == null && (
          <button type="button" className="btn small" disabled={busy} onClick={() => setOther('')}>
            {t('routines.restockOther')}
          </button>
        )}
      </div>
      {other != null && (
        // No form of its own: it sits in the panel's form, and a form in a form sends the outer one.
        <div className="row" style={{ gap: 8, alignItems: 'flex-end', marginTop: 8 }}>
          <label className="field grow">
            <span>{t('routines.restockAmount')}</span>
            <input type="text" inputMode="decimal" value={other} onChange={(e) => setOther(e.target.value.replace(/[^0-9.,]/g, '').slice(0, 10))} onKeyDown={(e) => keepEnter(e, () => !busy && amount > 0 && addOther())} />
          </label>
          <button type="button" className="btn small" onClick={() => setOther(null)}>
            {t('common.cancel')}
          </button>
          <button type="button" className="btn small primary" disabled={busy || !(amount > 0)} aria-busy={busy || undefined} onClick={addOther}>
            {t('routines.restockAdd')}
          </button>
        </div>
      )}
    </FormCard>
  );
}

/** A switch row inside a form card. */
export function Switch({ label, hint, checked, onChange, disabled }) {
  return (
    <label className="setting-row">
      <span className="setting-row-text">
        <span>{label}</span>
        {hint && <span className="setting-row-hint">{hint}</span>}
      </span>
      <input type="checkbox" role="switch" className="switch" checked={checked} disabled={disabled} onChange={(e) => onChange(e.target.checked)} />
    </label>
  );
}

const valid = (r, name) => name.trim() && (r.repeat !== 'days' || r.days.length) && (!r.supply || (r.supply.stock !== '' && Number.isFinite(Number(r.supply.stock))));

/**
 * "+" on Routine: a new routine (needs the Notion databases first). Made at a time picked in the
 * calendar ([start], [allDay]: the whole day), it is planned there once made.
 */
export function NewRoutineForm({ title, onTitle, onDone, dirtyRef, start = null, allDay = false }) {
  const t = useT();
  const ready = useStore((s) => s.routinesReady());
  const [r, setR] = useState(() => normalizeRoutine({ times: [FIRST_TIME] }));
  const [busy, run] = useBusy();
  // A new routine goes into one of the projects' routine databases; a choice only when there are several.
  useStore((s) => s.settings);
  const choices = useStore.getState().routineSourceChoices();
  const [place, setPlace] = useState(0);
  if (!ready) return <RoutinesSetup />;
  const several = new Set(choices.map((c) => c.project.id).filter((id, i, all) => all.indexOf(id) !== i));
  const chosen = choices[place] || choices[0] || null;
  const change = (next) => {
    if (dirtyRef) dirtyRef.current = true;
    setR(next);
  };
  const submit = (e) => {
    e.preventDefault();
    if (!valid(r, title)) return;
    // Made and planned: one Ongedaan maken takes both away.
    run(() => useStore.getState().undoTogether(async (tell) => {
      const saved = await useStore.getState().saveRoutine({ ...r, name: title, ...(chosen ? { source: chosen.key, projectId: chosen.project.id } : {}) });
      if (saved) {
        tell(t('routines.created', { name: saved.name }), () => useStore.getState().deleteRoutine(saved));
        if (start) {
          const at = new Date(start);
          await useStore.getState().planRoutine(saved, at, allDay ? null : `${String(at.getHours()).padStart(2, '0')}:${String(at.getMinutes()).padStart(2, '0')}`, { tell });
        }
        onDone();
      }
    }));
  };
  return (
    <PanelForm id="routine-new" onSubmit={submit}>
      <RoutineFields
        value={r}
        onChange={change}
        name={title}
        onName={onTitle}
        place={
          choices.length > 1 && (
            <Field label={t('task.project')} icon={FIELD_ICON.project}>
              <Select
                value={String(place)}
                onChange={(v) => setPlace(Number(v))}
                options={choices.map((c, i) => [String(i), several.has(c.project.id) ? `${c.project.name} · ${c.source.dbTitle}` : c.project.name])}
              />
            </Field>
          )
        }
      />
      <PanelActions>
        <button type="submit" form="routine-new" className="btn primary" disabled={busy || !valid(r, title)} aria-busy={busy || undefined}>
          {t('new.create')}
        </button>
      </PanelActions>
    </PanelForm>
  );
}

/** Moment `m` by its day: "Vandaag · 20:00", "Morgen · 08:00", "vr 1 jan · 08:00". Android: occurrenceName. */
function useOccurrenceName() {
  const t = useT();
  const locale = useLocale();
  const now = new Date(useStore((s) => s.now));
  return (m) => {
    const days = { [ymd(now)]: t('routines.today'), [ymd(addDays(now, 1))]: t('bucket.tomorrow') };
    return `${days[m.day] || fmtDate(parseYMD(m.day), locale)}${m.time ? ` · ${timeText(m.time)}` : ''}`;
  };
}

/** The status of one occurrence as a menu: Gedaan, Overgeslagen, or what it is without either (`other`: missed, or still to do). */
function OccurrenceStatus({ moment: m, other, name, disabled, onChange }) {
  const t = useT();
  const label = (state) => {
    const at = state === m.state && m.log ? doneTime(m.log) : null;
    return at ? t('routines.stateAt', { state: t(`routines.state.${state}`), time: at }) : t(`routines.state.${state}`);
  };
  const options = [
    ['done', label('done'), 'green'],
    ['skipped', label('skipped'), 'gray'],
    [other, label(other), other === 'missed' ? 'red' : 'default'],
  ];
  return <StateButton label={`${t('task.status')}, ${name}`} value={m.state} options={options} disabled={disabled} onChange={(v) => v !== m.state && onChange(v)} />;
}

/**
 * What there is to do now, on top of a routine's panel: its next occurrence, or the one it was opened
 * from in the calendar, with Gedaan and Overslaan, or its status once it has one (Wim, 2026-12-29: a
 * recurring thing has no status of its own). A counted routine: how far its day, week or month is,
 * with +1. Saved at once, with Ongedaan maken. Android: OccurrenceCard.
 */
function OccurrenceCard({ routine: r, moment }) {
  const t = useT();
  const nameOf = useOccurrenceName();
  const logs = useStore((s) => s.routineLogs());
  const now = new Date(useStore((s) => s.now));
  const [busy, run] = useBusy();
  if (r.repeat === 'count') {
    const p = useStore.getState().routineProgress(r);
    return (
      <FormCard title={t(r.period === 'week' ? 'routines.thisWeek' : r.period === 'month' ? 'routines.thisMonth' : 'routines.today')}>
        <div className="row occurrence">
          <strong>{t('routines.progress', { done: p.done, target: p.target })}</strong>
          <button type="button" className="btn" disabled={busy} aria-busy={busy || undefined} aria-label={t('routines.plusOneLabel', { name: r.name })} onClick={() => run(() => useStore.getState().tickRoutine(r, { moment }))}>
            <Add16Regular />1
          </button>
        </div>
      </FormCard>
    );
  }
  const m = moment ? momentNow({ ...moment, routine: r }, logs, now) : nextOccurrence(r, logs, now);
  if (!m) return null;
  const name = nameOf(m);
  const set = (state) => run(() => useStore.getState().setRoutineState(r, m, state === 'missed' ? 'open' : state));
  const ticked = m.state === 'done' || m.state === 'skipped';
  return (
    <FormCard title={t(moment ? 'routines.thisOne' : 'routines.next')}>
      <div className="row occurrence">
        <strong>{name}</strong>
        {m.state === 'missed' && <span className="occurrence-missed">{t('routines.state.missed')}</span>}
        {ticked && !canDeleteLog(m.log) ? (
          // Ticked off by Health Connect: it can't be changed here (as in the history).
          <span className="muted small">{t(`routines.state.${m.state}`)}</span>
        ) : ticked ? (
          <OccurrenceStatus moment={m} other={untickedState(m, logs, now)} name={name} disabled={busy} onChange={set} />
        ) : (
          <span className="row occurrence-actions">
            <button type="button" className="btn primary" disabled={busy} onClick={() => set('done')}>
              <Checkmark16Regular />
              {t('routines.done')}
            </button>
            <button type="button" className="btn" disabled={busy} onClick={() => set('skipped')}>
              {t('routines.skip')}
            </button>
          </span>
        )}
      </div>
    </FormCard>
  );
}

/** What happened lately: a 4-week grid, the streak, the share done in 30 days, and the past occurrences with a status each (a counted routine: its entries, with a bin). */
function RoutineStats({ routine: r }) {
  const t = useT();
  const locale = useLocale();
  const logs = useStore((s) => s.routineLogs());
  const now = new Date(useStore((s) => s.now));
  const weekStart = useStore((s) => s.settings.weekStart);
  const s = streak(r, logs, now, weekStart);
  const rt = rate(r, logs, now, 30, weekStart);
  const cells = grid(r, logs, now);
  const weekday = new Intl.DateTimeFormat(locale, { weekday: 'narrow' });
  const count = r.repeat === 'count';
  const history = count ? routineHistory(r, logs) : [];
  const past = count ? [] : pastOccurrences(r, logs, now);
  const nameOf = (x) => `${fmtDate(parseYMD(x.day), locale)}${x.time ? ` · ${timeText(x.time)}` : ''}`;
  const [busy, run] = useBusy();
  const unit = r.repeat === 'count' ? r.period : 'day';
  return (
    <FormCard title={t('routines.history')}>
      <div className="routine-stats">
        <span>
          <strong>{s}</strong> <span className="muted small">{t(`routines.${s === 1 ? 'streakOne' : 'streak'}.${unit}`)}</span>
        </span>
        <span>
          <strong>{rt.total ? `${Math.round((rt.done / rt.total) * 100)}%` : '–'}</strong> <span className="muted small">{t('routines.rate30')}</span>
        </span>
      </div>
      <div className="routine-grid" role="img" aria-label={t('routines.last4')}>
        {cells.slice(0, 7).map((c) => (
          <span key={`w${c.day}`} className="weekday">{weekday.format(parseYMD(c.day))}</span>
        ))}
        {cells.map((c) => (
          <span key={c.day} className={`cell is-${c.state}`} title={`${fmtDate(parseYMD(c.day), locale)}: ${t(`routines.dayState.${c.state}`)}`} />
        ))}
      </div>
      {history.length || past.length ? (
        <ul className="routine-history">
          {history.map((l) => (
            <HistoryRow key={l.id} name={nameOf(l)} log={l}>
              <span className="muted small">{t('routines.timesDone', { n: l.count })}</span>
              {canDeleteLog(l) && (
                <IconButton label={`${t('common.delete')}: ${nameOf(l)}`} disabled={busy} onClick={() => run(() => useStore.getState().deleteRoutineEntry(r, l))}>
                  <Delete16Regular />
                </IconButton>
              )}
            </HistoryRow>
          ))}
          {past.map((m) => (
            <HistoryRow key={`${m.day} ${m.time || ''} ${m.id}`} name={nameOf(m)} log={m.log}>
              {/* What Health Connect ticked off stays as it was counted. */}
              {m.log && !canDeleteLog(m.log) ? (
                <span className="muted small">{t(`routines.state.${m.state}`)}</span>
              ) : (
                <OccurrenceStatus moment={m} other="missed" name={nameOf(m)} disabled={busy} onChange={(v) => run(() => useStore.getState().changeRoutineEntry(m, v))} />
              )}
            </HistoryRow>
          ))}
        </ul>
      ) : (
        <p className="muted small" style={{ margin: 0 }}>
          {t('routines.noHistory')}
        </p>
      )}
    </FormCard>
  );
}

/** A line of a routine's history: the day and time, what Health Connect logged, and its status or count. */
function HistoryRow({ name, log, children }) {
  return (
    <li>
      <span className="grow">
        <span>{name}</span>
        {log && log.state === 'done' && <LogSource log={log} />}
      </span>
      {children}
    </li>
  );
}

/** The Planning fields of a moment ({day, start, end} as a task's, lib/planFields.js). */
function whenOf(m) {
  if (!m) return { day: '', start: '', end: '' };
  if (!m.time) return { day: m.day, start: '', end: '' };
  const min = m.log && m.log.event && m.log.event.minutes;
  if (!min) return { day: m.day, start: m.time, end: '' };
  const [h, mm] = m.time.split(':').map(Number);
  const end = h * 60 + mm + min;
  return { day: m.day, start: m.time, end: end >= 1440 ? '00:00' : `${String(Math.floor(end / 60)).padStart(2, '0')}:${String(end % 60).padStart(2, '0')}` };
}

let rowSeq = 0;
/** A new, empty row of the Planning card (Moment toevoegen), busy or free as the category says. */
const emptyRow = (place) => ({ key: `new${++rowSeq}`, m: null, when: whenOf(null), free: !!(place && place.free) });

/**
 * The rows of a routine's Planning card: the moment it was opened from, then every moment planned
 * from today (Wim, 2026-12-14: several per routine), and an empty row when none is planned or
 * the calendar button opened it (`another`).
 */
function planRows(routine, moment, logs, now, place, another = false) {
  const moments = [moment, ...plannedAhead(routine, logs, now, 20)].filter((m, i, all) => m && all.findIndex((x) => x && x.id === m.id) === i);
  const rows = moments.map((m) => {
    const ev = m.log && m.log.event;
    return { key: m.id, m, when: whenOf(m), free: ev ? ev.transparency === 'transparent' : !!(place && place.free) };
  });
  // None planned, or opened with the calendar button to plan one more: an empty row to fill in.
  return !rows.length || another ? [...rows, emptyRow(place)] : rows;
}

/**
 * A routine's own panel, in the order of a task's (Wim, 2026-12-14): its title and
 * category, the occurrence to tick off (OccurrenceCard), the Planning card exactly as a task's (clearing
 * the day takes it out of the calendar), its history with a status per occurrence, and Voorraad. A status
 * is saved at once; the name and the planning are a draft until Opslaan. Bewerken opens its fields on a page of
 * their own. `moment`: opened from that moment in the calendar; `plan`: opened with the calendar
 * button, the Planning card in view.
 */
export function RoutinePanel({ id, moment = null, plan: focusPlan = false, onClose }) {
  const t = useT();
  const routine = useStore((s) => s.routines.list.find((x) => x.id === id));
  const logs = useStore((s) => s.routineLogs());
  const nowMs = useStore((s) => s.now);
  const showWeather = useStore((s) => !!routine && categoryHasWeather(s.settings, routine.category));
  const [r, setR] = useState(routine || null);
  // The routine as the edit form opened with it: only what differs from it is saved.
  const [opened, setOpened] = useState(routine || null);
  const [name, setName] = useState(routine ? routine.name : '');
  // The fields are on a page of their own, behind Bewerken (Wim, 2026-12-14).
  const [editing, setEditing] = useState(false);
  const [busy, run] = useBusy();
  const planRef = useFocusPlan(focusPlan);
  // What the panel shows when opened; the draft starts from it and Opslaan writes the difference.
  const place = routine ? useStore.getState().routinePlace(routine) : null;
  const [start, setStart] = useState(() => {
    return { title: routine ? routine.name : '', rows: routine ? planRows(routine, moment, logs, new Date(nowMs), place, focusPlan && !moment) : [] };
  });
  const [draft, setDraft] = useState(start);
  const edit = (patch) => setDraft((d) => ({ ...d, ...patch }));
  const editRow = (i, patch) => setDraft((d) => ({ ...d, rows: d.rows.map((x, j) => (j === i ? { ...x, ...patch } : x)) }));
  const changes = planChanges(start.rows, draft.rows);
  const planInvalid = draft.rows.some((x) => planOf(x.when).kind === 'invalid');
  const planDirty = changes.length > 0;
  // Ticking an occurrence off takes it out of what is planned: the card follows, unless it was changed here.
  const [seenLogs, setSeenLogs] = useState(logs);
  if (logs !== seenLogs) {
    setSeenLogs(logs);
    const fresh = routine && !planDirty && !busy ? planRows(routine, moment, logs, new Date(nowMs), place) : draft.rows;
    const ids = (rows) => rows.map((x) => x.m && x.m.id).filter(Boolean).join('|');
    if (ids(fresh) !== ids(draft.rows)) {
      setStart((s) => ({ ...s, rows: fresh }));
      setDraft((d) => ({ ...d, rows: fresh }));
    }
  }
  const fieldsDirty = editing && !!routine && (name !== opened.name || JSON.stringify(normalizeRoutine({ ...r, name })) !== JSON.stringify(normalizeRoutine(opened)));
  const draftDirty = planDirty || !!(draft.title.trim() && draft.title !== start.title);
  const dirty = !editing && draftDirty;
  // Also what was changed on the page before Bewerken was opened.
  useLeaveGuard(() => fieldsDirty || draftDirty);
  if (!routine || !r) {
    return (
      <SidePanel title={t('kind.routine')} onClose={onClose}>
        <p className="muted">{t('routines.gone')}</p>
      </SidePanel>
    );
  }
  const openEdit = () => {
    setR(routine);
    setOpened(routine);
    setName(routine.name);
    setEditing(true);
  };
  const back = () => (fieldsDirty ? useStore.getState().leavePanel(() => setEditing(false)) : setEditing(false));
  const save = (e) => {
    e.preventDefault();
    if (!dirty || planInvalid) return;
    // Name and planning are written apart; one Ongedaan maken puts all of them back.
    run(() => useStore.getState().undoTogether(async (tell) => {
      const st = useStore.getState();
      const renamed = draft.title.trim() && draft.title !== start.title;
      // What comes after a new name is written with that name.
      const cur = renamed ? await st.saveRoutine({ ...routine, name: draft.title.trim() }, routine) : routine;
      if (!cur) return;
      // A new name alone still confirms itself, with Ongedaan maken (spec 4.4); a later step's toast replaces it.
      if (renamed) tell(t('routines.saved'), () => useStore.getState().saveRoutine(routine, { ...routine, name: draft.title.trim() }));
      if (renamed) setStart((s) => ({ ...s, title: draft.title }));
      // Each step that was saved is no change any more: when a later one is refused, Opslaan again
      // doesn't do it twice (audit 2026-12-22, round 13).
      for (const c of changes) {
        if (c.op === 'unplan') {
          if (!(await st.unplanRoutine({ ...c.m, routine }, tell))) return;
          setStart((s) => ({ ...s, rows: s.rows.filter((x) => x.m !== c.m) }));
          setDraft((d) => ({ ...d, rows: d.rows.filter((x) => !x.m || x.m.id !== c.m.id) }));
          continue;
        }
        const plan = planOf(c.when);
        const opts = { minutes: plan.kind === 'timed' ? plan.minutes || undefined : undefined, free: c.free, tell };
        const time = plan.kind === 'timed' ? c.when.start : null;
        const ok = c.op === 'move' ? await st.moveRoutineMoment({ ...c.m, routine: cur }, plan.start, time, opts) : await st.planRoutine(cur, plan.start, time, opts);
        if (!ok) return;
        if (c.op === 'move') setStart((s) => ({ ...s, rows: s.rows.map((x) => (x.m === c.m ? { ...x, when: c.when, free: c.free } : x)) }));
        else setDraft((d) => ({ ...d, rows: d.rows.filter((x) => x.m || x.when !== c.when) }));
      }
      onClose();
    }));
  };
  const saveFields = (e) => {
    e.preventDefault();
    if (!valid(r, name)) return;
    run(async () => {
      const saved = await useStore.getState().saveRoutine({ ...r, name }, opened);
      if (!saved) return;
      // Ongedaan maken writes the fields back as they were (spec 4.4; Android: saveRoutine).
      useStore.getState().pushUndo(t('routines.saved'), () => useStore.getState().saveRoutine(opened, { ...r, name }));
      // The panel's own title follows, unless it was changed there too.
      const title = name.trim();
      setDraft((d) => (d.title === start.title ? { ...d, title } : d));
      setStart((s) => ({ ...s, title }));
      setEditing(false);
    });
  };
  const remove = async () => {
    const ok = await useStore.getState().ask({ title: t('routines.deleteQ', { name: routine.name }), body: t('routines.deleteBody'), options: [{ value: true, label: t('common.delete'), danger: true }], cancel: true });
    if (!ok) return;
    if (await useStore.getState().deleteRoutine(routine)) onClose();
  };
  const deleteButton = (
    <IconButton label={t('common.delete')} className="icon-btn danger" disabled={busy} onClick={remove}>
      <Delete20Regular />
    </IconButton>
  );
  if (editing) {
    return (
      <SidePanel title={t('routines.editTitle')} onClose={onClose} onBack={back} backLabel={routine.name}>
        <PanelActions danger={deleteButton}>
          <button type="submit" form="routine-edit" className="btn primary" disabled={busy || !fieldsDirty || !valid(r, name)} aria-busy={busy || undefined}>
            {t('common.save')}
          </button>
          <button type="button" className="btn" disabled={busy} onClick={back}>
            {t('common.cancel')}
          </button>
        </PanelActions>
        <PanelForm id="routine-edit" onSubmit={saveFields}>
          <RoutineFields value={r} onChange={setR} name={name} onName={setName} />
        </PanelForm>
      </SidePanel>
    );
  }
  return (
    <SidePanel title={t('kind.routine')} onClose={onClose}>
      {/* The actions on top, as on a task (Wim, 2026-12-14). */}
      <PanelActions
        more={
          // Openen in Notion, as on a task (Wim, 2026-12-14).
          <IconButton label={t('task.openNotion')} onClick={() => useStore.getState().platform.openExternal(notionUrl(routine.id))}>
            <Open16Regular />
          </IconButton>
        }
        danger={deleteButton}
      >
        <button type="submit" form="routine-form" className="btn primary" disabled={busy || !dirty || planInvalid} aria-busy={busy || undefined}>
          {t('common.save')}
        </button>
        <button type="button" className="btn" disabled={busy} onClick={openEdit}>
          <Edit16Regular />
          {t('routines.edit')}
        </button>
        <button type="button" className="btn" disabled={busy} onClick={() => run(() => useStore.getState().setRoutinePaused(routine, !routine.paused))}>
          {t(routine.paused ? 'routines.resume' : 'routines.pause')}
        </button>
      </PanelActions>
      <PanelForm id="routine-form" onSubmit={save}>
        <TitleInput label={t('routines.name')} value={draft.title} onChange={(title) => edit({ title })} />
        {/* The category as a task's project: its colour and name (ProjectLine), as on the phone. */}
        {routine.category && <ProjectLine project={{ name: routine.category, color: place.color || undefined }} />}
        <OccurrenceCard routine={routine} moment={moment} />
        {!routine.paused && (
          <div ref={planRef}>
            <FormCard title={t('task.planning')}>
              {draft.rows.map((row, i) => (
                <div key={row.key} className="routine-plan-row">
                  <PlanInputs
                    dayLabel={t('task.day')}
                    dayPlace={showWeather && <WeatherTag item={momentItem(row.when, place.minutes)} />}
                    when={row.when}
                    // Clearing the day takes the moment away: its row goes when there are several (clearPlanRow).
                    onDay={(day) => (day ? editRow(i, { when: withDay(row.when, day) }) : setDraft((d) => ({ ...d, rows: clearPlanRow(d.rows, i) })))}
                    onWhen={(next) => editRow(i, { when: next })}
                  />
                </div>
              ))}
              {draft.rows.some((x) => x.when.day) && !place.cal && (
                <p className="error-line" style={{ margin: 0 }}>
                  {t('routines.noCalendar')}
                </p>
              )}
              {draft.rows.every((x) => x.when.day) && (
                <div className="row">
                  <button type="button" className="btn small" onClick={() => setDraft((d) => ({ ...d, rows: [...d.rows, emptyRow(place)] }))}>
                    <Add16Regular />
                    {t('routines.addMoment')}
                  </button>
                </div>
              )}
            </FormCard>
          </div>
        )}
        <RoutineStats routine={routine} />
        <SupplyCard routine={routine} />
      </PanelForm>
    </SidePanel>
  );
}
