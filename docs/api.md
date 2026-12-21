# Interfaces

## Planner (Windows and website)

### Windows IPC bridge (`window.plannerAPI`)

Defined in `windows/electron/preload.cjs`; handlers in `windows/electron/main.cjs`. Every channel is registered through `handle()` / `on()`, which reject or ignore messages that don't come from the app's own page (`app://bundle/…`, or the Vite dev server during `npm run dev`), and every handler checks its input.

| Renderer call | Channel | Kind |
|---|---|---|
| `accounts()` | `auth:accounts`: which services are connected (never the tokens) | invoke |
| `syncAccounts()` | `auth:sync`: takes the Notion and ClickUp sign-ins of this Google account from the Planner server (`/tokens`), then answers like `accounts()` | invoke |
| `signIn(service)`, `cancelSignIn()`, `signOut(service)` | `auth:*`; service is `google`, `notion` or `clickup` (`signOut` also `toggl`) | invoke |
| `connectKey('toggl', key)` | `auth:connectKey`: checks the Toggl API token with Toggl's `GET me`, hands it to the Planner server (`PUT /tokens/toggl`) and keeps it like the other sign-ins; `KEY_REFUSED` when Toggl refuses it | invoke |
| `request(service, {method, path, query, body})` | `api:request`: `electron/apiRequest.cjs` builds the URL on the fixed host of `google`, `gtasks` (Google Tasks, with the Google sign-in), `notion`, `clickup`, `toggl` (only `GET`, Basic authorization), `sync`, `calsync` or `push` (only `POST timer`), adds the token and renews it once on 401 | invoke |
| `openExternal(url)` | `shell:openExternal` (only `http(s)://` URLs) | invoke |
| `getAutostart()`, `setAutostart(bool)` | `app:getAutostart` / `app:setAutostart` (start with Windows, `--hidden`) | invoke / send |
| `setTheme(theme)`, `setLocale(locale)` | `app:setTheme`, `app:setLocale` (window frame, tray texts) | send |
| `setTimerState(state)` | `timer:state` (tray tooltip and menu) | send |
| `notify({id, title, body, target})` | `notify:show` (Windows notification) | send |
| `onAuthChanged`, `onFocus`, `onAccentColorChanged`, `onNotificationClick`, `onTrayAction` | `auth:changed`, `window:focus`, `appearance:accent`, `notify:click`, `tray:action` (tray menu and jump list: `new-event`, `new-task`, `start`, `stop`, `tasks`) | main → renderer |
| `launchAction()` | `tray:launchAction` (the jump list action Planner was started with, once; else null). Website: the `?open=<action>` of an app shortcut, once | invoke |

The website offers the same interface from `src/platform/web.js` (tokens in `localStorage`, requests through `lib/webSession.js`).

### Windows command-line arguments

| Argument | Effect |
|---|---|
| `--hidden` | Start in the tray without showing the window (used by **Start bij aanmelden**) |
| `--open=<action>` | Jump list task: `new-event`, `new-task`, `start`, `stop` or `tasks` (anything else is ignored) |

### Planner server (`worker/`, https://planner.wim.to)

| Request | What it does |
|---|---|
| `GET /auth/<google\|notion\|clickup>/start?platform=<windows\|web\|android>&challenge=…` (+ `port` on Windows) | Signs the state and sends the browser to the service's consent page |
| `GET /auth/<service>/callback` | Back to the app: `127.0.0.1:<port>` on Windows, the website on the web |
| `POST /auth/<service>/token` `{code, state, verifier}`, `POST /auth/<service>/refresh` `{refresh_token}` | Swap the code or renew, with the client secret the app never sees |
| `GET` / `PUT /sync/<settings\|planning>` | The synced documents per Google account (`Authorization: Bearer <Google token>`); a `PUT` based on an older version gets 409 with the newer copy |
| `/api/notion/…`, `/api/clickup/…`, `/api/toggl/…` | Website only: passed on to api.notion.com/v1, api.clickup.com/api/v2 and (only `GET`) api.track.toggl.com/api/v9 with the caller's token; nothing kept |
| `DELETE /sync/all` | Deletes everything the server keeps for the account and ends Planner's access at Google (`worker/src/forget.js`) |
| `PUT` / `DELETE /calsync/token`, `GET /calsync/status`, `POST /calsync/run`, `POST /calsync/clear {calendarId}` | Calendar sync (`worker/src/calsync.js`): turn the scheduled run on or off, last run, run now, remove copies |
| `PUT` / `DELETE /push/devices` `{token}` | Android: registers or removes the phone's Firebase push token for timer notifications (at most 10 per Google account, the newest kept) |
| `POST /push/timer` `{event: "active", entry: {id, projectId, start, description, taskIds, opdrachtIds}, previousEntryId?}` or `{event: "stopped", entryId}` | Windows and the website, after a timer action on that device: passed on to every registered phone of this Google account as a Firebase data message (`worker/src/push.js`, `timerMessage`). Answers `{sent: <n>}`; phones Firebase reports gone are removed. Nothing is stored. |
| anything else | The website (`web/dist`) |

