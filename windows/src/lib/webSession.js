// The web version's sign-ins and network door: the same contract as the Windows main process
// (electron/auth.cjs + electron/apiRequest.cjs), with tokens in localStorage. Google Calendar and
// Google Tasks are called directly (they allow calls from web pages); Notion, ClickUp and Toggl go
// through the Planner server's same-origin pass-through (/api/notion/…, /api/clickup/…,
// /api/toggl/…), the sync documents through /sync/…. No DOM imports: storage, fetch and the page
// origin are passed in, so it is unit tested.
//
// The main Google account is this browser's own sign-in. Every other account follows it (spec
// section 3, "Connections" and "Several accounts per connection"): extra Google accounts, Notion,
// ClickUp and Toggl, several per service, kept by the Planner server (/tokens); this browser only
// keeps the access tokens it was last given. The server renews Notion and the extra Google
// accounts; a Notion or ClickUp sign-in made before the server kept them is uploaded once.

import { mainOwner, otherMain, sessionFrom } from "./pkce.js";

const NOTION_VERSION = "2022-06-28";
// Database views came to Notion's API in 2026, under a newer version (as electron/apiRequest.cjs).
const NOTION_VIEWS_VERSION = "2026-03-11";
const RENEW_EARLY_MS = 5 * 60 * 1000;
const SERVICES = ["google", "notion", "clickup", "toggl"];
/** The services whose accounts the server keeps per main Google account (`google`: the extra ones). */
export const LINKED = ["google", "notion", "clickup", "toggl"];
/** The services with a sign-in from before the server kept several accounts (migrated once). */
const LEGACY = ["notion", "clickup", "toggl"];
/** Server accounts whose tokens expire; the server renews them. */
const SERVER_RENEWS = ["google", "notion"];
/** Services connected with a key the user types (Toggl Track's API token). */
export const KEYED = ["toggl"];
/** The main Google account's id in the account lists and requests. */
export const MAIN = "main";
/** An account id the server gives out: "0" or "a" + 10 lowercase letters and digits. */
export const isAcct = (value) =>
    value === "0" ||
    (typeof value === "string" && /^a[a-z0-9]{10}$/.test(value));
const SERVER_SERVICES = ["sync", "calsync", "push", "gtasktimes"];

/** Toggl's Basic authorization for an API token. */
export const togglAuthorization = (key) => `Basic ${btoa(`${key}:api_token`)}`;

/** A local account entry for a server answer ({acct, access_token, expires_at, workspace_*}). */
export function accountFrom(entry, acct = entry.acct) {
    return {
        acct,
        accessToken: entry.access_token,
        expiresAt:
            typeof entry.expires_at === "number" ? entry.expires_at : null,
        name:
            typeof entry.workspace_name === "string"
                ? entry.workspace_name
                : "",
        workspaceId: entry.workspace_id || null,
    };
}

/** What PUT /tokens/<service> gets for a sign-in from before the server kept them (a token answer). */
export function uploadBody(session, now = Date.now()) {
    return {
        access_token: session.accessToken,
        refresh_token: session.refreshToken || null,
        expires_in: session.expiresAt
            ? Math.max(1, Math.round((session.expiresAt - now) / 1000))
            : null,
        workspace_id: session.workspaceId || null,
        workspace_name: session.workspaceName || null,
    };
}

/** The account list of a GET /tokens answer; an answer from a server before accounts gives account 0. */
function remoteAccounts(data, service) {
    const raw =
        data && data.accounts && Array.isArray(data.accounts[service])
            ? data.accounts[service]
            : data && data[service] && service !== "google"
              ? [{ ...data[service], acct: "0" }]
              : [];
    return raw
        .filter(
            (e) =>
                e &&
                isAcct(e.acct) &&
                typeof e.access_token === "string" &&
                e.access_token,
        )
        .map((e) => accountFrom(e));
}

