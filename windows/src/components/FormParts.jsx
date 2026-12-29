// The parts every item form shares (docs/design.md, "Item forms"): a card with a heading for each
// group of fields, and the status button under the title. The phone has the same (TileGroup with a
// SectionTitle, StatusButton in Common.kt).
import {
    Attach16Regular,
    CheckboxChecked16Regular,
    CheckboxUnchecked16Regular,
    CheckmarkCircle16Filled,
    Circle12Filled,
    Circle16Regular,
    DataBarVertical16Regular,
    LockClosed16Regular,
    Open16Regular,
} from "@fluentui/react-icons";
import { Select } from "./Select.jsx";
import { Field, useT } from "./ui.jsx";
import { statusColor } from "../lib/statusColor.js";

/** A group of fields in its own card; `title` is its heading (none for an item's date and time). */
export function FormCard({ title, children }) {
    return (
        <section className="form-card">
            {title && <h3 className="section-title">{title}</h3>}
            <div className="form-card-body">{children}</div>
        </section>
    );
}

/**
 * The status of a task as a menu button beside its project: a neutral button whose icon has the
 * status's colour (never a coloured fill, so it can't clash with a deadline's colour).
 * `options`: `{ name, color }`.
 */
export function StatusButton({ value, options, onChange }) {
    const t = useT();
    const current = options.find((o) => o.name === value);
    const color = statusColor(current && current.color);
    return (
        <span className="status-btn">
            <span
                className="status-icon"
                style={color ? { color } : undefined}
                aria-hidden="true"
            >
                <Circle12Filled />
            </span>
            <Select
                className="input status-sel"
                label={t("task.status")}
                value={value}
                placeholder={t("common.none")}
                onChange={onChange}
                options={options.map((o) => [o.name, o.name])}
            />
        </span>
    );
}

/**
 * The state of an event under its title (your answer to an invitation), in the look of the status
 * button. `options`: `[value, label, colour]`.
 */
export function StateButton({ value, options, label, disabled = false, onChange }) {
    const t = useT();
    const current = options.find((o) => o[0] === value);
    const color = statusColor(current && current[2]);
    return (
        <span className="status-btn">
            <span
                className="status-icon"
                style={color ? { color } : undefined}
                aria-hidden="true"
            >
                <Circle12Filled />
            </span>
            <Select
                className="input status-sel"
                label={label}
                value={value || ""}
                placeholder={t("common.none")}
                disabled={disabled}
                onChange={onChange}
                options={options.map((o) => [o[0], o[1]])}
            />
        </span>
    );
}

/** A value the service keeps but Planner can't change (a relation, a formula): a lock beside its name. */
export function ReadOnlyField({ label, children }) {
    const t = useT();
    return (
        <Field
            label={label}
            icon={<LockClosed16Regular />}
        >
            <span className="input" aria-readonly="true" title={t("task.readOnly")}>
                {children}
            </span>
        </Field>
    );
}

/**
 * A Notion task's page text, read-only (lib/notionBlocks.js): its first lines, then "Verder lezen in
 * Notion" when the page holds more. `body`: `{ lines, more }`.
 */
export function PageBody({ body, onOpen, moreLabel }) {
    const t = useT();
    if (!body || (!body.lines.length && !body.more)) return null;
    return (
        <FormCard
            title={
                <>
                    {t("task.description")}
                    <LockClosed16Regular aria-label={t("task.readOnly")} className="muted" />
                </>
            }
        >
            <div className="page-body">
                {body.lines.map((l, i) =>
                    l.kind === "divider" ? (
                        <hr key={i} />
                    ) : (
                        <p key={i} className={`pb-${l.kind}`}>
                            {l.kind === "item" && "• "}
                            {l.kind === "number" && `${l.n}. `}
                            {l.kind === "todo" && (l.checked ? "☑ " : "☐ ")}
                            {l.text}
                        </p>
                    ),
                )}
            </div>
            {body.more && (
                <button
                    type="button"
                    className="btn subtle"
                    style={{ alignSelf: "flex-start" }}
                    onClick={onOpen}
                >
                    <Open16Regular /> {moreLabel || t("task.readMoreNotion")}
                </button>
            )}
        </FormCard>
    );
}

const PRIORITIES = ["urgent", "high", "normal", "low"];

/**
 * A ClickUp task's priority beside its status, read-only: a neutral chip with a bars icon (not a
 * flag, which the deadline uses), the icon tinted by its level.
 */
export function PriorityChip({ value }) {
    const t = useT();
    if (!value) return null;
    const known = PRIORITIES.includes(value);
    return (
        <span
            className={`chip-label prio prio-${known ? value : "normal"}`}
            title={t("task.priority")}
        >
            <DataBarVertical16Regular aria-hidden="true" />
            {known ? t(`priority.${value}`) : value}
        </span>
    );
}

const lockTitle = (t, key) => (
    <>
        {t(key)}
        <LockClosed16Regular aria-label={t("task.readOnly")} className="muted" />
    </>
);

/**
 * A ClickUp task's checklists, subtasks and attachments, read-only (lib/clickupDetails.js), each in
 * its own card. A subtask or attachment opens in ClickUp or the browser.
 */
export function ClickUpExtras({ details, onOpen }) {
    const t = useT();
    if (!details) return null;
    const { checklists, subtasks, attachments } = details;
    return (
        <>
            {checklists.map((c, i) => (
                <FormCard key={`c${i}`} title={lockTitle(t, "task.checklist")}>
                    <p className="muted small" style={{ margin: 0 }}>
                        {c.name ? `${c.name} · ` : ""}
                        {t("task.checkProgress", { done: c.done, n: c.total })}
                    </p>
                    <ul className="cu-list">
                        {c.items.map((x, j) => (
                            <li key={j} className={x.done ? "done" : undefined}>
                                {x.done ? (
                                    <CheckboxChecked16Regular aria-hidden="true" />
                                ) : (
                                    <CheckboxUnchecked16Regular aria-hidden="true" />
                                )}
                                <span>{x.name}</span>
                            </li>
                        ))}
                    </ul>
                </FormCard>
            ))}
            {subtasks.length > 0 && (
                <FormCard title={lockTitle(t, "task.subtasks")}>
                    <ul className="cu-list">
                        {subtasks.map((x) => (
                            <li key={x.id} className={x.done ? "done" : undefined}>
                                <button
                                    type="button"
                                    className="btn subtle cu-link"
                                    onClick={() => onOpen(x.url)}
                                >
                                    {x.done ? (
                                        <CheckmarkCircle16Filled aria-hidden="true" />
                                    ) : (
                                        <Circle16Regular aria-hidden="true" />
                                    )}
                                    <span>{x.name}</span>
                                </button>
                            </li>
                        ))}
                    </ul>
                </FormCard>
            )}
            {attachments.length > 0 && (
                <FormCard title={lockTitle(t, "task.attachments")}>
                    <ul className="cu-list">
                        {attachments.map((x, i) => (
                            <li key={i}>
                                <button
                                    type="button"
                                    className="btn subtle cu-link"
                                    onClick={() => onOpen(x.url)}
                                >
                                    <Attach16Regular aria-hidden="true" />
                                    <span>{x.title}</span>
                                </button>
                            </li>
                        ))}
                    </ul>
                </FormCard>
            )}
        </>
    );
}
