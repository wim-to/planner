// Pointer-based drag and drop (mouse, pen and touch). A drag starts after the pointer moved 6 px
// (touch: after a 350 ms hold), shows a small label under the pointer and asks the drop target
// under it. Targets register with useDropTarget(handlers); the innermost target that takes the
// payload wins (a planned task's block lets a task through to the day under it).
import { useEffect, useRef } from 'react';
import { afterTouch, pressEnd } from './lib/dragHold.js';

const targets = new Map();
let nextId = 1;
let active = null;
// The running drag's own retarget (see retarget below), null without one.
let reaim = null;

// A touch held until the item lifted belongs to the drag: the browser must not scroll the page or
// the list under it, which cancels the pointer (pointercancel) and with it the drag. Only a touch
// move that hasn't started a scroll yet can be stopped, which is the case after a hold. Listening
// from the start: the browser decides when a touch begins whether anything may stop its moves.
if (typeof window !== 'undefined') {
  window.addEventListener(
    'touchmove',
    (ev) => {
      if (active && ev.cancelable) ev.preventDefault();
    },
    { passive: false },
  );
}

const starts = new Set();
/** Calls `fn(source)` whenever an item is lifted, `source` its element; answers how to stop. */
export function onDragStart(fn) {
  starts.add(fn);
  return () => starts.delete(fn);
}

export function useDropTarget(handlers) {
  const ref = useRef(null);
  const h = useRef(handlers);
  h.current = handlers;
  useEffect(() => {
    const id = String(nextId++);
    targets.set(id, h);
    if (ref.current) ref.current.dataset.dropId = id;
    return () => targets.delete(id);
  }, []);
  return ref;
}

/** The innermost target under (x, y) that takes `payload`; one that doesn't lets it through to the one under it. */
function targetAt(x, y, payload) {
  for (const el of document.elementsFromPoint(x, y)) {
    const id = el.dataset && el.dataset.dropId;
    if (!id || !targets.has(id)) continue;
    const handlers = targets.get(id).current;
    if (!handlers.accepts || handlers.accepts(payload)) return { id, el, handlers };
  }
  return null;
}

