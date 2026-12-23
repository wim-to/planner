// The extra fields of a project's time database on the timer forms (new timer, the Tijd panel,
// the stop form): one input per Notion type. The label is the property's own name.
import { useEffect, useMemo, useRef, useState } from 'react';
import { ChevronDown16Regular, ErrorCircle16Regular, Search16Regular } from '@fluentui/react-icons';
import { matches, searchable } from '../lib/optionSearch.js';
import { useStore } from '../store/useStore.js';
import { knownPeople, pagePeople, peopleOptions } from '../lib/people.js';
import { keepEnter } from '../lib/uiHelpers.js';
import { propIcon } from './fieldIcons.jsx';
import { DateInput, RequiredMark, TimeInput, useLayer, useT } from './ui.jsx';
import { Select } from './Select.jsx';

/**
 * Every Notion person's name Planner knows (lib/people.js): the workspaces' users lists and the
 * names the loaded task and time entry pages carry. A raw user id is never shown.
 */
export function usePeopleNames() {
  const users = useStore((s) => s.notionPeople);
  const tasks = useStore((s) => s.tasks);
  const entries = useStore((s) => s.entries);
  const board = useStore((s) => s.timeBoard.entries);
  return useMemo(() => {
    const pages = [];
    for (const v of Object.values(tasks || {})) for (const x of v.list || []) if (x.src === 'notion') pages.push(pagePeople(x.properties));
    for (const e of [...(entries || []), ...(board || [])]) if (e.people) pages.push(e.people);
    return knownPeople(users, pages);
  }, [users, tasks, entries, board]);
}

/**
 * Multi-select as one dropdown (Wim, 2026-12-05): a button that shows the chosen values joined with
 * ", " (or "Geen") and opens a list of checkboxes. Escape or a click elsewhere closes it, and the
 * focus goes back to the button. `labelId`: the id of the field's visible name; `empty`: the text
 * when nothing is chosen (default "Geen").
 */
export function MultiSelect({ id, labelId, options, value, onChange, onCommit, invalid, describedBy, empty = null }) {
  const t = useT();
  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState('');
  const ref = useRef(null);
  const btn = useRef(null);
  const pop = useRef(null);
  const list = Array.isArray(value) ? value : [];
  // Chosen values Notion no longer offers stay visible and can be unticked.
  const names = [...(options || []).map((o) => o.name), ...list.filter((n) => !(options || []).some((o) => o.name === n))];
  // A long list gets a search field above the options, as every long dropdown (Select.jsx).
  const search = searchable(names.map((n) => [n, n]));
  const shown = search ? names.filter((n) => matches(n, query)) : names;
  useLayer(() => {
    setOpen(false);
    btn.current?.focus();
  }, open);
  useEffect(() => {
    if (!open) setQuery('');
  }, [open]);
  useEffect(() => {
    if (!open) return undefined;
    pop.current?.querySelector('input')?.focus();
    const away = (e) => ref.current && !ref.current.contains(e.target) && setOpen(false);
    document.addEventListener('pointerdown', away);
    return () => document.removeEventListener('pointerdown', away);
  }, [open]);
  const valueId = `${id}-v`;
  return (
    <span
      className="multi-menu"
      ref={ref}
      onBlur={(e) => {
        if (ref.current && ref.current.contains(e.relatedTarget)) return;
        setOpen(false);
        if (onCommit) onCommit();
      }}
    >
      <button
        id={id}
        ref={btn}
        type="button"
        className="input multi-btn"
        aria-haspopup="true"
        aria-expanded={open}
        aria-labelledby={labelId ? `${labelId} ${valueId}` : undefined}
        aria-invalid={invalid || undefined}
        aria-describedby={describedBy}
        onClick={() => setOpen(!open)}
      >
        <span id={valueId} className={`ellipsis grow${list.length ? '' : ' muted'}`}>
          {list.length ? list.join(', ') : empty || t('settings.none')}
        </span>
        <ChevronDown16Regular aria-hidden="true" style={{ flex: 'none' }} />
      </button>
      {open && (
        <div className={`multi-pop${search ? ' select-pop' : ''}`} role="group" aria-labelledby={labelId} ref={pop} onKeyDown={(e) => keepEnter(e)}>
          {search && (
            <span className="select-search">
              <Search16Regular aria-hidden="true" />
              <input type="text" autoComplete="off" aria-label={t('common.search')} placeholder={t('common.search')} value={query} onChange={(e) => setQuery(e.target.value)} />
            </span>
          )}
          {search && shown.length === 0 && <span className="muted select-none">{t('search.none')}</span>}
          {shown.map((n) => {
            const on = list.includes(n);
            return (
              // Pressing the option's name would move the focus out of the menu (text can't take
              // it), and the menu closes on blur before the click ticks the box: keep the focus.
              <label key={n} className="check" onMouseDown={(e) => e.preventDefault()}>
                <input type="checkbox" checked={on} onChange={() => onChange(on ? list.filter((x) => x !== n) : [...list, n])} />
                <span>{n}</span>
              </label>
            );
          })}
        </div>
      )}
    </span>
  );
}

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
      () => live && setInfo({ defs: [], missing: project.time.extraProps.length, optionsFailed: false, failed: true }),
    );
    return () => {
      live = false;
    };
  }, [key, projectId, extraDefs]);
  return info;
}

