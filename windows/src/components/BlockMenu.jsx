// The right-click menu (Fluent's context menu) of a block in the calendar and of a card in the lists:
// right-click, the keyboard's menu key or Shift+F10. It holds the actions people reach for most
// (Wim, 2026-12-17: useful right-click options on the desktop), each also found in the side panel.
import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { useLayer, useT } from './ui.jsx';
import { useStore } from '../store/useStore.js';
import { taskMenu } from '../lib/contextMenus.js';

/** `at`: {x, y} in the window; `items`: [{id, label, run}]; `onClose(returnFocus)`. */
export function BlockMenu({ at, items, label, onClose }) {
  const t = useT();
  const ref = useRef(null);
  const [pos, setPos] = useState({ left: at.x, top: at.y });
  const closeRef = useRef(onClose);
  useEffect(() => {
    closeRef.current = onClose;
  });
  useLayer(() => onClose(true));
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

const FOCUSABLE = 'button, a[href], input, select, textarea, [tabindex]:not([tabindex="-1"])';

/**
 * Where focus goes back when a right-click menu closes: the focusable element clicked, else the
 * first one in [root] (a card or calendar block can't take focus itself).
 */
export function focusTarget(target, root) {
  const hit = target?.closest?.(FOCUSABLE);
  if (hit && root.contains(hit)) return hit;
  if (root.matches?.(FOCUSABLE)) return root;
  return root.querySelector?.(FOCUSABLE) || root;
}

/**
 * A right-click menu for any element: spread `props` on it and render `menu`. `items()` gives the
 * actions at the moment it opens ([{id, label, run}], falsy entries left out); with none, the
 * browser's own menu stays.
 */
export function useContextMenu(items, label) {
  const [at, setAt] = useState(null);
  const [list, setList] = useState([]);
  const anchor = useRef(null);
  const open = (x, y, el) => {
    const now = items().filter(Boolean);
    if (!now.length) return false;
    anchor.current = el;
    setList(now);
    setAt({ x, y });
    return true;
  };
  const props = {
    onContextMenu: (e) => {
      if (open(e.clientX, e.clientY, focusTarget(e.target, e.currentTarget))) {
        e.preventDefault();
        e.stopPropagation();
      }
    },
    onKeyDown: (e) => {
      if (e.key !== 'ContextMenu' && !(e.shiftKey && e.key === 'F10')) return;
      const r = e.currentTarget.getBoundingClientRect();
      if (open(r.left + 8, r.top + 8, e.target)) {
        e.preventDefault();
        e.stopPropagation();
      }
    },
  };
  const menu = at && (
    <BlockMenu
      at={at}
      items={list}
      label={label}
      onClose={(back) => {
        setAt(null);
        if (back) anchor.current?.focus?.();
      }}
    />
  );
  return { props, menu };
}

/**
 * A task's right-click menu (lib/contextMenus.js): open, plan, unplan, timer, complete and its page
 * in Notion, ClickUp or Google Tasks, as far as the task allows. The calendar's task blocks use it too.
 */
export function useTaskMenu(task, open) {
    const t = useT();
    return useContextMenu(() => {
        if (!task) return [];
        const s = useStore.getState();
        const access = s.planAccess(task);
        const project = task.projectId ? s.settings.projects.find((p) => p.id === task.projectId) : null;
        const label = {
            open: t("menu.open"),
            plan: t("menu.plan"),
            unplan: t("task.unplan"),
            timer: t("menu.timer"),
            complete: t("menu.complete"),
            openSource: t(task.src === "notion" ? "task.openNotion" : task.src === "gtasks" ? "task.openGoogleTasks" : "task.openClickUp"),
        };
        const run = {
            open,
            plan: () => s.openPanel({ type: "task", key: task.key, plan: true }),
            unplan: () => s.unplan(task),
            timer: () => s.startTimer({ projectId: project.id, task }),
            complete: () => s.tickOff(task),
            openSource: () => s.platform.openExternal(task.url),
        };
        return taskMenu({
            canPlan: access !== "none",
            planned: !!task.ps,
            canUnplan: access !== "none",
            canTime: !!(project && project.time),
            canTick: !task.done && s.canComplete(task),
            link: task.url,
        }).map((id) => ({ id, label: label[id], run: run[id] }));
    }, task?.title);
}
