// The offline copy can be loaded again; what waits to be sent or synced can't. When the storage is
// full, the copy makes room for it.
const SPARE_KEY = 'planner.cache';

/**
 * JSON values on top of a Web Storage object; never throws (full or blocked storage). `set` answers
 * false when the value could not be kept.
 */
export function localJson(store) {
  return {
    get(key) {
      try {
        const raw = store.getItem(key);
        return raw == null ? null : JSON.parse(raw);
      } catch {
        return null;
      }
    },
    set(key, value) {
      const put = () => {
        if (value == null) store.removeItem(key);
        else store.setItem(key, JSON.stringify(value));
        return true;
      };
      try {
        return put();
      } catch {
        // Storage full or blocked: the app keeps working from memory.
      }
      if (key === SPARE_KEY) return false;
      try {
        store.removeItem(SPARE_KEY);
        return put();
      } catch {
        return false;
      }
    },
  };
}
