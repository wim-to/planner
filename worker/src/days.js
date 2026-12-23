// Days as Claude gives them to the tools (mcptools.js, mcptasks.js).

/** Whether `v` is a day that exists, as "YYYY-MM-DD" (2026-02-30 is not one). */
export function isDay(v) {
  if (typeof v !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(v)) return false;
  const ms = Date.parse(`${v}T00:00:00Z`);
  return Number.isFinite(ms) && new Date(ms).toISOString().slice(0, 10) === v;
}
