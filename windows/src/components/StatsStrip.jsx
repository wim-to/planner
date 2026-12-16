// The summary strip on top of Taken, Routines and Tijd (lib/stats.js; spec section 6, "Overzicht
// bovenaan"). One design for all three (Wim, 2026-12-14): its own period menu with the days, one big number,
// a line of detail, one bar with its legend per project or category, and a line at the bottom. It
// follows its own period and the project or category filters, not the list's period or scope (owner,
// 2026-12-15; lib/stats.js *ScopeSplit). A tap on a part filters the tab to it; a second tap shows
// everything again. Always on (the phone dropped its switch); it is the list's first row, scrolls
// with it and folds (the chevron or a click on its top: the bar stays, the parts under it go), kept
// per list on this device (Wim, 2026-12-16).
import { useEffect, useMemo } from 'react';
import { ArrowDown12Regular, ArrowUp12Regular, CalendarLtr12Regular, CalendarLtr16Regular, ChevronDown16Regular, ChevronUp16Regular, ReceiptMoney16Regular, Warning16Regular } from '@fluentui/react-icons';
import { useStore } from '../store/useStore.js';
import { FOLD_MEDIA, useDuration, useFolded, useLocale, useMedia, useT } from './ui.jsx';
import { StatsPeriodMenu, useStatsPeriod } from './TabTop.jsx';
import { invoicingUsed } from '../lib/timeTracking.js';
import { supplyLow } from '../lib/routines.js';
import { rangeDays } from '../lib/taskRange.js';
import { normalizeStatsPeriod, periodDays, periodDaysText, routineStats, statsDates, statsTasks, statsWindow, taskDoneSince, taskOverview, timeStats } from '../lib/stats.js';

/** One fallback object for store reads: a new `{}` per read loops React until the screen goes blank. */
const NO_CATS = {};

const GREY = '#8e8e93';
/** The summary's key among a list's folded groups (as the phone's STATS_FOLD_KEY). */
export const STATS_FOLD_KEY = 'summary';
/** The comparison's words: the period's own "yesterday / last week / last month", else "the period before". */
const PREV = { day: 'day', week: 'week', month: 'month', lastMonth: 'month' };

/**
 * The period the strip sums up, with its days ("Deze week ⌄ · 14–20 dec"; Alle has none). The period
 * is a menu of its own (Wim, 2026-12-16): it sets only what the summary counts, not the list.
 */
