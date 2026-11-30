import { createContext, useContext, useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { Checkmark16Filled, Cloud16Regular, Dismiss20Regular } from '@fluentui/react-icons';
import { useStore } from '../store/useStore.js';
import { intlLocale, translate } from '../i18n.js';
import { GOOGLE_COLORS } from '../lib/settings.js';
import { formatShortDate, formatTime } from '../lib/format.js';

export function useT() {
  const lang = useStore((s) => s.settings.lang);
  return (key, vars) => translate(lang, key, vars);
}
/** The page's locale. A component that shows dates or times calls this, so it also redraws when the date or time format changes. */
export function useLocale() {
  useStore((s) => s.settings.timeFormat);
  useStore((s) => s.settings.dateFormat);
  return intlLocale(useStore((s) => s.settings.lang));
}

export function IconButton({ label, children, ...rest }) {
  return (
    <button type="button" className="icon-btn" aria-label={label} title={label} {...rest}>
      {children}
    </button>
  );
}

export function Field({ label, children, place, hint }) {
  return (
    <label className="field">
      <span className="row">
        {label}
        {place}
      </span>
      {children}
      {hint && <small className="field-hint">{hint}</small>}
    </label>
  );
}

export function Segmented({ label, value, options, onChange }) {
  return (
    <div className="seg" role="radiogroup" aria-label={label}>
      {options.map(([v, l]) => (
        <button key={String(v)} type="button" role="radio" aria-checked={value === v} onClick={() => onChange(v)}>
          {l}
        </button>
      ))}
    </div>
  );
}

// ---- "where is this stored": icon only, the accessible name is the place ----
const glyphs = {
  google: (
    <svg width="16" height="16" viewBox="0 0 16 16" aria-hidden="true">
      <rect x="1.5" y="2.5" width="13" height="12" rx="2" fill="none" stroke="currentColor" />
      <path d="M1.5 6h13M5 1v3M11 1v3" stroke="currentColor" />
      <text x="8" y="13" textAnchor="middle" fontSize="6" fontWeight="700" fill="currentColor">31</text>
    </svg>
  ),
  notion: (
    <svg width="16" height="16" viewBox="0 0 16 16" aria-hidden="true">
      <rect x="2" y="1.5" width="12" height="13" rx="2" fill="none" stroke="currentColor" />
      <path d="M5.5 11.5v-7l5 7v-7" fill="none" stroke="currentColor" strokeWidth="1.3" strokeLinejoin="round" />
    </svg>
  ),
  clickup: (
    <svg width="16" height="16" viewBox="0 0 16 16" aria-hidden="true">
      <path d="M2.5 11.5c3.5 3.2 7.5 3.2 11 0M3.5 7.5 8 3.5l4.5 4" fill="none" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  ),
  gtasks: (
    <svg width="16" height="16" viewBox="0 0 16 16" aria-hidden="true">
      <circle cx="8" cy="8" r="6" fill="none" stroke="currentColor" />
      <path d="M5.3 8.2 7.2 10l3.5-3.8" fill="none" stroke="currentColor" strokeWidth="1.4" strokeLinecap="round" strokeLinejoin="round" />
    </svg>
  ),
  toggl: (
    <svg width="16" height="16" viewBox="0 0 16 16" aria-hidden="true">
      <path d="M5 4.2a5 5 0 1 0 6 0M8 2v6" fill="none" stroke="currentColor" strokeWidth="1.5" strokeLinecap="round" />
    </svg>
  ),
};
export function PlaceIcon({ place }) {
  const t = useT();
  const name = t(`place.${place}`);
  return (
    <span className="place" role="img" aria-label={name} title={name}>
      {place === 'planner' ? <Cloud16Regular aria-hidden="true" /> : glyphs[place]}
    </span>
  );
}

const PanelFoot = createContext(null);

/**
 * The one side panel every panel uses (event, task, time entry, "+", Tonen, Zoeken, the stop form,
 * Settings and its pickers): the same width and place, the same header (title, Sluiten on the
 * right), the body with the same spacing, and the actions in the footer (PanelActions). Every form
 * lives in one, never in a pop-up (pop-ups are only for yes / no / OK). Escape closes it. With
 * [autoFocus] the first field gets the focus, and the focus goes back when the panel closes.
 */
export function SidePanel({ title, onClose, children, className = '', autoFocus = false }) {
  const t = useT();
  const ref = useRef(null);
  const [foot, setFoot] = useState(null);
  const closeRef = useRef(onClose);
  useEffect(() => {
    closeRef.current = onClose;
  });
  useEffect(() => {
    const el = ref.current;
    const prev = document.activeElement;
    if (autoFocus) {
      const first = el.querySelector('.panel-body input, .panel-body select, .panel-body textarea');
      if (first) first.focus();
    }
    const onKey = (e) => {
      if (e.key === 'Escape' && !useStore.getState().confirm) {
        e.stopPropagation();
        closeRef.current();
      }
    };
    el.addEventListener('keydown', onKey);
    return () => {
      el.removeEventListener('keydown', onKey);
      if (autoFocus && prev && prev.focus && document.body.contains(prev)) prev.focus();
    };
  }, [autoFocus]);
  return (
    <aside className={`panel ${className}`} role="dialog" aria-label={title} ref={ref}>
      <div className="panel-head">
        <h2 className="ellipsis">{title}</h2>
        <IconButton label={t('common.close')} onClick={onClose}>
          <Dismiss20Regular />
        </IconButton>
      </div>
      <div className="panel-body">
        <PanelFoot.Provider value={foot}>{children}</PanelFoot.Provider>
      </div>
      <div className="panel-foot" ref={setFoot} />
    </aside>
  );
}

/**
 * A panel's actions, always in its footer and in the same order: the primary action first, then
 * the others, and [danger] (delete, discard) alone on the far right. A form's submit button names
 * its form (`form="…"`), as the footer is outside it.
 */
export function PanelActions({ children, danger = null }) {
  const node = useContext(PanelFoot);
  if (!node) return null;
  return createPortal(
    <>
      {children}
      {danger && <span className="panel-danger">{danger}</span>}
    </>,
    node,
  );
}

/** A form in a side panel: the fields with the panel's spacing; its actions go in PanelActions. */
export function PanelForm({ id, onSubmit, children }) {
  return (
    <form id={id} className="panel-form" onSubmit={onSubmit}>
      {children}
    </form>
  );
}

/** A modal pop-up, only for a question with yes / no / OK (Confirm) or plain information: focus moves in, Escape closes, focus returns. */
export function Dialog({ title, onClose, children, className = '', labelledBy }) {
  const ref = useRef(null);
  const closeRef = useRef(onClose);
  useEffect(() => {
    closeRef.current = onClose;
  });
  useEffect(() => {
    const prev = document.activeElement;
    const el = ref.current;
    const first = el && el.querySelector('input, select, textarea, button.primary, button');
    if (first) first.focus();
    const onKey = (e) => {
      if (e.key === 'Escape') {
        e.stopPropagation();
        closeRef.current();
      }
      if (e.key === 'Tab' && el) {
        const items = [...el.querySelectorAll('button, input, select, textarea, a[href], [tabindex="0"]')].filter((x) => !x.disabled);
        if (!items.length) return;
        if (e.shiftKey && document.activeElement === items[0]) {
          e.preventDefault();
          items[items.length - 1].focus();
        } else if (!e.shiftKey && document.activeElement === items[items.length - 1]) {
          e.preventDefault();
          items[0].focus();
        }
      }
    };
    el.addEventListener('keydown', onKey);
    return () => {
      el.removeEventListener('keydown', onKey);
      if (prev && prev.focus) prev.focus();
    };
  }, []);
  return (
    <div className={`scrim ${className}`} onPointerDown={(e) => e.target === e.currentTarget && closeRef.current()}>
      <div className="dialog" role="dialog" aria-modal="true" aria-label={labelledBy ? undefined : title} aria-labelledby={labelledBy} ref={ref}>
        {children}
      </div>
    </div>
  );
}

export function Confirm() {
  const confirm = useStore((s) => s.confirm);
  const answer = useStore((s) => s.answer);
  const t = useT();
  if (!confirm) return null;
  return (
    <Dialog title={confirm.title} onClose={() => answer(null)} labelledBy="confirm-title">
      <h2 id="confirm-title">{confirm.title}</h2>
      {confirm.body && <p className="muted" style={{ margin: 0 }}>{confirm.body}</p>}
      <div className="acts">
        {confirm.cancel && (
          <button type="button" className="btn subtle" onClick={() => answer(null)}>
            {t('common.cancel')}
          </button>
        )}
        {[...confirm.options].reverse().map((o) => (
          <button key={String(o.value)} type="button" className={`btn ${o.primary ? 'primary' : ''} ${o.danger ? 'danger' : ''}`} onClick={() => answer(o.value)}>
            {o.label}
          </button>
        ))}
      </div>
    </Dialog>
  );
}

export function Toasts() {
  const toasts = useStore((s) => s.toasts);
  const undoEntry = useStore((s) => s.undoEntry);
  const undo = useStore((s) => s.undo);
  const updateReady = useStore((s) => s.updateReady);
  const platform = useStore((s) => s.platform);
  const t = useT();
  return (
    <div className="toasts" role="status" aria-live="polite">
      {updateReady && (
        <div className="toast">
          <span>{t('update.ready', { version: updateReady })}</span>
          <button type="button" className="btn small primary" onClick={() => platform.installUpdate()}>
            {t('update.restart')}
          </button>
          <IconButton label={t('common.close')} onClick={() => useStore.setState({ updateReady: null })}>
            <Dismiss20Regular />
          </IconButton>
        </div>
      )}
      {toasts.map((x) => (
        <div key={x.id} className={`toast ${x.kind}`}>
          <span>{x.text}</span>
          {x.action && (
            <button
              type="button"
              className="btn small primary"
              onClick={() => {
                useStore.setState((s) => ({ toasts: s.toasts.filter((y) => y.id !== x.id) }));
                x.action.run();
              }}
            >
              {x.action.label}
            </button>
          )}
          <IconButton label={t('common.close')} onClick={() => useStore.setState((s) => ({ toasts: s.toasts.filter((y) => y.id !== x.id) }))}>
            <Dismiss20Regular />
          </IconButton>
        </div>
      ))}
      {undoEntry && (
        <div className="toast">
          <span>{undoEntry.label}</span>
          <button type="button" className="btn small primary" onClick={undo}>
            {t('undo.action')}
          </button>
        </div>
      )}
    </div>
  );
}

/** "2 u 05" / "2 h 05" for minutes. */
export function useDuration() {
  const t = useT();
  return (minutes) => {
    const m = Math.max(0, Math.round(minutes));
    const h = Math.floor(m / 60);
    return h ? t('time.hm', { h, m: String(m % 60).padStart(2, '0') }) : t('time.m', { m });
  };
}

/** A clock time in the chosen time format (Settings › Weergave). */
export function fmtTime(d) {
  return formatTime(d, useStore.getState().settings.timeFormat);
}
/** A short date for a list row ("di 24/11"; the year only for another year), in the chosen date format's order. */
export function fmtShortDate(d, locale) {
  return formatShortDate(d, useStore.getState().settings.dateFormat, locale);
}
export function fmtDate(d, locale, opts = { weekday: 'short', day: 'numeric', month: 'short' }) {
  return d.toLocaleDateString(locale, opts);
}

/** True while the media query matches (layout breakpoints: 900 and 600 px). */
export function useMedia(query) {
  const [match, setMatch] = useState(() => typeof window !== 'undefined' && window.matchMedia(query).matches);
  useEffect(() => {
    const m = window.matchMedia(query);
    const on = () => setMatch(m.matches);
    on();
    m.addEventListener('change', on);
    return () => m.removeEventListener('change', on);
  }, [query]);
  return match;
}

/** The app icon (calendar with a pie), drawn inline so both builds have it. */
export function BrandMark({ size = 24 }) {
  return (
    <svg width={size} height={size} viewBox="27 27 54 54" aria-hidden="true">
      <defs>
        <linearGradient id="brand-g" x1="30" y1="26" x2="78" y2="81" gradientUnits="userSpaceOnUse">
          <stop offset="0" stopColor="#62C6FF" />
          <stop offset="0.5" stopColor="#2D7FF9" />
          <stop offset="1" stopColor="#1F4FD1" />
        </linearGradient>
      </defs>
      <g transform="translate(54 54) scale(0.7965) translate(-54 -53)">
        <path d="M37,32H38V29.5A3.5,3.5 0 0 1 45,29.5V32H63V29.5A3.5,3.5 0 0 1 70,29.5V32H71A6,6 0 0 1 77,38V74A6,6 0 0 1 71,80H37A6,6 0 0 1 31,74V38A6,6 0 0 1 37,32Z" fill="url(#brand-g)" />
        <path d="M54,57L54,42A15,15 0 0 1 64.61,67.61Z" fill="#FFFFFF" fillOpacity="0.35" />
        <path d="M54,57L62.49,65.49" fill="none" stroke="#FFFFFF" strokeWidth="5" strokeLinecap="round" />
        <circle cx="54" cy="57" r="3.8" fill="#FFFFFF" />
      </g>
    </svg>
  );
}

/** First letter upper case (Dutch day names are lower case). */
export const capitalize = (s) => (s ? s.charAt(0).toUpperCase() + s.slice(1) : s);

/** A colour from Google Calendar's palette, or any other colour. Shows the current colour. */
export function ColorPicker({ value, onChange, label }) {
  const t = useT();
  const [open, setOpen] = useState(false);
  const [up, setUp] = useState(false);
  const ref = useRef(null);
  const toggle = () => {
    // Open upward when the palette (about 220 px) would run past the bottom of the window.
    if (!open && ref.current) setUp(ref.current.getBoundingClientRect().bottom + 230 > window.innerHeight);
    setOpen(!open);
  };
  useEffect(() => {
    if (!open) return undefined;
    const close = (e) => (e.type === 'keydown' ? e.key === 'Escape' : ref.current && !ref.current.contains(e.target)) && setOpen(false);
    document.addEventListener('pointerdown', close);
    document.addEventListener('keydown', close);
    return () => {
      document.removeEventListener('pointerdown', close);
      document.removeEventListener('keydown', close);
    };
  }, [open]);
  const current = (value || '').toLowerCase();
  return (
    <span className="color-menu" ref={ref}>
      <button type="button" className="color-pick" style={{ '--c': value }} aria-label={label} title={label} aria-haspopup="true" aria-expanded={open} onClick={toggle} />
      {open && (
        <span className={up ? 'color-pop up' : 'color-pop'} role="radiogroup" aria-label={label}>
          {GOOGLE_COLORS.map(([name, c]) => (
            <button
              key={c}
              type="button"
              role="radio"
              aria-checked={current === c.toLowerCase()}
              aria-label={t(`color.${name}`)}
              title={t(`color.${name}`)}
              className="color-pick"
              style={{ '--c': c }}
              onClick={() => {
                onChange(c);
                setOpen(false);
              }}
            >
              {current === c.toLowerCase() && <Checkmark16Filled />}
            </button>
          ))}
          <label className="color-other" title={t('color.other')}>
            <input type="color" value={value} aria-label={t('color.other')} onChange={(e) => onChange(e.target.value)} />
            <span>{t('color.other')}</span>
          </label>
        </span>
      )}
    </span>
  );
}
