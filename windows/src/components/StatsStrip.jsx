// The summary strip on top of Routines, Taken and Tijd (lib/stats.js; spec section 6, "Overzicht
// bovenaan"): one number for the period of the tab's filter, how it compares with the stretch
// before, and a breakdown per category or project. A tap on a part filters the tab to it; a second
// tap shows everything again. Off with Weergave › Overzicht bovenaan.
import { useEffect, useMemo } from 'react';
import { ArrowDown12Regular, ArrowUp12Regular, Clock16Regular, Filter12Regular, ReceiptMoney16Regular } from '@fluentui/react-icons';
import { useStore } from '../store/useStore.js';
import { useT } from './ui.jsx';
import { invoicingUsed } from '../lib/timeTracking.js';
import { doneSince, routineStats, statsWindow, taskPeriod, taskStats, timeStats } from '../lib/stats.js';

const GREY = '#8e8e93';

/** Hours as the summary shows them (the mockups): 14:30, 0:45. */
const hm = (minutes) => {
  const m = Math.max(0, Math.round(minutes));
  return `${Math.floor(m / 60)}:${String(m % 60).padStart(2, '0')}`;
};

/** The headline hours: 35 for whole hours, else 34:30. */
const hoursBig = (minutes) => (Math.round(minutes) % 60 ? hm(minutes) : String(Math.round(minutes) / 60));

function Compare({ value, prev, kind, fmt }) {
  const t = useT();
  if (prev == null || value == null) return null;
  const when = t(`stats.prev.${kind}`);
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
  if (!total) return null;
  return (
    <div className="stats-parts">
      <div className="stats-bar" aria-hidden="true">
        {parts.map((p) => (
          <span key={p.key} style={{ flex: p.value / total, background: p.key === 'other' ? GREY : colorOf(p.key) || GREY }} />
        ))}
      </div>
      <ul className="stats-legend">
        {parts.map((p) => {
          const name = p.key === 'other' ? t('stats.other') : nameOf(p.key);
          const can = p.key !== 'other' && onPick;
          return (
            <li key={p.key}>
              <button type="button" className={`stats-part${picked === p.key ? ' on' : ''}`} disabled={!can} aria-pressed={can ? picked === p.key : undefined} onClick={() => can && onPick(p.key)}>
                <span className="dot" style={{ background: p.key === 'other' ? GREY : colorOf(p.key) || GREY }} aria-hidden="true" />
                <span className="grow ellipsis">{name}</span>
                <span className="stats-val">{fmt(p.value)}</span>
              </button>
            </li>
          );
        })}
      </ul>
    </div>
  );
}

function Ring({ value, color, label, onPick, on }) {
  const r = 30;
  const c = 2 * Math.PI * r;
  return (
    <button type="button" className={`stats-ring${on ? ' on' : ''}`} onClick={onPick || undefined} disabled={!onPick} aria-pressed={onPick ? on : undefined} aria-label={`${label}: ${value}%`}>
      <svg width="72" height="72" viewBox="0 0 72 72" aria-hidden="true">
        <circle cx="36" cy="36" r={r} fill="none" stroke="var(--surface-3)" strokeWidth="6" />
        <circle cx="36" cy="36" r={r} fill="none" stroke={color} strokeWidth="6" strokeLinecap="round" strokeDasharray={`${(c * value) / 100} ${c}`} transform="rotate(-90 36 36)" />
        <text x="36" y="37" textAnchor="middle" dominantBaseline="middle" fontSize="15" fontWeight="600" fill="currentColor">
          {value}%
        </text>
      </svg>
      <span className="ellipsis">{label}</span>
    </button>
  );
}

function Strip({ label, period, value, small, unit, children, compare, side }) {
  return (
    <section className="stats-strip" aria-label={label}>
      <div className="stats-head">
        <span className="stats-period">
          <Filter12Regular aria-hidden="true" />
          {period}
        </span>
        <div className="stats-big">
          <strong>{value}</strong>
          {small && <small>{small}</small>}
          {unit && <span>{unit}</span>}
        </div>
        {compare}
        {side && <div className="stats-sides">{side}</div>}
      </div>
      <div className="stats-body">{children}</div>
    </section>
  );
}

const periodName = (t, period) => (period.kind === 'day' ? t('stats.today') : t(`period.${period.kind}`));

/** Only one project left shown: tapping it again shows them all. */
const pickOne = (ids, hidden, key) => {
  const others = ids.filter((id) => id !== key);
  const only = others.length && others.every((id) => hidden.includes(id)) && !hidden.includes(key);
  return only ? [] : others;
};

