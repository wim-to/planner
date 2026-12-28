// Where things come from and go to when a week of the month opens over the whole calendar and closes again
// (components/stageMorph.js). Rects are { left, top, width, height } (px).

/** How far a week at `top` is pushed out while the week `open` ({ top, height }) takes the whole of `area`: up when it is above it, down below it. */
export const pushed = (top, open, area) => (top < open.top ? area.top - open.top : top > open.top ? area.top + area.height - open.top - open.height : 0);

/** The first and last frame of an element that is at `now` and came from `was`, or null when it stayed where it was. */
export function morphFrames(was, now) {
  const [dx, dy] = [was.left - now.left, was.top - now.top];
  if (Math.abs(dx) + Math.abs(dy) + Math.abs(was.width - now.width) + Math.abs(was.height - now.height) < 1) return null;
  return [
    { transform: `translate(${dx}px, ${dy}px)`, width: `${was.width}px`, height: `${was.height}px` },
    { transform: 'none', width: `${now.width}px`, height: `${now.height}px` },
  ];
}
