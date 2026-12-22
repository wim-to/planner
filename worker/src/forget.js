// "Delete my data from Planner's server" (Settings › Accounts › the main account).
//
//   DELETE /sync/all -> 200 {} | 401 | 503
//
// Everything this server keeps for the caller's main Google account goes: the settings and planning
// documents, the sign-ins of the other accounts, the calendar sync token, the Google Tasks times
// sign-ins, the phones' push addresses and the account's place in the Notion workspace lists. Last,
// Google is asked to take back the access Planner has to this account. A device that is still signed
// in can't put its copy back: saveDoc refuses a save that builds on a document that is gone. Asking
// twice does no harm; when a step fails, nothing is revoked and the app can ask again.

import { deleteDocs, googleUser } from './sync.js';
import { removeAllTokens } from './tokens.js';
import { forgetCalsync } from './calsync.js';
import { forgetGtaskTimes } from './gtasktimes.js';
import { devicesKey } from './push.js';

const REVOKE = 'https://oauth2.googleapis.com/revoke';

const json = (status, body) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' },
  });

export async function handleForget(request, env, fetchImpl = fetch, now = Date.now()) {
  if (request.method !== 'DELETE') return json(405, { error: 'method_not_allowed' });
  if (!env.SYNC) return json(503, { error: 'not_configured' });
  const sub = await googleUser(request, env, fetchImpl, now);
  if (!sub) return json(401, { error: 'unauthorized' });
  if (!(await removeAllTokens(env, sub))) return json(503, { error: 'writer_unavailable' });
  await forgetCalsync(env, sub);
  await forgetGtaskTimes(env, sub);
  await env.SYNC.delete(devicesKey(sub));
  if (!(await deleteDocs(env, sub))) return json(503, { error: 'writer_unavailable' });
  const token = /^Bearer\s+(\S+)$/.exec(request.headers.get('Authorization'))[1];
  // The data is gone by now; a revoke Google doesn't answer must not read as "not deleted".
  await fetchImpl(REVOKE, { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, body: `token=${encodeURIComponent(token)}` }).catch(() => null);
  return json(200, {});
}
