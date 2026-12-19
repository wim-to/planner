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