/**
 * A list after a sign-in or sync: `fresh` accounts, plus the local ones that expired (kept with
 * "Aanmelding verlopen" until disconnected or connected again under the same name).
 */
export function mergeExpired(fresh, local, expiredAccts = []) {
    const names = new Set(fresh.map((a) => a.name).filter(Boolean));
    const out = [...fresh];
    for (const item of local) {
        if (out.some((a) => a.acct === item.acct)) continue;
        if (!item.expired && !expiredAccts.includes(item.acct)) continue;
        if (item.name && names.has(item.name)) continue;
        out.push({
            acct: item.acct,
            accessToken: null,
            expiresAt: null,
            name: item.name || "",
            workspaceId: item.workspaceId || null,
            expired: true,
        });
    }
    return out;
}

function addError(status, data) {
    const code = (data && data.error) || `HTTP ${status}`;
    if (code === "main_account") return new Error("MAIN_ACCOUNT");
    if (code === "too_many_accounts") return new Error("TOO_MANY_ACCOUNTS");
    return new Error(`Sign-in failed (${code})`);
}

export function webBase(service, origin) {
    if (service === "google") return "https://www.googleapis.com/calendar/v3/";
    if (service === "gtasks") return "https://www.googleapis.com/tasks/v1/";
    if (service === "contacts") return "https://people.googleapis.com/v1/";
    if (service === "notion") return `${origin}/api/notion/`;
    if (service === "clickup") return `${origin}/api/clickup/`;
    if (service === "toggl") return `${origin}/api/toggl/`;
    if (service === "sync") return `${origin}/sync/`;
    if (service === "calsync") return `${origin}/calsync/`;
    if (service === "push") return `${origin}/push/`;
    if (service === "gtasktimes") return `${origin}/gtasktimes/`;
    throw new Error("Unknown service");
}

// An encoded dot, slash or backslash: a server may decode it into "../" and leave the service's base.
const ENCODED_STEP_RE = /%(2e|2f|5c)/i;
// Google Contacts' directory read is the one path whose first part holds a colon.
const COLON_PATHS = ["people:listDirectoryPeople"];

