// Sign-ins that follow the main Google account to every browser and device. The main Google account
// is the identity and is signed in on each device; everything else is connected once and kept here.
//
// Each service can hold several accounts, and an account keeps its id for good: a project names its
// account by that id, so the id may never come to mean someone else's. The id is made from who the
// account is (`acctFor`). Id `0` is the exception, kept because every app and every project from
// before several accounts uses it: it goes to the first account of a service, once, and stays that
// account's (`tko:`), also while it is disconnected. Only that same account gets `0` back.
//
//   GET    /tokens                       {notion, clickup, toggl, expired} (account 0, as before) and
//                                       accounts: {<service>: [{acct, access_token, expires_at,
//                                       workspace_name, workspace_id}]}, expiredAccounts: [{service, acct}]
//   POST   /tokens/<service>             add an account (the token answer the app got from
//                                       /auth/<service>/token, plus account_key and workspace_name)
//                                       -> 200 its public entry with `acct`. An account with the same
//                                       account_key is replaced instead of added twice.
//   PUT    /tokens/<service>[/<acct>]    replace account <acct> (default 0) -> 200 | 404 unknown <acct>.
//                                       When 0 belongs to another account the answer has its own `acct`.
//   POST   /tokens/<service>[/<acct>]/refresh  {access_token?: the token that got a 401} -> 200 the
//                                       fresh token (for a ClickUp or Toggl token, which can't be
//                                       renewed: the stored one while the service still takes it) |
//                                       410 when it can't be renewed (it is removed; only after the
//                                       service refused twice, minutes apart) | 502
//   DELETE /tokens/<service>[/<acct>]    disconnect on every device (default account 0)
//
// <service> is `google` (extra Google accounts only, never the main one), `notion`, `clickup` or
// `toggl` (the user's API token, which never expires). Auth is the caller's main Google access token,
// as /sync. Stored in the account's Durable Object (writer.js; without that binding in KV, SYNC) under
// `tk:<googleSub>:<service>[:<acct>]`, sealed with AES-GCM; the index `tki:<googleSub>:<service>` lists
// the ids other than 0. `tko:<googleSub>:<service>` says whose id 0 is: the id `acctFor` makes for that
// account, so nothing about who it is. `tko:<googleSub>:<service>:ids` is the same for accounts from
// before ids were made that way: the id `acctFor` makes -> the id the account had and gets back. Refresh tokens never leave the server: Notion rotates them on
// every renewal, so only the server renews. `tkr:<googleSub>:<service>[:<acct>]` holds only the time of
// a first refused renewal (for a day at most), see `renew`.

import { exchangeToken } from './oauth.js';
import { NOTION_VERSION } from './proxy.js';
import { googleUser } from './sync.js';
import { forgetGtaskAccount } from './gtasktimes.js';
import { askWriter } from './writerclient.js';

export const TOKEN_SERVICES = ['google', 'notion', 'clickup', 'toggl'];
/** The services an app from before accounts knows, answered at the top level of GET /tokens. */
const LEGACY_SERVICES = ['notion', 'clickup', 'toggl'];
/** The services whose access tokens expire and that the server renews. */
const RENEWS = ['google', 'notion'];
export const RENEW_EARLY_MS = 5 * 60 * 1000;
export const MAX_ACCOUNTS = 10;
export const MAX_RENEWALS = 8;
const MAX_TOKEN = 4096;
const MAX_TEXT = 300;
/** How long a refused renewal waits for a renewal elsewhere to show up. */
export const RACE_WAIT_MS = 1500;
/** A refused renewal only removes the sign-in when an earlier refusal is at least this old. */
export const REFUSAL_RETRY_MS = 5 * 60 * 1000;
/** How often the server asks a service who an old sign-in is, when it could not tell before. */
const ASK_AGAIN_MS = 24 * 60 * 60 * 1000;
/** How long the time of a first refusal is remembered (it is removed after this). */
const REFUSAL_TTL_S = 24 * 60 * 60;
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
const TOKENINFO = 'https://oauth2.googleapis.com/tokeninfo?access_token=';
const CLICKUP_USER = 'https://api.clickup.com/api/v2/user';
const TOGGL_ME = 'https://api.track.toggl.com/api/v9/me';
const NOTION_ME = 'https://api.notion.com/v1/users/me';
/** A sign-in waits this long at most for Notion's word on its workspace. */
const WORKSPACE_CHECK_MS = 5000;

