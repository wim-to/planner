// The top of Taken, Routines and Tijd, the same on all three: the list's filter button in the top
// bar (Wim, 2026-12-17: no quick filters on the tab, no row that holds only the button). The
// summary (StatsStrip.jsx) is the list's first row, scrolls with it and has a filter of its own
// (StatsFilterPanel). The list's filter panel holds the grouping, the list's period (Taken, Tijd),
// the other filters, Wissen (back to the list's default) and Opslaan als standaard (lib/listDefaults.js).
import { STATS_PERIOD_FIELD, useStore } from '../store/useStore.js';
import { useEffect, useState } from 'react';
import { createPortal } from 'react-dom';
import { DateInput, Segmented, useT } from './ui.jsx';
import { Select } from './Select.jsx';
import { PERIOD_KINDS, normalizeListPeriod, normalizePeriod, periodRange } from '../lib/timePeriod.js';
import { normalizeStatsPeriod } from '../lib/stats.js';
import { RANGE_OF_KIND, TASK_PERIODS, kindOfRange, normalizeDates } from '../lib/taskRange.js';
import { invoicingUsed } from '../lib/timeTracking.js';
import { differs } from '../lib/listDefaults.js';
import { addDays, ymd } from '../lib/dates.js';

/** A period's name: the shared period names, Taken's own Achterstallig and Zonder datum. */
export const periodLabel = (t, kind) => (kind === 'overdue' ? t('filter.rangeOverdue') : kind === 'none' ? t('filter.rangeNone') : t(`period.${kind}`));

/** The list's period as {kind, from, to} and how to change it ('tasks' or 'time'; Routines' list has none). */
export function useTabPeriod(tab) {
  const dates = useStore((s) => s.device.tasksDates);
  const timePeriod = useStore((s) => s.device.timePeriod);
  const setDevice = useStore((s) => s.setDevice);
  const setTimePeriod = useStore((s) => s.setTimePeriod);
  if (tab === 'tasks') {
    const d = normalizeDates(dates);
    return {
      period: { kind: kindOfRange(d.range), from: d.from, to: d.to },
      set: (p) => setDevice({ tasksDates: { ...d, range: RANGE_OF_KIND[p.kind] || p.kind, from: p.from || '', to: p.to || '' } }),
    };
  }
  return { period: normalizeListPeriod(timePeriod), set: (p) => setTimePeriod(normalizePeriod(p)) };
}

/** The periods a tab offers, in the phone's order: Taken adds Achterstallig and Zonder datum before Aangepast and Alle. */
export const tabPeriods = (tab) => (tab === 'tasks' ? TASK_PERIODS : PERIOD_KINDS);

/** The first and last day a custom period starts with: the period chosen before, else today. */
function customDays(period, weekStart) {
  if (period.kind === 'custom' && period.from && period.to) return { from: period.from, to: period.to };
  if (['all', 'overdue', 'none', 'custom'].includes(period.kind)) {
    const today = ymd(new Date());
    return { from: today, to: today };
  }
  const r = periodRange({ kind: period.kind }, new Date(), weekStart);
  return { from: ymd(r.from), to: ymd(addDays(r.to, -1)) };
}

/** The groupings of a tab, in the phone's order and words: [value, label key], and where it is kept. */
const GROUPS = {
  tasks: { field: 'tasksGroup', options: [['deadline', 'group.byDate'], ['project', 'group.byProject']] },
  routines: { field: 'routinesGroup', options: [['period', 'group.byMoment'], ['category', 'group.byCategory']] },
  time: { field: 'timeGroup', options: [['date', 'group.byDay'], ['project', 'group.byProject']] },
};

/** The tab's grouping: its value, its choices ([value, label]) and how to change it. */
export function useTabGroup(tab) {
  const t = useT();
  const g = GROUPS[tab];
  const raw = useStore((s) => s.device[g.field]);
  const value = g.options.some(([v]) => v === raw) ? raw : g.options[0][0];
  return { value, options: g.options.map(([v, k]) => [v, t(k)]), set: (v) => useStore.getState().setDevice({ [g.field]: v }) };
}

