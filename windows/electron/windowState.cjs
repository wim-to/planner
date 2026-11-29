// Remembers the window size and position between starts, and keeps a saved position on a screen
// that still exists (a monitor may have been unplugged). Electron-free, unit tested.

const DEFAULT = { width: 1280, height: 820 };
const MIN = { width: 360, height: 480 };

const num = (v) => (typeof v === 'number' && Number.isFinite(v) ? Math.round(v) : null);

/**
 * The bounds to open the window with. `saved` is what was stored, `workAreas` the work areas of
 * the current displays ({x, y, width, height}), the first being the primary one.
 */
function restoreBounds(saved, workAreas) {
  const primary = workAreas[0] || { x: 0, y: 0, width: 1920, height: 1080 };
  const width = Math.max(MIN.width, Math.min(num(saved?.width) || DEFAULT.width, primary.width));
  const height = Math.max(MIN.height, Math.min(num(saved?.height) || DEFAULT.height, primary.height));
  const x = num(saved?.x);
  const y = num(saved?.y);
  const out = { width, height, maximized: saved?.maximized === true };
  if (x == null || y == null) return out;
  // At least 100 px of the title bar must be on some screen.
  const visible = workAreas.some((a) => x + width - 100 >= a.x && x + 100 <= a.x + a.width && y >= a.y && y + 40 <= a.y + a.height);
  return visible ? { ...out, x, y } : out;
}

/** The mini timer: 340 x 620 like Time Tracker's window, smaller on a short screen. */
const MINI = { width: 340, height: 620 };

/**
 * The bounds of the mini timer: where it was last (`saved` {x, y}) when that is still on a screen,
 * else the bottom right corner of the primary work area.
 */
function miniBounds(saved, workAreas) {
  const primary = workAreas[0] || { x: 0, y: 0, width: 1920, height: 1080 };
  const width = Math.min(MINI.width, primary.width);
  const height = Math.min(MINI.height, primary.height - 40);
  const x = num(saved?.x);
  const y = num(saved?.y);
  if (x != null && y != null && workAreas.some((a) => x >= a.x && x + width <= a.x + a.width && y >= a.y && y + 40 <= a.y + a.height)) return { x, y, width, height };
  return { x: primary.x + primary.width - width - 16, y: primary.y + primary.height - height - 16, width, height };
}

module.exports = { DEFAULT, MIN, MINI, miniBounds, restoreBounds };