export const tokenKey = (sub, service, acct = '0') => (acct === '0' ? `tk:${sub}:${service}` : `tk:${sub}:${service}:${acct}`);
export const indexKey = (sub, service) => `tki:${sub}:${service}`;
/** Whose id 0 is. */
export const ownerKey = (sub, service) => `tko:${sub}:${service}`;
/** Which ids disconnected accounts had (keepId). */
export const keptIdsKey = (sub, service) => `tko:${sub}:${service}:ids`;
/** The Google accounts whose Notion sign-in reaches a Notion workspace (push.js, /push/notion). */
export const notionIndexKey = (workspaceId) => `nw:${workspaceId}`;
const MAX_NOTION_SUBS = 20;
const isWorkspaceId = (value) => typeof value === 'string' && /^[0-9a-f-]{32,36}$/i.test(value);
/** Notion writes one id with and without dashes. */
const sameWorkspace = (a, b) => isWorkspaceId(a) && isWorkspaceId(b) && a.replace(/-/g, '').toLowerCase() === b.replace(/-/g, '').toLowerCase();

/** The Google accounts filed under a Notion workspace. */
export async function notionAccounts(env, workspaceId) {
  if (!isWorkspaceId(workspaceId)) return [];
  const list = await env.SYNC.get(notionIndexKey(workspaceId), 'json');
  return Array.isArray(list) ? list.filter((s) => typeof s === 'string') : [];
}

async function fileNotion(env, sub, workspaceId) {
  if (!isWorkspaceId(workspaceId)) return;
  const list = await notionAccounts(env, workspaceId);
  if (list.includes(sub)) return;
  await env.SYNC.put(notionIndexKey(workspaceId), JSON.stringify([...list, sub].slice(-MAX_NOTION_SUBS)));
}

async function unfileNotion(env, sub, workspaceId) {
  if (!isWorkspaceId(workspaceId)) return;
  const list = await notionAccounts(env, workspaceId);
  if (!list.includes(sub)) return;
  const rest = list.filter((s) => s !== sub);
  if (rest.length) await env.SYNC.put(notionIndexKey(workspaceId), JSON.stringify(rest));
  else await env.SYNC.delete(notionIndexKey(workspaceId));
}

/** Takes the account off a workspace that none of its Notion sign-ins names any more. */
async function unfileUnused(env, sub, workspaceId) {
  if (!isWorkspaceId(workspaceId)) return;
  if ((await loadAll(env, sub, 'notion')).some((item) => item.entry.workspace_id === workspaceId || sameWorkspace(item.entry.workspace_id, workspaceId))) return;
  await unfileNotion(env, sub, workspaceId);
}

/**
 * Which workspace a Notion token reaches, from Notion itself: {id}, {refused: true} when Notion
 * doesn't take the token, {unsaid: true} when it takes it without naming a workspace, or null when
 * Notion can't be asked right now.
 */
async function notionWorkspace(token, fetchImpl) {
  try {
    const response = await fetchImpl(NOTION_ME, {
      headers: { Accept: 'application/json', Authorization: `Bearer ${token}`, 'Notion-Version': NOTION_VERSION },
      signal: AbortSignal.timeout(WORKSPACE_CHECK_MS),
    });
    if (response.status === 429 || response.status >= 500) return null;
    if (!response.ok) return { refused: true };
    const id = (await response.json())?.bot?.workspace_id;
    // Notion took the token without naming a workspace: nothing to check the app's word against.
    return isWorkspaceId(id) ? { id } : { unsaid: true };
  } catch {
    return null;
  }
}

/**
 * A Notion sign-in with the workspace Notion names for its token (`proved_ws`). The workspace id an
 * app sends is only a claim: anyone could send someone else's and get that workspace's change
 * messages (`nw:`). When Notion names another workspace, that one is kept. A token Notion refuses is
 * asked about again after ASK_AGAIN_MS; when Notion can't be asked, the next time an app lists its
 * sign-ins. Returns `entry` itself when nothing changed.
 */
async function proveWorkspace(entry, fetchImpl, now) {
  if (entry.proved_ws && entry.proved_ws === entry.workspace_id) return entry;
  const said = await notionWorkspace(entry.access_token, fetchImpl);
  if (!said) return entry;
  const { ws_asked_at: _asked, proved_ws: _proved, ...rest } = entry;
  if (said.refused) return { ...rest, ws_asked_at: now };
  if (said.unsaid) return isWorkspaceId(entry.workspace_id) ? { ...rest, proved_ws: entry.workspace_id } : { ...rest, ws_asked_at: now };
  const id = sameWorkspace(said.id, entry.workspace_id) ? entry.workspace_id : said.id;
  return { ...rest, workspace_id: id, proved_ws: id };
}

/**
 * A stored Notion sign-in, proven and filed under its workspace when that wasn't done yet: sign-ins
 * from before the workspace was checked or the list was kept, and ones saved while Notion couldn't
 * be asked. `ask.left` is how many more questions to Notion this request may wait for.
 */
