// What a click on a date above the hours does (Wim, 2026-12-18), as the phone's HeaderLines.dateTap: a
// day that isn't the chosen (wide) one becomes it; the chosen date has no other job, so it makes a new
// item for the whole day, as the date in Dag did. The "+" beside a date (hover) and a right-click always
// make a whole-day item.
export function dateTap(chosen) {
    return chosen ? "newAllDay" : "openDay";
}
