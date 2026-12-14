// Routines (docs/planner-spec.md, "Routines"): the Routines tab, the form of a routine (in "+" and
// in its own panel) and Instellingen › Routines. The rules are in lib/routines.js, the reads and
// writes in store/routinesSlice.js.
import { useEffect, useMemo, useState } from 'react';
import {
  Add16Regular,
  Add20Regular,
  AnimalPawPrint20Regular,
  ArrowRepeatAll20Regular,
  ArrowRepeatAll24Regular,
  ArrowSwap16Regular,
  Bed20Regular,
  Book20Regular,
  Broom20Regular,
  CalendarLtr20Regular,
  Checkmark16Regular,
  CheckmarkCircle20Filled,
  Delete16Regular,
  Delete20Regular,
  Dismiss16Regular,
  Drop20Regular,
  Dumbbell20Regular,
  ErrorCircle16Regular,
  Food20Regular,
  Heart20Regular,
  LeafThree20Regular,
  Money20Regular,
  MusicNote220Regular,
  NextFrame20Regular,
  People20Regular,
  Pill20Regular,
  PlantGrass20Regular,
  Recycle20Regular,
  Run20Regular,
  Save20Regular,
  Star20Regular,
  Stethoscope20Regular,
  VehicleCar20Regular,
  WeatherMoon20Regular,
} from '@fluentui/react-icons';
import { useStore } from '../store/useStore.js';
import { Field, IconButton, PanelActions, PanelForm, PlaceIcon, SidePanel, TimeInput, DateInput, TitleInput, fmtDate, useBusy, useLeaveGuard, useLocale, useT } from './ui.jsx';
import { Select } from './Select.jsx';
import { FormCard } from './FormParts.jsx';
import { DAY_NAMES, PERIODS, REPEATS, ROUTINE_ICONS, grid, missingProps, normalizeRoutine, overview, rate, streak } from '../lib/routines.js';
import { parseYMD, ymd } from '../lib/dates.js';

const ICON = {
  pill: Pill20Regular,
  drop: Drop20Regular,
  health: Stethoscope20Regular,
  fitness: Dumbbell20Regular,
  run: Run20Regular,
  food: Food20Regular,
  bed: Bed20Regular,
  moon: WeatherMoon20Regular,
  plant: PlantGrass20Regular,
  leaf: LeafThree20Regular,
  pets: AnimalPawPrint20Regular,
  broom: Broom20Regular,
  trash: Delete20Regular,
  recycle: Recycle20Regular,
  book: Book20Regular,
  money: Money20Regular,
  save: Save20Regular,
  car: VehicleCar20Regular,
  heart: Heart20Regular,
  star: Star20Regular,
  people: People20Regular,
  music: MusicNote220Regular,
  repeat: ArrowRepeatAll20Regular,
  event: CalendarLtr20Regular,
};

