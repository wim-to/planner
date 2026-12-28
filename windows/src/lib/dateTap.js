// What a click on a date above the hours does (Wim, 2026-12-18), as the phone's HeaderLines.dateTap:
// in Dag (one day shown) the date has no other job, so it makes a new item for the whole day; in
// 3 dagen and Week it opens that day in Dag. The "+" beside a date (hover) and a right-click always
// make a whole-day item.
export function dateTap(days) {
    return days <= 1 ? "newAllDay" : "openDay";
}
