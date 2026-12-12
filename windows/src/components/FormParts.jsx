// The parts every item form shares (docs/design.md, "Item forms"): a card with a heading for each
// group of fields, and the status button under the title. The phone has the same (TileGroup with a
// SectionTitle, StatusButton in Common.kt).
import { Circle12Filled, LockClosed16Regular } from "@fluentui/react-icons";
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
                className="status-sel"
                label={t("task.status")}
                value={value}
                placeholder="—"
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
export function StateButton({ value, options, label, onChange }) {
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
                className="status-sel"
                label={label}
                value={value || ""}
                placeholder="—"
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