async function settleWorkspace(env, sub, acct, entry, fetchImpl, now, ask) {
  let known = entry;
  const proved = entry.proved_ws && entry.proved_ws === entry.workspace_id;
  if (!proved && ask.left > 0 && now - (entry.ws_asked_at || 0) >= ASK_AGAIN_MS) {
    known = await proveWorkspace(entry, fetchImpl, now);
    // Notion has trouble: the other sign-ins don't wait for it too.
    ask.left = known === entry ? 0 : ask.left - 1;
    if (known !== entry) {
      await store(env, sub, 'notion', acct, known);
      if (entry.workspace_id !== known.workspace_id) await unfileUnused(env, sub, entry.workspace_id);
    }
  }
  if (known.proved_ws && known.proved_ws === known.workspace_id) await fileNotion(env, sub, known.proved_ws);
  return known;
}

export const refusalKey = (sub, service, acct = '0') => (acct === '0' ? `tkr:${sub}:${service}` : `tkr:${sub}:${service}:${acct}`);
const isAcct = (value) => value === '0' || /^a[a-z0-9]{10}$/.test(value);
const newAcct = () => `a${Array.from(crypto.getRandomValues(new Uint8Array(10)), (b) => 'abcdefghijklmnopqrstuvwxyz0123456789'[b % 36]).join('')}`;

/**
 * The id an account gets, always the same one for one account: connected again, also after years, it
 * is found back by the projects that use it. Without a key of its own: a random id.
 */
export async function acctFor(sub, service, key) {
  if (!key) return newAcct();
  const raw = new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(`planner-acct:${sub}:${service}:${key}`)));
  return `a${Array.from(raw.slice(0, 10), (b) => 'abcdefghijklmnopqrstuvwxyz0123456789'[b % 36]).join('')}`;
}

/** The changes to one service's sign-ins of an account one at a time (the writer's lock). */
const locked = (env, service, work) => (env.lock ? env.lock(service, work) : work());

const json = (status, body) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' },
  });

async function aesKey(secret) {
  const raw = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(`planner-tokens:${secret}`));
  return crypto.subtle.importKey('raw', raw, 'AES-GCM', false, ['encrypt', 'decrypt']);
}
const b64 = (bytes) => btoa(String.fromCharCode(...new Uint8Array(bytes)));
const unb64 = (text) => Uint8Array.from(atob(text), (c) => c.charCodeAt(0));

export async function seal(plain, secret) {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const data = await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, await aesKey(secret), new TextEncoder().encode(plain));
  return `${b64(iv)}.${b64(data)}`;
}

export async function unseal(sealed, secret) {
  try {
    const [iv, data] = String(sealed).split('.');
    const plain = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: unb64(iv) }, await aesKey(secret), unb64(data));
    return new TextDecoder().decode(plain);
  } catch {
    return null;
  }
}

const text = (value) => (typeof value === 'string' && value.length <= MAX_TEXT ? value : null);

/** The entry to store for a token answer, or null when the answer is not usable. */
export function entryFrom(service, body, now, previous = null) {
  if (!body || typeof body !== 'object') return null;
  const access = body.access_token;
  if (typeof access !== 'string' || !access || access.length > MAX_TOKEN) return null;
  const refresh = body.refresh_token;
  if (refresh != null && (typeof refresh !== 'string' || refresh.length > MAX_TOKEN)) return null;
  const expiresIn = typeof body.expires_in === 'number' && Number.isFinite(body.expires_in) && body.expires_in > 0 ? body.expires_in : null;
  const entry = {
    access_token: access,
    refresh_token: refresh || (previous && previous.refresh_token) || null,
    expires_at: expiresIn ? now + expiresIn * 1000 : null,
    updated_at: now,
  };
  entry.workspace_name = text(body.workspace_name) || (previous && previous.workspace_name) || null;
  entry.account_key = text(body.account_key) || (previous && previous.account_key) || null;
  if (service === 'notion') {
    entry.workspace_id = text(body.workspace_id) || (previous && previous.workspace_id) || null;
    entry.bot_id = text(body.bot_id) || (previous && previous.bot_id) || null;
    if (!entry.account_key) entry.account_key = entry.workspace_id;
  }
  if (service === 'google' && previous && previous.sub) entry.sub = previous.sub;
  return entry;
}

/** What an app may see of an entry: never the refresh token. */
export function publicEntry(entry, acct) {
  if (!entry) return null;
  const out = {
    access_token: entry.access_token,
    expires_at: entry.expires_at ?? null,
    workspace_name: entry.workspace_name ?? null,
    workspace_id: entry.workspace_id ?? null,
  };
  if (acct !== undefined) out.acct = acct;
  return out;
}

