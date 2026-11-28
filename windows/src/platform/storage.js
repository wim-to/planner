/** JSON values on top of a Web Storage object; never throws (full or blocked storage). */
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
      try {
        if (value == null) store.removeItem(key);
        else store.setItem(key, JSON.stringify(value));
      } catch {
        // Storage full or blocked: the app keeps working from memory.
      }
    },
  };
}
