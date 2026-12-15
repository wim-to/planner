// The top of Taken, Routines and Tijd, the same on every tab (Wim, 2026-12-14; owner, 2026-12-15),
// top to bottom: the bar with the period (Deze week / Deze maand / Alle), which the summary and the
// list both follow, and the tab's filter button at its end; the summary (StatsStrip.jsx), which
// names that period; then the list. The scope (Niet ingepland / Alle on Taken and Routines, Niet
// gefactureerd / Alle on Tijd) is a choice in the tab's filter and narrows only the list.
import { useStore } from '../store/useStore.js';
import { DateInput, Segmented, useMedia, useT } from './ui.jsx';
import { Select } from './Select.jsx';
import { PERIOD_KINDS, QUICK_PERIODS, normalizePeriod, periodRange } from '../lib/timePeriod.js';
import { RANGE_OF_KIND, TASK_PERIODS, kindOfRange, normalizeDates } from '../lib/taskRange.js';
import { invoicingUsed } from '../lib/timeTracking.js';
import { addDays, ymd } from '../lib/dates.js';

/** A period's name: the shared period names, Taken's own Achterstallig and Zonder datum. */
export const periodLabel = (t, kind) => (kind === 'overdue' ? t('filter.rangeOverdue') : kind === 'none' ? t('filter.rangeNone') : t(`period.${kind}`));

/** The tab's period as {kind, from, to} and how to change it ('tasks', 'routines' or 'time'). */
export function useTabPeriod(tab) {
  const dates = useStore((s) => s.device.tasksDates);
  const timePeriod = useStore((s) => s.device.timePeriod);
  const routinesPeriod = useStore((s) => s.device.routinesPeriod);
  const setDevice = useStore((s) => s.setDevice);
  const setTimePeriod = useStore((s) => s.setTimePeriod);
  if (tab === 'tasks') {
    const d = normalizeDates(dates);
    return {
      period: { kind: kindOfRange(d.range), from: d.from, to: d.to },
      set: (p) => setDevice({ tasksDates: { ...d, range: RANGE_OF_KIND[p.kind] || p.kind, from: p.from || '', to: p.to || '' } }),
    };
  }
  if (tab === 'time') return { period: timePeriod, set: (p) => setTimePeriod(normalizePeriod(p)) };
  return { period: routinesPeriod, set: (p) => setDevice({ routinesPeriod: normalizePeriod(p) }) };
}

/** Deze week / Deze maand / Alle on the tab's bar; another period (set in the filter) lights none. */
export function PeriodButtons({ tab }) {
  const t = useT();
  const { period, set } = useTabPeriod(tab);
  return <Segmented label={t('period.label')} value={QUICK_PERIODS.includes(period.kind) ? period.kind : null} options={QUICK_PERIODS.map((k) => [k, t(`period.${k}`)])} onChange={(kind) => set({ kind })} />;
}

/** Niet ingepland / Alle (Taken, Routines) or Niet gefactureerd / Alle (Tijd, only with invoicing). */
export function ScopeButtons({ tab }) {
  const t = useT();
  const setDevice = useStore((s) => s.setDevice);
  const tasksScope = useStore((s) => s.device.tasksScope);
  const routinesScope = useStore((s) => s.device.routinesScope);
  const invoiced = useStore((s) => s.device.timeInvoiced !== false);
  const invoicing = useStore((s) => invoicingUsed(s.settings.projects));
  if (tab === 'time') {
    if (!invoicing) return null;
    return (
      <Segmented
        label={t('stats.label')}
        value={invoiced ? 'all' : 'uninvoiced'}
        options={[
          ['uninvoiced', t('time.scope.uninvoiced')],
          ['all', t('tasks.scope.all')],
        ]}
        onChange={(v) => setDevice({ timeInvoiced: v === 'all' })}
      />
    );
  }
  const key = tab === 'tasks' ? 'tasksScope' : 'routinesScope';
  return (
    <Segmented
      label={t('filter.datePlanning')}
      value={tab === 'tasks' ? tasksScope : routinesScope}
      options={['unplanned', 'all'].map((v) => [v, t(`tasks.scope.${v}`)])}
      onChange={(v) => setDevice({ [key]: v })}
    />
  );
}

