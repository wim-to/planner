// Where Planner opens (every platform; redesign step4-6.md section 2): on the start place (Weergave ›
// Startscherm), on today, also when it comes back after it was out of sight for a while. A quick look
// at another window keeps the place. Android: viewmodel/StartView.kt.

/** Out of sight this long (minimized, closed to the tray, another browser tab) and it comes back on the start place, today. */
export const AWAY_MS = 10 * 60 * 1000;

/** True when the app went out of sight at `awayAt` long enough ago to start over at `now`. */
export const backToToday = (awayAt, now) => awayAt != null && now - awayAt >= AWAY_MS;
