// The icon of a compact calendar on the day line and in Settings (any key of the icon set,
// lib/icons.js; Android: watch/IconSet.kt with Material's look of the same things).
import { CalendarLtr20Regular } from "@fluentui/react-icons";
import { SetIcon } from "./IconPicker.jsx";

/** The icon of key `name` at `size` px in `color`; the calendar for an unknown key. */
export function CompactIcon({ name, size = 14, color, ...rest }) {
    return <SetIcon name={name} size={size} color={color} fallback={CalendarLtr20Regular} {...rest} />;
}
