// The summary strip on top of Taken, Routines and Tijd (lib/stats.js; spec section 6, "Overzicht
// bovenaan"). One design for all three (Wim, 2026-12-14): its period with the days, one big number,
// a line of detail, one bar with its legend per project or category, and a line at the bottom. It
// counts with a filter of its own, not the list's (Wim, 2026-12-17): the button on the card opens it
// (StatsFilterPanel, lib/statsFilter.js), with the period in it. The card only shows: its parts
// filter nothing. Always on; it is the list's first row, scrolls with it and folds (the chevron or a
// click on its top: the bar stays, the parts under it go), kept per list on this device (Wim, 2026-12-16).
import { useEffect, useMemo } from 'react';
import { ArrowDown12Regular, ArrowUp12Regular, CalendarLtr12Regular, CalendarLtr16Regular, ChevronDown16Regular, ChevronUp16Regular, Options20Regular, ReceiptMoney16Regular, Warning16Regular } from '@fluentui/react-icons';
import { STATS_PERIOD_FIELD, useStore } from '../store/useStore.js';
import { FOLD_MEDIA, IconButton, useDuration, useFolded, useLocale, useMedia, useT } from './ui.jsx';
import { numbersUnknown } from '../lib/emptyStates.js';
import { periodLabel, useStatsPeriod } from './TabTop.jsx';
import { STATS_FILTER_FIELD, statsEntryList, statsFilterOn, statsRoutineList, statsTaskList } from '../lib/statsFilter.js';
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
const PREV = { day: 'day', week: 'week', month: 'month' };

/** The period the strip sums up, as text, with its days ("Deze week · 14–20 dec"; Alle has none). */
function PeriodLine({ tab }) {
  const t = useT();
  const locale = useLocale();
  const weekStart = useStore((s) => s.settings.weekStart);
  const { period } = useStatsPeriod(tab);
  const when = periodDaysText(periodDays(period, new Date(), weekStart), locale);
  return (
    <span className="stats-period">
      <CalendarLtr12Regular aria-hidden="true" />
      {/* The dot stays with the name, so the days start clean when they go to a second line. */}
      <span>{periodLabel(t, period.kind)}{when && ' ·'}</span>
      {when && <span>{when}</span>}
    </span>
  );
}