async function load(env, sub, service, acct = '0') {
  const sealed = await env.SYNC.get(tokenKey(sub, service, acct));
  if (!sealed) return null;
  const plain = await unseal(sealed, env.STATE_SECRET);
  if (!plain) return null;
  try {
    const entry = JSON.parse(plain);
    return entry && typeof entry.access_token === 'string' ? entry : null;
  } catch {
    return null;
  }
}

async function store(env, sub, service, acct, entry) {
  await env.SYNC.put(tokenKey(sub, service, acct), await seal(JSON.stringify(entry), env.STATE_SECRET));
}

async function loadIndex(env, sub, service) {
  // A KV error is thrown on (a 500), never read as "no accounts": the apps would drop them all.
  const raw = await env.SYNC.get(indexKey(sub, service));
  let ids = null;
  try {
    ids = raw ? JSON.parse(raw) : null;
  } catch {
    ids = null;
  }
  return Array.isArray(ids) ? ids.filter((id) => typeof id === 'string' && isAcct(id) && id !== '0') : [];
}

async function saveIndex(env, sub, service, ids) {
  if (ids.length) await env.SYNC.put(indexKey(sub, service), JSON.stringify(ids));
  else await env.SYNC.delete(indexKey(sub, service));
}

/** Every account of a service, account 0 first: [{acct, entry}]. */
async function loadAll(env, sub, service) {
  const out = [];
  const first = await load(env, sub, service, '0');
  if (first) out.push({ acct: '0', entry: first });
  for (const acct of await loadIndex(env, sub, service)) {
    const entry = await load(env, sub, service, acct);
    if (entry) out.push({ acct, entry });
  }
  return out;
}

/**
 * Notes that id 0 belongs to the account signed in there now (`entry`), unless it is already known.
 * For sign-ins from before this was kept, and for a new first account.
 */
async function claimFirst(env, sub, service, entry) {
  if (!entry || !entry.account_key || (await env.SYNC.get(ownerKey(sub, service)))) return;
  await env.SYNC.put(ownerKey(sub, service), await acctFor(sub, service, entry.account_key));
}

/** The services where the server can look up whose a token is. */
const ASKED = ['clickup', 'toggl'];

/** The service's own id of the account behind a token (as the apps send it as account_key), or null. */
async function askWho(service, token, fetchImpl) {
  try {
    if (service === 'clickup') {
      const response = await fetchImpl(CLICKUP_USER, { headers: { Accept: 'application/json', Authorization: token } });
      const id = response.ok ? (await response.json())?.user?.id : null;
      return id == null ? null : String(id);
    }
    if (service === 'toggl') {
      const response = await fetchImpl(TOGGL_ME, { headers: { Accept: 'application/json', Authorization: `Basic ${btoa(`${token}:api_token`)}` } });
      const id = response.ok ? (await response.json())?.id : null;
      return id == null ? null : String(id);
    }
  } catch {
    // Not known now; asked again another time.
  }
  return null;
}

/**
 * Account 0 with its owner on file. A sign-in from before the apps sent who it is, is looked up at
 * the service (at most once a day), so it can't be mistaken for another account later.
 */
async function settleFirst(env, sub, service, entry, fetchImpl, now) {
  let known = entry;
  if (!entry.account_key && ASKED.includes(service) && now - (entry.asked_at || 0) >= ASK_AGAIN_MS) {
    const key = await askWho(service, entry.access_token, fetchImpl);
    known = { ...entry, account_key: key, asked_at: now };
    await store(env, sub, service, '0', known);
  }
  await claimFirst(env, sub, service, known);
  return known;
}

/** The ids kept for disconnected accounts of a service: {<id acctFor makes>: <id it had>}. */
async function keptIds(env, sub, service) {
  const kept = await env.SYNC.get(keptIdsKey(sub, service), 'json');
  return kept && typeof kept === 'object' ? kept : {};
}

/**
 * Until 2026-12-22 an account got a random id, and projects name it by that. When such an account
 * goes, which id was its own is kept, so that connected again it gets that one back. An id made by
 * acctFor is only kept while nobody is known to own 0: the account would get 0 then.
 */
async function keepId(env, sub, service, acct, entry) {
  if (!entry || !entry.account_key) return;
  const own = await acctFor(sub, service, entry.account_key);
  if (own === acct && (await env.SYNC.get(ownerKey(sub, service)))) return;
  const kept = await keptIds(env, sub, service);
  if (kept[own] !== acct) await env.SYNC.put(keptIdsKey(sub, service), JSON.stringify({ ...kept, [own]: acct }));
}

