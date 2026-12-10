// The logic of desktop.mjs that runs without Chrome (tested in desktop-lib.test.mjs).

/** One line per element: what a person sees, where to click, and its state. */
export function describeScreen(info) {
  const lines = [`Window ${info.width}x${info.height}${info.focused ? `, focus on: ${info.focused}` : ''}`];
  if (info.scrollWidth > info.width + 1) lines.push(`LAYOUT: the page is ${info.scrollWidth}px wide, wider than the window (${info.width}px): something sticks out sideways.`);
  lines.push('Elements (centre x,y in CSS pixels; click there):');
  // With a dialog open, what is behind it only makes noise: list the dialog and what is on top.
  const dialogOpen = info.items.some((it) => (it.role === 'dialog' || it.role === 'alertdialog') && !it.covered);
  const items = dialogOpen ? info.items.filter((it) => !it.covered) : info.items;
  for (const it of items) {
    const name = it.label || it.text || it.title || '';
    const kind = it.role || (it.tag === 'input' ? `input${it.type ? `:${it.type}` : ''}` : it.tag);
    const state = [
      it.value && it.value !== name ? `value="${it.value}"` : '',
      it.options && it.options.length ? `options=[${it.options.join(' | ')}]` : '',
      it.checked ? `checked=${it.checked}` : '',
      it.disabled ? 'disabled' : '',
      it.covered ? 'COVERED by something else' : '',
      it.label && it.text && it.text !== it.label ? `text="${it.text}"` : '',
      it.w < 24 || it.h < 24 ? `small ${it.w}x${it.h}` : '',
    ].filter(Boolean);
    lines.push(`- ${kind} "${name}" @ ${it.x},${it.y}${state.length ? ` (${state.join(', ')})` : ''}`);
  }
  if (dialogOpen && items.length < info.items.length) lines.push(`(${info.items.length - items.length} more elements are behind the open dialog)`);
  if (info.errors && info.errors.length) {
    lines.push('ERRORS in the page since the last screen:');
    for (const e of info.errors) lines.push(`  ${e}`);
  }
  return lines.join('\n');
}

const NAMED = {
  enter: ['Enter', 'Enter', 13, '\r'],
  escape: ['Escape', 'Escape', 27],
  esc: ['Escape', 'Escape', 27],
  tab: ['Tab', 'Tab', 9],
  backspace: ['Backspace', 'Backspace', 8],
  delete: ['Delete', 'Delete', 46],
  space: [' ', 'Space', 32, ' '],
  arrowleft: ['ArrowLeft', 'ArrowLeft', 37],
  arrowright: ['ArrowRight', 'ArrowRight', 39],
  arrowup: ['ArrowUp', 'ArrowUp', 38],
  arrowdown: ['ArrowDown', 'ArrowDown', 40],
  home: ['Home', 'Home', 36],
  end: ['End', 'End', 35],
  pageup: ['PageUp', 'PageUp', 33],
  pagedown: ['PageDown', 'PageDown', 34],
};

/** "ctrl+shift+k" -> {key, code, keyCode, text, modifiers}. */
export function parseKey(spec) {
  const parts = String(spec).split('+').filter(Boolean);
  const base = parts.pop() || '';
  let modifiers = 0;
  for (const m of parts.map((p) => p.toLowerCase())) {
    if (m === 'alt') modifiers |= 1;
    else if (m === 'ctrl' || m === 'control') modifiers |= 2;
    else if (m === 'meta' || m === 'cmd') modifiers |= 4;
    else if (m === 'shift') modifiers |= 8;
  }
  const named = NAMED[base.toLowerCase()];
  if (named) return { key: named[0], code: named[1], keyCode: named[2], text: modifiers & 7 ? '' : named[3] || '', modifiers };
  if (/^f([1-9]|1[0-2])$/i.test(base)) {
    const n = Number(base.slice(1));
    return { key: `F${n}`, code: `F${n}`, keyCode: 111 + n, text: '', modifiers };
  }
  const ch = base.length === 1 ? base : base.charAt(0);
  const upper = ch.toUpperCase();
  const isLetter = /[a-z]/i.test(ch);
  const isDigit = /[0-9]/.test(ch);
  const key = modifiers & 8 && isLetter ? upper : ch;
  return { key, code: isLetter ? `Key${upper}` : isDigit ? `Digit${ch}` : '', keyCode: upper.charCodeAt(0), text: modifiers & 7 ? '' : key, modifiers };
}

/** The Input.dispatchKeyEvent parameters for a key going down or up. */
export function keyEvent(k, type) {
  const down = type === 'keyDown';
  return {
    type: down && k.text ? 'keyDown' : down ? 'rawKeyDown' : 'keyUp',
    key: k.key,
    code: k.code,
    windowsVirtualKeyCode: k.keyCode,
    nativeVirtualKeyCode: k.keyCode,
    modifiers: k.modifiers,
    ...(down && k.text ? { text: k.text, unmodifiedText: k.text } : {}),
  };
}