/** Call from onPointerDown. payload: {type, ...}; label: text under the pointer; onClick: no drag. */
export function startDrag(e, payload, { label, onClick, source } = {}) {
  if (e.button !== 0 && e.pointerType === 'mouse') return;
  const startX = e.clientX;
  const startY = e.clientY;
  const touch = e.pointerType === 'touch';
  let dragging = false;
  let ghost = null;
  let over = null;
  let holdTimer = null;
  let cancelled = false;
  // Touch: whether the finger moved since the hold lifted the item.
  let moved = false;
  // Touch: the browser's long press asked for the item's menu while it was lifted ([pressEnd]).
  let menuAsked = null;
  // The pointer's last place, for a retarget while it stands still.
  let last = { x: startX, y: startY };

  const begin = () => {
    dragging = true;
    active = payload;
    reaim = () => !cancelled && aim(last);
    ghost = document.createElement('div');
    ghost.className = 'drag-ghost';
    ghost.textContent = label || '';
    // Under the finger from the start, with its target shown, also before the finger moves.
    ghost.style.left = `${last.x + 12}px`;
    ghost.style.top = `${last.y + 12}px`;
    document.body.appendChild(ghost);
    aim(last);
    if (source) source.classList.add('dragging');
    document.body.classList.add(`dragging-${payload.type}`);
    document.body.classList.add('dragging-any');
    document.body.style.userSelect = 'none';
    // The calendar can go to other hours for it, which takes the element away: the touch's moves then only
    // reach the element itself, and still must not scroll the page.
    if (touch && held) held.addEventListener('touchmove', stay, { passive: false });
    for (const fn of [...starts]) fn(source);
  };
  const held = e.target;
  const stay = (ev) => ev.cancelable && ev.preventDefault();
  const point = (ev) => ({ x: ev.clientX, y: ev.clientY });
  const move = (ev) => {
    if (cancelled) return;
    if (!dragging) {
      const far = Math.abs(ev.clientX - startX) + Math.abs(ev.clientY - startY) > 6;
      if (touch) {
        if (far) cleanup(); // a scroll, not a drag
        return;
      }
      if (!far) return;
      begin();
    }
    ev.preventDefault();
    if (touch && !moved) moved = Math.abs(ev.clientX - startX) + Math.abs(ev.clientY - startY) > 6;
    ghost.style.left = `${ev.clientX + 12}px`;
    ghost.style.top = `${ev.clientY + 12}px`;
    last = point(ev);
    aim(last);
  };
  const aim = (at) => {
    const t = targetAt(at.x, at.y, payload);
    if (over && (!t || t.id !== over.id)) {
      over.el.classList.remove('drop-target');
      over.handlers.onLeave && over.handlers.onLeave();
    }
    if (t) {
      t.el.classList.add('drop-target');
      t.handlers.onHover && t.handlers.onHover(at, payload, t.el);
      over = t;
    } else over = null;
  };
  const up = (ev) => {
    const end = pressEnd({ touch, dragging, moved, menuAsked: !!menuAsked });
    const target = over;
    const asked = menuAsked;
    cleanup();
    if (end === 'click') {
      if (onClick && !cancelled) {
        if (touch) afterTouch(window, () => onClick(ev));
        else onClick(ev);
      }
    } else if (end === 'menu') {
      // The menu the hold asked for, now that it is clear no drag was meant.
      const at = source || document.elementFromPoint(asked.clientX, asked.clientY);
      if (at) at.dispatchEvent(new MouseEvent('contextmenu', { bubbles: true, cancelable: true, clientX: asked.clientX, clientY: asked.clientY }));
    } else if (end === 'drop' && target) target.handlers.onDrop && target.handlers.onDrop(point(ev), payload, target.el);
  };
  const key = (ev) => {
    if (ev.key === 'Escape') {
      cancelled = true;
      if (over) over.handlers.onLeave && over.handlers.onLeave();
      over = null;
      cleanup();
    }
  };
  // While an item is lifted the browser's long-press menu waits: a hold that ends without moving
  // opens the item's menu at release ([pressEnd]); once the finger moved it belongs to the drag.
  const menu = (ev) => {
    if (!dragging) return;
    ev.preventDefault();
    ev.stopPropagation();
    if (!moved) menuAsked = { clientX: ev.clientX, clientY: ev.clientY };
  };
  function cleanup() {
    clearTimeout(holdTimer);
    window.removeEventListener('contextmenu', menu, true);
    window.removeEventListener('pointermove', move);
    window.removeEventListener('pointerup', up);
    window.removeEventListener('pointercancel', cancel);
    window.removeEventListener('keydown', key);
    if (ghost) ghost.remove();
    if (over) {
      over.el.classList.remove('drop-target');
      over.handlers.onLeave && over.handlers.onLeave();
    }
    if (source) source.classList.remove('dragging');
    document.body.classList.remove(`dragging-${payload.type}`, 'dragging-any');
    if (held) held.removeEventListener('touchmove', stay);
    document.body.style.userSelect = '';
    active = null;
    reaim = null;
    over = null;
  }
  const cancel = () => {
    cancelled = true;
    cleanup();
  };
  if (touch) {
    holdTimer = setTimeout(() => !cancelled && begin(), 350);
    window.addEventListener('contextmenu', menu, true);
  }
  window.addEventListener('pointermove', move, { passive: false });
  window.addEventListener('pointerup', up);
  window.addEventListener('pointercancel', cancel);
  window.addEventListener('keydown', key);
}

export const isDragging = () => !!active;

/**
 * Asks the targets again with the pointer where it is: the hours or a list scrolled on under a
 * pointer held still (near an edge), so another time or day lies under it now.
 */
export const retarget = () => reaim && reaim();
