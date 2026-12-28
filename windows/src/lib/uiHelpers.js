// Small rules of the interface that need no window: keyboard activation, arrow keys, joined text.

/**
 * True for a click made by the keyboard (Enter, Space) or assistive technology. A dragged card
 * opens on pointer-up already, so the click event of a mouse or finger (detail 1 or more) is left alone.
 */
export const isKeyboardClick = (e) => !e.detail;

/**
 * For a field inside a form that isn't part of what the form saves (a search, an amount with its own
 * button): Enter stays in the field instead of sending the form, and does `then` when given.
 */
export function keepEnter(e, then = null) {
  if (e.key !== 'Enter' || (e.nativeEvent || e).isComposing) return;
  e.preventDefault();
  if (then) then();
}

/** The index a radio group moves to for a key, or -1 when the key does not move it. */
export function radioStep(key, index, count) {
  if (count < 1) return -1;
  if (key === 'ArrowRight' || key === 'ArrowDown') return (index + 1) % count;
  if (key === 'ArrowLeft' || key === 'ArrowUp') return (index - 1 + count) % count;
  if (key === 'Home') return 0;
  if (key === 'End') return count - 1;
  return -1;
}

const CONTROL_ROLES = ['tab', 'radio', 'menuitem', 'option', 'slider', 'combobox', 'listbox', 'radiogroup', 'tablist', 'menu', 'separator'];

/**
 * Whether an arrow key may turn the calendar's page: only when the focus is on the page itself or
 * inside the calendar, and not on a control that uses the arrows itself (a tab, a choice, a list).
 * `target`: {tagName, role, inCalendar, isBody}.
 */
export function arrowsMoveCalendar({ tagName = '', role = '', inCalendar = false, isBody = false }) {
  if (isBody) return true;
  if (!inCalendar) return false;
  if (/^(INPUT|TEXTAREA|SELECT)$/.test(tagName)) return false;
  return !CONTROL_ROLES.includes(role);
}

/** The non-empty parts joined with a middle dot. */
export const joinParts = (parts, sep = ' · ') => parts.filter((p) => p !== null && p !== undefined && String(p).trim() !== '').join(sep);

/** The focusable element Tab should wrap to inside a modal layer, or null to let the browser move on. */
export function tabWrap(items, active, shift) {
  if (!items.length) return null;
  const first = items[0];
  const last = items[items.length - 1];
  if (!items.includes(active)) return shift ? last : first;
  if (shift && active === first) return last;
  if (!shift && active === last) return first;
  return null;
}

const channel = (v) => {
  const c = v / 255;
  return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
};

/** Black or white, whichever reads best on the colour "#rrggbb" (a check mark on a colour swatch). */
export function readableOn(hex) {
  const m = /^#?([0-9a-f]{6})$/i.exec(String(hex || '').trim());
  if (!m) return '#ffffff';
  const n = parseInt(m[1], 16);
  const l = 0.2126 * channel((n >> 16) & 255) + 0.7152 * channel((n >> 8) & 255) + 0.0722 * channel(n & 255);
  // Black wins when its contrast (l + 0.05) / 0.05 beats white's 1.05 / (l + 0.05).
  return (l + 0.05) * (l + 0.05) > 0.0525 ? '#000000' : '#ffffff';
}

/** The toast that confirms a new item made with "+" (the form then closes), or null for none. */
export function createdToastKey(kind) {
  return { event: 'new.createdEvent', slot: 'new.createdSlot', timer: 'new.createdTimer' }[kind] || null;
}

/**
 * Whether the toast for a new item made with "+" offers Ongedaan maken (spec 4.4): a new event or
 * slot can be taken away again, as on Android. A timer's time entry has its own undo at Stop.
 */
export function createdHasUndo(kind) {
  return kind === 'event' || kind === 'slot';
}
