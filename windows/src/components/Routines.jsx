// Routines (docs/planner-spec.md, "Routines"): the Routines tab, the form of a routine (in "+" and
// in its own panel) and Instellingen › Routines. The rules are in lib/routines.js, the reads and
// writes in store/routinesSlice.js.
import { RoutinesOverview } from './StatsStrip.jsx';
import { GroupField, PeriodField, SaveDefaultButton, ScopeField, TabBar, useListDiffers } from './TabTop.jsx';
import { useEffect, useMemo, useState } from 'react';
import {
  Add16Regular,
  Add20Regular,
  CalendarAdd20Regular,
  ReOrderDotsVertical16Regular,
  ArrowSwap16Regular,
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
import { ColorPicker, Field, FoldHeading, IconButton, ProjectLine, Segmented, PanelActions, PanelForm, PlaceIcon, SidePanel, TimeInput, DateInput, TitleInput, fmtDate, useBusy, useFocusPlan, useFolded, useLeaveGuard, useLocale, useT } from './ui.jsx';
import { categoryFoldKey, sectionFoldKey } from '../lib/fold.js';
import { Select } from './Select.jsx';
import { FormCard, StateButton } from './FormParts.jsx';
import { PlanInputs } from './Tasks.jsx';
import { FIELD_ICON } from './fieldIcons.jsx';
import { planOf, withDay } from '../lib/planFields.js';
import { HealthFields, LogSource } from './HealthFields.jsx';
import { IconPicker, SetIcon, useUsedIcons } from './IconPicker.jsx';
import { vocabFor } from '../lib/routineNames.js';
import { resolveLang } from '../lib/language.js';
import { COUNT_REMIND_AT, DAY_NAMES, PERIODS, REPEATS, categorySections, daysLeft, formatStock, restocked, supplyLow, filterRoutines, grid, missingProps, momentStates, normalizeRoutine, normalizeRoutinesFilter, moveInGroups, orderGroups, overview, planChanges, plannedAhead, rate, routineCategories, streak, withCategoryOrder, withRoutineOrder } from '../lib/routines.js';
import { routineScopeSplit } from '../lib/stats.js';
import { momentsTick, routineTick } from '../lib/tickState.js';
import { TickCircle } from './TickCircle.jsx';
import { startDrag } from '../dnd.js';
import { isKeyboardClick } from '../lib/uiHelpers.js';
import { parseYMD, ymd } from '../lib/dates.js';
import { calendarsByAccount, moveItem } from '../lib/calendars.js';
import { OrderLists, WithOrder } from './OrderLists.jsx';
import { DEFAULT_ROUTINE_MIN, catSettings, categoryProjects, routinePlace } from '../lib/routineEvents.js';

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
function useDayNames() {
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
    return r.repeat !== 'count' && r.times.length ? `${how} · ${r.times.join(', ')}` : how;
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
      {m.time || t('routines.today')}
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
      done={tick.done && !tick.count}
      label={tick.count ? t('routines.plusOneLabel', { name: r.name }) : t('routines.doneFor', { name: r.name })}
      state={t(tick.done ? 'routines.state.done' : 'routines.state.open')}
      disabled={busy}
      onClick={tick.canTick ? () => run(() => useStore.getState().tickRoutine(r)) : null}
      inner={<RoutineIcon name={r.icon} size={16} routine={r} />}
    />
  );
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
  return (
    <div className={`routine-row${tick.done ? ' is-done' : ''}`}>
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
    <span className="routine-low ellipsis">
      <ErrorCircle16Regular aria-hidden="true" />
      {t('routines.supplyLow', { n: `${formatStock(r.supply.stock, locale)} ${r.supply.unit}`.trim() })}
    </span>
  );
}

