import { useId } from "react";
import { REPEAT_KINDS, repeatDays, repeatProblem, toggleRepeatDay, weekdayOf } from "../lib/eventRepeat.js";
import { FIELD_ICON } from "./fieldIcons.jsx";
import { useDayNames } from "./Routines.jsx";
import { Select } from "./Select.jsx";
import { DateInput, Field, useT } from "./ui.jsx";

/**
 * How a new event repeats (lib/eventRepeat.js): never, every day, week, month or year; a week has
 * its days (the start's own day is always one) and every rule an optional last day.
 */
export function RepeatFields({ value, onChange, start }) {
    const t = useT();
    const errorId = useId();
    const names = useDayNames();
    const problem = repeatProblem(value, start);
    const days = repeatDays(value, start);
    const label = (k) => t(k === "daily" ? "routines.repeat.daily" : `event.repeat.${k}`);
    return (
        <>
            <Field icon={FIELD_ICON.repeat} label={t("routines.repeatTitle")}>
                <Select
                    value={value.kind}
                    onChange={(kind) => onChange({ ...value, kind })}
                    options={REPEAT_KINDS.map((k) => [k, label(k)])}
                />
            </Field>
            {value.kind === "weekly" && (
                <div className="day-toggles" role="group" aria-label={t("routines.days")}>
                    {names.map((name, i) => (
                        <button
                            key={name}
                            type="button"
                            className="day-toggle"
                            aria-pressed={days.includes(i + 1)}
                            aria-disabled={weekdayOf(start) === i + 1 || undefined}
                            onClick={() => onChange(toggleRepeatDay(value, start, i + 1))}
                        >
                            {name}
                        </button>
                    ))}
                </div>
            )}
            {value.kind !== "none" && (
                <Field icon={FIELD_ICON.date} label={t("event.repeat.until")}>
                    <DateInput
                        value={value.until}
                        placeholder={t("task.noEnd")}
                        aria-invalid={problem || undefined}
                        aria-describedby={problem ? errorId : undefined}
                        onChange={(until) => onChange({ ...value, until: until || "" })}
                    />
                </Field>
            )}
            {problem && (
                <p id={errorId} className="error-line" role="alert" style={{ margin: 0 }}>
                    {t("event.endBeforeStart")}
                </p>
            )}
        </>
    );
}
