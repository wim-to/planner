// A task's deadline and planning as small labels of their own (Wim, 2026-12-12): the deadline in
// the colour of how much time is left (lib/deadlineLabel.js), with words that say the same; the
// planning in a neutral tint. Taken's rows, the task panel and the tasks in a slot or meeting.
import {
    CalendarCheckmark16Regular,
    Flag16Filled,
    Flag16Regular,
} from "@fluentui/react-icons";
import { fmtDate, fmtTime, timeText, useLocale, useT } from "./ui.jsx";
import { deadlineLabel, deadlineText } from "../lib/deadlineLabel.js";
import { plannedLabel, plannedPast } from "../lib/planning.js";

export function DeadlineChip({ value, long = false, done = false, now = new Date() }) {
    const t = useT();
    const locale = useLocale();
    const found = deadlineLabel(value, now);
    if (!found) return null;
    // A finished task's deadline is never late or urgent: just its day.
    const label = done ? { ...found, kind: "left", urgency: "later" } : found;
    const Icon = label.urgency === "later" ? Flag16Regular : Flag16Filled;
    return (
        <span className={`chip-label dl-${label.urgency}`}>
            <Icon aria-label={t("task.deadline")} />
            {deadlineText(label, t, (d) => fmtDate(d, locale), fmtTime, long)}
        </span>
    );
}

export function PlanChip({ task, now = new Date() }) {
    const t = useT();
    const locale = useLocale();
    if (!task || !task.ps) return null;
    const label = plannedLabel(task, (d) => fmtDate(d, locale), fmtTime);
    return (
        <span className={`chip-label plan${plannedPast(task, now) ? " overdue" : ""}`} title={label}>
            <CalendarCheckmark16Regular aria-label={t("task.planned")} />
            {label}
        </span>
    );
}

/** When a routine is planned next (`moment`: plannedAhead's first), as a task's planning; never red (Wim, 2026-12-20). */
export function RoutinePlanChip({ moment }) {
    const t = useT();
    const locale = useLocale();
    if (!moment) return null;
    const day = fmtDate(new Date(`${moment.day}T00:00`), locale);
    return (
        <span className="chip-label plan">
            <CalendarCheckmark16Regular aria-label={t("task.planned")} />
            {moment.time ? `${day} ${timeText(moment.time)}` : day}
        </span>
    );
}