export function TimeStats({ entries }) {
  const t = useT();
  const on = useStore((s) => s.settings.showStats);
  const projects = useStore((s) => s.settings.projects);
  const period = useStore((s) => s.device.timePeriod);
  const weekStart = useStore((s) => s.settings.weekStart);
  const hidden = useStore((s) => s.device.timeHidden);
  const now = useStore((s) => s.now);
  const s = useMemo(() => timeStats(entries, projects, statsWindow(period, new Date(now), weekStart), new Date(now)), [entries, projects, period, weekStart, now]);
  if (!on || (!s.value && !s.prev)) return null;
  const byId = (id) => projects.find((p) => p.id === id);
  const ids = projects.map((p) => p.id);
  const shown = ids.filter((id) => !hidden.includes(id));
  const picked = shown.length === 1 ? shown[0] : null;
  return (
    <Strip
      label={t('stats.label')}
      period={periodName(t, period)}
      value={hoursBig(s.value)}
      unit={t('stats.hours')}
      compare={<Compare value={Math.round(s.value)} prev={s.prev == null ? null : Math.round(s.prev)} kind={period.kind} fmt={hm} />}
      side={
        invoicingUsed(projects) && s.value > 0 ? (
          <span className="stats-side">
            <ReceiptMoney16Regular aria-hidden="true" />
            {t('stats.invoiced', { a: hm(s.invoiced), b: hm(s.value - s.invoiced) })}
          </span>
        ) : null
      }
    >
      <Parts
        parts={s.parts}
        fmt={hm}
        nameOf={(k) => byId(k)?.name || t('slot.noProject')}
        colorOf={(k) => byId(k)?.color}
        picked={picked}
        onPick={(k) => k && useStore.getState().setDevice({ timeHidden: pickOne(ids, hidden, k) })}
      />
    </Strip>
  );
}

export function TaskStats() {
  const t = useT();
  const on = useStore((s) => s.settings.showStats);
  const projects = useStore((s) => s.settings.projects);
  const dates = useStore((s) => s.device.tasksDates);
  const weekStart = useStore((s) => s.settings.weekStart);
  const hidden = useStore((s) => s.device.tasksHidden);
  const now = useStore((s) => s.now);
  const done = useStore((s) => s.doneTasks.list);
  const tasks = useStore((s) => s.tasks);
  const period = useMemo(() => taskPeriod(dates), [dates]);
  const win = useMemo(() => statsWindow(period, new Date(now), weekStart), [period, now, weekStart]);
  const since = doneSince(win).getTime();
  useEffect(() => {
    if (on) useStore.getState().loadDoneTasks(new Date(since));
  }, [on, since]);
  const s = useMemo(() => {
    // What Taken itself has now wins: a task ticked off and back again here is open.
    const loaded = new Map(Object.values(tasks).flatMap((x) => x.list).map((x) => [x.key, x]));
    const list = done.map((x) => (loaded.has(x.key) && !loaded.get(x.key).done ? null : x)).filter(Boolean);
    const visible = list.filter((x) => !hidden.includes(x.projectId));
    return taskStats(visible, projects, win, new Date(now));
  }, [done, tasks, hidden, projects, win, now]);
  if (!on || (!s.value && !s.prev)) return null;
  const byId = (id) => projects.find((p) => p.id === id);
  const ids = projects.map((p) => p.id);
  const shown = ids.filter((id) => !hidden.includes(id));
  return (
    <Strip
      label={t('stats.label')}
      period={periodName(t, period)}
      value={s.value}
      unit={t('stats.finished')}
      compare={<Compare value={s.value} prev={s.prev} kind={period.kind} fmt={String} />}
      side={
        s.onTime + s.late > 0 ? (
          <span className="stats-side">
            <Clock16Regular aria-hidden="true" className={s.late > 0 ? 'stats-late' : undefined} />
            {t('stats.onTime', { n: s.onTime })}
            {s.late > 0 && (
              <>
                {' · '}
                <span className="stats-late">{t('stats.late', { n: s.late })}</span>
              </>
            )}
          </span>
        ) : null
      }
    >
      <Parts
        parts={s.parts}
        fmt={String}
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
  if (!on || s.value == null) return null;
  const all = [...new Set(list.map((r) => r.category || ''))];
  const shown = all.filter((c) => !filter.hidden.includes(c));
  const pick = (k) => useStore.getState().setDevice({ routinesFilter: { ...filter, hidden: pickOne(all, filter.hidden, k) } });
  return (
    <Strip label={t('stats.label')} period={periodName(t, period)} value={s.value} small="%" unit={t('stats.done')} compare={<Compare value={s.value} prev={s.prev} kind={period.kind} fmt={(n) => `${n}%`} />}>
      {s.parts.length > 1 || s.parts.some((p) => p.key) ? (
        <div className="stats-rings">
          {s.parts.map((p) => (
            <Ring
              key={p.key}
              value={p.value}
              color={p.key === 'other' ? GREY : (cats[p.key] && cats[p.key].color) || 'var(--accent)'}
              label={p.key === 'other' ? t('stats.other') : p.key || t('routines.noCategory')}
              on={shown.length === 1 && shown[0] === p.key}
              onPick={p.key === 'other' ? null : () => pick(p.key)}
            />
          ))}
        </div>
      ) : null}
    </Strip>
  );
}
