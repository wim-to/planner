// The calendar's views as a row of buttons on a phone-width window (Wim, 2026-12-14).
// Same rule as the Android app (ConnectedFit.labelsFit): every button as wide as its label plus
// padding; when the labels don't all fit, only the chosen view keeps its label and the others
// show their icon.

/** Whether every label fits in `width` (px), each with `padding` and `gap` between the buttons. */
export function labelsFit(labelWidths, width, padding, gap) {
    const n = labelWidths.length;
    const sum = labelWidths.reduce((a, b) => a + b, 0);
    return sum + n * padding + Math.max(0, n - 1) * gap <= width;
}
