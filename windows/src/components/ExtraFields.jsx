// The extra fields of a project's time database on the timer forms (new timer, the Tijd panel,
// the stop dialog): one input per Notion type. The label is the property's own name.
import { useEffect, useState } from 'react';
import { ErrorCircle16Regular } from '@fluentui/react-icons';
import { useStore } from '../store/useStore.js';
import { useT } from './ui.jsx';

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

export function ExtraInput({ def, value, onChange, onCommit, invalid, id }) {
  const t = useT();
  const common = { id, className: 'input', 'aria-invalid': invalid || undefined, onBlur: onCommit, style: invalid ? { borderColor: 'var(--danger)' } : undefined };
  const text = (type, extra = {}) => <input {...common} {...extra} type={type} value={value ?? ''} onChange={(e) => onChange(e.target.value)} />;
  switch (def.type) {
    case 'number':
      return text('number', { step: 'any' });
    case 'date':
      return text('datetime-local');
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
        <div className="row" style={{ flexWrap: 'wrap', gap: 4, ...(invalid ? { outline: '1px solid var(--danger)', borderRadius: 4, padding: 2 } : {}) }} role="group" aria-labelledby={`${id}-l`}>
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
 * `onCommit(name)` when a text-like field is left. `invalid`: names to mark red (required, empty).
 * `only`: show just these fields (the stop dialog asks for the missing required ones).
 */
export function ExtraFields({ info, values, onChange, onCommit = () => {}, invalid = [], only = null }) {
  const t = useT();
  if (!info) return <p className="muted small" style={{ margin: 0 }}>{t('common.loading')}</p>;
  const defs = only ? info.defs.filter((d) => only.includes(d.name)) : info.defs;
  return (
    <>
      {defs.map((d, i) => {
        const id = `xf-${i}-${d.name.replace(/\W/g, '')}`;
        const label = d.required ? `${d.name} *` : d.name;
        const bad = invalid.includes(d.name);
        if (d.type === 'checkbox') {
          return (
            <label key={d.name} className="check" style={bad ? { color: 'var(--danger)' } : undefined}>
              <input type="checkbox" checked={!!values[d.name]} onChange={(e) => onChange(d.name, e.target.checked)} />
              {label}
            </label>
          );
        }
        // Multi-select is a group of buttons, so its name is a heading, not a <label>.
        const Wrap = d.type === 'multi_select' ? 'div' : 'label';
        return (
          <Wrap key={d.name} className="field">
            <span id={`${id}-l`} className="row" style={bad ? { color: 'var(--danger)' } : undefined}>
              {label}
            </span>
            <ExtraInput def={d} id={id} value={values[d.name]} invalid={bad} onChange={(v) => onChange(d.name, v)} onCommit={() => onCommit(d.name)} />
          </Wrap>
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
