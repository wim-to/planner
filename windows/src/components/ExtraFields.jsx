// The extra fields of a project's time database on the timer forms (new timer, the Tijd panel,
// the stop form): one input per Notion type. The label is the property's own name.
import { useEffect, useState } from 'react';
import { ErrorCircle16Regular } from '@fluentui/react-icons';
import { useStore } from '../store/useStore.js';
import { DateInput, TimeInput, useT } from './ui.jsx';

/** {defs, missing, optionsFailed} for a project's extra fields, null while loading. */
export function useExtraDefs(projectId) {
  const extraDefs = useStore((s) => s.extraDefs);
  // The project object changes with every settings save; only its time fields matter here.
  const key = useStore((s) => {
    const p = s.settings.projects.find((x) => x.id === projectId);
    return p && p.time ? `${p.time.db}|${JSON.stringify(p.time.extraProps || [])}` : '';
  });
  const [info, setInfo] = useState(null);
  useEffect(() => {
    let live = true;
    setInfo(null);
    const project = useStore.getState().settings.projects.find((x) => x.id === projectId);
    if (!key || !project || !(project.time.extraProps || []).length) {
      setInfo({ defs: [], missing: 0, optionsFailed: false });
      return undefined;
    }
    extraDefs(project).then(
      (x) => live && setInfo(x),
      () => live && setInfo({ defs: [], missing: project.time.extraProps.length, optionsFailed: false }),
    );
    return () => {
      live = false;
    };
  }, [key, projectId, extraDefs]);
  return info;
}

export function ExtraInput({ def, value, onChange, onCommit, invalid, id, describedBy, required }) {
  const t = useT();
  const common = { id, className: 'input', 'aria-invalid': invalid || undefined, 'aria-describedby': describedBy, 'aria-required': required || undefined, onBlur: onCommit };
  const text = (type, extra = {}) => <input {...common} {...extra} type={type} value={value ?? ''} onChange={(e) => onChange(e.target.value)} />;
  switch (def.type) {
    case 'number':
      return text('number', { step: 'any' });
    case 'date':
      // A day with an optional time, each in Planner's own format ("YYYY-MM-DD" or "YYYY-MM-DDTHH:MM").
      return (
        <span className="row" style={{ gap: 4, flexWrap: 'nowrap' }}>
          <DateInput {...common} value={String(value ?? '').slice(0, 10)} onChange={(day) => onChange(day ? day + String(value ?? '').slice(10) : '')} />
          <TimeInput {...common} id={undefined} aria-label={t('extra.time')} style={{ width: 'auto' }} size={9} step={300} disabled={!value} value={String(value ?? '').slice(11, 16)} onChange={(hm) => onChange(String(value).slice(0, 10) + (hm ? `T${hm}` : ''))} />
        </span>
      );
    case 'url':
    case 'files':
      return text('url', { placeholder: 'https://' });
    case 'email':
      return text('email');
    case 'phone_number':
      return text('tel');
    case 'select':
    case 'status':
    case 'people':
    case 'relation': {
      const opts = def.options || [];
      const known = !value || opts.some((o) => o.id === value);
      return (
        <select {...common} value={value ?? ''} onChange={(e) => onChange(e.target.value)}>
          <option value="">{t('extra.choose')}</option>
          {!known && <option value={value}>{value}</option>}
          {opts.map((o) => (
            <option key={o.id} value={o.id}>
              {o.name}
            </option>
          ))}
        </select>
      );
    }
    case 'multi_select': {
      const list = Array.isArray(value) ? value : [];
      return (
        <div className="row wrap" style={{ gap: 4 }} role="group" aria-labelledby={`${id}-l`} aria-describedby={describedBy} onBlur={(e) => !e.currentTarget.contains(e.relatedTarget) && onCommit && onCommit()}>
          {(def.options || []).map((o) => {
            const on = list.includes(o.name);
            return (
              <button key={o.name} type="button" className={`btn small ${on ? 'primary' : ''}`} aria-pressed={on} onClick={() => onChange(on ? list.filter((n) => n !== o.name) : [...list, o.name])}>
                {o.name}
              </button>
            );
          })}
        </div>
      );
    }
    default:
      return text('text');
  }
}

/**
 * The inputs of `info.defs` with their `values`. `onChange(name, value)` on every change,
 * `onCommit(name)` when a field is left. A required field is marked "* verplicht". `invalid`: the
 * required fields that are empty; each shows its error once it was left empty, or all of them with
 * `showAll` (after a try to stop or save). `only`: show just these fields (the stop form asks for
 * the missing required ones).
 */
export function ExtraFields({ info, values, onChange, onCommit = () => {}, invalid = [], only = null, showAll = false }) {
  const t = useT();
  const [touched, setTouched] = useState(() => new Set());
  if (!info) return <p className="muted small" style={{ margin: 0 }}>{t('common.loading')}</p>;
  const defs = only ? info.defs.filter((d) => only.includes(d.name)) : info.defs;
  const leave = (name) => {
    setTouched((x) => (x.has(name) ? x : new Set(x).add(name)));
    onCommit(name);
  };
  return (
    <>
      {defs.map((d, i) => {
        const id = `xf-${i}-${d.name.replace(/\W/g, '')}`;
        const bad = invalid.includes(d.name) && (showAll || touched.has(d.name));
        const errorId = bad ? `${id}-e` : undefined;
        const label = (
          <>
            {d.name}
            {d.required && (
              <span className="req">
                <span aria-hidden="true">*</span> {t('extra.requiredMark')}
              </span>
            )}
          </>
        );
        const error = bad && (
          <span id={errorId} className="error-line" role="alert">
            <ErrorCircle16Regular aria-hidden="true" style={{ flex: 'none', marginTop: 2 }} />
            {t('extra.requiredError')}
          </span>
        );
        if (d.type === 'checkbox') {
          return (
            <div key={d.name} className="field">
              <label className="check">
                <input type="checkbox" checked={!!values[d.name]} aria-invalid={bad || undefined} aria-describedby={errorId} onChange={(e) => onChange(d.name, e.target.checked)} onBlur={() => leave(d.name)} />
                <span>{label}</span>
              </label>
              {error}
            </div>
          );
        }
        // Multi-select is a group of buttons, so its name is a heading, not a <label>.
        const Name = d.type === 'multi_select' ? 'span' : 'label';
        return (
          <div key={d.name} className="field">
            <Name id={`${id}-l`} htmlFor={d.type === 'multi_select' ? undefined : id} className="field-label row">
              {label}
            </Name>
            <ExtraInput def={d} id={id} value={values[d.name]} invalid={bad} required={d.required} describedBy={errorId} onChange={(v) => onChange(d.name, v)} onCommit={() => leave(d.name)} />
            {error}
          </div>
        );
      })}
      {info.missing > 0 && (
        <p className="error-line" style={{ margin: 0 }}>
          <ErrorCircle16Regular aria-hidden="true" style={{ flex: 'none', marginTop: 2 }} />
          {t('extra.missing')}
        </p>
      )}
      {info.optionsFailed && (
        <p className="error-line" style={{ margin: 0 }}>
          <ErrorCircle16Regular aria-hidden="true" style={{ flex: 'none', marginTop: 2 }} />
          {t('extra.optionsFailed')}
        </p>
      )}
    </>
  );
}
