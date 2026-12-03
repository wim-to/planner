// The menu of a block in the calendar: right-click, the keyboard's menu key or Shift+F10. It only
// holds actions found nowhere else (make a time slot of an event, split or fit a slot); opening,
// deleting and the timer stay in the side panel.
import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { useT } from './ui.jsx';

/** `at`: {x, y} in the window; `items`: [{id, label, run}]; `onClose(returnFocus)`. */
export function BlockMenu({ at, items, label, onClose }) {
  const t = useT();
  const ref = useRef(null);
  const [pos, setPos] = useState({ left: at.x, top: at.y });
  const closeRef = useRef(onClose);
  useEffect(() => {
    closeRef.current = onClose;
  });
  // Kept inside the window, then the first item gets focus.
  useLayoutEffect(() => {
    const el = ref.current;
    const r = el.getBoundingClientRect();
    setPos({ left: Math.max(4, Math.min(at.x, window.innerWidth - r.width - 4)), top: Math.max(4, Math.min(at.y, window.innerHeight - r.height - 4)) });
    el.querySelector('[role="menuitem"]')?.focus();
  }, [at.x, at.y]);
  useEffect(() => {
    const away = (e) => {
      if (ref.current && !ref.current.contains(e.target)) closeRef.current(false);
    };
    const gone = () => closeRef.current(false);
    document.addEventListener('pointerdown', away, true);
    window.addEventListener('resize', gone);
    window.addEventListener('blur', gone);
    return () => {
      document.removeEventListener('pointerdown', away, true);
      window.removeEventListener('resize', gone);
      window.removeEventListener('blur', gone);
    };
  }, []);
  const onKeyDown = (e) => {
    // The menu sits inside its block in React: keys, clicks and presses stop here.
    e.stopPropagation();
    const list = [...ref.current.querySelectorAll('[role="menuitem"]')];
    const i = list.indexOf(document.activeElement);
    const go = (n) => list[(n + list.length) % list.length]?.focus();
    if (e.key === 'ArrowDown') go(i + 1);
    else if (e.key === 'ArrowUp') go(i - 1);
    else if (e.key === 'Home') go(0);
    else if (e.key === 'End') go(list.length - 1);
    else if (e.key === 'Escape') onClose(true);
    else if (e.key === 'Tab') onClose(true);
    else return;
    e.preventDefault();
  };
  return createPortal(
    <div ref={ref} className="block-menu" role="menu" aria-label={label || t('menu.label')} style={pos} onKeyDown={onKeyDown} onPointerDown={(e) => e.stopPropagation()} onClick={(e) => e.stopPropagation()} onContextMenu={(e) => (e.preventDefault(), e.stopPropagation())}>
      {items.map((it) => (
        <button
          key={it.id}
          type="button"
          role="menuitem"
          tabIndex={-1}
          className="block-menu-item"
          onClick={() => {
            onClose(true);
            it.run();
          }}
        >
          {it.label}
        </button>
      ))}
    </div>,
    document.body,
  );
}
