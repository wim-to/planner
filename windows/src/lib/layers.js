// The open layers on top of the page (side panels, pop-ups, menus, colour palettes), oldest first.
// Escape closes the topmost one only.

const stack = [];

/** Registers an open layer; returns the function that takes it off again. */
export function pushLayer(close) {
  const layer = { close };
  stack.push(layer);
  return () => {
    const i = stack.indexOf(layer);
    if (i !== -1) stack.splice(i, 1);
  };
}

/** Closes the topmost layer. False when nothing is open. */
export function closeTopLayer() {
  const layer = stack[stack.length - 1];
  if (!layer) return false;
  layer.close();
  return true;
}

export const openLayers = () => stack.length;