async function remove(env, sub, service, acct) {
  const gone = await load(env, sub, service, acct);
  // The id stays this account's after it is disconnected.
  if (acct === '0') await claimFirst(env, sub, service, gone);
  else await keepId(env, sub, service, acct, gone);
  await env.SYNC.delete(tokenKey(sub, service, acct));
  await env.SYNC.delete(refusalKey(sub, service, acct));
  if (acct !== '0') {
    const ids = await loadIndex(env, sub, service);
    if (ids.includes(acct)) await saveIndex(env, sub, service, ids.filter((id) => id !== acct));
  }
  if (service === 'notion' && gone) await unfileUnused(env, sub, gone.workspace_id);
}

/** Every sign-in of the account goes (forget.js), also the ones that can't be read any more. */
export async function removeAllTokens(env, sub) {
  if (env.WRITER) {
    const answer = await askWriter(env, sub, { op: 'removeTokens', sub });
    return !!answer && answer.status === 200;
  }
  // Each list is written once: Workers KV takes one write a second for a key, and an account may
  // have several sign-ins of one service or in one workspace.
  // In this order a step that fails leaves what is needed to finish it when asked again.
  const workspaces = new Set((await loadAll(env, sub, 'notion')).map((item) => item.entry.workspace_id).filter(Boolean));
  await locked(env, 'notion', async () => {
    for (const id of workspaces) await unfileNotion(env, sub, id);
  });
  for (const service of TOKEN_SERVICES) {
    await locked(env, service, async () => {
      for (const acct of [...(await loadIndex(env, sub, service)), '0']) {
        await env.SYNC.delete(tokenKey(sub, service, acct));
        await env.SYNC.delete(refusalKey(sub, service, acct));
      }
      await env.SYNC.delete(indexKey(sub, service));
      await env.SYNC.delete(ownerKey(sub, service));
      await env.SYNC.delete(keptIdsKey(sub, service));
    });
  }
  return true;
}

/**
 * Whether a service still takes a token: true, false when it refuses it, null when it can't be
 * asked now (or, for Google, at all: its sign-ins always have a refresh token).
 */
async function stillTaken(service, token, fetchImpl) {
  const ask = {
    clickup: [CLICKUP_USER, { Authorization: token }],
    toggl: [TOGGL_ME, { Authorization: `Basic ${btoa(`${token}:api_token`)}` }],
    notion: [NOTION_ME, { Authorization: `Bearer ${token}`, 'Notion-Version': NOTION_VERSION }],
  }[service];
  if (!ask) return false;
  try {
    const response = await fetchImpl(ask[0], { headers: { Accept: 'application/json', ...ask[1] } });
    if (response.ok) return true;
    // Toggl answers 403 to a key it doesn't know.
    return response.status === 401 || (service === 'toggl' && response.status === 403) ? false : null;
  } catch {
    return null;
  }
}

/**
 * Notes that a service refused a sign-in. True when it refused the same sign-in before,
 * REFUSAL_RETRY_MS or longer ago: only then may the sign-in go.
 */
async function refusedBefore(env, sub, service, acct, entry, now) {
  const key = refusalKey(sub, service, acct);
  const first = Number(await env.SYNC.get(key)) || 0;
  // A note from before this sign-in was last stored is about an older token.
  const counts = first > 0 && first >= (entry.updated_at || 0) && first <= now;
  if (counts && now - first >= REFUSAL_RETRY_MS) return true;
  if (!counts) await env.SYNC.put(key, String(now), { expirationTtl: REFUSAL_TTL_S });
  return false;
}

const expiresSoon = (entry, now) => entry.expires_at != null && entry.expires_at - now < RENEW_EARLY_MS;

/**
 * Renews a stored entry with its refresh token. Returns {entry} (renewed or, after a race with
 * another device, the one that device stored), {gone: true} when the service refused twice (the
 * entry is deleted) or {error} when the service had trouble, asked to slow down or refused for the
 * first time (the entry is kept).
 *
 * One refusal is not proof: a service can have a bad moment, and right after an update of this worker
 * the sign-in may just have been renewed elsewhere. So the first refusal only notes its time; the
 * sign-in goes when the service still refuses the same sign-in REFUSAL_RETRY_MS later.
 */
