import { useEffect, useMemo, useRef, useState } from "react";
import { Attach16Regular, Dismiss20Regular } from "@fluentui/react-icons";
import { ymd } from "../lib/dates.js";
import {
    GUEST_RIGHTS,
    MAX_ATTACHMENTS,
    VISIBILITIES,
    addPicked,
    changeZone,
    driveLink,
    fromZone,
    onZone,
    setRight,
    showsZone,
    zoneDiffers,
    zoneOptions,
} from "../lib/eventExtras.js";
import { useStore } from "../store/useStore.js";
import { FIELD_ICON } from "./fieldIcons.jsx";
import { Select } from "./Select.jsx";
import { TimeFields } from "./TimeFields.jsx";
import { Field, IconButton, Segmented, fmtTime, useLocale, useT } from "./ui.jsx";

/**
 * The date and times of an event in its own time zone (`zone`), with that zone under them. Another
 * zone keeps the clock times, as in Google Calendar; while its clock differs from this device's, the
 * times here stand below. No `zone`: this device's, without a choice (project time, status events).
 * An opened event (`editing` false) shows a zone with the same clock as here only once it is being
 * changed: a date or time field has the focus, or the panel says so (Wim, 2026-12-28).
 * onChange({start, end, allDay, zone}).
 */
export function ZonedTimeFields({ value, zone, onChange, allowAllDay = true, datePlace = null, editing = true }) {
    const t = useT();
    const [touched, setTouched] = useState(false);
    const locale = useLocale();
    const { start, end } = value;
    const day = ymd(start);
    // The offsets are those of the event's day (summer and winter time).
    const options = useMemo(() => (zone ? zoneOptions(new Date(`${day}T12:00:00`), zone) : []), [day, zone]);
    const date = (d) => d.toLocaleDateString(locale, { weekday: "short", day: "numeric", month: "short" });
    return (
        <>
            <div style={{ display: "contents" }} onFocus={(e) => !e.target.matches("a") && setTouched(true)}>
                <TimeFields datePlace={datePlace} value={onZone(value, zone)} onChange={(v) => onChange({ ...fromZone(v, zone), zone })} allowAllDay={allowAllDay} />
            </div>
            {showsZone(value, zone, editing || touched) && (
                <Field icon={FIELD_ICON.zone} label={t("event.timeZone")}>
                    <Select value={zone} options={options} onChange={(to) => onChange({ ...changeZone(value, zone, to), zone: to })} />
                </Field>
            )}
            {zoneDiffers(value, zone) && (
                <p className="muted small" style={{ margin: 0 }}>
                    {t("event.ownTime", { time: `${date(start)} ${fmtTime(start)} – ${ymd(end) === day ? "" : `${date(end)} `}${fmtTime(end)}` })}
                </p>
            )}
        </>
    );
}

export function VisibilityField({ value, onChange }) {
    const t = useT();
    return (
        <div className="field">
            <span className="field-label row">
                <span className="field-icon" aria-hidden="true">
                    {FIELD_ICON.visibility}
                </span>
                {t("event.visibility")}
            </span>
            <Segmented label={t("event.visibility")} value={value} options={VISIBILITIES.map((v) => [v, t(`event.visibility.${v}`)])} onChange={onChange} />
        </div>
    );
}

/** What the guests may do (Google's guest permissions). */
export function GuestRights({ value, onChange }) {
    const t = useT();
    return (
        <div className="field" role="group" aria-label={t("guests.rights")}>
            <span className="field-label">{t("guests.rights")}</span>
            {Object.keys(GUEST_RIGHTS).map((k) => (
                <label key={k} className="check">
                    <input type="checkbox" checked={value[k]} onChange={(e) => onChange(setRight(value, k, e.target.checked))} />
                    {t(`guests.rights.${k}`)}
                </label>
            ))}
        </div>
    );
}

/**
 * An event's attachments: each opens its file. While it can be edited (`onChange`) a file is
 * added by its Google Drive link; the link holds no name, so a new one's can be typed.
 */
export function Attachments({ value, saved = [], onChange = null }) {
    const t = useT();
    const [text, setText] = useState("");
    const [wrong, setWrong] = useState(false);
    const [failed, setFailed] = useState(false);
    const platform = useStore((s) => s.platform);
    // The picker takes a while in the browser: its files go into the form as it is by then.
    const latest = useRef(null);
    useEffect(() => {
        latest.current = { value, onChange };
        return () => (latest.current = null);
    });
    const pick = async () => {
        setFailed(false);
        try {
            const files = await platform.pickDriveFiles();
            const now = latest.current;
            if (files && now?.onChange) now.onChange(addPicked(now.value, files, t("attach.kind.file")));
        } catch {
            if (latest.current) setFailed(true);
        }
    };
    if (!onChange && !value.length) return null;
    const known = new Set(saved.map((a) => a.fileUrl));
    const add = (typed) => {
        if (!typed.trim()) return;
        const link = driveLink(typed);
        setWrong(!link);
        if (!link) return;
        setText("");
        if (!value.some((a) => a.fileUrl === link.url)) onChange([...value, { fileUrl: link.url, title: t(`attach.kind.${link.kind}`) }]);
    };
    return (
        <div className="field">
            <span className="field-label row">
                <span className="field-icon" aria-hidden="true">
                    <Attach16Regular />
                </span>
                {t("task.attachments")}
            </span>
            {value.map((a) => (
                <div key={a.fileUrl} className="row" style={{ gap: 4, flexWrap: "nowrap" }}>
                    {known.has(a.fileUrl) || a.mimeType ? (
                        <button type="button" className="btn subtle grow" style={{ justifyContent: "flex-start", minWidth: 0 }} onClick={() => platform.openExternal(a.fileUrl)}>
                            <span className="ellipsis">{a.title || a.fileUrl}</span>
                        </button>
                    ) : (
                        <input
                            className="input grow"
                            aria-label={t("attach.name")}
                            value={a.title}
                            onChange={(e) => onChange(value.map((x) => (x === a ? { ...a, title: e.target.value } : x)))}
                        />
                    )}
                    {onChange && (
                        <IconButton label={t("attach.remove", { name: a.title || a.fileUrl })} onClick={() => onChange(value.filter((x) => x !== a))}>
                            <Dismiss20Regular />
                        </IconButton>
                    )}
                </div>
            ))}
            {onChange && value.length < MAX_ATTACHMENTS && (
                <button type="button" className="btn" style={{ alignSelf: "flex-start" }} onClick={pick}>
                    {t("attach.pick")}
                </button>
            )}
            {failed && (
                <p className="error-line" role="alert" style={{ margin: 0 }}>
                    {t("attach.pickFailed")}
                </p>
            )}
            {onChange && value.length < MAX_ATTACHMENTS && (
                <input
                    className="input"
                    type="url"
                    autoComplete="off"
                    placeholder={t("attach.add")}
                    aria-label={t("attach.add")}
                    aria-invalid={wrong || undefined}
                    value={text}
                    onChange={(e) => {
                        setWrong(false);
                        // A pasted link is added at once.
                        if (e.target.value.length > text.length + 1 && driveLink(e.target.value)) add(e.target.value);
                        else setText(e.target.value);
                    }}
                    onKeyDown={(e) => {
                        if (e.key !== "Enter") return;
                        e.preventDefault();
                        add(text);
                    }}
                    onBlur={() => add(text)}
                />
            )}
            {wrong && (
                <p className="error-line" role="alert" style={{ margin: 0 }}>
                    {t("attach.invalid")}
                </p>
            )}
        </div>
    );
}