/** Whether the tab shows something else than its default: the dot on its filter button (lib/listDefaults.js). */
export function useListDiffers(tab) {
  return useStore((s) => differs(tab, s.device, s.settings));
}

/** The summary's period of a tab ('tasks', 'routines', 'time'; Wim, 2026-12-16) and how to change it. */
export function useStatsPeriod(tab) {
  const kind = useStore((s) => normalizeStatsPeriod(s.device[STATS_PERIOD_FIELD[tab]]).kind);
  return { period: { kind }, set: (kind) => useStore.getState().setStatsPeriod(tab, { kind }) };
}

/**
 * The tab's filter button (`children`), in the top bar before search (Wim, 2026-12-17: a row of its
 * own that held only this button was an empty bar). Rendered into the top bar's slot (App.jsx).
 */
export function TabBar({ children }) {
  const [slot, setSlot] = useState(null);
  useEffect(() => setSlot(document.getElementById(LIST_ACTIONS)), []);
  return slot ? createPortal(children, slot) : null;
}

/** The id of the top bar's place for the open tab's filter button. */
export const LIST_ACTIONS = 'list-actions';

/** Groeperen in the tab's filter. */
export function GroupField({ tab }) {
  const t = useT();
  const { value, options, set } = useTabGroup(tab);
  return (
    <div className="field">
      <span>{t('filter.group')}</span>
      <div>
        <Segmented label={t('filter.group')} value={value} options={options} onChange={set} />
      </div>
    </div>
  );
}

/** Niet ingepland / Alle (Taken, Routines) or Niet gefactureerd / Alle (Tijd, only with invoicing). */
function ScopeButtons({ tab }) {
  const t = useT();
  const setDevice = useStore((s) => s.setDevice);
  const tasksScope = useStore((s) => s.device.tasksScope);
  const routinesScope = useStore((s) => s.device.routinesScope);
  const invoiced = useStore((s) => s.device.timeInvoiced !== false);
  if (tab === 'time') {
    return (
      <Segmented
        label={t('filter.invoiced')}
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

/** The scope in the tab's filter, under its own heading. */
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
 * The list's period in the tab's filter (Taken, Tijd): Alle unless chosen and, for Aangepast, two
 * days that start at the period chosen before.
 */
export function PeriodField({ tab }) {
  const t = useT();
  const weekStart = useStore((s) => s.settings.weekStart);
  const { period, set } = useTabPeriod(tab);
  const pick = (kind) => set(kind === 'custom' ? { kind, ...customDays(period, weekStart) } : { kind });
  const setDay = (key, value) => {
    if (!value) return;
    const next = { ...customDays(period, weekStart), [key]: value };
    if (next.from > next.to) next[key === 'from' ? 'to' : 'from'] = value;
    set({ kind: 'custom', ...next });
  };
  return (
    <div className="field">
      <span>{t('period.label')}</span>
      <div className="stack" style={{ gap: 6 }}>
        <Select label={t('period.label')} value={period.kind} onChange={pick} options={tabPeriods(tab).map((k) => [k, periodLabel(t, k)])} />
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
 * Opslaan als standaard in a filter's footer, apart from Klaar and Wissen as a quiet text button
 * (Wim, 2026-12-17): what the list shows now becomes what every device has as its default and what
 * Wissen returns to. Only enabled while it differs.
 */
export function SaveDefaultButton({ tab, onClose }) {
  const t = useT();
  const changed = useListDiffers(tab);
  return (
    <button
      type="button"
      className="btn subtle"
      disabled={!changed}
      onClick={() => {
        useStore.getState().saveListDefault(tab);
        onClose();
      }}
    >
      {t('filter.saveDefault')}
    </button>
  );
}

