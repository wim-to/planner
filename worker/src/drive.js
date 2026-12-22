// Attachments for an event, chosen in Google's own file picker (docs/sign-in-setup.md, section 8).
// It runs like a sign-in (oauth.js, `pick=1`), but with the drive.file scope alone: Google shows its
// picker in the browser and gives access to the chosen files only. The app then posts the code and
// the ids here; this worker reads the files' names and links and forgets the token, so no app ever
// holds access to Drive and nothing is stored.
import { exchangeToken } from './oauth.js';

const FILES = 'https://www.googleapis.com/drive/v3/files/';
/** Google keeps at most 25 attachments on an event. */
export const MAX_FILES = 25;

/** The ids in Google's answer ("a,b"), at most [MAX_FILES]; anything that isn't an id is left out. */
export const pickedIds = (value) =>
  typeof value === 'string' ? [...new Set(value.split(',').map((id) => id.trim()).filter((id) => /^[\w-]{10,200}$/.test(id)))].slice(0, MAX_FILES) : [];

/** One file as an event attachment. Without its name (Google didn't say) the link still works. */
async function fileInfo(id, token, fetchImpl) {
  const plain = { fileUrl: `https://drive.google.com/open?id=${id}`, title: '', mimeType: null };
  try {
    const response = await fetchImpl(`${FILES}${id}?fields=name,mimeType,webViewLink&supportsAllDrives=true`, { headers: { Authorization: `Bearer ${token}` } });
    if (!response.ok) return plain;
    const data = await response.json();
    const link = typeof data.webViewLink === 'string' && data.webViewLink.startsWith('https://') ? data.webViewLink : plain.fileUrl;
    return { fileUrl: link, title: String(data.name || ''), mimeType: data.mimeType || null };
  } catch {
    return plain;
  }
}

/** Swaps the picker's code for a token, reads the files and answers {files: [{fileUrl, title, mimeType}]}. */
export async function pickedFiles(env, { code, ids, redirectUri }, fetchImpl) {
  const result = await exchangeToken('google', env, { grant_type: 'authorization_code', code, redirect_uri: redirectUri }, fetchImpl);
  if (result.status !== 200) return result;
  const files = await Promise.all(ids.map((id) => fileInfo(id, result.body.access_token, fetchImpl)));
  return { status: 200, body: { files } };
}
