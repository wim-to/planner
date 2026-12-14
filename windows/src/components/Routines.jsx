// Routines (docs/planner-spec.md, "Routines"): the Routines tab, the form of a routine (in "+" and
// in its own panel) and Instellingen › Routines. The rules are in lib/routines.js, the reads and
// writes in store/routinesSlice.js.
import { RoutinesOverview } from './StatsStrip.jsx';
import { useEffect, useMemo, useState } from 'react';
import {
  Add16Regular,
  CalendarCancel16Regular,
  Add20Regular,
  ArrowSwap16Regular,
  ArrowRepeatAll20Regular,
  ArrowRepeatAll24Regular,
  Checkmark16Regular,
  CheckmarkCircle20Filled,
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
import { Field, IconButton, Segmented, PanelActions, PanelForm, PlaceIcon, SidePanel, TimeInput, DateInput, TitleInput, fmtDate, useBusy, useFocusPlan, useLeaveGuard, useLocale, useT } from './ui.jsx';
import { Select } from './Select.jsx';
import { FormCard } from './FormParts.jsx';
import { HealthFields, LogSource } from './HealthFields.jsx';
import { IconPicker, SetIcon, useUsedIcons } from './IconPicker.jsx';
import { vocabFor } from '../lib/routineNames.js';
import { resolveLang } from '../lib/language.js';
import { COUNT_REMIND_AT, DAY_NAMES, PERIODS, REPEATS, categorySections, daysLeft, formatStock, restocked, supplyLow, filterRoutines, grid, missingProps, normalizeRoutine, normalizeRoutinesFilter, overview, plannedAhead, rate, routineCategories, routinesFilterOn, streak } from '../lib/routines.js';
import { addDays, parseYMD, ymd } from '../lib/dates.js';
import { periodRange } from '../lib/timePeriod.js';
import { normalizeRoutinesPeriod } from '../lib/stats.js';

/** A routine's own Notion page. */
const notionUrl = (id) => `https://www.notion.so/${String(id).replace(/-/g, '')}`;

/** A routine's icon (the repeat arrows when it has none). */
export function RoutineIcon({ name, size = 20 }) {
  return <SetIcon name={name} size={size} fallback={ArrowRepeatAll20Regular} />;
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

/** A routine with fixed moments in "Vandaag": its moments, and Gedaan / Overslaan for the next one. */
function TodayRow({ item }) {
  const t = useT();
  const { routine: r, states } = item;
  const [busy, run] = useBusy();
  const next = states.find((s) => s.state === 'open' || s.state === 'planned') || states.find((s) => s.state === 'missed');
  const allDone = states.every((s) => s.state === 'done' || s.state === 'skipped');
  return (
    <div className={`routine-row${allDone ? ' is-done' : ''}`}>
      <button type="button" className="routine-open" onClick={() => openRoutine(r)}>
        <span className="routine-icon">
          <RoutineIcon name={r.icon} />
        </span>
        <span className="routine-text">
          <span className="routine-name ellipsis">{r.name}</span>
          <span className="routine-moments">
            {states.map((m, i) => (
              <Moment key={i} m={m} />
            ))}
          </span>
          <LowSupply routine={r} />
        </span>
      </button>
      {next ? (
        <span className="routine-acts">
          <IconButton label={t('routines.skip')} disabled={busy} onClick={() => run(() => useStore.getState().skipRoutine(r))}>
            <NextFrame20Regular />
          </IconButton>
          <button type="button" className="btn small" disabled={busy} aria-busy={busy || undefined} onClick={() => run(() => useStore.getState().tickRoutine(r))}>
            <Checkmark16Regular />
            {t('routines.done')}
          </button>
        </span>
      ) : (
        <span className="routine-acts routine-all-done" title={t('routines.allDone')}>
          <CheckmarkCircle20Filled aria-hidden="true" />
          <span className="sr-only">{t('routines.allDone')}</span>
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

/** A "X keer per dag/week/maand" routine: its progress ("1 van 3") and +1. */
function CountRow({ item }) {
  const t = useT();
  const { routine: r, progress: p } = item;
  const [busy, run] = useBusy();
  const full = p.done >= p.target;
  const logs = useStore((s) => s.routines.logs);
  const key = r.id.replace(/-/g, '');
  // What Health Connect counted last in this period ("♥ Hardlopen, 32 min").
  const auto = logs.find((l) => l.routine === key && l.hc?.length && l.label && l.day >= p.from && l.day <= p.to);
  return (
    <div className={`routine-row${full ? ' is-done' : ''}`}>
      <button type="button" className="routine-open" onClick={() => openRoutine(r)}>
        <span className="routine-icon">
          <RoutineIcon name={r.icon} />
        </span>
        <span className="routine-text">
          <span className="routine-name ellipsis">{r.name}</span>
          <span className="routine-progress">
            <span className="routine-bar" aria-hidden="true">
              <span style={{ width: `${Math.min(100, Math.round((p.done / p.target) * 100))}%` }} />
            </span>
            <span className="muted small">{t('routines.progress', { done: p.done, target: p.target })}</span>
          </span>
          {auto && (
            <span className="log-source ellipsis">
              <Heart16Filled className="hc-heart" aria-label={t('routines.hc.fromHc')} />
              {auto.label}
            </span>
          )}
          <LowSupply routine={r} />
        </span>
      </button>
      <span className="routine-acts">
        {full && <CheckmarkCircle20Filled className="routine-all-done" aria-hidden="true" />}
        <button type="button" className="btn small" disabled={busy} aria-busy={busy || undefined} aria-label={t('routines.plusOneLabel', { name: r.name })} onClick={() => run(() => useStore.getState().tickRoutine(r))}>
          <Add16Regular />1
        </button>
      </span>
    </div>
  );
}

function PausedRow({ routine: r }) {
  const t = useT();
  const text = useRepeatText();
  return (
    <div className="routine-row is-paused">
      <button type="button" className="routine-open" onClick={() => openRoutine(r)}>
        <span className="routine-icon">
          <RoutineIcon name={r.icon} />
        </span>
        <span className="routine-text">
          <span className="routine-name ellipsis">{r.name}</span>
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

/** A column of the Routines tab, as Taken's deadline columns (Wim, 2026-12-14). */
function Section({ title, children }) {
  return (
    <section className="bucket routine-section" aria-label={title}>
      <h3>{title}</h3>
      <div className="routine-list">{children}</div>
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
  const shown = useMemo(() => filterRoutines(state.list, filter), [state.list, filter]);
  const ov = useMemo(() => overview(shown, state.logs, new Date(now), weekStart), [shown, state.logs, now, weekStart]);
  const none = !state.list.length;
  const filteredOut = !none && !shown.length;
  const row = ({ kind, item }) =>
    kind === 'today' ? <TodayRow key={item.routine.id} item={item} /> : kind === 'count' ? <CountRow key={item.routine.id} item={item} /> : <PausedRow key={item.id} routine={item} />;
  return (
    <div className="board-view">
      <div className="board-bar">
        <h2>{t('main.routines')}</h2>
        <span className="grow bar-gap" />
        {ready && <RoutineActions />}
      </div>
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
            {filteredOut && (
              <div className="empty">
                <p>{t('routines.filtered')}</p>
                <button type="button" className="btn" onClick={() => useStore.getState().setDevice({ routinesFilter: normalizeRoutinesFilter(null) })}>
                  {t('filter.clear')}
                </button>
              </div>
            )}
            {!none && !filteredOut && <RoutinesOverview routines={shown} />}
            {!none && !filteredOut && group === 'category' && (
              <div className="cols">
                {categorySections(ov).map((sec) => (
                  <Section key={sec.category ?? '\u0000paused'} title={sec.category === null ? t('routines.paused') : sec.category || t('routines.noCategory')}>
                    {sec.items.map(row)}
                  </Section>
                ))}
              </div>
            )}
            {!none && !filteredOut && group !== 'category' && (
              <div className="cols">
                <Section title={t('routines.today')}>
                  {ov.today.length ? ov.today.map((x) => <TodayRow key={x.routine.id} item={x} />) : <p className="muted small routine-empty">{t('routines.noneToday')}</p>}
                </Section>
                {ov.day.length > 0 && <Section title={t('routines.perDay')}>{ov.day.map((x) => <CountRow key={x.routine.id} item={x} />)}</Section>}
                {ov.week.length > 0 && <Section title={t('routines.thisWeek')}>{ov.week.map((x) => <CountRow key={x.routine.id} item={x} />)}</Section>}
                {ov.month.length > 0 && <Section title={t('routines.thisMonth')}>{ov.month.map((x) => <CountRow key={x.routine.id} item={x} />)}</Section>}
                {ov.paused.length > 0 && <Section title={t('routines.paused')}>{ov.paused.map((r) => <PausedRow key={r.id} routine={r} />)}</Section>}
              </div>
            )}
          </>
        )}
      </div>
    </div>
  );
}

/** The Routines filter button, at the end of the Routines bar and beside the calendar (as Taken's). */
export function RoutineActions() {
  const t = useT();
  const on = useStore((s) => routinesFilterOn(s.device.routinesFilter));
  const title = t('filter.routines');
  return (
    <IconButton label={on ? t('filter.activeLabel', { title }) : title} className={`icon-btn${on ? ' has-dot' : ''}`} onClick={() => useStore.getState().openPanel({ type: 'routinesFilter' })}>
      {on ? <Filter20Filled /> : <Filter20Regular />}
    </IconButton>
  );
}

/**
 * The Routines filter (docs/planner-spec.md, "Routines", "Filter"), kept on this device: Groeperen,
 * Gepauzeerd tonen and a checkbox per category. Wissen puts the filters back; the grouping stays.
 */
/**
 * The period of the summary on top (Deze week, Deze maand, or two days of its own), as Tijd's period
 * in its filter. A view choice like the grouping, kept on this device (device.routinesPeriod).
 */
function RoutinesPeriod() {
  const t = useT();
  const period = useStore((s) => s.device.routinesPeriod);
  const weekStart = useStore((s) => s.settings.weekStart);
  const setDevice = useStore((s) => s.setDevice);
  const shown =
    period.kind === 'custom'
      ? period
      : (() => {
          const r = periodRange(period, new Date(), weekStart);
          return { from: ymd(r.from), to: ymd(addDays(r.to, -1)) };
        })();
  const setDay = (key, value) => value && setDevice({ routinesPeriod: normalizeRoutinesPeriod({ kind: 'custom', ...shown, [key]: value }) });
  return (
    <>
      <div className="field">
        <span>{t('period.label')}</span>
        <div>
          <Segmented label={t('period.label')} value={period.kind} options={['week', 'month'].map((k) => [k, t(`period.${k}`)])} onChange={(kind) => setDevice({ routinesPeriod: { kind } })} />
        </div>
      </div>
      <fieldset className="stack" style={{ border: 0, padding: 0, margin: 0 }}>
        <legend className="section-title">{t('period.custom')}</legend>
        <span className="row" style={{ gap: 4 }}>
          <DateInput aria-label={t('period.from')} value={shown.from} max={shown.to} onChange={(v) => setDay('from', v)} style={{ width: 'auto' }} />
          <span aria-hidden="true">–</span>
          <DateInput aria-label={t('period.to')} value={shown.to} min={shown.from} onChange={(v) => setDay('to', v)} style={{ width: 'auto' }} />
        </span>
      </fieldset>
    </>
  );
}

export function RoutinesFilterPanel({ onClose }) {
  const t = useT();
  const list = useStore((s) => s.routines.list);
  const filter = useStore((s) => s.device.routinesFilter);
  const group = useStore((s) => s.device.routinesGroup);
  const setDevice = useStore((s) => s.setDevice);
  const cats = routineCategories(list);
  const withNone = list.some((r) => !r.category);
  const toggle = (cat, show) => setDevice({ routinesFilter: { ...filter, hidden: show ? filter.hidden.filter((x) => x !== cat) : [...filter.hidden, cat] } });
  return (
    <SidePanel title={t('filter.routines')} onClose={onClose}>
      <div className="field">
        <span>{t('filter.group')}</span>
        <div>
          <Segmented
            label={t('filter.group')}
            value={group}
            onChange={(v) => setDevice({ routinesGroup: v })}
            options={[
              ['period', t('filter.groupPeriod')],
              ['category', t('filter.groupCategory')],
            ]}
          />
        </div>
      </div>
      <RoutinesPeriod />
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
      <PanelActions>
        <button type="button" className="btn primary" onClick={onClose}>
          {t('common.done')}
        </button>
        <button type="button" className="btn" disabled={!routinesFilterOn(filter)} onClick={() => setDevice({ routinesFilter: normalizeRoutinesFilter(null) })}>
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
  const cats = routineCategories(list);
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
  return (
    <>
      <TitleInput value={name} onChange={onName} label={t('routines.name')} placeholder={t('routines.name')} required autoFocus />
      <CategoryField value={r.category || ''} onChange={(category) => set({ category })} />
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
              <Select value={r.period} onChange={(v) => set({ period: v })} options={PERIODS.map((k) => [k, t(`routines.period.${k}`)])} />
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
        <IconPicker value={r.icon} onChange={(icon) => set({ icon })} used={used} label={t('routines.icon')} clearable />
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
              <Select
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
  const logs = useStore((s) => s.routines.logs);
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

/**
 * A routine's Planning card, as a task's: with `moment` (opened from the calendar) that moment, its
 * state and Gedaan / Overslaan / Uit de kalender, and the day and time to move it to; without one the
 * moments planned from today (each with Uit de kalender) and a day and time to plan a new one. The
 * day and time are saved with the panel's Opslaan.
 */
function RoutinePlanCard({ routine, moment, plan, onPlan, onDone }) {
  const t = useT();
  const locale = useLocale();
  const logs = useStore((s) => s.routines.logs);
  const now = useStore((s) => s.now);
  const [busy, run] = useBusy();
  const ahead = useMemo(() => (moment ? [] : plannedAhead(routine, logs, new Date(now))), [moment, routine, logs, now]);
  const s = useStore.getState;
  const when = (m) => `${fmtDate(parseYMD(m.day), locale)} · ${m.time || t('routines.planAllDay')}`;
  const isDone = !!moment && (moment.state === 'done' || moment.state === 'skipped');
  const act = (fn) => run(async () => (await fn()) && onDone());
  return (
    <FormCard title={t('task.planning')}>
      {moment && (
        <>
          <p className="routine-plan-state">
            <span className="grow">{when(moment)}</span>
            <span className={`routine-state is-${moment.state}`}>{t(`routines.state.${moment.state}`)}</span>
          </p>
          <div className="row">
            {!isDone && (
              <button type="button" className="btn small" disabled={busy} onClick={() => act(() => s().tickMoment(moment, 'done'))}>
                <Checkmark16Regular />
                {t('routines.done')}
              </button>
            )}
            {!isDone && !(routine.repeat === 'count' && routine.period === 'day') && (
              <button type="button" className="btn small" disabled={busy} onClick={() => act(() => s().tickMoment(moment, 'skipped'))}>
                <Dismiss16Regular />
                {t('routines.skip')}
              </button>
            )}
            {moment.log && moment.log.state === 'planned' && (
              <button type="button" className="btn small" disabled={busy} onClick={() => act(() => s().unplanRoutine(moment))}>
                <CalendarCancel16Regular />
                {t('routines.unplan')}
              </button>
            )}
          </div>
        </>
      )}
      {ahead.length > 0 && (
        <ul className="routine-ahead" aria-label={t('routines.plannedList')}>
          {ahead.map((m) => (
            <li key={m.id}>
              <span className="grow">{when(m)}</span>
              <IconButton label={t('routines.unplanAt', { when: when(m) })} disabled={busy} onClick={() => run(() => s().unplanRoutine(m))}>
                <Dismiss16Regular />
              </IconButton>
            </li>
          ))}
        </ul>
      )}
      <div className="grid2">
        <Field label={t('routines.planDay')}>
          <DateInput value={plan.day} onChange={(v) => onPlan({ ...plan, day: v || '' })} />
        </Field>
        {!plan.allDay && (
          <Field label={t('routines.time')}>
            <TimeInput value={plan.time} onChange={(v) => onPlan({ ...plan, time: v })} />
          </Field>
        )}
      </div>
      <Switch label={t('routines.planAllDay')} checked={plan.allDay} onChange={(v) => onPlan({ ...plan, allDay: v })} />
    </FormCard>
  );
}

/** Where a routine's Planning card starts: the moment's day and time, or no day and its first time. */
function planStart(routine, moment) {
  const first = (routine && routine.times && routine.times[0]) || '09:00';
  if (moment) return { day: moment.day, time: moment.time || first, allDay: !moment.time };
  return { day: '', time: first, allDay: false };
}

/**
 * A routine's own panel (a click on it anywhere opens it, as a task's): its Planning card, what
 * happened lately and Pauzeren; Bewerken opens its fields on a page of their own, with Verwijderen. `moment`: opened from that moment in the
 * calendar; `plan`: opened with the calendar button, the Planning card in view.
 */
export function RoutinePanel({ id, moment = null, plan: focusPlan = false, onClose }) {
  const t = useT();
  const routine = useStore((s) => s.routines.list.find((x) => x.id === id));
  const [r, setR] = useState(routine || null);
  const [name, setName] = useState(routine ? routine.name : '');
  // The fields are on a page of their own, behind Bewerken (Wim, 2026-12-14).
  const [editing, setEditing] = useState(false);
  const [start] = useState(() => planStart(routine, moment));
  const [plan, setPlan] = useState(start);
  const [busy, run] = useBusy();
  const planRef = useFocusPlan(focusPlan);
  const fieldsDirty = editing && !!routine && (name !== routine.name || JSON.stringify(normalizeRoutine({ ...r, name })) !== JSON.stringify(routine));
  const planDirty = !!plan.day && (plan.day !== start.day || plan.allDay !== start.allDay || (!plan.allDay && plan.time !== start.time));
  const planOk = !plan.day || plan.allDay || !!plan.time;
  useLeaveGuard(() => fieldsDirty || planDirty);
  if (!routine || !r) {
    return (
      <SidePanel title={t('main.routines')} onClose={onClose}>
        <p className="muted">{t('routines.gone')}</p>
      </SidePanel>
    );
  }
  const done = () => {
    useStore.getState().clearLeaveGuard();
    onClose();
  };
  const edit = () => {
    setR(routine);
    setName(routine.name);
    setEditing(true);
  };
  const back = () => (fieldsDirty ? useStore.getState().leavePanel(() => setEditing(false)) : setEditing(false));
  const savePlan = (e) => {
    e.preventDefault();
    if (!planDirty || !planOk) return;
    run(async () => {
      if (await useStore.getState().dropRoutine({ routine, moment }, parseYMD(plan.day), plan.allDay ? null : plan.time)) done();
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
  if (editing) {
    return (
      <SidePanel title={t('routines.editTitle')} onClose={onClose} onBack={back} backLabel={routine.name}>
        <PanelForm id="routine-edit" onSubmit={saveFields}>
          <RoutineFields value={r} onChange={setR} name={name} onName={setName} />
          <PanelActions
            danger={
              <IconButton label={t('common.delete')} className="icon-btn danger" disabled={busy} onClick={remove}>
                <Delete20Regular />
              </IconButton>
            }
          >
            <button type="submit" form="routine-edit" className="btn primary" disabled={busy || !fieldsDirty || !valid(r, name)} aria-busy={busy || undefined}>
              {t('common.save')}
            </button>
            <button type="button" className="btn" disabled={busy} onClick={back}>
              {t('common.cancel')}
            </button>
          </PanelActions>
        </PanelForm>
      </SidePanel>
    );
  }
  return (
    <SidePanel title={routine.name} onClose={onClose}>
      <PanelForm id="routine-plan" onSubmit={savePlan}>
        {!routine.paused && (
          <div ref={planRef}>
            <RoutinePlanCard routine={routine} moment={moment} plan={plan} onPlan={setPlan} onDone={done} />
          </div>
        )}
        <SupplyCard routine={routine} />
        <RoutineStats routine={routine} />
        <PanelActions
          more={
            // Openen in Notion, as on a task (Wim, 2026-12-14).
            <IconButton label={t('task.openNotion')} onClick={() => useStore.getState().platform.openExternal(notionUrl(routine.id))}>
              <Open16Regular />
            </IconButton>
          }
        >
          <button type="submit" form="routine-plan" className="btn primary" disabled={busy || !planDirty || !planOk} aria-busy={busy || undefined}>
            {t('common.save')}
          </button>
          <button type="button" className="btn" disabled={busy} onClick={edit}>
            <Edit16Regular />
            {t('routines.edit')}
          </button>
          <button type="button" className="btn" disabled={busy} onClick={() => run(() => useStore.getState().setRoutinePaused(routine, !routine.paused))}>
            {t(routine.paused ? 'routines.resume' : 'routines.pause')}
          </button>
        </PanelActions>
      </PanelForm>
    </SidePanel>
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
  const notion = useStore((s) => s.accounts.notion.connected);
  const [picker, setPicker] = useState(null);
  const [busy, run] = useBusy();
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
    </div>
  );
}
