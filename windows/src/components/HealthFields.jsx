// "Automatisch afvinken" in a routine's form (docs/planner-spec.md, "Routines"): a link to what
// Health Connect logged. Set here or on the phone; only the Android app reads Health Connect and
// ticks off. The rules are in lib/health.js (twin of the Android app's HealthLinks.kt).
import { useMemo, useState } from 'react';
import { Add16Regular, Dismiss12Regular, Heart16Filled, Search16Regular } from '@fluentui/react-icons';
import { Dialog, Field, IconButton, useLocale, useT } from './ui.jsx';
import { Select } from './Select.jsx';
import { FormCard } from './FormParts.jsx';
import { Switch } from './Routines.jsx';
import { keepEnter } from '../lib/uiHelpers.js';
import { EXERCISE_GROUPS, EXERCISE_MINUTES, EXERCISE_TYPES, HC_KINDS, MINDFUL_MINUTES, SLEEP_MINUTES, STEP_GOALS, WATER_ML, defaultLink, normalizeLink } from '../lib/health.js';

function useNames() {
  const t = useT();
  const locale = useLocale();
  const nf = useMemo(() => new Intl.NumberFormat(locale), [locale]);
  return {
    minutes: (m) => (m <= 0 ? t('routines.hc.anyDuration') : t('routines.hc.minutes', { n: m })),
    hours: (m) => (m % 60 === 0 ? t('routines.hc.hours', { h: m / 60 }) : t('routines.hc.hoursMin', { h: Math.floor(m / 60), m: m % 60 })),
    water: (ml) => t('routines.hc.waterCounts', { ml }),
    steps: (n) => t('routines.hc.stepsDay', { n: nf.format(n) }),
    type: (k) => t(`routines.hc.type.${k}`),
  };
}

export function HealthFields({ value: r, onChange }) {
  const t = useT();
  const names = useNames();
  const [picking, setPicking] = useState(false);
  const link = r.hc;
  const set = (l) => onChange({ ...r, hc: normalizeLink(l) });
  const num = (v) => Number(v);
  return (
    <FormCard title={t('routines.hc.title')}>
      <Switch label={t('routines.hc.switch')} checked={!!link} onChange={(on) => onChange({ ...r, hc: on ? defaultLink() : null })} />
      {link && (
        <>
          <Field label={t('routines.hc.what')}>
            <Select value={link.kind} onChange={(k) => k !== link.kind && onChange({ ...r, hc: defaultLink(k) })} options={HC_KINDS.map((k) => [k, t(`routines.hc.kind.${k}`)])} />
          </Field>
          {link.kind === 'exercise' && (
            <>
              <Field label={t('routines.hc.types')} hint={link.types.length ? null : t('routines.hc.anyType')}>
                <ul className="guest-chips">
                  {link.types.map((k) => (
                    <li key={k} className="guest-chip">
                      <span>{names.type(k)}</span>
                      <IconButton label={t('routines.hc.remove', { name: names.type(k) })} onClick={() => set({ ...link, types: link.types.filter((x) => x !== k) })}>
                        <Dismiss12Regular />
                      </IconButton>
                    </li>
                  ))}
                  <li>
                    <button type="button" className="btn small" onClick={() => setPicking(true)}>
                      <Add16Regular />
                      {t('routines.hc.addType')}
                    </button>
                  </li>
                </ul>
              </Field>
              <Field label={t('routines.hc.min')}>
                <Select value={String(link.min)} onChange={(v) => set({ ...link, min: num(v) })} options={EXERCISE_MINUTES.map((m) => [String(m), names.minutes(m)])} />
              </Field>
            </>
          )}
          {link.kind === 'mindfulness' && (
            <Field label={t('routines.hc.min')}>
              <Select value={String(link.min)} onChange={(v) => set({ ...link, min: num(v) })} options={MINDFUL_MINUTES.map((m) => [String(m), names.minutes(m)])} />
            </Field>
          )}
          {link.kind === 'sleep' && (
            <Field label={t('routines.hc.min')}>
              <Select value={String(link.min)} onChange={(v) => set({ ...link, min: num(v) })} options={SLEEP_MINUTES.map((m) => [String(m), names.hours(m)])} />
            </Field>
          )}
          {link.kind === 'water' && (
            <Field label={t('routines.hc.every')}>
              <Select value={String(link.ml)} onChange={(v) => set({ ...link, ml: num(v) })} options={WATER_ML.map((m) => [String(m), names.water(m)])} />
            </Field>
          )}
          {link.kind === 'steps' && (
            <Field label={t('routines.hc.from')}>
              <Select value={String(link.goal)} onChange={(v) => set({ ...link, goal: num(v) })} options={STEP_GOALS.map((m) => [String(m), names.steps(m)])} />
            </Field>
          )}
        </>
      )}
      {picking && link?.kind === 'exercise' && (
        <TypePicker
          chosen={link.types}
          onClose={() => setPicking(false)}
          onDone={(types) => {
            setPicking(false);
            set({ ...link, types });
          }}
        />
      )}
    </FormCard>
  );
}

/** "Soorten training": search and grouped checkboxes; Klaar keeps the choice. */
function TypePicker({ chosen, onClose, onDone }) {
  const t = useT();
  const names = useNames();
  const [picked, setPicked] = useState(() => new Set(chosen));
  const [query, setQuery] = useState('');
  const q = query.trim().toLowerCase();
  const matches = (k) => !q || names.type(k).toLowerCase().includes(q) || k.replace(/_/g, ' ').includes(q);
  const groups = Object.entries(EXERCISE_GROUPS)
    .map(([g, list]) => [g, list.filter(matches)])
    .filter(([, list]) => list.length);
  const toggle = (k) =>
    setPicked((s) => {
      const n = new Set(s);
      if (n.has(k)) n.delete(k);
      else n.add(k);
      return n;
    });
  return (
    <Dialog title={t('routines.hc.types')} onClose={onClose} className="hc-types">
      <h2>{t('routines.hc.types')}</h2>
      <label className="hc-search">
        <Search16Regular aria-hidden="true" />
        <input className="input" value={query} onChange={(e) => setQuery(e.target.value)} onKeyDown={(e) => keepEnter(e)} placeholder={t('routines.hc.search')} aria-label={t('routines.hc.search')} />
      </label>
      <div className="hc-type-list">
        {!groups.length && <p className="muted small">{t('routines.hc.noMatch')}</p>}
        {groups.map(([g, list]) => (
          <fieldset key={g}>
            <legend className="small muted">{t(`routines.hc.group.${g}`)}</legend>
            {list.map((k) => (
              <label key={k} className="hc-check">
                <input type="checkbox" checked={picked.has(k)} onChange={() => toggle(k)} />
                <span>{names.type(k)}</span>
              </label>
            ))}
          </fieldset>
        ))}
      </div>
      <div className="acts">
        <button type="button" className="btn subtle" onClick={onClose}>
          {t('common.cancel')}
        </button>
        <button type="button" className="btn primary" onClick={() => onDone(EXERCISE_TYPES.filter((k) => picked.has(k)))}>
          {t('common.done')}
        </button>
      </div>
    </Dialog>
  );
}

/** Who ticked a log page off: Health Connect (with what it logged) or the person. */
export function LogSource({ log }) {
  const t = useT();
  if (log.hc?.length) {
    return (
      <span className="log-source">
        <Heart16Filled aria-hidden="true" className="hc-heart" />
        {t('routines.hc.source')}
        {log.label ? ` · ${log.label}` : ''}
      </span>
    );
  }
  // Only a tick from Health Connect says where it came from (Wim, 2026-12-18: "Zelf" said nothing).
  return null;
}