export function ExtraInput({ def, value, onChange, onCommit, invalid, id, describedBy, required, labelId }) {
  const t = useT();
  const people = usePeopleNames();
  // Stays a field of several lines while it is open, also when the last line break is taken out.
  const lines = useRef(false);
  const common = { id, className: 'input', 'aria-invalid': invalid || undefined, 'aria-describedby': describedBy, 'aria-required': required || undefined, onBlur: onCommit };
  const text = (type, extra = {}) => <input {...common} {...extra} type={type} value={value ?? ''} onChange={(e) => onChange(e.target.value)} />;
  switch (def.type) {
    case 'number':
      return text('number', { step: 'any' });
    case 'checkbox':
      return <input {...common} className={undefined} type="checkbox" checked={value === true} onChange={(e) => onChange(e.target.checked)} />;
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
      // People: the workspace's users plus the people known only from pages, never an id (lib/people.js).
      const opts = def.type === 'people' ? peopleOptions(def.options, people, value, t('common.unknown')) : def.options || [];
      const known = !value || opts.some((o) => o.id === value);
      return (
        <Select
          {...common}
          value={value ?? ''}
          onChange={onChange}
          options={[['', t('common.none')], ...(known ? [] : [[value, def.type === 'relation' ? t('common.unknown') : value]]), ...opts.map((o) => [o.id, o.name])]}
        />
      );
    }
    case 'multi_select':
      return <MultiSelect id={id} labelId={labelId ?? `${id}-l`} options={def.options} value={value} onChange={onChange} onCommit={onCommit} invalid={invalid} describedBy={describedBy} />;
    default:
      // A text of several lines: a one-line field takes its line breaks away.
      if (/\n/.test(String(value ?? ''))) lines.current = true;
      if (lines.current) return <textarea {...common} rows={Math.min(8, String(value ?? '').split('\n').length + 1)} value={value ?? ''} onChange={(e) => onChange(e.target.value)} />;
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
              <RequiredMark />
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
        // Multi-select is a dropdown with a list of checkboxes, so its name is a heading, not a <label>.
        const Name = d.type === 'multi_select' ? 'span' : 'label';
        return (
          <div key={d.name} className="field">
            <Name id={`${id}-l`} htmlFor={d.type === 'multi_select' ? undefined : id} className="field-label row">
              <span className="field-icon" aria-hidden="true">{propIcon(d.type)}</span>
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
          {/* Notion could not be reached and no schema was read before: not the same as renamed fields. */}
          {t(info.failed ? 'extra.unavailable' : 'extra.missing')}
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
