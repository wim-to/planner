// Calendar files and links handed to Planner by Windows: an .ics file opened with Planner (its path
// on the command line) or a webcal:// link. Electron-free so it is unit tested (openArgs.test.cjs).

const MAX_BYTES = 1_000_000;
const ICS_RE = /\.(ics|ical|ifb|icalendar|vcs)$/i;
const WEBCAL_RE = /^webcals?:\/\/[^\s"<>]+$/i;

/**
 * What a command line asks Planner to open: [{kind: 'file', path}] or [{kind: 'link', url}].
 * Electron and Chromium switches ("--…") and the app's own path are skipped.
 */
function openRequests(argv) {
  const out = [];
  for (const arg of (Array.isArray(argv) ? argv : []).slice(1)) {
    if (typeof arg !== 'string' || arg.startsWith('--')) continue;
    if (WEBCAL_RE.test(arg) && arg.length <= 4000) out.push({ kind: 'link', url: arg });
    else if (ICS_RE.test(arg)) out.push({ kind: 'file', path: arg });
  }
  return out.slice(0, 5);
}

/** Reads one requested file as text ({kind: 'ics', text}), or null when it is missing or too big. */
async function readRequest(req, fs) {
  if (req.kind === 'link') return { kind: 'link', url: req.url };
  try {
    const stat = await fs.stat(req.path);
    if (!stat.isFile() || stat.size > MAX_BYTES) return null;
    return { kind: 'ics', text: await fs.readFile(req.path, 'utf8') };
  } catch {
    return null;
  }
}

module.exports = { MAX_BYTES, openRequests, readRequest };
