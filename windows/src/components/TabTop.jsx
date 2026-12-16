// The top of Taken, Routines and Tijd, the same on all three (as the phone's ui/tasks/TabTop.kt):
// the grouping ("Op datum ⌄") and at the row's end the list's filter button. The summary
// (StatsStrip.jsx) is the list's first row, scrolls with it and carries its own period ("Deze week ⌄",
// Wim, 2026-12-16: the period only sets what the summary counts; the list shows everything). The
// list's filter panel holds the grouping, the list's period (Taken, Tijd), the other filters, Wissen
// (back to the list's default) and Opslaan als standaard (lib/listDefaults.js).
import { useRef, useState } from 'react';
import { Checkmark16Regular, ChevronDown16Regular } from '@fluentui/react-icons';
import { STATS_PERIOD_FIELD, useStore } from '../store/useStore.js';
import { DateInput, Segmented, useMedia, useT } from './ui.jsx';
import { Select } from './Select.jsx';
import { BlockMenu } from './BlockMenu.jsx';
import { PERIOD_KINDS, normalizeListPeriod, normalizePeriod, periodRange } from '../lib/timePeriod.js';
import { STATS_PERIODS, normalizeStatsPeriod, showsListPeriod } from '../lib/stats.js';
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
  const value = g.options.some(([v]) => v === raw) ? raw : tab === 'time' ? 'project' : g.options[0][0];
  return { value, options: g.options.map(([v, k]) => [v, t(k)]), set: (v) => useStore.getState().setDevice({ [g.field]: v }) };
}

/** Whether the tab shows something else than its default: the dot on its filter button (lib/listDefaults.js). */
export function useListDiffers(tab) {
  return useStore((s) => differs(tab, s.device, s.settings));
}

/** Fluent's menu button: a button with a chevron that opens a menu of [options] ([value, label]), the [selected] one ticked. */
export function DropdownChip({ label, options, selected, onChoose, menuLabel }) {
  const ref = useRef(null);
  const [at, setAt] = useState(null);
  const open = () => {
    const r = ref.current.getBoundingClientRect();
    setAt({ x: r.left, y: r.bottom + 4 });
  };
  return (
    <>
      <button ref={ref} type="button" className="chip-drop" aria-haspopup="menu" aria-expanded={!!at} aria-label={menuLabel ? `${menuLabel}: ${label}` : undefined} onClick={() => (at ? setAt(null) : open())}>
        <span className="ellipsis">{label}</span>
        <ChevronDown16Regular aria-hidden="true" />
      </button>
      {at && (
        <BlockMenu
          at={at}
          label={menuLabel}
          items={options.map(([v, l]) => ({
            id: String(v),
            label: (
              <span className="chip-drop-item" aria-current={v === selected || undefined}>
                <span className="grow">{l}</span>
                {v === selected && <Checkmark16Regular aria-hidden="true" />}
              </span>
            ),
            run: () => onChoose(v),
          }))}
          onClose={(back) => {
            setAt(null);
            if (back) ref.current?.focus();
          }}
        />
      )}
    </>
  );
}

/** The summary's period of a tab ('tasks', 'routines', 'time'; Wim, 2026-12-16) and how to change it. */
export function useStatsPeriod(tab) {
  const kind = useStore((s) => normalizeStatsPeriod(s.device[STATS_PERIOD_FIELD[tab]]).kind);
  return { period: { kind }, set: (kind) => useStore.getState().setStatsPeriod(tab, { kind }) };
}

/**
 * The summary's period as a menu button on the summary itself ("Deze week ⌄", Wim, 2026-12-16): it
 * sets only what the summary counts; the list shows everything (its own period is in the filter).
 */
export function StatsPeriodMenu({ tab }) {
  const t = useT();
  const { period, set } = useStatsPeriod(tab);
  return <DropdownChip label={periodLabel(t, period.kind)} menuLabel={t('period.label')} options={STATS_PERIODS.map((k) => [k, periodLabel(t, k)])} selected={period.kind} onChoose={set} />;
}

const FILTER_PANEL = { tasks: 'tasksFilter', time: 'timeFilter' };

/**
 * The list's period on the tab's row, only while the list is grouped per project (Wim, 2026-12-16:
 * grouped by date the groups are the time already). The same choice as the period in the filter;
 * Aangepast… picks the days there.
 */
function ListPeriodChip({ tab }) {
  const t = useT();
  const weekStart = useStore((s) => s.settings.weekStart);
  const { period, set } = useTabPeriod(tab);
  const options = tabPeriods(tab).map((k) => [k, k === 'custom' ? t('period.customMore') : periodLabel(t, k)]);
  const choose = (kind) => {
    if (kind !== 'custom') return set({ kind });
    set({ kind, ...customDays(period, weekStart) });
    useStore.getState().openPanel({ type: FILTER_PANEL[tab] });
  };
  return <DropdownChip label={periodLabel(t, period.kind)} menuLabel={t('period.label')} options={options} selected={period.kind} onChoose={choose} />;
}

function GroupChip({ tab }) {
  const t = useT();
  const { value, options, set } = useTabGroup(tab);
  const current = options.find(([v]) => v === value) || options[0];
  return <DropdownChip label={current[1]} menuLabel={t('filter.group')} options={options} selected={value} onChoose={set} />;
}

/**
 * The tab's row (Wim, 2026-12-16): the grouping, the list's period while grouped per project
 * ("Per project · Deze week ⌄"; grouped by date the groups are the time) and, at its end, the tab's
 * filter button (`children`). The summary has its own period. `chips` false (nothing set up yet)
 * leaves only the button.
 */
export function TabBar({ tab, chips = true, children }) {
  const { value: group } = useTabGroup(tab);
  return (
    <BoardHead>
      <div className={`board-bar tab-row ${tab}-head`}>
        {chips && <GroupChip tab={tab} />}
        {chips && showsListPeriod(tab, group) && <ListPeriodChip tab={tab} />}
        <span className="grow" />
        {children}
      </div>
    </BoardHead>
  );
}

/** Groeperen in the tab's filter: the same choices and words as the chip. */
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
 * Opslaan als standaard at the end of a list's filter (Wim, 2026-12-16): what the list shows now
 * becomes what every device has as its default and what Wissen returns to. Only while it differs.
 */
export function SaveDefaultButton({ tab, onClose }) {
  const t = useT();
  const changed = useListDiffers(tab);
  return (
    <div>
      <button
        type="button"
        className="btn"
        disabled={!changed}
        onClick={() => {
          useStore.getState().saveListDefault(tab);
          onClose();
        }}
      >
        {t('filter.saveDefault')}
      </button>
    </div>
  );
}

/**
 * The header of Taken, Routines and Tijd: the row with the chips and the filter button. On a narrow
 * window (under 600 px) it scrolls away while the list scrolls down and comes back as soon as it
 * scrolls up, with the top bar (lib/scrollAway.js, owner 2026-12-14). A wider window keeps it in
 * place. Keyboard focus inside brings it back.
 */
export function BoardHead({ children }) {
  const narrow = useMedia('(max-width: 599px)');
  const away = useStore((s) => s.scrolledAway) && narrow;
  return (
    <div className={`board-head${away ? ' away' : ''}`} data-scroll-away="" onFocus={() => useStore.getState().setScrolledAway(false)}>
      <div className="board-head-inner">{children}</div>
    </div>
  );
}
