import { useId, useMemo } from "react";
import {
    MAX_COUNT,
    MAX_EVERY,
    NO_REPEAT,
    REPEAT_KINDS,
    monthBy,
    monthChoices,
    nthOf,
    repeatDays,
    repeatProblem,
    toggleRepeatDay,
    typedNumber,
    weekdayOf,
    withEnd,
} from "../lib/eventRepeat.js";
import { FIELD_ICON } from "./fieldIcons.jsx";
import { useDayNames } from "./Routines.jsx";
import { Select } from "./Select.jsx";
import { DateInput, Field, Segmented, useLocale, useT } from "./ui.jsx";

const UNIT = { daily: "day", weekly: "week", monthly: "month", yearly: "year" };

/** "2 weeks" in the app's language, or only the word with `part` "unit". */
function amount(locale, unit, n, part = null) {
    const fmt = new Intl.NumberFormat(locale, { style: "unit", unit, unitDisplay: "long" });
    return part ? fmt.formatToParts(n).filter((p) => p.type === part).map((p) => p.value).join("") : fmt.format(n);
}

/** A number that can be emptied while typing. */
function NumberInput({ value, max, onChange, invalid, label }) {
    return (
        <input
            className="input"
            type="number"
            inputMode="numeric"
            min={1}
            max={max}
            value={value}
            aria-label={label}
            aria-invalid={invalid || undefined}
            onChange={(e) => onChange(typedNumber(e.target.value, max))}
            style={{ width: 90 }}
        />
    );
}

/**
 * How an event repeats (lib/eventRepeat.js), with Google Calendar's choices: every so many days,
 * weeks (on its days, the start's own day always one), months (on the day of the month or its
 * weekday) or years, without an end, up to a last day or a number of times. `other`: the series has
 * a rule the form has no choice for; it stays as long as nothing else is chosen.
 */
export function RepeatFields({ value, onChange, start, other = false }) {
    const t = useT();
    const locale = useLocale();
    const names = useDayNames();
    const errorId = useId();
    const problem = repeatProblem(value, start);
    const days = repeatDays(value, start);
    const by = monthBy(value, start);
    const repeats = value.kind !== "none" && value.kind !== "other";
    const longDay = useMemo(() => new Intl.DateTimeFormat(locale, { weekday: "long" }).format(start), [locale, start]);
    const set = (patch) => onChange({ ...value, ...patch });
    const label = (k) => {
        if (k === value.kind && value.every > 1) return t(`event.repeat.n.${k}`, { n: value.every });
        return t(k === "daily" ? "routines.repeat.daily" : `event.repeat.${k}`);
    };
    const monthLabel = (k) => {
        if (k === "day") return t("event.repeat.monthDay", { day: start.getDate() });
        // Sunday apart: it is the one weekday of another gender in Italian.
        const which = k === "last" ? "last" : nthOf(start);
        return t(`event.repeat.${weekdayOf(start) === 7 ? "sunday" : "weekday"}.${which}`, { day: longDay });
    };
    return (
        <>
            <Field icon={FIELD_ICON.repeat} label={t("routines.repeatTitle")}>
                <Select
                    value={value.kind}
                    // From another rule: a fresh one, not what couldn't be read.
                    onChange={(kind) => onChange({ ...(value.kind === "other" ? NO_REPEAT : value), kind })}
                    options={[...REPEAT_KINDS, ...(other ? ["other"] : [])].map((k) => [k, label(k)])}
                />
            </Field>
            {repeats && (
                <Field label={t("event.repeat.interval")}>
                    <span className="row" style={{ gap: 8 }}>
                        <NumberInput value={value.every} max={MAX_EVERY} invalid={problem === "every"} onChange={(every) => set({ every })} />
                        <span className="muted">{amount(locale, UNIT[value.kind], value.every || 1, "unit")}</span>
                    </span>
                </Field>
            )}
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
            {value.kind === "monthly" && (
                <Field label={t("routines.days")}>
                    {/* A dropdown, as in Google Calendar: the three choices are too long to stand side by side. */}
                    <Select value={by} options={monthChoices(start).map((k) => [k, monthLabel(k)])} onChange={(k) => set({ by: k })} />
                </Field>
            )}
            {repeats && (
                <div className="field">
                    <span className="row">
                        <span className="field-icon" aria-hidden="true">
                            {FIELD_ICON.date}
                        </span>
                        {t("event.repeat.ends")}
                    </span>
                    <Segmented
                        label={t("event.repeat.ends")}
                        value={value.end}
                        options={["never", "until", "count"].map((k) => [k, t(`event.repeat.end.${k}`)])}
                        onChange={(end) => onChange(withEnd(value, start, end))}
                    />
                </div>
            )}
            {repeats && value.end === "until" && (
                <Field label={t("event.repeat.until")}>
                    <DateInput
                        value={value.until}
                        placeholder={t("task.noEnd")}
                        aria-invalid={problem === "until" || undefined}
                        aria-describedby={problem === "until" ? errorId : undefined}
                        onChange={(until) => set(until ? { until } : { until: "", end: "never" })}
                    />
                </Field>
            )}
            {repeats && value.end === "count" && (
                <Field label={t("event.repeat.count")}>
                    <NumberInput value={value.count} max={MAX_COUNT} invalid={problem === "count"} onChange={(count) => set({ count })} />
                </Field>
            )}
            {problem === "until" && (
                <p id={errorId} className="error-line" role="alert" style={{ margin: 0 }}>
                    {t("event.endBeforeStart")}
                </p>
            )}
        </>
    );
}
