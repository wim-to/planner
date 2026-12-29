/**
 * What letting go ends a press as ([startDrag] in dnd.js): 'click' when no drag began, 'drop' after
 * a drag that moved, and for a touch hold that lifted the item but never moved 'menu' when the
 * browser asked for the item's menu during the hold (its long press), else 'none'. As on Android
 * (TimeGrid, HoldTracker): a hold decides at release, with no time limit to start moving.
 */
export function pressEnd({ touch, dragging, moved, menuAsked }) {
  if (!dragging) return 'click';
  if (touch && !moved) return menuAsked ? 'menu' : 'none';
  return 'drop';
}

/**
 * What a tap opens, once the finger's touch has ended too. The browser follows a tap with mouse
 * events and a click at the same place; a panel opened on pointerup lay under the finger by then,
 * so its switch or menu there was tapped as well (audit 2026-12-23, round 4). Stopping the touch's
 * end keeps those from coming. Without a touch end (the tapped item left the page) it opens anyway.
 */
export function afterTouch(win, open, waitMs = 100) {
  const how = { capture: true, passive: false };
  let timer = null;
  const finish = (ev) => {
    clearTimeout(timer);
    win.removeEventListener('touchend', finish, how);
    win.removeEventListener('touchcancel', finish, how);
    if (ev && ev.type === 'touchend' && ev.cancelable) ev.preventDefault();
    open();
  };
  win.addEventListener('touchend', finish, how);
  win.addEventListener('touchcancel', finish, how);
  timer = setTimeout(finish, waitMs);
}

/**
 * A hold that already opened something while the finger is still down: letting go is no tap on what
 * now lies under it. Nothing is stopped any more once the finger is up, or after `waitMs`.
 */
export const swallowTouchEnd = (win, waitMs = 10000) => afterTouch(win, () => {}, waitMs);