/** Under a count routine's title, in place of the status: its progress ("1 van 3") and +1. */
function CountStatus({ routine: r }) {
  const t = useT();
  const [busy, run] = useBusy();
  useStore((s) => s.routineLogs());
  const p = useStore.getState().routineProgress(r);
  return (
    <span className="row" style={{ gap: 8 }}>
      <span className="muted small">{t('routines.progress', { done: p.done, target: p.target })}</span>
      <button type="button" className="btn small" disabled={busy} aria-busy={busy || undefined} aria-label={t('routines.plusOneLabel', { name: r.name })} onClick={() => run(() => useStore.getState().tickRoutine(r))}>
        <Add16Regular />1
      </button>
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
  const tick = { progress: Math.min(1, p.done / Math.max(1, p.target)), done: full, canTick: true, canSkip: false, count: true };
  return (
    <div className={`routine-row${full ? ' is-done' : ''}`}>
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
 * circle, its name and how often it comes back, Overslaan and Inplannen; dragged onto the calendar it is planned.
 */
export function RoutineCard({ routine: r, sub }) {
  const t = useT();
  const repeatText = useRepeatText();
  const logs = useStore((s) => s.routineLogs());
  const weekStart = useStore((s) => s.settings.weekStart);
  const minute = useStore((s) => Math.floor(s.now / 60000));
  const tick = useMemo(() => routineTick(r, logs, new Date(minute * 60000), weekStart), [r, logs, minute, weekStart]);
  const color = useRoutineColor(r) || 'var(--accent)';
  sub = sub ?? (r.category ? `${repeatText(r)} · ${r.category}` : repeatText(r));
  const drag = (e) => startDrag(e, { type: 'routine', routine: r, moment: null, offset: 0 }, { label: r.name, onClick: () => openRoutine(r), source: e.currentTarget.closest('.card') });
  return (
    <li className={`card routine-card${tick.done && !tick.count ? ' is-done' : ''}`} style={{ '--c': color }}>
      <span className="grip" aria-hidden="true" onPointerDown={drag}>
        <ReOrderDotsVertical16Regular />
      </span>
      <RoutineTick routine={r} tick={tick} />
      <button type="button" className="body" onPointerDown={drag} onClick={(e) => isKeyboardClick(e) && openRoutine(r)}>
        <div className="ttl">{r.name}</div>
        <div className="meta">
          <span>{sub}</span>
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
  // The summary follows the filter but not Niet ingepland / Alle, which narrows only the list (owner, 2026-12-15).
  const { strip, list: shown } = useMemo(() => routineScopeSplit(filterRoutines(state.list, filter), logs, scope, new Date(now), weekStart), [state.list, logs, filter, scope, now, weekStart]);
  const order = useRoutineOrder();
  const ov = useMemo(() => overview(shown, logs, new Date(now), weekStart, order), [shown, logs, now, weekStart, order]);
  const none = !state.list.length;
  const filteredOut = !none && !shown.length;
  const summary = ready && !none ? <RoutinesOverview routines={strip} /> : null;
  const row = ({ kind, item }) =>
    kind === 'today' ? <TodayRow key={item.routine.id} item={item} /> : kind === 'count' ? <CountRow key={item.routine.id} item={item} /> : <PausedRow key={item.id} routine={item} />;
  return (
    <div className="board-view">
      <TabBar tab="routines" chips={ready}>{ready && !none && <RoutineActions />}</TabBar>
      <div className="board-body">
        {!ready ? (
          <RoutinesSetup />
        ) : (
          <>
            {state.error && (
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
      <PeriodField tab="routines" />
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
      <SaveDefaultButton tab="routines" onClose={onClose} />
      <PanelActions>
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
      <Field label={t('routines.category')}>
        <input className="input" value={value} autoFocus={typing} placeholder={t('routines.newCategory')} onChange={(e) => onChange(e.target.value)} onBlur={() => setTyping(false)} maxLength={100} />
      </Field>
    );
  return (
    <Field label={t('routines.category')}>
      <Select
        value={value || ''}
        onChange={(v) => (v === NEW ? (onChange(''), setTyping(true)) : onChange(v))}
        options={[['', t('routines.noCategory')], ...cats.map((c) => [c, c]), [NEW, t('routines.newCategory')]]}
      />
    </Field>
  );
}

/** The fields of a routine. [value]/[onChange] hold the whole routine; the name can come from outside ("+"). */
function RoutineFields({ value: r, onChange, name, onName }) {
  const used = useUsedIcons();
  const t = useT();
  const days = useDayNames();
  const set = (patch) => onChange({ ...r, ...patch });
  const times = r.times;
  const catColor = useRoutineColor(r) || undefined;
  return (
    <>
      <TitleInput value={name} onChange={onName} label={t('routines.name')} placeholder={t('routines.name')} required autoFocus />
      <CategoryField value={r.category || ''} onChange={(category) => set({ category })} />
      {/* How long a planned moment lasts in the calendar; empty: its category's (lib/routineEvents.js). */}
      <Field label={t('routines.duration')}>
        <input className="input" type="number" min="1" max="1440" inputMode="numeric" placeholder={String(useStore.getState().routinePlace({ ...r, minutes: null }).minutes)} value={r.minutes || ''} onChange={(e) => set({ minutes: Number(e.target.value) > 0 ? Math.min(1440, Math.round(Number(e.target.value))) : null })} />
      </Field>
      <FormCard title={t('routines.repeatTitle')}>
        <Field label={t('routines.repeatLabel')}>
          <Select value={r.repeat} onChange={(v) => set({ repeat: v, days: v === 'days' && !r.days.length ? [1, 2, 3, 4, 5] : r.days })} options={REPEATS.map((k) => [k, t(`routines.repeat.${k}`)])} />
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
            <Field label={t('routines.every')}>
              <input className="input" type="number" min={2} max={365} value={r.every} onChange={(e) => set({ every: e.target.value })} style={{ width: 90 }} />
            </Field>
            <Field label={t('routines.from')}>
              <DateInput value={r.from || ymd(new Date())} onChange={(v) => set({ from: v || null })} />
            </Field>
          </div>
        )}
        {r.repeat === 'count' && (
          <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
            <Field label={t('routines.count')}>
              <input className="input" type="number" min={1} max={99} value={r.count} onChange={(e) => set({ count: e.target.value })} style={{ width: 90 }} />
            </Field>
            <Field label={t('routines.per')}>
              <Segmented label={t('routines.per')} value={r.period} onChange={(v) => set({ period: v })} options={PERIODS.map((k) => [k, t(`routines.period.${k}`)])} />
            </Field>
          </div>
        )}
      </FormCard>
      {r.repeat !== 'count' && (
        <FormCard title={t('routines.times')}>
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
            <button type="button" className="btn small" onClick={() => set({ times: [...times, times.length ? times[times.length - 1] : '08:00'] })}>
              <Add16Regular />
              {t('routines.addTime')}
            </button>
          </div>
          {times.length > 0 && <Switch label={t('routines.always')} hint={t('routines.alwaysHint')} checked={r.always} onChange={(v) => set({ always: v })} />}
        </FormCard>
      )}
      <HealthFields value={r} onChange={onChange} />
      <SupplyFields value={r} onChange={onChange} />
      <FormCard title={t('routines.remindTitle')}>
        <Switch label={t('routines.remind')} checked={r.remind} onChange={(v) => set({ remind: v })} />
        {r.repeat !== 'count' && <Switch label={t('routines.keep')} hint={t('routines.keepHint')} checked={r.keep} disabled={!r.remind} onChange={(v) => set({ keep: v })} />}
        {r.repeat === 'count' && r.remind && (
          <Field label={t('routines.remindAt')} hint={t('routines.remindAtHint')}>
            <TimeInput value={times[0] || COUNT_REMIND_AT} onChange={(v) => set({ times: [v] })} />
          </Field>
        )}
      </FormCard>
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
      <div className="row" style={{ gap: 8, alignItems: 'center' }}>
        <span className="grow">
          <strong>{left}</strong>
          {days != null && <span className="muted small"> · {t(days === 1 ? 'routines.daysLeftOne' : 'routines.daysLeft', { n: days })}</span>}
          {low && (
            <span className="routine-low">
              <ErrorCircle16Regular aria-hidden="true" />
              {t('routines.supplyLowShort')}
            </span>
          )}
        </span>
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
        <form
          className="row"
          style={{ gap: 8, alignItems: 'flex-end', marginTop: 8 }}
          onSubmit={(e) => {
            e.preventDefault();
            if (amount > 0) addOther();
          }}
        >
          <label className="field grow">
            <span>{t('routines.restockAmount')}</span>
            <input type="text" inputMode="decimal" value={other} onChange={(e) => setOther(e.target.value.replace(/[^0-9.,]/g, '').slice(0, 10))} />
          </label>
          <button type="button" className="btn small" onClick={() => setOther(null)}>
            {t('common.cancel')}
          </button>
          <button type="submit" className="btn small primary" disabled={busy || !(amount > 0)} aria-busy={busy || undefined}>
            {t('routines.restockAdd')}
          </button>
        </form>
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
  const [r, setR] = useState(() => normalizeRoutine({ times: ['08:00'] }));
  const [busy, run] = useBusy();
  if (!ready) return <RoutinesSetup />;
  const change = (next) => {
    if (dirtyRef) dirtyRef.current = true;
    setR(next);
  };
  const submit = (e) => {
    e.preventDefault();
    if (!valid(r, title)) return;
    run(async () => {
      const saved = await useStore.getState().saveRoutine({ ...r, name: title });
      if (saved) {
        useStore.getState().toast(t('routines.created', { name: saved.name }));
        if (start) {
          const at = new Date(start);
          await useStore.getState().planRoutine(saved, at, allDay ? null : `${String(at.getHours()).padStart(2, '0')}:${String(at.getMinutes()).padStart(2, '0')}`);
        }
        onDone();
      }
    });
  };
  return (
    <PanelForm id="routine-new" onSubmit={submit}>
      <RoutineFields value={r} onChange={change} name={title} onName={onTitle} />
      <PanelActions>
        <button type="submit" form="routine-new" className="btn primary" disabled={busy || !valid(r, title)} aria-busy={busy || undefined}>
          {t('new.create')}
        </button>
      </PanelActions>
    </PanelForm>
  );
}

/** What happened lately: a 4-week grid, the streak, the share done in 30 days and the last entries. */
function RoutineStats({ routine: r }) {
  const t = useT();
  const locale = useLocale();
  const logs = useStore((s) => s.routineLogs());
  const now = new Date(useStore((s) => s.now));
  const weekStart = useStore((s) => s.settings.weekStart);
  const s = streak(r, logs, now, weekStart);
  const rt = rate(r, logs, now, 30, weekStart);
  const cells = grid(r, logs, now);
  const id = r.id.replace(/-/g, '');
  const history = logs.filter((l) => l.routine === id && l.state !== 'planned').slice(0, 8);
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
        {cells.map((c) => (
          <span key={c.day} className={`cell is-${c.state}`} title={`${fmtDate(parseYMD(c.day), locale)}: ${t(`routines.dayState.${c.state}`)}`} />
        ))}
      </div>
      {history.length ? (
        <ul className="routine-history">
          {history.map((l) => (
            <li key={l.id}>
              <span className="grow">
                <span>
                  {fmtDate(parseYMD(l.day), locale)}
                  {l.time ? ` · ${l.time}` : ''}
                </span>
                {l.state === 'done' && <LogSource log={l} />}
              </span>
              <span className="muted small">{r.repeat === 'count' ? t('routines.timesDone', { n: l.count }) : t(`routines.state.${l.state}`)}</span>
            </li>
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

/** The moment a routine's panel is about: the one it was opened from, else the next planned one from today, else none. */
function panelMoment(routine, moment, logs, now) {
  if (moment) return moment;
  return plannedAhead(routine, logs, now, 1)[0] || null;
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

/** The status of the moment the panel is about (or today's next one): open, done or skipped. */
function stateOf(routine, m, logs, now) {
  if (m && (m.state === 'done' || m.state === 'skipped')) return m.state;
  if (m) return 'open';
  const next = momentStates(routine, now, logs, now);
  const n = next.find((x) => x.state !== 'done' && x.state !== 'skipped');
  if (n) return 'open';
  return next.length ? next[next.length - 1].state : 'open';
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
 * A routine's own panel, in the order of a task's (Wim, 2026-12-14): its title, the status (Gedaan /
 * Overgeslagen, also when nothing is planned: then at the current time), the Planning card exactly as
 * a task's (clearing the day takes it out of the calendar; Tonen als as on a time slot), what happened
 * lately and Voorraad. Everything is a draft until Opslaan. Bewerken opens its fields on a page of
 * their own. `moment`: opened from that moment in the calendar; `plan`: opened with the calendar
 * button, the Planning card in view.
 */
export function RoutinePanel({ id, moment = null, plan: focusPlan = false, onClose }) {
  const t = useT();
  const routine = useStore((s) => s.routines.list.find((x) => x.id === id));
  const logs = useStore((s) => s.routineLogs());
  const nowMs = useStore((s) => s.now);
  const [r, setR] = useState(routine || null);
  const [name, setName] = useState(routine ? routine.name : '');
  // The fields are on a page of their own, behind Bewerken (Wim, 2026-12-14).
  const [editing, setEditing] = useState(false);
  const [busy, run] = useBusy();
  const planRef = useFocusPlan(focusPlan);
  // What the panel shows when opened; the draft starts from it and Opslaan writes the difference.
  const place = routine ? useStore.getState().routinePlace(routine) : null;
  const [start] = useState(() => {
    const now = new Date(nowMs);
    const m = routine ? panelMoment(routine, moment, logs, now) : null;
    return { m, title: routine ? routine.name : '', state: routine ? stateOf(routine, m, logs, now) : 'open', rows: routine ? planRows(routine, moment, logs, now, place, focusPlan && !moment) : [] };
  });
  const [draft, setDraft] = useState(start);
  const edit = (patch) => setDraft((d) => ({ ...d, ...patch }));
  const editRow = (i, patch) => setDraft((d) => ({ ...d, rows: d.rows.map((x, j) => (j === i ? { ...x, ...patch } : x)) }));
  const changes = planChanges(start.rows, draft.rows);
  const planInvalid = draft.rows.some((x) => planOf(x.when).kind === 'invalid');
  const planDirty = changes.length > 0;
  const fieldsDirty = editing && !!routine && (name !== routine.name || JSON.stringify(normalizeRoutine({ ...r, name })) !== JSON.stringify(routine));
  const dirty = !editing && (planDirty || draft.state !== start.state || (draft.title.trim() && draft.title !== start.title));
  useLeaveGuard(() => fieldsDirty || dirty);
  if (!routine || !r) {
    return (
      <SidePanel title={t('kind.routine')} onClose={onClose}>
        <p className="muted">{t('routines.gone')}</p>
      </SidePanel>
    );
  }
  const done = () => {
    useStore.getState().clearLeaveGuard();
    onClose();
  };
  const openEdit = () => {
    setR(routine);
    setName(routine.name);
    setEditing(true);
  };
  const back = () => (fieldsDirty ? useStore.getState().leavePanel(() => setEditing(false)) : setEditing(false));
  const save = (e) => {
    e.preventDefault();
    if (!dirty || planInvalid) return;
    run(async () => {
      const st = useStore.getState();
      if (draft.title.trim() && draft.title !== start.title && !(await st.saveRoutine({ ...routine, name: draft.title.trim() }))) return;
      if (draft.state !== start.state && !(await st.setRoutineState(routine, start.m, draft.state))) return;
      for (const c of changes) {
        if (c.op === 'unplan') {
          if (!(await st.unplanRoutine(c.m))) return;
          continue;
        }
        const plan = planOf(c.when);
        const opts = { minutes: plan.kind === 'timed' ? plan.minutes || undefined : undefined, free: c.free };
        const time = plan.kind === 'timed' ? c.when.start : null;
        const ok = c.op === 'move' ? await st.moveRoutineMoment({ ...c.m, routine }, plan.start, time, opts) : await st.planRoutine(routine, plan.start, time, opts);
        if (!ok) return;
      }
      done();
    });
  };
  const saveFields = (e) => {
    e.preventDefault();
    if (!valid(r, name)) return;
    run(async () => {
      const saved = await useStore.getState().saveRoutine({ ...r, name });
      if (!saved) return;
      useStore.getState().toast(t('routines.saved'));
      setEditing(false);
    });
  };
  const remove = async () => {
    const ok = await useStore.getState().ask({ title: t('routines.deleteQ', { name: routine.name }), body: t('routines.deleteBody'), options: [{ value: true, label: t('common.delete'), danger: true }], cancel: true });
    if (!ok) return;
    if (await useStore.getState().deleteRoutine(routine)) done();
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
  const count = routine.repeat === 'count';
  const stateOptions = [
    ['open', t('routines.state.open'), 'default'],
    ['done', t('routines.state.done'), 'green'],
    ...(count && routine.period === 'day' ? [] : [['skipped', t('routines.state.skipped'), 'gray']]),
  ];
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
        <div className="row title-meta">
          {count ? <CountStatus routine={routine} /> : <StateButton label={t('task.status')} value={draft.state} options={stateOptions} onChange={(v) => edit({ state: v })} />}
          {/* The category as a task's project: its colour and name (ProjectLine), as on the phone. */}
          {routine.category && <ProjectLine project={{ name: routine.category, color: place.color || undefined }} />}
        </div>
        {!routine.paused && (
          <div ref={planRef}>
            <FormCard title={t('task.planning')}>
              {draft.rows.map((row, i) => (
                <div key={row.key} className="routine-plan-row">
                  <PlanInputs
                    dayLabel={t('task.day')}
                    when={row.when}
                    onDay={(day) => editRow(i, { when: withDay(row.when, day) })}
                    onWhen={(next) => editRow(i, { when: next })}
                    place={
                      draft.rows.length > 1 && (
                        <IconButton label={t('routines.removeMoment')} onClick={() => setDraft((d) => ({ ...d, rows: d.rows.filter((_, j) => j !== i) }))}>
                          <Delete16Regular />
                        </IconButton>
                      )
                    }
                  />
                  {row.when.day && row.when.start && place.cal && (
                    <div className="field">
                      <span className="field-label row">
                        <span className="field-icon" aria-hidden="true">
                          {FIELD_ICON.availability}
                        </span>
                        {t('event.showAs')}
                      </span>
                      <Segmented
                        label={t('event.showAs')}
                        value={row.free ? 'transparent' : 'opaque'}
                        options={[
                          ['opaque', t('event.busy')],
                          ['transparent', t('event.free')],
                        ]}
                        onChange={(v) => editRow(i, { free: v === 'transparent' })}
                      />
                    </div>
                  )}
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

/**
 * Instellingen › Routines › Categorieën (Wim, 2026-12-14): a category works like a light project:
 * the calendar its planned routines go in, busy or free, its colour and how long a moment lasts.
 * "Geen categorie" holds the default for routines without a category (and categories without a calendar).
 */
function RoutineCats() {
  const t = useT();
  const list = useStore((s) => s.routines.list);
  const order = useRoutineOrder();
  const cats = useStore((s) => (s.settings.routines && s.settings.routines.cats) || {});
  const calendars = useStore((s) => s.calendars);
  const googleAccounts = useStore((s) => s.accounts.list?.google);
  const calOrder = useStore((s) => s.settings.calOrder);
  const writable = calendars.filter((c) => c.writable && !c.birthdays);
  const groups = calendarsByAccount(writable, googleAccounts || [], calOrder || []);
  const options = (l) => l.map((c) => [c.id, c.name]);
  const choices = groups.length < 2 ? options(groups[0]?.calendars || []) : groups.map((g) => ({ group: g.name || g.acct, options: options(g.calendars) }));
  const names = [...routineCategories(list, order), ''];
  const projects = useStore((s) => s.settings.projects);
  const owner = categoryProjects(projects);
  const set = (name, patch) => {
    useStore.getState().setRoutineCat(name, patch);
    if ('cal' in patch) useStore.getState().loadEvents({ quiet: true, fresh: true });
  };
  return (
    <FormCard title={t('routines.categories')}>
      {names.map((name) => {
        const c = cats[name] || {};
        const p = owner[name] || null;
        return (
          <div key={name || '-'} className="card-s stack" style={{ padding: 10, gap: 8 }}>
            <div className="row">
              {/* A category without a colour of its own is grey in the calendar (ROUTINE_COLOR): shown so. */}
              {p ? (
                <span className="sq" style={{ '--c': p.color }} aria-hidden="true" />
              ) : name ? (
                <ColorPicker value={c.color || null} label={t('settings.projectColorOf', { name })} fallback={{ label: t('common.none'), color: 'var(--text-2)' }} onChange={(color) => set(name, { color: color || null })} />
              ) : null}
              <strong className="grow ellipsis">{name || t('routines.noCategory')}</strong>
            </div>
            {/* A category in a project takes the project's Projecttijd calendar, busy or free and colour (Wim, 2026-12-15). */}
            <div className="grid2">
              <Field label={t('task.project')}>
                <Select value={p ? p.id : ''} onChange={(v) => useStore.getState().setCategoryProject(name, v || null)} options={[['', t('common.none')], ...projects.map((x) => [x.id, x.name])]} />
              </Field>
              {!p && <Field label={t('routines.catCal')}>
                <Select value={c.cal || ''} onChange={(v) => set(name, { cal: v || null })} options={[['', name ? t('routines.catCalDefault') : t('settings.slotCalNone')], ...choices]} />
              </Field>}
              {!p && <Field label={t('settings.slotShowAs')}>
                <Segmented
                  label={t('settings.slotShowAs')}
                  value={c.free ? 'free' : 'busy'}
                  onChange={(v) => set(name, { free: v === 'free' })}
                  options={[
                    ['busy', t('event.busy')],
                    ['free', t('event.free')],
                  ]}
                />
              </Field>}
              <Field label={t('routines.duration')}>
                <input className="input" type="number" min="1" max="1440" inputMode="numeric" placeholder={String(name ? (cats[''] && cats[''].minutes) || DEFAULT_ROUTINE_MIN : DEFAULT_ROUTINE_MIN)} defaultValue={c.minutes || ''} onBlur={(e) => set(name, { minutes: Number(e.target.value) > 0 ? Math.min(1440, Math.round(Number(e.target.value))) : null })} />
              </Field>
            </div>
          </div>
        );
      })}
    </FormCard>
  );
}

/** Pages of a Notion account to make the two databases in. */
function PagePicker({ onClose, onPick }) {
  const t = useT();
  const accounts = useStore((s) => s.accounts);
  const accts = ((accounts.list && accounts.list.notion) || []).filter((a) => !a.expired);
  const key = accts.map((a) => a.acct).join(',');
  const [q, setQ] = useState('');
  const [groups, setGroups] = useState(null);
  useEffect(() => {
    let live = true;
    const list = key ? key.split(',') : [];
    const timer = setTimeout(() => {
      Promise.all(list.map((acct) => useStore.getState().notionPages(q, acct).then((items) => ({ acct, items }), (e) => ({ acct, items: [], error: e.message || String(e) })))).then((r) => live && setGroups(r));
    }, 250);
    return () => {
      live = false;
      clearTimeout(timer);
    };
  }, [q, key]);
  const all = (groups || []).flatMap((g) => g.items.map((p) => ({ ...p, acct: g.acct, account: (accts.find((a) => a.acct === g.acct) || {}).name })));
  const error = (groups || []).find((g) => g.error);
  return (
    <SidePanel title={t('routines.createIn')} onClose={onClose} className="over" autoFocus>
      <Field label={t('routines.searchPages')}>
        <input className="input" type="search" value={q} onChange={(e) => setQ(e.target.value)} />
      </Field>
      {error && !all.length && <p className="error-line">{error.error}</p>}
      <div className="list">
        {all.map((p) => (
          <button key={`${p.acct}:${p.id}`} type="button" className="result" onClick={() => onPick(p)}>
            <PlaceIcon place="notion" />
            <span className="grow ellipsis">{p.title}</span>
            {accts.length > 1 && <span className="muted small">{p.account}</span>}
          </button>
        ))}
      </div>
      {groups && !all.length && !error && <p className="empty">{t('routines.pagesNone')}</p>}
      {!groups && <p className="empty">{t('common.loading')}</p>}
    </SidePanel>
  );
}

/** Instellingen › Routines: the two Notion databases (chosen, or made here). */
export function RoutinesSettings({ NotionPicker }) {
  const t = useT();
  const conf = useStore((s) => s.settings.routines);
  const list = useStore((s) => s.routines.list);
  const notion = useStore((s) => s.accounts.notion.connected);
  const [picker, setPicker] = useState(null);
  const [busy, run] = useBusy();
  // The categories and Volgorde need the routines, also when the Routines tab was not opened yet.
  const loaded = useStore((s) => s.routines.loaded || s.routines.loading);
  const ready = useStore((s) => s.routinesReady());
  useEffect(() => {
    if (notion && ready && !loaded) useStore.getState().loadRoutines();
  }, [notion, ready, loaded]);
  if (!notion) {
    return (
      <div className="stack">
        <p className="muted" style={{ margin: 0 }}>
          {t('routines.needNotion')}
        </p>
        <div className="row">
          <button type="button" className="btn" onClick={() => useStore.getState().signIn('notion')}>
            <PlaceIcon place="notion" />
            {t('routines.connectNotion')}
          </button>
        </div>
      </div>
    );
  }
  const linked = !!(conf && conf.db && conf.log);
  const partial = !!(conf && (conf.db || conf.log));
  // Planner makes its own databases (Wim, 2026-12-14). Linking an existing one stays for recovery
  // (re-point after something broke), and only when its columns are recognised in any language.
  const pick = async (kind, db) => {
    setPicker(null);
    const { notionSchema, toast, setRoutinesDb } = useStore.getState();
    try {
      const schema = await notionSchema(db.id, db.acct);
      const missing = missingProps(kind, schema, vocabFor(resolveLang(useStore.getState().settings.lang)));
      if (missing.length) {
        toast(t('routines.missing', { name: db.title, props: missing.join(', ') }), 'error');
        return;
      }
      setRoutinesDb(kind, db);
    } catch (e) {
      toast(t('toast.saveFailed', { error: e.message || String(e) }), 'error');
    }
  };
  const create = async (p) => {
    setPicker(null);
    const { ask, createRoutineDbs, toast } = useStore.getState();
    const ok = await ask({ title: t('routines.createQ', { page: p.title }), options: [{ value: true, label: t('routines.createOk'), primary: true }], cancel: true });
    if (!ok) return;
    run(async () => {
      if (await createRoutineDbs(p.acct, p.id)) toast(t('routines.createdDbs'));
    });
  };
  const row = (kind, title, label) => (
    <div className="card-s" style={{ padding: 10, gap: 8 }}>
      <div className="row">
        <PlaceIcon place="notion" />
        <span className="grow stack" style={{ gap: 0 }}>
          <span className="muted small">{label}</span>
          <strong className="ellipsis">{title || t('routines.notChosen')}</strong>
        </span>
        <IconButton label={t(kind === 'log' ? 'routines.chooseLog' : 'routines.chooseDb')} onClick={() => setPicker(kind)}>
          <ArrowSwap16Regular />
        </IconButton>
      </div>
    </div>
  );
  const rows = linked || partial || picker === 'rows' || picker === 'routines' || picker === 'log';
  return (
    <WithOrder editor={(done) => <RoutinesOrder onDone={done} />} enabled={linked && list.length > 1}>
    <div className="stack">
      {rows && row('routines', conf && conf.db ? conf.dbTitle : '', t('routines.dbLabel'))}
      {rows && row('log', conf && conf.log ? conf.logTitle : '', t('routines.logLabel'))}
      <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
        {!linked && (
          <button type="button" className="btn primary small" disabled={busy} aria-busy={busy || undefined} onClick={() => setPicker('page')}>
            <Add16Regular />
            {t('routines.create')}
          </button>
        )}
        {!rows && (
          <button type="button" className="btn small" onClick={() => setPicker('rows')}>
            {t('routines.linkExisting')}
          </button>
        )}
        {partial && (
          <button type="button" className="btn small" onClick={() => useStore.getState().updateSettings((s) => ({ ...s, routines: null }))}>
            {t('account.disconnect')}
          </button>
        )}
      </div>
      {picker === 'routines' && <NotionPicker title={t('routines.chooseDb')} onClose={() => setPicker('rows')} onPick={(db) => pick('routines', db)} />}
      {picker === 'log' && <NotionPicker title={t('routines.chooseLog')} onClose={() => setPicker('rows')} onPick={(db) => pick('log', db)} />}
      {picker === 'page' && <PagePicker onClose={() => setPicker(null)} onPick={create} />}
      {linked && <RoutineCats />}
    </div>
    </WithOrder>
  );
}

/**
 * Instellingen › Routines › Volgorde (Wim, 2026-12-14), as Agenda's and Projecten: the categories,
 * then the routines; grouped per category when the Routines tab is (Groeperen › Per categorie), so
 * a routine moves within its category. Paused routines are in it too. Android: RoutinesOrderPage.
 */
function RoutinesOrder({ onDone }) {
  const t = useT();
  const list = useStore((s) => s.routines.list);
  const group = useStore((s) => s.device.routinesGroup);
  const order = useRoutineOrder();
  const { updateSettings } = useStore.getState();
  const cats = routineCategories(list, order);
  const groups = orderGroups(list, order, group);
  const item = (r) => ({ key: r.id, name: r.name, hint: group === 'category' ? '' : r.category, lead: <span className="routine-icon"><RoutineIcon name={r.icon} routine={r} /></span> });
  return (
    <OrderLists
      onDone={onDone}
      sections={[
        { key: '\u0000cats', title: t('routines.categories'), items: cats.length > 1 ? cats.map((c) => ({ key: c, name: c })) : [], onMove: (i, to) => updateSettings((s) => withCategoryOrder(s, moveItem(cats, i, to))) },
        ...groups.map((g, gi) => ({
          key: g.category ?? '\u0000all',
          // One list without the categories above it needs no heading.
          title: g.category === null ? (cats.length > 1 ? t('main.routines') : null) : g.category || t('routines.noCategory'),
          items: g.routines.map(item),
          onMove: (i, to) => updateSettings((s) => withRoutineOrder(s, moveInGroups(groups, gi, i, to))),
        })),
      ]}
    />
  );
}
