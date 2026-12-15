// The summary strip on top of Taken, Routines and Tijd (lib/stats.js; spec section 6, "Overzicht
// bovenaan"). One design for all three (Wim, 2026-12-14): the period with its days (a tap opens the
// tab's filter), one big number, a line of detail, one bar with its legend per project or category,
// and a line at the bottom. It sums up exactly the list under it. A tap on a part filters the tab to
// it; a second tap shows everything again. Off with Weergave › Overzicht bovenaan.
import { useEffect, useMemo } from 'react';
import { ArrowDown12Regular, ArrowUp12Regular, CalendarLtr16Regular, Filter12Regular, ReceiptMoney16Regular, Warning16Regular } from '@fluentui/react-icons';
import { useStore } from '../store/useStore.js';
import { fmtDate, useDuration, useLocale, useT } from './ui.jsx';
import { periodLabel, useTabPeriod } from './TabTop.jsx';
import { invoicingUsed } from '../lib/timeTracking.js';
import { supplyLow } from '../lib/routines.js';
import { addDays, parseYMD } from '../lib/dates.js';
import { periodRange } from '../lib/timePeriod.js';
import { rangeDays } from '../lib/taskRange.js';
import { routineStats, statsWindow, taskDoneSince, taskOverview, timeStats } from '../lib/stats.js';

const GREY = '#8e8e93';
const FILTER = { tasks: 'tasksFilter', routines: 'routinesFilter', time: 'timeFilter' };
/** The comparison's words: the period's own "yesterday / last week / last month", else "the period before". */
const PREV = { day: 'day', week: 'week', month: 'month' };

/** The days a period covers, [first, last], or null (Alle, Achterstallig, Zonder datum). */
function periodDays(period, now, weekStart) {
  if (period.kind === 'custom') return period.from && period.to ? [parseYMD(period.from), parseYMD(period.to)] : null;
  if (['all', 'overdue', 'none'].includes(period.kind)) return null;
  const { from, to } = periodRange(period, now, weekStart);
  return [from, addDays(to, -1)];
}

function PeriodLine({ tab }) {
  const t = useT();
  const locale = useLocale();
  const weekStart = useStore((s) => s.settings.weekStart);
  const { period } = useTabPeriod(tab);
  const days = periodDays(period, new Date(), weekStart);
  const day = (d) => fmtDate(d, locale, { day: 'numeric', month: 'short' });
  const when = !days ? '' : days[0].getTime() === days[1].getTime() ? day(days[0]) : `${day(days[0])} – ${day(days[1])}`;
  return (
    <button type="button" className="stats-period" onClick={() => useStore.getState().openPanel({ type: FILTER[tab] })}>
      <Filter12Regular aria-hidden="true" />
      {periodLabel(t, period.kind)}
      {when && ` · ${when}`}
    </button>
  );
}

function Compare({ value, prev, kind, fmt }) {
  const t = useT();
  if (prev == null || value == null) return null;
  const when = t(`stats.prev.${PREV[kind] || 'custom'}`);
  const diff = value - prev;
  if (!diff) return <span className="stats-cmp">{t('stats.same', { when })}</span>;
  return (
    <span className="stats-cmp">
      {diff > 0 ? <ArrowUp12Regular aria-hidden="true" /> : <ArrowDown12Regular aria-hidden="true" />}
      {t(diff > 0 ? 'stats.more' : 'stats.less', { n: fmt(Math.abs(diff)), when })}
    </span>
  );
}

/** One bar split per part, with the legend under it; a part's tap filters the tab to it. */
function Parts({ parts, fmt, nameOf, colorOf, onPick, picked }) {
  const t = useT();
  const total = parts.reduce((n, p) => n + p.value, 0);
  if (!parts.length) return null;
  const color = (k) => (k === 'other' ? GREY : colorOf(k) || GREY);
  return (
    <div className="stats-parts">
      {total > 0 && (
        <div className="stats-bar" aria-hidden="true">
          {parts
            .filter((p) => p.value > 0)
            .map((p) => (
              <span key={p.key} style={{ flex: p.value / total, background: color(p.key) }} />
            ))}
        </div>
      )}
      <ul className="stats-legend">
        {parts.map((p) => {
          const can = p.key !== 'other' && onPick;
          return (
            <li key={p.key}>
              <button type="button" className={`stats-part${picked === p.key ? ' on' : ''}`} disabled={!can} aria-pressed={can ? picked === p.key : undefined} onClick={() => can && onPick(p.key)}>
                <span className="dot" style={{ background: color(p.key) }} aria-hidden="true" />
                <span className="grow ellipsis">{p.key === 'other' ? t('stats.other') : nameOf(p.key)}</span>
                <span className="stats-val">{fmt(p)}</span>
              </button>
            </li>
          );
        })}
      </ul>
    </div>
  );
}