function PeriodLine({ tab }) {
  const locale = useLocale();
  const weekStart = useStore((s) => s.settings.weekStart);
  const { period } = useStatsPeriod(tab);
  const when = periodDaysText(periodDays(period, new Date(), weekStart), locale);
  return (
    // Its clicks open the menu, they don't fold the summary.
    <span className="stats-period" onClick={(e) => e.stopPropagation()}>
      <CalendarLtr12Regular aria-hidden="true" />
      <StatsPeriodMenu tab={tab} />
      {when && <span>{`· ${when}`}</span>}
    </span>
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

/**
 * One bar split per part, with the legend under it (gone while the summary is folded); a part's tap
 * filters the tab to it. `below(key)` adds a line under a part (Tijd: the project's weekly goal).
 */
function Parts({ parts, fmt, nameOf, colorOf, onPick, picked, folded = false, below = null }) {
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
      {!folded && (
        <ul className={`stats-legend${below ? ' with-below' : ''}`}>
          {parts.map((p) => {
            const can = p.key !== 'other' && onPick;
            const under = below && p.key !== 'other' ? below(p.key) : null;
            return (
              <li key={p.key}>
                <button type="button" className={`stats-part${picked === p.key ? ' on' : ''}`} disabled={!can} aria-pressed={can ? picked === p.key : undefined} onClick={() => can && onPick(p.key)}>
                  <span className="dot" style={{ background: color(p.key) }} aria-hidden="true" />
                  <span className="grow ellipsis">{p.key === 'other' ? t('stats.other') : nameOf(p.key)}</span>
                  <span className="stats-val">{fmt(p)}</span>
                </button>
                {under && <div className="stats-below">{under}</div>}
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}

/**
 * The one layout: period, big number + unit, detail line, bar + legend, bottom line. A click on its
 * top or the chevron folds it (`tab`'s list on this device): the bar stays, the legend and the bottom line go.
 */
function Strip({ tab, value, unit, detail, compare, foot, children }) {
  const t = useT();
  // Folds only in a phone-width window (useFolded); on the desktop it has room and stays open.
  const narrow = useMedia(FOLD_MEDIA);
  const folded = useFolded(tab, STATS_FOLD_KEY);
  const fold = () => useStore.getState().setFolded(tab, STATS_FOLD_KEY, !folded);
  return (
    <section className={`stats-strip${folded ? ' folded' : ''}${narrow ? '' : ' fixed'}`} aria-label={t('stats.label')}>
      {narrow && (
        <button type="button" className="icon-btn stats-fold" aria-expanded={!folded} aria-label={t(folded ? 'common.expand' : 'common.collapse')} title={t(folded ? 'common.expand' : 'common.collapse')} onClick={fold}>
          {folded ? <ChevronDown16Regular /> : <ChevronUp16Regular />}
        </button>
      )}
      {/* The top folds it too, as a group's heading; the chevron is the control for the keyboard. */}
      <div className="stats-head" onClick={narrow ? fold : undefined}>
        <PeriodLine tab={tab} />
        <div className="stats-big">
          <strong>{value}</strong>
          {unit && <span>{unit}</span>}
        </div>
        {detail && <span className="stats-cmp">{detail}</span>}
        {compare}
        {foot && !folded && <div className="stats-sides">{foot}</div>}
      </div>
      <div className="stats-body">{children(folded)}</div>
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

/**
 * Tijd's summary: only the projects with time in the period; a project's weekly goal sits on its
 * row ("3 u / 8 u" and `below`, Time.jsx's goal bar), not on its heading in the list (Wim, 2026-12-16).
 */
export function TimeStats({ entries, goals = null, below = null }) {
  const t = useT();
  const dur = useDuration();
  const projects = useStore((s) => s.settings.projects);
  const kind = useStore((s) => normalizeStatsPeriod(s.device.timeStatsPeriod).kind);
  const period = useMemo(() => ({ kind }), [kind]);
  const weekStart = useStore((s) => s.settings.weekStart);
  const hidden = useStore((s) => s.device.timeHidden);
  const now = useStore((s) => s.now);
  const s = useMemo(
    () => timeStats(entries.filter((e) => !hidden.includes(e.projectId)), projects, statsWindow(period, new Date(now), weekStart), new Date(now)),
    [entries, hidden, projects, period, weekStart, now],
  );
  // Nothing open and nothing done in the period: the list's empty state says it, not "0 open".
  if (!s.value && !s.done) return null;
  const byId = (id) => projects.find((p) => p.id === id);
  const ids = projects.map((p) => p.id);
  const shown = ids.filter((id) => !hidden.includes(id));
  return (
    <Strip
      tab="time"
      value={dur(s.value)}
      compare={<Compare value={Math.round(s.value)} prev={s.prev == null ? null : Math.round(s.prev)} kind={period.kind} fmt={dur} />}
      foot={
        invoicingUsed(projects) && s.value > 0 ? (
          <span className="stats-side">
            <ReceiptMoney16Regular aria-hidden="true" />
            {t('stats.invoiced', { a: dur(s.invoiced), b: dur(s.value - s.invoiced) })}
          </span>
        ) : null
      }
    >
      {(folded) => (
        <Parts
          folded={folded}
          parts={s.parts}
          fmt={(p) => (goals && goals[p.key] ? t('goal.of', { a: dur(p.value), b: dur(goals[p.key].goal) }) : dur(p.value))}
          below={below}
          nameOf={(k) => byId(k)?.name || t('slot.noProject')}
          colorOf={(k) => byId(k)?.color}
          picked={shown.length === 1 ? shown[0] : null}
          onPick={(k) => k && useStore.getState().setDevice({ timeHidden: pickOne(ids, hidden, k) })}
        />
      )}
    </Strip>
  );
}

/** Taken's summary: `listed` = Taken's tasks with every filter but its date filter, counted in the summary's period. */
export function TaskStats({ listed }) {
  const t = useT();
  const projects = useStore((s) => s.settings.projects);
  const listDates = useStore((s) => s.device.tasksDates);
  const statsPeriod = useStore((s) => s.device.tasksStatsPeriod);
  const dates = useMemo(() => statsDates(statsPeriod, listDates), [statsPeriod, listDates]);
  const weekStart = useStore((s) => s.settings.weekStart);
  const hidden = useStore((s) => s.device.tasksHidden);
  const hour = useStore((s) => Math.floor(s.now / 3600000));
  const done = useStore((s) => s.doneTasks.list);
  const tasks = useStore((s) => s.tasks);
  // Done tasks count only for a period with bounds; they are asked from its first day on.
  const bounded = dates.range === 'custom' ? !!(dates.from || dates.to) : !!rangeDays(dates.range, new Date(), weekStart) && dates.range !== 'overdue';
  const since = taskDoneSince(dates, new Date(hour * 3600000), weekStart).getTime();
  useEffect(() => {
    if (bounded) useStore.getState().loadDoneTasks(new Date(since));
  }, [bounded, since]);
  const s = useMemo(() => {
    const now = new Date(hour * 3600000);
    // What Taken itself has now wins: a task ticked off and back again here is open.
    const loaded = new Map(Object.values(tasks).flatMap((x) => x.list).map((x) => [x.key, x]));
    const finished = done.filter((x) => !(loaded.has(x.key) && !loaded.get(x.key).done) && !hidden.includes(x.projectId));
    return taskOverview(statsTasks(listed, dates, now, weekStart).filter((x) => !x.done), finished, projects, dates, now, weekStart);
  }, [done, tasks, hidden, listed, projects, dates, weekStart, hour]);
  // Nothing open and nothing done in the period: the list's empty state says it, not "0 open".
  if (!s.value && !s.done) return null;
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
      {(folded) => (
        <Parts
          folded={folded}
          parts={s.parts}
          fmt={(p) => String(p.value)}
          nameOf={(k) => byId(k)?.name || t('slot.noProject')}
          colorOf={(k) => byId(k)?.color}
          picked={shown.length === 1 ? shown[0] : null}
          onPick={(k) => k && useStore.getState().setDevice({ tasksHidden: pickOne(ids, hidden, k) })}
        />
      )}
    </Strip>
  );
}

export function RoutinesOverview({ routines }) {
  const t = useT();
  const logs = useStore((s) => s.routineLogs());
  const cats = useStore((s) => (s.settings.routines && s.settings.routines.cats) || NO_CATS);
  const kind = useStore((s) => normalizeStatsPeriod(s.device.routinesPeriod).kind);
  const period = useMemo(() => ({ kind }), [kind]);
  const filter = useStore((s) => s.device.routinesFilter);
  const weekStart = useStore((s) => s.settings.weekStart);
  const now = useStore((s) => s.now);
  const list = useStore((s) => s.routines.list);
  const s = useMemo(() => routineStats(routines, logs, statsWindow(period, new Date(now), weekStart), new Date(now), weekStart), [routines, logs, period, now, weekStart]);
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
      {(folded) => (
        <Parts
          folded={folded}
          parts={s.parts}
          fmt={(p) => t('stats.of', { a: p.done, b: p.total })}
          nameOf={(k) => k || t('routines.noCategory')}
          colorOf={(k) => (cats[k] && cats[k].color) || 'var(--accent)'}
          picked={shown.length === 1 ? shown[0] : null}
          onPick={pick}
        />
      )}
    </Strip>
  );
}
