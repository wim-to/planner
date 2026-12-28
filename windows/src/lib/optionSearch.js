// Long dropdowns get a search field above their options (Wim, 2026-12-06: "dropdowns met veel
// opties doorzoekbaar"). The same rule and the same matching as Android's OptionSearch.

/** More options than this, and the list gets a search field. */
export const SEARCH_ABOVE = 8;

/** Lower case without accents, so "e" finds "é" and "Uber" finds "Über". */
export function fold(text) {
    return String(text ?? "")
        .normalize("NFD")
        .replace(/\p{Diacritic}/gu, "")
        .toLowerCase()
        .trim();
}

/** True when `label` holds every word of `query`, in any order. An empty query matches all. */
export function matches(label, query) {
    const words = fold(query).split(/\s+/).filter(Boolean);
    if (!words.length) return true;
    const text = fold(label);
    return words.every((w) => text.includes(w));
}

/**
 * The options of a dropdown as one flat list of `{ value, label, group }`. An option is
 * `[value, label]` or `{ value, label }`; an entry `{ group, options }` is a group of them.
 */
export function flatOptions(options) {
    const out = [];
    for (const o of options || []) {
        if (o && !Array.isArray(o) && Array.isArray(o.options)) {
            for (const x of o.options) out.push({ ...one(x), group: o.group });
        } else {
            out.push({ ...one(o), group: null });
        }
    }
    return out;
}

function one(o) {
    if (Array.isArray(o)) return { value: String(o[0]), label: String(o[1] ?? o[0]) };
    return { value: String(o.value), label: String(o.label ?? o.value), ...(o.disabled && { disabled: true }) };
}

/** True when a dropdown with these options shows a search field. */
export function searchable(options) {
    return flatOptions(options).length > SEARCH_ABOVE;
}

/** The flat options whose label matches `query`. */
export function filterOptions(flat, query) {
    return flat.filter((o) => matches(o.label, query));
}
