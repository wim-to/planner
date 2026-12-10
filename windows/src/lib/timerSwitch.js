/**
 * "Timer wisselen?": the running timer stops first. When that stop needs input (a required field,
 * a description or an opdracht), the stop panel opens; it keeps the timer that was asked for in
 * `then`, so it starts once the stop is saved (as on Android, where the stop sheet has `then`).
 * Returns the panel to show, or null when the stop panel is not the one for `entryId`.
 */
export function stopPanelThen(panel, entryId, next) {
  if (!panel || panel.type !== 'stop' || panel.entryId !== entryId) return null;
  return { ...panel, then: next };
}