async function renew(env, sub, service, acct, entry, fetchImpl, now, wait) {
  if (!RENEWS.includes(service) || !entry.refresh_token) {
    // Signed in again on another device just now: that can take a moment to show.
    await wait(RACE_WAIT_MS);
    const latest = await load(env, sub, service, acct);
    if (latest && latest.access_token !== entry.access_token) return { entry: latest };
    if (!latest) return { gone: true };
    // Nothing to renew with (ClickUp, Toggl, an old Notion sign-in): the service says whether the
    // token still works. The app's 401 alone is not proof.
    const taken = await stillTaken(service, entry.access_token, fetchImpl);
    if (taken === null) return { error: 'service_error' };
    if (taken) {
      await env.SYNC.delete(refusalKey(sub, service, acct));
      return { entry: latest };
    }
    if (!(await refusedBefore(env, sub, service, acct, entry, now))) return { error: 'refused' };
    await remove(env, sub, service, acct);
    return { gone: true };
  }
  let result;
  try {
    result = await exchangeToken(service, env, { grant_type: 'refresh_token', refresh_token: entry.refresh_token }, fetchImpl);
  } catch {
    // Not reached, or too slow: this account keeps what it has and the others still get theirs.
    return { error: 'service_error' };
  }
  if (result.status === 200) {
    const next = entryFrom(service, result.body, now, entry);
    if (!next) return { error: 'service_error' };
    // Notion's own renewal of a sign-in it placed in this workspace before.
    if (service === 'notion' && entry.proved_ws && entry.proved_ws === next.workspace_id) next.proved_ws = entry.proved_ws;
    // Disconnected, or connected again with another sign-in, while this ran: that stays.
    const latest = await load(env, sub, service, acct);
    if (!latest) return { gone: true };
    if (latest.refresh_token !== entry.refresh_token) return { entry: latest };
    await store(env, sub, service, acct, next);
    return { entry: next };
  }
  if (result.status === 400) {
    // Another device may have renewed (and so rotated the refresh token) just before us, and what
    // it stored can take a moment to show: look twice before giving the account up.
    const renewedElsewhere = (latest) => latest && latest.refresh_token !== entry.refresh_token;
    let latest = await load(env, sub, service, acct);
    if (!renewedElsewhere(latest)) {
      await wait(RACE_WAIT_MS);
      latest = await load(env, sub, service, acct);
    }
    if (renewedElsewhere(latest)) return { entry: latest };
    if (!latest) return { gone: true };
    if (!(await refusedBefore(env, sub, service, acct, entry, now))) return { error: 'refused' };
    await remove(env, sub, service, acct);
    return { gone: true };
  }
  return { error: result.body.error || 'service_error' };
}

/** Who an extra Google account is: {sub, email}, null when it isn't a Planner token, or 'busy' when Google can't say now. */
async function googleIdentity(token, env, fetchImpl) {
  const response = await fetchImpl(TOKENINFO + encodeURIComponent(token));
  if (response.status === 429 || response.status >= 500) return 'busy';
  if (!response.ok) return null;
  const info = await response.json().catch(() => ({}));
  const clientId = env.GOOGLE_CLIENT_ID;
  if (!clientId || (info.azp !== clientId && info.aud !== clientId) || !info.sub) return null;
  return { sub: String(info.sub), email: text(info.email) || null };
}

