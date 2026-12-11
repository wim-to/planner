// An event's reminders, as in Google Calendar (Wim, 2026-12-10): the calendar's defaults until
// one is added or removed, then the event's own list; "Standaard gebruiken" goes back to the
// defaults. Same field as Android's ReminderRows (EventDialog.kt). Rules: lib/eventReminders.js.
import { Add20Regular, Dismiss20Regular } from "@fluentui/react-icons";
import { choicesFor, describe } from "../lib/eventReminders.js";
import { FIELD_ICON } from "./fieldIcons.jsx";
import { Select } from "./Select.jsx";
import { IconButton, fmtTime, useT } from "./ui.jsx";

/** A reminder's name: "10 minuten van tevoren", "1 dag van tevoren om 09:00". */
export function useReminderLabel() {
    const t = useT();
    return (minutes, allDay) => {
        const d = describe(minutes, allDay);
        const time = d.time !== undefined ? fmtTime(new Date(2000, 0, 1, Math.floor(d.time / 60), d.time % 60)) : "";
        return t(`reminder.${d.key}${d.n === 1 ? "1" : ""}`, { n: d.n, time });
    };
}

/**
 * `value`: null for the calendar's defaults (`defaults`), else the event's own minutes. `max`:
 * how many popups fit next to its e-mail reminders.
 */
export function ReminderField({ value, defaults, allDay, max, onChange, disabled = false }) {
    const t = useT();
    const label = useReminderLabel();
    const list = value ?? defaults;
    const shown = [...new Set(list)].sort((a, b) => a - b);
    const choices = disabled ? [] : choicesFor(shown, allDay, max);
    return (
        <div className="field">
            <span className="field-label row">
                <span className="field-icon" aria-hidden="true">
                    {FIELD_ICON.reminders}
                </span>
                {t("reminder.title")}
            </span>
            <ul className="list linked-tasks">
                {shown.map((m) => (
                    <li key={m} className="list-row">
                        <span className="grow" style={{ padding: "4px 8px" }}>
                            {label(m, allDay)}
                        </span>
                        {!disabled && (
                            <IconButton
                                label={t("reminder.remove")}
                                onClick={() => onChange(shown.filter((x) => x !== m))}
                            >
                                <Dismiss20Regular />
                            </IconButton>
                        )}
                    </li>
                ))}
                {!shown.length && (
                    <li className="list-row muted" style={{ padding: "4px 8px" }}>
                        {t("reminder.none")}
                    </li>
                )}
                {choices.length > 0 && (
                    <li className="list-row add-row">
                        <Add20Regular aria-hidden="true" />
                        <Select
                            className="add-select"
                            label={t("reminder.add")}
                            placeholder={t("reminder.add")}
                            value=""
                            onChange={(v) => onChange([...shown, Number(v)])}
                            options={choices.map((m) => [String(m), label(m, allDay)])}
                        />
                    </li>
                )}
            </ul>
            {value === null ? (
                <small className="field-hint">{t("reminder.defaultHint")}</small>
            ) : (
                !disabled && (
                    <button
                        type="button"
                        className="btn small subtle"
                        style={{ alignSelf: "flex-start" }}
                        onClick={() => onChange(null)}
                    >
                        {t("reminder.useDefault")}
                    </button>
                )
            )}
        </div>
    );
}
