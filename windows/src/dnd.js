// Pointer-based drag and drop (mouse, pen and touch). A drag starts after the pointer moved 6 px
// (touch: after a 350 ms hold), shows a small label under the pointer and asks the drop target
// under it. Targets register with useDropTarget(handlers); the innermost target that takes the
// payload wins (a planned task's block lets a task through to the day under it).
import { useEffect, useRef } from 'react';

const targets = new Map();
let nextId = 1;
let active = null;
// The drag started in a bottom sheet (an element with data-sheet): the sheet folds while it lasts,
// and its folded head is where a drop cancels (Te plannen, step4-6.md section 3).
let fromSheet = false;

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

  const sheet = !!(source && source.closest && source.closest('[data-sheet]'));
  const begin = () => {
    dragging = true;
    active = payload;
    fromSheet = sheet;
    if (sheet) document.body.classList.add('drag-from-sheet');
    ghost = document.createElement('div');
    ghost.className = 'drag-ghost';
    ghost.textContent = label || '';
    document.body.appendChild(ghost);
    if (source) source.classList.add('dragging');
    document.body.classList.add(`dragging-${payload.type}`);
    document.body.style.userSelect = 'none';
  };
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
    ghost.style.left = `${ev.clientX + 12}px`;
    ghost.style.top = `${ev.clientY + 12}px`;
    const t = targetAt(ev.clientX, ev.clientY, payload);
    if (over && (!t || t.id !== over.id)) {
      over.el.classList.remove('drop-target');
      over.handlers.onLeave && over.handlers.onLeave();
    }
    if (t) {
      t.el.classList.add('drop-target');
      t.handlers.onHover && t.handlers.onHover(point(ev), payload, t.el);
      over = t;
    } else over = null;
  };
  const up = (ev) => {
    const wasDragging = dragging;
    const target = over;
    cleanup();
    if (!wasDragging) {
      if (onClick && !cancelled) onClick(ev);
      return;
    }
    if (target) target.handlers.onDrop && target.handlers.onDrop(point(ev), payload, target.el);
  };
  const key = (ev) => {
    if (ev.key === 'Escape') {
      cancelled = true;
      if (over) over.handlers.onLeave && over.handlers.onLeave();
      over = null;
      cleanup();
    }
  };
  function cleanup() {
    clearTimeout(holdTimer);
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
    document.body.classList.remove(`dragging-${payload.type}`);
    if (dragging && sheet) document.body.classList.remove('drag-from-sheet');
    document.body.style.userSelect = '';
    if (dragging) fromSheet = false;
    active = null;
    over = null;
  }
  const cancel = () => {
    cancelled = true;
    cleanup();
  };
  if (touch) holdTimer = setTimeout(() => !cancelled && begin(), 350);
  window.addEventListener('pointermove', move, { passive: false });
  window.addEventListener('pointerup', up);
  window.addEventListener('pointercancel', cancel);
  window.addEventListener('keydown', key);
}

export const isDragging = () => !!active;

/** Whether the drag going on started in a bottom sheet (see fromSheet). */
export const dragFromSheet = () => !!active && fromSheet;