/** A routine's icon (the repeat arrows when it has none). */
export function RoutineIcon({ name, size = 20 }) {
  const Icon = ICON[name] || ArrowRepeatAll20Regular;
  return <Icon style={{ fontSize: size, width: size, height: size, flex: 'none' }} aria-hidden="true" />;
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
      {m.state === 'done' && <Checkmark16Regular aria-hidden="true" />}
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

/** A "X keer per dag/week/maand" routine: its progress ("1 van 3") and +1. */
function CountRow({ item }) {
  const t = useT();
  const { routine: r, progress: p } = item;
  const [busy, run] = useBusy();
  const full = p.done >= p.target;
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

function Section({ title, children }) {
  return (
    <section className="routine-section">
      <h3 className="section-title">{title}</h3>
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
  const ov = useMemo(() => overview(state.list, state.logs, new Date(now), weekStart), [state.list, state.logs, now, weekStart]);
  const none = !state.list.length;
  return (
    <div className="board-view">
      <div className="board-bar">
        <h2>{t('main.routines')}</h2>
      </div>
      <div className="board-body routines-body">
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
            {!none && (
              <div className="routines-cols">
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

/** The fields of a routine. [value]/[onChange] hold the whole routine; the name can come from outside ("+"). */
function RoutineFields({ value: r, onChange, name, onName }) {
  const t = useT();
  const days = useDayNames();
  const set = (patch) => onChange({ ...r, ...patch });
  const times = r.times;
  return (
    <>
      <TitleInput value={name} onChange={onName} label={t('routines.name')} placeholder={t('routines.name')} required autoFocus />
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
      <FormCard title={t('routines.remindTitle')}>
        <Switch label={t('routines.remind')} checked={r.remind} onChange={(v) => set({ remind: v })} />
        {r.repeat !== 'count' && <Switch label={t('routines.keep')} hint={t('routines.keepHint')} checked={r.keep} disabled={!r.remind} onChange={(v) => set({ keep: v })} />}
      </FormCard>
      <FormCard title={t('routines.icon')}>
        <div className="icon-grid" role="radiogroup" aria-label={t('routines.icon')}>
          {ROUTINE_ICONS.map((k) => (
            <button key={k} type="button" role="radio" aria-checked={r.icon === k} className={r.icon === k ? "icon-pick on" : "icon-pick"} title={t(`routines.iconName.${k}`)} aria-label={t(`routines.iconName.${k}`)} onClick={() => set({ icon: r.icon === k ? '' : k })}>
              <RoutineIcon name={k} />
            </button>
          ))}
        </div>
      </FormCard>
    </>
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

const valid = (r, name) => name.trim() && (r.repeat !== 'days' || r.days.length);

/** "+" on Routine: a new routine (needs the Notion databases first). */
export function NewRoutineForm({ title, onTitle, onDone, dirtyRef }) {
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
                {fmtDate(parseYMD(l.day), locale)}
                {l.time ? ` · ${l.time}` : ''}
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

/** A routine's own panel: what happened lately, its fields, and Pauzeren / Verwijderen. */
export function RoutinePanel({ id, onClose }) {
  const t = useT();
  const routine = useStore((s) => s.routines.list.find((x) => x.id === id));
  const [r, setR] = useState(routine || null);
  const [name, setName] = useState(routine ? routine.name : '');
  const [busy, run] = useBusy();
  const dirty = !!routine && (name !== routine.name || JSON.stringify(normalizeRoutine({ ...r, name })) !== JSON.stringify(routine));
  useLeaveGuard(() => dirty);
  if (!routine || !r) {
    return (
      <SidePanel title={t('main.routines')} onClose={onClose}>
        <p className="muted">{t('routines.gone')}</p>
      </SidePanel>
    );
  }
  const submit = (e) => {
    e.preventDefault();
    if (!valid(r, name)) return;
    run(async () => {
      const saved = await useStore.getState().saveRoutine({ ...r, name });
      if (saved) {
        useStore.getState().toast(t('routines.saved'));
        useStore.getState().clearLeaveGuard();
        onClose();
      }
    });
  };
  const remove = async () => {
    const ok = await useStore.getState().ask({ title: t('routines.deleteQ', { name: routine.name }), body: t('routines.deleteBody'), options: [{ value: true, label: t('common.delete'), danger: true }], cancel: true });
    if (!ok) return;
    if (await useStore.getState().deleteRoutine(routine)) {
      useStore.getState().clearLeaveGuard();
      onClose();
    }
  };
  return (
    <SidePanel title={routine.name} onClose={onClose}>
      <RoutineStats routine={routine} />
      <PanelForm id="routine-edit" onSubmit={submit}>
        <RoutineFields value={r} onChange={setR} name={name} onName={setName} />
        <PanelActions
          danger={
            <IconButton label={t('common.delete')} className="icon-btn danger" disabled={busy} onClick={remove}>
              <Delete20Regular />
            </IconButton>
          }
        >
          <button type="submit" form="routine-edit" className="btn primary" disabled={busy || !dirty || !valid(r, name)} aria-busy={busy || undefined}>
            {t('common.save')}
          </button>
          <button type="button" className="btn" disabled={busy} onClick={() => run(async () => (await useStore.getState().setRoutinePaused(routine, !routine.paused)) && setR((x) => ({ ...x, paused: !routine.paused })))}>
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
  const pick = async (kind, db) => {
    setPicker(null);
    const { notionSchema, toast, setRoutinesDb } = useStore.getState();
    try {
      const schema = await notionSchema(db.id, db.acct);
      const missing = missingProps(kind, schema);
      if (missing.length) {
        toast(t('routines.missing', { name: db.title, props: missing.join(', ') }), 'error');
        return;
      }
      setRoutinesDb(kind, db);
    } catch (e) {
      toast(t('toast.saveFailed', { error: e.message || String(e) }), 'error');
    }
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
  return (
    <div className="stack">
      {row('routines', conf && conf.db ? conf.dbTitle : '', t('routines.dbLabel'))}
      {row('log', conf && conf.log ? conf.logTitle : '', t('routines.logLabel'))}
      <div className="row" style={{ gap: 8, flexWrap: 'wrap' }}>
        <button type="button" className="btn small" disabled={busy} aria-busy={busy || undefined} onClick={() => setPicker('page')}>
          <Add16Regular />
          {t('routines.create')}
        </button>
        {conf && (conf.db || conf.log) && (
          <button type="button" className="btn small" onClick={() => useStore.getState().updateSettings((s) => ({ ...s, routines: null }))}>
            {t('account.disconnect')}
          </button>
        )}
      </div>
      <p className="muted small" style={{ margin: 0 }}>
        {t('routines.storageHint')}
      </p>
      {picker === 'routines' && <NotionPicker title={t('routines.chooseDb')} onClose={() => setPicker(null)} onPick={(db) => pick('routines', db)} />}
      {picker === 'log' && <NotionPicker title={t('routines.chooseLog')} onClose={() => setPicker(null)} onPick={(db) => pick('log', db)} />}
      {picker === 'page' && (
        <PagePicker
          onClose={() => setPicker(null)}
          onPick={(p) => {
            setPicker(null);
            run(async () => {
              if (await useStore.getState().createRoutineDbs(p.acct, p.id)) useStore.getState().toast(t('routines.createdDbs'));
            });
          }}
        />
      )}
    </div>
  );
}
