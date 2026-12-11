// Holding the pointer still on a place (finger, pen or mouse): after LONG_PRESS_MS without moving
// more than MOVE_LIMIT px, onLong runs once, and the click that follows the release is not a click.
// Used by the month, where holding a day starts a new item on it (Wim, 2026-12-11).

export const LONG_PRESS_MS = 500;
export const MOVE_LIMIT = 8;

/**
 * A hold detector, without the DOM so it is unit tested: down / move / up / cancel take the
 * pointer's place, `timers` is { set(fn, ms) => id, clear(id) } (setTimeout by default).
 * up() answers whether the press was a hold, so the click after it can be ignored.
 */
export function createLongPress(onLong, timers = defaultTimers) {
    let timer = null;
    let start = null;
    let fired = false;
    const stop = () => {
        if (timer !== null) timers.clear(timer);
        timer = null;
    };
    return {
        down(x, y) {
            stop();
            fired = false;
            start = { x, y };
            timer = timers.set(() => {
                timer = null;
                fired = true;
                onLong(start);
            }, LONG_PRESS_MS);
        },
        move(x, y) {
            if (timer === null || !start) return;
            if (Math.hypot(x - start.x, y - start.y) > MOVE_LIMIT) stop();
        },
        up() {
            stop();
            const wasHold = fired;
            fired = false;
            return wasHold;
        },
        cancel() {
            stop();
            fired = false;
        },
    };
}

const defaultTimers = {
    set: (fn, ms) => setTimeout(fn, ms),
    clear: (id) => clearTimeout(id),
};

/** The day column (0–6) under `x` in a week row that starts at `left` and is `width` wide. */
export function weekColumn(x, left, width) {
    if (!(width > 0)) return 0;
    return Math.min(6, Math.max(0, Math.floor(((x - left) / width) * 7)));
}