/** The address of a request; throws when it would leave the service's base (same guard as electron/apiRequest.cjs). */
export function buildWebUrl(service, origin, path, query) {
    if (
        typeof path !== "string" ||
        !path ||
        path.length > 600 ||
        path.startsWith("/") ||
        /[?#\\\s]/.test(path) ||
        ENCODED_STEP_RE.test(path)
    )
        throw new Error("Invalid path");
    const parts = path.split("/");
    if (parts.some((part) => part === ".." || part === "." || part === ""))
        throw new Error("Invalid path");
    if (
        parts[0].includes(":") &&
        !(service === "contacts" && COLON_PATHS.includes(path))
    )
        throw new Error("Invalid path");
    const base = webBase(service, origin);
    const url = new URL(base + path);
    if (url.origin !== new URL(base).origin || !url.href.startsWith(base))
        throw new Error("Invalid path");
    for (const [key, value] of Object.entries(query || {})) {
        if (value == null) continue;
        for (const v of Array.isArray(value) ? value : [value])
            url.searchParams.append(key, String(v));
    }
    return url.toString();
}

/**
 * storage: {get(key), set(key, value)} (JSON values). fetchImpl: fetch. origin: the page origin.
 * onChange({service, acct?, reason}) after sign-in, sign-out or an expired sign-in.
 */
export function createWebSessions({
    storage,
    fetchImpl,
    origin,
    now = () => Date.now(),
    onChange = () => {},
}) {
    const refreshing = {};
    const key = (service) => `planner.auth.${service}`;
    const get = (service) => {
        const s = storage.get(key(service));
        return s && typeof s.accessToken === "string" && s.accessToken
            ? s
            : null;
    };
    const set = (service, session) =>
        storage.set(key(service), session || null);
    const isMain = (service, acct) =>
        service === "google" && (acct == null || acct === MAIN);

    async function postJson(path, body) {
        const response = await fetchImpl(`${origin}${path}`, {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify(body),
        });
        const data = await response.json().catch(() => ({}));
        return { status: response.status, data };
    }

    // The local copies.

    const storedList = (service) => {
        const list = storage.get(`planner.accounts.${service}`);
        return Array.isArray(list)
            ? list.filter(
                  (a) =>
                      a && typeof a === "object" && typeof a.acct === "string",
              )
            : null;
    };

    /** A sign-in from before the server kept several accounts, shown as account 0 until migrated. */
    function legacyItem(service) {
        if (!LEGACY.includes(service)) return null;
        const s = get(service);
        if (!s) return null;
        return {
            acct: "0",
            accessToken: s.accessToken,
            expiresAt: s.expiresAt ?? null,
            name: s.workspaceName || "",
            workspaceId: s.workspaceId || null,
            legacy: true,
        };
    }

    /** The accounts of a service in this browser, account 0 first. */
    function listOf(service) {
        const list = [...(storedList(service) || [])];
        const legacy = legacyItem(service);
        if (legacy && !list.some((a) => a.acct === "0")) list.unshift(legacy);
        return list;
    }

    const findAccount = (service, acct) =>
        listOf(service).find(
            (a) => a.acct === acct && !a.expired && a.accessToken,
        ) || null;

    function saveList(service, list) {
        storage.set(
            `planner.accounts.${service}`,
            list
                .filter((a) => !a.legacy)
                .map(({ legacy: _legacy, ...rest }) => rest),
        );
    }

    function upsert(service, item) {
        const list = listOf(service).filter(
            (a) => !a.legacy || a.acct !== item.acct,
        );
        const at = list.findIndex((a) => a.acct === item.acct);
        const next =
            at === -1
                ? [...list, item]
                : list.map((a, i) => (i === at ? item : a));
        saveList(
            service,
            mergeExpired(
                next.filter((a) => !a.expired),
                next.filter((a) => a.expired),
            ),
        );
        if (item.acct === "0" && LEGACY.includes(service)) set(service, null);
    }

    function pendingUnlinks(service) {
        const value = storage.get(`planner.unlink.${service}`);
        if (value === true) return ["0"];
        return Array.isArray(value) ? value.filter(isAcct) : [];
    }

    function accounts() {
        const main = get("google");
        const out = {
            google: main
                ? { connected: true }
                : {
                      connected: false,
                      expired: !!storage.get("planner.expired.google"),
                  },
            list: {},
        };
        for (const service of LINKED) {
            const list = main ? listOf(service) : [];
            const items = list.map((a) => ({
                acct: a.acct,
                name: a.name || "",
                ...(a.expired ? { expired: true } : {}),
            }));
            // The main Google account comes first in Google's list.
            out.list[service] =
                service === "google" && main
                    ? [
                          { acct: MAIN, name: main.email || "", main: true },
                          ...items,
                      ]
                    : items;
            if (service === "google") continue;
            const live = list.filter((a) => !a.expired);
            out[service] = live.length
                ? { connected: true, workspaceName: live[0].name || "" }
                : { connected: false, expired: list.some((a) => a.expired) };
        }
        return out;
    }

    // The Planner server (/tokens).

    async function tokensCall(method, sub, body, tok) {
        const headers = {
            Accept: "application/json",
            Authorization: `Bearer ${tok}`,
        };
        if (body) headers["Content-Type"] = "application/json";
        const response = await fetchImpl(
            `${origin}/tokens${sub ? `/${sub}` : ""}`,
            {
                method,
                headers,
                body: body ? JSON.stringify(body) : undefined,
            },
        );
        const data = await response.json().catch(() => ({}));
        return { status: response.status, data };
    }

    /** A /tokens call with the main Google token, renewed and retried once on 401. */
    async function serverCall(method, sub, body) {
        const tok = await token("google");
        if (!tok) return { status: 401, data: { error: "not_signed_in" } };
        const result = await tokensCall(method, sub, body, tok);
        if (result.status !== 401) return result;
        const renewed = await refresh("google", tok);
        return renewed ? tokensCall(method, sub, body, renewed) : result;
    }

    async function doSync() {
        if (!get("google")) return false;
        for (const service of LINKED) {
            for (const acct of pendingUnlinks(service)) {
                const { status } = await serverCall(
                    "DELETE",
                    `${service}/${acct}`,
                );
                if (status !== 200) return false;
                storage.set(
                    `planner.unlink.${service}`,
                    pendingUnlinks(service).filter((x) => x !== acct),
                );
            }
        }
        const { status, data } = await serverCall("GET", "");
        if (status !== 200 || !data || typeof data !== "object") return false;
        const expired = Array.isArray(data.expiredAccounts)
            ? data.expiredAccounts
            : [];
        for (const service of LINKED) {
            let remote = remoteAccounts(data, service);
            const legacy = LEGACY.includes(service) ? get(service) : null;
            if (
                legacy &&
                !legacy.server &&
                !remote.some((a) => a.acct === "0")
            ) {
                // Signed in on this device before the server kept sign-ins: hand it over once (with its refresh token).
                const up = await serverCall(
                    "PUT",
                    service,
                    uploadBody(legacy, now()),
                );
                if (up.status === 200 && up.data && up.data.access_token)
                    remote = [accountFrom(up.data, "0"), ...remote];
                else continue;
            }
            if (legacy) set(service, null);
            const local = listOf(service).filter((a) => !a.legacy);
            const gone = expired
                .filter((x) => x && x.service === service)
                .map((x) => x.acct);
            if (
                legacy &&
                legacy.server &&
                !remote.some((a) => a.acct === "0") &&
                Array.isArray(data.expired) &&
                data.expired.includes(service)
            )
                gone.push("0");
            const legacyAsLocal =
                legacy && legacy.server
                    ? [{ acct: "0", name: legacy.workspaceName || "" }]
                    : [];
            const next = mergeExpired(
                remote,
                [...local, ...legacyAsLocal],
                gone,
            );
            const before = JSON.stringify(storedList(service) || []);
            saveList(service, next);
            if (JSON.stringify(next) !== before) {
                for (const a of next)
                    if (
                        !a.expired &&
                        !local.some((l) => l.acct === a.acct && !l.expired)
                    )
                        onChange({ service, acct: a.acct, reason: "signedIn" });
                for (const l of local)
                    if (
                        !l.expired &&
                        !next.some((a) => a.acct === l.acct && !a.expired)
                    )
                        onChange({
                            service,
                            acct: l.acct,
                            reason: gone.includes(l.acct)
                                ? "expired"
                                : "signedOut",
                        });
            }
        }
        return true;
    }

    let syncing = null;
    /** Takes every account of this Google account from the server (start, focus, after a sign-in). */
    function sync() {
        if (!syncing) syncing = doSync().finally(() => (syncing = null));
        return syncing;
    }

    /** Hands a new account to the server and keeps its access token. Returns {acct, name}. */
    async function addAccount(service, body) {
        const { status, data } = await serverCall("POST", service, body);
        if (status !== 200 || !data || !data.access_token || !isAcct(data.acct))
            throw addError(status, data);
        const item = accountFrom(data);
        upsert(service, item);
        onChange({ service, acct: item.acct, reason: "signedIn" });
        return { acct: item.acct, name: item.name };
    }

    /** ClickUp's user for a new ClickUp token (through the pass-through): account_key and workspace_name. */
    async function clickUpWho(accessToken) {
        const response = await fetchImpl(
            buildWebUrl("clickup", origin, "user"),
            {
                headers: {
                    Accept: "application/json",
                    Authorization: accessToken,
                },
            },
        );
        const data = await response.json().catch(() => ({}));
        const user = (data && data.user) || {};
        if (response.status !== 200 || user.id == null)
            throw new Error("Sign-in failed (clickup_user)");
        return {
            account_key: String(user.id),
            workspace_name: String(user.email || user.username || "").slice(
                0,
                300,
            ),
        };
    }

    /**
     * Redeems the code from the sign-in callback. `google` without `add` is the main account; with
     * `{add: true}` an extra Google account; Notion and ClickUp always add an account.
     */
    async function redeem(
        service,
        { code, state },
        verifier,
        { add = false } = {},
    ) {
        if (!SERVICES.includes(service) || KEYED.includes(service))
            throw new Error("Unknown service");
        const main = isMain(service) && !add;
        if (!main && !get("google"))
            throw new Error("Sign-in failed (google_required)");
        const { status, data } = await postJson(`/auth/${service}/token`, {
            code,
            state,
            verifier,
        });
        if (status !== 200 || !data.access_token)
            throw new Error(
                `Sign-in failed (${data.error || `HTTP ${status}`})`,
            );
        if (main) {
            const session = sessionFrom("google", data, {}, now());
            const signed =
                get("google")?.email || storage.get("planner.main.email");
            const other = otherMain(signed, session.email);
            if (other)
                throw new Error(`Sign-in failed (OTHER_MAIN_ACCOUNT ${other})`);
            // Whether what this browser still holds is this account's (the store clears it otherwise).
            const owner = mainOwner(
                !!get("google") ||
                    storage.get("planner.expired.google") === true,
                signed,
                session.email,
            );
            set("google", session);
            storage.set("planner.expired.google", false);
            storage.set("planner.main.email", session.email || null);
            onChange({ service, acct: MAIN, reason: "signedIn" });
            return { ...accounts().google, owner };
        }
        const body = { ...data };
        if (service === "clickup")
            Object.assign(body, await clickUpWho(data.access_token));
        return addAccount(service, body);
    }

    /** Adds a Toggl account with the API token the user typed: Toggl checks it, the server keeps it. */
    async function connectKey(service, key) {
        if (!KEYED.includes(service)) throw new Error("Unknown service");
        const clean = typeof key === "string" ? key.trim() : "";
        if (!/^[A-Za-z0-9_-]{8,200}$/.test(clean))
            throw new Error("KEY_REFUSED");
        if (!get("google")) throw new Error("Sign-in failed (google_required)");
        const response = await fetchImpl(buildWebUrl(service, origin, "me"), {
            headers: {
                Accept: "application/json",
                Authorization: togglAuthorization(clean),
            },
        });
        if (response.status === 401 || response.status === 403)
            throw new Error("KEY_REFUSED");
        if (response.status !== 200)
            throw new Error(`Toggl: HTTP ${response.status}`);
        const me = await response.json().catch(() => ({}));
        return addAccount(service, {
            access_token: clean,
            account_key: me.id != null ? String(me.id) : null,
            workspace_name: String(me.email || me.fullname || "").slice(0, 300),
        });
    }

    /**
     * signOut('google'): out of the main account; only this browser's copies of every account go.
     * signOut(service, acct): that account is disconnected on every device (the next sync sends it
     * when the server can't be reached now).
     */
    async function signOut(service, acct) {
        if (!SERVICES.includes(service)) throw new Error("Unknown service");
        if (isMain(service, acct)) {
            // Every other sign-in goes, also one the server never got, and a disconnect that still
            // waited: the next main account must not get the one or lose an account to the other.
            for (const linked of LINKED) {
                storage.set(`planner.accounts.${linked}`, null);
                storage.set(`planner.unlink.${linked}`, null);
            }
            for (const legacy of LEGACY) set(legacy, null);
            set("google", null);
            storage.set("planner.expired.google", false);
            storage.set("planner.main.email", null);
            onChange({ service, acct: MAIN, reason: "signedOut" });
            return;
        }
        const id = acct ?? "0";
        if (!isAcct(id)) throw new Error("Invalid account");
        const done = await serverCall("DELETE", `${service}/${id}`).then(
            (result) => result.status === 200,
            () => false,
        );
        if (!done)
            storage.set(`planner.unlink.${service}`, [
                ...new Set([...pendingUnlinks(service), id]),
            ]);
        if (id === "0" && LEGACY.includes(service)) set(service, null);
        saveList(
            service,
            listOf(service).filter((a) => a.acct !== id),
        );
        onChange({ service, acct: id, reason: "signedOut" });
    }

    function expire(service, acct) {
        const main = isMain(service, acct);
        if (main) {
            // Signing in again must be the same account; the address stays for that check.
            const email = get("google")?.email;
            if (email) storage.set("planner.main.email", email);
            set("google", null);
            storage.set("planner.expired.google", true);
        } else {
            if (acct === "0" && LEGACY.includes(service)) set(service, null);
            saveList(
                service,
                listOf(service).map((a) =>
                    a.acct === acct
                        ? {
                              ...a,
                              accessToken: null,
                              expiresAt: null,
                              expired: true,
                          }
                        : a,
                ),
            );
        }
        onChange({ service, acct: main ? MAIN : acct, reason: "expired" });
    }

    async function doRefreshLinked(service, failedToken, acct) {
        let current = findAccount(service, acct);
        if (!current) return null;
        if (current.legacy) {
            // A sign-in from before the server kept them: the sync uploads it first.
            await sync();
            current = findAccount(service, acct);
            if (!current || current.legacy)
                throw new Error(`Could not renew the ${service} sign-in`);
            if (current.accessToken !== failedToken) return current.accessToken;
        }
        if (!SERVER_RENEWS.includes(service)) {
            // ClickUp tokens and Toggl keys don't expire; another device may have connected again with a new one.
            await sync();
            const latest = findAccount(service, acct);
            return latest && latest.accessToken !== failedToken
                ? latest.accessToken
                : null;
        }
        const { status, data } = await serverCall(
            "POST",
            `${service}/${acct}/refresh`,
            failedToken ? { access_token: failedToken } : {},
        );
        if (status === 200 && data && data.access_token) {
            const item = { ...current, ...accountFrom(data, acct) };
            upsert(service, item);
            return item.accessToken;
        }
        if (status === 410) {
            expire(service, acct);
            return null;
        }
        throw new Error(`Could not renew the ${service} sign-in`);
    }

    async function doRefreshMain() {
        const current = get("google");
        if (!current) return null;
        if (!current.refreshToken) {
            expire("google");
            return null;
        }
        const { status, data } = await postJson("/auth/google/refresh", {
            refresh_token: current.refreshToken,
        });
        if (status === 200 && data.access_token) {
            set("google", sessionFrom("google", data, current, now()));
            return data.access_token;
        }
        if (status === 400) {
            expire("google");
            return null;
        }
        throw new Error("Could not renew the google sign-in");
    }

    /** A fresh token after `failedToken` was refused (or null). `acct`: missing = main Google account or account 0. */
    function refresh(service, failedToken, acct) {
        const main = isMain(service, acct);
        const id = main ? MAIN : (acct ?? "0");
        const current = main ? get("google") : findAccount(service, id);
        if (current && failedToken && current.accessToken !== failedToken)
            return Promise.resolve(current.accessToken);
        const k = `${service}:${id}`;
        if (!refreshing[k])
            refreshing[k] = (
                main
                    ? doRefreshMain()
                    : doRefreshLinked(service, failedToken, id)
            ).finally(() => delete refreshing[k]);
        return refreshing[k];
    }

    async function token(service, acct) {
        if (isMain(service, acct)) {
            const current = get("google");
            if (!current) return null;
            if (
                current.expiresAt &&
                current.expiresAt - now() < RENEW_EARLY_MS
            ) {
                try {
                    return (
                        (await refresh("google", current.accessToken)) || null
                    );
                } catch {
                    return current.accessToken;
                }
            }
            return current.accessToken;
        }
        const id = acct ?? "0";
        if (!isAcct(id)) return null;
        const current = findAccount(service, id);
        if (!current) return null;
        if (
            current.expiresAt &&
            current.expiresAt - now() < RENEW_EARLY_MS &&
            !current.legacy
        ) {
            // The server renews Notion and the extra Google accounts when it hands them out.
            try {
                await sync();
            } catch {
                return current.accessToken;
            }
            return findAccount(service, id)?.accessToken || null;
        }
        return current.accessToken;
    }

    async function send(service, req, tok) {
        const method = String(req.method || "GET").toUpperCase();
        const headers = { Accept: "application/json" };
        if (req.body !== undefined)
            headers["Content-Type"] = "application/json";
        headers.Authorization =
            service === "clickup"
                ? tok
                : service === "toggl"
                  ? togglAuthorization(tok)
                  : `Bearer ${tok}`;
        if (service === "notion")
            headers["Notion-Version"] =
                req.path === "views" || String(req.path).startsWith("views/")
                    ? NOTION_VIEWS_VERSION
                    : NOTION_VERSION;
        const response = await fetchImpl(
            buildWebUrl(service, origin, req.path, req.query),
            {
                method,
                headers,
                body:
                    req.body !== undefined
                        ? JSON.stringify(req.body)
                        : undefined,
            },
        );
        const text = await response.text();
        let data;
        try {
            data = text ? JSON.parse(text) : null;
        } catch {
            data = { message: text.slice(0, 300) };
        }
        return { status: response.status, data };
    }

    /** request(service, {method, path, query, body, acct}): `acct` as in electron/apiRequest.cjs. */
    async function request(service, req) {
        const account = ["gtasks", "contacts", ...SERVER_SERVICES].includes(
            service,
        )
            ? "google"
            : service;
        // Google Contacts: guest suggestions only (same rule as electron/apiRequest.cjs).
        if (
            service === "contacts" &&
            String(req.method || "GET").toUpperCase() !== "GET"
        )
            throw new Error("Method not allowed");
        let acct = req.acct ?? undefined;
        if (acct !== undefined) {
            if (SERVER_SERVICES.includes(service)) {
                if (acct !== MAIN) throw new Error("Invalid account");
                acct = undefined;
            } else if (
                !(isAcct(acct) || (account === "google" && acct === MAIN))
            )
                throw new Error("Invalid account");
        }
        const tok = await token(account, acct);
        if (!tok) return { status: 401, data: { error: "not_signed_in" } };
        // Turning on the server's calendar sync hands it the Google refresh token (same contract as
        // the Windows main process: the UI asks without a body).
        if (
            service === "calsync" &&
            String(req.method || "").toUpperCase() === "PUT"
        ) {
            const refreshToken = get("google")?.refreshToken;
            if (!refreshToken)
                return { status: 401, data: { error: "not_signed_in" } };
            req = { ...req, body: { refresh_token: refreshToken } };
        }
        let result = await send(service, req, tok);
        const refused =
            result.status === 401 ||
            (account === "toggl" && result.status === 403);
        if (refused && (account === "clickup" || account === "toggl")) {
            // Only retried when the server has a newer ClickUp token (or Toggl key) than the one that was refused.
            const renewed = await refresh(account, tok, acct).catch(() => null);
            if (renewed && renewed !== tok)
                result = await send(service, req, renewed);
        } else if (refused) {
            const renewed = await refresh(account, tok, acct);
            if (!renewed)
                return { status: 401, data: { error: "not_signed_in" } };
            result = await send(service, req, renewed);
        }
        return result;
    }

    return {
        accounts,
        connectKey,
        redeem,
        signOut,
        refresh,
        token,
        request,
        sync,
    };
}
