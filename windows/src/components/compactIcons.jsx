// The icons of compact calendars on the day line and in Settings (keys: COMPACT_ICONS in
// lib/dayLabels.js; Android: ui/calendar/CompactIcons.kt with Material's look of the same things).
import {
    AnimalPawPrint20Regular,
    Balloon20Regular,
    Beach20Regular,
    CalendarLtr20Regular,
    Delete20Regular,
    Dumbbell20Regular,
    Flag20Regular,
    Food20Regular,
    FoodCake20Regular,
    Gift20Regular,
    HatGraduation20Regular,
    Heart20Regular,
    LeafThree20Regular,
    Luggage20Regular,
    Money20Regular,
    MusicNote220Regular,
    People20Regular,
    Recycle20Regular,
    SportSoccer20Regular,
    Star20Regular,
    Stethoscope20Regular,
    TicketDiagonal20Regular,
    TreeDeciduous20Regular,
    VehicleCar20Regular,
} from "@fluentui/react-icons";

export const COMPACT_ICON = {
    cake: FoodCake20Regular,
    flag: Flag20Regular,
    celebration: Balloon20Regular,
    gift: Gift20Regular,
    school: HatGraduation20Regular,
    beach: Beach20Regular,
    recycle: Recycle20Regular,
    trash: Delete20Regular,
    sport: SportSoccer20Regular,
    fitness: Dumbbell20Regular,
    music: MusicNote220Regular,
    ticket: TicketDiagonal20Regular,
    star: Star20Regular,
    heart: Heart20Regular,
    pets: AnimalPawPrint20Regular,
    people: People20Regular,
    health: Stethoscope20Regular,
    money: Money20Regular,
    food: Food20Regular,
    leaf: LeafThree20Regular,
    tree: TreeDeciduous20Regular,
    car: VehicleCar20Regular,
    luggage: Luggage20Regular,
    event: CalendarLtr20Regular,
};

/** The icon of key `name` (COMPACT_ICONS) at `size` px in `color`. */
export function CompactIcon({ name, size = 14, color, ...rest }) {
    const Icon = COMPACT_ICON[name] || CalendarLtr20Regular;
    // The icons are drawn 20 px wide whatever their font size: the size is set as width and height.
    return <Icon style={{ fontSize: size, width: size, height: size, flex: "none", color }} aria-hidden="true" {...rest} />;
}
