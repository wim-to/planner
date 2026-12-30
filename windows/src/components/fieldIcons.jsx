// One icon per field concept on every item panel (docs/ui-rules.md), the same concepts as the
// icons the Android forms put before each row. A panel takes its field's icon from here, so the
// same field never has an icon on one panel and none (or another one) on the next.
import {
    Alert16Regular,
    ArrowRepeatAll16Regular,
    ArrowUpRight16Regular,
    Attach16Regular,
    Briefcase16Regular,
    Call16Regular,
    CalendarCheckmark16Regular,
    CalendarLtr16Regular,
    CalendarMultiple16Regular,
    CheckboxChecked16Regular,
    CheckmarkCircle16Regular,
    ChevronCircleDown16Regular,
    CircleHalfFill16Regular,
    Clock16Regular,
    Eye16Regular,
    Flag16Regular,
    Globe16Regular,
    Color16Regular,
    Folder16Regular,
    Link16Regular,
    Location16Regular,
    Mail16Regular,
    NumberSymbol16Regular,
    People16Regular,
    Person16Regular,
    Tag16Regular,
    TaskListLtr20Regular,
    TextBulletListLtr16Regular,
    TextDescription16Regular,
} from "@fluentui/react-icons";

export const FIELD_ICON = {
    date: <CalendarLtr16Regular />,
    time: <Clock16Regular />,
    calendar: <CalendarMultiple16Regular />,
    availability: <Briefcase16Regular />,
    guests: <People16Regular />,
    meeting: <People16Regular />,
    location: <Location16Regular />,
    description: <TextDescription16Regular />,
    project: <Folder16Regular />,
    color: <Color16Regular />,
    slot: <TaskListLtr20Regular style={{ fontSize: 16, width: 16, height: 16 }} />,
    deadline: <Flag16Regular />,
    planning: <CalendarCheckmark16Regular />,
    status: <CircleHalfFill16Regular />,
    task: <CheckmarkCircle16Regular />,
    opdracht: <Briefcase16Regular />,
    link: <Link16Regular />,
    rsvp: <Person16Regular />,
    reminders: <Alert16Regular />,
    category: <Tag16Regular />,
    repeat: <ArrowRepeatAll16Regular />,
    zone: <Globe16Regular />,
    visibility: <Eye16Regular />,
};

/** A Notion property's icon by its type, as on the phone (fieldIcon in TimeDialogs.kt). */
export function propIcon(type) {
    switch (type) {
        case "status":
            return FIELD_ICON.status;
        case "select":
            return <ChevronCircleDown16Regular />;
        case "multi_select":
            return <TextBulletListLtr16Regular />;
        case "people":
            return <Person16Regular />;
        case "relation":
            return <ArrowUpRight16Regular />;
        case "checkbox":
            return <CheckboxChecked16Regular />;
        case "number":
            return <NumberSymbol16Regular />;
        case "url":
            return <Link16Regular />;
        case "email":
            return <Mail16Regular />;
        case "phone_number":
            return <Call16Regular />;
        case "date":
            return <CalendarLtr16Regular />;
        case "files":
            return <Attach16Regular />;
        default:
            return <TextDescription16Regular />;
    }
}
