# Inventory

## Screens
- Windows / web: Calendar, Tasks, Time tabs; Settings; Onboarding; mini timer window (Windows only); tray menu.
- Android: MainScreen (Calendar, Tasks, Time); settings pages Accounts, Calendars, Projects, Notifications, Display; event/task/time dialogs; quick add; 8 home-screen widgets; notifications; share target (SEND intent).
- Worker pages: sign-in result page (en/nl only), static assets (website).

## Worker endpoints and guards
| Route | Guard |
| --- | --- |
| `/auth/<google\|notion\|clickup>/start,callback` | none; signed state (HMAC, 15 min) + PKCE |
| `/auth/<service>/token`, `/refresh` | valid state + verifier / refresh token |
| `/api/<notion\|clickup\|toggl>/*` | same-origin (Sec-Fetch-Site/Origin) + caller's own Authorization header; any path/method |
| `GET/PUT /sync/<settings\|planning>` | main Google token (tokeninfo, aud/azp + profile scope, 5 min cache), 256 KB |
| `/tokens`, `/tokens/<service>[/<acct>][/refresh]` | main Google token, max 10 accounts |
| `/calsync/token (PUT,DELETE)`, `status`, `run`, `clear` | main Google token |
| `/push/devices (PUT,DELETE)`, `/push/timer (POST)` | main Google token |
| `/gtasktimes/connect (POST,DELETE)`, `tasks`, `time` | main Google token |
| everything else | static assets |
| cron (15 min) | internal, `scheduledCalsync` |

## Stored data
| Store | Key / file | Read / write |
| --- | --- | --- |
| KV `SYNC` | `u:<sub>:<doc>` settings, planning | worker, per Google sub |
| KV | `tk:<sub>:<service>[:<acct>]`, `tki:<sub>:<service>` sealed tokens | worker only (AES-GCM, key from STATE_SECRET) |
| KV | `cs:u:<sub>` calsync token+state, `cs:lock:<sub>` | worker only |
| KV | `dev:<sub>` push tokens (max 10) | worker only |
| KV | `gtt:<sub>` sealed Google master token | worker only |
| Windows userData | tokens via safeStorage (plaintext fallback documented), settings, outbox | app user |
| Web | localStorage (incl. Google refresh token), session | the origin |
| Android | EncryptedSharedPreferences (tokens), DataStore `planner_settings` (backed up), `planner_device` (not backed up) | app only |

## Env vars / secrets
Vars: GOOGLE_CLIENT_ID, NOTION_CLIENT_ID, CLICKUP_CLIENT_ID, CALSYNC_BUDGET. Secrets: GOOGLE_CLIENT_SECRET, NOTION_CLIENT_SECRET, CLICKUP_CLIENT_SECRET, STATE_SECRET, FCM_SERVICE_ACCOUNT. CI secrets: Android keystore (4).

## Outbound hosts
- Worker: oauth2.googleapis.com, www.googleapis.com (Calendar, Tasks), api.notion.com, api.clickup.com / app.clickup.com, api.track.toggl.com, android.clients.google.com (raw socket), tasks-pa.clients6.google.com, fcm.googleapis.com, accounts.google.com (browser redirect).
- Windows / web: www.googleapis.com, people.googleapis.com, api.notion.com, api.clickup.com, api.track.toggl.com, planner.wim.to; updates from github.com and *.githubusercontent.com.
- Android: the same, plus Firebase Cloud Messaging.
