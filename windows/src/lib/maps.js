// An event's location opens in Google Maps (Wim, 2026-12-10): a search for its text, the Google
// Maps app when one is installed. A location that is itself a web address (a video call link)
// opens that address. Android: QuickActions.placeUrl.

/** The address to open for `location`, or null when there is nothing to open. */
export function placeUrl(location) {
  const text = (location || '').trim();
  if (!text) return null;
  if (/^https:\/\/\S+$/i.test(text)) return text;
  return `https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(text)}`;
}
