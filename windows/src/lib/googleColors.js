// How near two colours look, for snapping a colour to one of Google Calendar's (docs/redesign/visual.md,
// rule 1). No imports, so both planning.js and settings.js can use it without an import cycle.

/** `#RRGGBB` (the # optional) as [r, g, b], or null. */
export function hexRgb(hex) {
  const m = /^#?([0-9a-f]{6})$/i.exec(String(hex || ''));
  return m ? [0, 2, 4].map((i) => parseInt(m[1].slice(i, i + 2), 16)) : null;
}

/** Weighted RGB distance ("redmean"): closer to how far apart two colours look than plain RGB. */
export function colorDistance(a, b) {
  const rm = (a[0] + b[0]) / 2;
  return (2 + rm / 256) * (a[0] - b[0]) ** 2 + 4 * (a[1] - b[1]) ** 2 + (2 + (255 - rm) / 256) * (a[2] - b[2]) ** 2;
}

/** The index in `hexes` of the colour nearest to `hex`, or -1 when `hex` is not a colour. */
export function nearestIndex(hex, hexes) {
  const want = hexRgb(hex);
  if (!want) return -1;
  let best = -1;
  let bestD = Infinity;
  hexes.forEach((c, i) => {
    const rgb = hexRgb(c);
    if (!rgb) return;
    const d = colorDistance(want, rgb);
    if (d < bestD) {
      bestD = d;
      best = i;
    }
  });
  return best;
}