/**
 * The tab's bar (owner, 2026-12-15): the period and, at its end, the tab's filter button
 * (`children`). The scope (Niet ingepland / Niet gefactureerd) lives in that filter only.
 */
export function TabBar({ tab, period = true, children }) {
  return (
    <BoardHead>
      <div className={`board-bar ${tab}-head`}>
        {period && <PeriodButtons tab={tab} />}
        <span className="grow" />
        {children}
      </div>
    </BoardHead>
  );
}

/** The scope in the tab's filter: the same buttons under their own heading. */
export function ScopeField({ tab }) {
  const t = useT();
  const invoicing = useStore((s) => invoicingUsed(s.settings.projects));
  if (tab === 'time' && !invoicing) return null;
  return (
    <div className="field">
      <span>{t(tab === 'time' ? 'filter.invoiced' : 'filter.datePlanning')}</span>
      <div>
        <ScopeButtons tab={tab} />
      </div>
    </div>
  );
}

/**
 * The period in the tab's filter: the whole list (the same on every tab; Taken adds Achterstallig
 * and Zonder datum) and, for Aangepast, two days that start at the period chosen before.
 */
export function PeriodField({ tab }) {
  const t = useT();
  const weekStart = useStore((s) => s.settings.weekStart);
  const { period, set } = useTabPeriod(tab);
  const kinds = tab === 'tasks' ? TASK_PERIODS : PERIOD_KINDS;
  const days = (kind) => {
    if (kind === 'custom' && period.from && period.to) return { from: period.from, to: period.to };
    if (['all', 'overdue', 'none', 'custom'].includes(kind)) {
      const today = ymd(new Date());
      return { from: today, to: today };
    }
    const r = periodRange({ kind }, new Date(), weekStart);
    return { from: ymd(r.from), to: ymd(addDays(r.to, -1)) };
  };
  const pick = (kind) => set(kind === 'custom' ? { kind, ...days(period.kind) } : { kind });
  const setDay = (key, value) => {
    if (!value) return;
    const cur = days('custom');
    const next = { ...cur, [key]: value };
    if (next.from > next.to) next[key === 'from' ? 'to' : 'from'] = value;
    set({ kind: 'custom', ...next });
  };
  return (
    <div className="field">
      <span>{t('period.label')}</span>
      <div className="stack" style={{ gap: 6 }}>
        <Select label={t('period.label')} value={period.kind} onChange={pick} options={kinds.map((k) => [k, periodLabel(t, k)])} />
        {period.kind === 'custom' && (
          <span className="row" style={{ gap: 4 }}>
            <DateInput aria-label={t('period.from')} value={period.from} max={period.to || undefined} onChange={(v) => setDay('from', v)} style={{ width: 'auto' }} />
            <span aria-hidden="true">–</span>
            <DateInput aria-label={t('period.to')} value={period.to} min={period.from || undefined} onChange={(v) => setDay('to', v)} style={{ width: 'auto' }} />
          </span>
        )}
      </div>
    </div>
  );
}

/**
 * The header of Taken, Routines and Tijd: the bar with the period and the filter button. On a narrow
 * window (under 600 px) it scrolls away while the list scrolls down and comes back as soon as it
 * scrolls up, with the top bar (lib/scrollAway.js, owner 2026-12-14); the summary and the list's
 * row scroll with the list.
 * A wider window keeps it in place. Keyboard focus inside brings it back.
 */
export function BoardHead({ children }) {
  const narrow = useMedia('(max-width: 599px)');
  const away = useStore((s) => s.scrolledAway) && narrow;
  return (
    <div className={`board-head${away ? ' away' : ''}`} data-scroll-away="" onFocus={() => useStore.getState().setScrolledAway(false)}>
      <div className="board-head-inner">
        {children}
      </div>
    </div>
  );
}
