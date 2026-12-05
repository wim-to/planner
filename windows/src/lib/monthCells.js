/**
 * How many items a month cell shows (as the Android app's MonthGrid): as many chips as fit its
 * height, with the last line kept for "+N more" when there are more. Plain, so it is unit tested.
 */

/** Room a cell takes besides its chips: padding (4 px top and bottom), the day number (20 px) and the gap under it (2 px). */
export const CELL_CHROME = 30;
/** One chip line: the chip (20 px) and the 2 px gap; the last line needs no gap. */
export const CHIP_LINE = 22;
export const CHIP_GAP = 2;

/** Item lines that fit a cell [height] px high (3 when it is not measured yet). */
export function linesThatFit(height) {
  if (!(height > 0)) return 3;
  return Math.max(0, Math.floor((height - CELL_CHROME + CHIP_GAP) / CHIP_LINE));
}

/** How many of [count] items a cell with room for [fit] lines shows: all, or one less to leave a line for "+N more". */
export function itemsShown(count, fit) {
  return count <= fit ? count : Math.max(0, fit - 1);
}