Push message (FCM data, all values text, high priority, 10 minutes to live): `type: "timer"`,
`event: "active"` with `entryId` (Notion page id of the time entry), `previousEntryId` (the entry
the sender stopped just before, or empty), `projectId` (Planner project id), `start` (ISO, UTC),
`description` (at most 500 characters), `taskIds` and `opdrachtIds` (comma-separated page ids); or
`event: "stopped"` with `entryId`. An edit of the running timer is an `active` message for the same
entry; a discarded timer is `stopped`. Android reads it in `notify/TimerPushService.kt`
(`data/model/RemoteTimer.kt`).

Setup and secrets: [sign-in-setup.md](sign-in-setup.md). The settings and planning documents: [planner-spec.md](planner-spec.md), section 3.

## Time Tracker for Notion (Android, until it is ported)

The interfaces below belong to the Time Tracker for Notion app in `android/` and its server at timetracker.wim.to.

1. [Notion REST API calls](#1-notion-rest-api-calls): what the app sends to Notion
2. [Synced settings format](#2-synced-settings-format)
3. [Android intents](#5-android-intents)

## 1. Notion REST API calls

- **Base URL:** `https://api.notion.com/v1`. On Windows it can be overridden with `NOTION_API_BASE_URL`.
- **Headers:** `Authorization: Bearer <token>`, `Notion-Version: 2022-06-28`, `Content-Type: application/json`.
- **Implementations:** `windows/electron/notionClient.cjs` and `android/…/data/api/NotionClient.kt`. They are equivalent.

| Function | Method & path | Body / query | Returns |
|---|---|---|---|
| `testConnection(key, dbId?)` | `POST /databases/{dbId}/query` or `GET /users/me` | `{ page_size: 1 }` | throws on failure |
| `searchDatabases` | `POST /search` | `filter.object = database`, paginated | `[{ id, name }]` |
| `getDatabaseSchema(dbId)` | `GET /databases/{dbId}` | none | raw `properties` map |
| property order | `GET /views?database_id={dbId}&page_size=1`, then `GET /views/{id}` (`Notion-Version: 2026-03-11`) | none | the first view's `configuration.properties` (column order) |
| `fetchDatabasePages(dbId)` | `POST /databases/{dbId}/query` | paginated | `[{ id, name }]` (relation options) |
| `listUsers` | `GET /users?page_size=100` | paginated | `[{ id, name }]` (people options) |
| `createTimeEntry` | `POST /pages` | see below | `{ pageId }` |
| `stopTimeEntry` | `PATCH /pages/{id}` | date `{start, end}`, status = done | none |
| `fetchRunningTimers` | `POST /databases/{dbId}/query` | `status equals <running>`, sorted by date desc, paginated | `[{ pageId, title, startISO, url }]` |
| `fetchRecentEntries` | `POST /databases/{dbId}/query` | `status equals <done>`, date desc, `page_size: 15` | `[{ pageId, title, startISO, endISO, url }]` |
| `updatePage` | `PATCH /pages/{id}` | `{ properties }` | none |
| `getPageProperties` | `GET /pages/{id}` | none | raw `properties` |
| `deletePage` | `PATCH /pages/{id}` | `{ archived: true }` (moves to Notion Trash) | none |

### Create a time entry

```json
POST /pages
{
  "parent": { "database_id": "<timeEntriesDbId>" },
  "properties": {
    "<extra prop>": { "...": "typed value" },
    "Name":   { "title": [{ "text": { "content": "Monthly report" } }] },
    "Time":   { "date": { "start": "2026-10-11T09:03:00.000+02:00", "end": null } },
    "Status": { "status": { "name": "In progress" } },
    "Project": { "relation": [{ "id": "<projectPageId>" }] }
  }
}
```

The property names come from the workspace's `propertyMap`. Extra fields support `rich_text`, `number`, `select`, `multi_select`, `status`, `date`, `checkbox`, `url`, `email`, `phone_number`, `people`, `relation` and `files` (external URL). See `windows/src/lib/notionValues.js`.

### Error handling

- **Retries:** 429 and 5xx responses are retried up to 4 attempts. The wait honours `Retry-After`, otherwise it is `500 ms × 2^attempt`, clamped between 300 ms and 10 s.
- **Other errors:** the error carries Notion's `message`, or `Notion API error (HTTP <code>)`.
- **Not signed in:** when there is no sign-in, or Notion refuses it and it can't be renewed, the call fails as *not signed in* and the app shows **Not signed in to Notion. Sign in in Settings.**
- **Expired token (401):** renewed once through the sign-in server, then the call is retried.
- **Network failures (Windows):** `Network error reaching Notion: …`.
- **Deleted entries:** messages containing `404`, `object_not_found` or "could not find page" are treated as a deleted page. The UI shows **Page not found in Notion** instead of an error toast.

### Authentication

"Sign in with Notion" (OAuth, public connection). The user picks the pages the app may use on Notion's own page. The connection needs **Read**, **Update** and **Insert content**, and user information without email. The client secret lives only in the sign-in server (`worker/`); see section 5 and [notion-sign-in-setup.md](notion-sign-in-setup.md).

## 2. Synced settings format

One JSON document per Notion user, stored by the sync server (section 5, `/settings`). Until 2026-10-31 the same document lived in a `code` block on a Notion page; that page is no longer read.

```json
{
  "updatedAt": "2026-10-11T07:15:42.120Z",
  "workspaces": [
    {
      "id": "…",
      "name": "Work",
      "timeEntriesDbId": "…",
      "projectsDbId": "",
      "roundingMinutes": 15,
      "color": "#3B82F6",
      "descriptionRequired": false,
      "propertyMap": {
        "timeEntryTitleProp": "Name",
        "timeEntryDateProp": "Time",
        "timeEntryStatusProp": "Status",
        "timeEntryStatusRunning": "In progress",
        "timeEntryStatusDone": "Done",
        "timeEntryRelationProp": ""
      },
      "extraProps": [{ "propName": "Client", "type": "select", "required": true }],
      "presets": [{ "id": "…", "name": "Stand-up", "pageTitle": "Daily stand-up", "extraValues": {} }]
    }
  ],
  "theme": "auto",
  "locale": "nl-BE",
  "dateFormat": "DD/MM/YYYY",
  "timeFormat": "24h",
  "showNotionLink": true,
  "showArchiveAction": false
}
```

Rules both apps follow:

- **Validity:** `updatedAt` (ISO string) and `workspaces` (array) are required; the server refuses anything else.
- **Optional fields:** a missing optional field leaves the local value untouched. Android therefore keeps `null`s out of the payload (`explicitNulls = false` in `SyncPayloadJson.kt`).
- **Locale tags differ per app:** Windows writes `en-GB` and `nl-BE`, Android writes `en` and `nl`. Both map any tag by its language subtag.
- **Preset values:** each app normalizes the other's value shapes when reading them.
- **Never included:** the Notion sign-in and device-only settings (including whether sync is on).

## 5. Android intents

| Intent | Target | Effect |
|---|---|---|
| Action `open:<target>` with extra `open` | `MainActivity` | Notifications, widgets and the launcher shortcuts (`notify/Shortcuts.kt`): `new:event`, `new:task`, `new:timer`, `timer:stop`, `tab:tasks`, `tab:time`, `event:<key>`, `task:<id>`, `time:<id>`, `day:<date>` |
| `ACTION_STOP_TIMER` | `TimerReceiver` (not exported) | Notification **Stop** button: stops the entry in Notion |
| Broadcast `to.wim.timetracker.TIMER_STOPPED` (extra: page id) | `MainActivity` receiver | Tells a visible UI the service stopped the timer (also sent when it was stopped on Windows) |
| Broadcast `to.wim.timetracker.ACTIVE_TIMER_CHANGED` | `MainActivity` receiver | Tells a visible UI the active timer was started or changed on Windows |
| Firebase `MESSAGING_EVENT` | `TimerPushService` (not exported) | A timer pushed from Windows (section 5) |

## 5. Sign-in server

`worker/src/index.js`, at `https://timetracker.wim.to`. Sign-in stores nothing: `state` is signed with `STATE_SECRET` and expires after 15 minutes. Settings sync stores one payload per user (`worker/src/sync.js`, a SQLite-backed Durable Object per user).

| Request | What it does |
|---|---|
| `GET /start?platform=windows&port=<n>&challenge=<c>` | Signs `{platform, port, challenge, expiry}` into `state` and redirects to Notion's consent page. `platform` is `windows` (needs `port`, 1024–65535), `android` or `android-debug`. `challenge` is base64url(sha256(verifier)), 43 characters. |
| `GET /callback?code&state` (or `error`) | Notion comes back here. Checks `state`, then sends the browser to `http://127.0.0.1:<port>/callback` (Windows) or shows a page that opens the app link `timetrackerfornotion://auth` (Android; the Dev build uses `timetrackerfornotion-debug://auth`). |
| `POST /token` `{code, state, verifier}` | Checks that sha256(verifier) matches the challenge in `state`, then asks Notion for the tokens with the client secret. Answers `{access_token, refresh_token, workspace_id, workspace_name, bot_id}`, or 400 `{error}`. |
| `POST /refresh` `{refresh_token}` | Renews the tokens. 400 `{error: "invalid_grant"}` means: sign in again; 502 means Notion had trouble (the app keeps its sign-in). |
| `GET /settings` | With `Authorization: Bearer <Notion token>`. Answers `{payload}` (`null` when nothing is stored). |
| `PUT /settings` `{payload}` | Stores the payload if its `updatedAt` is newer than the stored one: `{accepted: true, payload}`. Otherwise 409 `{accepted: false, payload: <stored>}`, which the app applies. 400 for an invalid payload, 413 above 256 KB. |
| `DELETE /settings` | Removes the stored payload, and this user's registered phones. |
| `PUT /devices` `{token}` | A phone registers its Firebase push token (Android, while signed in with sync on). At most 10 per user; the oldest go first. |
| `DELETE /devices` `{token}` | Removes it (sync turned off, or sign-out). |
| `POST /timer` `{event: "active", timer: {pageId, workspaceId, rawStart, roundedStart, description, projectId}, previousPageId}` or `{event: "stopped", pageId}` | Windows, while sync is on: passes the active timer on to every registered phone of this user as a Firebase data message (`worker/src/push.js`, `timerMessage`). Answers `{sent: <n>}`; phones Firebase reports gone are removed. Nothing is stored. |

Push message (FCM data, all values text): `type: "timer"`, `event: "active"` with `pageId`, `previousPageId` (the timer Windows switched away from, or empty), `workspaceId`, `rawStart`, `roundedStart` (ISO), `description` (at most 500 characters), `projectId`; or `event: "stopped"` with `pageId`. Both are sent at high priority: Android only lets an app show a foreground notification from the background right after one, and a dozing phone holds back normal-priority messages, so a stop would arrive after the next start. When a timer starts after a stop, Windows fills in `previousPageId` with the stopped one, so a phone that hasn't heard of the stop yet still follows the new timer. Android reads it in `service/TimerPushService.kt` (`data/repository/RemoteTimer.kt`).

For `/settings`, `/devices` and `/timer` the server asks Notion `GET /v1/users/me` who the token belongs to (cached for 5 minutes per token hash) and uses `<workspace_id>:<owner user id>` as the key. 401 means the token is expired (the app renews it and retries); 403 means it is not a user's sign-in.

## 6. MCP server for Claude (planner.wim.to)

`POST /mcp` (JSON-RPC, Streamable HTTP without sessions) with `Authorization: Bearer <token from /mcp/token>`;
401 with `WWW-Authenticate: Bearer resource_metadata=…` without one. Sign-in: `GET /.well-known/oauth-protected-resource`,
`GET /.well-known/oauth-authorization-server`, `POST /mcp/register`, `GET /mcp/authorize`, `POST /mcp/token`.
Tools and the sign-in: `docs/mcp.md`.