export async function handleTokens(request, env, fetchImpl = fetch, now = Date.now(), wait = sleep) {
  const path = new URL(request.url).pathname;
  const match = /^\/tokens(?:\/([a-z]+)(?:\/([a-z0-9]{1,11}))?(\/refresh)?)?$/.exec(path);
  if (!match) return json(404, { error: 'not_found' });
  let [, service, acct, refresh] = match;
  // /tokens/<service>/refresh (account 0), as apps from before accounts call it.
  if (acct === 'refresh' && !refresh) {
    acct = undefined;
    refresh = '/refresh';
  }
  if (service && !TOKEN_SERVICES.includes(service)) return json(404, { error: 'not_found' });
  if (acct !== undefined && !isAcct(acct)) return json(404, { error: 'not_found' });
  const route = !service ? 'list' : refresh ? 'refresh' : 'one';
  const allowed = { list: ['GET'], one: acct === undefined ? ['POST', 'PUT', 'DELETE'] : ['PUT', 'DELETE'], refresh: ['POST'] }[route];
  if (!allowed.includes(request.method)) return json(405, { error: 'method_not_allowed' });
  if (!env.SYNC || !env.STATE_SECRET) return json(503, { error: 'not_configured' });
  const sub = await googleUser(request, env, fetchImpl, now);
  if (!sub) return json(401, { error: 'unauthorized' });
  const id = acct ?? '0';
  const raw = request.method === 'POST' || request.method === 'PUT' ? await request.text() : '';
  if (raw.length > 4 * MAX_TOKEN) return json(413, { error: 'too_large' });
  const ask = { route, method: request.method, service, id, raw };
  if (!env.WRITER) return tokensRoute(env, sub, ask, fetchImpl, now, wait);
  const answer = await askWriter(env, sub, { op: 'tokens', sub, now, ...ask });
  // For now, as every 5xx: the apps keep what they have and ask again.
  return answer ? new Response(answer.body, { status: answer.status, headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' } }) : json(503, { error: 'writer_unavailable' });
}

/** A checked request for the sign-ins of `sub`; in the account's writer (writer.js) when there is one. */
export async function tokensRoute(env, sub, { route, method, service, id, raw }, fetchImpl, now, wait = sleep) {
  if (route !== 'list') return locked(env, service, () => changeTokens(env, sub, { route, method, service, id, raw }, fetchImpl, now, wait));
  const out = { expired: [], accounts: {}, expiredAccounts: [] };
  let renewals = 0;
  const ask = { left: MAX_ACCOUNTS };
  for (const name of TOKEN_SERVICES) {
    await locked(env, name, async () => {
      const list = [];
      for (const item of await loadAll(env, sub, name)) {
        let entry = item.acct === '0' ? await settleFirst(env, sub, name, item.entry, fetchImpl, now) : item.entry;
        if (RENEWS.includes(name) && expiresSoon(entry, now) && renewals < MAX_RENEWALS) {
          renewals += 1;
          const result = await renew(env, sub, name, item.acct, entry, fetchImpl, now, wait);
          if (result.gone) {
            entry = null;
            out.expiredAccounts.push({ service: name, acct: item.acct });
            if (item.acct === '0' && LEGACY_SERVICES.includes(name)) out.expired.push(name);
          } else if (result.entry) {
            entry = result.entry;
          }
          // On a service error the current token is returned; it may still work for a while.
        }
        if (entry && name === 'notion') entry = await settleWorkspace(env, sub, item.acct, entry, fetchImpl, now, ask);
        if (entry) list.push(publicEntry(entry, item.acct));
      }
      out.accounts[name] = list;
      if (LEGACY_SERVICES.includes(name)) {
        const first = list.find((e) => e.acct === '0');
        out[name] = first ? publicEntry({ ...first }) : null;
      }
    });
  }
  return json(200, out);
}

/**
 * Where a sign-in belongs: {target, same (what is stored of the same account)}. `wanted` is `0` for
 * an app that hands over its only sign-in, null for a new account.
 */
async function placeFor(env, sub, service, entry, wanted, fetchImpl, now) {
  const all = await loadAll(env, sub, service);
  const first = all.find((item) => item.acct === '0');
  if (first) first.entry = await settleFirst(env, sub, service, first.entry, fetchImpl, now);
  const same = entry.account_key ? all.find((item) => item.entry.account_key === entry.account_key) : null;
  if (same) return { target: same.acct, same: same.entry };
  const owner = await env.SYNC.get(ownerKey(sub, service));
  const own = await acctFor(sub, service, entry.account_key);
  // Connected before under another id than 0: that one again, also when 0 is free.
  const old = entry.account_key ? (await keptIds(env, sub, service))[own] : null;
  if (old && isAcct(old) && all.length < MAX_ACCOUNTS && !all.some((item) => item.acct === old)) return { target: old };
  // Id 0: nobody had it yet, it is this account's, or the one there can't be told apart.
  if (!first && (!owner || owner === own)) return { target: '0' };
  if (first && !owner && wanted === '0') return { target: '0' };
  if (all.length >= MAX_ACCOUNTS) return { error: 'too_many_accounts' };
  return { target: own };
}

async function changeTokens(env, sub, { route, method, service, id, raw }, fetchImpl, now, wait) {
  if (route === 'one' && method === 'DELETE') {
    // Disconnected by the person: its Google Tasks times sign-in goes too, before this one (a try that fails is asked again).
    const google = service === 'google' ? await load(env, sub, service, id) : null;
    if (google && google.workspace_name) await forgetGtaskAccount(env, sub, google.workspace_name);
    await remove(env, sub, service, id);
    return json(200, { ok: true });
  }

  let body;
  try {
    body = raw ? JSON.parse(raw) : {};
  } catch {
    body = null;
  }

  if (route === 'one') {
    let entry = entryFrom(service, body, now);
    if (!entry) return json(400, { error: 'invalid_request' });
    if (service === 'google') {
      // Only extra accounts are kept here, and only Planner's own Google sign-ins.
      if (!entry.refresh_token) return json(400, { error: 'invalid_request' });
      const who = await googleIdentity(entry.access_token, env, fetchImpl);
      if (who === 'busy') return json(502, { error: 'service_error' });
      if (!who) return json(400, { error: 'invalid_request' });
      if (who.sub === sub) return json(409, { error: 'main_account' });
      entry = { ...entry, sub: who.sub, account_key: who.sub, workspace_name: who.email || entry.workspace_name };
    }
    let target = id;
    // Ids other than 0 are handed out by POST; an unknown one would be stored outside the index.
    if (method === 'PUT' && id !== '0' && !(await loadIndex(env, sub, service)).includes(id)) return json(404, { error: 'not_found' });
    if (method === 'POST' || id === '0') {
      if (!entry.account_key && ASKED.includes(service)) entry = { ...entry, account_key: await askWho(service, entry.access_token, fetchImpl), asked_at: now };
      const place = await placeFor(env, sub, service, entry, method === 'PUT' ? id : null, fetchImpl, now);
      if (place.error) return json(409, { error: place.error });
      target = place.target;
      // An old app handing over its copy of a sign-in the server has under its own id: the server's is newer.
      if (place.same && method === 'PUT' && target !== '0') return json(200, publicEntry(place.same, target));
      // Keeps what a new answer leaves out, such as Notion's refresh token.
      if (place.same && method === 'POST') entry = { ...entryFrom(service, { ...body, account_key: entry.account_key }, now, place.same), ...(service === 'google' ? { sub: entry.sub, workspace_name: entry.workspace_name } : {}) };
    }
    if (target !== '0') {
      const ids = await loadIndex(env, sub, service);
      if (!ids.includes(target)) await saveIndex(env, sub, service, [...ids, target]);
    }
    const before = service === 'notion' ? await load(env, sub, service, target) : null;
    if (service === 'notion') {
      // The same sign-in handed over again keeps what Notion said about it.
      if (before && before.access_token === entry.access_token && before.proved_ws && before.proved_ws === entry.workspace_id) entry = { ...entry, proved_ws: before.proved_ws };
      else entry = await proveWorkspace(entry, fetchImpl, now);
    }
    await store(env, sub, service, target, entry);
    if (target === '0') await claimFirst(env, sub, service, entry);
    if (service === 'notion') {
      if (entry.proved_ws) await fileNotion(env, sub, entry.proved_ws);
      // This id's sign-in was for another workspace before.
      if (before && before.workspace_id !== entry.workspace_id) await unfileUnused(env, sub, before.workspace_id);
    }
    return json(200, publicEntry(entry, target));
  }

  // POST /tokens/<service>[/<acct>]/refresh
  const failed = body && typeof body.access_token === 'string' ? body.access_token : null;
  const entry = await load(env, sub, service, id);
  if (!entry) return json(410, { error: 'not_connected' });
  // Another device already renewed it: hand out that token instead of renewing again.
  if (failed && entry.access_token !== failed && !expiresSoon(entry, now)) return json(200, publicEntry(entry, id));
  const result = await renew(env, sub, service, id, entry, fetchImpl, now, wait);
  if (result.gone) return json(410, { error: 'expired' });
  if (result.entry) return json(200, publicEntry(result.entry, id));
  return json(result.error === 'rate_limited' ? 429 : 502, { error: result.error });
}

/**
 * For the worker's own calls (the MCP tools, mcp.js): the accounts of a service, account 0 first,
 * as [{acct, workspace_name, workspace_id}] (no tokens).
 */
export async function serviceAccounts(env, sub, service) {
  if (env.WRITER) {
    const answer = await askWriter(env, sub, { op: 'serviceAccounts', sub, service });
    if (!answer || answer.status !== 200) throw new Error('writer_unavailable');
    return (await answer.json()).accounts;
  }
  return (await loadAll(env, sub, service)).map(({ acct, entry }) => ({ acct, workspace_name: entry.workspace_name ?? null, workspace_id: entry.workspace_id ?? null }));
}

/**
 * For the worker's own calls: a usable access token of one account, renewed first when it expires
 * within RENEW_EARLY_MS (as GET /tokens does). Null when the account isn't connected or can't be
 * renewed any more. The refresh token stays on the server.
 */
export async function serviceToken(env, sub, service, acct = '0', fetchImpl = fetch, now = Date.now(), wait = sleep) {
  if (!isAcct(acct)) return null;
  if (env.WRITER) {
    const answer = await askWriter(env, sub, { op: 'serviceToken', sub, service, acct, now });
    if (!answer || answer.status !== 200) throw new Error('writer_unavailable');
    return (await answer.json()).token;
  }
  return locked(env, service, async () => {
    const entry = await load(env, sub, service, acct);
    if (!entry) return null;
    if (!RENEWS.includes(service) || !expiresSoon(entry, now)) return entry.access_token;
    const result = await renew(env, sub, service, acct, entry, fetchImpl, now, wait);
    if (result.gone) return null;
    // On a service error the current token is used; it may still work for a while.
    return (result.entry || entry).access_token;
  });
}
