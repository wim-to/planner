// An event's location: a text field with Google Maps places under it while typing (addresses,
// businesses, landmarks). A pick fills in "Name, address" as Google Calendar shows it; free text
// stays possible. Arrow keys and Enter choose, Escape closes the list. The same field as Android's
// LocationField. The map button opens the location in Google Maps (lib/maps.js).
import { useEffect, useId, useRef, useState } from "react";
import { useStore } from "../store/useStore.js";
import { DEBOUNCE_MS, shouldSearch } from "../lib/places.js";
import { FIELD_ICON } from "./fieldIcons.jsx";
import { IconButton, useLayer, useT } from "./ui.jsx";
import { Map16Regular } from "@fluentui/react-icons";
import { placeUrl } from "../lib/maps.js";

/** `label`: another name than Locatie. `onDone(text)`: the text to keep, after a pick or on leaving the field. */
export function LocationInput({ value, onChange, disabled = false, label = null, onDone = null }) {
    const t = useT();
    const id = useId();
    const [list, setList] = useState([]);
    const [sel, setSel] = useState(-1);
    const [typing, setTyping] = useState(false);
    // The text of the last pick: not asked about again.
    const picked = useRef("");
    // Answers that arrive after a newer question (or after a pick) are dropped.
    const asked = useRef(0);
    // The text as it is now: a place's full address, answered later, only replaces the picked text.
    const text = useRef(value);
    text.current = value;
    const places = () => useStore.getState().placesApi();

    useEffect(() => {
        const api = places();
        if (!typing || disabled || !api || !shouldSearch(value, picked.current)) {
            asked.current += 1;
            setList([]);
            return undefined;
        }
        const n = ++asked.current;
        const timer = setTimeout(async () => {
            const found = await api.suggest(value);
            if (n !== asked.current) return;
            setList(found);
            setSel(-1);
        }, DEBOUNCE_MS);
        return () => clearTimeout(timer);
    }, [value, typing, disabled]);

    const choose = async (s) => {
        asked.current += 1;
        setList([]);
        setTyping(false);
        picked.current = s.text;
        onChange(s.text);
        const api = places();
        if (!api) return;
        const location = await api.pick(s);
        if (text.current !== s.text) return;
        picked.current = location;
        onChange(location);
        onDone?.(location);
    };

    const onKeyDown = (e) => {
        if (!list.length) return;
        if (e.key === "ArrowDown") {
            e.preventDefault();
            setSel((i) => Math.min(i + 1, list.length - 1));
        } else if (e.key === "ArrowUp") {
            e.preventDefault();
            setSel((i) => Math.max(i - 1, -1));
        } else if (e.key === "Enter" && sel >= 0) {
            e.preventDefault();
            choose(list[sel]);
        }
    };

    const open = list.length > 0;
    // Escape closes the list before the panel it is in (lib/layers.js).
    useLayer(() => {
        asked.current += 1;
        setList([]);
        setTyping(false);
    }, open);
    return (
        <div className="field location-field">
            <label className="field-label row" htmlFor={`${id}-input`}>
                <span className="field-icon" aria-hidden="true">
                    {FIELD_ICON.location}
                </span>
                {label || t("event.location")}
            </label>
            <div className="row" style={{ gap: 4 }}>
            <input
                id={`${id}-input`}
                className="input grow"
                autoComplete="off"
                role="combobox"
                aria-autocomplete="list"
                aria-expanded={open}
                aria-controls={`${id}-list`}
                aria-activedescendant={
                    open && sel >= 0 ? `${id}-${sel}` : undefined
                }
                value={value}
                disabled={disabled}
                onChange={(e) => {
                    setTyping(true);
                    onChange(e.target.value);
                }}
                onKeyDown={onKeyDown}
                onBlur={() => {
                    setTyping(false);
                    places()?.reset();
                    onDone?.(text.current);
                }}
            />
            {placeUrl(value) && (
                <IconButton
                    label={t("event.openMaps")}
                    onClick={() => useStore.getState().platform.openExternal(placeUrl(value))}
                >
                    <Map16Regular />
                </IconButton>
            )}
            </div>
            {open && (
                <div className="place-list">
                    <ul
                        id={`${id}-list`}
                        role="listbox"
                        aria-label={label || t("event.location")}
                    >
                        {list.map((s, i) => (
                            <li
                                key={s.id}
                                id={`${id}-${i}`}
                                role="option"
                                aria-selected={i === sel}
                                className="result"
                                // Keeps the focus in the field, so its blur doesn't close the list first.
                                onMouseDown={(e) => e.preventDefault()}
                                onClick={() => choose(s)}
                                onMouseEnter={() => setSel(i)}
                            >
                                <span className="field-icon" aria-hidden="true">
                                    {FIELD_ICON.location}
                                </span>
                                <span className="grow place-text">
                                    <span className="ellipsis">{s.main}</span>
                                    {s.secondary && (
                                        <span className="muted small ellipsis">
                                            {s.secondary}
                                        </span>
                                    )}
                                </span>
                            </li>
                        ))}
                    </ul>
                    {/* Google's terms: places shown without a map name Google Maps, untranslated. */}
                    <span className="gmp-attribution" translate="no">
                        Google Maps
                    </span>
                </div>
            )}
        </div>
    );
}