/** The one layout: period, big number + unit, detail line, bar + legend, bottom line. */
function Strip({ tab, value, unit, detail, compare, foot, children }) {
  const t = useT();
  return (
    <section className="stats-strip" aria-label={t('stats.label')}>
      <div className="stats-head">
        <PeriodLine tab={tab} />
        <div className="stats-big">
          <strong>{value}</strong>
          {unit && <span>{unit}</span>}
        </div>
        {detail && <span className="stats-cmp">{detail}</span>}
        {compare}
        {foot && <div className="stats-sides">{foot}</div>}
      </div>
      <div className="stats-body">{children}</div>
    </section>
  );
}

/** "a · b" with the late or missed part in red, leaving out what is empty. */
function Detail({ main, red }) {
  if (!main && !red) return null;
  return (
    <>
      {main}
      {main && red && ' · '}
      {red && <span className="stats-late">{red}</span>}
    </>
  );
}

/** Only one project left shown: tapping it again shows them all. */
const pickOne = (ids, hidden, key) => {
  const others = ids.filter((id) => id !== key);
  const only = others.length && others.every((id) => hidden.includes(id)) && !hidden.includes(key);
  return only ? [] : others;
};

export function TimeStats({ entries }) {
  const t = useT();
  const dur = useDuration();
  const on = useStore((s) => s.settings.showStats);
  const projects = useStore((s) => s.settings.projects);
  const period = useStore((s) => s.device.timePeriod);
  const weekStart = useStore((s) => s.settings.weekStart);
  const hidden = useStore((s) => s.device.timeHidden);
  const showInvoiced = useStore((s) => s.device.timeInvoiced !== false);
  const now = useStore((s) => s.now);
  const s = useMemo(
    () => timeStats(entries.filter((e) => !hidden.includes(e.projectId)), projects, statsWindow(period, new Date(now), weekStart), new Date(now)),
    [entries, hidden, projects, period, weekStart, now],
  );
  // Nothing open and nothing done in the period: the list's empty state says it, not "0 open".
  if (!on || (!s.value && !s.done)) return null;
  const byId = (id) => projects.find((p) => p.id === id);
  const ids = projects.map((p) => p.id);
  const shown = ids.filter((id) => !hidden.includes(id));
  return (
    <Strip
      tab="time"
      value={dur(s.value)}
      compare={<Compare value={Math.round(s.value)} prev={s.prev == null ? null : Math.round(s.prev)} kind={period.kind} fmt={dur} />}
      foot={
        invoicingUsed(projects) && showInvoiced && s.value > 0 ? (
          <span className="stats-side">
            <ReceiptMoney16Regular aria-hidden="true" />
            {t('stats.invoiced', { a: dur(s.invoiced), b: dur(s.value - s.invoiced) })}
          </span>
        ) : null
      }
    >
      <Parts
        parts={s.parts}
        fmt={(p) => dur(p.value)}
        nameOf={(k) => byId(k)?.name || t('slot.noProject')}
        colorOf={(k) => byId(k)?.color}
        picked={shown.length === 1 ? shown[0] : null}
        onPick={(k) => k && useStore.getState().setDevice({ timeHidden: pickOne(ids, hidden, k) })}
      />
    </Strip>
  );
}