/** The summary's filter button, at the card's top end. No dot when its filter is changed (Wim, 2026-12-18): the period line already says it. */
function StatsFilterButton({ tab }) {
  const t = useT();
  const on = useStore((s) => statsFilterOn(s.device[STATS_FILTER_FIELD[tab]], s.device[STATS_PERIOD_FIELD[tab]]));
  const title = t('stats.filter');
  return (
    <IconButton
      label={on ? t('filter.activeLabel', { title }) : title}
      className="icon-btn stats-filter"
      onClick={(e) => {
        e.stopPropagation();
        useStore.getState().openPanel({ type: 'statsFilter', tab });
      }}
    >
      <Options20Regular />
    </IconButton>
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
 * One bar split per part, with the legend under it (gone while the summary is folded). Only shows:
 * a part filters nothing (Wim, 2026-12-17). `below(key)` adds a line under a part (Tijd: the project's weekly goal).
 */
function Parts({ parts, fmt, nameOf, colorOf, folded = false, below = null }) {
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
            const under = below && p.key !== 'other' ? below(p.key) : null;
            return (
              <li key={p.key}>
                <div className="stats-part">
                  <span className="dot" style={{ background: color(p.key) }} aria-hidden="true" />
                  <span className="grow ellipsis">{p.key === 'other' ? t('stats.other') : nameOf(p.key)}</span>
                  <span className="stats-val">{fmt(p)}</span>
                </div>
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
      <span className="stats-tools">
        <StatsFilterButton tab={tab} />
        {narrow && (
          <button type="button" className="icon-btn" aria-expanded={!folded} aria-label={t(folded ? 'common.expand' : 'common.collapse')} title={t(folded ? 'common.expand' : 'common.collapse')} onClick={fold}>
          {folded ? <ChevronDown16Regular /> : <ChevronUp16Regular />}
        </button>
        )}
      </span>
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

/**
 * Tijd's summary: `entries` = every loaded entry, counted with the summary's own filter (projects and
 * properties, invoiced or not); `facetsOf` gives an entry's properties. A project's weekly goal sits
 * on its row ("3 u / 8 u" and `below`, Time.jsx's goal bar), not on its heading in the list (Wim, 2026-12-16).
 */
export function TimeStats({ entries, facetsOf, goals = null, below = null }) {
  const t = useT();
  const dur = useDuration();
  const projects = useStore((s) => s.settings.projects);
  const kind = useStore((s) => normalizeStatsPeriod(s.device.timeStatsPeriod).kind);
  const period = useMemo(() => ({ kind }), [kind]);
  const weekStart = useStore((s) => s.settings.weekStart);
  const own = useStore((s) => s.device.timeStats);
  const now = useStore((s) => s.now);
  const s = useMemo(
    () => timeStats(statsEntryList(entries, own, facetsOf), projects, statsWindow(period, new Date(now), weekStart), new Date(now)),
    [entries, own, facetsOf, projects, period, weekStart, now],
  );
  const byId = (id) => projects.find((p) => p.id === id);
  const unknown = useStore((st) => numbersUnknown({ count: entries.length, loading: st.timeBoard.loading, failed: Object.keys(st.timeBoard.errors).length > 0 }));
  return (
    <Strip
      tab="time"
      value={unknown ? '–' : dur(s.value)}
      compare={unknown ? null : <Compare value={Math.round(s.value)} prev={s.prev == null ? null : Math.round(s.prev)} kind={period.kind} fmt={dur} />}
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
        />
      )}
    </Strip>
  );
}

/** Taken's summary: `tasks` = every loaded task, counted with the summary's own filter and period. */
export function TaskStats({ tasks: all }) {
  const t = useT();
  const projects = useStore((s) => s.settings.projects);
  const own = useStore((s) => s.device.tasksStats);
  const statsPeriod = useStore((s) => s.device.tasksStatsPeriod);
  const field = own && own.field === 'planning' ? 'planning' : 'deadline';
  const dates = useMemo(() => statsDates(statsPeriod, { field }), [statsPeriod, field]);
  const weekStart = useStore((s) => s.settings.weekStart);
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
    const hidden = (own && own.hidden) || [];
    // What Taken itself has now wins: a task ticked off and back again here is open.
    const loaded = new Map(Object.values(tasks).flatMap((x) => x.list).map((x) => [x.key, x]));
    const finished = done.filter((x) => !(loaded.has(x.key) && !loaded.get(x.key).done) && !hidden.includes(x.projectId));
    return taskOverview(statsTasks(statsTaskList(all, own), dates, now, weekStart).filter((x) => !x.done), finished, projects, dates, now, weekStart);
  }, [done, tasks, own, all, projects, dates, weekStart, hour]);
  const byId = (id) => projects.find((p) => p.id === id);
  const google = useStore((st) => st.accounts.google.connected && !st.loadParts.tasks);
  const sources = Object.values(tasks);
  const unknown = numbersUnknown({ count: all.length, loading: sources.some((x) => x.loading) || (google && !sources.length), failed: sources.some((x) => x.error) });
  return (
    <Strip
      tab="tasks"
      value={unknown ? '–' : s.value}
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
        <Parts folded={folded} parts={s.parts} fmt={(p) => String(p.value)} nameOf={(k) => byId(k)?.name || t('slot.noProject')} colorOf={(k) => byId(k)?.color} />
      )}
    </Strip>
  );
}

/** Routines' summary: `routines` = every routine, counted with the summary's own categories and period. */
export function RoutinesOverview({ routines: all }) {
  const t = useT();
  const logs = useStore((s) => s.routineLogs());
  const cats = useStore((s) => (s.settings.routines && s.settings.routines.cats) || NO_CATS);
  const kind = useStore((s) => normalizeStatsPeriod(s.device.routinesPeriod).kind);
  const period = useMemo(() => ({ kind }), [kind]);
  const own = useStore((s) => s.device.routinesStats);
  const weekStart = useStore((s) => s.settings.weekStart);
  const now = useStore((s) => s.now);
  const routines = useMemo(() => statsRoutineList(all, own), [all, own]);
  const s = useMemo(() => routineStats(routines, logs, statsWindow(period, new Date(now), weekStart), new Date(now), weekStart), [routines, logs, period, now, weekStart]);
  const { missed } = s;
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
        />
      )}
    </Strip>
  );
}
