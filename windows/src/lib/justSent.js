/**
 * The items made offline whose create was just sent (the outbox gave them their real id). A
 * service's list can be behind on an item it just made (Notion's database query above all), and a
 * load that started before the create was sent doesn't have it either. So for `SENT_MS` after the
 * create was sent, a load that lacks the item keeps this device's copy; after that the service
 * decides what exists (an item deleted elsewhere goes away then).
 */

/** Longer than a service's list takes to catch up with a new item (the same minute as lib/timeTracking.js RECENT_MS). */
export const SENT_MS = 60000;
const MAX = 200;

export function createJustSent(now = () => Date.now()) {
  const sent = new Map();
  const has = (id) => sent.has(id) && now() - sent.get(id) < SENT_MS;
  return {
    /** The create of the item with real id `id` was sent now. */
    note(id) {
      for (const [k, at] of sent) if (now() - at >= SENT_MS) sent.delete(k);
      if (!id) return;
      sent.set(id, now());
      if (sent.size > MAX) sent.delete(sent.keys().next().value);
    },
    has,
    /** `loaded` plus the items of `local` (what this device shows) that were just sent and are missing from it. */
    keep(loaded, local, idOf = (x) => x.id) {
      if (!sent.size) return loaded;
      const ids = new Set(loaded.map(idOf));
      const mine = local.filter((x) => has(idOf(x)) && !ids.has(idOf(x)));
      return mine.length ? [...loaded, ...mine] : loaded;
    },
    clear: () => sent.clear(),
  };
}
