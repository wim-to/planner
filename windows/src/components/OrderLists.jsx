// Volgorde (Wim, 2026-12-14): one way to set an order for calendars, projects and routines. A page
// opens it with its Volgorde button; rows move up and down, Klaar goes back to the page with the
// focus on its button. Android: OrderPage/OrderList in SettingsScreen.kt.
import { useEffect, useRef, useState } from 'react';
import { ArrowDown16Regular, ArrowSort16Regular, ArrowUp16Regular, Checkmark16Regular } from '@fluentui/react-icons';
import { IconButton, useT } from './ui.jsx';

/**
 * A page with a Volgorde button: [children] normally, [editor] (a function of onDone) while the
 * order is being changed. [enabled] false hides the button (nothing to order).
 */
export function WithOrder({ editor, enabled = true, children }) {
  const t = useT();
  const [ordering, setOrdering] = useState(false);
  const button = useRef(null);
  const was = useRef(false);
  useEffect(() => {
    // Back from Volgorde: the focus returns to its button.
    if (!ordering && was.current) button.current?.focus();
    was.current = ordering;
  }, [ordering]);
  if (ordering) return editor(() => setOrdering(false));
  return (
    <>
      {enabled && (
        <div className="row" style={{ justifyContent: 'flex-end' }}>
          <button type="button" ref={button} className="btn small" onClick={() => setOrdering(true)}>
            <ArrowSort16Regular /> {t('settings.order')}
          </button>
        </div>
      )}
      {children}
    </>
  );
}

/**
 * The order lists: [sections] of {key, title (optional), items: [{key, name, hint, lead}],
 * onMove(from, to), note (optional)}, with Klaar on top. Empty sections are left out.
 */
export function OrderLists({ sections, onDone }) {
  const t = useT();
  const done = useRef(null);
  useEffect(() => done.current?.focus(), []);
  return (
    <div className="stack">
      <div className="row" style={{ justifyContent: 'flex-end' }}>
        <button type="button" ref={done} className="btn primary small" onClick={onDone}>
          <Checkmark16Regular /> {t('common.done')}
        </button>
      </div>
      {sections
        .filter((s) => s.items.length > 0)
        .map((s) => (
          <div key={s.key} className="stack" style={{ gap: 6 }}>
            {s.title && <h3 className="section-title">{s.title}</h3>}
            <div className="list">
              {s.items.map((item, i) => (
                <div key={item.key} className="list-row">
                  <span className="list-row-open" style={{ cursor: 'default' }}>
                    {item.lead}
                    <span className="grow setting-row-text">
                      <span className="ellipsis">{item.name}</span>
                      {item.hint && <span className="setting-row-hint ellipsis">{item.hint}</span>}
                    </span>
                  </span>
                  <IconButton label={t('settings.moveUp', { name: item.name })} disabled={i === 0} onClick={() => s.onMove(i, i - 1)}>
                    <ArrowUp16Regular />
                  </IconButton>
                  <IconButton label={t('settings.moveDown', { name: item.name })} disabled={i === s.items.length - 1} onClick={() => s.onMove(i, i + 1)}>
                    <ArrowDown16Regular />
                  </IconButton>
                </div>
              ))}
            </div>
            {s.note && <p className="small muted" style={{ margin: 0 }}>{s.note}</p>}
          </div>
        ))}
    </div>
  );
}
