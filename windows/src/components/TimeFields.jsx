import { useId } from "react";
import { Dismiss12Regular } from "@fluentui/react-icons";
import { addMinutes, hm, shiftEnd, ymd } from "../lib/dates.js";
import { isMultiDay, lastDay, onDay, rangeProblem } from "../lib/formState.js";
import { FIELD_ICON } from "./fieldIcons.jsx";
import { DateInput, Field, IconButton, TimeInput, useT } from "./ui.jsx";

const join = (date, time) => {
    const [y, m, d] = date.split("-").map(Number);
    const [h, mi] = (time || "00:00").split(":").map(Number);
    return new Date(y, m - 1, d, h, mi);
};

/**
 * Date + start + end (+ whole day): the one way to give a day and its times to an appointment, a
 * time slot and every timer form (Wim, 2026-12-06); onChange({start, end, allDay}). A range over
 * more than one day shows its end date too. An end that is not after the start shows an error
 * under the fields (the panel keeps its save button off meanwhile, see rangeProblem). An open
 * range (a running timer) shows `endField` next to the start instead of the end. `optionalEnd`:
 * the end may stay empty (null), as on the new-timer form, where an empty end starts a timer.
 * `maxDay`: the last day that can be picked ("yyyy-mm-dd").
 */
export function TimeFields({
    value,
    onChange,
    allowAllDay = true,
    open = false,
    fromLabel,
    toLabel,
    endField = null,
    optionalEnd = false,
    maxDay,
}) {
    const t = useT();
    const errorId = useId();
    const { start, end, allDay } = value;
    const set = (patch) => onChange({ ...value, ...patch });
    const noEnd = optionalEnd && !end;
    const multi = !open && !noEnd && isMultiDay(value);
    const problem = noEnd ? null : rangeProblem({ start, end, allDay, open });
    const described = problem ? errorId : undefined;
    return (
        <div className="stack" style={{ gap: 8 }}>
            <div className="grid2">
                <Field icon={FIELD_ICON.date} label={t("event.date")}>
                    <DateInput
                        value={ymd(start)}
                        max={maxDay}
                        onChange={(v) => {
                            if (!v) return;
                            const s = join(v, hm(start));
                            set({ start: s, end: end ? shiftEnd(start, end, s) : end });
                        }}
                    />
                </Field>
                {!allDay && (
                    <div className="row" style={{ alignItems: "flex-end" }}>
                        <Field icon={FIELD_ICON.time} label={fromLabel || t("event.from")}>
                            <TimeInput
                                value={hm(start)}
                                onChange={(v) => {
                                    if (!v) return;
                                    const s = join(ymd(start), v);
                                    set({
                                        start: s,
                                        end: end && !optionalEnd ? new Date(s.getTime() + (end - start)) : end,
                                    });
                                }}
                            />
                        </Field>
                        {!open && (
                            <Field icon={FIELD_ICON.time} label={toLabel || t("event.to")}>
                                <span className="row" style={{ gap: 4, flexWrap: "nowrap" }}>
                                    <TimeInput
                                        value={end ? hm(end) : ""}
                                        placeholder={noEnd ? t("common.none") : undefined}
                                        aria-invalid={!!problem || undefined}
                                        aria-describedby={described}
                                        onChange={(v) =>
                                            v &&
                                            set({
                                                end: join(ymd(multi ? end : start), v),
                                            })
                                        }
                                    />
                                    {optionalEnd && end && (
                                        <IconButton label={t("task.noEnd")} onClick={() => set({ end: null })}>
                                            <Dismiss12Regular />
                                        </IconButton>
                                    )}
                                </span>
                            </Field>
                        )}
                        {open && endField}
                    </div>
                )}
                {multi && (
                    <Field icon={FIELD_ICON.date} label={t("event.endDate")}>
                        <DateInput
                            value={ymd(allDay ? lastDay(end) : end)}
                            min={ymd(start)}
                            max={maxDay}
                            aria-invalid={!!problem || undefined}
                            aria-describedby={described}
                            onChange={(v) => {
                                if (!v) return;
                                const day = onDay(end, v);
                                set({
                                    end: allDay ? new Date(day.getFullYear(), day.getMonth(), day.getDate() + 1) : day,
                                });
                            }}
                        />
                    </Field>
                )}
            </div>
            {problem && (
                <p id={errorId} className="error-line" role="alert" style={{ margin: 0 }}>
                    {t("event.endBeforeStart")}
                </p>
            )}
            {allowAllDay && (
                <label className="check">
                    <input
                        type="checkbox"
                        checked={allDay}
                        onChange={(e) =>
                            set({
                                allDay: e.target.checked,
                                end: e.target.checked
                                    ? new Date(start.getFullYear(), start.getMonth(), start.getDate() + 1)
                                    : addMinutes(join(ymd(start), "09:00"), 60),
                                start: e.target.checked
                                    ? new Date(start.getFullYear(), start.getMonth(), start.getDate())
                                    : join(ymd(start), "09:00"),
                            })
                        }
                    />
                    {t("event.allDay")}
                </label>
            )}
        </div>
    );
}