export function TaskStats({ listed }) {
  const t = useT();
  const on = useStore((s) => s.settings.showStats);
  const projects = useStore((s) => s.settings.projects);
  const dates = useStore((s) => s.device.tasksDates);
  const weekStart = useStore((s) => s.settings.weekStart);
  const hidden = useStore((s) => s.device.tasksHidden);
  const hour = useStore((s) => Math.floor(s.now / 3600000));
  const done = useStore((s) => s.doneTasks.list);
  const tasks = useStore((s) => s.tasks);
  // Done tasks count only for a period with bounds; they are asked from its first day on.
  const bounded = dates.range === 'custom' ? !!(dates.from || dates.to) : !!rangeDays(dates.range, new Date(), weekStart) && dates.range !== 'overdue';
  const since = taskDoneSince(dates, new Date(hour * 3600000), weekStart).getTime();
  useEffect(() => {
    if (on && bounded) useStore.getState().loadDoneTasks(new Date(since));
  }, [on, bounded, since]);
  const s = useMemo(() => {
    const now = new Date(hour * 3600000);
    // What Taken itself has now wins: a task ticked off and back again here is open.
    const loaded = new Map(Object.values(tasks).flatMap((x) => x.list).map((x) => [x.key, x]));
    const finished = done.filter((x) => !(loaded.has(x.key) && !loaded.get(x.key).done) && !hidden.includes(x.projectId));
    return taskOverview(listed.filter((x) => !x.done), finished, projects, dates, now, weekStart);
  }, [done, tasks, hidden, listed, projects, dates, weekStart, hour]);
  // Nothing open and nothing done in the period: the list's empty state says it, not "0 open".
  if (!on || (!s.value && !s.done)) return null;
  const byId = (id) => projects.find((p) => p.id === id);
  const ids = projects.map((p) => p.id);
  const shown = ids.filter((id) => !hidden.includes(id));
  return (
    <Strip
      tab="tasks"
      value={s.value}
      unit={t('stats.open')}
      detail={<Detail main={s.done != null && s.total ? t('stats.doneOf', { a: s.done, b: s.total }) : null} red={s.late ? t('stats.overdue', { n: s.late }) : null} />}
      foot={
        s.value > 0 ? (
          <span className="stats-side">
            <CalendarLtr16Regular aria-hidden="true" />
            {t('stats.planned', { a: s.planned, b: s.unplanned })}
          </span>
        ) : null
      }
    >
      <Parts
        parts={s.parts}
        fmt={(p) => String(p.value)}
        nameOf={(k) => byId(k)?.name || t('slot.noProject')}
        colorOf={(k) => byId(k)?.color}
        picked={shown.length === 1 ? shown[0] : null}
        onPick={(k) => k && useStore.getState().setDevice({ tasksHidden: pickOne(ids, hidden, k) })}
      />
    </Strip>
  );
}

export function RoutinesOverview({ routines }) {
  const t = useT();
  const on = useStore((s) => s.settings.showStats);
  const logs = useStore((s) => s.routineLogs());
  const cats = useStore((s) => (s.settings.routines && s.settings.routines.cats) || {});
  const period = useStore((s) => s.device.routinesPeriod);
  const filter = useStore((s) => s.device.routinesFilter);
  const weekStart = useStore((s) => s.settings.weekStart);
  const now = useStore((s) => s.now);
  const list = useStore((s) => s.routines.list);
  const s = useMemo(() => routineStats(routines, logs, statsWindow(period, new Date(now), weekStart), new Date(now), weekStart), [routines, logs, period, now, weekStart]);
  if (!on) return null;
  const all = [...new Set(list.map((r) => r.category || ''))];
  const shown = all.filter((c) => !filter.hidden.includes(c));
  const pick = (k) => useStore.getState().setDevice({ routinesFilter: { ...filter, hidden: pickOne(all, filter.hidden, k) } });
  const missed = s.total - s.done;
  const low = routines.filter((r) => !r.paused && supplyLow(r)).map((r) => r.name);
  return (
    <Strip
      tab="routines"
      value={s.value == null ? '–' : `${s.value}%`}
      unit={t('stats.done')}
      detail={<Detail main={s.total ? t('stats.moments', { a: s.done, b: s.total }) : null} red={missed > 0 ? t('stats.missed', { n: missed }) : null} />}
      compare={<Compare value={s.value} prev={s.prev} kind={period.kind} fmt={(n) => `${n}%`} />}
      foot={
        low.length ? (
          <span className="stats-side stats-late">
            <Warning16Regular aria-hidden="true" />
            {t('stats.lowStock', { names: low.join(', ') })}
          </span>
        ) : null
      }
    >
      <Parts
        parts={s.parts}
        fmt={(p) => t('stats.of', { a: p.done, b: p.total })}
        nameOf={(k) => k || t('routines.noCategory')}
        colorOf={(k) => (cats[k] && cats[k].color) || 'var(--accent)'}
        picked={shown.length === 1 ? shown[0] : null}
        onPick={pick}
      />
    </Strip>
  );
}
